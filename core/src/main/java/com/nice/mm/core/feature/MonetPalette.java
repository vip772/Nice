package com.nice.mm.core.feature;

import java.util.Arrays;
import java.util.Map;
import java.util.Objects;

/**
 * Portable immutable semantic colours shared by settings preview and host rendering.
 * SYSTEM inputs are already resolved by Android. CUSTOM uses our own OKLCH tonal
 * construction with chroma reduction into sRGB; it is not Google's HCT algorithm.
 * All colours are opaque ARGB. Text pairs are corrected to at least 4.5:1.
 */
public final class MonetPalette {
    public enum Role {
        BACKGROUND, SURFACE, SURFACE_VARIANT, ON_SURFACE, ON_SURFACE_VARIANT,
        PRIMARY, ON_PRIMARY, PRIMARY_CONTAINER, ON_PRIMARY_CONTAINER,
        SECONDARY, ON_SECONDARY, SECONDARY_CONTAINER, ON_SECONDARY_CONTAINER,
        OUTLINE, DIVIDER, BUBBLE_INCOMING, ON_BUBBLE_INCOMING,
        BUBBLE_OUTGOING, ON_BUBBLE_OUTGOING, STATUS_BAR, NAVIGATION_BAR
    }

    private static final double[] LINEAR_CHANNELS = linearChannels();

    private final boolean dark;
    private final int[] colors;

    private MonetPalette(boolean dark, int[] colors) {
        this.dark = dark;
        this.colors = colors.clone();
    }

    public boolean isDark() { return dark; }
    public int color(Role role) { return colors[Objects.requireNonNull(role).ordinal()]; }

    /** Shared Android 12+ resource mapping. Null means derive from another resolved role. */
    public static String systemColorName(Role role, boolean dark) {
        return switch (Objects.requireNonNull(role)) {
            case BACKGROUND -> "system_neutral1_" + (dark ? "1000" : "50");
            case SURFACE -> "system_neutral1_" + (dark ? "900" : "10");
            case SURFACE_VARIANT -> "system_neutral2_" + (dark ? "700" : "100");
            case ON_SURFACE -> "system_neutral1_" + (dark ? "100" : "900");
            case ON_SURFACE_VARIANT -> "system_neutral2_" + (dark ? "200" : "700");
            case PRIMARY -> "system_accent1_" + (dark ? "200" : "600");
            case ON_PRIMARY -> "system_accent1_" + (dark ? "800" : "0");
            case PRIMARY_CONTAINER -> "system_accent1_" + (dark ? "700" : "100");
            case ON_PRIMARY_CONTAINER -> "system_accent1_" + (dark ? "100" : "900");
            case SECONDARY -> "system_accent2_" + (dark ? "200" : "600");
            case ON_SECONDARY -> "system_accent2_" + (dark ? "800" : "0");
            case SECONDARY_CONTAINER -> "system_accent2_" + (dark ? "700" : "100");
            case ON_SECONDARY_CONTAINER -> "system_accent2_" + (dark ? "100" : "900");
            case OUTLINE -> "system_neutral2_" + (dark ? "400" : "500");
            case DIVIDER -> "system_neutral2_" + (dark ? "700" : "200");
            default -> null;
        };
    }

    public static int parseSeed(String hex) {
        if (!MonetSettings.validSeed(hex)) throw new IllegalArgumentException("Invalid seed colour");
        return 0xff000000 | Integer.parseInt(hex.substring(1), 16);
    }

