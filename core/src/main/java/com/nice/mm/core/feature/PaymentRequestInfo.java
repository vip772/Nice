package com.nice.mm.core.feature;

import java.util.AbstractMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.RejectedExecutionException;

/** Fixed immutable receive payload. No host objects or arbitrary fields may be retained here. */
public final class PaymentRequestInfo extends AbstractMap<String, Object> {
    private final Map<String, Object> fields;
    private final int retainedBytes;
    public PaymentRequestInfo(String sendId, String content, String nativeUrl, String requestNativeUrl,
                              String talker, int msgType, int channelId, String headImage,
                              String nickname, boolean union) {
        this(Map.ofEntries(Map.entry("sendid", safe(sendId)), Map.entry("content", safe(content)),
                Map.entry("nativeurl", safe(nativeUrl)), Map.entry("requestNativeUrl", safe(requestNativeUrl)),
                Map.entry("talker", safe(talker)), Map.entry("msgtype", msgType), Map.entry("channelid", channelId),
                Map.entry("headimg", safe(headImage)), Map.entry("nickname", safe(nickname)),
                Map.entry("isUnion", union), Map.entry("requestTalker", safe(talker))));
    }
    private PaymentRequestInfo(Map<String, Object> values) {
        int chars = 0;
        for (var entry : values.entrySet()) {
            if (entry.getValue() instanceof String text) {
                int limit = entry.getKey().equals("content") ? 32768 : 8192;
                if (text.length() > limit) throw new RejectedExecutionException("Payment request field capacity exceeded");
                chars += text.length();
            }
        }
        if (chars > 49152) throw new RejectedExecutionException("Payment request text capacity exceeded");
        retainedBytes = chars * 2 + 1024;
        fields = values;
    }
    public PaymentRequestInfo forTalker(String talker) {
        return new PaymentRequestInfo(Map.ofEntries(Map.entry("sendid", get("sendid")),
                Map.entry("content", get("content")), Map.entry("nativeurl", get("nativeurl")),
                Map.entry("requestNativeUrl", get("requestNativeUrl")), Map.entry("talker", get("talker")),
                Map.entry("msgtype", get("msgtype")), Map.entry("channelid", get("channelid")),
                Map.entry("headimg", get("headimg")), Map.entry("nickname", get("nickname")),
                Map.entry("isUnion", get("isUnion")), Map.entry("requestTalker", safe(talker))));
    }
    public String sendId() { return (String) get("sendid"); }
    public int retainedBytes() { return retainedBytes; }
    @Override public Object get(Object key) { return fields.get(key); }
    @Override public Set<Entry<String, Object>> entrySet() { return fields.entrySet(); }
    private static String safe(String value) { return value == null ? "" : value; }
}
