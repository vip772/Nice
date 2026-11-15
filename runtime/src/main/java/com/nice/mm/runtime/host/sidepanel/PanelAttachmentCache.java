package com.nice.mm.runtime.host.sidepanel;

import java.io.*;
import java.security.*;
import java.util.*;
import java.util.function.BooleanSupplier;

/** Homepage-only disk budget. Disk work is serialized off-main; leases never inspect disk. */
public final class PanelAttachmentCache {
    public static final int MAX_FILES = 16;
    public static final int MAX_READERS = 32;
    public static final long MAX_FILE_BYTES = 100L * 1024 * 1024;
    public static final long MAX_SELECTED_BYTES = 256L * 1024 * 1024;
    public static final long MAX_BYTES = 512L * 1024 * 1024;
    @FunctionalInterface public interface Source { InputStream open(String reference) throws IOException; }
    private final File directory;
    private final Runnable unused;
    private final Object state = new Object();
    private final Object io = new Object();
    private Set<String> current = Set.of(), staged = Set.of();
    private final Map<String,Integer> readers = new HashMap<>();
    private final Set<String> deleting = new HashSet<>();
    private boolean closed;
    public PanelAttachmentCache(File directory, Runnable unused) { this.directory = directory; this.unused = unused; }
    public AutoCloseable acquire(File file) {
        if (file == null || !directory.equals(file.getParentFile())) return null;
        String name = file.getName();
        synchronized (state) {
            if (closed || deleting.contains(name) || (!current.contains(name) && !staged.contains(name))) return null;
            if (readers.values().stream().mapToInt(Integer::intValue).sum() >= MAX_READERS) return null;
            readers.merge(name, 1, Integer::sum);
        }
        return new AutoCloseable() {
            private boolean released;
            @Override public void close() {
                boolean notify;
                synchronized (state) {
                    if (released) return;
                    released = true;
                    int count = readers.get(name) - 1;
                    if (count == 0) readers.remove(name); else readers.put(name, count);
                    notify = !closed && count == 0 && !current.contains(name) && !staged.contains(name);
                }
                if (notify) unused.run();
            }
        };
    }
    public void publish(Collection<File> files) {
        Set<String> names = new HashSet<>();
        for (File file : files) names.add(file.getName());
        synchronized (state) { if (!closed) current = Set.copyOf(names); }
    }
    public Map<String,File> prepare(Collection<String> references, Source source, BooleanSupplier active) throws IOException {
        synchronized (io) {
            Map<String,String> requested = new LinkedHashMap<>();
            for (String reference : references) {
                if (!reference.matches("nice-media:[a-f0-9]{64}\\.[a-z0-9]{1,10}")) throw new IOException("Invalid home attachment");
                requested.put(reference, reference.substring("nice-media:".length()));
            }
            if (requested.size() > 10) throw new IOException("Home attachment slots");
            synchronized (state) {
                if (closed) throw new IOException("Home attachment owner closed");
                staged = Set.copyOf(requested.values());
            }
            if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Home attachment directory");
            trimLocked();
            Map<String,File> result = new LinkedHashMap<>();
            long selectedBytes = 0;
            for (var entry : requested.entrySet()) {
                if (!active.getAsBoolean()) throw new InterruptedIOException("Home attachment cancelled");
                String name = entry.getValue();
                File target = new File(directory, name);
                if (!target.isFile()) {
                    long[] usage = usage();
                    if (usage[0] >= MAX_FILES) throw new IOException("Home attachment count capacity");
                    long allowance = Math.min(MAX_FILE_BYTES, MAX_BYTES - usage[1]);
                    if (allowance <= 0) throw new IOException("Home attachment byte capacity");
                    File temporary = new File(directory, name + ".import");
                    try {
                        MessageDigest digest = digest();
                        long total = 0;
                        try (InputStream input = source.open(entry.getKey()); OutputStream output = new FileOutputStream(temporary)) {
                            if (input == null) throw new IOException("Home attachment unavailable");
                            byte[] block = new byte[8192]; int count;
                            while ((count = input.read(block)) != -1) {
                                if (!active.getAsBoolean()) throw new InterruptedIOException("Home attachment cancelled");
                                total += count;
                                if (total > allowance || selectedBytes + total > MAX_SELECTED_BYTES) throw new IOException("Home attachment byte capacity");
                                digest.update(block, 0, count); output.write(block, 0, count);
                            }
                        }
                        if (total == 0 || !name.startsWith(hex(digest.digest()))) throw new IOException("Home attachment digest");
                        if (!temporary.renameTo(target)) throw new IOException("Home attachment publication");
                    } finally {
                        if (temporary.exists() && !temporary.delete()) throw new IOException("Home attachment temporary cleanup");
                    }
                }
                long size = target.length();
                selectedBytes += size;
                if (size <= 0 || size > MAX_FILE_BYTES || selectedBytes > MAX_SELECTED_BYTES) throw new IOException("Home attachment capacity");
                result.put(entry.getKey(), target);
            }
            return Map.copyOf(result);
        }
    }
    public void trim() throws IOException { synchronized (io) { trimLocked(); } }
    private void trimLocked() throws IOException {
        File[] files = directory.listFiles();
        if (files == null) return;
        for (File file : files) {
            String name = file.getName();
            synchronized (state) {
                if (current.contains(name) || staged.contains(name) || readers.containsKey(name)) continue;
                deleting.add(name);
            }
            try {
                if (file.exists() && !file.delete()) throw new IOException("Home attachment cleanup");
            } finally { synchronized (state) { deleting.remove(name); } }
        }
        long[] usage = usage();
        if (usage[0] > MAX_FILES || usage[1] > MAX_BYTES) throw new IOException("Home attachment cache capacity");
    }
    private long[] usage() throws IOException {
        File[] files = directory.listFiles();
        if (files == null) throw new IOException("Home attachment enumeration");
        long count = 0, bytes = 0;
        for (File file : files) { count++; bytes += file.length(); }
        return new long[]{count, bytes};
    }
    private static String hex(byte[] bytes) {
        char[] result = new char[bytes.length * 2];
        final String digits = "0123456789abcdef";
        for (int i = 0; i < bytes.length; i++) { result[i * 2] = digits.charAt((bytes[i] & 255) >>> 4); result[i * 2 + 1] = digits.charAt(bytes[i] & 15); }
        return new String(result);
    }
    private static MessageDigest digest() {
        try { return MessageDigest.getInstance("SHA-256"); }
        catch (NoSuchAlgorithmException impossible) { throw new AssertionError(impossible); }
    }
    public void close() { synchronized (state) { closed = true; current = Set.of(); staged = Set.of(); } }
    public boolean cleanupComplete() { synchronized (state) { return readers.isEmpty(); } }
}
