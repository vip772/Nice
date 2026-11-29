package com.nice.mm.runtime.host.customnotification;

import android.os.SystemClock;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.runtime.host.payment.PaymentMessagePayload;
import com.nice.mm.runtime.host.swipe.WeChatMessage;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.function.Consumer;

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
    private final PaymentMessagePayload payloads;
    private final Class<?> resultClass, messageClass;
    private final Field stored, talker, content, localId, serverId, time, kind, sent;
    private final Field source;
    CustomNotificationMessageObserver(FeatureContext feature, ClassLoader loader, Consumer<Message> consume) throws Exception {
        this.feature = feature;
        payloads = new PaymentMessagePayload(3180L, loader);
        resultClass = Class.forName("com.tencent.mm.modelbase.q0", false, loader);
        messageClass = Class.forName("com.tencent.mm.storage.e9", false, loader);
        stored = field(resultClass, "a", messageClass);
        talker = field(messageClass, "field_talker", String.class);
        content = field(messageClass, "field_content", String.class);
        localId = field(messageClass, "field_msgId", long.class);
        serverId = field(messageClass, "field_msgSvrId", long.class);
        time = field(messageClass, "field_createTime", long.class);
        kind = field(messageClass, "field_type", int.class);
        sent = field(messageClass, "field_isSend", int.class);
        source = field(messageClass, "G", String.class); // inherited im.c8.G, verified 3180 msgSource.
        feature.modify(payloads.resultEntryPoint(), call -> {
            Object result = call.proceed();
            if (feature.isActive() && resultClass.isInstance(result)) {
                try {
                    Message snapshot = snapshot(stored.get(result));
                    if (snapshot != null) consume.accept(snapshot);
                } catch (Exception failure) { feature.report(failure); }
            }
            return result;
        });
    }
    Message snapshot(Object message) throws Exception {
        if (!feature.isActive() || !messageClass.isInstance(message)) return null;
        String chat = text(talker, message, 512);
        String body = text(content, message, 32768);
        String metadata = text(source, message, 32768);
        long id = localId.getLong(message), server = serverId.getLong(message);
        if (chat.isBlank() || body.isEmpty() || id < 0 || sent.getInt(message) != 0) return null;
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
    static String text(Field field, Object owner, int maximum) throws IllegalAccessException {
        return bounded((String) field.get(owner), maximum);
    }
    static String bounded(String value, int maximum) {
        if (value == null) return "";
        if (value.length() > maximum) throw new IllegalArgumentException("Notification text capacity");
        return value;
    }
}
