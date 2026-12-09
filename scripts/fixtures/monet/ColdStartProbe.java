package com.nice.mm.runtime.platform;

import android.graphics.drawable.Drawable;
import android.view.View;

/** This Monet-only JVM fixture runs with the optional startup probe off. */
public final class ColdStartProbe {
    public enum Surface { HOME_MONET }
    public static boolean observing() { return false; }
    public static void background(Surface surface, View view, Drawable drawable) {
        throw new AssertionError("An unarmed Monet fixture must not record diagnostics");
    }
}
