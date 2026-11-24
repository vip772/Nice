package com.nice.mm.runtime.host.monet;

import android.graphics.ColorMatrixColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.NinePatchDrawable;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.RelativeLayout;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.ui.ProfileDispatchTouchEventLayout;
import com.tencent.mm.ui.widget.listview.PullDownListView;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Exact 3180 ContactInfoUI dpx chrome with opaque two-band and transparent story patches. */
public final class MonetProfileBandChecks {
    private static PullDownListView page(MonetRuntimeChecks.Case c, int rootId) {
        var root = new ProfileDispatchTouchEventLayout(c.app); root.setId(rootId);
        var body = new LinearLayout(c.app); body.setId(0x7f0a49b3);
        var container = new RelativeLayout(c.app);
        var list = new PullDownListView(c.app); list.setId(android.R.id.list);
        root.addView(body); body.addView(container); container.addView(list); c.root.addView(root);
        return list;
    }

    private static int mapGray(float[] matrix, int input) {
        int color = 0xff000000;
        for (int i = 0; i < 3; i++) color |= Math.round(matrix[6*i] * input + matrix[5*i+4]) << (16 - 8*i);
        return color;
    }

    public static void main(String[] args) throws Exception {
        for (boolean nativeDark : new boolean[]{false, true})
            for (boolean paletteDark : new boolean[]{false, true}) run(nativeDark, paletteDark);
        redecodedStoryPatch();
        collectedIcon();
        surfacesOff();
        System.out.println("PASS friend-profile native/forced light/dark: both background bands, text/icon contrast, VAS-like application contexts, image/custom-color protection, story switch and restore");
    }

