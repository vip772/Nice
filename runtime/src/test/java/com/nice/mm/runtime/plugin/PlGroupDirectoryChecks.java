package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Distinguishes group list row semantics from the already supported roomdata member union. */
public final class PlGroupDirectoryChecks {
    private static void expect(String message, Work action) throws Throwable {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException expected) {
            if (!message.equals(expected.getMessage())) throw new AssertionError(expected);
            return;
        }
        throw new AssertionError("Expected refusal: " + message);
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        PluginOwner owner = new PluginOwner(feature, new Application(), "pl-group-directory", root, (id, state) -> {});
        gp0.j1.Database previous = gp0.j1.STORE.f;
        gp0.j1.Database db = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        AtomicInteger queries = new AtomicInteger();
        AtomicReference<List<Object[]>> override = new AtomicReference<>();
        boolean[] replaceDb = {false};
        db.scriptContactList = (sql, args) -> {
            check(args.length == 0 && sql.endsWith(" LIMIT 513") && !sql.contains("roomdata")
                    && sql.contains("rowid FROM chatroom WHERE chatroomname=r.username LIMIT 1")
                    && sql.contains("r.username LIKE '%@chatroom' OR r.username LIKE '%@im.chatroom'"));
            if (queries.getAndIncrement() == 0) System.out.println("PL_DIRECTORY_SQL\tgroup\t" + sql);
            if (replaceDb[0]) gp0.j1.STORE.f = new gp0.j1.Database();
            if (override.get() != null) return override.get();
            return List.<Object[]>of(new Object[]{"alpha@chatroom", "Title", "　", " owner ", ";A;; A ;A;", " names　"},
                    new Object[]{"no-room@im.chatroom", "", "", null, null, null});
        };
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    void lists(event) {
                        java.util.List typed = getGroupList();
                        GroupInfo group = (GroupInfo) typed.get(0);
                        if (typed.size() != 2 || !group.getRoomId().equals("alpha@chatroom") || !group.getOwner().equals(" owner ")
                                || !group.getName().equals("Title") || !group.getDisplayName().equals("　 (Title)")
                                || group.getMemberCount() != 3 || !group.getRawDisplayNames().equals(" names　"))
                            throw new AssertionError("typed group");
                        GroupInfo empty = (GroupInfo) typed.get(1);
                        if (!empty.getName().equals("no-room@im.chatroom") || !empty.getNickname().equals(empty.getName())
                                || empty.getMemberCount() != 0 || !empty.getOwner().isEmpty()) throw new AssertionError("missing room fallback");
                        java.util.Map map = (java.util.Map) getGroupListInfo().get(0);
                        if (map.size() != 9 || !map.get("displayName").equals("Title") || !map.get("memberList").equals(group.getMemberList())
                                || !map.get("memberCount").equals(Integer.valueOf(3))) throw new AssertionError("map group");
                    }
                    Object pread(event) { return getGroupListInfo(); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                owner.invoke("lists", null, true, 2000);
                check(queries.get() == 2 && db.accountReads == 4 && db.closes == 6);
                var row = data.plGroupList(r -> r).get(0);
                check(row.memberIds().equals(List.of("A", " A ", "A")));
                override.set(List.of());
                check(data.plGroupList(r -> r).isEmpty());
                Object[] light = {"r@chatroom", "", "", "", "m", ""};
                override.set(Collections.nCopies(512, light));
                check(data.plGroupList(r -> r).size() == 512);
                override.set(Collections.nCopies(513, light));
                expect("Group list row capacity", () -> data.plGroupList(r -> r));
                Object[] heavy = {"r@chatroom", "", "", "", "", "n".repeat(262144)};
                override.set(List.<Object[]>of(heavy));
                check(data.plGroupList(r -> r).get(0).rawDisplayNames().length() == 262144);
                override.set(Collections.nCopies(2, heavy));
                expect("Group list result capacity", () -> data.plGroupList(r -> r));
                override.set(List.<Object[]>of(new Object[]{"r@chatroom", "", "", "", "m".repeat(513), ""}));
                expect("Group list member identity capacity", () -> data.plGroupList(r -> r));
                override.set(null);
            });
            int reads = queries.get();
            reject(() -> owner.synchronous("pread", null));
            check(reads == queries.get());
            work(owner, () -> {
                replaceDb[0] = true;
                expect("Database or account changed during operation", () -> data.plGroupList(r -> r));
                check(db.closes == db.accountReads + queries.get());
            });
            check(errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = previous;
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
        }
        System.out.println("PASS PL group lists: actual interpreter, object/map, first row, empty room fallback, raw order/duplicates, budgets and DB identity (host doubles)");
    }
}
