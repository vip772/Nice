package com.nice.mm.runtime.features.mention;

import android.app.Application;
import android.os.Looper;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.MentionExtensionSettings;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.runtime.platform.FeatureUi;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** One generation owns the complete extension; all native hooks use the API 102 adapter. */
public final class MentionExtensionFeature {
    private record Replacement(String talker, List<String> users) { }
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
    private final TextMentionRouting textRouting;
    private MentionExtensionFeature(FeatureContext context, Application application, TextMentionRouting textRouting) throws Exception {
        this.context = context;
        this.textRouting = textRouting;
        access = new HostReflection(context, application.getClassLoader());
        api = new WeChatMentionApi(context, access);
        reader = new MessageSnapshot.Reader(context, access, api.messageType());
        pending = context.cache();
        all = context.setting(MentionExtensionSettings.ALL);
        hidden = context.setting(MentionExtensionSettings.HIDDEN);
        command = context.setting(MentionExtensionSettings.COMMAND);
        ui = FeatureUi.open(context, application);
    }
    public static void install(FeatureContext context, Application application) throws Exception {
        install(context, application, new TextMentionRouting());
    }
    public static void install(FeatureContext context, Application application, TextMentionRouting textRouting) throws Exception {
        if (!context.setting(MentionExtensionSettings.ALL) && !context.setting(MentionExtensionSettings.HIDDEN) &&
                !context.setting(MentionExtensionSettings.EMOJI) && !context.setting(MentionExtensionSettings.HIGHLIGHT) &&
                !context.setting(MentionExtensionSettings.NOTICE) && !context.setting(MentionExtensionSettings.AVATAR)) return;
        MentionExtensionFeature runtime = new MentionExtensionFeature(context, application, textRouting);
        runtime.install();
    }
    private void install() throws Exception {
        // Account schema is resolved at installation; data access stays on a shared worker.
        context.submit(() -> { try { api.refreshAccount(); } catch (Exception failure) { context.report(failure); } });
        EmojiMentions emoji = context.setting(MentionExtensionSettings.EMOJI)
                ? new EmojiMentions(context, access, api, ui) : null;
        if (emoji != null) emoji.installDownstream();
        if (all || hidden) {
            installHidden();
            textRouting.installProvenance(context, api.messageType().getClassLoader());
        }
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
            try { message = reader.read(nativeMessage); }
            catch (Exception failure) { context.report(failure); return call.proceed(); }
            Replacement scope = replacement.get();
            if (scope != null && message.direction() == 1 && (message.type() & 0xffff) == 49 &&
                    message.talker().equals(scope.talker())) {
                try {
                    String source = MentionPolicy.merge(message.source(), scope.users());
                    access.call(nativeMessage, "r3", String.class, source);
                    if (!MentionPolicy.users((String) access.get(nativeMessage, "G")).equals(scope.users())) return -1L;
                } catch (Exception failure) { context.report(failure); return -1L; }
                Object result = call.proceed();
                if (result instanceof Number id && id.longValue() > 0 && context.isActive()) {
                    String key = message.talker() + ":" + id;
                    try { pending.removeIf((expiredKey, value) -> value.expires() <= android.os.SystemClock.elapsedRealtime()); pending.put(key, new Pending(scope.users(), android.os.SystemClock.elapsedRealtime() + 120000),
                            256L + scope.users().stream().mapToLong(user -> 48L + user.length() * 2L).sum()); }
                    catch (Exception failure) { context.report(failure); }
                }
                return result;
            }
            if (emoji != null && emoji.inScope()) return emoji.insert(call, message);
            if (scope == null && message.group() && message.direction() == 1 && message.type() == 1) {
                Long replaced = textRouting.automatic(message.talker(), message.content()) ? null : replace(message);
                if (replaced != null) return replaced;
            }
            return call.proceed();
        });
        if (emoji != null) emoji.installSender();
        if (all || hidden || context.setting(MentionExtensionSettings.HIGHLIGHT) || context.setting(MentionExtensionSettings.AVATAR) ||
                context.setting(MentionExtensionSettings.NOTICE))
            new MentionRendering(context, access, api, reader, ui).install();
        if (all) textRouting.ownCommand(context, command);
    }
    private void installHidden() throws Exception {
        Method route = access.method(access.type("com.tencent.mm.pluginsdk.model.app.k0"), "U",
                access.type("com.tencent.mm.pluginsdk.model.app.s0"));
        if (route.getReturnType() != boolean.class) throw new NoSuchMethodException("AppMsg route descriptor");
        context.modify(route, call -> replacement.get() != null ? false : call.proceed());
        Method source = access.method(access.type("vu1.d1"), "a", api.messageType());
        if (source.getReturnType() != String.class) throw new NoSuchMethodException("MsgSource descriptor");
        context.modify(source, call -> {
            Object result = call.proceed();
            try {
                MessageSnapshot message = reader.header(call.argument(0));
                String key = message.talker() + ":" + message.id();
                Pending entry = pending.get(key);
                if (entry == null) return result;
                if (entry.expires() <= android.os.SystemClock.elapsedRealtime()) { pending.remove(key); return result; }
                if (message.group() && message.direction() == 1) return MentionPolicy.merge((String) result, entry.users());
            } catch (Exception failure) { context.report(failure); }
            return result;
        });
    }
    private Long replace(MessageSnapshot message) {
        String body = all ? MentionPolicy.body(message.content(), command) : null;
        if (body == null && (!hidden || message.content().indexOf('@') < 0)) return null;
        boolean mainThread = Looper.myLooper() == Looper.getMainLooper();
        try {
            List<String> users;
            if (body != null) {
                users = mainThread ? api.readyMembers(message.talker()) : api.members(message.talker());
                if (users.isEmpty()) {
                    api.prepareRoom(message.talker());
                    ui.notice("群成员尚未就绪，已保留原消息，请稍后重试");
                    return null;
                }
            }
            else {
                if (!mainThread) api.refreshAccount();
                users = message.users().stream().filter(id -> !id.equals(api.self())).distinct().collect(java.util.stream.Collectors.toList());
                List<String> names = new ArrayList<>();
                if (!mainThread && users.size() <= 16) for (String id : users) {
                    if (!id.equals("notify@all")) {
                        try { names.add(api.displayName(id)); }
                        catch (Exception failure) { context.report(failure); }
                    }
                }
                body = MentionPolicy.hidden(message.content(), users.size(), names);
            }
            if (body == null || users.isEmpty() || api.self().isBlank() || !context.isActive()) return null;
            String source = MentionPolicy.merge(message.source(), users);
            replacement.set(new Replacement(message.talker(), users));
            long id;
            try { id = api.sendHidden(message.talker(), body, source); }
            finally { replacement.remove(); }
            if (id > 0) return id;
            ui.notice("艾特名单未能写入，已保留原消息");
        } catch (Exception failure) { context.report(failure); ui.notice("艾特扩展处理失败，已保留原消息"); }
        return null;
    }
}
