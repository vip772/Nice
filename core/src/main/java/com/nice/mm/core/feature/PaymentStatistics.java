package com.nice.mm.core.feature;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Base64;
import java.util.Map;

/** Source-compatible counter mutations and privacy-preserving persistent amount identities. */
public final class PaymentStatistics {
    private PaymentStatistics() { }
    /** Same normalization, rounding and signed narrowing as the source reflector. */
    public static int amountToFen(String amount) {
        if (amount == null || amount.isEmpty()) return 0;
        try {
            String normalized = amount.replaceAll("[^0-9.\\-]", "");
            if (normalized.isEmpty()) return 0;
            return (int) Math.round(Double.parseDouble(normalized) * 100.0d);
        } catch (NumberFormatException invalid) { return 0; }
    }
    public static Map<String, Object> success(PaymentSettingSnapshot fresh) {
        return Map.of("hb_stats_count", fresh.getInt("hb_stats_count", 0) + 1,
                "hb_stats_today", fresh.getInt("hb_stats_today", 0) + 1);
    }
    public static Map<String, Object> failure(PaymentSettingSnapshot fresh) {
        return Map.of("hb_stats_failed", fresh.getInt("hb_stats_failed", 0) + 1);
    }
    /** Preserve original sendId-first / literal-URL-fallback identity, without storing native URLs. */
    public static String amountIdentity(String nativeUrl) {
        if (nativeUrl == null || nativeUrl.isEmpty()) throw new IllegalArgumentException("Missing packet identity");
        String id = parameter(nativeUrl, "sendid");
        if (id.isEmpty()) id = parameter(nativeUrl, "sendId");
        String key = "hb_amount_" + (id.isEmpty() ? nativeUrl : "sendid_" + id);
        try {
            return Base64.getUrlEncoder().withoutPadding().encodeToString(
                    MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }
    /** Separate event domains while retaining sendId-first packet identity. */
    public static String eventIdentity(String kind, String nativeUrl) {
        if (!kind.equals("success") && !kind.equals("failure") && !kind.equals("amount"))
            throw new IllegalArgumentException("Invalid statistic event kind");
        return amountIdentity(kind + ":" + amountIdentity(nativeUrl));
    }
    private static String parameter(String url, String key) {
        String prefix = key + "=";
        int start = url.indexOf('?');
        start = start >= 0 ? start + 1 : 0;
        while (start < url.length()) {
            int end = url.indexOf('&', start);
            if (end < 0) end = url.length();
            if (url.startsWith(prefix, start)) return url.substring(start + prefix.length(), end);
            start = end + 1;
        }
        return "";
    }
    public static void validateIdentity(String identity) {
        if (identity == null || !identity.matches("[A-Za-z0-9_-]{43}"))
            throw new IllegalArgumentException("Invalid amount identity");
    }
}
