package com.nice.mm.runtime.host.monet;

import android.content.res.ColorStateList;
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
import com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView;
import com.tencent.mm.ui.MMActivity;
import com.tencent.mm.ui.chatting.ChattingImageBGView;
import com.tencent.mm.ui.chatting.component.v2;
import com.tencent.mm.ui.widget.MMNeat7extView;
import java.util.ArrayList;
import java.util.List;
import java.lang.ref.WeakReference;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;

/** Production adapter behavior and work counts. These are not ART, pixels or frame timings. */
public final class MonetPerformanceChecks {
    private static final MonetPalette PALETTE = MonetPalette.custom(0xff6750a4, false);
    private static final int NATIVE_BUBBLE = 0xff95ec69;

    public static void main(String[] args) throws Exception {
        String selected = args.length == 0 ? "all" : args[0];
        if (selected.equals("all")) {
            int failures = 0;
            for (String suite : new String[]{"cold-window", "neutral", "retire", "queue", "clips", "image", "setter", "attach", "bars", "partial", "hidden-scroll",
                    "mixed-clips", "held-list", "emoji-children", "plus-children", "split-clips", "repeat-reveal"}) {
                try { main(new String[]{suite}); }
                catch (AssertionError failure) {
                    failures++;
                    System.out.println("FAIL " + suite + ": " + failure.getMessage());
                }
            }
            check(failures == 0, "bounded-work/cold-window regression failures=" + failures);
            return;
        }
        if (selected.equals("all") || selected.equals("cold-window")) coldWindow();
        if (selected.equals("all") || selected.equals("neutral")) neutral();
        if (selected.equals("all") || selected.equals("retire")) retirement();
        if (selected.equals("all") || selected.equals("queue")) queueScope();
        if (selected.equals("all") || selected.equals("clips")) clippedScope();
        if (selected.equals("all") || selected.equals("image")) imageOwnership();
        if (selected.equals("all") || selected.equals("setter")) repeatedSetter();
        if (selected.equals("attach")) directAttachment();
        if (selected.equals("bars")) translucentAndLateBars();
        if (selected.equals("partial")) partialWrites();
        if (selected.equals("hidden-scroll")) hiddenScroll();
        if (selected.equals("mixed-clips")) mixedClips();
        if (selected.equals("split-clips")) { splitClips(); sparseClips(); }
        if (selected.equals("repeat-reveal")) repeatReveal();
        if (selected.equals("held-list")) heldList();
        if (selected.equals("emoji-children")) panelChildren(true);
        if (selected.equals("plus-children")) panelChildren(false);
    }

    static void run() {
        try { main(new String[]{"all"}); }
        catch (Exception failure) { throw new AssertionError(failure); }
    }

    private static void settings(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
        c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
    }

    private static GradientDrawable nativeBubble() {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(NATIVE_BUBBLE);
        shape.setCornerRadius(4);
        return shape;
    }

    private static MMNeat7extView bubble(android.content.Context context) {
        MMNeat7extView view = new MMNeat7extView(context);
        view.setId(0x7f0a0f77);
        view.setBackground(nativeBubble());
        return view;
    }

    private static int bubbleColor(MMNeat7extView view) {
        return ((GradientDrawable) view.getBackground()).getColor().getDefaultColor();
    }

    private static boolean themed(MMNeat7extView view) {
        return bubbleColor(view) == PALETTE.color(Role.BUBBLE_OUTGOING)
                && view.getCurrentTextColor() == PALETTE.color(Role.ON_BUBBLE_OUTGOING);
    }

    private static int clippedRootCount(MonetRuntimeChecks.Case c) {
        try {
            Object state = c.root.getTag(0x7e0f4e41);
            var ownerField = state.getClass().getDeclaredField("owner");
            ownerField.setAccessible(true);
            Object owner = ((WeakReference<?>) ownerField.get(state)).get();
            var windowsField = MonetServices.class.getDeclaredField("windows");
            windowsField.setAccessible(true);
            Object window = ((List<?>) windowsField.get(owner)).get(0);
            var clippedField = window.getClass().getDeclaredField("clipped");
            clippedField.setAccessible(true);
            int count = ((List<?>) clippedField.get(window)).size();
            try {
                var rootField = window.getClass().getDeclaredField("clippedRoot");
                rootField.setAccessible(true);
                Object root = rootField.get(window);
                if (root instanceof WeakReference<?> reference && reference.get() != null) count++;
            } catch (NoSuchFieldException oldLayout) { /* The actual old renderer has only the 32 leaf slots. */ }
            return count;
        } catch (ReflectiveOperationException failure) { throw new AssertionError(failure); }
    }

