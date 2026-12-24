package com.nice.mm.runtime.features.mention;

import android.database.Cursor;
import android.os.Looper;
import android.util.Pair;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.feature.MentionPolicy;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/** Exact per-build storage and application message descriptors. Database access is worker-only. */
final class WeChatMentionApi implements MentionNotices.Gateway {
    final boolean modern;
    private final HostReflection access;
    private final com.nice.mm.core.host.CapabilityLease<com.nice.mm.runtime.host.HostDirectory> directory;
    private final FeatureContext context;
    private final Method coreStorage;
    private final java.lang.reflect.Field database;
    private final Method query;
    private final com.nice.mm.runtime.platform.MessageStorage messages;
    private final Method insert;
    private final com.nice.mm.runtime.platform.LocalSystemMessages notices;
    private final Method tableName;
    private final Method parse;
    private final Method send;
    private final java.lang.reflect.Constructor<?> identity;
    private final Class<?> message;
    private record Room(List<String> members, long expires) { }
    private final com.nice.mm.core.lifecycle.BudgetCache<String, Room> rooms;
    private volatile String self = "";
    WeChatMentionApi(FeatureContext context, HostReflection access) throws Exception {
        this.context = context;
        modern = switch (context.hostProfile()) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("Unsupported mention profile");
        };
        directory = context.capability(com.nice.mm.runtime.host.HostDomains.DIRECTORY);
        rooms = context.cache();
        this.access = access;
        Class<?> kernel = access.type(modern ? "zp0.j1" : "gp0.j1");
        coreStorage = access.method(kernel, "x");
        database = access.field(coreStorage.getReturnType(), "f");
        query = access.method(database.getType(), "B", String.class, String[].class);
        if (query.getReturnType() != Cursor.class) throw new NoSuchMethodException("Query descriptor");
        messages = new com.nice.mm.runtime.platform.MessageStorage(kernel.getClassLoader(), context.hostProfile());
        message = access.type(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9");
        Class<?> store = access.type(modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9");
        insert = modern ? access.method(store, "a", message, boolean.class, boolean.class)
                : access.method(store, "Bb", message, boolean.class);
        tableName = access.method(store, modern ? "mb" : "Za", String.class);
        if (insert.getReturnType() != long.class || Modifier.isStatic(insert.getModifiers()) ||
                tableName.getReturnType() != String.class || Modifier.isStatic(tableName.getModifiers()))
            throw new NoSuchMethodException("Mention storage descriptor");
        com.nice.mm.runtime.platform.LocalSystemMessages prepared = null;
        if (context.setting(com.nice.mm.core.feature.MentionExtensionSettings.NOTICE)) {
            try { prepared = new com.nice.mm.runtime.platform.LocalSystemMessages(context, message.getClassLoader()); }
            catch (Exception failure) { context.report(failure); }
        }
        notices = prepared;
        Class<?> appMessage = access.type(modern ? "xx0.r" : "dx0.r");
        parse = access.method(appMessage, "v", String.class);
        Class<?> msgIdentity = access.type("com.tencent.mm.plugin.msg.MsgIdTalker");
        identity = msgIdentity.getConstructor(long.class, String.class);
        send = access.method(access.type("com.tencent.mm.pluginsdk.model.app.k0"), modern ? "O" : "M", appMessage,
                String.class, String.class, String.class, String.class, byte[].class,
                String.class, String.class, String.class, msgIdentity, boolean.class, String.class, String.class);
        if (parse.getReturnType() != appMessage || !Modifier.isStatic(parse.getModifiers()) || send.getReturnType() != Pair.class ||
                !Modifier.isStatic(send.getModifiers())) throw new NoSuchMethodException("Send descriptor");
    }
    Method insertion() { return insert; }
    Class<?> messageType() { return message; }
    public String self() { return self; }
    public void refreshAccount() throws Exception {
        String current = directory.get().account();
        synchronized (rooms) {
            if (!current.equals(self)) {
                // Initial resolution can race the first room worker. Only a change invalidates it.
                if (!self.isEmpty()) rooms.removeIf((key, value) -> true);
                self = current;
            }
        }
    }
    List<String> members(String talker) throws Exception {
        refreshAccount();
        return MentionPolicy.recipients(directory.get().members(talker), self);
    }
    record EmojiRecipients(String account, java.lang.ref.WeakReference<Object> database, List<String> members) { }
    record EmojiRoster(EmojiRecipients recipients, com.nice.mm.runtime.host.HostDirectory.EmojiNames names, String[] avatars) { }

    EmojiRoster emojiRoster(String talker) throws Exception {
        var host = directory.get();
        String account = host.account();
        Object db = host.databaseIdentity();
        var members = MentionPolicy.completeRecipients(host.members(talker), account);
        if (members.isEmpty()) throw new IllegalStateException("Empty emoji roster");
        var names = host.emojiMemberNames(db, talker, members, this::requireActive);
        var avatars = host.specifiedMemberAvatars(db, members, this::requireActive);
        checkEmojiIdentity(host, account, db);
        return new EmojiRoster(new EmojiRecipients(account, new java.lang.ref.WeakReference<>(db), members), names, avatars);
    }

    List<String> emojiRecipients(String talker, EmojiRecipients roster, int[] indexes) throws Exception {
        var host = directory.get();
        Object db = roster.database().get();
        checkEmojiIdentity(host, roster.account(), db);
        List<String> current = MentionPolicy.completeRecipients(host.members(talker), roster.account());
        checkEmojiIdentity(host, roster.account(), db);
        if (indexes == null) return current; // The explicit all action is independent of displayed search results.
        List<String> chosen = com.nice.mm.runtime.config.EmojiChoiceProtocol.selected(roster.members(), indexes);
        return java.util.Set.copyOf(current).containsAll(chosen) ? chosen : List.of();
    }

    private void checkEmojiIdentity(com.nice.mm.runtime.host.HostDirectory host, String account, Object db) throws Exception {
        requireActive();
        if (db == null || !account.equals(host.account()) || db != host.databaseIdentity())
            throw new IllegalStateException("Emoji roster identity changed");
    }

    private void requireActive() {
        if (!context.isActive()) throw new java.util.concurrent.RejectedExecutionException("Emoji generation closed");
    }

    List<String> readyMembers(String talker) {
        Room room = rooms.get(talker);
        return room != null && room.expires() > android.os.SystemClock.elapsedRealtime() ? room.members() : List.of();
    }
    void prepareRoom(String talker) {
        if (!context.isActive() || !talker.endsWith("@chatroom")) return;
        Room loading;
        synchronized (rooms) {
            long now = android.os.SystemClock.elapsedRealtime();
            Room room = rooms.get(talker);
            if (room != null && room.expires() > now) return;
            try {
                rooms.removeIf((key, value) -> value.expires() <= now);
                loading = new Room(List.of(), now + 30000);
                rooms.put(talker, loading, 128);
            } catch (Exception failure) { context.report(failure); return; }
        }
        try {
            context.submit(() -> {
                try {
                    List<String> users = members(talker);
                    long weight = 256L + users.stream().mapToLong(user -> 48L + user.length() * 2L).sum();
                    synchronized (rooms) {
                        if (!context.isActive() || rooms.get(talker) != loading) return;
                        rooms.remove(talker);
                        rooms.put(talker, new Room(users, android.os.SystemClock.elapsedRealtime() + 30000), weight);
                    }
                } catch (Exception failure) { context.report(failure); }
                finally { releaseLoading(talker, loading); }
            });
        } catch (java.util.concurrent.RejectedExecutionException full) {
            releaseLoading(talker, loading);
            context.report(full);
        }
    }
    private void releaseLoading(String talker, Room loading) {
        synchronized (rooms) {
            try { if (rooms.get(talker) == loading) rooms.remove(talker); }
            catch (Exception failure) { context.report(failure); }
        }
    }
    public String displayName(String id) throws Exception { return directory.get().displayName(id); }
    com.nice.mm.runtime.host.HostDirectory directory() throws Exception { return directory.get(); }
    /** Identity check only; do not query an account or group from a main-thread callback. */
    Object storageIdentity() throws Exception {
        Object storage = HostReflection.invoke(coreStorage, null);
        return storage == null ? null : database.get(storage);
    }
    /** Only the host's manual recipients have corresponding tokens in the body. */
    String hiddenBody(String content, Collection<String> manual) {
        if (manual.isEmpty() || content.indexOf('@') < 0) return null;
        List<String> names = new ArrayList<>();
        if (Looper.myLooper() != Looper.getMainLooper() && manual.size() <= 16) {
            for (String id : manual) {
                if (id.equals("notify@all")) continue;
                try { names.add(displayName(id)); }
                catch (Exception failure) { context.report(failure); }
            }
        }
        return MentionPolicy.hidden(content, manual.size(), names);
    }
    long sendHidden(String talker, String body, String source) throws Exception {
        if (!context.isActive()) return -1;
        return sendXmlAppMsg(talker, parseXmlAppMsg(MentionPolicy.xml(body, source)), source);
    }
    Object parseXmlAppMsg(String xml) throws Exception { return HostReflection.invoke(parse, null, xml); }
    long sendXmlAppMsg(String talker, Object appMessage, String source) throws Exception {
        if (!context.isActive() || appMessage == null) return -1;
        Object result = HostReflection.invoke(send, null, appMessage, "", "", talker, "", null,
                "Nice_mention_" + System.nanoTime(), "", "", identity.newInstance(0L, talker), false, "", source);
        if (!(result instanceof Pair<?, ?> pair) || !(pair.first instanceof Number code) || code.intValue() != 0 ||
                !(pair.second instanceof Number id)) return -1;
        return id.longValue();
    }
    public long insertNotice(String talker, String content, long time, String identity) throws Exception {
        return notices == null ? -1 : notices.insert(talker, content, time, identity);
    }
    private Object storage() throws Exception {
        return messages.get();
    }
    private String table(String talker) throws Exception {
        Object name = HostReflection.invoke(tableName, storage(), talker);
        if (!(name instanceof String value) || !value.matches("[A-Za-z0-9_]+"))
            throw new IllegalStateException("Message table descriptor");
        return "\"" + value + "\"";
    }
    public boolean hasNotice(String talker, String identity) throws Exception {
        return noticeExists(talker, identity, 0);
    }
    public boolean noticeExists(String talker, String identity, long id) throws Exception {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new IllegalStateException("Main-thread database access");
        if (!context.isActive()) return true;
        Object db = database.get(HostReflection.invoke(coreStorage, null));
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db,
                "SELECT 1 FROM " + table(talker) + " WHERE talker=? AND type=10000 AND reserved=?" +
                        (id > 0 ? " AND msgId=?" : "") + " LIMIT 1",
                id > 0 ? new String[]{talker, identity, Long.toString(id)} : new String[]{talker, identity})) {
            return cursor != null && cursor.moveToFirst();
        }
    }
}
