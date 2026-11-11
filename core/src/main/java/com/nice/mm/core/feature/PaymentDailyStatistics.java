package com.nice.mm.core.feature;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.Map;

/** Daily counters are committed with the existing idempotent persistent event. */
public final class PaymentDailyStatistics {
    private PaymentDailyStatistics() { }

    public static Map<String, Object> record(PaymentSettingSnapshot snapshot, Boolean success, int fen, String day) {
        boolean sameDay = day.equals(snapshot.getString("hb_stats_day", ""));
        int count = sameDay ? snapshot.getInt("hb_stats_today", 0) : 0;
        int amount = sameDay ? snapshot.getInt("hb_stats_today_amount", 0) : 0;
        Map<String, Object> changes = new HashMap<>();
        if (success == null) {
            changes.put("hb_stats_amount", snapshot.getInt("hb_stats_amount", 0) + fen);
            amount += fen;
        } else if (success) {
            changes.put("hb_stats_count", snapshot.getInt("hb_stats_count", 0) + 1);
            count++;
        } else {
            changes.put("hb_stats_failed", snapshot.getInt("hb_stats_failed", 0) + 1);
        }
        changes.put("hb_stats_day", day);
        changes.put("hb_stats_today", count);
        changes.put("hb_stats_today_amount", amount);
        return Map.copyOf(changes);
    }

    public static String today() { return LocalDate.now().toString(); }
}