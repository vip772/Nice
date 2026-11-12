package com.nice.mm.runtime.plugin;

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
    private static final class Resources implements FeatureResources, AutoCloseable {
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final ThreadPoolExecutor pool =
                new ThreadPoolExecutor(1, 1, 0, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(8));
        final AtomicInteger reinstall = new AtomicInteger();

        public TaskOwner tasks(String id, Consumer<Throwable> errors) {
            return new TaskOwner(pool, 2, errors);
        }

        public <K, V> BudgetCache<K, V> cache(String id) {
            throw new UnsupportedOperationException();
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

        public void requestReinstallation(String id) {
            reinstall.incrementAndGet();
        }

        public void close() throws Exception {
            pool.shutdownNow();
            check(pool.awaitTermination(5, TimeUnit.SECONDS));
        }
    }

    private static final class Fixture implements AutoCloseable {
        final Application app = new Application();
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
                    feature -> runtime.set(HostPluginRuntime.open(feature, app, directory)));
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
            AtomicReference<Bundle> value = new AtomicReference<>();
            AtomicInteger code = new AtomicInteger(-1);
            Bundle data = new Bundle();
            data.putInt("action", action);
            data.putString("id", action == PluginProtocol.LIST ? "" : "demo");
            data.putParcelable(
                    "reply",
                    new ResultReceiver(null) {
                        protected void onReceiveResult(int result, Bundle reply) {
                            code.set(result);
                            value.set(reply);
                        }
                    });
            HostPluginRuntime.request(data);
            flush();
            check(code.get() == 0);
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
            check(f.app.bindings.isEmpty());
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
        hybrid(directory);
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
                "PASS production host/registry/catalog/task lifecycle: default manual start,"
                    + " startup load, missing attachment/removal, worker-before-ready, bounded"
                    + " detached event, recursion suppression, selected removal, old-token denial,"
                    + " reload, drained-before-death hold, broker-death hold, close/retry and 20"
                    + " cycles (IPC/UI doubles)");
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
    private static Map<String, Object> configuration(
            boolean enabled, boolean startup, String selected) {
        Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        values.put(ScriptPluginSettings.ENABLED.id(), enabled);
        values.put(ScriptPluginSettings.RUN_ON_START.id(), startup);
        values.put(ScriptPluginSettings.SELECTED.id(), selected);
        return values;
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
