package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.config.QuoteXiaoweiProtocol;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.Proxy;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Native Finish owns the image lifetime; a void dispatch or a timeout never releases it. */
final class QuoteImageSender implements QuoteXiaoweiRuntime.Sender {
    private static final ResourceBudget MAIN = new ResourceBudget(Map.of("quote_xiaowei", 2L));
    private final FeatureContext context;
    private final Application application;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Class<?> managerKey, senderKey;
    private final Method service, add, remove, send;
    private final Field parameters, stage, success, imagePath, from, to, requestId;
    private final Object finish;
    private final Object listener;
    private Object manager;
    private Pending pending;
    private boolean registered, closed;
    private int outstanding, workers;
    private static final class Pending {
        final String account, talker, operation, path;
        final BooleanSupplier current;
        final Runnable dispatch;
        final Consumer<Boolean> completion;
        String nativeRequest;
        boolean entered, notified;
        Pending(String account, String talker, String operation, String path, BooleanSupplier current,
                Runnable dispatch, Consumer<Boolean> completion) {
            this.account = account;
            this.talker = talker;
            this.operation = operation;
            this.path = path;
            this.current = current;
            this.dispatch = dispatch;
            this.completion = completion;
        }
    }

    QuoteImageSender(FeatureContext context, Application application) throws Exception {
        HostEnvironment.requireWorker();
        this.context = context;
        this.application = application;
        ClassLoader loader = application.getClassLoader();
        // The older profile must receive its independently verified Finish mapping before admission.
        if (context.hostProfile() != HostProfile.V8080_3220)
            throw new UnsupportedOperationException("Quote image completion profile unsupported");
        managerKey = type(loader, "pt.d1");
        senderKey = type(loader, "ep3.c1");
        service = exact(type(loader, "fi5.n0"), "c", true, type(loader, "fi5.m"), Class.class);
        Class<?> managerType = type(loader, "xa0.w"), callback = type(loader, "ta0.b");
        Class<?> event = type(loader, "ta0.c"), params = type(loader, "ta0.g");
        if (!callback.isInterface() || callback.getDeclaredMethods().length != 1)
            throw new NoSuchMethodException("Quote image listener descriptor");
        exact(callback, "Ke", false, void.class, event);
        add = exact(managerType, "Mj", false, void.class, callback);
        remove = exact(managerType, "Tj", false, void.class, callback);
        parameters = field(event, "a", params);
        stage = field(event, "b", type(loader, "ta0.d"));
        success = field(event, "f", boolean.class);
        imagePath = field(params, "a", String.class);
        from = field(params, "c", String.class);
        to = field(params, "d", String.class);
        requestId = field(params, "f", String.class);
        Field ending = HostReflection.findField(stage.getType(), "f");
        if (!Modifier.isStatic(ending.getModifiers()) || ending.getType() != stage.getType())
            throw new NoSuchFieldException("Quote image finish descriptor");
        finish = ending.get(null);
        send = exact(type(loader, "lt5.d5"), "Mj", false, void.class, Context.class,
                String.class, String.class, int.class, String.class, String.class, type(loader, "w41.l7"));
        listener = Proxy.newProxyInstance(callback.getClassLoader(), new Class<?>[]{callback}, (proxy, method, args) -> {
            if (method.getDeclaringClass() == Object.class) return switch (method.getName()) {
                case "toString" -> "NiceQuoteImageCompletion";
                case "hashCode" -> System.identityHashCode(proxy);
                case "equals" -> args != null && args.length == 1 && proxy == args[0];
                default -> null;
            };
            if (args != null && args.length == 1) receive(args[0]);
            return null;
        });
    }

    @Override public void send(String account, String talker, String operation, File image,
            BooleanSupplier current, Runnable dispatch, Consumer<Boolean> completion) throws Exception {
        HostEnvironment.requireWorker();
        if (image == null || current == null || dispatch == null || completion == null)
            throw new IllegalArgumentException("Quote send operation");
        if (!image.isFile() || !image.canRead() || image.length() <= 0 || image.length() > QuoteXiaoweiProtocol.MAX_IMAGE_BYTES)
            throw new IllegalArgumentException("Quote send image capacity");
        Pending next = new Pending(account, talker, operation, image.getAbsolutePath(), current, dispatch, completion);
        Object serviceInstance = HostReflection.invoke(service, null, managerKey);
        if (!add.getDeclaringClass().isInstance(serviceInstance)) throw new IllegalStateException("Quote image manager unavailable");
        synchronized (this) {
            if (closed || pending != null || registered || !context.isActive() || !current.getAsBoolean())
                throw new RejectedExecutionException("Quote sender unavailable");
            manager = serviceInstance;
            pending = next;
        }
        if (!post(() -> register(next))) {
            synchronized (this) { pending = null; manager = null; }
            throw new RejectedExecutionException("Quote send listener queue unavailable");
        }
    }

