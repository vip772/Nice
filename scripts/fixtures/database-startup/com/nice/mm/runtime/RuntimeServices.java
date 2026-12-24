package com.nice.mm.runtime;

import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import java.lang.reflect.Executable;
import java.util.function.Consumer;

/** Service boundary double; capability state machines and resource budgets are production classes. */
public final class RuntimeServices implements FeatureResources, AutoCloseable {
    public static final CapabilityKey<HostDirectory> DIRECTORY = new CapabilityKey<>("directory", HostDirectory.class);
    public static final CapabilityKey<Faulty> DIRTY = new CapabilityKey<>("dirty", Faulty.class);
    public final HostCapabilities capabilities = new HostCapabilities(4, 4);
    public final ResourceBudget owned = new ResourceBudget(32, 16, 4);
    public int openedDirectories, dirtyOpens, dirtyCloses;
    public volatile boolean blockDirtyCleanup;
    private Runnable recovery = () -> {};

    public RuntimeServices(io.github.libxposed.api.XposedInterface api, Consumer<Throwable> errors) {
        capabilities.register(DIRECTORY, () -> {
            openedDirectories++;
            return new HostDirectory(getClass().getClassLoader());
        });
        capabilities.register(DIRTY, () -> { dirtyOpens++; return new Faulty(); });
    }
    public final class Faulty implements AutoCloseable {
        public void close() {
            dirtyCloses++;
            if (blockDirtyCleanup) throw new IllegalStateException("cleanup fixture");
        }
    }
    private HostProfile profile = HostProfile.UNKNOWN;
    public void initializeHost(android.app.Application application) { profile = application.profile; }
    HostCapability missingCapability;
    public FeatureEnvironment hostEnvironment() {
        var published = HostCapabilityManifest.environment(profile);
        if (missingCapability == null) return published;
        var available = new java.util.HashSet<>(published.capabilities());
        available.remove(missingCapability);
        return new FeatureEnvironment(profile, available);
    }
    public boolean rebindHost() { return false; }
    public boolean hostCurrent() { return profile.recognized(); }
    public long hostVersion() { return profile.versionCode(); }
    public void setRecovery(Runnable action) { recovery = action; }
    public void requestReinstallation(String feature) { recovery.run(); }
    public <T extends AutoCloseable> CapabilityLease<T> capability(CapabilityKey<T> key, String feature) throws Exception {
        return capabilities.acquire(key);
    }
    public AutoCloseable own(String feature, AutoCloseable handle) {
        var permit = owned.reserve(feature, 1);
        return new AutoCloseable() {
            boolean closed;
            public synchronized void close() throws Exception {
                if (closed) return;
                handle.close();
                permit.close();
                closed = true;
            }
        };
    }
    public TaskOwner tasks(String feature, Consumer<Throwable> errors) { throw new AssertionError("business task outside fixture"); }
    public <K,V> BudgetCache<K,V> cache(String feature) { throw new AssertionError("business cache outside fixture"); }
    public AutoCloseable observe(Executable target, String feature, Consumer<Executable> callback) { throw new AssertionError("hook outside fixture"); }
    public void close() { capabilities.close(); }
}
