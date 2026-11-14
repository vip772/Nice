package com.nice.mm.runtime;

import android.database.Cursor;
import android.os.SystemClock;
import com.nice.mm.runtime.host.forward.ForwardContact;
import com.nice.mm.runtime.host.forward.ForwardContacts;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** Production contact loader and ownership; Android cursor/host database bodies are fixtures. */
public final class ForwardContactChecks {
    private static void check(boolean value, String label) {
        if (!value) throw new AssertionError(label);
    }

    private static Cursor cursor(List<String[]> rows, AtomicInteger closes, Runnable beforeNext) {
        int[] position = {-1};
        return (Cursor) Proxy.newProxyInstance(
                ForwardContactChecks.class.getClassLoader(), new Class<?>[] {Cursor.class},
                (owner, method, args) -> switch (method.getName()) {
                    case "moveToNext" -> {
                        beforeNext.run();
                        yield ++position[0] < rows.size();
                    }
                    case "getString" -> rows.get(position[0])[(Integer) args[0]];
                    case "close" -> { closes.incrementAndGet(); yield null; }
                    default -> throw new AssertionError(method);
                });
    }

    private static void paginationAndLabels() throws Exception {
        try (var session = new ForwardChecks.Session(false)) {
            session.enable();
            session.healthy();
            var loader = new ForwardContacts(session.host);
            var closes = new AtomicInteger();
            var requests = new AtomicInteger();
            var labelRequests = new AtomicInteger();
            List<String[]> source = new ArrayList<>();
            for (int index = 0; index < 5000; index++) {
                source.add(new String[] {String.format("friend%05d", index), "好友" + index, "1, 2,1"});
            }
            source.add(new String[] {"room@chatroom", "普通群", ""});
            source.add(new String[] {"work@im.chatroom", "企业群", ""});
            kh5.z.reader = (sql, arguments) -> {
                check(android.os.Looper.myLooper() != android.os.Looper.getMainLooper(), "Worker-only database");
                if (sql.contains("FROM img_flag")) {
                    List<String[]> rows = java.util.Arrays.stream(arguments)
                            .map(id -> new String[] {id, "https://example.invalid/" + id}).toList();
                    return cursor(rows, new AtomicInteger(), () -> {});
                }
                if (sql.contains("FROM ContactLabel")) {
                    labelRequests.incrementAndGet();
                    check(sql.contains("isTemporary=0"), "Temporary labels excluded");
                    return cursor(List.of(new String[] {"1", "家人"}, new String[] {"2", "朋友"}), closes, () -> {});
                }
                check(sql.contains("username>?") && sql.contains("LIMIT 128"), "Bounded keyset query");
                check(sql.contains("substr(username,1,3)<>'gh_'"), "Official accounts excluded before budget");
                check(arguments.length == 1, "One keyset argument");
                requests.incrementAndGet();
                boolean withLabels = sql.contains("substr(contactLabelIds");
                List<String[]> page = source.stream().filter(row -> row[0].compareTo(arguments[0]) > 0)
                        .limit(128).map(row -> new String[] {row[0], row[1], withLabels ? row[2] : ""}).toList();
                return cursor(page, closes, () -> {});
            };
            List<ForwardContact> all = loader.load(false, false);
            check(all.size() == 5002 && requests.get() == 40, "5002 contacts in 40 pages without 4096 rejection");
            check(closes.get() == 40 && labelRequests.get() == 0, "All cursors close; ordinary picker does not query labels");
            check(all.get(0).getName().equals("好友0"), "Display name preserved");
            check(all.get(0).getAvatar().equals("https://example.invalid/friend00000"), "Avatar joined by identity");
            check(loader.cached(true, false).size() == 5000, "Friend filter excludes both group kinds");
            check(loader.cached(false, true) == null, "Plain cache cannot masquerade as a label directory");
            List<ForwardContact> labeled = loader.load(false, true);
            check(labeled.get(0).getLabels().equals(List.of("家人", "朋友")), "Labels resolved and deduplicated");
            check(labelRequests.get() == 1 && loader.cached(false, true).size() == 5002, "Label snapshot cached separately");
            SystemClock.offset = 60_001;
            try { check(loader.cached(false, false) == null, "Cache expires"); }
            finally { SystemClock.offset = 0; }
            loader.close();
            check(loader.cached(false, false) == null, "Close clears snapshot");
            try { loader.load(false, false); throw new AssertionError("Closed loader reloaded"); }
            catch (IllegalStateException expected) { }
        } finally { kh5.z.reader = null; }
        System.out.println("PASS production contacts: 5002 rows/40 pages, no label dependency, friend/group filter, labels/cache/expiry/close");
    }

    private static void failuresAndLateClose() throws Exception {
        try (var session = new ForwardChecks.Session(false)) {
            session.enable();
            session.healthy();
            var loader = new ForwardContacts(session.host);
            var closes = new AtomicInteger();
            kh5.z.reader = (sql, arguments) -> {
                if (sql.contains("FROM img_flag")) return null;
                if (sql.contains("FROM ContactLabel")) throw new IllegalStateException("Label fixture unavailable");
                return cursor(List.<String[]>of(new String[] {"friend", "备注", ""}), closes, () -> {});
            };
            check(loader.load(false, false).size() == 1, "Broken labels cannot block normal friend picker");
            try { loader.load(false, true); throw new AssertionError("Unavailable labels silently accepted"); }
            catch (IllegalStateException expected) { }
            check(loader.cached(false, false).size() == 1 && loader.cached(false, true) == null, "Label failure preserves plain cache");
            kh5.z.reader = (sql, arguments) -> null;
            try { loader.load(false, false); throw new AssertionError("Null cursor accepted"); }
            catch (IllegalStateException expected) { }
            kh5.z.reader = (sql, arguments) -> cursor(
                    List.<String[]>of(new String[] {"friend", "备注", ""}), closes, loader::close);
            try { loader.load(false, false); throw new AssertionError("Late result repopulated closed loader"); }
            catch (IllegalStateException expected) { }
            check(loader.cached(false, false) == null && closes.get() == 2, "Late cursor closes and closed cache stays empty");
        } finally { kh5.z.reader = null; }
        System.out.println("PASS production contacts: unavailable labels isolated, null cursor refused, failed refresh preserves cache, late close cannot repopulate");
    }

    public static void main(String[] args) throws Exception {
        paginationAndLabels();
        failuresAndLateClose();
    }
}