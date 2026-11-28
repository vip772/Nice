package com.nice.mm.core.feature;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.List;
/** Independent input hints; statistics are transient, configuration is backed up. */
public final class InputHintSettings {
    public static final String ID = "input_hint", TITLE = "输入框提示", ROUTE = "input-hint";
    public static final String DEFAULT_TEMPLATE = "今日已发${totalMsg}条";
    public static final String DEFAULT_COLOR = "#FF3B82F6";
    public static final int MAX_TEMPLATE = 4096, MAX_MESSAGES = 65536;
    public static final long STATE_BYTES = 20L * 1024 * 1024;
    public static final List<String> VARIABLES = List.of("totalMsg", "textMsg", "textWord", "emojiMsg", "transferMsg", "redBagMsg", "fileMsg");
    public static final List<String> LABELS = List.of("消息总数", "文本消息", "文本字数", "表情消息", "转账消息", "红包消息", "文件消息");
    public static final SettingKey<Boolean> ENABLED = bool("enabled", false);
    public static final SettingKey<Boolean> STATISTICS = bool("statistics", true);
    public static final SettingKey<String> TEMPLATE = new SettingKey<>(ID + ".template", ID, String.class,
            DEFAULT_TEMPLATE, 1, BackupPolicy.INCLUDE, value -> value.length() <= MAX_TEMPLATE);
    public static final List<SettingKey<String>> COLORS;
    public static final List<SettingKey<?>> ALL_SETTINGS;
    static {
        List<SettingKey<String>> colors = new ArrayList<>();
        for (String variable : VARIABLES) for (String side : List.of("start", "end"))
            colors.add(new SettingKey<>(ID + ".color_" + variable.toLowerCase(java.util.Locale.ROOT) + "_" + side, ID, String.class,
                    DEFAULT_COLOR, 1, BackupPolicy.INCLUDE, value -> value.matches("#[0-9a-fA-F]{8}")));
        COLORS = List.copyOf(colors);
        List<SettingKey<?>> all = new ArrayList<>(List.of(ENABLED, STATISTICS, TEMPLATE));
        all.addAll(COLORS); ALL_SETTINGS = List.copyOf(all);
    }
    private static SettingKey<Boolean> bool(String name, boolean fallback) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, fallback, 1, BackupPolicy.INCLUDE, value -> true);
    }
    private InputHintSettings() { }
}
