package com.nice.mm.runtime.features.antirecall;
import com.nice.mm.core.feature.FeatureContext;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
/** Drives both real task workers with local/server aliases of one recall. */
public final class RecallNoticeChecks {
    public static void run(FeatureContext context) throws Exception {
        CountDownLatch first = new CountDownLatch(1), release = new CountDownLatch(1), done = new CountDownLatch(2);
        AtomicInteger concurrent = new AtomicInteger(), peak = new AtomicInteger(), inserted = new AtomicInteger();
        boolean[] exists = {false};
        RecallNotices notices = new RecallNotices(context, (talker,id,identity,local,replacement,time) -> {
            int running = concurrent.incrementAndGet(); peak.accumulateAndGet(running, Math::max);
            try {
                if (!exists[0]) {
                    first.countDown();
                    if (!release.await(5,TimeUnit.SECONDS)) throw new AssertionError("release timeout");
                    exists[0] = true; inserted.incrementAndGet();
                }
            } finally { concurrent.decrementAndGet(); done.countDown(); }
        });
        notices.enqueueLocal("room@chatroom",42,"你撤回了一条消息");
        if (!first.await(5,TimeUnit.SECONDS)) throw new AssertionError("first timeout");
        notices.enqueue("room@chatroom",91,"你撤回了一条消息");
        try {
            long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
            boolean blocked = false;
            while (!blocked && System.nanoTime() < deadline) {
                for (var entry : Thread.getAllStackTraces().entrySet()) {
                    if (entry.getKey().getState() != Thread.State.BLOCKED) continue;
                    for (StackTraceElement frame : entry.getValue())
                        if (frame.getClassName().equals(RecallNotices.class.getName())) blocked = true;
                }
                if (!blocked) Thread.sleep(1);
            }
            if (!blocked) throw new AssertionError("second real worker did not contend on persistence lock");
        } finally { release.countDown(); }
        if (!done.await(5,TimeUnit.SECONDS) || peak.get()!=1 || inserted.get()!=1)
            throw new AssertionError("concurrent local/server recall insert");
        System.out.println("PASS: recall notice real worker local/server aliases: serialized persistence, one insert, two completions");
    }
}