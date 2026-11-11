package com.nice.mm.runtime.host;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.regex.Pattern;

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
                        Reader entry = new Reader(room.bytes());
                        String id = "", name = "";
                        while (!entry.end()) {
                            int field = entry.varint();
                            if (field == 10) id = new String(entry.bytes(), StandardCharsets.UTF_8).trim();
                            else if (field == 18) name = new String(entry.bytes(), StandardCharsets.UTF_8).trim();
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
        String[] ids = members.split(";");
        for (String delimiter : new String[]{"\u0001", "\u0002", "\n", ";"}) {
            String[] values = names.split(Pattern.quote(delimiter), -1);
            if (values.length != ids.length) continue;
            for (int i = 0; i < ids.length; i++) {
                if (member.equals(ids[i])) {
                    String value = values[i].trim();
                    return value.equals(member) ? "" : checked(value);
                }
            }
            return "";
        }
        return "";
    }
    private static String checked(String value) {
        if (value.length() > 4096) throw new IllegalArgumentException("Room name capacity");
        return value;
    }
    private static final class Reader {
        final byte[] data;
        int position;
        Reader(byte[] data) { this.data = data; }
        boolean end() { return position == data.length; }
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
        byte[] bytes() {
            int length = varint(); require(length);
            byte[] result = Arrays.copyOfRange(data, position, position + length);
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
            if (length < 0 || length > data.length - position) throw new IllegalArgumentException("Truncated room data");
        }
    }
}
