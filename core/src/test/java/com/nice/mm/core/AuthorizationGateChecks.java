package com.nice.mm.core;

import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/** Runtime-only authorization denies installation and permits recovery without IPC in callbacks. */
public final class AuthorizationGateChecks {
    private static int assertions;
    private static void check(boolean value, String message) { assertions++; if (!value) throw new AssertionError(message); }
    public static void main(String[] args) {
        var enabled = new SettingKey<>("auth_fixture.enabled", "auth_fixture", Boolean.class, false, 1, BackupPolicy.INCLUDE, value -> true);
        var definition = new FeatureDefinition("auth_fixture", "auth_fixture", "test", "auth_fixture", enabled, List.of(enabled), Set.of("com.tencent.mm"), Set.of(3180L), 2, new FeatureBudget(0,0,0,0,0,0,0,0,0,0));
        var schema = FeatureDefinitions.schema(List.of(definition));
        var config = new HashMap<String,Object>(schema.defaults()); config.put(enabled.id(), true);
        var allowed = new AtomicBoolean(false); var installed = new AtomicInteger();
        try (var resources = new FeatureContextChecks.Services(); var registry = new FeatureRegistry(schema, resources, "com.tencent.mm", failure -> { throw new AssertionError(failure); })) {
            registry.setAuthorization(allowed::get);
            registry.register(definition, context -> installed.incrementAndGet());
            registry.apply(config, 3180L);
            check(installed.get() == 0 && registry.states().get(definition.id()).equals("DISABLED"), "unauthorized initial apply denies");
            allowed.set(true); registry.apply(config, 3180L);
            check(installed.get() == 1 && registry.states().get(definition.id()).equals("ENABLED"), "authorized apply installs");
            allowed.set(false);
            check(!registry.authorized(), "runtime gate changes synchronously");
            registry.apply(config, 3180L);
            check(installed.get() == 1 && registry.states().get(definition.id()).equals("DISABLED"), "revoked apply closes generation and denies reinstall");
            allowed.set(true); registry.apply(config, 3180L);
            check(installed.get() == 2 && registry.states().get(definition.id()).equals("ENABLED"), "valid restoration reinstalls");
        }
        verifyTurnAuthorization();
        verifyRevocationDuringInstall(definition, schema, config);
        var dpi = new DpiProcessConfiguration();
        var defaults = new TreeMap<String, Object>(FeatureDefinitions.schema(FeatureDefinitions.all()).defaults());
        // Failed authorization must not call latch(defaults); the first successful snapshot owns process settings.
        defaults.put(DpiSettings.ENABLED.id(), true);
        defaults.put(DpiSettings.DPI.id(), 520);
        dpi.latch(defaults);
        defaults.put(DpiSettings.ENABLED.id(), false);
        defaults.put(DpiSettings.DPI.id(), 400);
        dpi.latch(defaults);
        check(Boolean.TRUE.equals(defaults.get(DpiSettings.ENABLED.id())) && defaults.get(DpiSettings.DPI.id()).equals(520),
                "first authorized child snapshot remains latched after later refresh");
        System.out.println("PASS runtime authorization gate and child restoration latch: " + assertions + " assertions");
    }

    private static void verifyTurnAuthorization() {
        var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(QuoteXiaoweiSettings.ID))
                .findFirst().orElseThrow();
        var schema = FeatureDefinitions.schema(List.of(definition));
        var config = new HashMap<>(schema.defaults());
        config.put(QuoteXiaoweiSettings.ENABLED.id(), true);
        var allowed = new AtomicBoolean();
        var calls = new AtomicInteger();
        var parents = new ArrayList<FeatureContext>();
        var turns = new ArrayList<FeatureContext>();
        try (var resources = new FeatureContextChecks.Services();
             var registry = new FeatureRegistry(schema, resources, "com.tencent.mm", failure -> { throw new AssertionError(failure); })) {
            registry.setAuthorization(allowed::get);
            registry.register(definition, parent -> {
                parents.add(parent);
                parent.quoteXiaoweiTurns(turns::add);
            });
            for (int i = 0; i < 20; i++) {
                allowed.set(true);
                registry.apply(config, 3220L);
                var parent = parents.get(i);
                var turn = turns.get(i);
                check(parent.isActive() && turn.isActive(), "parent and turn installed");
                if (i > 0) check(!turns.get(i - 1).isActive(), "old turn stays closed after renewal");
                Runnable callback = turn.guard(calls::incrementAndGet);
                callback.run();
                allowed.set(false);
                check(!parent.isActive() && !turn.isActive(), "turn must inherit revocation before cleanup");
                callback.run();
                check(calls.get() == i + 1, "revoked callback must not run");
                registry.apply(config, 3220L);
                check(!registry.needsRecovery() && resources.handles.used() == 0, "release on revocation");
            }
        }
    }

    private static void verifyRevocationDuringInstall(FeatureDefinition definition, ConfigSchema schema,
                                                       Map<String, Object> config) {
        var allowed = new AtomicBoolean(true);
        var closed = new AtomicInteger();
        try (var resources = new FeatureContextChecks.Services();
             var registry = new FeatureRegistry(schema, resources, "com.tencent.mm", failure -> { throw new AssertionError(failure); })) {
            registry.setAuthorization(allowed::get);
            registry.register(definition, context -> {
                context.own(closed::incrementAndGet);
                allowed.set(false);
            });
            registry.apply(config, 3180L);
            check(closed.get() == 1 && resources.handles.used() == 0, "revoke during installation releases handles");
            check("DISABLED".equals(registry.states().get(definition.id())), "revoked install cannot publish active");
        }
    }
}
