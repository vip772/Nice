package com.nice.mm.runtime.host;

import android.content.Context;
import android.database.Cursor;
import android.os.ParcelFileDescriptor;
import android.os.Bundle;
import android.os.ResultReceiver;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.config.GroupLeaveFavoritesProtocol;
import java.lang.ref.WeakReference;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Settings-owned, read-only favorite pages for 3180. The native m9 list is an unbounded
 * cumulative prefix and s2.R0 also starts network work. Instead, use the same service/storage
 * and visibility rules with a bounded SQL keyset (updateTime, localId), including tied times.
 * No native favorite, database, content list or Activity is retained between calls.
 */
public final class HostGroupLeaveFavoritesPage implements AutoCloseable {
    // The partition also rejects reopening while an old cancelled native query still runs.
    private static final SharedTasks TASKS = new SharedTasks(1,
            Map.of(GroupLeaveFavoritesProtocol.TASK_PARTITION, (long) GroupLeaveFavoritesProtocol.TASK_CAPACITY));
    private static final ResourceBudget PAGE_WORKSPACE = new ResourceBudget(
            Map.of(GroupLeaveFavoritesProtocol.WORKSPACE_PARTITION, GroupLeaveFavoritesProtocol.WORKSPACE_BYTES));
    private static final ResourceBudget RETAINED_METADATA = new ResourceBudget(
            Map.of(GroupLeaveFavoritesProtocol.METADATA_PARTITION, GroupLeaveFavoritesProtocol.METADATA_BYTES));
    // One closed generation can outlive its SettingsEntry while native I/O is still exiting.
    // Preserve failed VFS cleanup for the next explicit close/open, without a timer or polling.
    private static final AtomicReference<HostGroupLeaveFavoritesPage> RETIRED = new AtomicReference<>();
    private final TaskOwner owner;
    private final ClassLoader loader;
    private final Context application;
    private AutoCloseable retainedMetadata;
    private final AtomicBoolean closed = new AtomicBoolean();
    // Reflection metadata only; each call resolves all live database identities anew.
    private volatile HostDirectory directory;
    private volatile NativeAccess access;
    private volatile HostGroupLeaveFavoriteMedia media;
    private volatile QuerySession querySession;

    private record Identity(String account, Object contactDatabase, Object storage, Object database,
                            boolean core, String visibility) { }
    private record QuerySession(String namespace, String account, WeakReference<Object> contactDatabase,
                                WeakReference<Object> storage, WeakReference<Object> database, boolean core,
                                int type, String search, String visibility) {
        boolean sameIdentity(Identity current) {
            return account.equals(current.account()) && contactDatabase.get() == current.contactDatabase()
                    && storage.get() == current.storage() && database.get() == current.database()
                    && core == current.core() && visibility.equals(current.visibility());
        }
        boolean sameQuery(Identity current, int requestedType, String requestedSearch) {
            return sameIdentity(current) && type == requestedType && search.equals(requestedSearch);
        }
    }
    private static final class IdentityChanged extends Exception { }
    private static final class InvalidCursor extends Exception { }

    public HostGroupLeaveFavoritesPage(ClassLoader loader) { this(null, loader); }

    public HostGroupLeaveFavoritesPage(Context context, ClassLoader loader) {
        HostGroupLeaveFavoritesPage previous = RETIRED.get();
        if (previous != null) {
            try { previous.releaseRetained(); }
            catch (RuntimeException failure) { throw new RejectedExecutionException("Previous favorite media cleanup is pending", failure); }
        }
        this.loader = loader;
        application = context == null ? null : context.getApplicationContext();
        owner = TASKS.open(GroupLeaveFavoritesProtocol.TASK_PARTITION,
                GroupLeaveFavoritesProtocol.TASK_CAPACITY, ignored -> { });
        try {
            retainedMetadata = RETAINED_METADATA.reserve(GroupLeaveFavoritesProtocol.METADATA_PARTITION,
                    GroupLeaveFavoritesProtocol.METADATA_BYTES);
        } catch (RejectedExecutionException busy) {
            owner.close();
            throw busy;
        }
    }

