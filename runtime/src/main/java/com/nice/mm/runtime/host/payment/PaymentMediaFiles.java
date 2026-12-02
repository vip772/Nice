package com.nice.mm.runtime.host.payment;

import android.content.Context;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.config.PaymentMediaStore;
import com.nice.mm.runtime.host.HostEnvironment;
import java.io.*;
import java.security.MessageDigest;

/** Immutable bounded disk inbox: successful files survive feature close for asynchronous native readers.
 * No threads, timers, open streams or in-memory file cache survive a call. Never evict a native input.
 * At capacity fail closed; host app data removal releases this persistent inbox.
 */
public final class PaymentMediaFiles {
    private static final java.util.concurrent.atomic.AtomicBoolean COPYING = new java.util.concurrent.atomic.AtomicBoolean();
    private static final java.util.concurrent.atomic.AtomicBoolean GROUP_MONITOR_COPYING = new java.util.concurrent.atomic.AtomicBoolean();
    private static final long LIMIT = 256L * 1024 * 1024;
    private final Context application;
    private final FeatureContext owner;
    public PaymentMediaFiles(FeatureContext owner, Context application) {
        this.owner = owner;
        this.application = application.getApplicationContext();
    }
    public String resolve(String reference) throws Exception {
        HostEnvironment.requireWorker();
        if (!reference.startsWith(PaymentMediaStore.PREFIX)) return reference;
        if (!owner.isActive()) throw new IOException("Inactive media owner");
        String id = reference.substring(PaymentMediaStore.PREFIX.length());
        if (!id.matches("[a-f0-9]{64}(\\.[a-z0-9]{1,10})?")) throw new IOException("Invalid media identity");
        // The group monitor owns an independent copy slot and inbox; it cannot crowd payment inputs.
        java.util.concurrent.atomic.AtomicBoolean copying = owner.id().equals("group_leave_monitor")
                ? GROUP_MONITOR_COPYING : COPYING;
        if (!copying.compareAndSet(false, true)) throw new IOException("Media publication busy");
        try {
            String inbox = switch (owner.id()) {
                case "auto_transfer" -> "nice-transfer-inputs";
                case "group_leave_monitor" -> "nice-group-leave-inputs";
                default -> "nice-payment-inputs";
            };
            File directory = new File(application.getFilesDir(), inbox);
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Media inbox unavailable");
            File target = new File(directory, id);
            if (target.isFile()) {
                if (target.length() <= 0 || target.length() > 100L * 1024 * 1024) throw new IOException("Invalid cached media");
                MessageDigest cachedDigest = MessageDigest.getInstance("SHA-256");
                long cachedBytes = 0;
                try (InputStream cached = new FileInputStream(target)) {
                    byte[] block = new byte[8192]; int read;
                    while ((read = cached.read(block)) != -1) {
                        if (!owner.isActive()) throw new IOException("Inactive media owner");
                        cachedBytes += read;
                        if (cachedBytes > 100L * 1024 * 1024) throw new IOException("Invalid cached media");
                        cachedDigest.update(block, 0, read);
                    }
                }
                StringBuilder hex = new StringBuilder(64);
                for (byte value : cachedDigest.digest()) {
                    hex.append(Character.forDigit((value >>> 4) & 15, 16));
                    hex.append(Character.forDigit(value & 15, 16));
                }
                if (cachedBytes == 0 || !id.startsWith(hex.toString()) || !owner.isActive())
                    throw new IOException("Invalid cached media digest");
                return target.getAbsolutePath();
            }
            File[] files = directory.listFiles();
            long bytes = 0; int count = 0;
            if (files != null) for (File file : files) { bytes += file.length(); count++; }
            if (count >= 64) throw new IOException("Media inbox count capacity");
            File temporary = File.createTempFile("incoming-", ".tmp", directory);
            try {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                long total = 0;
                try (InputStream input = application.getContentResolver().openInputStream(PaymentMediaStore.uriForReference(reference));
                     FileOutputStream output = new FileOutputStream(temporary)) {
                    if (input == null) throw new IOException("Media input unavailable");
                    byte[] block = new byte[8192]; int read;
                    while ((read = input.read(block)) != -1) {
                        if (!owner.isActive()) throw new IOException("Inactive media owner");
                        total += read;
                        if (total > 100L * 1024 * 1024 || total + bytes > LIMIT) throw new IOException("Media inbox byte capacity");
                        digest.update(block, 0, read); output.write(block, 0, read);
                    }
                    output.getFD().sync();
                }
                StringBuilder hex = new StringBuilder(64);
                for (byte value : digest.digest()) {
                    hex.append(Character.forDigit((value >>> 4) & 15, 16));
                    hex.append(Character.forDigit(value & 15, 16));
                }
                if (total == 0 || !id.startsWith(hex.toString()) || !owner.isActive()) throw new IOException("Invalid media content");
                if (!temporary.renameTo(target)) throw new IOException("Media inbox publication failed");
                return target.getAbsolutePath();
            } finally {
                if (temporary.exists() && !temporary.delete()) owner.report(new IOException("Media input cleanup failed"));
            }
        } finally { copying.set(false); }
    }
}
