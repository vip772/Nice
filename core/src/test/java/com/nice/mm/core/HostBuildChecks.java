package com.nice.mm.core;

import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.DexQuery;
import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.versions.HostVersions;
import java.util.List;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/** Production cache behavior with explicit source inventories and a mutable current-host double. */
@SuppressWarnings("try")
public final class HostBuildChecks {
    private static final ClassLoader LOADER = HostBuildChecks.class.getClassLoader();
    private static final String DESCRIPTOR = "Lcom/nice/mm/core/HostBuildChecks;->target()V";
    private static final DexQuery QUERY = DexQuery.exactMethods("host_build.target", 1, List.of("anchor"), "void");
    private static final HostIdentity.Source SOURCE = new HostIdentity.Source("base.apk", 10, 20);
    public static void target() { }
    private static void check(boolean condition) { if (!condition) throw new AssertionError(); }
    @FunctionalInterface private interface Action { void run() throws Exception; }
    private static void rejected(Action action) throws Exception {
        try { action.run(); }
        catch (RejectedExecutionException expected) { return; }
        throw new AssertionError("Stale host result escaped");
    }
    private static HostBuildInfo build(long version, long update, long crc) {
        return new HostBuildInfo("com.tencent.mm", version, "8.0.78", update,
                List.of(new HostBuildInfo.SourceInventory(SOURCE,
                        List.of(new HostBuildInfo.DexEntry("classes.dex", 5, crc)), 1)), true);
    }
    private static HostIdentity identity(HostBuildInfo build, ClassLoader loader, Object element) {
        return new HostIdentity(build, "com.tencent.mm", loader,
                List.of(new HostIdentity.LoaderSource(loader, element, SOURCE)), HostProfile.UNKNOWN);
    }
    private static DexLocator locator(HostIdentity expected, AtomicReference<HostIdentity> current,
                                      AtomicInteger opens, List<String> descriptors, Runnable duringScan) {
        return new DexLocator(expected, source -> {
            opens.incrementAndGet();
            return new DexLocator.Backend() {
                @Override public List<String> methods(DexQuery ignored) {
                    duringScan.run();
                    return descriptors;
                }
                @Override public void close() { }
            };
        }, () -> { }, 4, () -> {
            if (!expected.sameRuntime(current.get())) throw new IllegalStateException("Host changed");
        });
    }
    public static void main(String[] args) throws Exception {
        Object element = new Object();
        HostIdentity original = identity(build(3180, 1, 100), LOADER, element);
        HostIdentity identical = identity(build(3180, 1, 100), LOADER, element);
        check(original.sameRuntime(identical));
        check(!original.sameRuntime(identity(build(3181, 1, 100), LOADER, element)));
        check(!original.sameRuntime(identity(build(3179, 1, 100), LOADER, element)));
        check(!original.sameRuntime(identity(build(3180, 2, 100), LOADER, element)));
        check(!original.sameRuntime(identity(build(3180, 1, 101), LOADER, element)));
        check(!original.sameRuntime(identity(build(3180, 1, 100), new ClassLoader(LOADER) { }, element)));
        check(!original.sameRuntime(identity(build(3180, 1, 100), LOADER, new Object())));
        check(!HostProfile.UNKNOWN.recognized());
        check(HostProfile.V8078_3180.recognized() && HostProfile.V8078_3180.versionCode() == 3180);
        check(!HostVersions.uses8080Adapter(HostProfile.V8078_3180.versionCode()));
        check(HostVersions.uses8080Adapter(HostProfile.V8080_3220.versionCode()));
        for (long unknown : List.of(-1L, 3181L, 3219L, 3221L, 3220L + (1L << 32))) {
            try {
                HostVersions.uses8080Adapter(unknown);
                throw new AssertionError("Unknown adapter code accepted");
            } catch (IllegalArgumentException expected) { /* No nearest-build fallback. */ }
        }
        check(!new HostIdentity("com.tencent.mm", "com.tencent.mm", 3180, 1, LOADER,
                List.of(SOURCE)).profile().recognized());
        var changed = identity(build(3180, 1, 101), LOADER, element);
        for (boolean empty : List.of(false, true)) {
            var current = new AtomicReference<>(original);
            var opens = new AtomicInteger();
            try (var dex = locator(original, current, opens, empty ? List.of() : List.of(DESCRIPTOR), () -> { })) {
                check(dex.findAll(QUERY).size() == (empty ? 0 : 1));
                check(dex.findAll(QUERY).size() == (empty ? 0 : 1) && opens.get() == 1);
                current.set(changed);
                rejected(() -> dex.findAll(QUERY));
                current.set(original);
                rejected(() -> dex.findAll(QUERY));
                check(opens.get() == 1);
            }
        }
        var current = new AtomicReference<>(original);
        var opens = new AtomicInteger();
        try (var dex = locator(original, current, opens, List.of(DESCRIPTOR), () -> { })) {
            check(dex.locate(QUERY, DESCRIPTOR).getName().equals("target") && opens.get() == 0);
            current.set(changed);
            rejected(() -> dex.locate(QUERY, DESCRIPTOR));
            check(opens.get() == 0);
        }
        current.set(original);
        try (var dex = locator(original, current, opens, List.of(DESCRIPTOR), () -> current.set(changed))) {
            rejected(() -> dex.findAll(QUERY));
            current.set(original);
            rejected(() -> dex.findAll(QUERY));
        }
        System.out.println("PASS: source/build/upgrade/downgrade/loader/element identity; stale fast path, positive/negative cache and in-flight scan rejected; invalidated locator stays closed");
    }
}
