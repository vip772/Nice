package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.pluginsdk.ui.chat.ChatFooter;
import com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.view.SmileyPanelImpl;
import com.tencent.mm.ui.widget.MMNeat7extView;
import java.util.ArrayList;
import java.util.concurrent.atomic.AtomicBoolean;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Sample native draw inputs AFTER every pre-draw listener. No device pixel/time claim. */
public final class MonetFirstVisibleChecks {
    private static final int NATIVE = 0xff95ec69;
    private static final MonetPalette PALETTE = MonetPalette.custom(0xff6750a4, false);

    public static void main(String[] args) throws Exception {
        String suite = args.length == 0 ? "all" : args[0];
        if (suite.equals("all")) {
            int failed = 0;
            for (String item : new String[]{"late", "hidden", "quota", "boundaries", "panels"}) {
                try { main(new String[]{item}); }
                catch (AssertionError failure) { failed++; System.out.println("FAIL " + item + ": " + failure.getMessage()); }
            }
            check(failed == 0, "first-visible failed groups=" + failed);
            return;
        }
        switch (suite) {
            case "late" -> late();
            case "hidden" -> hidden();
            case "quota" -> quota();
            case "boundaries" -> boundaries();
            case "panels" -> { panel(false); panel(true); plusLateVisibility(); emojiLateVisibility(); mergedPanelPaths(); panelBoundaries(); }
            case "plus-panel" -> { panel(false); plusLateVisibility(); mergedPanelPath(false); }
            case "emoji-panel" -> { panel(true); emojiLateVisibility(); mergedPanelPath(true); }
            case "panel-boundaries" -> panelBoundaries();
            default -> throw new IllegalArgumentException("unknown suite");
        }
    }

    private static void settings(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }

    private static GradientDrawable background() {
        var shape = new GradientDrawable();
        shape.setCornerRadius(4); shape.setColor(NATIVE);
        return shape;
    }

    private static MMNeat7extView bubble(MonetRuntimeChecks.Case c) {
        var row = new MMNeat7extView(c.activity);
        row.setId(0x7f0a0f77); row.setBackground(background());
        return row;
    }

    private static boolean themed(MMNeat7extView row) {
        return ((GradientDrawable) row.getBackground()).getColor().getDefaultColor() == PALETTE.color(Role.BUBBLE_OUTGOING)
                && row.getCurrentTextColor() == PALETTE.color(Role.ON_BUBBLE_OUTGOING)
                && row.getWrappedTextView().getTextColors().getDefaultColor() == row.getCurrentTextColor();
    }

    private static ChattingRecyclerView list(MonetRuntimeChecks.Case c, ArrayList<MMNeat7extView> rows, int count) {
        var list = new ChattingRecyclerView(c.activity); list.setId(0x7f0a0f67);
        for (int index = 0; index < count; index++) { var row = bubble(c); rows.add(row); list.addView(row); }
        c.root.addView(list); return list;
    }

