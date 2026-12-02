package com.nice.mm.runtime.host.groupleave;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Detached source-compatible notice formatting and system-message invitation parsing. */
public final class GroupLeaveNoticeText {
    public static final int MAX_TEXT = 65536;
    private static final Pattern TAG = Pattern.compile("<(?:link|member)\\b[^>]*>", Pattern.CASE_INSENSITIVE);
    private static final Pattern ATTRIBUTE = Pattern.compile("([A-Za-z0-9_:-]+)\\s*=\\s*\"([^\"]*)\"");
    private static final Pattern XML_TAG = Pattern.compile("<[^>]+>");
    private static final Pattern TOKEN = Pattern.compile("%(?:displayName|groupNickname|userName|remarkName|groupName|time|userWxid|inviterName|inviterWxid|inviterGroupNickname|inviteeName|inviteeWxid|inviteeGroupNickname|inviteCount)%");
    private static final String[] JOINED = {"加入了群聊", "joined the group chat", "join the group chat"};
    private static final String[] LEFT = {"移出了群聊", "退出了群聊", "left the group chat", "removed from the group chat"};

    public record MemberDisplay(String groupNickname, String nickname, String remark, String member) {
        public MemberDisplay {
            groupNickname = cleanName(groupNickname, member);
            nickname = cleanName(nickname, member);
            remark = cleanName(remark, member);
        }
        public String primaryName() {
            String group = groupNickname.equals(remark) ? "" : groupNickname;
            return first(group, nickname, remark, member);
        }
        public String displayName() {
            String primary = primaryName();
            StringBuilder text = new StringBuilder(primary);
            if (!groupNickname.isEmpty() && !nickname.isEmpty() && !primary.equals(nickname))
                text.append('(').append(nickname).append(')');
            if (!remark.isEmpty() && !remark.equals(primary) && !remark.equals(first(nickname, member)))
                text.append('[').append(remark).append(']');
            return text.toString();
        }
        public String inviteName() { return first(remark, groupNickname, nickname, member); }
    }
    public record InviteMember(String member, String name) { }

    public static String leave(String template, String color, String groupName, MemberDisplay member, long now) {
        return render(template, color, Map.of(
                "%displayName%", member.displayName(), "%groupNickname%", member.groupNickname(),
                "%userName%", member.nickname(), "%remarkName%", member.remark(),
                "%groupName%", groupName, "%time%", time(now)), Map.of("%userWxid%", member.member()));
    }
    public static String invite(String template, String color, String groupName, MemberDisplay inviter,
                                MemberDisplay invitee, int count, long now) {
        return render(template, color, Map.of(
                "%inviterName%", inviter.inviteName(), "%inviterGroupNickname%", inviter.groupNickname(),
                "%inviteeName%", invitee.inviteName(), "%inviteeGroupNickname%", invitee.groupNickname(),
                "%inviteCount%", Integer.toString(Math.max(1, count)), "%groupName%", groupName,
                "%time%", time(now)), Map.of("%inviterWxid%", inviter.member(), "%inviteeWxid%", invitee.member()));
    }
    private static String render(String template, String color, Map<String, String> values, Map<String, String> links) {
        Matcher matcher = TOKEN.matcher(template);
        StringBuffer result = new StringBuffer(template.length());
        while (matcher.find()) {
            String token = matcher.group();
            String member = links.get(token);
            String replacement = member == null ? (values.containsKey(token) ? escapeXml(values.get(token)) : token)
                    : "<_wc_custom_link_ color=\"" + escapeXml(color) + "\" href=\""
                    + escapeXml(GroupLeaveLinks.profileUri(member)) + "\">" + escapeXml(member) + "</_wc_custom_link_>";
            matcher.appendReplacement(result, Matcher.quoteReplacement(replacement));
            if (result.length() > 262144) throw new IllegalArgumentException("Notice output capacity");
        }
        matcher.appendTail(result);
        if (result.length() > 262144) throw new IllegalArgumentException("Notice output capacity");
        return result.toString();
    }

