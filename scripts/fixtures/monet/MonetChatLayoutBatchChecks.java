package com.nice.mm.runtime.host.monet;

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
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collection;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Layout and pre-draw share one quota-admitted batch for visible views and attached, shown chat. */
final class MonetChatLayoutBatchChecks {
    private static final int NATIVE_BUBBLE = 0xff95ec69;
    private static final int ROWS = 120;
    private static final MonetPalette PALETTE = MonetPalette.custom(0xff6750a4, false);

    private static MMNeat7extView bubble(MonetRuntimeChecks.Case c) {
        // The production whitelist deliberately requires this exact host class, not a test subclass.
        var view = new MMNeat7extView(c.app);
        view.setId(0x7f0a0f77);
        view.setBackground(background());
        return view;
    }

    public static void main(String[] args) throws Exception {
        switch (args[0]) {
            case "layout-batch" -> normal();
            case "layout-offscreen" -> attachedOffscreen();
            case "layout-quota" -> quotaRetry();
            default -> throw new IllegalArgumentException("unexpected test");
        }
    }

    static void run() {
        try {
            normal();
            attachedOffscreen();
            quotaRetry();
        } catch (Exception failure) { throw new AssertionError(failure); }
    }

    private static ChattingRecyclerView list(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
        var list = new ChattingRecyclerView(c.app);
        list.setId(0x7f0a0f67);
        c.root.addView(list);
        c.enable();
        check(c.registry.states().get(MonetSettings.ID).equals("ENABLED"), "layout batch installer succeeds");
        return list;
    }

    private static GradientDrawable background() {
        var original = new GradientDrawable();
        original.setCornerRadius(4);
        original.setColor(NATIVE_BUBBLE);
        return original;
    }

    private static int color(MMNeat7extView bubble) {
        return ((GradientDrawable) bubble.getBackground()).getColor().getDefaultColor();
    }

    private static boolean untouched(MMNeat7extView bubble) {
        return color(bubble) == NATIVE_BUBBLE
                && bubble.getCurrentTextColor() == 0xff000000 && bubble.tags() == 0;
    }

    private static boolean themed(MMNeat7extView bubble) {
        return color(bubble) == PALETTE.color(Role.BUBBLE_OUTGOING)
                && bubble.getCurrentTextColor() == PALETTE.color(Role.ON_BUBBLE_OUTGOING)
                && bubble.getWrappedTextView().getTextColors().getDefaultColor() == bubble.getCurrentTextColor()
                && bubble.tags() > 0;
    }

    private static int backgroundReads(Collection<MMNeat7extView> rows) {
        return rows.stream().mapToInt(row -> row.fixtureBackgroundReads).sum();
    }

    private static int pendingRoots(MonetRuntimeChecks.Case c) throws ReflectiveOperationException {
        Object state = c.root.getTag(0x7e0f4e41);
        check(state != null, "enabled decor exposes its actual Monet owner");
        var ownerField = state.getClass().getDeclaredField("owner");
        ownerField.setAccessible(true);
        Object owner = ((WeakReference<?>) ownerField.get(state)).get();
        var rootsField = MonetServices.class.getDeclaredField("roots");
        rootsField.setAccessible(true);
        return ((Collection<?>) rootsField.get(owner)).size();
    }

