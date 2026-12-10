package com.nice.mm.runtime.plugin;

import android.app.Application;
import java.io.BufferedReader;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.StringReader;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryIteratorException;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.regex.Pattern;

/** One optional string for a compatible host interpreter; no path or loader escapes. */
final class PlClientVersion {
    private static final String[] BOOT_FIELDS = {
            "CLIENT_VERSION_ARM64", "CLIENT_VERSION", "CLIENT_VERSION_INT", "CLIENTVERSION"
    };
    private static final String PATCH_KEY = "patch.client.ver", LEGACY_KEY = "client.ver";
    private static final Pattern LOADER_VERSION = Pattern.compile(
            "(?:patch\\.client\\.ver|clientVersion|CLIENT_VERSION)\\s*[=:]\\s*(0x[0-9a-fA-F]+|\\d+)");
    private static final int MAX_VALUE_CHARS = 128, MAX_LOADER_CHARS = 16 * 1024;
    private static final int MAX_NODES = 256, MAX_DEPTH = 4;
    private static final int MAX_FILE_BYTES = 64 * 1024, MAX_BYTES = 256 * 1024;

    private PlClientVersion() {}

    static String read(Application app, Runnable check) {
        check.run();
        ClassLoader loader = app.getClassLoader();
        String boot = bootVersion(loader);
        if (!boot.isEmpty()) return bounded(boot);
        String description = String.valueOf(loader);
        if (description.length() > MAX_LOADER_CHARS) return "";
        var match = LOADER_VERSION.matcher(description);
        if (match.find()) {
            return match.end(1) - match.start(1) <= MAX_VALUE_CHARS ? match.group(1) : "";
        }
        try {
            File files = app.getFilesDir();
            if (files == null || files.getParentFile() == null) return "";
            Path root = files.getParentFile().toPath().resolve("tinker");
            if (!Files.isDirectory(root, LinkOption.NOFOLLOW_LINKS)) return "";
            var walk = new TinkerWalk(check);
            String patch = walk.scan(root, 0);
            if (walk.limited) return "";
            return patch.isEmpty() ? (walk.legacy == null ? "" : walk.legacy) : bounded(patch);
        } catch (SecurityException unavailable) {
            return "";
        }
    }

    private static String bootVersion(ClassLoader loader) {
        if (loader == null) return "";
        try {
            Class<?> boot = Class.forName("com.tencent.mm.boot.BuildConfig", false, loader);
            for (String name : BOOT_FIELDS) {
                String value = field(boot, name);
                if (!value.isEmpty()) return value.trim();
            }
        } catch (ClassNotFoundException | LinkageError | SecurityException unavailable) {
            // A missing Boot class is not evidence of a particular version.
        }
        return "";
    }

    private static String field(Class<?> boot, String name) {
        try {
            Field field = boot.getDeclaredField(name);
            if (!Modifier.isStatic(field.getModifiers())) return "";
            Class<?> type = field.getType();
            if (type != String.class && type != int.class && type != Integer.class
                    && type != long.class && type != Long.class && type != short.class && type != Short.class
                    && type != byte.class && type != Byte.class) return "";
            field.setAccessible(true);
            Object value = field.get(null);
            return value == null ? "" : String.valueOf(value);
        } catch (ReflectiveOperationException | SecurityException missing) {
            return "";
        }
    }

    private static String bounded(String value) { return value.length() <= MAX_VALUE_CHARS ? value : ""; }

    private static final class TinkerWalk {
        private final Runnable check;
        private byte[] buffer;
        private int nodes, bytes;
        private boolean limited;
        private String legacy;

        TinkerWalk(Runnable check) { this.check = check; }

        String scan(Path directory, int depth) {
            check.run();
            try (DirectoryStream<Path> children = Files.newDirectoryStream(directory)) {
                for (Path child : children) {
                    check.run();
                    if (++nodes > MAX_NODES) return deny();
                    BasicFileAttributes attr;
                    try {
                        attr = Files.readAttributes(child, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
                    } catch (IOException | SecurityException unavailable) { continue; }
                    String patch;
                    if (attr.isDirectory()) {
                        if (depth == MAX_DEPTH) return deny();
                        patch = scan(child, depth + 1);
                    } else if (attr.isRegularFile() && textFile(child.getFileName().toString())) {
                        patch = inspect(child, attr.size());
                    } else continue;
                    if (limited || !patch.isEmpty()) return patch;
                }
            } catch (IOException | DirectoryIteratorException | SecurityException unavailable) {
                // An unreadable directory contributes no values, as in the source.
            }
            return "";
        }

        private String inspect(Path file, long sizeOnOpen) {
            int limit = Math.min(MAX_FILE_BYTES, MAX_BYTES - bytes);
            if (sizeOnOpen > limit) return deny();
            if (buffer == null) buffer = new byte[MAX_FILE_BYTES + 1];
            int size = 0;
            try (InputStream in = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                while (size <= limit) {
                    check.run();
                    int count = in.read(buffer, size, limit + 1 - size);
                    if (count <= 0) break;
                    size += count;
                }
                if (size > limit) return deny();
            } catch (IOException | SecurityException unavailable) {
                return "";
            } finally { bytes += size; }
            try (var lines = new BufferedReader(new StringReader(new String(buffer, 0, size, StandardCharsets.UTF_8)))) {
                String patch = null;
                String fallback = legacy == null ? null : "";
                for (String line; (line = lines.readLine()) != null;) {
                    if (patch == null) patch = value(line, PATCH_KEY);
                    if (patch != null && !patch.isEmpty()) return patch;
                    if (fallback == null) fallback = value(line, LEGACY_KEY);
                    if (patch != null && fallback != null) break;
                }
                if (legacy == null && fallback != null && !fallback.isEmpty()) legacy = bounded(fallback);
            } catch (IOException unavailable) {
                return "";
            }
            return "";
        }

        private String deny() { limited = true; return ""; }
    }

    private static boolean textFile(String name) {
        return name.endsWith(".meta") || name.endsWith(".txt") || name.endsWith(".properties");
    }

    // Null denotes no qualifying line; empty denotes a matched blank value (stop that file for that key).
    private static String value(String line, String key) {
        int at = line.indexOf(key);
        if (at < 0) return null;
        int separator = line.indexOf('=', at + key.length());
        if (separator < 0) separator = line.indexOf(':', at + key.length());
        return separator < 0 || separator + 1 == line.length() ? null : line.substring(separator + 1).trim();
    }
}
