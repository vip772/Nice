package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.os.Looper;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.ScriptPluginSettings;
import gp0.j1;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import v51.r0;

/** Actual interpreter and production adapters over synthetic native queue and database. No real sends. */
public final class PlTextChecks {
    private static final String RECEIPT = "nice.plugin.test.plText.late";
    private static final String SCRIPT = """
            nice.usePlCompatibility();
            ArrayList out = new ArrayList();
            int messages = 0;
            Consumer receipt = new Consumer() { void accept(Object value) { out.add(value); } };
            Consumer typed = new Consumer() { void accept(Long value) { out.add(value); } };
            Consumer late = new Consumer() { void accept(Object value) { System.setProperty("nice.plugin.test.plText.late", "fired"); } };
            void plain(String[] pair) { sendText(pair[0], pair[1]); }
            void async(String[] pair) { sendText(pair[0], pair[1], receipt); }
            void typedResult(String[] pair) { sendText(pair[0], pair[1], typed); }
            void withNull(String[] pair) { sendText(pair[0], pair[1], (Consumer)null); }
            void blocked(String[] pair) { sendText(pair[0], pair[1], late); sendText(pair[0], "queued again", late); }
            void flood(value) { for (int i=0; i<17; i++) sendText("person", "flood", receipt); }
            void onHandleMsg(msg) { messages++; }
            int delivered(value) { return messages; }
            List drain(value) { List prior = new ArrayList(out); out.clear(); return prior; }
            """;
    private static int assertions;

