package com.nice.mm.runtime.host.monet;

import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.runtime.host.monet.MonetColorPolicy.Use;

public final class MonetPolicyChecks {
    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
    public static void main(String[] args) {
        check(MonetColorPolicy.startupPage("com.tencent.mm.app.WeChatSplashActivity"), "splash must retain native presentation");
        check(MonetColorPolicy.startupPage("com.tencent.mm.splash.SplashFallbackActivity"), "fallback splash boundary");
        check(!MonetColorPolicy.startupPage("com.tencent.mm.ui.LauncherUI"), "home remains themed");
        int[] semantics = {0xffdb3028, 0xff123456, 0xffb00020, 0xfff59e0b, 0xff2468ac};
        for (boolean dark : new boolean[]{false, true}) {
            MonetPalette palette = MonetPalette.custom(0xff6750a4, dark);
            for (int flags = 0; flags < 16; flags++) {
                boolean surface = (flags & 1) != 0, accent = (flags & 2) != 0;
                boolean text = (flags & 4) != 0, bubble = (flags & 8) != 0;
                for (Use use : Use.values()) {
                    for (int semantic : semantics)
                        check(map(semantic, use, palette, surface, accent, text, bubble) == semantic,
                                "semantic content color mapped: " + use);
                    check(map(0x00ffffff, use, palette, surface, accent, text, bubble) == 0x00ffffff,
                            "transparent RGB became a fill");
                    int neutral = map(0x66808080, use, palette, surface, accent, text, bubble);
                    check((neutral >>> 24) == 0x66, "alpha changed");
                }
                for (int color : new int[]{0xfff8f8f8, 0xffececed, 0xff373738, 0xff101112}) {
                    int mapped = map(color, Use.BACKGROUND, palette, surface, accent, text, bubble);
                    check(surface || mapped == color, "background switch did not isolate surfaces");
                    if (surface) check(mapped != color, "ordinary neutral container missed: " + Integer.toHexString(color));
                }
                int tint = map(0xff808080, Use.ACCENT, palette, surface, accent, text, bubble);
                check(accent || tint == 0xff808080, "text switch enabled disabled accent tint");
                if (accent) check(tint == palette.color(Role.OUTLINE), "muted tint role mismatch");
                int link = map(0xff576b95, Use.LINK, palette, surface, accent, text, bubble);
                check(link == (accent ? palette.color(Role.PRIMARY) : 0xff576b95), "standard link role mismatch");
                check(map(0xff576b95, Use.TEXT, palette, surface, accent, text, bubble) == 0xff576b95,
                        "arbitrary content blue was treated as a link");
                check(map(0xff95ec69, Use.BACKGROUND, palette, surface, false, text, bubble)
                                == (bubble ? palette.color(Role.BUBBLE_OUTGOING) : 0xff95ec69),
                        "bubble switch isolated incorrectly");
            }
            check(map(0x1a000000, Use.OUTLINE, palette, true, true, true, true)
                            == (0x1a000000 | (palette.color(Role.OUTLINE) & 0xffffff)), "stroke uses outline rather than surface");
            check(map(0x09111111, Use.BACKGROUND, palette, true, true, true, true) == 0x09111111,
                    "a dim/press overlay must not become a bright surface overlay");
            check(map(0xffffffff, Use.TEXT_ON_INCOMING, palette, true, true, true, true)
                            == palette.color(Role.ON_BUBBLE_INCOMING), "incoming pair mismatch");
            check(map(0xff000000, Use.TEXT_ON_OUTGOING, palette, true, true, true, true)
                            == palette.color(Role.ON_BUBBLE_OUTGOING), "outgoing pair mismatch");
        }
        check(!MonetColorPolicy.excludedPage("com.tencent.mm.plugin.wallet.WalletUI"),
                "payment chrome was excluded wholesale");
        check(!MonetColorPolicy.excludedPage("com.tencent.mm.plugin.profile.ui.ContactInfoUI"),
                "profile chrome was excluded");
        check(MonetColorPolicy.excludedPage("com.tencent.mm.plugin.appbrand.AppBrandPage"),
                "embedded app content must remain protected");
        System.out.println("PASS real Monet policy: neutral chrome/containers, independent tint/link switches, alpha, semantic/media protection and paired bubble foregrounds");
    }
    private static int map(int color, Use use, MonetPalette palette, boolean surface, boolean accent, boolean text, boolean bubble) {
        return MonetColorPolicy.map(color, use, palette, surface, accent, text, bubble);
    }
}
