package com.nice.mm.core;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureCatalog;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;

/** Portable settings, complete backup/migration, semantic colours and readability regressions. */
public final class MonetSettingChecks {
    private static int palettes;

    public static void main(String[] args) throws Exception {
        settings();
        palette();
        if (List.of(args).contains("--registered")) registered();
        System.out.println("PASS monet: nine independent backup settings, defaults/validation/migration, "
                + palettes + " light/dark palettes, contrast, system roles and immutable inputs");
    }

    private static void settings() throws Exception {
        var schema = new ConfigSchema(MonetSettings.ALL_SETTINGS);
        check(MonetSettings.ID.equals("monet_color") && MonetSettings.ROUTE.equals("monet_color"), "stable identity");
        check(MonetSettings.TITLE.equals("莫奈取色"), "stable title");
        check(MonetSettings.ALL_SETTINGS.size() == 9, "complete explicit settings");
        check(new HashSet<>(MonetSettings.ALL_SETTINGS).size() == 9, "unique settings");
        check(!MonetSettings.ENABLED.defaultValue(), "default off");
        for (var key : MonetSettings.ALL_SETTINGS) {
            check(key.featureId().equals(MonetSettings.ID), "independent owner");
            check(key.backupPolicy() == BackupPolicy.INCLUDE, "complete backup");
            check(key.accepts(key.defaultValue()), "valid defaults");
        }
        for (String invalid : List.of("", "6750A4", "#123", "#FF6750A4", "#12345G", "#123456\n", " #123456", "red")) {
            check(!MonetSettings.SEED.accepts(invalid), "reject malformed seed " + invalid);
            try {
                MonetPalette.parseSeed(invalid);
                throw new AssertionError("accepted malformed seed");
            } catch (IllegalArgumentException expected) { }
        }
        for (String valid : List.of("#6750A4", "#000000", "#ffffff", "#aA00bB"))
            check(MonetSettings.SEED.accepts(valid), "valid seed");
        check(!MonetSettings.SOURCE.accepts("AUTO") && !MonetSettings.MODE.accepts("SYSTEM"), "separate enum domains");
        for (boolean backup : List.of(false, true)) {
            var values = new HashMap<String, Object>(schema.defaults());
            values.put(MonetSettings.ENABLED.id(), true);
            values.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            values.put(MonetSettings.SEED.id(), "#00aAbb");
            values.put(MonetSettings.MODE.id(), MonetSettings.DARK);
            for (var key : List.of(MonetSettings.SURFACES, MonetSettings.ACCENTS, MonetSettings.TEXT,
                    MonetSettings.BUBBLES, MonetSettings.SYSTEM_BARS)) values.put(key.id(), false);
            check(ConfigCodec.decode(schema, ConfigCodec.encode(schema, values, backup), backup)
                    .equals(values), "all nondefault values survive backup/persistence");
            var previous = new ConfigSchema(List.of());
            check(ConfigCodec.decode(schema, ConfigCodec.encode(previous, Map.of(), backup), backup)
                    .equals(schema.defaults()), "old config gains defaults");
            MonetSettings.defaults().forEach((key, value) -> values.put(key.id(), value));
            check(values.equals(schema.defaults()), "complete reset patch");
        }
        try {
            MonetSettings.defaults().clear();
            throw new AssertionError("mutable defaults");
        } catch (UnsupportedOperationException expected) { }
        var source = new HashMap<String, Object>(schema.defaults());
        schema.validate(source);
        check(source.equals(schema.defaults()), "validation never mutates input");
    }

