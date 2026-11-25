package com.nice.mm.runtime.host.monet;

import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;

/** Reviewed native chrome colors only. Content colors and semantic red/amber/blue stay intact. */
public final class MonetColorPolicy {
    public enum Use { BACKGROUND, TEXT, HINT, LINK, OUTLINE, ACCENT, TEXT_ON_PRIMARY, TEXT_ON_INCOMING, TEXT_ON_OUTGOING }

    // Protect embedded content, not all chrome belonging to an Activity with a media/payment name.
    private static final String[] EXCLUDED = { "appbrand", "webview" };

    private MonetColorPolicy() { }

    /** Verified 3180 startup windows own artwork and system-bar presentation. */
    public static boolean startupPage(String name) {
        return name.equals("com.tencent.mm.app.WeChatSplashActivity")
                || name.equals("com.tencent.mm.app.WeChatSplashFallbackActivity")
                || name.equals("com.tencent.mm.splash.SplashActivity")
                || name.equals("com.tencent.mm.splash.SplashFallbackActivity")
                || name.equals("com.tencent.mm.splash.SplashHackActivity");
    }
    public static boolean excludedPage(String name) {
        for (String fragment : EXCLUDED) {
            for (int offset = 0, limit = name.length() - fragment.length(); offset <= limit; offset++)
                if (name.regionMatches(true, offset, fragment, 0, fragment.length())) return true;
        }
        return false;
    }

    public static int map(int original, Use use, MonetPalette palette,
                          boolean surfaces, boolean accents, boolean text, boolean bubbles) {
        Role role = role(original, use, surfaces, accents, text, bubbles);
        return role == null ? original : (original & 0xff000000) | (palette.color(role) & 0x00ffffff);
    }

    /** The native and module renderers must classify an original color identically. */
    public static Role role(int original, Use use, boolean surfaces, boolean accents, boolean text, boolean bubbles) {
        int alpha = original >>> 24;
        if (alpha == 0) return null;
        int rgb = original & 0x00ffffff;
        // A tint belongs to the accent switch, even when it happens to be grey. Do not make
        // turning on text silently enable tint mapping or changing a switch disable its text.
        if (use == Use.ACCENT && !accents) return null;
        // Low-alpha neutral fills are usually dim/press/shadow overlays, not opaque surfaces.
        // Preserve their effect; verified strokes and ripples have separate semantic mapping.
        if (use == Use.BACKGROUND && alpha < 128 && neutral(rgb)) return null;
        if (use == Use.OUTLINE && !surfaces && !accents) return null;
        Role role = null;
        if (use == Use.OUTLINE && neutral(rgb) && (surfaces || accents)) {
            role = Role.OUTLINE;
        } else if (use == Use.LINK && accents && linkBlue(rgb)) {
            role = Role.PRIMARY;
        } else if (accents && (rgb == 0x07c160 || rgb == 0x06ae56 || rgb == 0x1aad19 || rgb == 0x1aad16)) {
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
                    default -> neutralSurface(rgb);
                };
            } else if (use == Use.ACCENT && accents) {
                role = muted(rgb) ? Role.OUTLINE : Role.ON_SURFACE;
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
        return role;
    }

    private static boolean neutral(int rgb) {
        return switch (rgb) {
            case 0x000000, 0x111111, 0x191919, 0x1a1a1a, 0x1e1e1e, 0x202020, 0x232323, 0x242424, 0x303030, 0x2c2c2c, 0x2e2e2e, 0x333333, 0x404040,
                    0x353535, 0x666666, 0x777777, 0x7f7f7f, 0x808080, 0x888888, 0x999999,
                    0xb2b2b2, 0xbfbfbf, 0xe5e5e5, 0xededed, 0xf5f5f5, 0xf7f7f7, 0xfefefe, 0xffffff -> true;
            default -> nearNeutral(rgb);
        };
    }

    static boolean linkBlue(int rgb) {
        return rgb == 0x576b95 || rgb == 0x7d90a9 || rgb == 0x4c6590;
    }

    private static boolean nearNeutral(int rgb) {
        int red = (rgb >>> 16) & 255, green = (rgb >>> 8) & 255, blue = rgb & 255;
        return Math.max(red, Math.max(green, blue)) - Math.min(red, Math.min(green, blue)) <= 10;
    }

    private static boolean muted(int rgb) {
        int brightness = ((rgb >>> 16) & 255) + ((rgb >>> 8) & 255) + (rgb & 255);
        return brightness >= 3 * 96 && brightness <= 3 * 215;
    }

    private static Role neutralSurface(int rgb) {
        int brightness = (((rgb >>> 16) & 255) + ((rgb >>> 8) & 255) + (rgb & 255)) / 3;
        if (brightness >= 248 || brightness <= 32) return Role.SURFACE;
        if (brightness >= 216) return Role.BACKGROUND;
        return Role.SURFACE_VARIANT;
    }
}
