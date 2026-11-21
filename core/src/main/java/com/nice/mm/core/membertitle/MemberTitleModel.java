package com.nice.mm.core.membertitle;

import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.MemberTitleSettings;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.function.Function;
import java.util.regex.Pattern;

/** Input normalization and badge selection shared by the settings UI and host runtime. */
public final class MemberTitleModel {
    public static final int MAX_TITLE_LENGTH = 8;
    public static final int MAX_COLOR_LENGTH = 19;
    public static final int MAX_ROOM_ID_LENGTH = 128;
    public static final int MAX_MEMBER_ID_LENGTH = 80;
    private static final Pattern HEX_ID = Pattern.compile("[0-9a-fA-F]{24,64}");
    private static final Pattern LONG_NUMERIC_ID = Pattern.compile("[0-9]{12,}");

    public enum Role { MEMBER, ADMIN, OWNER }

    public record ColorSpec(int startColor, int endColor) {
        public boolean isGradient() {
            return startColor != endColor;
        }

        public String toConfigString() {
            String start = formatColor(startColor);
            return isGradient() ? start + "," + formatColor(endColor) : start;
        }

        private static String formatColor(int color) {
            return (color >>> 24) == 0xFF
                    ? String.format(Locale.ROOT, "#%06X", color & 0xFFFFFF)
                    : String.format(Locale.ROOT, "#%08X", color);
        }
    }

    public record Badge(String title, ColorSpec background, ColorSpec foreground) { }

    public static final class Snapshot {
        private final boolean enabled;
        private final boolean showMember;
        private final Badge owner;
        private final Badge admin;
        private final Badge member;
        private final ColorSpec customBackground;
        private final ColorSpec customForeground;
        private final MemberTitleEntries customEntries;

        private Snapshot(boolean enabled, boolean showMember, Badge owner, Badge admin, Badge member,
                         ColorSpec customBackground, ColorSpec customForeground, MemberTitleEntries customEntries) {
            this.enabled = enabled;
            this.showMember = showMember;
            this.owner = owner;
            this.admin = admin;
            this.member = member;
            this.customBackground = customBackground;
            this.customForeground = customForeground;
            this.customEntries = customEntries;
        }

        public boolean enabled() { return enabled; }
        public boolean showMember() { return showMember; }
        public MemberTitleEntries customEntries() { return customEntries; }

        /** Returns null when the feature or an uncustomized ordinary member is hidden. */
        public Badge badge(String roomId, String memberId, Role role) {
            if (!enabled || !isRoomId(roomId) || !isMemberId(memberId)) return null;
            return badge(customEntries.get(roomId, memberId), role);
        }

        /** Resolve against an already validated binding and pre-looked-up entry. */
        public Badge badge(MemberTitleEntries.Entry entry, Role role) {
            if (!enabled) return null;
            Role memberRole = role == null ? Role.MEMBER : role;
            boolean customTitle = entry != null && !entry.title().isEmpty();
            if (!showMember && memberRole == Role.MEMBER && !customTitle) return null;
            Badge base = switch (memberRole) {
                case OWNER -> owner;
                case ADMIN -> admin;
                case MEMBER -> member;
            };
            if (entry == null) return base;
            ColorSpec background = entry.background();
            ColorSpec foreground = entry.foreground();
            if (background == null) background = customTitle ? customBackground : base.background();
            if (foreground == null) foreground = customTitle ? customForeground : base.foreground();
            return new Badge(customTitle ? entry.title() : base.title(), background, foreground);
        }
    }

    /** The reader must use one coherent config snapshot. Absent keys use their declared defaults. */
    public static Snapshot read(Function<SettingKey<?>, Object> reader) {
        Objects.requireNonNull(reader);
        return new Snapshot(value(reader, MemberTitleSettings.ENABLED), value(reader, MemberTitleSettings.SHOW_MEMBER),
                badge(reader, MemberTitleSettings.OWNER_TITLE, MemberTitleSettings.OWNER_COLOR,
                        MemberTitleSettings.OWNER_TEXT_COLOR),
                badge(reader, MemberTitleSettings.ADMIN_TITLE, MemberTitleSettings.ADMIN_COLOR,
                        MemberTitleSettings.ADMIN_TEXT_COLOR),
                badge(reader, MemberTitleSettings.MEMBER_TITLE, MemberTitleSettings.MEMBER_COLOR,
                        MemberTitleSettings.MEMBER_TEXT_COLOR),
                parseColorSpec(value(reader, MemberTitleSettings.CUSTOM_COLOR)),
                parseColorSpec(value(reader, MemberTitleSettings.CUSTOM_TEXT_COLOR)),
                MemberTitleEntries.decode(value(reader, MemberTitleSettings.CUSTOM_ENTRIES)));
    }

    public static Snapshot read(Map<String, ?> values) {
        Objects.requireNonNull(values);
        return read(key -> values.get(key.id()));
    }

    private static Badge badge(Function<SettingKey<?>, Object> reader, SettingKey<String> title,
                               SettingKey<String> background, SettingKey<String> foreground) {
        return new Badge(value(reader, title), parseColorSpec(value(reader, background)),
                parseColorSpec(value(reader, foreground)));
    }

