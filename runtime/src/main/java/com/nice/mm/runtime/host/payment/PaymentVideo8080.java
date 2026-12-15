package com.nice.mm.runtime.host.payment;

import android.content.Context;
import android.graphics.Bitmap;
import android.media.MediaMetadataRetriever;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** 3220 native VideoSendElement -> SendVideoTask -> native sequence scope. */
final class PaymentVideo8080 implements DeferredCleanup {
    private static final SharedTasks CLEANUP = new SharedTasks(1, 8, 8);
    private static final AtomicLong IDS = new AtomicLong();
    private final String cleanupId = "video8080:" + IDS.incrementAndGet();
    private final FeatureContext owner;
    private final Context application;
    private final ResourceBudget budget;
    private final ClassLoader loader;
    private final Class<?> serviceKey, listenerType;
    private final Constructor<?> element, params;
    private final Method service, filename, create, dispatch, addListener, removeListener, cancel;
    private final Method code, idTalker, lookup, messageName;
    private final Field eventTask, eventState, eventId, messageId, storageSingleton, scopeAccount, scopeValue;
    private final Method account;
    private final Object scheduler, preparedState, finishState, cancelState;
    private final Set<Record> records = new HashSet<>();
    private boolean closed, cleanupQueued, cleanupRequested;
    private int activeCalls;
    private TaskOwner cleanupOwner;

    private static final class Record {
        final AutoCloseable permit;
        File thumbnail;
        String filename;
        final BooleanSupplier current;
        final CountDownLatch ready = new CountDownLatch(1);
        Object task, receiver, listener, identity;
        boolean terminal, completing, prepared, accepted, registered;
        boolean starting = true;
        Record(AutoCloseable permit, BooleanSupplier current) {
            this.permit = permit;
            this.current = current;
        }
    }

    PaymentVideo8080(FeatureContext owner, Context application, ClassLoader loader, ResourceBudget budget) throws Exception {
        this.owner = owner; this.application = application; this.loader = loader; this.budget = budget;
        Class<?> marker = type("kotlin.jvm.internal.j"), elementType = type("fj0.a3");
        element = elementType.getDeclaredConstructor(String.class, String.class, String.class, boolean.class,
                int.class, type("fj0.x2"), type("w41.l7"), int.class, marker);
        params = type("fj0.n3").getDeclaredConstructor(String.class, elementType, boolean.class, type("fj0.o3"));
        serviceKey = type("gj0.a2");
        service = type("fi5.n0").getDeclaredMethod("c", Class.class);
        filename = type("n71.a2").getDeclaredMethod("a", String.class);
        Class<?> serviceType = type("fj0.e3"), taskType = type("hr3.f0"), eventType = type("hr3.i0");
        listenerType = type("gj0.i1");
        create = serviceType.getDeclaredMethod("Oj", type("fj0.n3"));
        addListener = serviceType.getDeclaredMethod("Mj", listenerType);
        removeListener = serviceType.getDeclaredMethod("Rj", listenerType);
        listenerType.getDeclaredMethod("D6", eventType);
        dispatch = type("hr3.b0").getDeclaredMethod("d", taskType);
        scheduler = type("hr3.b0").getField("a").get(null);
        cancel = taskType.getDeclaredMethod("A");
        eventTask = field(eventType, "b", taskType);
        eventState = field(eventType, "a", type("hr3.k0"));
        eventId = field(eventType, "g", type("com.tencent.mm.plugin.msg.MsgIdTalker"));
        code = eventType.getDeclaredMethod("a");
        Class<?> idType = eventId.getType();
        messageId = field(idType, "d", long.class);
        idTalker = idType.getDeclaredMethod("a");
        storageSingleton = type("yx0.k0").getField("A1");
        lookup = type("yx0.j0").getDeclaredMethod("k", String.class, long.class);
        messageName = type("com.tencent.mm.storage.f9").getDeclaredMethod("z0");
        account = type("zp0.j1").getDeclaredMethod("b");
        scopeAccount = field(type("zp0.f"), "h", type("zp0.b"));
        scopeValue = field(type("zp0.b"), "e", type("com.tencent.mm.sdk.coroutines.LifecycleScope"));
        preparedState = type("hr3.k0").getField("e").get(null);
        finishState = type("hr3.k0").getField("n").get(null);
        cancelState = type("hr3.k0").getField("o").get(null);
        if (!listenerType.isInterface() || create.getReturnType() != taskType || code.getReturnType() != int.class
                || filename.getReturnType() != String.class || idTalker.getReturnType() != String.class
                || lookup.getReturnType() != messageName.getDeclaringClass())
            throw new NoSuchMethodException("Payment native video contract");
        element.setAccessible(true); params.setAccessible(true);
        for (Method method : new Method[]{service, filename, create, dispatch, addListener, removeListener,
                cancel, code, idTalker, lookup, messageName, account}) method.setAccessible(true);
    }

