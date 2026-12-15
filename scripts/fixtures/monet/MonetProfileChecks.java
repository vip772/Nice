package com.nice.mm.runtime.host.monet;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.feature.MonetSettings;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import fixture.Hooks;
import java.util.List;
import java.util.Set;

/** Never rewrite these values with the per-build host fixture mapping. */
public final class MonetProfileChecks {
    public static void main(String[] args) {
        var profile = HostProfile.valueOf(args[0]);
        var env = HostCapabilityManifest.environment(profile);
        check(env.supports(HostCapability.MONET_COLORS), "Published Monet capability");
        if (profile == HostProfile.V8080_3220)
            check(!env.supports(HostCapability.LEGACY_CONTRACTS), "No legacy umbrella on 8080");
        var old = new MonetResources(HostProfile.V8078_3180);
        var current = new MonetResources(HostProfile.V8080_3220);
        check(old.card == 0x7f0a0f6d && current.chatBackground == old.card && current.card == 0x7f0a0f74
                && old.chatBackground == 0x7f0a0f66, "A card id changes into a different view role");
        check(MonetChatSkins.isArtworkResource(0x7f0803e1, false)
                && !MonetChatSkins.isArtworkResource(0x7f0803e1, true)
                && !MonetChatSkins.isArtworkResource(0x7f0803e6, false)
                && MonetChatSkins.isArtworkResource(0x7f0803e6, true), "Artwork roles cannot be joined");
        try {
            new MonetResources(HostProfile.UNKNOWN);
            throw new AssertionError("Unknown profile selected a resource set");
        } catch (IllegalArgumentException expected) { /* No fallback. */ }
        for (var denied : List.of(new FeatureEnvironment(HostProfile.UNKNOWN, env.capabilities()),
                new FeatureEnvironment(profile, Set.of(HostCapability.DEX)))) {
            try (var c = new MonetRuntimeChecks.Case()) {
                c.configuration.put(MonetSettings.ENABLED.id(), true);
                for (int pass = 0; pass < 2; pass++) {
                    c.registry.apply(c.configuration, denied);
                    c.pump();
                    c.registry.apply(c.configuration, denied);
                    check("UNSUPPORTED".equals(c.registry.states().get(MonetSettings.ID)) && Hooks.installed.isEmpty()
                            && c.resources.handles.used() == 0 && c.app.lifecycles.isEmpty() && c.app.components.isEmpty(),
                            "Contract loss or unknown profile must not leave an owner");
                    c.enable();
                    check("ENABLED".equals(c.registry.states().get(MonetSettings.ID)) && !Hooks.installed.isEmpty()
                            && c.resources.errors.isEmpty(), "Recover from contract loss " + c.resources.errors);
                }
                c.disable();
            }
        }
        System.out.println("PASS Monet " + profile + ": resource collisions, missing/unknown, loss and recovery");
    }
}
