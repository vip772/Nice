package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureDefinition;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/** Installer bindings contain no duplicate metadata; missing or extra bindings fail closed. */
final class RuntimeFeatures {
    private RuntimeFeatures() { }
    static void register(FeatureRegistry registry) {
        Map<String, FeatureRegistry.Installer> installers = Map.of();
        Set<String> expected = FeatureDefinitions.all().stream().map(FeatureDefinition::id).collect(Collectors.toSet());
        if (!installers.keySet().equals(expected)) throw new IllegalStateException("Feature bindings incomplete");
        for (FeatureDefinition definition : FeatureDefinitions.all())
            registry.register(definition, installers.get(definition.id()));
    }
}
