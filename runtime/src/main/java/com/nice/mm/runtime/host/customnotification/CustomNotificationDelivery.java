package com.nice.mm.runtime.host.customnotification;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.RemoteInput;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.graphics.Bitmap;
import android.os.Build;
import android.os.Bundle;
import com.nice.mm.core.feature.CustomNotificationSettings.Rule;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.SharedTasks;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

/** Notification-specific publication/rollback. Binder work and cancellation never run in the notify hook. */
final class CustomNotificationDelivery implements DeferredCleanup {
    static final String TAG = "Nice.custom_notification";
    static final String MARKER = "nice.custom_notification";
    static final String TALKER = "nice.custom_notification.talker";
    static final String TOKEN = "nice.custom_notification.token";
    static final String ACTION_REPLY = "com.nice.mm.CUSTOM_NOTIFICATION_REPLY";
    static final String ACTION_READ = "com.nice.mm.CUSTOM_NOTIFICATION_READ";
    static final String REMOTE_INPUT = "nice.custom_notification.reply";
    private static final ResourceBudget NOTICES = new ResourceBudget(Map.of("custom_notification", 64L));
    private static final SharedTasks CLEANUP = new SharedTasks(1, Map.of("custom_notification", 1L));
    private static final AtomicInteger IDS = new AtomicInteger(0x4a000000);
    private static final int MAX_TEXT_CHARS = 512 * 1024;
    private final FeatureContext feature;
    private final Context host;
    private final NotificationManager manager;
    private final CustomNotificationAccount account;
    private final CustomNotificationMainQueue main;
    private final CustomNotificationSounds sounds;
    private final List<Entry> entries = new ArrayList<>(64);
    private final Object publication = new Object();
    private static final java.util.regex.Pattern UNREAD_PREFIX = java.util.regex.Pattern.compile("^\\[\\d+条].*", java.util.regex.Pattern.DOTALL);
    private boolean closed, cleanupQueued, cleanupRequested;
    private int textChars, reservedChars;
    record Payload(String title, String text, long when, long localId, long serverId, int unread,
                   PendingIntent nativeIntent) { }
    static final class Entry {
        final String talker;
        final int id;
        final AutoCloseable permit;
        final ArrayDeque<String> lines = new ArrayDeque<>(7);
        final List<PendingIntent> intents = new ArrayList<>(6);
        String token = "";
        long localId, serverId;
        int users, unread;
        boolean published, retiring, cleaning, released, replyBusy, actionConsumed;
        Rule rule;
        Entry(String talker, AutoCloseable permit) { this.talker = talker; this.permit = permit; id = IDS.incrementAndGet(); }
    }
    record Action(Entry entry, String token, Rule rule, long localId, long serverId) { }
    static final class Ticket {
        final Entry entry;
        final int characters;
        boolean finished, publicationAttempted;
        Ticket(Entry entry, int characters) { this.entry = entry; this.characters = characters; }
    }
    CustomNotificationDelivery(FeatureContext feature, Context host, CustomNotificationAccount account,
                               CustomNotificationMainQueue main, CustomNotificationSounds sounds) throws Exception {
        this.feature = feature; this.host = host; this.account = account; this.main = main; this.sounds = sounds;
        manager = (NotificationManager) host.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) throw new IllegalStateException("Notification service unavailable");
        feature.own(this);
    }
    /** In-memory admission happens before native short-circuit. No system service calls here. */
    synchronized Ticket reserve(Rule rule, int characters) {
        if (closed || !feature.isActive() || characters < 0 || characters > 32768
                || textChars + reservedChars + characters > MAX_TEXT_CHARS) return null;
        Entry entry = null;
        if (rule.mergeByTalker()) for (Entry candidate : entries)
            if (!candidate.retiring && !candidate.cleaning && candidate.talker.equals(rule.talker())) { entry = candidate; break; }
        if (entry != null && entry.intents.size() > 3) return null;
        if (entry == null) {
            if (entries.size() == 64) return null;
            try { entry = new Entry(rule.talker(), NOTICES.reserve(feature.id(), 1)); }
            catch (java.util.concurrent.RejectedExecutionException full) { feature.report(full); return null; }
            entries.add(entry);
        }
        entry.users++;
        reservedChars += characters;
        return new Ticket(entry, characters);
    }
    boolean publish(Ticket ticket, Rule rule, Payload payload, Bitmap avatar) throws Exception {
        synchronized (publication) { return publishSerial(ticket, rule, payload, avatar); }
    }
    private boolean publishSerial(Ticket ticket, Rule rule, Payload payload, Bitmap avatar) throws Exception {
        account.verify();
        Entry entry = ticket.entry;
        List<PendingIntent> previous;
        synchronized (this) {
            if (closed || entry.retiring || entry.released || !feature.isActive() || entry.intents.size() > 3) return false;
            previous = new ArrayList<>(entry.intents);
        }
        if (payload.title().length() > 4096 || payload.text().length() > ticket.characters)
            throw new IllegalArgumentException("Notification payload capacity");
        reapDismissed(entry);
        String channel = "Nice_custom_notification_v" + (rule.vibrate() ? "1" : "0");
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationChannel configured = new NotificationChannel(channel, "Nice 自定义通知", NotificationManager.IMPORTANCE_HIGH);
            configured.setSound(null, null); configured.enableVibration(rule.vibrate());
            configured.setVibrationPattern(rule.vibrate() ? new long[]{0, 250, 250, 250} : new long[]{0});
            manager.createNotificationChannel(configured);
        }
        String token = UUID.randomUUID().toString();
        List<PendingIntent> created = new ArrayList<>(3);
        boolean keep = false;
        try {
            Notification.Builder builder = Build.VERSION.SDK_INT >= 26
                    ? new Notification.Builder(host, channel) : new Notification.Builder(host);
            int unread;
            List<String> lines;
            synchronized (this) {
                int incoming = payload.unread();
                if (incoming <= 0) {
                    incoming = 1;
                    for (Entry visible : entries) if (visible.published && !visible.retiring && visible.talker.equals(entry.talker)) incoming++;
                }
                unread = rule.mergeByTalker() ? Math.max(incoming, entry.unread + 1) : incoming;
                ArrayDeque<String> next = new ArrayDeque<>(entry.lines);
                if (!rule.mergeByTalker()) next.clear();
                if (next.size() == 7) next.removeFirst();
                next.addLast(payload.text()); lines = List.copyOf(next);
            }
            PendingIntent content = payload.nativeIntent();
            if (content == null) { content = contentIntent(entry); created.add(content); }
            String display = unread > 1 && !UNREAD_PREFIX.matcher(payload.text()).matches()
                    ? "[" + unread + "条]" + payload.text() : payload.text();
            builder.setSmallIcon(host.getApplicationInfo().icon == 0 ? android.R.drawable.stat_notify_chat : host.getApplicationInfo().icon)
                    .setContentTitle(payload.title()).setContentText(display).setTicker(display).setNumber(unread)
                    .setWhen(normalizeTime(payload.when())).setShowWhen(true).setUsesChronometer(false).setAutoCancel(true)
                    .setOnlyAlertOnce(false).setCategory(Notification.CATEGORY_MESSAGE).setPriority(Notification.PRIORITY_HIGH)
                    .setContentIntent(content);
            Bundle extras = new Bundle();
            extras.putBoolean(MARKER, true); extras.putString(TALKER, rule.talker()); extras.putString(TOKEN, token);
            if (rule.mergeByTalker()) extras.putCharSequenceArray(Notification.EXTRA_TEXT_LINES, lines.toArray(new CharSequence[0]));
            builder.setExtras(extras);
            if (rule.mergeByTalker() && lines.size() > 1) {
                Notification.InboxStyle style = new Notification.InboxStyle().setBigContentTitle(payload.title())
                        .setSummaryText(unread + "条新消息");
                for (String line : lines) style.addLine(line);
                builder.setStyle(style);
            }
            if (avatar != null) builder.setLargeIcon(avatar);
            if (Build.VERSION.SDK_INT < 26 && rule.vibrate()) {
                builder.setDefaults(Notification.DEFAULT_VIBRATE).setVibrate(new long[]{0, 250, 250, 250});
            }
            if (rule.markRead()) builder.addAction(action(entry, token, false, created));
            if (rule.quickReply()) builder.addAction(action(entry, token, true, created));
            account.verify();
            synchronized (this) {
                if (closed || !feature.isActive() || entry.retiring) return false;
                if (entry.intents.size() + created.size() > 6) throw new IllegalStateException("Notification intent capacity");
                entry.intents.addAll(created);
                // The platform can expose the replacement before notify returns. Revoke the old
                // action before crossing Binder, so its queued/native-preparation work cannot start.
                entry.token = "";
                ticket.publicationAttempted = true;
                entry.published = true; // Binder may commit before reporting failure.
            }
            manager.notify(TAG, entry.id, builder.build());
            account.verify();
            synchronized (this) {
                if (closed || !feature.isActive()) return false;
                for (String line : entry.lines) textChars -= line.length();
                entry.lines.clear(); entry.lines.addAll(lines);
                for (String line : lines) textChars += line.length();
                entry.token = token; entry.actionConsumed = false; entry.localId = payload.localId(); entry.serverId = payload.serverId();
                entry.rule = rule; entry.unread = unread;
            }
            cancelSupersededIntents(entry, created);
            keep = true;
            if (rule.mergeByTalker()) cancelOthers(entry);
            if (rule.sound()) sounds.play(rule.ringtone());
            return true;
        } finally {
            if (!keep) {
                synchronized (this) {
                    for (PendingIntent intent : created) if (!entry.intents.contains(intent)) entry.intents.add(intent);
                    if (ticket.publicationAttempted || !entry.published) entry.retiring = true;
                }
                if (!ticket.publicationAttempted) cancelSupersededIntents(entry, previous);
            }
        }
    }
    void finish(Ticket ticket, boolean keep) {
        boolean cleanup;
        synchronized (this) {
            if (ticket.finished) return;
            ticket.finished = true; reservedChars -= ticket.characters;
            ticket.entry.users--;
            if (!keep && ticket.publicationAttempted || !ticket.entry.published && ticket.entry.users == 0)
                ticket.entry.retiring = true;
            cleanup = closed || ticket.entry.retiring;
        }
        if (cleanup) requestCleanup();
    }
    private PendingIntent contentIntent(Entry entry) {
        Intent home = new Intent().setComponent(new ComponentName(host.getPackageName(), "com.tencent.mm.ui.LauncherUI"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        Intent chat = new Intent().setComponent(new ComponentName(host.getPackageName(), "com.tencent.mm.ui.chatting.ChattingUI"))
                .putExtra("Chat_User", entry.talker).putExtra("Chat_Mode", 1).putExtra("finish_direct", true)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivities(host, IDS.incrementAndGet(), new Intent[]{home, chat},
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }
    private Notification.Action action(Entry entry, String token, boolean reply, List<PendingIntent> created) {
        Intent intent = new Intent(reply ? ACTION_REPLY : ACTION_READ).setPackage(host.getPackageName())
                .putExtra(TALKER, entry.talker).putExtra("id", entry.id).putExtra(TOKEN, token);
        int flags = PendingIntent.FLAG_UPDATE_CURRENT | (reply && Build.VERSION.SDK_INT >= 31
                ? PendingIntent.FLAG_MUTABLE : reply ? 0 : PendingIntent.FLAG_IMMUTABLE);
        PendingIntent pending = PendingIntent.getBroadcast(host, IDS.incrementAndGet(), intent, flags);
        created.add(pending);
        Notification.Action.Builder builder = new Notification.Action.Builder(reply ? android.R.drawable.ic_menu_send
                : android.R.drawable.ic_menu_view, reply ? "快捷回复" : "已读", pending);
        if (reply) {
            builder.addRemoteInput(new RemoteInput.Builder(REMOTE_INPUT).setLabel("输入回复内容...").setAllowFreeFormInput(true).build());
            if (Build.VERSION.SDK_INT >= 24) builder.setAllowGeneratedReplies(true);
            if (Build.VERSION.SDK_INT >= 28) builder.setSemanticAction(Notification.Action.SEMANTIC_ACTION_REPLY);
        }
        return builder.build();
    }
    synchronized Action claimAction(int id, String talker, String token, boolean reply) {
        if (closed || !feature.isActive() || token == null || token.isEmpty()) return null;
        for (Entry entry : entries) if (entry.id == id && entry.talker.equals(talker) && entry.token.equals(token)
                && entry.published && !entry.retiring && entry.rule != null && !entry.replyBusy && !entry.actionConsumed
                && (reply ? entry.rule.quickReply() : entry.rule.markRead())) {
            entry.replyBusy = true; entry.users++;
            return new Action(entry, token, entry.rule, entry.localId, entry.serverId);
        }
        return null;
    }
    synchronized boolean currentAction(Action action) {
        Entry entry = action.entry();
        return !closed && feature.isActive() && !entry.retiring && !entry.released && entry.published
                && entry.replyBusy && entry.token.equals(action.token());
    }
    void cancelActionTalker(Action action) {
        synchronized (this) {
            if (!currentAction(action)) return;
            for (Entry entry : entries) if (entry.talker.equals(action.entry().talker)) entry.retiring = true;
        }
        requestCleanup();
    }
    void finishAction(Entry entry) {
        synchronized (this) {
            entry.replyBusy = false;
            entry.users--;
            if (!closed && !entry.retiring) return;
        }
        requestCleanup();
    }
    void completeReply(Action action, String reply, boolean sent) throws Exception {
        synchronized (publication) { completeReplySerial(action, reply, sent); }
    }
    private void completeReplySerial(Action action, String reply, boolean sent) throws Exception {
        Entry entry = action.entry();
        String token = action.token();
        try {
            account.verify();
            synchronized (this) {
                if (!currentAction(action)) return;
                // A successful send is final even if its acknowledgement fails or is clicked twice.
                // The next actual message replaces the token and grants fresh actions.
                if (sent) entry.actionConsumed = true;
            }
            Notification current = null;
            for (var status : manager.getActiveNotifications()) if (TAG.equals(status.getTag()) && status.getId() == entry.id)
                current = status.getNotification();
            if (current == null || current.extras == null || !token.equals(current.extras.getString(TOKEN))) {
                if (sent) retireAction(action);
                return;
            }
            if (Build.VERSION.SDK_INT < 24) { if (sent) retireAction(action); return; }
            Notification.Builder builder = Notification.Builder.recoverBuilder(host, current).setOnlyAlertOnce(true)
                    .setContentText(sent ? "已回复：" + reply : "发送失败，请重试");
            if (sent) builder.setRemoteInputHistory(new CharSequence[]{reply});
            account.verify();
            if (!currentAction(action)) return;
            manager.notify(TAG, entry.id, builder.build());
            if (sent && !main.post("reply-complete:" + entry.id, 1200, () -> {
                // Timer only marks local metadata; a dedicated worker performs Binder cancellation.
                synchronized (CustomNotificationDelivery.this) {
                    if (entry.token.equals(token)) entry.retiring = true;
                }
                requestCleanup();
            })) retireAction(action);
        } catch (Exception failure) {
            // Match the source failure chain: an already-sent reply must not leave a resend action
            // behind when recoverBuilder/active query/notify fails. Never replay the native send.
            if (sent) retireAction(action);
            throw failure;
        }
    }
    private void retireAction(Action action) {
        synchronized (this) {
            if (!currentAction(action)) return;
            action.entry().retiring = true;
        }
        requestCleanup();
    }
    void cancelTalker(String talker) {
        synchronized (this) { for (Entry entry : entries) if (entry.talker.equals(talker)) entry.retiring = true; }
        requestCleanup();
    }
    private void cancelOthers(Entry keep) {
        synchronized (this) { for (Entry entry : entries) if (entry != keep && entry.talker.equals(keep.talker)) entry.retiring = true; }
        requestCleanup();
    }
    private void cancelSupersededIntents(Entry entry, List<PendingIntent> keep) {
        List<PendingIntent> old;
        synchronized (this) { old = new ArrayList<>(entry.intents); old.removeAll(keep); }
        for (PendingIntent intent : old) try {
            intent.cancel(); synchronized (this) { entry.intents.remove(intent); }
        } catch (Throwable failure) { feature.report(failure); }
    }
    private void reapDismissed(Entry busy) {
        List<Entry> candidates = new ArrayList<>();
        synchronized (this) {
            for (Entry entry : entries) if (entry.published && !entry.cleaning
                    && (entry == busy || entry.users == 0)) candidates.add(entry);
        }
        if (candidates.isEmpty()) return;
        try {
            java.util.Set<Integer> visible = new java.util.HashSet<>();
            for (var status : manager.getActiveNotifications()) if (TAG.equals(status.getTag())) visible.add(status.getId());
            synchronized (this) {
                for (Entry entry : candidates) if (!entry.cleaning && !visible.contains(entry.id)) {
                    if (entry == busy) {
                        // Source merging reads active OS notifications. A swiped/clicked notice
                        // must not resurrect its unread count/history merely because its ID is reused.
                        for (String line : entry.lines) textChars -= line.length();
                        entry.lines.clear(); entry.unread = 0; entry.token = ""; entry.published = false;
                    } else if (entry.users == 0) entry.retiring = true;
                }
            }
            requestCleanup();
        } catch (RuntimeException failure) { feature.report(failure); }
    }
    private void requestCleanup() {
        synchronized (this) {
            if (entries.stream().noneMatch(e -> e.users == 0 && !e.cleaning && (closed || e.retiring))) return;
            if (cleanupQueued) { cleanupRequested = true; return; }
            cleanupQueued = true;
        }
        try {
            TaskOwner owner = CLEANUP.open(feature.id(), 1, feature::report);
            try {
                owner.submit(this::cleanupWorker, () -> {
                    owner.close();
                    boolean more;
                    synchronized (this) { cleanupQueued = false; more = cleanupRequested; }
                    if (more) requestCleanup();
                });
            } catch (RuntimeException rejected) {
                owner.close();
                throw rejected;
            }
        } catch (RuntimeException failure) { synchronized (this) { cleanupQueued = false; } feature.report(failure); }
    }
    private void cleanupWorker() {
        List<Entry> snapshot = new ArrayList<>();
        synchronized (this) {
            // A later action can become idle while Binder is cancelling this batch. Only
            // a new request should schedule another pass, after the single task slot exits.
            cleanupRequested = false;
            for (Entry entry : entries) if (entry.users == 0 && !entry.cleaning && (closed || entry.retiring)) {
                entry.cleaning = true; snapshot.add(entry);
            }
        }
        for (Entry entry : snapshot) {
            boolean success = true;
            if (entry.published) try { manager.cancel(TAG, entry.id); entry.published = false; }
            catch (Throwable failure) { success = false; feature.report(failure); }
            cancelSupersededIntents(entry, List.of());
            synchronized (this) {
                entry.cleaning = false;
                if (success && entry.intents.isEmpty()) {
                    for (String line : entry.lines) textChars -= line.length();
                    entry.lines.clear(); entries.remove(entry); entry.released = true;
                    try { entry.permit.close(); } catch (Exception failure) { feature.report(failure); }
                }
            }
        }
    }
    static long normalizeTime(long value) { return value <= 0 ? System.currentTimeMillis() : value < 100_000_000_000L ? value * 1000 : value; }
    public void close() { synchronized (this) { closed = true; } requestCleanup(); }
    public synchronized boolean cleanupComplete() { return entries.isEmpty() && !cleanupQueued; }
}
