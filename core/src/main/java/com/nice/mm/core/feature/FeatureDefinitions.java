package com.nice.mm.core.feature;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Register real feature metadata here once; runtime binds installers by the same ID. */
public final class FeatureDefinitions {
    private static final List<FeatureDefinition> ALL = List.of();
    private FeatureDefinitions() { }
    public static List<FeatureDefinition> all() { return ALL; }
    public static ConfigSchema schema(Collection<FeatureDefinition> definitions) {
        List<SettingKey<?>> settings = new ArrayList<>();
        settings.add(ConfigSchema.LOGGING_ENABLED);
        Set<String> ids = new HashSet<>();
        Set<String> routes = new HashSet<>();
        for (FeatureDefinition definition : definitions) {
            if (!ids.add(definition.id()) || !routes.add(definition.route()))
                throw new IllegalArgumentException("Duplicate feature or route");
            settings.addAll(definition.settings());
        }
        return new ConfigSchema(settings);
    }
}
