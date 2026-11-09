package com.nice.mm.runtime.features.mention;
import com.nice.mm.core.feature.FeatureContext;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
/** Real notice worker/queue against a controlled persistence boundary. */
public final class MentionNoticeChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void awaitIdle(MentionNotices notices) throws Exception {
        var lockField = MentionNotices.class.getDeclaredField("queue");
        var activeField = MentionNotices.class.getDeclaredField("draining");
        lockField.setAccessible(true); activeField.setAccessible(true);
        Object lock = lockField.get(notices);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(5);
        while (System.nanoTime() < deadline) {
            synchronized (lock) { if (!activeField.getBoolean(notices)) return; }
            Thread.sleep(2);
        }
        throw new AssertionError("Notice drain did not complete");
    }
    public static void run(FeatureContext context) throws Exception {
        AtomicInteger inserts = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        class Api implements MentionNotices.Gateway {
            volatile String account = "self";
            volatile boolean exists;
            public void refreshAccount() { }
            public String self() { return account; }
            public String displayName(String user) { return "sender"; }
            public boolean hasNotice(String talker, String identity) { return exists; }
            public long insertNotice(String talker, String content, long time, String identity) throws Exception {
                int count = inserts.incrementAndGet();
                if (count == 1) { entered.countDown(); check(release.await(5, TimeUnit.SECONDS)); }
                check(content.endsWith("艾特了你") && identity.contains(account));
                return count;
            }
            public boolean noticeExists(String talker, String identity, long id) { return true; }
        }
        Api api = new Api();
        MentionNotices notices = new MentionNotices(context, api);
        notices.install();
        long now = System.currentTimeMillis();
        MessageSnapshot message = new MessageSnapshot(1, 91, now, 1, 0, "room@chatroom",
                "sender:\n@self\u2005", "<msgsource><atuserlist>self</atuserlist></msgsource>");
        notices.inserted(message);
        check(entered.await(5, TimeUnit.SECONDS));
        // Replays while the first insert is already removed from the queue.
        for (int i = 0; i < 100; i++) notices.inserted(message);
        release.countDown();
        awaitIdle(notices);
        for (int i = 0; i < 100; i++) notices.inserted(message);
        awaitIdle(notices);
        check(inserts.get() == 1);
        api.account = "other";
        MessageSnapshot switched = new MessageSnapshot(1, 91, now, 1, 0, "room@chatroom",
                "sender:\n@other\u2005", "<msgsource><atuserlist>other</atuserlist></msgsource>");
        notices.inserted(switched);
        awaitIdle(notices);
        check(inserts.get() == 2);
        api.exists = true;
        notices.inserted(new MessageSnapshot(2, 92, now, 1, 0, "room@chatroom",
                switched.content(), switched.source()));
        awaitIdle(notices);
        check(inserts.get() == 2);
        System.out.println("PASS: mention notices: processing/queued/completed replay, account switch, persisted replay");
    }
}
