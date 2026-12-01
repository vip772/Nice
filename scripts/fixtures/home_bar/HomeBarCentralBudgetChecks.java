package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.feature.FeatureBudget;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.core.host.CapabilityLease;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.lifecycle.DeferredCleanup;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.homebar.HomeBarRenderResources;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Field;
import java.lang.reflect.Proxy;
import java.util.concurrent.RejectedExecutionException;

/** Production RuntimeServices.initializeHost, capability ownership and central graphics partitions. */
public final class HomeBarCentralBudgetChecks {
    private static final String OWNER = FloatingHomeBarSettings.ID;
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    private static Object field(Object receiver, String name) throws Exception {
        Field field = receiver.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(receiver);
    }
    private static long used(RuntimeServices services, String name) throws Exception {
        return ((ResourceBudget) field(services, name)).used(OWNER);
    }
    private static XposedInterface api() {
        return (XposedInterface) Proxy.newProxyInstance(XposedInterface.class.getClassLoader(),
                new Class<?>[] {XposedInterface.class}, (self, method, args) -> {
                    throw new AssertionError("No native Hook required for central graphics: " + method.getName());
                });
    }

    public static void main(String[] args) throws Exception {
        var errors = new java.util.ArrayList<Throwable>();
        RuntimeServices services = new RuntimeServices(api(), errors::add);
        services.initializeHost(new Application());
        var capabilities = (HostCapabilities) field(services, "capabilities");
        check(capabilities.state(HostDomains.HOME_BAR_RENDER) == HostCapabilities.State.IDLE,
                "initializeHost really registers the lazy central render domain");
        FeatureBudget budget = FeatureDefinitions.all().stream().filter(definition -> definition.id().equals(OWNER))
                .findFirst().orElseThrow().budget();
        check(budget.cacheBytes() > 0 && budget.cacheEntries() > 1, "real declared render budget available");
        CapabilityLease<HomeBarRenderResources> lease = services.capability(HostDomains.HOME_BAR_RENDER, OWNER);
        HomeBarRenderResources render = lease.get();
        check(used(services, "capabilityLeases") == 1, "central capability consumes declared lease before use");
        AutoCloseable graphics = render.reserve(budget.cacheBytes());
        check(used(services, "cacheBytes") == budget.cacheBytes() && used(services, "cacheEntries") == 1,
                "actual renderer reservation reaches exactly its declared central byte partition");
        try {
            render.reserve(1);
            throw new AssertionError("central byte partition exceeded");
        } catch (RejectedExecutionException expected) { }
        check(used(services, "cacheBytes") == budget.cacheBytes() && used(services, "cacheEntries") == 1,
                "refused byte allocation returns central entry permit");
        ResourceScope scope = new ResourceScope(1, errors::add, true);
        check(scope.own(lease), "scope owns the actual RuntimeServices capability wrapper");
        scope.close();
        check(errors.isEmpty(), "normal pending domain cleanup produces no error report");
        DeferredCleanup deferred = (DeferredCleanup) (Object) lease;
        check(!deferred.cleanupComplete() && scope.size() == 1
                        && capabilities.state(HostDomains.HOME_BAR_RENDER) == HostCapabilities.State.CLOSING,
                "deferred final domain disposal retains scope ownership and CLOSING state");
        check(used(services, "capabilityLeases") == 1 && used(services, "cacheBytes") == budget.cacheBytes()
                        && used(services, "cacheEntries") == 1,
                "deferred final domain disposal keeps both graphics and capability charged");
        try {
            services.capability(HostDomains.HOME_BAR_RENDER, OWNER);
            throw new AssertionError("new render generation admitted before pending cleanup");
        } catch (RejectedExecutionException expected) { }
        check(used(services, "capabilityLeases") == 1, "refused replacement lease returns its pre-reserved central permit");
        try {
            lease.get();
            throw new AssertionError("closing capability remains readable");
        } catch (RejectedExecutionException expected) { }
        try {
            render.reserve(1);
            throw new AssertionError("closing renderer still accepts graphics");
        } catch (RejectedExecutionException expected) { }
        scope.close();
        check(errors.isEmpty() && scope.size() == 1 && !deferred.cleanupComplete()
                        && used(services, "capabilityLeases") == 1,
                "retry while graphics remain keeps the wrapper charged without errors");
        graphics.close();
        scope.close(); scope.close();
        check(deferred.cleanupComplete() && scope.size() == 0 && errors.isEmpty()
                        && capabilities.state(HostDomains.HOME_BAR_RENDER) == HostCapabilities.State.IDLE
                        && used(services, "cacheBytes") == 0 && used(services, "cacheEntries") == 0
                        && used(services, "capabilityLeases") == 0,
                "actual cleanup retry returns all central charges and returns the domain to IDLE");
        for (int round = 0; round < 20; round++) {
            CapabilityLease<HomeBarRenderResources> next = services.capability(HostDomains.HOME_BAR_RENDER, OWNER);
            AutoCloseable icon = next.get().reserve(4);
            icon.close(); next.close();
        }
        check(used(services, "cacheBytes") == 0 && used(services, "cacheEntries") == 0
                && used(services, "capabilityLeases") == 0, "20 real capability reopenings leave zero charge");
        services.close();
        check(errors.isEmpty(), "normal deferred disposal and 20 reopenings emit no runtime errors");
        System.out.println("PASS real RuntimeServices central render domain: lazy registration, exact declared "
                + budget.cacheBytes() + "-byte partition, rejected byte/lease rollback, silent deferred disposal retains "
                + "graphics+capability charge, cleanup/reopen20 returns zero");
    }

    private HomeBarCentralBudgetChecks() { }
}
