package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.content.*;
import android.os.*;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.plugin.PluginCatalog;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.RejectedExecutionException;

/** Generation-owned host adapter. Only bounded detached data crosses the process boundary. */
public final class HostPluginRuntime
        implements com.nice.mm.core.lifecycle.DeferredCleanup, ServiceConnection {
    /** Use the host Context's current Android user/volume, never owner-user storage.
     * Called on the installation/request worker; no fallback across profile boundaries. */
    static java.nio.file.Path directory(Application application) {
        java.io.File[] media = application.getExternalMediaDirs();
        if (media == null || media.length == 0 || media[0] == null)
            throw new IllegalStateException("Host media storage unavailable");
        return media[0].toPath().resolve("Nice").resolve("脚本插件");
    }
    private static volatile HostPluginRuntime current;
    static HostPluginRuntime current() { return current; }
    private volatile java.lang.ref.WeakReference<android.app.Activity> activity = new java.lang.ref.WeakReference<>(null);
    static android.app.Activity activity() { HostPluginRuntime runtime=current; return runtime==null || runtime.closed?null:runtime.activity.get(); }
    public void resumed(android.app.Activity page) { if(!closed) activity = new java.lang.ref.WeakReference<>(page); }
    private final PluginMenus menus;
    PluginMenus menus() { return menus; }
    private final Application application;
    private final FeatureContext feature;
    private final java.nio.file.Path directory;
    private final ArrayDeque<Runnable> queue = new ArrayDeque<>();
    private final LinkedHashMap<String, PluginCatalog.Entry> catalog = new LinkedHashMap<>();
    private final Map<String, String> states = new HashMap<>();
    private final Set<String> restart = new HashSet<>();
    private final Map<String, ResultReceiver> deletions = new HashMap<>();
    private final java.util.concurrent.atomic.AtomicReference<Watch> observer =
            new java.util.concurrent.atomic.AtomicReference<>();

    private final class Watch {
        final ResultReceiver reply;
        final String token;
        final IBinder client;
        final IBinder.DeathRecipient death;
        String lastSnapshot = ""; // Accessed only by the serial drainer.

        Watch(ResultReceiver reply, String token, IBinder client) {
            this.reply = reply;
            this.token = token;
            this.client = client;
            death = this::died;
        }

        private void died() {
            if (observer.compareAndSet(this, null)) unlink();
        }
        void unlink() { PluginProtocol.unlink(client, death); }
    }

    private void clearObserver(String token) {
        for (;;) {
            Watch previous = observer.get();
            if (previous == null || token != null && !previous.token.equals(token)) return;
            if (observer.compareAndSet(previous, null)) {
                previous.unlink();
                return;
            }
        }
    }

    private Watch observe(ResultReceiver reply, Bundle data) {
        String token = data.getString("watch", "");
        IBinder client = data.getBinder("client");
        if (closed || client == null || !PluginProtocol.validToken(token)) return null;
        Watch watch = new Watch(reply, token, client);
        Watch previous = observer.getAndSet(watch);
        if (previous != null) previous.unlink();
        try { client.linkToDeath(watch.death, 0); }
        catch (RemoteException dead) { observer.compareAndSet(watch, null); }
        // close/death can happen before linkToDeath returns; release a late registration too.
        if (closed) observer.compareAndSet(watch, null);
        if (observer.get() != watch) watch.unlink();
        return watch;
    }
    private boolean snapshotDirty;
    private volatile boolean deleteExpired;
    private final Runnable deleteTimeout = () -> {
        deleteExpired = true;
        enqueue(() -> {}); // A full queue already has a drainer that consumes the flag.
    };

    public static boolean installed() {
        HostPluginRuntime runtime = current;
        return runtime != null && !runtime.closed;
    }

    public static boolean attachmentsReleased() {
        HostPluginRuntime runtime = current;
        return runtime == null || runtime.cleanupComplete();
    }
    private final Map<String, PluginOwner> hosts = new ConcurrentHashMap<>();
    private final Map<String, String> tokens = new ConcurrentHashMap<>();
    private final Map<String, WorkerTrace> workers = new ConcurrentHashMap<>();

    private final class WorkerTrace {
        final String token;
        final IBinder binder;
        final IBinder.DeathRecipient died;

        WorkerTrace(String token, IBinder binder) {
            this.token = token;
            this.binder = binder;
            died =
                    () -> {
                        workers.remove(token, this);
                        if (closed) main.post(HostPluginRuntime.this::finishCleanup);
                        else { pendingWorkerDeaths.add(token); enqueue(() -> {}); }
                    };
        }
    }

    private final Set<String> pendingWorkerDeaths = ConcurrentHashMap.newKeySet();
    private volatile boolean connectionFailed;
    private Set<String> selected;
    private final java.util.concurrent.atomic.AtomicReference<Set<String>> pendingSelection =
            new java.util.concurrent.atomic.AtomicReference<>();
    private boolean draining, executing;
    private volatile boolean bound;
    private volatile boolean cleanupDone, remoteDrained;
    private boolean stoppingRemote, localCleaned;
    private volatile boolean closed;
    private volatile int running;
    private final ThreadLocal<Boolean> capturing = ThreadLocal.withInitial(() -> false);

    public boolean beginMessage() {
        if (capturing.get()) return false;
        capturing.set(true);
        return true;
    }

    public void endMessage() {
        capturing.remove();
    }

    private volatile Messenger broker;
    private IBinder.DeathRecipient death;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Messenger replies =
            new Messenger(
                    new Handler(
                            Looper.getMainLooper(),
                            message -> {
                                if (message.what == PluginProtocol.DRAINED && closed) {
                                    remoteDrained = true;
                                    finishCleanup();
                                    return true;
                                }
                                Bundle data = message.getData();
                                int what = message.what;
                                if (what == PluginProtocol.WORKER) trackWorker(data);
                                else if (!enqueue(() -> reply(what, data)) && !closed)
                                    connectionLost();
                                return true;
                            }));
    private final Runnable bindTimeout =
            () -> {
                if (!enqueue(() -> unavailable("CONNECTION_FAILED"))) connectionLost();
            };

    private void trackWorker(Bundle data) {
        String id = data.getString("id", ""), token = data.getString("token", "");
        IBinder binder = data.getBinder("worker");
        if (binder == null || !token.equals(tokens.get(id))) return;
        WorkerTrace trace = new WorkerTrace(token, binder);
        if (workers.putIfAbsent(token, trace) != null) return;
        try {
            binder.linkToDeath(trace.died, 0);
        } catch (RemoteException dead) {
            workers.remove(token, trace);
            return;
        }
        if (closed) {
            finishCleanup();
            return;
        }
        if (!enqueue(
                () -> {
                    if (closed || !token.equals(tokens.get(id))) return;
                    Bundle ready = new Bundle();
                    ready.putString("id", id);
                    ready.putString("token", token);
                    send(PluginProtocol.READY, ready);
                })) connectionLost();
    }

    private com.nice.mm.runtime.platform.FeatureUi ui;
    private String scanState = "READY";

    private HostPluginRuntime(
            FeatureContext feature, Application application, java.nio.file.Path directory) {
        this.feature = feature;
        this.application = application;
        this.directory = directory;
        menus = new PluginMenus(feature, application.getClassLoader());
        selected = ScriptPluginSettings.selected(feature.setting(ScriptPluginSettings.SELECTED));
    }

    public static HostPluginRuntime open(FeatureContext feature, Application application)
            throws Exception {
        return open(feature, application, directory(application));
    }

    static HostPluginRuntime open(
            FeatureContext feature, Application application, java.nio.file.Path directory)
            throws Exception {
        HostPluginRuntime runtime = new HostPluginRuntime(feature, application, directory);
        feature.own(runtime);
        runtime.ui = com.nice.mm.runtime.platform.FeatureUi.open(feature, application);
        if (current != null && !current.closed)
            throw new IllegalStateException("Plugin generation exists");
        current = runtime;
        if (!runtime.selected.isEmpty()) {
            runtime.scan();
            for (String id : new TreeSet<>(runtime.selected)) runtime.load(id);
        }
        return runtime;
    }

    public static void configure(Map<String, Object> configuration) {
        HostPluginRuntime runtime = current;
        if (runtime == null || runtime.closed) return;
        Set<String> next = ScriptPluginSettings.selected(
                (String) configuration.get(ScriptPluginSettings.SELECTED.id()));
        runtime.pendingSelection.set(next);
        runtime.enqueue(() -> {}); // Full inbox already has a drainer; the latest setting coalesces.
    }

    private void applySelection(Set<String> next) {
        if (next.equals(selected)) return;
        for (String id : selected) if (!next.contains(id)) stop(id, false);
        Set<String> previous = selected;
        selected = next;
        states.keySet().removeIf(id -> !next.contains(id) && !catalog.containsKey(id) && !occupied(id));
        scan();
        for (String id : new TreeSet<>(next)) if (!previous.contains(id)) {
            if (occupied(id)) restart.add(id);
            else load(id);
        }
    }

    @SuppressWarnings("deprecation")
    public static void request(Bundle data) {
        ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        HostPluginRuntime runtime = current;
        if (reply == null) return;
        if (runtime == null || runtime.closed) {
            Bundle result = new Bundle();
            result.putString("state", "DISABLED");
            reply.send(0, result);
            return;
        }
        int action = data.getInt("action");
        String id = data.getString("id", "");
        if (action < PluginProtocol.LIST
                || action > PluginProtocol.UNWATCH
                || !id.isEmpty() && !ScriptPluginSettings.validId(id)) {
            reply.send(1, null);
            return;
        }
        if (action == PluginProtocol.SHARE) { reply.send(1, null); return; }
        // Cancellation bypasses a congested inbox; LIST registers ownership before enqueueing.
        if (action == PluginProtocol.UNWATCH) {
            runtime.clearObserver(data.getString("watch", ""));
            reply.send(0, new Bundle());
            return;
        }
        Watch watch = action == PluginProtocol.LIST ? runtime.observe(reply, data) : null;
        if (!runtime.enqueue(
                () -> {
                    try {
                        if (action == PluginProtocol.LIST) {
                            runtime.scan();
                        } else if (action == PluginProtocol.DELETE) {
                            if (runtime.selected.contains(id)) { reply.send(1, null); return; }
                            if (!runtime.deletions.isEmpty()) { reply.send(2, null); return; }
                            runtime.deleteExpired = false;
                            runtime.deletions.put(id, reply);
                            runtime.stop(id, false);
                            runtime.main.postDelayed(runtime.deleteTimeout, 10000);
                            return;
                        } else if (action == PluginProtocol.START_SELECTED) {
                            runtime.scan();
                            for (String selected : runtime.selected) runtime.load(selected);
                        } else if (!runtime.selected.contains(id)) {
                            reply.send(1, null);
                            return;
                        } else if (action == PluginProtocol.RUN) {
                            runtime.scan();
                            runtime.load(id);
                        } else if (action == PluginProtocol.UNLOAD) runtime.stop(id, false);
                        else runtime.stop(id, true);
                        runtime.respondSnapshot(reply);
                    } catch (RuntimeException failure) {
                        if (watch != null && runtime.observer.compareAndSet(watch, null)) watch.unlink();
                        runtime.feature.report(failure);
                        reply.send(1, null);
                    }
                })) {
            if (watch != null && runtime.observer.compareAndSet(watch, null)) watch.unlink();
            reply.send(2, null);
        }
    }

    public boolean hasRunning() {
        return running > 0 && !closed && feature.isActive();
    }

    public void event(String callback, Map<String, String> event) {
        if (running == 0 || closed || !feature.isActive()) return;
        if (!enqueue(
                () -> {
                    for (var entry : states.entrySet())
                        if (entry.getValue().equals("RUNNING")) {
                            PluginOwner host = hosts.get(entry.getKey());
                            if (host != null) { host.event(callback, new HashMap<>(event)); continue; }
                            Bundle data = new Bundle();
                            data.putString("id", entry.getKey());
                            data.putString("token", tokens.get(entry.getKey()));
                            data.putString("callback", callback);
                            event.forEach(data::putString);
                            send(PluginProtocol.EVENT, data);
                        }
                })) enqueueOverflow();
    }

    private void enqueueOverflow() {
        feature.report(new RejectedExecutionException("Plugin inbox capacity"));
    }

    private boolean enqueue(Runnable work) {
        synchronized (queue) {
            if (closed || !feature.isActive() || queue.size() >= 32) return false;
            queue.addLast(work);
            if (draining) return true;
            draining = true;
        }
        try {
            feature.submit(this::drain);
            return true;
        } catch (RuntimeException failure) {
            synchronized (queue) {
                queue.clear();
                draining = false;
            }
            return false;
        }
    }

    private void drain() {
        synchronized (queue) {
            if (closed) {
                draining = false;
                return;
            }
            executing = true;
        }
        for (; ; ) {
            Set<String> next = pendingSelection.getAndSet(null);
            if (next != null && !closed) try { applySelection(next); }
            catch (RuntimeException failure) { feature.report(failure); }
            if (deleteExpired && !closed) {
                deleteExpired = false;
                for (ResultReceiver reply : deletions.values()) reply.send(3, null);
                deletions.clear();
            }
            if(connectionFailed && !closed) {connectionFailed=false;unavailable("CONNECTION_FAILED");}
            if(!closed) for(String token:pendingWorkerDeaths) if(pendingWorkerDeaths.remove(token)) workerExited(token);
            Runnable work;
            boolean terminal;
            synchronized (queue) {
                work = closed || !feature.isActive() ? null : queue.pollFirst();
                if (work == null) {
                    executing = false;
                    draining = false;
                }
                terminal = closed;
            }
            if (work == null) {
                if (terminal) cleanup();
                return;
            }
            try {
                work.run();
                finishDeletions();
                publishSnapshot();
            } catch (RuntimeException failure) {
                feature.report(failure);
            }
        }
    }

    private void scan() {
        snapshotDirty = true;
        try {
            List<PluginCatalog.Entry> entries = PluginCatalog.scan(directory);
            catalog.clear();
            for (var entry : entries) catalog.put(entry.id(), entry);
            states.keySet()
                    .removeIf(
                            id ->
                                    !selected.contains(id)
                                            && !catalog.containsKey(id)
                                            && !occupied(id));
            scanState = "READY";
            for (String id : new ArrayList<>(states.keySet()))
                if (!catalog.containsKey(id)) stop(id, false);
        } catch (java.io.IOException | RuntimeException failure) {
            scanState = "DIRECTORY_FAILED";
            feature.report(failure);
        }
    }

    private boolean active(String state) {
        return "STARTING".equals(state) || "RUNNING".equals(state) || "STOPPING".equals(state);
    }

    private boolean occupied(String id) {
        PluginOwner host = hosts.get(id);
        return host != null && !host.cleanupComplete() || active(states.get(id))
                || workers.containsKey(tokens.getOrDefault(id, ""));
    }

    private void load(String id) {
        snapshotDirty = true;
        if (!selected.contains(id) || deletions.containsKey(id) || !scanState.equals("READY")) return;
        PluginCatalog.Entry entry = catalog.get(id);
        if (entry == null) {
            states.put(id, "MISSING");
            return;
        }
        if (occupied(id)) return;
        long count = states.keySet().stream().filter(this::occupied).count();
        if (count >= ScriptPluginSettings.MAX_RUNNING) {
            states.put(id, "CAPACITY");
            return;
        }
        PluginOwner oldHost = hosts.get(id);
        if (oldHost != null) {
            oldHost.close();
            if (!oldHost.cleanupComplete()) { states.put(id, "STOPPING"); return; }
            hosts.remove(id, oldHost);
        }
        if (entry.runtime().equals("host")) {
            PluginOwner host = new PluginOwner(feature, application, id, directory.resolve(id),
                    (plugin, state) -> {
                        if (closed) { finishCleanup(); return; }
                        enqueue(() -> {
                            snapshotDirty = true;
                            states.put(plugin, state);
                            running = (int) states.values().stream().filter("RUNNING"::equals).count();
                            if (!occupied(plugin) && restart.remove(plugin)) { scan(); load(plugin); }
                        });
                    });
            hosts.put(id, host);
            states.put(id, "STARTING");
            host.start(entry.source());
            return;
        }
        tokens.put(id, UUID.randomUUID().toString());
        states.put(id, "STARTING");
        if (broker != null) sendLoad(entry);
        else bind();
    }

    private void bind() {
        if (bound || closed) return;
        remoteDrained=false;
        try {
            bound =
                    application.bindService(
                            new Intent().setClassName("com.nice.mm", PluginProtocol.BROKER),
                            this,
                            Context.BIND_AUTO_CREATE);
            if (bound) main.postDelayed(bindTimeout, 5000);
            else unavailable("CONNECTION_FAILED");
        } catch (RuntimeException failure) {
            unavailable("CONNECTION_FAILED");
            feature.report(failure);
        }
    }

    @Override
    public void onServiceConnected(ComponentName name, IBinder binder) {
        main.removeCallbacks(bindTimeout);
        if (closed || !bound) {
            if (closed) {
                remoteDrained = true;
                finishCleanup();
            }
            return;
        }
        if (!enqueue(
                () -> {
                    broker = new Messenger(binder);
                    death = this::connectionLost;
                    try {
                        binder.linkToDeath(death, 0);
                    } catch (RemoteException failure) {
                        connectionLost();
                        return;
                    }
                    for (var entry : catalog.values())
                        if (states.getOrDefault(entry.id(), "").equals("STARTING") && !entry.runtime().equals("host")) sendLoad(entry);
                })) connectionLost();
    }

    @Override
    public void onServiceDisconnected(ComponentName name) {
        connectionLost();
    }

    @Override
    public void onBindingDied(ComponentName name) {
        connectionLost();
    }

    @Override
    public void onNullBinding(ComponentName name) {
        connectionLost();
    }

    private void sendLoad(PluginCatalog.Entry entry) {
        Bundle data = new Bundle();
        data.putString("id", entry.id());
        data.putString("token", tokens.get(entry.id()));
        data.putString("source", entry.source());
        send(PluginProtocol.LOAD, data);
    }

    private void send(int what, Bundle data) {
        Messenger target = broker;
        if (target == null) return;
        try {
            Message message = Message.obtain(null, what);
            message.replyTo = replies;
            message.setData(data);
            target.send(message);
        } catch (RemoteException failure) {
            connectionLost();
        }
    }

    private void stop(String id, boolean reload) {
        snapshotDirty = true;
        if (reload) restart.add(id);
        else restart.remove(id);
        if (!occupied(id)) {
            if (reload) {
                scan();
                load(id);
            }
            return;
        }
        states.put(id, "STOPPING");
        PluginOwner host = hosts.get(id);
        if (host != null) {
            host.close();
            if (host.cleanupComplete()) {
                hosts.remove(id, host);
                states.put(id, "STOPPED");
                if (restart.remove(id)) { scan(); load(id); }
            }
            running = (int) states.values().stream().filter("RUNNING"::equals).count();
            return;
        }
        running = (int) states.values().stream().filter("RUNNING"::equals).count();
        Bundle data = new Bundle();
        data.putString("id", id);
        data.putString("token", tokens.get(id));
        send(PluginProtocol.STOP, data);
        if (broker == null) {
            states.put(id, "STOPPED");
            restart.remove(id);
        }
    }

    private void reply(int what, Bundle data) {
        String id = data.getString("id", "");
        if (!states.containsKey(id) || !data.getString("token", "").equals(tokens.get(id))) return;
        if (what == PluginProtocol.STATUS) {
            String state = data.getString("state", "FAILED");
            if (!Set.of(
                            "STARTING",
                            "RUNNING",
                            "STOPPING",
                            "STOPPED",
                            "TIMEOUT",
                            "FAILED",
                            "OVERLOADED",
                            "CAPACITY",
                            "EXITED",
                            "CLOSED")
                    .contains(state)) return;
            String before = states.get(id);
            if (!active(before) && (state.equals("RUNNING") || state.equals("STARTING"))) return;
            if (before.equals("STOPPING") && (state.equals("RUNNING") || state.equals("STARTING")))
                return;
            snapshotDirty = true;
            states.put(id, state);
            running = (int) states.values().stream().filter("RUNNING"::equals).count();
            maybeRestart(tokens.get(id));
        } else if (what == PluginProtocol.TOAST
                && (states.get(id).equals("RUNNING") || states.get(id).equals("STARTING"))) {
            String text = data.getString("text", "");
            if (text.length() <= 200) ui.notice(text);
        }
    }

    private void maybeRestart(String token) {
        for (String id : new ArrayList<>(restart)) {
            if (!Objects.equals(token, tokens.get(id)) || occupied(id)) continue;
            restart.remove(id);
            scan();
            load(id);
        }
    }

    private void finishDeletions() {
        if (deletions.isEmpty()) return;
        var iterator = deletions.entrySet().iterator();
        while (iterator.hasNext()) {
            var deletion = iterator.next();
            String id = deletion.getKey();
            if (selected.contains(id)) {
                deletion.getValue().send(1, null);
                iterator.remove();
                main.removeCallbacks(deleteTimeout);
                continue;
            }
            if (occupied(id)) continue;
            ResultReceiver reply = deletion.getValue();
            iterator.remove();
            main.removeCallbacks(deleteTimeout);
            try {
                com.nice.mm.core.plugin.PluginArchive.delete(directory, id);
                hosts.remove(id);
                tokens.remove(id);
                states.remove(id);
                catalog.remove(id);
                scan();
                reply.send(0, snapshot());
            } catch (java.io.IOException | RuntimeException failure) {
                feature.report(failure);
                reply.send(4, null);
            }
        }
    }

    private void publishSnapshot() {
        Watch watch = observer.get();
        if (watch == null || closed || !snapshotDirty) return;
        snapshotDirty = false;
        Bundle snapshot = snapshot();
        String next = snapshotKey(snapshot);
        if (!next.equals(watch.lastSnapshot) && observer.get() == watch && !closed) {
            watch.lastSnapshot = next;
            watch.reply.send(0, snapshot);
        }
    }

    private void respondSnapshot(ResultReceiver reply) {
        Bundle snapshot = snapshot();
        Watch watch = observer.get();
        if (watch != null && watch.reply == reply) watch.lastSnapshot = snapshotKey(snapshot);
        reply.send(0, snapshot);
    }

    private String snapshotKey(Bundle snapshot) {
        @SuppressWarnings("deprecation")
        ArrayList<Bundle> entries = snapshot.getParcelableArrayList("plugins");
        StringBuilder key = new StringBuilder(scanState);
        if (entries != null) for (Bundle entry : entries)
            for (String field : List.of("id", "name", "version", "author", "description", "state")) {
                String value = entry.getString(field, "");
                key.append(value.length()).append(':').append(value);
            }
        return key.toString();
    }

    private Bundle snapshot() {
        Bundle result = new Bundle();
        result.putString("state", scanState);
        result.putString("directory", directory.toString());
        ArrayList<Bundle> plugins = new ArrayList<>();
        for (var entry : catalog.values()) {
            Bundle item = new Bundle();
            item.putString("id", entry.id());
            item.putString("name", entry.name());
            item.putString("version", entry.version());
            item.putString("author", entry.author());
            item.putString("description", entry.description());
            item.putString("state", states.getOrDefault(entry.id(), "STOPPED"));
            plugins.add(item);
        }
        // Selection belongs to configuration, so a missing attachment remains visible/removable.
        for (String id : new TreeSet<>(selected)) {
            if (catalog.containsKey(id)) continue;
            Bundle item = new Bundle();
            item.putString("id", id);
            item.putString("name", id);
            item.putString("state", states.getOrDefault(id, "MISSING"));
            plugins.add(item);
        }
        result.putParcelableArrayList("plugins", plugins);
        return result;
    }

    private void workerExited(String token) {
        snapshotDirty = true;
        for(var entry:tokens.entrySet()) {
            if(!entry.getValue().equals(token) || hosts.containsKey(entry.getKey()))continue;
            String id=entry.getKey(),previous=states.get(id);
            if(active(previous))states.put(id,"STOPPING".equals(previous)?"STOPPED":"EXITED");
        }
        running=(int)states.values().stream().filter("RUNNING"::equals).count();
        maybeRestart(token);
    }

    private void connectionLost() {
        remoteDrained = true;
        if (closed) {finishCleanup();return;}
        // The broker owns only isolated slots. A failed IPC session cannot stop host plugins.
        connectionFailed=true;
        // A full inbox already has an active drainer, which consumes the flag before more work.
        if(!enqueue(() -> {}))enqueueOverflow();
    }

    private void unavailable(String state) {
        snapshotDirty = true;
        for (var entry : states.entrySet()) {
            if(hosts.containsKey(entry.getKey()))continue;
            if(active(entry.getValue()))entry.setValue(workers.containsKey(tokens.getOrDefault(entry.getKey(),""))?"STOPPING":state);
            restart.remove(entry.getKey());
        }
        running=(int)states.values().stream().filter("RUNNING"::equals).count();
        unbind();
    }

    private void unbind() {
        main.removeCallbacks(bindTimeout);
        Messenger previous = broker;
        broker = null;
        if (previous != null) PluginProtocol.unlink(previous.getBinder(), death);
        death = null;
        if (bound) {
            try {
                application.unbindService(this);
                bound = false;
            } catch (IllegalArgumentException alreadyUnbound) {
                bound = false;
            }
        }
    }

    @Override
    public void close() {
        boolean now;
        synchronized (queue) {
            closed = true;
            running = 0;
            queue.clear();
            pendingSelection.set(null);
            now = !executing;
        }
        clearObserver(null);
        if (now) cleanup();
    }

    private synchronized void cleanup() {
        if (cleanupDone) return;
        for (ResultReceiver reply : deletions.values()) reply.send(3, null);
        deletions.clear();
        main.removeCallbacks(deleteTimeout);
        for (PluginOwner host : hosts.values()) host.close();
        try { menus.close(); } catch (Exception failure) { feature.report(failure); return; }
        activity.clear();
        if (!localCleaned) {
            catalog.clear();
            states.clear();
            restart.clear();
            localCleaned = true;
            main.removeCallbacks(bindTimeout);
        }
        if (broker == null) {
            remoteDrained = true;
            finishCleanup();
            return;
        }
        if (!stoppingRemote || !remoteDrained) {
            stoppingRemote = true;
            send(PluginProtocol.STOP, new Bundle());
        }
        finishCleanup();
    }

    private synchronized void finishCleanup() {
        if (!closed || !localCleaned || !remoteDrained || !workers.isEmpty() || cleanupDone) return;
        for (PluginOwner host : hosts.values()) if (!host.cleanupComplete()) return;
        hosts.clear();
        unbind();
        tokens.clear();
        pendingWorkerDeaths.clear();
        if (current == this) current = null;
        cleanupDone = true;
    }

    @Override
    public boolean cleanupComplete() {
        return cleanupDone;
    }
}
