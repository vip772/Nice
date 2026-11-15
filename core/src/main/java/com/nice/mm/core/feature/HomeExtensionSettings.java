package com.nice.mm.core.feature;
import com.nice.mm.core.config.*;
import java.util.*;
/** Independent homepage configuration and immutable, portable attachment references. */
public final class HomeExtensionSettings {
    public static final String ID = "home_extension", ROUTE = "home-extension", TITLE = "首页扩展";
    private static final List<SettingKey<?>> KEYS = new ArrayList<>();
    public static final SettingKey<Boolean> ENABLED = key("enable", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> CALENDAR = key("calendar", Boolean.class, true, v -> true);
    public static final SettingKey<Boolean> CALENDAR_EFFECT = key("calendar_effect", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> RECENT = key("recent", Boolean.class, true, v -> true);
    public static final SettingKey<Boolean> AVATAR_ORBIT = key("avatar_orbit", Boolean.class, true, v -> true);
    public static final SettingKey<Boolean> FAVORITES = key("favorites", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> WEATHER = key("weather", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> WEATHER_SEVEN_DAY = key("weather_seven_day", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> MUSIC = key("music", Boolean.class, false, v -> true);
    public static final SettingKey<Boolean> PHOTO = key("photo", Boolean.class, false, v -> true);
    public static final SettingKey<Integer> CALENDAR_EFFECT_STYLE = key("calendar_effect_style", Integer.class, 0, v -> v >= 0 && v <= 2);
    public static final SettingKey<Integer> CALENDAR_ALPHA = key("calendar_alpha", Integer.class, 75, v -> v >= 0 && v <= 100);
    public static final SettingKey<Integer> ORBIT_SIZE = key("orbit_size", Integer.class, 5, v -> v >= 2 && v <= 10);
    public static final SettingKey<Integer> ORBIT_GAP = key("orbit_gap", Integer.class, 4, v -> v >= 2 && v <= 12);
    public static final SettingKey<Integer> RECENT_ALPHA = key("recent_alpha", Integer.class, 75, v -> v >= 0 && v <= 100);
    public static final SettingKey<Integer> WEATHER_ALPHA = key("weather_alpha", Integer.class, 100, v -> v >= 0 && v <= 100);
    public static final SettingKey<Integer> MUSIC_ALPHA = key("music_alpha", Integer.class, 100, v -> v >= 0 && v <= 100);
    public static final SettingKey<Integer> MUSIC_STYLE = key("music_style", Integer.class, 1, v -> v >= 1 && v <= 3);
    public static final SettingKey<Integer> MUSIC_STYLE_TWO_HEIGHT = key("music_style_two_height", Integer.class, 105, v -> v >= 80 && v <= 500);
    public static final SettingKey<Integer> MUSIC_LYRIC_ALPHA = key("music_lyric_alpha", Integer.class, 100, v -> v >= 0 && v <= 100);
    public static final SettingKey<Integer> MUSIC_LYRIC_X = key("music_lyric_x", Integer.class, 0, v -> v >= -3000 && v <= 3000);
    public static final SettingKey<Integer> MUSIC_LYRIC_Y = key("music_lyric_y", Integer.class, 100, v -> v >= -3000 && v <= 3000);
    public static final SettingKey<Integer> PHOTO_HEIGHT = key("photo_height", Integer.class, 180, v -> v >= 80 && v <= 500);
    public static final SettingKey<Integer> PHOTO_WIDTH = key("photo_width", Integer.class, 100, v -> v >= 30 && v <= 100);
    public static final SettingKey<Integer> PHOTO_ALPHA = key("photo_alpha", Integer.class, 100, v -> v >= 0 && v <= 100);
    public static final SettingKey<String> ORBIT_COLOR = key("orbit_color", String.class, "#63DCC8,#78A9FF,#D5A6FF", v -> v.length() <= 64);
    public static final SettingKey<String> FAVORITE_IDS = key("favorite_ids", String.class, "", v -> v.length() <= 4200 && (v.isBlank() || (v.split(",", -1).length <= 8 && Arrays.stream(v.split(",", -1)).allMatch(s -> !s.isBlank() && s.length() <= 512))));
    public static final SettingKey<String> GREETING = key("greeting", String.class, "愿你今天也有好心情", v -> v.length() <= 120);
    public static final SettingKey<String> ORDER = key("order", String.class, "calendar,contacts,photo,weather,music", v -> v.length() <= 128);
    public static final SettingKey<String> WEATHER_CITY = key("weather_city", String.class, "", v -> v.length() <= 256);
    public static final SettingKey<String> WEATHER_LAT = key("weather_lat", String.class, "", v -> v.length() <= 32);
    public static final SettingKey<String> WEATHER_LON = key("weather_lon", String.class, "", v -> v.length() <= 32);
    public static final SettingKey<String> MUSIC_LYRIC_COLOR = key("music_lyric_color", String.class, "#FFFFFF,#FFFFFF,#FFFFFF", v -> v.length() <= 64);
    public static final SettingKey<String> TRACK_TITLE = key("title", String.class, "", v -> v.length() <= 512);
    public static final SettingKey<String> ARTIST = key("artist", String.class, "", v -> v.length() <= 512);
    public static final SettingKey<String> URL = key("url", String.class, "", v -> v.length() <= 8192);
    public static final SettingKey<String> COVER = key("cover", String.class, "", v -> v.length() <= 8192);
    public static final SettingKey<String> LYRIC = key("lyric", String.class, "", v -> v.length() <= 131072);
    public static final SettingKey<String> SOURCE = key("source", String.class, "QQ音乐", v -> v.length() <= 128);
    public static final SettingKey<String> SOURCE_ID = key("source_id", String.class, "", v -> v.length() <= 512);
    public static final SettingKey<String> MUSIC_FAVORITES = key("music_favorites", String.class, "[]", v -> v.length() <= 262144);
    public static final SettingKey<String> TRANSFORMS = key("transforms", String.class, "{}", v -> v.length() <= 16384);
    public static final SettingKey<String> HOME_EXTENSION_PHOTO = key("home_extension_photo", String.class, "", v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> HOME_CALENDAR_BACKGROUND = key("home_calendar_background", String.class, "", v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> HOME_MUSIC_AVATAR = key("home_music_avatar", String.class, "", v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> HOME_MUSIC_THREE_AVATAR = key("home_music_three_avatar", String.class, "", v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    public static final SettingKey<String> HOME_MUSIC_STYLE2_BACKGROUND = key("home_music_style2_background", String.class, "", v -> v.isEmpty() || v.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}"));
    /** Non-persistent validation contract for the shared pipe-delimited picker. */
    public static final SettingKey<String> CONTACT_SELECTION = new SettingKey<>(
            "home_extension.picker", ID, String.class, "", 1, BackupPolicy.EXCLUDE_EPHEMERAL,
            v -> v.isEmpty() || (v.split("\\|", -1).length <= 8 && Arrays.stream(v.split("\\|", -1)).allMatch(id -> !id.isBlank() && id.length() <= 512 && !id.contains(","))));
    public static final List<SettingKey<?>> ALL_SETTINGS = List.copyOf(KEYS);
    public static final Map<String, SettingKey<?>> BY_SOURCE_KEY;
    static { var map = new LinkedHashMap<String,SettingKey<?>>(); for (var key : KEYS) map.put(key.id().substring(ID.length()+1), key); BY_SOURCE_KEY = Map.copyOf(map); }
    private static <T> SettingKey<T> key(String name, Class<T> type, T value, java.util.function.Predicate<T> validator) {
        var key = new SettingKey<>(ID+"."+name, ID, type, value, 1, BackupPolicy.INCLUDE, validator); KEYS.add(key); return key;
    }
    public static List<String> favorites(String value) { return Arrays.stream(value.split(",")).filter(s -> !s.isBlank()).distinct().toList(); }
    private HomeExtensionSettings() { }
}
