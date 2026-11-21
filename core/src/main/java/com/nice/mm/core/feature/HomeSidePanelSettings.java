package com.nice.mm.core.feature;

import com.nice.mm.core.config.*;

import java.util.*;

/** Portable, independently owned configuration for 首页侧屏. */
public final class HomeSidePanelSettings {
    public static final String ID = "home_side_panel", ROUTE = "home-side-panel", TITLE = "首页侧屏";
    private static final List<SettingKey<?>> KEYS = new ArrayList<>();
    public static final SettingKey<Boolean> ENABLE = key("enable", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> SHOW_PROFILE =
            key("show_profile", Boolean.class, true, v -> true);
    public static String limitSignature(String value) {
        Objects.requireNonNull(value);
        int end = Math.min(120, value.length());
        if (end > 0 && end < value.length() && Character.isHighSurrogate(value.charAt(end - 1)) &&
                Character.isLowSurrogate(value.charAt(end))) end--;
        return value.substring(0, end);
    }
    public static final SettingKey<String> SIGNATURE =
            key("signature", String.class, "Nice 快捷面板", v -> v.length() <= 120);
    public static final SettingKey<String> SHORTCUTS =
            key("shortcuts", String.class, "qrcode,pay,favorite", v -> v.length() <= 256);
    public static final SettingKey<Boolean> SIGNATURE_TIP_SHOWN =
            key("signature_tip_shown", Boolean.class, false, v -> true);
    public static final SettingKey<String> PANEL_OPACITY =
            key("panel_opacity", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<Boolean> PANEL_EFFECT =
            key("panel_effect", Boolean.class, false, v -> true);
    public static final SettingKey<String> PANEL_EFFECT_KIND =
            key("panel_effect_kind", String.class, "aurora", v -> v.length() <= 16);
    public static final SettingKey<Boolean> PANEL_LIGHTNING =
            key("panel_lightning", Boolean.class, false, v -> true);
    public static final SettingKey<String> PANEL_LIGHTNING_WIDTH =
            key("panel_lightning_width", String.class, "1.5", v -> finite(v, 0.5f, 6f));
    public static final SettingKey<String> PANEL_LIGHTNING_COLORS =
            key(
                    "panel_lightning_colors",
                    String.class,
                    "#63DCC8,#78A9FF,#D5A6FF",
                    v -> v.length() <= 64);
    public static final SettingKey<String> PANEL_CARD_ORDER =
            key(
                    "panel_card_order",
                    String.class,
                    "clock,photo,shortcuts,weather",
                    v -> v.length() <= 512);
    public static final SettingKey<String> EXTRA_PHOTOS =
            key("extra_photos", String.class, "", v -> v.length() <= 512);
    public static final SettingKey<Boolean> AVATAR_EFFECT_ENABLE =
            key("avatar_effect_enable", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> AVATAR_EFFECT_LIGHTNING =
            key("avatar_effect_lightning", Boolean.class, false, v -> true);
    public static final SettingKey<String> AVATAR_EFFECT_COLOR =
            key(
                    "avatar_effect_color",
                    String.class,
                    "#63DCC8,#78A9FF,#D5A6FF",
                    v -> v.length() <= 64);
    public static final SettingKey<String> AVATAR_EFFECT_WIDTH =
            key("avatar_effect_width", String.class, "1.4", v -> finite(v, 0.5f, 6f));
    public static final SettingKey<Integer> AVATAR_EFFECT_SPEED =
            key("avatar_effect_speed", Integer.class, 2400, v -> v >= 800 && v <= 8000);
    public static final SettingKey<String> WEATHER_CITY =
            key("weather_city", String.class, "", v -> v.length() <= 256);
    public static final SettingKey<String> WEATHER_LAT =
            key("weather_lat", String.class, "", v -> v.length() <= 32);
    public static final SettingKey<String> WEATHER_LON =
            key("weather_lon", String.class, "", v -> v.length() <= 32);
    public static final SettingKey<Boolean> WEATHER_SEVEN_DAY =
            key("weather_seven_day", Boolean.class, false, v -> true);
    public static final SettingKey<String> BACKGROUND =
            key(
                    "background",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_CLOCK =
            key("panel_card_enabled_clock", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_CLOCK =
            key("panel_card_opacity_clock", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO =
            key("panel_card_enabled_photo", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO =
            key("panel_card_opacity_photo", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO =
            key(
                    "photo",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_HEIGHT =
            key("photo_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_SHORTCUTS =
            key("panel_card_enabled_shortcuts", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_SHORTCUTS =
            key("panel_card_opacity_shortcuts", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_WEATHER =
            key("panel_card_enabled_weather", Boolean.class, false, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_WEATHER =
            key("panel_card_opacity_weather", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000001 =
            key("panel_card_enabled_photo_00000001", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000001 =
            key("panel_card_opacity_photo_00000001", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000001 =
            key(
                    "photo_00000001",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000001_HEIGHT =
            key("photo_00000001_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000002 =
            key("panel_card_enabled_photo_00000002", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000002 =
            key("panel_card_opacity_photo_00000002", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000002 =
            key(
                    "photo_00000002",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000002_HEIGHT =
            key("photo_00000002_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000003 =
            key("panel_card_enabled_photo_00000003", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000003 =
            key("panel_card_opacity_photo_00000003", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000003 =
            key(
                    "photo_00000003",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000003_HEIGHT =
            key("photo_00000003_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000004 =
            key("panel_card_enabled_photo_00000004", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000004 =
            key("panel_card_opacity_photo_00000004", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000004 =
            key(
                    "photo_00000004",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000004_HEIGHT =
            key("photo_00000004_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000005 =
            key("panel_card_enabled_photo_00000005", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000005 =
            key("panel_card_opacity_photo_00000005", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000005 =
            key(
                    "photo_00000005",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000005_HEIGHT =
            key("photo_00000005_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000006 =
            key("panel_card_enabled_photo_00000006", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000006 =
            key("panel_card_opacity_photo_00000006", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000006 =
            key(
                    "photo_00000006",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000006_HEIGHT =
            key("photo_00000006_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000007 =
            key("panel_card_enabled_photo_00000007", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000007 =
            key("panel_card_opacity_photo_00000007", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000007 =
            key(
                    "photo_00000007",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000007_HEIGHT =
            key("photo_00000007_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final SettingKey<Boolean> PANEL_CARD_ENABLED_PHOTO_00000008 =
            key("panel_card_enabled_photo_00000008", Boolean.class, true, v -> true);
    public static final SettingKey<String> PANEL_CARD_OPACITY_PHOTO_00000008 =
            key("panel_card_opacity_photo_00000008", String.class, "1", v -> finite(v, 0f, 1f));
    public static final SettingKey<String> PHOTO_00000008 =
            key(
                    "photo_00000008",
                    String.class,
                    "",
                    v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<Integer> PHOTO_00000008_HEIGHT =
            key("photo_00000008_height", Integer.class, 170, v -> v >= 80 && v <= 500);
    public static final List<SettingKey<?>> ALL_SETTINGS = List.copyOf(KEYS);
    public static final Map<String, SettingKey<?>> BY_SOURCE_KEY;

    static {
        var map = new LinkedHashMap<String, SettingKey<?>>();
        for (var key : KEYS) map.put(key.id().substring(ID.length() + 1), key);
        BY_SOURCE_KEY = Map.copyOf(map);
    }

    private static <T> SettingKey<T> key(
            String name, Class<T> type, T value, java.util.function.Predicate<T> validator) {
        var key =
                new SettingKey<>(
                        ID + "." + name, ID, type, value, 1, BackupPolicy.INCLUDE, validator);
        KEYS.add(key);
        return key;
    }

    private static boolean finite(String text, float low, float high) {
        try {
            float value = Float.parseFloat(text);
            return Float.isFinite(value) && value >= low && value <= high;
        } catch (NumberFormatException failure) {
            return false;
        }
    }

    private HomeSidePanelSettings() {}
}
