package com.nice.mm.runtime.host.dpi;
import android.content.res.Configuration;
import android.util.DisplayMetrics;
/** Idempotent logical-density conversion; physical pixels, xdpi/ydpi, fontScale and UI mode survive. */
final class DpiValues {
    private DpiValues() { }
    static boolean matches(DisplayMetrics value, int dpi) {
        return value.densityDpi == dpi && value.density == dpi / 160f;
    }
    @SuppressWarnings("deprecation")
    static void metrics(DisplayMetrics value, int dpi) {
        float density = dpi / 160f;
        if (value.densityDpi == dpi && value.density == density) return;
        float ratio = value.density > 0 ? value.scaledDensity / value.density : 1f;
        value.densityDpi = dpi;
        value.density = density;
        value.scaledDensity = density * ratio;
    }
    static void configuration(Configuration value, int dpi) {
        if (value.densityDpi == dpi) return;
        int previous = value.densityDpi;
        if (previous > 0) {
            value.screenWidthDp = scaled(value.screenWidthDp, previous, dpi);
            value.screenHeightDp = scaled(value.screenHeightDp, previous, dpi);
            value.smallestScreenWidthDp = scaled(value.smallestScreenWidthDp, previous, dpi);
        }
        value.densityDpi = dpi;
    }
    private static int scaled(int value, int previous, int dpi) {
        return value == 0 ? 0 : Math.max(1, Math.round(value * (float) previous / dpi));
    }
}
