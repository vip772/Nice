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
    public static final int MIN_BLUR_RADIUS = 0;
    public static final int MAX_BLUR_RADIUS = 40;
    public static final int MIN_SCALE_PERCENT = 50;
    public static final int MAX_SCALE_PERCENT = 150;
    public static final int SCALE_STEP = 5;
    public static final List<Integer> TAB_INDICES = List.of(0, 1, 2, 3);
    private static final List<String> TAB_LABELS = List.of("主页", "通讯录", "发现", "我");

    public static final SettingKey<Boolean> ENABLED = bool("enabled", false);
    public static final SettingKey<Boolean> FLOATING = bool("floating", true);
    public static final SettingKey<Boolean> AUTO_HIDE = bool("auto_hide", false);
    public static final SettingKey<Boolean> BACKDROP = bool("backdrop", true);
    public static final SettingKey<Boolean> ANIMATE_PAGE_CHANGE = bool("animate_page_change", true);
    public static final SettingKey<Boolean> FINDER_BADGE = bool("finder_badge", true);
    public static final SettingKey<Boolean> NATIVE_ICONS = bool("native_icons", false);
    public static final SettingKey<Boolean> HIDE_LABELS = bool("hide_labels", false);
    public static final SettingKey<Integer> BLUR_RADIUS = key("blur_radius", Integer.class, 8,
            value -> value >= MIN_BLUR_RADIUS && value <= MAX_BLUR_RADIUS);
    public static final SettingKey<Boolean> GRAVITY_HIGHLIGHT = bool("gravity_highlight", false);
    public static final SettingKey<Integer> SCALE_PERCENT = key("scale_percent", Integer.class, 100,
            value -> value >= MIN_SCALE_PERCENT && value <= MAX_SCALE_PERCENT && value % SCALE_STEP == 0);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, FLOATING, AUTO_HIDE, BACKDROP, ANIMATE_PAGE_CHANGE, FINDER_BADGE,
            NATIVE_ICONS, HIDE_LABELS, BLUR_RADIUS, GRAVITY_HIGHLIGHT, SCALE_PERCENT);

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
