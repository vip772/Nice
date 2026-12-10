package com.nice.mm.runtime.plugin;

import android.app.Application;
import com.nice.mm.core.feature.FeatureContext;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import t.mma.hooks.api.model.ContactLabelBean;

import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Real interpreters and script owners with deterministic cursor and account doubles. */
public final class PlContactLabelChecks {
    private static final class Fixture {
        final Map<String, String> sqlByRoute = new LinkedHashMap<>();
        int queries;
        boolean hasContactsColumn = true, hasLabelTable = true;
        String nameId = "02", lastKey;
        List<Object[]> idRows = List.of(new Object[]{"raw"}, new Object[]{" "}, new Object[]{"raw"}, new Object[]{""});
        List<Object[]> nameRows = List.of(new Object[]{"first", "1,  02 \0"}, new Object[]{"no", "2,002"},
                new Object[]{"internal-nul", "0\0,02,4"}, new Object[]{"space-id", "02\0\0"},
                new Object[]{"first", "02"}, new Object[]{"", "02"});
        List<Object[]> definitions = List.of(new Object[]{"", ""}, new Object[]{"", "Nameless ID"},
                new Object[]{"02", "Team"}, new Object[]{"02", "Team copy"}, new Object[]{"3", "Single"}, new Object[]{"9", ""});
        Runnable afterMembers = () -> {};

        List<Object[]> query(String sql, String[] args) {
            queries++;
            if (sql.startsWith("SELECT name FROM sqlite_master")) {
                sqlByRoute.putIfAbsent("tables", sql);
                check(args.length == 1 && ("ContactLabel".equals(args[0]) || "contactlabel".equals(args[0])));
                return hasLabelTable && "contactlabel".equals(args[0]) ? row("contactlabel") : List.of();
            }
            if (sql.equals("PRAGMA table_info(rcontact)")) {
                sqlByRoute.putIfAbsent("contact-schema", sql);
                return hasContactsColumn ? row(1L, "contactLabelids") : row(0L, "username");
            }
            if (sql.equals("PRAGMA table_info(contactlabel)")) {
                sqlByRoute.putIfAbsent("label-schema", sql);
                return List.of(new Object[]{0L, "labelid"}, new Object[]{1L, "labelname"});
            }
            if (sql.contains(" WHERE CAST(labelName AS TEXT) COLLATE BINARY=? ORDER BY CAST(labelID AS INTEGER), labelName LIMIT 1")) {
                sqlByRoute.putIfAbsent("first-by-name", sql);
                check(args.length == 1);
                lastKey = args[0];
                return "missing".equals(args[0]) ? List.of() : row((Object) nameId);
            }
            if (sql.endsWith(" ORDER BY CAST(labelID AS INTEGER), labelName LIMIT 1025")) {
                sqlByRoute.putIfAbsent("label-definitions", sql);
                check(args.length == 0);
                return definitions;
            }
            if (sql.contains(" FROM rcontact WHERE contactLabelIds=? OR ")) {
                sqlByRoute.putIfAbsent("members-id", sql);
                String key = args[0];
                lastKey = key;
                check(Arrays.equals(args, new String[]{key, key+",%", "%,"+key+",%", "%,"+key}));
                afterMembers.run();
                return idRows;
            }
            if (sql.contains(" FROM rcontact WHERE contactLabelIds IS NOT NULL ")) {
                sqlByRoute.putIfAbsent("members-name", sql);
                check(args.length == 0);
                afterMembers.run();
                return nameRows;
            }
            throw new AssertionError("Unexpected label query shape");
        }
    }

    private static List<Object[]> row(Object... values) { return Collections.singletonList(values); }