    private static void late() {
        for (boolean earlyListener : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var rows = new ArrayList<MMNeat7extView>(); var list = list(c, rows, 48);
            var unrelated = new TextView(c.activity); c.root.addView(unrelated);
            c.enable(); list.onLayout(false, 0, 0, 100, 100);
            int loads = c.app.getResources().drawableLoads;
            for (int entry = 0; entry < 24; entry++) {
                unrelated.fixtureVisibleRectReads = 0;
                if (earlyListener) rows.get(0).setBackground(background());
                var observer = c.root.getViewTreeObserver();
                ViewTreeObserver.OnPreDrawListener write = () -> { rows.forEach(row -> row.setBackground(background())); return true; };
                observer.addOnPreDrawListener(write); observer.draw(); observer.removeOnPreDrawListener(write);
                check(rows.stream().allMatch(MonetFirstVisibleChecks::themed),
                        "the draw after native late backgrounds must use all paired theme colors, earlyListener=" + earlyListener);
                check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0, "no next-frame recolor after first visible draw");
                check(unrelated.fixtureVisibleRectReads == 0, "completion only scans affected chat roots");
            }
            int reads = rows.stream().mapToInt(row -> row.fixtureVisibleRectReads).sum();
            for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
            check(rows.stream().mapToInt(row -> row.fixtureVisibleRectReads).sum() == reads, "clean frames do not scan rows");
            check(c.app.getResources().drawableLoads == loads, "no resource loads in completion");
            c.disable();
            check(rows.stream().allMatch(row -> ((GradientDrawable) row.getBackground()).getColor().getDefaultColor() == NATIVE),
                    "latest native backgrounds restore");
        }
        System.out.println("PASS 24 entries x two listener orders, first draw paired colors, 120 clean frames without scans");
    }

    private static void hidden() {
        for (boolean hiddenFrame : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var rows = new ArrayList<MMNeat7extView>(); var list = list(c, rows, 48);
            list.setVisibility(View.GONE); c.enable(); list.onLayout(false, 0, 0, 100, 100);
            var observer = c.root.getViewTreeObserver();
            for (int entry = 0; entry < 24; entry++) {
                rows.forEach(row -> row.setBackground(background()));
                ViewTreeObserver.OnPreDrawListener show = () -> { list.setVisibility(View.VISIBLE); return true; };
                observer.addOnPreDrawListener(show); observer.draw(); observer.removeOnPreDrawListener(show);
                check(rows.stream().allMatch(MonetFirstVisibleChecks::themed),
                        "cached hidden chat must be themed on its first visible draw, hiddenFrame=" + hiddenFrame);
                check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0, "entry does not defer its colors");
                list.setVisibility(View.GONE);
                if (hiddenFrame) observer.draw();
            }
        }
        System.out.println("PASS 24 hidden-cache entries x two hidden-frame modes without another layout, attach or Activity resume");
    }

    private static void quota() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var list = list(c, new ArrayList<>(), 0); c.enable(); list.onLayout(false, 0, 0, 100, 100);
            var rows = new ArrayList<MMNeat7extView>();
            for (int index = 0; index < 120; index++) rows.add(bubble(c));
            long free = c.resources.definition.budget().cacheBytes() - c.resources.cacheBytes.used();
            var once = new AtomicBoolean(); var observer = c.root.getViewTreeObserver();
            ViewTreeObserver.OnPreDrawListener attach = () -> { if (once.compareAndSet(false, true)) rows.forEach(list::addView); return true; };
            observer.addOnPreDrawListener(attach);
            try (var held = c.resources.cacheBytes.reserve(MonetSettings.ID, free - 16384)) {
                observer.draw();
                observer.removeOnPreDrawListener(attach);
                check(rows.stream().allMatch(row -> ((GradientDrawable) row.getBackground()).getColor().getDefaultColor() == NATIVE && row.tags() == 0),
                        "refused completion leaves the whole late batch unwritten");
                check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0, "refused completion never polls the next frame");
                int reads = rows.stream().mapToInt(row -> row.fixtureVisibleRectReads).sum(); observer.draw();
                check(rows.stream().mapToInt(row -> row.fixtureVisibleRectReads).sum() == reads, "retained refused roots do not rescan a clean frame");
            }
            list.onLayout(false, 0, 0, 100, 100);
            check(rows.stream().allMatch(MonetFirstVisibleChecks::themed), "real layout retries after quota release");
        }
        System.out.println("PASS late completion quota refusal: no prefix, no polling, actual layout retries");
    }

    private record Panel(ViewGroup view, Runnable show, Runnable hide) { }

    private static Panel panel(MonetRuntimeChecks.Case c, boolean emoji, ViewGroup parent) {
        var footer = new ChatFooter(c.activity);
        parent.addView(footer);
        if (!emoji) return new Panel(footer.h, () -> footer.setAppPanelVisible(View.VISIBLE),
                () -> footer.setAppPanelVisible(View.GONE));
        var smiley = new SmileyPanelImpl(c.activity);
        smiley.setBackground(new ColorDrawable(0xffededed));
        smiley.setVisibility(View.GONE); footer.addView(smiley);
        return new Panel(smiley, () -> smiley.setVisibility(View.VISIBLE), () -> smiley.setVisibility(View.GONE));
    }

    private static void panel(boolean emoji) {
        // Both ordinary input and visibility changes late in native pre-draw/OnDraw must
        // finish before display-list recording, without fabricated layout/scroll/resume.
        for (int phase = 0; phase < 3; phase++) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var chat = new ChattingUILayout(c.activity); chat.setId(0x7f0a49c5);
            c.root.addView(chat);
            Panel panel = panel(c, emoji, chat);
            var grid = new ViewGroup(c.activity); panel.view.addView(grid);
            var label = new TextView(c.activity); label.setTextColor(0xff000000); grid.addView(label);
            var image = new android.widget.ImageView(c.activity);
            var artwork = new android.graphics.drawable.BitmapDrawable(); image.setImageDrawable(artwork); grid.addView(image);
            var unrelated = new TextView(c.activity); c.root.addView(unrelated);
            c.enable(); c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.color(panel.view) == 0xffededed, "new chat keeps panel native while hidden");
            int loads = c.app.getResources().drawableLoads;
            for (int entry = 0; entry < 24; entry++) {
                unrelated.fixtureVisibleRectReads = 0;
                // Simulate the native entrance transform: the exact panel is attached/shown,
                // but not yet inside the final global-visible rectangle when its show event fires.
                panel.view.fixtureOffscreen = true;
                Runnable showRepeatedly = () -> { panel.show.run(); panel.show.run(); panel.show.run(); };
                var observer = c.root.getViewTreeObserver();
                int panelReadsBefore = label.fixtureVisibleRectReads;
                ViewTreeObserver.OnPreDrawListener pre = () -> { showRepeatedly.run(); return true; };
                ViewTreeObserver.OnDrawListener draw = showRepeatedly::run;
                if (phase == 0) showRepeatedly.run();
                else if (phase == 1) observer.addOnPreDrawListener(pre);
                else observer.addOnDrawListener(draw);
                observer.draw(); observer.removeOnPreDrawListener(pre); observer.removeOnDrawListener(draw);
                check(MonetRuntimeChecks.color(panel.view) == PALETTE.color(Role.BACKGROUND),
                        (emoji ? "emoji" : "plus") + " panel is themed before first visible frame, phase=" + phase);
                check(MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE), "panel foreground paired on first frame");
                check(panel.view.fixtureVisibleRectReads == 0 && label.fixtureVisibleRectReads == panelReadsBefore,
                        "known animated panel subtree is prepared without waiting for scroll/interaction");
                panel.view.fixtureOffscreen = false;
                if (phase == 0) check(label.fixtureVisibleRectReads - panelReadsBefore == 0,
                        "duplicate same-frame VISIBLE calls coalesce to one panel subtree scan");
                check(image.getDrawable() == artwork && image.getImageTintList() == null, "emoji/artwork pixels are not recolored");
                check(unrelated.fixtureVisibleRectReads == 0, "panel event never scans unrelated chrome");
                check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0, "panel show does not defer recolor to next frame");
                var cell = new View(c.activity); cell.setBackground(new ColorDrawable(0xffededed));
                grid.fixtureAttachView(cell); observer.draw();
                check(MonetRuntimeChecks.color(cell) == PALETTE.color(Role.BACKGROUND), "panel adapter child themed on attachViewToParent");
                panel.hide.run(); observer.draw();
            }
            int reads = label.fixtureVisibleRectReads;
            for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
            check(label.fixtureVisibleRectReads == reads, "stable hidden panel does not rescan");
            check(c.app.getResources().drawableLoads == loads, "panel visibility/adapter events never load resources");
            c.disable();
            check(MonetRuntimeChecks.color(panel.view) == 0xffededed && MonetRuntimeChecks.text(label) == 0xff000000,
                    "hidden panel compare-restores after close");
            panel.show.run(); c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.color(panel.view) == 0xffededed, "closed generation never recolors on show");
        }
        System.out.println("PASS " + (emoji ? "emoji" : "plus") + " panel: 24 shows x three dispatch phases, adapter children, image preservation, stable frames and close");
    }
    private static void mergedPanelPaths() {
        mergedPanelPath(false); mergedPanelPath(true);
    }
    /** Queue coalescing must preserve a real show event through a clipped ancestor. */
    private static void mergedPanelPath(boolean emoji) {
        for (int cycle = 0; cycle < 20; cycle++) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var chat = new ChattingUILayout(c.activity); chat.setId(0x7f0a49c5); c.root.addView(chat);
            var entrance = new ViewGroup(c.activity); chat.addView(entrance);
            Panel panel = panel(c, emoji, entrance);
            var page = new ViewGroup(c.activity); panel.view.addView(page);
            var label = new TextView(c.activity); label.setTextColor(0xff000000); page.addView(label);
            var unrelated = new TextView(c.activity); unrelated.setTextColor(0xff000000); unrelated.fixtureOffscreen = true; entrance.addView(unrelated);
            var hidden = new TextView(c.activity); hidden.setTextColor(0xff000000);
            hidden.setVisibility(View.GONE); page.addView(hidden);
            c.enable(); c.root.getViewTreeObserver().draw();
            entrance.fixtureOffscreen = true; unrelated.fixtureOffscreen = true;
            entrance.setBackground(new ColorDrawable(0xffededed)); // ancestor queue owns the show request
            panel.show.run();
            c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.color(panel.view) == PALETTE.color(Role.BACKGROUND)
                    && MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE),
                    "merged " + (emoji ? "emoji" : "plus") + " show crosses clipped ancestor on first draw");
            check(MonetRuntimeChecks.color(entrance) == 0xffededed, "path traversal does not recolor clipped ancestor");
            check(MonetRuntimeChecks.text(unrelated) == 0xff000000 && MonetRuntimeChecks.text(hidden) == 0xff000000,
                    "path does not admit unrelated clipped siblings or hidden panel children");
            var reused = new View(c.activity); reused.setBackground(new ColorDrawable(0xffededed));
            reused.fixtureOffscreen = true; page.fixtureAttachView(reused);
            c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.color(reused) == PALETTE.color(Role.BACKGROUND),
                    "direct adapter child inherits its revealed panel rule through clipped ancestors");
            int reads = label.fixtureVisibleRectReads;
            for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
            check(label.fixtureVisibleRectReads == reads && Handler.pending() == 0, "stable panel never retries clean frames");
            c.disable();
            check(MonetRuntimeChecks.color(panel.view) == 0xffededed && MonetRuntimeChecks.text(label) == 0xff000000,
                    "merged panel close restores native colors and releases paths");
        }
        System.out.println("PASS merged clipped-ancestor " + (emoji ? "emoji" : "plus") + " path: 20 lifecycles, hidden/sibling isolation, stable frames, close");
    }

    private static void plusLateVisibility() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var chat = new ChattingUILayout(c.activity); chat.setId(0x7f0a49c5); c.root.addView(chat);
            Panel panel = panel(c, false, chat);
            panel.view.setId(0x7f0a0ef2);
            var page = new ViewGroup(c.activity); page.setVisibility(View.GONE); panel.view.addView(page);
            var label = new TextView(c.activity); label.setTextColor(0xff000000); page.addView(label);
            c.enable(); c.root.getViewTreeObserver().draw();
            panel.show.run(); c.root.getViewTreeObserver().draw();
            int nativeText = MonetRuntimeChecks.text(label);
            check(nativeText == 0xff000000, "hidden plus page is not colored during panel's first scan");
            page.setVisibility(View.VISIBLE); c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE),
                    "plus page's real VISIBLE event requeues the active app panel");
            c.disable();
            check(MonetRuntimeChecks.text(label) == nativeText, "late plus page compare-restores on close");
        }
        System.out.println("PASS plus late child visibility: hidden on first scan, recolored after native VISIBLE event");
    }
    private static void emojiLateVisibility() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var chat = new ChattingUILayout(c.activity); chat.setId(0x7f0a49c5); c.root.addView(chat);
            Panel panel = panel(c, true, chat);
            var page = new ViewGroup(c.activity); page.setVisibility(View.GONE); panel.view.addView(page);
            var label = new TextView(c.activity); label.setTextColor(0xff000000); page.addView(label);
            c.enable(); c.root.getViewTreeObserver().draw();
            panel.show.run(); c.root.getViewTreeObserver().draw();
            int nativeText = MonetRuntimeChecks.text(label);
            check(nativeText == 0xff000000, "hidden emoji page is not colored during panel's first scan");
            page.setVisibility(View.VISIBLE); c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE),
                    "emoji page's real VISIBLE event requeues the active panel");
            c.disable();
            check(MonetRuntimeChecks.text(label) == nativeText, "late emoji page compare-restores on close");
        }
        System.out.println("PASS emoji late child visibility: hidden on first scan, recolored after native VISIBLE event");
    }

    private static void panelBoundaries() throws Exception {

        for (boolean emoji : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var chat = new ChattingUILayout(c.activity); chat.setId(0x7f0a49c5); c.root.addView(chat);
            Panel target = panel(c, emoji, chat);
            Panel outside = panel(c, emoji, c.root);
            c.enable(); outside.show.run(); c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.color(outside.view) == 0xffededed, "non-chat panel stays outside visibility admission");
            c.app.stop(c.activity); target.show.run(); c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.color(target.view) == 0xffededed, "stopped chat panel remains native");
            target.hide.run(); outside.hide.run(); c.app.resume(c.activity); c.pump();
            long free = c.resources.definition.budget().cacheBytes() - c.resources.cacheBytes.used();
            try (var held = c.resources.cacheBytes.reserve(MonetSettings.ID, free)) {
                target.show.run(); c.root.getViewTreeObserver().draw();
                check(MonetRuntimeChecks.color(target.view) == 0xffededed && target.view.tags() == 0,
                        "panel quota refusal leaves native color and no journal prefix");
            }
            int reads = target.view.fixtureVisibleRectReads;
            c.root.getViewTreeObserver().draw();
            check(target.view.fixtureVisibleRectReads == reads && ViewTreeObserver.pending() == 0 && Handler.pending() == 0,
                    "quota release alone never polls or retries panel");
            target.show.run(); c.root.getViewTreeObserver().draw();
            check(MonetRuntimeChecks.color(target.view) == PALETTE.color(Role.BACKGROUND), "real native visibility event retries after quota release");
            target.view.setBackground(new ColorDrawable(0xff345678)); c.root.getViewTreeObserver().draw();
            c.disable();
            check(MonetRuntimeChecks.color(target.view) == 0xff345678, "panel native custom-color later write survives close");
        }
        unrelatedAttachBudget();
        System.out.println("PASS panel scope/stopped/quota/event-only retry/native later-write boundaries and unrelated attach budget");
    }

    private static void unrelatedAttachBudget() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var unrelated = new ViewGroup(c.activity); c.root.addView(unrelated);
            c.enable(); c.pump();
            unrelated.fixtureParentReads = 0;
            View.fixtureParentReadsTotal = 0; View.fixtureRootReads = 0;
            long cache = c.resources.cacheBytes.used();
            for (int index = 0; index < 1000; index++) unrelated.fixtureAttachView(new View(c.activity));
            check(View.fixtureRootReads == 0, "non-chat attach rejects before window lookup");
            check(View.fixtureParentReadsTotal <= 3000, "1000 unrelated attaches use at most three parent reads including native attach validation");
            check(unrelated.fixtureParentReads == 1000, "non-chat candidate receives one bounded ancestor probe per attach");
            check(c.resources.cacheBytes.used() == cache, "unrelated attachment allocates no color journal");
            c.disable();
        }
        System.out.println("PASS 1000 non-chat attaches: at most three total parent reads, zero window probes or color journal growth");
    }

    private static void boundaries() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var rows = new ArrayList<MMNeat7extView>(); var list = list(c, rows, 1);
            c.enable(); list.onLayout(false, 0, 0, 100, 100);
            var observer = c.root.getViewTreeObserver(); var first = new AtomicBoolean(true);
            ViewTreeObserver.OnPreDrawListener cancel = () -> {
                if (first.getAndSet(false)) { rows.get(0).setBackground(background()); return false; } return true;
            };
            observer.addOnPreDrawListener(cancel);
            check(observer.dispatchOnPreDraw(), "host cancellation result is preserved");
            check(((GradientDrawable) rows.get(0).getBackground()).getColor().getDefaultColor() == NATIVE, "cancelled frame must not paint");
            observer.draw(); observer.removeOnPreDrawListener(cancel); check(themed(rows.get(0)), "next native frame colors queued change");
            rows.get(0).setBackground(background()); new ViewTreeObserver().draw();
            check(((GradientDrawable) rows.get(0).getBackground()).getColor().getDefaultColor() == NATIVE,
                    "foreign observer does not consume the registered window's batch");
            observer.draw(); check(themed(rows.get(0)), "registered observer consumes its own batch");
            c.app.stop(c.activity); rows.get(0).setBackground(background()); observer.draw();
            check(((GradientDrawable) rows.get(0).getBackground()).getColor().getDefaultColor() == NATIVE, "stopped window stays native");
            c.app.resume(c.activity); c.pump(); c.disable();
        }
        System.out.println("PASS native cancellation, foreign observer and stopped-window frame isolation");
    }
}
