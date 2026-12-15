package com.nice.mm.runtime.plugin;

import android.database.Cursor;
import android.os.CancellationSignal;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import java.io.File;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.*;

/** Worker read from the active account's favorite store. Never owns a host DB or exposes native items. */
final class PlFavoriteReader {
    private static final int RAW_ROW_BYTES = 128 * 1024, RAW_BATCH_BYTES = 512 * 1024;
    private static final int TAG_IDS = 4096, TAG_BATCH = 500, TAG_NAME_BYTES = 2048;
    private static final int RESULT_BYTES = 1024 * 1024;
    private static final List<String> PAYLOAD = List.of("sourceId", "fromUser", "toUser", "realChatName", "favProto",
            "xml", "ext", "tagProto", "sessionId", "transferCtx");
    private static final String OLD_LIST = itemQuery(false, true, false);
    private static final String CORE_LIST = itemQuery(true, true, false);
    private static final String CORE_FILTERED = itemQuery(true, true, true);
    private static final String SINGLE = itemQuery(true, false, false);

    private final ClassLoader loader;
    private final Class<?> serviceApi, serviceClass, coreStorage, oldStorage, migrationApi, migrationClass;
    private final Method service, storage, accountStorage, accountPath, providerCore, providerOld, corePath,
            oldPath, coreRead, oldRead, convertRow;
    private final Field coreDatabase, oldDatabase, provider, migrationEnabled;
    private final Constructor<?> rowType;
    private WeakReference<Object> identity;

    PlFavoriteReader(ClassLoader loader, com.nice.mm.core.host.HostProfile profile) throws Exception {
        this.loader = loader;
        boolean modern = profile == com.nice.mm.core.host.HostProfile.V8080_3220;
        serviceApi = type(modern ? "be2.r6" : "tc2.h6");
        serviceClass = type(modern ? "com.tencent.mm.plugin.fav.n" : "com.tencent.mm.plugin.fav.o");
        service = method(type(modern ? "fi5.n0" : "ph5.n0"), "c", type(modern ? "fi5.m" : "ph5.m"), true, Class.class);
        storage = method(serviceClass, modern ? "Vj" : "sj", type(modern ? "be2.q5" : "tc2.h5"), false);
        accountStorage = method(type(modern ? "zp0.j1" : "gp0.j1"), "x", type(modern ? "zp0.b0" : "gp0.b0"), true);
        accountPath = method(accountStorage.getReturnType(), "h", String.class, false);
        Class<?> core = type("com.tencent.wcdb.core.Database"), wrapper = type(modern ? "gg5.k0" : "qf5.k0");
        coreStorage = type(modern ? "me2.f" : "ed2.f"); oldStorage = type(modern ? "oe2.d" : "gd2.d");
        coreDatabase = field(coreStorage, "d", core, false);
        oldDatabase = field(oldStorage, "d", wrapper, false);
        Class<?> dbProvider = type(modern ? "pe2.e" : "hd2.e");
        provider = field(dbProvider, "a", dbProvider, true);
        providerCore = method(dbProvider, "b", core, false);
        providerOld = method(dbProvider, "a", wrapper, false);
        corePath = method(core, "getPath", String.class, false);
        oldPath = method(wrapper, "getPath", String.class, false);
        coreRead = method(type(modern ? "jz5.a" : "ny5.a"), "g", Cursor.class, true, core, String.class, Object[].class, CancellationSignal.class);
        oldRead = method(wrapper, "f", Cursor.class, false, String.class, String[].class, int.class);
        migrationApi = type(modern ? "be2.h6" : "tc2.x5"); migrationClass = type(modern ? "mf2.o1" : "ee2.n1");
        migrationEnabled = field(migrationClass, "o", boolean.class, false);
        rowType = type(modern ? "be2.u3" : "tc2.m3").getDeclaredConstructor();
        convertRow = method(type(modern ? "lm.o3" : "im.o3"), "convertFrom", void.class, false, Cursor.class);
    }

    @FunctionalInterface interface AccountCheck { void verify() throws Exception; }

