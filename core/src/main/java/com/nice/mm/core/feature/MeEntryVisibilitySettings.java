package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Function;

/** Seven independent default-off visibility options, all included in Nice configuration backups. */
public final class MeEntryVisibilitySettings {
    public static final String ID = "me_entry_visibility";
    public static final String TITLE = "隐藏条目";
    public static final String ROUTE = "hidden-entries";
    public static final long STATE_BYTES = 128L * 1024;
    public static final SettingKey<Boolean> FAVORITE = toggle("favorite");
    public static final SettingKey<Boolean> MOMENTS = toggle("moments");
    public static final SettingKey<Boolean> WORKS = toggle("works");
    public static final SettingKey<Boolean> CARDS = toggle("cards");
    public static final SettingKey<Boolean> EMOJI = toggle("emoji");
    public static final SettingKey<Boolean> COMPUTER = toggle("computer");
    public static final SettingKey<Boolean> VOICE = toggle("voice");
    public static final List<SettingKey<Boolean>> SWITCHES =
            List.of(FAVORITE, MOMENTS, WORKS, CARDS, EMOJI, COMPUTER, VOICE);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.copyOf(SWITCHES);

    /** Only preference keys verified by the source for WeChat 8.0.78 MoreTabUI/b5.xml. */
    public enum Entry {
        FAVORITE(MeEntryVisibilitySettings.FAVORITE, "收藏", "settings_mm_favorite"),
        MOMENTS(MeEntryVisibilitySettings.MOMENTS, "朋友圈", "settings_my_album"),
        WORKS(MeEntryVisibilitySettings.WORKS, "作品", "settings_my_finder_album", "settings_my_finder_and_biz"),
        CARDS(MeEntryVisibilitySettings.CARDS, "小店与卡包", "settings_mm_cardpackage", "settings_mm_cardpackage_new"),
        EMOJI(MeEntryVisibilitySettings.EMOJI, "表情", "settings_emoji_store");

        public final SettingKey<Boolean> key;
        public final String title;
        public final List<String> nativeKeys;

        Entry(SettingKey<Boolean> key, String title, String... nativeKeys) {
            this.key = key;
            this.title = title;
            this.nativeKeys = List.of(nativeKeys);
        }
    }

    public static Set<String> hiddenKeys(Function<SettingKey<Boolean>, Boolean> enabled) {
        Set<String> keys = new LinkedHashSet<>();
        for (Entry entry : Entry.values()) {
            if (Boolean.TRUE.equals(enabled.apply(entry.key))) keys.addAll(entry.nativeKeys);
        }
        return Set.copyOf(keys);
    }

    private static SettingKey<Boolean> toggle(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1,
                BackupPolicy.INCLUDE, value -> true);
    }

    private MeEntryVisibilitySettings() { }
}
