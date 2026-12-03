package com.nice.mm.runtime.config;

import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import java.io.*;
import java.util.*;
import java.util.zip.*;

/** Bounded archive transport. Validation finishes before callers publish restored configuration. */
public final class PaymentBackupArchive {
    public static final int MAX_ATTACHMENTS = 64 + 14 + com.nice.mm.core.feature.CustomFriendAvatarSettings.MAX_AVATARS
            + com.nice.mm.core.feature.FloatingHomeBarSettings.SLOTS.size();
    public static final long MAX_ATTACHMENT_BYTES = 100L * 1024 * 1024;
    // Preserve original 64/256MiB, 14*32MiB bubbles, and 128*5MiB avatars;
    // add four independently owned home-bar PNG slots (4MiB max). These are streamed disk limits.
    public static final long MAX_TOTAL_BYTES = (256L + 14L * 32) * 1024 * 1024
            + com.nice.mm.core.feature.CustomFriendAvatarSettings.MAX_AVATARS
                    * com.nice.mm.core.feature.CustomFriendAvatarSettings.MAX_FILE_BYTES
            + com.nice.mm.core.feature.FloatingHomeBarSettings.SLOTS.size()
                    * com.nice.mm.core.feature.FloatingHomeBarSettings.MAX_ICON_BYTES;
    private PaymentBackupArchive() { }
    public record Restored(Map<String,Object> configuration, Map<String,File> attachments) { }
    public static void write(ConfigSchema schema, Map<String,?> configuration,
                             Map<String,File> attachments, OutputStream output) throws IOException {
        if (attachments.size() > MAX_ATTACHMENTS) throw new IOException("Attachment capacity");
        long total = 0;
        for (var entry : attachments.entrySet()) {
            requireName(entry.getKey());
            File file = entry.getValue();
            if (!file.isFile() || !file.canRead() || file.length() <= 0 || file.length() > MAX_ATTACHMENT_BYTES)
                throw new IOException("Invalid attachment");
            total += file.length();
            if (total > MAX_TOTAL_BYTES) throw new IOException("Archive capacity");
        }
        byte[] encoded = ConfigCodec.encode(schema, configuration, true);
        long remaining = MAX_TOTAL_BYTES;
        // The caller owns the stream. Closing ZipOutputStream must not close its document descriptor.
        try (var zip = new ZipOutputStream(new FilterOutputStream(output) {
            @Override public void close() throws IOException { flush(); }
        })) {
            zip.putNextEntry(new ZipEntry("configuration.bin"));
            zip.write(encoded); zip.closeEntry();
            for (var entry : attachments.entrySet()) {
                zip.putNextEntry(new ZipEntry("media/" + entry.getKey()));
                try (var input = new FileInputStream(entry.getValue())) {
                    long copied = copy(input, zip, Math.min(MAX_ATTACHMENT_BYTES, remaining));
                    if (copied == 0) throw new IOException("Empty attachment");
                    remaining -= copied;
                }
                zip.closeEntry();
            }
        }
    }
    /** Staging must be a fresh private directory. Caller removes it on every rejected restore. */
    public static Restored read(ConfigSchema schema, InputStream input, File staging) throws IOException {
        if (!staging.isDirectory() || Objects.requireNonNull(staging.list()).length != 0)
            throw new IOException("Invalid staging directory");
        Map<String,Object> configuration = null;
        Map<String,File> attachments = new LinkedHashMap<>();
        long total = 0;
        Set<String> seen = new HashSet<>();
        Set<String> retired = Set.of();
        long readLimit = MAX_TOTAL_BYTES + 256L * 1024 * 1024;
        try (var zip = new ZipInputStream(new FilterInputStream(input) {
            @Override public void close() { }
        })) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                String name = entry.getName();
                if (entry.isDirectory() || !seen.add(name)) throw new IOException("Invalid archive entry");
                if (name.equals("configuration.bin")) {
                    byte[] bytes = ConfigCodec.readBounded(zip);
                    var legacySchema = com.nice.mm.core.config.RetiredGroupLeaveSettings.archiveSchema(schema);
                    retired = GroupLeaveMonitorConfig.retiredMediaReferences(ConfigCodec.decode(legacySchema, bytes, true));
                    configuration = GroupLeaveMonitorConfig.migrate(ConfigCodec.decode(schema, bytes, true));
                } else {
                    if (!name.startsWith("media/") || attachments.size() >= MAX_ATTACHMENTS + 64)
                        throw new IOException("Unknown archive entry");
                    String id = name.substring(6); requireName(id);
                    File file = new File(staging, id);
                    try (var output = new FileOutputStream(file)) {
                        total += copy(zip, output, Math.min(MAX_ATTACHMENT_BYTES, readLimit - total));
                        output.getFD().sync();
                    }
                    if (file.length() == 0) throw new IOException("Empty attachment");
                    attachments.put(id, file);
                }
                zip.closeEntry();
            }
        }
        if (configuration == null) throw new IOException("Missing configuration");
        Set<String> retained = PaymentMediaStore.referenceIds(configuration);
        for (String id : retired) {
            if (retained.contains(id)) continue;
            File obsolete = attachments.remove(id);
            if (obsolete != null && !obsolete.delete()) throw new IOException("Retired attachment cleanup failed");
        }
        long retainedBytes = 0;
        for (File file : attachments.values()) retainedBytes += file.length();
        if (attachments.size() > MAX_ATTACHMENTS || retainedBytes > MAX_TOTAL_BYTES)
            throw new IOException("Archive capacity");
        return new Restored(configuration, Map.copyOf(attachments));
    }
    private static void requireName(String name) throws IOException {
        if (!name.matches("[a-f0-9]{64}(\\.[a-z0-9]{1,10})?")) throw new IOException("Invalid attachment name");
    }
    private static long copy(InputStream input, OutputStream output, long limit) throws IOException {
        byte[] block = new byte[8192]; long count = 0; int n;
        while ((n = input.read(block)) != -1) {
            count += n;
            if (count > limit) throw new IOException("Attachment capacity");
            output.write(block, 0, n);
        }
        return count;
    }
}
