package com.nice.mm.runtime.plugin;

import android.content.*;
import android.os.*;

import java.util.*;
import java.util.concurrent.*;

/**
 * Production broker/isolated-service bodies on deterministic platform doubles, no Android
 * acceptance.
 */
public final class PluginServiceChecks {
    public static void main(String[] args) throws Exception {
        if (args.length > 0) {
            watchdog();
            return;
        }
        for (int i = 0; i < 20; i++) {
            broker();
            isolated();
        }
        System.out.println(
                "PASS production plugin broker/isolated services: UID/session authentication,"
                    + " four-slot cap, separate bindings, per-plugin stop/death isolation, shutdown"
                    + " acknowledgement after death, late/dead callbacks, 20 cycles,"
                    + " load/event/unload and watchdog cancellation (platform doubles)");
    }

    private static void broker() throws Exception {
        PluginBrokerService broker = new PluginBrokerService();
        broker.onCreate();
        Messenger input = new Messenger(broker.onBind(new Intent()));
        List<Message> received = new ArrayList<>();
        Messenger host =
                new Messenger(
                        new Handler(
                                Looper.getMainLooper(),
                                message -> {
                                    received.add(message);
                                    return true;
                                }));
        send(input, host, 999, PluginProtocol.LOAD, "denied", "void onLoad(){}");
        check(broker.bindings.isEmpty());
        for (int i = 0; i < 4; i++)
            send(input, host, 200, PluginProtocol.LOAD, "plugin" + i, "void onLoad(){}");
        check(broker.bindings.size() == 4);
        List<ServiceConnection> connections = List.copyOf(broker.bindings.keySet());
        List<Messenger> workers = new ArrayList<>();
        List<List<Message>> work = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            List<Message> messages = new ArrayList<>();
            work.add(messages);
            Messenger worker =
                    new Messenger(
                            new Handler(
                                    Looper.getMainLooper(),
                                    message -> {
                                        messages.add(message);
                                        return true;
                                    }));
            workers.add(worker);
            connections
                    .get(i)
                    .onServiceConnected(new ComponentName("test", "worker"), worker.getBinder());
            check(messages.isEmpty());
            String workerId = "plugin" + i;
            Message offer =
                    received.stream()
                            .filter(
                                    message ->
                                            message.what == PluginProtocol.WORKER
                                                    && message.getData()
                                                            .getString("id", "")
                                                            .equals(workerId))
                            .findFirst()
                            .orElseThrow();
            check(offer.getData().getBinder("worker") == worker.getBinder());
            send(input, host, 200, PluginProtocol.READY, workerId, null);
            check(messages.size() == 1 && messages.get(0).what == PluginProtocol.LOAD);
            Message loaded = Message.obtain(null, PluginProtocol.STATUS);
            Bundle state = new Bundle();
            state.putString("state", "RUNNING");
            loaded.setData(state);
            messages.get(0).replyTo.send(loaded);
        }
        send(input, host, 200, PluginProtocol.LOAD, "fifth", "void onLoad(){}");
        check(
                broker.bindings.size() == 4
                        && received.stream()
                                .anyMatch(
                                        message ->
                                                message.getData()
                                                        .getString("state", "")
                                                        .equals("CAPACITY")));
        Messenger foreign = new Messenger(new Handler(Looper.getMainLooper()));
        send(input, foreign, 200, PluginProtocol.STOP, "plugin1", null);
        check(work.get(1).size() == 1);
        send(input, host, 200, PluginProtocol.STOP, "plugin1", null);
        check(work.get(1).get(1).what == PluginProtocol.STOP);
        ((Binder) workers.get(1).getBinder()).die();
        check(
                broker.bindings.size() == 3
                        && broker.unbound == 1
                        && work.get(0).size() == 1
                        && work.get(2).size() == 1);
        send(input, host, 200, PluginProtocol.STOP, "", null);
        check(received.stream().noneMatch(message -> message.what == PluginProtocol.DRAINED));
        for (int index : new int[] {0, 2, 3}) ((Binder) workers.get(index).getBinder()).die();
        check(
                received.stream().filter(message -> message.what == PluginProtocol.DRAINED).count()
                                == 1
                        && broker.bindings.isEmpty());
        connections.get(0).onServiceDisconnected(new ComponentName("test", "stale"));
        check(broker.unbound == 4);
        long drained =
                received.stream().filter(message -> message.what == PluginProtocol.DRAINED).count();
        send(input, host, 200, PluginProtocol.STOP, "", null);
        check(
                received.stream().filter(message -> message.what == PluginProtocol.DRAINED).count()
                        == drained + 1);
        broker.onDestroy();
    }

    private static void isolated() throws Exception {
        IsolatedPluginService service = new IsolatedPluginService();
        Messenger input =
                new Messenger(service.onBind(new Intent().putExtra(PluginProtocol.OWNER_UID, 100)));
        List<Message> received = new CopyOnWriteArrayList<>();
        Messenger broker =
                new Messenger(
                        new Handler(
                                Looper.getMainLooper(),
                                message -> {
                                    received.add(message);
                                    return true;
                                }));
        int kills = android.os.Process.kills;
        send(input, broker, 999, PluginProtocol.LOAD, "demo", "void onLoad(){toast(\"loaded\");}");
        Thread.sleep(2);
        check(received.isEmpty());
        send(
                input,
                broker,
                100,
                PluginProtocol.LOAD,
                "demo",
                "void onLoad(){toast(\"loaded\");} void"
                        + " onHandleMsg(event){toast(event.get(\"content\"));} void onUnload(){}");
        await(
                () ->
                        received.stream()
                                .anyMatch(
                                        message ->
                                                message.getData()
                                                        .getString("state", "")
                                                        .equals("RUNNING")));
        Bundle event = new Bundle();
        event.putString("callback", "onHandleMsg");
        event.putString("content", "hello");
        Message next = Message.obtain(null, PluginProtocol.EVENT);
        next.setData(event);
        Messenger.caller = 100;
        input.send(next);
        await(
                () ->
                        received.stream()
                                .anyMatch(
                                        message ->
                                                message.getData()
                                                        .getString("text", "")
                                                        .equals("hello")));
        send(input, broker, 100, PluginProtocol.STOP, "demo", null);
        await(() -> android.os.Process.kills > kills);
        java.lang.reflect.Field field = IsolatedPluginService.class.getDeclaredField("main");
        field.setAccessible(true);
        check(((Handler) field.get(service)).timers() == 0);
        send(input, broker, 100, PluginProtocol.LOAD, "late", "while(true){}");
        check(android.os.Process.kills == kills + 1);
    }

    private static void watchdog() throws Exception {
        IsolatedPluginService service = new IsolatedPluginService();
        Messenger input =
                new Messenger(service.onBind(new Intent().putExtra(PluginProtocol.OWNER_UID, 100)));
        Messenger broker = new Messenger(new Handler(Looper.getMainLooper()));
        send(input, broker, 100, PluginProtocol.LOAD, "loop", "while(true){}");
        var field = IsolatedPluginService.class.getDeclaredField("main");
        field.setAccessible(true);
        Handler main = (Handler) field.get(service);
        await(() -> main.timers() > 0);
        int kills = android.os.Process.kills;
        main.expire();
        check(android.os.Process.kills == kills + 1);
        System.out.println(
                "PASS production isolated-service watchdog requests process exit for a real"
                        + " non-cooperative BeanShell loop; kill syscall is a platform double");
        System.exit(0);
    }

    private static void send(
            Messenger target, Messenger reply, int uid, int what, String id, String source)
            throws Exception {
        Message message = Message.obtain(null, what);
        message.replyTo = reply;
        Bundle data = new Bundle();
        data.putString("id", id);
        data.putString(
                "token",
                java.util
                        .UUID
                        .nameUUIDFromBytes(id.getBytes(java.nio.charset.StandardCharsets.UTF_8))
                        .toString());
        if (source != null) data.putString("source", source);
        message.setData(data);
        Messenger.caller = uid;
        target.send(message);
    }

    private static void await(java.util.function.BooleanSupplier condition) throws Exception {
        long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (!condition.getAsBoolean() && System.nanoTime() < end) Thread.sleep(2);
        check(condition.getAsBoolean());
    }

    private static void check(boolean condition) {
        if (!condition) throw new AssertionError();
    }
}
