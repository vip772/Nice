package com.nice.mm.runtime.host.forward;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.util.Locale;
import java.util.UUID;
import java.util.function.LongSupplier;
import java.util.regex.Pattern;

/** Independent, bounded handoff store. Open descriptors survive expiry/unlink on Android/Linux. */
public final class ForwardShareFiles {
    public static final long MAX_FILE = 100L * 1024 * 1024;
    public static final long MAX_BYTES = 256L * 1024 * 1024;
    public static final long LIFETIME_MS = 24L * 60 * 60 * 1000;
    public static final int MAX_FILES = 32;
    private static final Pattern TOKEN = Pattern.compile("[a-f0-9]{32}_[0-9]{1,16}_[0-9]{1,9}_[a-z0-9]{1,10}");
    private final File directory;
    private final LongSupplier clock;
    private final java.util.function.Consumer<String> revoke;

    public ForwardShareFiles(File directory, LongSupplier clock) { this(directory, clock, token -> {}); }
    public ForwardShareFiles(File directory, LongSupplier clock, java.util.function.Consumer<String> revoke) {
        this.directory = directory; this.clock = clock; this.revoke = revoke;
    }

    public synchronized String stage(long bytes, String extension) throws IOException {
        if (bytes < 1 || bytes > MAX_FILE) throw new IOException("Share file capacity");
        if (!directory.isDirectory() && !directory.mkdirs()) throw new IOException("Share directory unavailable");
        File[] files = scan();
        long used = 0;
        for (File file : files) used = Math.addExact(used, size(tokenOf(file)));
        if (files.length >= MAX_FILES || bytes > MAX_BYTES - used) throw new IOException("Share store capacity");
        String ext = extension == null ? "bin" : extension.toLowerCase(Locale.ROOT);
        if (!ext.matches("[a-z0-9]{1,10}")) ext = "bin";
        String token = UUID.randomUUID().toString().replace("-", "") + "_" + clock.getAsLong() + "_" + bytes + "_" + ext;
        File part = path(token, ".part");
        if (!part.createNewFile()) throw new IOException("Share token collision");
        return token;
    }

    public synchronized File writable(String token) throws IOException { return existing(token, ".part"); }
    public synchronized File readable(String token) throws IOException { return existing(token, ".bin"); }
    public synchronized void commit(String token) throws IOException {
        File part = existing(token, ".part");
        if (part.length() != size(token)) throw new IOException("Incomplete share file");
        Files.move(part.toPath(), path(token, ".bin").toPath());
    }
    public synchronized void abort(String token) throws IOException {
        validate(token);
        Files.deleteIfExists(path(token, ".part").toPath());
        Files.deleteIfExists(path(token, ".bin").toPath());
        revoke.accept(token);
    }
    public String extension(String token) throws IOException { validate(token); return token.substring(token.lastIndexOf('_') + 1); }
    public long size(String token) throws IOException {
        validate(token);
        try {
            long value = Long.parseLong(token.split("_")[2]);
            if (value < 1 || value > MAX_FILE) throw new IOException("Share size invalid");
            return value;
        } catch (NumberFormatException failure) { throw new IOException("Share size invalid"); }
    }
    private File existing(String token, String suffix) throws IOException {
        validate(token);
        File file = path(token, suffix);
        if (expired(token)) { abort(token); throw new IOException("Share expired"); }
        if (Files.isSymbolicLink(file.toPath()) || !file.isFile()) throw new IOException("Share unavailable");
        return file;
    }
    private File[] scan() throws IOException {
        File[] files = directory.listFiles();
        if (files == null || files.length > MAX_FILES + 1) throw new IOException("Share directory invalid");
        java.util.ArrayList<File> kept = new java.util.ArrayList<>();
        for (File file : files) {
            String token = tokenOf(file);
            validate(token);
            if (Files.isSymbolicLink(file.toPath()) || !file.isFile()) throw new IOException("Share directory invalid");
            if (expired(token)) { Files.delete(file.toPath()); revoke.accept(token); } else kept.add(file);
        }
        return kept.toArray(File[]::new);
    }
    private boolean expired(String token) throws IOException {
        try {
            long created = Long.parseLong(token.split("_")[1]);
            long now = clock.getAsLong();
            return now < created || now - created >= LIFETIME_MS;
        } catch (NumberFormatException failure) { throw new IOException("Share time invalid"); }
    }
    private String tokenOf(File file) throws IOException {
        String name = file.getName();
        if (!name.endsWith(".part") && !name.endsWith(".bin")) throw new IOException("Share entry invalid");
        return name.substring(0, name.lastIndexOf('.'));
    }
    private File path(String token, String suffix) throws IOException { validate(token); return new File(directory, token + suffix); }
    private void validate(String token) throws IOException {
        if (token == null || !TOKEN.matcher(token).matches()) throw new IOException("Share token invalid");
    }
}
