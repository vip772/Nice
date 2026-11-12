package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;

/** Reviewed per-plugin owner. Four slots, one worker each, 16 queued operations, 64 owned resources. */
public final class PluginOwner implements DeferredCleanup {
    final FeatureContext feature;
    final Application application;
    final String id;
    final Path directory;
    private final BiConsumer<String, String> status;
    private final ThreadPoolExecutor worker;
    private final List<AutoCloseable> resources = new ArrayList<>();
    private final Map<String, Runnable> delayed = new HashMap<>();
    private final Map<String, FutureTask<Void>> background = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadLocal<Boolean> synchronous = ThreadLocal.withInitial(() -> false);
    private volatile boolean closing;
    private volatile Thread executing;
    private int synchronousCalls;
    private volatile HostScript script;
    private volatile boolean unloaded;
    private volatile boolean workerFinished;
    private boolean finalQueued;
    private volatile String state = "STARTING";
    private final PluginApi api;
    public PluginOwner(FeatureContext feature, Application application, String id, Path directory,
                       BiConsumer<String, String> status) {
        this.feature = feature;
        this.application = application;
        this.id = id;
        this.directory = directory;
        this.status = status;
        worker = new ThreadPoolExecutor(1, 1, 15, TimeUnit.SECONDS, new ArrayBlockingQueue<>(16), task -> {
            Thread thread = new Thread(() -> {
                try { task.run(); }
                finally {
                    cleanupChanged();
                }
            }, "Nice-plugin-" + id);
            thread.setDaemon(true);
            return thread;
        }, new ThreadPoolExecutor.AbortPolicy()) {
            @Override protected void terminated() { workerFinished=true; cleanupChanged(); }
        };
        worker.allowCoreThreadTimeOut(true);
        api = new PluginApi(this);
    }
    void cleanupChanged() {
        if(closing && cleanupComplete()) status.accept(id,state.equals("SCRIPT_FAILED")?"SCRIPT_FAILED":"STOPPED");
    }
    public boolean active() { return !closing && feature.isActive(); }
    public String state() { return state; }
    void check() { if (!active()) throw new RejectedExecutionException("Plugin generation closed"); }
    public void requireWorker() {
        check();
        if (Looper.myLooper() == Looper.getMainLooper() || synchronous.get())
            throw new IllegalStateException("Worker operation required");
    }
    public void start(String source) {
        execute(() -> {
            try {
                ClassLoader parent = new ClassLoader(PluginOwner.class.getClassLoader()) {
                    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
                        return application.getClassLoader().loadClass(name);
                    }
                };
                script = new HostScript(id, parent, api, this::active);
                script.load(source);
                script.call("onLoad", null, false, 2000, false);
                if (active()) update("RUNNING");
            } catch (Throwable failure) { fail(failure); }
        });
    }
    void update(String next) { state = next; status.accept(id, next); }
    public void fail(Throwable failure) {
        feature.report(failure);
        update("SCRIPT_FAILED");
        close();
    }
    public Future<?> execute(Runnable work) {
        check();
        return worker.submit(() -> {
            if (!active()) return;
            executing = Thread.currentThread();
            try { work.run(); }
            catch (Throwable failure) { fail(failure); }
            finally { executing = null; Thread.interrupted(); }
        });
    }
    public void event(String callback, Object value) {
        if (!active() || !state.equals("RUNNING")) return;
        try { execute(() -> invoke(callback, value, true, 2000)); }
        catch (RejectedExecutionException full) { feature.report(full);  }
    }
    Object invoke(String callback, Object value, boolean argument, long millis) {
        try {
            HostScript current = script;
            return current == null ? null : current.call(callback, value, argument, millis, false);
        } catch (Throwable failure) { throw new ScriptFailure(failure); }
    }
    Object synchronous(String callback, Object value) {
        synchronized (this) { check(); synchronousCalls++; }
        boolean previous = synchronous.get();
        synchronous.set(true);
        try { return invoke(callback, value, true, 8); }
        finally {
            synchronous.set(previous);
            boolean finish;
            synchronized (this) { synchronousCalls--; finish = closing && synchronousCalls == 0; }
            if (finish && !worker.isShutdown()) worker.execute(this::close);
        }
    }
    void uiCallback(String callback,Object event) {
        try { synchronous(callback,event); }
        catch (Throwable failure) { feature.report(failure); }
    }
    public synchronized <T extends AutoCloseable> T own(T resource) throws Exception {
        if (!active() || resources.size() >= 64) {
            resource.close();
            throw new RejectedExecutionException("Plugin resource capacity");
        }
        resources.add(resource);
        return resource;
    }
    public void release(AutoCloseable resource) throws Exception {
        resource.close();
        if (!(resource instanceof DeferredCleanup deferred) || deferred.cleanupComplete())
            synchronized (this) { resources.remove(resource); }
    }
    public String background(String callback, Object value) {
        checkCallback(callback);
        String token = UUID.randomUUID().toString();
        FutureTask<Void> task = new FutureTask<>(() -> {
            if (active()) {
                executing = Thread.currentThread();
                try { invoke(callback, value, true, 2000); }
                catch (Throwable failure) { if(!Thread.currentThread().isInterrupted()) fail(failure); }
                finally { executing = null; Thread.interrupted(); }
            }
            return null;
        }) {
            @Override public void run() {
                try { super.run(); }
                finally { synchronized (PluginOwner.this) { background.remove(token, this); } }
            }
        };
        synchronized (this) {
            check();
            if (background.size() >= 16) throw new RejectedExecutionException("Plugin task capacity");
            background.put(token, task);
        }
        try { worker.execute(task); }
        catch (RejectedExecutionException full) { synchronized(this) {background.remove(token);} throw full; }
        return token;
    }
    public boolean cancel(String token) {
        FutureTask<Void> task;
        synchronized (this) { task = background.get(token); }
        if (task == null) return cancelDelay(token);
        boolean cancelled = task.cancel(true);
        if (worker.remove(task)) synchronized (this) { background.remove(token,task); }
        return cancelled;
    }
    private static void checkCallback(String callback) {
        if(callback==null || !callback.matches("[A-Za-z_][A-Za-z0-9_]{0,63}"))
            throw new IllegalArgumentException("Callback name");
    }
    public synchronized String later(String callback, Object value, long millis) {
        check();
        checkCallback(callback);
        if (millis < 0 || millis > 86400000 || delayed.size() >= 16)
            throw new RejectedExecutionException("Plugin delayed task capacity");
        String token = UUID.randomUUID().toString();
        Runnable work = () -> {
            synchronized (PluginOwner.this) { delayed.remove(token); }
            event(callback, value);
        };
        delayed.put(token, work);
        if (!main.postDelayed(work, millis)) {
            delayed.remove(token);
            throw new RejectedExecutionException("Plugin delay rejected");
        }
        return token;
    }
    public synchronized boolean cancelDelay(String token) {
        Runnable work = delayed.remove(token);
        if (work == null) return false;
        main.removeCallbacks(work);
        return true;
    }
    @Override public void close() {
        List<AutoCloseable> snapshot;
        synchronized (this) {
            closing = true;
            for (Runnable work : delayed.values()) main.removeCallbacks(work);
            delayed.clear();
            for (FutureTask<Void> task : background.values()) task.cancel(true);
            background.clear();
            snapshot = new ArrayList<>(resources);
            if (!finalQueued && synchronousCalls == 0) {
                worker.getQueue().clear();
                Thread running = executing;
                if (running != null && running != Thread.currentThread()) running.interrupt();
                finalQueued = true;
                worker.execute(() -> {
                    try {
                        HostScript current = script;
                        if (current != null) current.call("onUnload", null, false, 200, true);
                    } catch (Throwable failure) { feature.report(failure); }
                    finally {
                        HostScript current = script;
                        if (current != null) current.clear();
                        script = null;
                        try { api.clear(); } catch(Throwable failure) { feature.report(failure); }
                        unloaded = true;
                    }
                });
                worker.shutdown();
            }
        }
        api.closeResources();
        Collections.reverse(snapshot);
        for (AutoCloseable resource : snapshot) {
            try { release(resource); } catch (Exception failure) { feature.report(failure); }
        }
        cleanupChanged();
    }
    @Override public synchronized boolean cleanupComplete() {
        return closing && unloaded && workerFinished && resources.isEmpty() && api.cleanupComplete();
    }
    public Map<String, Object> runtimeStatus() {
        return Map.of("state", state, "active", active(), "queued", worker.getQueue().size(),
                "running", worker.getActiveCount(), "delayed", delayedCount(), "resources", resourceCount(),
                "cleanupComplete", cleanupComplete());
    }
    private synchronized int delayedCount() { return delayed.size(); }
    private synchronized int resourceCount() { return resources.size(); }
    static final class ScriptFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        ScriptFailure(Throwable cause) { super("Plugin callback failed", cause); }
    }
}