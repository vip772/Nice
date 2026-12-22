package com.nice.mm.core.license;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;

/** Display-only receipt, never an input to authorization or expiry decisions. */
public final class OfflineLicenseReceipt {
    public static final int SIZE = Long.BYTES + 32;

    private OfflineLicenseReceipt() { }

    // Bind the time to this exact license without storing a second copy of the code.
    public static byte[] encode(String code, long activatedAtMillis) {
        ByteBuffer record = ByteBuffer.allocate(SIZE).putLong(activatedAtMillis);
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            digest.update(record.array(), 0, Long.BYTES);
            record.put(digest.digest(code.getBytes(StandardCharsets.US_ASCII)));
            return record.array();
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    public static long activatedAt(byte[] record, String verifiedCode, long verifiedAtMillis) {
        if (record.length != SIZE) return 0L;
        long time = ByteBuffer.wrap(record).getLong();
        if (time <= 0L || time > verifiedAtMillis) return 0L;
        return Arrays.equals(record, encode(verifiedCode, time)) ? time : 0L;
    }
}
