package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.TaskOwner;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.Executable;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/** Real definitions, manifest, binding table and registry; business installers are counting doubles. */
public final class QuoteAdmissionChecks implements FeatureResources {
    private static final String QUOTE = "com.nice.mm.runtime.features.quotexiaowei.QuoteXiaoweiFeature.install";
    private static final String MENTION = "com.nice.mm.runtime.features.mention.MentionExtensionFeature.install";
    private static int assertions;

    private static void check(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }

    public TaskOwner tasks(String owner, Consumer<Throwable> errors) { throw new AssertionError("Business task"); }
    public <K,V> BudgetCache<K,V> cache(String owner) { throw new AssertionError("Business cache"); }
    public AutoCloseable own(String owner, AutoCloseable resource) { throw new AssertionError("Business owner"); }
    public AutoCloseable observe(Executable target, String owner, Consumer<Executable> observer) {
        throw new AssertionError("Business hook");
    }

    private static FeatureRegistry registry(String process) {
        var registry = new FeatureRegistry(ConfigSchema.standard(), new QuoteAdmissionChecks(), process,
                failure -> { throw new AssertionError(failure); });
        RuntimeFeatures.register(registry, new Application());
        return registry;
    }

    private static Map<String,Object> enabled() {
        var values = new HashMap<String,Object>(ConfigSchema.standard().defaults());
        for (var definition : FeatureDefinitions.all()) values.put(definition.enabled().id(), true);
        return values;
    }

    private static void publishedProfiles() {
        for (HostProfile profile : HostProfile.values()) {
            var environment = HostCapabilityManifest.environment(profile);
            boolean quoteAllowed = profile == HostProfile.V8080_3220;
            check(environment.supports(HostCapability.QUOTE_XIAOWEI) == quoteAllowed,
                    "Only the verified build publishes quote: " + profile);
            try (var registry = registry("com.tencent.mm")) {
                int before = StubCalls.count();
                int quoteBefore = StubCalls.calls(QUOTE), mentionBefore = StubCalls.calls(MENTION);
                registry.apply(enabled(), environment);
                int allowed = 0;
                for (var definition : FeatureDefinitions.all()) {
                    boolean expected = profile.recognized()
                            && (!definition.id().equals(QuoteXiaoweiSettings.ID) || quoteAllowed);
                    var status = registry.featureStatuses().get(definition.id());
                    check(status.runtimeState().equals(expected ? "ENABLED" : "UNSUPPORTED"),
                            "Production profile admission: " + profile + " / " + definition.id());
                    if (expected) allowed++;
                }
                int expected = switch (profile) {
                    case V8078_3180 -> 66;
                    case V8080_3220 -> 67;
                    case UNKNOWN -> 0;
                };
                check(allowed == expected && StubCalls.count() - before == expected,
                        "Exact installer admission count: " + profile);
                check(StubCalls.calls(QUOTE) - quoteBefore == (quoteAllowed ? 1 : 0),
                        "Blocked quote never enters its installer");
                check(StubCalls.calls(MENTION) - mentionBefore == (profile.recognized() ? 1 : 0),
                        "Both released profiles retain the old mention installer");
            }
        }
    }

