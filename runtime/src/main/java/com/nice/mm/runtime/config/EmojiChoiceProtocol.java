package com.nice.mm.runtime.config;

import com.nice.mm.core.feature.MentionPolicy;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** One existing emoji choice session; display text goes to Nice, only row indexes come back. */
public final class EmojiChoiceProtocol {
    public static final String VERSION_EXTRA = "emoji_member_picker";
    public static final int VERSION = 1;
    public static final int CANCEL = -1, ORDINARY = 0, SELECTED = 1, ATTACHED = 2, LOAD = 3, ALL = 4;
    public static final int DISMISS = 0, ROSTER = 1, LOAD_FAILED = 2;
    public static final String LABELS = "labels", ALIASES = "aliases", INDEXES = "indexes";
    public static final int MAX_MEMBERS = MentionPolicy.MAX_RECIPIENTS;
    public static final int NAME_CHARS = 96, ALIAS_CHARS = 3 * NAME_CHARS + 2;

    private EmojiChoiceProtocol() { }

    public static boolean validRoster(String[] labels, String[] aliases) {
        if (labels == null || labels.length == 0 || labels.length > MAX_MEMBERS ||
                aliases == null || aliases.length != labels.length) return false;
        for (int i = 0; i < labels.length; i++) {
            if (labels[i] == null || labels[i].isBlank() || labels[i].length() > NAME_CHARS ||
                    aliases[i] == null || aliases[i].length() > ALIAS_CHARS) return false;
        }
        return true;
    }

    public static String displayText(String value) {
        if (value == null) return "";
        int end = Math.min(value.length(), NAME_CHARS);
        if (end < value.length() && Character.isHighSurrogate(value.charAt(end - 1))) end--;
        String bounded = value.substring(0, end);
        return bounded.codePoints().anyMatch(c -> !Character.isWhitespace(c) && !Character.isSpaceChar(c) &&
                !Character.isISOControl(c) && Character.getType(c) != Character.FORMAT) ? bounded : "";
    }

    /** Search only the live display projection; it never changes selection or recipient order. */
    public static List<Integer> matchingRows(String[] labels, String[] aliases, String query) {
        String needle = query.strip().toLowerCase(Locale.ROOT);
        var matches = new ArrayList<Integer>();
        for (int i = 0; i < labels.length; i++) {
            if (needle.isEmpty() || labels[i].toLowerCase(Locale.ROOT).contains(needle) ||
                    aliases[i].toLowerCase(Locale.ROOT).contains(needle)) matches.add(i);
        }
        return matches;
    }

    /** No duplicates, unknown indexes or empty selection masquerading as all. */
    public static List<String> selected(List<String> members, int[] rows) {
        if (rows == null || rows.length == 0 || rows.length > members.size() || members.size() > MAX_MEMBERS)
            return List.of();
        var seen = new boolean[members.size()];
        var result = new ArrayList<String>(rows.length);
        for (int row : rows) {
            if (row < 0 || row >= members.size() || seen[row]) return List.of();
            seen[row] = true;
            result.add(members.get(row));
        }
        return List.copyOf(result);
    }
}