    private static <T> T value(Function<SettingKey<?>, Object> reader, SettingKey<T> key) {
        Object candidate = reader.apply(key);
        if (candidate == null) return key.defaultValue();
        if (key != MemberTitleSettings.CUSTOM_ENTRIES && !key.accepts(candidate)) {
            throw new IllegalArgumentException("Invalid setting " + key.id());
        }
        // The entries codec validates the full value when constructing its immutable index.
        if (!key.type().isInstance(candidate)) throw new IllegalArgumentException("Invalid setting " + key.id());
        return key.type().cast(candidate);
    }

    /** Keeps the original eight UTF-16-unit limit and leaves a supplementary character intact. */
    public static String cleanTitle(String value) {
        if (value == null) return "";
        String trimmed = trimWhitespace(value.replace('\n', ' ').replace('\r', ' ').replace('\t', ' '));
        StringBuilder result = new StringBuilder(MAX_TITLE_LENGTH);
        for (int i = 0; i < trimmed.length() && result.length() < MAX_TITLE_LENGTH; i++) {
            char character = trimmed.charAt(i);
            if (Character.isHighSurrogate(character)) {
                if (i + 1 >= trimmed.length() || !Character.isLowSurrogate(trimmed.charAt(i + 1))) continue;
                if (result.length() + 2 > MAX_TITLE_LENGTH) break;
                result.append(character).append(trimmed.charAt(++i));
            } else if (!Character.isLowSurrogate(character)) {
                result.append(character);
            }
        }
        return trimWhitespace(result.toString());
    }

    public static String cleanColor(String value) {
        String color = trimWhitespace(value == null ? "" : value);
        int first = color.startsWith("#") ? 1 : 0;
        int digits = color.length() - first;
        if (digits != 6 && digits != 8) return "";
        for (int i = first; i < color.length(); i++) {
            char c = color.charAt(i);
            if (!(c >= '0' && c <= '9' || c >= 'A' && c <= 'F' || c >= 'a' && c <= 'f')) return "";
        }
        return "#" + color.substring(first).toUpperCase(Locale.ROOT);
    }

    /** UI input accepts source-compatible separators and the first two valid endpoints. */
    public static String cleanColorSpec(String value) {
        if (value == null || value.isEmpty()) return "";
        String first = "";
        int begin = 0;
        for (int i = 0; i <= value.length(); i++) {
            if (i < value.length()) {
                char separator = value.charAt(i);
                if (separator != ',' && separator != '-' && separator != '，') continue;
            }
            String color = cleanColor(value.substring(begin, i));
            begin = i + 1;
            if (color.isEmpty()) continue;
            if (!first.isEmpty()) return first + "," + color;
            first = color;
        }
        return first;
    }

    public static ColorSpec parseColorSpec(String value) {
        String cleaned = cleanColorSpec(value);
        if (cleaned.isEmpty()) return null;
        int separator = cleaned.indexOf(',');
        if (separator < 0) {
            int color = parseColor(cleaned);
            return new ColorSpec(color, color);
        }
        return new ColorSpec(parseColor(cleaned.substring(0, separator)),
                parseColor(cleaned.substring(separator + 1)));
    }

    private static int parseColor(String value) {
        int color = (int) Long.parseLong(value.substring(1), 16);
        return value.length() == 7 ? color | 0xFF000000 : color;
    }

    public static boolean isRoomId(String value) {
        if (value == null || value.length() > MAX_ROOM_ID_LENGTH) return false;
        String suffix = value.endsWith("@im.chatroom") ? "@im.chatroom" : "@chatroom";
        if (!value.endsWith(suffix) || value.length() == suffix.length()) return false;
        for (int i = 0; i < value.length() - suffix.length(); i++) {
            char character = value.charAt(i);
            if (character < '!' || character > '~') return false;
        }
        return true;
    }

    public static boolean isMemberId(String value) {
        if (value == null) return false;
        String id = trimWhitespace(value);
        if (id.length() < 3 || id.length() > MAX_MEMBER_ID_LENGTH) return false;
        boolean openIm = id.endsWith("@openim");
        int length = openIm ? id.length() - "@openim".length() : id.length();
        if (length == 0) return false;
        boolean hasLetter = false;
        for (int i = 0; i < length; i++) {
            char c = id.charAt(i);
            boolean letter = c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z';
            if (!letter && !(c >= '0' && c <= '9') && c != '_' && c != '-' && c != '.') return false;
            hasLetter |= letter;
        }
        return openIm || hasLetter && !HEX_ID.matcher(id).matches() && !LONG_NUMERIC_ID.matcher(id).matches();
    }

    /** Shared canonical identifier/text edge trimming, including non-breaking Unicode spaces. */
    public static String trimWhitespace(String value) {
        int start = 0;
        int end = value.length();
        while (start < end && isWhitespace(value.charAt(start))) start++;
        while (end > start && isWhitespace(value.charAt(end - 1))) end--;
        return value.substring(start, end);
    }

    private static boolean isWhitespace(char value) {
        return Character.isWhitespace(value) || Character.isSpaceChar(value);
    }

    private MemberTitleModel() { }
}
