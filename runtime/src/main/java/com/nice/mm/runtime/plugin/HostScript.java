package com.nice.mm.runtime.plugin;

import bsh.BshMethod;
import bsh.ExecutionBudget;
import bsh.Interpreter;
import bsh.Primitive;
import java.io.OutputStream;
import java.io.PrintStream;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;

/** One interpreter per trusted host plugin. Never waits for another script invocation. */
public final class HostScript {
    private final Interpreter interpreter;
    private final ReentrantLock gate = new ReentrantLock();
    private final BooleanSupplier active;
    public HostScript(String id, ClassLoader loader, Object api, BooleanSupplier active) throws Exception {
        this.active = active;
        if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
        PrintStream sink = new PrintStream(new OutputStream() { public void write(int ignored) {} });
        interpreter = new Interpreter(new java.io.StringReader(""), sink, sink, false);
        interpreter.setClassLoader(loader);
        interpreter.set("pluginId", id);
        interpreter.set("nice", api);
    }
    public void load(String source) throws Exception {
        if (!gate.tryLock()) throw new IllegalStateException("Plugin busy");
        if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
        try (ExecutionBudget ignored = ExecutionBudget.enter(2000, active)) {
            interpreter.eval(source);
        } finally { gate.unlock(); }
    }
    public Object call(String name, Object event, boolean argument, long millis, boolean unloading) throws Exception {
        if (!name.matches("[A-Za-z_][A-Za-z0-9_]{0,63}")) throw new IllegalArgumentException("Callback name");
        if (!gate.tryLock()) throw new IllegalStateException("Plugin busy");
        if (bsh.Capabilities.haveAccessibility()) bsh.Capabilities.setAccessibility(false);
        try (ExecutionBudget ignored = ExecutionBudget.enter(millis, unloading ? () -> true : active)) {
            if (!unloading && !active.getAsBoolean()) throw new IllegalStateException("Plugin closed");
            BshMethod found = null;
            for (BshMethod method : interpreter.getNameSpace().getMethods()) {
                if (method.getName().equals(name) && method.getParameterTypes().length == (argument ? 1 : 0)) {
                    if (found != null) throw new IllegalArgumentException("Ambiguous callback");
                    found = method;
                }
            }
            if (found == null) return null;
            return Primitive.unwrap(found.invoke(argument ? new Object[]{event == null ? Primitive.NULL : event} : new Object[0], interpreter));
        } finally { gate.unlock(); }
    }
    public void clear() { interpreter.getNameSpace().clear(); }
}