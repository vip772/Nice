package com.nice.mm.core.feature;

import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.SettingKey;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Metadata shared by configuration, navigation and host installation. */
public record FeatureDefinition(String id, String title, String keywords, String route,
                                SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                                Set<String> processes, Set<Long> versions, int resourceLimit,
                                List<SettingKey<Boolean>> activationSwitches, FeatureBudget budget, FeatureCategory category,
                                FeatureRequirements requirements) {
    /** Source-compatible constructor for existing fixtures and metadata builders. */
    public FeatureDefinition(String id, String title, String keywords, String route,
                             SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                             Set<String> processes, Set<Long> versions, int resourceLimit,
                             List<SettingKey<Boolean>> activationSwitches, FeatureBudget budget, FeatureCategory category) {
        this(id, title, keywords, route, enabled, settings, processes, versions, resourceLimit,
                activationSwitches, budget, category, FeatureRequirements.UNDECLARED);
    }
    public FeatureDefinition withRequirements(FeatureRequirements next) {
        return new FeatureDefinition(id, title, keywords, route, enabled, settings, processes, versions,
                resourceLimit, activationSwitches, budget, category, Objects.requireNonNull(next));
    }
    public FeatureDefinition(String id, String title, String keywords, String route,
                             SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                             Set<String> processes, Set<Long> versions, int resourceLimit) {
        this(id, title, keywords, route, enabled, settings, processes, versions, resourceLimit,
                List.of(enabled), FeatureBudget.UNDECLARED, null);
    }
    public FeatureDefinition(String id, String title, String keywords, String route,
                             SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                             Set<String> processes, Set<Long> versions, int resourceLimit,
                             List<SettingKey<Boolean>> activationSwitches) {
        this(id, title, keywords, route, enabled, settings, processes, versions, resourceLimit,
                activationSwitches, FeatureBudget.UNDECLARED, null);
    }
    public FeatureDefinition(String id, String title, String keywords, String route,
                             SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                             Set<String> processes, Set<Long> versions, int resourceLimit, FeatureBudget budget) {
        this(id, title, keywords, route, enabled, settings, processes, versions, resourceLimit, List.of(enabled), budget, null);
    }
    public FeatureDefinition(String id, String title, String keywords, String route,
                             SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                             Set<String> processes, Set<Long> versions, int resourceLimit,
                             List<SettingKey<Boolean>> activationSwitches, FeatureBudget budget) {
        this(id, title, keywords, route, enabled, settings, processes, versions, resourceLimit,
                activationSwitches, budget, null);
    }
    public FeatureDefinition(FeatureCategory category, String id, String title, String keywords, String route,
                             SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                             Set<String> processes, Set<Long> versions, int resourceLimit, FeatureBudget budget) {
        this(id, title, keywords, route, enabled, settings, processes, versions, resourceLimit,
                List.of(enabled), budget, Objects.requireNonNull(category));
    }
    public FeatureDefinition(FeatureCategory category, String id, String title, String keywords, String route,
                             SettingKey<Boolean> enabled, List<SettingKey<?>> settings,
                             Set<String> processes, Set<Long> versions, int resourceLimit,
                             List<SettingKey<Boolean>> activationSwitches, FeatureBudget budget) {
        this(id, title, keywords, route, enabled, settings, processes, versions, resourceLimit,
                activationSwitches, budget, Objects.requireNonNull(category));
    }
    public FeatureDefinition {
        Objects.requireNonNull(requirements);
        Objects.requireNonNull(budget);
        Objects.requireNonNull(id);
        Objects.requireNonNull(title);
        Objects.requireNonNull(keywords);
        Objects.requireNonNull(route);
        Objects.requireNonNull(enabled);
        activationSwitches = List.copyOf(activationSwitches);
        settings = List.copyOf(settings);
        processes = Set.copyOf(processes);
        versions = Set.copyOf(versions);
        // Only the user-requested settings shortcut is default-on; every other activation remains opt-in.
        if (!id.matches("[a-z][a-z0-9_.]{0,79}") || title.isBlank() || route.isBlank() ||
                enabled.type() != Boolean.class || (enabled.defaultValue() && enabled != QuickSettingsSettings.ENABLED) ||
                enabled.backupPolicy() != BackupPolicy.INCLUDE || !settings.contains(enabled) ||
                processes.isEmpty() || processes.stream().anyMatch(String::isBlank) ||
                versions.isEmpty() || versions.stream().anyMatch(version -> version < 1) || resourceLimit < 1)
            throw new IllegalArgumentException("Incomplete feature definition");
        if (activationSwitches.isEmpty() || !activationSwitches.contains(enabled) ||
                new HashSet<>(activationSwitches).size() != activationSwitches.size())
            throw new IllegalArgumentException("Invalid activation switches");
        for (SettingKey<Boolean> key : activationSwitches) {
            if (!settings.contains(key) || key.type() != Boolean.class || (key.defaultValue() && key != QuickSettingsSettings.ENABLED) ||
                    key.backupPolicy() != BackupPolicy.INCLUDE || !id.equals(key.featureId()))
                throw new IllegalArgumentException("Foreign activation switch");
        }
        Set<String> ids = new HashSet<>();
        for (SettingKey<?> setting : settings) {
            if (!id.equals(setting.featureId()) || !ids.add(setting.id()))
                throw new IllegalArgumentException("Foreign or duplicate feature setting");
        }
    }
    /** Explicit private-process families; an exact declaration keeps its existing meaning. */
    public boolean supportsProcess(String process) {
        if (processes.contains(process)) return true;
        return processes.stream().anyMatch(allowed -> allowed.endsWith(":*")
                && process.length() > allowed.length() - 1
                && process.startsWith(allowed.substring(0, allowed.length() - 1)));
    }
    public boolean enabledIn(java.util.Map<String, ?> values) {
        if (VoicePlaybackTakeoverSettings.ID.equals(id)
                && !Boolean.TRUE.equals(values.get(VoicePreviewSettings.ENABLED.id()))) return false;
        for (SettingKey<Boolean> key : activationSwitches)
            if (Boolean.TRUE.equals(values.get(key.id()))) return true;
        return false;
    }
    /** Local records need restoration/protection even after the visible feature is disabled. */
    public boolean requiresInstallation(java.util.Map<String, ?> values) {
        // The toolbar keeps its footer positioning and base constructor hooks alive while its
        // visible buttons are disabled. Its runtime applies the setting hot without reinstalling.
        if (ChatToolbarSettings.ID.equals(id)) return true;
        if (enabledIn(values)) return true;
        if (!SnsFakeSettings.owns(id)) return false;
        var keys = SnsFakeSettings.keys(id);
        return !Objects.equals(values.getOrDefault(keys.records().id(), null), "{}") ||
                values.get(keys.clear().id()) instanceof Integer token && token != 0;
    }
    public FeatureCatalog.Entry catalogEntry() {
        return new FeatureCatalog.Entry(id, title, keywords, route, enabled, activationSwitches, category);
    }
}
