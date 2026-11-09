package com.nice.mm.runtime.features.mention;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.feature.MentionPolicy;
import java.lang.reflect.Field;
import java.util.List;
import java.util.ArrayDeque;

/** Receives native insert notifications, never reacts to history binding or updates. */
final class MentionNotices {
    private final FeatureContext context;
    private final HostReflection access;
    private final WeChatMentionApi api;
    private final MessageSnapshot.Reader reader;
    private final long since = System.currentTimeMillis();
    private final ArrayDeque<MessageSnapshot> queue = new ArrayDeque<>();
    private boolean draining;
    private boolean closed;
    MentionNotices(FeatureContext context, HostReflection access, WeChatMentionApi api, MessageSnapshot.Reader reader) {
        this.context = context;
        this.access = access;
        this.api = api;
        this.reader = reader;
    }
    void install() throws Exception {
        context.own(() -> { synchronized (queue) { closed = true; queue.clear(); } });
        Class<?> changes = access.type("vn3.l0");
        Field operation = access.field(changes, "b");
        Field messages = access.field(changes, "c");
        context.modify(access.method(access.type("com.tencent.mm.storage.f9"), "Z0", changes), call -> {
            Object result = call.proceed();
            try {
                Object change = call.argument(0);
                if (!"insert".equals(operation.get(change)) || !(messages.get(change) instanceof List<?> batch)) return result;
                for (int index = 0; index < batch.size(); index++) {
                    MessageSnapshot message = reader.read(batch.get(index));
                    inserted(message);
                }
            } catch (Exception failure) { context.report(failure); }
            return result;
        });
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
            for (MessageSnapshot queued : queue)
                if (queued.serverId() == message.serverId() && queued.talker().equals(message.talker())) return;
            if (queue.size() >= 128) {
                context.report(new java.util.concurrent.RejectedExecutionException("Notice queue full"));
                return;
            }
            queue.addLast(message);
            if (!draining) { draining = true; schedule = true; }
        }
        if (schedule) {
            try { context.submit(this::drain); }
            catch (java.util.concurrent.RejectedExecutionException full) {
                synchronized (queue) { draining = false; queue.clear(); }
                context.report(full);
            }
        }
    }
    private void drain() {
        while (context.isActive()) {
            MessageSnapshot message;
            synchronized (queue) {
                message = queue.pollFirst();
                if (message == null) { draining = false; return; }
            }
            handle(message);
        }
        synchronized (queue) { queue.clear(); draining = false; }
    }
    private void handle(MessageSnapshot message) {
        if (!context.isActive()) return;
        try {
            api.refreshAccount();
            String self = api.self();
            String sender = message.sender();
            int kind = MentionPolicy.noticeKind(message.source(), message.body(), self);
            if (self.isBlank() || sender.isBlank() || sender.equals(self) || sender.equals(message.talker()) || kind == 0) return;
            long millis = MentionPolicy.messageMillis(message.time());
            if (millis == Long.MAX_VALUE) return;
            String content = MentionPolicy.MARKER + api.displayName(sender).replace('\n', ' ').replace('\r', ' ') +
                    (kind == 2 ? " 艾特了所有人" : " 艾特了你");
            String identity = "nice:mention:" + self + ":" + message.serverId();
            if (api.hasNotice(message.talker(), identity) || !context.isActive()) return;
            long id = api.insertNotice(message.talker(), content, millis + 1, identity);
            if (id <= 0 || !api.noticeExists(message.talker(), identity, id))
                context.report(new IllegalStateException("Notice persistence rejected"));
        } catch (Exception failure) { context.report(failure); }
    }
}
