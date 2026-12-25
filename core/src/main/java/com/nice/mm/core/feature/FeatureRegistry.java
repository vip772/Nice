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
    private final Map<String, FeatureStatus> availability = new LinkedHashMap<>();
    private final Map<String, FeatureEnvironment> appliedEnvironments = new LinkedHashMap<>();
    private volatile boolean recoveryNeeded;
    private volatile boolean hostWaiting;
    private volatile java.util.function.BooleanSupplier authorization = () -> true;
    private final java.util.concurrent.atomic.AtomicLong invalidationRevision = new java.util.concurrent.atomic.AtomicLong();
    private volatile long appliedInvalidation;
    /** Constant-time event gate; also observes asynchronous generation invalidation. */
    public boolean needsRecovery() { return recoveryNeeded || invalidationRevision.get() != appliedInvalidation; }
    public boolean waitingForHost() { return hostWaiting; }
    /** Runtime-only gate. The supplier must be a non-blocking in-memory license status check. */
    public void setAuthorization(java.util.function.BooleanSupplier next) {
        authorization = Objects.requireNonNull(next);
    }
    public boolean authorized() { return authorization.getAsBoolean(); }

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
    /** Historical fixture entrypoint; production runtimes must supply a verified environment. */
    public synchronized void apply(Map<String, ?> input, long hostVersion) {
        apply(input, FeatureEnvironment.legacyCompatibility(), hostVersion);
    }
    public synchronized void apply(Map<String, ?> input, FeatureEnvironment environment) {
        apply(input, Objects.requireNonNull(environment), null);
    }
    private void apply(Map<String, ?> input, FeatureEnvironment environment, Long legacyVersion) {
        if (!authorized()) {
            close();
            return;
        }
        Map<String, Object> config = schema.validate(input);
        started = true;
        long observedInvalidation = invalidationRevision.get();
        boolean failed = false;
        boolean waiting = false;
        for (FeatureDefinition definition : definitions.values()) {
            if (!authorized()) { close(); return; }
            FeatureController controller = controllers.get(definition.id());
            boolean requested = definition.requiresInstallation(config);
            FeatureStatus admission = admission(definition, environment, legacyVersion, requested);
            boolean supported = admission.availability() != FeatureStatus.Availability.UNSUPPORTED;
            availability.put(definition.id(), admission);
            // Preview is registered first. Its child must also wait without reserving any resources.
            boolean awaitPreview = false;
            if (supported && requested && VoicePlaybackTakeoverSettings.ID.equals(definition.id())) {
                FeatureController parent = controllers.get(VoicePreviewSettings.ID);
                FeatureController.State state = parent == null ? FeatureController.State.DISABLED : parent.state();
                awaitPreview = state == FeatureController.State.WAITING;
                requested = state == FeatureController.State.ENABLED;
            }
            if (!supported || !requested) {
                if (awaitPreview) controller.awaitHost();
                else controller.close();
                applied.remove(definition.id());
                appliedEnvironments.remove(definition.id());
                failed |= controller.state() == FeatureController.State.FAILED;
                continue;
            }
            Map<String, Object> previous = applied.get(definition.id());
            Map<String, Object> snapshot = settingsSnapshot(definition, config, previous);
            FeatureEnvironment relevant = relevantEnvironment(definition, environment);
            if ((snapshot != previous && !sameInstallation(definition, snapshot, previous))
                    || !relevant.equals(appliedEnvironments.get(definition.id()))) controller.close();
            // A family-only installer may resolve its own declared targets, never borrow a sibling's.
            var installation = environment.candidates().isEmpty() ? environment : relevant;
            boolean enabled = controller.enable(session -> installers.get(definition.id()).install(
                    new FeatureContext(definition, snapshot, session, resources,
                            failure -> errors.accept(definition.id(), failure), installation, this::authorized)));
            if (!authorized()) { close(); return; }
            if (enabled) {
                applied.put(definition.id(), snapshot);
                appliedEnvironments.put(definition.id(), relevant);
            } else {
                applied.remove(definition.id());
                appliedEnvironments.remove(definition.id());
                failed = true;
                waiting |= controller.state() == FeatureController.State.WAITING;
            }
        }
        hostWaiting = waiting;
        recoveryNeeded = failed;
        appliedInvalidation = observedInvalidation;
    }
    // Reuse only an exact per-owner match. Hot settings still update the snapshot even without a reinstall.
    private static Map<String, Object> settingsSnapshot(FeatureDefinition definition, Map<String, Object> config,
                                                         Map<String, Object> previous) {
        if (previous != null) {
            boolean unchanged = true;
            for (SettingKey<?> key : definition.settings()) {
                if (!Objects.equals(config.get(key.id()), previous.get(key.id()))) {
                    unchanged = false;
                    break;
                }
            }
            if (unchanged) return previous;
        }
        Map<String, Object> settings = new LinkedHashMap<>();
        for (SettingKey<?> key : definition.settings()) settings.put(key.id(), config.get(key.id()));
        return Map.copyOf(settings);
    }
    private FeatureStatus admission(FeatureDefinition definition, FeatureEnvironment environment, Long legacyVersion,
                                    boolean requested) {
        var missingRequired = new java.util.LinkedHashSet<com.nice.mm.core.host.HostCapability>();
        var missingOptional = new LinkedHashMap<com.nice.mm.core.host.HostCapability, String>();
        boolean supported = definition.supportsProcess(process);
        if (legacyVersion != null) supported &= definition.versions().contains(legacyVersion);
        else {
            supported &= environment.profile().recognized() && definition.requirements().declared();
            for (CapabilityRequirement requirement : definition.requirements().contracts()) {
                if (environment.canAttempt(requirement.capability())) continue;
                if (requirement.required()) missingRequired.add(requirement.capability());
                else missingOptional.put(requirement.capability(), requirement.missingBehavior());
            }
            supported &= missingRequired.isEmpty();
        }
        FeatureStatus.Availability state = !supported ? FeatureStatus.Availability.UNSUPPORTED
                : !environment.candidates().isEmpty() ? FeatureStatus.Availability.UNVERIFIED
                : missingOptional.isEmpty() ? FeatureStatus.Availability.AVAILABLE : FeatureStatus.Availability.PARTIAL;
        return new FeatureStatus(state, FeatureController.State.DISABLED, missingRequired, missingOptional, requested);
    }
    private static FeatureEnvironment relevantEnvironment(FeatureDefinition definition, FeatureEnvironment environment) {
        var capabilities = new java.util.HashSet<com.nice.mm.core.host.HostCapability>();
        for (CapabilityRequirement requirement : definition.requirements().contracts())
            if (environment.canAttempt(requirement.capability())) capabilities.add(requirement.capability());
        return environment.candidates().isEmpty() ? new FeatureEnvironment(environment.profile(), capabilities)
                : new FeatureEnvironment(environment.profile(), java.util.Set.of(), capabilities);
    }
    public synchronized Map<String, FeatureStatus> featureStatuses() {
        Map<String, FeatureStatus> result = new LinkedHashMap<>();
        for (var entry : controllers.entrySet()) {
            FeatureStatus admission = availability.get(entry.getKey());
            if (admission == null) admission = new FeatureStatus(FeatureStatus.Availability.AVAILABLE,
                    FeatureController.State.DISABLED, java.util.Set.of(), Map.of());
            FeatureController.State state = entry.getValue().state();
            var availability = admission.availability();
            if (state == FeatureController.State.FAILED) availability = FeatureStatus.Availability.INSTALL_FAILED;
            else if (state == FeatureController.State.ENABLED && availability == FeatureStatus.Availability.UNVERIFIED)
                availability = admission.missingOptional().isEmpty() ? FeatureStatus.Availability.AVAILABLE
                        : FeatureStatus.Availability.PARTIAL;
            result.put(entry.getKey(), new FeatureStatus(availability, state,
                    admission.missingRequired(), admission.missingOptional(), admission.installationRequested()));
        }
        return Map.copyOf(result);
    }
    public synchronized Map<String, String> states() {
        Map<String, String> result = new LinkedHashMap<>();
        featureStatuses().forEach((id, status) -> result.put(id, status.runtimeState()));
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
        // Keep visible message bindings across decoration-only edits, not owner/notice changes.
        if (AntiRecallSettings.ID.equals(definition.id())) {
            return AntiRecallSettings.visual(previous) && AntiRecallSettings.visual(next)
                    && Objects.equals(previous.get(AntiRecallSettings.KEEP_SELF.id()), next.get(AntiRecallSettings.KEEP_SELF.id()))
                    && Objects.equals(previous.get(AntiRecallSettings.NOTICE.id()), next.get(AntiRecallSettings.NOTICE.id()))
                    && Objects.equals(previous.get(AntiRecallSettings.NOTICE_TEXT.id()), next.get(AntiRecallSettings.NOTICE_TEXT.id()))
                    && Objects.equals(previous.get(AntiRecallSettings.NOTICE_TIME_FORMAT.id()), next.get(AntiRecallSettings.NOTICE_TIME_FORMAT.id()));
        }
        // The preview panel edits these options while the tap window is still open.
        if (VoicePlaybackTakeoverSettings.ID.equals(definition.id())) return true;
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
        // Tuning changes are captured per send, not an instruction to tear down the open panel.
        if (VoicePanelSettings.ID.equals(definition.id()))
            return Objects.equals(next.get(VoicePanelSettings.ENABLED.id()), previous.get(VoicePanelSettings.ENABLED.id()));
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
    /** A deferred or failed cleanup must not leak its domain into a replacement host. */
    public synchronized boolean fullyStopped() {
        return controllers.values().stream().allMatch(owner -> owner.state() == FeatureController.State.DISABLED);
    }
    @Override public synchronized void close() {
        for (FeatureController controller : controllers.values()) controller.close();
        applied.clear();
        appliedEnvironments.clear();
        availability.clear();
        recoveryNeeded = false;
        hostWaiting = false;
        appliedInvalidation = invalidationRevision.get();
    }
}
