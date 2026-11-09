package com.nice.mm.core.feature;

import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Protocol policy ported from pl MentionAllCommand / HiddenAtText / HiddenAtSource. */
public final class MentionPolicy {
    public static final String MARKER = "\u2063\u2060\u2063";
    private static final Pattern AT = Pattern.compile("<atuserlist(?:\\s[^>]*)?>([\\s\\S]*?)</atuserlist>");
    private static final Pattern AT_ALL = Pattern.compile(
            "<atall>(?:<!\\[CDATA\\[)?(true|[1-9][0-9]*)(?:\\]\\]>)?</atall>", Pattern.CASE_INSENSITIVE);
    private MentionPolicy() { }
    /** Host rows may carry seconds; tolerate delivery skew without accepting history. */
    public static long messageMillis(long time) {
        if (time <= 0) return 0;
        return time < 100_000_000_000L ? time * 1000 : time;
    }
    public static boolean fresh(long time, long started, long now) {
        long millis = messageMillis(time);
        return millis >= started - 10_000 && millis >= now - 300_000 && millis <= now + 300_000;
    }
    public static String body(String content, String command) {
        if (!content.startsWith(command) || (content.length() > command.length() &&
                !Character.isWhitespace(content.charAt(command.length())))) return null;
        String body = content.substring(command.length()).stripLeading();
        return body.isBlank() ? "\u200B" : body;
    }
    public static List<String> recipients(Collection<String> members, String self) {
        if (self.isBlank()) return List.of();
        LinkedHashSet<String> result = new LinkedHashSet<>();
        for (String member : members) {
            if (member.equals(self) || member.isBlank() || member.equals("notify@all") ||
                    member.equals("weixin") || member.equals("filehelper")) continue;
            if (!validId(member)) throw new IllegalArgumentException("Invalid recipient");
            result.add(member);
            if (result.size() == 499) break;
        }
        return List.copyOf(result);
    }
    private static boolean validId(String id) {
        return !id.isBlank() && id.length() <= 256 && id.chars().noneMatch(c ->
                ",<>&]\\\"'".indexOf(c) >= 0 || Character.isWhitespace(c) || Character.isISOControl(c));
    }
    /** Preserve wire order and repetitions for matching visible mention ranges. */
    /** 0: unrelated/announcement; 1: self; 2: all. Mirrors pl's reminder classifier. */
    public static int noticeKind(String source, String content, String self) {
        if (source == null || source.length() > 131072 || self == null || self.isBlank()) return 0;
        source = source.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
        int quote = source.indexOf("<refermsg>");
        if (quote >= 0) source = source.substring(0, quote);
        String lower = source.toLowerCase(java.util.Locale.ROOT);
        if (lower.contains("announcement@all")) return 0;
        List<String> ids = users(source);
        if (lower.contains("notify@all") || ids.stream().anyMatch(id -> id.equalsIgnoreCase("all") || id.equalsIgnoreCase("@all"))) return 2;
        Matcher flag = AT_ALL.matcher(source);
        if (flag.find()) return 2;
        if (ids.stream().noneMatch(id -> id.equalsIgnoreCase(self))) return 0;
        String own = content == null ? "" : content;
        int quoted = own.indexOf("<refermsg>");
        if (quoted >= 0) own = own.substring(0, quoted);
        for (String name : List.of("所有人", "all", "everyone", "全員", "모두"))
            if (own.toLowerCase(java.util.Locale.ROOT).contains("@" + name + "\u2005")) return 2;
        return 1;
    }
    public static String messageSource(String text) {
        if (text == null || text.length() > 131072) return "";
        String own = text.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
        int quote = own.indexOf("<refermsg>");
        if (quote >= 0) own = own.substring(0, quote);
        int begin = own.indexOf("<msgsource"), end = own.indexOf("</msgsource>");
        return begin >= 0 && end > begin ? own.substring(begin, end + 12) : "";
    }
    public static List<String> users(String source) {
        if (source == null || source.length() > 131072) return List.of();
        source = source.replace("&lt;", "<").replace("&gt;", ">").replace("&amp;", "&");
        int quote = source.indexOf("<refermsg>");
        if (quote >= 0) source = source.substring(0, quote);
        Matcher match = AT.matcher(source);
        if (!match.find()) return List.of();
        String body = match.group(1).replace("<![CDATA[", "").replace("]]>", "");
        List<String> result = new ArrayList<>();
        for (String id : body.split("[,;| ]+", 501)) {
            id = id.trim();
            if (validId(id) && result.size() < 499) result.add(id);
        }
        return List.copyOf(result);
    }
    public static String merge(String original, List<String> users) {
        if (users.isEmpty() || users.size() > 499 || users.stream().anyMatch(id -> !validId(id)))
            throw new IllegalArgumentException("Invalid recipients");
        String node = "<atuserlist><![CDATA[" + String.join(",", users) + "]]></atuserlist>";
        String source = original == null ? "" : original.trim();
        if (source.isEmpty()) return "<msgsource>" + node + "</msgsource>";
        if (source.length() > 131072 || !source.startsWith("<msgsource>") || !source.endsWith("</msgsource>"))
            throw new IllegalArgumentException("Unknown MsgSource envelope");
        return AT.matcher(source).replaceAll("").replace("</msgsource>", node + "</msgsource>");
    }
    public static String hidden(String content, int count, Collection<String> names) {
        if (count <= 0 || content.length() > 32768) return null;
        List<String> sorted = names.stream().filter(n -> !n.isEmpty()).distinct()
                .sorted((a, b) -> Integer.compare(b.length(), a.length())).collect(java.util.stream.Collectors.toList());
        StringBuilder out = new StringBuilder();
        int removed = 0;
        for (int i = 0; i < content.length();) {
            if (content.charAt(i) != '@') { out.append(content.charAt(i++)); continue; }
            int end = content.indexOf('\u2005', i + 1);
            if (end > i + 1 && !emailAt(content, i, content.substring(i + 1, end))) {
                i = end + 1; removed++; continue;
            }
            String found = null;
            for (String name : sorted) {
                int after = i + 1 + name.length();
                if (content.startsWith(name, i + 1) && (after == content.length() ||
                        Character.isWhitespace(content.charAt(after)) ||
                        "，。！？：；、,.!?;:()（）[]【】".indexOf(content.charAt(after)) >= 0) &&
                        !emailAt(content, i, name)) { found = name; break; }
            }
            if (found == null) { out.append(content.charAt(i++)); continue; }
            i += found.length() + 1;
            if (i < content.length() && content.charAt(i) == ' ') i++;
            removed++;
        }
        if (removed < count) return null;
        return out.toString().isBlank() ? "\u200B" : out.toString();
    }
    private static boolean emailAt(String content, int at, String token) {
        return at > 0 && (Character.isLetterOrDigit(content.charAt(at - 1)) ||
                "._%+-".indexOf(content.charAt(at - 1)) >= 0) &&
                token.matches("[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)+(?:\\s.*)?");
    }
    public static String xml(String title, String source) {
        return "<msg><appmsg><title>" + title.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;") +
                "</title><type>57</type></appmsg>" + source + "</msg>";
    }
    /** Cross-generation avatar metadata: no message text, source XML or recipient list. */
    public record AvatarSummary(boolean announcement, boolean all, int count, String single) {
        public String label(String self, boolean incoming) {
            if (announcement) return "";
            if (all) return "@所有人";
            if (count == 0) return "";
            return incoming && !self.isBlank() && count == 1 && single.equalsIgnoreCase(self)
                    ? "@我" : "@" + count + "人";
        }
    }
    public static AvatarSummary avatarSummary(List<String> users) {
        if (users.contains("announcement@all")) return new AvatarSummary(true, false, 0, "");
        if (users.contains("notify@all")) return new AvatarSummary(false, true, 0, "");
        LinkedHashSet<String> unique = new LinkedHashSet<>(users);
        return new AvatarSummary(false, false, unique.size(), unique.size() == 1 ? unique.iterator().next() : "");
    }
    public static String label(List<String> users, String self, boolean incoming) {
        return avatarSummary(users).label(self, incoming);
    }
}
