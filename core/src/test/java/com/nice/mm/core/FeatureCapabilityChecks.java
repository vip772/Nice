package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import java.util.*;
import java.util.concurrent.atomic.*;

/** Capability admission uses the production registry/controller and bounded resource fixture. */
@SuppressWarnings("try")
public final class FeatureCapabilityChecks {
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    private static FeatureDefinition definition(String id, FeatureRequirements requirements) {
        var enabled = new SettingKey<>(id + ".enabled", id, Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
        return new FeatureDefinition(id, id, "", id, enabled, List.of(enabled), Set.of("com.tencent.mm"),
                Set.of(123L), 8).withRequirements(requirements);
    }
    private static FeatureEnvironment env(HostCapability... capabilities) {
        return new FeatureEnvironment(HostProfile.V8078_3180, Set.of(capabilities));
    }
    private static FeatureRequirements required(HostCapability... capabilities) {
        return FeatureRequirements.required("Explicit test adapter contract", capabilities);
    }
    private static void admissionAndIsolation() {
        var a = definition("cap_a", required(HostCapability.DIRECTORY));
        var b = definition("cap_b", required(HostCapability.LEGACY_CONTRACTS));
        var schema = FeatureDefinitions.schema(List.of(a, b));
        var config = new HashMap<String, Object>(schema.defaults());
        config.put(a.enabled().id(), true); config.put(b.enabled().id(), true);
        var installsA = new AtomicInteger(); var installsB = new AtomicInteger();
        var closesA = new AtomicInteger(); var closesB = new AtomicInteger();
        try (var services = new FeatureContextChecks.Services();
             var registry = new FeatureRegistry(schema, services, "com.tencent.mm", failure -> { })) {
            registry.register(a, context -> {
                check(context.requireHostCapability(HostCapability.DIRECTORY) == HostProfile.V8078_3180, "context profile");
                check(!context.supports(HostCapability.DEX), "only supplied contracts are visible");
                installsA.incrementAndGet(); context.own(closesA::incrementAndGet);
            });
            registry.register(b, context -> { installsB.incrementAndGet(); context.own(closesB::incrementAndGet); });
            registry.apply(config, env(HostCapability.DIRECTORY, HostCapability.LEGACY_CONTRACTS));
            check(installsA.get() == 1 && installsB.get() == 1, "new entrance uses contracts rather than legacy version 123");
            registry.apply(config, env(HostCapability.LEGACY_CONTRACTS));
            check(registry.states().get(a.id()).equals("UNSUPPORTED") && closesA.get() == 1, "required missing closes its owner");
            check(installsB.get() == 1 && closesB.get() == 0 && registry.states().get(b.id()).equals("ENABLED"), "healthy peer keeps generation");
            check(registry.featureStatuses().get(a.id()).missingRequired().equals(Set.of(HostCapability.DIRECTORY)), "missing required is traceable");
            registry.apply(config, env(HostCapability.DIRECTORY, HostCapability.LEGACY_CONTRACTS));
            check(installsA.get() == 2 && installsB.get() == 1, "restoration installs only dependent owner");
            registry.apply(config, new FeatureEnvironment(HostProfile.UNKNOWN, Set.of(HostCapability.values())));
            check(registry.states().values().stream().allMatch("UNSUPPORTED"::equals), "unknown build rejects even supplied contracts");
            check(!registry.needsRecovery(), "unsupported is not a transient install retry");
            config.put(a.enabled().id(), false); registry.apply(config, env());
            check(registry.states().get(a.id()).equals("DISABLED"), "off retains disabled transport");
            check(registry.featureStatuses().get(a.id()).availability() == FeatureStatus.Availability.UNSUPPORTED,
                    "off does not pretend missing capability available");
            check(!registry.featureStatuses().get(a.id()).installationRequested(), "off request tracked separately");
        }
    }
    private static void optionalAndFailure() {
        var requirement = new FeatureRequirements(List.of(CapabilityRequirement.required(HostCapability.LEGACY_CONTRACTS),
                CapabilityRequirement.optional(HostCapability.DIRECTORY, "Use native label without contact enrichment")), "Test native fallback");
        var feature = definition("cap_optional", requirement);
        var schema = FeatureDefinitions.schema(List.of(feature));
        var config = new HashMap<String, Object>(schema.defaults()); config.put(feature.enabled().id(), true);
        var installs = new AtomicInteger(); var cleanupFails = new AtomicBoolean();
        var contextRef = new AtomicReference<FeatureContext>();
        try (var services = new FeatureContextChecks.Services();
             var registry = new FeatureRegistry(schema, services, "com.tencent.mm", failure -> { })) {
            registry.register(feature, context -> {
                installs.incrementAndGet(); contextRef.set(context);
                context.own(() -> { if (cleanupFails.get()) throw new IllegalStateException("Injected cleanup failure"); });
            });
            registry.apply(config, env(HostCapability.LEGACY_CONTRACTS));
            check(registry.states().get(feature.id()).equals("PARTIAL"), "optional missing reports partial only once installed");
            check(registry.featureStatuses().get(feature.id()).missingOptional().get(HostCapability.DIRECTORY).contains("native"), "degradation semantics retained");
            registry.apply(config, env(HostCapability.LEGACY_CONTRACTS, HostCapability.DEX));
            check(installs.get() == 1, "unrelated capability change does not reinstall");
            registry.apply(config, env(HostCapability.LEGACY_CONTRACTS, HostCapability.DIRECTORY));
            check(installs.get() == 2 && registry.states().get(feature.id()).equals("ENABLED"), "optional restoration creates matching generation");
            cleanupFails.set(true); registry.apply(config, env());
            check(registry.states().get(feature.id()).equals("FAILED") && services.handles.used() == 1, "cleanup debt overrides unsupported and stays charged");
            check(registry.featureStatuses().get(feature.id()).availability() == FeatureStatus.Availability.INSTALL_FAILED, "failure state explicit");
            cleanupFails.set(false); registry.apply(config, env());
            check(registry.states().get(feature.id()).equals("UNSUPPORTED") && services.handles.used() == 0, "cleanup retry reveals unsupported");
            registry.apply(config, env(HostCapability.LEGACY_CONTRACTS));
            contextRef.get().requestReinstallation();
            check(registry.featureStatuses().get(feature.id()).availability() == FeatureStatus.Availability.INSTALL_FAILED,
                    "asynchronous invalidation cannot remain available/partial");
        }
    }
    private static void readinessAndCompatibility() {
        var feature = definition("cap_wait", required(HostCapability.DIRECTORY));
        var undeclared = definition("cap_old", FeatureRequirements.UNDECLARED);
        var schema = FeatureDefinitions.schema(List.of(feature, undeclared));
        var config = new HashMap<String, Object>(schema.defaults());
        config.put(feature.enabled().id(), true); config.put(undeclared.enabled().id(), true);
        var ready = new AtomicBoolean(); var broken = new AtomicBoolean(); var oldInstalls = new AtomicInteger();
        try (var services = new FeatureContextChecks.Services();
             var registry = new FeatureRegistry(schema, services, "com.tencent.mm", failure -> { })) {
            registry.register(feature, context -> {
                if (broken.get()) throw new ReflectiveOperationException("Missing target");
                if (!ready.get()) throw new HostNotReadyException();
            });
            registry.register(undeclared, context -> {
                check(context.requireHostCapability(HostCapability.GAME_EMOJI_SEND) == HostProfile.V8078_3180, "old long fixtures have explicit legacy profile");
                oldInstalls.incrementAndGet();
            });
            registry.apply(config, env(HostCapability.DIRECTORY));
            check(registry.states().get(feature.id()).equals("WAITING") && registry.waitingForHost(), "readiness preserved");
            check(registry.states().get(undeclared.id()).equals("UNSUPPORTED") && oldInstalls.get() == 0, "production refuses undeclared requirements");
            broken.set(true); registry.apply(config, env(HostCapability.DIRECTORY));
            check(registry.states().get(feature.id()).equals("FAILED") && !registry.waitingForHost(), "reflection failure is install_failed, never waiting");
            ready.set(true); broken.set(false); registry.apply(config, 123L);
            check(registry.states().values().stream().allMatch("ENABLED"::equals) && oldInstalls.get() == 1, "legacy long behavior preserved");
            registry.apply(config, 999L);
            check(registry.states().values().stream().allMatch("UNSUPPORTED"::equals), "legacy long still gates its historical version");
        }
        boolean rejected = false;
        try { CapabilityRequirement.optional(HostCapability.DIRECTORY, " "); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "optional must have semantics");
        rejected = false;
        try { new FeatureRequirements(List.of(CapabilityRequirement.required(HostCapability.DEX),
                CapabilityRequirement.optional(HostCapability.DEX, "native fallback")), "test"); }
        catch (IllegalArgumentException expected) { rejected = true; }
        check(rejected, "same contract cannot be both required and optional");
    }
    private static void productionDeclarations() {
        check(FeatureDefinitions.all().size() == 69, "current inventory count");
        for (var feature : FeatureDefinitions.all()) {
            check(feature.requirements().declared(), "explicit requirement: " + feature.id());
            boolean migrated = Set.of("home_capsule_list", "disable_hot_update", "fake_voice_duration",
                    "fake_scan_camera", "dpi_adjust", "me_entry_visibility", "input_hint", "edit_message",
                    "message_bubble", "home_text_color", "message_text_color", "chat_time_style",
                    "floating_group_statistics", "floating_chat_header", "floating_chat_footer",
                    "sns_anti_recall", "sns_card", "quick_terminate", "quick_settings", "game_emoji_result",
                    "red_packet_details", "custom_balance", "remove_restrictions", "new_group_mute",
                    "group_member_history", "group_nickname_width", "group_rename_monitor",
                    "group_leave_monitor", "profile_extension", "message_details", "auto_cache",
                    "auto_original_image", "monet_color", "voice_to_text", "four_page_immersive",
                    "floating_home_bar", "home_side_panel", "home_extension", "round_avatar",
                    "custom_friend_avatar", "half_screen_album", "auto_merge", "auto_view_original",
                    "custom_notification", "pinned_groups", "chat_toolbar", "voice_preview", "voice_panel",
                    "voice_playback_takeover", "multi_voice_forward", "multi_voice_merge",
                    "friend_direct", "member_title", "sns_fake_like", "sns_fake_comment", "sns_fake_forward",
                    "real_name_tail", "conversation_analysis", "message_forward", "swipe_quote", "quote_xiaowei",
                    "anti_recall", "mention_extension", "script_plugins",
                    "message_menu_grid", "quick_read", "auto_redpacket", "auto_transfer", "secure_message").contains(feature.id());
            boolean requiresLegacy = feature.requirements().contracts().stream().anyMatch(requirement -> requirement.required()
                    && requirement.capability() == HostCapability.LEGACY_CONTRACTS);
            check(requiresLegacy != migrated, "reviewed adapter boundary: " + feature.id());
        }
        for (String id : List.of("game_emoji_result", "mention_extension")) {
            var feature = FeatureDefinitions.all().stream().filter(candidate -> candidate.id().equals(id)).findFirst().orElseThrow();
            check(feature.requirements().contracts().stream().anyMatch(requirement -> requirement.capability() == HostCapability.GAME_EMOJI_SEND), "both shared game consumers declared");
            check(feature.requirements().contracts().stream().anyMatch(requirement -> requirement.capability() == HostCapability.DEX), "game fallback dependency declared");
        }
        var homebar = FeatureDefinitions.all().stream().filter(candidate -> candidate.id().equals("floating_home_bar")).findFirst().orElseThrow();
        check(homebar.requirements().contracts().stream().anyMatch(requirement -> requirement.capability() == HostCapability.HOME_BAR_RENDER), "render service traced");
        for (var entry : Map.of(
                "auto_original_image", Set.of(HostCapability.AUTO_ORIGINAL_IMAGE),
                "fake_voice_duration", Set.of(HostCapability.DEX, HostCapability.FAKE_VOICE_DURATION),
                "fake_scan_camera", Set.of(HostCapability.DEX, HostCapability.FAKE_SCAN_CAMERA),
                "disable_hot_update", Set.of(HostCapability.DEX, HostCapability.DISABLE_HOT_UPDATE),
                "quick_terminate", Set.of(HostCapability.QUICK_TERMINATE_MENU),
                "quick_settings", Set.of(HostCapability.QUICK_TERMINATE_MENU, HostCapability.SETTINGS_ENTRY),
                "auto_cache", Set.of(HostCapability.DIRECTORY, HostCapability.AUTO_CACHE),
                "auto_redpacket", Set.of(HostCapability.DIRECTORY, HostCapability.PAYMENT_AUTO_REDPACKET),
                "auto_transfer", Set.of(HostCapability.DIRECTORY, HostCapability.PAYMENT_AUTO_TRANSFER),
                "voice_to_text", Set.of(HostCapability.DIRECTORY, HostCapability.VOICE_TO_TEXT)).entrySet()) {
            var feature = FeatureDefinitions.all().stream().filter(candidate -> candidate.id().equals(entry.getKey())).findFirst().orElseThrow();
            check(feature.requirements().contracts().stream().filter(CapabilityRequirement::required)
                    .map(CapabilityRequirement::capability).collect(java.util.stream.Collectors.toSet()).equals(entry.getValue()),
                    "precise migrated capability set: " + entry.getKey());
        }
        var quote = FeatureDefinitions.all().stream()
                .filter(feature -> feature.id().equals(QuoteXiaoweiSettings.ID)).findFirst().orElseThrow();
        check(quote.versions().equals(Set.of(3220L)) && quote.processes().equals(Set.of("com.tencent.mm")),
                "quote's historical version entry and process are exact");
        check(quote.requirements().contracts().stream().filter(CapabilityRequirement::required)
                        .map(CapabilityRequirement::capability).collect(java.util.stream.Collectors.toSet())
                        .equals(Set.of(HostCapability.DIRECTORY, HostCapability.QUOTE_XIAOWEI)),
                "quote requires its independent 3220 contract and directory");
    }
    private static void productionAdmissionMatrix() {
        var definitions = FeatureDefinitions.all();
        var schema = FeatureDefinitions.schema(definitions);
        var config = new HashMap<String, Object>(schema.defaults());
        definitions.forEach(feature -> config.put(feature.enabled().id(), true));
        var installs = new HashMap<String, Integer>();
        var all = new FeatureEnvironment(HostProfile.V8078_3180, Set.of(HostCapability.values()));
        try (var services = new FeatureContextChecks.Services();
             var registry = new FeatureRegistry(schema, services, "com.tencent.mm", failure -> { })) {
            definitions.forEach(feature -> registry.register(feature, context -> installs.merge(context.id(), 1, Integer::sum)));
            registry.apply(config, all);
            // This is a synthetic all-capabilities environment, not the 3180 production manifest.
            check(installs.size() == 69, "all supplied contracts admit every declaration");
            var v8080 = new FeatureEnvironment(HostProfile.V8080_3220, Set.of(HostCapability.DEX,
                    HostCapability.AUTO_ORIGINAL_IMAGE, HostCapability.FAKE_VOICE_DURATION,
                    HostCapability.DISABLE_HOT_UPDATE,
                    HostCapability.QUICK_TERMINATE_MENU));
            registry.apply(config, v8080);
            var admittedOn8080 = Set.of("auto_original_image", "fake_voice_duration",
                    "disable_hot_update", "quick_terminate");
            for (var feature : definitions) {
                boolean supported = admittedOn8080.contains(feature.id());
                check(registry.states().get(feature.id()).equals(supported ? "ENABLED" : "UNSUPPORTED"),
                        "synthetic 8.0.80 capability subset admits only its declared consumers: " + feature.id());
                check(installs.get(feature.id()) == 1 + (supported ? 1 : 0),
                        "8.0.80 transitions only reviewed consumers: " + feature.id());
            }
            registry.apply(config, all);
            for (var feature : definitions)
                check(installs.get(feature.id()) == 1 + (admittedOn8080.contains(feature.id()) ? 2 : 1),
                        "legacy profile restoration remains isolated: " + feature.id());
            for (HostCapability missing : HostCapability.values()) {
                var remaining = EnumSet.allOf(HostCapability.class); remaining.remove(missing);
                var before = Map.copyOf(installs);
                registry.apply(config, new FeatureEnvironment(HostProfile.V8078_3180, remaining));
                for (var feature : definitions) {
                    boolean depends = feature.requirements().contracts().stream().anyMatch(requirement ->
                            requirement.required() && requirement.capability() == missing);
                    var status = registry.featureStatuses().get(feature.id());
                    check(registry.states().get(feature.id()).equals(depends ? "UNSUPPORTED" : "ENABLED"),
                            missing + " only blocks its declared consumers: " + feature.id());
                    if (depends) check(status.missingRequired().equals(Set.of(missing)),
                            "required capability is reported exactly: " + missing + " / " + feature.id());
                    check(installs.get(feature.id()).equals(before.get(feature.id())), "removal never reopens healthy peers");
                }
                registry.apply(config, all);
                for (var feature : definitions) {
                    boolean depends = feature.requirements().contracts().stream().anyMatch(requirement ->
                            requirement.required() && requirement.capability() == missing);
                    check(installs.get(feature.id()) == before.get(feature.id()) + (depends ? 1 : 0),
                            "restoration only reopens consumers: " + feature.id());
                }
            }
        }
    }
    public static void main(String[] args) {
        admissionAndIsolation(); optionalAndFailure(); readinessAndCompatibility(); productionDeclarations(); productionAdmissionMatrix();
        System.out.println("PASS verified/unknown capability admission; required owner isolation; optional semantics and generation changes; readiness and install/cleanup failure; legacy fixture compatibility; 69 declarations including independent quote and secure-message contracts. JVM fixture only, no ART/device acceptance");
    }
}