    List<Map<String, Object>> read(long localId, int limit, Runnable check, AccountCheck account,
                                   PlFavoriteValues.Names names) throws Exception {
        check.run();
        boolean list = localId == 0;
        Snapshot nativeStore = current(list, null);
        if (identity != null && identity.get() != nativeStore.database()) throw new HostNotReadyException();
        if (identity == null) identity = new WeakReference<>(nativeStore.database());
        int max = list ? Math.min(200, Math.max(1, limit)) : 1;
        String sql = !list ? SINGLE : !nativeStore.core() ? OLD_LIST : nativeStore.filter() ? CORE_FILTERED : CORE_LIST;
        var args = new String[]{list ? Integer.toString(max) : Long.toString(localId)};
        var values = new PlFavoriteValues(loader);
        var drafts = new ArrayList<PlFavoriteValues.Draft>();
        var tagIds = new LinkedHashSet<Integer>();
        int occurrences = 0;
        int columns = 5 + PAYLOAD.size() + (!list || nativeStore.core() ? 1 : 0);
        try (Cursor cursor = query(nativeStore, sql, args)) {
            if (cursor == null || cursor.getColumnCount() != columns) throw new HostNotReadyException();
            int rows = 0;
            while (cursor.moveToNext()) {
                check.run();
                if (++rows > max || cursor.getInt(4) != 1) throw new IllegalArgumentException("Favorite row or byte capacity");
                long id = cursor.getLong(0);
                if (!list && id != localId) throw new HostNotReadyException();
                Object nativeRow = rowType.newInstance();
                HostReflection.invoke(convertRow, nativeRow, cursor);
                var draft = values.draft(nativeRow, id, cursor.getInt(1), cursor.getLong(2), cursor.getLong(3), TAG_IDS - occurrences);
                occurrences += draft.ids().size();
                tagIds.addAll(draft.ids());
                drafts.add(draft);
            }
        }
        verify(nativeStore, list, check);
        account.verify();
        Map<Integer, String> tags = loadTags(nativeStore, tagIds, check);
        var result = new ArrayList<Map<String, Object>>(drafts.size());
        long bytes = 0;
        for (var draft : drafts) {
            check.run();
            Map<String, Object> rendered = values.render(draft, tags, names);
            bytes += 896L + 2L * (((String) rendered.get("title")).length() * 2L
                    + ((String) rendered.get("summary")).length() + ((String) rendered.get("rawSummary")).length())
                    + 8L * 24L * 2L;
            if (bytes > RESULT_BYTES) throw new IllegalArgumentException("Favorite value capacity");
            result.add(rendered);
        }
        verify(nativeStore, list, check);
        return result;
    }

    private record Snapshot(Object account, Object storage, Object database, boolean core, boolean filter, File path) { }
    private Snapshot current(boolean list, Snapshot before) throws Exception {
        Object account = HostReflection.invoke(accountStorage, null);
        if (account == null || before != null && account != before.account()) throw new HostNotReadyException();
        String root = (String) HostReflection.invoke(accountPath, account);
        if (root == null || !new File(root).isAbsolute()) throw new HostNotReadyException();
        File expected = new File(root, "enFavorite.db").getCanonicalFile();
        if (before != null && !before.path().equals(expected)) throw new HostNotReadyException();
        Object nativeService = HostReflection.invoke(service, null, serviceApi);
        if (nativeService == null || nativeService.getClass() != serviceClass) throw new HostNotReadyException();
        Object selected = HostReflection.invoke(storage, nativeService);
        if (selected == null) throw new HostNotReadyException();
        boolean core = selected.getClass() == coreStorage;
        if (!core && selected.getClass() != oldStorage) throw new HostNotReadyException();
        Object db = (core ? coreDatabase : oldDatabase).get(selected);
        Object current = HostReflection.invoke(core ? providerCore : providerOld, provider.get(null));
        if (db == null || db != current) throw new HostNotReadyException();
        String path = (String) HostReflection.invoke(core ? corePath : oldPath, db);
        if (path == null || !new File(path).getCanonicalFile().equals(expected)) throw new HostNotReadyException();
        if (HostReflection.invoke(accountStorage, null) != account) throw new HostNotReadyException();
        return new Snapshot(account, selected, db, core, core && list && excludeMigrated(), expected);
    }
    private boolean excludeMigrated() {
        try {
            Object state = HostReflection.invoke(service, null, migrationApi);
            return !migrationClass.isInstance(state) || !migrationEnabled.getBoolean(state);
        } catch (Exception | LinkageError unavailable) { return true; } // Same fallback as ed2.f.Z0.
    }
    private void verify(Snapshot expected, boolean list, Runnable check) throws Exception {
        check.run();
        Snapshot now = current(list, expected);
        if (now.account() != expected.account() || now.storage() != expected.storage()
                || now.database() != expected.database() || now.filter() != expected.filter()
                || !now.path().equals(expected.path())) throw new HostNotReadyException();
        check.run();
    }
    private Cursor query(Snapshot store, String sql, String[] args) throws Exception {
        return (Cursor) (store.core() ? HostReflection.invoke(coreRead, null, store.database(), sql, args, null)
                : HostReflection.invoke(oldRead, store.database(), sql, args, 2));
    }
    private Map<Integer, String> loadTags(Snapshot store, Set<Integer> tags, Runnable check) throws Exception {
        if (tags.isEmpty()) return Map.of();
        var ids = new ArrayList<>(tags);
        var names = new HashMap<Integer, String>();
        for (int start = 0; start < ids.size(); start += TAG_BATCH) {
            check.run();
            var batch = ids.subList(start, Math.min(ids.size(), start + TAG_BATCH));
            String[] args = new String[batch.size() + 1];
            for (int i = 0; i < batch.size(); i++) args[i] = Integer.toString(batch.get(i));
            args[batch.size()] = Integer.toString(TAG_BATCH + 1);
            String bytes = "length(CAST(name AS BLOB))";
            String sql = "SELECT id, CASE WHEN " + bytes + "<=" + TAG_NAME_BYTES + " THEN name END, " + bytes
                    + " FROM FavTagInfo WHERE id IN (" + String.join(",", Collections.nCopies(batch.size(), "?")) + ") LIMIT ?";
            Cursor lookup;
            try { lookup = query(store, sql, args); }
            catch (Exception | LinkageError unavailable) {
                check.run();
                continue;
            }
            try (Cursor cursor = lookup) {
                // The source retains the tagProto.e/XML fallback when label lookup is unavailable.
                if (cursor == null || cursor.getColumnCount() != 3) continue;
                int rows = 0;
                while (cursor.moveToNext()) {
                    check.run();
                    if (++rows > TAG_BATCH || cursor.getLong(2) > TAG_NAME_BYTES)
                        throw new IllegalArgumentException("Favorite label capacity");
                    int id = cursor.getInt(0);
                    String name = PlFavoriteValues.tagName(cursor.getString(1));
                    if (tags.contains(id) && !name.isEmpty()) names.put(id, name);
                }
            } catch (android.database.SQLException unavailable) {
                // Native schema unavailable: keep source fallback without retry or cross-database lookup.
            }
        }
        return names;
    }

