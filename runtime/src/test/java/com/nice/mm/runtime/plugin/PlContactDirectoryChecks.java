package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Verify actual interpreter dispatch and the production cursor/lifecycle path without accessing user data. */
public final class PlContactDirectoryChecks {
    private static void expect(String message, Work action) throws Throwable {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException expected) {
            if (!message.equals(expected.getMessage())) throw new AssertionError(expected);
            return;
        }
        throw new AssertionError("Expected refusal: " + message);
    }

    private static Object[] row(String id, String alias, String nickname, byte[] lv) {
        return new Object[]{id, alias, null, nickname, null, null, null, lv, 1L};
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        Application app = new Application();
        PluginOwner owner = new PluginOwner(feature, app, "pl-contact-directory", root, (id, state) -> {});
        PluginOwner ordinary = new PluginOwner(feature, app, "plain-contact-directory", root, (id, state) -> {});
        gp0.j1.Database previous = gp0.j1.STORE.f;
        gp0.j1.Database db = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        AtomicInteger queries = new AtomicInteger();
        AtomicReference<List<Object[]>> override = new AtomicReference<>();
        boolean[] change = new boolean[2];
        byte[] maleLv = {'{', 0, 0, 0, 0, 0, 0, 0, 1, '}'};
        db.scriptContactList = (sql, args) -> {
            check(args.length == 0 && sql.endsWith(" LIMIT 2049") && sql.contains("substr(r.lvbuff,1,262145)"));
            boolean normalized = sql.contains(",1,4097),'',substr(i.reserved1");
            boolean official = sql.contains("r.username LIKE 'gh\\_%' ESCAPE '\\'");
            check(official ? !normalized && sql.contains("r.verifyFlag!=0")
                    : sql.contains("(r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0")
                    && sql.contains("OR r.username=(SELECT value FROM userinfo WHERE id=2)")
                    && sql.contains("r.username NOT LIKE '%chatroom'"));
            if (queries.getAndIncrement() < 3) System.out.println("PL_DIRECTORY_SQL	"
                    + (official ? "official" : normalized ? "friend-map" : "friend") + "	" + sql);
            if (change[0]) db.accountValue = "replacement";
            if (change[1]) gp0.j1.STORE.f = new gp0.j1.Database();
            if (override.get() != null) return override.get();
            if (official) return List.<Object[]>of(new Object[]{"gh_fixture", "official-alias", "", "Public", "official-id", null, "small", null, 4.75});
            return List.<Object[]>of(new Object[]{"friend", "alias", " Remark ", "Nick", normalized ? "" : "friend-id", "full", "small", maleLv, 1L},
                    new Object[]{"account", null, null, null, null, null, null, null, "1"});
        };
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    void lists(event) {
                        java.util.List friends = getFriendList();
                        FriendInfo one = (FriendInfo) friends.get(0);
                        if (friends.size() != 2 || !one.getWxId().equals("friend") || !one.getName().equals(" Remark  (Nick)")
                                || one.getGender() != 1 || !one.getEncryptedUsername().equals("friend-id")) throw new AssertionError("typed friend");
                        java.util.Map map = (java.util.Map) getFriendListInfo().get(0);
                        if (map.size() != 12 || !map.get("displayName").equals(one.getName()) || !map.get("customWxId").equals("alias")
                                || !map.get("avatarUrl").equals("full") || !map.get("region").equals("")
                                || !map.get("gender").equals(Integer.valueOf(1)) || !map.get("type").equals(Integer.valueOf(1))
                                || map.containsKey("encryptedUsername")) throw new AssertionError("map projection");
                        WeChatContact two = (WeChatContact) getOfficialList().get(0);
                        if (!two.isOfficialAccount() || !two.wxId.equals("gh_fixture") || !two.getEncryptedUsername().equals("official-id")
                                || !two.getAlias().equals("official-alias") || !two.getAvatarUrl().isEmpty() || two.type != 4)
                            throw new AssertionError("official projection");
                    }
                    Object pread(event) { return getFriendListInfo(); }
                    """);
            ordinary.start("""
                    Object pread(event) { return getFriendListInfo(); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            HostScriptChecks.awaitRunning(ordinary, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                owner.invoke("lists", null, true, 2000);
                check(queries.get() == 3 && db.accountReads == 6 && db.closes == 9);
                override.set(List.of());
                check(data.plContactList(false, false, r -> r).isEmpty());
                override.set(Collections.nCopies(2048, row("test", null, "x", null)));
                check(data.plContactList(false, false, r -> r).size() == 2048);
                override.set(Collections.nCopies(2049, row("test", null, "x", null)));
                expect("Contact list row capacity", () -> data.plContactList(false, false, r -> r));
                override.set(Collections.nCopies(128, row("test", "a".repeat(4096), "x", null)));
                expect("Contact list result capacity", () -> data.plContactList(false, false, r -> r));
                override.set(List.<Object[]>of(row("test", null, "x".repeat(4097), null)));
                expect("Contact list cell capacity", () -> data.plContactList(false, false, r -> r));
                override.set(Collections.nCopies(16, row("test", null, "x", new byte[262144])));
                check(data.plContactList(false, false, r -> r).size() == 16);
                override.set(Collections.nCopies(17, row("test", null, "x", new byte[262144])));
                expect("Contact list profile capacity", () -> data.plContactList(false, false, r -> r));
                override.set(List.<Object[]>of(row("test", null, "x", new byte[262145])));
                expect("Contact list profile capacity", () -> data.plContactList(false, false, r -> r));
                override.set(null);
                change[0] = true;
                expect("Database or account changed during operation", () -> data.plContactList(false, false, r -> r));
                change[0] = false;
                db.accountValue = "account";
                int before = queries.get();
                check(data.plContactList(true, true, r -> r).get(0).type() == 4 && queries.get() == before + 1);
            });
            int reads = queries.get();
            reject(() -> owner.synchronous("pread", null));
            work(ordinary, () -> reject(() -> ordinary.invoke("pread", null, true, 2000)));
            check(reads == queries.get());
            work(owner, () -> {
                change[1] = true;
                expect("Database or account changed during operation", () -> data.plContactList(true, true, r -> r));
                check(db.closes == db.accountReads + queries.get());
            });
            check(errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = previous;
            ordinary.close(); owner.close();
            HostScriptChecks.awaitOwnerExit(ordinary); HostScriptChecks.awaitOwnerExit(owner);
        }
        System.out.println("PASS PL contact lists: real interpreter, typed friend/official and 12-key map, budgets, no plain/UI call, cursor and identity (host DB doubles)");
    }
}
