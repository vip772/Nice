package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.graphics.drawable.GradientDrawable;
import android.os.Build;

import java.util.Arrays;

public final class MonetLegacyGradientChecks {
    public static void main(String[] args) {
        Build.VERSION.SDK_INT = 27;
        int nativeStop = 0x90aaaaaa;
        int themedStop = 0x90123456;
        int customStop = 0xffaa4422;
        int replacement = 0xff887744;
        float[] offsets = {0.12f, 0.83f};
        GradientDrawable root = new GradientDrawable();
        root.setTestStops(new int[]{nativeStop, customStop}, offsets);
        MonetDrawableTheme.Mapper mapper = new MonetDrawableTheme.Mapper() {
            @Override public int map(int color) { return color == nativeStop ? themedStop : color; }
            @Override public ColorStateList map(ColorStateList colors) { return colors; }
        };
        MonetDrawableTheme.Plan plan = new MonetDrawableTheme().plan(root, mapper, null);
        if (plan == null) throw new AssertionError("legacy int[] gradient planned");
        plan.apply();
        if (!Arrays.equals(root.getConstantState().mGradientColors, new int[]{themedStop, customStop})
                || !Arrays.equals(root.getConstantState().positions, offsets))
            throw new AssertionError("legacy color stops recolor while preserving alpha and position");
        root.setTestStops(new int[]{themedStop, replacement}, offsets);
        plan.journal().restore();
        if (!Arrays.equals(root.getConstantState().mGradientColors, new int[]{nativeStop, replacement}))
            throw new AssertionError("legacy color-only restore retains later native stop");
        System.out.println("PASS actual MonetDrawableTheme: Android 8.1 int[] gradient contract");
    }
}
