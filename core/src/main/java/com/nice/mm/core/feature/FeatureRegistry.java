package com.nice.mm.core.feature;

import com.nice.mm.core.config.*;
import java.util.*;
import java.util.function.Consumer;

/** All host features enter through this registry. Its caller uses one control thread. */
public final class FeatureRegistry implements AutoCloseable {
    public record Definition(String id, SettingKey<Boolean> enabled, Set<Long> versions,
                             FeatureController.Installer installer, int resourceLimit) { }
    private final Map<String,Definition> definitions=new LinkedHashMap<>();
    private final Map<String,FeatureController> controllers=new LinkedHashMap<>();
    private final ConfigSchema schema;
    private final Consumer<Throwable> errors;
    public FeatureRegistry(ConfigSchema schema, Consumer<Throwable> errors) {
        this.schema=schema; this.errors=errors;
    }
    public synchronized void register(Definition definition) {
        if (definitions.containsKey(definition.id()) || definition.enabled().defaultValue() ||
            definition.enabled().backupPolicy()!=BackupPolicy.INCLUDE ||
            !definition.id().equals(definition.enabled().featureId()) ||
            !schema.keys().contains(definition.enabled()) || definition.versions().isEmpty())
            throw new IllegalArgumentException("Feature contract incomplete");
        Set<Long> versions=Collections.unmodifiableSet(new HashSet<>(definition.versions()));
        Definition frozen=new Definition(definition.id(), definition.enabled(), versions,
                Objects.requireNonNull(definition.installer()), definition.resourceLimit());
        controllers.put(frozen.id(),new FeatureController(frozen.id(),frozen.resourceLimit(),errors));
        definitions.put(frozen.id(),frozen);
    }
    public synchronized void apply(Map<String,?> input, long hostVersion) {
        Map<String,Object> config=schema.validate(input);
        boolean allowed=Boolean.TRUE.equals(config.get(ConfigSchema.MODULE.id())) &&
                !Boolean.TRUE.equals(config.get(ConfigSchema.SAFE.id()));
        for (Definition definition:definitions.values()) {
            FeatureController controller=controllers.get(definition.id());
            if (allowed && definition.versions().contains(hostVersion) &&
                Boolean.TRUE.equals(config.get(definition.enabled().id()))) controller.enable(definition.installer());
            else controller.close();
        }
    }
    @Override public synchronized void close() {
        for (FeatureController controller:controllers.values()) controller.close();
    }
}