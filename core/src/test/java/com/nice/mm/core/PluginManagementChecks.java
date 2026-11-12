package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.plugin.PluginArchive;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.zip.ZipFile;

/** Actual files and codec; no installed plugin or device directory is modified. */
public final class PluginManagementChecks {
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    @FunctionalInterface private interface Work { void run() throws Exception; }
    private static void rejected(Work work) throws Exception {
        try { work.run(); } catch (IOException | IllegalArgumentException expected) { return; }
        throw new AssertionError("Expected refusal");
    }
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        var oldKeys = new ArrayList<SettingKey<?>>(schema.keys());
        oldKeys.remove(ScriptPluginSettings.ORDER);
        var startup = new SettingKey<>("script_plugins.run_on_start", "script_plugins", Boolean.class,
                false, 1, BackupPolicy.INCLUDE, value -> true);
        oldKeys.add(startup);
        var oldSchema = new ConfigSchema(oldKeys);
        for (boolean backup : List.of(true, false)) for (boolean oldStartup : List.of(true, false)) {
            byte[] bytes = ConfigCodec.encode(oldSchema, Map.of(startup.id(), oldStartup,
                    ScriptPluginSettings.SELECTED.id(), "demo", ScriptPluginSettings.ENABLED.id(), true), backup);
            var migrated = ConfigCodec.decode(schema, bytes, backup);
            check(migrated.get(ScriptPluginSettings.SELECTED.id()).equals("demo"));
            check(migrated.get(ScriptPluginSettings.ENABLED.id()).equals(true));
            check(migrated.get(ScriptPluginSettings.ORDER.id()).equals(""));
            check(!migrated.containsKey(startup.id()));
            var current = Map.of(ScriptPluginSettings.ORDER.id(), "second\ndemo",
                    ScriptPluginSettings.SELECTED.id(), "demo");
            check(ConfigCodec.decode(schema, ConfigCodec.encode(schema, current, backup), backup)
                    .get(ScriptPluginSettings.ORDER.id()).equals("second\ndemo"));
        }
        var malformedKeys = new ArrayList<SettingKey<?>>(schema.keys());
        malformedKeys.add(new SettingKey<>(startup.id(), "script_plugins", String.class, "",
                1, BackupPolicy.INCLUDE, value -> true));
        rejected(() -> ConfigCodec.decode(schema, ConfigCodec.encode(new ConfigSchema(malformedKeys),
                Map.of(startup.id(), "false"), false), false));
        rejected(() -> schema.validate(Map.of(startup.id(), true)));
        check(ScriptPluginSettings.displayOrder("second\nremoved", List.of("demo", "second", "new"))
                .equals(List.of("second", "demo", "new")));
        check(ScriptPluginSettings.displayOrder("", List.of()).isEmpty());
        check(ScriptPluginSettings.displayOrder("", List.of("demo")).equals(List.of("demo")));
        rejected(() -> ScriptPluginSettings.order(List.of("demo", "demo")));
        Path root = Files.createTempDirectory("nice-plugin-management-"), out = Files.createTempDirectory("nice-plugin-zips-");
        try {
            Path demo = Files.createDirectory(root.resolve("demo"));
            Files.writeString(demo.resolve("main.java"), "void onLoad(){}");
            Files.writeString(demo.resolve("info.prop"), "name=demo\n");
            Files.createDirectories(demo.resolve("native/arm64-v8a"));
            Files.write(demo.resolve("native/arm64-v8a/test.so"), new byte[] {1, 2, 3});
            Files.write(demo.resolve("helper.dex"), new byte[] {4, 5});
            Files.createDirectory(demo.resolve("empty"));
            Path zip = out.resolve("demo.zip");
            PluginArchive.zip(root, "demo", zip);
            try (ZipFile archive = new ZipFile(zip.toFile())) {
                check(archive.getEntry("demo/main.java") != null);
                check(archive.getEntry("demo/info.prop") != null);
                check(archive.getEntry("demo/helper.dex") != null);
                check(archive.getEntry("demo/native/arm64-v8a/test.so") != null);
                check(archive.getEntry("demo/empty/") != null);
                check(Arrays.equals(archive.getInputStream(archive.getEntry("demo/helper.dex")).readAllBytes(), new byte[] {4, 5}));
            }
            byte[] existing = Files.readAllBytes(zip);
            rejected(() -> PluginArchive.zip(root, "demo", zip));
            check(Arrays.equals(existing, Files.readAllBytes(zip)));
            Path outside = out.resolve("private.txt"); Files.writeString(outside, "outside");
            Files.createSymbolicLink(demo.resolve("escape"), outside);
            rejected(() -> PluginArchive.zip(root, "demo", out.resolve("bad.zip")));
            rejected(() -> PluginArchive.delete(root, "demo"));
            check(Files.exists(demo.resolve("main.java")) && Files.readString(outside).equals("outside"));
            Files.delete(demo.resolve("escape"));
            rejected(() -> PluginArchive.delete(root, "../escape"));
            Thread.currentThread().interrupt();
            rejected(() -> PluginArchive.zip(root, "demo", out.resolve("cancelled.zip")));
            Thread.interrupted();
            check(!Files.exists(out.resolve("cancelled.zip")));
            for (int i = 0; i < PluginArchive.MAX_ENTRIES; i++) Files.createFile(demo.resolve("file" + i));
            rejected(() -> PluginArchive.zip(root, "demo", out.resolve("large.zip")));
            for (int i = 0; i < PluginArchive.MAX_ENTRIES; i++) Files.delete(demo.resolve("file" + i));
            try (var file = new RandomAccessFile(demo.resolve("oversized").toFile(), "rw")) {
                file.setLength(PluginArchive.MAX_BYTES + 1);
            }
            rejected(() -> PluginArchive.zip(root, "demo", out.resolve("oversized.zip")));
            PluginArchive.delete(root, "demo");
            check(!Files.exists(demo) && Files.readString(outside).equals("outside"));
            PluginArchive.delete(root, "demo");
        } finally {
            for (Path directory : List.of(root, out)) try (var paths = Files.walk(directory)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        System.out.println("PASS plugin display order/config backup and exact old startup migration; full ZIP/Dex/So/empty directory, links/traversal/count/size/cancellation refusal, existing output preservation and safe recursive deletion");
    }
}
