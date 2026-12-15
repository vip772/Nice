package com.nice.mm.runtime.plugin;

import android.database.Cursor;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.platform.MessageStorage;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicLong;

/** Successful message insertion observation. Never takes ownership of a native DB or message. */
final class PlStoredMessageTap {
    private static final int ID_CHARS = 512, BODY_CHARS = 32768;
    private final Method insert, partition, query;
    private final Field wrapper, id, talker, time, type;
    private final MessageStorage currentStorage;
    private final AtomicLong nextDrop = new AtomicLong(), nextReadError = new AtomicLong();

    void reportDrop(FeatureContext feature) {
        report(feature, nextDrop, "PL stored message queue capacity");
    }
    void reportReadFailure(FeatureContext feature) {
        report(feature, nextReadError, "PL stored message unavailable");
    }
    private static void report(FeatureContext feature, AtomicLong next, String message) {
        long now = android.os.SystemClock.elapsedRealtime(), before = next.get();
        if (now >= before && next.compareAndSet(before, now + 10_000))
            feature.report(new IllegalStateException(message));
    }

    PlStoredMessageTap(ClassLoader loader, HostProfile profile) throws Exception {
        boolean modern = profile == HostProfile.V8080_3220;
        currentStorage = new MessageStorage(loader, profile);
        Class<?> store = Class.forName(modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9", false, loader);
        Class<?> message = Class.forName(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader);
        Class<?> db = Class.forName(modern ? "gg5.k0" : "qf5.k0", false, loader);
        insert = modern ? exact(store, "a", long.class, message, boolean.class, boolean.class)
                : exact(store, "Bb", long.class, message, boolean.class);
        partition = exact(store, modern ? "jb" : "Ya", String.class, long.class, String.class);
        query = exact(db, "B", Cursor.class, String.class, String[].class);
        wrapper = field(store, "r", db);
        id = field(message, "field_msgId", long.class);
        talker = field(message, "field_talker", String.class);
        time = field(message, "field_createTime", long.class);
        // The existing row callback does not require this extra field; keep it available
        // even if the optional system-notice supplement is unsupported by the host ABI.
        Field systemType;
        try { systemType = field(message, "field_type", int.class); }
        catch (NoSuchFieldException unavailable) { systemType = null; }
        type = systemType;
    }

    Method target() { return insert; }
    boolean canSupplementRoomNames() { return type != null; }

    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = HostReflection.findField(owner, name);
        if (field.getType() != type || Modifier.isStatic(field.getModifiers())) throw new NoSuchFieldException(name);
        return field;
    }

    private static Method exact(Class<?> owner, String name, Class<?> result, Class<?>... args) throws Exception {
        Method method = owner.getDeclaredMethod(name, args);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers())) throw new NoSuchMethodException(name);
        method.setAccessible(true);
        return method;
    }

    record Stamp(WeakReference<Object> storage, WeakReference<Object> database, long id, String talker, long time, int type) {}

    Stamp capture(FeatureInvocation call) throws IllegalAccessException { return capture(call, false, false); }

    Stamp capture(FeatureInvocation call, boolean readType, boolean onlyGroupSystem) throws IllegalAccessException {
        if (!(call.result() instanceof Long row) || row <= 0 || call.argumentCount() != insert.getParameterCount()) return null;
        Object store = call.receiver(), message = call.argument(0);
        if (!insert.getDeclaringClass().isInstance(store) || !id.getDeclaringClass().isInstance(message)
                || id.getLong(message) != row) return null;
        String thread = (String) talker.get(message);
        int storedType = readType && type != null ? type.getInt(message) : 0;
        if (onlyGroupSystem && (!PlRoomJoinNames.systemType(storedType)
                || !com.nice.mm.runtime.host.HostDirectory.isScriptChatroom(thread))) return null;
        long written = time.getLong(message);
        Object database = wrapper.get(store);
        if (database == null || written <= 0 || thread == null || thread.isEmpty() || thread.length() > ID_CHARS) return null;
        return new Stamp(new WeakReference<>(store), new WeakReference<>(database), row, thread, written, storedType);
    }

    PlStoredMessageEvent read(Stamp stamp, Object db, String self) throws Exception {
        Object store = stamp.storage().get();
        if (store == null || db == null || db != stamp.database().get() || !isCurrent(store, db)
                || self == null || self.length() > ID_CHARS || PlScriptSettings.isBlank(self)) return null;
        String table = (String) HostReflection.invoke(partition, store, stamp.id(), stamp.talker());
        if (!messageTable(table)) return null;
        // The table name is provided by native storage and validated; both row keys are bound.
        String sql = "SELECT msgId,msgSvrId,type,isSend,createTime,substr(talker,1,513),"
                + "CASE WHEN length(CAST(content AS BLOB))>98304 THEN NULL ELSE coalesce(content,'') END FROM \""
                + table + "\" WHERE msgId=? AND talker=? LIMIT 1";
        PlStoredMessageEvent value;
        try (Cursor row = (Cursor) HostReflection.invoke(query, db, sql,
                new String[]{Long.toString(stamp.id()), stamp.talker()})) {
            if (row == null || !row.moveToFirst()) return null;
            long localId = row.getLong(0), creation = row.getLong(4);
            int type = row.getInt(2), sent = row.getInt(3);
            String thread = row.getString(5), content = row.getString(6);
            if (localId != stamp.id() || creation != stamp.time() || !stamp.talker().equals(thread)
                    || type <= 0 || (sent != 0 && sent != 1) || content == null || content.length() > BODY_CHARS) return null;
            value = PlStoredMessageEvent.fromRow(localId, row.getLong(1), thread, self, content, creation, type, sent == 1);
        }
        return isCurrent(store, db) ? value : null;
    }

    private boolean isCurrent(Object store, Object db) throws Exception {
        return currentStorage.get() == store && wrapper.get(store) == db;
    }

    private static boolean messageTable(String table) {
        if (table == null || table.isEmpty() || table.length() > 64) return false;
        for (int i = 0; i < table.length(); i++) {
            char c = table.charAt(i);
            if (!(c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_')) return false;
        }
        String lower = table.toLowerCase(Locale.ROOT);
        return lower.equals("message") || lower.startsWith("message_") || lower.endsWith("_message");
    }

    /** Source local-message key window, capped per worker generation. No body retention. */
    static final class Recent {
        static final int MAX_KEYS = 64;
        private int bytes = 512; // Map, buckets and boxed state outside element charges.
        private record Key(String talker, long id) {}
        private final LinkedHashMap<Key, Long> keys = new LinkedHashMap<>();
        boolean contains(Stamp candidate, long now) {
            Long previous = keys.get(new Key(candidate.talker(), candidate.id()));
            return previous != null && now - previous < 60_000;
        }
        void record(Stamp candidate, long now) {
            Key key = new Key(candidate.talker(), candidate.id());
            int weight = weight(key);
            if (keys.remove(key) != null) bytes -= weight;
            while (keys.size() >= MAX_KEYS || bytes + weight > ScriptPluginSettings.STORED_MESSAGE_RECENT_BYTES) {
                var oldest = keys.keySet().iterator();
                bytes -= weight(oldest.next());
                oldest.remove();
            }
            keys.put(key, now);
            bytes += weight;
        }
        private static int weight(Key key) {
            return 128 + 2 * key.talker().length();
        }
    }
}
