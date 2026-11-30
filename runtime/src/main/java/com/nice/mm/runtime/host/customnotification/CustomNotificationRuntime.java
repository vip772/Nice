package com.nice.mm.runtime.host.customnotification;

import android.app.Activity;
import android.app.Application;
import android.app.Notification;
import android.app.RemoteInput;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.Looper;
import android.os.SystemClock;
import com.nice.mm.core.feature.CustomNotificationSettings.Rule;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.quickread.NotificationReadAccess;
import java.lang.ref.WeakReference;
import java.lang.reflect.Method;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Future;

/** One notification generation. Main-thread native hooks copy metadata and perform bounded memory admission only. */
public final class CustomNotificationRuntime implements DeferredCleanup {
    private static final int MAX_PENDING = 64, MAX_CHARS = 256 * 1024, MAX_RECORDS = 256;
    private static final long NATIVE_WAIT = 900, OWNERSHIP_TTL = 60_000;
    private final FeatureContext feature;
    private final Application application;
    private final Object lock = new Object();
    private CustomNotificationAccount account;
    private CustomNotificationRules rules;
    private CustomNotificationDnd dnd;
    private CustomNotificationMainQueue main;
    private CustomNotificationImages images;
    private CustomNotificationSounds sounds;
    private CustomNotificationDelivery delivery;
    private CustomNotificationReply replies;
    private CustomNotificationMessageObserver messages;
    private final Map<Key, Pending> pending = new LinkedHashMap<>();
    private final Map<Key, Decision> decisions = new LinkedHashMap<>();
    private final Map<Key, Long> nativeHandled = new LinkedHashMap<>();
    private final Map<String, Long> nativeWithoutIdentity = new LinkedHashMap<>();
    private final Map<Key, Long> published = new LinkedHashMap<>();
    private final ArrayDeque<Work> work = new ArrayDeque<>(64);
    private final ArrayDeque<Reply> replyWork = new ArrayDeque<>(8);
    private volatile boolean closed, installed;
    private boolean working, replyWorking, nativePreparing;
    private int pendingChars, workChars, jobsInFlight;
    private WorkerJob worker, replyWorker;
    private static final class WorkerJob {
        Future<?> future;
        boolean started, finished;
    }
    private record Foreground(WeakReference<Activity> activity, String directChat) { }
    private volatile Foreground resumed = new Foreground(new WeakReference<>(null), null);
    private volatile String chat = "";
    private volatile boolean chatOpen;
    private record Key(String talker, long id, boolean local) { }
    private static final class Pending {
        final Key key;
        final CustomNotificationMessageObserver.Message message;
        boolean fallback, preparing, prepared;
        Pending(Key key, CustomNotificationMessageObserver.Message message, boolean fallback) {
            this.key = key; this.message = message; this.fallback = fallback;
        }
    }
    private record Decision(Boolean dnd, boolean fallbackFiltered, boolean nativeMentionFiltered,
                            boolean excluded, long observedAt) { }
    private record Work(Runnable action, int characters, Runnable dropped) { }
    private record Reply(CustomNotificationDelivery.Action action, String text, boolean reply) { }
    private CustomNotificationRuntime(FeatureContext feature, Application application) {
        this.feature = feature; this.application = application;
    }
    public static void install(FeatureContext feature, Application application) throws Exception {
        HostEnvironment.requireWorker();
        CustomNotificationRuntime runtime = new CustomNotificationRuntime(feature, application);
        feature.own(runtime);
        // State/scratch and published bitmap debt use separate deferred-cleanup reservations.
        feature.<String, CustomNotificationRuntime>cache(runtime).put("notification-state", runtime,
                com.nice.mm.core.feature.CustomNotificationSettings.STATE_BYTES);
        runtime.initialize();
    }
    private void initialize() throws Exception {
        rules = new CustomNotificationRules(feature);
        account = new CustomNotificationAccount(feature, application.getClassLoader());
        dnd = new CustomNotificationDnd(feature, account, application.getClassLoader());
        main = new CustomNotificationMainQueue(feature);
        images = new CustomNotificationImages(feature, account);
        sounds = new CustomNotificationSounds(feature, application, main);
        delivery = new CustomNotificationDelivery(feature, application, account, main, sounds);
        CustomNotificationTargets targets = new CustomNotificationTargets(feature, application.getClassLoader());
        messages = new CustomNotificationMessageObserver(feature, application.getClassLoader(), message -> receive(message, true));
        replies = new CustomNotificationReply(feature, application.getClassLoader(), account, messages);
        new CustomNotificationNative(this, feature).install(targets, messages);
        installChat(targets);
        installReceiver();
        installed = true;
    }
    boolean active() { return installed && !closed && feature.isActive(); }
    Rule rule(String talker) {
        if (!active()) return null;
        if (!account.currentIdentity()) { verifySoon(); return null; }
        return rules.effective(talker);
    }
    private static Key key(CustomNotificationMessageObserver.Message message) {
        long identity = message.serverId() > 0 ? message.serverId() : message.localId();
        return identity > 0 ? new Key(message.talker(), identity, message.serverId() <= 0) : null;
    }
    void observeNativeMessage(CustomNotificationMessageObserver.Message message) { receive(message, false); }
    private void receive(CustomNotificationMessageObserver.Message message, boolean fallback) {
        if (!active()) return;
        if (!account.currentIdentity()) { verifySoon(); return; }
        Key key = key(message);
        Rule rule = rules.effective(message.talker());
        if (key == null || rule == null || !rule.enabled()) return;
        Pending item;
        synchronized (lock) {
            if (!active()) return;
            item = pending.get(key);
            if (item != null) {
                if (fallback && !item.fallback) { item.fallback = true; if (item.prepared) armFallback(item); }
                return;
            }
            if (pending.size() >= MAX_PENDING || pendingChars + message.characters() > MAX_CHARS) {
                reportCapacity(); return;
            }
            item = new Pending(key, message, fallback);
            pending.put(key, item); pendingChars += message.characters();
            // Invalidate a preceding decision immediately; old DND=false never authorizes a fresh event.
            decisions.remove(key);
        }
        Pending admitted = item;
        if (!enqueue(() -> prepare(admitted), 0, () -> removePending(admitted))) removePending(admitted);
    }
    private void prepare(Pending pending) {
        synchronized (lock) {
            // A matched off-main notify may take over a queued preparation. Never repeat or wait
            // for an in-flight lookup; its original queued command becomes a harmless no-op.
            if (!active() || this.pending.get(pending.key) != pending || pending.preparing || pending.prepared) return;
            pending.preparing = true;
        }
        try {
            account.verify();
            var message = pending.message.model(account.account);
            Rule rule = rules.effective(message.talker);
            boolean excluded = rule == null || !rule.enabled() || CustomNotificationRules.excluded(message);
            String member = !excluded && rule.group() && (!rule.onlyMembers().isBlank() || !rule.blockMembers().isBlank())
                    ? account.memberName(message.talker, message.getSendTalker()) : "";
            Boolean muted = rule == null ? null : rule.ignoreWechatDnd() ? Boolean.FALSE : dnd.read(message.talker);
            boolean nativeMentionFiltered = rule != null && rule.group()
                    && (rule.blockAtAll() && message.isNotifyAll() || rule.blockAtMe() && message.isAtMe());
            Decision decision = new Decision(muted, !excluded && CustomNotificationRules.filtered(rule, message, member),
                    nativeMentionFiltered, excluded, pending.message.observedAt());
            account.verify();
            synchronized (lock) {
                if (!active() || this.pending.get(pending.key) != pending) return;
                putBounded(decisions, pending.key, decision);
                pending.prepared = true;
                if (pending.fallback) armFallback(pending);
                else main.requirePost("forget:" + timerKey(pending.key), 5000, () -> removePending(pending));
            }
        } catch (Exception failure) { feature.report(failure); removePending(pending); }
        finally { synchronized (lock) { pending.preparing = false; } }
    }
    private void armFallback(Pending item) {
        main.cancel("forget:" + timerKey(item.key));
        long delay = Math.max(0, item.message.observedAt() + NATIVE_WAIT - SystemClock.elapsedRealtime());
        if (!main.post("fallback:" + timerKey(item.key), delay, () -> {
            if (handled(item.key.talker(), item.message.serverId(), item.message.observedAt())) { removePending(item); return; }
            if (!enqueue(() -> fallback(item), 0, () -> removePending(item))) removePending(item);
        })) removePending(item);
    }
    private void fallback(Pending item) {
        try {
            if (!active() || handled(item.key.talker(), item.message.serverId(), item.message.observedAt())) return;
            account.verify();
            Rule rule = rules.effective(item.key.talker());
            Decision decision;
            synchronized (lock) { decision = decisions.get(item.key); }
            if (rule == null || !rule.enabled() || rule.mode() == 0 || CustomNotificationRules.muted(rule)
                    || decision == null || decision.excluded() || decision.fallbackFiltered() || visible(rule.talker())) return;
            // DND is re-read for this attempt, never inferred from a previous conversation decision.
            if (!rule.ignoreWechatDnd() && !Boolean.FALSE.equals(dnd.read(rule.talker()))) return;
            if (handled(item.key.talker(), item.message.serverId(), item.message.observedAt())) return;
            var model = item.message.model(account.account);
            String text = "[收到一条新消息]";
            if (rule.showDetail()) {
                text = CustomNotificationRules.first(CustomNotificationRules.detail(model), text);
                if (rule.group()) {
                    String name = account.memberName(rule.talker(), model.getSendTalker());
                    if (!name.isBlank()) text = name + ": " + text;
                }
            }
            text = CustomNotificationMessageObserver.preview(text, 32768);
            var ticket = delivery.reserve(rule, text.length());
            if (ticket == null) return;
            boolean keep = false;
            try {
                if (!claimPublished(item.key)) return;
                keep = delivery.publish(ticket, rule, new CustomNotificationDelivery.Payload(title(rule), text,
                        item.message.createTime(), item.message.localId(), item.message.serverId(), 0, null), images.load(rule.talker()));
                if (!keep) unclaim(item.key);
            } finally { delivery.finish(ticket, keep); }
        } catch (Exception failure) { feature.report(failure); unclaim(item.key); }
        finally { removePending(item); }
    }
    /** Called synchronously by the outermost notify owner. Native invocation is never saved or replayed. */
    boolean takeNative(Notification notification) {
        if (!active() || !account.currentIdentity()) { verifySoon(); return false; }
        Bundle extras = notification.extras;
        String talker = extras == null ? "" : extras.getString(CustomNotificationDelivery.TALKER, "");
        Rule rule = rules.effective(talker);
        if (rule == null || !rule.enabled()) return false;
        long server = extras.getLong(CustomNotificationNative.NATIVE_ID, 0L);
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            if (server > 0) putBounded(nativeHandled, new Key(talker, server, false), now);
            else putBounded(nativeWithoutIdentity, talker, now);
        }
        if (server <= 0) return false; // No reliable identity: native owns this cycle and blocks fallback.
        if (rule.mode() == 0 || CustomNotificationRules.muted(rule)) return true;
        Key key = new Key(talker, server, false);
        Decision decision = nativeDecision(key, rule);
        if (!rule.ignoreWechatDnd() && (decision == null || decision.dnd() == null)) return false;
        if (decision != null && (decision.nativeMentionFiltered() || Boolean.TRUE.equals(decision.dnd()))) return true;
        if (rule.group() && (rule.blockAtAll() || rule.blockAtMe()) && decision == null) return false;
        CustomNotificationDelivery.Payload payload;
        try { payload = CustomNotificationNative.payload(notification); }
        catch (RuntimeException invalid) { feature.report(invalid); return false; }
        if (payload == null) return false;
        String text = rule.showDetail() ? CustomNotificationRules.first(payload.text(), "[收到一条新消息]") : "[收到一条新消息]";
        var ticket = delivery.reserve(rule, text.length());
        if (ticket == null) return false;
        // Retain only the selected display text: hidden source detail must not bypass workChars.
        var command = new CustomNotificationDelivery.Payload("", text, payload.when(), payload.localId(),
                payload.serverId(), payload.unread(), payload.nativeIntent());
        if (!enqueue(() -> publishNative(key, rule, command, ticket), text.length(), () -> delivery.finish(ticket, false))) {
            delivery.finish(ticket, false); return false;
        }
        return true;
    }
    private Decision nativeDecision(Key key, Rule rule) {
        Decision decision;
        Pending item;
        synchronized (lock) { decision = decisions.get(key); item = pending.get(key); }
        boolean needsMention = rule.group() && (rule.blockAtAll() || rule.blockAtMe());
        if (decision != null || Looper.myLooper() == Looper.getMainLooper()
                || rule.ignoreWechatDnd() && !needsMention) return decision;
        synchronized (lock) {
            if (!active() || nativePreparing || item != null && item.preparing) return decision;
            // Keep synchronous hook work bounded and retain state cleanup debt until it exits.
            nativePreparing = true; jobsInFlight++;
        }
        try {
            if (item != null) {
                prepare(item);
                synchronized (lock) { return decisions.get(key); }
            }
            // Only an already-matched, off-main native post may resolve cold state synchronously.
            // Main-thread cold posts and genuine unknown DND retain native ownership; no replay.
            account.verify();
            Boolean muted = rule.ignoreWechatDnd() ? Boolean.FALSE : dnd.read(rule.talker());
            boolean mentionFiltered = false;
            if (Boolean.FALSE.equals(muted) && needsMention) {
                var snapshot = account.message(rule.talker(), 0, key.id(), messages);
                if (snapshot == null) return null;
                var message = snapshot.model(account.account);
                mentionFiltered = rule.blockAtAll() && message.isNotifyAll() || rule.blockAtMe() && message.isAtMe();
            }
            account.verify();
            decision = new Decision(muted, false, mentionFiltered, false, SystemClock.elapsedRealtime());
            synchronized (lock) {
                if (!active()) return null;
                Decision existing = decisions.get(key);
                if (existing != null) return existing;
                putBounded(decisions, key, decision);
            }
            return decision;
        } catch (Exception failure) { feature.report(failure); return null; }
        finally { synchronized (lock) { nativePreparing = false; jobsInFlight--; } }
    }
    private void publishNative(Key key, Rule rule, CustomNotificationDelivery.Payload source,
                               CustomNotificationDelivery.Ticket ticket) {
        boolean keep = false;
        try {
            account.verify();
            if (!claimPublished(key)) { keep = true; return; }
            keep = delivery.publish(ticket, rule, new CustomNotificationDelivery.Payload(title(rule), source.text(), source.when(),
                    source.localId(), source.serverId(), source.unread(), source.nativeIntent()), images.load(rule.talker()));
            if (!keep) unclaim(key);
        } catch (Exception failure) { feature.report(failure); unclaim(key); }
        finally { delivery.finish(ticket, keep); }
    }
    boolean preserveCleanup(CustomNotificationMessageObserver.Message message) {
        Rule rule = rule(message.talker());
        if (rule == null || !rule.enabled() || rule.mode() == 0 || message.serverId() <= 0 || message.isSend() != 0
                || com.nice.mm.runtime.host.swipe.WeChatMessageTypes.INSTANCE.isSystem(message.type())
                || CustomNotificationRules.muted(rule)) return false;
        Decision decision;
        synchronized (lock) { decision = decisions.get(key(message)); }
        return rule.ignoreWechatDnd() || decision != null && Boolean.FALSE.equals(decision.dnd());
    }
    private boolean handled(String talker, long server, long observedAt) {
        long now = SystemClock.elapsedRealtime();
        synchronized (lock) {
            Long exact = server > 0 ? nativeHandled.get(new Key(talker, server, false)) : null;
            if (exact != null && now - exact <= OWNERSHIP_TTL) return true;
            Long uncertain = nativeWithoutIdentity.get(talker);
            long offset = uncertain == null ? Long.MAX_VALUE : uncertain - observedAt;
            return offset >= -2000 && offset <= 5000;
        }
    }
    private boolean claimPublished(Key key) {
        synchronized (lock) {
            if (!active()) return false;
            Long previous = published.get(key);
            long now = SystemClock.elapsedRealtime();
            if (previous != null && now - previous < OWNERSHIP_TTL) return false;
            putBounded(published, key, now); return true;
        }
    }
    private void unclaim(Key key) { synchronized (lock) { published.remove(key); } }
    private static <K, V> void putBounded(Map<K, V> values, K key, V value) {
        if (values.size() == MAX_RECORDS && !values.containsKey(key)) values.remove(values.keySet().iterator().next());
        values.put(key, value);
    }
    private void removePending(Pending item) {
        synchronized (lock) {
            if (pending.remove(item.key, item)) pendingChars -= item.message.characters();
        }
        if (main != null) { main.cancel("fallback:" + timerKey(item.key)); main.cancel("forget:" + timerKey(item.key)); }
    }
    private static String timerKey(Key key) { return key.talker() + ':' + key.id() + ':' + key.local(); }
    private String title(Rule rule) throws Exception { return CustomNotificationRules.first(account.displayName(rule.talker()), rule.label(), rule.talker()); }
    private void reportCapacity() { feature.report(new IllegalStateException("Notification inbox capacity")); }
    private boolean enqueue(Runnable action, int characters, Runnable dropped) {
        synchronized (lock) {
            if (!active() || work.size() >= MAX_PENDING || workChars + characters > MAX_CHARS) return false;
            Work item = new Work(action, characters, dropped);
            work.addLast(item); workChars += characters;
            if (working) return true;
            working = true;
            WorkerJob job = new WorkerJob(); worker = job; jobsInFlight++;
            try { job.future = feature.submit(() -> drain(job)); return true; }
            catch (RuntimeException failure) {
                work.removeLastOccurrence(item); workChars -= characters; working = false;
                finishJob(job); feature.report(failure); return false;
            }
        }
    }
    private void drain(WorkerJob job) {
        synchronized (lock) { if (job.finished) return; job.started = true; }
        boolean handedOff = false;
        try {
            while (active()) {
                Work item;
                synchronized (lock) {
                    item = work.pollFirst();
                    if (item == null) { working = false; handedOff = true; return; }
                    workChars -= item.characters();
                }
                try { item.action().run(); } catch (Throwable failure) { feature.report(failure); }
            }
        } finally {
            List<Work> discarded = List.of();
            synchronized (lock) {
                if (!handedOff) { working = false; discarded = new ArrayList<>(work); work.clear(); workChars = 0; }
                finishJob(job);
            }
            for (Work item : discarded) item.dropped().run();
        }
    }
    /** Called with lock held; queued cancellation and normal exit share one terminal transition. */
    private void finishJob(WorkerJob job) {
        if (!job.finished) { job.finished = true; jobsInFlight--; }
    }
    private void cancelQueued(WorkerJob job, boolean replies) {
        if (job != null && !job.started && !job.finished) {
            if (job.future != null) job.future.cancel(false);
            finishJob(job);
            if (replies) replyWorking = false; else working = false;
        }
    }
    private void verifySoon() {
        if (active()) enqueue(() -> { try { account.verify(); } catch (Exception failure) { feature.report(failure); } }, 0, () -> { });
    }
    private void installChat(CustomNotificationTargets targets) throws Exception {
        Class<?> fragment = targets.type("com.tencent.mm.ui.chatting.ChattingUIFragment");
        Method extra = HostReflection.findMethod(fragment, "getStringExtra", String.class);
        feature.after(targets.exact(fragment.getName(), "a1", void.class, false), call -> {
            try {
                String value = (String) HostReflection.invoke(extra, call.receiver(), "Chat_User");
                if (value != null && value.length() <= 512) { chat = value; chatOpen = true; }
            } catch (Exception failure) { feature.report(failure); }
        });
        feature.after(targets.exact(fragment.getName(), "c1", void.class, false), call -> { chatOpen = false; chat = ""; });
        Application.ActivityLifecycleCallbacks lifecycle = new Application.ActivityLifecycleCallbacks() {
            public void onActivityResumed(Activity activity) {
                if (!active()) return;
                String directChat = null;
                if (activity.getClass().getName().equals("com.tencent.mm.ui.chatting.ChattingUI")) {
                    String value = activity.getIntent().getStringExtra("Chat_User");
                    directChat = value != null && value.length() <= 512 ? value : "";
                }
                // Direct ChattingUI state belongs only to this resumed activity, not the fragment hooks.
                resumed = new Foreground(new WeakReference<>(activity), directChat);
                verifySoon();
            }
            public void onActivityPaused(Activity activity) { clearResumed(activity); }
            public void onActivityDestroyed(Activity activity) { clearResumed(activity); }
            public void onActivityCreated(Activity activity, Bundle state) { }
            public void onActivityStarted(Activity activity) { }
            public void onActivityStopped(Activity activity) { }
            public void onActivitySaveInstanceState(Activity activity, Bundle state) { }
        };
        feature.listen(() -> {
            application.registerActivityLifecycleCallbacks(lifecycle);
            return () -> application.unregisterActivityLifecycleCallbacks(lifecycle);
        });
    }
    private void clearResumed(Activity activity) {
        WeakReference<Activity> current = resumed.activity();
        if (current.get() == activity) current.clear();
    }
    private boolean visible(String talker) {
        Foreground current = resumed;
        Activity activity = current.activity().get();
        return activity != null && !activity.isDestroyed() && !activity.isFinishing()
                && (current.directChat() != null ? talker.equals(current.directChat()) : chatOpen && chat.equals(talker));
    }
    private void installReceiver() throws Exception {
        BroadcastReceiver receiver = new BroadcastReceiver() {
            public void onReceive(Context host, Intent intent) {
                if (!active() || intent == null) return;
                if (!account.currentIdentity()) { verifySoon(); return; }
                boolean reply = CustomNotificationDelivery.ACTION_REPLY.equals(intent.getAction());
                if (!reply && !CustomNotificationDelivery.ACTION_READ.equals(intent.getAction())) return;
                String text = "";
                if (reply) {
                    Bundle results = RemoteInput.getResultsFromIntent(intent);
                    CharSequence raw = results == null ? null : results.getCharSequence(CustomNotificationDelivery.REMOTE_INPUT);
                    if (raw == null || raw.length() > 32768) return;
                    text = raw.toString().trim(); if (text.isEmpty()) return;
                }
                String talker = intent.getStringExtra(CustomNotificationDelivery.TALKER);
                String token = intent.getStringExtra(CustomNotificationDelivery.TOKEN);
                var action = delivery.claimAction(intent.getIntExtra("id", 0), talker, token, reply);
                if (action == null) return;
                if (!enqueueReply(new Reply(action, text, reply))) delivery.finishAction(action.entry());
            }
        };
        feature.listen(() -> {
            IntentFilter filter = new IntentFilter(CustomNotificationDelivery.ACTION_REPLY); filter.addAction(CustomNotificationDelivery.ACTION_READ);
            if (Build.VERSION.SDK_INT >= 33) application.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED);
            else application.registerReceiver(receiver, filter);
            return () -> application.unregisterReceiver(receiver);
        });
    }
    private boolean enqueueReply(Reply reply) {
        synchronized (lock) {
            if (!active() || replyWork.size() >= 8) return false;
            replyWork.addLast(reply);
            if (replyWorking) return true;
            replyWorking = true;
            WorkerJob job = new WorkerJob(); replyWorker = job; jobsInFlight++;
            try { job.future = feature.submit(() -> drainReplies(job)); return true; }
            catch (RuntimeException failure) {
                replyWork.removeLastOccurrence(reply); replyWorking = false; finishJob(job); feature.report(failure); return false;
            }
        }
    }
    private void drainReplies(WorkerJob job) {
        synchronized (lock) { if (job.finished) return; job.started = true; }
        boolean handedOff = false;
        try {
            while (active()) {
                Reply reply;
                synchronized (lock) {
                    reply = replyWork.pollFirst();
                    if (reply == null) { replyWorking = false; handedOff = true; return; }
                }
                try {
                    account.verify();
                    var action = reply.action();
                    if (!delivery.currentAction(action)) continue;
                    if (reply.reply()) {
                        boolean sent = replies.send(action, reply.text(), () -> account.currentIdentity() && delivery.currentAction(action));
                        account.verify(); delivery.completeReply(action, reply.text(), sent);
                    } else if (NotificationReadAccess.markRead(feature, account.directory, application.getClassLoader(), action.entry().talker,
                            () -> account.currentIdentity() && delivery.currentAction(action))) {
                        account.verify(); delivery.cancelActionTalker(action);
                    }
                } catch (Exception failure) { feature.report(failure); }
                finally { delivery.finishAction(reply.action().entry()); }
            }
        } finally {
            List<Reply> discarded = List.of();
            synchronized (lock) {
                if (!handedOff) { replyWorking = false; discarded = new ArrayList<>(replyWork); replyWork.clear(); }
                finishJob(job);
            }
            for (Reply reply : discarded) delivery.finishAction(reply.action().entry());
        }
    }
    public void close() {
        closed = true; installed = false;
        List<Work> discarded;
        List<Reply> abandoned;
        synchronized (lock) {
            pending.clear(); decisions.clear(); pendingChars = 0;
            nativeHandled.clear(); nativeWithoutIdentity.clear(); published.clear();
            discarded = new ArrayList<>(work); work.clear(); workChars = 0;
            abandoned = new ArrayList<>(replyWork); replyWork.clear();
            cancelQueued(worker, false);
            cancelQueued(replyWorker, true);
        }
        for (Work item : discarded) try { item.dropped().run(); } catch (Throwable failure) { feature.report(failure); }
        for (Reply reply : abandoned) delivery.finishAction(reply.action().entry());
        if (main != null) main.close();
        if (images != null) images.close();
        if (sounds != null) sounds.close();
        if (delivery != null) delivery.close();
        resumed.activity().clear(); resumed = new Foreground(new WeakReference<>(null), null); chat = ""; chatOpen = false;
    }
    public boolean cleanupComplete() {
        synchronized (lock) { if (jobsInFlight != 0 || working || replyWorking || !work.isEmpty() || !replyWork.isEmpty()) return false; }
        return (main == null || main.cleanupComplete()) && (images == null || images.cleanupComplete())
                && (sounds == null || sounds.cleanupComplete()) && (delivery == null || delivery.cleanupComplete());
    }
}
