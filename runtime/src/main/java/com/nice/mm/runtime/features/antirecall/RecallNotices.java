package com.nice.mm.runtime.features.antirecall;

import android.database.Cursor;
import android.os.Looper;
import com.nice.mm.core.feature.AntiRecallPolicy;
import com.nice.mm.core.feature.AntiRecallSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.BudgetCache;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.concurrent.RejectedExecutionException;

/** Worker-only local notices. Retains neither host receivers nor message contents. */
final class RecallNotices implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private final FeatureContext context;
    private final Object insertionLock = new Object();
    @FunctionalInterface interface InsertOperation {
        void insert(String talker, long id, String identity, boolean local, String replacement, long recalled) throws Exception;
    }
    private final InsertOperation insertion;
    private static final int MAX_PENDING = 64;
    private static final long MAX_PENDING_BYTES = 20L * 1024;
    private record Identity(String talker, long id, boolean local) { }
    private final java.util.Set<Identity> pending = new java.util.HashSet<>(), handled = new java.util.HashSet<>();
    private BudgetCache<String, Object> memory;
    private record Notice(Identity key, String replacement, long recalled, long bytes) { }
    private long pendingBytes;
    private final Object queueLock = new Object();
    private final java.util.ArrayDeque<Notice> queue = new java.util.ArrayDeque<>();
    // One shared-pool task drains both notice work and coalesced record recovery.
    private boolean draining, recoveryQueued, closed;
    // Pending count/bytes include the executing notice, independently of the single task slot.
    private final java.util.ArrayDeque<Identity> recent = new java.util.ArrayDeque<>();
    private String account = "";
    private final java.util.concurrent.atomic.AtomicBoolean loadingRecords = new java.util.concurrent.atomic.AtomicBoolean();
    private final Method coreStorage, tableName, query;
    private final Field database;
    private final com.nice.mm.runtime.platform.LocalSystemMessages notices;
    private final com.nice.mm.runtime.platform.MessageStorage messages;
    private final String text, timeFormat;
    private final com.nice.mm.runtime.platform.RecallRecords records;
    private final RecallRendering rendering;
    private final boolean showNotice;

    RecallNotices(FeatureContext context, ClassLoader loader) throws Exception {
        this(context, loader, null, null);
    }
    RecallNotices(FeatureContext context, ClassLoader loader,
                  com.nice.mm.runtime.platform.RecallRecords records, RecallRendering rendering) throws Exception {
        this.context = context; this.records = records; this.rendering = rendering;
        insertion = this::insert;
        showNotice = context.setting(AntiRecallSettings.NOTICE);
        timeFormat = context.setting(AntiRecallSettings.NOTICE_TIME_FORMAT);
        text = context.setting(AntiRecallSettings.NOTICE_TEXT);
        register();
        boolean modern = context.hostProfile() == HostProfile.V8080_3220;
        Class<?> kernel = Class.forName(modern ? "zp0.j1" : "gp0.j1", false, loader);
        coreStorage = method(kernel, "x");
        database = field(coreStorage.getReturnType(), "f");
        query = method(database.getType(), "B", String.class, String[].class);
        messages = new com.nice.mm.runtime.platform.MessageStorage(loader, context.hostProfile());
        Class<?> storage = Class.forName(modern ? "com.tencent.mm.storage.g9" : "com.tencent.mm.storage.f9", false, loader);
        tableName = method(storage, modern ? "mb" : "Za", String.class);
        if (query.getReturnType() != Cursor.class || tableName.getReturnType() != String.class
                || modern && (!coreStorage.getReturnType().getName().equals("zp0.b0")
                || !database.getType().getName().equals("gg5.k0")))
            throw new NoSuchMethodException("Recall query descriptor");
        notices = showNotice ? new com.nice.mm.runtime.platform.LocalSystemMessages(context, loader) : null;
    }


    RecallNotices(FeatureContext context, InsertOperation insertion) throws Exception {
        this.context = context; this.insertion = insertion; register();
        records = null; rendering = null; showNotice = true; text = timeFormat = "";
        coreStorage = tableName = query = null; database = null; notices = null; messages = null;
    }
    private void register() throws Exception {
        // The scope closes in reverse order. Mark this owner closed before its cache
        // checks cleanupComplete(), while an active drain still retains both charges.
        memory = context.cache(this);
        context.own(this);
        // 20KiB pending + 64 * (128 + 2*256) completed identities + 4KiB shared/scratch = 64KiB.
        // Tuple keys avoid duplicate talker/canonical strings; only the bounded sender prefix is kept.
        // Weights are conservative admission bounds, not measured ART heap sizes.
        memory.put("recall-notice-state", this, 64L * 1024);
    }
    /** Startup may precede the account database; resume coalesces without polling or row-bind I/O. */
    void loadRecords() {
        if (records == null) return;
        try {
            synchronized (queueLock) {
                if (closed || !context.isActive() || !loadingRecords.compareAndSet(false, true)) return;
                recoveryQueued = true;
                schedule();
            }
        } catch (Exception failure) { context.report(failure); }
    }
    private void recover() throws Exception {
        synchronized (insertionLock) {
            if (!context.isActive()) return;
            Object db = database.get(invoke(coreStorage, null));
            try (Cursor cursor = (Cursor) invoke(query, db,
                    "SELECT value FROM userinfo WHERE id=?", new String[]{"2"})) {
                if (cursor == null || !cursor.moveToFirst()) return;
                String username = cursor.getString(0);
                if (username == null || username.isBlank()) return;
                records.account(username);
            }
        }
        if (context.isActive() && rendering != null) rendering.refresh();
    }
    void enqueue(String talker, long serverId) throws Exception { enqueue(talker, serverId, false, ""); }
    void enqueue(String talker, long serverId, String replacement) throws Exception { enqueue(talker, serverId, false, replacement); }
    void enqueueLocal(String talker, long id, String replacement) throws Exception { enqueue(talker, id, true, replacement); }
    private void enqueue(String talker, long id, boolean local, String replacement) throws Exception {
        synchronized (queueLock) {
            if (closed || !context.isActive()) return;
            if (talker == null || talker.isBlank() || talker.length() > 256 || id <= 0)
                throw new IllegalArgumentException("Recall notice identity");
            Identity key = new Identity(talker, id, local);
            if (pending.contains(key)) return;
            String prefix = recallPrefix(replacement);
            long bytes = 256L + 2L * (talker.length() + prefix.length());
            if (pending.size() >= MAX_PENDING || bytes > MAX_PENDING_BYTES - pendingBytes)
                throw new RejectedExecutionException("Recall notice capacity");
            pending.add(key);
            pendingBytes += bytes;
            queue.addLast(new Notice(key, prefix, System.currentTimeMillis(), bytes));
            schedule();
        }
    }
    /** queueLock held. Submission rejection rolls back every unstarted payload, not just a flag. */
    private void schedule() {
        if (draining) return;
        draining = true;
        try { context.submit(this::drain, this::afterExit); }
        catch (RuntimeException failure) {
            draining = false;
            clearQueued();
            if (!closed && context.isActive()) throw failure;
        }
    }
    private void drain() {
        for (;;) {
            Notice notice;
            boolean recovery;
            synchronized (queueLock) {
                if (closed || !context.isActive()) return;
                recovery = recoveryQueued;
                if (recovery) { recoveryQueued = false; notice = null; }
                else notice = queue.pollFirst();
                if (!recovery && notice == null) return;
            }
            try {
                if (recovery) recover();
                else synchronized (insertionLock) {
                    Identity key = notice.key();
                    String identity = key.local() ? "Nice_anti_recall_local_" + key.id() : AntiRecallPolicy.noticeIdentity(key.id());
                    if (context.isActive()) insertion.insert(key.talker(), key.id(), identity,
                            key.local(), notice.replacement(), notice.recalled());
                }
            } catch (Exception failure) { context.report(failure); }
            finally {
                synchronized (queueLock) {
                    if (recovery) loadingRecords.set(false);
                    else removePending(notice);
                }
            }
        }
    }
    /** TaskOwner calls this even for pre-start cancellation, and only after returning its task slot. */
    private void afterExit() {
        synchronized (queueLock) {
            draining = false;
            if (closed || !context.isActive()) {
                clearQueued();
                if (closed) releaseCaches();
            } else if (recoveryQueued || !queue.isEmpty()) {
                try { schedule(); } catch (Exception failure) { context.report(failure); }
            }
        }
    }
    private void removePending(Notice notice) {
        if (pending.remove(notice.key())) pendingBytes -= notice.bytes();
    }
    private void clearQueued() {
        for (Notice notice : queue) removePending(notice);
        queue.clear(); recoveryQueued = false; loadingRecords.set(false);
    }
    private void releaseCaches() {
        pending.clear(); pendingBytes = 0; handled.clear();
        if (memory != null) memory.close();
        recent.clear(); account = "";
    }
    @Override public void close() {
        synchronized (queueLock) {
            closed = true;
            clearQueued();
            if (!draining) releaseCaches();
        }
    }
    @Override public boolean cleanupComplete() {
        synchronized (queueLock) { return closed && !draining; }
    }
    private void insert(String talker, long serverId, String identity, boolean local, String replacement, long recalled) throws Exception {
        if (!context.isActive()) return;
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Main-thread database access");
        Object storage = messages.get();
        Object table = invoke(tableName, storage, talker);
        if (!(table instanceof String name) || !name.matches("[A-Za-z0-9_]{1,128}"))
            throw new IllegalStateException("Message table descriptor");
        Object db = database.get(invoke(coreStorage, null));
        String quoted = "\"" + name + "\"";
        try (Cursor cursor = (Cursor) invoke(query, db, "SELECT value FROM userinfo WHERE id=?", new String[]{"2"})) {
            if (cursor == null || !cursor.moveToFirst()) throw new IllegalStateException("Recall account unavailable");
            String username = cursor.getString(0);
            if (username == null || username.isBlank() || username.length() > 256) throw new IllegalStateException("Recall account unavailable");
            if (!account.equals(username)) {
                synchronized (queueLock) {
                    for (Identity completed : recent) handled.remove(completed);
                    recent.clear(); account = username;
                }
            }
            if (records != null) records.account(username);
        }
        // Persisted identity also deduplicates after configuration reload or process restart.
        long created = 0, localId = 0, nativeServer = 0;
        int outgoing = 0, type = 0;
        String content = "";
        try (Cursor cursor = (Cursor) invoke(query, db,
                "SELECT createTime,isSend,msgId,msgSvrId,type,content FROM " + quoted +
                        " WHERE talker=? AND " + (local ? "msgId" : "msgSvrId") + "=? LIMIT 1",
                new String[]{talker, Long.toString(serverId)})) {
            if (cursor != null && cursor.moveToFirst()) {
                created = cursor.getLong(0); outgoing = cursor.getInt(1); localId = cursor.getLong(2);
                nativeServer = cursor.getLong(3); type = cursor.getInt(4); content = cursor.getString(5);
            }
        }
        if (created <= 0 || created == Long.MAX_VALUE || (outgoing == 1 && !context.setting(AntiRecallSettings.KEEP_SELF)) ||
                !context.isActive()) return;
        if (records != null) records.mark(talker, localId, nativeServer);
        if (rendering != null) rendering.refresh();
        if (!showNotice) return;
        String serverIdentity = nativeServer > 0 ? AntiRecallPolicy.noticeIdentity(nativeServer) : identity;
        String localIdentity = localId > 0 ? "Nice_anti_recall_local_" + localId : identity;
        // Local identity is stable even if native msgSvrId changes after the callback.
        Identity completedKey = new Identity(talker, localId > 0 ? localId : serverId, localId > 0 || local);
        synchronized (queueLock) { if (handled.contains(completedKey)) return; }
        try (Cursor cursor = (Cursor) invoke(query, db,
                "SELECT 1 FROM " + quoted + " WHERE talker=? AND type=10000 AND (reserved=? OR reserved=?) LIMIT 1",
                new String[]{talker, serverIdentity, localIdentity})) {
            if (cursor != null && cursor.moveToFirst()) { completed(completedKey); return; }
        }
        String sender = outgoing == 1 ? "你" : recallName(replacement);
        String body = content == null ? "" : content;
        int prefix = body.indexOf(":\n");
        String username = talker;
        if (outgoing == 0 && talker.endsWith("@chatroom") && prefix > 0 && prefix < 256) {
            username = body.substring(0, prefix); body = body.substring(prefix + 2);
        }
        if (sender.isBlank()) {
            try (Cursor cursor = (Cursor) invoke(query, db,
                    "SELECT conRemark,nickname FROM rcontact WHERE username=? LIMIT 1", new String[]{username})) {
                if (cursor != null && cursor.moveToFirst()) {
                    sender = cursor.getString(0);
                    if (sender == null || sender.isBlank()) sender = cursor.getString(1);
                }
            }
            if (sender == null || sender.isBlank()) sender = "对方";
        }
        if (type != 1) body = switch (type & 0xffff) {
            case 3 -> "[图片]"; case 34 -> "[语音]"; case 43, 62 -> "[视频]";
            case 47 -> "[表情]"; case 49 -> "[分享消息]"; default -> "[消息]";
        };
        String expanded = outgoing == 1 ? "你撤回了上一条消息" : com.nice.mm.core.feature.NoticeTemplate.expand(text, sender, body, created, recalled,
                timeFormat, java.util.Locale.getDefault());
        long id = notices.insert(talker, expanded, created + 1, localIdentity);
        if (!context.isActive()) return;
        if (id <= 0) throw new IllegalStateException("Recall notice insertion rejected");
        try (Cursor cursor = (Cursor) invoke(query, db,
                "SELECT 1 FROM " + quoted + " WHERE talker=? AND type=10000 AND reserved=? AND msgId=? LIMIT 1",
                new String[]{talker, localIdentity, Long.toString(id)})) {
            if (cursor == null || !cursor.moveToFirst())
                throw new IllegalStateException("Recall notice persistence rejected");
        }
        completed(completedKey);
    }


    private void completed(Identity key) {
        synchronized (queueLock) {
            if (handled.contains(key) || !context.isActive()) return;
            if (recent.size() >= 64) handled.remove(recent.removeFirst());
            handled.add(key); recent.addLast(key);
        }
    }
    /** Preserve the old 512-character parser result, without retaining the rest of the event. */
    private static String recallPrefix(String replacement) {
        if (replacement == null) return "";
        String value = replacement.substring(0, Math.min(512, replacement.length()));
        int end = value.indexOf("撤回"), length = 2;
        if (end < 0) { end = value.indexOf(" recalled"); length = 9; }
        return end <= 0 || end > 256 ? "" : value.substring(0, end + length);
    }
    private static String recallName(String replacement) {
        if (replacement == null) return "";
        int end = replacement.indexOf("撤回");
        if (end < 0) end = replacement.indexOf(" recalled");
        if (end <= 0 || end > 256) return "";
        String value = replacement.substring(0, end).strip();
        if (value.length() >= 2 && ((value.startsWith("“") && value.endsWith("”")) ||
                (value.startsWith("\"") && value.endsWith("\"")))) value = value.substring(1, value.length() - 1);
        return value;
    }
    private static Method method(Class<?> owner, String name, Class<?>... parameters) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Method found = current.getDeclaredMethod(name, parameters);
                found.setAccessible(true);
                return found;
            } catch (NoSuchMethodException ignored) { /* Resolve only at installation. */ }
        }
        throw new NoSuchMethodException(name);
    }

    private static Field field(Class<?> owner, String name) throws Exception {
        for (Class<?> current = owner; current != null; current = current.getSuperclass()) {
            try {
                Field found = current.getDeclaredField(name);
                found.setAccessible(true);
                return found;
            } catch (NoSuchFieldException ignored) { /* Resolve only at installation. */ }
        }
        throw new NoSuchFieldException(name);
    }

    private static Object invoke(Method method, Object receiver, Object... arguments) throws Exception {
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException failure) {
            Throwable cause = failure.getCause();
            if (cause instanceof Exception exception) throw exception;
            if (cause instanceof Error error) throw error;
            throw failure;
        }
    }
}