    private static void same(Object expected, Object actual) {
        assertions++;
        if (!java.util.Objects.equals(expected, actual))
            throw new AssertionError("Expected <" + expected + ">, got <" + actual + ">");
    }
    private static void call(PluginOwner owner, String method, String talker, String text) throws Exception {
        PluginCapabilitiesChecks.work(owner, () -> owner.invoke(method, new String[]{talker, text}, true, 2000));
    }
    private static List<?> drain(PluginOwner owner) throws Exception {
        var result = new AtomicReference<List<?>>();
        PluginCapabilitiesChecks.work(owner, () -> result.set((List<?>) owner.invoke("drain", null, true, 2000)));
        return result.get();
    }
    private static void request(String room, String text, int flag, String mentions) {
        r0 last = (r0) j1.QUEUE.last;
        same(room, last.room); same(text, last.text); same(1, last.type); same(flag, last.flag);
        same(0L, last.time); same("", last.extra); same(0, j1.QUEUE.lastFlag);
        same(mentions == null ? null : Map.of("atuserlist", "<![CDATA[" + mentions + "]]>"), last.source);
    }
    private static List<Object[]> row(Object... column) { return List.<Object[]>of(column); }
    private static byte[] roomData(String... pairs) {
        var room = new ByteArrayOutputStream();
        for (int i = 0; i < pairs.length; i += 2) {
            var member = new ByteArrayOutputStream();
            writeField(member, 10, pairs[i]); writeField(member, 18, pairs[i + 1]);
            room.write(10); room.write(member.size()); room.writeBytes(member.toByteArray());
        }
        return room.toByteArray();
    }
    private static void writeField(ByteArrayOutputStream out, int type, String text) {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        if (bytes.length >= 64) throw new AssertionError("Fixture field size");
        out.write(type); out.write(bytes.length); out.writeBytes(bytes);
    }
    private static PluginOwner start(FeatureContext feature, Path root, String script, List<Throwable> errors) throws Exception {
        var owner = new PluginOwner(feature, new Application(), "pl-text", root, (id, state) -> {});
        try {
            owner.start(script);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginCapabilitiesChecks.bindTestDirectory(owner);
            return owner;
        } catch (Throwable failure) { owner.close(); throw failure; }
    }
    private static void await(CountDownLatch latch) {
        try { if (!latch.await(5, TimeUnit.SECONDS)) throw new AssertionError("Fixture latch timed out"); }
        catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
    }
    private static void waitForQueue(int result) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (j1.QUEUE.calls < result && System.nanoTime() < deadline) Thread.sleep(2);
        same(result, j1.QUEUE.calls);
    }

    public static void main(String[] args) throws Throwable {
        Looper.getMainLooper();
        Path root = Files.createTempDirectory("nice-pl-text-");
        System.setProperty("nice.plugin.test.files", root.toString());
        var errors = new CopyOnWriteArrayList<Throwable>();
        var resources = new PluginCapabilitiesChecks.Resources();
        var registry = new FeatureRegistry(ConfigSchema.standard(), resources, "com.tencent.mm", errors::add);
        var context = new AtomicReference<FeatureContext>();
        registry.register(FeatureDefinitions.all().stream().filter(d -> d.id().equals("script_plugins")).findFirst().orElseThrow(), context::set);
        registry.apply(Map.of(ScriptPluginSettings.ENABLED.id(), true), 3180L);
        j1.Database previous = j1.STORE.f;
        var db = new j1.Database(); j1.STORE.f = db;
        var roomReads = new AtomicInteger(); var contactReads = new AtomicInteger();
        var hasRoomData = new java.util.concurrent.atomic.AtomicBoolean(true);
        db.scriptRoom = (sql, args2) -> {
            same("PRAGMA table_info(chatroom)", sql); same(0, args2.length);
            return hasRoomData.get() ? row(2, "roomdata") : row(0, "chatroomname");
        };
        byte[] blob = roomData("one", "old", "skip", "skip", "one", "Room$\\ Nick");
        db.scriptMention = (sql, values) -> {
            same(1, values.length);
            if (sql.endsWith(" FROM chatroom WHERE chatroomname=? LIMIT 1")) {
                roomReads.incrementAndGet();
                same(hasRoomData.get(), sql.contains("typeof(roomdata)"));
                return row("one;aligned;skip;;", "Stored1\u0001Aligned\u0001Wrong", hasRoomData.get() ? blob : null);
            }
            same(true, sql.endsWith(" FROM rcontact WHERE username=? LIMIT 1"));
            same(false, sql.contains("conRemark")); contactReads.incrementAndGet();
            return switch (values[0]) {
                case "skip" -> row("Nick", "alias already overridden");
                case "alias" -> row("", "Alias");
                case "huge" -> row("x".repeat(4096), "");
                default -> List.of();
            };
        };
        try {
            PluginOwner owner = start(context.get(), root, SCRIPT, errors);
            try {
                call(owner, "plain", "person", "[AtWx=one] raw");
                request("person", "[AtWx=one] raw", 0, null);
                same(0, roomReads.get()); same(0, contactReads.get());
                call(owner, "plain", "group@im.chatroom", "[AtWx=one] [AtWx=\u00a0] [AtWx=aligned][AtWx=skip][AtWx=alias][AtWx=missing][AtWx=one][AtWx=notify@all][AtWx=]");
                request("group@im.chatroom", "@Room$\\ Nick\u2005  @Aligned\u2005@Nick\u2005@Alias\u2005@missing\u2005@Room$\\ Nick\u2005@所有人\u2005[AtWx=]",
                        1, "one,aligned,skip,alias,missing,notify@all");
                same(1, roomReads.get()); same(3, contactReads.get());
                hasRoomData.set(false);
                call(owner, "plain", "group@chatroom", "[AtWx=one]");
                request("group@chatroom", "@Stored1\u2005", 1, "one");
                hasRoomData.set(true);
                call(owner, "plain", "group@chatroom", "[AtWx= \u3000] [AtWx=]");
                request("group@chatroom", "[AtWx= \u3000] [AtWx=]", 0, null);
                same(2, roomReads.get());
                String memberList = java.util.stream.IntStream.range(0, 64).mapToObj(i -> "m" + i).reduce((a,b) -> a + "," + b).orElseThrow();
                StringBuilder tokens = new StringBuilder(), output = new StringBuilder();
                for (String id : memberList.split(",")) { tokens.append("[AtWx=").append(id).append(']'); output.append('@').append(id).append('\u2005'); }
                call(owner, "plain", "group@chatroom", tokens.toString());
                request("group@chatroom", output.toString(), 1, memberList);
                int calls = j1.QUEUE.calls, constructed = r0.constructs;
                call(owner, "async", "group@chatroom", tokens + "[AtWx=overflow]");
                call(owner, "async", "group@chatroom", "[AtWx=a,b]");
                call(owner, "async", "group@chatroom", "z".repeat(32757) + "[AtWx=huge]");
                call(owner, "async", "person", "z".repeat(32769));
                call(owner, "async", "\u3000", "text");
                call(owner, "async", "person", null);
                same(Arrays.asList(null, null, null, null, null, null), drain(owner));
                same(calls, j1.QUEUE.calls); same(constructed, r0.constructs);
                j1.queueAvailable = false;
                call(owner, "async", "person", "no queue");
                same(Arrays.asList((Object)null), drain(owner)); same(constructed, r0.constructs);
                j1.queueAvailable = true;
                j1.QUEUE.accepted = false;
                call(owner, "async", "person", "rejected at queue");
                same(Arrays.asList((Object)null), drain(owner)); same(++calls, j1.QUEUE.calls); same(++constructed, r0.constructs);
                j1.QUEUE.accepted = true;
                j1.QUEUE.beforeReturn = () -> { throw new IllegalStateException("Queue exception double"); };
                call(owner, "async", "person", "throw after entry");
                same(Arrays.asList((Object)null), drain(owner)); same(++calls, j1.QUEUE.calls); same(++constructed, r0.constructs);
                j1.QUEUE.beforeReturn = null;
                call(owner, "typedResult", "person", "accepted");
                same(List.of(0L), drain(owner)); same(++calls, j1.QUEUE.calls); same(++constructed, r0.constructs);
                call(owner, "withNull", "person", "no callback needed");
                same(List.of(), drain(owner)); same(++calls, j1.QUEUE.calls); same(++constructed, r0.constructs);
                j1.afterQueue = () -> db.accountValue = "another";
                call(owner, "async", "person", "account changed before constructor");
                same(Arrays.asList((Object)null), drain(owner)); same(calls, j1.QUEUE.calls); same(constructed, r0.constructs);
                j1.afterQueue = null; db.accountValue = "account";
                r0.onConstruct = () -> j1.STORE.f = new j1.Database();
                call(owner, "async", "person", "db changed between constructor and queue");
                same(Arrays.asList((Object)null), drain(owner)); same(calls, j1.QUEUE.calls); same(++constructed, r0.constructs);
                j1.STORE.f = db; r0.onConstruct = null;
                var issued = new CountDownLatch(1); var release = new CountDownLatch(1);
                owner.execute(() -> { issued.countDown(); await(release); });
                await(issued);
                try {
                    owner.synchronous("plain", new String[]{"person", "on UI"});
                    same(constructed, r0.constructs);
                } finally { release.countDown(); }
                same(List.of(), drain(owner)); same(++calls, j1.QUEUE.calls); same(++constructed, r0.constructs);
                request("person", "on UI", 0, null);
                same(List.of(), errors);
                PluginCapabilitiesChecks.work(owner, () -> owner.invoke("flood", null, true, 2000));
                waitForQueue(calls + 16);
                same(java.util.Collections.nCopies(16, 0L), drain(owner)); same(1, errors.size());
                same("PL text worker capacity", errors.remove(0).getMessage());
                PluginCapabilitiesChecks.work(owner, () -> same(0, owner.invoke("delivered", null, true, 2000)));
                same(0, owner.runtimeStatus().get("delayed"));
            } finally { owner.close(); HostScriptChecks.awaitOwnerExit(owner); }

            PluginOwner ordinary = start(context.get(), root, """
                    void probe(value) { sendText("ordinary", "not admitted"); }
                    boolean own(value) { return nice.messages().text("ordinary", "original"); }
                    """, errors);
            try {
                PluginCapabilitiesChecks.work(ordinary, () -> {
                    PluginCapabilitiesChecks.reject(() -> ordinary.invoke("probe", null, true, 2000));
                    same(true, ordinary.invoke("own", null, true, 2000));
                });
                request("ordinary", "original", 0, null);
            } finally { ordinary.close(); HostScriptChecks.awaitOwnerExit(ordinary); }

            for (int i = 0; i < 20; i++) {
                PluginOwner old = start(context.get(), root, SCRIPT, errors);
                int before = j1.QUEUE.calls;
                var entered = new CountDownLatch(1); var release = new CountDownLatch(1);
                j1.QUEUE.beforeReturn = () -> {
                    entered.countDown();
                    long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
                    for (;;) {
                        try { if (release.await(Math.max(0, deadline - System.nanoTime()), TimeUnit.NANOSECONDS)) break; }
                        catch (InterruptedException ignored) { continue; } // Represents an in-flight native call.
                        throw new AssertionError("Stop fixture timed out");
                    }
                };
                try {
                    call(old, "blocked", "person", "held");
                    await(entered);
                    old.close(); same(false, old.cleanupComplete()); same(before + 1, j1.QUEUE.calls);
                } finally { release.countDown(); j1.QUEUE.beforeReturn = null; old.close(); HostScriptChecks.awaitOwnerExit(old); }
                same(null, System.getProperty(RECEIPT)); same(before + 1, j1.QUEUE.calls);
            }
            same(List.of(), errors);
            System.out.println("PASS PL text: " + assertions + " assertions, real BeanShell, explicit native/DB doubles, 20 retired generations, no live send");
        } finally {
            j1.STORE.f = previous; j1.afterQueue = null; j1.queueAvailable = true;
            j1.QUEUE.beforeReturn = null; r0.onConstruct = null;
            registry.apply(Map.of(), 3180L);
            resources.pool.shutdownNow();
            System.clearProperty(RECEIPT);
            System.clearProperty("nice.plugin.test.files");
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.deleteIfExists(path);
            }
        }
    }
}
