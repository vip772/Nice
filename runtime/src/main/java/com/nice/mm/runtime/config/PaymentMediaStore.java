package com.nice.mm.runtime.config;

import android.content.Context;
import android.net.Uri;
import java.io.*;
import java.security.*;
import java.util.*;

/** Immutable content-addressed attachments. Access is restricted by ConfigProvider caller checks. */
public final class PaymentMediaStore {
    public static final String PREFIX = "nice-media:";
    public static Uri uriForReference(String reference) {
        if (!reference.startsWith(PREFIX)) throw new IllegalArgumentException("Invalid media reference");
        return ConfigStore.URI.buildUpon().path("/payment-media")
                .appendPath(reference.substring(PREFIX.length())).build();
    }
    private final File directory;
    public PaymentMediaStore(Context context) { directory = new File(context.getFilesDir(), "payment-media"); }
    public File resolve(String id) throws IOException {
        if (!id.matches("[a-f0-9]{64}(\\.[a-z0-9]{1,10})?")) throw new IOException("Invalid media identity");
        File file = new File(directory, id);
        if (!file.isFile() || file.length() <= 0 || file.length() > PaymentBackupArchive.MAX_ATTACHMENT_BYTES)
            throw new IOException("Media unavailable");
        return file;
    }
    public String importDocument(Context context, Uri uri, String extension) throws IOException {
        return importDocument(context, uri, extension, PaymentBackupArchive.MAX_ATTACHMENT_BYTES, file -> { });
    }
    @FunctionalInterface public interface Validator { void validate(File file) throws IOException; }
    /** Validate staged bytes before immutable publication; existing callers keep their original limit. */
    public String importDocument(Context context, Uri uri, String extension, long maxBytes, Validator validator) throws IOException {
        if (maxBytes <= 0 || maxBytes > PaymentBackupArchive.MAX_ATTACHMENT_BYTES) throw new IOException("Media limit");
        Objects.requireNonNull(validator);
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) throw new IOException("Media requires worker");
        if (!extension.matches("[a-z0-9]{1,10}")) throw new IOException("Invalid media extension");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Media directory unavailable");
        File temporary = File.createTempFile("incoming-", ".tmp", directory);
        try {
            MessageDigest digest;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
            long total = 0;
            try (InputStream input = context.getContentResolver().openInputStream(uri);
                 FileOutputStream output = new FileOutputStream(temporary)) {
                if (input == null) throw new IOException("Document unavailable");
                byte[] block = new byte[8192]; int n;
                while ((n = input.read(block)) != -1) {
                    total += n;
                    if (total > maxBytes) throw new IOException("Media capacity");
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media cancelled");
                    digest.update(block, 0, n); output.write(block, 0, n);
                }
                output.getFD().sync();
            }
            if (total == 0) throw new IOException("Empty media");
            validator.validate(temporary);
            if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media cancelled");
            String id = hex(digest.digest()) + "." + extension;
            publish(id, temporary);
            return PREFIX + id;
        } finally { if (temporary.exists() && !temporary.delete()) temporary.deleteOnExit(); }
    }
    static final Object LOCK = new Object();
    public void publish(String id, File source) throws IOException {
        synchronized (LOCK) { publishLocked(id, source); }
    }
    private void publishLocked(String id, File source) throws IOException {
        if (!id.matches("[a-f0-9]{64}(\\.[a-z0-9]{1,10})?")) throw new IOException("Invalid media identity");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Media directory unavailable");
        File target = new File(directory, id);
        if (target.exists()) { verify(id, resolve(id)); verify(id, source); return; }
        File[] files = directory.listFiles(file -> !file.getName().startsWith("incoming-"));
        long bytes = source.length(); int count = 0;
        if (files != null) for (File file : files) { bytes += file.length(); count++; }
        if (count >= PaymentBackupArchive.MAX_ATTACHMENTS || bytes > PaymentBackupArchive.MAX_TOTAL_BYTES)
            throw new IOException("Media storage capacity");
        verify(id, source);
        if (!source.renameTo(target)) throw new IOException("Media publication failed");
    }
    public Map<String,File> referenced(Map<String,?> configuration) throws IOException {
        Map<String,File> result = new TreeMap<>();
        for (String id : referenceIds(configuration)) result.put(id, resolve(id));
        return result;
    }
    static Set<String> referenceIds(Map<String,?> configuration) throws IOException {
        Set<String> result = new TreeSet<>();
        var pattern = java.util.regex.Pattern.compile("nice-media:([a-f0-9]{64}(?:\\.[a-z0-9]{1,10})?)(?![a-zA-Z0-9.])");
        for (var entry : configuration.entrySet()) if ((entry.getKey().startsWith("auto_redpacket.") || entry.getKey().startsWith("auto_transfer.") || entry.getKey().startsWith("home_extension.home_") || entry.getKey().startsWith("home_side_panel.") || entry.getKey().startsWith("four_page_immersive.") || entry.getKey().startsWith("message_bubble.")) && entry.getValue() instanceof String text) {
            var matcher = pattern.matcher(text);
            while (matcher.find()) {
                result.add(matcher.group(1));
                if (result.size() > PaymentBackupArchive.MAX_ATTACHMENTS) throw new IOException("Media reference capacity");
            }
        }
        result.addAll(GroupLeaveMonitorMedia.referenceIds(configuration));
        if (result.size() > PaymentBackupArchive.MAX_ATTACHMENTS) throw new IOException("Media reference capacity");
        for (com.nice.mm.core.feature.FloatingHomeBarSettings.Slot slot
                : com.nice.mm.core.feature.FloatingHomeBarSettings.SLOTS) {
            Object value = configuration.get(slot.icon().id());
            if (value == null) continue;
            if (!(value instanceof String reference) || !slot.icon().accepts(reference))
                throw new IOException("Invalid home bar icon reference");
            if (!reference.isEmpty()) {
                result.add(reference.substring(PREFIX.length()));
                if (result.size() > PaymentBackupArchive.MAX_ATTACHMENTS) throw new IOException("Media reference capacity");
            }
        }
        try {
            // Parse actual ringtone fields, including disabled rules/templates, not user-entered labels or IDs.
            for (String reference : com.nice.mm.core.feature.CustomNotificationSettings.ringtoneReferences(configuration)) {
                result.add(reference.substring(PREFIX.length()));
                if (result.size() > PaymentBackupArchive.MAX_ATTACHMENTS) throw new IOException("Media reference capacity");
            }
        } catch (IllegalArgumentException invalid) { throw new IOException("Invalid notification rules", invalid); }
        Object avatars = configuration.get(com.nice.mm.core.feature.CustomFriendAvatarSettings.ENTRIES.id());
        if (avatars != null) {
            if (!(avatars instanceof String encoded)) throw new IOException("Invalid avatar mapping type");
            try {
                // Parse values, not the opaque identity column, which must never introduce attachments.
                for (String reference : com.nice.mm.core.feature.CustomFriendAvatarSettings.entries(encoded).values()) {
                    result.add(reference.substring(PREFIX.length()));
                    if (result.size() > PaymentBackupArchive.MAX_ATTACHMENTS) throw new IOException("Media reference capacity");
                }
            } catch (IllegalArgumentException invalid) { throw new IOException("Invalid avatar mapping", invalid); }
        }
        return result;
    }
    /** Notification audio keeps its import contract even when supplied by a checksummed archive. */
    public static void validateNotificationReferences(Map<String, ?> configuration, Map<String, File> attachments) throws IOException {
        final Set<String> references;
        try { references = com.nice.mm.core.feature.CustomNotificationSettings.ringtoneReferences(configuration); }
        catch (IllegalArgumentException invalid) { throw new IOException("Invalid notification rules", invalid); }
        for (String reference : references) {
            File file = attachments.get(reference.substring(PREFIX.length()));
            if (file == null) throw new IOException("Missing notification ringtone");
            validateNotificationRingtone(file);
        }
    }
    public static void validateNotificationRingtone(File file) throws IOException {
        if (android.os.Looper.myLooper() == android.os.Looper.getMainLooper()) throw new IOException("Media requires worker");
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media cancelled");
        if (!file.isFile() || file.length() <= 0
                || file.length() > com.nice.mm.core.feature.CustomNotificationSettings.MAX_RINGTONE_BYTES)
            throw new IOException("Notification ringtone capacity");
        try {
            android.media.MediaExtractor extractor = new android.media.MediaExtractor();
            try {
                extractor.setDataSource(file.getAbsolutePath());
                boolean audio = false;
                for (int index = 0; index < extractor.getTrackCount(); index++) {
                    String mime = extractor.getTrackFormat(index).getString(android.media.MediaFormat.KEY_MIME);
                    if (mime != null && mime.startsWith("audio/")) { audio = true; break; }
                }
                if (!audio) throw new IOException("Notification audio track unavailable");
                if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media cancelled");
            } finally { extractor.release(); }
        } catch (RuntimeException invalid) { throw new IOException("Invalid notification ringtone", invalid); }
    }
    public void verify(String id, File file) throws IOException {
        if (id == null || !id.matches("[a-f0-9]{64}(\\.[a-z0-9]{1,10})?"))
            throw new IOException("Invalid media identity");
        if (!file.isFile() || file.length() <= 0 || file.length() > PaymentBackupArchive.MAX_ATTACHMENT_BYTES)
            throw new IOException("Media capacity");
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            long total = 0;
            try (InputStream input = new FileInputStream(file)) {
                byte[] block = new byte[8192]; int n;
                while ((n = input.read(block)) != -1) {
                    total += n;
                    if (total > PaymentBackupArchive.MAX_ATTACHMENT_BYTES) throw new IOException("Media capacity");
                    if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Media cancelled");
                    digest.update(block, 0, n);
                }
            }
            if (total == 0 || !id.substring(0, 64).equals(hex(digest.digest()))) throw new IOException("Media digest mismatch");
        } catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    public boolean exists(String id) { return new File(directory, id).isFile(); }
    public void removePublished(String id) throws IOException {
        File file = resolve(id);
        if (!file.delete()) throw new IOException("Media rollback failed");
    }
    private static String hex(byte[] bytes) {
        StringBuilder text = new StringBuilder(64);
        for (byte value : bytes) text.append(String.format(java.util.Locale.ROOT, "%02x", value & 255));
        return text.toString();
    }
}
