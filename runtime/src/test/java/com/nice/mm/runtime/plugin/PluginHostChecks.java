package com.nice.mm.runtime.plugin;

import android.app.Activity;
import android.app.Application;
import android.content.*;
import android.os.*;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;

import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/**
 * Real host runtime, registry, task owner and catalog. IPC/UI are explicit deterministic doubles.
 */
public final class PluginHostChecks {
    private static final String MODULE_ARCHIVE = "/fixture/nice/base.apk";
    private static final class Resources implements FeatureResources, AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final ThreadPoolExecutor pool =
                new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(8));
        final AtomicInteger reinstall = new AtomicInteger();
        final FeatureBudget plan = new FeatureResourcePlan(FeatureDefinitions.all()).budget(ScriptPluginSettings.ID);
        final ResourceBudget storedBytes = new ResourceBudget(Map.of(ScriptPluginSettings.ID, plan.cacheBytes()));
        final ResourceBudget storedSlots = new ResourceBudget(Map.of(ScriptPluginSettings.ID, (long) plan.cacheEntries()));
        final ResourceBudget rosterHooks = new ResourceBudget(Map.of(ScriptPluginSettings.ID,
                (long) ScriptPluginSettings.PL_ROOM_JOURNAL_HOOKS));
        final Map<java.lang.reflect.Executable, FeatureInterceptor> roster = new ConcurrentHashMap<>();
        volatile boolean rejectRosterRelease;
        int rosterInstalls;

        @Override public AutoCloseable plRoomCommitObservation(java.lang.reflect.Executable target, String id,
                FeatureInterceptor callback) throws Exception {
            check(ScriptPluginSettings.ID.equals(id));
            AutoCloseable permit = rosterHooks.reserve(id, 1);
            check(roster.putIfAbsent(target, callback) == null);
            rosterInstalls++;
            return () -> {
                if (rejectRosterRelease) throw new IllegalStateException("roster release fixture refusal");
                roster.remove(target, callback);
                permit.close();
            };
        }
        final ResourceBudget storedHooks = new ResourceBudget(Map.of(ScriptPluginSettings.ID, 2L));
        volatile Consumer<FeatureInvocation> storedObserver;
        boolean failStoredInstall, failStoredRelease;
        int storedInstalls;

        @Override public AutoCloseable after(java.lang.reflect.Executable target, String id,
                Consumer<FeatureInvocation> callback) throws Exception {
            check(target.equals(com.tencent.mm.storage.f9.class.getDeclaredMethod("Bb", com.tencent.mm.storage.e9.class, boolean.class)));
            storedInstalls++;
            if (failStoredInstall) throw new IllegalStateException("fixture install fails");
            check(storedObserver == null);
            AutoCloseable permit = storedHooks.reserve(id, 1);
            storedObserver = callback;
            return () -> {
                if (failStoredRelease) throw new IllegalStateException("fixture unhook fails");
                if (storedObserver == callback) storedObserver = null;
                permit.close();
            };
        }

        public TaskOwner tasks(String id, Consumer<Throwable> errors) {
            return new TaskOwner(pool, 2, errors);
        }

        public <K, V> BudgetCache<K, V> cache(String id) {
            return new BudgetCache<>(storedBytes, storedSlots, id, plan.cacheEntries());
        }

        public AutoCloseable own(String id, AutoCloseable handle) {
            return handle;
        }

        public AutoCloseable observe(
                java.lang.reflect.Executable method,
                String id,
                Consumer<java.lang.reflect.Executable> action) {
            throw new UnsupportedOperationException();
        }

        @Override public String moduleApkPath() { return MODULE_ARCHIVE; }

        public void requestReinstallation(String id) {
            reinstall.incrementAndGet();
        }

        public void close() throws Exception {
            pool.shutdownNow();
            check(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private static final class Fixture implements AutoCloseable {
        final Application app;
        final Resources resources = new Resources();
        final Path directory;
        final FeatureRegistry registry;
        final AtomicReference<HostPluginRuntime> runtime = new AtomicReference<>();
        final List<Message> sent = new CopyOnWriteArrayList<>();
        final Messenger broker =
                new Messenger(
                        new Handler(
                                Looper.getMainLooper(),
                                message -> {
                                    sent.add(message);
                                    return true;
                                }));

        Fixture(Path directory, boolean startup) throws Exception {this(directory,startup,"demo");}
        Fixture(Path directory, boolean startup,String selected) throws Exception {
            this(directory, startup, selected, new Application(), false);
        }
        Fixture(Path directory, boolean startup, String selected, Application app, boolean contextStorage) throws Exception {
            this(directory, startup, selected, app, contextStorage, false);
        }
        Fixture(Path directory, boolean startup, String selected, Application app, boolean contextStorage,
                boolean stored) throws Exception {
            this.app = app;
            this.directory = directory;
            registry =
                    new FeatureRegistry(
                            ConfigSchema.standard(),
                            resources,
                            "com.tencent.mm",
                            resources.errors::add);
            registry.register(
                    FeatureDefinitions.all().stream()
                            .filter(d -> d.id().equals(ScriptPluginSettings.ID))
                            .findFirst()
                            .orElseThrow(),
                    feature -> {
                        var next = contextStorage ? HostPluginRuntime.open(feature, app) : HostPluginRuntime.open(feature, app, directory);
                        if (stored) next.enablePlStoredInserts();
                        runtime.set(next);
                    });
            registry.apply(configuration(true, startup, selected), 3180L);
            flush();
        }

        void flush() throws Exception {
            resources.pool.submit(() -> {}).get(5, TimeUnit.SECONDS);
        }

        void connect() throws Exception {
            app.bindings
                    .keySet()
                    .iterator()
                    .next()
                    .onServiceConnected(
                            new ComponentName("com.nice.mm", "broker"), broker.getBinder());
            flush();
        }

        Message load() {
            return sent.stream()
                    .filter(m -> m.what == PluginProtocol.LOAD)
                    .reduce((a, b) -> b)
                    .orElseThrow();
        }

        void response(int what, String token, String state, IBinder worker) throws Exception {
            Message load = load(), reply = Message.obtain(null, what);
            Bundle data = new Bundle();
            data.putString("id", "demo");
            data.putString("token", token);
            if (state != null) data.putString("state", state);
            if (worker != null) data.putBinder("worker", worker);
            reply.setData(data);
            load.replyTo.send(reply);
            flush();
        }

        Bundle request(int action) throws Exception {
            return request(action, action == PluginProtocol.LIST ? "" : "demo");
        }

        Bundle request(int action, String id) throws Exception {
            AtomicReference<Bundle> value = new AtomicReference<>();
            AtomicInteger code = new AtomicInteger(-1);
            CountDownLatch replied = new CountDownLatch(1);
            Bundle data = new Bundle();
            data.putInt("action", action);
            data.putString("id", id);
            data.putParcelable(
                    "reply",
                    new ResultReceiver(null) {
                        protected void onReceiveResult(int result, Bundle reply) {
                            code.set(result);
                            value.set(reply);
                            replied.countDown();
                        }
                    });
            HostPluginRuntime.request(data);
            check(replied.await(5, TimeUnit.SECONDS) && code.get() == 0);
            flush(); // The result can precede the mailbox's post-reply cleanup/publication.
            return value.get();
        }

        String state() throws Exception {return state("demo");}
        String state(String id) throws Exception {
            ArrayList<Bundle> entries =
                    request(PluginProtocol.LIST).getParcelableArrayList("plugins");
            return entries.stream().filter(e->e.getString("id","").equals(id)).findFirst().orElseThrow().getString("state", "");
        }

        public void close() throws Exception {
            registry.close();
            resources.close();
        }
    }

    public static void main(String[] args) throws Exception {
        if (args.length == 1) {
            if (args[0].equals("stored-messages")) plStoredMessages();
            else if (args[0].equals("room-history")) plRoomHistory();
            else phase2Entry(args[0]);
            return;
        }
        Path profileRoot = Files.createTempDirectory("nice-plugin-private-profile-");
        Path media = profileRoot.resolve("Android/media/com.tencent.mm");
        Path privateDirectory = media.resolve("Nice/脚本插件");
        Files.createDirectories(privateDirectory.resolve("demo"));
        Files.writeString(privateDirectory.resolve("demo/main.java"), "void onLoad(){}");
        Application privateApp = new Application() {
            @Override public java.io.File[] getExternalMediaDirs() { return new java.io.File[]{media.toFile()}; }
        };
        try (Fixture f = new Fixture(privateDirectory, true, "demo", privateApp, true)) {
            check(f.resources.errors.isEmpty()); f.connect();
            check(f.load().getData().getString("id", "").equals("demo"));
            check(f.request(PluginProtocol.LIST).getString("directory", "").equals(privateDirectory.toString()));
        }
        System.out.println("PASS public HostPluginRuntime.open uses current-profile Context directory and lists/loads its catalog");
        Path directory = Files.createTempDirectory("nice-plugin-host-");
        Files.createDirectories(directory.resolve("demo"));
        Files.writeString(directory.resolve("demo/main.java"), "void onLoad(){}");
        for (int cycle = 0; cycle < 20; cycle++) {
            try (Fixture f = new Fixture(directory, true)) {
                check(f.app.bindings.size() == 1);
                f.connect();
                Message load = f.load();
                String token = load.getData().getString("token", "");
                check(PluginProtocol.validToken(token));
                Binder worker = new Binder();
                f.response(PluginProtocol.WORKER, token, null, worker);
                check(
                        worker.recipients.size() == 1
                                && f.sent.stream().anyMatch(m -> m.what == PluginProtocol.READY));
                f.response(PluginProtocol.STATUS, token, "RUNNING", null);
                check(f.runtime.get().hasRunning());
                f.response(PluginProtocol.STATUS, UUID.randomUUID().toString(), "FAILED", null);
                check(f.runtime.get().hasRunning());
                int before = f.sent.size();
                f.runtime.get().event("onHandleMsg", Map.of("content", "bounded"));
                f.flush();
                if(f.sent.size()!=before+1){for(Throwable e:f.resources.errors)e.printStackTrace();throw new AssertionError("events="+f.sent.size()+" before="+before);}
                check(f.runtime.get().beginMessage());
                check(!f.runtime.get().beginMessage());
                f.runtime.get().endMessage();
                check(f.runtime.get().beginMessage());
                f.runtime.get().endMessage();
                HostPluginRuntime.configure(configuration(true, true, ""));
                f.flush();
                check(!f.runtime.get().hasRunning());
                f.response(PluginProtocol.STATUS, token, "RUNNING", null);
                check(!f.runtime.get().hasRunning());
                f.registry.close();
                check(!f.runtime.get().cleanupComplete());
                load.replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
                check(!f.runtime.get().cleanupComplete());
                worker.die();
                check(f.runtime.get().cleanupComplete() && f.app.bindings.isEmpty());
                f.registry.close();
                check(f.registry.states().get(ScriptPluginSettings.ID).equals("DISABLED"));
            }
            try (Fixture f = new Fixture(directory, true)) {
                f.connect();
                String token = f.load().getData().getString("token", "");
                Binder worker = new Binder();
                f.response(PluginProtocol.WORKER, token, null, worker);
                f.response(PluginProtocol.STATUS, token, "RUNNING", null);
                ((Binder) f.broker.getBinder()).die();
                f.flush();check(f.resources.reinstall.get() == 0 && !f.runtime.get().hasRunning());
                check(f.state().equals("STOPPING"));
                worker.die();f.flush();check(f.state().equals("STOPPED"));
                f.registry.close();check(f.runtime.get().cleanupComplete());
            }
        }
        try (Fixture f = new Fixture(directory, false)) {
            check(f.app.bindings.size() == 1);
            f.request(PluginProtocol.RUN);
            check(f.app.bindings.size() == 1);
            f.connect();
            String old = f.load().getData().getString("token", "");
            Binder worker = new Binder();
            f.response(PluginProtocol.WORKER, old, null, worker);
            f.response(PluginProtocol.STATUS, old, "RUNNING", null);
            f.request(PluginProtocol.RELOAD);
            f.response(PluginProtocol.STATUS, old, "STOPPED", null);
            check(f.load().getData().getString("token", "").equals(old));
            worker.die();
            f.flush();
            String next = f.load().getData().getString("token", "");
            check(!next.equals(old));
            f.response(PluginProtocol.STATUS, old, "RUNNING", null);
            check(!f.runtime.get().hasRunning());
            f.registry.close();
            f.load().replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
            check(f.runtime.get().cleanupComplete());
        }
        management(directory);
        managementFailures(directory);
        hybrid(directory);
        delayCapacity();
        settingsDispatch();
        startupReload();
        plMessageDispatch();
        plNoticeDispatch();
        plDialogDispatch();
        plModuleMetadata();
        for (String scenario : List.of("admission", "binding", "retired", "pending-cancel")) phase2Entry(scenario);
        Files.delete(directory.resolve("demo/main.java"));
        try (Fixture f = new Fixture(directory, false)) {
            check(f.state().equals("MISSING"));
            check(f.app.bindings.isEmpty());
            HostPluginRuntime.configure(configuration(true, false, ""));
            f.flush();
            check(f.request(PluginProtocol.LIST).getParcelableArrayList("plugins").isEmpty());
        }
        Files.delete(directory.resolve("demo"));
        Files.delete(directory);
        System.out.println(
                "PASS production host/registry/catalog/task lifecycle: automatic selected start,"
                    + " startup load, missing attachment/removal, worker-before-ready, bounded"
                    + " detached event, recursion suppression, selected removal, old-token denial,"
                    + " reload, drained-before-death hold, broker-death hold, close/retry and 20"
                    + " cycles (IPC/UI doubles)");
    }

    private static final String PHASE2_HOST = "runtime=host\napi=2\nprocess=main\n";
    private static final String PHASE2_PL = "nice.usePlCompatibility();\r\n"
            + "void onLoad() { if (!isMainProcess || isAppBrandProcess) throw new IllegalStateException(); }";
    private static final String PHASE2_ISOLATED = "void onLoad() { toast(\"isolated fixture\"); }";

    private static void writePlugin(Path root, String id, String metadata, String source) throws Exception {
        Path dir = Files.createDirectories(root.resolve(id));
        Files.writeString(dir.resolve("main.java"), source);
        if (metadata.isEmpty()) Files.deleteIfExists(dir.resolve("info.prop"));
        else Files.writeString(dir.resolve("info.prop"), metadata);
    }

    private static void entryCheck(boolean pass, String reason) {
        if (!pass) throw new AssertionError(reason);
    }

    private static void awaitEntry(Fixture f, String id, String expected) throws Exception {
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        String state;
        while (!(state = f.state(id)).equals(expected) && System.nanoTime() < limit) Thread.sleep(2);
        entryCheck(state.equals(expected), id + " expected " + expected + " but was " + state);
    }

    private static void finishEntry(Fixture f) throws Exception {
        f.registry.close();
        if (!f.sent.isEmpty()) f.sent.get(f.sent.size() - 1).replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
        long limit = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!f.runtime.get().cleanupComplete() && System.nanoTime() < limit) Thread.sleep(2);
        entryCheck(f.runtime.get().cleanupComplete() && f.app.bindings.isEmpty(), "entry fixture cleanup incomplete");
    }

    private static void phase2Entry(String scenario) throws Exception {
        Path root = Files.createTempDirectory("nice-plugin-mode-" + scenario + "-");
        try {
            writePlugin(root, "demo", "", PHASE2_ISOLATED);
            if (scenario.equals("admission")) {
                writePlugin(root, "plain", PHASE2_HOST.replace("process=main", "process=com.tencent.mm")
                        + "updateTime=" + "x".repeat(129), "void onLoad() { nice.status(); }");
                writePlugin(root, "pl", PHASE2_HOST, PHASE2_PL);
                writePlugin(root, "bad-process", PHASE2_HOST.replace("process=main", "process=appbrand"), PHASE2_PL);
                writePlugin(root, "bad-api", PHASE2_HOST.replace("api=2", "api=1"), PHASE2_PL);
                writePlugin(root, "bad-default", "", PHASE2_PL);
                String selection = ScriptPluginSettings.selection(Set.of("demo", "plain", "pl", "bad-process", "bad-api", "bad-default"));
                try (Fixture f = new Fixture(root, true, selection)) {
                    entryCheck(f.request(PluginProtocol.LIST).getString("state", "").equals("READY"),
                            "a rejected marked entry poisoned the entire catalog");
                    awaitEntry(f, "plain", "RUNNING"); awaitEntry(f, "pl", "RUNNING");
                    for (String bad : List.of("bad-process", "bad-api", "bad-default"))
                        entryCheck(f.state(bad).equals("PL_MODE_UNSUPPORTED"), bad + " was not rejected before dispatch");
                    f.connect();
                    entryCheck(f.sent.stream().filter(m -> m.what == PluginProtocol.LOAD)
                            .map(m -> m.getData().getString("id", "")).toList().equals(List.of("demo")),
                            "only the genuine isolated entry should reach the broker");
                    Binder worker = new Binder(); String token = f.load().getData().getString("token", "");
                    f.response(PluginProtocol.WORKER, token, null, worker);
                    f.response(PluginProtocol.STATUS, token, "RUNNING", null);
                    writePlugin(root, "bad-api", PHASE2_HOST, PHASE2_PL);
                    entryCheck(f.state("bad-api").equals("STOPPED"), "catalog repair left a stale rejection or triggered implicit launch");
                    for (int cycle = 0; cycle < 20; cycle++) {
                        String stopped = cycle % 2 == 0 ? "pl" : "plain";
                        String preserved = stopped.equals("pl") ? "plain" : "pl";
                        HostPluginRuntime.configure(configuration(true, true,
                                ScriptPluginSettings.selection(Set.of("demo", preserved))));
                        f.flush(); awaitEntry(f, stopped, "STOPPED");
                        entryCheck(f.state("demo").equals("RUNNING") && f.state(preserved).equals("RUNNING"),
                                "deselect disturbed another running mode");
                        HostPluginRuntime.configure(configuration(true, true,
                                ScriptPluginSettings.selection(Set.of("demo", "plain", "pl"))));
                        f.flush(); awaitEntry(f, stopped, "RUNNING");
                    }
                    worker.die(); f.flush(); finishEntry(f);
                }
            } else if (scenario.equals("pending-cancel")) {
                try (Fixture f = new Fixture(root, true)) {
                    writePlugin(root, "demo", PHASE2_HOST, PHASE2_PL);
                    f.request(PluginProtocol.RELOAD);
                    awaitEntry(f, "demo", "RUNNING");
                    if (!f.app.bindings.isEmpty()) f.connect();
                    entryCheck(f.sent.stream().noneMatch(m -> m.what == PluginProtocol.LOAD), "cancelled pending launch reached broker");
                    finishEntry(f);
                }
            } else {
                try (Fixture f = new Fixture(root, true)) {
                    entryCheck(f.app.bindings.size() == 1 && f.state().equals("STARTING"), "isolated start not pending");
                    if (scenario.equals("binding")) {
                        writePlugin(root, "demo", PHASE2_HOST, PHASE2_PL);
                        entryCheck(f.state().equals("STARTING"), "scan must not silently switch a live admission");
                    }
                    f.connect();
                    entryCheck(f.sent.stream().filter(m -> m.what == PluginProtocol.LOAD).count() == 1,
                            "catalog rescan lost the admitted isolated request before broker connection");
                    Message load = f.load();
                    entryCheck(load.getData().getString("source", "").equals(PHASE2_ISOLATED), "broker received a different snapshot");
                    String old = load.getData().getString("token", ""); Binder worker = new Binder();
                    f.response(PluginProtocol.WORKER, old, null, worker);
                    f.response(PluginProtocol.STATUS, old, "RUNNING", null);
                    if (scenario.equals("retired")) writePlugin(root, "demo", PHASE2_HOST, PHASE2_PL);
                    f.request(PluginProtocol.RELOAD);
                    f.response(PluginProtocol.STATUS, old, "STOPPED", null);
                    entryCheck(f.state().equals("STOPPED") && worker.recipients.size() == 1, "host started before old isolated Binder exited");
                    worker.die(); f.flush(); awaitEntry(f, "demo", "RUNNING");
                    if (scenario.equals("retired")) {
                        f.response(PluginProtocol.STATUS, old, "FAILED", null);
                        entryCheck(f.state().equals("RUNNING") && f.runtime.get().hasRunning(), "retired isolated status changed the new host owner");
                        Binder late = new Binder(); f.response(PluginProtocol.WORKER, old, null, late);
                        entryCheck(late.recipients.isEmpty(), "retired isolated worker registered against a host owner");
                        // The reverse switch must also wait for a real host worker exit, not its cancellation.
                        var hosts = HostPluginRuntime.class.getDeclaredField("hosts"); hosts.setAccessible(true);
                        PluginOwner owner = (PluginOwner) ((Map<?, ?>) hosts.get(f.runtime.get())).get("demo");
                        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
                        owner.execute(() -> {
                            entered.countDown();
                            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(8);
                            while (release.getCount() != 0) {
                                try { if (!release.await(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS))
                                        throw new AssertionError("fixture did not release retiring host task"); }
                                catch (InterruptedException cancelled) { /* Deliberately not the actual exit. */ }
                            }
                        });
                        entryCheck(entered.await(5, TimeUnit.SECONDS), "host worker not entered");
                        try {
                            writePlugin(root, "demo", "", PHASE2_ISOLATED);
                            f.request(PluginProtocol.RELOAD);
                            entryCheck(f.state().equals("STOPPING") && f.load() == load,
                                    "isolated launch before real host worker exit");
                        } finally { release.countDown(); }
                        awaitEntry(f, "demo", "STARTING");
                        Message next = f.load();
                        entryCheck(next != load && !old.equals(next.getData().getString("token", ""))
                                        && PHASE2_ISOLATED.equals(next.getData().getString("source", "")),
                                "reverse mode switch reused the old admission");
                    }
                    finishEntry(f);
                }
            }
        } finally {
            try (var files = Files.walk(root)) {
                for (Path p : files.sorted(Comparator.reverseOrder()).toList()) Files.delete(p);
            }
        }
        System.out.println("PASS phase 2 mode isolation: " + scenario);
    }

    private static void management(Path directory) throws Exception {
        for (int cycle = 0; cycle < 20; cycle++) {
            try (Fixture f = new Fixture(directory, false)) {
                check(f.app.bindings.size() == 1);
                f.connect();
                String token = f.load().getData().getString("token", "");
                Binder worker = new Binder();
                f.response(PluginProtocol.WORKER, token, null, worker);
                AtomicInteger updates = new AtomicInteger();
                String watch = UUID.randomUUID().toString();
                Bundle subscribe = new Bundle();
                subscribe.putInt("action", PluginProtocol.LIST);
                subscribe.putString("watch", watch);
                Binder client = new Binder();
                subscribe.putBinder("client", client);
                subscribe.putParcelable("reply", new ResultReceiver(null) {
                    protected void onReceiveResult(int code, Bundle data) { check(code == 0); updates.incrementAndGet(); }
                });
                HostPluginRuntime.request(subscribe); f.flush();
                check(client.recipients.size() == 1);
                int before = updates.get();
                f.response(PluginProtocol.STATUS, token, "RUNNING", null);
                check(updates.get() > before);
                before = updates.get();
                f.runtime.get().event("onHandleMsg", Map.of("content", "no-change")); f.flush();
                check(updates.get() == before);
                Bundle unsubscribe = new Bundle();
                unsubscribe.putInt("action", PluginProtocol.UNWATCH);
                unsubscribe.putString("watch", watch);
                unsubscribe.putParcelable("reply", new ResultReceiver(null) {});
                if (cycle % 2 == 0) HostPluginRuntime.request(unsubscribe);
                else client.die();
                f.flush();
                check(client.recipients.isEmpty());
                HostPluginRuntime.configure(configuration(true, false, "")); f.flush();
                check(updates.get() == before);
                HostPluginRuntime.configure(configuration(true, false, "demo")); f.flush();
                f.response(PluginProtocol.STATUS, token, "STOPPED", null);
                check(f.load().getData().getString("token", "").equals(token));
                worker.die(); f.flush();
                check(!f.load().getData().getString("token", "").equals(token));
                f.registry.close(); f.load().replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
                check(f.runtime.get().cleanupComplete());
            }
        }
        Path source = directory.resolve("demo/main.java");
        try (Fixture f = new Fixture(directory, false)) {
            f.connect();
            String token = f.load().getData().getString("token", "");
            Binder worker = new Binder();
            f.response(PluginProtocol.WORKER, token, null, worker);
            f.response(PluginProtocol.STATUS, token, "RUNNING", null);
            HostPluginRuntime.configure(configuration(true, false, "")); f.flush();
            AtomicInteger code = new AtomicInteger(-1);
            Bundle delete = new Bundle();
            delete.putInt("action", PluginProtocol.DELETE); delete.putString("id", "demo");
            delete.putParcelable("reply", new ResultReceiver(null) {
                protected void onReceiveResult(int result, Bundle data) { code.set(result); }
            });
            HostPluginRuntime.request(delete); f.flush();
            check(code.get() == -1 && Files.exists(source));
            f.response(PluginProtocol.STATUS, token, "STOPPED", null);
            check(code.get() == -1 && Files.exists(source));
            worker.die(); f.flush();
            check(code.get() == 0 && !Files.exists(directory.resolve("demo")));
            f.registry.close(); f.load().replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
            check(f.runtime.get().cleanupComplete());
        } finally { Files.createDirectories(source.getParent()); Files.writeString(source, "void onLoad(){}"); }
        System.out.println("PASS automatic startup without legacy flag, 20 rapid off/on generations, status push/dedup/unsubscribe/client death, selected removal and delete holds until worker death (Android/IPC doubles)");
    }


    private static Bundle subscription(Binder client, String token, AtomicInteger updates) {
        Bundle data = new Bundle();
        data.putInt("action", PluginProtocol.LIST);
        data.putString("watch", token);
        data.putBinder("client", client);
        data.putParcelable("reply", new ResultReceiver(null) {
            protected void onReceiveResult(int code, Bundle result) { check(code == 0); updates.incrementAndGet(); }
        });
        return data;
    }

    private static void managementFailures(Path directory) throws Exception {
        try (Fixture f = new Fixture(directory, false)) {
            f.connect();
            String token = f.load().getData().getString("token", "");
            Binder worker = new Binder();
            f.response(PluginProtocol.WORKER, token, null, worker);
            Binder first = new Binder(), second = new Binder();
            AtomicInteger oldUpdates = new AtomicInteger(), updates = new AtomicInteger();
            String oldWatch = UUID.randomUUID().toString(), watch = UUID.randomUUID().toString();
            HostPluginRuntime.request(subscription(first, oldWatch, oldUpdates)); f.flush();
            check(oldUpdates.get() == 1 && first.recipients.size() == 1);
            IBinder.DeathRecipient delayedOldDeath = first.recipients.get(0);
            HostPluginRuntime.request(subscription(second, watch, updates)); f.flush();
            check(updates.get() == 1 && first.recipients.isEmpty() && second.recipients.size() == 1);
            delayedOldDeath.binderDied();
            Bundle cancel = new Bundle();
            cancel.putInt("action", PluginProtocol.UNWATCH);
            cancel.putString("watch", oldWatch);
            cancel.putParcelable("reply", new ResultReceiver(null) {});
            HostPluginRuntime.request(cancel);
            f.response(PluginProtocol.STATUS, token, "RUNNING", null);
            check(updates.get() == 2 && oldUpdates.get() == 1);
            f.registry.close();
            check(second.recipients.isEmpty());
            f.load().replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
            worker.die(); check(f.runtime.get().cleanupComplete());
        }
        try (Fixture f = new Fixture(directory, false)) {
            f.connect();
            String token = f.load().getData().getString("token", "");
            Binder worker = new Binder(), client = new Binder();
            f.response(PluginProtocol.WORKER, token, null, worker);
            f.response(PluginProtocol.STATUS, token, "RUNNING", null);
            AtomicInteger updates = new AtomicInteger();
            String watch = UUID.randomUUID().toString();
            HostPluginRuntime.request(subscription(client, watch, updates)); f.flush();
            HostPluginRuntime.configure(configuration(true, false, "")); f.flush();
            AtomicInteger code = new AtomicInteger(-1);
            Bundle deletion = new Bundle();
            deletion.putInt("action", PluginProtocol.DELETE); deletion.putString("id", "demo");
            deletion.putParcelable("reply", new ResultReceiver(null) {
                protected void onReceiveResult(int result, Bundle data) { code.set(result); }
            });
            HostPluginRuntime.request(deletion); f.flush();
            check(code.get() == -1);
            CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
            f.resources.pool.submit(() -> {
                blocked.countDown();
                try { check(release.await(5, TimeUnit.SECONDS)); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
            });
            check(blocked.await(5, TimeUnit.SECONDS));
            try {
                for (int i = 0; i < 32; i++) {
                    Bundle list = new Bundle(); list.putInt("action", PluginProtocol.LIST);
                    list.putParcelable("reply", new ResultReceiver(null) {});
                    HostPluginRuntime.request(list);
                }
                Bundle cancel = new Bundle(); cancel.putInt("action", PluginProtocol.UNWATCH);
                cancel.putString("watch", watch); cancel.putParcelable("reply", new ResultReceiver(null) {});
                HostPluginRuntime.request(cancel);
                check(client.recipients.isEmpty()); // No inbox capacity is required to unsubscribe.
                var main = HostPluginRuntime.class.getDeclaredField("main"); main.setAccessible(true);
                ((Handler) main.get(f.runtime.get())).expire(); // Deterministic 10-second timeout.
            } finally { release.countDown(); }
            f.flush(); check(code.get() == 3 && Files.exists(directory.resolve("demo/main.java")));
            f.response(PluginProtocol.STATUS, token, "STOPPED", null);
            worker.die(); f.flush();
            check(code.get() == 3 && Files.exists(directory.resolve("demo/main.java")));
            f.registry.close(); f.load().replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
            check(f.runtime.get().cleanupComplete());
        }
        try (Fixture f = new Fixture(directory, false)) {
            f.connect();
            String token = f.load().getData().getString("token", "");
            Binder worker = new Binder();
            f.response(PluginProtocol.WORKER, token, null, worker);
            f.response(PluginProtocol.STATUS, token, "RUNNING", null);
            CountDownLatch blocked = new CountDownLatch(1), release = new CountDownLatch(1);
            f.resources.pool.submit(() -> {
                blocked.countDown();
                try { check(release.await(5, TimeUnit.SECONDS)); }
                catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
            });
            check(blocked.await(5, TimeUnit.SECONDS));
            try {
                for (int i = 0; i < 32; i++) {
                    Bundle list = new Bundle(); list.putInt("action", PluginProtocol.LIST);
                    list.putParcelable("reply", new ResultReceiver(null) {});
                    HostPluginRuntime.request(list);
                }
                HostPluginRuntime.configure(configuration(true, false, ""));
            } finally { release.countDown(); }
            f.flush();
            check(!f.runtime.get().hasRunning() && f.state().equals("STOPPING"));
            f.response(PluginProtocol.STATUS, token, "STOPPED", null);
            worker.die(); f.flush();
            f.registry.close(); f.load().replyTo.send(Message.obtain(null, PluginProtocol.DRAINED));
            check(f.runtime.get().cleanupComplete());
        }
        System.out.println("PASS management ownership: single initial snapshot, old unsubscribe/death cannot cancel replacement, close releases client, full-inbox configuration/unsubscribe and deletion timeout preserve files after later worker death (IPC/time doubles)");
    }

    private static void hybrid(Path directory) throws Exception {
        Path host=directory.resolve("trusted");Files.createDirectories(host);
        Files.writeString(host.resolve("info.prop"),"runtime=host\napi=2\nprocess=main\n");
        Files.writeString(host.resolve("main.java"),"void onLoad(){} void onHandleMsg(e){System.setProperty(\"nice.hybrid.event\",e.get(\"content\"));}");
        try {
            for(boolean death:new boolean[]{false,true})try(Fixture f=new Fixture(directory,true,ScriptPluginSettings.selection(Set.of("demo","trusted")))) {
                long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(!f.state("trusted").equals("RUNNING")&&System.nanoTime()<end)Thread.sleep(2);
                check(f.state("trusted").equals("RUNNING"));
                if(death) {
                    f.connect();String token=f.load().getData().getString("token","");Binder worker=new Binder();
                    f.response(PluginProtocol.WORKER,token,null,worker);f.response(PluginProtocol.STATUS,token,"RUNNING",null);
                    ((Binder)f.broker.getBinder()).die();f.flush();check(f.state("demo").equals("STOPPING"));
                    check(f.state("trusted").equals("RUNNING")&&f.runtime.get().hasRunning());
                    worker.die();f.flush();check(f.state("demo").equals("STOPPED"));
                } else {
                    f.app.bindings.keySet().iterator().next().onNullBinding(new ComponentName("test","missing"));f.flush();
                    check(f.state("demo").equals("CONNECTION_FAILED"));
                }
                check(f.resources.reinstall.get()==0&&f.state("trusted").equals("RUNNING"));
                System.clearProperty("nice.hybrid.event");f.runtime.get().event("onHandleMsg",Map.of("content","host-survived"));f.flush();
                end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(!"host-survived".equals(System.getProperty("nice.hybrid.event"))&&System.nanoTime()<end)Thread.sleep(2);
                check("host-survived".equals(System.getProperty("nice.hybrid.event")));
                // A fresh IPC session must not inherit the old session's drained acknowledgement.
                f.request(PluginProtocol.RUN);
                Messenger replacement=new Messenger(new Handler(Looper.getMainLooper(),message->{f.sent.add(message);return true;}));
                f.app.bindings.keySet().iterator().next().onServiceConnected(new ComponentName("test","replacement"),replacement.getBinder());f.flush();
                f.registry.close();check(!f.runtime.get().cleanupComplete());
                f.load().replyTo.send(Message.obtain(null,PluginProtocol.DRAINED));
                end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(!f.runtime.get().cleanupComplete()&&System.nanoTime()<end)Thread.sleep(2);
                check(f.runtime.get().cleanupComplete());
            }
        } finally {Files.delete(host.resolve("info.prop"));Files.delete(host.resolve("main.java"));Files.delete(host);System.clearProperty("nice.hybrid.event");}
        System.out.println("PASS mixed host/isolated registry: broker bind failure and binder death preserve trusted host state and real interpreter event; isolated old workers billed until death and reconnected session awaits fresh drained acknowledgement; IPC doubles only");
    }
    private static final Queue<String> SETTINGS_EVENTS = new ConcurrentLinkedQueue<>();

    public static void recordSettings(String label) {
        check(Looper.myLooper() == Looper.getMainLooper());
        SETTINGS_EVENTS.add(label);
    }

    private static int requestSettings(Fixture fixture, PluginManagement management, String id) throws Exception {
        AtomicInteger code = new AtomicInteger(-1);
        Bundle req = new Bundle();
        req.putInt("action", PluginProtocol.OPEN_SETTINGS);
        req.putString("id", id);
        req.putParcelable("reply", new ResultReceiver(null) {
            @Override protected void onReceiveResult(int result, Bundle data) {
                if (result == 0) check(data != null);
                code.set(result);
            }
        });
        management.request(req);
        fixture.flush();
        return code.get();
    }

    @SuppressWarnings("deprecation")
    private static boolean hasSettings(Bundle snapshot, String id) {
        ArrayList<Bundle> plugins = snapshot.getParcelableArrayList("plugins");
        return plugins.stream().filter(plugin -> id.equals(plugin.getString("id", ""))).findFirst().orElseThrow()
                .getBoolean("canOpenSettings");
    }

    private static void settingsDispatch() throws Exception {
        Path root = Files.createTempDirectory("nice-pl-settings-dispatch-");
        try {
            for (String id : List.of("direct", "alias", "native", "disabled")) {
                Path plugin = Files.createDirectory(root.resolve(id));
                Files.writeString(plugin.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
                String source = switch (id) {
                    case "alias" -> """
                            nice.usePlCompatibility();
                            import com.nice.mm.runtime.plugin.PluginHostChecks;
                            void onHostResume(event) { useOpenSettings("show"); }
                            void show() { PluginHostChecks.recordSettings("alias"); }
                            """;
                    case "direct" -> """
                            nice.usePlCompatibility();
                            import com.nice.mm.runtime.plugin.PluginHostChecks;
                            void openSettings() { PluginHostChecks.recordSettings("direct"); toast("opened"); }
                            """;
                    default -> "void openSettings() { throw new AssertionError(\"non-compatible or stopped\"); }";
                };
                Files.writeString(plugin.resolve("main.java"), source);
            }
            String selected = ScriptPluginSettings.selection(Set.of("alias", "direct", "native"));
            try (Fixture f = new Fixture(root, true, selected);
                    PluginManagement management = new PluginManagement(f.app, f.resources.errors::add, root)) {
                HostPluginRuntime runtime = f.runtime.get();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while ((!f.state("alias").equals("RUNNING") || !f.state("direct").equals("RUNNING")
                        || !f.state("native").equals("RUNNING")) && System.nanoTime() < deadline) Thread.sleep(2);
                Bundle list = f.request(PluginProtocol.LIST);
                check(hasSettings(list,"direct") && !hasSettings(list,"alias") && !hasSettings(list,"native"));
                check(requestSettings(f, management, "") == 1);
                check(requestSettings(f, management, "native") == PluginProtocol.SETTINGS_UNAVAILABLE);
                check(requestSettings(f, management, "disabled") == PluginProtocol.SETTINGS_UNAVAILABLE);
                check(requestSettings(f, management, "alias") == PluginProtocol.SETTINGS_UNAVAILABLE);
                runtime.event("onHostResume", Map.of("activity", "test"));
                deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (!hasSettings(f.request(PluginProtocol.LIST), "alias") && System.nanoTime() < deadline) Thread.sleep(2);
                check(hasSettings(f.request(PluginProtocol.LIST), "alias"));

                Handler.deferPosts = true;
                Activity page = new Activity();
                com.nice.mm.runtime.platform.FeatureUi.testResumed = page;
                check(requestSettings(f, management, "direct") == 0);
                long previousClock = SystemClock.testNow;
                try { SystemClock.testNow += 5001; runtime.resumed(page); }
                finally { SystemClock.testNow = previousClock; }
                check(Handler.queuedPosts() == 0 && SETTINGS_EVENTS.isEmpty());
                check(requestSettings(f, management, "direct") == 0);
                runtime.resumed(page);
                com.nice.mm.runtime.platform.FeatureUi.testResumed = null; // Pause before the posted dispatch.
                Handler.drainPosts(); check(SETTINGS_EVENTS.isEmpty());
                com.nice.mm.runtime.platform.FeatureUi.testResumed = page;
                for (int i=0; i<20; i++) {
                    String chosen = (i & 1) == 0 ? "direct" : "alias";
                    check(requestSettings(f, management, chosen) == 0);
                    check(SETTINGS_EVENTS.isEmpty() && Handler.queuedPosts() == 0);
                    check(requestSettings(f, management, chosen) == 2);
                    runtime.resumed(page); runtime.resumed(page);
                    check(Handler.queuedPosts() == 1 && SETTINGS_EVENTS.isEmpty());
                    Handler.drainPosts();
                    check(chosen.equals(SETTINGS_EVENTS.poll()) && SETTINGS_EVENTS.isEmpty());
                    if (chosen.equals("direct")) check("[direct] opened".equals(android.widget.Toast.shown.poll()));
                }
                check(requestSettings(f, management, "alias") == 0);
                runtime.resumed(page);
                f.request(PluginProtocol.UNLOAD, "alias");
                Handler.drainPosts();
                check(SETTINGS_EVENTS.isEmpty() && !hasSettings(f.request(PluginProtocol.LIST), "alias"));
                check(requestSettings(f, management, "alias") == PluginProtocol.SETTINGS_UNAVAILABLE);
                check(requestSettings(f, management, "direct") == 0);
                runtime.resumed(page); f.registry.close(); Handler.drainPosts();
                check(SETTINGS_EVENTS.isEmpty() && android.widget.Toast.shown.isEmpty());
                check(requestSettings(f, management, "direct") == PluginProtocol.SETTINGS_UNAVAILABLE);
                check(f.resources.errors.isEmpty());
            }
        } finally {
            Handler.drainPosts(); Handler.deferPosts = false;
            try (var children = Files.walk(root)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS plugin settings management → host → real interpreter: static/late alias, exact owner, deferred main resume, double-click/duplicate-resume suppression, 20 invocations, actual toast adapter, expiry/pause, stopped/native rejection and late close (IPC/Android doubles)");
    }

    @SuppressWarnings("unchecked")
    private static void delayCapacity() throws Exception {
        Path root = Files.createTempDirectory("nice-pl-delays-global-");
        Set<String> selected = new HashSet<>();
        try {
            for (int i=0; i<5; i++) {
                String id = "timer-" + i;
                selected.add(id);
                Path path = Files.createDirectory(root.resolve(id));
                Files.writeString(path.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
                Files.writeString(path.resolve("main.java"), """
                        nice.usePlCompatibility();
                        void run() {}
                        void onLoad() { for (int i=0; i<128; i++) delay(60000, this); }
                        void restartOnce() { reloadPlugin(); }
                        void restartTwice() { reloadPlugin(); reloadPlugin(); }
                        """);
            }
            try (Fixture f = new Fixture(root, true, ScriptPluginSettings.selection(selected))) {
                var field = HostPluginRuntime.class.getDeclaredField("hosts");
                field.setAccessible(true);
                Map<String, PluginOwner> hosts = (Map<String, PluginOwner>) field.get(f.runtime.get());
                for (int i=0; i<4; i++) HostScriptChecks.awaitRunning(hosts.get("timer-" + i), f.resources.errors);
                check(f.state("timer-4").equals("CAPACITY") && hosts.size() == 4);
                check(hosts.values().stream().mapToInt(host -> (int) host.runtimeStatus().get("delayed")).sum() == 512);
                PluginOwner retiring = hosts.get("timer-0");
                CountDownLatch control = blockInbox(f, true);
                try {
                    retiring.execute(() -> retiring.invoke("restartOnce", null, false, 2000)).get(5, TimeUnit.SECONDS);
                    check(retiring.active() && f.resources.errors.size() == 1
                            && f.resources.errors.get(0) instanceof RejectedExecutionException);
                } finally { control.countDown(); }
                f.flush(); f.resources.errors.clear();

                control = blockInbox(f, false);
                CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
                AtomicReference<Thread> workerThread = new AtomicReference<>();
                try {
                    retiring.execute(() -> {
                        retiring.invoke("restartTwice", null, false, 2000);
                        workerThread.set(Thread.currentThread());
                        entered.countDown();
                        boolean done = false;
                        while (!done) try { done = release.await(5, TimeUnit.SECONDS); check(done); }
                        catch (InterruptedException ignored) { /* Cancellation is not real exit. */ }
                    });
                    check(entered.await(5, TimeUnit.SECONDS) && retiring.active());
                } finally { control.countDown(); }
                try {
                    f.flush();
                    check(f.state("timer-0").equals("STOPPING") && hosts.get("timer-0") == retiring);
                    check(retiring.runtimeStatus().get("delayed").equals(0) && !retiring.cleanupComplete());
                    f.request(PluginProtocol.RUN, "timer-4");
                    check(f.state("timer-4").equals("CAPACITY") && hosts.size() == 4);
                    control = blockInbox(f, true);
                    try {
                        release.countDown();
                        Thread worker = workerThread.get();
                        worker.join(5000); // Includes the final notification while the inbox is full.
                        check(!worker.isAlive() && retiring.cleanupComplete() && hosts.get("timer-0") == retiring);
                    } finally { control.countDown(); }
                } finally { release.countDown(); }
                check(!HostPluginRuntime.requestReload(retiring));
                f.flush();
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while ((hosts.get("timer-0") == retiring || hosts.get("timer-0") == null) && System.nanoTime() < deadline) {
                    f.flush(); Thread.sleep(1);
                }
                check(hosts.get("timer-0") != retiring);
                HostScriptChecks.awaitRunning(hosts.get("timer-0"), f.resources.errors);
                check(hosts.values().stream().mapToInt(host -> (int) host.runtimeStatus().get("delayed")).sum() == 512);
                check(f.resources.errors.isEmpty());
            }
        } finally {
            try (var children = Files.walk(root)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS real host admission and script self-reload: four owners/512 PL timers, fifth rejected during cleanup, full-inbox request refusal and terminal wake retained, duplicate/old owner suppression, cancelled waiters and one replacement after actual exit");
    }

    private static CountDownLatch blockInbox(Fixture f, boolean fill) throws Exception {
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        f.resources.pool.submit(() -> {
            entered.countDown();
            try { check(release.await(5, TimeUnit.SECONDS)); }
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); throw new AssertionError(interrupted); }
        });
        check(entered.await(5, TimeUnit.SECONDS));
        if (fill) for (int i=0; i<32; i++) {
            Bundle list = new Bundle();
            list.putInt("action", PluginProtocol.LIST);
            list.putParcelable("reply", new ResultReceiver(null) {});
            HostPluginRuntime.request(list);
        }
        return release;
    }

    private static final ConcurrentLinkedQueue<String> MESSAGE_CALLS = new ConcurrentLinkedQueue<>();
    private static volatile CountDownLatch messageStartupEntered, messageStartupRelease;
    public static void noteMessage(String value) { MESSAGE_CALLS.add(value); }
    public static void gateMessageStartup() throws InterruptedException {
        CountDownLatch release = messageStartupRelease;
        if (release == null) return;
        messageStartupEntered.countDown();
        check(release.await(5, TimeUnit.SECONDS));
    }

    private static Map<String, String> message(String kind) {
        return Map.of("talker", "room@chatroom", "sender", "synthetic-sender", "content", kind, "createTime", "4294967295");
    }

    private static void drainMessages(Fixture fixture, PluginOwner plain, PluginOwner pl) throws Exception {
        fixture.flush();
        plain.execute(() -> {}).get(5, TimeUnit.SECONDS);
        pl.execute(() -> {}).get(5, TimeUnit.SECONDS);
    }

    @SuppressWarnings("unchecked")
    private static void plMessageDispatch() throws Exception {
        Path root = Files.createTempDirectory("nice-pl-message-event-");
        Path pl = Files.createDirectory(root.resolve("pl-msg"));
        Path plain = Files.createDirectory(root.resolve("plain"));
        Path isolated = Files.createDirectory(root.resolve("demo"));
        Files.writeString(isolated.resolve("main.java"), "void onLoad() {}");
        for (Path host : List.of(pl, plain))
            Files.writeString(host.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
        Files.writeString(plain.resolve("main.java"), """
                import com.nice.mm.runtime.plugin.PluginHostChecks;
                void onHandleMsg(Map e) {
                    if (e.getClass() != HashMap.class) throw new AssertionError("regular host changed event type");
                    e.put("local", "plain only");
                    PluginHostChecks.noteMessage("plain:" + e.get("content"));
                }
                """);
        Files.writeString(pl.resolve("main.java"), """
                nice.usePlCompatibility();
                import com.nice.mm.runtime.plugin.PluginHostChecks;
                void onLoad() { PluginHostChecks.gateMessageStartup(); }
                void checkView(Object m) {
                    if (m.size() != 4 || m.containsKey("local") || m.containsKey("msgId") || m.containsKey("xml")
                            || !"room@chatroom".equals(m.talker) || !m.talker.equals(m.getTalker())
                            || !m.talkerId.equals(m.getTalkerId()) || !"synthetic-sender".equals(m.getSender())
                            || !m.sender.equals(m.get("sender")) || !m.text.equals(m.getText())
                            || !m.content.equals(m.getContent()) || !m.getContent().equals(m.text)
                            || m.createTime != 4294967295L || m.getCreateTime() != m.createTime
                            || m.getCreateTimeSeconds() != m.createTime || !"4294967295".equals(m.get("createTime")))
                        throw new AssertionError("PL message view");
                    try { m.put("local", "PL only"); throw new AssertionError("mutable message view"); }
                    catch (UnsupportedOperationException expected) {}
                }
                void onHandleMsg(Object m) {
                    checkView(m);
                    PluginHostChecks.noteMessage("pl-direct:" + m.text);
                    useOnHandleMsg("  linked  ");
                }
                void linked(Map m) {
                    checkView(m);
                    if ("fault".equals(m.text)) throw new IllegalStateException("fixture bad callback");
                    PluginHostChecks.noteMessage("pl-linked:" + m.text);
                    useCallback("onHandleMsg", "replacement");
                }
                void replacement(Object m) { checkView(m); PluginHostChecks.noteMessage("pl-replacement:" + m.text); }
                """);
        try (Fixture f = new Fixture(root, true, ScriptPluginSettings.selection(Set.of("demo", "pl-msg", "plain")))) {
            f.connect();
            String token = f.load().getData().getString("token", "");
            f.response(PluginProtocol.WORKER, token, null, new Binder());
            f.response(PluginProtocol.STATUS, token, "RUNNING", null);
            HostPluginRuntime runtime = f.runtime.get();
            var hostField = HostPluginRuntime.class.getDeclaredField("hosts");
            hostField.setAccessible(true);
            var hosts = (Map<String, PluginOwner>) hostField.get(runtime);
            PluginOwner legacy = hosts.get("pl-msg"), nativeOwner = hosts.get("plain");
            HostScriptChecks.awaitRunning(legacy, f.resources.errors);
            HostScriptChecks.awaitRunning(nativeOwner, f.resources.errors);
            f.flush();
            runtime.event("onHandleMsg", message("start"));
            drainMessages(f, nativeOwner, legacy);
            check(MESSAGE_CALLS.remove("pl-direct:start") && MESSAGE_CALLS.remove("plain:start") && MESSAGE_CALLS.isEmpty());
            Bundle isolatedMessage = f.sent.stream().filter(m -> m.what == PluginProtocol.EVENT)
                    .findFirst().orElseThrow().getData();
            check("demo".equals(isolatedMessage.getString("id", "")) && token.equals(isolatedMessage.getString("token", ""))
                    && "onHandleMsg".equals(isolatedMessage.getString("callback", ""))
                    && "start".equals(isolatedMessage.getString("content", ""))
                    && "4294967295".equals(isolatedMessage.getString("createTime", ""))
                    && !isolatedMessage.containsKey("local"));
            check(f.resources.errors.isEmpty());
            runtime.event("onHandleMsg", message("fault"));
            drainMessages(f, nativeOwner, legacy);
            check(f.resources.errors.size() == 1 && legacy.active() && MESSAGE_CALLS.remove("plain:fault") && MESSAGE_CALLS.isEmpty());
            runtime.event("onHandleMsg", message("second"));
            runtime.event("onHandleMsg", Map.of("content", "incomplete"));
            runtime.event("onHandleMsg", message("third"));
            drainMessages(f, nativeOwner, legacy);
            check(MESSAGE_CALLS.remove("pl-linked:second") && MESSAGE_CALLS.remove("pl-replacement:third")
                    && MESSAGE_CALLS.remove("plain:second") && MESSAGE_CALLS.remove("plain:incomplete")
                    && MESSAGE_CALLS.remove("plain:third") && MESSAGE_CALLS.isEmpty());
            check(f.resources.errors.size() == 1);

            long eventCount = f.sent.stream().filter(m -> m.what == PluginProtocol.EVENT).count();
            CountDownLatch full = blockInbox(f, true);
            try { runtime.event("onHandleMsg", message("inbox-full")); }
            finally { full.countDown(); }
            drainMessages(f, nativeOwner, legacy);
            check(MESSAGE_CALLS.isEmpty() && f.sent.stream().filter(m -> m.what == PluginProtocol.EVENT).count() == eventCount);
            check(f.resources.errors.size() == 2
                    && f.resources.errors.get(1) instanceof RejectedExecutionException rejected
                    && "Plugin inbox capacity".equals(rejected.getMessage()));

            messageStartupEntered = new CountDownLatch(1);
            messageStartupRelease = new CountDownLatch(1);
            CountDownLatch reloadMailbox = blockInbox(f, false);
            try {
                check(HostPluginRuntime.requestReload(legacy));
                runtime.event("onHandleMsg", message("queued-for-old-generation"));
            } finally { reloadMailbox.countDown(); }
            check(messageStartupEntered.await(5, TimeUnit.SECONDS));
            PluginOwner next = hosts.get("pl-msg");
            check(next != null && next != legacy && !legacy.active());
            CountDownLatch mailbox = blockInbox(f, false);
            try {
                runtime.event("onHandleMsg", message("before-ready"));
                messageStartupRelease.countDown();
                HostScriptChecks.awaitRunning(next, f.resources.errors);
            } finally { mailbox.countDown(); }
            drainMessages(f, nativeOwner, next);
            check(MESSAGE_CALLS.remove("plain:queued-for-old-generation")
                    && MESSAGE_CALLS.remove("plain:before-ready") && MESSAGE_CALLS.isEmpty());
            runtime.event("onHandleMsg", message("fresh"));
            drainMessages(f, nativeOwner, next);
            check(MESSAGE_CALLS.remove("pl-direct:fresh") && MESSAGE_CALLS.remove("plain:fresh") && MESSAGE_CALLS.isEmpty());
            check(legacy.cleanupComplete() && f.resources.errors.size() == 2);
            var millis = new HashMap<>(message("unit"));
            millis.put("createTime", "1700000000123");
            check(PlMessageEvent.from(millis).getCreateTimeSeconds() == 1700000000L);
            millis.put("createTime", "not-time");
            check(PlMessageEvent.from(millis) == null);
        } finally {
            if (messageStartupRelease != null) messageStartupRelease.countDown();
            messageStartupRelease = null;
            messageStartupEntered = null;
            MESSAGE_CALLS.clear();
            try (var children = Files.walk(root)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS PL message projection: field and Map reads, alias replacement, failure isolation, ordinary and isolated receivers, full-inbox rejection, retired and starting generations");
    }

    private static PluginOwner waitStoredOwner(Fixture f, String id, PluginOwner previous) throws Exception {
        var field = HostPluginRuntime.class.getDeclaredField("hosts");
        field.setAccessible(true);
        var hosts = (Map<?, ?>) field.get(f.runtime.get());
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        do {
            f.flush();
            var current = (PluginOwner) hosts.get(id);
            if (current != null && current != previous && current.state().equals("RUNNING") && f.state(id).equals("RUNNING")) {
                f.flush();
                return current;
            }
            Thread.sleep(2);
        } while (System.nanoTime() < end);
        throw new AssertionError("stored test owner not ready: " + id + " / " + f.state(id));
    }

    private static void waitStoredRetired(Fixture f, PluginOwner owner) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while ((!owner.cleanupComplete() || !f.state(owner.id).equals("STOPPED")) && System.nanoTime() < end) Thread.sleep(2);
        check(owner.cleanupComplete() && f.state(owner.id).equals("STOPPED"));
        f.flush();
    }

    private static void storedAfter(Consumer<FeatureInvocation> observer, com.tencent.mm.storage.f9 storage,
            com.tencent.mm.storage.e9 message) {
        long result = storage.Bb(message, false);
        if (observer != null) observer.accept(new FeatureInvocation() {
            public Object result() { return result; }
            public Object receiver() { return storage; }
            public Object argument(int index) { return index == 0 ? message : false; }
            public int argumentCount() { return 2; }
            public void argument(int index, Object value) { throw new AssertionError("modified stored input"); }
            public Object proceed() { throw new AssertionError("repeated insert"); }
            public Object proceedWith(Object receiver, Object[] args) { throw new AssertionError("repeated insert"); }
        });
    }

    private static void plStoredMessages() throws Exception {
        Path root = Files.createTempDirectory("nice-pl-persisted-message-");
        var oldDb = gp0.j1.STORE.f;
        var oldStorage = gp0.j1.MESSAGE_SERVICE.storage;
        var db = new gp0.j1.Database();
        var storage = new com.tencent.mm.storage.f9(db);
        gp0.j1.STORE.f = db;
        gp0.j1.MESSAGE_SERVICE.storage = storage;
        var m = new com.tencent.mm.storage.e9();
        m.field_talker = "test@openim";
        m.field_msgId = 9;
        storage.result = 9;
        storage.partition = "message_1";
        final AtomicReference<String> content = new AtomicReference<>("  group-user),:\nfixture text");
        final AtomicLong time = new AtomicLong(m.field_createTime);
        final AtomicInteger direction = new AtomicInteger();
        db.scriptStored = (sql, args) -> {
            check(Looper.myLooper() != Looper.getMainLooper());
            check(sql.contains("FROM \"message_1\" WHERE msgId=? AND talker=? LIMIT 1"));
            check(args.length == 2 && args[1].equals("test@openim"));
            return Collections.singletonList(new Object[]{ Long.parseLong(args[0]), 993L, 65537,
                    direction.get(), time.get(), args[1], content.get() });
        };
        try {
            writePlugin(root, "demo", "", "void onLoad(){}");
            writePlugin(root, "plain", PHASE2_HOST, """
                    import com.nice.mm.runtime.plugin.PluginHostChecks;
                    void onHandleMsg(Map m) { PluginHostChecks.noteMessage("plain:" + m.get("content")); }
                    """);
            writePlugin(root, "silent", PHASE2_HOST, "nice.usePlCompatibility();\nvoid onLoad(){}");
            writePlugin(root, "pl-msg", PHASE2_HOST, """
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.PluginHostChecks;
                    import com.nice.mm.runtime.plugin.PlStoredMessageEvent;
                    void onLoad() { useOnHandleMsg("stored"); }
                    void stored(PlStoredMessageEvent m) {
                        if (!"message_db".equals(m.getSource()) || !m.isText() || !m.isOpenIM() || !m.isGroupChat()
                                || m.isChatroom() || m.isPrivateChat() || m.getMsgSvrId()!=993L
                                || !"65537".equals(m.getMsgType()) || m.getCreateTimeSeconds()!=1700000000L
                                || !m.get("content").equals(m.getText()) || !"account".equals(m.getSelfWxId()))
                            throw new IllegalStateException("unexpected persisted body");
                        PluginHostChecks.noteMessage("stored:" + m.getMsgId() + ":" + m.getSender() + ":" + m.getContent());
                    }
                    """);
            String base = ScriptPluginSettings.selection(Set.of("demo", "plain", "silent"));
            String all = ScriptPluginSettings.selection(Set.of("demo", "plain", "silent", "pl-msg"));
            Application hostApp = new Application() {
                @Override public android.content.pm.ApplicationInfo getApplicationInfo() {
                    var info = new android.content.pm.ApplicationInfo();
                    info.sourceDir = root.resolve("plain/main.java").toString(); // Only file identity is consulted.
                    return info;
                }
                @Override public android.content.pm.PackageManager getPackageManager() {
                    return new android.content.pm.PackageManager() {
                        @Override public android.content.pm.PackageInfo getPackageInfo(String pkg, int flags) {
                            var info = new android.content.pm.PackageInfo();
                            info.versionCode = 3180;
                            return info;
                        }
                    };
                }
            };
            try (Fixture f = new Fixture(root, true, base, hostApp, false, true)) {
                f.connect();
                String token = f.load().getData().getString("token", "");
                f.response(PluginProtocol.WORKER, token, null, new Binder());
                f.response(PluginProtocol.STATUS, token, "RUNNING", null);
                var plain = waitStoredOwner(f, "plain", null);
                waitStoredOwner(f, "silent", null);
                check(f.resources.storedInstalls == 0 && f.resources.storedObserver == null);
                f.resources.failStoredInstall = true;
                HostPluginRuntime.configure(configuration(true, true, all));
                var owner = waitStoredOwner(f, "pl-msg", null);
                check(f.resources.storedInstalls == 1 && f.resources.storedObserver == null);
                f.runtime.get().event("onHandleMsg", message("install-failed"));
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.remove("plain:install-failed") && MESSAGE_CALLS.isEmpty());
                check(f.sent.stream().anyMatch(e -> e.what == PluginProtocol.EVENT
                        && e.getData().getString("content", "").equals("install-failed")));
                HostPluginRuntime.configure(configuration(true, true, base));
                waitStoredRetired(f, owner);
                f.resources.failStoredInstall = false;
                HostPluginRuntime.configure(configuration(true, true, all));
                owner = waitStoredOwner(f, "pl-msg", owner);
                var before = f.resources.storedObserver;
                check(before != null && f.resources.storedHooks.used() == 1);
                CountDownLatch mailbox = blockInbox(f, false);
                try {
                    storedAfter(before, storage, m);
                    check(storage.writes == 1 && storage.partitions == 0 && db.storedReads == 0);
                } finally { mailbox.countDown(); }
                drainMessages(f, plain, owner);
                if (!MESSAGE_CALLS.remove("stored:9:group-user:fixture text") || !MESSAGE_CALLS.isEmpty())
                    throw new AssertionError("persisted row not delivered: calls=" + MESSAGE_CALLS
                            + ", partitions=" + storage.partitions + ", row reads=" + db.storedReads
                            + ", owner=" + owner.runtimeStatus() + ", errors=" + f.resources.errors);
                check(db.storedReads == 1 && f.resources.storedBytes.used() == ScriptPluginSettings.STORED_MESSAGE_RECENT_BYTES);
                f.runtime.get().event("onHandleMsg", message("same-write-not-a-second-source"));
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.remove("plain:same-write-not-a-second-source") && MESSAGE_CALLS.isEmpty() && db.storedReads == 1);
                check(f.sent.stream().filter(e -> e.what == PluginProtocol.EVENT).count() == 2);

                m.field_msgId = 10;
                storage.result = -1;
                storedAfter(before, storage, m);
                storage.result = 11;
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.isEmpty() && db.storedReads == 1);
                storage.result = 10;
                storage.partition = "message\"bad";
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.isEmpty() && db.storedReads == 1);
                storage.partition = "message_1";
                time.incrementAndGet();
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.isEmpty() && db.storedReads == 2);
                time.decrementAndGet();
                content.set("a".repeat(32769));
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.isEmpty() && db.storedReads == 3);
                content.set("header:\n"); direction.set(1);
                db.afterStoredClose = () -> db.accountValue = "other";
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.isEmpty() && db.storedReads == 4);
                db.accountValue = "account";
                db.afterStoredClose = () -> gp0.j1.MESSAGE_SERVICE.storage = new com.tencent.mm.storage.f9(db);
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.isEmpty() && db.storedReads == 5);
                gp0.j1.MESSAGE_SERVICE.storage = storage;
                db.afterStoredClose = () -> gp0.j1.STORE.f = new gp0.j1.Database();
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.isEmpty() && db.storedReads == 6);
                gp0.j1.STORE.f = db;
                db.afterStoredClose = null;
                storedAfter(before, storage, m);
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.remove("stored:10:account:") && MESSAGE_CALLS.isEmpty() && db.storedReads == 7);

                mailbox = blockInbox(f, false);
                try {
                    for (int i = 0; i < 16; i++) {
                        m.field_msgId = storage.result = 20 + i;
                        storedAfter(before, storage, m);
                    }
                    f.runtime.get().event("onHandleMsg", message("control-reserved"));
                } finally { mailbox.countDown(); }
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.remove("plain:control-reserved") && MESSAGE_CALLS.size() == 8);
                for (int i = 0; i < 8; i++) check(MESSAGE_CALLS.remove("stored:" + (20 + i) + ":account:"));
                check(MESSAGE_CALLS.isEmpty());

                f.resources.failStoredRelease = true;
                HostPluginRuntime.configure(configuration(true, true, base));
                waitStoredRetired(f, owner);
                check(f.resources.storedObserver == before && f.resources.storedHooks.used() == 1 && f.resources.storedBytes.used() == 0);
                int unchanged = db.storedReads;
                storedAfter(before, storage, m);
                f.flush();
                check(db.storedReads == unchanged);
                f.resources.failStoredRelease = false;
                for (int i = 0; i < 20; i++) {
                    HostPluginRuntime.configure(configuration(true, true, all));
                    owner = waitStoredOwner(f, "pl-msg", owner);
                    var lease = f.resources.storedObserver;
                    check(lease != null && lease != before && f.resources.storedHooks.used() == 1);
                    m.field_msgId = storage.result = 10;
                    storedAfter(before, storage, m); // Simulate late delivery from a no-longer-active physical lease.
                    storedAfter(lease, storage, m); // Old owner dedup key cannot block the replacement.
                    drainMessages(f, plain, owner);
                    check(db.storedReads == ++unchanged && MESSAGE_CALLS.remove("stored:10:account:") && MESSAGE_CALLS.isEmpty());
                    before = lease;
                    HostPluginRuntime.configure(configuration(true, true, base));
                    waitStoredRetired(f, owner);
                    check(f.resources.storedObserver == null && f.resources.storedHooks.used() == 0 && f.resources.storedBytes.used() == 0);
                }
            }
            try (Fixture f = new Fixture(root, true, "pl-msg", hostApp, false, true)) {
                var owner = waitStoredOwner(f, "pl-msg", null);
                var lease = f.resources.storedObserver;
                check(lease != null);
                HostPluginRuntime.configure(configuration(true, true, ScriptPluginSettings.selection(Set.of("pl-msg", "plain"))));
                var plain = waitStoredOwner(f, "plain", null);
                m.field_msgId = storage.result = 41;
                storedAfter(lease, storage, m);
                f.runtime.get().event("onHandleMsg", message("pl-first"));
                drainMessages(f, plain, owner);
                check(MESSAGE_CALLS.remove("stored:41:account:") && MESSAGE_CALLS.remove("plain:pl-first") && MESSAGE_CALLS.isEmpty());
                HostPluginRuntime.configure(configuration(true, true, "pl-msg"));
                waitStoredRetired(f, plain);
                check(owner.active() && f.resources.storedObserver == lease);
                CountDownLatch inRead = new CountDownLatch(1), release = new CountDownLatch(1);
                db.afterStoredClose = () -> {
                    inRead.countDown();
                    long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    while (release.getCount() > 0 && System.nanoTime() < end) {
                        try { release.await(5, TimeUnit.MILLISECONDS); }
                        catch (InterruptedException ignored) { /* A DB call can outlive cancellation. */ }
                    }
                    check(release.getCount() == 0);
                };
                try {
                    m.field_msgId = storage.result = 42;
                    storedAfter(lease, storage, m);
                    check(inRead.await(5, TimeUnit.SECONDS));
                    f.resources.failStoredRelease = true;
                    f.registry.close();
                    check(!owner.active() && !owner.cleanupComplete() && !f.runtime.get().cleanupComplete());
                    check(f.resources.storedHooks.used() == 1 && f.resources.storedSlots.used() == 1);
                } finally { release.countDown(); }
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while (!owner.cleanupComplete() && System.nanoTime() < end) Thread.sleep(2);
                check(owner.cleanupComplete() && MESSAGE_CALLS.isEmpty() && !f.runtime.get().cleanupComplete());
                db.afterStoredClose = null;
                f.resources.failStoredRelease = false;
                f.registry.close();
                check(f.runtime.get().cleanupComplete() && f.resources.storedHooks.used() == 0
                        && f.resources.storedSlots.used() == 0 && f.resources.storedBytes.used() == 0);
            }
            var cache = new PlStoredMessageTap.Recent();
            var oldest = new PlStoredMessageTap.Stamp(null, null, 1, "a".repeat(512), 1, 0);
            cache.record(oldest, 100);
            check(cache.contains(oldest, 60_099) && !cache.contains(oldest, 60_100));
            for (int i = 2; i < 9; i++) cache.record(new PlStoredMessageTap.Stamp(null, null, i, "b".repeat(512), 1, 0), 101);
            check(!cache.contains(oldest, 102));
            var plan = new FeatureResourcePlan(FeatureDefinitions.all());
            check(plan.budget(ScriptPluginSettings.ID).cacheBytes() - ScriptPluginSettings.PLUS_MENU_STATE_BYTES
                            - ScriptPluginSettings.MESSAGE_MENU_STATE_BYTES - ScriptPluginSettings.PCM_M4A_STATE_BYTES
                             - ScriptPluginSettings.PL_ROOM_JOURNAL_BYTES - ScriptPluginSettings.PL_ROOM_HISTORY_BYTES == 32768
                    && plan.budget(ScriptPluginSettings.ID).cacheEntries() == 4 + ScriptPluginSettings.PL_ROOM_HISTORY_ROOMS);
        } finally {
            gp0.j1.STORE.f = oldDb;
            gp0.j1.MESSAGE_SERVICE.storage = oldStorage;
            MESSAGE_CALLS.clear();
            try (var children = Files.walk(root)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS PL stored Bb projection: real interpreter, late alias, worker-only bounded SQL, no PB fallback, ordinary/isolated peers, failed installs/release debt, three identity changes, reserved mailbox, 20 replacement generations and 8 KiB recent budget");
    }

    private static final String ROSTER_ROOM = "test@chatroom";

    private static void roomCommit(Fixture fixture, kh5.b0 db, String group, Runnable nativeWrite) throws Exception {
        var method = db.b.a.getClass().getMethod("updateWithOnConflict", String.class, ContentValues.class,
                String.class, String[].class, int.class);
        var observer = fixture.resources.roster.get(method);
        check(observer != null);
        ContentValues values = new ContentValues();
        values.put("chatroomname", group);
        values.put("memberlist", "committed roster");
        Object[] args = {"chatroom", values, "chatroomname=?", new String[]{group}, 0};
        int[] calls = {0};
        try {
            check(observer.invoke(new FeatureInvocation() {
                public Object receiver() { return db.b.a; }
                public int argumentCount() { return args.length; }
                public Object argument(int i) { return args[i]; }
                public void argument(int i, Object value) { throw new AssertionError("roster modified host input"); }
                public Object proceed() {
                    calls[0]++;
                    if (nativeWrite != null) nativeWrite.run();
                    return 1;
                }
                public Object proceedWith(Object target, Object[] input) { throw new AssertionError("roster changed native call"); }
            }).equals(1));
            check(calls[0] == 1);
        } catch (Throwable failure) { throw new AssertionError(failure); }
    }

    private static Object rosterInvoke(PluginOwner owner, String method, String member) throws Exception {
        var result = new AtomicReference<Object>();
        PluginCapabilitiesChecks.work(owner, () -> result.set(owner.invoke(method, member, true, 2000)));
        return result.get();
    }

    private static void refuseRoster(PluginOwner owner, String message) throws Exception {
        try { rosterInvoke(owner, "nick", "departed"); }
        catch (AssertionError failed) {
            for (Throwable cause = failed; cause != null; cause = cause.getCause())
                if (cause.getMessage() != null && cause.getMessage().contains(message)) return;
            throw failed;
        }
        throw new AssertionError("Expected guarded roster read: " + message);
    }

    private static void pauseMailbox(Fixture fixture, java.util.concurrent.Callable<Void> during) throws Exception {
        var entered = new CountDownLatch(1);
        var exit = new CountDownLatch(1);
        var barrier = fixture.resources.pool.submit(() -> {
            entered.countDown();
            check(exit.await(8, TimeUnit.SECONDS));
            return null;
        });
        try {
            check(entered.await(5, TimeUnit.SECONDS));
            during.call();
        } finally { exit.countDown(); }
        barrier.get(5, TimeUnit.SECONDS);
        fixture.flush();
    }

    private static void plRoomHistory() throws Exception {
        String join = "invited <link username=\"joined\" name=\"Arrived &amp; ready\"/>";
        check(PlRoomJoinNames.systemType(10000) && PlRoomJoinNames.systemType(65536 + 10002)
                && !PlRoomJoinNames.systemType(1) && !PlRoomJoinNames.systemType(-1));
        check(PlRoomJoinNames.from(ROSTER_ROOM, join).equals(Map.of("joined", "Arrived & ready")));
        check(PlRoomJoinNames.from(ROSTER_ROOM, join + " left the group chat").isEmpty());
        check(PlRoomJoinNames.from(ROSTER_ROOM, "INVITED <link username=\"x\" name=\"first pass wins\"/>"
                + "<link name=\"physically last\" username=\"x\"/>").equals(Map.of("x", "first pass wins")));
        check(PlRoomJoinNames.from(ROSTER_ROOM, "邀请 <link username=\"x\" name=\"wrong\"/>"
                + "<member username=\"x\" nickname=\"  \"/>").isEmpty());
        check(PlRoomJoinNames.from(ROSTER_ROOM, "invited <member nickname=\"Member\" username=\"m\"/>"
                + "<other username=\"n\" name=\"Generic\"/>").equals(Map.of("m", "Member", "n", "Generic")));

        Path test = Files.createTempDirectory("nice-pl-room-history-");
        Path root = test.resolve("Nice/脚本插件");
        var oldDb = gp0.j1.STORE.f;
        var oldStorage = gp0.j1.MESSAGE_SERVICE.storage;
        var db = new kh5.b0();
        gp0.j1.STORE.f = db;
        var storage = new com.tencent.mm.storage.f9(db);
        gp0.j1.MESSAGE_SERVICE.storage = storage;
        var nativeMessage = new com.tencent.mm.storage.e9();
        nativeMessage.field_talker = ROSTER_ROOM;
        nativeMessage.field_msgId = storage.result = 71;
        nativeMessage.field_type = 10000;
        var reads = new AtomicInteger();
        var names = new AtomicReference<>("Base");
        var members = new AtomicReference<>("present");
        var extras = new AtomicInteger();
        var wide = new AtomicBoolean();
        String wideNames = ("n".repeat(4096) + ";").repeat(2) + "n".repeat(4096);
        db.scriptRoom = (sql, args) -> {
            check(Looper.myLooper() != Looper.getMainLooper());
            if (sql.startsWith("PRAGMA ")) return List.of();
            if (sql.contains("JOIN chatroom c")) {
                reads.incrementAndGet();
                var rows = new ArrayList<Object[]>();
                rows.add(new Object[]{ROSTER_ROOM, "departed;present", "Before;Base", null});
                for (int i = 0; i < extras.get(); i++) rows.add(new Object[]{"extra" + i + "@chatroom",
                        wide.get() ? "member;other;third" : "member", wide.get() ? wideNames : "Seen", null});
                return rows;
            }
            if (!Arrays.equals(args, new String[]{ROSTER_ROOM})) return args.length == 1 && args[0].startsWith("extra")
                    ? Collections.singletonList(new Object[]{"member", "Seen", null}) : List.of();
            reads.incrementAndGet();
            return Collections.singletonList(new Object[]{members.get(), names.get(), null});
        };
        db.scriptProfile = (sql, args) -> List.of();
        db.scriptContactList = (sql, args) -> List.of();
        db.scriptStored = (sql, args) -> Collections.singletonList(new Object[]{71L, 101L, 10000, 0,
                nativeMessage.field_createTime, ROSTER_ROOM, join});
        try {
            writePlugin(root, "plain", PHASE2_HOST, "void onLoad(){}");
            writePlugin(root, "silent-pl", PHASE2_HOST, "nice.usePlCompatibility();\nvoid onLoad(){}");
            writePlugin(root, "roster", PHASE2_HOST, """
                    nice.usePlCompatibility();
                    void onLoad() {
                        if (!getGroupNickName("test@chatroom", "departed").equals("Before"))
                            throw new IllegalStateException("owner read before prewarm");
                    }
                    String nick(String id) { return getGroupNickName("test@chatroom", id); }
                    String member(String id) { return getGroupMemberName("test@chatroom", id); }
                    String display(String id) { return getFriendDisplayName(id, "test@chatroom"); }
                    String alias(String id) { return getFriendName(id, "test@chatroom"); }
                    Object details(String id) { return getGroupMemberListInfo("test@chatroom"); }
                    """);
            Application app = new Application() {
                @Override public java.io.File[] getExternalMediaDirs() { return new java.io.File[]{test.toFile()}; }
                @Override public android.content.pm.ApplicationInfo getApplicationInfo() {
                    var info = new android.content.pm.ApplicationInfo();
                    info.sourceDir = root.resolve("roster/main.java").toString();
                    return info;
                }
                @Override public android.content.pm.PackageManager getPackageManager() {
                    return new android.content.pm.PackageManager() {
                        @Override public android.content.pm.PackageInfo getPackageInfo(String pkg, int flags) {
                            var info = new android.content.pm.PackageInfo();
                            info.versionCode = 3180;
                            return info;
                        }
                    };
                }
            };
            String plain = ScriptPluginSettings.selection(Set.of("plain"));
            writePlugin(root, "receiver", PHASE2_HOST, """
                    nice.usePlCompatibility();
                    void onLoad() { useOnHandleMsg("stored"); }
                    void stored(Object message) {}
                    """);
            String both = ScriptPluginSettings.selection(Set.of("plain", "roster"));
            try (Fixture f = new Fixture(root, true, plain, app, true, true)) {
                waitStoredOwner(f, "plain", null);
                check(reads.get() == 0 && f.resources.roster.isEmpty());
                f.resources.failStoredInstall = true;
                HostPluginRuntime.configure(configuration(true, true, both));
                var owner = waitStoredOwner(f, "roster", null);
                check(f.resources.roster.size() == 7 && f.resources.storedInstalls == 1 && f.resources.storedObserver == null);
                check(f.resources.errors.stream().anyMatch(error -> error.getCause() instanceof IllegalStateException
                        && "fixture install fails".equals(error.getCause().getMessage())));
                f.resources.failStoredInstall = false;
                f.request(PluginProtocol.LIST);
                check(f.resources.storedInstalls == 1); // No periodic retry while only the old demand persists.
                String withReceiver = ScriptPluginSettings.selection(Set.of("plain", "roster", "receiver"));
                HostPluginRuntime.configure(configuration(true, true, withReceiver));
                var receiver = waitStoredOwner(f, "receiver", null);
                check(f.resources.storedInstalls == 2 && f.resources.storedObserver != null && f.resources.storedHooks.used() == 1);
                HostPluginRuntime.configure(configuration(true, true, both));
                waitStoredRetired(f, receiver);
                check(f.resources.roster.size() == 7 && f.resources.storedHooks.used() == 1 && f.resources.storedSlots.used() == 1);
                check(rosterInvoke(owner, "nick", "departed").equals("Before"));
                check(rosterInvoke(owner, "member", "departed").equals("Before"));
                check(rosterInvoke(owner, "display", "departed").equals("Before"));
                check(rosterInvoke(owner, "alias", "departed").equals("Before"));
                Object details = rosterInvoke(owner, "details", "");
                check(details instanceof List<?> rows && rows.size() == 1 && rows.get(0) instanceof Map<?, ?> row
                        && row.size() == 13 && row.get("groupNick").equals("Base"));
                roomCommit(f, db, ROSTER_ROOM, () -> names.set("Renamed"));
                f.flush();
                check(rosterInvoke(owner, "nick", "present").equals("Renamed"));
                check(rosterInvoke(owner, "nick", "departed").equals("Before"));
                storedAfter(f.resources.storedObserver, storage, nativeMessage);
                f.flush();
                check(db.storedReads == 1 && rosterInvoke(owner, "nick", "joined").equals("Arrived & ready"));
                nativeMessage.field_type = 1;
                storedAfter(f.resources.storedObserver, storage, nativeMessage);
                f.flush();
                check(db.storedReads == 1); // System-only subscriber must not read ordinary message bodies.
                f.resources.rejectRosterRelease = true;
                HostPluginRuntime.configure(configuration(true, true, plain));
                waitStoredRetired(f, owner);
                check(f.resources.rosterHooks.used() == 7 && f.resources.storedBytes.used() == 0
                        && f.resources.storedObserver == null && f.state("plain").equals("RUNNING"));
                f.resources.rejectRosterRelease = false;
                HostPluginRuntime.configure(configuration(true, true, both));
                var newOwner = waitStoredOwner(f, "roster", owner);
                check(f.resources.rosterInstalls == 14 && rosterInvoke(newOwner, "nick", "joined").equals(""));
                db.b.a = new com.tencent.wcdb.compat.SQLiteDatabase();
                refuseRoster(newOwner, "PL room history write database changed");
                f.runtime.get().resumed(new Activity());
                f.flush();
                check(f.resources.rosterInstalls == 21 && f.resources.rosterHooks.used() == 7
                        && rosterInvoke(newOwner, "nick", "departed").equals("Before"));
                pauseMailbox(f, () -> {
                    roomCommit(f, db, ROSTER_ROOM, () -> names.set("Intermediate"));
                    refuseRoster(newOwner, "PL room history not current");
                    roomCommit(f, db, ROSTER_ROOM, () -> names.set("Newest"));
                    return null;
                });
                check(rosterInvoke(newOwner, "nick", "present").equals("Newest"));
                refuseRoster(newOwner, "PL room history continuity unavailable");
                roomCommit(f, db, ROSTER_ROOM, () -> { members.set("another"); names.set("Still here"); });
                f.flush();
                check(rosterInvoke(newOwner, "nick", "present").equals("Newest"));
                refuseRoster(newOwner, "PL room history continuity unavailable");
                db.accountValue = "replacement-account";
                refuseRoster(newOwner, "Plugin account changed");
                f.runtime.get().resumed(new Activity());
                f.flush();
                check(f.resources.rosterInstalls == 28 && f.resources.rosterHooks.used() == 7);
                var nextDb = new kh5.b0();
                nextDb.accountValue = db.accountValue;
                nextDb.scriptRoom = db.scriptRoom;
                gp0.j1.STORE.f = nextDb;
                f.runtime.get().resumed(new Activity());
                f.flush();
                check(f.resources.rosterInstalls == 35 && f.resources.rosterHooks.used() == 7);
                pauseMailbox(f, () -> {
                    for (int i = 0; i < ScriptPluginSettings.PL_ROOM_HISTORY_PENDING; i++)
                        roomCommit(f, nextDb, "pending" + i + "@chatroom", null);
                    check(f.resources.rosterHooks.used() == 7 && f.resources.storedSlots.used() == 1);
                    roomCommit(f, nextDb, "overflow@chatroom", null);
                    return null;
                });
                check(f.resources.rosterHooks.used() == 0 && f.resources.storedSlots.used() == 0
                        && f.resources.storedBytes.used() == 0 && f.resources.storedObserver == null);
                check(f.state("plain").equals("RUNNING") && f.resources.reinstall.get() == 0);
                HostPluginRuntime.configure(configuration(true, true, plain));
                waitStoredRetired(f, newOwner);
                extras.set(ScriptPluginSettings.PL_ROOM_HISTORY_ROOMS - 1);
                HostPluginRuntime.configure(configuration(true, true, both));
                var capped = waitStoredOwner(f, "roster", newOwner);
                check(f.resources.storedSlots.used() == ScriptPluginSettings.PL_ROOM_HISTORY_ROOMS);
                roomCommit(f, nextDb, "extra0@chatroom", null);
                f.flush();
                check(f.resources.storedSlots.used() == ScriptPluginSettings.PL_ROOM_HISTORY_ROOMS);
                roomCommit(f, nextDb, "extra-over-limit@chatroom", null);
                f.flush();
                check(f.resources.storedSlots.used() == 0 && f.resources.rosterHooks.used() == 0);
                HostPluginRuntime.configure(configuration(true, true, plain));
                waitStoredRetired(f, capped);
                wide.set(true); // Within scan row and input limits, but beyond the retained byte budget.
                HostPluginRuntime.configure(configuration(true, true, ScriptPluginSettings.selection(Set.of("plain", "silent-pl"))));
                waitStoredOwner(f, "silent-pl", null);
                check(f.resources.storedSlots.used() == 0 && f.resources.storedBytes.used() == 0
                        && f.resources.rosterHooks.used() == 0 && f.resources.storedObserver == null);
                check(f.state("plain").equals("RUNNING"));
                f.registry.close();
                check(f.resources.rosterHooks.used() == 0 && f.resources.storedSlots.used() == 0);
            }
        } finally {
            gp0.j1.STORE.f = oldDb;
            gp0.j1.MESSAGE_SERVICE.storage = oldStorage;
            try (var children = Files.walk(test)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS PL room history: five interpreter APIs, statement/Bb observers, rapid commit/recovery, account and read/write DB changes, pending/row/byte capacity, cleanup debt, bounded ABI doubles");
    }

    private static boolean noticeCall(PluginOwner owner, String method, Object position) throws Exception {
        AtomicReference<Boolean> result = new AtomicReference<>();
        PluginCapabilitiesChecks.work(owner, () -> result.set((Boolean) owner.invoke(method, position, true, 2000)));
        return result.get();
    }

    @SuppressWarnings("unchecked")
    private static void plNoticeDispatch() throws Exception {
        Path root = Files.createTempDirectory("nice-pl-notice-");
        try {
            Path plugin = Files.createDirectory(root.resolve("demo"));
            Files.writeString(plugin.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
            Files.writeString(plugin.resolve("main.java"), """
                    nice.usePlCompatibility();
                    boolean notice(event) { return showModuleDialog("fixture title", "fixture body"); }
                    boolean positioned(event) { return showModuleDialog(null, "fixture body", event); }
                    void attachNative(event) { nice.ui().attach(event); }
                    """);
            try (Fixture f = new Fixture(root, true)) {
                HostPluginRuntime runtime = f.runtime.get();
                var field = HostPluginRuntime.class.getDeclaredField("hosts");
                field.setAccessible(true);
                PluginOwner owner = ((Map<String, PluginOwner>) field.get(runtime)).get("demo");
                HostScriptChecks.awaitRunning(owner, f.resources.errors);
                android.app.Activity first = new android.app.Activity(), second = new android.app.Activity();
                android.app.AlertDialog.latest = null;
                android.os.Handler.deferPosts = true;
                try {
                    check(!noticeCall(owner, "notice", null) && android.os.Handler.queuedPosts() == 0);
                    runtime.resumed(first);
                    check(noticeCall(owner, "notice", null) && android.app.AlertDialog.latest == null);
                    android.os.Handler.drainPosts();
                    var firstShown = android.app.AlertDialog.latest;
                    check(firstShown.shows == 1 && firstShown.context == first
                            && firstShown.title.equals("fixture title") && firstShown.message.equals("fixture body"));
                    check(noticeCall(owner, "positioned", "top"));
                    runtime.resumed(second);
                    android.os.Handler.drainPosts();
                    check(android.app.AlertDialog.latest == firstShown);
                    check(noticeCall(owner, "positioned", "centre"));
                    android.os.Handler.drainPosts();
                    var secondShown = android.app.AlertDialog.latest;
                    check(secondShown != firstShown && secondShown.shows == 1 && secondShown.context == second
                            && secondShown.title.equals(""));
                    check(PlScriptCompatibility.dialogGravity("\u3000TOP\u00a0")
                            == (android.view.Gravity.TOP | android.view.Gravity.CENTER_HORIZONTAL));
                    check(PlScriptCompatibility.dialogGravity("居中") == android.view.Gravity.CENTER);
                    check(PlScriptCompatibility.dialogGravity(null) == (android.view.Gravity.BOTTOM | android.view.Gravity.CENTER_HORIZONTAL));
                    check(PlScriptCompatibility.dialogGravity("x".repeat(65)) == PlScriptCompatibility.dialogGravity(null));

                    android.os.Handler.rejectPosts = true;
                    check(!noticeCall(owner, "notice", null));
                    android.os.Handler.rejectPosts = false;
                    for (int i = 0; i < 16; i++) check(noticeCall(owner, "notice", null));
                    check(!noticeCall(owner, "notice", null) && android.os.Handler.queuedPosts() == 16);
                    var third = new android.app.Activity();
                    runtime.resumed(third);
                    android.os.Handler.drainPosts();
                    check(android.app.AlertDialog.latest == secondShown && f.resources.errors.isEmpty());

                    var nativeDialog = new android.app.Dialog();
                    owner.synchronous("attachNative", nativeDialog);
                    check(noticeCall(owner, "notice", null));
                    android.os.Handler.drainPosts();
                    var fourth = android.app.AlertDialog.latest;
                    check(fourth.shows == 1);
                    check(noticeCall(owner, "notice", null));
                    android.os.Handler.drainPosts();
                    check(android.app.AlertDialog.latest.shows == 0 && f.resources.errors.size() == 1);
                    fourth.dismiss();
                    android.app.AlertDialog.failNextShow = true;
                    check(noticeCall(owner, "notice", null));
                    android.os.Handler.drainPosts();
                    check(android.app.AlertDialog.latest.shows == 0 && android.app.AlertDialog.latest.dismisses == 1
                            && f.resources.errors.size() == 2);
                    check(noticeCall(owner, "notice", null));
                    android.os.Handler.drainPosts();
                    var lastShown = android.app.AlertDialog.latest;
                    check(lastShown.shows == 1 && owner.active());
                    check(noticeCall(owner, "notice", null));
                    owner.close();
                    android.os.Handler.drainPosts();
                    check(android.app.AlertDialog.latest == lastShown && lastShown.dismissed && nativeDialog.dismissed
                            && firstShown.dismissed && secondShown.dismissed && f.resources.errors.size() == 2);
                } finally {
                    android.os.Handler.rejectPosts = false;
                    android.os.Handler.deferPosts = false;
                    android.os.Handler.drainPosts();
                    android.app.AlertDialog.failNextShow = false;
                    android.app.AlertDialog.latest = null;
                }
            }
        } finally {
            try (var children = Files.walk(root)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS PL notice overloads: real interpreter, positions, owner/activity changes, shared UI quotas, show rollback and close; no platform window");
    }

    private static final List<Object> dialogReplies = new ArrayList<>();
    private static volatile CountDownLatch dialogBusy, dialogRelease;

    public static void recordDialogReply(Object value) {
        check(Looper.myLooper() == Looper.getMainLooper());
        dialogReplies.add(value);
    }

    public static void holdDialogInvocation() throws InterruptedException {
        dialogBusy.countDown();
        check(dialogRelease.await(5, TimeUnit.SECONDS));
    }

    private static android.app.AlertDialog openPlDialog(PluginOwner owner, String mode) throws Exception {
        var previous = android.app.AlertDialog.latest;
        check(noticeCall(owner, "openDialog", mode));
        Handler.drainPosts();
        var dialog = android.app.AlertDialog.latest;
        if (dialog == null || dialog == previous || dialog.shows != 1) {
            throw new AssertionError("did not show fixture dialog: " + mode);
        }
        return dialog;
    }

    @SuppressWarnings("unchecked")
    private static void plDialogDispatch() throws Exception {
        Path root = Files.createTempDirectory("nice-pl-dialog-");
        try {
            Path plugin = Files.createDirectory(root.resolve("demo"));
            Files.writeString(plugin.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
            Files.writeString(plugin.resolve("main.java"), """
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.PluginHostChecks;
                    void accept(Object v) { PluginHostChecks.recordDialogReply(v); }
                    List options() { List values = new ArrayList(); values.add("first"); values.add(null); values.add(17); return values; }
                    boolean openDialog(Object kind) {
                        switch ((String) kind) {
                            case "confirm":
                                return showModuleConfirmDialog("confirm", "message", new Consumer() {
                                    public void accept(Boolean v) { PluginHostChecks.recordDialogReply(v); }
                                });
                            case "confirm-pos": return showModuleConfirmDialog(null, null, "center", this);
                            case "null-callback": return showModuleConfirmDialog("confirm", "message", null);
                            case "input": return showModuleInputDialog("input", "summary", "x".repeat(4005), "hint", this);
                            case "input-pos": return showModuleInputDialog("input", null, null, null, "top", new Consumer() {
                                public void accept(String v) { PluginHostChecks.recordDialogReply(v); }
                            });
                            case "choice":
                                List labels = options();
                                boolean posted = showModuleChoiceDialog("choice", "help", labels, this);
                                labels.set(0,"changed since submission");
                                return posted;
                            case "choice-pos": return showModuleChoiceDialog("choice", "", options(), "bottom", new Consumer() {
                                public void accept(Integer v) { PluginHostChecks.recordDialogReply(v); }
                            });
                            case "choice-empty": return showModuleChoiceDialog("choice", "", new ArrayList(), this);
                            case "multi":
                                Set picks = new LinkedHashSet(); picks.add(2.8); picks.add(-1); picks.add("1");
                                boolean multi = showModuleMultiChoiceDialog("multi", "select", options(), picks, this);
                                picks.clear();
                                return multi;
                            case "multi-pos": return showModuleMultiChoiceDialog("multi", "", options(), null, "top", new Consumer() {
                                public void accept(Set v) { PluginHostChecks.recordDialogReply(v); }
                            });
                            default: throw new AssertionError("unknown fixture action");
                        }
                    }
                    boolean tryCallback(Object candidate) {
                        try { return showModuleConfirmDialog("confirm", "test", (Consumer) candidate); }
                        catch (IllegalArgumentException rejected) { return false; }
                    }
                    boolean invalidList(Object list) {
                        try { return showModuleChoiceDialog("choice", "", (List) list, this); }
                        catch (IllegalArgumentException rejected) { return false; }
                    }
                    void holdDialog() { PluginHostChecks.holdDialogInvocation(); }
                    """);
            try (Fixture f = new Fixture(root, true)) {
                HostPluginRuntime runtime = f.runtime.get();
                var field = HostPluginRuntime.class.getDeclaredField("hosts");
                field.setAccessible(true);
                PluginOwner owner = ((Map<String, PluginOwner>) field.get(runtime)).get("demo");
                HostScriptChecks.awaitRunning(owner, f.resources.errors);
                Activity first = new Activity(), second = new Activity();
                Handler.deferPosts = true;
                try {
                    check(!noticeCall(owner, "openDialog", "confirm"));
                    runtime.resumed(first);
                    var accepted = openPlDialog(owner, "confirm");
                    accepted.confirm(); accepted.cancelButton(); accepted.dismiss();
                    check(dialogReplies.equals(List.of(true))); dialogReplies.clear();
                    var denied = openPlDialog(owner, "confirm-pos");
                    denied.cancelButton(); denied.confirm();
                    openPlDialog(owner, "confirm").dismiss();
                    openPlDialog(owner, "null-callback").confirm();
                    check(dialogReplies.equals(List.of(false, false))); dialogReplies.clear();

                    var editor = openPlDialog(owner, "input");
                    var text = (android.widget.EditText) editor.content;
                    check(text.length() == 4000 && text.caret == 4000 && text.singleLine && "hint".equals(text.hint));
                    text.setText("\u3000fixture\u00a0 "); editor.confirm();
                    openPlDialog(owner, "input-pos").cancelButton();
                    openPlDialog(owner, "input-pos").confirm();
                    check(dialogReplies.equals(List.of("fixture", ""))); dialogReplies.clear();

                    var choice = openPlDialog(owner, "choice");
                    check(Arrays.equals(choice.items, new String[]{"first", "", "17"}));
                    var header = (android.widget.LinearLayout) choice.header;
                    check(header.children.size() == 2 && "help".equals(((android.widget.TextView) header.children.get(1)).getText()));
                    choice.choose(1); choice.choose(2);
                    openPlDialog(owner, "choice-pos").choose(2);
                    check(!noticeCall(owner, "openDialog", "choice-empty"));
                    check(dialogReplies.equals(List.of(1, 2))); dialogReplies.clear();

                    var multi = openPlDialog(owner, "multi");
                    check(Arrays.equals(multi.checked, new boolean[]{false, false, true}));
                    multi.toggle(0, true); multi.toggle(2, false); multi.toggle(1, true); multi.confirm();
                    check(dialogReplies.equals(List.of(Set.of(0, 1))));
                    check(new ArrayList<>((Set<?>) dialogReplies.get(0)).equals(List.of(0, 1)));
                    dialogReplies.clear();
                    openPlDialog(owner, "multi-pos").confirm();
                    openPlDialog(owner, "multi-pos").cancelButton();
                    check(dialogReplies.equals(List.of(Set.of()))); dialogReplies.clear();

                    Consumer<Object> javaCallback = PluginHostChecks::recordDialogReply;
                    var foreign = new bsh.Interpreter();
                    Object foreignCallback = foreign.eval("new java.util.function.Consumer() { public void accept(Object value) { } }");
                    check(!noticeCall(owner, "tryCallback", javaCallback));
                    check(!noticeCall(owner, "tryCallback", foreignCallback));
                    check(!noticeCall(owner, "invalidList", Collections.nCopies(129, "too many")));
                    check(!noticeCall(owner, "invalidList", List.of("x".repeat(257))));
                    check(Handler.queuedPosts() == 0 && f.resources.errors.isEmpty());

                    var oldPage = openPlDialog(owner, "confirm");
                    runtime.resumed(second);
                    oldPage.confirm();
                    check(dialogReplies.isEmpty());

                    var busy = openPlDialog(owner, "confirm");
                    dialogBusy = new CountDownLatch(1);
                    dialogRelease = new CountDownLatch(1);
                    Future<?> held = owner.execute(() -> owner.invoke("holdDialog", null, false, 2000));
                    try {
                        check(dialogBusy.await(5, TimeUnit.SECONDS));
                        busy.confirm();
                        check(f.resources.errors.size() == 1 && dialogReplies.isEmpty());
                    } finally { dialogRelease.countDown(); held.get(5, TimeUnit.SECONDS); }
                    busy.dismiss();
                    check(dialogReplies.isEmpty() && owner.active());

                    android.app.AlertDialog.failNextShow = true;
                    check(noticeCall(owner, "openDialog", "confirm"));
                    Handler.drainPosts();
                    check(f.resources.errors.size() == 2 && dialogReplies.isEmpty());
                    var stale = openPlDialog(owner, "confirm");
                    stale.failDismiss = true;
                    owner.close(); Handler.drainPosts();
                    check(!stale.dismissed && f.resources.errors.size() == 3 && dialogReplies.isEmpty());
                    stale.failDismiss = false;
                    owner.close(); Handler.drainPosts();
                    stale.confirm();
                    check(stale.dismissed && dialogReplies.isEmpty());
                } finally {
                    Handler.deferPosts = false;
                    Handler.drainPosts();
                    dialogReplies.clear();
                    android.app.AlertDialog.latest = null;
                    android.app.AlertDialog.failNextShow = false;
                }
            }
        } finally {
            try (var children = Files.walk(root)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS PL dialog result overloads: real interpreter, typed and lexical callbacks, all result/cancel paths, owned gate, stale page/owner, show/dismiss failure; widgets are explicit doubles");
    }

    private static final Map<String, String> moduleSeen = new ConcurrentHashMap<>();

    public static void recordModuleMetadata(String id, String host, String module) {
        check("fixture-host-label".equals(host));
        moduleSeen.put(id, module);
    }

    @SuppressWarnings("unchecked")
    private static void plModuleMetadata() throws Exception {
        for (String mode : List.of("ordinary", "nice", "foreign", "missing")) {
            Path tree = Files.createTempDirectory("nice-module-version-");
            try {
                var selected = mode.equals("ordinary") ? Set.of("demo") : Set.of("demo", "pl2");
                for (String id : selected) {
                    Path home = Files.createDirectory(tree.resolve(id));
                    Files.writeString(home.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
                    Files.writeString(home.resolve("main.java"), mode.equals("ordinary") ? "void onLoad() {}" : """
                            nice.usePlCompatibility();
                            import com.nice.mm.runtime.plugin.PluginHostChecks;
                            void onLoad() { PluginHostChecks.recordModuleMetadata(pluginId, hostVerName, moduleVer); }
                            """);
                }
                var calls = new AtomicInteger();
                var manager = new android.content.pm.PackageManager() {
                    @Override public android.content.pm.PackageInfo getPackageInfo(String name, int flags) {
                        var info = new android.content.pm.PackageInfo();
                        info.versionName = "fixture-host-label";
                        return info;
                    }
                    @Override public android.content.pm.PackageInfo getPackageArchiveInfo(String path, int flags) {
                        check(Looper.myLooper() != Looper.getMainLooper());
                        check(MODULE_ARCHIVE.equals(path) && flags == 0);
                        calls.incrementAndGet();
                        if (mode.equals("missing")) throw new SecurityException("sample unavailable");
                        var info = new android.content.pm.PackageInfo();
                        info.packageName = mode.equals("nice") ? "com.nice.mm" : "fixture.foreign";
                        info.versionName = "fixture-module-release";
                        return info;
                    }
                };
                Application app = new Application() {
                    @Override public android.content.pm.PackageManager getPackageManager() { return manager; }
                };
                try (Fixture f = new Fixture(tree, true, ScriptPluginSettings.selection(selected), app, false)) {
                    var field = HostPluginRuntime.class.getDeclaredField("hosts");
                    field.setAccessible(true);
                    var hosts = (Map<String, PluginOwner>) field.get(f.runtime.get());
                    for (String id : selected) HostScriptChecks.awaitRunning(hosts.get(id), f.resources.errors);
                    if (mode.equals("ordinary")) {
                        check(calls.get() == 0 && moduleSeen.isEmpty());
                    } else {
                        String expected = mode.equals("nice") ? "fixture-module-release" : "";
                        check(calls.get() == 1 && moduleSeen.equals(Map.of("demo", expected, "pl2", expected)));
                    }
                    check(f.resources.errors.isEmpty());
                }
            } finally {
                moduleSeen.clear();
                try (var children = Files.walk(tree)) {
                    for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
                }
            }
        }
        System.out.println("PASS PL module metadata: real interpreter, one off-main read for two opted-in owners, own package only, absent/failing and plain host");
    }

    private static final AtomicInteger STARTUP_BODIES = new AtomicInteger(), STARTUP_LOADS = new AtomicInteger(), STARTUP_UNLOADS = new AtomicInteger();
    public static int recordStartupBody() { return STARTUP_BODIES.incrementAndGet(); }
    public static void recordStartupLoad() { STARTUP_LOADS.incrementAndGet(); }
    public static void recordStartupUnload() { STARTUP_UNLOADS.incrementAndGet(); }

    private static void startupReload() throws Exception {
        Path root = Files.createTempDirectory("nice-pl-startup-reload-");
        try {
            Path plugin = Files.createDirectory(root.resolve("demo"));
            Files.writeString(plugin.resolve("info.prop"), "runtime=host\napi=2\nprocess=main\n");
            Files.writeString(plugin.resolve("main.java"), """
                    nice.usePlCompatibility();
                    import com.nice.mm.runtime.plugin.PluginHostChecks;
                    int generation = PluginHostChecks.recordStartupBody();
                    if (generation == 1) { reloadPlugin(); reloadPlugin(); }
                    void onLoad() { PluginHostChecks.recordStartupLoad(); if (generation == 1) reloadPlugin(); }
                    void onUnload() { PluginHostChecks.recordStartupUnload(); }
                    """);
            try (Fixture f = new Fixture(root, true)) {
                long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                while ((STARTUP_LOADS.get() < 2 || !f.state().equals("RUNNING"))
                        && System.nanoTime() < deadline) Thread.sleep(2);
                check(STARTUP_BODIES.get() == 2 && STARTUP_LOADS.get() == 2 && STARTUP_UNLOADS.get() == 1);
                check(f.state().equals("RUNNING") && f.resources.errors.isEmpty());
            }
        } finally {
            try (var children = Files.walk(root)) {
                for (Path child : children.sorted(Comparator.reverseOrder()).toList()) Files.delete(child);
            }
        }
        System.out.println("PASS PL startup self-reload: top-level and onLoad requests coalesce; initial onLoad completes, old onUnload precedes one replacement");
    }

    private static Map<String, Object> configuration(
            boolean enabled, boolean startup, String selected) {
        Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        values.put(ScriptPluginSettings.ENABLED.id(), enabled);
        values.put(ScriptPluginSettings.SELECTED.id(), selected);
        return values;
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
