package com.nice.mm.runtime.host;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;

/** Source-compatible roomdata and aligned displayname fallback, without a retained map. */
public final class RoomMemberNames {
    static final int MAX_ROOM_DATA_BYTES = 256 * 1024;
    static final int MAX_ROOM_TEXT_CHARS = 256 * 1024;
    private static final int MAX_ID_CHARS = 512;
    // Admission weight: two bytes per code unit plus String/set/list overhead. Not measured heap.
    private static final int ID_OVERHEAD = 160, MAX_LIST_WEIGHT = 1024 * 1024;

    private RoomMemberNames() {}

    /** Same memberlist supplies both of PL's first two sources; supplement it with roomdata keys. */
    static List<String> memberIds(String members, byte[] data) {
        if (members.length() > MAX_ROOM_TEXT_CHARS || data != null && data.length > MAX_ROOM_DATA_BYTES)
            throw new IllegalArgumentException("Room input capacity");
        var ids = new LinkedHashSet<String>();
        int weight = 0;
        for (int start = 0; start < members.length();) {
            int end = members.indexOf(';', start);
            if (end < 0) end = members.length();
            if (notBlank(members, start, end)) {
                if (end - start > MAX_ID_CHARS) throw new IllegalArgumentException("Room member identity capacity");
                weight = addId(ids, members.substring(start, end), weight);
            }
            start = end + 1;
        }
        if (data != null) {
            Reader room = new Reader(data);
            while (!room.end()) {
                Reader entry;
                try {
                    int tag = room.varint();
                    if (tag != 10) {
                        room.skip(tag & 7);
                        continue;
                    }
                    entry = room.slice();
                } catch (IllegalArgumentException malformedOuter) {
                    break; // Keep only the completed outer prefix.
                }
                String id = "";
                try {
                    while (!entry.end()) {
                        int field = entry.varint();
                        if (field == 10) id = entry.text();
                        else entry.skip(field & 7); // Validates displayname without allocating it.
                    }
                } catch (IllegalArgumentException malformedMember) {
                    continue; // A bad member does not discard later outer entries.
                }
                id = id.trim();
                if (notBlank(id, 0, id.length())) weight = addId(ids, id, weight);
            }
        }
        return ids.size() <= 1 ? List.copyOf(ids) : new ArrayList<>(ids);
    }
    static boolean notBlank(String text, int start, int end) {
        for (int i = start; i < end; i++) {
            char c = text.charAt(i);
            if (!Character.isWhitespace(c) && !Character.isSpaceChar(c)) return true;
        }
        return false;
    }
    /** Matches the source history's Kotlin trim, not the public roomdata key-presence rule. */
    static String trimRosterText(String value) {
        int start = 0, end = value.length();
        while (start < end && !notBlank(value, start, start + 1)) start++;
        while (start < end && !notBlank(value, end - 1, end)) end--;
        return value.substring(start, end);
    }
    private static int addId(LinkedHashSet<String> ids, String id, int weight) {
        if (id.length() > MAX_ID_CHARS) throw new IllegalArgumentException("Room member identity capacity");
        if (ids.contains(id)) return weight;
        int next = weight + ID_OVERHEAD + 2 * id.length();
        if (next > MAX_LIST_WEIGHT) throw new IllegalArgumentException("Room member list capacity");
        ids.add(id);
        return next;
    }
    /** Persisted room names only. Explicit empty roomdata names remain present and block aligned fallback. */
    static void persistedNames(byte[] data, String members, String names, java.util.Set<String> requested,
                             java.util.Map<String, String> result) {
        if (data != null) {
            if (data.length > MAX_ROOM_DATA_BYTES) throw new IllegalArgumentException("Room data capacity");
            Reader room = new Reader(data);
            while (!room.end()) {
                Reader entry;
                try {
                    int tag = room.varint();
                    if (tag != 10) { room.skip(tag & 7); continue; }
                    entry = room.slice();
                } catch (IllegalArgumentException malformedRoom) { break; }
                String id = "", value = "";
                try {
                    while (!entry.end()) {
                        int tag = entry.varint();
                        if (tag == 10) id = entry.text().trim();
                        else if (tag == 18) value = entry.text().trim();
                        else entry.skip(tag & 7);
                    }
                } catch (IllegalArgumentException malformedMember) { continue; }
                if (requested.contains(id)) result.put(id, id.equals(value) ? "" : checked(value));
            }
        }
        if (members.isEmpty() || names.isEmpty()) return;
        int end = members.length();
        while (end > 0 && members.charAt(end - 1) == ';') end--;
        if (end == 0) return;
        int count = 1;
        for (int i = 0; i < end; i++) if (members.charAt(i) == ';') count++;
        for (char delimiter : new char[]{'\u0001', '\u0002', '\n', ';'}) {
            int parts = 1;
            for (int i = 0; i < names.length() && parts <= count; i++) if (names.charAt(i) == delimiter) parts++;
            if (parts != count) continue;
            int idStart = 0, nameStart = 0;
            for (int i = 0; i < count; i++) {
                int idEnd = i + 1 == count ? end : members.indexOf(';', idStart);
                int nameEnd = i + 1 == count ? names.length() : names.indexOf(delimiter, nameStart);
                if (idEnd > idStart && idEnd - idStart <= MAX_ID_CHARS) {
                    String id = members.substring(idStart, idEnd);
                    if (requested.contains(id) && !result.containsKey(id)) {
                        String name = names.substring(nameStart, nameEnd).trim();
                        if (!name.isEmpty() && !id.equals(name)) result.put(id, checked(name));
                    }
                }
                idStart = idEnd + 1;
                nameStart = nameEnd + 1;
            }
            break;
        }
    }

