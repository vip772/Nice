package com.nice.mm.runtime;

import android.content.ContentValues;
import android.database.Cursor;
import com.tencent.mm.storage.e9;
import java.lang.reflect.Proxy;
import java.util.*;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/** Explicit SQL-result double, not SQLite/WCDB. Tables, accounts and visible rows are separate.
 * Unknown predicates fail rather than silently returning a successful fixture result. */
public final class ChatRecordDb {
    public static final String[] COLUMNS = {"msgId", "msgSvrId", "type", "isSend", "createTime", "talker", "content"};
    public static final Map<Long, e9> rows = new LinkedHashMap<>();
    public static final List<String> tables = new ArrayList<>(List.of("message"));
    public static final Map<String, Map<Long, e9>> partitions = new LinkedHashMap<>();
    public static final Map<String, Conversation> conversations = new LinkedHashMap<>();
    public static final Map<String, String> partitionForTalker = new HashMap<>();
    private static final Map<String, ChatRecordDb> accounts = new HashMap<>();
    public static volatile CountDownLatch entered, release;
    public static volatile Runnable beforeCas, afterCas, beforePreview, beforeQuery;
    public static boolean failQuery, failPreview, concurrentWrite;
    public static Integer reportedCasResult; // Explicit abnormal affected-count boundary, not a WCDB contract.
    public static int queries, closedCursors, writes, writeAttempts, previewWrites;
    public static final List<String> writeTables = new ArrayList<>();
    public static final List<String> trace = Collections.synchronizedList(new ArrayList<>());

    public static final class Conversation {
        public String content, digest, msgType;
        public int isSend;
        public long conversationTime;
        Conversation(e9 message) { update(message); }
        public void update(e9 message) {
            content = message.field_content; digest = content;
            msgType = Integer.toString(message.field_type); isSend = message.field_isSend;
            conversationTime = message.field_createTime;
        }
    }

