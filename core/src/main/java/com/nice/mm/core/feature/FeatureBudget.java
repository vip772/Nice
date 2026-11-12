package com.nice.mm.core.feature;

/** Installation-time resource declaration; zero denies a capability instead of allocating it implicitly. */
public record FeatureBudget(int modifyingTargets, int handles, int ownedHandles, int observations,
                            int taskSlots, int cacheEntries, long cacheBytes, int capabilityLeases,
                            int afterTargets, int scopedTargets) {
    public static final FeatureBudget UNDECLARED = new FeatureBudget(0, 0, 0, 0, 0, 0, 0, 0, 0, 0);
    public FeatureBudget {
        if (modifyingTargets < 0 || handles < 0 || ownedHandles < 0 || observations < 0 || taskSlots < 0 ||
                cacheEntries < 0 || cacheBytes < 0 || capabilityLeases < 0 || afterTargets < 0 || scopedTargets < 0 ||
                (cacheEntries == 0) != (cacheBytes == 0) || modifyingTargets > handles || observations > handles || afterTargets > handles || scopedTargets > handles)
            throw new IllegalArgumentException("Invalid feature resource declaration");
    }
    public boolean declared() { return handles > 0; }
}
