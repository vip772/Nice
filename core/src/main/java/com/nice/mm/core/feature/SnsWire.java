package com.nice.mm.core.feature;

import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/** Bounded protobuf editing. Unknown fields retain their original bytes and ordering. */
public final class SnsWire {
    public static final int MAX_BYTES = 256 * 1024;
    private static final int MAX_FIELDS = 4096;
    private record Part(int field, int wire, int start, int payload, int end, long number) { }
    private final byte[] bytes;
    private final List<Part> parts;
    private SnsWire(byte[] bytes, List<Part> parts) { this.bytes = bytes; this.parts = parts; }

    public static SnsWire parse(byte[] bytes) {
        if (bytes == null || bytes.length == 0 || bytes.length > MAX_BYTES) return null;
        List<Part> parts = new ArrayList<>();
        int[] position = {0};
        try {
            while (position[0] < bytes.length) {
                if (parts.size() >= MAX_FIELDS) return null;
                int start = position[0];
                long tag = varint(bytes, position);
                if (tag <= 0 || tag >>> 3 > 0x1fffffff) return null;
                int field = (int) (tag >>> 3), wire = (int) (tag & 7);
                int payload = position[0];
                long number = 0;
                switch (wire) {
                    case 0 -> number = varint(bytes, position);
                    case 1 -> position[0] += 8;
                    case 2 -> {
                        long length = varint(bytes, position);
                        if (length < 0 || length > bytes.length - position[0]) return null;
                        payload = position[0];
                        position[0] += (int) length;
                    }
                    case 5 -> position[0] += 4;
                    default -> { return null; }
                }
                if (position[0] > bytes.length) return null;
                parts.add(new Part(field, wire, start, payload, position[0], number));
            }
            return new SnsWire(bytes, parts);
        } catch (IllegalArgumentException malformed) { return null; }
    }
    public boolean contains(int field) {
        return parts.stream().anyMatch(part -> part.field() == field);
    }
    public Long number(int field) {
        Part part = single(field, 0);
        return part == null ? null : part.number();
    }

    public String text(int field) {
        Part part = single(field, 2);
        if (part == null) return null;
        try {
            return StandardCharsets.UTF_8.newDecoder().onMalformedInput(CodingErrorAction.REPORT)
                    .onUnmappableCharacter(CodingErrorAction.REPORT)
                    .decode(ByteBuffer.wrap(bytes, part.payload(), part.end() - part.payload())).toString();
        } catch (CharacterCodingException malformed) { return null; }
    }
    private Part single(int field, int wire) {
        Part found = null;
        for (Part part : parts) if (part.field() == field) {
            if (found != null || part.wire() != wire) return null;
            found = part;
        }
        return found;
    }
    public byte[] withText(int field, String text) {
        byte[] encoded = text.getBytes(StandardCharsets.UTF_8);
        if (encoded.length > MAX_BYTES) return null;
        Part target = single(field, 2);
        // Duplicates and an unexpected wire type are ambiguous, not an absent optional field.
        if (target == null && parts.stream().anyMatch(part -> part.field() == field)) return null;
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (Part part : parts) {
            if (part == target) writeText(out, field, encoded);
            else out.write(bytes, part.start(), part.end() - part.start());
        }
        if (target == null) writeText(out, field, encoded);
        return out.size() <= MAX_BYTES ? out.toByteArray() : null;
    }
    private static void writeText(ByteArrayOutputStream out, int field, byte[] text) {
        writeVarint(out, ((long) field << 3) | 2);
        writeVarint(out, text.length);
        out.write(text, 0, text.length);
    }
    private static long varint(byte[] bytes, int[] position) {
        long result = 0;
        for (int shift = 0; shift < 64; shift += 7) {
            if (position[0] >= bytes.length) throw new IllegalArgumentException();
            int next = bytes[position[0]++] & 255;
            if (shift == 63 && (next & 254) != 0) throw new IllegalArgumentException();
            result |= (long) (next & 127) << shift;
            if ((next & 128) == 0) return result;
        }
        throw new IllegalArgumentException();
    }
    private static void writeVarint(ByteArrayOutputStream out, long value) {
        while ((value & ~127L) != 0) {
            out.write((int) value & 127 | 128);
            value >>>= 7;
        }
        out.write((int) value);
    }
}
