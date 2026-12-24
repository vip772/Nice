package com.nice.mm.runtime.host.versions;

import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.host.versions.HostFamilies;

/** A family selects an adapter, not a fixed DEX index or a verified set of business contracts. */
public final class HostBuildProfiles {
    private HostBuildProfiles() { }

    public static HostProfile select(HostBuildInfo build) {
        if (!build.loaderSourcesVerified() || build.sources().size() != 1) return HostProfile.UNKNOWN;
        var family = HostFamilies.select(build.packageName(), build.versionCode(), build.versionName());
        var base = build.sources().get(0);
        if (!family.recognized() || !validArchive(base)) return HostProfile.UNKNOWN;
        // Metadata cannot relabel the other known APK. An unknown inventory is not a mismatch.
        boolean opposite = family == HostProfile.V8078_3180
                ? com.nice.mm.runtime.host.versions.v8080.HostBuildEvidence.matchesInventory(base)
                : com.nice.mm.runtime.host.versions.v8078.HostBuildEvidence.matchesInventory(base);
        return opposite ? HostProfile.UNKNOWN : family;
    }

    public static boolean exact(HostBuildInfo build, HostProfile profile) {
        return switch (profile) {
            case V8078_3180 -> com.nice.mm.runtime.host.versions.v8078.HostBuildEvidence.select(build) == profile;
            case V8080_3220 -> com.nice.mm.runtime.host.versions.v8080.HostBuildEvidence.select(build) == profile;
            default -> false;
        };
    }

    public static boolean validArchive(HostBuildInfo.SourceInventory archive) {
        var dex = archive.dexEntries();
        if (archive.source().size() <= 0 || dex.isEmpty() || archive.archiveEntries() < dex.size()) return false;
        if (!"classes.dex".equals(dex.get(0).name())) return false;
        // Inventory is sorted by DEX ordinal. Reject duplicates, not a changed set of ordinals.
        for (int i = 0; i < dex.size(); i++) {
            var entry = dex.get(i);
            if (entry.size() == 0 || i > 0 && entry.name().equals(dex.get(i - 1).name())) return false;
        }
        return true;
    }
}
