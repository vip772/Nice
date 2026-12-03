package com.nice.mm.runtime.features.sns;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.SnsWire;
import com.nice.mm.core.host.HostNotReadyException;
import com.nice.mm.core.host.HostReflection;
import java.lang.ref.WeakReference;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayDeque;

/** One coalesced worker, at most 64 pending IDs. No content or host rows escape the worker. */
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
        Class<?> info = Class.forName("com.tencent.mm.plugin.sns.storage.SnsInfo", false, loader);
        Class<?> store = Class.forName("com.tencent.mm.plugin.sns.storage.f2", false, loader);
        storage = HostReflection.findMethod(Class.forName("com.tencent.mm.plugin.sns.model.p4", false, loader), "Jj");
        if (storage.getReturnType() != store || !java.lang.reflect.Modifier.isStatic(storage.getModifiers()))
            throw new NoSuchMethodException("SNS storage getter");
        get = HostReflection.findMethod(store, "L1", long.class);
        database = HostReflection.findField(store, "d");
        if (!database.getType().getName().equals("com.tencent.mm.plugin.sns.storage.p2"))
            throw new NoSuchFieldException("SNS database wrapper");
        update = HostReflection.findMethod(database.getType(), "q", String.class, android.content.ContentValues.class,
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
        Object current = HostReflection.invoke(storage, null);
        if (current == null) throw new HostNotReadyException();
        identity = new WeakReference<>(current);
        context.own(this);
    }
    void retained(long id) { enqueue(id, 3); }
    void enqueue(long id) { enqueue(id, 2); }
    void unavailable(long id) { enqueue(id, 1); }
    void visible(long id) { enqueue(id, 0); }
    private void enqueue(long id, int status) {
        synchronized (pending) {
            if (id == 0 || closed || !context.isActive()) return;
            Update previous = pending.stream().filter(value -> value.id() == id).findFirst().orElse(null);
            if (previous != null) {
                // Publication must not displace a queued availability/deletion decision.
                if (previous.status() == 2 || previous.status() == status || status == 3) return;
                pending.remove(previous);
            }
            if (pending.size() >= 64 && status != 3) {
                // Refresh publication is read-only and repeatable. It must not consume
                // the last slot needed by a deletion or availability decision for another ID.
                Update publication = pending.stream().filter(value -> value.status() == 3).findFirst().orElse(null);
                if (publication != null) pending.remove(publication);
            }
            if (pending.size() >= 64) { context.report(new java.util.concurrent.RejectedExecutionException("SNS deletion queue")); return; }
            pending.addLast(new Update(id, status));
            if (submitted) return;
            submitted = true;
        }
        try { context.submit(this::drain); }
        catch (RuntimeException failure) {
            synchronized (pending) { submitted = false; pending.clear(); }
            context.report(failure);
        }
    }
    private void drain() {
        while (context.isActive()) {
            Update value;
            synchronized (pending) {
                value = closed ? null : pending.pollFirst();
                if (value == null) { submitted = false; return; }
            }
            try { mark(value.id(), value.status()); } catch (Exception failure) { context.report(failure); }
        }
        synchronized (pending) { pending.clear(); submitted = false; }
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
