package com.nice.mm.runtime.host.versions.v8078;

import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostProfile;

/** Evidence from the verified 8.0.78/3180 base APK; no DEX content is read or hashed. */
public final class HostBuildEvidence {
    private HostBuildEvidence() { }
    private static final long[][] DEX = {
            {8908972L, 0xfd41ecc5L}, {13123724L, 0xa5cd3980L}, {11059772L, 0x59c46d46L},
            {11879928L, 0x6b1f3234L}, {5879264L, 0xfb5417b7L}, {13786416L, 0x62199634L},
            {10798024L, 0xd4da88bfL}, {11449548L, 0x182f3155L}, {11762936L, 0x56bdd85dL},
            {10685420L, 0x761cf479L}, {11863292L, 0x289c607aL}, {12657288L, 0xda3216edL},
            {10910320L, 0xce43e8e0L}, {14338836L, 0xff9be9dcL}, {8892244L, 0xbea0bd3dL},
            {10784612L, 0xcc5bbe7dL}, {8050352L, 0x12dd0bceL}
    };
    public static HostProfile select(HostBuildInfo build) {
        if (!build.loaderSourcesVerified() || !"com.tencent.mm".equals(build.packageName())
                || build.versionCode() != 3180 || !"8.0.78".equals(build.versionName())
                || build.sources().size() != 1) return HostProfile.UNKNOWN;
        return matchesInventory(build.sources().get(0)) ? HostProfile.V8078_3180 : HostProfile.UNKNOWN;
    }
    public static boolean matchesInventory(HostBuildInfo.SourceInventory base) {
        if (base.source().size() != 280614450L || base.archiveEntries() != 15937
                || base.dexEntries().size() != DEX.length) return false;
        for (int i = 0; i < DEX.length; i++) {
            var entry = base.dexEntries().get(i);
            String name = i == 0 ? "classes.dex" : "classes" + (i + 1) + ".dex";
            if (!name.equals(entry.name()) || entry.size() != DEX[i][0] || entry.crc() != DEX[i][1])
                return false;
        }
        return true;
    }
}
