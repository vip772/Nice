package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import java.util.ArrayList;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.color;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.text;

/** Deterministic UI event order; the JVM observer is not a device frame benchmark. */
public final class MonetStabilityChecks {
    private static final int WHITE = 0xffffffff;
    private static final int GRAY = 0xffededed;
    private static final MonetPalette PALETTE = MonetPalette.custom(0xff6750a4, false);

    private MonetStabilityChecks() { }

    public static void main(String[] args) throws Throwable {
        if (args.length == 0 || args[0].equals("first-draw")) firstDraw();
        if (args.length == 0 || args[0].equals("rebind")) nativeRebind();
        if (args.length == 0 || args[0].equals("retire")) retiredRows();
        if (args.length == 0 || args[0].equals("clipped")) clippedAndStopped();
        if (args.length == 0) { chromeAndFailedRetirement(); batchAdmissionAndFailureBounds(); nullCurrentStateListIsSafe(); textColorCacheTracksHostBackground(); }
    }

    private static void configure(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }

    private static TextView row(MonetRuntimeChecks.Case c) {
        var row = new TextView(c.app);
        row.setBackground(new ColorDrawable(WHITE));
        return row;
    }

    private static void firstDraw() {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            var list = new ViewGroup(c.app);
            c.root.addView(list);
            var rows = new ArrayList<TextView>();
            for (int i = 0; i < 120; i++) { var row = row(c); rows.add(row); list.addView(row); }
            c.configuration.put(MonetSettings.ENABLED.id(), true);
            c.registry.apply(c.configuration, 3180);
            check(Handler.step(), "run the launcher's admission callback");
            // Give the old handler renderer one slice before the first simulated frame.
            Handler.step();
            c.root.getViewTreeObserver().draw();
            long themed = rows.stream().filter(r -> color(r) == PALETTE.color(MonetPalette.Role.SURFACE)).count();
            System.out.printf("First draw themed rows: %d/%d%n", themed, rows.size());
            check(themed == rows.size(), "first draw must not expose a partly recolored list");
            check(Handler.pending() == 0 && ViewTreeObserver.pending() == 0, "no continuation paints the tail after drawing");
        }
    }

    private static void nativeRebind() {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            var row = row(c);
            c.root.addView(row);
            c.enable();
            int resumes = c.app.resumeCount;
            row.setBackgroundColor(GRAY);
            check(color(row) == GRAY, "allow original setter to complete before styling");
            c.root.getViewTreeObserver().draw();
            check(color(row) == PALETTE.color(MonetPalette.Role.BACKGROUND), "in-place native color rewrite must update before drawing without resume");
            row.setBackgroundDrawable(new ColorDrawable(WHITE));
            c.root.getViewTreeObserver().draw();
            check(color(row) == PALETTE.color(MonetPalette.Role.SURFACE), "direct drawable rewrite must update before drawing");
            row.setBackgroundDrawable(null);
            c.root.getViewTreeObserver().draw();
            check(row.getBackground() == null, "native transparent branch is not filled");
            row.setBackgroundColor(GRAY);
            c.root.getViewTreeObserver().draw();
            check(color(row) == PALETTE.color(MonetPalette.Role.BACKGROUND) && c.app.resumeCount == resumes, "transparent row can become opaque without another lifecycle event");
            c.disable();
            check(color(row) == GRAY, "restore the latest native color");
            System.out.println("PASS direct color/drawable/null row rewrites before draw without Activity resume");
        }
    }

    private static void retiredRows() {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            c.enable();
            long baseline = c.resources.cacheBytes.used();
            var retained = new ArrayList<ViewGroup>();
            for (int i = 0; i < 80; i++) {
                var container = new ViewGroup(c.app);
                var row = row(c);
                container.addView(row);
                c.root.addView(container);
                c.pump();
                check(color(row) != WHITE, "attached row themed");
                c.root.removeView(container);
                retained.add(container);
                c.pump();
                check(color(row) == WHITE && row.tags() == 0, "strongly retained detached descendant restored and released");
            }
            check(retained.size() == 80 && c.resources.cacheBytes.used() == baseline, "recycled holders never accumulate journal usage");
            System.out.println("PASS detached descendant retirement over 80 retained holders; journal returns to baseline");
        }
    }

    private static void textColorCacheTracksHostBackground() {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            var label = new TextView(c.app);
            label.setBackground(new ColorDrawable(WHITE));
            label.setTextColor(0xff000000);
            c.root.addView(label);
            c.enable();
            check(text(label) == PALETTE.color(MonetPalette.Role.ON_SURFACE),
                    "white surface establishes cached on-surface foreground");
            label.setBackgroundColor(0xff07c160);
            c.root.getViewTreeObserver().draw();
            check(color(label) == PALETTE.color(MonetPalette.Role.PRIMARY),
                    "native green rewrite is mapped to the primary background");
            check(text(label) == PALETTE.color(MonetPalette.Role.ON_PRIMARY),
                    "background/use change invalidates the foreground mapping cache");
            c.disable();
            check(color(label) == 0xff07c160 && text(label) == 0xff000000,
                    "cached mapping still restores the latest host background and original text");
        }
        System.out.println("PASS text color mapping cache invalidates on native background and role changes");
    }

    private static void nullCurrentStateListIsSafe() {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            c.root.setBackground(new StateListDrawable() {
                @Override public Drawable getCurrent() { return null; }
            });
            var label = new TextView(c.app);
            label.setTextColor(0xff000000);
            c.root.addView(label);
            c.enable();
            check(label.getTextColors().getDefaultColor() == 0xff000000,
                    "unknown null-current selector provides no trusted contrast background");
            check(c.resources.errors.stream().noneMatch(NullPointerException.class::isInstance),
                    "a valid selector without a current leaf cannot crash background lookup");
            c.disable();
        }
        System.out.println("PASS null-current StateListDrawable fails closed without Monet crash");
    }

    private static void chromeAndFailedRetirement() throws Throwable {
        for (boolean immersiveFirst : java.util.List.of(false, true)) try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            var chrome = new androidx.appcompat.widget.ActionBarContainer(c.app);
            chrome.setPrimaryBackground(new ColorDrawable(GRAY));
            c.root.addView(chrome);
            if (immersiveFirst) MonetSurfaceHandoff.suspendBackground(chrome);
            c.enable();
            var controller = new com.tencent.mm.ui.ha();
            controller.nativeWrite = color -> chrome.setPrimaryBackground(new ColorDrawable(color));
            if (!immersiveFirst) {
                check(((ColorDrawable)chrome.h).getColor() == PALETTE.color(MonetPalette.Role.BACKGROUND), "actual primary title layer is themed");
                MonetSurfaceHandoff.suspendBackground(chrome);
            }
            check(((ColorDrawable)chrome.h).getColor() == GRAY, "title handoff exposes native baseline before capture");
            chrome.setPrimaryBackground(null);
            controller.p0(GRAY);
            c.pump();
            check(((ColorDrawable)chrome.h).getColor() == GRAY, "title layer remains native during immersive suspension");
            MonetSurfaceHandoff.resumeBackground(chrome);
            c.pump();
            check(((ColorDrawable)chrome.h).getColor() == PALETTE.color(MonetPalette.Role.BACKGROUND), "title layer reacquired after handoff");
            controller.p0(WHITE);
            check(controller.calls == 2, "direct controller writes execute exactly once");
            chrome.getViewTreeObserver().draw();
            check(((ColorDrawable)chrome.h).getColor() == PALETTE.color(MonetPalette.Role.SURFACE), "direct controller bypass is repaired before draw");
            c.disable();
            check(((ColorDrawable)chrome.h).getColor() == WHITE, "latest native title layer restored");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            var row = row(c);c.root.addView(row);c.enable();
            row.failText = true;c.root.removeView(row);c.pump();
            check(row.tags() > 0 && Handler.pending() == 0, "failed detached restore retains recovery record without idle retry");
            row.failText = false;c.disable();
            check(row.tags() == 0 && color(row) == WHITE, "control cleanup retries retained detached restore");
        }
        System.out.println("PASS actual title layers, controller bypass, both handoff orders and failed detached restore ownership");
    }

    private static void batchAdmissionAndFailureBounds() {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);c.enable();
            var rows = new ArrayList<TextView>();
            for (int i=0;i<60;i++) {var row=row(c);rows.add(row);c.root.addView(row);}
            c.pump();
            for (int i=0;i<rows.size();i++) {if(i>0) rows.get(i).failText=true;c.root.removeView(rows.get(i));}
            check(Handler.step(), "first retirement slice runs");
            var late = row(c);c.root.addView(late);c.root.getViewTreeObserver().draw();
            c.root.removeView(late);
            int steps=0;while(Handler.step())check(++steps<12,"49+ failed retirements cannot create an idle retry loop");
            check(late.tags()==0 && color(late)==WHITE,"a removal during an in-flight retirement gets a final event-driven pass");
            check(rows.get(0).tags()==0,"late successful record is not starved by failed records");
            for(var row:rows)row.failText=false;
            c.disable();
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);c.enable();
            var rows=new ArrayList<TextView>();
            for(int i=0;i<80;i++){var row=row(c);rows.add(row);c.root.addView(row);}
            long available=c.resources.definition.budget().cacheBytes()-c.resources.cacheBytes.used();
            try(var held=c.resources.cacheBytes.reserve(MonetSettings.ID,available-16384)) {
                c.root.getViewTreeObserver().draw();
                check(rows.stream().allMatch(r->color(r)==WHITE),"insufficient batch quota must not recolor a prefix of the viewport");
            } catch(Exception failure){throw new AssertionError(failure);}
            c.app.resume(c.activity);c.pump();
            check(rows.stream().allMatch(r->color(r)!=WHITE),"new control event retries the full viewport when quota is available");
            long baseline=c.resources.cacheBytes.used();
            long free=c.resources.definition.budget().cacheBytes()-baseline;
            try(var held=c.resources.cacheBytes.reserve(MonetSettings.ID,free)) {
                rows.get(0).setBackgroundColor(GRAY);
                c.root.getViewTreeObserver().draw();
                check(color(rows.get(0))==PALETTE.color(MonetPalette.Role.BACKGROUND),"an already paid property/background can repaint with no new quota");
                check(c.resources.cacheBytes.used()==c.resources.definition.budget().cacheBytes(),"reusing paid snapshots never adds duplicate budget");
            } catch(Exception failure){throw new AssertionError(failure);}

        }
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            var rows=new ArrayList<TextView>();
            for(int i=0;i<40;i++){var row=row(c);row.fixtureOffscreen=true;rows.add(row);c.root.addView(row);}
            c.enable();
            rows.get(39).fixtureOffscreen=false;
            c.root.getViewTreeObserver().layout();c.root.getViewTreeObserver().draw();
            check(color(rows.get(39))!=WHITE,"33rd+ clipped root entering by layout alone is not lost");
        }
        System.out.println("PASS 60 failed retirements terminate, quota rejection never paints a prefix, and clipped overflow responds to layout");
    }

    private static void clippedAndStopped() {
        try (var c = new MonetRuntimeChecks.Case()) {
            configure(c);
            var row = row(c);
            row.fixtureOffscreen = true;
            c.root.addView(row);
            c.enable();
            var observer = c.root.getViewTreeObserver();
            check(color(row) == WHITE && row.tags() == 0, "offscreen row must not consume a visible journal slot");
            check(observer.visibilityWatches() == 2 && ViewTreeObserver.pending() == 0, "event watches do not keep scheduling draw passes");
            row.fixtureOffscreen = false;
            observer.scroll();
            observer.draw();
            check(color(row) != WHITE && observer.visibilityWatches() == 0, "entering viewport triggers one draw and retires watches");
            row.setBackgroundColor(GRAY);
            c.app.stop(c.activity);
            observer.draw();
            check(color(row) == GRAY && ViewTreeObserver.pending() == 0, "stop cancels pending styling and a stale write cannot reopen it");
            row.setBackgroundDrawable(new ColorDrawable(WHITE));
            observer.draw();
            check(color(row) == WHITE, "stopped window stays idle");
            c.app.resume(c.activity);
            observer.draw();
            check(color(row) != WHITE, "resume re-admits the viewport");
            System.out.println("PASS clipped, scrolling, stopped/resumed windows without idle polling");
        }
    }
}