    private void register(Pending expected) {
        try {
            boolean inactive;
            synchronized (this) {
                inactive = closed || pending != expected || !context.isActive();
                if (inactive) pending = null;
                else registered = true; // An add that throws after writing keeps a removal responsibility.
            }
            if (inactive) { notify(expected, false); return; }
            HostReflection.invoke(add, manager, listener);
            synchronized (this) { workers++; }
            try {
                context.submit(() -> dispatch(expected), () -> {
                    boolean unentered;
                    synchronized (QuoteImageSender.this) {
                        workers--;
                        unentered = pending == expected && !expected.entered;
                    }
                    if (unentered) unentered(expected);
                    if (closed) signalCleanup();
                });
            } catch (RuntimeException failure) { synchronized (this) { workers--; } throw failure; }
        } catch (Exception | LinkageError failure) {
            context.report(failure);
            synchronized (this) { if (pending == expected && !expected.entered) pending = null; }
            notify(expected, false);
            detach();
        }
    }

    private void dispatch(Pending expected) {
        try {
            if (!expected.current.getAsBoolean() || !context.isActive()) { unentered(expected); return; }
            Object target = HostReflection.invoke(service, null, senderKey);
            if (!send.getDeclaringClass().isInstance(target) || !expected.current.getAsBoolean()) { unentered(expected); return; }
            boolean stopped;
            synchronized (this) { stopped = closed || pending != expected; }
            if (stopped) { unentered(expected); return; }
            expected.dispatch.run();
            synchronized (this) { expected.entered = true; }
            // From this point even an exception may follow a native side effect; retain until exact Finish.
            HostReflection.invoke(send, target, application, expected.talker, expected.path, 0, "", "", null);
        } catch (Exception | LinkageError failure) {
            context.report(failure);
            synchronized (this) { if (!expected.entered && pending == expected) pending = null; }
            notify(expected, false);
            if (!expected.entered) post(this::detach);
        } finally { if (closed) signalCleanup(); }
    }

    private void unentered(Pending expected) {
        synchronized (this) { if (pending == expected && !expected.entered) pending = null; }
        notify(expected, false);
        post(this::detach);
    }

    private void receive(Object event) {
        try {
            Pending expected;
            synchronized (this) { expected = pending; }
            if (expected == null || !expected.entered || !parameters.getDeclaringClass().isInstance(event)) return;
            Object values = parameters.get(event);
            if (values == null || !expected.path.equals(imagePath.get(values)) || !expected.account.equals(from.get(values))
                    || !expected.talker.equals(to.get(values))) return;
            String nativeId = (String) requestId.get(values);
            if (nativeId == null || nativeId.isBlank() || nativeId.length() > 128) return;
            synchronized (this) {
                if (pending != expected) return;
                if (expected.nativeRequest == null) expected.nativeRequest = nativeId;
                else if (!expected.nativeRequest.equals(nativeId)) return;
            }
            if (stage.get(event) != finish) return;
            synchronized (this) { if (pending != expected) return; pending = null; }
            notify(expected, success.getBoolean(event));
            // P7 dispatch iterates a native HashSet on main. Remove only in the next main turn.
            post(this::detach);
        } catch (Exception | LinkageError failure) { context.reportCleanup(failure); }
    }

    private void notify(Pending expected, boolean accepted) {
        synchronized (this) { if (expected.notified) return; expected.notified = true; }
        try { expected.completion.accept(accepted); } catch (RuntimeException failure) { context.reportCleanup(failure); }
    }

    private void detach() {
        Object target;
        synchronized (this) { if (pending != null || !registered) return; target = manager; }
        try {
            HostReflection.invoke(remove, target, listener);
            synchronized (this) { registered = false; manager = null; }
        } catch (Exception | LinkageError failure) { context.reportCleanup(failure); }
    }

    private boolean post(Runnable action) {
        AutoCloseable permit;
        try { permit = MAIN.reserve("quote_xiaowei", 1); }
        catch (RejectedExecutionException full) { context.reportCleanup(full); return false; }
        synchronized (this) { outstanding++; }
        Runnable callback = () -> {
            try { action.run(); }
            finally {
                synchronized (QuoteImageSender.this) { outstanding--; }
                try { permit.close(); } catch (Exception failure) { context.reportCleanup(failure); }
                if (closed) signalCleanup();
            }
        };
        if (main.post(callback)) return true;
        synchronized (this) { outstanding--; }
        try { permit.close(); } catch (Exception failure) { context.reportCleanup(failure); }
        return false;
    }

    private void signalCleanup() {
        try { context.requestCleanup(); } catch (RuntimeException failure) { context.reportCleanup(failure); }
    }

    @Override public void close() {
        synchronized (this) { closed = true; if (pending != null || !registered || outstanding != 0) return; }
        post(this::detach);
    }
    @Override public synchronized boolean cleanupComplete() { return closed && pending == null && !registered && outstanding == 0 && workers == 0; }

    private static Class<?> type(ClassLoader loader, String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    private static Method exact(Class<?> owner, String name, boolean isStatic, Class<?> result, Class<?>... arguments) throws Exception {
        Method method = HostReflection.findMethod(owner, name, arguments);
        if (Modifier.isStatic(method.getModifiers()) != isStatic || method.getReturnType() != result)
            throw new NoSuchMethodException("Quote sender descriptor");
        return method;
    }
    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = HostReflection.findField(owner, name);
        if (Modifier.isStatic(field.getModifiers()) || field.getType() != type) throw new NoSuchFieldException("Quote sender field descriptor");
        return field;
    }
}