    public static String resolve(byte[] data, String members, String names, String member) {
        String result = "";
        boolean found = false;
        if (data != null) {
            if (data.length > MAX_ROOM_DATA_BYTES) throw new IllegalArgumentException("Room data capacity");
            try {
                Reader room = new Reader(data);
                while (!room.end()) {
                    int tag = room.varint();
                    if (tag == 10) {
                        Reader entry = room.slice();
                        String id = "", name = "";
                        while (!entry.end()) {
                            int field = entry.varint();
                            if (field == 10) id = entry.text().trim();
                            else if (field == 18) name = entry.text().trim();
                            else entry.skip(field & 7);
                        }
                        if (member.equals(id)) { found = true; result = member.equals(name) ? "" : name; }
                    } else room.skip(tag & 7);
                }
            } catch (IllegalArgumentException malformed) { /* Keep a prior complete entry, as the source does. */ }
        }
        if (found) return checked(result);
        if (members == null || names == null || members.isEmpty() || names.isEmpty()) return "";
        if (members.length() > MAX_ROOM_TEXT_CHARS || names.length() > MAX_ROOM_TEXT_CHARS)
            throw new IllegalArgumentException("Room text capacity");
        // Match String.split(";")'s discarded trailing empty IDs without allocating all tokens.
        int end = members.length();
        while (end > 0 && members.charAt(end - 1) == ';') end--;
        if (end == 0) return "";
        int count = 0, selected = -1;
        for (int start = 0; start <= end;) {
            int next = members.indexOf(';', start);
            if (next < 0 || next > end) next = end;
            if (selected < 0 && next - start == member.length()
                    && members.regionMatches(start, member, 0, member.length())) selected = count;
            count++;
            if (next == end) break;
            start = next + 1;
        }
        if (selected < 0) return "";
        for (char delimiter : new char[]{'\u0001', '\u0002', '\n', ';'}) {
            int values = 0, selectedStart = 0, selectedEnd = 0;
            for (int start = 0; start <= names.length();) {
                int next = names.indexOf(delimiter, start);
                if (next < 0) next = names.length();
                if (values == selected) { selectedStart = start; selectedEnd = next; }
                values++;
                if (next == names.length()) break;
                start = next + 1;
            }
            if (values != count) continue;
            String value = names.substring(selectedStart, selectedEnd).trim();
            return value.equals(member) ? "" : checked(value);
        }
        return "";
    }
    private static String checked(String value) {
        if (value.length() > 4096) throw new IllegalArgumentException("Room name capacity");
        return value;
    }
    private static final class Reader {
        final byte[] data;
        final int limit;
        int position;
        Reader(byte[] data) { this(data, 0, data.length); }
        Reader(byte[] data, int position, int limit) {
            this.data = data; this.position = position; this.limit = limit;
        }
        boolean end() { return position == limit; }
        int varint() {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                require(1);
                int b = data[position++] & 255;
                if (shift == 63 && (b & 254) != 0) throw new IllegalArgumentException("Varint overflow");
                value |= (long)(b & 127) << shift;
                if ((b & 128) == 0) {
                    if (value < 0 || value > Integer.MAX_VALUE) throw new IllegalArgumentException("Varint capacity");
                    return (int)value;
                }
            }
            throw new IllegalArgumentException("Invalid varint");
        }
        Reader slice() {
            int length = varint(); require(length);
            Reader result = new Reader(data, position, position + length);
            position += length; return result;
        }
        String text() {
            int length = varint(); require(length);
            String result = new String(data, position, length, StandardCharsets.UTF_8);
            position += length; return result;
        }
        void skip(int wire) {
            int length;
            switch (wire) {
                case 0:
                    for (int i=0;i<10;i++) { require(1); if ((data[position++] & 128)==0) return; }
                    throw new IllegalArgumentException("Invalid varint");
                case 1: length = 8; break;
                case 2: length = varint(); break;
                case 5: length = 4; break;
                default: throw new IllegalArgumentException("Invalid wire");
            }
            require(length); position += length;
        }
        void require(int length) {
            if (length < 0 || length > limit - position) throw new IllegalArgumentException("Truncated room data");
        }
    }
}
