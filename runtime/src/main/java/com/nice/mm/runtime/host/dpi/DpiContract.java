package com.nice.mm.runtime.host.dpi;

import com.nice.mm.core.host.HostProfile;

/** Build-specific owners resolved before installing any density target. */
record DpiContract(String density, String resources, String capsule, String appbrandResources,
                   String windowMetrics, String alternateWindow, String pinus, String channel,
                   String dimension, String svg, String svgRenderer,
                   String preferenceBind, int preferenceLayout, int preferenceRoot,
                   int contentId, int iconContentId, String iconHeight, String iconOverride) {
    static DpiContract forProfile(HostProfile profile) {
        return switch (profile) {
            case V8078_3180 -> new DpiContract("le5.f", "le5.j", "xc1.f",
                    "com.tencent.mm.plugin.appbrand.ui.w9", "D", "af.g", "n76.l", "n76.k",
                    "ke5.a", "th5.a", "uh5.b", "t", 0x7f0e15ac, 0x7f0a5ba2,
                    0x7f0a1633, 0x7f0a49b5, "X1", "W1");
            case V8080_3220 -> new DpiContract("bf5.f", "bf5.j", "sd1.f",
                    "com.tencent.mm.plugin.appbrand.ui.y9", "C", "df.g", "a96.l", "a96.k",
                    "af5.a", "ji5.a", "ki5.b", "q", 0x7f0e1594, 0x7f0a5a77,
                    0x7f0a164d, 0x7f0a48fe, "Y1", "X1");
            default -> throw new IllegalArgumentException("Unsupported DPI host profile");
        };
    }
}
