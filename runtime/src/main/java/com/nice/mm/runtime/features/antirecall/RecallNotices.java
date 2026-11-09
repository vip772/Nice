package com.nice.mm.runtime.features.antirecall;

import android.database.Cursor;
import android.os.Looper;
import com.nice.mm.core.feature.AntiRecallPolicy;
import com.nice.mm.core.feature.AntiRecallSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.BudgetCache;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.RejectedExecutionException;

/** Worker-only local notices. Retains neither host receivers nor message contents. */
final class RecallNotices {
    private final FeatureContext context;
    private final BudgetCache<String, Boolean> pending;
    private final Method coreStorage, services, storageMethod, tableName, query, insert;
    private final Method direction, talkerSetter, status, content, time, type, flags, flagsSetter, reserved;
    private final Field database, serverIdField;
    private final Class<?> foundation;
    private final Constructor<?> message;
    private final String text;

    RecallNotices(FeatureContext context, ClassLoader loader) throws Exception {
        this.context = context;
        text = context.setting(AntiRecallSettings.NOTICE_TEXT);
        pending = context.cache();
        Class<?> kernel = Class.forName("gp0.j1", false, loader);
        coreStorage = method(kernel, "x");
        database = field(coreStorage.getReturnType(), "f");
        query = method(database.getType(), "B", String.class, String[].class);
        services = method(kernel, "v", Class.class);
        foundation = Class.forName("com.tencent.mm.plugin.messenger.foundation.h2", false, loader);
        storageMethod = method(foundation, "lj");
        Class<?> storage = Class.forName("com.tencent.mm.storage.f9", false, loader);
        Class<?> nativeMessage = Class.forName("com.tencent.mm.storage.e9", false, loader);
        tableName = method(storage, "Za", String.class);
        insert = method(storage, "yb", nativeMessage);
        if (query.getReturnType() != Cursor.class || insert.getReturnType() != long.class)
            throw new NoSuchMethodException("Recall notice descriptor");
        message = nativeMessage.getConstructor();
        direction = method(nativeMessage, "k1", int.class);
        talkerSetter = method(nativeMessage, "u1", String.class);
        status = method(nativeMessage, "t1", int.class);
        content = method(nativeMessage, "b1", String.class);
        time = method(nativeMessage, "e1", long.class);
        type = method(nativeMessage, "setType", int.class);
        flags = method(nativeMessage, "r0");
        flagsSetter = method(nativeMessage, "f1", int.class);
        reserved = method(nativeMessage, "r1", String.class);
        serverIdField = field(nativeMessage, "field_msgSvrId");
    }

    void enqueue(String talker, long serverId) throws Exception {
        if (!context.isActive()) return;
        String identity = AntiRecallPolicy.noticeIdentity(serverId);
        String key = talker + ":" + identity;
        synchronized (pending) {
            if (pending.get(key) != null) return;
            if (pending.size() >= 4) throw new RejectedExecutionException("Recall notice capacity");
            pending.put(key, Boolean.TRUE, 128L + key.length() * 2L);
        }
        try {
            context.submit(() -> {
                try { insert(talker, serverId, identity); }
                catch (Exception failure) { context.report(failure); }
                finally {
                    try { pending.remove(key); }
                    catch (Exception failure) { context.report(failure); }
                }
            });
        } catch (Exception failure) {
            pending.remove(key);
            throw failure;
        }
    }

    private void insert(String talker, long serverId, String identity) throws Exception {
        if (!context.isActive()) return;
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Main-thread database access");
        Object storage = invoke(storageMethod, invoke(services, null, foundation));
        Object table = invoke(tableName, storage, talker);
        if (!(table instanceof String name) || !name.matches("[A-Za-z0-9_]{1,128}"))
            throw new IllegalStateException("Message table descriptor");
        Object db = database.get(invoke(coreStorage, null));
        String quoted = "\"" + name + "\"";
        // Persisted identity also deduplicates after configuration reload or process restart.
        try (Cursor cursor = (Cursor) invoke(query, db,
                "SELECT 1 FROM " + quoted + " WHERE talker=? AND type=10000 AND reserved=? LIMIT 1",
                new String[]{talker, identity})) {
            if (cursor != null && cursor.moveToFirst()) return;
        }
        long created = 0;
        int outgoing = 0;
        try (Cursor cursor = (Cursor) invoke(query, db,
                "SELECT createTime,isSend FROM " + quoted + " WHERE talker=? AND msgSvrId=? LIMIT 1",
                new String[]{talker, Long.toString(serverId)})) {
            if (cursor != null && cursor.moveToFirst()) {
                created = cursor.getLong(0);
                outgoing = cursor.getInt(1);
            }
        }
        if (created <= 0 || created == Long.MAX_VALUE || outgoing == 1 || !context.isActive()) return;
        Object notice = message.newInstance();
        invoke(direction, notice, 0);
        invoke(talkerSetter, notice, talker);
        invoke(status, notice, 6);
        invoke(content, notice, text);
        invoke(time, notice, created + 1);
        invoke(type, notice, 10000);
        invoke(flagsSetter, notice, ((Number) invoke(flags, notice)).intValue() | 8);
        invoke(reserved, notice, identity);
        serverIdField.setLong(notice, 0L);
        if (context.isActive() && ((Number) invoke(insert, storage, notice)).longValue() <= 0)
            throw new IllegalStateException("Recall notice insertion rejected");
    }

    private static Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Method found = current.getDeclaredMethod(name, parameters);
                found.setAccessible(true);
                return found;
            } catch (NoSuchMethodException ignored) { /* Resolve only at installation. */ }
        }
        throw new NoSuchMethodException(name);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Field found = current.getDeclaredField(name);
                found.setAccessible(true);
                return found;
            } catch (NoSuchFieldException ignored) { /* Resolve only at installation. */ }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception exception) throw exception;
            if (cause instanceof Error error) throw error;
            throw failure;
        }
    }
}
