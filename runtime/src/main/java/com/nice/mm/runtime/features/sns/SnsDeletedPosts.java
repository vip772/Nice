package com.nice.mm.runtime.features.sns;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.SnsWire;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;

/** One owned worker and at most 64 pending IDs. Repeatable UI publications are conflated;
 * deletion/availability decisions are never evicted. No host rows escape the worker. */
final class SnsDeletedPosts implements AutoCloseable {
    private final FeatureContext context;
    private final String mark;
    private final Method storage, get, update, setTimeline, parseTimeline;
    private final java.lang.reflect.Constructor<?> timelineConstructor;
    private final WeakReference<Object> identity;
    private final Field content, kind, database;
    private final Method notifyChanged;
    private final com.nice.mm.runtime.host.sns.SnsImproveUpdates improveUpdates;
    private record Update(long id, int status) { }
    private static final String UNAVAILABLE = "[已不可见，缓存保留]";
    private final ArrayDeque<Update> pending = new ArrayDeque<>();
    private boolean submitted, closed;
    SnsDeletedPosts(FeatureContext context, ClassLoader loader, String mark) throws Exception {
        this.context = context; this.mark = mark;
        boolean current = switch (context.hostProfile()) {
            case V8078_3180 -> false;
            case V8080_3220 -> true;
            default -> throw new UnsupportedOperationException("SNS storage profile unsupported");
        };
        Class<?> info = Class.forName("com.tencent.mm.plugin.sns.storage.SnsInfo", false, loader);
        Class<?> store = Class.forName("com.tencent.mm.plugin.sns.storage.f2", false, loader);
        storage = HostReflection.findMethod(Class.forName("com.tencent.mm.plugin.sns.model.p4", false, loader), current ? "mk" : "Jj");
        if (storage.getReturnType() != store || !java.lang.reflect.Modifier.isStatic(storage.getModifiers()))
            throw new NoSuchMethodException("SNS storage getter");
        get = HostReflection.findMethod(store, current ? "V1" : "L1", long.class);
        database = HostReflection.findField(store, "d");
        if (!database.getType().getName().equals(current ? "com.tencent.mm.plugin.sns.storage.r2" : "com.tencent.mm.plugin.sns.storage.p2"))
            throw new NoSuchFieldException("SNS database wrapper");
        update = HostReflection.findMethod(database.getType(), current ? "p" : "q", String.class, android.content.ContentValues.class,
                String.class, String[].class);
        notifyChanged = HostReflection.findMethod(store, "doNotify");
        Class<?> timeline = Class.forName("com.tencent.mm.protocal.protobuf.TimeLineObject", false, loader);
        timelineConstructor = timeline.getDeclaredConstructor(); timelineConstructor.setAccessible(true);
        parseTimeline = HostReflection.findMethod(timeline, "parseFrom", byte[].class);
        setTimeline = HostReflection.findMethod(info, "setTimeLine", timeline);
        if (get.getReturnType() != info || update.getReturnType() != int.class || setTimeline.getReturnType() != void.class)
            throw new NoSuchMethodException("SNS storage operation");
        content = HostReflection.findField(info, "field_content");
        kind = HostReflection.findField(info, "field_type");
        improveUpdates = new com.nice.mm.runtime.host.sns.SnsImproveUpdates(context, loader);
        Object instance = HostReflection.invoke(storage, null);
        if (instance == null) throw new HostNotReadyException();
        identity = new WeakReference<>(instance);
        context.own(this);
    }
    void retained(long id) { enqueue(id, 3); }
    void enqueue(long id) { enqueue(id, 2); }
    void unavailable(long id) { enqueue(id, 1); }
    void visible(long id) { enqueue(id, 0); }
    private void enqueue(long id, int status) {
        boolean start = false, refused = false;
        synchronized (pending) {
            if (id == 0 || closed || !context.isActive()) return;
            Update previous = null;
            for (Update value : pending) if (value.id() == id) { previous = value; break; }
            if (previous != null) {
                // Publication must not displace a queued availability/deletion decision.
                if (previous.status() == 2 || previous.status() == status || status == 3) return;
                pending.remove(previous);
            }
            if (pending.size() >= 64) {
                // These captions are already committed by native writes. Keep the newest
                // repeatable publications, reserving all decision entries. Reload/view
                // registration can request the older captions again from current storage.
                Update publication = null;
                for (Update value : pending) if (value.status() == 3) { publication = value; break; }
                if (publication != null) pending.remove(publication);
                else if (status == 3) return; // A UI refresh cannot evict confirmed evidence.
                else refused = true;
            }
            if (!refused) {
                pending.addLast(new Update(id, status));
                if (!submitted) { submitted = true; start = true; }
            }
        }
        if (refused) context.report(new java.util.concurrent.RejectedExecutionException("SNS decision capacity"));
        else if (start) submit();
    }
    private void submit() {
        try { context.submit(this::drain, this::workerExited); }
        catch (RuntimeException failure) {
            synchronized (pending) { submitted = false; pending.clear(); }
            if (context.isActive()) context.report(failure);
        }
    }
    private void drain() {
        while (context.isActive()) {
            Update value;
            synchronized (pending) {
                value = closed ? null : pending.pollFirst();
                if (value == null) return;
            }
            try { mark(value.id(), value.status()); } catch (Exception failure) { context.report(failure); }
        }
        synchronized (pending) { pending.clear(); }
    }
    private void workerExited() {
        boolean start;
        synchronized (pending) {
            // TaskOwner releases its slot before this callback. Do not let a producer
            // create overlapping workers in the FutureTask completion/error-report tail.
            submitted = false;
            start = !closed && context.isActive() && !pending.isEmpty();
            if (start) submitted = true;
        }
        if (start) submit();
    }
    private void mark(long id, int status) throws Exception {
        Object db = identity.get();
        if (db == null || db != HostReflection.invoke(storage, null)) {
            context.requestReinstallation(); return;
        }
        Object row = HostReflection.invoke(get, db, id);
        if (row == null || !SnsAntiRecallFeature.supported(kind.getInt(row))) return;
        byte[] before = (byte[]) content.get(row);
        SnsWire wire = SnsWire.parse(before);
        if (wire == null) return;
        String text = wire.text(5);
        if (status == 3) {
            // The native write already stored the hint. Publish only current marked content;
            // a rollback, account change or newer native replacement must win without a CAS.
            if (text != null && (text.startsWith(mark) || text.startsWith(UNAVAILABLE + " " + mark))) publish(id, db);
            return;
        }
        if (text == null) text = "";
        // Keep a reversible availability prefix: custom wording must not become deletion proof.
        if (text.startsWith(UNAVAILABLE)) {
            text = SnsSnapshotCodec.strip(text, UNAVAILABLE);
            text = SnsSnapshotCodec.strip(text, mark);
        } else if (text.startsWith(mark)) {
            // A simultaneous retained write already persisted the configured caption.
            publish(id, db);
            return;
        }
        String next = status == 0 ? text : SnsSnapshotCodec.prefix(text, mark);
        if (status == 1) next = SnsSnapshotCodec.prefix(next, UNAVAILABLE);
        byte[] after = wire.withText(5, next);
        if (after == null || java.util.Arrays.equals(before, after)) return;
        if (!context.isActive() || db != identity.get() || db != HostReflection.invoke(storage, null)) return;
        android.content.ContentValues values = new android.content.ContentValues();
        values.put("content", after);
        // Compare-and-set protects a concurrently refreshed payload; no stale attrBuf/source/type writeback.
        String[] args = {Long.toString(id), hex(before)};
        int changed = ((Number) HostReflection.invoke(update, database.get(db), "SnsInfo", values,
                "snsId=? AND hex(content)=?", args)).intValue();
        if (changed > 0 && context.isActive() && db == identity.get() && db == HostReflection.invoke(storage, null)) {
            Object timeline = timelineConstructor.newInstance();
            HostReflection.invoke(parseTimeline, timeline, after);
            if (java.util.Arrays.equals(before, (byte[]) content.get(row))) HostReflection.invoke(setTimeline, row, timeline);
            publish(id, db);
        }
    }
    private void publish(long id, Object db) throws Exception {
        if (!context.isActive() || db != identity.get() || db != HostReflection.invoke(storage, null)) return;
        try { HostReflection.invoke(notifyChanged, db); }
        catch (Exception failure) { context.report(failure); }
        // L1 returns a detached row. Improve rereads the database through its MVVM UPDATE bus.
        improveUpdates.publish(id, database.get(db));
    }
    private static String hex(byte[] bytes) {
        char[] out = new char[bytes.length * 2];
        char[] digits = "0123456789ABCDEF".toCharArray();
        for (int index = 0; index < bytes.length; index++) {
            int value = bytes[index] & 255;
            out[index * 2] = digits[value >>> 4]; out[index * 2 + 1] = digits[value & 15];
        }
        return new String(out);
    }
    @Override public void close() {
        synchronized (pending) { closed = true; pending.clear(); }
        identity.clear();
    }
}
