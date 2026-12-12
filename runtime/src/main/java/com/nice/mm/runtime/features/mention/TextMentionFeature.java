package com.nice.mm.runtime.features.mention;

import android.app.Application;
import android.content.Intent;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.feature.MentionPolicy;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.mention.NativeTextMentionSource;
import com.nice.mm.runtime.platform.SingleFeatureNotice;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.Map;
import static com.nice.mm.runtime.host.mention.NativeTextMentionSource.AT_LIST;

/** The 3180 chat composer worker, not a generic outgoing-message or network hook. */
public final class TextMentionFeature implements DeferredCleanup {
    private static final int MAX_WORKERS = 2;
    private static final int NATIVE_SOURCE_FLAG = 1;
    private static final int ART_SMILEY_RESULT = 207;
    private final FeatureContext context;
    private final SingleFeatureNotice notice;
    private final TextMentionRouting routing;
    private final Object generation = new Object();
    private final ThreadLocal<Boolean> artResult = new ThreadLocal<>();
    private final Field group, body, source, flag;
    private boolean closed;
    private int inFlight;

    private TextMentionFeature(FeatureContext context, Application application, TextMentionRouting routing,
                               Class<?> worker) throws Exception {
        this.context = context;
        notice = new SingleFeatureNotice(context, application, "艾特文本未发送：群成员未就绪、超过上限或发送繁忙，请重试");
        this.routing = routing;
        group = TextMentionRouting.field(worker, "m", String.class);
        body = TextMentionRouting.field(worker, "n", String.class);
        source = TextMentionRouting.field(worker, "p", Map.class);
        flag = TextMentionRouting.field(worker, "o", int.class);
    }

    public static void install(FeatureContext context, Application application, TextMentionRouting routing) throws Exception {
        var loader = application.getClassLoader();
        var worker = TextMentionRouting.type(loader, "com.tencent.mm.ui.chatting.component.pm");
        var composer = TextMentionRouting.type(loader, "com.tencent.mm.ui.chatting.component.om");
        var run = worker.getDeclaredMethod("run");
        if (!Runnable.class.isAssignableFrom(worker) || Modifier.isStatic(run.getModifiers()) || run.getReturnType() != void.class)
            throw new NoSuchMethodException("Text send worker descriptor");
        var art = composer.getDeclaredMethod("Q", int.class, int.class, Intent.class);
        if (Modifier.isStatic(art.getModifiers()) || art.getReturnType() != void.class)
            throw new NoSuchMethodException("Art smiley result descriptor");
        var runtime = new TextMentionFeature(context, application, routing, worker);
        context.own(runtime);
        context.modify(run, runtime::dispatch);
        context.modify(art, runtime::excludeArtResult);
    }
    @SuppressWarnings("unchecked") // The chat worker's native source is a Map<String, String>.
    private Object excludeArtResult(FeatureInvocation call) throws Throwable {
        if (!Integer.valueOf(ART_SMILEY_RESULT).equals(call.argument(0)) || artResult.get() != null) return call.proceed();
        artResult.set(Boolean.TRUE);
        try { return call.proceed(); }
        finally { artResult.remove(); }
    }


    private Object dispatch(FeatureInvocation call) throws Throwable {
        Object worker = call.receiver();
        if (artResult.get() != null) return call.proceed();
        String room, text;
        Map<String, String> map;
        int flags;
        try {
            room = (String) group.get(worker);
            text = (String) body.get(worker);
            map = (Map<String, String>) source.get(worker);
            flags = flag.getInt(worker);
        } catch (ReflectiveOperationException failure) {
            context.report(failure);
            return call.proceed();
        }
        // Preserve special sends, redirected targets, and the native/manual mention list.
        if (room == null || !room.endsWith("@chatroom") || text == null || text.isEmpty() ||
                map != null && map.containsKey(AT_LIST) || routing.hasCommand(text))
            return call.proceed();
        if (!enter()) { notice.post(); return null; }
        try {
            String roster;
            try {
                HostEnvironment.requireWorker();
                roster = context.withCapability(HostDomains.DIRECTORY, directory -> {
                    String account = directory.account();
                    Object db = directory.databaseIdentity();
                    var members = directory.members(db, room);
                    if (!members.contains(account)) throw new IllegalStateException("Text mention group unavailable");
                    var recipients = MentionPolicy.completeRecipients(members, account);
                    if (recipients.isEmpty() || !context.isActive() || !account.equals(directory.account()) ||
                            db != directory.databaseIdentity()) throw new IllegalStateException("Text mention roster unavailable");
                    return "<![CDATA[" + String.join(",", recipients) + "]]>";
                });
            } catch (Exception failure) {
                if (context.isActive()) { context.report(failure); notice.post(); }
                return null;
            }
            if (!context.isActive()) return null;
            if (routing.hasCommand(text)) return call.proceed();
            // The native worker reads these fields inside run(); writing them here is the only
            // injection point that survives the host's own constructor dispatch.
            try {
                var merged = map == null ? new NativeTextMentionSource(Map.of(), generation)
                        : new NativeTextMentionSource(map, generation);
                merged.put(AT_LIST, roster);
                source.set(worker, merged);
                flag.setInt(worker, flags | NATIVE_SOURCE_FLAG);
            } catch (ReflectiveOperationException failure) {
                context.report(failure);
                notice.post();
                return null;
            }
            // Legacy insertion is synchronous here. Deferred branches recover provenance from the native argument.
            return routing.withSource(call, source.get(worker), room, text);
        } finally { leave(); }
    }

    private synchronized boolean enter() {
        if (closed || !context.isActive() || inFlight >= MAX_WORKERS) return false;
        inFlight++;
        return true;
    }

    private synchronized void leave() { inFlight--; }

    @Override public synchronized boolean cleanupComplete() { return closed && inFlight == 0; }

    @Override public synchronized void close() {
        closed = true;
        notice.close();
    }
}
