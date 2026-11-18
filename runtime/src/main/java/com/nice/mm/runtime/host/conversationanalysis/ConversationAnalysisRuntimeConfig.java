package com.nice.mm.runtime.host.conversationanalysis;

import android.os.Bundle;
import java.util.List;

/** Small immutable-by-copy snapshot fed by the event-driven host refresh. */
public final class ConversationAnalysisRuntimeConfig {
    private static final List<String> IDS = List.of(
        "conversation_analysis.enabled", "conversation_analysis.active_profile",
        "conversation_analysis.context_window", "conversation_analysis.sample_limit",
        "conversation_analysis.profile_1_name", "conversation_analysis.profile_1_address",
        "conversation_analysis.profile_1_path", "conversation_analysis.profile_1_key", "conversation_analysis.profile_1_model",
        "conversation_analysis.profile_2_name", "conversation_analysis.profile_2_address",
        "conversation_analysis.profile_2_path", "conversation_analysis.profile_2_key", "conversation_analysis.profile_2_model");
    private static volatile Bundle current = defaults();
    private ConversationAnalysisRuntimeConfig() { }
    public static synchronized void configure(Bundle values) {
        Bundle next = defaults();
        if (values != null) for (String id : IDS) {
            Object value = values.get(id);
            if (value instanceof Boolean flag) next.putBoolean(id, flag);
            else if (value instanceof Integer number) next.putInt(id, number);
            else if (value instanceof String text) next.putString(id, text);
        }
        current = next;
    }
    public static Bundle snapshot() { return new Bundle(current); }
    public static boolean enabled() { return current.getBoolean("conversation_analysis.enabled", false); }
    public static int activeProfile() { return current.getInt("conversation_analysis.active_profile", 1); }
    public static int sampleLimit() { return current.getInt("conversation_analysis.sample_limit", 1500); }
    public static String contextWindow() { return current.getString("conversation_analysis.context_window", "128k"); }
    public static String profile(int index, String field, String fallback) {
        return current.getString("conversation_analysis.profile_" + index + "_" + field, fallback);
    }
    private static Bundle defaults() {
        Bundle values = new Bundle();
        values.putBoolean("conversation_analysis.enabled", false);
        values.putInt("conversation_analysis.active_profile", 1);
        values.putString("conversation_analysis.context_window", "128k");
        values.putInt("conversation_analysis.sample_limit", 1500);
        for (int i = 1; i <= 2; i++) {
            values.putString("conversation_analysis.profile_" + i + "_name", "方案" + i);
            values.putString("conversation_analysis.profile_" + i + "_address", "");
            values.putString("conversation_analysis.profile_" + i + "_path", "/chat/completions");
            values.putString("conversation_analysis.profile_" + i + "_key", "");
            values.putString("conversation_analysis.profile_" + i + "_model", "");
        }
        return values;
    }
}