    private static void independentChanges() {
        try (var registry = registry("com.tencent.mm")) {
            var config = enabled();
            var environment = HostCapabilityManifest.environment(HostProfile.V8080_3220);
            registry.apply(config, environment);
            int quoteCalls = StubCalls.calls(QUOTE), mentionCalls = StubCalls.calls(MENTION);
            for (int cycle = 0; cycle < 20; cycle++) {
                config.put(QuoteXiaoweiSettings.ENABLED.id(), false);
                registry.apply(config, environment);
                check(registry.states().get(QuoteXiaoweiSettings.ID).equals("DISABLED"), "Quote off is independent");
                check(registry.states().get(MentionExtensionSettings.ID).equals("ENABLED")
                        && StubCalls.calls(MENTION) == mentionCalls, "Quote off retains the mention generation");
                config.put(QuoteXiaoweiSettings.ENABLED.id(), true);
                registry.apply(config, environment);
                check(StubCalls.calls(QUOTE) == ++quoteCalls && StubCalls.calls(MENTION) == mentionCalls,
                        "Quote reopens once without reopening its peer");
            }
            var capabilities = new java.util.HashSet<>(environment.capabilities());
            capabilities.remove(HostCapability.QUOTE_XIAOWEI);
            registry.apply(config, new FeatureEnvironment(HostProfile.V8080_3220, capabilities));
            var status = registry.featureStatuses().get(QuoteXiaoweiSettings.ID);
            check(status.runtimeState().equals("UNSUPPORTED")
                    && status.missingRequired().equals(Set.of(HostCapability.QUOTE_XIAOWEI)),
                    "Losing the owned quote contract stops only its installation");
            check(registry.states().get(MentionExtensionSettings.ID).equals("ENABLED")
                    && StubCalls.calls(MENTION) == mentionCalls, "Mention keeps running without quote capability");
            registry.apply(config, environment);
            check(StubCalls.calls(QUOTE) == ++quoteCalls && StubCalls.calls(MENTION) == mentionCalls,
                    "Capability restoration reopens only quote");
            registry.apply(config, HostCapabilityManifest.environment(HostProfile.V8078_3180));
            check(registry.states().get(QuoteXiaoweiSettings.ID).equals("UNSUPPORTED")
                    && registry.states().get(MentionExtensionSettings.ID).equals("ENABLED"),
                    "A real profile transition stops quote and preserves old functionality");
            check(Boolean.TRUE.equals(config.get(QuoteXiaoweiSettings.ENABLED.id())),
                    "Unsupported profile does not erase the user's quote setting");
        }
        try (var registry = registry("com.tencent.mm:tools")) {
            int before = StubCalls.calls(QUOTE);
            registry.apply(enabled(), HostCapabilityManifest.environment(HostProfile.V8080_3220));
            check(registry.states().get(QuoteXiaoweiSettings.ID).equals("UNSUPPORTED")
                    && StubCalls.calls(QUOTE) == before, "Private processes never enter quote installer");
        }
    }

    private static void declarations() {
        var definition = FeatureDefinitions.all().stream()
                .filter(value -> value.id().equals(QuoteXiaoweiSettings.ID)).findFirst().orElseThrow();
        var budget = definition.budget();
        check(definition.resourceLimit() == 16 && budget.equals(new FeatureBudget(
                6, 12, 5, 0, 4, 2, 6_029_312L, 1, 0, 0)), "Final quote ownership envelope");
        check(!QuoteXiaoweiSettings.ENABLED.defaultValue() && definition.category() == FeatureCategory.ADVANCED,
                "Independent opt-in advanced feature");
        var plan = new FeatureResourcePlan(FeatureDefinitions.all());
        check(plan.modifyingPartitions().get("quote_send_sharing") == 1,
                "The exact quote sender uses one physical shared partition");
        check(plan.budget(MentionExtensionSettings.ID).modifyingTargets() == 17,
                "Mention's migrated quote target is not also charged as exclusive");
        System.out.println("RESOURCE quote exclusive=6 handles=12 owned=5 tasks=4 cacheEntries=2 cacheBytes="
                + budget.cacheBytes() + " capability=1 scope=16; totalHandles=" + plan.total(FeatureBudget::handles)
                + " totalOwned=" + plan.total(FeatureBudget::ownedHandles) + " totalCache=" + plan.total(FeatureBudget::cacheBytes)
                + "; maximum=" + FeatureResourcePlan.MAX_CACHE_BYTES);
    }

    public static void main(String[] args) {
        declarations();
        publishedProfiles();
        independentChanges();
        System.out.println("PASS quote published admission: " + assertions
                + " assertions; 8078=66, 8080=67, unknown=0; real registry/bindings, installer doubles");
    }
}
