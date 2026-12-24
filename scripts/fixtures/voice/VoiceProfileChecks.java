package com.nice.mm.runtime;

import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.feature.VoicePlaybackTakeoverSettings;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.features.voice.VoicePreviewFeature;
import com.nice.mm.runtime.host.voice.VoicePreviewSource;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import static com.nice.mm.runtime.ForwardChecks.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.nativeHooks;
import static com.nice.mm.runtime.VoiceExtensionRuntimeChecks.*;
import static com.nice.mm.runtime.VoiceTransferRuntimeChecks.*;

/** These tests exercise the real registry and four installers with one host ABI per JVM. */
public final class VoiceProfileChecks {
    private static final boolean MODERN = Boolean.getBoolean("nice.voice.modern");
    private static final HostProfile PROFILE = MODERN ? HostProfile.V8080_3220 : HostProfile.V8078_3180;
    private static final Map<String, HostCapability> CONTRACTS = Map.of(
            PREVIEW, HostCapability.VOICE_PREVIEW,
            VoicePlaybackTakeoverSettings.ID, HostCapability.VOICE_PLAYBACK_TAKEOVER,
            FORWARD, HostCapability.MULTI_VOICE_FORWARD,
            MERGE, HostCapability.MULTI_VOICE_MERGE);

    static FeatureEnvironment environment() {
        return HostCapabilityManifest.environment(PROFILE);
    }

    private static void apply(Session s, FeatureEnvironment env, Set<String> excluded) throws Exception {
        s.registry.apply(s.values, env);
        settle(s);
        s.registry.apply(s.values, env);
        int players = 0, multi = 0;
        for (String id : CONTRACTS.keySet()) {
            if (excluded.contains(id)) {
                check("UNSUPPORTED".equals(s.registry.states().get(id)), "Expected rejection of " + id + s.registry.states());
                for (String budget : List.of("handles", "ownedHandles", "cacheBytes", "capabilityLeases"))
                    check(charged(s, budget, id) == 0, "Retired " + id + " still owns " + budget);
            } else {
                enabled(s, id);
                boolean transfer = IDS.contains(id);
                if (transfer) multi++; else players++;
                check(charged(s, "cacheBytes", id) == (transfer ? 24L : PREVIEW.equals(id) ? 51L : 48L) * 1024 * 1024, "Independent state " + id);
                check(charged(s, "capabilityLeases", id) == (transfer ? 1 : 0), "Idle directory " + id);
            }
        }
        check(nativeHooks.size() == 2 * players + (multi > 0 ? 3 : 0), "Unexpected physical ownership " + nativeHooks.keySet());
        // Multi-select owns both a ForwardHost listener and ForwardDisk's transfer listener.
        check(s.app.callbacks() == players + 2 * multi && s.errors.isEmpty(), "Listener or cleanup failure " + s.app.callbacks() + s.errors);
    }

    private static void admission() throws Exception {
        var env = environment();
        check(!MODERN || !env.supports(HostCapability.LEGACY_CONTRACTS), "Legacy capability leaked");
        check(env.capabilities().containsAll(CONTRACTS.values()), "Missing voice contracts for " + PROFILE);
        try (var s = new Session(false)) {
            VoiceTransferRuntimeChecks.register(s);
            for (var d : FeatureDefinitions.all()) if (d.id().equals(VoicePlaybackTakeoverSettings.ID))
                s.registry.register(d, c -> VoicePreviewFeature.install(c, s.app));
            s.apply();
            check(nativeHooks.isEmpty() && s.app.callbacks() == 0, "Default-off voice features");
            for (String id : CONTRACTS.keySet()) s.values.put(id + ".enabled", true);
            apply(s, env, Set.of());
            for (var entry : CONTRACTS.entrySet()) {
                var retained = EnumSet.copyOf(env.capabilities());
                retained.remove(entry.getValue());
                var installed = Map.copyOf(nativeHooks);
                var excluded = entry.getValue() == HostCapability.VOICE_PREVIEW
                        ? Set.of(PREVIEW, VoicePlaybackTakeoverSettings.ID) : Set.of(entry.getKey());
                apply(s, new FeatureEnvironment(PROFILE, retained), excluded);
                check(s.registry.featureStatuses().get(entry.getKey()).missingRequired().equals(Set.of(entry.getValue())),
                        "Wrong reason for " + entry.getKey());
                nativeHooks.forEach((target, hook) -> check(installed.get(target) == hook, "Surviving target changed " + target));
                apply(s, env, Set.of());
            }
            var missingDirectory = EnumSet.copyOf(env.capabilities());
            missingDirectory.remove(HostCapability.DIRECTORY);
            apply(s, new FeatureEnvironment(PROFILE, missingDirectory), CONTRACTS.keySet());
            apply(s, env, Set.of());
            apply(s, HostCapabilityManifest.environment(HostProfile.UNKNOWN), CONTRACTS.keySet());
            apply(s, env, Set.of());
        }
        System.out.println("PASS " + PROFILE + " four contracts including preview-gated takeover, 7 physical targets, 6 listeners, 2 directory leases, per-owner withdrawal, DIRECTORY/UNKNOWN refusal, recovery");
    }

    private static void media() throws Exception {
        var source = new VoicePreviewSource(VoiceProfileChecks.class.getClassLoader(), PROFILE);
        var root = Path.of(System.getProperty("nice.install.files"));
        var original = Files.writeString(root.resolve("native.silk"), "original");
        var fallback = Files.writeString(root.resolve("fallback.silk"), "fallback");
        var voice = message(401, "friend");
        voice.field_imgPath = fallback.getFileName().toString();
        voice.field_content = "";
        try {
            wb0.b.voicePath = original.toString();
            v61.c1.length = 873;
            v61.d1.order.clear();
            var result = source.playback(voice, "fixture-account");
            check(original.toFile().equals(result.getFile()) && result.getInfo().getDeclaredMs() == 873 &&
                    v61.d1.order.isEmpty(), "Prefer the exact original and preserve native milliseconds");
            wb0.b.voicePathFails = true;
            v61.c1.fail = true;
            result = source.playback(voice, "fixture-account");
            check(fallback.toFile().equals(result.getFile()) && result.getInfo().getDeclaredMs() == 0 &&
                    v61.d1.order.equals(List.of("path-read")), "Failed optional metadata still allows read-only fallback");
            check(Files.readString(original).equals("original") && Files.readString(fallback).equals("fallback"),
                    "Both voice inputs remain unchanged");
        } finally {
            wb0.b.voicePath = "";
            wb0.b.voicePathFails = false;
            v61.c1.fail = false;
            v61.c1.length = 0;
            source.clear();
        }
        System.out.println("PASS " + PROFILE + " native path priority, optional duration lookup and read-only voice-key fallback");
    }

    public static void main(String[] args) throws Throwable {
        admission();
        media();
        if (MODERN) {
            coldAccountRecovery();
            deferredDiskCleanup();
            transitionsAndSharing();
            sharedAdapter();
            multiBusiness();
            admissionAndDeferredClose();
            cleanupFailureAndAccounts();
        }
    }
}
