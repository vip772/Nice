package com.nice.mm.core.feature;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
/** Bounded, host-independent expansion of pl-compatible recall placeholders. */
public final class NoticeTemplate {
    public static final String NAME = "{name}";
    public static final String CONTENT = "{content}";
    public static final String SEND_TIME = "{sendTime}";
    public static final String RECALL_TIME = "{recallTime}";
    private static final java.util.regex.Pattern TOKENS = java.util.regex.Pattern.compile("\\{(name|content|sendTime|recallTime)\\}");
    private NoticeTemplate() { }
    public static String expand(String template, String name, String content, long sendTime, long recallTime,
                                String format, Locale locale) {
        if (template == null || template.length() > 200 || locale == null) throw new IllegalArgumentException("Template");
        String safeFormat = AntiRecallSettings.validNoticeTimeFormat(format) ? format : "yyyy-MM-dd HH:mm:ss";
        java.util.regex.Matcher matcher = TOKENS.matcher(template);
        StringBuffer result = new StringBuffer();
        while (matcher.find()) {
            String value = switch (matcher.group(1)) {
                case "name" -> safe(name); case "content" -> safe(content);
                case "sendTime" -> time(sendTime, safeFormat, locale); default -> time(recallTime, safeFormat, locale);
            };
            matcher.appendReplacement(result, java.util.regex.Matcher.quoteReplacement(value));
        }
        matcher.appendTail(result);
        return result.toString();
    }
    private static String safe(String value) { return value == null ? "" : value.substring(0, Math.min(4096, value.length())).replaceAll("[\\p{Cntrl}]", " "); }
    private static String time(long value, String format, Locale locale) {
        if (value <= 0) return "";
        try { return new SimpleDateFormat(format, locale).format(new Date(value)); }
        catch (IllegalArgumentException invalid) {
            return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", locale).format(new Date(value));
        }
    }
}
