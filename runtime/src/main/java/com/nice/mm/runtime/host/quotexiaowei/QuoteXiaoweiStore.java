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
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.function.BooleanSupplier;

/** Event-driven reads of one owned query; no history scan, database writes or periodic polling. */
final class QuoteXiaoweiStore implements DeferredCleanup {
    static final int MAX_CARD_BYTES = QuoteXiaoweiCards.MAX_BYTES;
    // Admission weight includes the WCDB result window and bounded card buffers; it is not a measured RAM peak.
    static final long STATE_BYTES = 5L * 1024 * 1024;
    private static final String DATABASE = "chatbot_message.sqlite3";
    private static final String POSITION = "SELECT IFNULL(MAX(localId),0) FROM chatbot_message";
    // A native picture launch has no headless round ID. Bind only its fresh, unique uplink.
    private static final String UPLINK = "SELECT DISTINCT dialogueId,traceMsgid,IFNULL(userQaSeq,0) FROM chatbot_message "
            + "WHERE localId>? AND direction=1 AND dialogueId>0 AND length(traceMsgid) BETWEEN 1 AND 256 "
            + "AND length(cardWrapListData)<=65536 AND instr(cardWrapListData,CAST(? AS BLOB))>0 LIMIT 2";
    // Keep the newest row of each kind. Older image rows must not hide a streaming answer.
    private static final String SQL = "SELECT svrid,length(cardWrapListData),substr(cardWrapListData,1,65537) "
            + "FROM chatbot_message WHERE localId IN (SELECT MAX(localId) FROM chatbot_message "
            + "WHERE dialogueId=? AND traceMsgid=? AND direction=0 AND type IN (1,30) GROUP BY type) "
            + "ORDER BY type LIMIT 2";

    // 3220 can reply on either input trace. Re-evaluate the unique photo when reading the
    // answer, since the prompt, photo and reply need not be committed in one WAL write.
    private static final String PICTURE_SQL = "SELECT svrid,length(cardWrapListData),substr(cardWrapListData,1,65537) "
            + "FROM chatbot_message WHERE localId IN (SELECT MAX(localId) FROM chatbot_message "
            + "WHERE dialogueId=? AND localId>? AND direction=0 AND type IN (1,30) "
            + "AND (traceMsgid=? OR (userQaSeq=? AND userQaSeq>0 AND traceMsgid=("
            + "SELECT CASE WHEN MIN(traceMsgid)=MAX(traceMsgid) THEN MIN(traceMsgid) END "
            + "FROM chatbot_message WHERE dialogueId=? AND userQaSeq=? AND localId>? "
            + "AND direction=1 AND type=1 AND length(traceMsgid) BETWEEN 1 AND 256))) "
            + "GROUP BY type) ORDER BY type LIMIT 2";
    interface Listener {
        /** Runs once on an admitted worker, with an exact persisted one-time image reply. */
        void image(QuoteXiaoweiCards.Image image) throws Exception;
        void text(String answer, boolean ended);
        void bound();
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
    private boolean closed, dirty, submitted, waitingForDirectory;
    private int workers;
    private final Constructor<?> databaseConstructor, wrapperConstructor;
    private final Method rawQuery, isOpened;
    private Object hostDatabase, reader;
    private Cursor pending;
    private long firstLocal, pictureSequence;
    private String marker, lastAnswer;
    private long completedAnswer, lastTextId;
    private boolean rendered;
    private boolean lastEnded, picture;
    // A 3220 edit can finish as Markdown inside the owned type-30 stream, without a type-1 row.
    private static final java.util.regex.Pattern GENERATED = java.util.regex.Pattern.compile(
            "(?:!\\[[^\\]\\r\\n]{0,128}\\]|\\[\\])\\((https?://wxapp\\.tc\\.qq\\.com/)");

    QuoteXiaoweiStore(FeatureContext context, ClassLoader loader, BooleanSupplier current, Listener listener) throws Exception {
        this.context = context;
        this.listener = listener;
        this.current = current;
        Class<?> db = Class.forName("com.tencent.wcdb.core.Database", false, loader);
        Class<?> wrapper = Class.forName("com.tencent.wcdb.compat.SQLiteDatabase", false, loader);
        databaseConstructor = db.getConstructor(String.class);
        wrapperConstructor = wrapper.getConstructor(db);
        rawQuery = HostReflection.findMethod(wrapper, "rawQuery", String.class, Object[].class);
        isOpened = HostReflection.findMethod(db, "isOpened");
        if (rawQuery.getReturnType() != Cursor.class || isOpened.getReturnType() != boolean.class)
            throw new NoSuchMethodException("Quote WCDB reader descriptor");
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
        begin(queryId, traceId, null);
    }

    void watchPicture(String token) throws Exception {
        HostEnvironment.requireWorker();
        if (token == null || token.isBlank() || token.length() > 128) throw new IOException("Quote operation absent");
        begin(0, null, token);
    }

