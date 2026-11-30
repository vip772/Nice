package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;
import java.util.function.Predicate;

/** Independently owned home navigation settings; page identity stays in WeChat's 0..3 space. */
public final class FloatingHomeBarSettings {
    public static final String ID = "floating_home_bar";
    public static final String TITLE = "首页悬浮底栏";
    public static final String ROUTE = "floating-extension/home-bar";
    public static final String CUSTOM_ICONS_TITLE = "自定义图标";
    public static final String CUSTOM_ICONS_ROUTE = ROUTE + "/custom-icons";
    public static final int MIN_BLUR_RADIUS = 0;
    public static final int MAX_BLUR_RADIUS = 40;
    public static final int MIN_SCALE_PERCENT = 50;
    public static final int MAX_SCALE_PERCENT = 150;
    public static final int SCALE_STEP = 5;
    public static final List<Integer> TAB_INDICES = List.of(0, 1, 2, 3);
    private static final List<String> TAB_LABELS = List.of("主页", "通讯录", "发现", "我");
    public static final int MAX_LABEL_LENGTH = 12;
    public static final int MAX_ICON_DIMENSION = 256;
    public static final long MAX_ICON_BYTES = 1024 * 1024;

    /** Appearance belongs to a fixed native page; customizing it never changes navigation identity. */
    public enum Slot {
        HOME(0, "home"), CONTACTS(1, "contacts"), DISCOVER(2, "discover"), ME(3, "me");

        private final int index;
        private final SettingKey<String> icon;
        private final SettingKey<String> label;

        Slot(int index, String name) {
            this.index = index;
            icon = key(name + "_icon", String.class, "", FloatingHomeBarSettings::validIconReference);
            label = key(name + "_label", String.class, tabLabel(index), FloatingHomeBarSettings::validLabel);
        }
        public int index() { return index; }
        public String title() { return tabLabel(index); }
        public SettingKey<String> icon() { return icon; }
        public SettingKey<String> label() { return label; }
    }
    public static final List<Slot> SLOTS = List.of(Slot.values());

    public static final SettingKey<Boolean> ENABLED = bool("enabled", false);
    public static final SettingKey<Boolean> FLOATING = bool("floating", true);
    public static final SettingKey<Boolean> AUTO_HIDE = bool("auto_hide", false);
    public static final SettingKey<Boolean> BACKDROP = bool("backdrop", true);
    public static final SettingKey<Boolean> FINDER_BADGE = bool("finder_badge", true);
    public static final SettingKey<Boolean> NATIVE_ICONS = bool("native_icons", false);
    public static final SettingKey<Boolean> CUSTOM_ICONS = bool("custom_icons", false);
    public static final SettingKey<Boolean> HIDE_LABELS = bool("hide_labels", false);
    public static final SettingKey<Integer> BLUR_RADIUS = key("blur_radius", Integer.class, 8,
            value -> value >= MIN_BLUR_RADIUS && value <= MAX_BLUR_RADIUS);
    public static final SettingKey<Integer> SCALE_PERCENT = key("scale_percent", Integer.class, 100,
            value -> value >= MIN_SCALE_PERCENT && value <= MAX_SCALE_PERCENT && value % SCALE_STEP == 0);
    public static final List<SettingKey<?>> ALL_SETTINGS = allSettings();

    private static List<SettingKey<?>> allSettings() {
        var settings = new java.util.ArrayList<SettingKey<?>>(List.of(
                ENABLED, FLOATING, AUTO_HIDE, BACKDROP, FINDER_BADGE,
                NATIVE_ICONS, CUSTOM_ICONS, HIDE_LABELS, BLUR_RADIUS, SCALE_PERCENT));
        for (Slot slot : SLOTS) {
            settings.add(slot.icon());
            settings.add(slot.label());
        }
        return List.copyOf(settings);
    }

    public static boolean validIconReference(String value) {
        return value.isEmpty() || value.matches("nice-media:[a-f0-9]{64}\\.png");
    }

    public static boolean validLabel(String value) {
        if (value.codePointCount(0, value.length()) > MAX_LABEL_LENGTH) return false;
        for (int offset = 0; offset < value.length();) {
            int codePoint = value.codePointAt(offset);
            if (Character.isISOControl(codePoint) || codePoint == 0x2028 || codePoint == 0x2029
                    || codePoint >= Character.MIN_SURROGATE && codePoint <= Character.MAX_SURROGATE) return false;
            offset += Character.charCount(codePoint);
        }
        return true;
    }

    public static String tabLabel(int wechatIndex) {
        if (!TAB_INDICES.contains(wechatIndex)) throw new IllegalArgumentException("Invalid home tab index");
        return TAB_LABELS.get(wechatIndex);
    }


    private static SettingKey<Boolean> bool(String name, boolean value) {
        return key(name, Boolean.class, value, ignored -> true);
    }

    private static <T> SettingKey<T> key(String name, Class<T> type, T value, Predicate<T> validator) {
        return new SettingKey<>(ID + "." + name, ID, type, value, 1, BackupPolicy.INCLUDE, validator);
    }

    private FloatingHomeBarSettings() { }
}
