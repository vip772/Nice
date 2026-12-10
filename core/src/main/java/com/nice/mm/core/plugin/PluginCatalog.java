package com.nice.mm.core.plugin;

import com.nice.mm.core.feature.ScriptPluginSettings;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;

/** Worker-only bounded scan; source and metadata are one immutable snapshot per explicit scan. */
public final class PluginCatalog {
    public static final int SOURCE_BYTES = 524288, INFO_BYTES = 8192;
    private static final String PL_DIRECTIVE = "nice.usePlCompatibility();";

    /** Null updateTime marks invalid PL-only metadata; only that host owner refuses to start. */
    public record Entry(
            String id,
            String name,
            String version,
            String author,
            String description,
            String source, String runtime, String updateTime, boolean plModeUnsupported) {
        public Entry(String id, String name, String version, String author, String description,
                     String source, String runtime, String updateTime) {
            this(id, name, version, author, description, source, runtime, updateTime, false);
        }
        public Entry(String id, String name, String version, String author, String description, String source, String runtime) {
            this(id, name, version, author, description, source, runtime, "");
        }
        public Entry(String id, String name, String version, String author, String description, String source) {
            this(id, name, version, author, description, source, "isolated");
        }
    }

    private PluginCatalog() {}

    /** Offset after an exact first-line opt-in. Retain its newline for script error locations. */
    public static int plBodyOffset(String source) {
        int end = PL_DIRECTIVE.length();
        if (!source.startsWith(PL_DIRECTIVE)) return -1;
        return source.length() == end || source.charAt(end) == '\n' || source.startsWith("\r\n", end) ? end : -1;
    }

    public static List<Entry> scan(Path root) throws IOException {
        if (!java.nio.file.Files.exists(root)) java.nio.file.Files.createDirectories(root);
        Path canonical = root.toRealPath();
        List<Entry> entries = new ArrayList<>();
        int count = 0, characters = 0;
        try (DirectoryStream<Path> paths = java.nio.file.Files.newDirectoryStream(canonical)) {
            for (Path directory : paths) {
                if (++count > ScriptPluginSettings.MAX_PLUGINS)
                    throw new IOException("Plugin directory capacity");
                if (!java.nio.file.Files.isDirectory(directory, LinkOption.NOFOLLOW_LINKS))
                    continue;
                String id = directory.getFileName().toString();
                if (!ScriptPluginSettings.validId(id)) continue;
                if (!directory.toRealPath().getParent().equals(canonical))
                    throw new IOException("Plugin path");
                Path main = directory.resolve("main.java"), info = directory.resolve("info.prop");
                if (!java.nio.file.Files.isRegularFile(main, LinkOption.NOFOLLOW_LINKS)) continue;
                String source = read(main, SOURCE_BYTES);
                characters += source.length();
                if (characters > 2097152) throw new IOException("Plugin catalog capacity");
                Properties properties = new Properties();
                if (java.nio.file.Files.exists(info, LinkOption.NOFOLLOW_LINKS)) {
                    if (!java.nio.file.Files.isRegularFile(info, LinkOption.NOFOLLOW_LINKS))
                        throw new IOException("Plugin metadata path");
                    properties.load(new StringReader(read(info, INFO_BYTES)));
                }
                String scope = properties.getProperty("process", "main");
                String mode = properties.getProperty("runtime", "isolated");
                boolean mainProcess = scope.equals("main") || scope.equals("com.tencent.mm");
                boolean hostApi2 = mode.equals("host") && properties.getProperty("api", "").equals("2");
                boolean marked = plBodyOffset(source) >= 0;
                if (marked && !(mainProcess && hostApi2)) {
                    // List the refusal without retaining executable source or lending it a runtime.
                    entries.add(new Entry(id, id, "", "", "", "", "", "", true));
                    continue;
                }
                if (!mainProcess) throw new IOException("Plugin process unsupported");
                if (!mode.equals("isolated") && !hostApi2) throw new IOException("Plugin runtime unsupported");
                if (mode.equals("isolated") && source.getBytes(StandardCharsets.UTF_8).length > 65536)
                    throw new IOException("Isolated source capacity");
                entries.add(
                        new Entry(
                                id,
                                text(properties, "name", id, 120),
                                text(properties, "version", "", 40),
                                text(properties, "author", "", 120),
                                text(properties, "description", "", 512),
                                source, mode, marked ? plUpdateTime(properties) : ""));
            }
        }
        entries.sort(Comparator.comparing(Entry::id));
        return List.copyOf(entries);
    }

    private static String read(Path path, int max) throws IOException {
        try (InputStream in = java.nio.file.Files.newInputStream(path, LinkOption.NOFOLLOW_LINKS)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            for (int read;
                    (read = in.read(buffer, 0, Math.min(buffer.length, max + 1 - out.size())))
                            > 0; ) {
                out.write(buffer, 0, read);
                if (out.size() > max) break;
            }
            byte[] bytes = out.toByteArray();
            if (bytes.length > max) throw new IOException("Plugin file capacity");
            try {
                return StandardCharsets.UTF_8
                        .newDecoder()
                        .decode(java.nio.ByteBuffer.wrap(bytes))
                        .toString();
            } catch (java.nio.charset.CharacterCodingException failure) {
                throw new IOException("Plugin encoding", failure);
            }
        }
    }

    private static String plUpdateTime(Properties properties) {
        try { return text(properties, "updateTime", "", 128); }
        catch (IOException invalid) { return null; }
    }

    private static String text(Properties properties, String key, String fallback, int max)
            throws IOException {
        String value = properties.getProperty(key, fallback).trim();
        if (value.length() > max
                || value.chars().anyMatch(c -> Character.isISOControl(c) && c != '\n'))
            throw new IOException("Plugin metadata capacity");
        return value;
    }
}