    private void begin(long queryId, String traceId, String token) throws Exception {
        Object value = HostReflection.invoke(documentPath, null, "chatbot");
        if (!(value instanceof String root) || root.isBlank() || root.length() > 4096)
            throw new IOException("Quote document path unavailable");
        File directory = new File(root, "ChatBot");
        File file = new File(directory, DATABASE);
        long position = token != null && file.isFile() ? initialPosition(file) : 0;
        synchronized (this) {
            if (closed || !context.isActive()) {
                releaseReader();
                return;
            }
            if (database != null) {
                if (query != queryId || !java.util.Objects.equals(trace, traceId) || token != null)
                    throw new IllegalStateException("Quote query identity changed");
                return;
            }
            database = file;
            firstLocal = position;
            marker = token;
            picture = token != null;
            query = queryId;
            trace = traceId;
            observeDirectory(directory);
        }
        changed();
    }

    // The picture UI may be the first component to open WCDB after process startup. Only the
    // lower bound is needed before launch. A stale lower bound cannot match a different UUID.
    private long initialPosition(File file) throws Exception {
        if (connect(file)) {
            try (Cursor cursor = select(POSITION)) { return position(cursor); }
        }
        // Never create, repair, delete or reconfigure the host database. All reply reads use WCDB.
        int flags = SQLiteDatabase.OPEN_READONLY | SQLiteDatabase.NO_LOCALIZED_COLLATORS;
        try (SQLiteDatabase snapshot = SQLiteDatabase.openDatabase(file.getAbsolutePath(), null, flags, ignored -> { });
             Cursor cursor = snapshot.rawQuery(POSITION, null)) {
            return position(cursor);
        }
    }

    private static long position(Cursor cursor) throws IOException {
        if (!cursor.moveToFirst()) throw new IOException("Quote initial position unavailable");
        return cursor.getLong(0);
    }

    // Before first use, let the host create ChatBot. Move the single watch, then read immediately
    // so a file created while changing watches is also visible. Called under the owner lock.
    private void observeDirectory(File directory) throws IOException {
        waitingForDirectory = !directory.isDirectory();
        File watch = waitingForDirectory ? directory.getParentFile() : directory;
        if (watch == null || !watch.isDirectory()) throw new IOException("Quote result storage unavailable");
        String name = waitingForDirectory ? directory.getName() : DATABASE;
        String wal = waitingForDirectory ? null : DATABASE + "-wal";
        observer = new FileObserver(watch.getAbsolutePath(), FileObserver.MODIFY | FileObserver.CLOSE_WRITE
                | FileObserver.MOVED_TO | FileObserver.CREATE) {
            @Override public void onEvent(int event, String path) {
                if (name.equals(path) || wal != null && wal.equals(path)) changed();
            }
        };
        observer.startWatching();
    }

    // Completion may precede the final WAL write. Re-read once and keep the file watch alive.
    void answerComplete(long answerId) {
        synchronized (this) {
            if (closed || answerId <= 0 || answerId == completedAnswer) return;
            completedAnswer = answerId;
        }
        changed();
    }

