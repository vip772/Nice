package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.List;
/** Source homepage colour grammar. Empty means native; equal stops are kept, not collapsed. */
public final class HomeTextColorSettings {
    public static final String ID = "home_text_color";
    public static final String TITLE = "首页文字颜色";
    public static final String ROUTE = MessageTextColorSettings.GROUP_ROUTE + "/home";
    public static final int STATE_BYTES = 4 * 1024 * 1024;
    public static final SettingKey<Boolean> ENABLED = new SettingKey<>(ID + ".enabled", ID,
            Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
    public static final SettingKey<String> TITLE_COLOR = color("title");
    public static final SettingKey<String> SUBTITLE_COLOR = color("subtitle");
    public static final List<SettingKey<?>> ALL_SETTINGS = List.of(ENABLED, TITLE_COLOR, SUBTITLE_COLOR);
    private static SettingKey<String> color(String name) {
        return new SettingKey<>(ID + "." + name, ID, String.class, "", 1, BackupPolicy.INCLUDE,
                value -> value.length() <= 19 && value.equals(cleanColorSpec(value)));
    }
    public static String cleanColorSpec(String value) {
        var parts = new ArrayList<String>(2);
        for (String part : trimSource(value).split("[，,-]", -1)) {
            String color = MessageTextColorSettings.cleanColor(trimSource(part));
            if (!color.isEmpty()) parts.add(color);
            if (parts.size() == 2) break;
        }
        return String.join(",", parts);
    }
    private static String trimSource(String value) {
        if (value == null) return "";
        int start = 0, end = value.length();
        while (start < end && space(value.charAt(start))) start++;
        while (end > start && space(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }
    private static boolean space(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }
    private HomeTextColorSettings() { }
}
