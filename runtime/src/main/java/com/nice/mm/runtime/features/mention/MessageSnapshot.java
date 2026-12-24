package com.nice.mm.runtime.features.mention;

import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.host.HostReflection;
import com.nice.mm.core.feature.MentionPolicy;
import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

/** Immutable bounded message data; schema is resolved once at installation. */
record MessageSnapshot(long id, long serverId, long time, int type, int direction,
                       String talker, String content, String source) {
    boolean group() { return talker.endsWith("@chatroom"); }
    List<String> users() { return MentionPolicy.users(source); }
    static List<String> manualUsers(Object source) {
        Object value = source instanceof Map<?, ?> map ? map.get("atuserlist") : null;
        return value instanceof String at && at.length() <= 131000
                ? MentionPolicy.users("<atuserlist>" + at + "</atuserlist>") : List.of();
    }

    String sender() {
        int end = content.indexOf(":\n");
        return end > 0 && end < 256 ? content.substring(0, end) : "";
    }
    String body() {
        int end = content.indexOf(":\n");
        return direction == 0 && end > 0 && end < 256 ? content.substring(end + 2) : content;
    }
    static final class Reader {
        private final Field id, server, time, type, direction, talker, content, source, reserved, buffer;
        Reader(FeatureContext context, HostReflection access, Class<?> message) throws Exception {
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
            buffer = access.field(message, "field_lvbuffer");
        }
        MessageSnapshot header(Object nativeMessage) throws IllegalAccessException {
            return new MessageSnapshot(id.getLong(nativeMessage), server.getLong(nativeMessage),
                    time.getLong(nativeMessage), type.getInt(nativeMessage), direction.getInt(nativeMessage),
                    string(talker.get(nativeMessage), 256), "", "");
        }
        String talker(Object nativeMessage) throws IllegalAccessException { return string(talker.get(nativeMessage), 256); }
        String msgSource(Object nativeMessage) throws IllegalAccessException { return (String) source.get(nativeMessage); }
        int type(Object nativeMessage) throws IllegalAccessException { return type.getInt(nativeMessage); }
        int direction(Object nativeMessage) throws IllegalAccessException { return direction.getInt(nativeMessage); }
        MessageSnapshot read(Object nativeMessage) throws IllegalAccessException {
            String text = string(content.get(nativeMessage), 32768);
            String msgSource = string(source.get(nativeMessage), 131072);
            boolean hasUsers = !MentionPolicy.users(msgSource).isEmpty();
            if (!hasUsers) {
                String embedded = MentionPolicy.messageSource(text);
                if (!embedded.isEmpty()) {
                    msgSource = embedded;
                    hasUsers = !MentionPolicy.users(msgSource).isEmpty();
                }
            }
            if (!hasUsers) {
                String fallback = string(reserved.get(nativeMessage), 131072);
                if (!MentionPolicy.users(fallback).isEmpty()) { msgSource = fallback; hasUsers = true; }
            }
            if (!hasUsers && buffer.get(nativeMessage) instanceof byte[] bytes && bytes.length <= 131072) {
                int begin = indexOf(bytes, SOURCE_START, 0);
                int end = begin < 0 ? -1 : indexOf(bytes, SOURCE_END, begin + SOURCE_START.length);
                if (end > begin) msgSource = new String(bytes, begin, end + SOURCE_END.length - begin,
                        java.nio.charset.StandardCharsets.UTF_8);
            }
            return new MessageSnapshot(id.getLong(nativeMessage), server.getLong(nativeMessage),
                    time.getLong(nativeMessage), type.getInt(nativeMessage), direction.getInt(nativeMessage),
                    string(talker.get(nativeMessage), 256), text,
                    msgSource);
        }
        private static final byte[] SOURCE_START = "<msgsource".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        private static final byte[] SOURCE_END = "</msgsource>".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        private static int indexOf(byte[] bytes, byte[] token, int start) {
            for (int i = start; i <= bytes.length - token.length; i++) {
                int j = 0;
                while (j < token.length && bytes[i + j] == token[j]) j++;
                if (j == token.length) return i;
            }
            return -1;
        }
        private String string(Object value, int limit) {
            return value instanceof String text && text.length() <= limit ? text : "";
        }
    }
}
