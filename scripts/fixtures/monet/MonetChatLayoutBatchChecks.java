package com.nice.mm.runtime.host.monet;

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

/** Layout and pre-draw share one visible, quota-admitted batch; no simulated device timing. */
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
            var hidden = bubble(c);
            hidden.setVisibility(View.GONE);
            subtree.addView(hidden);
            int loads = c.app.getResources().drawableLoads;
            int[] layouts = {0};
            list.nativeLayout = () -> { layouts[0]++; list.addView(subtree); };
            list.onLayout(true, 0, 0, 100, 100);
            check(layouts[0] == 1 && subtree.getChildCount() == ROWS + 1, "native layout attaches each row exactly once");
            check(rows.stream().allMatch(MonetChatLayoutBatchChecks::themed), "layout returns with the complete 120-row admitted batch themed");
            check(untouched(hidden), "GONE cached row remains native and unowned");
            check(pendingRoots(c) == 0, "successful synchronous layout consumes the queued root");
            check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0, "successful layout removes its pre-draw without continuation work");
            check(rows.stream().allMatch(row -> row.fixtureVisibleRectReads == 1), "layout uses the shared visible-rect admission walk once");
            list.nativeLayout = () -> layouts[0]++;
            list.onLayout(false, 0, 0, 100, 100);
            c.root.getViewTreeObserver().draw();
            check(layouts[0] == 2 && rows.stream().allMatch(row -> row.fixtureVisibleRectReads == 1), "clean layout and following pre-draw never scan the consumed subtree again");

            MMNeat7extView late = rows.get(ROWS - 1);
            late.setTextColor(0xff333333);
            check(late.getCurrentTextColor() != 0xff333333, "late native text setter still maps synchronously");
            late.setBackground(background());
            check(color(late) == NATIVE_BUBBLE && pendingRoots(c) == 1 && ViewTreeObserver.pending() == 1,
                    "late background setter queues fresh work after layout consumed the old root");
            c.root.getViewTreeObserver().draw();
            check(themed(late) && pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0,
                    "late background setter is completely themed by its own pre-draw");
            check(late.fixtureVisibleRectReads == 2 && rows.get(0).fixtureVisibleRectReads == 1, "late setter does not rescan unrelated rows");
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
            check(themed(visible) && untouched(offscreen), "layout respects global clipping instead of styling an attached offscreen row");
            var observer = c.root.getViewTreeObserver();
            check(pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0 && observer.visibilityWatches() == 2,
                    "offscreen row is watched by events after consuming the successful batch");
            observer.draw();
            check(visible.fixtureVisibleRectReads == 1 && offscreen.fixtureVisibleRectReads == 1, "offscreen batch leaves no duplicate pre-draw scan");
            offscreen.fixtureOffscreen = false;
            observer.scroll();
            check(pendingRoots(c) == 1 && ViewTreeObserver.pending() == 1, "viewport entry queues the previously clipped row");
            list.nativeLayout = () -> layouts[0]++;
            list.onLayout(false, 0, 0, 100, 100);
            check(layouts[0] == 2 && themed(offscreen), "later layout themes the entering row before returning");
            check(pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0 && observer.visibilityWatches() == 0,
                    "entering-row layout consumes fresh root and retires visibility watches");
            int reads = offscreen.fixtureVisibleRectReads;
            observer.draw();
            check(offscreen.fixtureVisibleRectReads == reads && visible.fixtureVisibleRectReads == 1, "entering-row success never repeats the unrelated or consumed walk");
            check(c.resources.errors.isEmpty(), "attached offscreen flow reports no failure");
        }
        System.out.println("PASS attached offscreen chat rows stay native until viewport entry and one admitted layout");
    }

    private static void quotaRetry() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            var list = list(c);
            var subtree = new ViewGroup(c.app);
            var rows = new ArrayList<MMNeat7extView>();
            for (int i = 0; i < ROWS; i++) {
                var bubble = bubble(c);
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
                observer.draw();
                check(rows.stream().allMatch(MonetChatLayoutBatchChecks::untouched) && pendingRoots(c) == 1,
                        "a refused pre-draw also keeps the full native batch queued for an event-driven retry");
                for (int i = 0; i < rows.size(); i++) check(rows.get(i).getBackground() == nativeBackgrounds.get(i),
                        "refused pre-draw never replaces a native drawable");
                check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0, "quota refusal never polls or schedules continuation frames");
            }
            check(c.resources.cacheBytes.used() == baselineBytes, "releasing the held quota returns exactly to baseline");
            list.nativeLayout = () -> layouts[0]++;
            list.onLayout(false, 0, 0, 100, 100); // No setter, reattach or Activity resume to manufacture a new root.
            check(layouts[0] == 2 && rows.stream().allMatch(MonetChatLayoutBatchChecks::themed),
                    "quota release and a later layout retry the retained root and theme every row together");
            check(pendingRoots(c) == 0 && ViewTreeObserver.pending() == 0 && Handler.pending() == 0,
                    "successful quota retry consumes its root and all duplicate work");
            int reads = rows.get(0).fixtureVisibleRectReads;
            observer.draw();
            check(rows.stream().allMatch(row -> row.fixtureVisibleRectReads == reads), "successful retry leaves no follow-up batch scan");
            check(!c.resources.errors.isEmpty(), "quota refusal is reported through the existing bounded diagnostic");
            c.disable();
            check(rows.stream().allMatch(row -> color(row) == NATIVE_BUBBLE && row.tags() == 0), "disable restores and releases every row after the successful retry");
        }
        System.out.println("PASS layout quota refusal writes zero rows, retains the root without polling and retries all rows after release");
    }
}
