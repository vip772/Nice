package com.nice.mm.runtime.host.versions.v8080;

import com.nice.mm.core.host.HostBuildInfo;
import com.nice.mm.core.host.HostProfile;

/** Exact ZIP/DEX inventory captured from the supplied WeChat 8.0.80 APK. */
public final class HostBuildEvidence {
    private HostBuildEvidence() { }
    private static final long[][] DEX = {
            {8835348L, 0x198f2b96L}, {13152960L, 0x370a3d42L}, {10808744L, 0xce33f33aL},
            {11384432L, 0x81768208L}, {6034032L, 0x1c069960L}, {13217992L, 0x55c04f69L},
            {10677640L, 0xee79725dL}, {11420472L, 0x2a2422a5L}, {13044016L, 0xd9a5a0c3L},
            {10745208L, 0x0e7a1a12L}, {12325700L, 0xd248d343L}, {11721608L, 0x6fecb52bL},
            {11496232L, 0xeff24026L}, {14645292L, 0xefa650b6L}, {10618024L, 0x299649f4L},
            {8604944L, 0x3c81e117L}, {8440912L, 0x9921f3afL}, {3989212L, 0x99aa8c67L}
    };

    public static HostProfile select(HostBuildInfo build) {
        if (!build.loaderSourcesVerified() || inventoryMismatch(build) != null) return HostProfile.UNKNOWN;
        return HostProfile.V8080_3220;
    }

    /** Also used by the entry diagnostic to distinguish an unreadable build from a rejected loader. */
    public static String inventoryMismatch(HostBuildInfo build) {
        if (!"com.tencent.mm".equals(build.packageName())) return "package";
        if (build.versionCode() != 3220) return "version_code";
        if (!"8.0.80".equals(build.versionName())) return "version_name";
        if (build.sources().size() != 1) return "source_count";
        var base = build.sources().get(0);
        if (base.source().size() != 286320088L) return "apk_size";
        if (base.archiveEntries() != 15664) return "zip_count";
        if (base.dexEntries().size() != DEX.length) return "dex_count";
        for (int i = 0; i < DEX.length; i++) {
            var entry = base.dexEntries().get(i);
            String name = i == 0 ? "classes.dex" : "classes" + (i + 1) + ".dex";
            if (!name.equals(entry.name())) return "dex_name_" + (i + 1);
            if (entry.size() != DEX[i][0]) return "dex_size_" + (i + 1);
            if (entry.crc() != DEX[i][1]) return "dex_crc_" + (i + 1);
        }
        return null;
    }
}
