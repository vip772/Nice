package com.nice.mm.core.realtail;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Source AddMsg sender selection for an already admitted incoming group message. */
public final class GroupRealNameTailMessageSender {
    public static final int MAX_PAYLOAD_CHARS = 32_768;

    // Keep source's single closing-bracket pattern: a normal CDATA leaves one ']'
    // in the capture, which source normalization removes only after selection.
    private static final Pattern CDATA_FROM = Pattern.compile(
            "<fromusername><!\\[CDATA\\[(.*?)\\]></fromusername>");
    private static final Pattern PLAIN_FROM = Pattern.compile(
            "<fromusername>(.*?)</fromusername>");

    private GroupRealNameTailMessageSender() {}

    /**
     * Uses the original AddMsg content/from and the successful stored row's room.
     * The room is only a group gate, never a sender fallback. Callers still apply
     * query ID/self validation to the returned scalar; an invalid nonempty prefix
     * deliberately does not fall through to another candidate.
     */
    public static String resolve(String content, String from, String room) {
        if (content == null || content.isEmpty() || content.length() > MAX_PAYLOAD_CHARS
                || from != null && from.length() > MAX_PAYLOAD_CHARS
                || room == null || room.length() > MAX_PAYLOAD_CHARS || !isGroup(room)) return "";

        // parseAddMsg normalizes PB from before passing it into resolveSender.
        String normalizedFrom = normalizeUsername(from);
        String sender = "";
        int prefixEnd = content.indexOf(":\n");
        if (prefixEnd > 0) sender = content.substring(0, prefixEnd);
        if (sender.isEmpty() && !isGroup(normalizedFrom)) sender = normalizedFrom;
        if (sender.isEmpty()) sender = xmlFrom(extractXml(content));
        if (sender.isEmpty()) sender = normalizedFrom;
        return normalizeUsername(sender);
    }

    private static boolean isGroup(String value) {
        return value.endsWith("@chatroom") || value.endsWith("@im.chatroom")
                || value.endsWith("@openim");
    }

    private static String extractXml(String content) {
        int index = content.indexOf(":\n");
        if (index > 0 && content.indexOf('<') > index) return content.substring(index + 2);
        return content;
    }

    private static String xmlFrom(String xml) {
        Matcher cdata = CDATA_FROM.matcher(xml);
        if (cdata.find()) return cdata.group(1);
        Matcher plain = PLAIN_FROM.matcher(xml);
        return plain.find() ? plain.group(1) : "";
    }

    /** Java String.trim(), source punctuation loop, then first-LF trimming; no Unicode trim. */
    private static String normalizeUsername(String value) {
        if (value == null || value.isEmpty()) return "";
        int first = 0;
        int last = value.length();
        while (first < last && value.charAt(first) <= ' ') first++;
        while (last > first && value.charAt(last - 1) <= ' ') last--;
        // Indices preserve the source's substring(...).trim() result without
        // allocating one intermediate string for every trailing punctuation mark.
        while (last > first && isTrailingPunctuation(value.charAt(last - 1))) {
            last--;
            while (last > first && value.charAt(last - 1) <= ' ') last--;
        }
        int newline = value.indexOf('\n', first);
        if (newline > first && newline < last) {
            last = newline;
            while (last > first && value.charAt(last - 1) <= ' ') last--;
        }
        return value.substring(first, last);
    }

    private static boolean isTrailingPunctuation(char value) {
        return value == ']' || value == ')' || value == '，' || value == ','
                || value == ';' || value == '；';
    }
}