    private static void normal() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            var list = list(c);
            var subtree = new ViewGroup(c.app);
            var rows = new ArrayList<MMNeat7extView>();
            for (int i = 0; i < ROWS; i++) {
                var bubble = bubble(c);
                rows.add(bubble);
                subtree.addView(bubble);
            }
            var gone = bubble(c);
            gone.setVisibility(View.GONE);
            subtree.addView(gone);
            var invisible = bubble(c);
            invisible.setVisibility(View.INVISIBLE);
            subtree.addView(invisible);
            int loads = c.app.getResources().drawableLoads;
            int[] layouts = {0};
            list.nativeLayout = () -> { layouts[0]++; list.addView(subtree); };
            list.onLayout(true, 0, 0, 100, 100);
            check(layouts[0] == 1 && subtree.getChildCount() == ROWS + 2, "native layout attaches each row exactly once");
            check(rows.stream().allMatch(MonetChatLayoutBatchChecks::themed), "layout returns with the complete 120-row admitted batch themed");
            check(untouched(gone) && untouched(invisible), "GONE and INVISIBLE cached rows remain native and unowned");
            check(pendingRoots(c) == 0, "successful synchronous layout consumes the queued root");
            check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0, "successful layout removes its pre-draw without continuation work");
            check(rows.stream().allMatch(row -> row.fixtureMonetStateWrites == 1), "layout acquires one state per prepared row");
            int preparedReads = backgroundReads(rows);
            list.nativeLayout = () -> layouts[0]++;
            list.onLayout(false, 0, 0, 100, 100);
            c.root.getViewTreeObserver().draw();
            check(layouts[0] == 2 && backgroundReads(rows) == preparedReads,
                    "clean layout and following pre-draw never scan the consumed subtree again");

            MMNeat7extView late = rows.get(ROWS - 1);
            late.setTextColor(0xff333333);
            check(late.getCurrentTextColor() != 0xff333333, "late native text setter still maps synchronously");
            late.setBackground(background());
            check(color(late) == NATIVE_BUBBLE && pendingRoots(c) == 1 && ViewTreeObserver.pending() == 1,
                    "late background setter queues fresh work after layout consumed the old root");
            int lateReads = late.fixtureBackgroundReads;
            int otherReads = backgroundReads(rows.subList(0, ROWS - 1));
            c.root.getViewTreeObserver().draw();
            check(late.fixtureBackgroundReads > lateReads && backgroundReads(rows.subList(0, ROWS - 1)) == otherReads,
                    "late setter processes just its row and leaves unrelated backgrounds unread");
            check(themed(late) && pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0,
                    "late background setter is completely themed by its own pre-draw");
            check(c.app.getResources().drawableLoads == loads, "shared layout path performs no resource decode");
            check(c.resources.errors.isEmpty(), "normal layout reports no capacity or callback failure");
            c.disable();
            check(color(late) == NATIVE_BUBBLE && late.getCurrentTextColor() == 0xff333333, "disable restores the latest native background and late text setter");
        }
        System.out.println("PASS chat layout full batch, consumed roots, no duplicate pre-draw scan and late setters");
    }

    private static void attachedOffscreen() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            var list = list(c);
            var subtree = new ViewGroup(c.app);
            var visible = bubble(c);
            var offscreen = bubble(c);
            offscreen.fixtureOffscreen = true;
            subtree.addView(visible);
            subtree.addView(offscreen);
            int[] layouts = {0};
            list.nativeLayout = () -> { layouts[0]++; list.addView(subtree); };
            list.onLayout(true, 0, 0, 100, 100);
            check(offscreen.isAttachedToWindow() && offscreen.isShown(), "offscreen fixture is attached and visible by flag");
            check(themed(visible) && themed(offscreen), "layout prepares both attached and shown chat rows before recording");
            var observer = c.root.getViewTreeObserver();
            check(pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0 && observer.visibilityWatches() == 0,
                    "prepared rows need no visibility watch or follow-up draw");
            var rows = java.util.List.of(visible, offscreen);
            int preparedReads = backgroundReads(rows);
            observer.draw();
            offscreen.fixtureOffscreen = false;
            observer.scroll();
            check(pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0, "viewport entry schedules no work for the prepared chat row");
            list.nativeLayout = () -> layouts[0]++;
            list.onLayout(false, 0, 0, 100, 100);
            observer.draw();
            check(layouts[0] == 2 && backgroundReads(rows) == preparedReads,
                    "clean layout, viewport entry and draws leave the chat holder untouched");

            var ordinary = new View(c.app);
            var nativeBackground = new ColorDrawable(0xffffffff);
            ordinary.setBackground(nativeBackground);
            ordinary.fixtureOffscreen = true;
            c.root.addView(ordinary);
            observer.draw();
            check(ordinary.getBackground() == nativeBackground && ordinary.tags() == 0 && observer.visibilityWatches() == 2,
                    "ordinary offscreen view retains its native background under the visibility watch");
            ordinary.fixtureOffscreen = false;
            observer.scroll();
            check(pendingRoots(c) == 1 && ViewTreeObserver.pending() == 1, "ordinary viewport entry queues the clipped view");
            observer.draw();
            check(MonetRuntimeChecks.color(ordinary) == PALETTE.color(Role.SURFACE) && observer.visibilityWatches() == 0,
                    "ordinary viewport entry paints through its own event");
            check(backgroundReads(rows) == preparedReads,
                    "ordinary clipping and entry do not rescan either prepared chat row");
            check(c.resources.errors.isEmpty(), "attached offscreen flow reports no failure");
        }
        System.out.println("PASS attached, shown chat rows prepare before viewport entry, ordinary clipping stays event-driven");
    }

    private static void quotaRetry() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            var list = list(c);
            var subtree = new ViewGroup(c.app);
            var rows = new ArrayList<MMNeat7extView>();
            for (int i = 0; i < ROWS; i++) {
                var bubble = bubble(c);
                bubble.fixtureOffscreen = i % 2 != 0;
                rows.add(bubble);
                subtree.addView(bubble);
            }
            var nativeBackgrounds = rows.stream().map(View::getBackground).toList();
            long baselineBytes = c.resources.cacheBytes.used();
            long baselineEntries = c.resources.cacheEntries.used();
            long available = c.resources.definition.budget().cacheBytes() - baselineBytes;
            int[] layouts = {0};
            list.nativeLayout = () -> { layouts[0]++; list.addView(subtree); };
            var observer = c.root.getViewTreeObserver();
            try (var held = c.resources.cacheBytes.reserve(MonetSettings.ID, available - 16384)) {
                long heldBytes = c.resources.cacheBytes.used();
                list.onLayout(true, 0, 0, 100, 100);
                check(layouts[0] == 1, "quota refusal still executes native layout exactly once");
                check(rows.stream().allMatch(MonetChatLayoutBatchChecks::untouched), "quota-refused layout must leave the entire batch unwritten, never a colored prefix");
                for (int i = 0; i < rows.size(); i++) check(rows.get(i).getBackground() == nativeBackgrounds.get(i),
                        "quota-refused layout never replaces a native drawable");
                check(c.resources.cacheBytes.used() == heldBytes && c.resources.cacheEntries.used() == baselineEntries,
                        "quota refusal retains no partial state or property charge");
                check(pendingRoots(c) == 1 && ViewTreeObserver.pending() == 1, "quota refusal preserves root and scheduled pre-draw fallback");
                int layoutReads = backgroundReads(rows);
                observer.draw();
                check(backgroundReads(rows) > layoutReads, "pre-draw retries the held root");
                check(rows.stream().allMatch(MonetChatLayoutBatchChecks::untouched) && pendingRoots(c) == 1,
                        "a refused pre-draw also keeps the full native batch queued for an event-driven retry");
                for (int i = 0; i < rows.size(); i++) check(rows.get(i).getBackground() == nativeBackgrounds.get(i),
                        "refused pre-draw never replaces a native drawable");
                int refusedReads = backgroundReads(rows);
                for (int frame = 0; frame < 24; frame++) observer.draw();
                check(backgroundReads(rows) == refusedReads && ViewTreeObserver.pending() == 0 && Handler.pending() == 0,
                        "quota refusal leaves stable frames free of holder scans and continuation work");
            }
            check(c.resources.cacheBytes.used() == baselineBytes, "releasing the held quota returns exactly to baseline");
            list.nativeLayout = () -> layouts[0]++;
            list.onLayout(false, 0, 0, 100, 100); // No setter, reattach or Activity resume to manufacture a new root.
            check(layouts[0] == 2 && rows.stream().allMatch(MonetChatLayoutBatchChecks::themed),
                    "quota release and a later layout retry the retained root and theme every row together");
            check(pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0 && Handler.pending() == 0,
                    "successful quota retry consumes its root and all duplicate work");
            int appliedReads = backgroundReads(rows);
            observer.draw();
            check(backgroundReads(rows) == appliedReads, "successful retry leaves no follow-up batch scan");
            check(!c.resources.errors.isEmpty(), "quota refusal is reported through the existing bounded diagnostic");
            c.disable();
            check(rows.stream().allMatch(row -> color(row) == NATIVE_BUBBLE && row.tags() == 0), "disable restores and releases every row after the successful retry");
        }
        System.out.println("PASS layout quota refusal writes zero rows, retains the root without polling and retries all rows after release");
    }
}