    private Class<?> type(String name) throws ClassNotFoundException { return Class.forName(name, false, loader); }
    private static Field field(Class<?> type, String name, Class<?> expected) throws Exception {
        Field field = type.getDeclaredField(name);
        if (field.getType() != expected || java.lang.reflect.Modifier.isStatic(field.getModifiers()))
            throw new NoSuchFieldException("Payment native video field");
        field.setAccessible(true); return field;
    }
    private boolean current(BooleanSupplier guard) {
        synchronized (this) { if (closed) return false; }
        return owner.isActive() && guard.getAsBoolean();
    }

    boolean send(String recipient, String path, BooleanSupplier guard, Consumer<Boolean> completion) throws Exception {
        HostEnvironment.requireWorker();
        if (guard == null) throw new IllegalArgumentException("Payment video operation guard");
        synchronized (this) { activeCalls++; }
        boolean success = false;
        Record record = null;
        try {
            if (!current(guard) || recipient == null || recipient.isEmpty() || recipient.length() > 512
                    || path == null || path.isEmpty() || path.length() > 4096) return false;
            File input = new File(path);
            if (!input.isFile() || !input.canRead() || input.length() <= 0 || input.length() > 100L * 1024 * 1024) return false;
            Object accountValue = HostReflection.invoke(account, null);
            if (accountValue == null || scopeAccount.get(accountValue) == null
                    || scopeValue.get(scopeAccount.get(accountValue)) == null) return false;
            Object receiver = HostReflection.invoke(service, null, serviceKey);
            if (!create.getDeclaringClass().isInstance(receiver) || !current(guard)) return false;
            // One reservation, one registration, even when setup fails partway through.
            synchronized (this) {
                if (closed) return false;
                record = new Record(budget.reserve(owner.id(), 1), guard);
                records.add(record);
            }
            record.thumbnail = File.createTempFile("nice_payment_video_", ".jpg", application.getCacheDir());
            int seconds = thumbnail(input, record.thumbnail);
            if (seconds <= 0 || !current(guard)) return false;
            String name = (String) HostReflection.invoke(filename, null, recipient);
            if (name == null || name.isEmpty() || name.length() > 512) return false;
            Object video = element.newInstance(name, input.getAbsolutePath(), record.thumbnail.getAbsolutePath(), false,
                    seconds, null, null, 0x60, null);
            // Native constructor defaults the cross parameters; thumbnail/raw/duration are explicit.
            Object request = params.newInstance(recipient, video, false, null);
            record.filename = name.startsWith("NS") ? name : "NS" + name;
            record.receiver = receiver;
            record.task = HostReflection.invoke(create, receiver, request);
            if (record.task == null || !current(guard)) return false;
            Record entered = record;
            record.listener = Proxy.newProxyInstance(loader, new Class<?>[]{listenerType}, (proxy, method, args) -> {
                if (method.getDeclaringClass() == Object.class) return switch (method.getName()) {
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    default -> "NiceVideoListener";
                };
                if (method.getName().equals("D6") && args != null && args.length == 1) event(entered, args[0]);
                return null;
            });
            if (!current(guard)) return false;
            record.registered = true; // An add that throws may already have installed the listener.
            HostReflection.invoke(addListener, receiver, record.listener);
            if (!current(guard)) return false;
            synchronized (this) {
                if (closed || !owner.isActive()) return false;
                record.accepted = true;
            }
            try {
                HostReflection.invoke(dispatch, scheduler, record.task);
            } catch (Exception failure) {
                stop(record); throw failure;
            } finally { finishSetup(record); }
            if (completion != null) {
                boolean interrupted = false;
                for (;;) try { record.ready.await(); break; }
                catch (InterruptedException cancelled) { interrupted = true; stop(record); }
                Object identity = record.identity;
                if (record.prepared && identity != null && !interrupted && current(guard)) {
                    long id = messageId.getLong(identity);
                    String target = (String) HostReflection.invoke(idTalker, identity);
                    if (id > 0 && recipient.equals(target)) {
                        Object row = HostReflection.invoke(lookup, storageSingleton.get(null), recipient, id);
                        success = row != null && record.filename.equals(HostReflection.invoke(messageName, row)) && current(guard);
                    }
                }
                if (interrupted) Thread.currentThread().interrupt();
            }
            return true;
        } finally {
            try {
                if (record != null && !record.accepted) finishSetup(record);
                if (completion != null) try { completion.accept(success); } catch (Throwable failure) { owner.reportCleanup(failure); }
            } finally { synchronized (this) { activeCalls--; } }
        }
    }

