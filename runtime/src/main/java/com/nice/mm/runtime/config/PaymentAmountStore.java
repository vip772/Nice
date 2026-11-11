package com.nice.mm.runtime.config;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Looper;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.AutoRedPacketSettings;
import com.nice.mm.core.feature.PaymentStatistics;
import java.io.IOException;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.RejectedExecutionException;

/** Worker-only config authority after first payment event commit. Config and marker share a transaction.
 * ConfigStore serializes migration/reset/import. Runtime markers never enter configuration backups.
 */
final class PaymentAmountStore implements AutoCloseable {
    static final String NAME = "nice-payment-amount-v1.db";
    static final String CREATE_CONFIG = "CREATE TABLE configuration (id INTEGER PRIMARY KEY CHECK(id=1), payload BLOB NOT NULL)";
    static final String CREATE_MARKERS = "CREATE TABLE amount_markers (identity TEXT PRIMARY KEY NOT NULL CHECK(length(identity)=43)) WITHOUT ROWID";
    static final String READ_CONFIG = "SELECT payload FROM configuration WHERE id=1";
    static final String WRITE_CONFIG = "INSERT OR REPLACE INTO configuration(id,payload) VALUES(1,?)";
    static final String FIND = "SELECT 1 FROM amount_markers WHERE identity=?";
    static final String INSERT = "INSERT INTO amount_markers(identity) VALUES(?)";
    static final String CLEAR = "DELETE FROM amount_markers";
    static final String CREATE_META = "CREATE TABLE payment_epoch (id INTEGER PRIMARY KEY CHECK(id=1), token TEXT NOT NULL, events INTEGER NOT NULL CHECK(events>=0))";
    static final String INIT_META = "INSERT INTO payment_epoch(id,token,events) SELECT 1,?,COUNT(*) FROM amount_markers";
    static final String READ_META = "SELECT token,events FROM payment_epoch WHERE id=1";
    static final String COUNT_EVENT = "UPDATE payment_epoch SET events=events+1 WHERE id=1";
    static final String RESET_META = "UPDATE payment_epoch SET token=?,events=0 WHERE id=1";
    static final int MAX_EVENTS = 100000;
    private final Helper helper;
    PaymentAmountStore(Context context) {
        requireWorker();
        helper = new Helper(context.getApplicationContext());
    }
    /** Null means SQLite migration has not committed; AtomicFile remains authoritative. */
    byte[] readConfiguration() {
        requireWorker();
        try (Cursor cursor = helper.getReadableDatabase().rawQuery(READ_CONFIG, null)) {
            return cursor.moveToFirst() ? cursor.getBlob(0) : null;
        }
    }
    void replace(byte[] bytes, boolean clearMarkers) {
        requireWorker();
        SQLiteDatabase database = helper.getWritableDatabase();
        database.beginTransaction();
        try {
            database.execSQL(WRITE_CONFIG, new Object[] {bytes});
            if (clearMarkers) {
                database.execSQL(CLEAR);
                database.execSQL(RESET_META, new Object[] {java.util.UUID.randomUUID().toString()});
            }
            database.setTransactionSuccessful();
        } finally { database.endTransaction(); }
    }
    /** Lost-reply retries remain idempotent across process restarts. Caller holds ConfigStore lock. */
    boolean record(String identity, int fen, String epoch, Map<String, Object> current, ConfigSchema schema) throws IOException {
        if (fen <= 0) throw new IllegalArgumentException("Invalid amount");
        return recordEvent(identity, fen, null, epoch, current, schema);
    }
    boolean recordCounter(String identity, boolean success, String epoch, Map<String, Object> current, ConfigSchema schema) throws IOException {
        return recordEvent(identity, 0, success, epoch, current, schema);
    }
    private boolean recordEvent(String identity, int fen, Boolean success, String epoch, Map<String, Object> current, ConfigSchema schema) throws IOException {
        requireWorker();
        PaymentStatistics.validateIdentity(identity);
        SQLiteDatabase database = helper.getWritableDatabase();
        database.beginTransaction();
        try {
            long count;
            try (Cursor meta = database.rawQuery(READ_META, null)) {
                if (!meta.moveToFirst() || !meta.getString(0).equals(epoch))
                    throw new java.util.concurrent.RejectedExecutionException("Stale payment storage epoch");
                count = meta.getLong(1);
            }
            boolean found;
            try (Cursor cursor = database.rawQuery(FIND, new String[] {identity})) {
                found = cursor.moveToFirst();
            }
            if (!found) {
                if (count >= MAX_EVENTS) throw new java.util.concurrent.RejectedExecutionException("Payment event storage capacity");
                Map<String, Object> next = new TreeMap<>(current);
                var snapshot = AutoRedPacketSettings.snapshot(current);
                Map<String,Object> changes = success == null ? Map.of("hb_stats_amount",
                        snapshot.getInt("hb_stats_amount", 0) + fen) :
                        (success ? PaymentStatistics.success(snapshot) : PaymentStatistics.failure(snapshot));
                next.putAll(AutoRedPacketSettings.patch(current, changes));
                byte[] bytes = ConfigCodec.encode(schema, next, false);
                database.execSQL(INSERT, new Object[] {identity});
                database.execSQL(COUNT_EVENT);
                database.execSQL(WRITE_CONFIG, new Object[] {bytes});
            }
            database.setTransactionSuccessful();
            return !found;
        } finally { database.endTransaction(); }
    }
    String epoch() {
        requireWorker();
        try (Cursor meta = helper.getReadableDatabase().rawQuery(READ_META, null)) {
            if (!meta.moveToFirst()) throw new IllegalStateException("Payment epoch missing");
            return meta.getString(0);
        }
    }
    boolean contains(String identity) {
        requireWorker();
        PaymentStatistics.validateIdentity(identity);
        try (Cursor cursor = helper.getReadableDatabase().rawQuery(FIND, new String[] {identity})) {
            return cursor.moveToFirst();
        }
    }
    @Override public void close() { requireWorker(); helper.close(); }
    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new RejectedExecutionException("Amount storage requires worker");
    }
    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context context) { super(context, NAME, null, 2); }
        @Override public void onConfigure(SQLiteDatabase database) {
            database.execSQL("PRAGMA cache_size=-256");
            try (Cursor pages = database.rawQuery("PRAGMA max_page_count=16384", null)) {
                if (!pages.moveToFirst()) throw new IllegalStateException("Payment page limit unavailable");
            }
        }
        @Override public void onOpen(SQLiteDatabase database) {
            super.onOpen(database);
            // Earlier development versions reused version 1 for a different layout. Never
            // recreate/drop tables or fall back to AtomicFile when a database is incompatible.
            // Fail before any configuration/marker mutation and keep the original file intact.
            try (Cursor configuration = database.rawQuery(READ_CONFIG + " LIMIT 0", null);
                 Cursor markers = database.rawQuery(FIND + " LIMIT 0", new String[] {""});
                 Cursor meta = database.rawQuery(READ_META, null)) {
                configuration.getColumnCount();
                markers.getColumnCount();
                if (!meta.moveToFirst()) throw new IllegalStateException("Payment epoch missing");
            }
        }
        @Override public void onCreate(SQLiteDatabase database) {
            database.execSQL(CREATE_CONFIG);
            database.execSQL(CREATE_MARKERS);
            createMetadata(database);
        }
        private void createMetadata(SQLiteDatabase database) {
            database.execSQL(CREATE_META);
            database.execSQL(INIT_META, new Object[] {java.util.UUID.randomUUID().toString()});
        }
        @Override public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
            if (oldVersion != 1 || newVersion != 2) throw new IllegalStateException("Unsupported amount database migration");
            // SQLiteOpenHelper wraps upgrade in a transaction. Probe the known v1 layout before mutation.
            try (Cursor configuration = database.rawQuery(READ_CONFIG + " LIMIT 0", null);
                 Cursor markers = database.rawQuery(FIND + " LIMIT 0", new String[] {""})) {
                configuration.getColumnCount(); markers.getColumnCount();
            }
            createMetadata(database);
        }
    }
}
