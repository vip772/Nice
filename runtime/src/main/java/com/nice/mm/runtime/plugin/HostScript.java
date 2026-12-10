package com.nice.mm.runtime.plugin;

import bsh.BshMethod;
import bsh.ExecutionBudget;
import bsh.Interpreter;
import bsh.Primitive;
import bsh.This;
import java.io.OutputStream;
import java.io.PrintStream;
import java.io.StringReader;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.regex.Pattern;

/** One interpreter per trusted host plugin. Never waits for another script invocation. */
public final class HostScript {
    private static final Pattern CALLBACK_NAME = Pattern.compile("[A-Za-z_][A-Za-z0-9_]{0,63}");
    private final Interpreter interpreter;
    private final ReentrantLock gate = new ReentrantLock();
    private final AtomicReference<Runnable> idleWake = new AtomicReference<>();
    private final BooleanSupplier active;
    private volatile boolean plSettings, plStoredCallback;
    private String plMessageAlias;
    @FunctionalInterface
    interface Prelude {
        String install(Interpreter interpreter, String source) throws Exception;
    }

    public HostScript(String id, ClassLoader loader, Object api, BooleanSupplier active) throws Exception {
        this.active = active;
        if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
        PrintStream sink = new PrintStream(new OutputStream() { public void write(int ignored) {} });
        interpreter = new Interpreter(new StringReader(""), sink, sink, false);
        interpreter.setClassLoader(loader);
        interpreter.set("pluginId", id);
        interpreter.set("nice", api);
    }
    public void load(String source) throws Exception { load(source, null); }

    void load(String source, Prelude prelude) throws Exception {
        if (!gate.tryLock()) throw new IllegalStateException("Plugin busy");
        if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
        try (ExecutionBudget ignored = ExecutionBudget.enter(2000, active)) {
            interpreter.eval(prelude == null ? source : prelude.install(interpreter, source));
            if (prelude != null) refreshPlCallbacks();
        } finally { releaseGate(); }
    }
    private void refreshPlCallbacks() throws Exception {
        plSettings = findCallback("openSettings", false) != null;
        plStoredCallback = plMessageAlias != null;
        if (!plStoredCallback) for (BshMethod method : interpreter.getNameSpace().getMethods()) {
            if (method.getName().equals("onHandleMsg") && method.getParameterTypes().length == 1) {
                plStoredCallback = true;
                break;
            }
        }
    }

    void requireActiveInvocation() {
        if (!gate.isHeldByCurrentThread() || !active.getAsBoolean())
            throw new IllegalStateException("Plugin invocation required");
    }

    void evalPlLibrary(String source, String fileName) throws Exception {
        requireActiveInvocation();
        // Same namespace and execution budget as the caller; never acquire another worker or gate.
        interpreter.eval(new StringReader(source), interpreter.getNameSpace(), fileName);
        refreshPlCallbacks();
    }

    boolean hasPlSettings() { return plSettings; }
    boolean hasPlStoredCallback() { return plStoredCallback; }

    void definePlAlias(String callback, String method) throws Exception {
        if (!gate.isHeldByCurrentThread()) throw new IllegalStateException("Plugin invocation required");
        callback = trimAlias(callback);
        method = trimAlias(method);
        if (callback.equals(method) || !CALLBACK_NAME.matcher(method).matches())
            throw new IllegalArgumentException("Invalid PL callback alias");
        if ("onHandleMsg".equals(callback)) {
            // This slot controls host dispatch, including when a typed direct handler exists.
            plMessageAlias = method;
            plStoredCallback = true;
            return;
        }
        String declaration = switch (callback) {
            case "onLoad" -> "void onLoad() { ";
            case "onUnload" -> "void onUnload() { ";
            case "openSettings" -> "void openSettings() { ";
            default -> throw new IllegalArgumentException("Unsupported PL callback");
        };
        // Only a validated identifier enters the fixed declaration; no script source is accepted here.
        interpreter.eval(declaration + method + "(); }");
        if (callback.equals("openSettings")) plSettings = true;
    }

