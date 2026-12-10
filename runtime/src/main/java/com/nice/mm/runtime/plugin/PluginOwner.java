package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import bsh.BshMethod;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.plugin.PluginCatalog;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BiConsumer;
import java.util.function.Supplier;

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
    private volatile PlDelayQueue plDelays;
    private final Map<String, FutureTask<Void>> background = new HashMap<>();
    private final Handler main = new Handler(Looper.getMainLooper());
    private final ThreadLocal<Boolean> synchronous = ThreadLocal.withInitial(() -> false);
    private volatile boolean closing;
    private volatile Thread executing;
    private int synchronousCalls;
    private volatile HostScript script;
    private volatile boolean plCompatible;
    private volatile PlMenuDelivery plMenuDelivery;
    // Worker and interpreter gate only. Frames and raw source bytes live only during nested includes.
    private ArrayDeque<Path> plSources;
    private int plSourceBytes;
    // Payload only (UTF-16 retained text); the existing worker already bounds task/callback count.
    private static final int PL_HTTP_PAYLOAD_CAP = 1280 * 1024;
    private int plHttpPayload;
    private volatile boolean unloaded;
    private volatile boolean workerFinished;
    private boolean finalQueued, reloadRequested;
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
            // ThreadPoolExecutor holds its internal lock in terminated(). The thread wrapper
            // notifies the owner after that lock is released.
            @Override protected void terminated() { workerFinished = true; }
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
    void requireEnteredWorker() {
        requireWorker();
        if (executing != Thread.currentThread()) throw new IllegalStateException("Plugin worker required");
    }
    boolean plMainCaller() {
        check();
        if (Looper.myLooper() == Looper.getMainLooper() && synchronous.get()) return true;
        requireEnteredWorker();
        return false;
    }
    void definePlAlias(String callbackName, String methodName) throws Exception {
        requireWorker();
        HostScript current = script;
        if (current == null) throw new IllegalStateException("Plugin invocation required");
        boolean hadSettings = current.hasPlSettings(), hadMessage = current.hasPlStoredCallback();
        current.definePlAlias(callbackName, methodName);
        if (plSources == null) publishPlCallbacks(current, hadSettings, hadMessage);
    }

    // Metadata and includes use the same owner path even when Android exposes the media root via an alias.
    Path plSourceDirectory() { return directory.toAbsolutePath().normalize(); }

    void loadPlLibrary(String path) throws Exception {
        requireEnteredWorker();
        HostScript current = script;
        if (!plCompatible || current == null) throw new IllegalStateException("PL invocation required");
        current.requireActiveInvocation();
        Path declared = plSourceDirectory();
        if (PlScriptSettings.isBlank(path) || path.length() > 1024 || Files.isSymbolicLink(declared))
            throw new IOException("PL script path");
        Path base = declared.toRealPath(), requested = Path.of(path);
        if (requested.isAbsolute()) {
            if (requested.startsWith(base)) requested = base.relativize(requested);
            else if (requested.startsWith(declared)) requested = declared.relativize(requested);
            else throw new IOException("PL source outside plugin");
        }
        Path input = PluginFiles.child(base, requested.toString());
        boolean outermost = plSources == null;
        if (!outermost && (plSources.size() >= 8 || plSources.contains(input)))
            throw new IOException("PL source nesting capacity or cycle");
        if (!Files.isRegularFile(input, LinkOption.NOFOLLOW_LINKS)) throw new IOException("PL source unavailable");
        byte[] bytes;
        try (var stream = Files.newInputStream(input, LinkOption.NOFOLLOW_LINKS)) {
            bytes = PluginFiles.limited(stream, PluginCatalog.SOURCE_BYTES - plSourceBytes);
        }
        boolean settings = current.hasPlSettings(), messages = current.hasPlStoredCallback();
        if (outermost) plSources = new ArrayDeque<>();
        plSources.push(input);
        plSourceBytes += bytes.length;
        try {
            String source = StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes)).toString();
            current.evalPlLibrary(source, input.getFileName().toString());
        } finally {
            plSourceBytes -= bytes.length;
            plSources.pop();
            if (outermost) {
                plSources = null;
                publishPlCallbacks(current, settings, messages);
            }
        }
    }

    private void publishPlCallbacks(HostScript current, boolean settings, boolean messages) {
        if (active() && state.equals("RUNNING") && (settings != current.hasPlSettings()
                || messages != current.hasPlStoredCallback())) status.accept(id, "RUNNING");
    }

    boolean plCompatible() { return plCompatible; }
    boolean wantsStoredMessages() {
        HostScript current = script;
        return current != null && current.hasPlStoredCallback();
    }

    boolean canOpenPlSettings() {
        HostScript current = script;
        return active() && state.equals("RUNNING") && current != null && current.hasPlSettings();
    }

    boolean openPlSettings() {
        if (Looper.myLooper() != Looper.getMainLooper() || !canOpenPlSettings()) return false;
        try {
            boolean previous = beginSynchronous();
            try { invoke("openSettings", null, false, 8); return true; }
            finally { endSynchronous(previous); }
        } catch (RuntimeException failure) {
            if (active()) feature.report(failure);
            return false;
        }
    }

    public void start(String source) { start(source, null, ""); }
    void start(PluginCatalog.Entry entry) { start(entry, ""); }
    void start(PluginCatalog.Entry entry, String moduleVersion) { start(entry.source(), entry, moduleVersion); }
    private void start(String source, PluginCatalog.Entry entry, String moduleVersion) {
        int plOffset = PluginCatalog.plBodyOffset(source);
        plCompatible = plOffset >= 0;
        execute(() -> {
            try {
                ClassLoader parent = new ClassLoader(PluginOwner.class.getClassLoader()) {
                    @Override protected Class<?> findClass(String name) throws ClassNotFoundException {
                        return application.getClassLoader().loadClass(name);
                    }
                };
                script = new HostScript(id, parent, api, this::active);
                if (plCompatible) api.preparePlPlusMenus();
                script.load(source, plOffset < 0 ? null : (interpreter, text) -> {
                    PlScriptCompatibility.install(interpreter, api, entry, moduleVersion);
                    return text.substring(plOffset);
                });
                script.call("onLoad", null, false, 2000, false);
                boolean reload;
                synchronized (this) {
                    if (!active()) return;
                    state = "RUNNING";
                    reload = reloadRequested;
                }
                status.accept(id, "RUNNING");
                if (reload) submitPlReload();
                PlDelayQueue currentDelays = plDelays;
                if (currentDelays != null) currentDelays.kick();
            } catch (Throwable failure) { fail(failure); }
        });
    }
    void requestPlReload() {
        boolean started;
        synchronized (this) {
            check();
            if (reloadRequested) return;
            reloadRequested = true;
            started = state.equals("RUNNING");
        }
        if (started) submitPlReload();
    }

    private void submitPlReload() {
        if (HostPluginRuntime.requestReload(this)) return;
        synchronized (this) { reloadRequested = false; }
        if (active()) feature.report(new RejectedExecutionException("Plugin reload inbox unavailable"));
    }

    void update(String next) { state = next; status.accept(id, next); }
    public void fail(Throwable failure) {
        feature.report(failure);
        update("SCRIPT_FAILED");
        close();
    }
    public synchronized Future<?> execute(Runnable work) {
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
    void plMessageMenu(PlMessageMenus.Selection selection) {
        if (!plCompatible || !active() || !state.equals("RUNNING")) return;
        synchronized (this) {
            if (!active() || plMenuDelivery != null) return;
            var delivery = new PlMenuDelivery(selection);
            plMenuDelivery = delivery;
            try { execute(delivery::read); }
            catch (RejectedExecutionException full) {
                plMenuDelivery = null;
                if (active()) feature.report(new RejectedExecutionException("PL message menu worker capacity"));
            }
        }
    }

    private final class PlMenuDelivery implements Runnable {
        private final PlMessageMenus.Selection selection;
        private t.mma.hooks.items.script.ScriptMessageBean value;
        PlMenuDelivery(PlMessageMenus.Selection selection) { this.selection = selection; }
        private boolean current() {
            return plMenuDelivery == this && selection.entry().active() && !Thread.currentThread().isInterrupted();
        }
        private void checkRead() {
            if (!current()) throw new RejectedExecutionException("PL message menu generation closed");
        }
        private void read() {
            boolean posted = false;
            try {
                checkRead();
                var result = api.data().plReadMenuMessage(selection, this::checkRead);
                synchronized (PluginOwner.this) {
                    if (result == null || !current()) return;
                    value = result;
                    posted = main.post(this);
                }
                if (!posted && current()) feature.report(new IllegalStateException("PL message menu main queue unavailable"));
            } catch (Exception | LinkageError failure) {
                if (current()) feature.report(new IllegalStateException("PL message menu read unavailable"));
            } finally {
                if (!posted) clear();
            }
        }
        @Override public void run() {
            try {
                t.mma.hooks.items.script.ScriptMessageBean result;
                synchronized (PluginOwner.this) { result = value; value = null; }
                if (result == null || !current() || !selection.reader().matches(selection.epoch())) return;
                BshMethod callback = selection.entry().callback;
                if (callback != null) plDialogCallback(callback, result);
            } catch (IllegalAccessException failure) {
                if (current()) feature.report(new IllegalStateException("PL message menu generation unavailable"));
            } finally { clear(); }
        }
        private void clear() {
            synchronized (PluginOwner.this) {
                value = null;
                if (plMenuDelivery == this) plMenuDelivery = null;
            }
        }
    }

    void plMessage(Map<String, String> snapshot) {
        if (!plCompatible || !active() || !state.equals("RUNNING")) return;
        try {
            execute(() -> {
                try {
                    HostScript current = script;
                    if (current != null) current.callPlMessage(snapshot);
                } catch (Exception failure) {
                    if (active()) feature.report(new ScriptFailure(failure));
                }
            });
        } catch (RejectedExecutionException full) {
            if (active()) feature.report(full);
        }
    }

    // Allocated only when a live PL owner with a handler consumes a confirmed database row.
    private PlStoredMessageTap.Recent storedMessages;
    private com.nice.mm.core.lifecycle.BudgetCache<PlStoredMessageTap.Recent, Boolean> storedMessageBudget;

    synchronized void plStoredInsert(PlStoredMessageTap tap, PlStoredMessageTap.Stamp stamp,
            com.nice.mm.core.lifecycle.BudgetCache<PlStoredMessageTap.Recent, Boolean> budget) {
        if (!plCompatible || !active() || !state.equals("RUNNING")) return;
        // Observation cannot consume the reserved upper half of the existing owner backlog.
        if (worker.getQueue().size() >= 8) { tap.reportDrop(feature); return; }
        try {
            execute(() -> {
                try {
                    HostScript current = script;
                    if (current != null) current.callPlStoredMessage(() -> {
                        long now = android.os.SystemClock.elapsedRealtime();
                        if (storedMessages != null && storedMessages.contains(stamp, now)) return null;
                        PlStoredMessageEvent value = api.data().plReadInsertedMessage(tap, stamp);
                        if (value == null) return null;
                        check();
                        if (storedMessages == null) {
                            var next = new PlStoredMessageTap.Recent();
                            budget.put(next, Boolean.TRUE, ScriptPluginSettings.STORED_MESSAGE_RECENT_BYTES);
                            storedMessageBudget = budget;
                            storedMessages = next;
                        }
                        storedMessages.record(stamp, now);
                        return value;
                    });
                } catch (Exception | LinkageError failure) {
                    if (active()) tap.reportReadFailure(feature);
                }
            });
        } catch (RejectedExecutionException full) {
            if (active()) feature.report(full);
        }
    }

    Object invoke(String callback, Object value, boolean argument, long millis) {
        try {
            HostScript current = script;
            return current == null ? null : current.call(callback, value, argument, millis, false);
        } catch (Throwable failure) { throw new ScriptFailure(failure); }
    }
    Object synchronous(String callback, Object value) {
        boolean previous = beginSynchronous();
        try { return invoke(callback, value, true, 8); }
        finally { endSynchronous(previous); }
    }

    private boolean beginSynchronous() {
        synchronized (this) { check(); synchronousCalls++; }
        boolean previous = synchronous.get();
        synchronous.set(true);
        return previous;
    }

    private void endSynchronous(boolean previous) {
        synchronous.set(previous);
        boolean retiring;
        synchronized (this) {
            synchronousCalls--;
            retiring = closing && synchronousCalls == 0;
            if (retiring) queueFinalCleanupIfIdle();
        }
        if (retiring) cleanupChanged();
    }

    void schedulePlDelay(long millis, Runnable action) throws Exception {
        if (action == null) return;
        check();
        HostScript current = script;
        if (current == null) throw new IllegalStateException("Plugin invocation required");
        BshMethod callback = current.captureDelay(action);
        RuntimeException failure;
        synchronized (this) {
            check();
            if (plDelays == null) plDelays = new PlDelayQueue(this, main);
            failure = plDelays.schedule(Math.max(0L, millis), callback);
        }
        if (failure != null && active()) feature.report(failure);
    }

    boolean tryRunPlDelay(Supplier<BshMethod> take, Runnable wake) throws Exception {
        boolean previous = beginSynchronous();
        try {
            HostScript current = script;
            return current == null || current.tryRunDelay(take, wake);
        } finally { endSynchronous(previous); }
    }
    BshMethod capturePlDialog(java.util.function.Consumer<?> callback, Class<?> argument) throws Exception {
        if (callback == null) return null;
        check();
        HostScript current = script;
        if (current == null) throw new IllegalStateException("Plugin invocation required");
        return current.captureDialog(callback, argument);
    }

    void plDialogCallback(BshMethod callback, Object value) {
        if (Looper.myLooper() != Looper.getMainLooper() || !active()) return;
        try {
            boolean previous = beginSynchronous();
            try {
                HostScript current = script;
                if (current != null) current.callPlDialog(callback, value);
            } finally { endSynchronous(previous); }
        } catch (Throwable failure) {
            if (active()) feature.report(new ScriptFailure(failure));
        }
    }

    BshMethod capturePlWorkerCallback(Object callback, String name, Class<?>... parameters) throws Exception {
        check();
        HostScript current = script;
        if (current == null || !plCompatible) throw new IllegalStateException("PL invocation required");
        return current.capturePlWorkerCallback(callback, name, parameters);
    }

    void enqueuePlHttp(int payload, Runnable request) {
        String rejection;
        synchronized (this) {
            if (!active()) return;
            if (payload > PL_HTTP_PAYLOAD_CAP - plHttpPayload) rejection = "PL HTTP payload capacity";
            else {
                plHttpPayload += payload;
                try {
                    execute(() -> {
                        try { request.run(); }
                        finally { synchronized (this) { plHttpPayload -= payload; } }
                    });
                    return;
                } catch (RejectedExecutionException full) {
                    plHttpPayload -= payload;
                    rejection = "PL HTTP worker capacity";
                }
            }
        }
        if (active()) feature.report(new RejectedExecutionException(rejection));
    }

    void plHttpCallback(BshMethod callback, Object... arguments) {
        plWorkerCallback("PL HTTP callback failed", callback, arguments);
    }

    void plWorkerCallback(String failureMessage, BshMethod callback, Object... arguments) {
        if (!active() || Thread.currentThread().isInterrupted()) return;
        try {
            requireEnteredWorker();
            HostScript current = script;
            if (current != null) current.callPlWorkerCallback(callback, arguments);
        } catch (Exception | bsh.ExecutionBudget.LimitExceeded failure) {
            if (active()) feature.report(new IllegalStateException(failureMessage));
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
            try { worker.execute(task); }
            catch (RejectedExecutionException full) { background.remove(token); throw full; }
        }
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
            PlMenuDelivery delivery = plMenuDelivery;
            if (delivery != null) {
                delivery.clear();
                main.removeCallbacks(delivery);
            }
            reloadRequested = false;
            if (plDelays != null) plDelays.close();
            // This Handler belongs exclusively to this owner's timers; one removal covers both APIs.
            if (!delayed.isEmpty() || plDelays != null) main.removeCallbacksAndMessages(null);
            plDelays = null;
            delayed.clear();
            for (FutureTask<Void> task : background.values()) task.cancel(true);
            background.clear();
            snapshot = new ArrayList<>(resources);
            queueFinalCleanupIfIdle();
        }
        api.closeResources();
        Collections.reverse(snapshot);
        for (AutoCloseable resource : snapshot) {
            try { release(resource); } catch (Exception failure) { feature.report(failure); }
        }
        cleanupChanged();
    }
    // Owner monitor held. A full business queue must never reject the terminal cleanup.
    private void queueFinalCleanupIfIdle() {
        if (finalQueued || synchronousCalls != 0) return;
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
                try {
                    if (storedMessageBudget != null) storedMessageBudget.remove(storedMessages);
                } catch (Exception failure) { feature.reportCleanup(failure); }
                finally { storedMessages = null; storedMessageBudget = null; }
                releasePlAudioOnExit();
                try { api.clear(); } catch (Throwable failure) { feature.report(failure); }
                unloaded = true;
            }
        });
        worker.shutdown();
    }

    private void releasePlAudioOnExit() {
        PlAacEncoder encoder = null;
        synchronized (this) {
            for (AutoCloseable resource : resources) {
                if (resource instanceof PlAacEncoder pending) { encoder = pending; break; }
            }
        }
        if (encoder != null) {
            try { release(encoder); }
            catch (Exception | LinkageError failure) { feature.reportCleanup(failure); }
        }
    }

    @Override public synchronized boolean cleanupComplete() {
        return closing && unloaded && workerFinished && resources.isEmpty() && api.cleanupComplete();
    }
    public Map<String, Object> runtimeStatus() {
        return Map.of("state", state, "active", active(), "queued", worker.getQueue().size(),
                "running", worker.getActiveCount(), "delayed", delayedCount(), "resources", resourceCount(),
                "cleanupComplete", cleanupComplete());
    }
    private synchronized int delayedCount() { return delayed.size() + (plDelays == null ? 0 : plDelays.size()); }
    private synchronized int resourceCount() { return resources.size(); }
    static final class ScriptFailure extends RuntimeException {
        private static final long serialVersionUID = 1L;
        ScriptFailure(Throwable cause) { super("Plugin callback failed", cause); }
    }
}