package com.nice.mm.runtime.host.monet;

import android.graphics.ColorMatrixColorFilter;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.NinePatchDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.ui.ProfileDispatchTouchEventLayout;
import com.tencent.mm.ui.widget.listview.PullDownListView;
import java.util.ArrayList;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Exact previously verified resource identities reused after configuration/template replacement.
 * The resource cache and rendering platform are JVM doubles, not claimed device execution. */
public final class MonetResourceReuseChecks {
    private static final int OPAQUE = 0x7f08118c, TRANSPARENT = 0x7f08118a;
    private static final int PREFERENCE = 0x7f080f80, CARD = 0x7f0804b6;

    public static void main(String[] args) throws Exception {
        if (args.length == 0 || args[0].equals("backgrounds")) backgrounds();
        if (args.length == 0 || args[0].equals("cards")) cards();
        if (args.length == 0 || args[0].equals("bounds")) sharedBounds();
        if (args.length == 0 || args[0].equals("presentation")) instancePresentation();
        if (args.length == 0 || args[0].equals("conflicts")) sourceConflicts();
        System.out.println("PASS verified resource identity reuse: profile/story/preference/card, exact scope, native filters, handoff, palette and close; ART/pixels pending");
    }

    private static void custom(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
    }

    private static PullDownListView profile(MonetRuntimeChecks.Case c) {
        var root = new ProfileDispatchTouchEventLayout(c.activity); root.setId(0x7f0a49b4);
        var body = new LinearLayout(c.activity); body.setId(0x7f0a49b3);
        var container = new RelativeLayout(c.activity);
        var list = new PullDownListView(c.activity); list.setId(android.R.id.list);
        root.addView(body); body.addView(container); container.addView(list); c.root.addView(root);
        return list;
    }

    private static Drawable cloneNative(Drawable.ConstantState original, MonetRuntimeChecks.Case c) {
        return original.newDrawable(c.app.getResources());
    }

    private static void backgrounds() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var resources = c.app.getResources();
            resources.drawable(OPAQUE, new NinePatchDrawable("old-verified-profile-two-band"));
            var opaque = profile(c); opaque.setBackgroundResource(OPAQUE);
            var transparent = profile(c); transparent.setBackgroundResource(TRANSPARENT);
            var preference = new View(c.activity); preference.setBackgroundResource(PREFERENCE); c.root.addView(preference);
            var opaqueState = opaque.getBackground().getConstantState();
            var transparentState = transparent.getBackground().getConstantState();
            var preferenceState = preference.getBackground().getConstantState();
            c.enable();
            check(MonetRuntimeChecks.filter(opaque.getBackground()) instanceof ColorMatrixColorFilter, "baseline profile has two-band mapping");
            check(transparent.getBackground().getTintList() != null && preference.getBackground().getTintList() != null,
                    "baseline transparent story and preference resources have verified mappings");

