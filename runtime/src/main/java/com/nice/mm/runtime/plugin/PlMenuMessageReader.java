package com.nice.mm.runtime.plugin;

import android.database.Cursor;
import android.view.View;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.swipe.WeChatStoredMsgSource;
import com.nice.mm.runtime.platform.MessageStorage;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;
import t.mma.hooks.api.model.WeChatMessage;
import t.mma.hooks.api.model.WeChatMessageTypes;
import t.mma.hooks.api.model.WeChatQuoteMsg;
import t.mma.hooks.items.script.ScriptMessageBean;
import t.mma.hooks.items.script.ScriptQuoteMsgBean;

/** Exact row identity on menu creation, and a detached stored value read on the plugin worker. */
final class PlMenuMessageReader {
    static final int MAX_ROW_BYTES = 128 * 1024;
    private static final int MAX_BODY_BYTES = 96 * 1024, MAX_SOURCE_BYTES = 32 * 1024, MAX_ID = 512;
    private static final String CAP = bytes("content") + "<=" + MAX_BODY_BYTES
            + " AND " + bytes("lvbuffer") + "<=" + MAX_SOURCE_BYTES
            + " AND " + bytes("msgSource") + "<=" + MAX_SOURCE_BYTES
            + " AND " + String.join("+", bytes("content"), bytes("imgPath"), bytes("reserved"),
                    bytes("transContent"), bytes("msgSource"), bytes("lvbuffer")) + "<=" + MAX_ROW_BYTES;
    private static final int QUOTE_ROWS = 200, QUOTE_TABLES = 32;
    private static final long SECONDS_THRESHOLD = 100_000_000_000L;
    private static final int QUOTE_BATCH_BYTES = 512 * 1024;
    private static final String MESSAGE_FIELDS = "msgId,msgSvrId,type,isSend,createTime,talker";
    private static final String QUOTE_TABLE_SQL = "SELECT name FROM sqlite_master WHERE type='table'"
            + " AND length(name)<=64 AND (lower(name)='message' OR substr(lower(name),1,8)='message_'"
            + " OR substr(lower(name),-8)='_message') ORDER BY rowid LIMIT " + (QUOTE_TABLES + 1);
    private static final Pattern TABLE = Pattern.compile("[A-Za-z0-9_]{1,64}");
    private static final Set<String> REQUIRED = Set.of("msgid", "msgsvrid", "type", "issend", "createtime", "talker", "content");
    private final MessageStorage storage;
    private final Method rowMessage, partition, talkerPartition, query;
    private final Class<?> nativeMessage;
    private final Field localId, serverId, created, talker, database;
    private final Field kernelSingleton, accountState, accountDatabase;

    record Stamp(long id, long serverId, long created, String talker) { }
    record Epoch(WeakReference<Object> account, WeakReference<Object> db) { }
    /** Never escapes the host adapter; does not keep native store or database strongly reachable. */
    record Session(WeakReference<Object> store, WeakReference<Object> db, String account) { }

