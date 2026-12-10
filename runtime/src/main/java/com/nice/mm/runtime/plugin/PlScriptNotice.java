package com.nice.mm.runtime.plugin;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

/** No chat identity, and no dependency on any other notification feature or setting. */
final class PlScriptNotice {
    private static final String CHANNEL = "Nice_script_plugin_notice";
    private static final int SLOTS = 8;
    private static final AtomicInteger IDS = new AtomicInteger(
            java.util.concurrent.ThreadLocalRandom.current().nextInt(1 << 24));
    // Four script slots (including retiring owners); at most one cleanup job per owner.
    private static final SharedTasks CLEANUP = new SharedTasks(1, 4, 4);
    private final PluginOwner owner;
    private final String tag;
    private final List<Ticket> entries = new ArrayList<>(SLOTS);
    private boolean closed, cleanupQueued, channelReady;

    private static final class Ticket {
        final NotificationManager manager;
        final int id = 0x6e000000 | (IDS.incrementAndGet() & 0xffffff);
        boolean busy = true; // Claim before entering platform code. Busy entry owns its rollback.
        boolean attempted;
        PendingIntent pending;
        Ticket(NotificationManager manager) { this.manager = manager; }
    }

    PlScriptNotice(PluginOwner owner) {
        this.owner = owner;
        tag = "Nice.Script." + owner.id;
    }

    @SuppressWarnings("deprecation") // Match the source notification's ticker/priority/defaults as well as its channel.
    void publish(String title, String body) {
        if (!owner.active()) return;
        owner.requireEnteredWorker();
        var app = owner.application;
        NotificationManager manager = (NotificationManager) app.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) return;
        Ticket ticket = reserve(manager);
        if (ticket == null) return;
        boolean keep = false;
        try {
            if (!channelReady) {
                manager.createNotificationChannel(new NotificationChannel(CHANNEL, "Nice 脚本通知", NotificationManager.IMPORTANCE_HIGH));
                channelReady = true;
            }
            Intent launcher = new Intent().setClassName(app.getPackageName(), "com.tencent.mm.ui.LauncherUI")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
            ticket.pending = PendingIntent.getActivities(app, ticket.id, new Intent[]{launcher},
                    PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
            int icon = app.getApplicationInfo().icon;
            Notification notification = new Notification.Builder(app, CHANNEL)
                    .setSmallIcon(icon == 0 ? android.R.drawable.ic_dialog_info : icon)
                    .setContentTitle(title).setContentText(body).setTicker(body)
                    .setWhen(System.currentTimeMillis()).setShowWhen(true).setAutoCancel(true)
                    .setPriority(Notification.PRIORITY_HIGH).setDefaults(Notification.DEFAULT_ALL)
                    .setContentIntent(ticket.pending).build();
            if (!owner.active()) return;
            ticket.attempted = true; // Binder can post the notice and still report failure.
            manager.notify(tag, ticket.id, notification);
            keep = true;
        } catch (RuntimeException failure) { report("PL notification publish failed"); }
        finally { finish(ticket, keep); }
    }

    private Ticket reserve(NotificationManager manager) {
        Ticket oldest = null;
        synchronized (this) {
            if (closed || !owner.active()) return null;
            if (entries.size() == SLOTS) {
                oldest = entries.get(0);
                if (oldest.busy) return null;
                oldest.busy = true;
            }
        }
        if (oldest != null) release(oldest);
        synchronized (this) {
            if (closed || !owner.active() || entries.size() == SLOTS) return null;
            Ticket ticket = new Ticket(manager);
            entries.add(ticket);
            return ticket;
        }
    }

    private void finish(Ticket ticket, boolean keep) {
        synchronized (this) {
            if (keep && !closed && owner.active()) { ticket.busy = false; return; }
        }
        release(ticket);
    }

    private void release(Ticket ticket) {
        try {
            if (ticket.attempted) try {
                ticket.manager.cancel(tag, ticket.id);
                ticket.attempted = false;
            } catch (RuntimeException failure) { report("PL notification cancellation failed"); }
            if (ticket.pending != null) try {
                ticket.pending.cancel();
                ticket.pending = null;
            } catch (RuntimeException failure) { report("PL notification intent cancellation failed"); }
        } finally {
            synchronized (this) {
                ticket.busy = false;
                if (!ticket.attempted && ticket.pending == null) entries.remove(ticket);
            }
        }
    }

    void close() {
        synchronized (this) {
            closed = true;
            if (cleanupQueued || entries.stream().noneMatch(entry -> !entry.busy)) return;
            cleanupQueued = true;
            TaskOwner cleanup = null;
            try {
                // An idle SharedTasks slot can outlive this generation; don't capture it strongly in its reporter.
                var reporter = new java.lang.ref.WeakReference<>(owner);
                cleanup = CLEANUP.open(owner.id, 1, failure -> {
                    PluginOwner current = reporter.get();
                    if (current != null) current.feature.report(new IllegalStateException("PL notification cleanup failed"));
                });
                TaskOwner admitted = cleanup;
                cleanup.submit(this::drainCleanup, () -> cleanupExited(admitted));
                return;
            } catch (RuntimeException rejected) {
                cleanupQueued = false;
                if (cleanup != null) cleanup.close();
            }
        }
        report("PL notification cleanup unavailable");
    }

    private void drainCleanup() {
        List<Ticket> snapshot;
        synchronized (this) { snapshot = List.copyOf(entries); }
        for (Ticket ticket : snapshot) {
            synchronized (this) {
                if (ticket.busy || !entries.contains(ticket)) continue;
                ticket.busy = true;
            }
            release(ticket);
        }
    }

    private void cleanupExited(TaskOwner cleanup) {
        // TaskOwner calls this after the actual body has exited and released its accounting.
        cleanup.close();
        synchronized (this) { cleanupQueued = false; }
        owner.cleanupChanged();
    }

    synchronized boolean complete() { return entries.isEmpty() && !cleanupQueued; }

    private void report(String message) { owner.feature.report(new IllegalStateException(message)); }
}
