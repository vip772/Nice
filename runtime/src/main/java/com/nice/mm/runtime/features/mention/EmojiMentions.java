package com.nice.mm.runtime.features.mention;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.runtime.platform.FeatureUi;
import com.nice.mm.runtime.host.gameemoji.GameEmojiReplay;
import com.nice.mm.runtime.host.versions.v8080.GameEmojiDispatch;
import java.lang.reflect.Method;
import java.util.List;

/** Mirrors pl's storage -> scene -> protobuf binding; interception is installed last. */
final class EmojiMentions {
    private record Send(String talker, List<String> users) { }
    private record Pending(String source, long expires) { }
    private final FeatureContext context;
    private final HostReflection access;
    private final WeChatMentionApi api;
    private final FeatureUi ui;
    private final BudgetCache<String, Pending> pending;
    private final BudgetCache<java.lang.ref.WeakReference<Object>, Pending> requests;
    private final java.util.ArrayList<java.lang.ref.WeakReference<Object>> requestKeys = new java.util.ArrayList<>();
    private final ThreadLocal<Send> scope = new ThreadLocal<>();
    private final Method sender;
    private final GameEmojiDispatch dispatch;
    private final java.lang.reflect.Constructor<?> scene;
    private final Method serializer;
    EmojiMentions(FeatureContext context, HostReflection access, WeChatMentionApi api, FeatureUi ui) throws Exception {
        this.context = context;
        this.access = access;
        this.api = api;
        this.ui = ui;
        pending = context.cache();
        requests = context.cache();
        context.own(() -> { synchronized (requestKeys) { requestKeys.clear(); } });
        Class<?> emoji = access.type("com.tencent.mm.storage.emotion.EmojiInfo");
        dispatch = api.modern ? new GameEmojiDispatch(emoji.getClassLoader()) : null;
        sender = dispatch == null ? com.nice.mm.runtime.host.gameemoji.GameEmojiHost.sender(context, access) : dispatch.sender();
        scene = access.type(api.modern ? "j82.y" : "c72.y").getDeclaredConstructor(String.class, String.class, emoji, long.class, int.class, int.class);
        Method selected = null;
        for (Method method : access.type(api.modern ? "gd5.el0" : "pc5.kk0").getDeclaredMethods()) {
            Class<?>[] types = method.getParameterTypes();
            if (method.getName().equals("op") && method.getReturnType() == int.class && types.length == 2 &&
                    types[0] == int.class && types[1].isArray()) {
                if (selected != null) throw new NoSuchMethodException("Ambiguous serializer");
                selected = method;
            }
        }
        if (selected == null || access.field(selected.getDeclaringClass(), "p").getType() != String.class)
            throw new NoSuchMethodException("Emoji MsgSource descriptor");
        serializer = selected;
    }
    private java.lang.ref.WeakReference<Object> requestKey(Object receiver) {
        synchronized (requestKeys) {
            for (java.lang.ref.WeakReference<Object> reference : requestKeys)
                if (reference.get() == receiver) return reference;
            return null;
        }
    }
    boolean inScope() { return scope.get() != null; }
    void installDownstream() throws Exception {
        context.modify(serializer, call -> {
            java.lang.ref.WeakReference<Object> key = requestKey(call.receiver());
            Pending request = key == null ? null : requests.get(key);
            if (request != null) {
                if (request.expires() <= android.os.SystemClock.elapsedRealtime()) requests.remove(key);
                else access.field(call.receiver().getClass(), "p").set(call.receiver(), request.source());
            }
            return call.proceed();
        });
        context.modify(scene, call -> {
            Object result = call.proceed();
            try {
                String talker = (String) call.argument(1);
                long id = ((Number) call.argument(3)).longValue();
                String key = talker + ":" + id;
                Pending entry = pending.get(key);
                if (entry == null) return result;
                pending.remove(key);
                if (entry.expires() <= android.os.SystemClock.elapsedRealtime()) return result;
                Object body = call.receiver();
                for (String field : List.of("d", "a", "a", "e")) body = access.get(body, field);
                if (!(body instanceof List<?> items) || items.size() != 1 || !serializer.getDeclaringClass().isInstance(items.get(0)))
                    throw new IllegalStateException("Emoji request descriptor");
                Object item = items.get(0);
                access.field(item.getClass(), "p").set(item, entry.source());
                requests.removeIf((expiredKey, value) -> expiredKey.get() == null || value.expires() <= android.os.SystemClock.elapsedRealtime());
                synchronized (requestKeys) {
                    requestKeys.removeIf(reference -> reference.get() == null || requests.get(reference) == null);
                    java.lang.ref.WeakReference<Object> reference = new java.lang.ref.WeakReference<>(item);
                    requests.put(reference, entry, 256L + entry.source().length() * 2L);
                    requestKeys.add(reference);
                }
            } catch (Exception failure) { context.report(failure); ui.notice("表情已按原流程发送，艾特名单绑定失败"); }
            return result;
        });
    }
    Object insert(FeatureInvocation call, MessageSnapshot message) throws Throwable {
        Send send = scope.get();
        if (send == null || send.users().isEmpty() || message.type() != 47 || message.direction() != 1 ||
                !send.talker().equals(message.talker())) return call.proceed();
        String source;
        try {
            source = MentionPolicy.merge(message.source(), send.users());
            access.call(call.argument(0), "r3", String.class, source);
            // Other reviewed MsgSource owners may add unrelated policy nodes in r3().
            // Validate our recipients, then retain the actual combined source for the request.
            String stored = (String) access.get(call.argument(0), "G");
            if (!MentionPolicy.users(stored).equals(send.users())) throw new IllegalStateException("Emoji source write");
            source = stored;
        } catch (Exception failure) { context.report(failure); return call.proceed(); }
        Object result = call.proceed();
        if (result instanceof Number id && id.longValue() > 0 && context.isActive()) {
            try { pending.removeIf((expiredKey, value) -> value.expires() <= android.os.SystemClock.elapsedRealtime()); pending.put(message.talker() + ":" + id, new Pending(source,
                    android.os.SystemClock.elapsedRealtime() + 120000), 256L + source.length() * 2L); }
            catch (Exception failure) { context.report(failure); ui.notice("表情已发送，艾特名单关联失败"); }
        }
        return result;
    }
    void installSender() throws Exception {
        context.modify(sender, call -> {
            if (scope.get() != null || !(call.argument(0) instanceof String talker) || !talker.endsWith("@chatroom"))
                return call.proceed();
            var gameReplay = GameEmojiReplay.capture();
            Object receiver = call.receiver();
            Object[] arguments = new Object[call.argumentCount()];
            for (int i = 0; i < arguments.length; i++) arguments[i] = call.argument(i);
            boolean accepted = ui.post(() -> {
                boolean shown = ui.emojiChoices(() -> {
                    var roster = api.emojiRoster(talker);
                    var recipients = roster.recipients();
                    return new FeatureUi.EmojiRoster(roster.names().labels(), roster.names().aliases(), roster.avatars(),
                            indexes -> sendToMembers(receiver, arguments, talker, recipients, indexes, gameReplay));
                }, () -> resume(receiver, arguments, talker, List.of(), gameReplay));
                if (!shown) ui.notice("未找到可用聊天窗口，表情未发送，请重试");
            });
            if (!accepted) return call.proceed();
            // The 3220 caller continues on false. A deferred choice already owns this action.
            return dispatch == null ? null : Boolean.TRUE;
        });
    }
    private void sendToMembers(Object receiver, Object[] args, String talker, WeChatMentionApi.EmojiRecipients roster,
                               int[] indexes, GameEmojiReplay.Token gameReplay) {
        try {
            context.submit(() -> {
                try {
                    List<String> users = api.emojiRecipients(talker, roster, indexes);
                    if (users.isEmpty()) { ui.notice("群成员选择已失效，表情未发送，请重试"); return; }
                    if (!ui.post(() -> resume(receiver, args, talker, users, gameReplay)))
                        ui.notice("发送队列已满，未发送，请重试");
                } catch (Exception failure) {
                    if (!context.isActive()) return;
                    context.report(failure);
                    ui.notice("账号或群成员已变化，或超过艾特上限，表情未发送");
                }
            });
        } catch (java.util.concurrent.RejectedExecutionException full) { ui.notice("发送队列已满，未发送，请重试"); }
    }

    private void resume(Object receiver, Object[] args, String talker, List<String> users,
                        GameEmojiReplay.Token gameReplay) {
        if (!context.isActive()) return;
        scope.set(new Send(talker, users));
        try {
            if (dispatch == null) GameEmojiReplay.invoke(gameReplay, sender, receiver, args);
            else dispatch.replay(gameReplay, receiver, args);
        }
        catch (Exception failure) { context.report(failure); ui.notice("表情发送失败，请重试"); }
        finally { scope.remove(); }
    }
}
