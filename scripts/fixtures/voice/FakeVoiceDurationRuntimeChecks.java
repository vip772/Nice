package com.nice.mm.runtime;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.voice.FakeVoiceDurationFeature;
import com.nice.mm.runtime.host.HostDomains;
import fixture.DensityHooks;
import java.lang.reflect.*;
import java.util.*;
/** Production installer/managers; DEX discovery and API102/Android/host execution are explicit doubles. */
public final class FakeVoiceDurationRuntimeChecks {
    static final String ID = FakeVoiceDurationSettings.ID;
    static int assertions;
    static void check(boolean value, String reason) { assertions++; if (!value) throw new AssertionError(reason); }
    public static class Recorder {
        public boolean stop() { return true; }
        public boolean cancel() { return true; }
        public long c() { return 17; }
        public long withArgument(int value) { return value; }
        public static long staticLong() { return 19; }
        public int intResult() { return 20; }
    }
    public static class SecondRecorder { public boolean stop() { return true; } public long c() { return 18; } }
    public static class NoGetter { public boolean stop() { return true; } public static long c() { return 18; } }
    public static class Ambiguous { public boolean stop() { return true; } public long a() { return 18; } public long b() { return 19; } }
    static Method method(Class<?> owner, String name) throws Exception { return owner.getDeclaredMethod(name); }
    static String descriptor(Class<?> owner, String name) throws Exception {
        Method m = method(owner, name);
        return owner.descriptorString() + "->" + name + "()" + m.getReturnType().descriptorString();
    }
    static FeatureDefinition definition() { return FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow(); }
    static DexLocator locator(List<String> found, Runnable backendClosed, HostProfile profile) {
        var loader = FakeVoiceDurationRuntimeChecks.class.getClassLoader();
        var source = new HostIdentity.Source("fixture.apk", 1, 1);
        var build = new HostBuildInfo("com.tencent.mm", profile.versionCode(),
                profile == HostProfile.V8080_3220 ? "8.0.80" : "8.0.78", 1,
                List.of(new HostBuildInfo.SourceInventory(source, List.of(), 1)), true);
        var identity = new HostIdentity(build, "com.tencent.mm", loader,
                List.of(new HostIdentity.LoaderSource(loader, new Object(), source)), profile);
        return new DexLocator(identity, ignoredSource -> new DexLocator.Backend() {
            public List<String> methods(DexQuery query) {
                check(query.exactAnchors() && query.anyParameters() && query.anchors().equals(
                        List.of("MicroMsg.SceneVoice.Recorder", "Stop file success: ")) && query.returns().equals("boolean"), "Exact source anchors");
                return found;
            }
            public void close() { backendClosed.run(); }
        }, () -> { }, 128);
    }
    static final class Env implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(DensityHooks.api(), errors::add);
        final FeatureRegistry registry;
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        int scansClosed;
        final HostProfile profile;
        Env(List<String> found) throws Exception { this(found, "com.tencent.mm", HostProfile.V8078_3180); }
        Env(List<String> found, HostProfile profile) throws Exception { this(found, "com.tencent.mm", profile); }
        Env(List<String> found, String process) throws Exception { this(found, process, HostProfile.V8078_3180); }
        Env(List<String> found, String process, HostProfile profile) throws Exception {
            this.profile = profile;
            ((HostCapabilities)PaymentInstallationBudgetChecks.field(services, RuntimeServices.class, "capabilities"))
                    .register(HostDomains.DEX, () -> locator(found, () -> scansClosed++, profile));
            registry = new FeatureRegistry(ConfigSchema.standard(), services, process, errors::add);
            registry.register(definition(), FakeVoiceDurationFeature::install);
        }
        void apply(boolean enabled, int seconds) {
            values.put(FakeVoiceDurationSettings.ENABLED.id(), enabled);
            values.put(FakeVoiceDurationSettings.SECONDS.id(), seconds);
            if (profile == HostProfile.V8080_3220)
                registry.apply(values, com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(profile));
            else registry.apply(values, 3180);
        }
        boolean enabled() { return "ENABLED".equals(registry.states().get(ID)); }
        long used(String budget) throws Exception {
            return ((ResourceBudget)PaymentInstallationBudgetChecks.field(services, RuntimeServices.class, budget)).used(ID);
        }
        public void close() throws Exception {
            registry.close(); services.close(); check(DensityHooks.hooks.isEmpty(), "No hook residue");
        }
    }
    static List<String> anchors() throws Exception { return List.of(descriptor(Recorder.class, "stop"), descriptor(Recorder.class, "cancel")); }
    static List<String> v8080Anchors() throws Exception { return List.of(descriptor(bm.y0.class, "stop")); }
    static Object invoke(io.github.libxposed.api.XposedInterface.Hooker hook, Method target, Object receiver,
                         boolean failHost) throws Throwable {
        return DensityHooks.invoke(hook, target, receiver, new Object[0], arguments -> {
            if (failHost) throw DensityHooks.HOST_FAILURE;
            return 17L;
        });
    }
    static void lifecycle() throws Throwable {
        try (var env = new Env(anchors())) {
            env.apply(false, 5); check(DensityHooks.hooks.isEmpty() && env.scansClosed == 0, "Default off does no discovery");
            for (int cycle = 0; cycle < 20; cycle++) {
                int seconds = cycle % 2 == 0 ? 1 : 60;
                env.apply(true, seconds); check(env.enabled(), "Enabled with exact capacity " + env.errors);
                var hook = DensityHooks.hooks.get(method(Recorder.class, "c"));
                int calls = DensityHooks.nativeCalls;
                check(invoke(hook, method(Recorder.class, "c"), new Recorder(), true).equals((long)seconds * 1000)
                        && DensityHooks.nativeCalls == calls, "Active getter skips native and returns long milliseconds");
                check(env.used("handles") == 2 && env.used("ownedHandles") == 1 && env.used("capabilityLeases") == 1, "Exact normal peak");
                check(env.used("cacheBytes") == 0, "No business cache");
                int installs = DensityHooks.install;
                env.values.put(ConfigSchema.LOGGING_ENABLED.id(), cycle % 2 == 0); env.apply(true, seconds);
                check(DensityHooks.install == installs, "Unrelated configuration does not reinstall");
                env.apply(true, 5);
                check(invoke(DensityHooks.hooks.get(method(Recorder.class, "c")), method(Recorder.class, "c"),
                        new Recorder(), false).equals(5000L), "Settings reinstall current value");
                check(invoke(hook, method(Recorder.class, "c"), new Recorder(), false).equals(17L), "Previous generation cannot write current value");
                env.apply(false, 5);
                check(DensityHooks.hooks.isEmpty() && env.used("handles") == 0 && env.used("capabilityLeases") == 0, "Close releases hook/lease");
                try { invoke(hook, method(Recorder.class, "c"), new Recorder(), true); throw new AssertionError("Native exception expected"); }
                catch (RuntimeException failure) { check(failure == DensityHooks.HOST_FAILURE, "Late callback preserves original exception"); }
            }
            check(env.errors.isEmpty(), "Healthy lifecycle " + env.errors);
        }
        try (var env = new Env(anchors(), "com.tencent.mm:tools")) {
            env.apply(true, 5); check(!env.enabled() && DensityHooks.hooks.isEmpty(), "Other process unsupported");
        }
        try (var env = new Env(anchors())) {
            env.values.put(FakeVoiceDurationSettings.ENABLED.id(), true); env.registry.apply(env.values, 3179);
            check(!env.enabled() && DensityHooks.hooks.isEmpty(), "Other version unsupported");
        }
    }
    static void failurePaths() throws Throwable {
        for (List<String> found : List.of(List.<String>of(), List.of(descriptor(NoGetter.class, "stop")),
                List.of(descriptor(Ambiguous.class, "stop")), List.of(descriptor(Recorder.class, "stop"), descriptor(SecondRecorder.class, "stop")))) {
            try (var env = new Env(found)) {
                env.apply(true, 5); check(!env.enabled() && !env.errors.isEmpty(), "Missing/ambiguous getter fails visibly");
                check(DensityHooks.hooks.isEmpty() && env.used("handles") == 0 && env.used("capabilityLeases") == 0, "Discovery failure rolls back lease");
            }
        }
        try (var env = new Env(anchors())) {
            DensityHooks.failAt = DensityHooks.install + 1;
            env.apply(true, 5); DensityHooks.failAt = 0;
            check(!env.enabled() && env.used("handles") == 0 && env.used("capabilityLeases") == 0, "Native install failure rolls back discovery lease");
        } finally { DensityHooks.failAt = 0; }
        for (String field : List.of("handles", "ownedHandles", "capabilityLeases")) try (var env = new Env(anchors())) {
            var budget = (ResourceBudget)PaymentInstallationBudgetChecks.field(env.services, RuntimeServices.class, field);
            int maximum = field.equals("handles") ? 2 : 1;
            try (var held = budget.reserve(ID, maximum)) {
                env.apply(true, 5); check(!env.enabled() && !env.errors.isEmpty(), "Exhausted " + field + " is rejected");
                check(budget.used(ID) == maximum && DensityHooks.hooks.isEmpty(), "Refused resources returned without releasing held quota");
            }
            env.apply(false, 5); env.errors.clear(); env.apply(true, 5); check(env.enabled(), "Recovery after capacity returned");
        }
        try (var env = new Env(anchors())) {
            env.apply(true, 5); var late = DensityHooks.hooks.get(method(Recorder.class, "c"));
            DensityHooks.failUnhook = true; env.apply(false, 5);
            check(env.used("handles") >= 1 && !DensityHooks.hooks.isEmpty(), "Unhook failure retains actual reservation");
            check(invoke(late, method(Recorder.class, "c"), new Recorder(), false).equals(17L), "Retained native hook still rejects inactive generation");
            int installed = DensityHooks.install; env.apply(true, 60);
            check(!env.enabled() && DensityHooks.install == installed, "Cleanup debt prevents overlapping generation");
            DensityHooks.failUnhook = false; env.apply(true, 60);
            check(env.enabled() && invoke(DensityHooks.hooks.get(method(Recorder.class, "c")), method(Recorder.class, "c"),
                    new Recorder(), false).equals(60000L), "Retry cleans then installs new value");
        } finally { DensityHooks.failUnhook = false; }
    }
    static void version8080() throws Throwable {
        try (var env = new Env(v8080Anchors(), HostProfile.V8080_3220)) {
            env.apply(true, 7);
            Method getter = bm.y0.class.getDeclaredMethod("c");
            var hook = DensityHooks.hooks.get(getter);
            check(env.enabled() && hook != null && DensityHooks.hooks.size() == 1,
                    "8.0.80 exact anchor resolves one reviewed bm.y0.c getter");
            check(invoke(hook, getter, new bm.y0(), false).equals(7000L),
                    "8.0.80 getter returns configured milliseconds");
            env.apply(false, 7);
            check(DensityHooks.hooks.isEmpty() && env.used("capabilityLeases") == 0,
                    "8.0.80 close releases target and DEX lease");
        }
        try (var env = new Env(anchors(), HostProfile.V8080_3220)) {
            env.apply(true, 7);
            check(!env.enabled() && DensityHooks.hooks.isEmpty() && !env.errors.isEmpty(),
                    "8.0.80 refuses a legacy-shaped recorder candidate");
        }
    }
    static void related() throws Throwable {
        for (boolean first : new boolean[]{false, true}) for (boolean closeFirst : new boolean[]{false, true}) {
            try (var s = new ForwardChecks.Session(false)) {
                VoiceExtensionRuntimeChecks.register(s);
                var capabilities = (HostCapabilities)PaymentInstallationBudgetChecks.field(s.services, RuntimeServices.class, "capabilities");
                capabilities.register(HostDomains.DEX, () -> locator(anchors(), () -> { }, HostProfile.V8078_3180));
                s.registry.register(definition(), FakeVoiceDurationFeature::install);
                s.values.put(VoiceToTextSettings.CHATS.id(), "friend");
                if (first) { s.values.put(FakeVoiceDurationSettings.ENABLED.id(), true); s.apply(); }
                s.values.put(VoiceToTextSettings.ENABLED.id(), true); s.values.put(VoicePreviewSettings.ENABLED.id(), true);
                s.values.put(MessageForwardSettings.CHAT_ENABLED.id(), true); s.apply();
                s.values.put(FakeVoiceDurationSettings.ENABLED.id(), true); s.apply();
                for (String id : List.of(ID, VoiceToTextSettings.ID, VoicePreviewSettings.ID, MessageForwardSettings.ID))
                    VoiceExtensionRuntimeChecks.enabled(s, id);
                var recorder = method(Recorder.class, "c");
                var bodyCalls = new int[1];
                Object result = ForwardSharedChecks.dispatch(recorder, new Recorder(), new Object[0], arguments -> { bodyCalls[0]++; return 17L; });
                check(result.equals(5000L) && bodyCalls[0] == 0, "Combined state keeps original duration override");
                if (closeFirst) { s.values.put(FakeVoiceDurationSettings.ENABLED.id(), false); s.apply(); }
                else {
                    s.values.put(VoiceToTextSettings.ENABLED.id(), false); s.values.put(VoicePreviewSettings.ENABLED.id(), false);
                    s.values.put(MessageForwardSettings.CHAT_ENABLED.id(), false); s.apply(); s.pump(); s.apply();
                }
                if (closeFirst) {
                    for (String id : List.of(VoiceToTextSettings.ID, VoicePreviewSettings.ID, MessageForwardSettings.ID)) VoiceExtensionRuntimeChecks.enabled(s, id);
                    var chat = new gk5.d();
                    VoiceExtensionRuntimeChecks.bind(s, new android.view.View(s.app), chat, VoiceExtensionRuntimeChecks.message(9100, "friend"));
                    android.os.Handler.expire(); check(chat.c.component.calls.equals(List.of(9100L)), "Conversion survives duration disable");
                    var client = VoiceExtensionRuntimeChecks.preview(s, 9101); s.pump();
                    check(!client.pages.isEmpty() && client.pages.get(0).getBoolean("previewOnly"), "Preview survives duration disable");
                } else {
                    VoiceExtensionRuntimeChecks.enabled(s, ID);
                    check(ForwardSharedChecks.dispatch(recorder, new Recorder(), new Object[0], arguments -> 17L).equals(5000L), "Other closures preserve duration");
                }
                check(s.errors.isEmpty(), "Related installation/closure errors " + s.errors);
            }
        }
    }
    public static void main(String[] args) throws Throwable {
        lifecycle(); failurePaths(); related(); version8080();
        System.out.println("PASS fake duration " + assertions + " assertions: production installer/managers, 20 cycles, settings/late generation, missing/ambiguous, quota/install/unhook failures, recovery and voice/forward both orders; JVM doubles only");
    }
}
