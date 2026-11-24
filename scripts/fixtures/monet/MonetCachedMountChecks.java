package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetPalette.Role;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.ui.widget.MMNeat7extView;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Cached mount inputs after native layout, sampled before HWUI recording; not device pixels. */
public final class MonetCachedMountChecks {
    private static final int SEED = 0xff6750a4;
    private static final int BUBBLE = 0xff95ec69;
    private static final MonetPalette PALETTE = MonetPalette.custom(SEED, false);

    public static void main(String[] args) throws Exception {
        String suite = args.length == 0 ? "all" : args[0];
        if (suite.equals("all") || suite.equals("launcher")) mounts(false);
        if (suite.equals("all") || suite.equals("standalone")) mounts(true);
        if (suite.equals("all") || suite.equals("boundaries")) boundaries();
        if (suite.equals("all") || suite.equals("quota")) quota();
        if (suite.equals("all") || suite.equals("traversal")) traversal();
        if (suite.equals("all") || suite.equals("work")) ordinaryRowWork();
    }

    private static void settings(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }

    private static ViewGroup chatLayout(Activity activity) throws Exception {
        return (ViewGroup) Class.forName("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
                .getConstructor(android.content.Context.class).newInstance(activity);
    }

    private static ChattingRecyclerView list(Activity activity, int rows, AtomicInteger layouts) {
        var list = new ChattingRecyclerView(activity); list.setId(0x7f0a0f67);
        list.nativeLayout = layouts::incrementAndGet;
        for (int index = 0; index < rows; index++) list.addView(row(activity));
        return list;
    }

    private static MMNeat7extView row(Activity activity) {
        var row = new MMNeat7extView(activity); row.setId(0x7f0a0f77);
        var background = new GradientDrawable(); background.setCornerRadius(4); background.setColor(BUBBLE);
        row.setBackground(background); row.setTextColor(0xff000000); return row;
    }

    private static int fill(View row) {
        return ((GradientDrawable) row.getBackground()).getColor().getDefaultColor();
    }

    private static void paired(ChattingRecyclerView list, String reason) {
        for (int index = 0; index < list.getChildCount(); index++) {
            var row = (MMNeat7extView) list.getChildAt(index);
            check(fill(row) == PALETTE.color(Role.BUBBLE_OUTGOING)
                    && row.getCurrentTextColor() == PALETTE.color(Role.ON_BUBBLE_OUTGOING)
                    && row.getWrappedTextView().getTextColors().getDefaultColor() == row.getCurrentTextColor(), reason);
        }
    }

    private static void nativeRows(ChattingRecyclerView list, String reason) {
        for (int index = 0; index < list.getChildCount(); index++) {
            View row = list.getChildAt(index);
            check(fill(row) == BUBBLE && row.tags() == 0, reason);
        }
    }

    private static void clipped(View root, boolean value) {
        root.fixtureOffscreen = value;
        if (root instanceof ViewGroup group)
            for (int index = 0; index < group.getChildCount(); index++) clipped(group.getChildAt(index), value);
    }

    private static int reads(ChattingRecyclerView list) {
        int total = 0;
        for (int index = 0; index < list.getChildCount(); index++) {
            View row = list.getChildAt(index);
            total += row.fixtureBackgroundReads + row.fixtureParentReads + row.fixtureVisibleRectReads;
        }
        return total;
    }

    private record Target(Activity activity, ViewGroup decor, ViewGroup container) { }
    private static Target target(MonetRuntimeChecks.Case c, boolean standalone) {
        Activity activity = standalone ? new com.tencent.mm.ui.chatting.ChattingUI(c.app)
                : new com.tencent.mm.ui.LauncherUI(c.app);
        var decor = (ViewGroup) activity.getWindow().getDecorView();
        var container = new ViewGroup(activity);
        container.setId(standalone ? 0x7f0a49c5 : android.R.id.content);
        decor.addView(container); c.app.start(activity); c.app.resume(activity); c.pump();
        return new Target(activity, decor, container);
    }

    private static void postLayoutMount(Target target, View mount) {
        var observer = target.decor().getViewTreeObserver(); var once = new AtomicBoolean();
        ViewTreeObserver.OnDrawListener attach = () -> {
            if (once.compareAndSet(false, true)) target.container().addView(mount);
        };
        observer.addOnDrawListener(attach); observer.draw(); observer.removeOnDrawListener(attach);
        // No extra traversal, list onLayout, scroll or public background setter is fabricated.
    }

    private static void mounts(boolean standalone) throws Exception {
        for (boolean wrapped : new boolean[]{false, true}) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var layouts = new AtomicInteger();
            var list = list(c.activity, 24, layouts);
            ViewGroup mount = wrapped ? chatLayout(c.activity) : list;
            View clippedSibling = new View(c.activity); clippedSibling.setBackground(new ColorDrawable(0xffffffff));
            if (wrapped) { mount.addView(list); mount.addView(clippedSibling); }
            c.root.addView(mount); c.enable(); list.onLayout(false, 0, 0, 100, 100); c.pump();
            paired(list, "source window verifies the cached list");
            Target target = target(c, standalone);
            for (int cycle = 0; cycle < 24; cycle++) {
                if (mount.getParent() instanceof ViewGroup parent) parent.removeView(mount);
                Handler.drain(); nativeRows(list, "removed cache compare-restores its previous window");
                int count = layouts.get(); clipped(mount, true);
                postLayoutMount(target, mount);
                System.out.printf("cached mount standalone=%s wrapped=%s cycle=%d first=%08x layouts=%d/%d%n",
                        standalone, wrapped, cycle, fill(list.getChildAt(0)), layouts.get(), count);
                paired(list, "post-layout cache has paired colors before off-window recording");
                check(layouts.get() == count, "cached mount has zero new native list layouts");
                if (wrapped) check(MonetRuntimeChecks.color(clippedSibling) == 0xffffffff && clippedSibling.tags() == 0,
                        "an unrelated clipped sibling is traversed only, never colored");
                int reads = reads(list); clipped(mount, false); target.decor().getViewTreeObserver().draw();
                for (int frame = 0; frame < 120; frame++) target.decor().getViewTreeObserver().draw();
                check(reads(list) == reads, "translation reveal and stable frames never rescan prepared rows");
                check(Handler.pending() == 0 && ViewTreeObserver.pending() == 0, "cached mount leaves no polling");
            }
            c.disable(); nativeRows(list, "closing restores the final destination's native state");
        }
        System.out.println("PASS cached direct/wrapped mounts, 24 reuses and stable frames: " + (standalone ? "ChattingUI jmc" : "Launcher ordinary container"));
    }

