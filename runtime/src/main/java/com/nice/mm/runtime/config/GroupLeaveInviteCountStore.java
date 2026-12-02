package com.nice.mm.runtime.config;

import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.database.sqlite.SQLiteOpenHelper;
import android.os.Looper;
import java.util.concurrent.RejectedExecutionException;

/** Account-separated operational invitation totals; a returned count has committed to disk. */
final class GroupLeaveInviteCountStore implements AutoCloseable {
    static final int MAX_ROWS = 8192;
    static final long MAX_DATABASE_BYTES = 16L * 1024 * 1024;
    static final String NAME = "nice-group-invite-counts-v1.db";
    static final Object SERIAL = new Object();
    static final String CREATE = "CREATE TABLE invite_counts (account TEXT NOT NULL CHECK(length(account) BETWEEN 1 AND 512), room TEXT NOT NULL CHECK(length(room) BETWEEN 1 AND 512), inviter TEXT NOT NULL CHECK(length(inviter) BETWEEN 1 AND 512), count INTEGER NOT NULL CHECK(count BETWEEN 1 AND 2147483647), PRIMARY KEY(account,room,inviter)) WITHOUT ROWID";
    static final String FIND = "SELECT count FROM invite_counts WHERE account=? AND room=? AND inviter=?";
    static final String SIZE = "SELECT count(*) FROM invite_counts";
    static final String INSERT = "INSERT INTO invite_counts(account,room,inviter,count) VALUES(?,?,?,?)";
    static final String UPDATE = "UPDATE invite_counts SET count=? WHERE account=? AND room=? AND inviter=?";
    static final String CREATE_EPOCH = "CREATE TABLE invite_epoch (id INTEGER PRIMARY KEY CHECK(id=1), token TEXT NOT NULL)";
    static final String INIT_EPOCH = "INSERT INTO invite_epoch(id,token) VALUES(1,'legacy')";
    static final String READ_EPOCH = "SELECT token FROM invite_epoch WHERE id=1";
    static final String WRITE_EPOCH = "UPDATE invite_epoch SET token=? WHERE id=1";
    private final Helper helper;

    GroupLeaveInviteCountStore(Context context) {
        requireWorker();
        helper = new Helper(context.getApplicationContext());
    }

    int add(String account, String room, String inviter, int delta) {
        requireWorker();
        synchronized (SERIAL) { return addSerialized(account, room, inviter, delta); }
    }
    private int addSerialized(String account, String room, String inviter, int delta) {
        requireId(account); requireId(room); requireId(inviter);
        if (!(room.endsWith("@chatroom") || room.endsWith("@im.chatroom"))
                || room.equals(inviter) || delta < 1)
            throw new IllegalArgumentException("Invalid invitation counter request");
        SQLiteDatabase database = helper.getWritableDatabase();
        database.beginTransaction();
        try {
            int previous = 0;
            try (Cursor cursor = database.rawQuery(FIND, new String[]{account, room, inviter})) {
                if (cursor.moveToFirst()) previous = cursor.getInt(0);
            }
            int count = (int) Math.min(Integer.MAX_VALUE, (long) previous + delta);
            if (previous == 0) {
                try (Cursor rows = database.rawQuery(SIZE, null)) {
                    if (!rows.moveToFirst() || rows.getLong(0) >= MAX_ROWS)
                        throw new RejectedExecutionException("Invitation count storage capacity");
                }
                database.execSQL(INSERT, new Object[]{account, room, inviter, count});
            } else database.execSQL(UPDATE, new Object[]{count, account, room, inviter});
            database.setTransactionSuccessful();
            return count;
        } finally { database.endTransaction(); }
    }

    /** Cleanup and its acknowledgement share a commit; a retry must never erase new totals. */
    void applyReset(String epoch, java.util.Collection<String> rooms) {
        requireWorker();
        if (!com.nice.mm.core.feature.GroupLeaveMonitorSettings.COUNT_EPOCH.accepts(epoch)
                || rooms == null || rooms.size() > 512)
            throw new IllegalArgumentException("Invalid invitation reset");
        for (String room : rooms) {
            requireId(room);
            if (!(room.endsWith("@chatroom") || room.endsWith("@im.chatroom")))
                throw new IllegalArgumentException("Invalid invitation room identity");
        }
        synchronized (SERIAL) {
            SQLiteDatabase database = helper.getWritableDatabase();
            database.beginTransaction();
            try {
                try (Cursor cursor = database.rawQuery(READ_EPOCH, null)) {
                    if (!cursor.moveToFirst()) throw new IllegalStateException("Invitation epoch missing");
                    if (epoch.equals(cursor.getString(0))) {
                        database.setTransactionSuccessful();
                        return;
                    }
                }
                for (String room : rooms) database.execSQL("DELETE FROM invite_counts WHERE room=?", new Object[]{room});
                database.execSQL(WRITE_EPOCH, new Object[]{epoch});
                database.setTransactionSuccessful();
            } finally { database.endTransaction(); }
        }
    }

    private static void requireId(String value) {
        if (value == null || value.isBlank() || value.length() > 512 || value.indexOf('\u0000') >= 0)
            throw new IllegalArgumentException("Invalid invitation counter identity");
    }
    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new RejectedExecutionException("Invitation counts require worker");
    }
    @Override public void close() { requireWorker(); helper.close(); }

    private static final class Helper extends SQLiteOpenHelper {
        Helper(Context context) { super(context, NAME, null, 2); }
        @Override public void onConfigure(SQLiteDatabase database) {
            database.execSQL("PRAGMA cache_size=-128");
            long pageSize;
            try (Cursor cursor = database.rawQuery("PRAGMA page_size", null)) {
                if (!cursor.moveToFirst() || (pageSize = cursor.getLong(0)) < 512 || pageSize > 65536)
                    throw new IllegalStateException("Invitation database page size");
            }
            long maximum = MAX_DATABASE_BYTES / pageSize;
            try (Cursor cursor = database.rawQuery("PRAGMA max_page_count=" + maximum, null)) {
                if (!cursor.moveToFirst() || cursor.getLong(0) > maximum)
                    throw new IllegalStateException("Invitation database page capacity");
            }
        }
        @Override public void onCreate(SQLiteDatabase database) {
            database.execSQL(CREATE);
            database.execSQL(CREATE_EPOCH);
            database.execSQL(INIT_EPOCH);
        }
        @Override public void onUpgrade(SQLiteDatabase database, int oldVersion, int newVersion) {
            if (oldVersion != 1 || newVersion != 2)
                throw new IllegalStateException("Unsupported invitation count migration");
            database.execSQL(CREATE_EPOCH);
            database.execSQL(INIT_EPOCH);
        }
    }
}
