package com.nice.mm.core;

import com.nice.mm.core.xiaowei.QuoteXiaoweiCards;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/** Protocol fixtures use verified native field numbers; they do not simulate a server completion. */
public final class QuoteXiaoweiCardsChecks {
    private static int assertions;
    private static void check(boolean value) { assertions++; if (!value) throw new AssertionError(); }
    @FunctionalInterface interface Action { void run() throws IOException; }
    private static void malformed(Action action) throws IOException {
        try { action.run(); } catch (IOException expected) { assertions++; return; }
        throw new AssertionError("Malformed metadata accepted");
    }
    static byte[] combine(byte[]... fields) {
        var output = new ByteArrayOutputStream();
        for (byte[] field : fields) output.writeBytes(field);
        return output.toByteArray();
    }
    static byte[] varint(long value) {
        var output = new ByteArrayOutputStream();
        while ((value & ~127L) != 0) { output.write((int) value & 127 | 128); value >>>= 7; }
        output.write((int) value);
        return output.toByteArray();
    }
    static byte[] integer(int field, long value) { return combine(varint((long) field << 3), varint(value)); }
    static byte[] message(int field, byte[] value) {
        return combine(varint((long) field << 3 | 2), varint(value.length), value);
    }
    static byte[] text(int field, String value) { return message(field, value.getBytes(StandardCharsets.UTF_8)); }
    static byte[] reply(int type, long query, long answer, byte[] image) {
        return message(1, combine(integer(1, type), message(3, image),
                message(12, combine(integer(5, query), integer(6, answer), integer(18, 2)))));
    }
    public static void main(String[] args) throws IOException {
        byte[] image = combine(text(1, "https://image.invalid/result"), text(2, "file-id"),
                text(3, "aes-key"), text(4, "2"), message(6, integer(2, 100)));
        for (int cycle = 0; cycle < 20; cycle++) {
            long query = 7_000_000_000L + cycle, answer = 8_000_000_000L + cycle;
            byte[] data = reply(1, query, answer, image);
            var result = QuoteXiaoweiCards.read(data, query, answer);
            check(result != null && result.queryId() == query && result.answerId() == answer);
            check(result.url().equals("https://image.invalid/result") && result.fileType().equals("2"));
            check(!result.toString().contains("aes-key") && !result.toString().contains("https:"));
            check(QuoteXiaoweiCards.read(data, query + 1, answer) == null);
            check(QuoteXiaoweiCards.read(data, query, answer + 1) == null);
            check(QuoteXiaoweiCards.read(reply(17, query, answer, image), query, answer) == null);
            check(QuoteXiaoweiCards.read(reply(11, query, answer, image), query, answer) == null);
            check(QuoteXiaoweiCards.read(reply(15, query, answer, image), query, answer) == null);
            malformed(() -> QuoteXiaoweiCards.read(Arrays.copyOf(data, data.length - 1), query, answer));
        }
        check(QuoteXiaoweiCards.read(reply(1, 1, 2, combine(text(2, "id"), text(3, "key"))), 1, 2)
                .fileType().equals("2"));
        check(QuoteXiaoweiCards.read(reply(1, 1, 2, text(1, "https://image.invalid/result")), 1, 2) != null);
        check(QuoteXiaoweiCards.read(reply(1, 1, 2, text(2, "id-without-key")), 1, 2) == null);
        check(QuoteXiaoweiCards.read(message(1, combine(integer(1, 1), message(3, image))), 1, 2) == null);
        byte[] unknown = combine(integer(40, 4), message(41, new byte[17]), new byte[]{(byte) 0xa5, 0x02, 1, 2, 3, 4});
        check(QuoteXiaoweiCards.read(combine(unknown, reply(1, 1, 2, image)), 1, 2) != null);
        malformed(() -> QuoteXiaoweiCards.read(reply(1, 1, 2, text(1, "x".repeat(4097))), 1, 2));
        malformed(() -> QuoteXiaoweiCards.read(reply(1, 1, 2, message(1, new byte[]{(byte) 0xc0})), 1, 2));
        malformed(() -> QuoteXiaoweiCards.read(new byte[QuoteXiaoweiCards.MAX_BYTES + 1], 1, 2));
        malformed(() -> QuoteXiaoweiCards.read(new byte[]{10, 127}, 1, 2));
        malformed(() -> QuoteXiaoweiCards.read(new byte[]{0}, 1, 2));
        malformed(() -> QuoteXiaoweiCards.read(new byte[]{11}, 1, 2));
        malformed(() -> QuoteXiaoweiCards.read(new byte[]{10, (byte) 128}, 1, 2));
        malformed(() -> QuoteXiaoweiCards.read(new byte[]{(byte) 128, (byte) 128, (byte) 128,
                (byte) 128, (byte) 128, (byte) 128, (byte) 128, (byte) 128, (byte) 128, 2}, 1, 2));
        System.out.println("PASS quote image card decoding: " + assertions + " assertions");
    }
}
