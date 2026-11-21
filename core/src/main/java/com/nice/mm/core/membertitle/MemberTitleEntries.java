package com.nice.mm.core.membertitle;

import com.nice.mm.core.membertitle.MemberTitleModel.ColorSpec;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;

/** Immutable per-room, per-member overrides with a bounded, versioned text format. */
public final class MemberTitleEntries {
    public static final int MAX_ENTRIES = 1024;
    public static final int MAX_ENCODED_CHARS = 256 * 1024;
    private static final int MAX_RECORD_CHARS = MemberTitleModel.MAX_ROOM_ID_LENGTH
            + MemberTitleModel.MAX_MEMBER_ID_LENGTH + MemberTitleModel.MAX_TITLE_LENGTH
            + 2 * MemberTitleModel.MAX_COLOR_LENGTH + 4;
    private static final String HEADER = "v1\n";
    private static final MemberTitleEntries EMPTY = new MemberTitleEntries(Map.of(), 0);
    private final Map<Target, Entry> entries;
    private final int encodedChars;

    private record Target(String roomId, String memberId) implements Comparable<Target> {
        @Override public int compareTo(Target other) {
            int roomOrder = roomId.compareTo(other.roomId);
            return roomOrder == 0 ? memberId.compareTo(other.memberId) : roomOrder;
        }
    }

    public static final class Entry {
        private final String title;
        private final String color;
        private final String textColor;
        private final ColorSpec background;
        private final ColorSpec foreground;

        private Entry(String title, String color, String textColor) {
            this.title = title;
            this.color = color;
            this.textColor = textColor;
            this.background = MemberTitleModel.parseColorSpec(color);
            this.foreground = MemberTitleModel.parseColorSpec(textColor);
        }

        public String title() { return title; }
        public String color() { return color; }
        public String textColor() { return textColor; }
        public ColorSpec background() { return background; }
        public ColorSpec foreground() { return foreground; }

        @Override public boolean equals(Object other) {
            return other instanceof Entry entry && title.equals(entry.title)
                    && color.equals(entry.color) && textColor.equals(entry.textColor);
        }

        @Override public int hashCode() { return Objects.hash(title, color, textColor); }
    }

    private MemberTitleEntries(Map<Target, Entry> entries, int encodedChars) {
        this.entries = entries;
        this.encodedChars = encodedChars;
    }

    public static MemberTitleEntries empty() { return EMPTY; }
    public int size() { return entries.size(); }

    public Entry get(String roomId, String memberId) {
        if (roomId == null || memberId == null || entries.isEmpty()) return null;
        return entries.get(new Target(MemberTitleModel.trimWhitespace(roomId), MemberTitleModel.trimWhitespace(memberId)));
    }

    /** User edits use source-compatible cleaning. Saving all three fields empty removes the override. */
    public MemberTitleEntries with(String roomId, String memberId, String title, String color, String textColor) {
        Target target = checkedTarget(roomId, memberId);
        String cleanedTitle = MemberTitleModel.cleanTitle(title);
        String cleanedColor = MemberTitleModel.cleanColorSpec(color);
        String cleanedTextColor = MemberTitleModel.cleanColorSpec(textColor);
        if (allEmpty(cleanedTitle, cleanedColor, cleanedTextColor)) return without(target);
        Entry next = new Entry(cleanedTitle, cleanedColor, cleanedTextColor);
        Entry previous = entries.get(target);
        if (next.equals(previous)) return this;
        if (previous == null && entries.size() == MAX_ENTRIES) {
            throw new IllegalArgumentException("Too many member title overrides");
        }
        int length = previous == null ? encodedChars : encodedChars - recordLength(target, previous);
        if (length == 0) length = HEADER.length();
        length += recordLength(target, next);
        if (length > MAX_ENCODED_CHARS) throw new IllegalArgumentException("Member title overrides are too large");
        Map<Target, Entry> updated = new HashMap<>(entries);
        updated.put(target, next);
        return new MemberTitleEntries(Map.copyOf(updated), length);
    }

    public MemberTitleEntries without(String roomId, String memberId) {
        return without(checkedTarget(roomId, memberId));
    }

