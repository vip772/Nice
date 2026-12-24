package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.hotupdate.DisableHotUpdateFeature;
import fixture.DensityHooks;
import fixture.HostDex;
import java.io.File;
import java.lang.reflect.*;
import java.util.*;

/** Real RuntimeServices/Registry/adapter; reviewed identity, DEX and native Hook boundaries are doubles. */
public final class HotUpdate8080Checks {
    private static final String ID = DisableHotUpdateSettings.ID;
    private static int checks;
    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }
    private static Set<Method> targets() throws Exception {
        return Set.of(xf3.p.class.getMethod("c", com.tencent.mm.plugin.hp.util.TinkerSyncResponse.class),
                xf3.d0.class.getMethod("f", File.class),
                hw4.x.class.getMethod("a", String.class, com.tencent.mm.plugin.hp.util.TinkerSyncResponse.class),
                com.tencent.mm.hotpatch.LegacyTinkerCore.PatchService.class.getMethod("a", com.tencent.tinker.lib.service.PatchResult.class));
    }
    private static long used(RuntimeServices services, String name) throws Exception {
        Field field = RuntimeServices.class.getDeclaredField(name);
        field.setAccessible(true);
        return ((ResourceBudget) field.get(services)).used(ID);
    }
    private static final class Session implements AutoCloseable {
        final Application app = new Application();
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(DensityHooks.api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String,Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        Session() throws Exception { this(false); }
        Session(boolean missingLegacy) throws Exception {
            app.packages.info.versionCode = 3220;
            if (missingLegacy) app.hostLoader = new ClassLoader(app.hostLoader) {
                @Override protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
                    if (name.equals("com.tencent.mm.hotpatch.LegacyTinkerCore$PatchService")) throw new ClassNotFoundException(name);
                    return super.loadClass(name, resolve);
                }
            };
            services.initializeHost(app);
            check(services.hostEnvironment().supports(HostCapability.DISABLE_HOT_UPDATE), "real manifest grants reviewed 8080 hot-update contract");
            var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(ID)).findFirst().orElseThrow();
            registry.register(definition, context -> DisableHotUpdateFeature.install(context, app));
        }
        void enabled(boolean enabled) {
            values.put(DisableHotUpdateSettings.ENABLED.id(), enabled);
            registry.apply(values, services.hostEnvironment());
        }
        void released() throws Exception {
            check(DensityHooks.hooks.isEmpty(), "all native targets released");
            for (String resource : List.of("handles", "ownedHandles", "capabilityLeases"))
                check(used(services, resource) == 0, "no retained " + resource);
            check(HostDex.opened == HostDex.closed, "temporary scanner backends closed");
        }
        @Override public void close() throws Exception { registry.close(); services.close(); released(); }
    }
    private static void reset() {
        HostDex.reset(); HostDex.current = true;
        DensityHooks.install = DensityHooks.failAt = 0;
        DensityHooks.failUnhook = false;
    }
    private static void cycles() throws Throwable {
        reset();
        try (var session = new Session()) {
            session.enabled(false); session.released();
            for (int round = 0; round < 20; round++) {
                session.enabled(true);
                check("ENABLED".equals(session.registry.states().get(ID)), "8080 feature enabled");
                check(DensityHooks.hooks.keySet().equals(targets()), "all four exact targets and no others");
                check(used(session.services, "handles") == 5 && used(session.services, "capabilityLeases") == 1,
                        "four modifications plus one DEX lease charged");
                check(!HostDex.queries.contains("disable_hot_update.upgrade"), "legacy upgrade query never used");
                for (var entry : List.copyOf(DensityHooks.hooks.entrySet())) {
                    Method target = (Method) entry.getKey();
                    check(DensityHooks.invoke(entry.getValue(), target, null, new Object[target.getParameterCount()],
                            args -> { throw new AssertionError("patch body must be blocked"); }) == null, "void target blocked");
                }
                Method target = xf3.d0.class.getMethod("f", File.class);
                var late = DensityHooks.hooks.get(target);
                session.enabled(false); session.released();
                int[] calls = {0};
                DensityHooks.invoke(late, target, null, new Object[]{null}, args -> { calls[0]++; return null; });
                check(calls[0] == 1, "closed generation late callback proceeds exactly once");
            }
            check(session.errors.isEmpty(), "normal cycles have no errors");
        }
    }
    private static void missing() throws Exception {
        for (int missing = 1; missing <= 4; missing++) {
            reset(); HostDex.missing = missing;
            try (var session = new Session(missing == 4)) {
                session.enabled(true);
                check("FAILED".equals(session.registry.states().get(ID)), "missing required path " + missing + " refuses whole feature");
                check(!session.errors.isEmpty(), "failure reason reported");
                session.released();
            }
        }
    }
    private static void failureAndDebt() throws Exception {
        for (int position = 1; position <= 4; position++) {
            reset(); DensityHooks.failAt = position;
            try (var session = new Session()) {
                session.enabled(true);
                check("FAILED".equals(session.registry.states().get(ID)), "physical install failure " + position);
                session.released();
                DensityHooks.failAt = 0; session.enabled(true);
                check(DensityHooks.hooks.keySet().equals(targets()), "rollback permits a complete retry");
            }
        }
        reset();
        try (var session = new Session()) {
            session.enabled(true); DensityHooks.failUnhook = true; session.enabled(false);
            check("FAILED".equals(session.registry.states().get(ID)) && used(session.services, "handles") >= 4,
                    "unhook failure retains cleanup debt");
            int installs = DensityHooks.install; session.enabled(true);
            check(DensityHooks.install == installs, "debt prevents a replacement generation");
            DensityHooks.failUnhook = false; session.enabled(false); session.released();
        } finally { DensityHooks.failUnhook = false; }
    }
    private static void loaderChange() throws Throwable {
        reset();
        try (var session = new Session()) {
            session.enabled(true);
            var services = session.services;
            var target = xf3.d0.class.getMethod("f", File.class);
            var old = DensityHooks.hooks.get(target);
            session.app.hostElement = new Object();
            session.app.hostBuild++;
            check(!services.hostCurrent() && !services.hostEnvironment().profile().recognized(), "invalidate first");
            check(!services.rebindHost(), "a previous DEX lease prevents rebind");
            session.registry.close(); session.released();
            check(session.registry.fullyStopped(), "old sessions fully stopped");
            session.app.knownBuild = false;
            check(!services.rebindHost(), "unrecognised replacement refused");
            session.app.knownBuild = true;
            session.app.packages.info.versionCode = 3180;
            check(!services.rebindHost(), "cannot change ABI in a live process");
            session.app.packages.info.versionCode = 3220;
            check(services.rebindHost() && services.hostCurrent() && !services.rebindHost(), "one replacement");
            var env = services.hostEnvironment();
            check(env.capabilities().isEmpty() && env.canAttempt(HostCapability.SETTINGS_ENTRY), "family not proven");
            session.enabled(false);
            check(session.registry.featureStatuses().get(ID).availability() == FeatureStatus.Availability.UNVERIFIED,
                    "unused contract not published");
            HostDex.missing = 1;
            session.enabled(true);
            check("FAILED".equals(session.registry.states().get(ID)) && env.canAttempt(HostCapability.SETTINGS_ENTRY),
                    "missing contract fails only that owner");
            session.released();
            HostDex.missing = 0;
            session.enabled(true);
            check(DensityHooks.hooks.keySet().equals(targets()) && DensityHooks.hooks.get(target) != old,
                    "new generation resolves targets independently");
            int[] calls = {0};
            DensityHooks.invoke(old, target, null, new Object[]{null}, args -> { calls[0]++; return null; });
            check(calls[0] == 1, "retired callback passes through once after rebinding");
        }
    }
    public static void main(String[] args) throws Throwable {
        cycles(); missing(); failureAndDebt(); loaderChange();
        System.out.println("PASS 8080 hot-update exact four targets, 20 cycles, each missing path/install rollback, late callbacks, loader change and cleanup debt/retry: "
                + checks + " assertions; real RuntimeServices/Registry/adapter, explicit identity/DEX/native doubles, no ART/device acceptance");
    }
}
