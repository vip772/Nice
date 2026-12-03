package com.nice.mm.core.grouprename;

import com.nice.mm.core.membertitle.MemberTitleModel;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Source roomdata(field 1/member fields 1,2) and safe aligned displayname fallback, one pass. */
public record GroupRenameSnapshot(Set<String> members, Map<String, String> names) {
    public static final int MAX_INPUT = 262144;
    public static GroupRenameSnapshot parse(String memberList, String displayNames, byte[] roomData) {
        if (memberList.length() > MAX_INPUT || displayNames.length() > MAX_INPUT
                || roomData != null && roomData.length > MAX_INPUT) throw new IllegalArgumentException("Rename room input capacity");
        List<String> ordered = Arrays.stream(memberList.split(";"))
                .map(MemberTitleModel::trimWhitespace).filter(value -> !value.isEmpty()).toList();
        if (ordered.size() > 4096) throw new IllegalArgumentException("Rename member count");
        Set<String> members = new LinkedHashSet<>(ordered);
        Map<String, String> resolved = new LinkedHashMap<>();
        if (roomData != null) {
            Reader room = new Reader(roomData, 0, roomData.length);
            try {
                while (!room.end()) {
                    int tag = room.varint();
                    if (tag != 10) { room.skip(tag & 7); continue; }
                    Reader item = room.slice();
                    String id = "", name = "";
                    while (!item.end()) {
                        int field = item.varint();
                        if (field == 10) id = trim(item.text());
                        else if (field == 18) name = trim(item.text());
                        else item.skip(field & 7);
                    }
                    if (id.length() > 512 || name.length() > 4096 || resolved.size() >= 4096 && !resolved.containsKey(id))
                        throw new IllegalArgumentException("Rename roomdata member capacity");
                    if (!id.isEmpty()) resolved.put(id, id.equals(name) ? "" : name);
                }
            } catch (IllegalArgumentException malformed) { /* Source preserves already complete member entries. */ }
        }
        if (!displayNames.isBlank()) {
            for (String delimiter : List.of("\u0001", "\u0002", "\n", ";")) {
                String[] names = displayNames.split(java.util.regex.Pattern.quote(delimiter), -1);
                if (names.length != ordered.size()) continue;
                for (int index = 0; index < names.length; index++) {
                    String member = ordered.get(index);
                    String name = trim(names[index]);
                    resolved.putIfAbsent(member, member.equals(name) ? "" : name);
                }
                break;
            }
        }
        Map<String, String> current = new LinkedHashMap<>();
        for (String member : members) {
            if (member.length() > 512) throw new IllegalArgumentException("Rename member length");
            String name = resolved.get(member);
            if (name != null) {
                if (name.length() > 4096) throw new IllegalArgumentException("Rename nickname length");
                current.put(member, name);
            }
        }
        // Incomplete maps must never generate false removals/renames.
        return new GroupRenameSnapshot(java.util.Collections.unmodifiableSet(members),
                current.keySet().containsAll(members) ? java.util.Collections.unmodifiableMap(current) : Map.of());
    }
    private static String trim(String value) { return MemberTitleModel.trimWhitespace(value); }
    private static final class Reader {
        private final byte[] bytes;
        private final int limit;
        private int at;
        Reader(byte[] bytes, int at, int limit) { this.bytes = bytes; this.at = at; this.limit = limit; }
        boolean end() { return at == limit; }
        int varint() {
            long result = 0;
            for (int shift = 0; shift < 35 && at < limit; shift += 7) {
                int value = bytes[at++] & 255;
                result |= (long) (value & 127) << shift;
                if ((value & 128) == 0) {
                    if (result > Integer.MAX_VALUE) throw new IllegalArgumentException("Rename varint");
                    return (int) result;
                }
            }
            throw new IllegalArgumentException("Rename truncated varint");
        }
        Reader slice() {
            int length = varint();
            advance(length);
            return new Reader(bytes, at - length, at);
        }
        String text() {
            Reader text = slice();
            return new String(bytes, text.at, text.limit - text.at, StandardCharsets.UTF_8);
        }
        void skip(int wire) {
            switch (wire) {
                case 0 -> varint();
                case 1 -> advance(8);
                case 2 -> advance(varint());
                case 5 -> advance(4);
                default -> throw new IllegalArgumentException("Rename protobuf wire");
            }
        }
        void advance(int length) {
            if (length < 0 || length > limit - at) throw new IllegalArgumentException("Rename protobuf length");
            at += length;
        }
    }
}
