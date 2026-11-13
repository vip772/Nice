package com.nice.mm.runtime.host.media;

import java.util.Locale;
import java.util.Map;
import java.util.regex.Pattern;

/** Immutable worker-local message. XML is never captured by AddMsg hooks or retained for retries. */
record CacheMessage(long localId, long serverId, String talker, int type, int isSend, String content, String imagePath) {
    private record TagRule(Pattern cdata, Pattern plain) {
        TagRule(String name) {
            this(Pattern.compile("<" + name + ">\\s*<!\\[CDATA\\[(.*?)]]>\\s*</" + name + ">", Pattern.CASE_INSENSITIVE | Pattern.DOTALL),
                    Pattern.compile("<" + name + ">(.*?)</" + name + ">", Pattern.CASE_INSENSITIVE | Pattern.DOTALL));
        }
    }
    private static final Map<String, TagRule> TAGS = java.util.stream.Stream.of(
            "type", "fileext", "title", "filename", "attachid", "length", "totallen")
            .collect(java.util.stream.Collectors.toUnmodifiableMap(name -> name, TagRule::new));
    static int normalize(int type) {
        if (type <= 0 || type >>> 16 == 0) return type;
        int low8 = type & 255, low16 = type & 65535;
        if (low16 == 10000 || low16 == 10002) return low16;
        return low8 != 0 && low16 == low8 ? low8 : type;
    }
    boolean accepts(String mode) {
        if (isSend != 0) return false;
        int kind = normalize(type);
        if (kind == 3 || kind == 43) return true;
        if (kind != 49) return false;
        String body = body();
        long subtype = number(tag(body, "type"));
        if (subtype > 0 ? subtype != 6 : !contains(body, "<fileext>") && !contains(body, "<filename>") && !contains(body, "<cdnattachurl>")) return false;
        if ("media".equals(mode)) return false;
        if (!"media_pdf".equals(mode)) return true;
        String ext = tag(body, "fileext");
        if (ext.isBlank()) {
            String title = tag(body, "title");
            if (title.isBlank()) title = tag(body, "filename");
            int dot = title.lastIndexOf('.');
            ext = dot < 0 ? "" : title.substring(dot + 1);
        }
        ext = ext.trim();
        if (ext.startsWith(".")) ext = ext.substring(1);
        return ext.equalsIgnoreCase("pdf");
    }
    private static boolean contains(String source, String value) { return source.toLowerCase(Locale.ROOT).contains(value); }
    String body() {
        int prefix = content.indexOf(":\n");
        return (talker.endsWith("@chatroom") || talker.endsWith("@im.chatroom")) && prefix > 0 ? content.substring(prefix + 2) : content;
    }
    /** Source parser prefers CDATA matches, then the first plain case-insensitive tag. */
    static String tag(String xml, String name) {
        if (xml == null || xml.isBlank()) return "";
        TagRule rule = TAGS.get(name);
        if (rule == null) throw new IllegalArgumentException("Unregistered cache XML tag");
        var cdata = rule.cdata().matcher(xml);
        if (cdata.find()) return cdata.group(1);
        var plain = rule.plain().matcher(xml);
        return plain.find() ? plain.group(1).trim() : "";
    }
    static long number(String value) { try { return Long.parseLong(value.trim()); } catch (NumberFormatException ignored) { return 0; } }
}
