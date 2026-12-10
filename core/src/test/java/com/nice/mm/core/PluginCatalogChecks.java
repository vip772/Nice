package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.ScriptPluginSettings;
import com.nice.mm.core.plugin.PluginCatalog;

import java.nio.file.*;
import java.util.*;

public final class PluginCatalogChecks {
    public static void main(String[] args) throws Exception {
        var schema = ConfigSchema.standard();
        check(
                !ScriptPluginSettings.ENABLED.defaultValue());
        check(
                ScriptPluginSettings.selected(ScriptPluginSettings.SELECTED.defaultValue())
                        .isEmpty());
        var ids = Set.of("demo", "second");
        String selection = ScriptPluginSettings.selection(ids);
        check(ScriptPluginSettings.selected(selection).equals(ids));
        for (String invalid : List.of("../bad", "a\na", "a\n", "", "bad/name", "a..b")) {
            if (!invalid.isEmpty()) check(!ScriptPluginSettings.SELECTED.accepts(invalid));
        }
        for (boolean backup : List.of(true, false)) {
            var restored =
                    ConfigCodec.decodeCurrentOrLegacy(
                            ConfigCodec.encode(
                                    schema,
                                    Map.of(
                                            ScriptPluginSettings.ENABLED.id(),
                                            true,
                                            ScriptPluginSettings.ORDER.id(),
                                            "second\ndemo",
                                            ScriptPluginSettings.SELECTED.id(),
                                            selection),
                                    backup),
                            backup);
            check(restored.get(ScriptPluginSettings.SELECTED.id()).equals(selection));
            check(restored.get(ScriptPluginSettings.ENABLED.id()).equals(true));
        }
        Path root = Files.createTempDirectory("nice-plugin-catalog-");
        try {
            Path demo = Files.createDirectory(root.resolve("demo"));
            Files.writeString(
                    demo.resolve("main.java"),
                    "void onLoad() {}",
                    java.nio.charset.StandardCharsets.UTF_8);
            Files.writeString(
                    demo.resolve("info.prop"),
                    "name=测试插件\nversion=1.0\nauthor=Nice\n",
                    java.nio.charset.StandardCharsets.UTF_8);
            var entries = PluginCatalog.scan(root);
            check(
                    entries.size() == 1
                            && entries.get(0).name().equals("测试插件")
                            && entries.get(0).id().equals("demo"));
            String marker = "nice.usePlCompatibility();";
            check(PluginCatalog.plBodyOffset(marker) == marker.length());
            check(PluginCatalog.plBodyOffset(marker + "\r\nbody") == marker.length());
            check(PluginCatalog.plBodyOffset(marker + "\nbody") == marker.length());
            check(PluginCatalog.plBodyOffset(" " + marker) < 0);
            check(PluginCatalog.plBodyOffset(marker + " x") < 0);
            check(PluginCatalog.plBodyOffset("\n" + marker) < 0);
            check(PluginCatalog.plBodyOffset("\ufeff" + marker) < 0);
            check(PluginCatalog.plBodyOffset(marker + "\rbody") < 0);
            Files.writeString(demo.resolve("info.prop"), "updateTime=" + "x".repeat(129) + "\n");
            Files.writeString(demo.resolve("main.java"), marker + "\nvoid onLoad() {}");
            var isolated = PluginCatalog.scan(root).get(0);
            check(isolated.plModeUnsupported() && isolated.source().isEmpty() && isolated.runtime().isEmpty());
            Files.writeString(demo.resolve("main.java"), "void onLoad() {}\n// " + marker);
            var ordinary = PluginCatalog.scan(root).get(0);
            check(ordinary.runtime().equals("isolated") && ordinary.updateTime().isEmpty()
                    && !ordinary.plModeUnsupported());
            Files.writeString(demo.resolve("main.java"), marker + "\nvoid onLoad() {}");
            String meta = "runtime=host\napi=2\n";
            Files.writeString(demo.resolve("info.prop"), meta + "updateTime=" + "x".repeat(129));
            check(PluginCatalog.scan(root).get(0).updateTime() == null);
            Files.writeString(demo.resolve("info.prop"), meta + "updateTime=" + "x".repeat(128));
            var trusted = PluginCatalog.scan(root).get(0);
            check(trusted.runtime().equals("host") && trusted.updateTime().length() == 128);
            Path outside = Files.createTempFile("nice-plugin-outside-", ".java");
            try {
                Files.createSymbolicLink(root.resolve("escape"), outside.getParent());
                check(PluginCatalog.scan(root).size() == 1);
                Files.delete(demo.resolve("main.java"));
                Files.createSymbolicLink(demo.resolve("main.java"), outside);
                check(PluginCatalog.scan(root).isEmpty());
                Files.delete(demo.resolve("main.java"));
                Files.writeString(
                        demo.resolve("main.java"), "x".repeat(PluginCatalog.SOURCE_BYTES + 1));
                rejected(root);
                Files.writeString(demo.resolve("main.java"), "void onLoad() {} ");
                Files.writeString(demo.resolve("info.prop"), "process=appbrand\n");
                rejected(root);
                Files.write(demo.resolve("info.prop"), new byte[] {(byte) 0xff});
                rejected(root);
                Files.delete(demo.resolve("info.prop"));
                for (int i = 0; i < 128; i++) Files.createDirectory(root.resolve("entry" + i));
                rejected(root);
            } finally {
                Files.deleteIfExists(outside);
            }
        } finally {
            try (var paths = Files.walk(root)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList())
                    Files.delete(path);
            }
        }
        System.out.println(
                "PASS plugin default-off selection/config backup, UTF8 catalog, symlink escape,"
                        + " size/entry/process/encoding refusal");
    }

    private static void rejected(Path root) throws Exception {
        try {
            PluginCatalog.scan(root);
            throw new AssertionError();
        } catch (java.io.IOException expected) {
        }
    }

    private static void check(boolean value) {
        if (!value) throw new AssertionError();
    }
}