    private static void coldWindow() {
        for (boolean separateChatActivity : new boolean[]{false, true}) {
            try (var c = new MonetRuntimeChecks.Case(app -> app)) {
                settings(c);
                android.app.Activity chat = separateChatActivity ? new MMActivity(c.app) : c.activity;
                ViewGroup decor = (ViewGroup) chat.getWindow().getDecorView();
                if (separateChatActivity) decor.setBackground(new ColorDrawable(0xffededed));
                ChattingRecyclerView list = new ChattingRecyclerView(new android.content.ContextWrapper(chat));
                list.setId(0x7f0a0f67);
                MMNeat7extView row = bubble(chat);
                list.addView(row);
                decor.addView(list);
                c.configuration.put(MonetSettings.ENABLED.id(), true);
                c.registry.apply(c.configuration, 3180);
                check(Handler.pending() > 0, "cold fixture leaves the asynchronous launcher bootstrap undelivered");
                int loads = c.app.getResources().drawableLoads;
                list.onLayout(true, 0, 0, 100, 100);
                check(themed(row), "chat layout must theme an already active window before asynchronous launcher bootstrap, separate=" + separateChatActivity);
                check(c.app.getResources().drawableLoads == loads, "cold-window synchronous binding performs no resource load");
                c.pump();
                c.disable();
                check(bubbleColor(row) == NATIVE_BUBBLE && row.tags() == 0, "cold admitted window restores normally");
            }
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            c.enable();
            var wallet = new com.tencent.mm.plugin.wallet.WalletUI(c.app);
            var list = new ChattingRecyclerView(c.activity); // Context and actual window deliberately disagree.
            list.setId(0x7f0a0f67);
            var row = bubble(c.activity);
            list.addView(row);
            ((ViewGroup) wallet.getWindow().getDecorView()).addView(list);
            list.onLayout(true, 0, 0, 100, 100);
            c.pump();
            check(bubbleColor(row) == NATIVE_BUBBLE && row.tags() == 0, "context fallback must never claim a foreign payment window");
        }
        System.out.println("PASS cold launcher/decor-context and active chat windows before bootstrap; foreign window rejected");
    }