            resources.drawable(OPAQUE, new NinePatchDrawable("fresh-verified-profile-two-band"));
            resources.drawable(TRANSPARENT, new NinePatchDrawable("fresh-verified-profile-transparent"));
            resources.drawable(PREFERENCE, new NinePatchDrawable("fresh-verified-preference"));
            c.app.configure(); c.pump();
            int loads = resources.drawableLoads;
            for (int round = 0; round < 24; round++) {
                opaque.setBackground(cloneNative(opaqueState, c));
                transparent.setBackground(cloneNative(transparentState, c));
                preference.setBackground(cloneNative(preferenceState, c));
                c.pump();
                check(MonetRuntimeChecks.filter(opaque.getBackground()) instanceof ColorMatrixColorFilter,
                        "previously verified profile two-band patch remains recognized after templates replace its identity: " + round);
                check(transparent.getBackground().getTintList() != null && preference.getBackground().getTintList() != null,
                        "previously verified transparent and preference patches survive native cache reuse: " + round);
            }
            check(resources.drawableLoads == loads, "native clone rebinds do not trigger resource decoding on draw/main");
            MonetSurfaceHandoff.suspendBackground(opaque);
            check(MonetRuntimeChecks.filter(opaque.getBackground()) == null, "handoff yields the original profile patch");
            MonetSurfaceHandoff.resumeBackground(opaque); c.pump();
            check(MonetRuntimeChecks.filter(opaque.getBackground()) instanceof ColorMatrixColorFilter,
                    "handoff after template replacement cannot lose profile provenance");
            c.configuration.put(MonetSettings.SEED.id(), "#386A20");
            MonetServices.configurePalette(c.app, c.configuration); c.pump();
            check(MonetRuntimeChecks.filter(opaque.getBackground()) instanceof ColorMatrixColorFilter,
                    "changing palette reuses original verified profile identity rather than losing both bands");
            var unknown = new NinePatchDrawable("not-a-verified-native-resource");
            transparent.setBackground(unknown); c.pump();
            check(transparent.getBackground() == unknown && unknown.getTintList() == null,
                    "matching profile structure alone cannot authorize unknown artwork");
            var foreign = new View(c.activity); foreign.setBackground(cloneNative(transparentState, c)); c.root.addView(foreign); c.pump();
            check(foreign.getBackground().getTintList() == null, "transparent story role remains constrained to exact verified list hierarchy");
            c.disable();
            check(MonetRuntimeChecks.filter(opaque.getBackground()) == null && preference.getBackground().getTintList() == null,
                    "close restores old native cache objects without modifying their templates");
            check(MonetRuntimeChecks.filter(opaqueState.newDrawable(resources)) == null && preferenceState.newDrawable(resources).getTintList() == null,
                    "verified native ConstantState templates stay unmodified");
        }
        System.out.println("PASS 24 profile/transparent/preference native reuses, scope/unknown protection, handoff, palette change and cleanup");
    }

    private static void sourceConflicts() {
        for (boolean cardConflict : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var resources = c.app.getResources();
            resources.drawable(PREFERENCE, new NinePatchDrawable("native-source-A"));
            var originalView = new View(c.activity); originalView.setBackgroundResource(PREFERENCE); c.root.addView(originalView);
            var nativeA = originalView.getBackground().getConstantState(); c.enable();
            check(originalView.getBackground().getTintList() != null, "source conflict control starts with verified SURFACE");
            resources.drawable(PREFERENCE, new NinePatchDrawable("native-source-B"));
            resources.drawable(cardConflict ? CARD : OPAQUE, cloneNative(nativeA, c));
            c.app.configure(); c.pump();
            View target;
            if (cardConflict) {
                var chat = new ViewGroup(c.activity); chat.setId(0x7f0a0f67); c.root.addView(chat);
                target = new ViewGroup(c.activity); chat.addView(target);
            } else target = profile(c);
            Drawable conflicting = cloneNative(nativeA, c); target.setBackground(conflicting); c.pump();
            check(target.getBackground() == conflicting && conflicting.getTintList() == null && MonetRuntimeChecks.filter(conflicting) == null,
                    "first cross-kind native identity conflict must remain UNKNOWN, card=" + cardConflict);
            check(originalView.getBackground().getTintList() == null,
                    "current resource conflict also releases an already owned old background");
            if (!cardConflict) {
                Drawable nativeB = resources.getDrawable(PREFERENCE);
                var other = new View(c.activity); other.setBackground(nativeB); c.root.addView(other); c.pump();
                resources.drawable(OPAQUE, new NinePatchDrawable("different-opaque-C"));
                resources.drawable(PREFERENCE, cloneNative(nativeA, c));
                resources.drawable(0x7f080f81, nativeB.getConstantState().newDrawable(resources));
                c.app.configure(); c.pump();
                for (int order = 0; order < 3; order++) {
                    var selector = new StateListDrawable();
                    Drawable known = nativeB.getConstantState().newDrawable(resources);
                    Drawable unknown = cloneNative(nativeA, c);
                    selector.addState(new int[]{android.R.attr.state_pressed}, order == 0 ? unknown
                            : order == 1 ? known : new NinePatchDrawable("missing-source"));
                    selector.addState(new int[0], order == 0 ? known : unknown);
                    var mixed = new View(c.activity); mixed.setBackground(selector); c.root.addView(mixed); c.pump();
                    check(mixed.getBackground() == selector && selector.getTintList() == null && MonetRuntimeChecks.filter(selector) == null,
                            "UNKNOWN cannot be hidden by missing/mismatched earlier selector leaves, order=" + order);
                }
            }
            c.disable();
        }
        System.out.println("PASS SURFACE-to-Story/card first conflicts, already owned rollback, both selector orders and missing-first UNKNOWN priority");
    }

    private static void instancePresentation() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var view = new View(c.activity);
            Drawable nativeBackground = c.app.getResources().getDrawable(PREFERENCE);
            nativeBackground.setAlpha(171); nativeBackground.setLevel(3791);
            var original = nativeBackground.getConstantState();
            Drawable independent = original.newDrawable(c.app.getResources());
            check(independent.getAlpha() == 255 && independent.getLevel() == 0,
                    "the double models AOSP instance Paint alpha/Drawable level outside ConstantState");
            view.setBackground(nativeBackground); c.root.addView(view); c.enable();
            check(view.getBackground().getTintList() != null && view.getBackground().getAlpha() == 171
                    && view.getBackground().getLevel() == 3791,
                    "themed native patch clone preserves instance alpha and level, not only ConstantState");
            view.getBackground().setAlpha(89); view.getBackground().setLevel(8123);
            MonetSurfaceHandoff.suspendBackground(view);
            check(view.getBackground().getTintList() == null && view.getBackground().getAlpha() == 89
                    && view.getBackground().getLevel() == 8123,
                    "handoff restores native colors while retaining latest host instance presentation");
            MonetSurfaceHandoff.resumeBackground(view); c.pump();
            check(view.getBackground().getTintList() != null && view.getBackground().getAlpha() == 89
                    && view.getBackground().getLevel() == 8123, "resumed native clone keeps current presentation");
            view.getBackground().setAlpha(63); view.getBackground().setLevel(6234); c.disable();
            check(view.getBackground().getTintList() == null && view.getBackground().getAlpha() == 63
                    && view.getBackground().getLevel() == 6234, "disable never resets later native alpha/level to template defaults");
        }
        System.out.println("PASS AOSP instance alpha/level on native clone, later native writes, handoff/resume and close");
    }

    private static void sharedBounds() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var resources = c.app.getResources();
            resources.drawable(OPAQUE, new NinePatchDrawable("bounded-profile"));
            resources.drawable(CARD, selector("bounded-card"));
            var list = profile(c); list.setBackgroundResource(OPAQUE);
            var chat = new ViewGroup(c.activity); chat.setId(0x7f0a0f67); c.root.addView(chat);
            var card = new ViewGroup(c.activity); card.setBackgroundResource(CARD); chat.addView(card);
            c.enable();
            var installed = MonetServices.class.getDeclaredField("installed"); installed.setAccessible(true);
            Object owner = installed.get(null);
            var field = MonetServices.class.getDeclaredField("bubblePatchRoles"); field.setAccessible(true);
            var sources = (java.util.Map<?, ?>) field.get(owner);
            check(sources.size() >= 3, "profile and both card leaves use the same paid source index");
            var held = new ArrayList<com.tencent.mm.ui.widget.MMNeat7extView>();
            for (int i = 0; i < 2100; i++) held.add(new com.tencent.mm.ui.widget.MMNeat7extView(c.activity,
                    new fixture.XmlBubbleAttributes(0x7f0804b5, 0x7f0a0f77, new NinePatchDrawable("bounded-body-" + i))));
            check(sources.size() == 2048, "all verified resource categories together are capped at 2048 identities");
            check(c.resources.cacheBytes.used() <= c.resources.definition.budget().cacheBytes(),
                    "mixed source roles cannot escape the existing total cache budget");
            c.disable();
            check(sources.isEmpty() && c.resources.cacheBytes.used() == 0, "close clears mixed sources and releases the single reservation");
        }
        System.out.println("PASS one shared 2048-source bound and declared total cache charge across profile/cards/bubbles");
    }

    private static StateListDrawable selector(String label) {
        var drawable = new StateListDrawable();
        drawable.addState(new int[]{android.R.attr.state_pressed}, new NinePatchDrawable(label + "-pressed"));
        drawable.addState(new int[0], new NinePatchDrawable(label + "-normal"));
        return drawable;
    }

    private static void cards() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var resources = c.app.getResources(); resources.drawable(CARD, selector("old-verified-card"));
            var chat = new ViewGroup(c.activity); chat.setId(0x7f0a0f67); c.root.addView(chat);
            var card = new ViewGroup(c.activity); card.setBackgroundResource(CARD); chat.addView(card);
            var original = card.getBackground().getConstantState(); c.enable();
            check(card.getBackground().getTintList() != null, "baseline native card is recognized");
            resources.drawable(CARD, selector("fresh-verified-card")); c.app.configure(); c.pump();
            int loads = resources.drawableLoads;
            for (int round = 0; round < 24; round++) {
                card.setBackground(cloneNative(original, c)); c.pump();
                var tint = card.getBackground().getTintList();
                check(tint != null && tint.getDefaultColor() == MonetPalette.custom(0xff6750a4, false).color(MonetPalette.Role.BUBBLE_INCOMING),
                        "verified native card selector preserves every child role after template replacement: " + round);
                check(tint.isStateful(), "cached card keeps its native pressed/normal presentation");
            }
            check(resources.drawableLoads == loads, "card reuse does not decode resources on main");
            var decoy = new ViewGroup(c.activity); decoy.setBackground(cloneNative(original, c)); c.root.addView(decoy);
            var mixed = selector("unknown-card");
            mixed.addState(new int[]{android.R.attr.state_selected}, new NinePatchDrawable("unknown-extra-state"));
            var unknown = new ViewGroup(c.activity); unknown.setBackground(mixed); chat.addView(unknown);
            var filtered = cloneNative(original, c);
            var nativeFilter = new PorterDuffColorFilter(0xff123456, PorterDuff.Mode.SRC_IN); filtered.setColorFilter(nativeFilter);
            card.setBackground(filtered); c.pump();
            check(decoy.getBackground().getTintList() == null && unknown.getBackground() == mixed && mixed.getTintList() == null,
                    "known card pixels outside chat and unknown selector leaves cannot borrow provenance");
            check(card.getBackground() == filtered && MonetRuntimeChecks.filter(filtered) == nativeFilter,
                    "later native filter remains authoritative");
            card.setBackground(cloneNative(original, c)); c.pump(); c.disable();
            check(card.getBackground().getTintList() == null && original.newDrawable(resources).getTintList() == null,
                    "close compare-restores cached card without changing original resource state");
        }
        System.out.println("PASS 24 cached card rebinds, selector state semantics, outside-chat/unknown/filter rejection and close");
    }
}
