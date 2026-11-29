package com.nice.mm.runtime.host;

import java.nio.charset.StandardCharsets;

/** Source-compatible roomdata and aligned displayname fallback, without a retained map. */
public final class RoomMemberNames {
    private RoomMemberNames() {}
    public static String resolve(byte[] data, String members, String names, String member) {
        String result = "";
        boolean found = false;
        if (data != null) {
            if (data.length > 262144) throw new IllegalArgumentException("Room data capacity");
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
        if (members.length() > 262144 || names.length() > 262144)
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
