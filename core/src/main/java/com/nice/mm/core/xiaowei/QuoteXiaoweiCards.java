package com.nice.mm.core.xiaowei;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.CharacterCodingException;
import java.nio.charset.CodingErrorAction;
import java.nio.charset.StandardCharsets;

/** The verified 3220 CBTAsstCardWrapList subset; a descriptor alone never proves generation finished. */
public final class QuoteXiaoweiCards {
    public static final int MAX_BYTES = 64 * 1024;
    public record Image(String url, String fileId, String aesKey, String fileType,
                        long queryId, long answerId) {
        // File credentials and signed URLs are never diagnostic output.
        @Override public String toString() { return "QuoteGeneratedImage"; }
    }

    private QuoteXiaoweiCards() { }

    /** Returns the first native image of this exact persisted reply. Terminal status is checked by the bridge. */
    public static Image read(byte[] data, long queryId, long answerId) throws IOException {
        if (data == null || data.length == 0 || data.length > MAX_BYTES || queryId <= 0 || answerId <= 0)
            throw new IOException("Quote card capacity or identity");
        Reader list = new Reader(data, 0, data.length);
        Image selected = null;
        while (list.hasNext()) {
            int tag = list.tag();
            if (tag == 10) {
                Image candidate = card(list.message(), queryId, answerId);
                if (selected == null) selected = candidate;
            } else list.skip(tag);
        }
        return selected;
    }

    /** 3220 persists stream answers in wrap field 16, with the answer text in field 2. */
    public static String answer(byte[] data, long queryId, long answerId) throws IOException {
        if (data == null || data.length == 0 || data.length > MAX_BYTES || queryId <= 0 || answerId <= 0)
            throw new IOException("Quote answer capacity or identity");
        Reader list = new Reader(data, 0, data.length);
        StringBuilder result = new StringBuilder();
        while (list.hasNext()) {
            int item = list.tag();
            if (item != 10) { list.skip(item); continue; }
            Reader card = list.message(), stream = null;
            long type = 0, query = 0, answer = 0;
            while (card.hasNext()) {
                int tag = card.tag();
                if (tag == 8) type = card.varint();
                else if (tag == 130) stream = card.message();
                else if (tag == 98) {
                    Reader extra = card.message();
                    while (extra.hasNext()) {
                        int field = extra.tag();
                        if (field == 40) query = extra.varint();
                        else if (field == 48) answer = extra.varint();
                        else extra.skip(field);
                    }
                } else card.skip(tag);
            }
            if (type != 30 || stream == null || query != queryId || answer != answerId) continue;
            while (stream.hasNext()) {
                int field = stream.tag();
                if (field == 18) result.append(stream.text(MAX_BYTES));
                else stream.skip(field);
            }
        }
        String value = result.toString();
        return value.isBlank() ? null : value;
    }

    private static Image card(Reader card, long queryId, long answerId) throws IOException {
        long type = 0, query = 0, answer = 0;
        Image selected = null;
        while (card.hasNext()) {
            int tag = card.tag();
            switch (tag) {
                case 8 -> type = card.varint();
                case 26 -> {
                    Image next = image(card.message());
                    if (selected == null) selected = next;
                }
                case 98 -> {
                    Reader extra = card.message();
                    while (extra.hasNext()) {
                        int field = extra.tag();
                        if (field == 40) query = extra.varint();
                        else if (field == 48) answer = extra.varint();
                        else extra.skip(field);
                    }
                }
                default -> card.skip(tag);
            }
        }
        // Type_Image=1. Type_MiniAppProgressText=17 and its isEof are unrelated to image completion.
        if (type != 1 || selected == null || query != queryId || answer != answerId) return null;
        return new Image(selected.url(), selected.fileId(), selected.aesKey(), selected.fileType(), query, answer);
    }

    private static Image image(Reader image) throws IOException {
        String url = "", file = "", key = "", type = "";
        while (image.hasNext()) {
            int tag = image.tag();
            switch (tag) {
                case 10 -> url = image.text(4096);
                case 18 -> file = image.text(4096);
                case 26 -> key = image.text(128);
                case 34 -> type = image.text(32);
                default -> image.skip(tag);
            }
        }
        if (url.isBlank() && (file.isBlank() || key.isBlank())) return null;
        // The native image service defaults an absent/zero file type to 2.
        return new Image(url, file, key, type.isBlank() ? "2" : type, 0, 0);
    }

    private static final class Reader {
        final byte[] bytes;
        final int end;
        int position;
        Reader(byte[] bytes, int position, int end) {
            this.bytes = bytes; this.position = position; this.end = end;
        }
        boolean hasNext() { return position < end; }
        int tag() throws IOException {
            long value = varint();
            if (value <= 0 || value > 0xffffffffL || value >>> 3 == 0)
                throw new IOException("Quote protobuf tag");
            return (int) value;
        }
        long varint() throws IOException {
            long result = 0;
            for (int shift = 0; shift < 64; shift += 7) {
                if (position == end) throw new IOException("Quote protobuf truncated");
                int value = bytes[position++] & 255;
                if (shift == 63 && (value & 254) != 0) throw new IOException("Quote protobuf overflow");
                result |= (long) (value & 127) << shift;
                if ((value & 128) == 0) return result;
            }
            throw new IOException("Quote protobuf overflow");
        }
        int length() throws IOException {
            long value = varint();
            if (value < 0 || value > end - position) throw new IOException("Quote protobuf length");
            return (int) value;
        }
        Reader message() throws IOException {
            int length = length();
            Reader child = new Reader(bytes, position, position + length);
            position += length;
            return child;
        }
        String text(int maximum) throws IOException {
            int length = length();
            if (length > maximum) throw new IOException("Quote image descriptor capacity");
            try {
                String value = StandardCharsets.UTF_8.newDecoder()
                        .onMalformedInput(CodingErrorAction.REPORT).onUnmappableCharacter(CodingErrorAction.REPORT)
                        .decode(ByteBuffer.wrap(bytes, position, length)).toString();
                position += length;
                return value;
            } catch (CharacterCodingException malformed) {
                throw new IOException("Quote image descriptor encoding", malformed);
            }
        }
        void skip(int tag) throws IOException {
            switch (tag & 7) {
                case 0 -> varint();
                case 1 -> advance(8);
                case 2 -> advance(length());
                case 5 -> advance(4);
                default -> throw new IOException("Quote protobuf wire type");
            }
        }
        void advance(int count) throws IOException {
            if (count > end - position) throw new IOException("Quote protobuf truncated");
            position += count;
        }
    }
}
