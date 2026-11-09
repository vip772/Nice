package com.nice.mm.runtime.features.mention;

import android.database.Cursor;
import android.os.Looper;
import android.util.Pair;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.MentionPolicy;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.Arrays;
import java.util.List;

/** Only the verified 8.0.78 descriptors are accepted. Database access is worker-only. */
final class WeChatMentionApi {
    private final HostAccess access;
    private final FeatureContext context;
    private final Method coreStorage;
    private final java.lang.reflect.Field database;
    private final Method query;
    private final Method services;
    private final Class<?> foundation;
    private final Method messageStorage;
    private final Method insert;
    private final Method insertSystem;
    private final Method tableName;
    private final Method parse;
    private final Method send;
    private final java.lang.reflect.Constructor<?> identity;
    private final Class<?> message;
    private record Room(List<String> members, long expires) { }
    private final com.nice.mm.core.lifecycle.BudgetCache<String, Room> rooms;
    private volatile String self = "";
    WeChatMentionApi(FeatureContext context, HostAccess access) throws Exception {
        this.context = context;
        rooms = context.cache();
        this.access = access;
        Class<?> kernel = access.type("gp0.j1");
        coreStorage = access.method(kernel, "x");
        database = access.field(coreStorage.getReturnType(), "f");
        query = access.method(database.getType(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class) throw new NoSuchMethodException("Query descriptor");
        services = access.method(kernel, "v", Class.class);
        foundation = access.type("com.tencent.mm.plugin.messenger.foundation.h2");
        messageStorage = access.method(foundation, "lj");
        message = access.type("com.tencent.mm.storage.e9");
        insert = access.method(access.type("com.tencent.mm.storage.f9"), "Bb", message, boolean.class);
        tableName = access.method(access.type("com.tencent.mm.storage.f9"), "Za", String.class);
        insertSystem = access.method(access.type("com.tencent.mm.storage.f9"), "yb", message);
        if (insertSystem.getReturnType() != long.class) throw new NoSuchMethodException("System insert descriptor");
        Class<?> appMessage = access.type("dx0.r");
        parse = access.method(appMessage, "v", String.class);
        Class<?> msgIdentity = access.type("com.tencent.mm.plugin.msg.MsgIdTalker");
        identity = msgIdentity.getConstructor(long.class, String.class);
        send = access.method(access.type("com.tencent.mm.pluginsdk.model.app.k0"), "M", appMessage,
                String.class, String.class, String.class, String.class, byte[].class,
                String.class, String.class, String.class, msgIdentity, boolean.class, String.class, String.class);
        if (insert.getReturnType() != long.class || send.getReturnType() != Pair.class ||
                !Modifier.isStatic(send.getModifiers())) throw new NoSuchMethodException("Send descriptor");
    }
    Method insertion() { return insert; }
    Class<?> messageType() { return message; }
    String self() { return self; }
    void refreshAccount() throws Exception { self = scalar("SELECT value FROM userinfo WHERE id=?", "2"); }
    private String scalar(String sql, String argument) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Main-thread database access");
        if (!context.isActive()) return "";
        Object core = HostAccess.invoke(coreStorage, null);
        Object db = database.get(core);
        if (db == null) throw new IllegalStateException("Host database unavailable");
        try (Cursor cursor = (Cursor) HostAccess.invoke(query, db, sql, new String[]{argument})) {
            return cursor != null && cursor.moveToFirst() ? (cursor.isNull(0) ? "" : cursor.getString(0)) : "";
        }
    }
    List<String> members(String talker) throws Exception {
        refreshAccount();
        String members = scalar("SELECT memberlist FROM chatroom WHERE chatroomname=?", talker);
        return MentionPolicy.recipients(Arrays.asList(members.split(";", 1001)), self);
    }
    List<String> readyMembers(String talker) {
        Room room = rooms.get(talker);
        return room != null && room.expires() > android.os.SystemClock.elapsedRealtime() ? room.members() : List.of();
    }
    void prepareRoom(String talker) {
        if (!context.isActive() || !talker.endsWith("@chatroom")) return;
        synchronized (rooms) {
            Room room = rooms.get(talker);
            if (room != null && room.expires() > android.os.SystemClock.elapsedRealtime()) return;
            try {
                rooms.removeIf((key, value) -> value.expires() <= android.os.SystemClock.elapsedRealtime());
                rooms.put(talker, new Room(List.of(), android.os.SystemClock.elapsedRealtime() + 30000), 128);
            } catch (Exception failure) { context.report(failure); return; }
        }
        try { context.submit(() -> {
            try {
                List<String> users = members(talker);
                if (!context.isActive()) return;
                synchronized (rooms) {
                    rooms.remove(talker);
                    rooms.put(talker, new Room(users, android.os.SystemClock.elapsedRealtime() + 30000),
                            256L + users.stream().mapToLong(user -> 48L + user.length() * 2L).sum());
                }
            } catch (Exception failure) { context.report(failure); }
        }); } catch (java.util.concurrent.RejectedExecutionException full) { context.report(full); }
    }
    String displayName(String id) throws Exception {
        String name = scalar("SELECT CASE WHEN conRemark<>'' THEN conRemark ELSE nickname END FROM rcontact WHERE username=? LIMIT 1", id);
        return name.isBlank() || name.equals("null") ? id : name;
    }
    long sendHidden(String talker, String body, String source) throws Exception {
        if (!context.isActive()) return -1;
        Object appMessage = HostAccess.invoke(parse, null, MentionPolicy.xml(body, source));
        Object result = HostAccess.invoke(send, null, appMessage, "", "", talker, "", null,
                "Nice_mention_" + System.nanoTime(), "", "", identity.newInstance(0L, talker), false, "", source);
        if (!(result instanceof Pair<?, ?> pair) || !(pair.first instanceof Number code) || code.intValue() != 0 ||
                !(pair.second instanceof Number id)) return -1;
        return id.longValue();
    }
    long insertNotice(String talker, String content, long time, String identity) throws Exception {
        if (!context.isActive()) return -1;
        Object nativeMessage = message.getConstructor().newInstance();
        access.call(nativeMessage, "k1", int.class, 0);
        access.call(nativeMessage, "u1", String.class, talker);
        access.call(nativeMessage, "t1", int.class, 6);
        access.call(nativeMessage, "b1", String.class, content);
        access.call(nativeMessage, "e1", long.class, time);
        access.call(nativeMessage, "setType", int.class, 10000);
        // Match xw3.l.a / pl anti-recall local-system insertion: mark the
        // native message flags and use yb, which performs the host insert policy.
        int flags = ((Number) access.call(nativeMessage, "r0")).intValue();
        access.call(nativeMessage, "f1", int.class, flags | 8);
        access.call(nativeMessage, "r1", String.class, identity);
        access.field(message, "field_msgSvrId").setLong(nativeMessage, 0L);
        Object service = HostAccess.invoke(services, null, foundation);
        Object storage = HostAccess.invoke(messageStorage, service);
        if (!context.isActive()) return -1;
        return ((Number) HostAccess.invoke(insertSystem, storage, nativeMessage)).longValue();
    }
    private Object storage() throws Exception {
        return HostAccess.invoke(messageStorage, HostAccess.invoke(services, null, foundation));
    }
    private String table(String talker) throws Exception {
        Object name = HostAccess.invoke(tableName, storage(), talker);
        if (!(name instanceof String value) || !value.matches("[A-Za-z0-9_]+"))
            throw new IllegalStateException("Message table descriptor");
        return "\"" + value + "\"";
    }
    boolean hasNotice(String talker, String identity) throws Exception {
        return noticeExists(talker, identity, 0);
    }
    boolean noticeExists(String talker, String identity, long id) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Main-thread database access");
        if (!context.isActive()) return true;
        Object db = database.get(HostAccess.invoke(coreStorage, null));
        try (Cursor cursor = (Cursor) HostAccess.invoke(query, db,
                "SELECT 1 FROM " + table(talker) + " WHERE talker=? AND type=10000 AND reserved=?" +
                        (id > 0 ? " AND msgId=?" : "") + " LIMIT 1",
                id > 0 ? new String[]{talker, identity, Long.toString(id)} : new String[]{talker, identity})) {
            return cursor != null && cursor.moveToFirst();
        }
    }
}
