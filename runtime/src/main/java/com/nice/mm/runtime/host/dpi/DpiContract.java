package com.nice.mm.runtime.host.dpi;

import com.nice.mm.core.host.HostProfile;

/** Build-specific owners resolved before installing any density target. */
record DpiContract(String density, String resources, String capsule, String appbrandResources,
                   String windowMetrics, String alternateWindow, String pinus, String channel,
                   String dimension, String svg, String svgRenderer) {
    static DpiContract forProfile(HostProfile profile) {
        return switch (profile) {
            case V8078_3180 -> new DpiContract("le5.f", "le5.j", "xc1.f",
                    "com.tencent.mm.plugin.appbrand.ui.w9", "D", "af.g", "n76.l", "n76.k",
                    "ke5.a", "th5.a", "uh5.b");
            case V8080_3220 -> new DpiContract("bf5.f", "bf5.j", "sd1.f",
                    "com.tencent.mm.plugin.appbrand.ui.y9", "C", "df.g", "a96.l", "a96.k",
                    "af5.a", "ji5.a", "ki5.b");
            default -> throw new IllegalArgumentException("Unsupported DPI host profile");
        };
    }
}
