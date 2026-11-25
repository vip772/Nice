package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.InsetDrawable;
import android.graphics.drawable.VectorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowManagerImpl;
import android.widget.TextView;
import android.widget.ImageView;
import android.os.Handler;
import android.view.View;
import android.view.ViewTreeObserver;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.ui.widget.MMNeat7extView;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** JVM ordering double: recorded display-list inputs, never HWUI/device pixel evidence. */
public final class MonetSceneBoundaryChecks {
    private static final int NATIVE = 0xff95ec69;
    private static final int ADAPTER_PARENT_TAG = 0x7e0f4e42;
    private static final MonetPalette PALETTE = MonetPalette.custom(0xff6750a4, false);
    private static GradientDrawable background() {
        var shape = new GradientDrawable(); shape.setColor(NATIVE); shape.setCornerRadius(4); return shape;
    }
    private static MMNeat7extView bubble(MonetRuntimeChecks.Case c) {
        var row = new MMNeat7extView(c.activity); row.setId(0x7f0a0f77); row.setBackground(background()); return row;
    }
    private static void settings(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }
    private static ChattingRecyclerView list(MonetRuntimeChecks.Case c) {
        var list = new ChattingRecyclerView(c.activity); list.setId(0x7f0a0f67); c.root.addView(list); return list;
    }
    private static int fill(MMNeat7extView row) { return ((GradientDrawable) row.getBackground()).getColor().getDefaultColor(); }
    private static void stale() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var list = list(c); var first = bubble(c); list.addView(first); c.enable(); list.onLayout(false, 0, 0, 100, 100);
            var observer = c.root.getViewTreeObserver(); observer.draw();
            for (int entry=0; entry<24; entry++) {
                var next = bubble(c); var prior = list.getChildAt(0); var recorded = new AtomicInteger(); var text = new AtomicInteger();
                observer.fixtureRecord=()->{recorded.set(fill(next));text.set(next.getCurrentTextColor());};
                ViewTreeObserver.OnPreDrawListener nativeEntry=()->{
                    list.setVisibility(View.GONE); list.fixtureDetachView(prior);
                    next.setBackground(background()); next.setTextColor(0xff000000); // detached binder writes do not queue
                    list.fixtureAttachView(next); list.setVisibility(View.VISIBLE); return true;
                };
                observer.addOnPreDrawListener(nativeEntry); observer.draw(); observer.removeOnPreDrawListener(nativeEntry);
                check(recorded.get()==PALETTE.color(Role.BUBBLE_OUTGOING) && text.get()==PALETTE.color(Role.ON_BUBBLE_OUTGOING),
                        "stale chatShown=true: same-dispatch hidden direct attach must be paired before display-list recording");
                Handler.drain(); check(prior.tags()==0,"direct attach retires old cached row");
                int reads=next.fixtureVisibleRectReads; for(int frame=0;frame<120;frame++)observer.draw();
                check(reads==next.fixtureVisibleRectReads && Handler.pending()==0 && ViewTreeObserver.pending()==0,
                        "stable frames do not scan cached rows or poll");
            }
            observer.fixtureRecord=()->{};
        }
        System.out.println("PASS stale-visible direct attach: 24 entries; JVM display-list input ordering, not pixels");
    }
    private static void draw() {
        try(var c=new MonetRuntimeChecks.Case()) {
            settings(c);var list=list(c);var row=bubble(c);list.addView(row);c.enable();list.onLayout(false,0,0,100,100);
            var observer=c.root.getViewTreeObserver();var recorded=new AtomicInteger();observer.fixtureRecord=()->recorded.set(fill(row));
            ViewTreeObserver.OnDrawListener write=()->row.setBackground(background());observer.addOnDrawListener(write);
            for(int frame=0;frame<24;frame++){observer.draw();check(recorded.get()==PALETTE.color(Role.BUBBLE_OUTGOING),"native late OnDraw write must be themed before display-list recording");}
            observer.removeOnDrawListener(write);observer.fixtureRecord=()->{};
            var sentinel=new IllegalStateException("native draw");ViewTreeObserver.OnDrawListener fail=()->{row.setBackground(background());throw sentinel;};
            observer.addOnDrawListener(fail);try{observer.dispatchOnDraw();throw new AssertionError("native exception missing");}catch(IllegalStateException actual){check(actual==sentinel,"native draw exception identity preserved");}
            observer.removeOnDrawListener(fail);check(fill(row)==NATIVE,"failed OnDraw does not consume dirty roots");observer.draw();check(fill(row)==PALETTE.color(Role.BUBBLE_OUTGOING),"next successful native boundary consumes dirty roots");
        }
        System.out.println("PASS late OnDraw writes and native exception identity; JVM inputs, not HWUI pixels");
    }
    private static void windows() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            Window window = new Window(c.activity);
            ViewGroup root = (ViewGroup) window.getDecorView();
            root.setBackground(new ColorDrawable(0xffffffff));
            WindowManagerImpl manager = new WindowManagerImpl(window);
            manager.addView(root, new ViewGroup.LayoutParams(-1, -1)); // Added before feature enable.
            c.enable(); root.getViewTreeObserver().draw();
            check(((ColorDrawable)root.getBackground()).getColor() == PALETTE.color(Role.SURFACE),
                    "an already open registered window is discovered once on feature enable");
            manager.removeView(root); Handler.drain();
            check(root.tags() == 0, "discovered windows use the same independent retirement");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable();
            for (int cycle=0; cycle<20; cycle++) {
                Window window = new Window(c.activity);
                ViewGroup root = (ViewGroup) window.getDecorView();
                window.detachDecor();
                root.setBackground(new ColorDrawable(0xffededed));
                TextView label = new TextView(c.activity); root.addView(label);
                WindowManagerImpl manager = new WindowManagerImpl(window);
                manager.fixtureDeferAttach = true;
                manager.addView(root, new ViewGroup.LayoutParams(-1, -1));
                check(!root.isAttachedToWindow(), "native add can complete before dispatchAttachedToWindow");
                manager.fixtureAttach(root);
                root.getViewTreeObserver().draw();
                check(((ColorDrawable)root.getBackground()).getColor() == PALETTE.color(Role.BACKGROUND)
                        && label.getTextColors().getDefaultColor() == PALETTE.color(Role.ON_SURFACE),
                        "independent dialog window must be owned before its first attached draw");
                ViewGroup popup = new ViewGroup(c.activity);
                popup.setBackground(new ColorDrawable(0xffffffff));
                manager.fixtureDeferAttach = false;
                manager.addView(popup, new ViewGroup.LayoutParams(-1, -1));
                popup.getViewTreeObserver().draw();
                check(((ColorDrawable)popup.getBackground()).getColor() == PALETTE.color(Role.SURFACE),
                        "one Activity can own a dialog and an independent popup root");
                manager.removeViewImmediate(popup); Handler.drain();
                check(popup.tags() == 0 && ((ColorDrawable)popup.getBackground()).getColor() == 0xffffffff,
                        "popup removal restores only its own root");
                check(label.getTextColors().getDefaultColor() == PALETTE.color(Role.ON_SURFACE),
                        "closing one window does not retire another window of the same Activity");
                manager.fixtureRemoveFailure = new IllegalStateException("native remove");
                try { manager.removeView(root); throw new AssertionError("remove exception missing"); }
                catch (IllegalStateException actual) { check(actual == manager.fixtureRemoveFailure, "native remove failure is not replaced"); }
                check(label.tags() > 0, "failed native removal does not revoke a still registered window");
                manager.fixtureRemoveFailure = null;
                manager.removeView(root); Handler.drain();
                check(root.tags() == 0 && label.tags() == 0 && ((ColorDrawable)root.getBackground()).getColor() == 0xffededed,
                        "dialog removal releases its weak state and restores native colors");
                check(MonetRuntimeChecks.color(c.root) == PALETTE.color(Role.BACKGROUND), "main window stays themed");
            }
        }
        voiceWindows();
        tokenWindows();
        paletteWindows();
        adapterRows();
        walletKeyboardVisibility();
        System.out.println("PASS 20 deferred-attachment dialog/popup cycles, independent cleanup, adapter rebinds, wallet keyboard visibility and native removal failures");

    }

    private static void adapterRows() {
        for (int kind = 0; kind < 3; kind++) {
            try (var c = new MonetRuntimeChecks.Case()) {
                settings(c);
                ViewGroup list;
                if (kind == 0) list = new androidx.recyclerview.widget.RecyclerView(c.activity);
                else if (kind == 1) list = new android.widget.AdapterView<>(c.activity);
                else list = new androidx.recyclerview.widget.DerivedRecyclerView(c.activity);
                c.root.addView(list);
                c.enable();
                c.pump(); // First registered-window traversal records this visible adapter parent.
                var row = new ViewGroup(c.activity);
                row.setBackground(new ColorDrawable(0xfff7f7f7));
                var label = new TextView(c.activity);
                label.setTextColor(0xff000000);
                row.addView(label);
                list.fixtureAttachView(row); // Recycled direct attach bypasses onViewAdded.
                check(((ColorDrawable) row.getBackground()).getColor() == 0xfff7f7f7,
                        "native attached row is not modified before the draw batch");
                c.pump();
                check(((ColorDrawable) row.getBackground()).getColor() == PALETTE.color(Role.SURFACE_VARIANT),
                        "new adapter row is themed before its first recorded frame");
                check(label.getTextColors().getDefaultColor() == PALETTE.color(Role.ON_SURFACE),
                        "descendant text is paired during the same row attach batch");
                c.disable();
                Handler.drain();
                check(((ColorDrawable) row.getBackground()).getColor() == 0xfff7f7f7
                                && label.getTextColors().getDefaultColor() == 0xff000000,
                        "window cleanup compare-restores adapter rows");
                check(list.getTag(ADAPTER_PARENT_TAG) == null,
                        "window cleanup clears weak adapter-parent owner tags");
            }
        }
        System.out.println("PASS RecyclerView/AdapterView, RecyclerView subclass and adapter direct attach paint before first draw and restore on close");
    }

    private static void walletKeyboardVisibility() {
        for (String entry : new String[]{"u", "v"}) {
            try (var c = new MonetRuntimeChecks.Case()) {
                settings(c);
                c.enable();
                var manager = new WindowManagerImpl(c.activity.getWindow());
                var dialogRoot = new ViewGroup(c.activity);
                var keyboard = new com.tencent.mm.wallet_core.keyboard.WcPayKeyboard(c.activity);
                keyboard.setVisibility(View.GONE);
                var label = new TextView(c.activity);
                label.setTextColor(0xff000000);
                keyboard.w.addView(label);
                dialogRoot.addView(keyboard);
                manager.addView(dialogRoot, new ViewGroup.LayoutParams(-1, -1));
                dialogRoot.getViewTreeObserver().draw();
                check(((ColorDrawable) keyboard.w.getBackground()).getColor() == 0xfff7f7f7,
                        "hidden dialog wallet keyboard is not painted before it becomes visible");
                check(label.getTextColors().getDefaultColor() == 0xff000000,
                        "hidden dialog wallet keyboard descendants retain their native colors");
                keyboard.getClass().getMethod(entry).invoke(keyboard);
                c.pump();
                if (entry.equals("u")) {
                    keyboard.fixtureOffscreen = true; // shown subtree, clipped only by entrance translation
                    check(((ColorDrawable) keyboard.w.getBackground()).getColor() == 0xfff7f7f7
                                    && label.getTextColors().getDefaultColor() == 0xff000000,
                            "u() shell callback must not claim its still-hidden animated content was painted");
                    // The real inner visibility setter must requeue even if no listener Hook is reached.
                    keyboard.w.setVisibility(View.VISIBLE);
                    c.pump();
                    check(((ColorDrawable) keyboard.w.getBackground()).getColor() == PALETTE.color(Role.SURFACE_VARIANT)
                                    && label.getTextColors().getDefaultColor() == PALETTE.color(Role.ON_SURFACE),
                            "inner keyboard VISIBLE write queues shown content before entrance translation ends");
                    keyboard.w.setBackground(new ColorDrawable(0xfff7f7f7));
                    keyboard.w.setVisibility(View.GONE);
                    keyboard.u(); c.pump();
                    var bridge = new gy5.g(keyboard);
                    new gy5.e(bridge).onAnimationStart(new android.animation.Animator());
                    c.pump();
                    check(((ColorDrawable) keyboard.w.getBackground()).getColor() == PALETTE.color(Role.SURFACE_VARIANT),
                            "Animator visibility event requeues after the native success callback");
                    keyboard.w.setBackground(new ColorDrawable(0xfff7f7f7));
                    keyboard.w.setVisibility(View.GONE);
                    keyboard.u(); c.pump();
                    new gy5.j(keyboard).onAnimationStart(new android.view.animation.Animation());
                    c.pump();
                    check(((ColorDrawable) keyboard.w.getBackground()).getColor() == PALETTE.color(Role.SURFACE_VARIANT),
                            "legacy keyboard animation visibility boundary queues its subtree");
                }
                check(((ColorDrawable) keyboard.w.getBackground()).getColor() == PALETTE.color(Role.SURFACE_VARIANT),
                        "WcPayKeyboard." + entry + " or its content-visible boundary queues the dialog subtree");
                check(label.getTextColors().getDefaultColor() == PALETTE.color(Role.ON_SURFACE),
                        "dialog wallet keyboard key/content text is themed with its panel");
                manager.removeView(dialogRoot);
                Handler.drain();
                check(((ColorDrawable) keyboard.w.getBackground()).getColor() == 0xfff7f7f7
                                && label.getTextColors().getDefaultColor() == 0xff000000,
                        "dialog keyboard window removal compare-restores its native state");
                c.disable();
            } catch (ReflectiveOperationException failure) {
                throw new AssertionError("3180 wallet keyboard visibility fixture", failure);
            }
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            for (int i = 0; i < 65; i++) c.root.addView(new androidx.recyclerview.widget.RecyclerView(c.activity));
            c.enable();
            c.pump();
            ViewGroup overflow = (ViewGroup) c.root.getChildAt(64);
            check(overflow.getTag(ADAPTER_PARENT_TAG) == null,
                    "weak adapter-parent index stays within its 64-parent/window cap");
            var row = new ViewGroup(c.activity);
            row.setBackground(new ColorDrawable(0xfff7f7f7));
            overflow.fixtureAttachView(row);
            c.pump();
            check(((ColorDrawable) row.getBackground()).getColor() == PALETTE.color(Role.SURFACE_VARIANT),
                    "visible adapters beyond the weak-index cap resolve their already registered window on rebind");
            c.disable();
            check(((ColorDrawable) row.getBackground()).getColor() == 0xfff7f7f7, "overflow adapter row compare-restores after feature close");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            c.configuration.put(MonetSettings.SURFACES.id(), false);
            c.configuration.put(MonetSettings.ACCENTS.id(), false);
            c.configuration.put(MonetSettings.TEXT.id(), false);
            c.configuration.put(MonetSettings.BUBBLES.id(), false);
            c.configuration.put(MonetSettings.SYSTEM_BARS.id(), true);
            c.enable();
            check(c.registry.states().get(MonetSettings.ID).equals("ENABLED"),
                    "system-bars-only Monet generation remains enabled");
            var normal = com.tencent.mm.wallet_core.keyboard.WcPayKeyboard.class.getDeclaredMethod("u");
            var single = com.tencent.mm.wallet_core.keyboard.WcPayKeyboard.class.getDeclaredMethod("v");
            check(!fixture.Hooks.installed.containsKey(normal) && !fixture.Hooks.installed.containsKey(single),
                    "system-bars-only mode does not install wallet keyboard observers");
            c.disable();
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("system-bars-only wallet observer gate", failure);
        }
        System.out.println("PASS WcPayKeyboard normal/single-action visibility queues dialog subtree and restores on removal; adapter-index overflow and system-bars-only gate covered");
    }

    private static void voiceWindows() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable();
            var manager = new WindowManagerImpl(c.activity.getWindow());
            var content = new android.widget.FrameLayout(c.activity); content.setId(0x7f0a4df2);
            var panel = new android.widget.RelativeLayout(c.activity); panel.setId(0x7f0a4de1); content.addView(panel);
            var body = new android.widget.RelativeLayout(c.activity); body.setId(0x7f0a4ddb); panel.addView(body);
            var box = new android.widget.RelativeLayout(c.activity); box.setId(0x7f0a4dd7); body.addView(box);
            var cursor = new ImageView(c.activity); cursor.setId(0x7f0a4dd3); body.addView(cursor);
            var nativeFilter = new android.graphics.PorterDuffColorFilter(NATIVE, android.graphics.PorterDuff.Mode.SRC_ATOP);
            var selector = new android.graphics.drawable.StateListDrawable();
            selector.addState(new int[]{16843518}, background());
            var red = new GradientDrawable(); red.setColor(0xfffa5151);
            selector.addState(new int[]{}, red); box.setBackground(selector);
            var glyph = new th5.d(); glyph.setColorFilter(nativeFilter); glyph.setAlpha(203); cursor.setImageDrawable(glyph);
            for (int cycle = 0; cycle < 24; cycle++) {
                var root = new ViewGroup(c.activity); root.addView(content);
                manager.addView(root, new ViewGroup.LayoutParams(-1, -1)); root.getViewTreeObserver().draw();
                check(glyph.d.getColorFilter().equals(new android.graphics.PorterDuffColorFilter(PALETTE.color(Role.BUBBLE_OUTGOING), android.graphics.PorterDuff.Mode.SRC_ATOP)),
                        "voice cursor must match outgoing bubble on every popup show: " + cycle);
                check(((GradientDrawable) ((android.graphics.drawable.StateListDrawable)box.getBackground()).getStateDrawable(0)).getColor().getDefaultColor() == PALETTE.color(Role.BUBBLE_OUTGOING), "voice panel cached reuse: " + cycle);
                check(glyph.d.getAlpha() == 203, "voice cursor preserves native alpha");
                var replacement = new th5.d(); replacement.setColorFilter(nativeFilter);
                cursor.setImageDrawable(replacement); root.getViewTreeObserver().draw();
                check(glyph.d.getColorFilter() == nativeFilter, "native SVG replacement releases prior image");
                check(replacement.d.getColorFilter().equals(new android.graphics.PorterDuffColorFilter(PALETTE.color(Role.BUBBLE_OUTGOING), android.graphics.PorterDuff.Mode.SRC_ATOP)), "late native voice SVG rewrite is recolored");
                var cancel = new android.graphics.PorterDuffColorFilter(0xfffa5151, android.graphics.PorterDuff.Mode.SRC_ATOP);
                var cancelled = new th5.d(); cancelled.setColorFilter(cancel); cursor.setImageDrawable(cancelled);
                root.getViewTreeObserver().draw();
                check(cancelled.d.getColorFilter() == cancel, "voice cancellation red remains native");
                cursor.setImageDrawable(glyph); root.getViewTreeObserver().draw();
                manager.removeView(root); Handler.drain();
                check(glyph.d.getColorFilter() == nativeFilter, "voice dismissal restores cached SVG");
                root.removeView(content);
            }
        }
    }

    private static void tokenWindows() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable();
            WindowManagerImpl manager = new WindowManagerImpl(null);
            for (int cycle=0; cycle<20; cycle++) {
                ViewGroup popup = new ViewGroup(new android.content.ContextWrapper(c.app));
                popup.setBackground(new ColorDrawable(0xffffffff));
                var params = new android.view.WindowManager.LayoutParams();
                params.token = c.root.getWindowToken();
                manager.fixtureDeferAttach = true; manager.addView(popup, params);
                manager.fixtureAttach(popup); popup.getViewTreeObserver().draw();
                check(((ColorDrawable)popup.getBackground()).getColor() == PALETTE.color(Role.SURFACE),
                        "application-context popup is associated by its exact parent window token before first attachment");
                manager.removeView(popup); Handler.drain();
                check(popup.tags() == 0, "token window releases ownership after removal");
            }
            ViewGroup foreign = new ViewGroup(c.app); foreign.setBackground(new ColorDrawable(0xffffffff));
            var unmatched = new android.view.WindowManager.LayoutParams(); unmatched.token = new android.os.Binder();
            manager.fixtureDeferAttach = false; manager.addView(foreign, unmatched); foreign.getViewTreeObserver().draw();
            check(foreign.tags() == 0 && ((ColorDrawable)foreign.getBackground()).getColor() == 0xffffffff,
                    "unmatched application window token never acquires ownership");
            manager.removeView(foreign);
        }
    }

    private static void paletteWindows() {
        try (var c = new MonetRuntimeChecks.Case()) {
            c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.SYSTEM);
            c.enable();
            Window window = new Window(c.activity); ViewGroup root = (ViewGroup)window.getDecorView();
            root.setBackground(new ColorDrawable(0xffffffff));
            WindowManagerImpl manager = new WindowManagerImpl(c.activity.getWindow());
            manager.addView(root, new ViewGroup.LayoutParams(-1,-1)); root.getViewTreeObserver().draw();
            for (Role role : Role.values()) {
                String name = MonetPalette.systemColorName(role, false);
                if (name != null) c.app.getResources().color(name, MonetPalette.custom(0xff008877,false).color(role));
            }
            c.app.configure(); c.pump();
            check(((ColorDrawable)root.getBackground()).getColor() == MonetPalette.custom(0xff008877,false).color(Role.SURFACE),
                    "already open nonprimary window receives changed palette without a local write");
            manager.removeView(root); Handler.drain();
        }
    }

    private static ColorStateList stroke(GradientDrawable shape) {
        try {
            var stateField = GradientDrawable.class.getDeclaredField("mGradientState"); stateField.setAccessible(true);
            Object state = stateField.get(shape);
            var colors = state.getClass().getDeclaredField("mStrokeColors"); colors.setAccessible(true);
            return (ColorStateList) colors.get(state);
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }

    private static void controls() {
        for (boolean night : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.configuration.put(MonetSettings.MODE.id(), night ? MonetSettings.DARK : MonetSettings.LIGHT);
            MonetPalette palette = MonetPalette.custom(0xff6750a4, night);
            TextView primary = new TextView(c.activity);
            primary.setBackground(new ColorDrawable(0xffffffff));
            primary.setBackgroundTintList(ColorStateList.valueOf(0xff07c160)); primary.setTextColor(0xffffffff);
            TextView neutral = new TextView(c.activity);
            neutral.setBackground(new ColorDrawable(0xffffffff));
            neutral.setBackgroundTintList(ColorStateList.valueOf(0xff000000)); neutral.setTextColor(0xffffffff);
            ImageView icon = new ImageView(c.activity);
            icon.setImageDrawable(new VectorDrawable()); icon.setImageTintList(ColorStateList.valueOf(0xff07c160));
            android.widget.ProgressBar spinner = new android.widget.ProgressBar(c.activity);
            spinner.setIndeterminateTintList(ColorStateList.valueOf(0xff07c160));
            ImageView profile = new ImageView(c.activity); profile.setId(0x7f0a14f4);
            GradientDrawable profileFill = new GradientDrawable(); profileFill.setColor(0xffffffff);
            profileFill.setCornerRadius(6f); profileFill.setStroke(1, ColorStateList.valueOf(0x1a000000), 0, 0);
            Drawable.ConstantState source = profileFill.getConstantState();
            profile.setBackground(profileFill); Drawable portrait = new BitmapDrawable(); profile.setImageDrawable(portrait);
            c.root.addView(primary); c.root.addView(neutral); c.root.addView(icon); c.root.addView(spinner); c.root.addView(profile); c.enable();
            check(spinner.getIndeterminateTintList().getDefaultColor() == palette.color(Role.PRIMARY), "loading spinner tint participates");
            check(profile.getDrawable() == portrait && profile.getBackground() == profileFill
                    && profileFill.getColor().getDefaultColor() == palette.color(Role.SURFACE)
                    && profileFill.getCornerRadius() == 6f,
                    "profile ImageView background is themed without changing portrait, shape or root identity: root=" + (profile.getBackground() == profileFill)
                            + ", portrait=" + (profile.getDrawable() == portrait) + ", fill=" + Integer.toHexString(profileFill.getColor().getDefaultColor())
                            + ", radius=" + profileFill.getCornerRadius() + ", tags=" + profile.tags() + ", errors=" + c.resources.errors);
            check(((GradientDrawable) source.newDrawable()).getColor().getDefaultColor() == 0xffffffff,
                    "profile resource ConstantState remains native after copy-on-write");
            check(stroke(profileFill).getDefaultColor() == (0x1a000000 | palette.color(Role.OUTLINE) & 0xffffff),
                    "profile border uses outline semantics and preserves alpha");
            check(primary.getBackgroundTintList().getDefaultColor() == palette.color(Role.PRIMARY), "background accent tint participates");
            check(primary.getTextColors().getDefaultColor() == palette.color(Role.ON_PRIMARY)
                    && MonetPalette.contrast(primary.getTextColors().getDefaultColor(), primary.getBackgroundTintList().getDefaultColor()) >= 4.5,
                    "background tint and button text form a readable pair");
            check(neutral.getBackgroundTintList().getDefaultColor() == palette.color(Role.SURFACE)
                    && MonetPalette.contrast(neutral.getTextColors().getDefaultColor(), neutral.getBackgroundTintList().getDefaultColor()) >= 4.5,
                    "neutral tinted control uses its real composited surface");
            check(icon.getImageTintList().getDefaultColor() == palette.color(Role.PRIMARY), "stock vector icon participates");
            Drawable photo = new BitmapDrawable(); icon.setImageDrawable(photo); c.root.getViewTreeObserver().draw();
            check(icon.getDrawable() == photo && icon.getImageTintList().getDefaultColor() == 0xff07c160,
                    "a vector-to-photo source swap restores native image tint before drawing");
            c.disable();
            check(primary.getTextColors().getDefaultColor() == 0xffffffff && primary.getBackgroundTintList().getDefaultColor() == 0xff07c160,
                    "control disable restores the original independent text and tint properties");
        }
        tintTransitions();
        canvasWrites();
        invalidationThreadIsolation();
        System.out.println("PASS light/dark tinted controls, paired foregrounds and vector-to-media source restoration");
    }

    private static void tintTransitions() {
        for (boolean foreground : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            View chrome = new View(c.activity);
            GradientDrawable shape = new GradientDrawable(); shape.setColor(0xffffffff);
            shape.setStroke(1, ColorStateList.valueOf(0xffcccccc), 0, 0);
            if (foreground) chrome.setForeground(shape); else chrome.setBackground(shape);
            c.root.addView(chrome); c.enable();
            check(shape.getColor().getDefaultColor() == PALETTE.color(Role.SURFACE), "initial chrome fill is themed");
            ColorStateList transparentTint = ColorStateList.valueOf(0x66000000);
            if (foreground) chrome.setForegroundTintList(transparentTint); else chrome.setBackgroundTintList(transparentTint);
            c.root.getViewTreeObserver().draw();
            check(shape.getColor().getDefaultColor() == 0xffffffff && stroke(shape).getDefaultColor() == 0xffcccccc,
                    "nonopaque tint takes ownership of native fill and stroke before drawing: foreground=" + foreground);
            if (foreground) chrome.setForegroundTintList(null); else chrome.setBackgroundTintList(null);
            c.root.getViewTreeObserver().draw();
            check(shape.getColor().getDefaultColor() == PALETTE.color(Role.SURFACE),
                    "clearing tint replans chrome before the next drawing: foreground=" + foreground);
            Drawable media = new BitmapDrawable();
            if (foreground) chrome.setForeground(media); else chrome.setBackground(media);
            c.root.getViewTreeObserver().draw();
            check(shape.getColor().getDefaultColor() == 0xffffffff && stroke(shape).getDefaultColor() == 0xffcccccc,
                    "replaced chrome leaf restores before it can be reused elsewhere: foreground=" + foreground);
        }
        System.out.println("PASS background/foreground tint ownership transfer, clear and replaced-leaf restoration");
    }

    private static void canvasWrites() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var canvas = new com.tencent.mm.ui.chatting.ChattingImageBGView(c.activity);
            canvas.setId(0x7f0a0f66); canvas.setImageDrawable(new ColorDrawable(0xffffffff));
            c.root.addView(canvas); c.enable();
            canvas.setImageDrawable(new ColorDrawable(0xffededed)); c.root.getViewTreeObserver().draw();
            check(((ColorDrawable)canvas.getDrawable()).getColor() == PALETTE.color(Role.BACKGROUND),
                    "direct chat canvas source write is themed without v2.A0 or layout");
            ((ColorDrawable)canvas.getDrawable()).setColor(0xffffffff); c.root.getViewTreeObserver().draw();
            check(((ColorDrawable)canvas.getDrawable()).getColor() == PALETTE.color(Role.SURFACE),
                    "direct chat canvas in-place color invalidation is themed");
            canvas.setImageDrawable(new ColorDrawable(0xffededed)); canvas.fixtureFailImageAfterWrite = true;
            c.root.getViewTreeObserver().draw();
            check(((ColorDrawable)canvas.getDrawable()).getColor() == PALETTE.color(Role.BACKGROUND),
                    "partial native image setter preserves its applied write");
            canvas.fixtureFailImageAfterWrite = false; c.disable();
            check(((ColorDrawable)canvas.getDrawable()).getColor() == 0xffededed,
                    "partial chat canvas setter retains the latest native restoration baseline");
        }
        System.out.println("PASS direct canvas source/in-place writes and partial setter restoration");
    }

    private static void invalidationThreadIsolation() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            View chrome = new View(c.activity);
            ColorDrawable shape = new ColorDrawable(0xffffffff);
            chrome.setBackground(shape); c.root.addView(chrome); c.enable();
            check(shape.getColor() == PALETTE.color(Role.SURFACE), "direct shape is owned before concurrent invalidation");
            var entered = new java.util.concurrent.CountDownLatch(1);
            var release = new java.util.concurrent.CountDownLatch(1);
            var failure = new java.util.concurrent.atomic.AtomicReference<Throwable>();
            BitmapDrawable media = new BitmapDrawable();
            media.setCallback(who -> {
                entered.countDown();
                try {
                    if (!release.await(3, java.util.concurrent.TimeUnit.SECONDS)) throw new AssertionError("worker release timeout");
                } catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
            });
            Thread worker = new Thread(() -> {
                try { media.invalidateSelf(); } catch (Throwable error) { failure.set(error); }
            }, "fixture-media-invalidation");
            worker.start();
            try {
                check(entered.await(3, java.util.concurrent.TimeUnit.SECONDS), "background callback entered");
                shape.setColor(0xffededed); // Same owned Drawable, no View setter or layout event.
                c.root.getViewTreeObserver().draw();
                check(shape.getColor() == PALETTE.color(Role.BACKGROUND),
                        "background media invalidation cannot suppress an owned main-thread color change");
            } catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
            finally {
                release.countDown();
                try { worker.join(3000); } catch (InterruptedException interrupted) { throw new AssertionError(interrupted); }
            }
            check(!worker.isAlive() && failure.get() == null, "bounded background callback completed");
            int reads = chrome.fixtureVisibleRectReads;
            for (int frame=0; frame<120; frame++) media.invalidateSelf();
            c.root.getViewTreeObserver().draw();
            check(chrome.fixtureVisibleRectReads == reads && Handler.pending() == 0,
                    "media-only invalidation does not rescan chrome or schedule polling");
            c.disable();
            check(shape.getColor() == 0xffededed, "latest native in-place color restores after concurrent callback");
        }
        System.out.println("PASS worker media/main-thread shape invalidation overlap and 120 media-only events without scans");
    }

    public static void main(String[] args) {
        String suite=args.length==0?"all":args[0];
        switch(suite) {case "stale"->stale();case "draw"->draw();case "windows"->windows();case "controls"->controls();
            case "all"->{stale();draw();windows();controls();}default->throw new IllegalArgumentException(suite);}
    }
}
