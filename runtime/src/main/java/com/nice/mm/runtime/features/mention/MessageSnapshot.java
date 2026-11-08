package com.nice.mm.runtime.features.mention;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.MentionPolicy;
import java.lang.reflect.Field;
import java.util.List;

/** Immutable bounded message data; schema is resolved once at installation. */
record MessageSnapshot(long id, long serverId, long time, int type, int direction,
                       String talker, String content, String source) {
    boolean group() { return talker.endsWith("@chatroom"); }
    List<String> users() { return MentionPolicy.users(source); }
    String sender() {
        int end = content.indexOf(":\n");
        return end > 0 && end < 256 ? content.substring(0, end) : "";
    }
    String body() {
        int end = content.indexOf(":\n");
        return direction == 0 && end > 0 && end < 256 ? content.substring(end + 2) : content;
    }
    static final class Reader {
        private final Field id, server, time, type, direction, talker, content, source, reserved;
        Reader(FeatureContext context, HostAccess access, Class<?> message) throws Exception {
            if (!context.isActive()) throw new IllegalStateException("Closed generation");
            id = access.field(message, "field_msgId");
            server = access.field(message, "field_msgSvrId");
            time = access.field(message, "field_createTime");
            type = access.field(message, "field_type");
            direction = access.field(message, "field_isSend");
            talker = access.field(message, "field_talker");
            content = access.field(message, "field_content");
            source = access.field(message, "G");
            reserved = access.field(message, "field_reserved");
        }
        MessageSnapshot read(Object nativeMessage) throws IllegalAccessException {
            String msgSource = string(source.get(nativeMessage), 131072);
            if (MentionPolicy.users(msgSource).isEmpty()) {
                String fallback = string(reserved.get(nativeMessage), 131072);
                if (!MentionPolicy.users(fallback).isEmpty()) msgSource = fallback;
            }
            return new MessageSnapshot(id.getLong(nativeMessage), server.getLong(nativeMessage),
                    time.getLong(nativeMessage), type.getInt(nativeMessage), direction.getInt(nativeMessage),
                    string(talker.get(nativeMessage), 256), string(content.get(nativeMessage), 32768),
                    msgSource);
        }
        private String string(Object value, int limit) {
            return value instanceof String text && text.length() <= limit ? text : "";
        }
    }
}