    PlMenuMessageReader(ClassLoader loader, com.nice.mm.core.host.HostProfile profile) throws Exception {
        storage = new MessageStorage(loader, profile);
        boolean modern = profile == com.nice.mm.core.host.HostProfile.V8080_3220;
        Class<?> holder = Class.forName(modern ? "com.tencent.mm.ui.chatting.viewitems.ws" : "com.tencent.mm.ui.chatting.viewitems.ps", false, loader);
        nativeMessage = Class.forName(modern ? "com.tencent.mm.storage.f9" : "com.tencent.mm.storage.e9", false, loader);
        Class<?> storeType = Class.forName(modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9", false, loader);
        Class<?> databaseType = Class.forName(modern ? "gg5.k0" : "qf5.k0", false, loader);
        rowMessage = method(holder, "c", nativeMessage);
        partition = method(storeType, modern ? "jb" : "Ya", String.class, long.class, String.class);
        talkerPartition = method(storeType, modern ? "mb" : "Za", String.class, String.class);
        query = method(databaseType, "B", Cursor.class, String.class, String[].class);
        localId = field(nativeMessage, "field_msgId", long.class);
        serverId = field(nativeMessage, "field_msgSvrId", long.class);
        created = field(nativeMessage, "field_createTime", long.class);
        talker = field(nativeMessage, "field_talker", String.class);
        database = field(storeType, "r", databaseType);
        Class<?> kernel = Class.forName(modern ? "zp0.j1" : "gp0.j1", false, loader);
        Class<?> account = Class.forName(modern ? "zp0.b0" : "gp0.b0", false, loader);
        kernelSingleton = HostReflection.findField(kernel, "m");
        if (!Modifier.isStatic(kernelSingleton.getModifiers()) || kernelSingleton.getType() != kernel)
            throw new NoSuchFieldException("Message menu kernel epoch");
        accountState = field(kernel, "d", account);
        accountDatabase = field(account, "f", databaseType);
    }

    Stamp capture(View row) throws Exception {
        // Follow the same row tag and c() as o0.a(...). No graph search or DB on main.
        Object tag = row.getTag();
        if (!rowMessage.getDeclaringClass().isInstance(tag)) return null;
        Object message = HostReflection.invoke(rowMessage, tag);
        if (!nativeMessage.isInstance(message)) return null;
        long id = localId.getLong(message), time = created.getLong(message);
        String thread = (String) talker.get(message);
        return id > 0 && time > 0 && validIdentity(thread)
                ? new Stamp(id, serverId.getLong(message), time, thread) : null;
    }

    // Field-only snapshot of j1.m.d.f. Never call account/DB initialization on UI.
    Epoch epoch() throws IllegalAccessException {
        Object account = currentAccountState();
        if (account == null) return null;
        Object db = accountDatabase.get(account);
        return db == null ? null : new Epoch(new WeakReference<>(account), new WeakReference<>(db));
    }

    boolean matches(Epoch epoch) throws IllegalAccessException {
        Object account = currentAccountState();
        Object db = epoch.db().get();
        return account != null && account == epoch.account().get() && db != null && accountDatabase.get(account) == db;
    }

    private Object currentAccountState() throws IllegalAccessException {
        Object kernel = kernelSingleton.get(null);
        return kernel == null ? null : accountState.get(kernel);
    }

    /** Call only from an authenticated worker with its already-bound account and DB. */
    Session open(Object db, String account) throws Exception {
        HostEnvironment.requireWorker();
        if (!validIdentity(account) || db == null) return null;
        Object store = storage.get();
        if (!partition.getDeclaringClass().isInstance(store) || database.get(store) != db) return null;
        return new Session(new WeakReference<>(store), new WeakReference<>(db), account);
    }

    WeChatMessage read(Session session, Stamp stamp, Runnable active) throws Exception {
        HostEnvironment.requireWorker();
        active.run();
        Object store = session.store().get(), db = session.db().get();
        if (!current(store, db)) return null;
        String table = (String) HostReflection.invoke(partition, store, stamp.id(), stamp.talker());
        if (!validTable(table)) return null;
        Set<String> fields = columns(db, table);
        if (fields == null || !fields.containsAll(REQUIRED)) return null;
        active.run();
        if (!current(store, db)) return null;
        WeChatMessage value;
        try (Cursor row = (Cursor) HostReflection.invoke(query, db, select(table, fields),
                new String[]{Long.toString(stamp.id()), stamp.talker()})) {
            if (row == null || !row.moveToFirst() || row.getInt(14) != 1) return null;
            long id = row.getLong(0), server = row.getLong(1), time = row.getLong(5);
            int sent = row.getInt(4);
            String thread = row.getString(6);
            if (id != stamp.id() || time != stamp.created() || !stamp.talker().equals(thread)
                    || (stamp.serverId() != 0 && server != stamp.serverId()) || (sent != 0 && sent != 1)) return null;
            Object buffer = switch (row.getType(13)) {
                case Cursor.FIELD_TYPE_BLOB -> row.getBlob(13);
                case Cursor.FIELD_TYPE_STRING -> row.getString(13);
                default -> null;
            };
            value = new WeChatMessage(id, server, row.getInt(2), row.getInt(3), sent, time, thread,
                    row.getString(7), row.getString(8), row.getString(9), row.getString(10), row.getInt(11),
                    WeChatStoredMsgSource.resolve(row.getString(12), buffer), session.account());
        }
        active.run();
        return current(store, db) ? value : null;
    }

    ScriptMessageBean readMenu(Session session, Stamp stamp, Runnable active) throws Exception {
        WeChatMessage row = read(session, stamp, active);
        if (row == null) return null;
        WeChatQuoteMsg quoted = row.getQuoteMsg();
        ScriptQuoteMsgBean quote = null;
        if (quoted != null) {
            String sender = realSender(quoted.sendTalker) ? quoted.sendTalker : "";
            try {
                String resolved = resolveQuote(session, row.talker, quoted, active);
                if (resolved != null) sender = resolved;
            } catch (Exception unavailable) {
                // Optional quote lookup must not hide the selected row. Never report SQL or body text.
                active.run();
            }
            quote = ScriptQuoteMsgBean.Companion.from(quoted, sender);
        }
        active.run();
        return current(session) ? new ScriptMessageBean(row, quote) : null;
    }

    boolean current(Session session) throws Exception { return current(session.store().get(), session.db().get()); }

    private String resolveQuote(Session session, String rowTalker, WeChatQuoteMsg value, Runnable active) throws Exception {
        Object store = session.store().get(), db = session.db().get();
        active.run();
        if (!current(store, db)) return null;
        boolean hasTalker = validIdentity(value.talker);
        String thread = hasTalker ? value.talker : rowTalker;
        String table = (String) HostReflection.invoke(talkerPartition, store, thread);
        if (!validTable(table)) table = "message";
        if (value.svrId > 0L) {
            WeChatMessage candidate = hasTalker ? byServer(db, table, value.svrId, thread, session.account(), active) : null;
            if (candidate == null) {
                // Same-conversation route first, then authoritative server ID across bounded native partitions.
                for (String candidateTable : tables(db)) {
                    candidate = byServer(db, candidateTable, value.svrId, null, session.account(), active);
                    if (candidate != null) break;
                }
            }
            if (candidate != null) {
                String sender = storedSender(candidate);
                if (realSender(sender)) return sender;
            }
        }
        String body = PlScriptCompatibility.trimSpaces(value.content);
        if (value.createTime <= 0L && body.isEmpty()) return null;
        if (body.length() > MAX_BODY_BYTES || !current(store, db)) return null;
        var rank = new QuoteRank(value.type, body, millis(value.createTime));
        long time = value.createTime;
        if (time > 0L) {
            scanWindow(db, table, thread, session.account(), rank, millis(time), 120_000, active);
            long seconds = time < SECONDS_THRESHOLD ? time : time / 1000L;
            if (seconds != millis(time)) scanWindow(db, table, thread, session.account(), rank, seconds, 120, active);
        } else {
            scanWindow(db, table, thread, session.account(), rank, 0, 0, active);
        }
        return rank.sender();
    }

    private java.util.List<String> tables(Object db) throws Exception {
        var names = new java.util.ArrayList<String>();
        try (Cursor rows = query(db, QUOTE_TABLE_SQL)) {
            if (rows == null) return java.util.List.of();
            int count = 0;
            while (rows.moveToNext()) {
                if (++count > QUOTE_TABLES) return java.util.List.of();
                String table = rows.getString(0);
                if (validTable(table)) names.add(table);
            }
        }
        return names;
    }

    private WeChatMessage byServer(Object db, String table, long server, String thread,
            String account, Runnable active) throws Exception {
        active.run();
        Set<String> fields = columns(db, table);
        if (fields == null || !fields.containsAll(REQUIRED)) return null;
        String cap = quoteRowCap("content", "talker");
        var args = thread == null ? new String[]{Long.toString(server)} : new String[]{Long.toString(server), thread};
        try (Cursor row = query(db, "SELECT " + MESSAGE_FIELDS + ",CASE WHEN " + cap + " THEN content END," + cap
                + " FROM " + quotedTable(table) + " WHERE msgSvrId=?" + (thread == null ? "" : " AND talker=?")
                + " ORDER BY createTime DESC,msgId DESC LIMIT 1", args)) {
            if (row == null || !row.moveToFirst() || row.getLong(1) != server || row.getInt(7) != 1) return null;
            return candidate(row, account);
        }
    }

    private void scanWindow(Object db, String table, String thread, String account, QuoteRank rank,
            long time, long window, Runnable active) throws Exception {
        String[] args = time > 0 ? new String[]{thread, Long.toString(time - window),
                Long.toString(time > Long.MAX_VALUE - window ? Long.MAX_VALUE : time + window), thread}
                : new String[]{thread, thread};
        if (!scan(db, table, account, rank, time > 0, active, args) && !table.equalsIgnoreCase("message"))
            scan(db, "message", account, rank, time > 0, active, args);
    }

    private boolean scan(Object db, String table, String account, QuoteRank rank, boolean timed,
            Runnable active, String[] args) throws Exception {
        active.run();
        Set<String> fields = columns(db, table);
        if (fields == null || !fields.containsAll(REQUIRED)) return false;
        // Only IDs and encoded lengths enter the sorted CTE. If any payload or aggregate is too large,
        // refuse the whole ranking, rather than accidentally choosing a sender from a partial candidate set.
        String direction = timed ? " ASC" : " DESC";
        String source = quotedTable(table);
        String sql = "WITH selected AS (SELECT msgId,createTime," + bytes("content") + " AS n, ("
                + quoteRowCap("content", "talker") + ") AS usable FROM " + source + " WHERE talker=?"
                + (timed ? " AND createTime>=? AND createTime<=?" : "")
                + " ORDER BY createTime" + direction + ",msgId" + direction + " LIMIT " + QUOTE_ROWS + "),"
                + " caps AS (SELECT SUM(n)<=" + QUOTE_BATCH_BYTES + " AND MIN(usable)=1 AS ok FROM selected)"
                + " SELECT m.msgId,m.msgSvrId,m.type,m.isSend,m.createTime,m.talker,CASE WHEN caps.ok THEN m.content END,caps.ok"
                + " FROM selected s CROSS JOIN caps JOIN " + source + " m ON m.msgId=s.msgId AND m.createTime=s.createTime"
                + " AND m.talker=? ORDER BY s.createTime" + direction + ",s.msgId" + direction + " LIMIT " + QUOTE_ROWS;
        try (Cursor rows = query(db, sql, args)) {
            if (rows == null) return false;
            boolean any = false;
            while (rows.moveToNext()) {
                active.run();
                any = true;
                if (rows.getInt(7) != 1) throw new IllegalStateException("PL quote lookup capacity");
                WeChatMessage candidate = candidate(rows, account);
                if (candidate != null) rank.offer(candidate);
            }
            return any;
        }
    }

    private Cursor query(Object db, String sql, String... args) throws Exception {
        return (Cursor) HostReflection.invoke(query, db, sql, args);
    }
    private static String quotedTable(String table) { return "\"" + table + "\""; }
    private static String quoteRowCap(String body, String room) {
        return bytes(body) + "<=" + MAX_BODY_BYTES + " AND " + bytes(room) + "<=" + (MAX_ID * 3);
    }
    private static WeChatMessage candidate(Cursor row, String account) {
        int sent = row.getInt(3);
        String thread = row.getString(5);
        if (!validIdentity(thread) || (sent != 0 && sent != 1)) return null;
        return new WeChatMessage(row.getLong(0), row.getLong(1), row.getInt(2), 0, sent, row.getLong(4),
                thread, row.getString(6), null, null, null, 0, null, account);
    }
    private static String storedSender(WeChatMessage row) { return row.isOutgoing() ? row.selfWxId : row.sendTalker(); }
    private static boolean realSender(String sender) { return validIdentity(sender) && !WeChatMessage.isGroupTalker(sender); }
    private static long millis(long time) { return time > 0 && time < SECONDS_THRESHOLD ? time * 1000L : time; }

    private static final class QuoteRank {
        private record RowKey(long id, long server, long time) { }
        private final Set<RowKey> seen = new HashSet<>();
        private final Winner fallback = new Winner(), matched = new Winner();
        private final int type;
        private final String body;
        private final long time;
        private boolean hasMatch;
        QuoteRank(int type, String body, long time) {
            this.type = WeChatMessageTypes.INSTANCE.normalize(type); this.body = body; this.time = time;
        }
        void offer(WeChatMessage row) {
            if (!seen.add(new RowKey(row.msgId, row.msgSvrId, row.createTime))
                    || (type > 0 && WeChatMessageTypes.INSTANCE.normalize(row.type) != type)) return;
            boolean matches = false;
            if (!body.isEmpty()) {
                String candidate = PlScriptCompatibility.trimSpaces(row.bodyContent());
                matches = !candidate.isEmpty() && (candidate.contains(body) || body.contains(candidate));
            }
            hasMatch |= matches;
            String sender = storedSender(row);
            if (!realSender(sender)) return;
            long rowTime = Math.max(0, millis(row.createTime));
            long distance = time <= 0 ? 0 : Math.abs(rowTime - time);
            fallback.offer(distance, sender);
            if (matches) matched.offer(distance, sender);
        }
        String sender() { return (hasMatch ? matched : fallback).sender(); }
    }
    private static final class Winner {
        private long distance = Long.MAX_VALUE;
        private String sender;
        private boolean ambiguous;
        void offer(long next, String id) {
            if (sender == null || next < distance) { distance = next; sender = id; ambiguous = false; }
            else if (next == distance) ambiguous = true;
        }
        String sender() { return ambiguous ? null : sender; }
    }

    private boolean current(Object store, Object db) throws Exception {
        return store != null && db != null && storage.get() == store && database.get(store) == db;
    }
    private Set<String> columns(Object db, String table) throws Exception {
        // Schema-only, no message payload; historical partitions may not have optional columns.
        try (Cursor cursor = (Cursor) HostReflection.invoke(query, db, "SELECT * FROM \"" + table + "\" WHERE 0", new String[0])) {
            if (cursor == null) return null;
            String[] names = cursor.getColumnNames();
            if (names == null || names.length > 64) return null;
            var namesLowercase = new HashSet<String>(names.length);
            for (String name : names) if (name != null) namesLowercase.add(name.toLowerCase(Locale.ROOT));
            return namesLowercase;
        }
    }
    private static String optional(Set<String> fields, String name, String missing) {
        return (fields.contains(name.toLowerCase(Locale.ROOT)) ? "\"" + name + "\"" : missing) + " AS " + name;
    }
    private static String bytes(String name) { return "coalesce(length(CAST(" + name + " AS BLOB)),0)"; }
    private static String select(String table, Set<String> fields) {
        return "WITH selected AS (SELECT msgId,msgSvrId,type," + optional(fields, "status", "0")
                + ",isSend,createTime,talker,content," + optional(fields, "imgPath", "NULL")
                + "," + optional(fields, "reserved", "NULL") + "," + optional(fields, "transContent", "NULL")
                + "," + optional(fields, "flag", "0") + "," + optional(fields, "msgSource", "NULL")
                + "," + optional(fields, "lvbuffer", "NULL") + " FROM \"" + table + "\" WHERE msgId=? AND talker=? LIMIT 1),"
                + " admitted AS (SELECT *, (" + CAP + ") AS allowed FROM selected)"
                + " SELECT msgId,msgSvrId,type,status,isSend,createTime,talker,"
                + "CASE WHEN allowed THEN content END, CASE WHEN allowed THEN imgPath END,"
                + "CASE WHEN allowed THEN reserved END, CASE WHEN allowed THEN transContent END,flag,"
                + "CASE WHEN allowed THEN msgSource END, CASE WHEN allowed THEN lvbuffer END,allowed FROM admitted";
    }
    private static boolean validIdentity(String id) { return id != null && !id.isBlank() && id.length() <= MAX_ID; }
    private static boolean validTable(String table) {
        if (table == null || !TABLE.matcher(table).matches()) return false;
        String folded = table.toLowerCase(Locale.ROOT);
        return folded.equals("message") || folded.startsWith("message_") || folded.endsWith("_message");
    }
    private static Method method(Class<?> owner, String name, Class<?> returns, Class<?>... arguments) throws Exception {
        Method method = owner.getDeclaredMethod(name, arguments);
        if (Modifier.isStatic(method.getModifiers()) || method.getReturnType() != returns) throw new NoSuchMethodException(name);
        method.setAccessible(true);
        return method;
    }
    private static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = HostReflection.findField(owner, name);
        if (Modifier.isStatic(field.getModifiers()) || field.getType() != type) throw new NoSuchFieldException(name);
        return field;
    }
}