    private static void boundaries() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var layouts = new AtomicInteger(); var mount = chatLayout(c.activity);
            var first = list(c.activity, 2, layouts); var second = list(c.activity, 2, layouts);
            var hidden = list(c.activity, 1, layouts); hidden.setVisibility(View.GONE);
            var wrong = list(c.activity, 1, layouts); wrong.setId(1234);
            // Wrong list is outside ChattingUILayout: exact type alone is not chat scope.
            var ordinary = new ViewGroup(c.activity); ordinary.addView(wrong);
            mount.addView(first); mount.addView(second); mount.addView(hidden);
            c.root.addView(mount); c.root.addView(ordinary); c.enable();
            first.onLayout(false, 0, 0, 100, 100); second.onLayout(false, 0, 0, 100, 100); c.pump();
            c.root.removeView(mount); c.root.removeView(ordinary); Handler.drain();
            Target target = target(c, false); clipped(mount, true); clipped(ordinary, true);
            postLayoutMount(target, mount); postLayoutMount(target, ordinary);
            paired(first, "first shown list cannot be shadowed by the last list pointer");
            paired(second, "second shown list is prepared in the same mount batch");
            View rewritten = first.getChildAt(0);
            var replacement = new GradientDrawable(); replacement.setCornerRadius(4); replacement.setColor(BUBBLE);
            rewritten.setBackground(replacement); target.decor().getViewTreeObserver().draw();
            paired(first, "a recorded dirty row retains its earlier shown-list eligibility after another list became the last pointer");
            var inserted = row(c.activity); inserted.fixtureOffscreen = true;
            first.addView(inserted); target.decor().getViewTreeObserver().draw();
            paired(first, "a new direct body attach promotes its actual first-list parent without a fabricated layout");
            nativeRows(hidden, "hidden cache is never admitted"); nativeRows(wrong, "unscoped exact list type is never admitted");
            var outside = list(c.activity, 1, layouts); nativeRows(outside, "detached cache never inherits destination ownership");
            check(layouts.get() == 2, "multi-list return does not fabricate native layout");
            int reads = reads(first) + reads(second);
            for (int frame = 0; frame < 120; frame++) target.decor().getViewTreeObserver().draw();
            check(reads(first) + reads(second) == reads, "two shown lists have no stable-frame scans");
            c.disable(); nativeRows(first, "first list restores independently"); nativeRows(second, "second list restores independently");
        }
        System.out.println("PASS two shown lists, hidden/detached/unknown scope and window isolation");
    }

    private static void quota() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var layouts = new AtomicInteger(); var list = list(c.activity, 120, layouts);
            var mount = chatLayout(c.activity); mount.addView(list); c.root.addView(mount);
            c.enable(); list.onLayout(false, 0, 0, 100, 100); c.pump();
            c.root.removeView(mount); Handler.drain(); Target target = target(c, true); clipped(mount, true);
            long free = c.resources.definition.budget().cacheBytes() - c.resources.cacheBytes.used();
            try (var held = c.resources.cacheBytes.reserve(MonetSettings.ID, free - 16384)) {
                postLayoutMount(target, mount); nativeRows(list, "quota refusal has zero colored prefix");
                int reads = reads(list);
                for (int frame = 0; frame < 120; frame++) target.decor().getViewTreeObserver().draw();
                check(reads(list) == reads && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                        "retained mount hint does not turn quota refusal into polling");
            }
            target.decor().fixtureResize(800, 1200, 1080, 1920); ViewTreeObserver.drawAll();
            paired(list, "next real decor event retries the retained mount after quota release");
            check(layouts.get() == 1, "quota recovery still has zero new list layouts");
            c.disable(); nativeRows(list, "quota-recovered state closes independently");
        }
        System.out.println("PASS mount quota admission, no polling, real-event retry and close");
    }

    private static void ordinaryRowWork() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var layouts = new AtomicInteger(); var list = list(c.activity, 1, layouts);
            c.root.addView(list); c.enable(); list.onLayout(false, 0, 0, 100, 100); c.pump();
            for (int cycle = 0; cycle < 24; cycle++) {
                var row = new fixture.CachedMountRow(c.activity); row.addView(row(c.activity)); list.addView(row);
                row.childCountReads = 0; c.root.getViewTreeObserver().draw();
                if (cycle == 0) System.out.println("ordinary group-row childCountReads=" + row.childCountReads);
                check(row.childCountReads == 2, "known-list row additions use only the single color walk, not a mount probe of the message subtree");
                check(fill(row.getChildAt(0)) == PALETTE.color(Role.BUBBLE_OUTGOING), "ordinary added row still receives paired bubble fill");
                int reads = row.childCountReads;
                for (int frame = 0; frame < 120; frame++) c.root.getViewTreeObserver().draw();
                check(row.childCountReads == reads, "ordinary row additions leave no stable-frame child scans");
                list.removeView(row); Handler.drain();
            }
        }
        System.out.println("PASS 24 normal group-row additions use one color walk and no extra message-tree mount probe");
    }

    private static void traversal() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); var layouts = new AtomicInteger(); var mount = chatLayout(c.activity);
            for (int index = 0; index < 2200; index++) mount.addView(new View(c.activity));
            var list = list(c.activity, 1, layouts); mount.addView(list); c.root.addView(mount);
            c.enable(); list.onLayout(false, 0, 0, 100, 100); c.pump();
            c.root.removeView(mount); Handler.drain(); Target target = target(c, false); clipped(mount, true);
            postLayoutMount(target, mount); nativeRows(list, "probe plus color traversal beyond 4096 must refuse the entire batch");
            int reads = reads(list);
            for (int frame = 0; frame < 120; frame++) target.decor().getViewTreeObserver().draw();
            check(reads(list) == reads && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                    "traversal refusal leaves no implicit frame retries");
            c.disable(); nativeRows(list, "overflow refusal owns no writes to close");
        }
        System.out.println("PASS mount probe and color scan share the 4096-node hard limit");
    }
}
