package com.nice.mm.core.realtail;

/** Plain-text counterpart of the group suffix; spans and native visibility stay with the renderer. */
public final class GroupRealNameTailText {
    private GroupRealNameTailText() {}

    public static String suffix(
            String masked, boolean prefixEnabled, String prefix,
            boolean showGender, int gender, boolean showRegion, String region,
            String male, String female, String unknown) {
        String tail = GroupRealNameTailRules.displayTail(masked, prefixEnabled, prefix);
        // pl never displays gender/region alone when no real-name result is available.
        if (tail.isEmpty()) return "";
        StringBuilder result = new StringBuilder("(").append(tail);
        if (showGender) {
            String label = GroupRealNameTailRules.cleanLabel(
                    gender == 1 ? male : gender == 2 ? female : unknown);
            if (!label.isEmpty()) result.append(' ').append(label);
        }
        if (showRegion) {
            String place = cleanRegion(region);
            if (!place.isEmpty()) result.append(' ').append(place);
        }
        return result.append(')').toString();
    }

    /** The contact display-name fallback is supplied by the runtime before this composition. */
    public static String compose(String nickname, String suffix) {
        String name = GroupRealNameTailRules.trim(nickname);
        if (name.startsWith("微信用户(") || name.startsWith("微信用户（")) return name;
        if (name.isEmpty()) name = "\u00a0";
        return suffix == null || suffix.isEmpty() ? name : name + " " + suffix;
    }

    public static String cleanRegion(String raw) {
        String value = GroupRealNameTailRules.trim(raw);
        StringBuilder result = new StringBuilder(value.length());
        boolean separating = false;
        for (int i = 0; i < value.length(); i++) {
            char item = value.charAt(i);
            // Source CHAT_PATTERN_0 is the ordinary Java \\s class.
            boolean space = item == ' ' || item == '\t' || item == '\n' || item == '\r'
                    || item == '\f' || item == '\u000b';
            if (space) {
                if (!separating) result.append(' ');
            } else {
                result.append(item);
            }
            separating = space;
        }
        return result.toString();
    }
}