    @SuppressWarnings("deprecation")
    public void request(Bundle data) {
        ResultReceiver reply = data == null ? null : data.getParcelable("reply");
        if (reply == null || closed.get()) return;
        String account = data.getString("account", "");
        String cursor = data.getString("cursor", "");
        String search = data.getString("search", "");
        int type = data.getInt("type", GroupLeaveFavoritesProtocol.TYPE_ALL);
        String action = data.getString("action", "page");
        String id = data.getString("id", "");
        boolean openMedia = "openMedia".equals(action);
        if (data.getInt("version") != GroupLeaveFavoritesProtocol.VERSION
                || !GroupLeaveFavoritesProtocol.validText(account, GroupLeaveFavoritesProtocol.MAX_ACCOUNT_CHARS)
                || !GroupLeaveFavoritesProtocol.validText(cursor, GroupLeaveFavoritesProtocol.MAX_CURSOR_CHARS)
                || !GroupLeaveFavoritesProtocol.validText(search, GroupLeaveFavoritesProtocol.MAX_SEARCH_CHARS)
                || !GroupLeaveFavoritesProtocol.validType(type) || !cursor.isEmpty() && account.isBlank()
                || !"page".equals(action) && !openMedia
                || openMedia && (account.isBlank() || type != 2 && type != 4 || !validId(id))) {
            reply.send(GroupLeaveFavoritesProtocol.FAILED, null);
            return;
        }
        String query = search.strip().toLowerCase(Locale.US);
        try {
            owner.submit(() -> {
                if (closed.get()) return;
                try {
                    if (openMedia) openMedia(account, id, type, reply);
                    else page(account, cursor, type, query, reply);
                }
                catch (IdentityChanged changed) {
                    querySession = null;
                    if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.ACCOUNT_CHANGED, null);
                } catch (InvalidCursor invalid) {
                    if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.FAILED, null);
                } catch (RejectedExecutionException busy) {
                    if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.BUSY, null);
                } catch (HostGroupLeaveFavoriteMetadata.Capacity capacity) {
                    Bundle failure = new Bundle(); failure.putString("reason", capacity.getMessage());
                    if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.FAILED, failure);
                } catch (Exception failure) {
                    if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.FAILED, null);
                }
            }, this::releaseRetained);
        } catch (RejectedExecutionException busy) {
            if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.BUSY, null);
        }
    }

    private void page(String expectedAccount, String token, int type, String search, ResultReceiver reply) throws Exception {
        HostEnvironment.requireWorker();
        try (AutoCloseable workspace = PAGE_WORKSPACE.reserve(
                GroupLeaveFavoritesProtocol.WORKSPACE_PARTITION, GroupLeaveFavoritesProtocol.WORKSPACE_BYTES)) {
            pageWithWorkspace(expectedAccount, token, type, search, reply);
        }
    }

    private void pageWithWorkspace(String expectedAccount, String token, int type, String search, ResultReceiver reply) throws Exception {
        if (directory == null) directory = new HostDirectory(loader);
        if (access == null) access = new NativeAccess(loader);
        if (closed.get()) { directory.close(); return; }
        Identity identity = identity();
        if (!expectedAccount.isEmpty() && !expectedAccount.equals(identity.account())) throw new IdentityChanged();
        QuerySession previous = querySession;
        if (previous != null && !previous.sameIdentity(identity)) throw new IdentityChanged();

        QuerySession active;
        long beforeTime = 0L, beforeId = 0L;
        if (token.isEmpty()) {
            active = previous != null && previous.sameQuery(identity, type, search)
                    ? previous : newSession(identity, type, search);
        } else {
            GroupLeaveFavoritesProtocol.KeysetCursor position = GroupLeaveFavoritesProtocol.decodeCursor(token);
            if (position == null || previous == null || !previous.namespace().equals(position.namespace()))
                throw new InvalidCursor();
            if (!previous.sameIdentity(identity)) throw new IdentityChanged();
            if (previous.type() != type || !previous.search().equals(search)) throw new InvalidCursor();
            active = previous;
            beforeTime = position.time();
            beforeId = position.id();
        }
        String namespace = active.namespace();
        StringBuilder sql = new StringBuilder("SELECT localId,type,updateTime FROM FavItemInfo WHERE itemStatus>0");
        if (!identity.visibility().isEmpty()) sql.append(" AND (").append(identity.visibility()).append(')');
        if (type == GroupLeaveFavoritesProtocol.TYPE_OTHER) sql.append(" AND type NOT IN (1,2,3,4)");
        else if (type > 0) sql.append(" AND type=").append(type);
        String[] arguments;
        if (!token.isEmpty()) {
            sql.append(" AND (updateTime<? OR (updateTime=? AND localId<?))");
            arguments = new String[] {Long.toString(beforeTime), Long.toString(beforeTime), Long.toString(beforeId)};
        } else arguments = new String[0];
        sql.append(" ORDER BY updateTime DESC,localId DESC LIMIT ")
                .append(GroupLeaveFavoritesProtocol.MAX_PAGE_ITEMS + 1);
        ArrayList<Bundle> rows = new ArrayList<>(GroupLeaveFavoritesProtocol.MAX_PAGE_ITEMS);
        int scanned = 0, bytes = 4096;
        boolean more = false;
        long lastTime = beforeTime, lastId = beforeId;
        try (Cursor result = access.query(identity, sql.toString(), arguments)) {
            if (result == null) throw new IllegalStateException("Favorite cursor unavailable");
            while (result.moveToNext()) {
                if (closed.get() || Thread.currentThread().isInterrupted()) return;
                if (scanned == GroupLeaveFavoritesProtocol.MAX_PAGE_ITEMS) { more = true; break; }
                long id = result.getLong(0), time = result.getLong(2);
                int nativeType = result.getInt(1);
                if (id <= 0 || time < 0 || scanned > 0 && (time > lastTime || time == lastTime && id >= lastId)
                        || !token.isEmpty() && (time > beforeTime || time == beforeTime && id >= beforeId))
                    throw new IllegalStateException("Favorite ordering changed");
                lastTime = time; lastId = id; scanned++;
                FavoriteRow metadata = metadata(identity, id, nativeType, time, search);
                String idText = Long.toString(id);
                if (!metadata.fields().matches() && !idText.contains(search)) continue;
                String title = metadata.fields().title(), snippet = metadata.fields().summary();
                ArrayList<String> tags = metadata.fields().tags();
                bytes += GroupLeaveFavoritesProtocol.rowBytes(idText, title, snippet, tags);
                if (bytes > GroupLeaveFavoritesProtocol.MAX_PAGE_BYTES)
                    throw new IllegalStateException("Favorite page capacity");
                Bundle row = new Bundle();
                row.putString("id", idText); row.putString("title", title); row.putInt("type", nativeType);
                row.putString("snippet", snippet); row.putStringArrayList("tags", tags);
                row.putLong("totalSize", metadata.totalSize());
                row.putLong("updateTime", time > 0 && time < 10_000_000_000L ? time * 1000 : time);
                rows.add(row);
            }
        }
        Identity after = identity();
        if (!same(identity, after)) throw new IdentityChanged();
        String next = more ? GroupLeaveFavoritesProtocol.encodeCursor(namespace, lastTime, lastId) : "";
        synchronized (this) {
            if (closed.get()) return;
            querySession = active;
        }
        Bundle response = new Bundle();
        response.putInt("version", GroupLeaveFavoritesProtocol.VERSION);
        response.putString("account", identity.account());
        response.putParcelableArrayList("rows", rows);
        response.putBoolean("hasMore", more); response.putString("cursor", next);
        if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.OK, response);
    }

    private static boolean validId(String value) {
        if (value == null || !value.matches("[0-9]{1,19}")) return false;
        try { return Long.parseLong(value) > 0; } catch (NumberFormatException invalid) { return false; }
    }

    private void openMedia(String account, String id, int type, ResultReceiver reply) throws Exception {
        HostEnvironment.requireWorker();
        try (AutoCloseable workspace = PAGE_WORKSPACE.reserve(
                GroupLeaveFavoritesProtocol.WORKSPACE_PARTITION, GroupLeaveFavoritesProtocol.WORKSPACE_BYTES)) {
            if (application == null) throw new IllegalStateException("Favorite media context unavailable");
            if (directory == null) directory = new HostDirectory(loader);
            if (access == null) access = new NativeAccess(loader);
            Identity before = identity();
            if (!account.equals(before.account()) || querySession != null && !querySession.sameIdentity(before)) throw new IdentityChanged();
            HostGroupLeaveFavoriteMedia.MediaData projection;
            String sql = "SELECT type," + boundedColumn("COALESCE(favProto,X'')", GroupLeaveFavoritesProtocol.MAX_FAVORITE_PROTO_BYTES, false)
                    + " FROM FavItemInfo WHERE localId=? AND itemStatus>0" + visible(before) + " LIMIT 1";
            try (Cursor row = access.query(before, sql, new String[] {id})) {
                if (row == null || !row.moveToNext() || row.getInt(0) != type) throw new IllegalStateException("Favorite media unavailable");
                if (row.isNull(1)) throw new HostGroupLeaveFavoriteMetadata.Capacity("收藏媒体数据超过单项 64 KiB 读取额度，已保留选择。");
                byte[] bytes = row.getBlob(1);
                if (bytes.length > GroupLeaveFavoritesProtocol.MAX_FAVORITE_PROTO_BYTES)
                    throw new HostGroupLeaveFavoriteMetadata.Capacity("收藏媒体数据超过单项 64 KiB 读取额度，已保留选择。");
                projection = HostGroupLeaveFavoriteMetadata.mediaData(bytes);
            }
            if (!same(before, identity())) throw new IdentityChanged();
            if (media == null) media = new HostGroupLeaveFavoriteMedia(application, loader);
            try (ParcelFileDescriptor descriptor = media.open(projection, type, () -> !closed.get())) {
                if (!same(before, identity())) throw new IdentityChanged();
                // Recheck selected row visibility after local/VFS I/O as well as the database generation.
                try (Cursor row = access.query(before, "SELECT type FROM FavItemInfo WHERE localId=? AND itemStatus>0"
                        + visible(before) + " LIMIT 1", new String[] {id})) {
                    if (row == null || !row.moveToNext() || row.getInt(0) != type) throw new IllegalStateException("Favorite media visibility changed");
                }
                if (descriptor == null) throw new IllegalStateException("Favorite media is not local");
                Bundle response = new Bundle();
                response.putInt("version", GroupLeaveFavoritesProtocol.VERSION); response.putString("account", before.account());
                response.putString("id", id); response.putInt("type", type); response.putParcelable("descriptor", descriptor);
                if (!closed.get()) reply.send(GroupLeaveFavoritesProtocol.OK, response);
            }
        }
    }

    private Identity identity() throws Exception {
        if (closed.get()) throw new RejectedExecutionException("Favorite picker closed");
        // Surround the account read with fresh root lookups to avoid combining two accounts.
        Object root = directory.databaseIdentity();
        String account = directory.account();
        if (!GroupLeaveFavoritesProtocol.validText(account, GroupLeaveFavoritesProtocol.MAX_ACCOUNT_CHARS)
                || account.isBlank() || root != directory.databaseIdentity()) throw new IdentityChanged();
        return access.identity(account, root);
    }

    private static QuerySession newSession(Identity identity, int type, String search) {
        return new QuerySession(UUID.randomUUID().toString(), identity.account(),
                new WeakReference<>(identity.contactDatabase()), new WeakReference<>(identity.storage()),
                new WeakReference<>(identity.database()), identity.core(), type, search, identity.visibility());
    }

    private static boolean same(Identity first, Identity next) {
        return first.account().equals(next.account()) && first.contactDatabase() == next.contactDatabase()
                && first.storage() == next.storage() && first.database() == next.database()
                && first.core() == next.core() && first.visibility().equals(next.visibility());
    }

    private record FavoriteRow(HostGroupLeaveFavoriteMetadata.Metadata fields, long totalSize) { }

    private FavoriteRow metadata(Identity identity, long id, int type, long time, String search) throws Exception {
        String[] sourceColumns = {"fromUser", "toUser", "realChatName", "sourceId", "ext", "sessionId", "transferCtx", "starBizKey"};
        ArrayList<String> sourceValues = new ArrayList<>(sourceColumns.length), sourceLengths = new ArrayList<>(sourceColumns.length);
        for (String column : sourceColumns) {
            String value = "COALESCE(" + column + ",'')";
            sourceValues.add(value);
            sourceLengths.add("length(CAST(" + value + " AS BLOB))");
        }
        // Check individual byte lengths before concatenating, so a rejected source cannot
        // require constructing its unbounded combined representation inside SQLite.
        String sources = "CASE WHEN " + String.join("+", sourceLengths) + "+" + (sourceColumns.length - 1)
                + "<=" + GroupLeaveFavoritesProtocol.MAX_SOURCE_BYTES + " THEN "
                + String.join("||char(10)||", sourceValues) + " ELSE NULL END";
        String sql = "SELECT type,updateTime,COALESCE(datatotalsize,0),"
                + boundedColumn("COALESCE(xml,'')", GroupLeaveFavoritesProtocol.MAX_XML_BYTES, true) + ","
                + boundedColumn("COALESCE(favProto,X'')", GroupLeaveFavoritesProtocol.MAX_FAVORITE_PROTO_BYTES, false) + ","
                + boundedColumn("COALESCE(tagProto,X'')", GroupLeaveFavoritesProtocol.MAX_TAG_PROTO_BYTES, false) + ","
                + sources + ","
                + boundedColumn("COALESCE(fromUser,'')", GroupLeaveFavoritesProtocol.MAX_SOURCE_BYTES, true)
                + " FROM FavItemInfo WHERE localId=? AND itemStatus>0" + visible(identity) + " LIMIT 1";
        try (Cursor row = access.query(identity, sql, new String[] {Long.toString(id)})) {
            if (row == null || !row.moveToNext() || row.getInt(0) != type || row.getLong(1) != time)
                throw new IllegalStateException("Favorite changed during page");
            // The CASE and value are one SQLite row expression: concurrent growth cannot bypass the bound.
            for (int column = 3; column <= 7; column++) if (row.isNull(column))
                throw new HostGroupLeaveFavoriteMetadata.Capacity(column == 5
                        ? "收藏标签数据超过单项 8 KiB 读取额度，已保留选择。"
                        : "收藏内容超过单项 64 KiB 读取额度，已保留选择。");
            String xml = row.getString(3), rawSources = row.getString(6), from = row.getString(7);
            byte[] favorite = row.getBlob(4), tags = row.getBlob(5);
            if (xml.length() > GroupLeaveFavoritesProtocol.MAX_XML_BYTES
                    || favorite.length > GroupLeaveFavoritesProtocol.MAX_FAVORITE_PROTO_BYTES
                    || tags.length > GroupLeaveFavoritesProtocol.MAX_TAG_PROTO_BYTES
                    || rawSources.length() > GroupLeaveFavoritesProtocol.MAX_SOURCE_BYTES
                    || from.length() > GroupLeaveFavoritesProtocol.MAX_SOURCE_BYTES)
                throw new HostGroupLeaveFavoriteMetadata.Capacity("收藏数据超过读取额度，已保留选择。");
            return new FavoriteRow(HostGroupLeaveFavoriteMetadata.read(type, xml, favorite, tags, from,
                    rawSources, directory, tagId -> access.tagName(identity, tagId), search), Math.max(0, row.getLong(2)));
        }
    }

    private static String visible(Identity identity) { return identity.visibility().isEmpty() ? "" : " AND (" + identity.visibility() + ")"; }
    private static String boundedColumn(String expression, int bytes, boolean text) {
        return "CASE WHEN length(" + (text ? "CAST((" + expression + ") AS BLOB)" : expression)
                + ")<=" + bytes + " THEN " + expression + " ELSE NULL END";
    }

    private static final class NativeAccess {
        final Class<?> serviceType, storageType, legacyType, coreType;
        final Method resolve, storage, legacyQuery, coreQuery, visibility, description;
        final Field legacyDatabase, coreDatabase;
        final Constructor<?> wrap;

        NativeAccess(ClassLoader loader) throws Exception {
            serviceType = Class.forName("tc2.h6", false, loader);
            storageType = Class.forName("tc2.h5", false, loader);
            resolve = HostReflection.findMethod(Class.forName("ph5.n0", false, loader), "c", Class.class);
            storage = HostReflection.findMethod(Class.forName("com.tencent.mm.plugin.fav.o", false, loader), "sj");
            legacyType = Class.forName("gd2.d", false, loader);
            coreType = Class.forName("ed2.f", false, loader);
            legacyDatabase = HostReflection.findField(legacyType, "d");
            coreDatabase = HostReflection.findField(coreType, "d");
            Class<?> legacy = Class.forName("qf5.k0", false, loader);
            Class<?> core = Class.forName("com.tencent.wcdb.core.Database", false, loader);
            Class<?> compat = Class.forName("com.tencent.wcdb.compat.SQLiteDatabase", false, loader);
            legacyQuery = legacy.getDeclaredMethod("B", String.class, String[].class);
            coreQuery = compat.getDeclaredMethod("rawQuery", String.class, Object[].class);
            wrap = compat.getConstructor(core);
            visibility = HostReflection.findMethod(coreType, "Z0", Class.forName("com.tencent.wcdb.winq.Expression", false, loader));
            description = HostReflection.findMethod(Class.forName("com.tencent.wcdb.winq.Expression", false, loader), "getDescription");
            if (!Modifier.isStatic(resolve.getModifiers()) || storage.getReturnType() != storageType
                    || legacyDatabase.getType() != legacy || coreDatabase.getType() != core
                    || legacyQuery.getReturnType() != Cursor.class || coreQuery.getReturnType() != Cursor.class
                    || description.getReturnType() != String.class)
                throw new NoSuchMethodException("3180 favorite page ABI");
        }

        Identity identity(String account, Object root) throws Exception {
            Object service = HostReflection.invoke(resolve, null, serviceType);
            if (!storage.getDeclaringClass().isInstance(service)) throw new IllegalStateException("Favorite service unavailable");
            Object current = HostReflection.invoke(storage, service);
            boolean core = coreType.isInstance(current);
            if (!core && !legacyType.isInstance(current)) throw new IllegalStateException("Favorite storage unavailable");
            Object database = (core ? coreDatabase : legacyDatabase).get(current);
            if (database == null) throw new IllegalStateException("Favorite database unavailable");
            String predicate = "";
            if (core) {
                Object expression = HostReflection.invoke(visibility, current, (Object) null);
                if (expression != null) {
                    predicate = (String) HostReflection.invoke(description, expression);
                    if (predicate == null || predicate.isBlank() || predicate.length() > 4096)
                        throw new IllegalStateException("Favorite visibility unavailable");
                }
            }
            return new Identity(account, root, current, database, core, predicate);
        }

        String tagName(Identity identity, int id) throws Exception {
            // 3180 hd2/f registers FavTagInfo beside FavItemInfo under the favorite DB provider
            // (hd2/c.b -> /enFavorite.db); the contact DB identity is not that storage owner.
            try (Cursor row = query(identity,
                    "SELECT " + boundedColumn("COALESCE(name,'')", GroupLeaveFavoritesProtocol.MAX_SOURCE_BYTES, true)
                            + " FROM FavTagInfo WHERE id=? LIMIT 1", new String[] {Integer.toString(id)})) {
                if (row == null || !row.moveToNext()) return "";
                if (row.isNull(0)) throw new HostGroupLeaveFavoriteMetadata.Capacity("收藏标签名称超过单项 64 KiB 读取额度，已保留选择。");
                return row.getString(0);
            }
        }

        Cursor query(Identity identity, String sql, String[] arguments) throws Exception {
            if (!identity.core()) return (Cursor) HostReflection.invoke(legacyQuery, identity.database(), sql, arguments);
            // The verified constructor only wraps the borrowed Database. Cursor.close releases its
            // query handle; closing this wrapper would instead close WeChat's shared Database.
            Object wrapper = wrap.newInstance(identity.database());
            return (Cursor) HostReflection.invoke(coreQuery, wrapper, sql, (Object[]) arguments);
        }
    }

    @Override public void close() {
        synchronized (this) {
            if (closed.compareAndSet(false, true)) {
                querySession = null;
                RETIRED.compareAndSet(null, this);
            }
        }
        owner.close();
        releaseRetained();
    }

    private synchronized void releaseRetained() {
        if (!closed.get() || owner.size() != 0 || retainedMetadata == null) return;
        HostGroupLeaveFavoriteMedia pending = media;
        if (pending != null) {
            try {
                pending.close();
                if (!pending.cleanupComplete()) throw new IllegalStateException("Favorite media cleanup is pending");
            } catch (Exception failure) { throw new IllegalStateException("Favorite media cleanup is pending", failure); }
        }
        HostDirectory current = directory;
        if (current != null) current.close();
        directory = null;
        access = null;
        media = null;
        querySession = null;
        try { retainedMetadata.close(); }
        catch (Exception failure) { throw new IllegalStateException("Favorite metadata release", failure); }
        retainedMetadata = null;
        RETIRED.compareAndSet(this, null);
    }
}
