package com.nice.mm.runtime.host.monet;

import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewTreeObserver;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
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
            for (String item : new String[]{"late", "hidden", "quota", "boundaries"}) {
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
