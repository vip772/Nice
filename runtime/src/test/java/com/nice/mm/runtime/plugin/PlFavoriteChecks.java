package com.nice.mm.runtime.plugin;

import android.app.Application;
import android.database.Cursor;
import com.nice.mm.core.feature.FeatureContext;
import java.lang.reflect.Proxy;
import java.nio.file.Path;
import java.util.*;
import static com.nice.mm.runtime.plugin.PluginCapabilitiesChecks.*;

/** Real PL interpreter and owned worker with recording 3180 native fixtures. */
final class PlFavoriteChecks {
    private static final List<String> KEYS = List.of("localId", "id", "type", "typeLabel", "title", "summary", "rawTitle",
            "rawSummary", "totalSizeBytes", "updateTimeMillis", "tags");
    private static final String SOURCE = """
            nice.usePlCompatibility();
            Object many(e) { return getFavoriteList(e); }
            Object one(e) { return getFavorite(e); }
            """;
    private static final class Voice { public int y = 61_000; }
    private static final class Web { public String d = "协议标题"; }
    private static final class Proto {
        public List<Voice> f = List.of(new Voice());
        public Web j;
        Proto(boolean web) { j = web ? new Web() : null; }
    }
    private static final class Tags {
        public final List<Integer> f;
        public final List<String> e;
        Tags(List<Integer> ids, List<String> names) { f = ids; e = names; }
    }
    private static final class Fixture {
        final Map<String, String> statements = new LinkedHashMap<>();
        int queries, opened, closed, labels, allowed = 1, type = 3;
        boolean tagsAvailable = true;
        String xml = "<fav><taglist><tag>XML回退</tag></taglist></fav>", source = "42@chatroom", from = "wxid_friend";
        String lastLimit;
        Runnable afterClose;
        Cursor query(String sql, Object[] args) {
            queries++;
            if (sql.contains(" FROM FavTagInfo ")) {
                labels++;
                statements.putIfAbsent("tags", sql);
                check(Arrays.equals(args, new String[]{"3", "2", "501"}));
                if (!tagsAvailable) return null;
                return cursor(new String[]{"id", "value", "bytes"}, List.of(new Object[]{3, "工作 &amp; 笔记", 20}, new Object[]{2, "第二项", 9}), null);
            }
            boolean one = sql.contains("localId=? LIMIT 1"), star = sql.contains(" AS starBizKey");
            String key = one ? "single" : !star ? "old" : sql.contains("starType<>2") ? "filtered" : "core";
            statements.putIfAbsent(key, sql);
            check(args.length == 1);
            lastLimit = (String) args[0];
            String[] names = {"localId", "type", "updateTime", "datatotalsize", "admitted", "sourceId", "fromUser", "toUser",
                    "realChatName", "favProto", "xml", "ext", "tagProto", "sessionId", "transferCtx", "starBizKey"};
            Object[] row = {7L, type, 1_700_000_000L, 1536L, allowed, source, from, null, null,
                    new byte[]{1}, xml, null, new byte[]{2}, null, null, null};
            Runnable done = afterClose;
            afterClose = null;
            if (!star) { names = Arrays.copyOf(names, names.length - 1); row = Arrays.copyOf(row, row.length - 1); }
            return cursor(names, one && !"7".equals(lastLimit) ? List.of() : List.<Object[]>of(row), done);
        }
        Cursor cursor(String[] columns, List<Object[]> rows, Runnable done) {
            opened++;
            int[] p = {-1};
            return (Cursor) Proxy.newProxyInstance(getClass().getClassLoader(), new Class[]{Cursor.class}, (proxy, method, args) ->
                    switch (method.getName()) {
                        case "getColumnNames" -> columns;
                        case "getColumnCount" -> columns.length;
                        case "moveToNext" -> ++p[0] < rows.size();
                        case "getInt" -> ((Number) rows.get(p[0])[(int) args[0]]).intValue();
                        case "getLong" -> ((Number) rows.get(p[0])[(int) args[0]]).longValue();
                        case "getString", "getBlob" -> rows.get(p[0])[(int) args[0]];
                        case "close" -> { closed++; if (done != null) done.run(); yield null; }
                        default -> throw new AssertionError(method.getName());
                    });
        }
    }

