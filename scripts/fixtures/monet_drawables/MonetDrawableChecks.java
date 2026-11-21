package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.graphics.Rect;
import android.graphics.drawable.AnimatedStateListDrawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ClipDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.DrawableWrapper;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.LayerDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.RotateDrawable;
import android.graphics.drawable.ScaleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;

import java.util.Arrays;

public final class MonetDrawableChecks {
    private static final int SURFACE = 0xfffafafa;
    private static final int ACCENT = 0xff116633;
    private static final int THEMED_SURFACE = 0xffeeddf4;
    private static final int THEMED_ACCENT = 0xff653ea1;
    private static final int CUSTOM = 0xffc75735;
    private static final int NATIVE = 0xff526978;
    private static final int ENABLED = 1;
    private static final int PRESSED = 2;
    private static final int FOCUSED = 3;
    private static final int[] DEFAULT = {ENABLED};
    private static final int[] DOWN = {ENABLED, PRESSED};
    private static final int[] FOCUS = {ENABLED, FOCUSED};
    private static final int[] DISABLED = {};
    private static final MonetDrawableTheme.Mapper MAPPER = new MonetDrawableTheme.Mapper() {
        @Override public int map(int color) {
            int rgb = color & 0xffffff;
            if (rgb == (SURFACE & 0xffffff)) return color & 0xff000000 | THEMED_SURFACE & 0xffffff;
            if (rgb == (ACCENT & 0xffffff)) return color & 0xff000000 | THEMED_ACCENT & 0xffffff;
            return color;
        }
        @Override public ColorStateList map(ColorStateList colors) {
            int[] input = colors.testColors();
            int[] output = input.clone();
            for (int i = 0; i < output.length; i++) output[i] = map(input[i]);
            return Arrays.equals(input, output) ? colors : new ColorStateList(colors.testSpecs(), output);
        }
    };

    public static void main(String[] args) {
        plainAlphaAndResourceIsolation();
        mixedLayersAndWrappers();
        selectorStatesAndIsolation(36, false);
        selectorStatesAndIsolation(36, true);
        selectorStatesAndIsolation(27, false);
        gradientProperties();
        rippleAndMask();
        nestedRipple();
        rejectionAndNoOp();
        partialFailureAndRetry();
        closeBeforeApply();
        replacementAndReplan();
        System.out.println("PASS actual MonetDrawableTheme: 12 cases (including three selector variants)");
    }

