package com.nice.mm.runtime.license;

import android.content.Context;
import android.util.AtomicFile;
import com.nice.mm.core.license.OfflineLicenseReceipt;
import com.nice.mm.core.license.OfflineLicenseVerifier;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Arrays;

/** Authoritative, bounded offline-license storage. Construct only in Nice's private process. */
public final class OfflineLicenseStore {
    private static final int MAX_CODE_CHARS = 1400;
    private static final Object ID_LOCK = new Object();
    private static final Object STORE_LOCK = new Object();
    // Protected by STORE_LOCK, shared by every short-lived provider request.
    private static long lastEffective, lastElapsed;
    private final AtomicFile file;
    private final AtomicFile identityFile;
    private final AtomicFile clockFile;
    private final AtomicFile receiptFile;
    private final String deviceId;

    public OfflineLicenseStore(Context context) {
        Context app = context.getApplicationContext();
        File directory = app.getFilesDir();
        file = new AtomicFile(new File(directory, "nice-license-v1.txt"));
        identityFile = new AtomicFile(new File(directory, "nice-license-device-v1.bin"));
        clockFile = new AtomicFile(new File(directory, "nice-license-clock-v1.txt"));
        receiptFile = new AtomicFile(new File(directory, "nice-license-activation-v1.bin"));
        try { deviceId = deviceId(app); }
        catch (IOException failure) { throw new IllegalStateException("Nice license identity unavailable", failure); }
    }

    public String deviceId() { return deviceId; }

    /** Empty means unreadable or absent; callers must treat it as unauthorized. */
    public String code() {
        synchronized (STORE_LOCK) {
            try { return readCode(); }
            catch (IOException | RuntimeException unavailable) { return ""; }
        }
    }

    /** Persists the greatest observed wall-clock value. Corruption/write failure is fail-closed. */
    public long effectiveNowMillis(long wallNowMillis) throws IOException {
        synchronized (STORE_LOCK) {
            if (wallNowMillis < 0) throw new IOException("Invalid system time");
            long previous = readClock();
            long elapsed = android.os.SystemClock.elapsedRealtime();
            long effective = com.nice.mm.core.license.OfflineLicenseDeadline.effectiveTime(
                    wallNowMillis, previous, lastEffective, lastElapsed, elapsed);
            if (previous == 0 || effective > previous) writeClock(effective);
            lastEffective = effective;
            lastElapsed = elapsed;
            return effective;
        }
    }

    public record Snapshot(String code, String deviceId, long effectiveNowMillis,
                           OfflineLicenseVerifier.Result result) { }

    public Snapshot snapshot(long wallNowMillis) throws IOException {
        synchronized (STORE_LOCK) {
            String current = readCode();
            long effective = effectiveNowMillis(wallNowMillis);
            OfflineLicenseVerifier.Result result = OfflineLicenseVerifier.verify(current, deviceId, effective,
                    OfflineLicenseVerifier.publicKeyDerBase64());
            return new Snapshot(current, deviceId, effective, result);
        }
    }

    public OfflineLicenseVerifier.Result status(long wallNowMillis) throws IOException {
        return snapshot(wallNowMillis).result();
    }

    public void save(String candidate, long wallNowMillis) throws IOException {
        synchronized (STORE_LOCK) {
            if (candidate == null || candidate.length() > MAX_CODE_CHARS) throw new IOException("License too large");
            long nowMillis = effectiveNowMillis(wallNowMillis);
            String normalized = candidate.trim();
            OfflineLicenseVerifier.Result result = OfflineLicenseVerifier.verify(normalized, deviceId, nowMillis,
                    OfflineLicenseVerifier.publicKeyDerBase64());
            if (!result.authorized()) throw new IOException("Invalid license");
            byte[] bytes = normalized.getBytes(StandardCharsets.US_ASCII);
            if (bytes.length < 1 || bytes.length > MAX_CODE_CHARS) throw new IOException("License too large");
            writeAtomic(file, bytes, "License write failed");
            if (readActivation(normalized, nowMillis) == 0L) {
                try {
                    writeAtomic(receiptFile, OfflineLicenseReceipt.encode(normalized, nowMillis),
                            "Activation receipt write failed");
                } catch (IOException unavailable) {
                    // The license is already committed. Missing display metadata must not undo it.
                }
            }
        }
    }

    long activatedAtMillis(Snapshot snapshot) {
        if (!snapshot.result().authorized()) return 0L;
        synchronized (STORE_LOCK) {
            return readActivation(snapshot.code(), snapshot.effectiveNowMillis());
        }
    }

