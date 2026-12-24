package com.nice.mm.core.host.versions;

import com.nice.mm.core.host.HostProfile;
import java.util.regex.Pattern;

/** Base release selection is independent of the numeric-only ABI dispatch in HostVersions. */
public final class HostFamilies {
    private HostFamilies() { }

    // Match the whole release name, never a prefix such as 8.0.780 or 8.0.800.
    private static final Pattern RELEASE = Pattern.compile(
            "8[.]0[.](78|80)(?:[.+_-][0-9A-Za-z]+(?:[.+_-][0-9A-Za-z]+)*| *[(](?:0[xX])?[0-9a-fA-F]+[)])?");

    /** ABI family only. Actual package code, sources and loader identity are kept separately. */
    public static HostProfile select(String packageName, long code, String name) {
        if (!"com.tencent.mm".equals(packageName) || code <= 0) return HostProfile.UNKNOWN;
        var release = RELEASE.matcher(name);
        if (!release.matches()) return HostProfile.UNKNOWN;
        HostProfile profile = release.group(1).equals("78") ? HostProfile.V8078_3180 : HostProfile.V8080_3220;
        // Do not reinterpret a known code as the opposite ABI.
        if ((code == HostProfile.V8078_3180.versionCode() || code == HostProfile.V8080_3220.versionCode())
                && code != profile.versionCode()) return HostProfile.UNKNOWN;
        return profile;
    }

}
