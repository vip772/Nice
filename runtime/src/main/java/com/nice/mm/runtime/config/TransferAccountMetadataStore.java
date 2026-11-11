package com.nice.mm.runtime.config;

import android.content.Context;
import android.util.AtomicFile;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.Comparator;
import java.io.ByteArrayOutputStream;

/** Account-derived host metadata, excluded from the user configuration and backup archive. */
public final class TransferAccountMetadataStore {
    private static final Object LOCK = new Object();
    private static final int MAX_BYTES = 262144;
    private static final int MAX_ACCOUNTS = 8;
    private TransferAccountMetadataStore() { }

    private static File file(Context context, String account) throws Exception {
        if (account == null || account.isBlank()) throw new IllegalArgumentException("Transfer account unavailable");
        byte[] digest = MessageDigest.getInstance("SHA-256").digest(account.getBytes(StandardCharsets.UTF_8));
        char[] digits = "0123456789abcdef".toCharArray();
        StringBuilder id = new StringBuilder(64);
        for (byte value : digest) { id.append(digits[(value & 255) >>> 4]); id.append(digits[value & 15]); }
        return new File(new File(context.getFilesDir(), "nice-transfer-accounts"), id + ".json");
    }
    private static long modified(File base) {
        return Math.max(base.lastModified(), Math.max(new File(base + ".bak").lastModified(), new File(base + ".new").lastModified()));
    }
    public static String read(Context context, String account) throws Exception {
        HostEnvironment.requireWorker();
        synchronized (LOCK) {
            File target = file(context, account);
            AtomicFile atomic = new AtomicFile(target);
            if (!target.exists() && !new File(target + ".bak").exists()) return "";
            try (var input = atomic.openRead()) {
                ByteArrayOutputStream bytes = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int count;
                while ((count = input.read(buffer)) != -1) {
                    if (bytes.size() + count > MAX_BYTES) throw new IOException("Transfer metadata capacity");
                    bytes.write(buffer, 0, count);
                }
                return new String(bytes.toByteArray(), StandardCharsets.UTF_8);
            }
        }
    }
    public static void write(Context context, String account, String text) throws Exception {
        HostEnvironment.requireWorker();
        byte[] data = text.getBytes(StandardCharsets.UTF_8);
        if (data.length > MAX_BYTES) throw new IOException("Transfer metadata capacity");
        synchronized (LOCK) {
            File target = file(context, account);
            File directory = target.getParentFile();
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Transfer metadata storage unavailable");
            // Prune before publishing, including interrupted AtomicFile companions.
            File[] companions = directory.listFiles((parent, name) -> name.matches("[a-f0-9]{64}\\.json(?:\\.bak|\\.new)?"));
            if (companions != null) {
                var previous = java.util.Arrays.stream(companions)
                        .map(candidate -> new File(directory, candidate.getName().replaceFirst("\\.(bak|new)$", "")))
                        .distinct().sorted(Comparator.comparingLong(TransferAccountMetadataStore::modified)).toList();
                int retained = 0;
                for (File candidate : previous) if (!candidate.equals(target)) retained++;
                for (File candidate : previous) {
                    if (retained < MAX_ACCOUNTS || candidate.equals(target)) continue;
                    new AtomicFile(candidate).delete();
                    if (candidate.exists() || new File(candidate + ".bak").exists() || new File(candidate + ".new").exists())
                        throw new IOException("Transfer metadata pruning failed");
                    retained--;
                }
            }
            AtomicFile atomic = new AtomicFile(target);
            FileOutputStream output = null;
            try {
                output = atomic.startWrite();
                output.write(data);
                atomic.finishWrite(output);
            } catch (IOException | RuntimeException failure) {
                if (output != null) atomic.failWrite(output);
                throw failure;
            }
        }
    }
}