package com.nice.mm.runtime.host.monet;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffColorFilter;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowManager;
import android.view.WindowManagerImpl;
import android.widget.LinearLayout;
import android.widget.TextView;
import androidx.recyclerview.widget.RecyclerView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import fixture.Hooks;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Verified 3180 bon/boo: backgroundless LinearLayout -> RecyclerView m8z with fh
 * (black, 8dp corners, 5dp padding) -> TextView jh0 with style na (white, 14sp)
 * and ?android:selectableItemBackground. au5.s/o and ut5.g/f share these resources.
 * Ripple color/mask/content are explicit Android-theme samples, not a claim about
 * one device's resolved theme. JVM color inputs and callbacks do not prove HWUI,
 * actual text editing, clipboard behavior, native ART hooks or rendered pixels.
 */
public final class MonetEditMenuChecks {
    private static final int MENU = 0x7f0a5bec, ITEM = 0x7f0a48cc, FH = 0x7f08021d;
    private static final int WHITE = 0xffffffff, BLACK = 0xff000000;
    private static final int ENABLED = 16842910, PRESSED = 16842919;
    private static final int[] NORMAL = {ENABLED}, PRESS = {ENABLED, PRESSED}, DISABLED = {};
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        MonetRuntimeChecks.check(value, reason);
    }
    private record Menu(LinearLayout root, ViewGroup list, List<TextView> items,
                        List<RippleDrawable> ripples, List<Object> tags, List<CharSequence> labels,
                        List<ColorStateList> colors, List<View> clicked) { }
    private static MonetPalette configure(MonetRuntimeChecks.Case c, boolean hostDark, String mode) {
        c.app.getResources().getConfiguration().uiMode = hostDark ? 32 : 16;
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        c.configuration.put(MonetSettings.MODE.id(), mode);
        boolean paletteDark = mode.equals(MonetSettings.DARK) || mode.equals(MonetSettings.AUTO) && hostDark;
        return MonetPalette.custom(0xff6750a4, paletteDark);
    }
    private static GradientDrawable nativePanel() {
        var panel = new GradientDrawable(); panel.setColor(BLACK); panel.setCornerRadius(8f); return panel;
    }
    private static Menu menu(MonetRuntimeChecks.Case c, Drawable content, boolean mask) {
        return menu(c, content, mask, true, MENU, ITEM);
    }
    private static Menu menu(MonetRuntimeChecks.Case c, Drawable content, boolean mask,
                             boolean recycler, int menuId, int itemId) {
        Context context = c.app;
        c.app.getResources().drawable(FH, nativePanel());
        var root = new LinearLayout(context);
        ViewGroup list = recycler ? new RecyclerView(context) : new LinearLayout(context);
        list.setId(menuId); list.setBackgroundResource(FH); list.setPadding(5, 5, 5, 5); root.addView(list);
        var items = new ArrayList<TextView>(); var ripples = new ArrayList<RippleDrawable>();
        var tags = new ArrayList<Object>(); var labels = new ArrayList<CharSequence>();
        var colors = new ArrayList<ColorStateList>(); var clicked = new ArrayList<View>();
        for (int index = 0; index < 5; index++) {
            var item = new TextView(context); item.setId(itemId);
            // Explicit, low-alpha selectable-feedback sample; content/mask remain separate.
            var ripple = new RippleDrawable(ColorStateList.valueOf(0x1f000000), content,
                    mask ? new ColorDrawable(WHITE) : null);
            item.setBackground(ripple); item.setTextColor(WHITE);
            CharSequence label = new String("operation-" + index); Object tag = new Object();
            item.setText(label); item.setTag(tag); item.setOnClickListener(clicked::add);
            list.addView(item); items.add(item); ripples.add(ripple); tags.add(tag); labels.add(label);
            colors.add(item.getTextColors());
        }
        return new Menu(root, list, items, ripples, tags, labels, colors, clicked);
    }
    private static WindowManagerImpl open(MonetRuntimeChecks.Case c, Menu menu) {
        var manager = new WindowManagerImpl(null); var params = new WindowManager.LayoutParams();
        params.token = c.root.getWindowToken(); manager.addView(menu.root(), params); c.pump(); return manager;
    }
    private static int panel(Menu menu) {
        return ((GradientDrawable) menu.list().getBackground()).getColor().getDefaultColor();
    }
    private static void paired(Menu menu, MonetPalette palette, String reason) {
        int surface = panel(menu);
        check(surface == palette.color(Role.SURFACE), reason + ": fh black fill maps to SURFACE");
        check(((GradientDrawable) menu.list().getBackground()).getCornerRadius() == 8f
                && menu.list().getPaddingLeft() == 5 && menu.list().getPaddingBottom() == 5,
                reason + ": native 8dp corners and 5dp padding remain");
        for (int index = 0; index < menu.items().size(); index++) {
            TextView item = menu.items().get(index);
            int color = item.getTextColors().getDefaultColor();
            check(color == palette.color(Role.ON_SURFACE) && MonetPalette.contrast(color, surface) >= 4.5,
                    reason + ": selected text operation has readable paired foreground " + index);
            check(item == menu.list().getChildAt(index) && item.getParent() == menu.list()
                    && item.getTag() == menu.tags().get(index) && item.getText() == menu.labels().get(index),
                    reason + ": native row, label and tag identity remain " + index);
            check(item.getBackground() == menu.ripples().get(index), reason + ": selectable feedback object remains " + index);
        }
    }
    private static void nativeMenu(Menu menu, String reason) {
        check(panel(menu) == BLACK, reason + ": fh original black restored");
        for (int index = 0; index < menu.items().size(); index++) {
            var item = menu.items().get(index);
            check(item.getTextColors() == menu.colors().get(index) && item.getBackground() == menu.ripples().get(index),
                    reason + ": exact native text table and selectable background restored " + index);
            check(item.tags() == 0 && item.getTag() == menu.tags().get(index),
                    reason + ": module ownership removed while native tag survives " + index);
        }
    }
    private static void pairModes() {
        for (boolean hostDark : List.of(false, true)) for (String mode : List.of(MonetSettings.AUTO, MonetSettings.LIGHT, MonetSettings.DARK))
                try (var c = new MonetRuntimeChecks.Case()) {
            var palette = configure(c, hostDark, mode); c.enable();
            var menu = menu(c, null, true); var manager = open(c, menu);
            paired(menu, palette, "hostDark=" + hostDark + ",mode=" + mode);
            manager.removeView(menu.root()); Handler.drain(); nativeMenu(menu, "dismiss " + hostDark + "/" + mode);
            c.disable();
        }
        System.out.println("PASS edit menu: verified bon/boo/fh/na with host light/dark and AUTO/LIGHT/DARK palettes, contrast, native row/tag/label/ripple identity and dismiss restoration");
    }
    private static int composite(int foreground, int background) {
        int alpha = foreground >>> 24, rgb = 0;
        for (int shift = 0; shift < 24; shift += 8)
            rgb |= (((foreground >>> shift & 255) * alpha + (background >>> shift & 255) * (255 - alpha) + 127) / 255) << shift;
        return 0xff000000 | rgb;
    }
    private static void statesAndNativeWrites() throws Exception {
        Method setter = TextView.class.getMethod("setTextColor", ColorStateList.class);
        for (boolean dark : List.of(false, true)) try (var c = new MonetRuntimeChecks.Case()) {
            var palette = configure(c, false, dark ? MonetSettings.DARK : MonetSettings.LIGHT); c.enable();
            var menu = menu(c, new ColorDrawable(0), true); var manager = open(c, menu);
            paired(menu, palette, "safe transparent Ripple content");
            var item = menu.items().get(0); var ripple = menu.ripples().get(0);
            // na itself is plain white. This table is an explicit subsequent native state write.
            var nativeStates = new ColorStateList(new int[][]{{-ENABLED}, {PRESSED}, {}},
                    new int[]{0x66ffffff, 0xffffffff, 0xffffffff});
            int calls = Hooks.calls.getOrDefault(setter, 0); item.setTextColor(nativeStates);
            check(Hooks.calls.getOrDefault(setter, 0) == calls + 1, "native state-list setter executes exactly once");
            ColorStateList mapped = item.getTextColors();
            check(mapped.specs() == nativeStates.specs() && mapped.colors().length == 3,
                    "native state order/spec identity and complete table survive mapping");
            check((mapped.getColorForState(DISABLED, 0) >>> 24) == 0x66
                    && (mapped.getColorForState(PRESS, 0) >>> 24) == 255,
                    "disabled and pressed native alpha survive mapping");
            item.setPressed(true); c.pump();
            check(item.isPressed() && item.getBackground() == ripple
                    && Arrays.equals(ripple.getState(), item.getDrawableState()),
                    "press state reaches the original selectable background without replacing it");
            int fill = panel(menu), pressed = mapped.getColorForState(PRESS, 0);
            int feedback = ripple.testRippleColor().getDefaultColor();
            check(MonetPalette.contrast(pressed, composite(feedback, fill)) >= 4.5,
                    "opaque pressed text remains readable over explicit low-alpha feedback sample");
            item.setPressed(false); item.setEnabled(false); c.pump();
            check(!item.isEnabled() && item.getTextColors().getColorForState(DISABLED, 0) == mapped.getColorForState(DISABLED, 0),
                    "native disabled state remains disabled with its mapped color table");
            item.setEnabled(true);
            check(item.performClick() && menu.clicked().equals(List.of(item)), "native click callback receives the same item once");
            int semantic = 0xffdb3028; item.setTextColor(semantic); c.pump();
            check(item.getTextColors().getDefaultColor() == semantic, "later native semantic foreground remains authoritative");
            var replacement = new BitmapDrawable(); item.setBackground(replacement); c.pump();
            c.disable();
            check(item.getTextColors().getDefaultColor() == semantic && item.getBackground() == replacement
                    && item.getTag() == menu.tags().get(0), "disable preserves native foreground/background/tag written after styling");
            check(item.performClick() && menu.clicked().equals(List.of(item, item)), "same native click callback survives module close");
            manager.removeView(menu.root()); Handler.drain();
        }
        System.out.println("PASS edit menu: safe static content, native state-list/pressed/disabled alpha, exactly-once setter and click, semantic host writes and background replacement survive close");
    }
    private static void leafTintBoundaries() {
        // This host-write boundary is independent of the screenshot's unresolved device theme.
        // SRC_IN black tint determines actual pixels even when a leaf's base fill is white.
        var failures = new AssertionError("Edit-menu native leaf tint boundaries");
        for (boolean gradient : List.of(false, true)) {
            String kind = gradient ? "GradientDrawable" : "ColorDrawable";
            try (var c = new MonetRuntimeChecks.Case()) {
                configure(c, false, MonetSettings.LIGHT); c.enable();
                var menu = menu(c, null, true); var leaves = new ArrayList<Drawable>();
                var tint = ColorStateList.valueOf(BLACK);
                for (var item : menu.items()) {
                    Drawable leaf;
                    if (gradient) {
                        var shape = new GradientDrawable(); shape.setColor(WHITE); leaf = shape;
                    } else leaf = new ColorDrawable(WHITE);
                    leaf.setTintList(tint); leaves.add(leaf);
                    item.setBackground(new RippleDrawable(ColorStateList.valueOf(0x1f000000), leaf, new ColorDrawable(WHITE)));
                }
                var manager = open(c, menu);
                try {
                    for (int index = 0; index < menu.items().size(); index++) {
                        check(leaves.get(index).getTintList() == tint, kind + ": native leaf tint remains authoritative");
                        check(menu.items().get(index).getTextColors() == menu.colors().get(index),
                                kind + ": opaque black native leaf tint cannot be mistaken for its white base fill");
                    }
                    c.disable();
                    for (var leaf : leaves) check(leaf.getTintList() == tint, kind + ": close preserves native leaf tint");
                } finally { manager.removeView(menu.root()); Handler.drain(); }
            } catch (AssertionError failure) {
                System.err.println("FAIL edit menu native leaf tint: " + kind + ": " + failure.getMessage());
                failures.addSuppressed(failure);
            }
        }
        if (failures.getSuppressed().length != 0) throw failures;
        System.out.println("PASS edit menu: opaque native ColorDrawable/GradientDrawable leaf tint blocks unproven static-content contrast inference");
    }
    private static void boundaries() {
        leafTintBoundaries();
        for (String boundary : List.of("unknown-content", "native-tint", "native-filter", "wrong-list-id", "wrong-item-id", "wrong-list-class"))
                try (var c = new MonetRuntimeChecks.Case()) {
            configure(c, false, MonetSettings.LIGHT); c.enable();
            Drawable content = boundary.equals("unknown-content") ? new BitmapDrawable() : null;
            var menu = menu(c, content, true, !boundary.equals("wrong-list-class"),
                    boundary.equals("wrong-list-id") ? MENU + 1 : MENU,
                    boundary.equals("wrong-item-id") ? ITEM + 1 : ITEM);
            for (var item : menu.items()) {
                if (boundary.equals("native-tint")) item.setBackgroundTintList(ColorStateList.valueOf(0xff123456));
                if (boundary.equals("native-filter")) item.getBackground().setColorFilter(new PorterDuffColorFilter(0xff123456, PorterDuff.Mode.SRC_IN));
            }
            var manager = open(c, menu);
            for (int index = 0; index < menu.items().size(); index++)
                check(menu.items().get(index).getTextColors() == menu.colors().get(index),
                        boundary + ": unknown/tinted/filtered or structurally unrelated content cannot borrow menu contrast proof");
            c.disable(); manager.removeView(menu.root()); Handler.drain();
        }
        for (String scope : List.of("text-off", "surfaces-off", "all-off")) try (var c = new MonetRuntimeChecks.Case()) {
            configure(c, false, MonetSettings.LIGHT);
            if (!scope.equals("surfaces-off")) c.configuration.put(MonetSettings.TEXT.id(), false);
            if (!scope.equals("text-off")) c.configuration.put(MonetSettings.SURFACES.id(), false);
            c.enable(); var menu = menu(c, null, true); var manager = open(c, menu);
            check(panel(menu) == BLACK, scope + ": no unpaired surface recolor");
            for (var item : menu.items()) check(MonetPalette.contrast(item.getTextColors().getDefaultColor(), BLACK) >= 4.5,
                    scope + ": native black menu retains readable foreground");
            c.disable(); manager.removeView(menu.root()); Handler.drain();
        }
        System.out.println("PASS edit menu: unknown content, native tint/filter, exact ID/type boundaries and text/surface scope-off readability");
    }
    private static void lifecycle() {
        try (var c = new MonetRuntimeChecks.Case()) {
            var palette = configure(c, false, MonetSettings.LIGHT);
            for (int round = 0; round < 20; round++) {
                c.enable(); long baseline = c.resources.cacheBytes.used();
                var menu = menu(c, null, round % 2 == 0); var manager = open(c, menu);
                paired(menu, palette, "open cycle " + round);
                if (round % 2 == 0) {
                    manager.removeView(menu.root()); Handler.drain(); nativeMenu(menu, "dismiss cycle " + round);
                    check(c.resources.cacheBytes.used() == baseline, "dismiss cycle returns its menu journal weight " + round);
                    c.disable();
                } else {
                    c.disable(); nativeMenu(menu, "disable while open cycle " + round);
                    manager.removeView(menu.root()); Handler.drain();
                }
                check(c.resources.cacheBytes.used() == 0 && c.resources.cacheEntries.used() == 0,
                        "close returns all menu and window journal charges " + round);
                check(menu.root().getChildAt(0) == menu.list() && menu.list().getChildCount() == 5,
                        "close preserves native menu tree and operation count " + round);
            }
            check(c.resources.errors.isEmpty(), "twenty opens/dismissals/enable cycles have no hidden failures");
        }
        System.out.println("PASS edit menu: 20 enable/open/dismiss-or-disable cycles, mask/no-mask feedback, native tree and exact close restoration, journal charge release");
    }
    public static void main(String[] args) throws Exception {
        String suite = args.length == 0 ? "all" : args[0];
        if (args.length > 1 || !List.of("all", "pair", "states", "boundaries", "lifecycle").contains(suite))
            throw new IllegalArgumentException("Expected all/pair/states/boundaries/lifecycle");
        if (suite.equals("all") || suite.equals("pair")) pairModes();
        if (suite.equals("all") || suite.equals("states")) statesAndNativeWrites();
        if (suite.equals("all") || suite.equals("boundaries")) boundaries();
        if (suite.equals("all") || suite.equals("lifecycle")) lifecycle();
        System.out.println("PASS edit-menu production-owner JVM regressions; assertions=" + assertions
                + "; Android/ART, actual clipboard/menu actions, HWUI pixels and long-running performance remain unverified");
    }
}
