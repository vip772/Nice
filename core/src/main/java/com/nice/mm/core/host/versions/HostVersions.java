package com.nice.mm.core.host.versions;

import java.util.Set;

/** Historical adapter metadata. Numeric equality never authorizes production host admission. */
public final class HostVersions {
    private static final long LEGACY_VERSION = 3180L;
    public static final Set<Long> LEGACY_VERSIONS = Set.of(LEGACY_VERSION);
    private HostVersions() { }
    public static long legacyVersion() { return LEGACY_VERSION; }
    public static boolean exactVersion(long version) { return version == LEGACY_VERSION; }
    /** Only retained inside legacy host adapters; runtime admission requires verified build evidence. */
    public static void requireLegacyVersion(long version) {
        if (!exactVersion(version)) throw new IllegalArgumentException("Unsupported legacy host adapter");
    }
}