    private void finishSetup(Record record) {
        synchronized (this) {
            record.starting = false;
            if (!record.accepted) record.terminal = true;
            if (!record.terminal) return; // Otherwise a synchronous event already signalled exit.
        }
        cleanup();
    }

    private static int thumbnail(File input, File thumb) throws Exception {
        MediaMetadataRetriever retriever = new MediaMetadataRetriever();
        Bitmap bitmap = null;
        try {
            retriever.setDataSource(input.getAbsolutePath());
            long millis = Long.parseLong(retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION));
            if (millis <= 0 || millis > 600000) return 0;
            bitmap = retriever.getScaledFrameAtTime(0, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 320, 320);
            if (bitmap == null) return 0;
            try (FileOutputStream stream = new FileOutputStream(thumb)) {
                if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, stream)) return 0;
            }
            return (int) ((millis + 999) / 1000);
        } finally { if (bitmap != null) bitmap.recycle(); retriever.release(); }
    }

    private void event(Record record, Object event) {
        try {
            if (event == null || eventTask.get(event) != record.task) return;
            Object state = eventState.get(event);
            if (state == cancelState) return; // Cancellation is not native execution exit.
            if (state != preparedState && state != finishState) return;
            synchronized (this) {
                if (!records.contains(record) || !record.accepted || record.terminal || record.completing) return;
                // Claim once, but don't let a concurrent close or dispatch exit clean up yet.
                record.completing = true;
            }
            try {
                if (state == preparedState) {
                    record.identity = eventId.get(event);
                    record.prepared = ((Number) HostReflection.invoke(code, event)).intValue() == 0;
                }
                if (!current(record.current)) stop(record);
            } finally {
                record.ready.countDown();
                synchronized (this) { record.completing = false; record.terminal = true; }
                cleanup();
            }
        } catch (Throwable failure) { owner.reportCleanup(failure); }
    }

    private void stop(Record record) {
        try { if (record.task != null) HostReflection.invoke(cancel, record.task); }
        catch (Throwable failure) { owner.reportCleanup(failure); }
        record.ready.countDown();
    }

    private void cleanup() {
        RuntimeException enqueueFailure;
        synchronized (this) {
            if (cleanupQueued) { cleanupRequested = true; return; }
            if (records.stream().noneMatch(r -> r.terminal && !r.starting)) return;
            cleanupQueued = true;
            try {
                TaskOwner next = CLEANUP.open(cleanupId, 1, owner::reportCleanup);
                cleanupOwner = next;
                next.submit(() -> {
                    Record[] snapshot;
                    synchronized (this) {
                        cleanupRequested = false;
                        snapshot = records.stream().filter(r -> r.terminal && !r.starting).toArray(Record[]::new);
                    }
                    for (Record record : snapshot) try {
                        if (record.registered) {
                            HostReflection.invoke(removeListener, record.receiver, record.listener);
                            record.registered = false;
                        }
                        if (record.thumbnail != null && record.thumbnail.exists() && !record.thumbnail.delete())
                            throw new IllegalStateException("Payment video thumbnail cleanup failed");
                        record.permit.close();
                        synchronized (this) { records.remove(record); }
                        record.ready.countDown();
                    } catch (Throwable failure) { owner.reportCleanup(failure); }
                }, () -> {
                    next.close();
                    boolean requested;
                    synchronized (this) { cleanupQueued = false; requested = cleanupRequested; }
                    // Only a new signal after the snapshot warrants another pass, never failure alone.
                    if (requested) cleanup();
                });
                return;
            } catch (RuntimeException failure) {
                cleanupQueued = false;
                if (cleanupOwner != null) cleanupOwner.close();
                enqueueFailure = failure;
            }
        }
        owner.reportCleanup(enqueueFailure);
    }

    @Override public synchronized boolean cleanupComplete() {
        return activeCalls == 0 && records.isEmpty() && !cleanupQueued && (cleanupOwner == null || cleanupOwner.size() == 0);
    }
    @Override public void close() {
        Record[] snapshot;
        synchronized (this) {
            closed = true;
            snapshot = records.stream().filter(r -> r.accepted).toArray(Record[]::new);
        }
        for (Record record : snapshot) stop(record);
        cleanup();
    }
}