    public static MonetPalette custom(int seedArgb, boolean dark) {
        double r = linear((seedArgb >>> 16) & 255);
        double g = linear((seedArgb >>> 8) & 255);
        double b = linear(seedArgb & 255);
        double l = Math.cbrt(0.4122214708 * r + 0.5363325363 * g + 0.0514459929 * b);
        double m = Math.cbrt(0.2119034982 * r + 0.6806995451 * g + 0.1073969566 * b);
        double s = Math.cbrt(0.0883024619 * r + 0.2817188376 * g + 0.6299787005 * b);
        double a = 1.9779984951 * l - 2.4285922050 * m + 0.4505937099 * s;
        double bb = 0.0259040371 * l + 0.7827717662 * m - 0.8086757660 * s;
        double chroma = Math.hypot(a, bb);
        double hue = chroma < 0.0001 ? 0 : Math.atan2(bb, a);
        double accent = chroma < 0.015 ? 0.025 : Math.max(0.07, Math.min(chroma, 0.20));
        double secondary = Math.min(0.075, accent * 0.55);
        double neutral = Math.min(0.014, accent * 0.14);
        int[] colors = new int[Role.values().length];
        put(colors, Role.BACKGROUND, tone(dark ? 0.16 : 0.97, neutral, hue));
        put(colors, Role.SURFACE, tone(dark ? 0.20 : 0.985, neutral, hue));
        put(colors, Role.SURFACE_VARIANT, tone(dark ? 0.28 : 0.92, neutral * 1.8, hue));
        put(colors, Role.ON_SURFACE, tone(dark ? 0.93 : 0.23, neutral, hue));
        put(colors, Role.ON_SURFACE_VARIANT, tone(dark ? 0.80 : 0.39, neutral * 1.8, hue));
        put(colors, Role.PRIMARY, tone(dark ? 0.81 : 0.47, accent, hue));
        put(colors, Role.ON_PRIMARY, tone(dark ? 0.24 : 0.99, accent * 0.30, hue));
        put(colors, Role.PRIMARY_CONTAINER, tone(dark ? 0.34 : 0.90, accent * 0.60, hue));
        put(colors, Role.ON_PRIMARY_CONTAINER, tone(dark ? 0.93 : 0.22, accent * 0.35, hue));
        put(colors, Role.SECONDARY, tone(dark ? 0.79 : 0.47, secondary, hue));
        put(colors, Role.ON_SECONDARY, tone(dark ? 0.24 : 0.99, secondary, hue));
        put(colors, Role.SECONDARY_CONTAINER, tone(dark ? 0.33 : 0.90, secondary, hue));
        put(colors, Role.ON_SECONDARY_CONTAINER, tone(dark ? 0.92 : 0.23, secondary, hue));
        put(colors, Role.OUTLINE, tone(dark ? 0.62 : 0.56, neutral, hue));
        put(colors, Role.DIVIDER, tone(dark ? 0.37 : 0.83, neutral, hue));
        deriveRoles(colors, Map.of());
        enforceReadablePairs(colors);
        return new MonetPalette(dark, colors);
    }

    /**
     * Accepts Android-resolved semantic roles; absent roles use a coordinated
     * fallback. An absent bubble/bar role derives from the resolved surface roles.
     * Input maps and arrays are never retained. Alpha is removed deliberately.
     */
    public static MonetPalette fromSystem(boolean dark, Map<Role, Integer> resolvedRoles) {
        Objects.requireNonNull(resolvedRoles);
        int seed = resolvedRoles.getOrDefault(Role.PRIMARY, parseSeed(MonetSettings.DEFAULT_SEED));
        int[] colors = custom(seed, dark).colors.clone();
        resolvedRoles.forEach((role, color) -> put(colors, Objects.requireNonNull(role),
                Objects.requireNonNull(color) | 0xff000000));
        deriveRoles(colors, resolvedRoles);
        enforceReadablePairs(colors);
        return new MonetPalette(dark, colors);
    }

    private static void deriveRoles(int[] colors, Map<Role, Integer> provided) {
        derive(colors, provided, Role.BUBBLE_INCOMING, Role.SURFACE_VARIANT);
        derive(colors, provided, Role.ON_BUBBLE_INCOMING, Role.ON_SURFACE);
        derive(colors, provided, Role.BUBBLE_OUTGOING, Role.PRIMARY_CONTAINER);
        derive(colors, provided, Role.ON_BUBBLE_OUTGOING, Role.ON_PRIMARY_CONTAINER);
        derive(colors, provided, Role.STATUS_BAR, Role.BACKGROUND);
        derive(colors, provided, Role.NAVIGATION_BAR, Role.SURFACE);
    }

    private static void derive(int[] colors, Map<Role, Integer> provided, Role target, Role source) {
        if (!provided.containsKey(target)) put(colors, target, colors[source.ordinal()]);
    }

    private static void enforceReadablePairs(int[] colors) {
        readable(colors, Role.ON_SURFACE, 4.5, Role.BACKGROUND, Role.SURFACE);
        readable(colors, Role.ON_SURFACE_VARIANT, 4.5, Role.SURFACE, Role.SURFACE_VARIANT);
        readable(colors, Role.PRIMARY, 4.5, Role.BACKGROUND, Role.SURFACE);
        readable(colors, Role.SECONDARY, 4.5, Role.BACKGROUND, Role.SURFACE);
        readable(colors, Role.ON_PRIMARY, 4.5, Role.PRIMARY);
        readable(colors, Role.ON_SECONDARY, 4.5, Role.SECONDARY);
        readable(colors, Role.ON_PRIMARY_CONTAINER, 4.5, Role.PRIMARY_CONTAINER);
        readable(colors, Role.ON_SECONDARY_CONTAINER, 4.5, Role.SECONDARY_CONTAINER);
        readable(colors, Role.ON_BUBBLE_INCOMING, 4.5, Role.BUBBLE_INCOMING);
        readable(colors, Role.ON_BUBBLE_OUTGOING, 4.5, Role.BUBBLE_OUTGOING);
    }

