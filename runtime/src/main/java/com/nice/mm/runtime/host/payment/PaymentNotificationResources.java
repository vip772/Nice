package com.nice.mm.runtime.host.payment;

import android.app.Notification;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Looper;
import android.service.notification.StatusBarNotification;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

/** Worker-only platform operations. In-flight publication owns rollback after close.
 * Failed cancellation retains its reservation; explicit close retries without polling.
 */
public final class PaymentNotificationResources implements com.nice.mm.core.lifecycle.DeferredCleanup {
    private final String tag;
    private static final ResourceBudget BUDGET = new ResourceBudget(32, 16, 8);
    private static final SharedTasks CLEANUP = new SharedTasks(1, 8, 8);
    private static final AtomicInteger IDS = new AtomicInteger();
    private final FeatureContext context;
    private final List<Entry> entries = new ArrayList<>(16);
    private final String cleanupId = "notification:" + IDS.incrementAndGet();
    private boolean closed;
    private boolean cleanupQueued;
    private TaskOwner cleanupOwner;

    public static final class Entry {
        private final NotificationManager manager;
        private final AutoCloseable permit;
        private final int id;
        private PendingIntent intent;
        private boolean busy = true;
        private boolean published;
        private boolean released;
        private Entry(NotificationManager manager, AutoCloseable permit) {
            this.manager = manager; this.permit = permit;
            id = IDS.incrementAndGet();
        }
    }
    public PaymentNotificationResources(FeatureContext context) throws Exception {
        this.context = context;
        this.tag = "Nice." + context.id();
        context.own(this);
    }
    private static void requireWorker() {
        if (Looper.myLooper() == Looper.getMainLooper())
            throw new IllegalStateException("Payment notifications require worker thread");
    }
    public Entry begin(NotificationManager manager) {
        requireWorker();
        synchronized (this) { if (closed || !context.isActive()) return null; }
        reapDismissed(manager);
        synchronized (this) {
            if (closed || !context.isActive()) return null;
            Entry entry = new Entry(manager, BUDGET.reserve(context.id(), 1));
            entries.add(entry);
            return entry;
        }
    }
    public PendingIntent contentIntent(Entry entry, Context host, Intent[] intents) {
        requireWorker();
        if (intents == null || intents.length == 0) return null;
        // Unique request codes prevent unrelated chats or enable generations sharing mutable extras.
        entry.intent = PendingIntent.getActivities(host, entry.id, intents,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
        return entry.intent;
    }
    public boolean publish(Entry entry, Notification notification) {
        requireWorker();
        synchronized (this) { if (closed || !context.isActive()) return false; }
        // Mark before Binder: notify can commit and then throw.
        entry.published = true;
        entry.manager.notify(tag, entry.id, notification);
        synchronized (this) { return !closed && context.isActive(); }
    }
    public void finish(Entry entry, boolean keep) {
        requireWorker();
        boolean cleanup;
        synchronized (this) {
            cleanup = !keep || closed || !context.isActive();
            if (!cleanup) { entry.busy = false; return; }
        }
        cleanup(entry);
        synchronized (this) { entry.busy = false; }
    }
    private void cleanup(Entry entry) {
        boolean success = true;
        if (entry.published) {
            try { entry.manager.cancel(tag, entry.id); entry.published = false; }
            catch (Throwable failure) { success = false; report(); }
        }
        if (entry.intent != null) {
            try { entry.intent.cancel(); entry.intent = null; }
            catch (Throwable failure) { success = false; report(); }
        }
        if (success) {
            synchronized (this) {
                if (entry.released) return;
                entry.released = true;
                entries.remove(entry);
            }
            try { entry.permit.close(); } catch (Exception failure) { report(); }
        }
    }
    private void reapDismissed(NotificationManager manager) {
        // Claim only entries which were idle before the platform snapshot. A publication
        // finishing during getActiveNotifications must never be reaped using an older snapshot.
        List<Entry> candidates = new ArrayList<>();
        synchronized (this) {
            if (closed || !context.isActive()) return;
            for (Entry entry : entries) if (!entry.busy && entry.manager == manager) {
                entry.busy = true;
                candidates.add(entry);
            }
        }
        if (candidates.isEmpty()) return;
        Set<Integer> active = new HashSet<>();
        boolean queried = false;
        try {
            for (StatusBarNotification notice : manager.getActiveNotifications())
                if (tag.equals(notice.getTag())) active.add(notice.getId());
            queried = true;
        } catch (RuntimeException failure) { report(); }
        for (Entry entry : candidates) {
            boolean remove;
            synchronized (this) {
                remove = closed || !context.isActive() || (queried && !active.contains(entry.id));
                if (!remove) entry.busy = false;
            }
            if (remove) {
                cleanup(entry);
                synchronized (this) { entry.busy = false; }
            }
        }
    }
    @Override public synchronized boolean cleanupComplete() { return entries.isEmpty(); }
    @Override public void close() {
        synchronized (this) {
            closed = true;
            if (cleanupQueued || entries.stream().noneMatch(entry -> !entry.busy)) return;
            cleanupQueued = true;
        }
        try {
            synchronized (this) {
                if (cleanupOwner == null || cleanupOwner.isClosed())
                    cleanupOwner = CLEANUP.open(cleanupId, 1, failure -> report());
                cleanupOwner.submit(this::cleanupWorker);
            }
        } catch (RuntimeException failure) {
            synchronized (this) { cleanupQueued = false; }
            report();
        }
    }
    private void cleanupWorker() {
        List<Entry> snapshot = new ArrayList<>();
        synchronized (this) {
            for (Entry entry : entries) if (!entry.busy) {
                entry.busy = true;
                snapshot.add(entry);
            }
        }
        try {
            for (Entry entry : snapshot) {
                cleanup(entry);
                synchronized (this) { entry.busy = false; }
            }
        } finally {
            synchronized (this) {
                cleanupQueued = false;
                cleanupOwner.close();
            }
        }
    }
    private void report() {
        context.report(new IllegalStateException("Payment notification cleanup failed"));
    }
}
