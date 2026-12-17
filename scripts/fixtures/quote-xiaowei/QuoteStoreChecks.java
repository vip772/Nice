package com.nice.mm.runtime.host.quotexiaowei;

import com.tencent.wcdb.compat.SQLiteDatabase;
import android.os.FileObserver;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.xiaowei.QuoteXiaoweiCards;
import java.io.ByteArrayOutputStream;
import java.io.File;
import java.nio.charset.StandardCharsets;

/** Production reader and codec; Android file events and reader APIs are explicit controlled doubles. */
public final class QuoteStoreChecks {
    private static int checks;
    private static void check(boolean value) { checks++; if (!value) throw new AssertionError(); }
    private static byte[] combine(byte[]... fields) {
        var output = new ByteArrayOutputStream();
        for (byte[] field : fields) output.writeBytes(field);
        return output.toByteArray();
    }
    private static byte[] number(int field, int value) { return new byte[]{(byte) (field << 3), (byte) value}; }
    private static byte[] message(int field, byte[] bytes) {
        if (bytes.length >= 128) throw new AssertionError();
        return combine(new byte[]{(byte) (field << 3 | 2), (byte) bytes.length}, bytes);
    }
    private static byte[] card(int query) {
        byte[] image = message(1, "https://image.invalid/result".getBytes(StandardCharsets.UTF_8));
        return message(1, combine(number(1, 1), message(3, image),
                message(12, combine(number(5, query), number(6, 9)))));
    }
    private static byte[] stream(int query, int answer, String text) {
        byte[] item = message(2, text.getBytes(StandardCharsets.UTF_8));
        return message(1, combine(number(1, 30), new byte[]{(byte) 130, 1, (byte) item.length}, item,
                message(12, combine(number(5, query), number(6, answer)))));
    }
    private static final class Events implements QuoteXiaoweiStore.Listener {
        int images, errors, exits, bindings, completions;
        final java.util.List<String> answers = new java.util.ArrayList<>();
        public void text(String value, boolean ended) { answers.add(value); if (ended) completions++; }
        public void bound() { bindings++; }
        QuoteXiaoweiStore owner;
        public void image(QuoteXiaoweiCards.Image image) {
            check(image.queryId() == 7 && image.answerId() == 9 && !owner.cleanupComplete()); images++;
        }
        public void error(Throwable failure) { errors++; }
        public void exited() { exits++; }
    }
    private static QuoteXiaoweiStore open(FeatureContext context, Events events, boolean[] account) throws Exception {
        var store = new QuoteXiaoweiStore(context, QuoteStoreChecks.class.getClassLoader(), () -> account[0], events);
        events.owner = store;
        store.watch(7, "owned");
        return store;
    }
    private static void event() { FileObserver.last.onEvent(FileObserver.MODIFY, "chatbot_message.sqlite3-wal"); }
    public static void main(String[] args) throws Exception {
        File directory = new File(args[0], "ChatBot");
        check(directory.mkdirs());
        check(new File(directory, "chatbot_message.sqlite3").createNewFile());
        com.tencent.mm.vfs.t7.root = directory.getParent();
        for (int cycle = 0; cycle < 20; cycle++) {
            SQLiteDatabase.data = null;
            var context = new FeatureContext(); var events = new Events();
            var store = open(context, events, new boolean[]{true});
            check(context.queue.size() == 1 && FileObserver.watching == 1);
            for (int i = 0; i < 100; i++) event();
            check(context.queue.size() == 1);
            context.flush();
            check(events.images == 0 && context.queue.isEmpty() && FileObserver.watching == 1);
            int reads = SQLiteDatabase.reads;
            FileObserver.last.onEvent(FileObserver.MODIFY, "other-file");
            check(context.queue.isEmpty() && SQLiteDatabase.reads == reads);
            SQLiteDatabase.data = card(70); event(); context.flush();
            check(events.images == 0 && FileObserver.watching == 1);
            SQLiteDatabase.data = card(7); event(); context.flush();
            check(events.images == 1 && FileObserver.watching == 0 && store.cleanupComplete());
            event(); context.flush(); store.close(); store.close();
            check(events.images == 1 && events.errors == 0 && FileObserver.watching == 0 && store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            var store = open(context, events, new boolean[]{true});
            store.close(); check(!store.cleanupComplete()); context.flush();
            check(store.cleanupComplete() && events.images == 0 && FileObserver.watching == 0);
        }
        {
            var context = new FeatureContext(); var events = new Events();
            var store = open(context, events, new boolean[]{true});
            context.active = false; store.close(); int reads = SQLiteDatabase.reads; context.flush();
            check(store.cleanupComplete() && SQLiteDatabase.reads == reads && events.images == 0);
        }
        {
            var context = new FeatureContext(); var events = new Events(); boolean[] account = {true};
            var store = open(context, events, account); account[0] = false; context.flush();
            check(events.errors == 1 && events.images == 0); store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            SQLiteDatabase.data = card(7); SQLiteDatabase.closeFailure = true;
            var store = open(context, events, new boolean[]{true}); context.flush();
            check(events.images == 1 && events.errors == 1 && !store.cleanupComplete());
            store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            SQLiteDatabase.readFailure = true;
            var store = open(context, events, new boolean[]{true}); context.flush();
            check(events.images == 0 && events.errors == 1); SQLiteDatabase.readFailure = false;
            store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events(); context.reject = true;
            var store = open(context, events, new boolean[]{true});
            check(events.errors == 1 && events.exits == 1 && context.queue.isEmpty());
            store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events(); SQLiteDatabase.data = null;
            var store = open(context, events, new boolean[]{true}); SQLiteDatabase.onRead = QuoteStoreChecks::event;
            int reads = SQLiteDatabase.reads; context.flush();
            check(SQLiteDatabase.reads == reads + 2 && context.queue.isEmpty());
            store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            var store = new QuoteXiaoweiStore(context, QuoteStoreChecks.class.getClassLoader(), () -> true, events);
            events.owner = store; SQLiteDatabase.data = card(7); SQLiteDatabase.uplinks = 0;
            store.watchPicture("marker"); context.flush(); check(events.images == 0 && events.bindings == 0);
            SQLiteDatabase.uplinks = 1; SQLiteDatabase.data = stream(8, 9, "foreign"); event(); context.flush();
            check(events.bindings == 1 && events.answers.isEmpty());
            SQLiteDatabase.data = stream(7, 8, "wrong answer id"); event(); context.flush(); check(events.answers.isEmpty());
            SQLiteDatabase.data = stream(7, 9, "图"); event(); context.flush(); event(); context.flush();
            SQLiteDatabase.data = stream(7, 9, "图片分析"); event(); context.flush();
            check(events.answers.equals(java.util.List.of("图", "图片分析")) && FileObserver.watching == 1);
            SQLiteDatabase.data = card(7); event(); context.flush();
            check(events.images == 1 && events.errors == 0 && events.bindings == 1 && store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            var store = new QuoteXiaoweiStore(context, QuoteStoreChecks.class.getClassLoader(), () -> true, events);
            events.owner = store; SQLiteDatabase.uplinks = 2;
            store.watchPicture("marker"); context.flush(); check(events.errors == 1 && events.bindings == 0 && events.images == 0);
            store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            SQLiteDatabase.data = stream(7, 9, "part"); var store = open(context, events, new boolean[]{true}); context.flush();
            check(events.completions == 0);
            store.answerComplete(9); store.answerComplete(9); context.flush();
            check(events.completions == 1 && events.answers.size() == 2);
            SQLiteDatabase.data = stream(7, 9, "full text"); event(); context.flush();
            check(events.answers.get(2).equals("full text") && events.images == 0 && FileObserver.watching == 1);
            store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            com.tencent.wcdb.core.Database.opened = false; SQLiteDatabase.uplinks = 1;
            var store = new QuoteXiaoweiStore(context, QuoteStoreChecks.class.getClassLoader(), () -> true, events);
            events.owner = store; store.watchPicture("marker"); context.flush();
            check(events.errors == 0 && events.bindings == 0 && android.database.sqlite.SQLiteDatabase.reads == 1
                    && android.database.sqlite.SQLiteDatabase.closes == 1);
            com.tencent.wcdb.core.Database.opened = true; event(); context.flush();
            check(events.bindings == 1 && events.answers.equals(java.util.List.of("full text")));
            store.close(); check(store.cleanupComplete());
        }
        {
            var context = new FeatureContext(); var events = new Events();
            File root = new File(args[0], "first-use"); check(root.mkdir());
            com.tencent.mm.vfs.t7.root = root.getAbsolutePath();
            var store = open(context, events, new boolean[]{true}); context.flush();
            check(FileObserver.watching == 1 && events.answers.isEmpty());
            File folder = new File(root, "ChatBot"); check(folder.mkdir());
            check(new File(folder, "chatbot_message.sqlite3").createNewFile());
            FileObserver.last.onEvent(FileObserver.CREATE, "ChatBot"); context.flush();
            check(FileObserver.watching == 1 && events.answers.equals(java.util.List.of("full text")));
            store.close(); check(store.cleanupComplete());
        }
        check(FileObserver.watching == 0 && SQLiteDatabase.opens == SQLiteDatabase.closes);
        System.out.println("PASS production result store: " + checks + " assertions; 20 cycles, event coalescing, identity, close and cleanup debt");
    }
}
