package com.nice.mm.runtime.config;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Bundle;
import android.os.Looper;
import com.nice.mm.core.feature.PaymentDailyStatistics;
import com.nice.mm.core.feature.PaymentStatistics;
import java.util.UUID;
import java.util.concurrent.RejectedExecutionException;

/** Private operational records, excluded from configuration backups. No account or transaction text. */
final class TransferRecordStore implements AutoCloseable {
    static final String CREATE_STATE = "CREATE TABLE transfer_state (id INTEGER PRIMARY KEY CHECK(id=1), epoch TEXT NOT NULL, total_count INTEGER NOT NULL, total_fen INTEGER NOT NULL, day TEXT NOT NULL, today_count INTEGER NOT NULL, today_fen INTEGER NOT NULL)";
    static final String CREATE_EVENTS = "CREATE TABLE transfer_events (identity TEXT PRIMARY KEY NOT NULL CHECK(length(identity)=43)) WITHOUT ROWID";
    static final String INITIALIZE = "INSERT INTO transfer_state VALUES(1,?,0,0,'',0,0)";
    static final String READ = "SELECT epoch,total_count,total_fen,day,today_count,today_fen FROM transfer_state WHERE id=1";
    static final String FIND = "SELECT 1 FROM transfer_events WHERE identity=?";
    static final String INSERT = "INSERT INTO transfer_events VALUES(?)";
    static final String UPDATE = "UPDATE transfer_state SET total_count=?,total_fen=?,day=?,today_count=?,today_fen=? WHERE id=1";
    static final String CLEAR = "DELETE FROM transfer_events";
    static final String RESET = "UPDATE transfer_state SET epoch=?,total_count=0,total_fen=0,day='',today_count=0,today_fen=0 WHERE id=1";
    static final int MAX_EVENTS = 100000;
    enum Result { ADDED, DUPLICATE, STALE }
    private final Helper helper;
    TransferRecordStore(Context context) {
        requireWorker();
        helper = new Helper(context.getApplicationContext());
    }
    Bundle snapshot() {
        requireWorker();
        try (Cursor row = helper.getReadableDatabase().rawQuery(READ, null)) {
            if (!row.moveToFirst()) throw new IllegalStateException("Transfer records absent");
            Bundle result = new Bundle();
            result.putString("epoch", row.getString(0));
            result.putLong("totalCount", row.getLong(1));
            result.putLong("totalFen", row.getLong(2));
            result.putString("day", row.getString(3));
            result.putLong("todayCount", row.getLong(4));
            result.putLong("todayFen", row.getLong(5));
            result.putBoolean("ok", true);
            return result;
        }
    }
    /** One transaction for the identity and totals; old in-flight requests cannot repopulate a clear. */
    Result record(String identity, int fen, String epoch) {
        requireWorker();
        PaymentStatistics.validateIdentity(identity);
        if (fen <= 0 || epoch == null || epoch.length() != 36) throw new IllegalArgumentException("Invalid transfer record");
        SQLiteDatabase database = helper.getWritableDatabase();
        database.beginTransaction();
        try {
            long count, amount, todayCount, todayAmount;
            String day = PaymentDailyStatistics.today();
            try (Cursor row = database.rawQuery(READ, null)) {
                if (!row.moveToFirst()) throw new IllegalStateException("Transfer records absent");
                if (!epoch.equals(row.getString(0))) return Result.STALE;
                count = row.getLong(1); amount = row.getLong(2);
                boolean sameDay = day.equals(row.getString(3));
                todayCount = sameDay ? row.getLong(4) : 0;
                todayAmount = sameDay ? row.getLong(5) : 0;
            }
            try (Cursor known = database.rawQuery(FIND, new String[] {identity})) {
                if (known.moveToFirst()) return Result.DUPLICATE;
            }
            if (count >= MAX_EVENTS) throw new RejectedExecutionException("Transfer record capacity");
            database.execSQL(INSERT, new Object[] {identity});
            database.execSQL(UPDATE, new Object[] {Math.addExact(count, 1), Math.addExact(amount, fen), day,
                    Math.addExact(todayCount, 1), Math.addExact(todayAmount, fen)});
            database.setTransactionSuccessful();
            return Result.ADDED;
        } finally { database.endTransaction(); }
    }
    void clear() {
        requireWorker();
        SQLiteDatabase database = helper.getWritableDatabase();
        database.beginTransaction();
        try {
            database.execSQL(CLEAR);
            database.execSQL(RESET, new Object[] {UUID.randomUUID().toString()});
            database.setTransactionSuccessful();
        } finally { database.endTransaction(); }
    }
    @Override public void close() { requireWorker(); helper.close(); }
    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper()) throw new RejectedExecutionException("Transfer records require worker");
    }
    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context context) { super(context, "nice-transfer-records-v1.db", null, 1); }
        @Override public void onConfigure(SQLiteDatabase database) {
            database.execSQL("PRAGMA cache_size=-128");
            long pageSize;
            try (Cursor page = database.rawQuery("PRAGMA page_size", null)) {
                if (!page.moveToFirst() || (pageSize = page.getLong(0)) < 512 || pageSize > 65536)
                    throw new IllegalStateException("Transfer page size unavailable");
            }
            long maximumPages = (16L * 1024 * 1024) / pageSize;
            try (Cursor pages = database.rawQuery("PRAGMA max_page_count=" + maximumPages, null)) {
                if (!pages.moveToFirst() || pages.getLong(0) > maximumPages)
                    throw new IllegalStateException("Transfer page limit unavailable");
            }
        }
        @Override public void onCreate(SQLiteDatabase database) {
            database.execSQL(CREATE_STATE); database.execSQL(CREATE_EVENTS);
            database.execSQL(INITIALIZE, new Object[] {UUID.randomUUID().toString()});
        }
        @Override public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
            throw new IllegalStateException("Unsupported transfer record migration");
        }
    }
}
