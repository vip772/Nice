package com.nice.mm.runtime.host.membertitle;

import com.nice.mm.core.membertitle.MemberTitleModel.Role;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

/** The source project's roomdata field 1/member field 3 (0x800) role contract. */
public record MemberTitleRoles(String owner, Set<String> administrators) {
    public static final int MAX_BYTES = 256 * 1024;
    private static final int MAX_MEMBERS = 5000;

    public MemberTitleRoles {
        owner = owner == null ? "" : com.nice.mm.core.membertitle.MemberTitleModel.trimWhitespace(owner);
        administrators = Set.copyOf(administrators);
    }

    public Role role(String member) {
        if (member == null || !com.nice.mm.core.membertitle.MemberTitleModel.isMemberId(member)) return Role.MEMBER;
        String id = com.nice.mm.core.membertitle.MemberTitleModel.trimWhitespace(member);
        return owner.equals(id) ? Role.OWNER : administrators.contains(id) ? Role.ADMIN : Role.MEMBER;
    }

    public long retainedBytes() {
        long bytes = 256L + owner.length() * 2L;
        for (String member : administrators) bytes += 96L + member.length() * 2L;
        return bytes;
    }

    public static MemberTitleRoles parse(String owner, byte[] data) {
        Set<String> administrators = new HashSet<>();
        if (data == null || data.length == 0) return new MemberTitleRoles(owner, administrators);
        if (data.length > MAX_BYTES) throw new IllegalArgumentException("Member title roomdata capacity");
        Reader root = new Reader(data, 0, data.length);
        int members = 0;
        while (root.remaining()) {
            long tag = root.varint();
            if (tag == 10) {
                if (++members > MAX_MEMBERS) throw new IllegalArgumentException("Member title room capacity");
                Reader entry = root.message();
                String id = "";
                long flags = 0;
                while (entry.remaining()) {
                    long field = entry.varint();
                    if (field == 10) id = entry.string();
                    else if (field == 24) flags = entry.varint();
                    else entry.skip(field);
                }
                id = com.nice.mm.core.membertitle.MemberTitleModel.trimWhitespace(id);
                if (com.nice.mm.core.membertitle.MemberTitleModel.isMemberId(id)) {
                    if ((flags & 0x800L) != 0) administrators.add(id);
                    else administrators.remove(id);
                }
            } else root.skip(tag);
        }
        return new MemberTitleRoles(owner, administrators);
    }

    private static final class Reader {
        private final byte[] bytes;
        private final int end;
        private int position;
        Reader(byte[] bytes, int start, int end) { this.bytes = bytes; position = start; this.end = end; }
        boolean remaining() { return position < end; }
        long varint() {
            long value = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (!remaining()) throw malformed();
                int next = bytes[position++] & 255;
                if (shift == 63 && (next & 254) != 0) throw malformed();
                value |= (long) (next & 127) << shift;
                if ((next & 128) == 0) return value;
            }
            throw malformed();
        }
        int length() {
            long size = varint();
            if (size < 0 || size > end - position) throw malformed();
            return (int) size;
        }
        Reader message() {
            int size = length();
            Reader child = new Reader(bytes, position, position + size);
            position += size;
            return child;
        }
        String string() {
            int size = length();
            if (size > 320) throw malformed();
            try {
                String text = StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                        .onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes, position, size)).toString();
                position += size;
                return text;
            } catch (CharacterCodingException failure) { throw malformed(); }
        }
        void skip(long tag) {
            if ((tag >>> 3) == 0) throw malformed();
            switch ((int) (tag & 7)) {
                case 0 -> varint();
                case 1 -> advance(8);
                case 2 -> advance(length());
                case 5 -> advance(4);
                default -> throw malformed();
            }
        }
        void advance(int count) {
            if (count < 0 || count > end - position) throw malformed();
            position += count;
        }
        IllegalArgumentException malformed() { return new IllegalArgumentException("Malformed member title roomdata"); }
    }
}
