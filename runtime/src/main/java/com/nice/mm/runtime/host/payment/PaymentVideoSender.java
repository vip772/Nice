package com.nice.mm.runtime.host.payment;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** 3180 video preparation on the shared worker and owned main completion. */
public final class PaymentVideoSender implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private static final com.nice.mm.core.lifecycle.SharedTasks CLEANUP = new com.nice.mm.core.lifecycle.SharedTasks(1, 8, 8);
    private static final com.nice.mm.core.lifecycle.ResourceBudget BUDGET = new com.nice.mm.core.lifecycle.ResourceBudget(32, 16, 8);
    private static final java.util.concurrent.atomic.AtomicLong IDS = new java.util.concurrent.atomic.AtomicLong();
    private final String cleanupId = "video:" + IDS.incrementAndGet();
    private final java.util.Set<Record> records = new java.util.HashSet<>();
    private boolean closed, cleanupQueued;
    private com.nice.mm.core.lifecycle.TaskOwner cleanupOwner;
    private static final class Record {
        final AutoCloseable permit;
        String name;
        boolean busy = true;
        boolean failed;
        Record(AutoCloseable permit) { this.permit = permit; }
    }
    private final FeatureContext owner;
    private final Context application;
    private final PaymentComponentQueue main;
    private final Constructor<?> constructor;
    private final Method prepare, complete, remove, clearHandler;
    private final Field context, duration, source, thumbnail, talker, scene, compress, remux, handler;
    public PaymentVideoSender(FeatureContext owner, Context context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        if (version != 3180L) throw new IllegalArgumentException("Payment video version unsupported");
        this.owner = owner;
        Context app = context.getApplicationContext();
        application = app == null ? context : app;
        Class<?> type = Class.forName("qs5.d2", false, loader);
        constructor = type.getDeclaredConstructor();
        prepare = type.getDeclaredMethod("doInBackground", Object[].class);
        complete = type.getDeclaredMethod("onPostExecute", Object.class);
        remove = Class.forName("s61.d3", false, loader).getDeclaredMethod("e", String.class);
        remove.setAccessible(true);
        this.context = field(type, "b", Context.class);
        duration = field(type, "e", int.class);
        source = field(type, "f", String.class);
        thumbnail = field(type, "g", String.class);
        talker = field(type, "h", String.class);
        scene = field(type, "d", int.class);
        compress = field(type, "j", boolean.class);
        remux = field(type, "l", boolean.class);
        handler = type.getDeclaredField("t"); handler.setAccessible(true);
        clearHandler = handler.getType().getDeclaredMethod("removeCallbacksAndMessages", Object.class);
        clearHandler.setAccessible(true);
        constructor.setAccessible(true); prepare.setAccessible(true); complete.setAccessible(true);
        main = new PaymentComponentQueue(owner);
        owner.own(this);
    }
    private static Field field(Class<?> type, String name, Class<?> expected) throws Exception {
        Field field = type.getDeclaredField(name);
        if (field.getType() != expected) throw new NoSuchFieldException("Payment video field signature");
        field.setAccessible(true);
        return field;
    }
    public boolean send(String recipient, String path) throws Exception {
        HostEnvironment.requireWorker();
        if (!owner.isActive() || recipient == null || recipient.isEmpty() || recipient.length() > 512
                || path == null || path.isEmpty() || path.length() > 4096) return false;
        File file = new File(path);
        if (!file.isFile() || !file.canRead() || file.length() <= 0 || file.length() > 100L * 1024 * 1024) return false;
        File thumb = File.createTempFile("nice_payment_video_", ".jpg", application.getCacheDir());
        try {
            MediaMetadataRetriever retriever = new MediaMetadataRetriever();
            Bitmap bitmap = null;
            int seconds;
            try {
                retriever.setDataSource(path);
                long millis = Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
                if (millis <= 0 || millis > 600000) return false;
                seconds = (int)((millis + 999) / 1000);
                bitmap = retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320);
                if (bitmap == null) return false;
                try (FileOutputStream output = new FileOutputStream(thumb)) {
                    if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, output)) return false;
                }
            } finally {
                if (bitmap != null) bitmap.recycle();
                retriever.release();
            }
            if (!owner.isActive()) return false;
            Object task = constructor.newInstance();
            context.set(task, application); duration.setInt(task, seconds);
            source.set(task, file.getAbsolutePath()); thumbnail.set(task, thumb.getAbsolutePath());
            talker.set(task, recipient); scene.setInt(task, 0);
            compress.setBoolean(task, false); remux.setBoolean(task, false);
            // m/p/s are object fields in 3180: retain their native null defaults.
            Record record = new Record(BUDGET.reserve(owner.id(), 1));
            synchronized (this) {
                if (closed || !owner.isActive()) { record.permit.close(); return false; }
                records.add(record);
            }
            boolean handedOff = false;
            try {
                Object result = HostReflection.invoke(prepare, task, (Object)new Object[0]);
                if (!(result instanceof String name) || name.isEmpty()) return false;
                record.name = name;
                synchronized (this) {
                    if (closed || !owner.isActive()) return false;
                    record.busy = false;
                    boolean queued = main.post(() -> finish(record, task, result));
                    handedOff = queued;
                    if (!queued) record.busy = true;
                    return queued;
                }
            } finally {
                if (!handedOff) {
                    rollback(record);
                    synchronized (this) { record.busy = false; record.failed = true; }
                    scheduleCleanup();
                }
            }
        } finally {
            if (thumb.exists() && !thumb.delete()) owner.report(new IllegalStateException("Payment video thumbnail cleanup failed"));
        }
    }
    private void finish(Record record, Object task, Object result) {
        synchronized (this) {
            if (closed || !owner.isActive() || !records.contains(record)) return;
            record.busy = true;
        }
        boolean sent = false;
        try { HostReflection.invoke(complete, task, result); sent = true; }
        catch (Exception failure) { owner.report(failure); }
        finally {
            // Native c2 only finishes an Activity after 2s. This task uses application context.
            try { HostReflection.invoke(clearHandler, handler.get(task), (Object) null); }
            catch (Exception failure) { owner.report(failure); }
            if (sent) release(record);
            synchronized (this) { record.busy = false; record.failed = !sent; }
            if (!sent) scheduleCleanup();
        }
    }
    private void release(Record record) {
        synchronized (this) { records.remove(record); }
        try { record.permit.close(); } catch (Exception failure) { owner.report(failure); }
    }
    private void rollback(Record record) {
        try {
            if (record.name != null) HostReflection.invoke(remove, null, record.name);
            release(record);
        } catch (Exception failure) { owner.report(failure); }
    }
    private void scheduleCleanup() {
        synchronized (this) {
            if (cleanupQueued || records.stream().noneMatch(record -> !record.busy && (closed || record.failed))) return;
            cleanupQueued = true;
            try {
                cleanupOwner = CLEANUP.open(cleanupId, 1, owner::report);
                cleanupOwner.submit(() -> {
                    java.util.List<Record> snapshot = new java.util.ArrayList<>();
                    synchronized (this) {
                        for (Record record : records) if (!record.busy && (closed || record.failed)) {
                            record.busy = true; snapshot.add(record);
                        }
                    }
                    try {
                        for (Record record : snapshot) {
                            rollback(record);
                            synchronized (this) { record.busy = false; }
                        }
                    } finally {
                        synchronized (this) { cleanupQueued = false; cleanupOwner.close(); }
                    }
                });
            } catch (RuntimeException failure) {
                cleanupQueued = false;
                if (cleanupOwner != null) cleanupOwner.close();
                owner.report(failure);
            }
        }
    }
    @Override public synchronized boolean cleanupComplete() { return records.isEmpty(); }
    @Override public void close() {
        synchronized (this) { closed = true; }
        main.close();
        scheduleCleanup();
    }

}