    private static void palette() {
        check(MonetPalette.parseSeed("#abcdef") == 0xffabcdef, "opaque exact seed");
        check(Math.abs(MonetPalette.contrast(0xff000000, 0xffffffff) - 21.0) < 0.000001, "reference contrast");
        for (int channel = 0; channel < 256; channel++) {
            int gray = 0xff000000 | channel << 16 | channel << 8 | channel;
            check(Math.abs(MonetPalette.contrast(gray, 0xff000000) - referenceContrast(gray, 0xff000000)) < 1e-12,
                    "cached linear channel contrast against black " + channel);
            check(Math.abs(MonetPalette.contrast(gray, 0xffffffff) - referenceContrast(gray, 0xffffffff)) < 1e-12,
                    "cached linear channel contrast against white " + channel);
        }
        int[] edgeSeeds = {0xff000000, 0xffffffff, 0xffff0000, 0xff00ff00, 0xff0000ff,
                0xffffff00, 0xff00ffff, 0xffff00ff, 0xff808080, 0xff6750a4};
        var random = new Random(0x4e494345);
        for (int index = 0; index < 522; index++) {
            int seed = index < edgeSeeds.length ? edgeSeeds[index] : 0xff000000 | random.nextInt(0x1000000);
            for (boolean dark : List.of(false, true)) {
                var palette = MonetPalette.custom(seed, dark);
                check(palette.isDark() == dark, "requested mode");
                check(palette.equals(MonetPalette.custom(seed, dark)), "deterministic palette");
                check(palette.hashCode() == MonetPalette.custom(seed, dark).hashCode(), "stable value identity");
                inspect(palette);
            }
        }
        var light = MonetPalette.custom(0xff6750a4, false);
        var dark = MonetPalette.custom(0xff6750a4, true);
        for (boolean night : List.of(false, true)) {
            check(!MonetPalette.systemColorName(Role.BACKGROUND, night).equals(
                    MonetPalette.systemColorName(Role.SURFACE, night)), "system containers retain distinct tones");
        }
        check(!light.equals(dark), "different modes");
        check(light.color(Role.PRIMARY) != MonetPalette.custom(0xff00ff00, false).color(Role.PRIMARY), "seed changes theme");
        check(MonetPalette.systemColorName(Role.PRIMARY, false).equals("system_accent1_600"), "light system accent");
        check(MonetPalette.systemColorName(Role.PRIMARY, true).equals("system_accent1_200"), "dark system accent");
        check(MonetPalette.systemColorName(Role.BUBBLE_INCOMING, false) == null, "derived system role");
        for (boolean night : List.of(false, true)) {
            var map = new EnumMap<Role, Integer>(Role.class);
            var reference = MonetPalette.custom(0xff007f6e, night);
            for (Role role : Role.values()) if (MonetPalette.systemColorName(role, night) != null)
                map.put(role, reference.color(role));
            // Malformed/inadequate foregrounds are made readable without changing surfaces.
            map.put(Role.ON_PRIMARY, map.get(Role.PRIMARY));
            map.put(Role.ON_SURFACE, map.get(Role.SURFACE));
            var snapshot = new EnumMap<>(map);
            var resolved = MonetPalette.fromSystem(night, map);
            inspect(resolved);
            check(resolved.color(Role.SURFACE) == reference.color(Role.SURFACE), "system surface preserved");
            check(resolved.color(Role.BUBBLE_OUTGOING) == resolved.color(Role.PRIMARY_CONTAINER), "bubble uses resolved accent");
            check(resolved.color(Role.STATUS_BAR) == resolved.color(Role.BACKGROUND), "bar uses resolved background");
            check(map.equals(snapshot), "caller map unchanged");
            map.clear();
            check(resolved.color(Role.SURFACE) == reference.color(Role.SURFACE), "map never retained");
            inspect(MonetPalette.fromSystem(night, Map.of()));
            var translucent = MonetPalette.fromSystem(night, Map.of(Role.PRIMARY, 0x00007f6e));
            inspect(translucent);
        }
    }

    private static void inspect(MonetPalette palette) {
        palettes++;
        for (Role role : Role.values()) check((palette.color(role) >>> 24) == 255, "opaque role " + role);
        pair(palette, Role.ON_SURFACE, Role.BACKGROUND);
        pair(palette, Role.ON_SURFACE, Role.SURFACE);
        pair(palette, Role.ON_SURFACE_VARIANT, Role.SURFACE_VARIANT);
        pair(palette, Role.ON_SURFACE_VARIANT, Role.SURFACE);
        pair(palette, Role.PRIMARY, Role.SURFACE);
        pair(palette, Role.PRIMARY, Role.BACKGROUND);
        pair(palette, Role.ON_PRIMARY, Role.PRIMARY);
        pair(palette, Role.SECONDARY, Role.SURFACE);
        pair(palette, Role.ON_SECONDARY, Role.SECONDARY);
        pair(palette, Role.ON_PRIMARY_CONTAINER, Role.PRIMARY_CONTAINER);
        pair(palette, Role.ON_SECONDARY_CONTAINER, Role.SECONDARY_CONTAINER);
        pair(palette, Role.ON_BUBBLE_INCOMING, Role.BUBBLE_INCOMING);
        pair(palette, Role.ON_BUBBLE_OUTGOING, Role.BUBBLE_OUTGOING);
    }

    private static double referenceContrast(int first, int second) {
        double a = referenceLuminance(first), b = referenceLuminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double referenceLuminance(int color) {
        return 0.2126 * referenceLinear((color >>> 16) & 255)
                + 0.7152 * referenceLinear((color >>> 8) & 255)
                + 0.0722 * referenceLinear(color & 255);
    }

    private static double referenceLinear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static void pair(MonetPalette palette, Role foreground, Role background) {
        double ratio = MonetPalette.contrast(palette.color(foreground), palette.color(background));
        check(ratio >= 4.5, "contrast " + foreground + "/" + background + "=" + ratio);
    }

    private static void registered() {
        var schema = ConfigSchema.standard();
        for (var key : MonetSettings.ALL_SETTINGS) check(schema.keys().contains(key), "standard schema integration");
        var definition = FeatureDefinitions.all().stream().filter(it -> it.id().equals(MonetSettings.ID))
                .findFirst().orElseThrow();
        check(definition.route().equals(MonetSettings.ROUTE), "definition route");
        var settings = new HashMap<String, Object>(schema.defaults());
        check(!definition.enabledIn(settings), "registered default off");
        settings.put(MonetSettings.ENABLED.id(), true);
        check(definition.enabledIn(settings), "runtime activation");
        check(FeatureCatalog.enabled(schema, settings).stream().filter(it -> it.id().equals(MonetSettings.ID)).count() == 1,
                "enabled list single identity");
        for (String query : List.of("莫奈取色", "美化功能"))
            check(FeatureCatalog.search(query).stream().anyMatch(it -> it.id().equals(MonetSettings.ID)), "search routing");
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private MonetSettingChecks() { }
}
