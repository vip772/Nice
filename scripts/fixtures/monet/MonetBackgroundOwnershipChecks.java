package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.graphics.BlendMode;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Real production owner with AOSP colour-semantic JVM doubles, not ART or pixel evidence. */
public final class MonetBackgroundOwnershipChecks {
    private static final int PREFERENCE = 0x7f080f80, CARD = 0x7f0804b6;
    private static void custom(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }
    private static View preference(MonetRuntimeChecks.Case c, Drawable nativeBackground) {
        View view = new View(c.activity); view.setBackground(nativeBackground); c.root.addView(view); return view;
    }
    private static StateListDrawable selector(String label) {
        StateListDrawable result = new StateListDrawable();
        result.addState(new int[]{android.R.attr.state_pressed}, new NinePatchDrawable(label + "-pressed"));
        result.addState(new int[0], new NinePatchDrawable(label + "-normal"));
        return result;
    }
    private static NinePatchDrawable leaf(StateListDrawable selector, int index) {
        return (NinePatchDrawable) selector.getStateDrawable(index);
    }
    public static void main(String[] args) {
        if (args.length > 1) throw new IllegalArgumentException("Expected one background ownership suite");
        String suite = args.length == 0 ? "all" : args[0];
        switch (suite) {
            case "all", "native-first", "native-later", "tint-cleared", "selector-clear", "boundaries", "cached-detach", "null-generated" -> { }
            default -> throw new IllegalArgumentException("Unknown background ownership suite");
        }
        if (suite.equals("all") || suite.equals("native-first")) nativeFirst();
        if (suite.equals("all") || suite.equals("native-later")) nativeLater();
        if (suite.equals("all") || suite.equals("tint-cleared")) tintCleared();
        if (suite.equals("all") || suite.equals("selector-clear")) selectorClear();
        if (suite.equals("all") || suite.equals("boundaries")) boundaries();
        if (suite.equals("all") || suite.equals("cached-detach")) cachedDetach();
        if (suite.equals("all") || suite.equals("null-generated")) nullGenerated();
        System.out.println("PASS exact background colour ownership, native Paint/filter/tint priority, every selector leaf, bounded refusal and cleanup; ART/pixels pending");
    }
    private static void nativeFirst() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var original = (NinePatchDrawable) c.app.getResources().getDrawable(PREFERENCE);
            var filter = new PorterDuffColorFilter(0xff123456, PorterDuff.Mode.SRC_IN);
            original.setColorFilter(filter);
            check(original.getColorFilter() == null && original.getPaint().getColorFilter() == filter,
                    "AOSP NinePatch's inherited getter is not its actual Paint filter");
            var view = preference(c, original); c.enable();
            check(view.getBackground() == original && original.getPaint().getColorFilter() == filter,
                    "initial explicit native Paint filter must not be dropped by palette cloning");
            c.disable();
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var original = c.app.getResources().getDrawable(PREFERENCE);
            var tint = ColorStateList.valueOf(0xff123456); original.mutate(); original.setTintList(tint);
            var view = preference(c, original); c.enable();
            check(view.getBackground() == original && original.getTintList() == tint, "initial native tint remains authoritative");
        }
    }
    private static void nativeLater() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var view = preference(c, c.app.getResources().getDrawable(PREFERENCE)); c.enable();
            var owned = (NinePatchDrawable) view.getBackground();
            check(owned.getTintList() != null, "control background is coloured");
            owned.setAlpha(83); owned.setLevel(5173);
            var filter = new PorterDuffColorFilter(0xff123456, PorterDuff.Mode.SRC_IN);
            owned.setColorFilter(filter); c.pump(); c.app.resume(c.activity); c.pump(); c.disable();
            check(view.getBackground() == owned && owned.getPaint().getColorFilter() == filter,
                    "later native explicit filter survives invalidation/resume/disable without whole-state replacement");
            check(owned.getTintList() == null && owned.getAlpha() == 83 && owned.getLevel() == 5173,
                    "compare restore removes only Nice tint while retaining later alpha/level");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c); var view = preference(c, c.app.getResources().getDrawable(PREFERENCE)); c.enable();
            var owned = view.getBackground(); var nativeTint = ColorStateList.valueOf(0xff123456);
            owned.setTintList(nativeTint); c.pump(); c.app.resume(c.activity); c.pump(); c.disable();
            check(view.getBackground() == owned && owned.getTintList() == nativeTint,
                    "later custom native tint must not be stolen or erased");
        }
    }
    private static void tintCleared() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c); var view = preference(c, c.app.getResources().getDrawable(PREFERENCE)); c.enable();
            for (int i = 0; i < 24; i++) {
                Drawable before = view.getBackground(); check(before.getTintList() != null, "control native patch has tint");
                before.setTintList(null); c.pump();
                check(view.getBackground().getTintList() != null,
                        "same-instance native tint reset must recover on the existing invalidation/draw boundary: " + i);
                c.app.resume(c.activity); c.pump();
            }
            c.disable(); check(view.getBackground().getTintList() == null, "close removes recovered palette tint");
            check(c.resources.errors.isEmpty(), "background reset recovery has no errors");
        }
    }
    private static void selectorClear() {
        // This proves why root tint is not rendering evidence: the real container flag
        // suppresses root tint on a fresh state, even after clearColorFilter(null).
        var nativeSelector = selector("priority-control"); nativeSelector.clearColorFilter();
        nativeSelector.setTintList(ColorStateList.valueOf(0xff6750a4));
        nativeSelector.setState(new int[]{android.R.attr.state_pressed});
        check(nativeSelector.getTintList() != null && nativeSelector.getCurrent().getTintList() == null,
                "AOSP container clear-filter flag can leave an entered leaf uncoloured despite a non-null root tint");
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c); var resources = c.app.getResources();
            var original = selector("verified-card-clear-filter"); original.clearColorFilter(); resources.drawable(CARD, original);
            var chat = new ViewGroup(c.activity); chat.setId(0x7f0a0f67); c.root.addView(chat);
            var view = new ViewGroup(c.activity); view.setBackground(resources.getDrawable(CARD)); chat.addView(view); c.enable();
            var coloured = (StateListDrawable) view.getBackground();
            for (int i = 0; i < 2; i++) check(leaf(coloured, i).getTintList() != null,
                    "Nice writes every verified selector leaf, not just the currently selected one");
            for (int round = 0; round < 24; round++) {
                coloured.setState(round % 2 == 0 ? new int[]{android.R.attr.state_pressed} : new int[0]);
                check(coloured.getCurrent().getTintList() != null
                        && ((NinePatchDrawable) coloured.getCurrent()).getPaint().getColorFilter() == null,
                        "entered selector state has actual leaf tint and no overriding filter: " + round);
            }
            var nativeFilter = new PorterDuffColorFilter(0xff123456, PorterDuff.Mode.SRC_IN);
            var changedLeaf = leaf(coloured, 0); changedLeaf.setColorFilter(nativeFilter); c.pump(); c.disable();
            check(changedLeaf.getPaint().getColorFilter() == nativeFilter && changedLeaf.getTintList() == null,
                    "non-current leaf native filter survives partial compare restore");
            check(leaf(coloured, 1).getTintList() == null, "other owned selector leaf restores independently");
        }
    }
    private static void cachedDetach() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c); var view = preference(c, c.app.getResources().getDrawable(PREFERENCE)); c.enable();
            var cached = view.getBackground(); var exported = cached.getConstantState();
            check(cached.getTintList() != null, "cached background control is coloured");
            cached.setAlpha(83); cached.setLevel(5173);
            var replacement = new NinePatchDrawable("untrusted-replacement"); view.setBackground(replacement); c.pump(); c.disable();
            check(view.getBackground() == replacement && replacement.getTintList() == null,
                    "retiring cached background must never replace or colour the new native background");
            check(cached.getTintList() == null && exported.newDrawable(c.app.getResources()).getTintList() == null,
                    "detached native cached copy and its exported ConstantState must not retain Nice tint");
            check(cached.getAlpha() == 83 && cached.getLevel() == 5173, "detached restore retains latest instance presentation");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var canvas = new com.tencent.mm.ui.chatting.ChattingImageBGView(c.activity); canvas.setId(0x7f0a0f66);
            canvas.setImageDrawable(new android.graphics.drawable.ColorDrawable(0xffededed)); c.root.addView(canvas); c.enable();
            var cached = (android.graphics.drawable.ColorDrawable) canvas.getDrawable();
            check(cached.getColor() != 0xffededed, "cached canvas control is coloured"); cached.setAlpha(73); cached.setLevel(811);
            // ColorDrawable reports its effective integer-scaled alpha (255*73>>8=72),
            // not the setAlpha input. Preserve the observed native presentation exactly.
            int nativeAlpha = cached.getAlpha();
            var photo = new android.graphics.drawable.BitmapDrawable(); canvas.setImageDrawable(photo); c.pump(); c.disable();
            check(canvas.getDrawable() == photo, "cached canvas colour restore must never replace the new user image");
            check((cached.getColor() & 0xffffff) == 0xededed && cached.getAlpha() == nativeAlpha && cached.getLevel() == 811,
                    "detached cached canvas restores only Nice RGB while keeping later alpha/level: color="
                            + Integer.toHexString(cached.getColor()) + ",alpha=" + cached.getAlpha() + ",level=" + cached.getLevel());
            cached.setAlpha(255);
            check(cached.getAlpha() == 255, "restoration must retain the native base alpha for a later host alpha change");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var canvas = new com.tencent.mm.ui.chatting.ChattingImageBGView(c.activity); canvas.setId(0x7f0a0f66);
            var nativeColor = new android.graphics.drawable.ColorDrawable(0x80ededed); nativeColor.setAlpha(93);
            int nativeAlpha = nativeColor.getAlpha();
            canvas.setImageDrawable(nativeColor); c.root.addView(canvas); c.enable();
            var applied = (android.graphics.drawable.ColorDrawable) canvas.getDrawable();
            check(applied.getAlpha() == nativeAlpha, "initial canvas clone retains separate native base/use alpha");
            c.disable();
            check(applied.getAlpha() == nativeAlpha && (applied.getColor() & 0xffffff) == 0xededed,
                    "canvas close restores RGB without changing effective native alpha");
            applied.setAlpha(255);
            check(applied.getAlpha() == 128, "future alpha change retains the native translucent base alpha");
        }
    }
    private static void nullGenerated() {
        for (int kind = 0; kind < 3; kind++) try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var page = new com.tencent.mm.ui.ProfileDispatchTouchEventLayout(c.activity); page.setId(0x7f0a5403);
            var host = new com.tencent.mm.view.TouchableLayout(c.activity); host.setId(0x7f0a6c40);
            var list = new com.tencent.mm.ui.widget.listview.PullDownListView(c.activity); list.setId(android.R.id.list);
            host.addView(list); page.addView(host); c.root.addView(page);
            check(host.getBackground() == null, "native separate story parent has no background"); c.enable();
            var generated = host.getBackground(); check(generated instanceof android.graphics.drawable.ColorDrawable,
                    "control separate story parent receives the generated opaque palette background");
            var tint = ColorStateList.valueOf(0xff123456);
            var filter = new PorterDuffColorFilter(0xff123456, PorterDuff.Mode.SRC_IN);
            if (kind == 1) generated.setTintList(tint);
            if (kind == 2) generated.setColorFilter(filter);
            c.pump(); c.disable();
            if (kind == 0) check(host.getBackground() == null, "fully owned generated background restores the original null");
            else check(host.getBackground() == generated && (kind == 1 ? generated.getTintList() == tint : generated.getColorFilter() == filter),
                    "host tint/filter adoption of a generated background must prevent whole-value null restoration: " + kind);
        }
    }
    private static void boundaries() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c); var view = preference(c, c.app.getResources().getDrawable(PREFERENCE));
            AutoCloseable refusal = c.resources.cacheBytes.reserve("monet_color", c.resources.definition.budget().cacheBytes());
            try {
                c.enable(); check(view.getBackground().getTintList() == null, "budget refusal leaves native colours unwritten");
            } finally {
                try { refusal.close(); } catch (Exception failure) { throw new AssertionError(failure); }
            }
            c.app.resume(c.activity); c.pump(); check(view.getBackground().getTintList() != null, "real later event retries after refusal");
            var owned = view.getBackground(); owned.fixtureFailInvalidation = true; c.disable();
            check(!c.resources.errors.isEmpty(), "restore invalidation failure remains reported");
            owned.fixtureFailInvalidation = false; c.disable();
            check(owned.getTintList() == null, "colour restoration retry keeps and completes its obligation");
        }
    }
}
