package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.Collectors;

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
    private static final String DEFAULT_TABS = "0,1,2,3";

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
    public static final SettingKey<String> TAB_ORDER = key("tab_order", String.class, DEFAULT_TABS,
            value -> validTabSequence(value, true));
    public static final SettingKey<String> ENABLED_TABS = key("enabled_tabs", String.class, DEFAULT_TABS,
            value -> validTabSequence(value, false));

    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(
            ENABLED, FLOATING, AUTO_HIDE, BACKDROP, ANIMATE_PAGE_CHANGE, FINDER_BADGE,
            NATIVE_ICONS, HIDE_LABELS, BLUR_RADIUS, GRAVITY_HIGHLIGHT, SCALE_PERCENT,
            TAB_ORDER, ENABLED_TABS);

    /** Preserve valid first occurrences and append missing logical pages, as in the source. */
    public static List<Integer> normalizedTabOrder(String rawOrder) {
        var result = new LinkedHashSet<>(normalizedEnabledTabIndices(rawOrder));
        result.addAll(TAB_INDICES);
        return List.copyOf(result);
    }

    /** Empty is intentional: disabling every page hides the entire bottom bar. */
    public static Set<Integer> normalizedEnabledTabIndices(String rawEnabled) {
        var result = new LinkedHashSet<Integer>();
        if (rawEnabled != null) {
            for (String token : rawEnabled.split(",", -1)) {
                try {
                    int index = Integer.parseInt(token);
                    if (TAB_INDICES.contains(index)) result.add(index);
                } catch (NumberFormatException ignored) {
                    // Corrupt legacy tokens never change another page's identity.
                }
            }
        }
        return Collections.unmodifiableSet(result);
    }

    public static List<Integer> visibleTabIndices(String rawOrder, String rawEnabled) {
        Set<Integer> enabled = normalizedEnabledTabIndices(rawEnabled);
        var result = new ArrayList<Integer>(TAB_INDICES.size());
        for (int index : normalizedTabOrder(rawOrder)) {
            if (enabled.contains(index)) result.add(index);
        }
        return List.copyOf(result);
    }

    /** Canonical complete order for the page-management transaction. */
    public static String tabOrder(List<Integer> indices) {
        String value = sequence(indices);
        if (!TAB_ORDER.accepts(value)) throw new IllegalArgumentException("Invalid home tab order");
        return value;
    }

    /** Retains selection insertion order and permits an empty selection. */
    public static String enabledTabs(Collection<Integer> indices) {
        String value = sequence(indices);
        if (!ENABLED_TABS.accepts(value)) throw new IllegalArgumentException("Invalid home tab selection");
        return value;
    }

    public static String tabLabel(int wechatIndex) {
        if (!TAB_INDICES.contains(wechatIndex)) throw new IllegalArgumentException("Invalid home tab index");
        return TAB_LABELS.get(wechatIndex);
    }

    private static String sequence(Collection<Integer> indices) {
        if (indices == null || indices.stream().anyMatch(value -> value == null))
            throw new IllegalArgumentException("Missing home tab indices");
        return indices.stream().map(String::valueOf).collect(Collectors.joining(","));
    }

    private static boolean validTabSequence(String value, boolean complete) {
        if (value.length() > DEFAULT_TABS.length() || complete && value.length() != DEFAULT_TABS.length())
            return false;
        if (value.isEmpty()) return !complete;
        String[] tokens = value.split(",", -1);
        if (complete && tokens.length != TAB_INDICES.size()) return false;
        int seen = 0;
        for (String token : tokens) {
            if (token.length() != 1 || token.charAt(0) < '0' || token.charAt(0) > '3') return false;
            int mask = 1 << (token.charAt(0) - '0');
            if ((seen & mask) != 0) return false;
            seen |= mask;
        }
        return !complete || seen == 0b1111;
    }

    private static SettingKey<Boolean> bool(String name, boolean value) {
        return key(name, Boolean.class, value, ignored -> true);
    }

    private static <T> SettingKey<T> key(String name, Class<T> type, T value, Predicate<T> validator) {
        return new SettingKey<>(ID + "." + name, ID, type, value, 1, BackupPolicy.INCLUDE, validator);
    }

    private FloatingHomeBarSettings() { }
}
