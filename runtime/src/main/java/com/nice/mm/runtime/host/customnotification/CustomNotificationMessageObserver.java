package com.nice.mm.runtime.host.customnotification;

import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.swipe.WeChatMessage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;

/** Successful AddMsg result only: q0.a is copied synchronously; no host object escapes the hook. */
final class CustomNotificationMessageObserver {
    static final int MAX_PENDING = 64;
    static final int MAX_CHARS = 256 * 1024;
    record Message(String talker, String content, String source, long localId, long serverId,
                   long createTime, int type, int isSend, long observedAt) {
        int characters() { return talker.length() + content.length() + source.length(); }
        WeChatMessage model(String account) {
            return new WeChatMessage(localId, serverId, type, 0, isSend, createTime, talker, content,
                    "", "", "", 0, source, account);
        }
    }
    private final FeatureContext feature;
    private final CustomNotificationRuntime runtime;
    private final Class<?> resultClass, messageClass;
    private final Field stored, talker, content, localId, serverId, time, kind, sent;
    private final Field source;
    CustomNotificationMessageObserver(FeatureContext feature, CustomNotificationTargets targets, CustomNotificationRuntime runtime) throws Exception {
        this.feature = feature; this.runtime = runtime;
        resultClass = targets.type("com.tencent.mm.modelbase.q0");
        messageClass = targets.message();
        // The successful result is sufficient. Do not resolve the raw payload or subscribe to c.
        Method entry = targets.exact("com.tencent.mm.plugin.messenger.foundation.a2", "b", resultClass, true,
                targets.type("com.tencent.mm.modelbase.p0"), targets.type(targets.modern ? "gd5.e55" : "pc5.p35"),
                targets.type(targets.modern ? "gp3.e5" : "tn3.e5"));
        stored = field(resultClass, "a", messageClass);
        talker = field(messageClass, "field_talker", String.class);
        content = field(messageClass, "field_content", String.class);
        localId = field(messageClass, "field_msgId", long.class);
        serverId = field(messageClass, "field_msgSvrId", long.class);
        time = field(messageClass, "field_createTime", long.class);
        kind = field(messageClass, "field_type", int.class);
        sent = field(messageClass, "field_isSend", int.class);
        source = field(messageClass, "G", String.class);
        if (source.getDeclaringClass() != targets.type(targets.modern ? "lm.d8" : "im.c8"))
            throw new NoSuchFieldException("Notification source owner");
        feature.modify(entry, call -> {
            Object result = call.proceed();
            if (feature.isActive() && resultClass.isInstance(result)) {
                try {
                    Message snapshot = snapshot(stored.get(result));
                    if (snapshot != null) runtime.receive(snapshot, true);
                } catch (Exception failure) { feature.report(failure); }
            }
            return result;
        });
    }
    Message snapshot(Object message) throws Exception { return snapshot(message, null); }
    Message snapshot(Object message, String expectedTalker) throws Exception {
        if (!feature.isActive() || !messageClass.isInstance(message)) return null;
        String chat = (String) talker.get(message);
        if (expectedTalker != null && !expectedTalker.equals(chat) || runtime.rule(chat) == null) return null;
        // Host messages (including large XML and our own sent messages) are not config
        // input. Refuse an oversized snapshot before retaining/parsing it; leave native
        // notification ownership intact rather than turning normal input into a lifecycle error.
        long id = localId.getLong(message), server = serverId.getLong(message);
        if (id < 0 || sent.getInt(message) != 0) return null;
        String body = (String) content.get(message);
        String metadata = (String) source.get(message);
        if (!fits(body, 32768) || !fits(metadata, 32768) || body == null || body.isEmpty()) return null;
        if (metadata == null) metadata = "";
        return new Message(chat, body, metadata, id, server, time.getLong(message), kind.getInt(message),
                sent.getInt(message), SystemClock.elapsedRealtime());
    }
    static Field field(Class<?> owner, String name, Class<?> type) throws Exception {
        Field field = HostReflection.findField(owner, name);
        if (field.getType() != type || java.lang.reflect.Modifier.isStatic(field.getModifiers()))
            throw new NoSuchFieldException("Notification field signature");
        field.setAccessible(true);
        return field;
    }
    static boolean fits(String value, int maximum) { return value == null || value.length() <= maximum; }
    /** Display-only prefix. Never truncate message XML, source metadata or identity fields. */
    static String preview(String value, int maximum) {
        if (value == null) return "";
        if (value.length() <= maximum) return value;
        int end = maximum;
        if (end > 0 && Character.isHighSurrogate(value.charAt(end - 1))
                && Character.isLowSurrogate(value.charAt(end))) end--;
        return value.substring(0, end);
    }
    static String bounded(String value, int maximum) {
        if (value == null) return "";
        if (value.length() > maximum) throw new IllegalArgumentException("Notification text capacity");
        return value;
    }
}