    private static void neutral() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var rows = new ArrayList<TextView>();
            for (int i = 0; i < 120; i++) {
                TextView row = new TextView(c.activity);
                row.setBackground(new ColorDrawable(0xff123456));
                row.setTextColor(0xff2468ac);
                row.setHintTextColor(0xffabcdef);
                rows.add(row);
                c.root.addView(row);
            }
            c.enable();
            check(rows.stream().allMatch(row -> row.fixtureMonetStateWrites == 0 && row.tags() == 0),
                    "unmapped semantic rows never allocate or attach a transient Monet journal state");
            for (int cycle = 0; cycle < 24; cycle++) {
                for (TextView row : rows) row.setBackgroundColor(0xff123456);
                for (TextView row : rows) row.setTextColor(0xff2468ac);
                check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0,
                        "unmapped stable background writes enqueue no rendering or retirement work");
            }
            check(rows.stream().allMatch(row -> row.fixtureMonetStateWrites == 0
                    && ((ColorDrawable) row.getBackground()).getColor() == 0xff123456
                    && row.getTextColors().getDefaultColor() == 0xff2468ac), "semantic backgrounds and labels stay unchanged");
        }
        System.out.println("PASS 120 semantic rows / 24 repeated writes: zero temporary journal states or queued work");
    }

    private static void retirement() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var unrelated = new ArrayList<TextView>();
            for (int i = 0; i < 120; i++) {
                var view = new TextView(c.activity);
                unrelated.add(view);
                c.root.addView(view);
            }
            var cachedRow = new ViewGroup(c.activity);
            var label = new TextView(c.activity);
            cachedRow.addView(label);
            c.root.addView(cachedRow);
            c.enable();
            for (int cycle = 0; cycle < 24; cycle++) {
                for (TextView view : unrelated) view.fixtureParentReads = 0;
                c.root.removeView(cachedRow);
                Handler.drain();
                check(label.tags() == 0 && label.getTextColors().getDefaultColor() == 0xff000000,
                        "strongly cached removed subtree is compared, restored and released");
                int visits = unrelated.stream().mapToInt(view -> view.fixtureParentReads).sum();
                check(visits == 0, "retiring one cached row must not scan 120 unrelated live records; parent reads=" + visits);
                c.root.addView(cachedRow);
                c.pump();
                check(label.tags() > 0, "restored row can be rebound in the next generation of host layout");
            }
            for (TextView view : unrelated) view.fixtureParentReads = 0;
            int applied = label.getTextColors().getDefaultColor();
            c.root.removeView(cachedRow);
            c.root.addView(cachedRow); // A recycler detach/reattach inside one native operation.
            Handler.drain();
            check(label.getTextColors().getDefaultColor() == applied && label.tags() > 0,
                    "reattached row retains its applied value without a restore/retint cycle");
            check(unrelated.stream().allMatch(view -> view.fixtureParentReads == 0), "reattachment cancels unrelated retirement work");
        }
        System.out.println("PASS 24 cached-row detach/rebind cycles and immediate reattachment without unrelated journal scans");
    }

    private static void queueScope() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            TextView unrelated = new TextView(c.activity);
            c.root.addView(unrelated);
            var list = new ChattingRecyclerView(c.activity);
            list.setId(0x7f0a0f67);
            var rows = new ArrayList<MMNeat7extView>();
            for (int i = 0; i < 64; i++) {
                var view = bubble(c.activity);
                rows.add(view);
                list.addView(view);
            }
            c.root.addView(list);
            c.enable();
            unrelated.fixtureVisibleRectReads = 0;
            for (var row : rows) row.setBackground(nativeBubble());
            c.root.getViewTreeObserver().draw();
            check(rows.stream().allMatch(MonetPerformanceChecks::themed), "all 64 late native bubbles are themed together");
            check(unrelated.fixtureVisibleRectReads == 0,
                    "dirty-root overflow merges inside the affected chat list, never into an unrelated window subtree");
        }
        System.out.println("PASS 64 dirty bubble roots coalesce within the chat subtree and leave unrelated content unvisited");
    }

    private static void clippedScope() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            TextView unrelated = new TextView(c.activity);
            c.root.addView(unrelated);
            var list = new ChattingRecyclerView(c.activity);
            list.setId(0x7f0a0f67);
            var rows = new ArrayList<MMNeat7extView>();
            for (int i = 0; i < 64; i++) {
                var row = bubble(c.activity);
                row.fixtureOffscreen = true;
                rows.add(row);
                list.addView(row);
            }
            c.root.addView(list);
            c.enable();
            check(clippedRootCount(c) <= 32, "aggregate clipping must preserve the original 32-root hard limit");
            unrelated.fixtureVisibleRectReads = 0;
            rows.get(63).fixtureOffscreen = false;
            var observer = c.root.getViewTreeObserver();
            observer.scroll();
            observer.draw();
            check(themed(rows.get(63)), "overflowed clipped row is themed when it enters the viewport");
            check(unrelated.fixtureVisibleRectReads == 0, "clip overflow only rechecks the affected container");
            check(Handler.pending() == 0 && ViewTreeObserver.pending() == 0, "clip overflow has no timer or continuation polling");
            check(observer.visibilityWatches() == 2, "remaining overflowed clipped rows retain their event watch");
            rows.get(0).fixtureOffscreen = false;
            observer.scroll(); observer.draw();
            check(themed(rows.get(0)), "second viewport entry is not lost after the first overflow batch");
            rows.forEach(row -> row.fixtureOffscreen = false);
            observer.scroll(); observer.draw();
            check(rows.stream().allMatch(MonetPerformanceChecks::themed) && observer.visibilityWatches() == 0,
                    "complete viewport entry releases the aggregate watch without polling");
        }
        System.out.println("PASS 64 clipped siblings retain viewport entry coverage without unrelated full-window scans");
        clippedParentLimit();
    }

    private static void clippedParentLimit() {
        // Siblings fit into a single range. Separate parents exercise the actual record limit.
        for (int count : new int[]{32, 33}) {
            try (var c = new MonetRuntimeChecks.Case()) {
                settings(c);
                var outside = new ViewGroup(c.activity);
                var panel = new ViewGroup(c.activity);
                c.root.addView(outside);
                c.root.addView(panel);
                var labels = new ArrayList<TextView>();
                for (int index = 0; index < count; index++) {
                    var page = new ViewGroup(c.activity);
                    var label = new TextView(c.activity);
                    label.setTextColor(0xff000000);
                    label.fixtureOffscreen = true;
                    page.addView(label);
                    panel.addView(page);
                    labels.add(label);
                }
                c.enable();
                var observer = c.root.getViewTreeObserver();
                observer.draw();
                int reads = outside.fixtureChildCountReads;
                check(clippedRootCount(c) == (count == 32 ? 32 : 1), "The aggregate replaces the full set");
                labels.get(count - 1).fixtureOffscreen = false;
                observer.layout(); observer.draw();
                check(MonetRuntimeChecks.text(labels.get(count - 1)) == PALETTE.color(Role.ON_SURFACE)
                        && MonetRuntimeChecks.text(labels.get(0)) == 0xff000000
                        && observer.visibilityWatches() == 2, "Layout reveals the last page and retains pending pages");
                labels.forEach(label -> label.fixtureOffscreen = false);
                observer.scroll(); observer.draw();
                check(labels.stream().allMatch(label -> MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE))
                        && outside.fixtureChildCountReads == reads, "Scroll drains only the affected panel");
                check(clippedRootCount(c) == 0 && observer.visibilityWatches() == 0
                        && Handler.pending() == 0 && ViewTreeObserver.pending() == 0, "All clip work released");
            }
        }
        System.out.println("PASS 32/33 independent clip parents, scoped fallback, layout/scroll reveals and watch release");
    }

    private static void imageOwnership() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var list = new ViewGroup(c.activity);
            list.setId(0x7f0a0f67);
            var image = new ChattingImageBGView(c.activity);
            image.setId(0x7f0a0f66);
            image.setImageDrawable(new ColorDrawable(0xffededed));
            list.addView(image);
            c.root.addView(list);
            c.enable();
            ((ColorDrawable) image.getDrawable()).setColor(0xff123456);
            new v2().A0(0xff123456);
            c.pump();
            c.disable();
            check(((ColorDrawable) image.getDrawable()).getColor() == 0xff123456,
                    "disable never overwrites an in-place native update to the themed chat canvas");
            c.enable();
            image.setImageDrawable(new ColorDrawable(0xffededed));
            new v2().A0(0xffededed);
            c.pump();
            ((ColorDrawable) image.getDrawable()).setColor(0xffffffff);
            new v2().A0(0xffffffff);
            c.pump();
            check(((ColorDrawable) image.getDrawable()).getColor() == PALETTE.color(Role.SURFACE),
                    "native in-place theme color is reapplied from its latest baseline");
            c.disable();
            check(((ColorDrawable) image.getDrawable()).getColor() == 0xffffffff, "latest native canvas baseline restores");
        }
        System.out.println("PASS chat canvas in-place native color updates, retint and compare-only restoration");
    }

    private static void repeatedSetter() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            TextView label = new TextView(c.activity);
            c.root.addView(label);
            c.enable();
            int applied = label.getTextColors().getDefaultColor();
            ColorStateList.fixtureAllocations = 0;
            for (int i = 0; i < 80; i++) label.setTextColor(0xff000000);
            check(label.getTextColors().getDefaultColor() == applied, "repeated native text setter retains themed output");
            check(ColorStateList.fixtureAllocations <= 80,
                    "stable setter reuses its existing mapping; only native ColorStateList allocation remains, allocations=" + ColorStateList.fixtureAllocations);
            label.setTextColor(0xff123456);
            check(label.getTextColors().getDefaultColor() == 0xff123456, "semantic late color invalidates the cached mapping");
            c.disable();
            check(label.getTextColors().getDefaultColor() == 0xff123456, "latest semantic setter survives disable");
        }
        System.out.println("PASS 80 repeated setters reuse mapping and preserve semantic updates");
    }

    private static void directAttachment() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var list = new ChattingRecyclerView(c.activity);
            list.setId(0x7f0a0f67);
            c.root.addView(list);
            var unchanged = new ViewGroup(c.activity);
            unchanged.addView(bubble(c.activity));
            list.addView(unchanged);
            c.enable();
            list.onLayout(false, 0, 0, 100, 100); // Seed the already managed list.
            var unrelated = new TextView(c.activity);
            c.root.addView(unrelated);
            c.pump();
            var holder = new ViewGroup(c.activity);
            var row = bubble(c.activity);
            holder.addView(row);
            long baseline = c.resources.cacheBytes.used();
            int loads = c.app.getResources().drawableLoads;
            for (int cycle = 0; cycle < 24; cycle++) {
                unrelated.fixtureVisibleRectReads = 0;
                unrelated.fixtureParentReads = 0;
                unchanged.fixtureChildCountReads = 0;
                list.nativeLayout = () -> list.fixtureAttachView(holder); // attachViewToParent-style: no onViewAdded.
                list.onLayout(true, 0, 0, 100, 100);
                check(themed(row), "directly attached cached chat row must be themed when layout returns");
                check(unchanged.fixtureChildCountReads == 0, "adding a row must not traverse the unchanged sibling subtree");
                check(unrelated.fixtureVisibleRectReads == 0, "direct attachment never expands to the surrounding window");
                list.nativeLayout = () -> list.fixtureDetachView(holder); // no onViewRemoved either.
                list.onLayout(true, 0, 0, 100, 100);
                Handler.drain();
                check(bubbleColor(row) == NATIVE_BUBBLE && row.getCurrentTextColor() == 0xff000000 && row.tags() == 0,
                        "direct detach retires the weakly tracked cached holder and all descendants");
                check(unrelated.fixtureParentReads == 0 && c.resources.cacheBytes.used() == baseline,
                        "direct detach has no unrelated journal scan or retained growth");
            }
            check(c.app.getResources().drawableLoads == loads, "24 direct attach/detach cycles load no resources");
        }
        System.out.println("PASS 24 raw recycler attach/detach cycles: synchronous paired color, targeted recovery, no growth");
    }

    private static void translucentAndLateBars() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            int status = 0x66123456, navigation = 0x88654321;
            int flags = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | 0x400;
            c.activity.getWindow().setStatusBarColor(status);
            c.activity.getWindow().setNavigationBarColor(navigation);
            c.root.setSystemUiVisibility(flags);
            c.enable();
            check(c.activity.getWindow().getStatusBarColor() == status
                    && c.activity.getWindow().getNavigationBarColor() == navigation
                    && c.root.getSystemUiVisibility() == flags, "translucent bars keep native color, alpha and icon policy");
            c.activity.getWindow().setStatusBarColor(0xffffffff);
            c.app.resume(c.activity);
            c.pump();
            check(c.activity.getWindow().getStatusBarColor() == PALETTE.color(Role.STATUS_BAR), "same-palette refresh catches a later opaque native bar");
            check(c.activity.getWindow().getNavigationBarColor() == navigation, "other translucent native bar remains untouched");
            c.disable();
            check(c.activity.getWindow().getStatusBarColor() == 0xffffffff
                    && c.activity.getWindow().getNavigationBarColor() == navigation,
                    "bar cleanup restores the latest native baseline rather than the first capture");
        }
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var label = new TextView(c.activity);
            c.root.addView(label);
            c.activity.getWindow().failNavigation = true;
            c.enable();
            check(label.getTextColors().getDefaultColor() != 0xff000000,
                    "a native system-bar failure must not prevent independent view coloring");
            c.activity.getWindow().failNavigation = false;
            c.disable();
            check(label.getTextColors().getDefaultColor() == 0xff000000, "independent view restores after a bar failure");
        }
        System.out.println("PASS translucent system bars, late opaque native update and latest-baseline restoration");
    }

    private static void partialWrites() {
        int failures = 0;
        for (String target : new String[]{"neat", "background", "chrome"}) {
            try (var c = new MonetRuntimeChecks.Case()) {
                settings(c);
                if (target.equals("neat")) {
                    var row = bubble(c.activity);
                    c.root.addView(row);
                    row.getWrappedTextView().failText = true;
                    c.enable();
                    row.getWrappedTextView().failText = false;
                    c.disable();
                    row.m(); // Native redraw reads the field whose write preceded the failure.
                    check(row.getCurrentTextColor() == 0xff000000, "partial Neat write must restore the native foreground field");
                } else if (target.equals("background")) {
                    var row = new TextView(c.activity);
                    row.setBackground(new ColorDrawable(0xffffffff));
                    c.root.addView(row);
                    row.getBackground().fixtureFailInvalidation = true;
                    c.enable();
                    row.getBackground().fixtureFailInvalidation = false;
                    c.disable();
                    check(((ColorDrawable) row.getBackground()).getColor() == 0xffffffff,
                            "background written before a native exception must remain reversible");
                } else {
                    var chrome = new androidx.appcompat.widget.ActionBarContainer(c.activity);
                    chrome.setBackground(new ColorDrawable(0xffffffff));
                    chrome.setPrimaryBackground(new ColorDrawable(0xffffffff));
                    c.root.addView(chrome);
                    chrome.fixtureFailPrimaryAfterWrite = true;
                    c.enable();
                    chrome.fixtureFailPrimaryAfterWrite = false;
                    c.disable();
                    check(((ColorDrawable) chrome.h).getColor() == 0xffffffff,
                            "title layer written before a native exception must remain reversible");
                }
                check(!c.resources.errors.isEmpty(), "partial native failure remains reported");
            } catch (AssertionError failure) {
                failures++;
                System.out.println("FAIL partial-" + target + ": " + failure.getMessage());
            }
        }
        check(failures == 0, "partial native write restoration failures=" + failures);
        System.out.println("PASS partial Neat/background/title writes preserve rollback and native failure diagnostics");
    }

    private static void sparseClips() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var chat = new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(c.activity);
            c.root.addView(chat);
            var pages = new ArrayList<TextView>();
            var lanes = new ArrayList<ViewGroup>();
            for (int lane = 0; lane < 2; lane++) {
                var parent = new ViewGroup(c.activity);
                lanes.add(parent);
                c.root.addView(parent);
                for (int i = 0; i < 36; i++) {
                    var label = new TextView(c.activity);
                    label.setTextColor(0xff000000);
                    label.fixtureOffscreen = true;
                    pages.add(label);
                    parent.addView(label);
                    parent.addView(new View(c.activity));
                }
            }
            c.enable();
            var observer = c.root.getViewTreeObserver();
            observer.draw();
            int visits = chat.fixtureChildCountReads;
            for (int i = 0; i < 12; i++) {
                observer.layout(); observer.draw(); observer.scroll(); observer.draw();
            }
            System.out.println("interleaved clips: unrelated chat reads=" + (chat.fixtureChildCountReads - visits));
            check(chat.fixtureChildCountReads == visits, "Visible separators must not force window scans");
            var first = lanes.get(0);
            first.removeView(pages.get(0));
            first.addView(pages.get(0));
            pages.get(1).fixtureOffscreen = false;
            observer.layout(); observer.draw();
            check(MonetRuntimeChecks.text(pages.get(1)) == PALETTE.color(Role.ON_SURFACE)
                    && chat.fixtureChildCountReads == visits, "Reorder rescans the affected parent only");
            pages.forEach(value -> value.fixtureOffscreen = false);
            observer.scroll(); observer.draw();
            check(pages.stream().allMatch(value -> MonetRuntimeChecks.text(value) == PALETTE.color(Role.ON_SURFACE))
                    && observer.visibilityWatches() == 0, "Reordered and second-slot pages drain");
        }
    }
    private static void splitClips() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var left = new ViewGroup(c.activity);
            var right = new ViewGroup(c.activity);
            var chat = new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(c.activity);
            c.root.addView(left);
            c.root.addView(chat);
            c.root.addView(right);
            var pages = new ArrayList<TextView>();
            for (int i = 0; i < 80; i++) {
                var page = new TextView(c.activity);
                page.setTextColor(0xff000000);
                page.fixtureOffscreen = true;
                (i < 40 ? left : right).addView(page);
                pages.add(page);
            }
            c.enable();
            var observer = c.root.getViewTreeObserver();
            observer.draw();
            int visits = chat.fixtureChildCountReads;
            for (int i = 0; i < 12; i++) {
                observer.scroll(); observer.draw();
                observer.layout(); observer.draw();
            }
            System.out.println("split clips: unrelated chat reads=" + (chat.fixtureChildCountReads - visits));
            check(chat.fixtureChildCountReads == visits, "two clipped containers must not replay their unrelated chat sibling");
            check(clippedRootCount(c) <= 32, "split clips preserve the weak-root bound");
            pages.get(79).fixtureOffscreen = false;
            observer.layout(); observer.draw();
            check(MonetRuntimeChecks.text(pages.get(79)) == PALETTE.color(Role.ON_SURFACE)
                    && MonetRuntimeChecks.text(pages.get(38)) == 0xff000000, "layout reveals only the entering page");
            pages.forEach(view -> view.fixtureOffscreen = false);
            observer.scroll(); observer.draw();
            check(pages.stream().allMatch(view -> MonetRuntimeChecks.text(view) == PALETTE.color(Role.ON_SURFACE))
                    && observer.visibilityWatches() == 0, "both containers drain on scroll");
        }
    }

    private static void repeatReveal() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            for (int i = 0; i < 40; i++) {
                var branch = new View(c.activity);
                branch.setVisibility(View.GONE);
                c.root.addView(branch);
            }
            var late = new ViewGroup(c.activity);
            var label = new TextView(c.activity);
            late.setVisibility(View.INVISIBLE);
            label.setTextColor(0xff000000);
            late.addView(label);
            c.root.addView(late);
            c.enable();
            var observer = c.root.getViewTreeObserver();
            late.setVisibility(View.VISIBLE);
            observer.layout(); observer.draw();
            check(MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE), "hidden branch actually paints");
            int before = late.fixtureChildCountReads;
            for (int i = 0; i < 12; i++) { late.setVisibility(View.VISIBLE); observer.draw(); }
            System.out.println("repeated reveal: stable branch reads=" + (late.fixtureChildCountReads - before));
            check(late.fixtureChildCountReads == before, "the visibility hint must not replay an already revealed subtree");
            late.setVisibility(View.GONE);
            label.setTextColor(0xff000000);
            observer.draw();
            late.setVisibility(View.VISIBLE);
            observer.layout(); observer.draw();
            check(MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE), "a hidden native write must be rechecked");
            c.app.stop(c.activity);
            late.setVisibility(View.GONE); late.setVisibility(View.VISIBLE); observer.layout();
            check(ViewTreeObserver.pending() == 0 && observer.visibilityWatches() == 0, "stop releases watches and ignores stale events");
            c.app.resume(c.activity); c.pump(); observer.draw();
            check(MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE), "resume prepares visible descendants");
        }
    }

    /** Typing layouts and scrolls in any tab reach the same window observer. */
    private static void mixedClips() {
        for (int cycle = 0; cycle < 20; cycle++) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var outside = new ViewGroup(c.activity);
            c.root.addView(outside);
            TextView clipped = new TextView(c.activity);
            clipped.setTextColor(0xff000000);
            clipped.fixtureOffscreen = true;
            outside.addView(clipped);
            var chat = new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(c.activity);
            c.root.addView(chat);
            var list = new ChattingRecyclerView(c.activity);
            list.setId(0x7f0a0f67);
            chat.addView(list);
            var row = bubble(c.activity);
            list.addView(row);
            var hidden = new ArrayList<TextView>();
            for (int index = 0; index < 64; index++) {
                var group = new ViewGroup(c.activity);
                chat.addView(group);
                var view = new TextView(c.activity);
                view.setTextColor(0xff000000);
                view.setVisibility(index % 2 == 0 ? View.GONE : View.INVISIBLE);
                group.addView(view);
                hidden.add(view);
            }
            c.enable();
            var observer = c.root.getViewTreeObserver();
            observer.draw();
            check(themed(row) && MonetRuntimeChecks.text(clipped) == 0xff000000, "mixed first paint");
            check(clippedRootCount(c) <= 32, "mixed clipping keeps the original weak root bound");
            int before = row.fixtureBackgroundReads;
            int visits = chat.fixtureChildCountReads;
            int scrolls = 0, layouts = 0;
            for (int i = 0; i < 12; i++) {
                observer.scroll();
                scrolls += ViewTreeObserver.pending();
                observer.draw();
                observer.layout();
                layouts += ViewTreeObserver.pending();
                observer.draw();
            }
            if (cycle == 0) System.out.println("mixed: scroll batches=" + scrolls + " layout batches=" + layouts
                    + " chat child-count reads=" + (chat.fixtureChildCountReads - visits)
                    + " stable bubble background reads=" + (row.fixtureBackgroundReads - before));
            check(scrolls == 0 && layouts == 0 && row.fixtureBackgroundReads == before
                    && chat.fixtureChildCountReads == visits, "stable mixed clips must not replay the chat window");
            chat.setVisibility(View.VISIBLE);
            observer.draw();
            check(chat.fixtureChildCountReads == visits, "unrelated VISIBLE setter must not rewalk a stable chat");
            clipped.fixtureOffscreen = false;
            observer.scroll(); observer.draw();
            check(MonetRuntimeChecks.text(clipped) == PALETTE.color(Role.ON_SURFACE), "scroll reveals the offscreen sibling");
            TextView late = hidden.get(63);
            late.setVisibility(View.VISIBLE);
            observer.layout(); observer.draw();
            check(MonetRuntimeChecks.text(late) == PALETTE.color(Role.ON_SURFACE)
                    && MonetRuntimeChecks.text(hidden.get(62)) == 0xff000000, "late hidden child after the old 32nd slot");
            check(row.fixtureBackgroundReads == before, "real reveals never repaint unrelated bubbles");
            row.setBackground(nativeBubble()); observer.draw();
            check(themed(row), "a real native write still repaints its bubble");
            c.disable();
            check(observer.visibilityWatches() == 0 && MonetRuntimeChecks.text(late) == 0xff000000
                    && MonetRuntimeChecks.text(clipped) == 0xff000000, "mixed visibility cleanup");
        }
        System.out.println("PASS mixed hidden and offscreen branches, layout, scroll, native writes and close x20");
    }
    private static void heldList() {
        for (int cycle = 0; cycle < 20; cycle++) try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var list = new ChattingRecyclerView(c.activity);
            list.setId(0x7f0a0f67);
            list.setBackground(new ColorDrawable(0xffededed));
            var sibling = new ViewGroup(c.activity);
            c.root.addView(list);
            c.root.addView(sibling);
            boolean heldFirst = (cycle & 1) == 0;
            if (heldFirst) MonetSurfaceHandoff.suspendBackground(list);
            c.enable();
            c.app.resume(c.activity);
            c.pump();
            if (!heldFirst) MonetSurfaceHandoff.suspendBackground(list);
            var observer = c.root.getViewTreeObserver();
            observer.draw();
            int reads = sibling.fixtureChildCountReads;
            for (int index = 0; index < 12; index++) {
                list.setBackground(new ColorDrawable(0xffededed));
                observer.draw();
                check(MonetRuntimeChecks.color(list) == 0xffededed, "the suspended background stays native");
            }
            if (cycle == 0) System.out.println("held-list sibling reads=" + (sibling.fixtureChildCountReads - reads));
            check(sibling.fixtureChildCountReads == reads, "immersive-owned writes must not refresh every active window");
            if ((cycle & 2) == 0) {
                MonetSurfaceHandoff.resumeBackground(list);
                observer.draw();
                check(MonetRuntimeChecks.color(list) == PALETTE.color(Role.BACKGROUND), "Monet resumes after handoff");
                c.disable();
            } else {
                c.disable();
                MonetSurfaceHandoff.resumeBackground(list);
                observer.draw();
            }
            check(MonetRuntimeChecks.color(list) == 0xffededed && ViewTreeObserver.pending() == 0,
                    "both release orders preserve the native background");
        }
        System.out.println("PASS immersive chat-list handoff x20, both activation and release orders");
    }
    private static void panelChildren(boolean emoji) {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var chat = new com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout(c.activity);
            c.root.addView(chat);
            var footer = new com.tencent.mm.pluginsdk.ui.chat.ChatFooter(c.activity);
            chat.addView(footer);
            var smiley = new com.tencent.mm.view.SmileyPanelImpl(c.activity);
            smiley.setVisibility(View.GONE);
            footer.addView(smiley);
            ViewGroup panel = emoji ? smiley : footer.h;
            var fixed = new ViewGroup(c.activity);
            panel.addView(fixed);
            var page = new ViewGroup(c.activity);
            page.setVisibility(View.GONE);
            page.fixtureOffscreen = true;
            panel.addView(page);
            TextView label = new TextView(c.activity);
            label.setTextColor(0xff000000);
            page.addView(label);
            c.enable();
            if (emoji) smiley.setVisibility(View.VISIBLE); else footer.setAppPanelVisible(View.VISIBLE);
            var observer = c.root.getViewTreeObserver();
            observer.draw();
            check(MonetRuntimeChecks.text(label) == 0xff000000, "panel page remains hidden");
            int before = fixed.fixtureChildCountReads;
            page.setVisibility(View.VISIBLE);
            observer.draw();
            check(MonetRuntimeChecks.text(label) == PALETTE.color(Role.ON_SURFACE), "late page prepared before entry");
            for (int i = 0; i < 12; i++) { label.setVisibility(View.VISIBLE); observer.draw(); }
            System.out.println((emoji ? "emoji" : "plus") + " unrelated branch reads=" + (fixed.fixtureChildCountReads - before));
            check(fixed.fixtureChildCountReads == before, "panel child reveal must not rescan the whole grid");
            c.disable();
            check(MonetRuntimeChecks.text(label) == 0xff000000, "panel child cleanup");
        }
    }
    private static void hiddenScroll() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c);
            var list = new ChattingRecyclerView(c.activity);
            list.setId(0x7f0a0f67);
            var hidden = new ArrayList<MMNeat7extView>();
            for (int index = 0; index < 64; index++) {
                var row = bubble(c.activity);
                row.setVisibility(View.GONE);
                hidden.add(row);
                list.addView(row);
            }
            c.root.addView(list);
            c.enable();
            var observer = c.root.getViewTreeObserver();
            int reads = list.fixtureVisibleRectReads;
            for (int index = 0; index < 120; index++) {
                observer.scroll();
                check(ViewTreeObserver.pending() == 0 && Handler.pending() == 0,
                        "GONE-only overflow must not schedule a batch on scrolling");
            }
            check(list.fixtureVisibleRectReads == reads, "120 scroll events never rescan a container whose hidden flags did not change");
            hidden.get(63).setVisibility(View.VISIBLE);
            observer.layout(); observer.draw();
            check(themed(hidden.get(63)), "layout still discovers a visibility change beyond the first 32 hidden roots");
        }
        System.out.println("PASS GONE-only clip overflow: 120 scroll events schedule zero work, layout visibility change still themes");
    }
}
