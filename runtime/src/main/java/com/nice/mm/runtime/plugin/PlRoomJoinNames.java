package com.nice.mm.runtime.plugin;

import com.nice.mm.runtime.host.HostDirectory;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.RejectedExecutionException;
import java.util.regex.Pattern;

/** Local system-notice supplement. No stored body, raw XML or synthetic member callback. */
final class PlRoomJoinNames {
    private static final String[] JOIN = {"加入了群聊", "joined the group chat", "invited", "邀请", "二维码", "scan the qr code", "通过扫描"};
    private static final String[] LEAVE = {"移出了群聊", "removed from the group chat", "退出了群聊", "left the group chat"};
    // Preserve the source traversal priority, not just physical document order.
    private static final String USER = "\\busername=\"([^\"]+)\"";
    private static final String NAME = "\\bname=\"([^\"]+)\"";
    private static final String NICK = "\\bnickname=\"([^\"]+)\"";
    private static final String ATTRS = "[^<>]*";
    private static final Pattern[] PAIRS = {
        pair("<link\\b" + ATTRS + NAME + ATTRS + USER),
        pair("<link\\b" + ATTRS + USER + ATTRS + NAME),
        pair("<member\\b" + ATTRS + NICK + ATTRS + USER),
        pair("<member\\b" + ATTRS + USER + ATTRS + NICK),
        pair(USER + "[^>]{0,160}?" + NAME),
        pair(NAME + "[^>]{0,160}?" + USER)
    };
    private PlRoomJoinNames() {}

    static boolean systemType(int type) {
        return type > 0 && ((type & 0xffff) == 10000 || (type & 0xffff) == 10002);
    }

    static Map<String, String> from(String room, String content) {
        if (!HostDirectory.isScriptChatroom(room) || content == null || content.length() > 32768) return Map.of();
        int prefix = content.indexOf(":\n");
        String xml = prefix > 0 && content.indexOf('<') > prefix ? content.substring(prefix + 2) : content;
        String lower = content.toLowerCase(Locale.ROOT); // The XML view is a slice of this body.
        if (!containsAny(lower, JOIN) || containsAny(lower, LEAVE)) return Map.of();
        var names = new LinkedHashMap<String, String>();
        collect(xml, room, names);
        if (xml != content) collect(content, room, names);
        names.entrySet().removeIf(entry -> entry.getValue().isEmpty() || entry.getKey().equals(entry.getValue()));
        return names;
    }

    private static Pattern pair(String regex) { return Pattern.compile(regex, Pattern.CASE_INSENSITIVE); }

    private static void collect(String source, String room, Map<String, String> names) {
        for (int i = 0; i < PAIRS.length; i++) {
            var matches = PAIRS[i].matcher(source);
            boolean userFirst = i == 1 || i == 3 || i == 4;
            while (matches.find()) {
                String id = decode(matches.group(userFirst ? 1 : 2));
                String name = decode(matches.group(userFirst ? 2 : 1));
                if (id.isEmpty() || id.length() > 512 || room.equals(id) || HostDirectory.isScriptChatroom(id)
                        || name.length() > 4096 || i >= 4 && (name.isEmpty() || names.containsKey(id))) continue;
                if (!names.containsKey(id) && names.size() >= 128)
                    throw new RejectedExecutionException("PL join notice name capacity");
                names.put(id, name);
            }
        }
    }

    private static String decode(String text) {
        return PlScriptCompatibility.trimSpaces(text.replace("\046lt;", "<").replace("\046gt;", ">")
                .replace("\046quot;", "\"").replace("\046apos;", "'").replace("\046amp;", "&"));
    }

    private static boolean containsAny(String text, String[] terms) {
        for (String term : terms) if (text.contains(term)) return true;
        return false;
    }
}
