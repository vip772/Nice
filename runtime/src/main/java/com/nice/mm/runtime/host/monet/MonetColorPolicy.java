package com.nice.mm.runtime.host.monet;

import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;

/** Reviewed native chrome colors only. Content colors and semantic red/amber/blue stay intact. */
public final class MonetColorPolicy {
    public enum Use { BACKGROUND, TEXT, HINT, ACCENT, TEXT_ON_PRIMARY, TEXT_ON_INCOMING, TEXT_ON_OUTGOING }

    private static final String[] EXCLUDED = { "appbrand", "webview", "wallet", "remittance",
            "luckymoney", "payui", "faceid", "voip", "finder", "video", "imagegallery", "camera" };

    private MonetColorPolicy() { }

    public static boolean excludedPage(String name) {
        for (String fragment : EXCLUDED) {
            for (int offset = 0, limit = name.length() - fragment.length(); offset <= limit; offset++)
                if (name.regionMatches(true, offset, fragment, 0, fragment.length())) return true;
        }
        return false;
    }

    public static int map(int original, Use use, MonetPalette palette,
                          boolean surfaces, boolean accents, boolean text, boolean bubbles) {
        int alpha = original >>> 24;
        if (alpha == 0) return original;
        int rgb = original & 0x00ffffff;
        Role role = null;
        if (accents && (rgb == 0x07c160 || rgb == 0x06ae56 || rgb == 0x1aad19 || rgb == 0x1aad16)) {
            role = Role.PRIMARY;
        } else if (bubbles && use == Use.BACKGROUND
                && (rgb == 0x95ec69 || rgb == 0x97ec6a || rgb == 0xa9e97a || rgb == 0x98e165)) {
            role = Role.BUBBLE_OUTGOING;
        } else if (neutral(rgb)) {
            if (use == Use.BACKGROUND && surfaces) {
                role = switch (rgb) {
                    case 0xffffff, 0xfefefe, 0x191919, 0x1a1a1a, 0x1e1e1e, 0x202020, 0x000000 -> Role.SURFACE;
                    case 0xededed, 0xe5e5e5, 0x111111 -> Role.BACKGROUND;
                    case 0x232323, 0x242424, 0x303030, 0x2c2c2c, 0x2e2e2e, 0x333333, 0x404040, 0xf7f7f7, 0xf5f5f5 -> Role.SURFACE_VARIANT;
                    default -> null;
                };
            } else if (use != Use.BACKGROUND && text) {
                role = use == Use.TEXT_ON_PRIMARY ? Role.ON_PRIMARY
                        : use == Use.TEXT_ON_INCOMING ? Role.ON_BUBBLE_INCOMING
                        : use == Use.TEXT_ON_OUTGOING ? Role.ON_BUBBLE_OUTGOING
                        : use == Use.HINT || rgb == 0x999999 || rgb == 0x888888 || rgb == 0x808080
                        || rgb == 0x7f7f7f || rgb == 0xb2b2b2 || rgb == 0xbfbfbf
                        || rgb == 0x666666 || rgb == 0x777777
                        ? Role.ON_SURFACE_VARIANT : Role.ON_SURFACE;
            }
        }
        return role == null ? original : (alpha << 24) | (palette.color(role) & 0x00ffffff);
    }

    private static boolean neutral(int rgb) {
        return switch (rgb) {
            case 0x000000, 0x111111, 0x191919, 0x1a1a1a, 0x1e1e1e, 0x202020, 0x232323, 0x242424, 0x303030, 0x2c2c2c, 0x2e2e2e, 0x333333, 0x404040,
                    0x353535, 0x666666, 0x777777, 0x7f7f7f, 0x808080, 0x888888, 0x999999,
                    0xb2b2b2, 0xbfbfbf, 0xe5e5e5, 0xededed, 0xf5f5f5, 0xf7f7f7, 0xfefefe, 0xffffff -> true;
            default -> false;
        };
    }
}
