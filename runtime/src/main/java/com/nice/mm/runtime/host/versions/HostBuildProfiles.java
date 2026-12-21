package com.nice.mm.runtime.host.versions;

import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostProfile;

/** Dispatch to exact build inventories; a display version or code alone never admits a host. */
public final class HostBuildProfiles {
    private HostBuildProfiles() { }

    public static HostProfile select(HostBuildInfo build) {
        HostProfile selected = com.nice.mm.runtime.host.versions.v8078.HostBuildEvidence.select(build);
        if (selected.recognized()) return selected;
        return com.nice.mm.runtime.host.versions.v8080.HostBuildEvidence.select(build);
    }

    /** Compare the already-read metadata only. Never use this diagnostic as admission. */
    public static String inventoryResult(HostBuildInfo build, HostProfile selected) {
        if (selected.recognized()) return "match";
        if (build.versionCode() != 3220) return "unclassified";
        String mismatch = com.nice.mm.runtime.host.versions.v8080.HostBuildEvidence.inventoryMismatch(build);
        return mismatch == null ? "match" : mismatch;
    }
}
