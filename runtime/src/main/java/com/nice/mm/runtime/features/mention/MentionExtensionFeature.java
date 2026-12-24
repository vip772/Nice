package com.nice.mm.runtime.features.mention;

import android.app.Application;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.core.feature.SpecifiedMentionTargets;
import com.nice.mm.core.feature.TextMentionSettings;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.runtime.platform.FeatureUi;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** One generation owns the complete extension; all native hooks use the API 102 adapter. */
public final class MentionExtensionFeature {
    private static final class Replacement {
        final String talker;
        final List<String> users;
        long insertedId;
        Replacement(String talker, List<String> users) {
            this.talker = talker;
            this.users = users;
        }
    }
    private record Pending(List<String> users, long expires) { }
    private final FeatureContext context;
    private final HostReflection access;
    private final WeChatMentionApi api;
    private final MessageSnapshot.Reader reader;
    private final ThreadLocal<Replacement> replacement = new ThreadLocal<>();
    private final BudgetCache<String, Pending> pending;
    private final FeatureUi ui;
    private final boolean all;
    private final boolean hidden;
    private final String command;
    private final SpecifiedMentionRuntime specified;
    private MentionExtensionFeature(FeatureContext context, Application application) throws Exception {
        this.context = context;
        access = new HostReflection(context, application.getClassLoader());
        api = new WeChatMentionApi(context, access);
        reader = new MessageSnapshot.Reader(context, access, api.messageType());
        pending = context.cache();
        all = context.setting(MentionExtensionSettings.ALL);
        hidden = context.setting(MentionExtensionSettings.HIDDEN);
        command = context.setting(MentionExtensionSettings.COMMAND);
        ui = FeatureUi.open(context, application);
        int carrier = context.setting(TextMentionSettings.CARRIER);
        specified = SpecifiedMentionTargets.active(
                context.setting(MentionExtensionSettings.ENABLED), hidden, carrier)
                ? new SpecifiedMentionRuntime(context, application, api, ui, reader, all ? command : null) : null;
    }
    public static void install(FeatureContext context, Application application) throws Exception {
        context.requireHostCapability(HostCapability.MENTION_EXTENSION);
        context.requireHostCapability(HostCapability.DEX);
        context.requireHostCapability(HostCapability.DIRECTORY);
        context.requireHostCapability(HostCapability.GAME_EMOJI_SEND);
        if (!context.setting(MentionExtensionSettings.ALL) && !context.setting(MentionExtensionSettings.HIDDEN) &&
                !context.setting(MentionExtensionSettings.EMOJI) && !context.setting(MentionExtensionSettings.HIGHLIGHT) &&
                !context.setting(MentionExtensionSettings.NOTICE) && !context.setting(MentionExtensionSettings.AVATAR)) return;
        MentionExtensionFeature runtime = new MentionExtensionFeature(context, application);
        runtime.install();
    }
    private void install() throws Exception {
        // Account schema is resolved at installation; data access stays on a shared worker.
        context.submit(() -> { try { api.refreshAccount(); } catch (Exception failure) { context.report(failure); } });
        EmojiMentions emoji = context.setting(MentionExtensionSettings.EMOJI)
                ? new EmojiMentions(context, access, api, ui) : null;
        if (emoji != null) emoji.installDownstream();
        if (all || hidden) installHidden();
        MentionNotices notices = context.setting(MentionExtensionSettings.NOTICE)
                ? new MentionNotices(context, api) : null;
        if (notices != null) notices.install();
        if (all || hidden || emoji != null || notices != null) context.modify(api.insertion(), call -> {
            Object nativeMessage = call.argument(0);
            MessageSnapshot message;
            try { message = reader.header(nativeMessage); }
            catch (Exception failure) { context.report(failure); return call.proceed(); }
            if (notices != null && message.direction() == 0) {
                Object result = call.proceed();
                if (message.group() && message.type() != 10000 && result instanceof Number id && id.longValue() > 0) {
                    try { notices.inserted(reader.read(nativeMessage)); }
                    catch (Exception failure) { context.report(failure); }
                }
                return result;
            }
            if (message.direction() != 1 || !message.group()) return call.proceed();
            if (specified != null && specified.beforeInsert(nativeMessage, message)) {
                Object result = call.proceed();
                specified.afterInsert(result);
                return result;
            }
            try { message = reader.read(nativeMessage); }
            catch (Exception failure) { context.report(failure); return call.proceed(); }
            Replacement scope = replacement.get();
            if (scope != null && message.direction() == 1 && (message.type() & 0xffff) == 49 &&
                    message.talker().equals(scope.talker)) {
                try {
                    String source = MentionPolicy.merge(message.source(), scope.users);
                    access.call(nativeMessage, "r3", String.class, source);
                    if (!MentionPolicy.users((String) access.get(nativeMessage, "G")).equals(scope.users)) return -1L;
                } catch (Exception failure) { context.report(failure); return -1L; }
                Object result = call.proceed();
                if (result instanceof Number id && id.longValue() > 0) {
                    scope.insertedId = id.longValue();
                    if (!context.isActive()) return result;
                    String key = message.talker() + ":" + id;
                    try {
                        long now = android.os.SystemClock.elapsedRealtime();
                        pending.removeIf((expiredKey, value) -> value.expires() <= now);
                        pending.put(key, new Pending(scope.users, now + 120000),
                                256L + scope.users.stream().mapToLong(user -> 48L + user.length() * 2L).sum());
                    } catch (Exception failure) { context.report(failure); }
                }
                return result;
            }
            if (emoji != null && emoji.inScope()) return emoji.insert(call, message);
            if (scope == null && message.group() && message.direction() == 1 && message.type() == 1) {
                Long replaced = replace(message.talker(), message.content(), message.source(), null);
                if (replaced != null) return replaced;
            }
            return call.proceed();
        });
        if (api.modern && hidden && specified == null) {
            try { installTextTask(); }
            catch (Exception | LinkageError failure) { context.report(failure); }
        }
        if (emoji != null) emoji.installSender();
        if (all || hidden || context.setting(MentionExtensionSettings.HIGHLIGHT) || context.setting(MentionExtensionSettings.AVATAR) ||
                context.setting(MentionExtensionSettings.NOTICE))
            new MentionRendering(context, access, api, reader, ui).install();
        if (specified != null) {
            try { specified.install(access); }
            catch (Exception | LinkageError failure) {
                specified.close();
                context.report(failure);
            }
        }
    }
    private void installHidden() throws Exception {
        Method route = access.method(access.type("com.tencent.mm.pluginsdk.model.app.k0"), api.modern ? "W" : "U",
                access.type("com.tencent.mm.pluginsdk.model.app.s0"));
        if (route.getReturnType() != boolean.class) throw new NoSuchMethodException("AppMsg route descriptor");
        context.modify(route, call -> replacement.get() != null ? false : call.proceed());
        Method source = access.method(access.type(api.modern ? "aw1.d1" : "vu1.d1"), "a", api.messageType());
        if (source.getReturnType() != String.class) throw new NoSuchMethodException("MsgSource descriptor");
        context.modify(source, call -> {
            Object result = call.proceed();
            try {
                MessageSnapshot message = reader.header(call.argument(0));
                if (specified != null && result instanceof String text)
                    result = specified.sourceFor(message, text, call.argument(0));
                String key = message.talker() + ":" + message.id();
                Pending entry = pending.get(key);
                if (entry == null) return result;
                if (entry.expires() <= android.os.SystemClock.elapsedRealtime()) { pending.remove(key); return result; }
                if (message.group() && message.direction() == 1) return MentionPolicy.merge((String) result, entry.users());
            } catch (Exception failure) { context.report(failure); }
            return result;
        });
    }
    // 3220 fi0.p.H inserts the plain row before applying the task's atuserlist to a reloaded row.
    // Claim only the manual group text at dispatch, before the asynchronous task can insert it.
    private void installTextTask() throws Exception {
        Class<?> owner = access.type("di0.c");
        Method task = access.method(owner, "a", String.class, String.class, int.class, int.class,
                Map.class, String.class, String.class);
        if (task.getDeclaringClass() != owner || !Modifier.isStatic(task.getModifiers()) || task.getReturnType() != void.class)
            throw new NoSuchMethodException("SendTextTask dispatch descriptor");
        context.modify(task, call -> {
            if ((int) call.argument(2) != 1 || ((int) call.argument(3) & 1) == 0 || replacement.get() != null ||
                    !(call.argument(0) instanceof String room) || !room.endsWith("@chatroom") ||
                    !(call.argument(1) instanceof String text) || text.length() > 32768 || text.indexOf('@') < 0)
                return call.proceed();
            List<String> users = MessageSnapshot.manualUsers(call.argument(4));
            if (users.isEmpty()) return call.proceed();
            Long replaced = replace(room, text, (String) call.argument(6), users);
            return replaced != null ? null : call.proceed();
        });
    }
    private Long replace(String talker, String content, String originalSource, List<String> taskUsers) {
        String body = all ? MentionPolicy.body(content, command) : null;
        if (body == null && (!hidden || specified != null || content.indexOf('@') < 0)) return null;
        if (body != null && taskUsers != null) return null; // The all-members command stays on its existing route.
        boolean mainThread = Looper.myLooper() == Looper.getMainLooper();
        Replacement scope = null;
        String failureNotice;
        try {
            List<String> users;
            if (body != null) {
                users = mainThread ? api.readyMembers(talker) : api.members(talker);
                if (users.isEmpty()) {
                    api.prepareRoom(talker);
                    ui.notice("群成员尚未就绪，已保留原消息，请稍后重试");
                    return null;
                }
            } else {
                if (!mainThread) api.refreshAccount();
                List<String> mentioned = taskUsers != null ? taskUsers : MentionPolicy.users(originalSource);
                users = mentioned.stream().filter(id -> !id.equals(api.self())).distinct()
                        .collect(java.util.stream.Collectors.toList());
                List<String> names = new ArrayList<>();
                if (!mainThread && users.size() <= 16) for (String id : users) {
                    if (!id.equals("notify@all")) {
                        try { names.add(api.displayName(id)); }
                        catch (Exception failure) { context.report(failure); }
                    }
                }
                body = MentionPolicy.hidden(content, users.size(), names);
            }
            if (body == null || users.isEmpty() || api.self().isBlank() || !context.isActive()) return null;
            String source = MentionPolicy.merge(originalSource, users);
            scope = new Replacement(talker, users);
            replacement.set(scope);
            long id;
            try { id = api.sendHidden(talker, body, source); }
            finally { replacement.remove(); }
            if (id > 0) return id;
            failureNotice = "艾特名单未能写入，已保留原消息";
        } catch (Exception failure) {
            context.report(failure);
            failureNotice = "艾特扩展处理失败，已保留原消息";
        }
        // k0.O still has work after Zb succeeds. Replaying the task would insert a second, visible text.
        if (taskUsers != null && scope != null && scope.insertedId > 0) {
            ui.notice("隐藏艾特已入库，发送结果未确认，请检查会话");
            return scope.insertedId;
        }
        ui.notice(failureNotice);
        return null;
    }
}