    private long readActivation(String verifiedCode, long verifiedAtMillis) {
        try (FileInputStream input = receiptFile.openRead()) {
            byte[] record = readBounded(input, OfflineLicenseReceipt.SIZE + 1);
            return OfflineLicenseReceipt.activatedAt(record, verifiedCode, verifiedAtMillis);
        } catch (IOException | RuntimeException unavailable) {
            // Old versions stored no activation time; never substitute issue or verification time.
            return 0L;
        }
    }

    private String readCode() throws IOException {
        if (!exists(file)) return "";
        try (FileInputStream input = file.openRead()) {
            byte[] bytes = readBounded(input, MAX_CODE_CHARS + 1);
            if (bytes.length < 1 || bytes.length > MAX_CODE_CHARS) throw new IOException("License unavailable");
            for (byte value : bytes) if ((value & 0x80) != 0) throw new IOException("Invalid license encoding");
            return new String(bytes, StandardCharsets.US_ASCII);
        }
    }

    private long readClock() throws IOException {
        if (!exists(clockFile)) return 0;
        final String text;
        try (FileInputStream input = clockFile.openRead()) {
            byte[] bytes = readBounded(input, 129);
            if (bytes.length < 1 || bytes.length > 128) throw new IOException("Clock state unavailable");
            text = new String(bytes, StandardCharsets.US_ASCII).trim();
        }
        String[] fields = text.split("\\.", -1);
        if (fields.length != 3 || !"NICECLOCK1".equals(fields[0])) throw new IOException("Clock state invalid");
        final long value;
        try { value = Long.parseLong(fields[1]); }
        catch (NumberFormatException invalid) { throw new IOException("Clock state invalid", invalid); }
        if (value <= 0 || !clockDigest(value).equals(fields[2])) throw new IOException("Clock state invalid");
        return value;
    }

    private void writeClock(long value) throws IOException {
        byte[] bytes = ("NICECLOCK1." + value + "." + clockDigest(value) + "\n").getBytes(StandardCharsets.US_ASCII);
        writeAtomic(clockFile, bytes, "Clock state write failed");
    }

    private String clockDigest(long value) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest((deviceId + "\n" + value)
                    .getBytes(StandardCharsets.US_ASCII));
            StringBuilder text = new StringBuilder(64);
            for (byte item : digest) text.append(String.format(java.util.Locale.ROOT, "%02x", item & 0xff));
            return text.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }

    /** Bounded compatibility reader for Android 27; it never buffers beyond the caller's limit. */
    private static byte[] readBounded(InputStream input, int limit) throws IOException {
        ByteArrayOutputStream output = new ByteArrayOutputStream(Math.min(limit, 256));
        byte[] buffer = new byte[256];
        int total = 0;
        while (total < limit) {
            int count = input.read(buffer, 0, Math.min(buffer.length, limit - total));
            if (count < 0) break;
            if (count == 0) {
                int single = input.read();
                if (single < 0) break;
                output.write(single);
                total++;
                continue;
            }
            output.write(buffer, 0, count);
            total += count;
        }
        return output.toByteArray();
    }

    private static void writeAtomic(AtomicFile target, byte[] bytes, String message) throws IOException {
        FileOutputStream output = null;
        try {
            output = target.startWrite();
            output.write(bytes);
            target.finishWrite(output);
        } catch (IOException | RuntimeException failure) {
            if (output != null) {
                try { target.failWrite(output); }
                catch (RuntimeException cleanupFailure) { failure.addSuppressed(cleanupFailure); }
            }
            if (failure instanceof IOException io) throw io;
            throw new IOException(message, failure);
        }
    }

    private static boolean exists(AtomicFile target) {
        File base = target.getBaseFile();
        return base.exists() || new File(base.getPath() + ".bak").exists();
    }

    private String deviceId(Context context) throws IOException {
        byte[] token;
        synchronized (ID_LOCK) {
            if (exists(identityFile)) {
                try (FileInputStream input = identityFile.openRead()) {
                    token = readBounded(input, 33);
                    if (token.length != 32 || input.read() != -1) throw new IOException("Invalid device identity");
                }
            } else {
                token = new byte[32];
                new SecureRandom().nextBytes(token);
                writeAtomic(identityFile, token, "Device identity write failed");
            }
        }
        byte[] prefix = ("NICE-OFFLINE-DEVICE-V1\n" + context.getPackageName() + "\n")
                .getBytes(StandardCharsets.UTF_8);
        byte[] material = Arrays.copyOf(prefix, prefix.length + token.length);
        System.arraycopy(token, 0, material, prefix.length, token.length);
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(material);
            StringBuilder text = new StringBuilder(64);
            for (byte item : digest) text.append(String.format(java.util.Locale.ROOT, "%02x", item & 0xff));
            return text.toString();
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
}