    private static void plainAlphaAndResourceIsolation() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        ColorDrawable drawable = new ColorDrawable(SURFACE);
        drawable.mutate(); // A host can already have mutated the instance.
        drawable.setAlpha(141);
        Drawable.ConstantState before = drawable.getConstantState();
        MonetDrawableTheme.Plan plan = requirePlan(theme, drawable, null);
        eq(SURFACE & 0xffffff, drawable.getColor() & 0xffffff, "planning leaves source untouched");
        eq(141, drawable.getAlpha(), "planning preserves alpha");
        check(plan.weight() >= plan.journal().retainedBytes(), "plan weight covers retained journal");
        plan.apply();
        eq(141, drawable.getAlpha(), "apply preserves user alpha");
        eq(THEMED_SURFACE & 0xffffff, drawable.getColor() & 0xffffff, "maps base RGB");
        eq(SURFACE & 0xffffff, ((ColorDrawable) before.newDrawable()).getColor() & 0xffffff,
                "previously acquired ColorDrawable state stays native");
        eq(SURFACE & 0xffffff, plan.journal().sourceColor() & 0xffffff, "native source for foreground");
        drawable.setAlpha(89);
        int laterAlpha = drawable.getAlpha();
        check(plan.journal().stillApplied(), "native alpha-only write doesn't forfeit color ownership");
        plan.journal().restore();
        eq(laterAlpha, drawable.getAlpha(), "restore preserves later native alpha");
        eq(SURFACE & 0xffffff, drawable.getColor() & 0xffffff, "restore recovers original RGB");
        drawable.setAlpha(255);
        eq(SURFACE, drawable.getColor(), "restore preserves base alpha semantics");
        plan.journal().restore();
        plan.apply();
        eq(SURFACE, drawable.getColor(), "idempotent close and stale apply");
    }

    private static void mixedLayersAndWrappers() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        Object bitmap = new Object();
        BitmapDrawable image = new BitmapDrawable(bitmap);
        image.setTargetDensity(320); // Per-instance geometry is not included in ConstantState.
        image.setAlpha(79);
        ColorDrawable solid = new ColorDrawable(SURFACE);
        solid.setBounds(new Rect(1, 2, 38, 40));
        solid.setAlpha(192);
        solid.setLevel(4123);
        solid.setLayoutDirection(1);
        solid.setState(DOWN);
        Drawable wrapped = new InsetDrawable(new ScaleDrawable(new ClipDrawable(new RotateDrawable(solid))));
        LayerDrawable root = new LayerDrawable(new Drawable[]{wrapped, image, new ColorDrawable(CUSTOM)});
        root.setLayerInsetRelative(0, 7, 3, 11, 4);
        root.setLayoutDirection(1);
        Drawable.ConstantState exported = root.getConstantState();
        MonetDrawableTheme.Plan plan = requirePlan(theme, root, null);
        plan.apply();
        check(plan.journal().isFor(root), "top-level identity kept");
        ColorDrawable recolored = unwrap(root.getDrawable(0));
        eq(THEMED_SURFACE & 0xffffff, recolored.getColor() & 0xffffff, "nested wrapper color");
        eq(7, root.getLayerInsetStart(0), "relative start inset retained");
        eq(11, root.getLayerInsetEnd(0), "relative end inset retained");
        eq(1, root.getLayoutDirection(), "root RTL retained");
        eq(1, recolored.getLayoutDirection(), "child RTL retained");
        eq(4123, recolored.getLevel(), "child level retained");
        eq(192, recolored.getAlpha(), "child alpha retained");
        check(recolored.getBounds().equals(new Rect(1, 2, 38, 40)), "child geometry retained");
        check(Arrays.equals(recolored.getState(), DOWN), "child state retained");
        BitmapDrawable copiedImage = (BitmapDrawable) root.getDrawable(1);
        check(copiedImage != image && copiedImage.getBitmap() == bitmap, "bitmap leaf was copied without copying pixels");
        eq(79, copiedImage.getAlpha(), "bitmap opacity kept");
        eq(32, copiedImage.getIntrinsicWidth(), "instance target density survives the layer clone");
        eq(16, ((BitmapDrawable) image.getConstantState().newDrawable()).getIntrinsicWidth(),
                "copy does not write the resource density");
        eq(CUSTOM, ((ColorDrawable) root.getDrawable(2)).getColor(), "custom palette preserved");
        ColorDrawable fresh = unwrap(((LayerDrawable) exported.newDrawable()).getDrawable(0));
        eq(SURFACE & 0xffffff, fresh.getColor() & 0xffffff, "late Layer ConstantState clone remains native");
        recolored.setLevel(8100);
        copiedImage.setTargetDensity(240);
        root.setLayerInsetRelative(0, 16, 3, 22, 4);
        recolored.setColor(ACCENT);
        MonetDrawableTheme.Plan next = requirePlan(theme, root, plan.journal());
        next.apply();
        BitmapDrawable reboundImage = (BitmapDrawable) root.getDrawable(1);
        check(reboundImage != copiedImage && reboundImage.getBitmap() == bitmap, "replan reuses the bitmap pixels");
        eq(24, reboundImage.getIntrinsicWidth(), "replan retains a later native target density");
        ColorDrawable rebound = unwrap(root.getDrawable(0));
        next.journal().restore();
        eq(ACCENT & 0xffffff, rebound.getColor() & 0xffffff, "latest native nested color restored");
        eq(8100, rebound.getLevel(), "new native level preserved on restore");
        eq(16, root.getLayerInsetStart(0), "new layer inset preserved");
        eq(24, reboundImage.getIntrinsicWidth(), "color restore leaves the latest bitmap density intact");
    }

    private static void selectorStatesAndIsolation(int api, boolean animated) {
        Build.VERSION.SDK_INT = api;
        try {
            MonetDrawableTheme theme = new MonetDrawableTheme();
            StateListDrawable root = animated ? new AnimatedStateListDrawable() : new StateListDrawable();
            root.addState(new int[]{-ENABLED}, new ColorDrawable(CUSTOM));
            root.addState(new int[]{PRESSED}, new ColorDrawable(ACCENT));
            root.addState(new int[]{FOCUSED}, new ColorDrawable(SURFACE));
            root.addState(new int[]{}, new ColorDrawable(SURFACE));
            root.setState(DOWN);
            Drawable.ConstantState exported = root.getConstantState();
            MonetDrawableTheme.Plan plan = requirePlan(theme, root, null);
            plan.apply();
            eq(THEMED_ACCENT, ((ColorDrawable) root.getCurrent()).getColor(), "pressed selector leaf mapped");
            root.setState(FOCUS);
            eq(THEMED_SURFACE, ((ColorDrawable) root.getCurrent()).getColor(), "focused selector leaf mapped");
            root.setState(DISABLED);
            eq(CUSTOM, ((ColorDrawable) root.getCurrent()).getColor(), "disabled selector retains semantic RGB");
            root.setState(DEFAULT);
            eq(THEMED_SURFACE, ((ColorDrawable) root.getCurrent()).getColor(), "default selector leaf mapped");
            StateListDrawable fresh = (StateListDrawable) exported.newDrawable();
            fresh.setState(DOWN);
            eq(ACCENT, ((ColorDrawable) fresh.getCurrent()).getColor(), "late Selector ConstantState clone remains native");
            plan.journal().restore();
            eq(SURFACE, ((ColorDrawable) root.getCurrent()).getColor(), "selector default restored");
        } finally {
            Build.VERSION.SDK_INT = 36;
        }
    }

    private static void gradientProperties() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(states(SURFACE, ACCENT, CUSTOM));
        fill.setStroke(4, states(ACCENT, SURFACE, CUSTOM), 2f, 5f);
        fill.getConstantState().radius = 9f;
        fill.setAlpha(108);
        fill.setState(DOWN);
        MonetDrawableTheme.Plan flat = requirePlan(theme, fill, null);
        flat.apply();
        eq(THEMED_SURFACE, color(fill.getColor(), DEFAULT), "solid default color mapped");
        eq(THEMED_ACCENT, color(fill.getColor(), DOWN), "solid pressed color mapped");
        eq(CUSTOM, color(fill.getColor(), DISABLED), "solid disabled semantic color kept");
        eq(THEMED_SURFACE, color(fill.getConstantState().mStrokeColors, DOWN), "foreground stroke color mapped");
        eq(108, fill.getAlpha(), "GradientDrawable alpha kept");
        check(fill.getConstantState().radius == 9f, "corner radius kept");
        ColorStateList stillMapped = fill.getConstantState().mStrokeColors;
        fill.setStroke(8, stillMapped, 13f, 21f);
        fill.setColor(ColorStateList.valueOf(NATIVE));
        flat.journal().restore();
        eq(NATIVE, fill.getColor().getDefaultColor(), "native later fill wins");
        eq(SURFACE, color(fill.getConstantState().mStrokeColors, DOWN), "stroke restores independently of fill");
        eq(8, fill.getConstantState().mStrokeWidth, "native later stroke width kept");
        check(fill.getConstantState().mStrokeDashWidth == 13f && fill.getConstantState().mStrokeDashGap == 21f,
                "native later dashes kept");

        GradientDrawable stops = new GradientDrawable();
        stops.setTestStops(new ColorStateList[]{states(SURFACE, ACCENT, CUSTOM), ColorStateList.valueOf(CUSTOM)},
                new float[]{0.23f, 0.91f});
        MonetDrawableTheme.Plan gradient = requirePlan(theme, stops, null);
        gradient.apply();
        eq(THEMED_ACCENT, color(stops.getConstantState().mGradientColors[0], DOWN), "gradient stateful stop mapped");
        eq(CUSTOM, stops.getConstantState().mGradientColors[1].getDefaultColor(), "custom gradient stop kept");
        check(stops.testShaderDirty(), "shader will recalculate");
        check(Arrays.equals(new float[]{0.23f, 0.91f}, stops.getConstantState().positions), "positions kept");
        stops.setTestStops(new ColorStateList[]{stops.getConstantState().mGradientColors[0],
                ColorStateList.valueOf(NATIVE)}, new float[]{0.15f, 0.88f});
        gradient.journal().restore();
        eq(NATIVE, stops.getConstantState().mGradientColors[1].getDefaultColor(), "native unrelated gradient stop kept");
        eq(ACCENT, color(stops.getConstantState().mGradientColors[0], DOWN), "complete gradient stop restores");
        check(Arrays.equals(new float[]{0.15f, 0.88f}, stops.getConstantState().positions), "native new positions kept");
    }

    private static void rippleAndMask() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        ColorDrawable mask = new ColorDrawable(SURFACE);
        mask.setAlpha(102);
        mask.setBounds(new Rect(1, 1, 40, 40));
        RippleDrawable root = new RippleDrawable(states(ACCENT, SURFACE, CUSTOM), new ColorDrawable(SURFACE), mask);
        root.setState(DOWN);
        Drawable.ConstantState exported = root.getConstantState();
        MonetDrawableTheme.Plan plan = requirePlan(theme, root, null);
        plan.apply();
        eq(THEMED_SURFACE, ((ColorDrawable) root.getDrawable(0)).getColor(), "Ripple content themed");
        eq(THEMED_SURFACE, color(root.testRippleColor(), DOWN), "Ripple pressed palette themed");
        eq(CUSTOM, color(root.testRippleColor(), DISABLED), "Ripple semantic color kept");
        ColorDrawable liveMask = (ColorDrawable) root.findDrawableByLayerId(android.R.id.mask);
        eq(SURFACE & 0xffffff, liveMask.getColor() & 0xffffff, "allowlisted color is never mapped in mask");
        eq(mask.getAlpha(), liveMask.getAlpha(), "mask alpha kept");
        check(liveMask.getBounds().equals(new Rect(1, 1, 40, 40)), "mask shape kept");
        check(Arrays.equals(DOWN, root.getState()), "ripple pressed state kept");
        RippleDrawable fresh = (RippleDrawable) exported.newDrawable();
        eq(SURFACE, color(fresh.testRippleColor(), DOWN), "late Ripple ConstantState clone remains native");
        eq(SURFACE, ((ColorDrawable) fresh.getDrawable(0)).getColor(), "Ripple content resource stays native");
        plan.journal().restore();
        eq(SURFACE, color(root.testRippleColor(), DOWN), "Ripple palette restores statefully");
    }

    private static void nestedRipple() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        RippleDrawable ripple = new RippleDrawable(states(ACCENT, SURFACE, CUSTOM), new ColorDrawable(SURFACE),
                new ColorDrawable(SURFACE));
        ripple.setHotspotBounds(3, 4, 18, 24);
        LayerDrawable root = new LayerDrawable(new Drawable[]{new InsetDrawable(ripple), new ColorDrawable(CUSTOM)});
        MonetDrawableTheme.Plan plan = requirePlan(theme, root, null);
        plan.apply();
        RippleDrawable live = (RippleDrawable) ((InsetDrawable) root.getDrawable(0)).getDrawable();
        eq(THEMED_ACCENT, color(live.testRippleColor(), DEFAULT), "idle nested Ripple palette themed");
        eq(THEMED_SURFACE, ((ColorDrawable) live.getDrawable(0)).getColor(), "idle nested Ripple content themed");
        eq(SURFACE, ((ColorDrawable) live.findDrawableByLayerId(android.R.id.mask)).getColor(), "nested mask kept");
        Rect hotspot = new Rect();
        live.getHotspotBounds(hotspot);
        check(hotspot.equals(new Rect(3, 4, 18, 24)), "nested hotspot bounds retained");
        plan.journal().restore();
        eq(ACCENT, color(live.testRippleColor(), DEFAULT), "nested Ripple palette restored");
        live.testAnimating();
        check(theme.plan(root, MAPPER, null) == null, "active nested Ripple passes through to preserve animation");
    }

    private static void rejectionAndNoOp() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        ColorDrawable first = new ColorDrawable(SURFACE);
        LayerDrawable tooManyLayers = new LayerDrawable(new Drawable[17]);
        tooManyLayers.replace(0, first);
        check(theme.plan(tooManyLayers, MAPPER, null) == null, "layer budget refuses entire tree");
        eq(SURFACE, first.getColor(), "budget refusal causes no early write");

        Drawable nested = first;
        for (int i = 0; i < 9; i++) nested = new InsetDrawable(nested);
        check(theme.plan(nested, MAPPER, null) == null, "depth limit");

        Drawable[] manyNodes = new Drawable[16];
        for (int i = 0; i < manyNodes.length; i++) {
            manyNodes[i] = new LayerDrawable(new Drawable[]{new ColorDrawable(SURFACE), new ColorDrawable(SURFACE),
                    new ColorDrawable(SURFACE), new ColorDrawable(SURFACE)});
        }
        check(theme.plan(new LayerDrawable(manyNodes), MAPPER, null) == null, "node limit");

        LayerDrawable cyclic = new LayerDrawable(new Drawable[]{null});
        cyclic.replace(0, cyclic);
        check(theme.plan(cyclic, MAPPER, null) == null, "cycle refused");
        check(theme.plan(new LayerDrawable(new Drawable[]{first, first}), MAPPER, null) == null, "alias refused");

        GradientDrawable oversized = new GradientDrawable();
        int[][] specs = new int[17][0];
        int[] values = new int[17];
        Arrays.fill(values, SURFACE);
        oversized.setColor(new ColorStateList(specs, values));
        check(theme.plan(new LayerDrawable(new Drawable[]{first, oversized}), MAPPER, null) == null, "color-state budget");
        eq(SURFACE, first.getColor(), "color-state rejection protects earlier planned leaf");

        StateListDrawable fading = new StateListDrawable();
        fading.addState(new int[]{}, new ColorDrawable(SURFACE));
        fading.testFadeRunning();
        check(theme.plan(fading, MAPPER, null) == null, "active cross-fade passes through");

        AnimatedStateListDrawable transitioning = new AnimatedStateListDrawable();
        transitioning.addState(new int[]{}, new ColorDrawable(SURFACE));
        transitioning.testTransitionRunning();
        check(theme.plan(transitioning, MAPPER, null) == null, "active transition passes through");

        ColorDrawable neutral = new ColorDrawable(CUSTOM);
        Drawable.ConstantState neutralState = neutral.getConstantState();
        check(theme.plan(neutral, MAPPER, null) == null, "unmapped business color no fast path journal");
        check(neutralState == neutral.getConstantState(), "no-op doesn't mutate");
        check(theme.plan(new LayerDrawable(new Drawable[]{first, new Drawable()}), MAPPER, null) == null,
                "unverified custom subtree uses safe fallback");
    }

    private static void partialFailureAndRetry() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        GradientDrawable root = new GradientDrawable();
        root.setColor(ColorStateList.valueOf(SURFACE));
        root.setStroke(2, ColorStateList.valueOf(ACCENT), 0, 0);
        MonetDrawableTheme.Plan plan = requirePlan(theme, root, null);
        int[] failures = {1};
        root.setCallback(who -> { if (failures[0]-- > 0) throw new IllegalStateException("fixture callback after write"); });
        expectFailure(plan::apply);
        eq(THEMED_SURFACE, root.getColor().getDefaultColor(), "setter wrote fill before throwing");
        eq(ACCENT, root.getConstantState().mStrokeColors.getDefaultColor(), "later setter was never attempted");
        failures[0] = 1;
        expectFailure(plan.journal()::restore);
        eq(SURFACE, root.getColor().getDefaultColor(), "restore setter wrote before throwing");
        plan.journal().restore();
        plan.journal().restore();
        check(!plan.journal().stillApplied(), "failure journal emptied by retry");
    }

    private static void closeBeforeApply() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        ColorDrawable root = new ColorDrawable(SURFACE);
        MonetDrawableTheme.Plan plan = requirePlan(theme, root, null);
        plan.journal().restore();
        plan.apply();
        eq(SURFACE, root.getColor(), "closed published journal cancels pending plan");

        GradientDrawable reentrant = new GradientDrawable();
        reentrant.setColor(ColorStateList.valueOf(SURFACE));
        reentrant.setStroke(2, ColorStateList.valueOf(ACCENT), 0, 0);
        MonetDrawableTheme.Plan active = requirePlan(theme, reentrant, null);
        reentrant.setCallback(other -> {
            reentrant.setCallback(null);
            active.journal().restore();
        });
        active.apply();
        eq(SURFACE, reentrant.getColor().getDefaultColor(), "synchronous close during apply restores first property");
        eq(ACCENT, reentrant.getConstantState().mStrokeColors.getDefaultColor(), "synchronous close cancels later write");
    }

    private static void replacementAndReplan() {
        MonetDrawableTheme theme = new MonetDrawableTheme();
        ColorDrawable original = new ColorDrawable(SURFACE);
        LayerDrawable root = new LayerDrawable(new Drawable[]{original, new ColorDrawable(CUSTOM)});
        MonetDrawableTheme.Plan plan = requirePlan(theme, root, null);
        ColorDrawable different = new ColorDrawable(SURFACE);
        root.replace(0, different);
        plan.apply();
        eq(SURFACE, different.getColor(), "stale plan cannot recolor replacement leaf");
        check(!plan.journal().stillApplied(), "stale plan owns nothing");
        plan = requirePlan(theme, root, null);
        plan.apply();
        check(theme.plan(root, MAPPER, plan.journal()) == null, "previous journal gives fast no-change result");
        ((ColorDrawable) root.getDrawable(0)).setColor(ACCENT);
        check(!plan.journal().stillApplied(), "host authored replacement color supersedes old ownership");
        MonetDrawableTheme.Plan refresh = requirePlan(theme, root, plan.journal());
        refresh.apply();
        eq(THEMED_ACCENT, ((ColorDrawable) root.getDrawable(0)).getColor(), "native write replans from new source");
        refresh.journal().restore();
        eq(ACCENT, ((ColorDrawable) root.getDrawable(0)).getColor(), "replan restores native later source");
    }

    private static ColorStateList states(int normal, int pressed, int disabled) {
        return new ColorStateList(new int[][]{{-ENABLED}, {PRESSED}, {}}, new int[]{disabled, pressed, normal});
    }

    private static int color(ColorStateList list, int[] state) { return list.getColorForState(state, 0); }

    private static ColorDrawable unwrap(Drawable drawable) {
        while (drawable instanceof DrawableWrapper wrapper) drawable = wrapper.getDrawable();
        return (ColorDrawable) drawable;
    }

    private static MonetDrawableTheme.Plan requirePlan(MonetDrawableTheme theme, Drawable root,
            MonetDrawableTheme.Journal previous) {
        MonetDrawableTheme.Plan plan = theme.plan(root, MAPPER, previous);
        check(plan != null, "expected plan for " + root.getClass().getSimpleName());
        return plan;
    }

    private static void expectFailure(Runnable action) {
        try {
            action.run();
        } catch (IllegalStateException expected) {
            return;
        }
        throw new AssertionError("expected injected native failure");
    }

    private static void eq(int expected, int actual, String message) {
        if (expected != actual) throw new AssertionError(message + ": expected 0x" + Integer.toHexString(expected)
                + ", got 0x" + Integer.toHexString(actual));
    }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }
}
