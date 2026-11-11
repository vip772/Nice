package com.nice.mm.core.feature;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.function.Consumer;

/** Business installers receive a generation-bound context; called on one control worker. */
public final class FeatureRegistry implements AutoCloseable {
    @FunctionalInterface public interface Installer { void install(FeatureContext context) throws Exception; }
    private final Map<String, FeatureDefinition> definitions = new LinkedHashMap<>();
    private final Map<String, Installer> installers = new LinkedHashMap<>();
    private final Map<String, FeatureController> controllers = new LinkedHashMap<>();
    private final Map<String, Map<String, Object>> applied = new LinkedHashMap<>();
    private final ConfigSchema schema;
    private final FeatureResources resources;
    private final String process;
    private final Consumer<Throwable> errors;
    private boolean started;
    private volatile boolean recoveryNeeded;
    /** Constant-time lifecycle signal gate; failed installs wait for host events, never poll. */
    public boolean needsRecovery() { return recoveryNeeded; }

    public FeatureRegistry(ConfigSchema schema, FeatureResources resources, String process, Consumer<Throwable> errors) {
        this.schema = Objects.requireNonNull(schema);
        this.resources = Objects.requireNonNull(resources);
        this.process = Objects.requireNonNull(process);
        this.errors = Objects.requireNonNull(errors);
    }
    public synchronized void register(FeatureDefinition definition, Installer installer) {
        Objects.requireNonNull(definition);
        Objects.requireNonNull(installer);
        if (started || definitions.containsKey(definition.id()) || !schema.keys().containsAll(definition.settings()))
            throw new IllegalArgumentException("Invalid or late feature registration");
        FeatureController controller = new FeatureController(definition.id(), definition.resourceLimit(), errors);
        definitions.put(definition.id(), definition);
        installers.put(definition.id(), installer);
        controllers.put(definition.id(), controller);
    }
    public synchronized void apply(Map<String, ?> input, long hostVersion) {
        Map<String, Object> config = schema.validate(input);
        started = true;
        boolean failed = false;
        for (FeatureDefinition definition : definitions.values()) {
            FeatureController controller = controllers.get(definition.id());
            if (!definition.processes().contains(process) || !definition.versions().contains(hostVersion) ||
                    !Boolean.TRUE.equals(config.get(definition.enabled().id()))) {
                controller.close();
                applied.remove(definition.id());
                continue;
            }
            Map<String, Object> settings = new LinkedHashMap<>();
            for (SettingKey<?> key : definition.settings()) settings.put(key.id(), config.get(key.id()));
            Map<String, Object> snapshot = Map.copyOf(settings);
            if (!sameInstallation(definition, snapshot, applied.get(definition.id()))) controller.close();
            if (controller.enable(session -> installers.get(definition.id()).install(
                    new FeatureContext(definition, snapshot, session, resources, errors))))
                applied.put(definition.id(), snapshot);
            else { applied.remove(definition.id()); failed = true; }
        }
        recoveryNeeded = failed;
    }
    public synchronized Map<String, String> states() {
        Map<String, String> result = new LinkedHashMap<>();
        for (var entry : controllers.entrySet()) result.put(entry.getKey(), entry.getValue().state().name());
        return Map.copyOf(result);
    }
    /** A changed external storage generation must reopen only its owner on the next apply. */
    public synchronized void invalidate(String id) {
        if (!definitions.containsKey(id)) throw new IllegalArgumentException("Unknown feature");
        applied.remove(id);
    }
    private static boolean sameInstallation(FeatureDefinition definition, Map<String,Object> next,
                                            Map<String,Object> previous) {
        if (previous == null) return false;
        if (!AutoRedPacketSettings.ID.equals(definition.id())) return next.equals(previous);
        for (SettingKey<?> key : definition.settings()) {
            if (key.backupPolicy() != com.nice.mm.core.config.BackupPolicy.INCLUDE) continue;
            if (!Objects.equals(next.get(key.id()), previous.get(key.id()))) return false;
        }
        return true;
    }
    @Override public synchronized void close() {
        for (FeatureController controller : controllers.values()) controller.close();
        applied.clear();
        recoveryNeeded = false;
    }
}