    static void verify(FeatureContext feature, Path root, List<Throwable> errors) throws Throwable {
        TimeZone priorZone = TimeZone.getDefault();
        TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
        gp0.j1.Database prior = gp0.j1.STORE.f;
        String priorRoot = gp0.j1.STORE.favoriteRoot;
        String account = root.resolve("favorite-account").toString();
        var chat = new gp0.j1.Database();
        chat.scriptContact = (sql, args) -> List.<Object[]>of(new Object[]{args[0].endsWith("@chatroom") ? "群名" : "朋友 (昵称)"});
        gp0.j1.STORE.f = chat;
        gp0.j1.STORE.favoriteRoot = account;
        b41.u1.favoriteMemberName = "群成员名";
        var fixture = new Fixture();
        var favoriteService = new com.tencent.mm.plugin.fav.o();
        var core = new com.tencent.wcdb.core.Database();
        var migration = new ee2.n1();
        core.path = account + "/enFavorite.db";
        core.read = fixture::query;
        var legacy = new qf5.k0() {
            @Override public Cursor B(String sql, String[] args) { throw new AssertionError("Favorite must use mode 2"); }
            @Override public Cursor f(String sql, String[] args, int mode) {
                check(mode == 2);
                return fixture.query(sql, args);
            }
            @Override public String getPath() { return core.path; }
        };
        ph5.n0.favorites = favoriteService;
        ph5.n0.migration = migration;
        hd2.e.a.core = core;
        hd2.e.a.legacy = legacy;
        im.o3.favorite = ignored -> new Proto(fixture.type == 5);
        im.o3.tags = ignored -> new Tags(List.of(3, 2, 3, -1), List.of("工作 &amp; 笔记", "自定义标签"));
        PluginOwner owner = new PluginOwner(feature, new Application(), "pl-favorite", root, (id, state) -> {});
        PluginOwner other = new PluginOwner(feature, new Application(), "pl-favorite-legacy", root, (id, state) -> {});
        PluginOwner plain = new PluginOwner(feature, new Application(), "no-favorite", root, (id, state) -> {});
        try {
            favoriteService.items = new ed2.f(core);
            owner.start(SOURCE);
            HostScriptChecks.awaitRunning(owner, errors);
            PluginData data = bindTestDirectory(owner);
            work(owner, () -> {
                check(owner.invoke("one", 0L, true, 2000) == null);
                check(owner.invoke("one", -1L, true, 2000) == null && fixture.queries == 0);
                var list = (List<?>) owner.invoke("many", 0, true, 2000);
                check(fixture.lastLimit.equals("1") && list.size() == 1);
                var value = (Map<?, ?>) list.get(0);
                check(new ArrayList<>(value.keySet()).equals(KEYS));
                check(value.get("id").equals(7L) && value.get("localId").equals(7L) && value.get("type").equals(3));
                check(value.get("title").equals("语音收藏") && value.get("rawTitle").equals("语音收藏"));
                check(value.get("rawSummary").equals("语音 · 1分1秒 · 群名（42@chatroom） · 朋友 (昵称) / 群成员名（wxid_friend）"));
                check(((String) value.get("summary")).endsWith(" · 2023-11-14 · 1.5 KB"));
                check(value.get("updateTimeMillis").equals(1_700_000_000_000L) && value.get("totalSizeBytes").equals(1536L));
                check(value.get("tags").equals(List.of("工作 & 笔记", "第二项", "自定义标签")));
                check(owner.invoke("one", 7L, true, 2000).equals(value));
                check(owner.invoke("one", 8L, true, 2000) == null);
                migration.o = true;
                check(data.plFavoriteList(1000).size() == 1 && fixture.lastLimit.equals("200"));
                fixture.type = 5;
                fixture.xml = "<fav><pagetitle><![CDATA[链接标题 &amp; 说明]]></pagetitle><taglist><tag>XML 标签</tag></taglist></fav>";
                fixture.tagsAvailable = false;
                check(data.plFavorite(7).get("title").equals("链接标题 & 说明"));
                check(data.plFavorite(7).get("tags").equals(List.of("工作 & 笔记", "自定义标签")));
                im.o3.tags = ignored -> new Tags(List.of(3, 2), List.of());
                check(data.plFavorite(7).get("tags").equals(List.of("XML 标签")));
                fixture.tagsAvailable = true;
                check(data.plFavorite(7).get("tags").equals(List.of("工作 & 笔记", "第二项")));
                fixture.xml = "<fav/>";
                check(data.plFavorite(7).get("title").equals("协议标题"));
                int before = im.o3.converted;
                fixture.allowed = 0;
                check(data.plFavorite(7) == null && data.plFavoriteList(8).isEmpty());
                check(im.o3.converted == before);
                fixture.allowed = 1;
                int labels = fixture.labels;
                fixture.afterClose = () -> gp0.j1.STORE.favoriteRoot = account + "-other";
                check(data.plFavorite(7) == null && labels == fixture.labels);
                gp0.j1.STORE.favoriteRoot = account;
                fixture.afterClose = () -> chat.accountValue = "different";
                check(data.plFavorite(7) == null && labels == fixture.labels);
                chat.accountValue = "account";
                check(data.plFavorite(7) != null && fixture.opened == fixture.closed);
            });
            int before = fixture.queries;
            reject(() -> owner.synchronous("many", 2));
            reject(() -> owner.synchronous("one", 7L));
            check(fixture.queries == before);
            favoriteService.items = new gd2.d(legacy);
            work(owner, () -> check(data.plFavoriteList(3).isEmpty())); // Never fall across a live generation.
            check(fixture.queries == before);
            owner.close();
            HostScriptChecks.awaitOwnerExit(owner);

            other.start(SOURCE);
            HostScriptChecks.awaitRunning(other, errors);
            bindTestDirectory(other);
            work(other, () -> {
                check(((List<?>) other.invoke("many", 8, true, 2000)).size() == 1);
                fixture.afterClose = other::close;
                reject(() -> other.invoke("many", 8, true, 2000));
            });
            HostScriptChecks.awaitOwnerExit(other);
            plain.start("Object many(e) { return getFavoriteList(e); }");
            HostScriptChecks.awaitRunning(plain, errors);
            bindTestDirectory(plain);
            before = fixture.queries;
            work(plain, () -> reject(() -> plain.invoke("many", 1, true, 2000)));
            check(fixture.queries == before && fixture.opened == fixture.closed && chat.writes == 0 && errors.isEmpty());
            for (var entry : fixture.statements.entrySet()) System.out.println("PL_FAVORITE_SQL\t" + entry.getKey() + "\t" + entry.getValue());
        } finally {
            for (PluginOwner item : List.of(owner, other, plain)) { item.close(); HostScriptChecks.awaitOwnerExit(item); }
            gp0.j1.STORE.f = prior;
            gp0.j1.STORE.favoriteRoot = priorRoot;
            b41.u1.favoriteMemberName = null;
            ph5.n0.favorites = null;
            ph5.n0.migration = null;
            hd2.e.a.core = null;
            hd2.e.a.legacy = null;
            im.o3.favorite = null;
            im.o3.tags = null;
            TimeZone.setDefault(priorZone);
        }
        System.out.println("PASS PL favorite reads through real interpreter: 11 keys, display source and labels, store/account/worker isolation, denied bytes before native conversion and closed cursors (host doubles)");
    }
}
