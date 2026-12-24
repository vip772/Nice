package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.List;

/**
 * Two independent default-off masters plus five default-off send types.
 * Closing the send master only hides its children; stored values are never cleared.
 */
public final class SecureMessageSettings {
    public static final String ID = "secure_message";
    public static final String TITLE = "安全信息";
    public static final String ANTI_TITLE = "反安全消息";
    public static final String ROUTE = "secure-message";
    public static final String KEYWORDS =
            "黑科技 " + TITLE + " 安全消息 安全标记 忽略安全 " + ANTI_TITLE
                    + " 消息策略 sfn sec_msg_node 文字 图片 视频 链接 表情包";
    public static final SettingKey<Boolean> ENABLED = flag("enabled");
    public static final SettingKey<Boolean> ANTI = flag("anti");
    public static final SettingKey<Boolean> TEXT = flag("text");
    public static final SettingKey<Boolean> IMAGE = flag("image");
    public static final SettingKey<Boolean> VIDEO = flag("video");
    public static final SettingKey<Boolean> LINK = flag("link");
    public static final SettingKey<Boolean> EMOJI = flag("emoji");
    /** Either master installs; the two are mutually independent. */
    public static final List<SettingKey<Boolean>> ACTIVATION_SWITCHES = List.of(ENABLED, ANTI);
    /** The five send types are children of ENABLED and never activate on their own. */
    public static final List<SettingKey<Boolean>> SEND_TYPES = List.of(TEXT, IMAGE, VIDEO, LINK, EMOJI);
    public static final List<SettingKey<?>> ALL_SETTINGS =
            List.of(ENABLED, ANTI, TEXT, IMAGE, VIDEO, LINK, EMOJI);
    private static SettingKey<Boolean> flag(String name) {
        return new SettingKey<>(ID + "." + name, ID, Boolean.class, false, 1,
                BackupPolicy.INCLUDE, value -> true);
    }
    private SecureMessageSettings() { }
}
