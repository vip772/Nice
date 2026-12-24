package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Locale;
import java.util.Objects;

/** Shared source of navigation/search metadata; never stores callbacks, contexts or views. */
public final class FeatureCatalog {
    public record Entry(String id, String title, String keywords, String route, SettingKey<Boolean> enabled,
                        List<SettingKey<Boolean>> activationSwitches, FeatureCategory category) {
        public Entry(String id, String title, String keywords, String route, SettingKey<Boolean> enabled) {
            this(id, title, keywords, route, enabled, List.of(enabled), null);
        }
        public Entry(String id, String title, String keywords, String route, SettingKey<Boolean> enabled,
                     List<SettingKey<Boolean>> activationSwitches) {
            this(id, title, keywords, route, enabled, activationSwitches, null);
        }
        public Entry {
            activationSwitches = List.copyOf(activationSwitches);
            Objects.requireNonNull(id);
            Objects.requireNonNull(title);
            Objects.requireNonNull(keywords);
            Objects.requireNonNull(route);
            Objects.requireNonNull(enabled);
            // Keep the default-on exception limited to the canonical shortcut setting.
            if (id.isBlank() || title.isBlank() || route.isBlank() ||
                    !id.equals(enabled.featureId()) || enabled.type() != Boolean.class ||
                    (enabled.defaultValue() && enabled != QuickSettingsSettings.ENABLED) || enabled.backupPolicy() != BackupPolicy.INCLUDE)
                throw new IllegalArgumentException("Feature requires an approved restorable activation switch");
            if (activationSwitches.isEmpty() || !activationSwitches.contains(enabled) ||
                    new HashSet<>(activationSwitches).size() != activationSwitches.size())
                throw new IllegalArgumentException("Invalid catalog activation switches");
            for (SettingKey<Boolean> key : activationSwitches)
                if (!id.equals(key.featureId()) || key.type() != Boolean.class || (key.defaultValue() && key != QuickSettingsSettings.ENABLED) ||
                        key.backupPolicy() != BackupPolicy.INCLUDE)
                    throw new IllegalArgumentException("Foreign catalog activation switch");
        }
    }
    private static final List<Entry> ENTRIES = java.util.Collections.unmodifiableList(FeatureDefinitions.all().stream()
            // The tap installer belongs to the preview panel, with no standalone navigation entry.
            .filter(definition -> !VoicePlaybackTakeoverSettings.ID.equals(definition.id()))
            .map(FeatureDefinition::catalogEntry).collect(java.util.stream.Collectors.toList()));
    private static final Map<FeatureCategory, Integer> COUNTS = categoryCounts();
    private static Map<FeatureCategory, Integer> categoryCounts() {
        var counts = new java.util.EnumMap<FeatureCategory, Integer>(FeatureCategory.class);
        for (Entry entry : ENTRIES)
            counts.merge(Objects.requireNonNull(entry.category(), "Uncategorized catalog entry"), 1, Integer::sum);
        return Map.copyOf(counts);
    }
    private FeatureCatalog() { }
    public static List<Entry> all() { return ENTRIES; }
    /** Unique definitions, including disabled features, excluding settings and grouping pages. */
    public static int count(FeatureCategory category) {
        Objects.requireNonNull(category);
        return COUNTS.getOrDefault(category, 0);
    }
    /** Count each catalogued feature once, never unrelated Boolean preferences. */
    public static List<Entry> enabled(ConfigSchema schema, Map<String, ?> configuration) {
        return enabled(ENTRIES, schema, configuration);
    }
    public static List<Entry> enabled(Collection<Entry> entries, ConfigSchema schema,
                                      Map<String, ?> configuration) {
        Map<String, Object> values = schema.validate(configuration);
        java.util.ArrayList<Entry> result = new java.util.ArrayList<>();
        Set<String> ids = new HashSet<>();
        Set<String> switches = new HashSet<>();
        for (Entry entry : entries) {
            if (!ids.add(entry.id()) || !switches.add(entry.enabled().id()) ||
                    !schema.contains(entry.enabled()))
                throw new IllegalArgumentException("Invalid feature catalog registration");
            boolean active = false;
            for (SettingKey<Boolean> key : entry.activationSwitches()) {
                if (!schema.contains(key)) throw new IllegalArgumentException("Unregistered activation switch");
                active |= Boolean.TRUE.equals(values.get(key.id()));
            }
            if (active) result.add(entry);
        }
        return List.copyOf(result);
    }
    public static List<Entry> search(String query) {
        String normalized = Objects.requireNonNull(query).trim().toLowerCase(Locale.ROOT);
        java.util.ArrayList<Entry> matches = new java.util.ArrayList<>();
        for (Entry entry : ENTRIES) {
            if (normalized.isEmpty() || (entry.title() + " " + entry.keywords())
                    .toLowerCase(Locale.ROOT).contains(normalized)) matches.add(entry);
        }
        return java.util.Collections.unmodifiableList(matches);
    }
}