    private static void readable(int[] colors, Role foreground, double minimum, Role... backgrounds) {
        int candidate = colors[foreground.ordinal()];
        if (minimumContrast(candidate, colors, backgrounds) >= minimum) return;
        int black = 0xff000000, white = 0xffffffff;
        int endpoint = minimumContrast(black, colors, backgrounds) >=
                minimumContrast(white, colors, backgrounds) ? black : white;
        // Find the smallest encoded-sRGB blend toward a readable endpoint.
        double low = 0, high = 1;
        for (int i = 0; i < 16; i++) {
            double fraction = (low + high) * 0.5;
            if (minimumContrast(blend(candidate, endpoint, fraction), colors, backgrounds) >= minimum)
                high = fraction;
            else low = fraction;
        }
        put(colors, foreground, blend(candidate, endpoint, high));
    }

    private static double minimumContrast(int foreground, int[] colors, Role[] backgrounds) {
        double minimum = Double.POSITIVE_INFINITY;
        for (Role role : backgrounds) minimum = Math.min(minimum, contrast(foreground, colors[role.ordinal()]));
        return minimum;
    }

    private static int blend(int first, int second, double weight) {
        int r = (int) Math.round(((first >>> 16) & 255) * (1 - weight) + ((second >>> 16) & 255) * weight);
        int g = (int) Math.round(((first >>> 8) & 255) * (1 - weight) + ((second >>> 8) & 255) * weight);
        int b = (int) Math.round((first & 255) * (1 - weight) + (second & 255) * weight);
        return 0xff000000 | r << 16 | g << 8 | b;
    }

    public static double contrast(int first, int second) {
        double a = luminance(first), b = luminance(second);
        return (Math.max(a, b) + 0.05) / (Math.min(a, b) + 0.05);
    }

    private static double luminance(int color) {
        return 0.2126 * linear((color >>> 16) & 255) +
                0.7152 * linear((color >>> 8) & 255) + 0.0722 * linear(color & 255);
    }

    private static double[] linearChannels() {
        double[] result = new double[256];
        for (int channel = 0; channel < result.length; channel++) {
            double value = channel / 255.0;
            result[channel] = value <= 0.04045
                    ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
        }
        return result;
    }

    private static double linear(int channel) {
        return LINEAR_CHANNELS[channel & 0xff];
    }

    /** Chroma-only binary gamut mapping retains requested lightness and hue. */
    private static int tone(double lightness, double chroma, double hue) {
        double cos = Math.cos(hue), sin = Math.sin(hue);
        double[] rgb = rgb(lightness, chroma * cos, chroma * sin);
        if (!inGamut(rgb)) {
            double low = 0, high = chroma;
            for (int i = 0; i < 18; i++) {
                double middle = (low + high) * 0.5;
                double[] trial = rgb(lightness, middle * cos, middle * sin);
                if (inGamut(trial)) low = middle;
                else high = middle;
            }
            rgb = rgb(lightness, low * cos, low * sin);
        }
        return 0xff000000 | encoded(rgb[0]) << 16 | encoded(rgb[1]) << 8 | encoded(rgb[2]);
    }

    private static double[] rgb(double lightness, double a, double b) {
        double l = lightness + 0.3963377774 * a + 0.2158037573 * b;
        double m = lightness - 0.1055613458 * a - 0.0638541728 * b;
        double s = lightness - 0.0894841775 * a - 1.2914855480 * b;
        l *= l * l; m *= m * m; s *= s * s;
        return new double[] {
                4.0767416621 * l - 3.3077115913 * m + 0.2309699292 * s,
                -1.2684380046 * l + 2.6097574011 * m - 0.3413193965 * s,
                -0.0041960863 * l - 0.7034186147 * m + 1.7076147010 * s
        };
    }

    private static boolean inGamut(double[] rgb) {
        for (double channel : rgb) if (channel < -0.0000001 || channel > 1.0000001) return false;
        return true;
    }

    private static int encoded(double channel) {
        double clamped = Math.max(0, Math.min(1, channel));
        double value = clamped <= 0.0031308 ? 12.92 * clamped : 1.055 * Math.pow(clamped, 1 / 2.4) - 0.055;
        return (int) Math.round(value * 255);
    }

    private static void put(int[] colors, Role role, int color) { colors[role.ordinal()] = color; }

    @Override public boolean equals(Object other) {
        return other instanceof MonetPalette palette && dark == palette.dark && Arrays.equals(colors, palette.colors);
    }
    @Override public int hashCode() { return 31 * Boolean.hashCode(dark) + Arrays.hashCode(colors); }
}
