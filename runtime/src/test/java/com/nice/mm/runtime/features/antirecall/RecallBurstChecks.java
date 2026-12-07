package com.nice.mm.runtime.features.antirecall;

import java.util.Collection;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;

/** Real queue and TaskOwner; explicit blocked worker and insertion port, not device acceptance. */
final class RecallBurstChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    private static Object state(RecallNotices owner, String name) throws Exception {
        var field = RecallNotices.class.getDeclaredField(name);
        field.setAccessible(true);
        return field.get(owner);
    }
    private static void prefixCompatibility() throws Exception {
        var compact = RecallNotices.class.getDeclaredMethod("recallPrefix", String.class);
        var parse = RecallNotices.class.getDeclaredMethod("recallName", String.class);
        compact.setAccessible(true); parse.setAccessible(true);
        String[] events = {null, "", "撤回", "你撤回了一条消息", "“名字”撤回了上一条消息",
                "\"Name\" recalled a message", "  Name  recalled a message", "no marker",
                "n".repeat(256) + "撤回", "n".repeat(256) + " recalled",
                "n".repeat(257) + "撤回", "Name recalled" + "x".repeat(300) + "撤回",
                "“\"名字\"”撤回", "Name recalled" + "x".repeat(10000),
                "“名字”撤回" + "x".repeat(10000)};
        for (String event : events) {
            String prefix = (String) compact.invoke(null, event);
            String bounded = event == null ? null : event.substring(0, Math.min(512, event.length()));
            check(parse.invoke(null, bounded).equals(parse.invoke(null, prefix)), "bounded sender parsing unchanged");
            check(prefix.length() <= 265, "sender-only retention bound");
        }
    }
    static void run() throws Exception {
        prefixCompatibility();
        try (var h = new RecallSchedulingChecks.Harness()) {
            var calls = new CopyOnWriteArrayList<Long>();
            var prefixes = new CopyOnWriteArrayList<String>();
            var notices = new RecallNotices(h.context, (room,id,identity,local,replacement,time) -> {
                calls.add(id); prefixes.add(replacement);
                check(identity.equals("Nice_anti_recall_local_" + id), "worker identity unchanged");
            });
            var release = h.blockWorker();
            try {
                for (int i = 1; i <= 64; i++) notices.enqueueLocal("room", i, "“名字”撤回了上一条消息" + "x".repeat(10000));
                check(h.owner.size() == 1 && calls.isEmpty(), "burst stays asynchronous in one task");
                check(((Collection<?>) state(notices,"pending")).size() == 64, "64 compact identities admitted");
                for (int i = 1; i <= 64; i++) notices.enqueueLocal("room", i, "duplicate");
                check(((Collection<?>) state(notices,"queue")).size() == 64, "duplicates add no payloads");
                try { notices.enqueueLocal("room", 65, ""); throw new AssertionError("65th admitted"); }
                catch (RejectedExecutionException expected) { }
            } finally { release.countDown(); }
            h.idle(notices);
            check(calls.size() == 64 && h.errors.isEmpty(), "all admitted burst notices delivered");
            for (int i = 0; i < 64; i++) {
                check(calls.get(i) == i + 1L, "FIFO order");
                check(prefixes.get(i).equals("“名字”撤回"), "sender only, no event content retained");
            }
            check(((Number) state(notices,"pendingBytes")).longValue() == 0, "burst bytes returned");
        }
        try (var h = new RecallSchedulingChecks.Harness()) {
            var calls = new AtomicInteger();
            var notices = new RecallNotices(h.context, (room,id,identity,local,replacement,time) -> calls.incrementAndGet());
            var release = h.blockWorker(); int admitted = 0;
            try {
                for (int i = 1; i <= 64; i++) {
                    try { notices.enqueueLocal("r".repeat(256), i, "n".repeat(256) + "撤回"); admitted++; }
                    catch (RejectedExecutionException expected) { break; }
                }
                check(admitted >= 5 && admitted < 64, "bytes bound long payloads before entry cap");
                long bytes = ((Number) state(notices,"pendingBytes")).longValue();
                check(bytes <= 20480 && bytes + 1284 > 20480, "exact weighted boundary");
                check(h.bytes.used() == 65536, "unchanged cache budget");
            } finally { release.countDown(); }
            h.idle(notices);
            check(calls.get() == admitted && h.errors.isEmpty(), "byte refusal preserves admitted work");
            check(((Number) state(notices,"pendingBytes")).longValue() == 0, "long payload bytes returned");
        }
        try (var h = new RecallSchedulingChecks.Harness()) {
            var db = gp0.j1.store.f; db.reset();
            var notices = new RecallNotices(h.context, RecallBurstChecks.class.getClassLoader());
            for (int i = 0; i < 64; i++) {
                notices.enqueueLocal(String.format("%0256d", i), 42, ""); h.idle(notices);
            }
            check(((Collection<?>) state(notices,"handled")).size() == 64, "maximal completed identity ring");
            var release = h.blockWorker();
            try {
                for (int i = 0; i < 64; i++) notices.enqueueLocal("next" + i, 42, "“名字”撤回");
                check(((Collection<?>) state(notices,"pending")).size() == 64, "completed and pending coexist");
                check(h.bytes.used() == 65536 && h.entries.used() == 1, "one original state slot at peak");
            } finally { release.countDown(); }
            h.idle(notices);
            check(db.inserts == 128 && h.errors.isEmpty(), "peak admitted work and completed eviction");
        }
        System.out.println("PASS compact recall burst: old four-payload false limit removed; 64/FIFO/dedup and weighted long-input refusal within original 64KiB; one worker, no accepted event eviction");
    }
    private RecallBurstChecks() { }
}
