package android.database.sqlite;

import android.content.ContentValues;
import android.database.Cursor;
import com.nice.mm.runtime.ChatRecordDb;
import java.io.File;
import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/** Originals persistence/quota/rollback double. Not SQLite locking, disk-size or durability proof. */
public class SQLiteDatabase implements java.io.Closeable {
    public interface CursorFactory { }
    public static final Map<String, String> originals = new LinkedHashMap<>();
    public static long extraCount, extraBytes;
    public static boolean failInsert, failDelete, failCommit;
    public static int opened, closed, rolledBack;
    private static final ReentrantLock transactionLock = new ReentrantLock();
    private Map<String, String> before;
    private boolean successful, isClosed;
    public static SQLiteDatabase openOrCreateDatabase(File file, CursorFactory factory) {
        opened++; return new SQLiteDatabase();
    }
    public long setMaximumSize(long value) { return value; }
    public void execSQL(String sql) { }
    public void beginTransaction() {
        transactionLock.lock();
        if (before != null) throw new AssertionError("Nested journal transaction");
        before = new LinkedHashMap<>(originals); successful = false;
    }
    public void setTransactionSuccessful() { successful = true; }
    public void endTransaction() {
        if (before == null) throw new AssertionError("No journal transaction");
        try {
            if (!successful || failCommit) { originals.clear(); originals.putAll(before); rolledBack++; }
            if (failCommit) throw new IllegalStateException("journal commit fixture");
        } finally { before = null; successful = false; transactionLock.unlock(); }
    }
    public void close() {
        if (before != null) throw new AssertionError("Unclosed journal transaction");
        if (!isClosed) { closed++; isClosed = true; }
    }
    public Cursor rawQuery(String sql, String[] args) {
        List<Object[]> result = new ArrayList<>();
        if (sql.startsWith("SELECT count")) result.add(new Object[]{extraCount + originals.size(),
                extraBytes + originals.values().stream().mapToLong(text -> text.length() * 2L).sum()});
        else {
            String value = originals.get(args[0] + ":" + args[1]);
            if (value != null) result.add(new Object[]{sql.startsWith("SELECT 1") ? 1 : value});
        }
        return ChatRecordDb.cursor(result);
    }
    public long insertOrThrow(String table, String nullColumn, ContentValues values) {
        if (failInsert) throw new IllegalStateException("journal insert fixture");
        String key = values.getAsString("account") + ":" + values.getAsLong("msgId");
        if (originals.containsKey(key)) throw new IllegalStateException("journal duplicate fixture");
        originals.put(key, values.getAsString("content")); return 1;
    }
    public long insertWithOnConflict(String table, String nullColumn, ContentValues values, int conflict) { return 1; }
    public int updateWithOnConflict(String table, ContentValues values, String where, String[] args, int conflict) { return 1; }
    public int update(String table, ContentValues values, String where, String[] args) { return 1; }
    public int delete(String table, String where, String[] args) {
        if (failDelete) throw new IllegalStateException("journal delete fixture");
        String key = args[0] + ":" + args[1];
        if (args.length == 3 && !Objects.equals(originals.get(key), args[2])) return 0;
        if (args.length != 2 && args.length != 3) throw new AssertionError("Unmodelled journal delete predicate");
        return originals.remove(key) != null ? 1 : 0;
    }
    public static void reset() {
        originals.clear(); extraCount = extraBytes = 0;
        failInsert = failDelete = failCommit = false; opened = closed = rolledBack = 0;
    }
}
