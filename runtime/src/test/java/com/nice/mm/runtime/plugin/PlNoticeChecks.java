package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.ScriptPluginSettings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

/** Actual interpreter and owner, Android notification/intent fixtures only. */
public final class PlNoticeChecks {
    private static final String BODY = "fixture-body";
    private static final String SCRIPT = """
            void send(String body) { notify("plugin-title", body); }
            void fill(String body) { for (int i=0; i<10; i++) notify("entry-" + i, body); }
            void openSettings() { notify(null, null); }
            """;
    private record Id(String tag, int id) {}
    private static final class Manager extends NotificationManager {
        final Map<Id, Notification> live = new ConcurrentHashMap<>();
        final List<Notification> attempted = new CopyOnWriteArrayList<>();
        final CountDownLatch blocked = new CountDownLatch(1), unblocked = new CountDownLatch(1);
        volatile Thread cleanupThread;
        volatile boolean failPublish, blockPublish;
        volatile Id failCancel;
        volatile NotificationChannel channel;
        @Override public void createNotificationChannel(NotificationChannel channel) {
            check(Looper.myLooper() != Looper.getMainLooper());
            this.channel = channel;
        }
        @Override public void notify(String tag, int id, Notification n) {
            check(Looper.myLooper() != Looper.getMainLooper());
            live.put(new Id(tag,id), n); attempted.add(n);
            if (blockPublish) {
                blocked.countDown();
                long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                boolean interrupted = false;
                try {
                    while (unblocked.getCount() != 0 && System.nanoTime() < end) {
                        try { unblocked.await(200,TimeUnit.MILLISECONDS); }
                        catch (InterruptedException cancelled) { interrupted = true; }
                    }
                } finally { if (interrupted) Thread.currentThread().interrupt(); }
            }
            if (failPublish) throw new IllegalStateException("private platform error " + n.body);
        }
        @Override public void cancel(String tag, int id) {
            check(Looper.myLooper() != Looper.getMainLooper());
            cleanupThread = Thread.currentThread();
            Id target = new Id(tag, id);
            if (target.equals(failCancel)) throw new IllegalStateException("private cancel error");
            live.remove(target);
        }
        int count(String id) { return (int) live.keySet().stream().filter(k -> k.tag().equals("Nice.Script." + id)).count(); }
        Id key(String id) { return live.keySet().stream().filter(k -> k.tag().equals("Nice.Script." + id)).findFirst().orElseThrow(); }
    }

    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();
        List<Throwable> errors = new CopyOnWriteArrayList<>();
        var registry = new FeatureRegistry(ConfigSchema.standard(), new PluginCapabilitiesChecks.Resources(), "com.tencent.mm", errors::add);
        AtomicReference<FeatureContext> feature = new AtomicReference<>();
        registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals("script_plugins")).findFirst().orElseThrow(), feature::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(), true), 3180L);
        Manager manager = new Manager();
        Application app = new Application() {
            @Override public Object getSystemService(String name) { return Context.NOTIFICATION_SERVICE.equals(name) ? manager : null; }
        };
        Path root = Files.createTempDirectory("nice-pl-notice-");
        Id foreign = new Id("foreign", 8);
        manager.live.put(foreign, new Notification());
        PluginOwner plain = launch(feature.get(), app, root, "plain", false, errors);
        try {
            PluginCapabilitiesChecks.work(plain, () -> PluginCapabilitiesChecks.reject(() -> plain.invoke("send", BODY, true, 2000)));
            check(manager.attempted.isEmpty());
        } finally { plain.close(); HostScriptChecks.awaitOwnerExit(plain); }
        PluginOwner a = launch(feature.get(), app, root, "a", true, errors);
        PluginOwner b = launch(feature.get(), app, root, "b", true, errors);
        try {
            command(a, "send", BODY);
            command(b, "send", "other");
            check(manager.channel.id.equals("Nice_script_plugin_notice") && manager.channel.importance == NotificationManager.IMPORTANCE_HIGH);
            Notification first = manager.live.get(manager.key("a"));
            check(first.title.equals("plugin-title") && first.body.equals(BODY) && first.ticker.equals(BODY));
            check(first.icon != 0 && first.autoCancel && first.channel.equals(manager.channel.id));
            check(first.intent.code != manager.live.get(manager.key("b")).intent.code);
            check((first.intent.flags & PendingIntent.FLAG_IMMUTABLE) != 0);
            Intent open = first.intent.intent;
            check(open.className.equals("com.tencent.mm.ui.LauncherUI") && open.packageName.equals(app.getPackageName()));
            check(open.flags == (Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
            check(!open.getExtras().containsKey("Chat_User"));
            check(a.openPlSettings());
            PluginCapabilitiesChecks.work(a, () -> {});
            check(manager.attempted.get(manager.attempted.size()-1).body.equals(""));
            command(a, "send", "x".repeat(4097));
            check(manager.count("a") == 2);
            command(a, "fill", BODY);
            check(manager.count("a") == 8 && manager.count("b") == 1 && manager.live.containsKey(foreign));
            check(first.intent.cancelled.getCount() == 0);
            manager.failPublish = true;
            command(a, "send", BODY);
            manager.failPublish = false;
            check(manager.attempted.get(manager.attempted.size()-1).intent.cancelled.getCount() == 0 && manager.count("a") == 7);
            check(errors.size()==1 && errors.get(0).getMessage().equals("PL notification publish failed"));
            errors.clear();
            manager.failCancel = manager.key("a");
            Notification stalled = manager.live.get(manager.failCancel);
            a.close();
            await(() -> !cleanupQueued(a));
            check(!a.cleanupComplete() && manager.count("a")==1 && stalled.intent.cancelled.getCount()==0);
            check(manager.cleanupThread != Thread.currentThread());
            check(errors.size()==1 && errors.get(0).getMessage().equals("PL notification cancellation failed"));
            errors.clear();
            manager.failCancel = null;
            a.close(); HostScriptChecks.awaitOwnerExit(a);
            check(manager.count("a")==0 && manager.count("b")==1 && manager.live.containsKey(foreign));
        } finally { manager.failCancel = null; a.close(); b.close(); HostScriptChecks.awaitOwnerExit(a); HostScriptChecks.awaitOwnerExit(b); }
        PluginOwner late = launch(feature.get(), app, root, "late", true, errors);
        try {
            manager.blockPublish = true;
            PluginCapabilitiesChecks.work(late, () -> late.invoke("send", BODY, true, 2000));
            check(manager.blocked.await(3,TimeUnit.SECONDS));
            late.close();
            check(!late.cleanupComplete());
            manager.unblocked.countDown();
            HostScriptChecks.awaitOwnerExit(late);
            check(manager.count("late")==0 && manager.live.containsKey(foreign));
        } finally { manager.unblocked.countDown(); late.close(); HostScriptChecks.awaitOwnerExit(late); manager.blockPublish=false; }
        for (int i=0; i<20; i++) {
            PluginOwner first = launch(feature.get(), app, root, i%2==0 ? "a" : "b", true, errors);
            PluginOwner second = launch(feature.get(), app, root, i%2==0 ? "b" : "a", true, errors);
            try {
                command(first,"send",BODY); command(second,"send",BODY);
                first.close(); HostScriptChecks.awaitOwnerExit(first);
                check(manager.count(second.id)==1 && manager.live.containsKey(foreign));
            } finally { first.close(); second.close(); HostScriptChecks.awaitOwnerExit(first); HostScriptChecks.awaitOwnerExit(second); }
        }
        check(errors.isEmpty() && manager.live.keySet().equals(java.util.Set.of(foreign)));
        System.out.println("PASS PL notify: main process prelude, worker publication/cleanup, isolated tags, capacity, partial failure/retry, in-flight rollback, 20 dual-owner rounds (Android doubles)");
    }

    private static boolean cleanupQueued(PluginOwner owner) {
        try {
            var af = PluginOwner.class.getDeclaredField("api"); af.setAccessible(true);
            var nf = PluginApi.class.getDeclaredField("plNotice"); nf.setAccessible(true);
            var field = PlScriptNotice.class.getDeclaredField("cleanupQueued"); field.setAccessible(true);
            Object notice = nf.get(af.get(owner));
            synchronized (notice) { return field.getBoolean(notice); }
        } catch (ReflectiveOperationException e) { throw new AssertionError(e); }
    }
    private static PluginOwner launch(FeatureContext feature, Application app, Path root, String id, boolean pl, List<Throwable> errors) throws Exception {
        var owner = new PluginOwner(feature, app, id, root, (key,state) -> {});
        owner.start((pl ? "nice.usePlCompatibility();\n" : "") + SCRIPT);
        HostScriptChecks.awaitRunning(owner, errors);
        return owner;
    }
    private static void command(PluginOwner p,String name,String value) throws Exception {
        PluginCapabilitiesChecks.work(p, () -> p.invoke(name, value, true, 2000));
        PluginCapabilitiesChecks.work(p, () -> {});
    }
    private static void await(BooleanSupplier ready) throws InterruptedException {
        long end = System.nanoTime()+TimeUnit.SECONDS.toNanos(3);
        while (!ready.getAsBoolean() && System.nanoTime()<end) Thread.sleep(2);
        check(ready.getAsBoolean());
    }
    private static void check(boolean ok) { if (!ok) throw new AssertionError(); }
}
