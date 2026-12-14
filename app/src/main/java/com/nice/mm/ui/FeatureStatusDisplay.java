package com.nice.mm.ui;

/** Presentation-only filtering; the complete host status remains in diagnostics. */
public final class FeatureStatusDisplay {
    private FeatureStatusDisplay() { }

    /** Returns null when neither configuration nor host feedback needs a status row. */
    public static String line(String title, boolean configuredEnabled, String hostState) {
        String feedback = switch (hostState == null ? "" : hostState) {
            case "DISABLED" -> "已停用";
            case "FAILED" -> "安装或清理失败";
            case "UNSUPPORTED" -> "当前微信构建、进程或必需能力不支持";
            case "PARTIAL" -> "部分能力不可用";
            default -> null;
        };
        if (feedback == null) return configuredEnabled ? null : title + "：配置已关闭";
        return title + "：" + (configuredEnabled ? "" : "配置已关闭 · ") + "微信最近反馈：" + feedback;
    }
}
