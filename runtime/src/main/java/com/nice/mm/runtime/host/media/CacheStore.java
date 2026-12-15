package com.nice.mm.runtime.host.media;

import android.database.Cursor;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;

/** Worker-only account boundary. Resolve the native conversation partition before local-ID lookup. */
final class CacheStore {
    private final FeatureContext context;
    private final HostDirectory directory;
    private final WeakReference<Object> identity;
    private final String account;
    private final Class<?> serviceKey;
    private final Method service, storage, message, table, query;
    private final Class<?> resultType;
    private final Field storedResult;
    private final Field localId, serverId, talker, type, isSend, content, imagePath;

    CacheStore(FeatureContext context, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        this.context = context;
        directory = context.capability(HostDomains.DIRECTORY).get();
        account = directory.account();
        if (account.isBlank()) throw new IllegalStateException("Cache account unavailable");
        Object database = directory.databaseIdentity();
        identity = new WeakReference<>(database);
        query = exact(database.getClass(), "B", Cursor.class, false, String.class, String[].class);
        boolean modern = switch (context.hostProfile()) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Cache profile unsupported");
        };
        serviceKey = Class.forName(modern ? "gp3.c4" : "tn3.c4", false, loader);
        Class<?> provider = Class.forName("com.tencent.mm.plugin.messenger.foundation.h2", false, loader);
        Class<?> store = Class.forName(modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9", false, loader);
        Class<?> stored = Class.forName(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader);
        service = exact(Class.forName(modern ? "zp0.j1" : "gp0.j1", false, loader), "v", Class.forName(modern ? "eq0.a" : "lp0.a", false, loader), true, Class.class);
        storage = exact(provider, modern ? "Oj" : "lj", store, false);
        // 3220 O3 looks up msgSeq; U3 is the exact msgSvrId lookup.
        message = exact(store, modern ? "U3" : "O3", stored, false, String.class, long.class);
        table = exact(store, modern ? "mb" : "Za", String.class, false, String.class);
        resultType = Class.forName("com.tencent.mm.modelbase.q0", false, loader);
        storedResult = field(resultType, "a", stored);
        localId = field(stored, "field_msgId", long.class);
        serverId = field(stored, "field_msgSvrId", long.class);
        talker = field(stored, "field_talker", String.class);
        type = field(stored, "field_type", int.class);
        isSend = field(stored, "field_isSend", int.class);
        content = field(stored, "field_content", String.class);
        imagePath = field(stored, "field_imgPath", String.class);
    }
    static Method exact(Class<?> owner, String name, Class<?> result, boolean isStatic, Class<?>... args) throws Exception {
        Method method = HostReflection.findMethod(owner, name, args);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic || Modifier.isAbstract(method.getModifiers()))
            throw new NoSuchMethodException("Cache method signature");
        return method;
    }
    static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field result = HostReflection.findField(owner, name);
        if (result.getType() != type || Modifier.isStatic(result.getModifiers())) throw new NoSuchFieldException("Cache field signature");
        return result;
    }
    String account() { return account; }
    void verify() throws Exception {
        HostEnvironment.requireWorker();
        if (!context.isActive()) throw new java.util.concurrent.RejectedExecutionException("Cache generation closed");
        try {
            Object current = directory.databaseIdentity();
            if (current != null && identity.get() == current && account.equals(directory.account())) return;
        } catch (Exception failure) {
            context.requestReinstallation();
            throw new IllegalStateException("Cache account unavailable", failure);
        }
        context.requestReinstallation();
        throw new IllegalStateException("Cache account replaced");
    }
    record MessageIdentity(String talker, long localId, int isSend) { }
    /** Only validated scalar metadata from the synchronously returned stored row may escape AddMsg. */
    MessageIdentity identity(Object result, long server) throws Exception {
        if (!resultType.isInstance(result)) return null;
        Object value = storedResult.get(result);
        if (value == null || server > 0 && serverId.getLong(value) != server) return null;
        String chat = (String) talker.get(value);
        long local = localId.getLong(value);
        if (chat == null || chat.isBlank() || chat.length() > 512 || local < 0) return null;
        return new MessageIdentity(chat, local, isSend.getInt(value));
    }
    long localId(Object result, String chat, long server) throws Exception {
        MessageIdentity identity = identity(result, server);
        return identity != null && identity.talker().equals(chat) ? identity.localId() : 0;
    }
    CacheMessage read(String chat, long local, long server) throws Exception {
        verify();
        Object provider = HostReflection.invoke(service, null, serviceKey);
        if (provider == null) return null;
        Object store = HostReflection.invoke(storage, provider);
        if (store == null) return null;
        if (local > 0) {
            String partition = (String) HostReflection.invoke(table, store, chat);
            if (partition == null || !partition.matches("[A-Za-z0-9_]{1,128}"))
                throw new IllegalStateException("Cache partition signature");
            Object database = identity.get();
            if (database == null) return null;
            try (Cursor row = (Cursor) HostReflection.invoke(query, database,
                    "SELECT msgId,msgSvrId,talker,type,isSend,content,imgPath FROM \"" + partition
                            + "\" WHERE msgId=? AND talker=? LIMIT 1", new String[]{Long.toString(local), chat})) {
                if (row != null && row.moveToFirst() && row.getLong(0) == local && chat.equals(row.getString(2))
                        && (server <= 0 || row.getLong(1) == server)) {
                    verify();
                    return checked(local, row.getLong(1), chat, row.getInt(3), row.getInt(4), row.getString(5), row.getString(6));
                }
            }
        }
        if (server <= 0) return null;
        Object value = HostReflection.invoke(message, store, chat, server);
        if (value == null || localId.getLong(value) <= 0 || serverId.getLong(value) != server || !chat.equals(talker.get(value))) return null;
        verify();
        return checked(localId.getLong(value), server, chat, type.getInt(value), isSend.getInt(value),
                (String) content.get(value), (String) imagePath.get(value));
    }
    private static CacheMessage checked(long local, long server, String chat, int kind, int sent, String xml, String path) {
        if (xml != null && xml.length() > 1024 * 1024 || path != null && path.length() > 4096)
            throw new IllegalStateException("Cache message payload capacity");
        return new CacheMessage(local, server, chat, kind, sent, xml == null ? "" : xml, path == null ? "" : path);
    }
    long[] image(long id, boolean parent) throws Exception {
        verify();
        Object database = identity.get();
        if (database == null) return null;
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, database,
                "SELECT id,reserved1,offset,totalLen FROM ImgInfo2 WHERE " + (parent ? "id" : "msgSvrId") + "=? LIMIT 1", new String[]{Long.toString(id)})) {
            if (cursor == null || !cursor.moveToFirst()) return null;
            return new long[]{cursor.getLong(0), cursor.getLong(1), cursor.getLong(2), cursor.getLong(3)};
        }
    }
}