    /** Only call for detached type-10000 messages whose talker was verified as this group. */
    public static List<InviteMember> members(String room, String content, String xml) {
        if (content == null || xml == null || content.length() > MAX_TEXT || xml.length() > MAX_TEXT)
            throw new IllegalArgumentException("Invitation source capacity");
        var members = new LinkedHashMap<String, InviteMember>();
        collect(room, xml, members);
        collect(room, content, members);
        return List.copyOf(members.values());
    }
    public static boolean looksLikeInvite(String raw) {
        String text = decodeXml(raw).toLowerCase(Locale.ROOT);
        return (text.contains("邀请") || text.contains("invited")) && contains(text, JOINED) && !contains(text, LEFT);
    }
    public static boolean looksLikeJoin(String raw) {
        String text = decodeXml(raw).toLowerCase(Locale.ROOT);
        return !contains(text, LEFT) && (contains(text, JOINED) || text.contains("加入群聊") || text.contains("二维码")
                || text.contains("通过扫描") || text.contains("scan the qr code") || text.contains("invited"));
    }
    private static void collect(String room, String source, Map<String, InviteMember> members) {
        collectDecoded(room, source, members);
        String decoded = decodeXml(source);
        if (!decoded.equals(source)) collectDecoded(room, decoded, members);
    }
    private static void collectDecoded(String room, String source, Map<String, InviteMember> members) {
        Matcher tags = TAG.matcher(source);
        while (tags.find()) {
            var attributes = new LinkedHashMap<String, String>();
            Matcher attrs = ATTRIBUTE.matcher(tags.group());
            while (attrs.find()) attributes.put(attrs.group(1).toLowerCase(Locale.ROOT), decodeXml(attrs.group(2)).trim());
            String member = attributes.getOrDefault("username", "");
            if (!validMember(room, member) || members.containsKey(member)) continue;
            if (members.size() == 64) throw new IllegalArgumentException("Invitation member capacity");
            String name = first(attributes.get("name"), attributes.get("nickname"));
            if (name.isEmpty()) {
                int end = source.toLowerCase(Locale.ROOT).indexOf("</link>", tags.end());
                if (end > tags.end()) name = decodeXml(XML_TAG.matcher(source.substring(tags.end(), end)).replaceAll("")).trim();
            }
            if (name.length() > 4096) throw new IllegalArgumentException("Invitation name capacity");
            members.put(member, new InviteMember(member, name));
        }
    }
    public static boolean validMember(String room, String value) {
        if (value == null || value.isBlank() || value.length() > 512 || value.equals(room) || value.equals("notify@all")
                || value.endsWith("@chatroom") || value.endsWith("@im.chatroom")) return false;
        for (int i = 0; i < value.length(); i++) {
            char ch = value.charAt(i);
            if (Character.isWhitespace(ch) || Character.isISOControl(ch) || "<>\"'|/?#%&".indexOf(ch) >= 0) return false;
        }
        return true;
    }
    public static boolean validRoom(String room) {
        return room != null && room.length() <= 512 && (room.endsWith("@chatroom") || room.endsWith("@im.chatroom"));
    }
    public static String escapeXml(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;");
    }
    public static String decodeXml(String value) {
        return value.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'").replace("&amp;", "&");
    }
    private static boolean contains(String value, String[] needles) {
        for (String needle : needles) if (value.contains(needle)) return true;
        return false;
    }
    private static String cleanName(String name, String member) {
        if (name == null) return "";
        String value = name.trim();
        if (value.length() > 4096) throw new IllegalArgumentException("Notice name capacity");
        return value.equals(member) || value.equals("null") ? "" : value;
    }
    private static String first(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return "";
    }
    private static String time(long now) { return new SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.getDefault()).format(new Date(now)); }
    private GroupLeaveNoticeText() { }
}
