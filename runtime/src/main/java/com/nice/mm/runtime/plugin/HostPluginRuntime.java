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
    public void resumed(android.app.Activity page) {
        if (closed) return;
        activity = new java.lang.ref.WeakReference<>(page);
        if ((roomHistoryWaiting || plRoomHistory != null) && roomEpochCheck.compareAndSet(false, true))
            signalRoomHistoryCheck(); // One coalesced check on a real resume, never a timer.
        SettingsLaunch launch = settingsLaunch.get();
        if (launch == null || !launch.posted.compareAndSet(false, true)) return;
        if (launch.expired()) { settingsLaunch.compareAndSet(launch, null); return; }
        if (!ui.post(() -> dispatchSettings(launch))) {
            settingsLaunch.compareAndSet(launch, null);
            feature.report(new RejectedExecutionException("Plugin settings UI capacity"));
        }
    }

    private static final class SettingsLaunch {
        final PluginOwner owner;
        final long expires = SystemClock.elapsedRealtime() + 5000L;
        final java.util.concurrent.atomic.AtomicBoolean posted = new java.util.concurrent.atomic.AtomicBoolean();
        SettingsLaunch(PluginOwner owner) { this.owner = owner; }
        boolean expired() { return SystemClock.elapsedRealtime() >= expires; }
    }
    private final java.util.concurrent.atomic.AtomicReference<SettingsLaunch> settingsLaunch =
            new java.util.concurrent.atomic.AtomicReference<>();

    private int prepareSettings(String id) {
        PluginOwner host = hosts.get(id);
        if (host == null || !host.canOpenPlSettings()) return PluginProtocol.SETTINGS_UNAVAILABLE;
        synchronized (queue) {
            if (closed || !host.canOpenPlSettings()) return PluginProtocol.SETTINGS_UNAVAILABLE;
            SettingsLaunch pending = settingsLaunch.get();
            if (pending != null && !pending.expired()) return 2;
            settingsLaunch.set(new SettingsLaunch(host));
        }
        return 0; // Accepted for the next WeChat resume, not proof a dialog is visible.
    }

    private void dispatchSettings(SettingsLaunch launch) {
        try {
            android.app.Activity page = activity.get();
            if (closed || settingsLaunch.get() != launch || launch.expired() || page == null
                    || page != ui.activity() || page.isFinishing() || page.isDestroyed()
                    || hosts.get(launch.owner.id) != launch.owner
                    || !launch.owner.canOpenPlSettings()) return;
            if (!launch.owner.openPlSettings() && launch.owner.active())
                ui.notice("插件设置未能打开，请重新进入 Nice 后重试。");
        } finally { settingsLaunch.compareAndSet(launch, null); }
    }
    private final PluginMenus menus;
    private final PlPlusMenus plusMenus;
    private final java.util.concurrent.atomic.AtomicBoolean plusMenuIdle = new java.util.concurrent.atomic.AtomicBoolean();
    private final java.util.concurrent.atomic.AtomicBoolean messageMenuIdle = new java.util.concurrent.atomic.AtomicBoolean();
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
    private record IsolatedStart(String token, String source) {}
    // Drainer-confined; only STARTING isolated slots awaiting the existing broker bind.
    private final Map<String, IsolatedStart> pendingIsolated = new LinkedHashMap<>();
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
    // Mailbox-confined: read the installed Nice package once, only for an opted-in host script.
    private String plModuleVersion;
    private volatile List<PluginOwner> plMessageOwners = List.of();
    private volatile boolean plStoredInsertsEnabled;
    private volatile PlStoredMessageTap plStoredInserts;
    // Confined to the mailbox; cleanup is admitted only after the mailbox exits.
    private AutoCloseable plStoredLease;
    private boolean plStoredAttempted;
    private com.nice.mm.core.lifecycle.BudgetCache<PlStoredMessageTap.Recent, Boolean> plStoredBudget;
    private final boolean nativeRoomHistory;
    private volatile PlRoomHistory plRoomHistory;
    private com.nice.mm.core.lifecycle.BudgetCache<String, PlRoomHistory.Room> roomHistoryCache;
    private volatile boolean roomHistoryWaiting;
    private final java.util.concurrent.atomic.AtomicBoolean roomEpochCheck = new java.util.concurrent.atomic.AtomicBoolean();

    private void prepareRoomHistory() {
        if (!nativeRoomHistory || closed || !feature.isActive()) return;
        if (plRoomHistory != null) {
            try { plRoomHistory.checkEpoch(); return; }
            catch (Exception | LinkageError expired) { if (!retireRoomHistory()) return; }
        }
        roomHistoryWaiting = false;
        com.nice.mm.runtime.host.HostDirectory opened = null;
        try {
            if (roomHistoryCache == null) roomHistoryCache = feature.cache(this);
            opened = com.nice.mm.runtime.host.HostLocators.directory(com.nice.mm.runtime.host.HostEnvironment.capture(application));
            var next = new PlRoomHistory(feature, opened, roomHistoryCache, work -> enqueue(work, 24), this::signalRoomHistoryCheck);
            plRoomHistory = next; // Retain cleanup ownership before any subscription can fail.
            opened = null;
            next.start(application.getClassLoader());
            reconcileStoredInserts(true);
            next.warm();
        } catch (com.nice.mm.core.host.HostNotReadyException notReady) {
            roomHistoryWaiting = true;
            retireRoomHistory();
        } catch (Exception | LinkageError unavailable) {
            if (!closed && feature.isActive()) feature.report(new IllegalStateException("PL room history initialization unavailable"));
            retireRoomHistory();
        } finally {
            if (opened != null) opened.close();
        }
    }

    private void signalRoomHistoryCheck() {
        // At capacity an existing drainer will observe the flag; never retire native resources in a hook.
        hostUpdates.set(true);
        enqueue(() -> {});
    }

    private boolean retireRoomHistory() {
        var previous = plRoomHistory;
        if (previous == null) return true;
        previous.close();
        if (!previous.cleanupComplete()) return false;
        plRoomHistory = null;
        return true;
    }

    static PlRoomHistory.Lookup roomHistory(PluginOwner owner, Object database, String account, String room) {
        HostPluginRuntime runtime = current;
        var epoch = runtime != null && !runtime.closed && owner.feature == runtime.feature
                && owner.plCompatible() && runtime.hosts.get(owner.id) == owner ? runtime.plRoomHistory : null;
        return new PlRoomHistory.Lookup(epoch, database, account, room);
    }

    public void enablePlStoredInserts() {
        plStoredInsertsEnabled = true;
        hostUpdates.set(true);
        enqueue(() -> {});
    }

    private void reconcileStoredInserts(boolean listeners) {
        if (!listeners) {
            plStoredInserts = null; // Invalidate late callbacks before releasing the lease.
            plStoredAttempted = false;
            releaseStoredLease();
            return;
        }
        if (closed || !feature.isActive() || plStoredInserts != null || plStoredAttempted) return;
        // An idle release debt must be cleared before a replacement can claim the target.
        if (!releaseStoredLease()) return;
        plStoredAttempted = true;
        try {
            if (plStoredBudget == null) plStoredBudget = feature.cache(this);
            var next = new PlStoredMessageTap(application.getClassLoader(), feature.hostProfile());
            plStoredLease = feature.successfulObservation(next.target(), call -> storedInsert(next, call));
            if (!closed) plStoredInserts = next;
        } catch (Exception | LinkageError unavailable) {
            feature.report(new IllegalStateException("PL message observer unavailable", unavailable));
        }
    }

    private boolean releaseStoredLease() {
        AutoCloseable lease = plStoredLease;
        if (lease == null) return true;
        try {
            lease.close();
            if (lease instanceof com.nice.mm.core.lifecycle.DeferredCleanup deferred
                    && !deferred.cleanupComplete()) return false;
            plStoredLease = null;
            return true;
        } catch (Exception | LinkageError failure) {
            feature.reportCleanup(new IllegalStateException("PL message observer release failed"));
            return false;
        }
    }

    private void storedInsert(PlStoredMessageTap tap, com.nice.mm.core.feature.FeatureInvocation call) {
        var destinations = plStoredInsertsEnabled ? plMessageOwners : List.<PluginOwner>of();
        var history = plRoomHistory;
        boolean supplement = tap.canSupplementRoomNames() && history != null && history.enabled();
        if (closed || tap != plStoredInserts || destinations.isEmpty() && !supplement) return;
        PlStoredMessageTap.Stamp stamp;
        try { stamp = tap.capture(call, supplement, destinations.isEmpty()); }
        catch (IllegalAccessException impossible) {
            tap.reportReadFailure(feature);
            return;
        }
        if (stamp == null) return;
        boolean join = supplement && PlRoomJoinNames.systemType(stamp.type())
                && com.nice.mm.runtime.host.HostDirectory.isScriptChatroom(stamp.talker());
        if (!enqueue(() -> {
            if (tap != plStoredInserts || closed) return;
            if (join && history == plRoomHistory) history.join(tap, stamp);
            for (PluginOwner owner : destinations)
                if (hosts.get(owner.id) == owner && owner.active()) owner.plStoredInsert(tap, stamp, plStoredBudget);
        }, 8) && !closed && tap == plStoredInserts) {
            if (join) history.fault();
            if (!destinations.isEmpty()) tap.reportDrop(feature);
        }
    }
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
        if (binder == null) return;
        WorkerTrace trace;
        synchronized (queue) {
            if (!token.equals(tokens.get(id))) return;
            trace = new WorkerTrace(token, binder);
            if (workers.putIfAbsent(token, trace) != null) return;
        }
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
            FeatureContext feature, Application application, java.nio.file.Path directory, boolean nativeRoomHistory) {
        this.feature = feature;
        this.nativeRoomHistory = nativeRoomHistory;
        this.application = application;
        this.directory = directory;
        menus = new PluginMenus(feature, application.getClassLoader(), this::messageMenusChanged);
        plusMenus = new PlPlusMenus(feature, application.getClassLoader(), main, this::plusMenusChanged);
        selected = ScriptPluginSettings.selected(feature.setting(ScriptPluginSettings.SELECTED));
    }

    public static HostPluginRuntime open(FeatureContext feature, Application application)
            throws Exception {
        return open(feature, application, directory(application), true);
    }

    static HostPluginRuntime open(
            FeatureContext feature, Application application, java.nio.file.Path directory)
            throws Exception {
        return open(feature, application, directory, false);
    }

    static HostPluginRuntime open(FeatureContext feature, Application application, java.nio.file.Path directory,
            boolean nativeRoomHistory) throws Exception {
        HostPluginRuntime runtime = new HostPluginRuntime(feature, application, directory, nativeRoomHistory);
        feature.own(runtime);
        runtime.ui = com.nice.mm.runtime.platform.FeatureUi.open(feature, application);
        if (current != null && !current.closed)
            throw new IllegalStateException("Plugin generation exists");
        current = runtime;
        if (!runtime.selected.isEmpty() && !runtime.enqueue(() -> {
            runtime.scan();
            for (String id : new TreeSet<>(runtime.selected)) runtime.load(id);
        })) throw new RejectedExecutionException("Plugin initial inbox unavailable");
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
        int action = data.getInt("action");
        if (runtime == null || runtime.closed) {
            if (action == PluginProtocol.OPEN_SETTINGS) { reply.send(PluginProtocol.SETTINGS_UNAVAILABLE, null); return; }
            Bundle result = new Bundle();
            result.putString("state", "DISABLED");
            reply.send(0, result);
            return;
        }
        String id = data.getString("id", "");
        if (action < PluginProtocol.LIST
                || action > PluginProtocol.OPEN_SETTINGS
                || !id.isEmpty() && !ScriptPluginSettings.validId(id)
                || action == PluginProtocol.OPEN_SETTINGS && id.isEmpty()) {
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
                        } else if (action == PluginProtocol.OPEN_SETTINGS) {
                            int accepted = runtime.selected.contains(id) ? runtime.prepareSettings(id) : PluginProtocol.SETTINGS_UNAVAILABLE;
                            reply.send(accepted, accepted == 0 ? new Bundle() : null);
                            return;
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
        boolean message = "onHandleMsg".equals(callback);
        // Capture the published generations before the mailbox can process a reload.
        // Once the stored-row adapter is selected, a PB snapshot cannot stand in for a DB event.
        var recipients = message && !plStoredInsertsEnabled ? plMessageOwners : List.<PluginOwner>of();
        if (!enqueue(
                () -> {
                    for (PluginOwner recipient : recipients)
                        if (hosts.get(recipient.id) == recipient && recipient.active())
                            recipient.plMessage(new HashMap<>(event));
                    for (var entry : states.entrySet())
                        if (entry.getValue().equals("RUNNING")) {
                            PluginOwner host = hosts.get(entry.getKey());
                            if (host != null) {
                                if (!message || !host.plCompatible()) host.event(callback, new HashMap<>(event));
                                continue;
                            }
                            Bundle data = new Bundle();
                            data.putString("id", entry.getKey());
                            data.putString("token", tokens.get(entry.getKey()));
                            data.putString("callback", callback);
                            event.forEach(data::putString);
                            send(PluginProtocol.EVENT, data);
                        }
                })) enqueueOverflow();
    }

    static boolean requestReload(PluginOwner owner) {
        HostPluginRuntime runtime = current;
        if (runtime == null || !owner.active() || runtime.hosts.get(owner.id) != owner) return false;
        return runtime.enqueue(() -> {
            if (!runtime.closed && owner.active() && runtime.hosts.get(owner.id) == owner
                    && runtime.selected.contains(owner.id)) runtime.stop(owner.id, true);
        });
    }

    PlPlusMenus.Owner openPlusMenuOwner(PluginOwner owner) {
        if (closed || current != this || owner.feature != feature || !owner.plCompatible() || !owner.active())
            throw new IllegalStateException("PL plus-menu runtime unavailable");
        return plusMenus.new Owner(owner);
    }
    private void plusMenusChanged() {
        if (!plusMenus.idle()) return;
        if (closed || !feature.isActive()) {
            plusMenus.releaseIdle();
            finishCleanup();
        } else if (plusMenuIdle.compareAndSet(false, true) && !enqueue(() -> { })) enqueueOverflow();
    }
    private void messageMenusChanged() {
        if (!closed && feature.isActive() && messageMenuIdle.compareAndSet(false, true) && !enqueue(() -> { }))
            enqueueOverflow();
    }
    private final java.util.concurrent.atomic.AtomicBoolean hostUpdates = new java.util.concurrent.atomic.AtomicBoolean();

    private void hostChanged(String id, String ignored) {
        if (closed) { finishCleanup(); return; }
        if (!hosts.containsKey(id)) return;
        // Latest owner state is the authoritative value. A full inbox already has a drainer;
        // dropping a wake must not lose readiness or the only terminal exit for a reload.
        hostUpdates.set(true);
        enqueue(() -> {});
    }

    private void syncHosts() {
        if (!hostUpdates.getAndSet(false)) return;
        snapshotDirty = true;
        ArrayList<PluginOwner> compatible = null;
        for (PluginOwner host : hosts.values()) {
            if (host.cleanupComplete()) {
                hosts.remove(host.id, host);
                states.put(host.id, host.state().equals("SCRIPT_FAILED") ? "SCRIPT_FAILED" : "STOPPED");
                if (restart.remove(host.id)) { scan(); load(host.id); }
            } else if (!"STOPPING".equals(states.get(host.id))) {
                String state = host.state();
                states.put(host.id, state);
                if ("RUNNING".equals(state) && host.plCompatible() && host.active()
                        && (!plStoredInsertsEnabled || host.wantsStoredMessages())) {
                    if (compatible == null) compatible = new ArrayList<>(4);
                    compatible.add(host);
                }
            }
        }
        var recipients = compatible == null ? List.<PluginOwner>of() : List.copyOf(compatible);
        // A new stored-message consumer is a new admission event even when room
        // history keeps the observer requested. Do not retry on ordinary mailbox wakes.
        if (plStoredInsertsEnabled && plStoredAttempted && plStoredInserts == null) {
            for (PluginOwner owner : recipients) {
                if (!plMessageOwners.contains(owner)) {
                    plStoredAttempted = false;
                    break;
                }
            }
        }
        int count = (int) states.values().stream().filter("RUNNING"::equals).count();
        boolean recheck = roomEpochCheck.getAndSet(false);
        boolean roomUsers = hosts.values().stream().anyMatch(owner -> owner.plCompatible() && owner.active());
        if (!roomUsers) { roomHistoryWaiting = false; retireRoomHistory(); }
        else if (roomHistoryWaiting || recheck && plRoomHistory != null && plRoomHistory.enabled()) prepareRoomHistory();
        else if (plRoomHistory != null && !plRoomHistory.enabled()) retireRoomHistory();
        var history = plRoomHistory;
        reconcileStoredInserts(plStoredInsertsEnabled && !recipients.isEmpty() || history != null && history.enabled());
        synchronized (queue) {
            if (closed) return;
            plMessageOwners = recipients;
            running = count;
        }
    }

    private void enqueueOverflow() {
        feature.report(new RejectedExecutionException("Plugin inbox capacity"));
    }

    private boolean enqueue(Runnable work) { return enqueue(work, 32); }

    private boolean enqueue(Runnable work, int limit) {
        synchronized (queue) {
            if (closed || !feature.isActive() || queue.size() >= limit) return false;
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
            if (plusMenuIdle.getAndSet(false)) plusMenus.releaseIdle();
            if (messageMenuIdle.getAndSet(false)) menus.releaseIdle();
            if (!closed) try { syncHosts(); }
            catch (RuntimeException failure) { feature.report(failure); }
            if (!closed && !pendingWorkerDeaths.isEmpty()) {
                for (String token : pendingWorkerDeaths) {
                    if (pendingWorkerDeaths.remove(token)) workerExited(token);
                }
            }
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

    private String plModuleVersion() {
        if (plModuleVersion != null) return plModuleVersion;
        String version = "";
        try {
            var info = application.getPackageManager().getPackageArchiveInfo(feature.moduleApkPath(), 0);
            if (info != null && "com.nice.mm".equals(info.packageName)
                    && info.versionName != null && info.versionName.length() <= 128) version = info.versionName;
        } catch (RuntimeException unavailable) { /* No usable metadata for this runtime. */ }
        plModuleVersion = version;
        return version;
    }

    private void load(String id) {
        snapshotDirty = true;
        if (closed || !feature.isActive() || !selected.contains(id) || deletions.containsKey(id) || !scanState.equals("READY")) return;
        PluginCatalog.Entry entry = catalog.get(id);
        if (entry == null) {
            states.put(id, "MISSING");
            return;
        }
        if (occupied(id)) return;
        if (entry.plModeUnsupported()) return; // Reported from the catalog, not retained after repair.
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
            boolean pl = PluginCatalog.plBodyOffset(entry.source()) >= 0;
            if (pl) prepareRoomHistory();
            String moduleVersion = entry.updateTime() != null && pl ? plModuleVersion() : "";
            synchronized (queue) {
                if (closed || !feature.isActive()) return;
                // A tracked old isolated worker keeps ownership of the ID until its actual exit.
                if (occupied(id)) { restart.add(id); return; }
                tokens.remove(id);
            }
            PluginOwner host = new PluginOwner(feature, application, id, directory.resolve(id),
                    this::hostChanged);
            hosts.put(id, host);
            states.put(id, "STARTING");
            host.start(entry, moduleVersion);
            return;
        }
        String token = UUID.randomUUID().toString();
        tokens.put(id, token);
        states.put(id, "STARTING");
        if (broker != null) sendLoad(id, token, entry.source());
        else {
            pendingIsolated.put(id, new IsolatedStart(token, entry.source()));
            bind();
        }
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
                    var pending = pendingIsolated.entrySet().iterator();
                    while (pending.hasNext()) {
                        var entry = pending.next();
                        String id = entry.getKey();
                        IsolatedStart start = entry.getValue();
                        pending.remove();
                        if (!closed && "STARTING".equals(states.get(id)) && start.token().equals(tokens.get(id)))
                            sendLoad(id, start.token(), start.source());
                    }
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

    private void sendLoad(String id, String token, String source) {
        Bundle data = new Bundle();
        data.putString("id", id);
        data.putString("token", token);
        data.putString("source", source);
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
            SettingsLaunch launch = settingsLaunch.get();
            if (launch != null && launch.owner == host) settingsLaunch.compareAndSet(launch, null);
            if (host.cleanupComplete()) {
                hosts.remove(id, host);
                states.put(id, "STOPPED");
                if (restart.remove(id)) { scan(); load(id); }
            }
            running = (int) states.values().stream().filter("RUNNING"::equals).count();
            return;
        }
        running = (int) states.values().stream().filter("RUNNING"::equals).count();
        IsolatedStart pending = pendingIsolated.remove(id);
        if (pending != null) {
            // No LOAD reached the broker, so no worker needs an exit acknowledgement.
            tokens.remove(id, pending.token());
            states.put(id, "STOPPED");
            if (restart.remove(id)) { scan(); load(id); }
            return;
        }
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
        if (entries != null) for (Bundle entry : entries) {
            for (String field : List.of("id", "name", "version", "author", "description", "state")) {
                String value = entry.getString(field, "");
                key.append(value.length()).append(':').append(value);
            }
            key.append(entry.getBoolean("canOpenSettings") ? '1' : '0');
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
            String state = entry.plModeUnsupported() && !occupied(entry.id())
                    ? "PL_MODE_UNSUPPORTED" : states.getOrDefault(entry.id(), "STOPPED");
            item.putString("state", state);
            PluginOwner host = hosts.get(entry.id());
            if (host != null && state.equals("RUNNING") && selected.contains(entry.id()) && host.canOpenPlSettings())
                item.putBoolean("canOpenSettings", true);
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
        pendingIsolated.clear();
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
            plMessageOwners = List.of();
            settingsLaunch.set(null);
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
        try { retireRoomHistory(); }
        catch (RuntimeException | LinkageError failure) {
            feature.reportCleanup(new IllegalStateException("PL room history release failed"));
        }
        reconcileStoredInserts(false);
        for (PluginOwner host : hosts.values()) host.close();
        try { plusMenus.close(); } catch (RuntimeException failure) { feature.reportCleanup(failure); }
        try { menus.close(); } catch (Exception failure) { feature.report(failure); return; }
        activity.clear();
        if (!localCleaned) {
            catalog.clear();
            states.clear();
            restart.clear();
            pendingIsolated.clear();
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
        if (!closed || !localCleaned || !remoteDrained || !workers.isEmpty() || cleanupDone
                || !plusMenus.cleanupComplete() || plRoomHistory != null) return;
        for (PluginOwner host : hosts.values()) if (!host.cleanupComplete()) return;
        if (plStoredLease != null) {
            if (!(plStoredLease instanceof com.nice.mm.core.lifecycle.DeferredCleanup deferred)
                    || !deferred.cleanupComplete()) return;
            plStoredLease = null;
        }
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
