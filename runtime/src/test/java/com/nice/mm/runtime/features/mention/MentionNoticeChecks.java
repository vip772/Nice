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
    public static final class SnapshotRow {
        public long field_msgId = 1, field_msgSvrId = 2, field_createTime = 3;
        public int field_type = 1, field_isSend;
        public String field_talker = "room@chatroom", field_content = "sender:\ntext", G = "", field_reserved = "";
        public byte[] field_lvbuffer;
    }
    private static void snapshotChecks(FeatureContext context) throws Exception {
        var reader = new MessageSnapshot.Reader(context,
                new com.nice.mm.core.host.HostReflection(context, SnapshotRow.class.getClassLoader()), SnapshotRow.class);
        var row = new SnapshotRow();
        String primary = "<msgsource><atuserlist>primary</atuserlist></msgsource>";
        String embedded = "<msgsource><atuserlist>embedded</atuserlist></msgsource>";
        String reserved = "<msgsource><atuserlist>reserved</atuserlist></msgsource>";
        String buffer = "<msgsource><atuserlist>buffer</atuserlist></msgsource>";
        row.G = primary; row.field_content = embedded; row.field_reserved = reserved;
        row.field_lvbuffer = buffer.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        check(reader.read(row).users().equals(java.util.List.of("primary")));
        row.G = "";
        check(reader.read(row).users().equals(java.util.List.of("embedded")));
        row.field_content = "<msgsource></msgsource>";
        check(reader.read(row).users().equals(java.util.List.of("reserved")));
        row.field_reserved = "";
        check(reader.read(row).users().equals(java.util.List.of("buffer")));
        row.field_lvbuffer = null;
        check(reader.read(row).users().isEmpty());
        row.G = primary;
        MessageSnapshot header = reader.header(row);
        check(header.id() == 1 && header.talker().equals("room@chatroom") && header.source().isEmpty() && header.content().isEmpty());
        System.out.println("PASS: production snapshot source precedence primary/embedded/reserved/buffer/empty and header-only identity");
    }
    public static void run(FeatureContext context) throws Exception {
        snapshotChecks(context);
        AtomicInteger inserts = new AtomicInteger();
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        class Api implements MentionNotices.Gateway {
            volatile String account = "self";
            volatile boolean exists;
            final CountDownLatch blocked = new CountDownLatch(1), resume = new CountDownLatch(1);
            public void refreshAccount() { }
            public String self() { return account; }
            public String displayName(String user) { return "sender"; }
            public boolean hasNotice(String talker, String identity) { return exists; }
            public long insertNotice(String talker, String content, long time, String identity) throws Exception {
                int count = inserts.incrementAndGet();
                if (count == 1) { entered.countDown(); check(release.await(5, TimeUnit.SECONDS)); }
                if (count == 67) { blocked.countDown(); check(resume.await(5, TimeUnit.SECONDS)); }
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
        api.exists = false;
        java.util.function.IntFunction<MessageSnapshot> next = i -> new MessageSnapshot(i, 1000L + i, now,
                1, 0, switched.talker(), switched.content(), switched.source());
        for (int i = 0; i < 64; i++) { notices.inserted(next.apply(i)); awaitIdle(notices); }
        check(inserts.get() == 66);
        notices.inserted(next.apply(64));
        check(api.blocked.await(5, TimeUnit.SECONDS));
        try {
            for (int i = 65; i <= 97; i++) notices.inserted(next.apply(i));
        } finally { api.resume.countDown(); }
        awaitIdle(notices);
        check(inserts.get() == 99); // One processing, 32 queued, and one beyond the queue limit.
        notices.inserted(next.apply(97)); awaitIdle(notices);
        notices.inserted(next.apply(97)); awaitIdle(notices);
        check(inserts.get() == 100);
        System.out.println("PASS: 64 replay keys plus 1 active / 32 queued, excess rejected, retry once");
        System.out.println("PASS: mention notices: processing/queued/completed replay, account switch, persisted replay");
    }
}
