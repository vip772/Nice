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
    private final java.util.function.BiConsumer<String, Throwable> errors;
    private boolean started;
    private final Map<String, String> availability = new LinkedHashMap<>();
    private volatile boolean recoveryNeeded;
    private volatile boolean hostWaiting;
    private final java.util.concurrent.atomic.AtomicLong invalidationRevision = new java.util.concurrent.atomic.AtomicLong();
    private volatile long appliedInvalidation;
    /** Constant-time event gate; also observes asynchronous generation invalidation. */
    public boolean needsRecovery() { return recoveryNeeded || invalidationRevision.get() != appliedInvalidation; }
    public boolean waitingForHost() { return hostWaiting; }

    public FeatureRegistry(ConfigSchema schema, FeatureResources resources, String process, Consumer<Throwable> errors) {
        this(adapt(errors), schema, resources, process);
    }
    public static FeatureRegistry withFeatureErrors(ConfigSchema schema, FeatureResources resources, String process,
                           java.util.function.BiConsumer<String, Throwable> errors) {
        return new FeatureRegistry(errors, schema, resources, process);
    }
    private FeatureRegistry(java.util.function.BiConsumer<String, Throwable> errors,
                            ConfigSchema schema, FeatureResources resources, String process) {
        this.schema = Objects.requireNonNull(schema);
        this.resources = Objects.requireNonNull(resources);
        this.process = Objects.requireNonNull(process);
        this.errors = Objects.requireNonNull(errors);
    }
    private static java.util.function.BiConsumer<String, Throwable> adapt(Consumer<Throwable> errors) {
        Objects.requireNonNull(errors);
        return (feature, failure) -> errors.accept(failure);
    }
    public synchronized void register(FeatureDefinition definition, Installer installer) {
        Objects.requireNonNull(definition);
        Objects.requireNonNull(installer);
        if (started || definitions.containsKey(definition.id()))
            throw new IllegalArgumentException("Invalid or late feature registration");
        for (SettingKey<?> key : definition.settings())
            if (!schema.contains(key))
                throw new IllegalArgumentException("Invalid or late feature registration");
        resources.validateDefinition(definition);
        FeatureController controller = new FeatureController(definition.id(), definition.resourceLimit(),
                failure -> errors.accept(definition.id(), failure), invalidationRevision::incrementAndGet);
        definitions.put(definition.id(), definition);
        installers.put(definition.id(), installer);
        controllers.put(definition.id(), controller);
    }
    public interface InstallObserver {
        void beginInstall(String id);
        void endInstall(String id, FeatureController.State state);
    }
    public synchronized void apply(Map<String, ?> input, long hostVersion) {
        apply(input, hostVersion, null);
    }
    public synchronized void apply(Map<String, ?> input, long hostVersion, InstallObserver observer) {
        Map<String, Object> config = schema.validate(input);
        started = true;
        long observedInvalidation = invalidationRevision.get();
        boolean failed = false;
        boolean waiting = false;
        for (FeatureDefinition definition : definitions.values()) {
            FeatureController controller = controllers.get(definition.id());
            boolean supported = definition.supportsProcess(process) && definition.versions().contains(hostVersion);
            availability.put(definition.id(), !supported && definition.requiresInstallation(config) ? "UNSUPPORTED" : "");
            if (!supported || !definition.requiresInstallation(config)) {
                controller.close();
                applied.remove(definition.id());
                failed |= controller.state() == FeatureController.State.FAILED;
                continue;
            }
            Map<String, Object> settings = new LinkedHashMap<>();
            for (SettingKey<?> key : definition.settings()) settings.put(key.id(), config.get(key.id()));
            Map<String, Object> snapshot = Map.copyOf(settings);
            if (!sameInstallation(definition, snapshot, applied.get(definition.id()))) controller.close();
            boolean traced = observer != null && controller.state() != FeatureController.State.ENABLED;
            if (traced) observer.beginInstall(definition.id());
            boolean enabled;
            try {
                enabled = controller.enable(session -> installers.get(definition.id()).install(
                        new FeatureContext(definition, snapshot, session, resources,
                                failure -> errors.accept(definition.id(), failure))));
            } finally {
                if (traced) observer.endInstall(definition.id(), controller.state());
            }
            if (enabled) applied.put(definition.id(), snapshot);
            else {
                applied.remove(definition.id());
                failed = true;
                waiting |= controller.state() == FeatureController.State.WAITING;
            }
        }
        hostWaiting = waiting;
        recoveryNeeded = failed;
        appliedInvalidation = observedInvalidation;
    }
    public synchronized Map<String, String> states() {
        Map<String, String> result = new LinkedHashMap<>();
        for (var entry : controllers.entrySet()) {
            String reason = availability.getOrDefault(entry.getKey(), "");
            var state = entry.getValue().state();
            result.put(entry.getKey(), reason.isEmpty() || state == FeatureController.State.FAILED ? state.name() : reason);
        }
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
        // The runtime refreshes its existing native owners; all-off still closes above in apply().
        if (MeEntryVisibilitySettings.ID.equals(definition.id())) return true;
        if (MonetSettings.ID.equals(definition.id())) {
            for (SettingKey<?> key : definition.settings()) {
                if (key == MonetSettings.SEED || key == MonetSettings.SOURCE || key == MonetSettings.MODE) continue;
                if (!Objects.equals(next.get(key.id()), previous.get(key.id()))) return false;
            }
            return true;
        }
        if (InputHintSettings.ID.equals(definition.id()))
            // Presentation updates are applied by InputHintRuntime.configure; statistics owns installation.
            return Objects.equals(next.get(InputHintSettings.ENABLED.id()), previous.get(InputHintSettings.ENABLED.id()))
                    && Objects.equals(next.get(InputHintSettings.STATISTICS.id()), previous.get(InputHintSettings.STATISTICS.id()));
        if (FloatingHomeBarSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(FloatingHomeBarSettings.ENABLED.id()), previous.get(FloatingHomeBarSettings.ENABLED.id()));
        if (ChatTimeStyleSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(ChatTimeStyleSettings.ENABLED.id()), previous.get(ChatTimeStyleSettings.ENABLED.id()));
        if (ChatToolbarSettings.ID.equals(definition.id())) return true;
        if (MessageMenuGridSettings.ID.equals(definition.id()))
            // Geometry changes apply to the next native menu through the current runtime owner.
            return Objects.equals(next.get(MessageMenuGridSettings.ENABLED.id()), previous.get(MessageMenuGridSettings.ENABLED.id()));
        if (MemberTitleSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(MemberTitleSettings.ENABLED.id()), previous.get(MemberTitleSettings.ENABLED.id()));
        if (PinnedGroupSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(PinnedGroupSettings.ENABLED.id()), previous.get(PinnedGroupSettings.ENABLED.id()));
        if (ImmersiveSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(ImmersiveSettings.ENABLE.id()), previous.get(ImmersiveSettings.ENABLE.id()));
        if (HomeSidePanelSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(HomeSidePanelSettings.ENABLE.id()), previous.get(HomeSidePanelSettings.ENABLE.id()));
        if (HomeExtensionSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(HomeExtensionSettings.ENABLED.id()), previous.get(HomeExtensionSettings.ENABLED.id()));
        if (ScriptPluginSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(ScriptPluginSettings.ENABLED.id()), previous.get(ScriptPluginSettings.ENABLED.id()));
        if (ConversationAnalysisSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(ConversationAnalysisSettings.ENABLED.id()), previous.get(ConversationAnalysisSettings.ENABLED.id()));
        if (SnsFakeSettings.owns(definition.id())) {
            String records = SnsFakeSettings.keys(definition.id()).records().id();
            for (SettingKey<?> key : definition.settings()) {
                if (!key.id().equals(records) && !Objects.equals(next.get(key.id()), previous.get(key.id()))) return false;
            }
            return true;
        }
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
        availability.clear();
        recoveryNeeded = false;
        hostWaiting = false;
        appliedInvalidation = invalidationRevision.get();
    }
}