    private static String itemQuery(boolean star, boolean list, boolean filter) {
        // The CTE holding rowids retains only lengths; no XML/proto is projected on a denied batch.
        var fields = new ArrayList<>(PAYLOAD);
        if (star) fields.add("starBizKey");
        var size = new StringJoiner("+");
        var selected = new StringJoiner(",");
        for (String field : fields) {
            size.add("coalesce(length(CAST(" + field + " AS BLOB)),0)");
            selected.add("CASE WHEN cap.admitted THEN f." + field + " END AS " + field);
        }
        String where = list ? "itemStatus>0" + (filter ? " AND (starType IS NULL OR starType<>2)" : "")
                + " ORDER BY updateTime DESC LIMIT ?" : "localId=? LIMIT 1";
        return "WITH picked AS (SELECT rowid AS rid,updateTime," + size + " AS bytes FROM FavItemInfo WHERE " + where
                + "), cap AS (SELECT sum(bytes)<=" + RAW_BATCH_BYTES + " AND max(bytes)<=" + RAW_ROW_BYTES
                + " AS admitted FROM picked) SELECT f.localId AS localId,f.type AS type,f.updateTime AS updateTime,"
                + "f.datatotalsize AS datatotalsize,cap.admitted," + selected
                + " FROM picked JOIN FavItemInfo f ON f.rowid=picked.rid CROSS JOIN cap"
                + (list ? " ORDER BY picked.updateTime DESC" : "");
    }
    private Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    private static Method method(Class<?> owner, String name, Class<?> returns, boolean isStatic, Class<?>... args) throws Exception {
        Method method = HostReflection.findMethod(owner, name, args);
        if (method.getDeclaringClass() != owner || method.getReturnType() != returns
                || Modifier.isStatic(method.getModifiers()) != isStatic) throw new NoSuchMethodException("Favorite native contract");
        return method;
    }
    private static Field field(Class<?> owner, String name, Class<?> expected, boolean isStatic) throws Exception {
        Field field = HostReflection.findField(owner, name);
        if (field.getDeclaringClass() != owner || field.getType() != expected
                || Modifier.isStatic(field.getModifiers()) != isStatic) throw new NoSuchFieldException("Favorite native contract");
        return field;
    }
}
