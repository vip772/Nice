package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Real BeanShell signatures, using explicit account and conversation cursor doubles. */
public final class PlUnreadChecks {
    private static final class Fixture {
        final LinkedHashMap<String, String> statements = new LinkedHashMap<>();
        int reads;
        String total = "12", arg;
        Runnable afterQuery = () -> {};

        List<Object[]> query(String sql, String[] args) {
            reads++;
            check(args.length == 1);
            arg = args[0];
            if (sql.endsWith(" FROM rconversation WHERE username NOT LIKE ?")) {
                check("wxid_hchat_group_%".equals(arg));
                statements.putIfAbsent("total", sql);
                afterQuery.run();
                return List.<Object[]>of(new Object[]{total});
            }
            check(sql.endsWith(" FROM rconversation WHERE username=? LIMIT 1"));
            statements.putIfAbsent("one", sql);
            afterQuery.run();
            if (arg.equals("missing")) return List.of();
            String value = switch (arg) {
                case "group@chatroom" -> "5";
                case "negative" -> "-4";
                case "signed" -> "+3";
                case "null count" -> ""; // bounded projection represents a real NULL as empty
                case "trailing space" -> "5 ";
                case "nul" -> "1\0x";
                case "not integer" -> "1.5";
                case "32-bit overflow" -> "2147483648";
                case "at field limit" -> "0".repeat(63) + "1";
                case "over field limit" -> "0".repeat(64) + "1";
                case "over byte limit" -> null; // the SQL sentinel, not a persisted NULL count
                default -> { check(arg.equals("u".repeat(512))); yield "2"; }
            };
            return List.<Object[]>of(new Object[]{value});
        }
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        Application app = new Application();
        PluginOwner owner = new PluginOwner(feature, app, "pl-unread", root, (id, state) -> {});
        gp0.j1.Database previous = gp0.j1.STORE.f, db = new gp0.j1.Database();
        Fixture fixture = new Fixture();
        db.scriptUnread = fixture::query;
        gp0.j1.STORE.f = db;
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    int one(e) { return getUnreadCount(e); }
                    int total(e) { return getAllUnreadCount(); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                check(owner.invoke("one", null, true, 2000).equals(0));
                check(owner.invoke("one", "\u3000\u00a0\t", true, 2000).equals(0));
                check(fixture.reads == 0 && db.accountReads == 0);
                check(owner.invoke("one", "\u2007 group@chatroom\u00a0", true, 2000).equals(5));
                check(fixture.arg.equals("group@chatroom"));
                check(owner.invoke("total", null, true, 2000).equals(12));
                check(data.plUnreadCount("negative") == -4 && data.plUnreadCount("signed") == 3);
                for (String key : List.of("missing", "null count", "trailing space", "nul", "not integer", "32-bit overflow"))
                    check(data.plUnreadCount(key) == 0);
                check(data.plUnreadCount("u".repeat(512)) == 2 && data.plUnreadCount("at field limit") == 1);
                int reads = fixture.reads;
                reject(() -> data.plUnreadCount("u".repeat(513)));
                check(fixture.reads == reads);
                reject(() -> data.plUnreadCount("over field limit"));
                reject(() -> data.plUnreadCount("over byte limit"));
                fixture.total = "2147483648";
                check(data.plAllUnreadCount() == 0);
                fixture.total = null;
                check(data.plAllUnreadCount() == 0);
                fixture.total = "12";
                fixture.afterQuery = () -> db.accountValue = "other";
                reject(() -> data.plAllUnreadCount());
                db.accountValue = "account";
                fixture.afterQuery = () -> gp0.j1.STORE.f = new gp0.j1.Database();
                reject(() -> data.plUnreadCount("group@chatroom"));
                check(db.closes == db.accountReads + fixture.reads && db.writes == 0);
            });
            int before = fixture.reads;
            reject(() -> owner.synchronous("one", "group@chatroom"));
            reject(() -> owner.synchronous("total", null));
            check(fixture.reads == before && errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = previous;
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
        }
        for (var statement : fixture.statements.entrySet())
            System.out.println("PL_UNREAD_SQL\t" + statement.getKey() + "\t" + statement.getValue());
        System.out.println("PASS PL unread counts: both real interpreter signatures, Unicode target trim, integer parsing, budgets, account/DB/worker guards and closed cursors (host doubles)");
    }
}
