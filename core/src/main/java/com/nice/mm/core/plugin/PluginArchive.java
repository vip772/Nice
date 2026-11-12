package com.nice.mm.core.plugin;

import com.nice.mm.core.feature.ScriptPluginSettings;
import java.io.*;
import java.nio.file.*;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.*;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/** Worker-only attachment operations. Never visits private runtime data or follows links. */
public final class PluginArchive {
    public static final int MAX_ENTRIES = 256, MAX_DEPTH = 8;
    public static final long MAX_BYTES = 32L * 1024 * 1024;
    private static final LinkOption[] NO_LINKS = {LinkOption.NOFOLLOW_LINKS};
    private PluginArchive() { }

    private static Path plugin(Path root, String id) throws IOException {
        if (!ScriptPluginSettings.validId(id)) throw new IOException("Plugin identity");
        if (Files.isSymbolicLink(root)) throw new IOException("Plugin root link");
        Path base = root.toRealPath();
        Path directory = base.resolve(id);
        if (Files.isSymbolicLink(directory)) throw new IOException("Plugin directory link");
        if (Files.exists(directory, NO_LINKS)
                && (!Files.isDirectory(directory, NO_LINKS)
                    || !directory.toRealPath().getParent().equals(base)))
            throw new IOException("Plugin directory boundary");
        return directory;
    }

    private static void checkCancelled() throws InterruptedIOException {
        if (Thread.currentThread().isInterrupted()) throw new InterruptedIOException("Plugin cancelled");
    }

    private static List<Path> entries(Path directory, boolean sharing) throws IOException {
        var entries = new ArrayList<Path>();
        long bytes = 0;
        try (var walk = Files.walk(directory, MAX_DEPTH + 1)) {
            var iterator = walk.iterator();
            while (iterator.hasNext()) {
                checkCancelled();
                Path path = iterator.next();
                if (path.equals(directory)) continue;
                if (entries.size() >= MAX_ENTRIES || directory.relativize(path).getNameCount() > MAX_DEPTH)
                    throw new IOException("Plugin attachment count or depth");
                BasicFileAttributes attributes = Files.readAttributes(path, BasicFileAttributes.class, NO_LINKS);
                if (attributes.isSymbolicLink() || !attributes.isRegularFile() && !attributes.isDirectory())
                    throw new IOException("Plugin attachment type");
                if (sharing && attributes.isRegularFile() && (bytes += attributes.size()) > MAX_BYTES)
                    throw new IOException("Plugin attachment capacity");
                entries.add(path);
            }
        } catch (UncheckedIOException failure) { throw failure.getCause(); }
        entries.sort(Comparator.naturalOrder());
        return entries;
    }

    private static void checkParents(Path directory, Path path) throws IOException {
        for (Path cursor = path; !cursor.equals(directory.getParent()); cursor = cursor.getParent())
            if (Files.isSymbolicLink(cursor)) throw new IOException("Plugin attachment link");
    }

    public static Path zip(Path root, String id, Path output) throws IOException {
        Path directory = plugin(root, id);
        if (!Files.isRegularFile(directory.resolve("main.java"), NO_LINKS))
            throw new IOException("Plugin source missing");
        List<Path> entries = entries(directory, true);
        boolean complete = false;
        boolean created = false;
        try {
            OutputStream file = Files.newOutputStream(output, StandardOpenOption.CREATE_NEW);
            created = true;
            try (ZipOutputStream zip = new ZipOutputStream(new FilterOutputStream(file) {
                        private long bytes;
                        @Override public void write(int value) throws IOException {
                            if (++bytes > MAX_BYTES) throw new IOException("Plugin archive capacity");
                            out.write(value);
                        }
                        @Override public void write(byte[] data, int offset, int length) throws IOException {
                            if ((bytes += length) > MAX_BYTES) throw new IOException("Plugin archive capacity");
                            out.write(data, offset, length);
                        }
                    })) {
                long bytes = 0;
                byte[] buffer = new byte[8192];
                for (Path path : entries) {
                    checkCancelled();
                    // Revalidate all parents immediately before opening each attachment.
                    checkParents(directory, path);
                    boolean folder = Files.isDirectory(path, NO_LINKS);
                    String relative = directory.relativize(path).toString().replace(File.separatorChar, '/');
                    if (relative.indexOf('\\') >= 0 || relative.indexOf(':') >= 0)
                        throw new IOException("Plugin attachment name");
                    zip.putNextEntry(new ZipEntry(id + "/" + relative + (folder ? "/" : "")));
                    if (!folder) try (InputStream input = Files.newInputStream(path, NO_LINKS)) {
                        for (int count; (count = input.read(buffer)) != -1;) {
                            checkCancelled();
                            if ((bytes += count) > MAX_BYTES) throw new IOException("Plugin attachment changed");
                            zip.write(buffer, 0, count);
                        }
                    }
                    zip.closeEntry();
                }
            }
            complete = true;
            return output;
        } finally { if (!complete && created) Files.deleteIfExists(output); }
    }

    /** Caller must first prove that the plugin and its workers have fully released ownership. */
    public static void delete(Path root, String id) throws IOException {
        if (!Files.exists(root, NO_LINKS)) return;
        Path directory = plugin(root, id);
        if (!Files.exists(directory, NO_LINKS)) return;
        List<Path> entries = entries(directory, false); // Validate the whole tree before any destructive step.
        entries.sort(Comparator.reverseOrder());
        for (Path path : entries) {
            checkCancelled();
            checkParents(directory, path);
            Files.delete(path);
        }
        checkCancelled();
        checkParents(directory, directory);
        Files.delete(directory);
    }
}