    private static void expect(String message, Work action) throws Throwable {
        try { action.run(); }
        catch (IllegalArgumentException | IllegalStateException expected) {
            if (!message.equals(expected.getMessage())) throw new AssertionError(expected);
            return;
        }
        throw new AssertionError("Expected rejection: " + message);
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        Application app = new Application();
        PluginOwner owner = new PluginOwner(feature, app, "pl-contact-labels", root, (id, state) -> {});
        gp0.j1.Database previous = gp0.j1.STORE.f, db = new gp0.j1.Database();
        gp0.j1.STORE.f = db;
        Fixture fixture = new Fixture();
        db.scriptLabels = fixture::query;
        try {
            owner.start("""
                    nice.usePlCompatibility();
                    void blanks(e) {
                        if (!getContactByLabelId(null).isEmpty() || !getContactByLabelName("\u3000\u00a0").isEmpty())
                            throw new AssertionError("blank labels");
                    }
                    java.util.List lookupId(e) { return getContactByLabelId(e); }
                    java.util.List lookupName(e) { return getContactByLabelName(e); }
                    java.util.List labelBeans(e) {
                        java.util.List result = getContactLabelList();
                        if (!result.isEmpty() && result.get(0).labelName.equals("Nameless ID")) {
                            ContactLabelBean bean = (t.mma.hooks.api.model.ContactLabelBean) result.get(1);
                            if (!bean.labelId.equals("02") || !bean.getId().equals("02") || !bean.getName().equals("Team")
                                    || !bean.getClass().getName().equals("t.mma.hooks.api.model.ContactLabelBean"))
                                throw new AssertionError("class/field/getter ABI");
                        }
                        return result;
                    }
                    java.util.List labelMaps(e) { return getContactLabelListInfo(); }
                    """);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                owner.invoke("blanks", null, true, 2000);
                check(fixture.queries == 0 && db.accountReads == 0);
                check(owner.invoke("lookupId", "%_ ", true, 2000).equals(List.of("raw", " ")));
                check(fixture.lastKey.equals("%_ "));
                check(owner.invoke("lookupName", " exact ", true, 2000).equals(List.of("first", "internal-nul", "space-id")));
                check(fixture.lastKey.equals(" exact "));
                var result = data.plContactLabelMembers("02", false);
                result.add("script-copy");
                check(data.plContactLabelMembers("02", false).equals(List.of("raw", " ")));
                check(data.plContactLabelMembers("missing", true).isEmpty());
                fixture.nameId = "";
                check(data.plContactLabelMembers("exact", true).isEmpty());
                fixture.nameId = null;
                expect("Script label field budget", () -> data.plContactLabelMembers("overlong selected ID", true));
                fixture.nameId = "02";
                fixture.hasLabelTable = false;
                check(data.plContactLabelMembers("exact", true).isEmpty());
                fixture.hasLabelTable = true;
                fixture.hasContactsColumn = false;
                check(data.plContactLabelMembers("02", false).isEmpty() && data.plContactLabelMembers("exact", true).isEmpty());
                fixture.hasContactsColumn = true;
                check(data.plContactLabelMembers("x".repeat(512), false).size() == 2);
                expect("Script label argument budget", () -> data.plContactLabelMembers("x".repeat(513), false));

                fixture.idRows = Collections.nCopies(20_000, new Object[]{"same"});
                check(data.plContactLabelMembers("02", false).equals(List.of("same")));
                fixture.idRows = Collections.nCopies(20_001, new Object[]{"same"});
                expect("Script label scan row budget", () -> data.plContactLabelMembers("02", false));
                var cap = new ArrayList<Object[]>();
                for (int i = 0; i < 3542; i++) {
                    String suffix = Integer.toString(i);
                    cap.add(new Object[]{"q".repeat(512 - suffix.length()) + suffix});
                }
                cap.add(new Object[]{"x".repeat(208)});
                fixture.idRows = cap;
                check(data.plContactLabelMembers("02", false).size() == 3543);
                cap.add(new Object[]{"over"});
                expect("Script label result budget", () -> data.plContactLabelMembers("02", false));
                fixture.idRows = row("x".repeat(513));
                expect("Script label field budget", () -> data.plContactLabelMembers("02", false));
                Object[] scan = {"x", "02,"+"z".repeat(4092)};
                fixture.nameRows = Collections.nCopies(512, scan);
                check(data.plContactLabelMembers("exact", true).equals(List.of("x")));
                fixture.nameRows = Collections.nCopies(513, scan);
                expect("Script label scan text budget", () -> data.plContactLabelMembers("exact", true));
                fixture.nameRows = row("x", "z".repeat(4097));
                expect("Script label field budget", () -> data.plContactLabelMembers("exact", true));

                verifyLists(owner, data, fixture, db);
                fixture.idRows = row("member");
                fixture.afterMembers = () -> db.accountValue = "other";
                expect("Database or account changed during operation", () -> data.plContactLabelMembers("02", false));
                db.accountValue = "account";
                fixture.afterMembers = () -> gp0.j1.STORE.f = new gp0.j1.Database();
                expect("Database or account changed during operation", () -> data.plContactLabelMembers("02", false));
                check(db.closes == db.accountReads + fixture.queries);
            });
            int before = fixture.queries;
            reject(() -> owner.synchronous("lookupId", "02"));
            check(before == fixture.queries && errors.isEmpty());
        } finally {
            gp0.j1.STORE.f = previous;
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);
        }
        for (var statement : fixture.sqlByRoute.entrySet())
            System.out.println("PL_LABEL_SQL\t" + statement.getKey() + "\t" + statement.getValue());
        System.out.println("PASS PL contact label list: the original ContactLabelBean type and seven ordered map keys, exact aliases, independent lists, definitions and weight bounds");
        System.out.println("PASS PL contact label lookups: both BeanShell globals, exact inputs, legacy schema, ordering, budgets, worker, account/DB changes and every cursor closed (host doubles)");
    }

    private static void verifyLists(PluginOwner owner, PluginData data, Fixture fixture, gp0.j1.Database db) throws Throwable {
        fixture.nameRows = List.of(new Object[]{"first", "1, 02\0"}, new Object[]{"first", "02"},
                new Object[]{"second", "02,02,999"}, new Object[]{"only", "3,3"}, new Object[]{"", "02"});
        List<?> beans = (List<?>) owner.invoke("labelBeans", null, true, 2000);
        check(beans.size() == 5);
        var noId = (ContactLabelBean) beans.get(0);
        var team = (ContactLabelBean) beans.get(1);
        var copy = (ContactLabelBean) beans.get(2);
        var single = (ContactLabelBean) beans.get(3);
        check(noId.labelId.isEmpty() && noId.userNameList.isEmpty());
        check(team.getLabelName().equals(team.getName()) && team.getLabelId().equals(team.getId()));
        check(team.userNameList == team.getUsernameList() && team.userNameList == team.getContactList()
                && team.userNameList == team.getUserNameList());
        check(team.userNameList.equals(List.of("first", "second")) && copy.userNameList.equals(team.userNameList));
        check(team.userNameList != copy.userNameList && single.userNameList.equals(List.of("only")));
        reject(() -> single.userNameList.add("invalid"));
        check(team.toString().equals("ContactLabelBean(labelId=02, labelName=Team, userNameList=[first, second])"));
        team.userNameList.add("local edit");
        check(copy.userNameList.size() == 2);
        check(new ContactLabelBean(null, null, null).toString().equals("ContactLabelBean(labelId=, labelName=, userNameList=[])"));
        var input = new ArrayList<>(List.of("a", "b"));
        var constructed = new ContactLabelBean("x", "y", input);
        input.clear();
        check(constructed.userNameList.equals(List.of("a", "b")));

        List<?> maps = (List<?>) owner.invoke("labelMaps", null, true, 2000);
        check(maps.size() == 5);
        var map = (Map<?, ?>) maps.get(1);
        check(new ArrayList<>(map.keySet()).equals(List.of("labelId", "id", "labelName", "name", "userNameList", "usernameList", "contactList")));
        check(map.get("labelId").equals("02") && map.get("id").equals("02"));
        check(map.get("labelName").equals("Team") && map.get("name").equals("Team"));
        check(map.get("userNameList").equals(List.of("first", "second")));
        check(map.get("userNameList") == map.get("usernameList") && map.get("usernameList") == map.get("contactList"));
        check(map.get("contactList") != ((Map<?, ?>) maps.get(2)).get("contactList"));
        check(((Map<?, ?>) maps.get(4)).get("name").equals(""));

        fixture.hasContactsColumn = false;
        maps = (List<?>) owner.invoke("labelMaps", null, true, 2000);
        check(((Map<?, ?>) maps.get(1)).get("contactList").equals(List.of()));
        fixture.hasContactsColumn = true;
        fixture.hasLabelTable = false;
        check(((List<?>) owner.invoke("labelBeans", null, true, 2000)).isEmpty());
        fixture.hasLabelTable = true;
        fixture.afterMembers = () -> db.accountValue = "changed during list";
        expect("Database or account changed during operation", () -> data.plContactLabels(value -> value));
        db.accountValue = "account";
        fixture.afterMembers = () -> {};

        fixture.definitions = Collections.nCopies(1024, new Object[]{"", "only a name"});
        check(data.plContactLabels(value -> value).size() == 1024);
        fixture.definitions = Collections.nCopies(1025, new Object[]{"", "only a name"});
        expect("Script label definition budget", () -> data.plContactLabels(value -> value));
        fixture.definitions = row("id", "x".repeat(513));
        expect("Script label field budget", () -> data.plContactLabels(value -> value));

        fixture.definitions = List.of(new Object[]{"a", "A"}, new Object[]{"b", "B"}, new Object[]{"c", "C"});
        var atWeight = new ArrayList<Object[]>();
        // Three definitions weigh 1932. 12942 IDs × three (200+16) + one (244+16) reaches 8 MiB exactly.
        for (int i = 0; i < 12_942; i++) {
            String suffix = Integer.toString(i);
            atWeight.add(new Object[]{"x".repeat(20 - suffix.length()) + suffix, "a,b,c"});
        }
        atWeight.add(new Object[]{"z".repeat(42), "a"});
        fixture.nameRows = atWeight;
        var atLimit = data.plContactLabels(value -> value.members().size());
        check(atLimit.equals(List.of(12_943, 12_942, 12_942)));
        atWeight.add(new Object[]{"overflow", "c"});
        expect("Script label list budget", () -> data.plContactLabels(value -> value));
    }

}
