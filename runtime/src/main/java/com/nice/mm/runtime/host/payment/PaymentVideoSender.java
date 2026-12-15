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
import java.lang.reflect.Modifier;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** 3180 video preparation on the shared worker and owned main completion. */
public final class PaymentVideoSender implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private static final com.nice.mm.core.lifecycle.SharedTasks CLEANUP = new com.nice.mm.core.lifecycle.SharedTasks(1, 8, 8);
    private static final com.nice.mm.core.lifecycle.ResourceBudget BUDGET = new com.nice.mm.core.lifecycle.ResourceBudget(32, 16, 8);
    private static final java.util.concurrent.atomic.AtomicLong IDS = new java.util.concurrent.atomic.AtomicLong();
    private final String cleanupId = "video:" + IDS.incrementAndGet();
    private final java.util.Set<Record> records = new java.util.HashSet<>();
    private boolean closed, cleanupQueued, cleanupRequested;
    private int activeCalls, activeCallbacks;
    private com.nice.mm.core.lifecycle.TaskOwner cleanupOwner;

    private static final class Record {
        final AutoCloseable permit;
        final BooleanSupplier currentOperation;
        final boolean checked;
        final CountDownLatch nativeFinished = new CountDownLatch(1);
        final AtomicBoolean settled = new AtomicBoolean();
        volatile boolean nativeAttempted;
        String name;
        boolean busy = true;
        boolean failed;
        Record(AutoCloseable permit, BooleanSupplier currentOperation, boolean checked) {
            this.permit = permit;
            this.currentOperation = currentOperation;
            this.checked = checked;
        }
        void settle(boolean attempted) {
            if (settled.compareAndSet(false, true)) {
                nativeAttempted = attempted;
                nativeFinished.countDown();
            }
        }
    }

    private final FeatureContext owner;
    private final Context application;
    private final PaymentComponentQueue main;
    private final PaymentVideo8080 nativeVideo;
    private final Constructor<?> constructor;
    private final Method prepare, complete, remove, clearHandler, lookup, recordTalker;
    private final Field context, duration, source, thumbnail, talker, scene, compress, remux, handler;
    private final Field recordFileName, recordMessageId;

    public PaymentVideoSender(FeatureContext owner, Context context, long version, ClassLoader loader) throws Exception {
        HostEnvironment.requireWorker();
        this.owner = owner;
        Context app = context.getApplicationContext();
        application = app == null ? context : app;
        if (com.nice.mm.core.host.versions.HostVersions.uses8080Adapter(version)) {
            nativeVideo = new PaymentVideo8080(owner, application, loader, BUDGET);
            main = null;
            constructor = null;
            prepare = complete = remove = clearHandler = lookup = recordTalker = null;
            this.context = duration = source = thumbnail = talker = scene = compress = remux = handler = null;
            recordFileName = recordMessageId = null;
            owner.own(this);
            return;
        }
        nativeVideo = null;
        Class<?> type = Class.forName("qs5.d2", false, loader);
        constructor = type.getDeclaredConstructor();
        prepare = type.getDeclaredMethod("doInBackground", Object[].class);
        complete = type.getDeclaredMethod("onPostExecute", Object.class);
        Class<?> videoStore = Class.forName("s61.d3", false, loader);
        Class<?> videoInfo = Class.forName("s61.v2", false, loader);
        remove = videoStore.getDeclaredMethod("e", String.class);
        lookup = videoStore.getDeclaredMethod("h", String.class);
        recordTalker = videoInfo.getDeclaredMethod("i");
        recordFileName = field(videoInfo, "a", String.class);
        recordMessageId = field(videoInfo, "n", long.class);
        if (!Modifier.isStatic(lookup.getModifiers()) || lookup.getReturnType() != videoInfo ||
                Modifier.isStatic(recordTalker.getModifiers()) || recordTalker.getReturnType() != String.class)
            throw new NoSuchMethodException("Payment video record signature");
        remove.setAccessible(true); lookup.setAccessible(true); recordTalker.setAccessible(true);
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
        if (field.getType() != expected || Modifier.isStatic(field.getModifiers()))
            throw new NoSuchFieldException("Payment video field signature");
        field.setAccessible(true);
        return field;
    }

    /** Existing payment consumers retain the asynchronous queue-acceptance contract. */
    public boolean send(String recipient, String path) throws Exception {
        HostEnvironment.requireWorker();
        if (nativeVideo != null) return nativeVideo.send(recipient, path, () -> true, null);
        synchronized (this) { activeCalls++; }
        try { return sendCurrent(recipient, path, () -> true, false, ignored -> { }); }
        finally { synchronized (this) { activeCalls--; } }
    }

    /**
     * Checked reply path: keep the calling worker until the single managed native completion exits,
     * then verify its new local video record on that same worker. True still denotes queue admission;
     * only completion(true) proves a new local message row for this recipient, never server delivery.
     */
    public boolean send(String recipient, String path, BooleanSupplier currentOperation,
                        Consumer<Boolean> completion) throws Exception {
        if (completion == null) throw new IllegalArgumentException("Payment video completion");
        if (nativeVideo != null) return nativeVideo.send(recipient, path, currentOperation, completion);
        AtomicBoolean delivered = new AtomicBoolean();
        Consumer<Boolean> once = success -> {
            if (delivered.compareAndSet(false, true)) {
                try { completion.accept(success); }
                catch (Throwable failure) { owner.reportCleanup(failure); }
            }
        };
        synchronized (this) { activeCalls++; }
        try {
            HostEnvironment.requireWorker();
            if (currentOperation == null) throw new IllegalArgumentException("Payment video operation guard");
            return sendCurrent(recipient, path, currentOperation, true, once);
        } finally {
            // Every synchronous validation/prepare/queue failure and native decline has exited here.
            once.accept(false);
            synchronized (this) { activeCalls--; }
        }
    }

    private boolean sendCurrent(String recipient, String path, BooleanSupplier currentOperation,
                                boolean checked, Consumer<Boolean> completion) throws Exception {
        if (!current(currentOperation) || recipient == null || recipient.isEmpty() || recipient.length() > 512 ||
                path == null || path.isEmpty() || path.length() > 4096) return false;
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
            if (!current(currentOperation)) return false;
            Object task = constructor.newInstance();
            context.set(task, application); duration.setInt(task, seconds);
            source.set(task, file.getAbsolutePath()); thumbnail.set(task, thumb.getAbsolutePath());
            talker.set(task, recipient); scene.setInt(task, 0);
            compress.setBoolean(task, false); remux.setBoolean(task, false);
            // m/p/s are object fields in 3180: retain their native null defaults.
            var budget = BUDGET;
            Record record = new Record(budget.reserve(owner.id(), 1), currentOperation, checked);
            synchronized (this) {
                if (closed || !owner.isActive()) { record.permit.close(); return false; }
                records.add(record);
            }
            boolean queued = false;
            try {
                Object result = HostReflection.invoke(prepare, task, (Object)new Object[0]);
                if (!(result instanceof String name) || name.isEmpty()) return false;
                // Native prepare returns a filename but does not insert that row. A collision must
                // never count as our send or become an e(name) rollback target.
                if (checked && HostReflection.invoke(lookup, null, name) != null) return false;
                record.name = name;
                if (!current(currentOperation)) return false;
                synchronized (this) {
                    if (closed || !owner.isActive()) return false;
                    record.busy = false;
                    queued = main.post(() -> finish(record, task, result));
                    if (!queued) record.busy = true;
                }
                if (queued && checked) awaitAndVerify(record, recipient, currentOperation, completion);
                return queued;
            } finally {
                if (!queued) {
                    rollback(record);
                    synchronized (this) { record.busy = false; record.failed = records.contains(record); }
                    if (record.failed) scheduleCleanup();
                }
            }
        } finally {
            if (thumb.exists() && !thumb.delete())
                owner.reportCleanup(new IllegalStateException("Payment video thumbnail cleanup failed"));
        }
    }

    private boolean current(BooleanSupplier guard) {
        synchronized (this) { if (closed) return false; }
        return owner.isActive() && guard.getAsBoolean();
    }

    private void awaitAndVerify(Record record, String recipient, BooleanSupplier currentOperation,
                                Consumer<Boolean> completion) {
        boolean interrupted = false;
        for (;;) {
            try { record.nativeFinished.await(); break; }
            catch (InterruptedException cancelled) { interrupted = true; }
        }
        boolean submitted = false;
        try {
            if (record.nativeAttempted) {
                // All database work stays on the admitted caller's worker, after onPostExecute
                // has actually left. Native d3.p's boolean is discarded by that void method.
                Object info = HostReflection.invoke(lookup, null, record.name);
                submitted = info != null && record.name.equals(recordFileName.get(info)) &&
                        recipient.equals(HostReflection.invoke(recordTalker, info)) && recordMessageId.getLong(info) > 0;
                // Native may have persisted the task even if its later UI/archive code threw.
                // A mismatched or unreadable row must not become our e(name) rollback target.
                release(record);
            }
            completion.accept(submitted && !interrupted && current(currentOperation));
        } catch (Throwable failure) {
            owner.reportCleanup(failure);
            if (record.nativeAttempted) release(record);
            completion.accept(false);
        } finally {
            if (interrupted) Thread.currentThread().interrupt();
        }
    }

    private void finish(Record record, Object task, Object result) {
        synchronized (this) {
            if (!records.contains(record) || record.settled.get()) return;
            record.busy = true;
            activeCallbacks++;
        }
        boolean attempted = false, returned = false;
        try {
            // A dismissed/replaced operation can never cross the actual native send entry.
            if (current(record.currentOperation)) {
                attempted = true;
                HostReflection.invoke(complete, task, result);
                returned = true;
            }
        } catch (Throwable failure) { owner.reportCleanup(failure); }
        finally {
            try { HostReflection.invoke(clearHandler, handler.get(task), (Object) null); }
            catch (Throwable failure) { owner.reportCleanup(failure); }
            if (record.checked && attempted) {
                // The caller's worker owns verification and final release from this point onward.
                record.settle(true);
            } else if (returned) {
                release(record);
                record.settle(true);
            } else {
                synchronized (this) { record.busy = false; record.failed = true; }
                scheduleCleanup();
            }
            synchronized (this) { activeCallbacks--; }
        }
    }

    private void release(Record record) {
        boolean removed;
        synchronized (this) { removed = records.remove(record); }
        if (removed) try { record.permit.close(); }
        catch (Exception failure) { owner.reportCleanup(failure); }
    }

    private void rollback(Record record) {
        try {
            if (record.name != null) HostReflection.invoke(remove, null, record.name);
            release(record);
        } catch (Exception failure) { owner.reportCleanup(failure); }
    }

    private void scheduleCleanup() {
        java.util.List<Record> rejected = java.util.List.of();
        RuntimeException enqueueFailure = null;
        synchronized (this) {
            if (cleanupQueued) { cleanupRequested = true; return; }
            if (records.stream().noneMatch(record -> !record.busy && (closed || record.failed))) return;
            cleanupQueued = true;
            try {
                com.nice.mm.core.lifecycle.TaskOwner next = CLEANUP.open(cleanupId, 1, owner::reportCleanup);
                cleanupOwner = next;
                next.submit(() -> {
                    java.util.List<Record> snapshot = new java.util.ArrayList<>();
                    synchronized (this) {
                        cleanupRequested = false;
                        for (Record record : records) if (!record.busy && (closed || record.failed)) {
                            record.busy = true;
                            snapshot.add(record);
                        }
                    }
                    for (Record record : snapshot) {
                        rollback(record);
                        synchronized (this) { record.busy = false; record.failed = records.contains(record); }
                        // Main close can remove its queued callback. The native phase is declined
                        // only after this preparation/rollback attempt has actually exited.
                        record.settle(false);
                    }
                }, () -> {
                    next.close();
                    boolean requested;
                    synchronized (this) { cleanupQueued = false; requested = cleanupRequested; }
                    // A later main callback may have failed while the worker rolled back its snapshot.
                    if (requested) scheduleCleanup();
                });
            } catch (RuntimeException failure) {
                cleanupQueued = false;
                if (cleanupOwner != null) cleanupOwner.close();
                enqueueFailure = failure;
                rejected = records.stream().filter(record -> !record.busy && (closed || record.failed)).toList();
            }
        }
        if (enqueueFailure != null) {
            owner.reportCleanup(enqueueFailure);
            rejected.forEach(record -> record.settle(false));
        }
    }

    @Override public synchronized boolean cleanupComplete() {
        if (nativeVideo != null) return nativeVideo.cleanupComplete();
        return records.isEmpty() && activeCalls == 0 && activeCallbacks == 0 && !cleanupQueued &&
                (cleanupOwner == null || cleanupOwner.size() == 0);
    }

    @Override public void close() {
        if (nativeVideo != null) { nativeVideo.close(); return; }
        synchronized (this) { closed = true; }
        main.close();
        scheduleCleanup();
    }
}