    private static void run(boolean nativeDark, boolean paletteDark) {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            c.configuration.put(MonetSettings.MODE.id(), paletteDark ? MonetSettings.DARK : MonetSettings.LIGHT);
            c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
            var palette = MonetPalette.custom(0xff6750a4, paletteDark);
            c.app.getResources().drawable(0x7f08118c, new NinePatchDrawable("profile-opaque-light"));
            c.app.getResources().drawable(0x7f08118d, new NinePatchDrawable("profile-opaque-dark"));
            int patch = nativeDark ? 0x7f08118d : 0x7f08118c;
            var list = page(c, 0x7f0a49b4); list.setBackgroundResource(patch); list.setPadding(1,2,3,4);
            var nativePatch = ((NinePatchDrawable) list.getBackground()).fixturePatch();
            Drawable.ConstantState template = list.getBackground().getConstantState();
            var name = new TextView(c.app); name.setTextColor(nativeDark ? 0xffffffff : 0xff000000); list.addView(name);
            var secondary = new TextView(c.app); secondary.setTextColor(0xff777777); list.addView(secondary);
            var custom = new TextView(c.app); custom.setTextColor(0xffd35eaa); list.addView(custom);
            var avatar = new ImageView(c.app); Drawable portrait = new BitmapDrawable(); avatar.setImageDrawable(portrait); list.addView(avatar);
            var action = new LinearLayout(c.app); action.setId(0x7f0a15fa);
            var actionContent = new LinearLayout(c.app); action.addView(actionContent); list.addView(action);
            var actionTitle = new TextView(c.app); actionTitle.setId(0x7f0a6943);
            int nativeBlue = nativeDark ? 0xff7d90a9 : 0xff576b95; actionTitle.setTextColor(nativeBlue);
            var icon = new ImageView(c.app); icon.setId(0x7f0a38f8);
            var glyph = new th5.d();
            var nativeFilter = new android.graphics.PorterDuffColorFilter(nativeBlue, android.graphics.PorterDuff.Mode.SRC_ATOP);
            glyph.setColorFilter(nativeFilter); glyph.setAlpha(255); icon.setImageDrawable(glyph);
            actionContent.addView(icon); actionContent.addView(actionTitle);
            var other = page(c, 0x7f0a49b5); other.setBackgroundResource(patch);
            var unknown = page(c, 0x7f0a49b4); unknown.setBackground(new NinePatchDrawable("unverified-profile-picture"));
            c.enable();
            check(MonetRuntimeChecks.filter(list.getBackground()) instanceof ColorMatrixColorFilter,
                    "friend-profile list must theme the actual shared upper-white/lower-gray patch");
            float[] matrix = ((ColorMatrixColorFilter) MonetRuntimeChecks.filter(list.getBackground())).matrix;
            check(mapGray(matrix, nativeDark ? 25 : 255) == palette.color(Role.SURFACE), "profile avatar/name upper band uses surface");
            check(mapGray(matrix, nativeDark ? 17 : 237) == palette.color(Role.BACKGROUND) && matrix[18] == 1,
                    "profile bottom blank band uses background with unchanged alpha");
            check(((NinePatchDrawable) list.getBackground()).fixturePatch() == nativePatch && list.getPaddingBottom() == 4,
                    "existing nine-patch chunk, image identity and padding are retained");
            check(MonetRuntimeChecks.filter(template.newDrawable(c.app.getResources())) == null, "shared native resource template remains untouched");
            check(name.getTextColors().getDefaultColor() == palette.color(Role.ON_SURFACE)
                    && secondary.getTextColors().getDefaultColor() == palette.color(Role.ON_SURFACE_VARIANT),
                    "opaque profile patch supplies a known paired foreground surface even when mode is forced");
            for (int foreground : new int[]{name.getTextColors().getDefaultColor(), secondary.getTextColors().getDefaultColor(),
                    actionTitle.getTextColors().getDefaultColor(),
                    ((android.graphics.PorterDuffColorFilter) glyph.d.getColorFilter()).color}) {
                check(MonetPalette.contrast(foreground, palette.color(Role.SURFACE)) >= 4.5
                        && MonetPalette.contrast(foreground, palette.color(Role.BACKGROUND)) >= 4.5,
                        "profile normal text and icon remain readable on both opaque bands");
            }
            check(glyph.getColorFilter() == null && glyph.getAlpha() == 255 && icon.fixtureInvalidations > 0,
                    "host SVG inherits null/255 base getters and needs explicit invalidation; actual values come from its Paint");
            check(actionTitle.getTextColors().getDefaultColor() == palette.color(Role.PRIMARY)
                    && ((android.graphics.PorterDuffColorFilter) glyph.d.getColorFilter()).color == palette.color(Role.PRIMARY)
                    && glyph.d.getAlpha() == 255 && icon.getDrawable() == glyph,
                    "only native action-blue text and explicit SVG filter are paired; image identity/alpha stay native");
            check(custom.getTextColors().getDefaultColor() == 0xffd35eaa && avatar.getDrawable() == portrait,
                    "custom profile text and portrait remain unchanged");
            check(MonetRuntimeChecks.filter(other.getBackground()) == null && MonetRuntimeChecks.filter(unknown.getBackground()) == null,
                    "unrelated hierarchy and unknown nine-patch content remain native");
            for (int cycle = 0; cycle < 20; cycle++) {
                list.setBackgroundResource(nativeDark ? 0x7f08118b : 0x7f08118a); c.pump();
                check(MonetRuntimeChecks.filter(list.getBackground()) == null
                        && list.getBackground().getTintList().getDefaultColor() == palette.color(Role.BACKGROUND),
                        "verified transparent story patch preserves alpha and only changes its known bottom band");
                check(name.getTextColors().getDefaultColor() == (nativeDark ? 0xffffffff : 0xff000000)
                        && glyph.d.getColorFilter() == nativeFilter && actionTitle.getTextColors().getDefaultColor() == nativeBlue,
                        "transparent story image never pretends to supply an opaque foreground contrast surface");
                list.setBackgroundResource(patch); c.pump();
                check(MonetRuntimeChecks.filter(list.getBackground()) instanceof ColorMatrixColorFilter, "native story exit reuses the exact opaque patch adapter");
            }
            glyph.setAlpha(203); icon.setImageDrawable(glyph); c.pump();
            check(glyph.d.getAlpha() == 203 && glyph.getAlpha() == 255, "actual SVG Paint alpha is preserved independently from base Drawable getters");
            glyph.setAlpha(255); glyph.setColorFilter(nativeFilter); icon.setImageDrawable(glyph); c.pump();
            var customFilter = new android.graphics.PorterDuffColorFilter(0xffd35eaa, android.graphics.PorterDuff.Mode.SRC_ATOP);
            glyph.setColorFilter(customFilter); icon.setImageDrawable(glyph); c.pump();
            check(glyph.d.getColorFilter() == customFilter, "later custom icon filter supersedes the theme ledger");
            var foreignMode = new android.graphics.PorterDuffColorFilter(nativeBlue, android.graphics.PorterDuff.Mode.SRC_IN);
            glyph.setColorFilter(foreignMode); icon.setImageDrawable(glyph); c.pump();
            check(glyph.d.getColorFilter() == foreignMode, "same blue in an unverified filter mode is preserved");
            Drawable photo = new BitmapDrawable(); icon.setImageDrawable(photo); c.pump();
            check(icon.getDrawable() == photo && photo.getColorFilter() == null, "action icon switched to media retains content and filter");
            glyph.setColorFilter(nativeFilter); icon.setImageDrawable(glyph); c.pump();
            int invalidations = icon.fixtureInvalidations;
            c.disable();
            check(icon.fixtureInvalidations > invalidations, "closing invalidates the current SVG holder without depending on its setter");
            check(glyph.d.getColorFilter() == nativeFilter && glyph.d.getAlpha() == 255, "close restores the exact native action filter and alpha");
            check(list.tags() == 0 && MonetRuntimeChecks.filter(list.getBackground()) == null
                    && name.getTextColors().getDefaultColor() == (nativeDark ? 0xffffffff : 0xff000000),
                    "disable restores native profile bands and foregrounds");
        }
    }

    private static void collectedIcon() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.app.getResources().drawable(0x7f08118c, new NinePatchDrawable("profile-collected"));
            var list = page(c, 0x7f0a49b4); list.setBackgroundResource(0x7f08118c);
            var button = new LinearLayout(c.app); button.setId(0x7f0a15fa); list.addView(button);
            var content = new LinearLayout(c.app); button.addView(content);
            var icon = new ImageView(c.app); icon.setId(0x7f0a38f8); content.addView(icon);
            var glyph = new th5.d();
            var original = new android.graphics.PorterDuffColorFilter(0xff576b95, android.graphics.PorterDuff.Mode.SRC_ATOP);
            glyph.setColorFilter(original); icon.setImageDrawable(glyph); c.enable();
            check(glyph.d.getColorFilter() != original, "collected-image fixture starts with a real paid filter write");
            Object state = icon.getTag(0x7e0f4e41);
            var viewField = state.getClass().getDeclaredField("view"); viewField.setAccessible(true);
            var reference = (java.lang.ref.Reference<?>) viewField.get(state);
            // Deterministic ReferenceQueue delivery double. The cached Drawable stays strongly live.
            icon.setTag(0x7e0f4e41, null); reference.clear(); reference.enqueue();
            var unrelated = new android.view.View(c.app); unrelated.setBackground(new ColorDrawable(0xffffffff));
            c.root.addView(unrelated); c.root.getViewTreeObserver().draw();
            check(glyph.d.getColorFilter() == original, "collected weak view restores its surviving cached SVG before dropping the ledger");
        }
    }

    private static void redecodedStoryPatch() {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
            int drawableId = 0x7f08118c;
            var resources = c.app.getResources();
            resources.drawable(drawableId, new NinePatchDrawable("verified-profile-band"));
            var list = page(c, 0x7f0a49b4);
            list.setBackgroundResource(drawableId);
            var firstPatch = ((NinePatchDrawable) list.getBackground()).fixturePatch();
            c.enable();
            check(MonetRuntimeChecks.filter(list.getBackground()) instanceof ColorMatrixColorFilter,
                    "control profile patch has the two-band filter");

            resources.drawable(drawableId, new NinePatchDrawable("verified-profile-band"));
            var reloaded = (NinePatchDrawable) resources.getDrawable(drawableId);
            check(reloaded.fixturePatch() != firstPatch, "fixture uses a fresh decode of the same profile resource ID");
            list.setBackground(reloaded);
            c.app.configure();
            c.pump();
            check(MonetRuntimeChecks.filter(list.getBackground()) instanceof ColorMatrixColorFilter,
                    "same profile resource ID redecoded with unchanged uiMode must retain its two-band filter");
        }
    }

    private static void surfacesOff() {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.app.getResources().drawable(0x7f08118c, new NinePatchDrawable("profile-surfaces-off"));
            c.configuration.put(MonetSettings.SURFACES.id(), false);
            var list = page(c, 0x7f0a49b4); list.setBackgroundResource(0x7f08118c); c.enable();
            check(MonetRuntimeChecks.filter(list.getBackground()) == null, "surface switch remains independent");
            list.setBackground(new ColorDrawable(0xffe04161)); c.pump(); c.disable();
            check(MonetRuntimeChecks.color(list) == 0xffe04161, "later native semantic background survives disable");
        }
    }
}