    private MemberTitleEntries without(Target target) {
        Entry previous = entries.get(target);
        if (previous == null) return this;
        if (entries.size() == 1) return EMPTY;
        Map<Target, Entry> updated = new HashMap<>(entries);
        updated.remove(target);
        return new MemberTitleEntries(Map.copyOf(updated), encodedChars - recordLength(target, previous));
    }

    /** Nonempty data uses sorted tab-separated records, terminated by a newline. */
    public String encode() {
        if (entries.isEmpty()) return "";
        ArrayList<Target> targets = new ArrayList<>(entries.keySet());
        targets.sort(null);
        StringBuilder encoded = new StringBuilder(encodedChars).append(HEADER);
        for (Target target : targets) {
            Entry entry = entries.get(target);
            encoded.append(target.roomId()).append('\t').append(target.memberId()).append('\t')
                    .append(entry.title()).append('\t').append(entry.color()).append('\t')
                    .append(entry.textColor()).append('\n');
        }
        return encoded.toString();
    }

    public static MemberTitleEntries decode(String value) {
        if ("".equals(value)) return EMPTY;
        Map<Target, Entry> parsed = new HashMap<>();
        readRecords(value, parsed);
        return new MemberTitleEntries(Map.copyOf(parsed), value.length());
    }

    public static boolean isValidEncoding(String value) {
        if ("".equals(value)) return true;
        try {
            readRecords(value, null);
            return true;
        } catch (IllegalArgumentException badEncoding) {
            return false;
        }
    }

    private static void readRecords(String value, Map<Target, Entry> parsed) {
        if (value == null || value.length() > MAX_ENCODED_CHARS
                || value.length() <= HEADER.length() || !value.startsWith(HEADER)) {
            throw new IllegalArgumentException("Invalid member title overrides header or size");
        }
        int count = 0;
        int start = HEADER.length();
        Target previous = null;
        while (start < value.length()) {
            int end = value.indexOf('\n', start);
            if (end < 0 || end - start > MAX_RECORD_CHARS || ++count > MAX_ENTRIES) {
                throw new IllegalArgumentException("Invalid override count, record size or terminator");
            }
            String[] fields = value.substring(start, end).split("\t", 6);
            if (fields.length != 5) throw new IllegalArgumentException("Invalid member title override fields");
            Target target = checkedTarget(fields[0], fields[1]);
            if (!target.roomId().equals(fields[0]) || !target.memberId().equals(fields[1])
                    || previous != null && previous.compareTo(target) >= 0) {
                throw new IllegalArgumentException("Member title targets must be canonical, unique and sorted");
            }
            String title = fields[2];
            String color = fields[3];
            String textColor = fields[4];
            if (allEmpty(title, color, textColor) || title.length() > MemberTitleModel.MAX_TITLE_LENGTH
                    || !title.equals(MemberTitleModel.cleanTitle(title)) || !isCanonicalColor(color)
                    || !isCanonicalColor(textColor)) {
                throw new IllegalArgumentException("Invalid member title override value");
            }
            if (parsed != null) parsed.put(target, new Entry(title, color, textColor));
            previous = target;
            start = end + 1;
        }
    }

    private static boolean isCanonicalColor(String value) {
        return value.length() <= MemberTitleModel.MAX_COLOR_LENGTH && value.equals(MemberTitleModel.cleanColorSpec(value));
    }

    private static boolean allEmpty(String title, String color, String textColor) {
        return title.isEmpty() && color.isEmpty() && textColor.isEmpty();
    }

    private static int recordLength(Target target, Entry entry) {
        return target.roomId().length() + target.memberId().length() + entry.title().length()
                + entry.color().length() + entry.textColor().length() + 5;
    }

    private static Target checkedTarget(String roomId, String memberId) {
        String room = MemberTitleModel.trimWhitespace(Objects.requireNonNullElse(roomId, ""));
        String member = MemberTitleModel.trimWhitespace(Objects.requireNonNullElse(memberId, ""));
        if (!MemberTitleModel.isRoomId(room) || !MemberTitleModel.isMemberId(member)) {
            throw new IllegalArgumentException("Invalid member title target");
        }
        return new Target(room, member);
    }
}