    // The last WAL notification may precede the commit. One real presentation can
    // recheck the displayed snapshot, including a newer image, without resubmitting.
    void checkImage(String value, boolean manual) {
        synchronized (this) {
            if (closed || !picture || (rendered && !manual) || value == null || !value.equals(lastAnswer)) return;
            rendered = true;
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

    // The host opens this file with libWCDB. Borrow its pool, never reconfigure or close it.
    // compat.rawQuery materializes the bounded rows and closes the native statement and handle.
    private boolean connect(File file) throws Exception {
        if (hostDatabase == null) {
            hostDatabase = databaseConstructor.newInstance(file.getAbsolutePath());
            reader = wrapperConstructor.newInstance(hostDatabase);
        }
        return Boolean.TRUE.equals(HostReflection.invoke(isOpened, hostDatabase));
    }
    private Cursor select(String sql, Object... args) throws Exception {
        return (Cursor) HostReflection.invoke(rawQuery, reader, sql, args);
    }
    private boolean bindPicture() throws Exception {
        if (marker == null) return query > 0;
        try (Cursor cursor = select(UPLINK, firstLocal, marker)) {
            if (!cursor.moveToFirst()) return false;
            long id = cursor.getLong(0);
            String key = cursor.getString(1);
            long sequence = cursor.getLong(2);
            if (id <= 0 || key == null || key.isBlank() || cursor.moveToNext())
                throw new IOException("Ambiguous quote reply");
            if (query != 0 && (query != id || !key.equals(trace)))
                throw new IOException("Quote prompt identity changed");
            boolean first = query == 0;
            query = id;
            trace = key;
            pictureSequence = sequence;
            // A provisional prompt still accepts its exact trace. Recheck only on a real write.
            if (sequence > 0) marker = null;
            if (first) listener.bound();
            return true;
        }
    }
    // Never fetch arbitrary links from an answer. Pass the unchanged URL to the native image service.
    private static String generatedUrl(String text, int start, int end) {
        if (end - start > 4096) return null;
        String url = text.substring(start, end);
        try {
            java.net.URI uri = new java.net.URI(url);
            if (uri.getRawFragment() != null || !uri.getRawPath().matches("/[0-9]+/[0-9]+/stodownload")
                    || uri.getRawQuery() == null) return null;
            String query = "&" + uri.getRawQuery() + "&";
            int key = query.indexOf("&filekey=");
            return query.contains("&is_aigc=1&") && key >= 0 && query.charAt(key + 9) != '&' ? url : null;
        } catch (java.net.URISyntaxException invalid) {
            return null;
        }
    }
    private void read() {
        HostEnvironment.requireWorker();
        synchronized (this) { dirty = false; if (closed || !context.isActive()) return; }
        try {
            if (!current.getAsBoolean()) throw new IOException("Quote retired before read");
            if (waitingForDirectory) {
                File directory = database.getParentFile();
                if (directory == null || !directory.isDirectory()) return;
                synchronized (this) {
                    if (closed || !context.isActive()) return;
                    observer.stopWatching();
                    observer = null;
                    observeDirectory(directory);
                }
            }
            if (!database.isFile() || !connect(database) || !bindPicture()) return;
            Cursor cursor = picture
                    ? select(PICTURE_SQL, query, firstLocal, trace, pictureSequence, query, pictureSequence, firstLocal)
                    : select(SQL, query, trace);
            synchronized (this) { pending = cursor; }
            if (!cursor.moveToFirst()) return;
            String text = null;
            long textId = 0;
            QuoteXiaoweiCards.Image image = null;
            do {
                long answer = cursor.getLong(0), length = cursor.getLong(1);
                if (answer <= 0 || length <= 0) continue;
                if (length > MAX_CARD_BYTES) throw new IOException("Quote result metadata capacity");
                byte[] data = cursor.getBlob(2);
                if (data == null || data.length != length) throw new IOException("Quote metadata truncated");
                QuoteXiaoweiCards.Image candidate = QuoteXiaoweiCards.read(data, query, answer);
                if (candidate != null) image = candidate;
                else if (text == null) {
                    text = QuoteXiaoweiCards.answer(data, query, answer);
                    if (text != null) textId = answer;
                }
            } while (cursor.moveToNext());
            if (!current.getAsBoolean()) return;
            if (picture && text != null && image == null) {
                var match = GENERATED.matcher(text);
                // A preceding non-generated illustration must not hide the edit. Wait for the closing delimiter.
                while (match.find()) {
                    int start = match.start(1), end = text.indexOf(')', start);
                    if (end < 0) return;
                    String url = generatedUrl(text, start, end);
                    if (url == null) continue;
                    image = new QuoteXiaoweiCards.Image(url, "", "", "2", query, textId);
                    break;
                }
            }
            if (text != null && (!picture || image == null)) {
                boolean ended, publish;
                synchronized (this) {
                    if (closed || !context.isActive()) return;
                    ended = completedAnswer == textId;
                    boolean changedAnswer = lastTextId != textId || !text.equals(lastAnswer);
                    if (changedAnswer) rendered = false;
                    lastTextId = textId;
                    publish = changedAnswer || lastEnded != ended;
                    lastAnswer = text;
                    lastEnded = ended;
                }
                if (publish) listener.text(text, ended);
            }
            if (image != null && current.getAsBoolean()) {
                synchronized (this) {
                    if (closed || !context.isActive()) return;
                    closed = true;
                    dirty = false;
                }
                stopWatching();
                listener.image(image);
            }
        } catch (Exception | LinkageError failure) {
            synchronized (this) { if (closed || !context.isActive()) return; }
            listener.error(failure);
        } finally { releaseCursor(); }
    }
    private void releaseCursor() {
        Cursor cursor;
        synchronized (this) { cursor = pending; }
        if (cursor == null) return;
        try {
            cursor.close();
            synchronized (this) { if (pending == cursor) pending = null; }
        } catch (RuntimeException failure) { listener.error(failure); }
    }

    private void workerExited() {
        boolean again;
        synchronized (this) {
            workers--;
            submitted = false;
            again = dirty && !closed && context.isActive() && pending == null;
            if (closed) releaseReader();
        }
        if (again) changed();
        listener.exited();
    }

    @Override public void close() {
        synchronized (this) { closed = true; dirty = false; }
        stopWatching();
        synchronized (this) { if (workers != 0) return; }
        releaseCursor();
        releaseReader();
    }

    private synchronized void releaseReader() {
        reader = null;
        hostDatabase = null;
        marker = null;
        lastAnswer = null;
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
        return closed && observer == null && workers == 0 && pending == null && reader == null;
    }
}