    private static String trimAlias(String value) {
        if (value == null) return "";
        int start = 0, end = value.length();
        while (start < end && aliasSpace(value.charAt(start))) start++;
        while (end > start && aliasSpace(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }

    private static boolean aliasSpace(char ch) {
        return Character.isWhitespace(ch) || Character.isSpaceChar(ch);
    }

    public Object call(String name, Object event, boolean argument, long millis, boolean unloading) throws Exception {
        return call(name, event, argument, millis, unloading, null);
    }

    void callPlMessage(Map<String, String> snapshot) throws Exception {
        callPlStoredMessage(() -> PlMessageEvent.from(snapshot));
    }

    void callPlStoredMessage(java.util.concurrent.Callable<? extends PlMessageEvent> snapshot) throws Exception {
        call("onHandleMsg", null, true, 2000, false, snapshot);
    }

    private Object call(String name, Object event, boolean argument, long millis, boolean unloading,
                        java.util.concurrent.Callable<? extends PlMessageEvent> plMessage) throws Exception {
        if (!CALLBACK_NAME.matcher(name).matches()) throw new IllegalArgumentException("Callback name");
        if (!gate.tryLock()) throw new IllegalStateException("Plugin busy");
        if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
        try (ExecutionBudget ignored = ExecutionBudget.enter(millis, unloading ? () -> true : active)) {
            if (!unloading && !active.getAsBoolean()) throw new IllegalStateException("Plugin closed");
            boolean aliased = plMessage != null && plMessageAlias != null;
            BshMethod found = findCallback(aliased ? plMessageAlias : name, argument);
            if (found == null) {
                if (aliased) throw new IllegalStateException("PL message callback target missing");
                return null;
            }
            if (plMessage != null) {
                event = plMessage.call();
                if (!active.getAsBoolean()) return null;
                if (event == null) return null;
            }
            return Primitive.unwrap(found.invoke(argument ? new Object[]{event == null ? Primitive.NULL : event} : new Object[0], interpreter));
        } finally { releaseGate(); }
    }
    private BshMethod findCallback(String name, boolean argument) {
        BshMethod found = null;
        for (BshMethod method : interpreter.getNameSpace().getMethods()) {
            if (method.getName().equals(name) && method.getParameterTypes().length == (argument ? 1 : 0)) {
                if (found != null) throw new IllegalArgumentException("Ambiguous callback");
                found = method;
            }
        }
        return found;
    }

    BshMethod captureDelay(Runnable callback) throws Exception {
        if (!gate.isHeldByCurrentThread()) throw new IllegalStateException("Plugin invocation required");
        return This.ownedRunMethod(interpreter, callback);
    }

    BshMethod captureDialog(java.util.function.Consumer<?> callback, Class<?> argument) throws Exception {
        if (!gate.isHeldByCurrentThread()) throw new IllegalStateException("Plugin invocation required");
        return This.ownedConsumerMethod(interpreter, callback, argument);
    }

    BshMethod capturePlWorkerCallback(Object callback, String name, Class<?>... parameters) throws Exception {
        if (!gate.isHeldByCurrentThread()) throw new IllegalStateException("Plugin invocation required");
        return This.ownedCallbackMethod(interpreter, callback, name, parameters);
    }

    void callPlWorkerCallback(BshMethod callback, Object[] arguments) throws Exception {
        // Only the background worker may wait for another invocation; never block a UI/Hook caller.
        if (!gate.tryLock(2, java.util.concurrent.TimeUnit.SECONDS)) throw new IllegalStateException("Plugin busy");
        try (ExecutionBudget ignored = ExecutionBudget.enter(2000, active)) {
            if (active.getAsBoolean() && !Thread.currentThread().isInterrupted()) {
                if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
                callback.invoke(arguments, interpreter);
            }
        } finally { releaseGate(); }
    }

    void callPlDialog(BshMethod callback, Object value) throws Exception {
        if (!gate.tryLock()) throw new IllegalStateException("Plugin busy");
        try {
            if (active.getAsBoolean()) invokeOwnedUi(callback, new Object[]{value});
        } finally { releaseGate(); }
    }

    private void invokeOwnedUi(BshMethod callback, Object[] arguments) throws Exception {
        if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
        try (ExecutionBudget ignored = ExecutionBudget.enter(8, active)) {
            callback.invoke(arguments, interpreter);
        }
    }

    boolean tryRunDelay(Supplier<BshMethod> take, Runnable wake) throws Exception {
        if (!gate.tryLock()) {
            idleWake.set(wake);
            // Cover an unlock racing with publication of the only pending wake.
            if (!gate.isLocked()) wakeIdle();
            return false;
        }
        try {
            if (!active.getAsBoolean()) return true;
            BshMethod callback = take.get();
            if (callback == null) return true;
            invokeOwnedUi(callback, new Object[0]);
            return true;
        } finally { releaseGate(); }
    }

    private void releaseGate() {
        gate.unlock();
        if (idleWake.get() != null && !gate.isHeldByCurrentThread()) wakeIdle();
    }

    private void wakeIdle() {
        Runnable wake = idleWake.getAndSet(null);
        if (wake != null) wake.run();
    }

    public void clear() {
        idleWake.set(null);
        plSettings = false;
        plMessageAlias = null;
        interpreter.getNameSpace().clear();
    }
}