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
                                Set<String> processes, Set<Long> versions, int resourceLimit) {
    public FeatureDefinition {
        Objects.requireNonNull(id);
        Objects.requireNonNull(title);
        Objects.requireNonNull(keywords);
        Objects.requireNonNull(route);
        Objects.requireNonNull(enabled);
        settings = List.copyOf(settings);
        processes = Set.copyOf(processes);
        versions = Set.copyOf(versions);
        if (!id.matches("[a-z][a-z0-9_.]{0,79}") || title.isBlank() || route.isBlank() ||
                enabled.type() != Boolean.class || enabled.defaultValue() ||
                enabled.backupPolicy() != BackupPolicy.INCLUDE || !settings.contains(enabled) ||
                processes.isEmpty() || processes.stream().anyMatch(String::isBlank) ||
                versions.isEmpty() || versions.stream().anyMatch(version -> version < 1) || resourceLimit < 1)
            throw new IllegalArgumentException("Incomplete feature definition");
        Set<String> ids = new HashSet<>();
        for (SettingKey<?> setting : settings) {
            if (!id.equals(setting.featureId()) || !ids.add(setting.id()))
                throw new IllegalArgumentException("Foreign or duplicate feature setting");
        }
    }
    public FeatureCatalog.Entry catalogEntry() {
        return new FeatureCatalog.Entry(id, title, keywords, route, enabled);
    }
}
