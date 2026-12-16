package com.nice.mm.runtime.host.quotexiaowei;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/** Borrows the host downloader. Only its exact per-request JNI completion ends an entered request. */
final class QuoteXiaoweiDownload implements DeferredCleanup {
    /** The path belongs to the host cache. Copy it on an admitted worker; never delete it here. */
    record Result(boolean success, String path) {
        @Override public String toString() { return "QuoteXiaoweiDownloadResult"; }
    }

    private final FeatureContext context;
    private final Runnable changed;
    private final Field singleton;
    private final Method download;
    private final Constructor<?> callback;
    private Pending pending;
    private boolean requested, closed;
    private int callers, callbacks;

    private static final class Pending extends CountDownLatch {
        final AtomicBoolean success = new AtomicBoolean();
        final String[] path = new String[1];
        volatile QuoteXiaoweiDownload owner;
        Consumer<Result> completion;
        Object nativeCallback;
        boolean entered, terminal;

        Pending(QuoteXiaoweiDownload owner, Consumer<Result> completion) {
            super(1);
            this.owner = owner;
            this.completion = completion;
        }

        @Override public void countDown() {
            super.countDown();
            QuoteXiaoweiDownload target = owner;
            if (target != null) target.complete(this);
        }
    }

    QuoteXiaoweiDownload(FeatureContext context, Application application, Runnable changed) throws Exception {
        HostEnvironment.requireWorker();
        this.context = context;
        this.changed = changed;
        if (context.hostProfile() != HostProfile.V8080_3220)
            throw new UnsupportedOperationException("Quote downloader profile unsupported");
        ClassLoader loader = application.getClassLoader();
        Class<?> caller = Class.forName("com.tencent.wechat.aff.chatbot.l0", false, loader);
        Class<?> completion = Class.forName("com.tencent.wechat.aff.chatbot.k0", false, loader);
        Class<?> holder = Class.forName("uy.b", false, loader);
        singleton = HostReflection.findField(caller, "b");
        if (!Modifier.isStatic(singleton.getModifiers()) || singleton.getType() != caller
                || !completion.isInterface() || !completion.isAssignableFrom(holder))
            throw new NoSuchFieldException("Quote downloader descriptor");
        download = HostReflection.findMethod(caller, "a", String.class, String.class, String.class,
                String.class, long.class, completion);
        if (Modifier.isStatic(download.getModifiers()) || download.getReturnType() != void.class)
            throw new NoSuchMethodException("Quote downloader request descriptor");
        // ZIDL_AX casts k0 to this concrete class before setting these values and counting down.
        callback = holder.getDeclaredConstructor(AtomicBoolean.class, String[].class, CountDownLatch.class);
        callback.setAccessible(true);
    }

    /**
     * The 3220 implementation forwards msgSvrId=0 to AsstService, irrespective of this last argument.
     * Its Java caller also defaults it to zero. It is neither a query identity nor a cancellation ID.
     * There is no verified cancellation method; close cannot release an entered, unknown request.
     */
    void request(String url, String fileId, String aesKey, String fileType, long nativeMsgSvrId,
            Consumer<Result> completion) throws Exception {
        HostEnvironment.requireWorker();
        if (completion == null || nativeMsgSvrId != 0 || !bounded(url, 4096) || !bounded(fileId, 4096)
                || !bounded(aesKey, 128) || !bounded(fileType, 32)
                || (url.isBlank() && (fileId.isBlank() || aesKey.isBlank())))
            throw new IllegalArgumentException("Quote download descriptor unavailable");
        Pending next = new Pending(this, completion);
        next.nativeCallback = callback.newInstance(next.success, next.path, next);
        synchronized (this) {
            if (closed || requested || !context.isActive())
                throw new RejectedExecutionException("Quote downloader unavailable");
            requested = true;
            pending = next;
            callers++;
        }
        try {
            // @Get is a shared host singleton. The feature never destroys it or replaces its callback.
            Object target = singleton.get(null);
            if (target == null) throw new IllegalStateException("Quote downloader unavailable");
            synchronized (this) {
                if (closed || !context.isActive()) return;
                next.entered = true;
            }
            // Once committed to entry, even a throwing JNI call may have started the download.
            HostReflection.invoke(download, target, url, fileId, aesKey,
                    fileType.isEmpty() ? "2" : fileType, 0L, next.nativeCallback);
        } catch (Exception | LinkageError failure) {
            synchronized (this) { next.completion = null; }
            throw failure;
        } finally {
            synchronized (this) {
                callers--;
                if (!next.entered || next.terminal && callbacks == 0) release(next);
            }
            signal();
        }
    }

    private void complete(Pending expected) {
        Consumer<Result> completion;
        Result result;
        synchronized (this) {
            if (pending != expected || expected.terminal) return;
            expected.terminal = true;
            callbacks++;
            completion = !closed && context.isActive() ? expected.completion : null;
            expected.completion = null;
            String path = expected.path[0];
            boolean success = expected.success.get() && path != null && !path.isBlank() && path.length() <= 4096;
            result = new Result(success, success ? path : "");
        }
        try {
            // This is a small state notification. File IO and decoding belong to the bridge worker.
            if (completion != null) completion.accept(result);
        } catch (RuntimeException | LinkageError failure) {
            context.reportCleanup(failure);
        } finally {
            synchronized (this) {
                callbacks--;
                if (callers == 0) release(expected);
            }
            signal();
        }
    }

    private void release(Pending expected) {
        if (pending != expected) return;
        expected.nativeCallback = null;
        expected.path[0] = null;
        expected.completion = null;
        // The exact CDN terminal callback follows removal from the native running table. JNI still
        // has a finite callback tail after countDown returns; its concrete holder must not retain
        // this downloader, FeatureContext or bridge after local request/notification work exits.
        expected.owner = null;
        pending = null;
    }

    private void signal() {
        try { changed.run(); }
        catch (RuntimeException | LinkageError failure) { context.reportCleanup(failure); }
    }

    private static boolean bounded(String value, int max) { return value != null && value.length() <= max; }

    @Override public void close() {
        synchronized (this) {
            closed = true;
            if (pending != null) {
                pending.completion = null;
                if (callers == 0 && callbacks == 0 && (!pending.entered || pending.terminal)) release(pending);
            }
        }
        signal();
    }

    @Override public synchronized boolean cleanupComplete() {
        return closed && pending == null && callers == 0 && callbacks == 0;
    }
}