    public final String account;
    private final Map<String, Map<Long, e9>> data;
    private final List<String> names;
    public final Map<String, Conversation> previews;
    public ChatRecordDb() { this("fixture-account"); }
    public ChatRecordDb(String name) {
        account = name;
        if (name.equals("fixture-account")) {
            data = partitions; names = tables; previews = conversations;
            data.putIfAbsent("message", rows);
        } else {
            data = new LinkedHashMap<>(); names = new ArrayList<>(List.of("message"));
            previews = new LinkedHashMap<>(); data.put("message", new LinkedHashMap<>());
        }
    }
    public static synchronized ChatRecordDb forAccount(String name) {
        return accounts.computeIfAbsent(name, ChatRecordDb::new);
    }
    public static void reset() {
        rows.clear(); tables.clear(); tables.add("message"); partitions.clear(); partitions.put("message", rows);
        conversations.clear(); partitionForTalker.clear(); accounts.clear(); trace.clear(); writeTables.clear();
        failQuery = failPreview = concurrentWrite = false;
        queries = closedCursors = writes = writeAttempts = previewWrites = 0;
        entered = release = null; beforeCas = afterCas = beforePreview = beforeQuery = null;
        reportedCasResult = null;
    }
    public Map<Long, e9> table(String name) {
        if (!names.contains(name)) names.add(name);
        return data.computeIfAbsent(name, ignored -> new LinkedHashMap<>());
    }
    public e9 seed(String table, e9 message, boolean preview) {
        table(table).put(message.field_msgId, message);
        if (preview) {
            Conversation previous = previews.get(message.field_talker);
            if (previous == null || previous.conversationTime <= message.field_createTime)
                previews.put(message.field_talker, new Conversation(message));
        }
        return message;
    }
    public e9 persisted(String table, long id) { return table(table).get(id); }
    public static e9 copy(e9 value) {
        e9 result = new e9();
        result.field_msgId = value.field_msgId; result.field_msgSvrId = value.field_msgSvrId;
        result.field_type = value.field_type; result.field_isSend = value.field_isSend;
        result.field_createTime = value.field_createTime; result.field_talker = value.field_talker;
        result.field_content = value.field_content; result.field_reserved = value.field_reserved;
        result.field_status = value.field_status; result.o = false;
        return result;
    }
    private static void runQueryHook() { Runnable action = beforeQuery; beforeQuery = null; if (action != null) action.run(); }
    private void awaitQuery() {
        var ready = entered; var wait = release;
        if (ready != null && wait != null) {
            ready.countDown(); boolean done = false;
            while (!done) try {
                done = wait.await(10, TimeUnit.SECONDS);
                if (!done) throw new AssertionError("Query release timeout");
            } catch (InterruptedException ignored) { /* Deliberately non-cooperative query boundary. */ }
        }
    }
    public Cursor B(String sql, String[] supplied) {
        awaitQuery(); runQueryHook(); queries++;
        if (failQuery) throw new IllegalStateException("query fixture");
        String[] args = supplied == null ? new String[0] : supplied;
        if (sql.contains("sqlite_master")) {
            List<Object[]> values = new ArrayList<>();
            for (String name : new ArrayList<>(names)) values.add(new Object[]{name});
            return cursor(new String[]{"name"}, values);
        }
        if (sql.startsWith("PRAGMA")) {
            List<Object[]> values = new ArrayList<>();
            for (String column : COLUMNS) values.add(new Object[]{0, column});
            return cursor(new String[]{"cid", "name"}, values);
        }
        String table = tableName(sql);
        String projection = sql.substring("SELECT ".length(), sql.indexOf(" FROM ")).trim();
        if (table.equals("rconversation")) {
            Conversation conversation = previews.get(args[0]);
            String[] columns = projection.split(","); List<Object[]> result = new ArrayList<>();
            if (conversation != null) {
                Object[] values = new Object[columns.length];
                for (int i = 0; i < columns.length; i++) values[i] = switch (columns[i].trim()) {
                    case "username" -> args[0]; case "content" -> conversation.content;
                    case "digest" -> conversation.digest; case "msgType" -> conversation.msgType;
                    case "isSend" -> conversation.isSend; case "conversationTime" -> conversation.conversationTime;
                    default -> throw new AssertionError("Unmodelled conversation column: " + columns[i]);
                };
                result.add(values);
            }
            return cursor(columns, result);
        }
        Map<Long, e9> source = data.getOrDefault(table, Collections.emptyMap());
        List<e9> selected = new ArrayList<>(source.values());
        if (sql.contains("isSend=1")) {
            selected.removeIf(message -> message.field_isSend != 1 || !(
                (message.field_createTime >= Long.parseLong(args[0]) && message.field_createTime < Long.parseLong(args[1])) ||
                (args.length == 4 && message.field_createTime >= Long.parseLong(args[2]) && message.field_createTime < Long.parseLong(args[3]))));
        } else if (sql.contains(" WHERE ")) {
            String predicate = sql.substring(sql.indexOf(" WHERE ") + 7).split(" ORDER BY | LIMIT ", 2)[0];
            selected.removeIf(message -> !matches(message, predicate, args));
        }
        if (sql.contains("ORDER BY createTime DESC,msgId DESC")) selected.sort(
            Comparator.comparingLong((e9 message) -> message.field_createTime)
                .thenComparingLong(message -> message.field_msgId).reversed());
        if (sql.contains("LIMIT 1") && selected.size() > 1) selected = selected.subList(0, 1);
        String[] columns = projection.equals("*")
            ? new String[]{"msgId", "msgSvrId", "type", "isSend", "createTime", "talker", "content", "status", "reserved"}
            : projection.split(",");
        List<Object[]> result = new ArrayList<>();
        for (e9 message : selected) {
            Object[] values = new Object[columns.length];
            for (int i = 0; i < columns.length; i++) values[i] = column(message, columns[i].trim());
            result.add(values);
        }
        return cursor(columns, result);
    }
    private static String tableName(String sql) {
        var match = Pattern.compile("FROM\\s+(?:\"([^\"]+)\"|([A-Za-z0-9_]+))").matcher(sql);
        if (!match.find()) throw new AssertionError("Unmodelled SELECT: " + sql);
        return match.group(1) != null ? match.group(1) : match.group(2);
    }
    private static Object column(e9 message, String name) {
        return switch (name) {
            case "msgId" -> message.field_msgId; case "msgSvrId" -> message.field_msgSvrId;
            case "type" -> message.field_type; case "isSend" -> message.field_isSend;
            case "createTime" -> message.field_createTime; case "talker" -> message.field_talker;
            case "content" -> message.field_content; case "status" -> message.field_status;
            case "reserved" -> message.field_reserved;
            default -> throw new AssertionError("Unmodelled message column: " + name);
        };
    }
    private static boolean matches(e9 message, String predicate, String[] args) {
        String[] terms = predicate.split(" AND ");
        if (terms.length != args.length) throw new AssertionError("Unmodelled WHERE: " + predicate);
        for (int i = 0; i < terms.length; i++) {
            String term = terms[i].trim();
            if (!term.matches("[A-Za-z0-9_]+=\\?")) throw new AssertionError("Unmodelled WHERE term: " + term);
            Object value = column(message, term.substring(0, term.indexOf('=')));
            if (!Objects.equals(value == null ? null : value.toString(), args[i])) return false;
        }
        return true;
    }
    public int updateWithOnConflict(String table, ContentValues values, String where, String[] args, int conflict) {
        if (table.equals("rconversation")) return updatePreview(values, where, args);
        writeAttempts++; writeTables.add(account + ":" + table); trace.add("cas:" + account + ":" + table);
        Runnable action = beforeCas; beforeCas = null; if (action != null) action.run();
        Map<Long, e9> source = data.getOrDefault(table, Collections.emptyMap());
        e9 message = source.get(Long.parseLong(args[0]));
        if (message == null) return 0;
        if (concurrentWrite) { message.field_content = "native concurrent change"; concurrentWrite = false; }
        if (!matches(message, where, args)) return 0;
        if (!values.containsKey("content")) return 0; // A direct native field write has no dirty ContentValues.
        message.field_content = values.getAsString("content"); writes++;
        action = afterCas; afterCas = null; if (action != null) action.run();
        return reportedCasResult == null ? 1 : reportedCasResult;
    }
    private int updatePreview(ContentValues values, String where, String[] args) {
        if (failPreview) throw new IllegalStateException("preview fixture");
        Runnable action = beforePreview; beforePreview = null; if (action != null) action.run();
        Conversation previous = previews.get(args[0]);
        if (previous == null) return 0;
        if (where.equals("username=?")) { /* Explicit old unsafe baseline, exercised by race regression. */ }
        else if (where.startsWith("username=? AND ?=(SELECT msgId FROM ") && where.endsWith("AND (content=? OR content=?)")) {
            String messageTable = tableName(where.substring(where.indexOf("SELECT ")));
            e9 latest = table(messageTable).values().stream().filter(message -> message.field_talker.equals(args[2]))
                .max(Comparator.comparingLong((e9 message) -> message.field_createTime)
                    .thenComparingLong(message -> message.field_msgId)).orElse(null);
            if (latest == null || latest.field_msgId != Long.parseLong(args[1]) ||
                !(Objects.equals(previous.content, args[3]) || Objects.equals(previous.content, args[4]))) return 0;
        } else throw new AssertionError("Unmodelled preview WHERE: " + where);
        previous.content = values.getAsString("content"); previous.digest = values.getAsString("digest");
        previous.msgType = values.getAsString("msgType"); previous.isSend = values.getAsInteger("isSend");
        previewWrites++; trace.add("preview:" + account); return 1;
    }
    public static Cursor cursor(List<Object[]> data) { return cursor(new String[]{"0", "1"}, data); }
    public static Cursor cursor(String[] names, List<Object[]> data) {
        int[] index = {-1}; boolean[] closed = {false};
        return (Cursor) Proxy.newProxyInstance(Cursor.class.getClassLoader(), new Class[]{Cursor.class}, (proxy, method, args) -> {
            String name = method.getName();
            if (name.equals("getColumnIndex") || name.equals("getColumnIndexOrThrow")) {
                for (int i = 0; i < names.length; i++) if (names[i].trim().equalsIgnoreCase((String) args[0])) return i;
                if (name.equals("getColumnIndexOrThrow")) throw new IllegalArgumentException("Missing fixture column: " + args[0]);
                return -1;
            }
            return switch (name) {
                case "moveToFirst" -> { index[0] = 0; yield !data.isEmpty(); }
                case "moveToNext" -> ++index[0] < data.size(); case "getCount" -> data.size();
                case "getColumnCount" -> names.length; case "getColumnNames" -> names.clone();
                case "getColumnName" -> names[(Integer) args[0]];
                case "isNull" -> data.get(index[0])[(Integer) args[0]] == null;
                case "getString" -> { Object value = data.get(index[0])[(Integer) args[0]]; yield value == null ? null : value.toString(); }
                case "getLong" -> ((Number) data.get(index[0])[(Integer) args[0]]).longValue();
                case "getInt" -> ((Number) data.get(index[0])[(Integer) args[0]]).intValue();
                case "close" -> { if (!closed[0]) closedCursors++; closed[0] = true; yield null; }
                case "isClosed" -> closed[0];
                default -> throw new AssertionError("Unmodelled Cursor method: " + method);
            };
        });
    }
}
