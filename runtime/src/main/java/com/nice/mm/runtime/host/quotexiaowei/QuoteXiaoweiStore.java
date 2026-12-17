package com.nice.mm.runtime.host.quotexiaowei;

import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import android.os.FileObserver;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.xiaowei.QuoteXiaoweiCards;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.BooleanSupplier;

/** Event-driven reads of one owned query; no history scan, database writes or periodic polling. */
final class QuoteXiaoweiStore implements DeferredCleanup {
    static final int MAX_CARD_BYTES = QuoteXiaoweiCards.MAX_BYTES;
    // Admission weight includes the platform SQLite reader/window; it is not a measured RAM peak.
    static final long STATE_BYTES = 5L * 1024 * 1024;
    private static final String DATABASE = "chatbot_message.sqlite3";
    // Both columns come from the native query's report signal, never from a timestamp/latest-chat guess.
    private static final String SQL = "SELECT svrid,length(cardWrapListData),substr(cardWrapListData,1,65537) FROM chatbot_message "
            + "WHERE dialogueId=? AND traceMsgid=? AND direction=0 AND type=1 "
            + "ORDER BY localId DESC LIMIT 1";

    interface Listener {
        /** Runs once on an admitted worker, with an exact persisted one-time image reply. */
        void image(QuoteXiaoweiCards.Image image) throws Exception;
        void error(Throwable failure);
        void exited();
    }

    private final FeatureContext context;
    private final Listener listener;
    private final BooleanSupplier current;
    private final Method documentPath;
    private FileObserver observer;
    private File database;
    private long query;
    private String trace;
    private boolean closed, dirty, submitted;
    private int workers;
    private SQLiteDatabase connection;

    QuoteXiaoweiStore(FeatureContext context, ClassLoader loader, BooleanSupplier current, Listener listener) throws Exception {
        this.context = context;
        this.listener = listener;
        this.current = current;
        Class<?> paths = Class.forName("com.tencent.mm.vfs.t7", false, loader);
        documentPath = HostReflection.findMethod(paths, "b", String.class);
        if (!Modifier.isStatic(documentPath.getModifiers()) || documentPath.getReturnType() != String.class)
            throw new NoSuchMethodException("Quote document path descriptor");
    }

    /** Install watching before the initial read so a result committed during that read is not missed. */
    void watch(long queryId, String traceId) throws Exception {
        HostEnvironment.requireWorker();
        if (queryId <= 0 || traceId == null || traceId.isBlank() || traceId.length() > 256)
            throw new IllegalArgumentException("Quote query identity unavailable");
        Object value = HostReflection.invoke(documentPath, null, "chatbot");
        if (!(value instanceof String root) || root.isBlank() || root.length() > 4096)
            throw new IOException("Quote document path unavailable");
        File directory = new File(root, "ChatBot");
        if (!directory.isDirectory()) throw new IOException("Quote result storage unavailable");
        synchronized (this) {
            if (closed || !context.isActive()) return;
            if (database != null) {
                if (query != queryId || !trace.equals(traceId))
                    throw new IllegalStateException("Quote query identity changed");
                return;
            }
            database = new File(directory, DATABASE);
            query = queryId;
            trace = traceId;
            observer = new FileObserver(directory.getAbsolutePath(), FileObserver.MODIFY | FileObserver.CLOSE_WRITE
                    | FileObserver.MOVED_TO | FileObserver.CREATE) {
                @Override public void onEvent(int event, String path) {
                    if (DATABASE.equals(path) || (DATABASE + "-wal").equals(path)) changed();
                }
            };
            observer.startWatching();
        }
        changed();
    }

    private void changed() {
        synchronized (this) {
            if (closed || !context.isActive()) return;
            dirty = true;
            if (submitted) return;
            submitted = true;
            workers++;
        }
        try {
            context.submit(this::read, this::workerExited);
        } catch (RuntimeException failure) {
            synchronized (this) { workers--; submitted = false; dirty = false; }
            listener.error(failure);
            listener.exited();
        }
    }

    private void read() {
        HostEnvironment.requireWorker();
        synchronized (this) { dirty = false; if (closed || !context.isActive()) return; }
        try {
            if (!current.getAsBoolean()) throw new IOException("Quote result account changed");
            releaseConnection();
            synchronized (this) {
                if (connection != null) throw new IOException("Quote database cleanup pending");
            }
            if (!database.isFile()) return;
            SQLiteDatabase next = SQLiteDatabase.openDatabase(database.getAbsolutePath(), null,
                    SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS);
            synchronized (this) { connection = next; }
            // Only one statement is used. On API 36 a zero limit breaks LruCache on first prepare.
            next.setMaxSqlCacheSize(1);
            // Bound in SQL before data enters the cursor or a Java array.
            try (Cursor cursor = next.rawQuery(SQL, new String[]{Long.toString(query), trace})) {
                if (!cursor.moveToFirst()) return;
                long answer = cursor.getLong(0);
                long length = cursor.getLong(1);
                if (length <= 0 || length > MAX_CARD_BYTES)
                    throw new IOException("Quote result metadata capacity");
                byte[] data = cursor.getBlob(2);
                if (data == null || data.length != length)
                    throw new IOException("Quote result metadata truncated");
                QuoteXiaoweiCards.Image image = QuoteXiaoweiCards.read(data, query, answer);
                if (image == null) return;
                if (!current.getAsBoolean()) throw new IOException("Quote result account changed");
                synchronized (this) {
                    if (closed || !context.isActive()) return;
                    closed = true;
                    dirty = false;
                }
                stopWatching();
                listener.image(image);
            }
        } catch (Exception | LinkageError failure) {
            listener.error(failure);
        } finally {
            releaseConnection();
        }
    }

    private void releaseConnection() {
        SQLiteDatabase target;
        synchronized (this) { target = connection; }
        if (target == null) return;
        try {
            target.close();
            synchronized (this) { if (connection == target) connection = null; }
        } catch (RuntimeException failure) { listener.error(failure); }
    }

    private void workerExited() {
        boolean again;
        synchronized (this) {
            workers--;
            submitted = false;
            again = dirty && !closed && context.isActive() && connection == null;
        }
        if (again) changed();
        listener.exited();
    }

    @Override public void close() {
        synchronized (this) { closed = true; dirty = false; }
        stopWatching();
        synchronized (this) { if (workers != 0) return; }
        releaseConnection();
    }

    private void stopWatching() {
        FileObserver target;
        synchronized (this) { target = observer; }
        if (target != null) {
            try {
                target.stopWatching();
                synchronized (this) { if (observer == target) observer = null; }
            } catch (RuntimeException failure) { listener.error(failure); }
        }
    }

    @Override public synchronized boolean cleanupComplete() {
        return closed && observer == null && workers == 0 && connection == null;
    }
}
