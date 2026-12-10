package com.nice.mm.core.feature;

import com.nice.mm.core.lifecycle.BudgetCache;
import com.nice.mm.core.lifecycle.TaskOwner;
import java.lang.reflect.Executable;
import java.util.function.Consumer;

/** Trusted runtime adapter. Business installers receive only FeatureContext. */
public interface FeatureResources {
    /** Trusted module package path supplied by the injection framework, never host package discovery. */
    default String moduleApkPath() { throw new UnsupportedOperationException("Module path unavailable"); }
    default <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
            com.nice.mm.core.host.CapabilityKey<T> key) throws Exception {
        throw new UnsupportedOperationException("Host capability unavailable");
    }
    default <T extends AutoCloseable> com.nice.mm.core.host.CapabilityLease<T> capability(
            com.nice.mm.core.host.CapabilityKey<T> key, String feature) throws Exception {
        return capability(key);
    }
    /** Production adapters validate complete declaration/binding before any installer runs. */
    default void validateDefinition(FeatureDefinition definition) { }
    /** Enqueue one control refresh; never reinstall synchronously from a business callback. */
    default void requestReinstallation(String feature) {
        throw new UnsupportedOperationException("Feature recovery unavailable");
    }
    TaskOwner tasks(String feature, Consumer<Throwable> errors);
    <K, V> BudgetCache<K, V> cache(String feature);
    AutoCloseable own(String feature, AutoCloseable handle) throws Exception;
    AutoCloseable observe(Executable method, String feature, Consumer<Executable> callback) throws Exception;
    default AutoCloseable after(java.lang.reflect.Executable method, String feature,
                                Consumer<FeatureInvocation> callback) throws Exception {
        throw new UnsupportedOperationException("Call observation unavailable");
    }
    default ScopedHook scoped(java.lang.reflect.Executable method, String feature) throws Exception {
        throw new UnsupportedOperationException("Scoped adapter unavailable");
    }
    /** Dynamic scripts never enter the platform's reviewed payment/database sharing adapters. */
    default AutoCloseable exclusiveModification(Executable method, String feature, FeatureInterceptor callback) throws Exception {
        return modify(method, feature, callback);
    }
    /** Individually releasable, internal-only committed roster observation. */
    default AutoCloseable plRoomCommitObservation(Executable method, String feature, FeatureInterceptor callback) throws Exception {
        throw new UnsupportedOperationException("PL room commit adapter unavailable");
    }
    /** Entry for the managed PL compatibility participant, not the general script hook surface. */
    default AutoCloseable plPlusMenuModification(Executable method, String feature, FeatureInterceptor callback) throws Exception {
        throw new UnsupportedOperationException("PL plus-menu adapter unavailable");
    }
    default AutoCloseable modify(Executable method, String feature, FeatureInterceptor callback) throws Exception {
        throw new UnsupportedOperationException("Modification adapter unavailable");
    }
}
