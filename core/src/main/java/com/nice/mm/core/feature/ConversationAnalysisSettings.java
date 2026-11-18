package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

/** Persistent configuration for group conversation analysis. API keys are never exported. */
public final class ConversationAnalysisSettings {
    public static final String ID = "conversation_analysis";
    public static final String TITLE = "群聊分析";
    public static final String ROUTE = "conversation-analysis";
    public static final int PROFILE_COUNT = 2;

    public static final SettingKey<Boolean> ENABLED = key("enabled", Boolean.class, false, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<Integer> ACTIVE_PROFILE = key("active_profile", Integer.class, 1, BackupPolicy.INCLUDE, value -> value >= 1 && value <= PROFILE_COUNT);
    public static final SettingKey<String> CONTEXT_WINDOW = key("context_window", String.class, "128k", BackupPolicy.INCLUDE,
            value -> List.of("128k", "256k", "512k", "1m", "2m").contains(value));
    public static final SettingKey<Integer> SAMPLE_LIMIT = key("sample_limit", Integer.class, 1500, BackupPolicy.INCLUDE, value -> value >= 1 && value <= 1500);
    public static final SettingKey<String> NAME_1 = profile("name", 1, "方案1", BackupPolicy.INCLUDE, value -> value.length() <= 80);
    public static final SettingKey<String> ADDRESS_1 = profile("address", 1, "", BackupPolicy.INCLUDE, value -> value.length() <= 2048);
    public static final SettingKey<String> PATH_1 = profile("path", 1, "/chat/completions", BackupPolicy.INCLUDE, value -> value.length() <= 512);
    public static final SettingKey<String> KEY_1 = profile("key", 1, "", BackupPolicy.EXCLUDE_SENSITIVE, value -> value.length() <= 4096);
    public static final SettingKey<String> MODEL_1 = profile("model", 1, "", BackupPolicy.INCLUDE, value -> value.length() <= 512);
    public static final SettingKey<String> NAME_2 = profile("name", 2, "方案2", BackupPolicy.INCLUDE, value -> value.length() <= 80);
    public static final SettingKey<String> ADDRESS_2 = profile("address", 2, "", BackupPolicy.INCLUDE, value -> value.length() <= 2048);
    public static final SettingKey<String> PATH_2 = profile("path", 2, "/chat/completions", BackupPolicy.INCLUDE, value -> value.length() <= 512);
    public static final SettingKey<String> KEY_2 = profile("key", 2, "", BackupPolicy.EXCLUDE_SENSITIVE, value -> value.length() <= 4096);
    public static final SettingKey<String> MODEL_2 = profile("model", 2, "", BackupPolicy.INCLUDE, value -> value.length() <= 512);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, ACTIVE_PROFILE, CONTEXT_WINDOW, SAMPLE_LIMIT,
            NAME_1, ADDRESS_1, PATH_1, KEY_1, MODEL_1, NAME_2, ADDRESS_2, PATH_2, KEY_2, MODEL_2);

    public static List<SettingKey<String>> profile(int id) {
        if (id == 1) return List.of(NAME_1, ADDRESS_1, PATH_1, KEY_1, MODEL_1);
        if (id == 2) return List.of(NAME_2, ADDRESS_2, PATH_2, KEY_2, MODEL_2);
        throw new IllegalArgumentException("Invalid AI profile");
    }

    private static SettingKey<String> profile(String field, int id, String value, BackupPolicy policy, Predicate<String> validator) {
        return key("profile_" + id + "_" + field, String.class, value, policy, validator);
    }
    private static <T> SettingKey<T> key(String name, Class<T> type, T value, BackupPolicy policy, Predicate<T> validator) {
        return new SettingKey<>(ID + "." + name, ID, type, value, 1, policy, validator);
    }
    private ConversationAnalysisSettings() { }
}