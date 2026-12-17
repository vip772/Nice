package com.nice.mm.runtime.features.mention;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.MentionPolicy;
import java.util.ArrayDeque;

/** Receives native insert notifications, never reacts to history binding or updates. */
final class MentionNotices {
    private final FeatureContext context;
    interface Gateway {
        void refreshAccount() throws Exception;
        String self();
        String displayName(String user) throws Exception;
        boolean hasNotice(String talker, String identity) throws Exception;
        long insertNotice(String talker, String content, long time, String identity) throws Exception;
        boolean noticeExists(String talker, String identity, long id) throws Exception;
    }
    private final Gateway api;
    private final long since = System.currentTimeMillis();
    private final ArrayDeque<String> queue = new ArrayDeque<>();
    // Cache entries account for queued AND processing payloads; no native message escapes.
    private final BudgetCache<String, MessageSnapshot> pending;
    private final BudgetCache<String, Boolean> handled;
    private final ArrayDeque<String> recent = new ArrayDeque<>();
    private String account = "";
    private boolean draining;
    private boolean closed;
    MentionNotices(FeatureContext context, Gateway api) {
        this.context = context;
        this.api = api;
        pending = context.cache();
        handled = context.cache();
    }
    void install() throws Exception {
        context.own(() -> { synchronized (queue) { closed = true; queue.clear(); recent.clear(); pending.close(); handled.close(); } });

    }
    void inserted(MessageSnapshot message) {
        if (!message.group() || message.direction() != 0 || message.serverId() <= 0 ||
                message.type() == 10000 || message.source().isBlank() || !MentionPolicy.fresh(message.time(), since, System.currentTimeMillis())) return;
        offer(message);
    }
    private void offer(MessageSnapshot message) {
        boolean schedule = false;
        synchronized (queue) {
            if (closed || !context.isActive()) return;
            String key = message.talker() + ":" + message.serverId();
            if (pending.get(key) != null) return;
            if (queue.size() >= MentionExtensionSettings.NOTICE_QUEUE) return;
            try {
                pending.put(key, message, 256L + 2L * (key.length() + message.talker().length() +
                        message.content().length() + message.source().length()));
            } catch (Exception full) { context.report(full); return; }
            queue.addLast(key);
            if (!draining) { draining = true; schedule = true; }
        }
        if (schedule) {
            try { context.submit(this::drain); }
            catch (java.util.concurrent.RejectedExecutionException full) {
                synchronized (queue) { draining = false; queue.clear(); try { pending.removeIf((key, value) -> true); } catch (Exception failure) { context.report(failure); } }
                context.report(full);
            }
        }
    }
    private void drain() {
        while (context.isActive()) {
            MessageSnapshot message;
            String key;
            synchronized (queue) {
                key = queue.pollFirst();
                if (key == null) { draining = false; return; }
                message = pending.get(key);
            }
            try { if (message != null) handle(message); }
            finally {
                try { pending.remove(key); } catch (Exception failure) { context.report(failure); }
            }
        }
        synchronized (queue) { queue.clear(); draining = false; }
    }
    private void handle(MessageSnapshot message) {
        if (!context.isActive()) return;
        try {
            api.refreshAccount();
            String self = api.self();
            synchronized (queue) {
                if (closed || !context.isActive()) return;
                if (!self.equals(account)) {
                    handled.removeIf((key, value) -> true);
                    recent.clear();
                    account = self;
                }
            }
            String key = message.talker() + ":" + message.serverId();
            if (handled.get(key) != null) return;
            String sender = message.sender();
            int kind = MentionPolicy.noticeKind(message.source(), message.body(), self);
            if (self.isBlank() || sender.isBlank() || sender.equals(self) || sender.equals(message.talker()) || kind == 0) return;
            long millis = MentionPolicy.messageMillis(message.time());
            if (millis == Long.MAX_VALUE) return;
            String content = MentionPolicy.MARKER + api.displayName(sender).replace('\n', ' ').replace('\r', ' ') +
                    (kind == 2 ? " 艾特了所有人" : " 艾特了你");
            String identity = "nice:mention:" + self + ":" + message.serverId();
            if (api.hasNotice(message.talker(), identity)) { remember(message); return; }
            if (!context.isActive()) return;
            long id = api.insertNotice(message.talker(), content, millis + 1, identity);
            if (id > 0 && api.noticeExists(message.talker(), identity, id)) remember(message);
            else
                context.report(new IllegalStateException("Notice persistence rejected"));
        } catch (Exception failure) { context.report(failure); }
    }
    private void remember(MessageSnapshot message) throws Exception {
        synchronized (queue) {
            if (closed || !context.isActive()) return;
            String key = message.talker() + ":" + message.serverId();
            if (handled.get(key) != null) return;
            if (recent.size() >= MentionExtensionSettings.NOTICE_HISTORY) handled.remove(recent.removeFirst());
            handled.put(key, Boolean.TRUE, 96L + 2L * key.length());
            recent.addLast(key);
        }
    }
}
