package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewTreeObserver;
import android.view.Window;
import android.view.WindowManager;
import android.view.WindowManagerGlobal;
import android.view.WindowManagerImpl;
import android.widget.TextView;
import com.tencent.mm.ui.widget.imageview.WeImageView;
import com.nice.mm.core.feature.MonetSettings;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.color;

/** Android remove success is not detach; listeners run before native AttachInfo is cleared. */
public final class MonetDeferredDetachChecks {
    private static final int NATIVE = 0xffededed;
    private static final int NATIVE_ICON = 0xff07c160;
    private static final int TAG = 0x7e0f4e41;
    private static void settings(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
    }
    public static void main(String[] args) throws Exception {
        String suite = args.length == 0 ? "all" : args[0];
        if (suite.equals("all") || suite.equals("remove")) deferred(false, false);
        if (suite.equals("all") || suite.equals("destroy")) deferred(true, false);
        if (suite.equals("all") || suite.equals("finishing")) deferred(false, true);
        if (suite.equals("all") || suite.equals("close")) closeFailure();
        if (suite.equals("all") || suite.equals("reattach")) reattach();
        if (suite.equals("all") || suite.equals("capacity")) capacity();
        if (suite.equals("all") || suite.equals("bars")) barsIdentity();
        if (suite.equals("all") || suite.equals("ordinary-stop")) ordinaryStop();
        if (suite.equals("all") || suite.equals("weak-owner")) weakOwner();
        if (suite.equals("all") || suite.equals("removed-child")) {
            removedChild(false);
            removedChild(true);
        }
        if (suite.equals("all") || suite.equals("view-limit")) {
            viewLimit(false);
            viewLimit(true);
        }
    }
    private static MonetServices owner() throws Exception {
        Field field = MonetServices.class.getDeclaredField("installed"); field.setAccessible(true);
        return (MonetServices) field.get(null);
    }
    private static Object invoke(MonetServices owner, String name) throws Exception {
        Method method = MonetServices.class.getDeclaredMethod(name); method.setAccessible(true); return method.invoke(owner);
    }
    private record Page(Activity activity, ViewGroup root, WindowManagerImpl manager) { }
    private static Page page(MonetRuntimeChecks.Case c) {
        var activity = new com.tencent.mm.plugin.profile.ui.ContactInfoUI(c.app);
        var root = (ViewGroup) activity.getWindow().getDecorView(); root.setBackground(new ColorDrawable(NATIVE));
        var manager = new WindowManagerImpl(activity.getWindow()); manager.addView(root, new WindowManager.LayoutParams());
        c.app.resume(activity); c.pump(); manager.fixtureDeferDetach = true;
        return new Page(activity, root, manager);
    }
    private static void deferred(boolean destroyed, boolean finishing) throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump(); long baseline = c.resources.cacheBytes.used();
            Page page = page(c); int applied = color(page.root());
            if (destroyed) {
                page.activity().destroyed = true;
                for (var callback : List.copyOf(c.app.lifecycles)) callback.onActivityDestroyed(page.activity());
            } else if (finishing) {
                page.activity().finishing = true; c.app.stop(page.activity());
            } else {
                var retired = new View(page.activity()); retired.setBackground(new ColorDrawable(NATIVE));
                page.root().addView(retired); c.pump(); page.root().removeView(retired);
                // An earlier existing retirement runnable now precedes native asynchronous doDie.
            }
            page.manager().removeView(page.root()); Handler.drain();
            check(page.root().isAttachedToWindow() && color(page.root()) == applied,
                    "successful deferred remove keeps the last exit colors until actual detach");
            System.out.printf("before actual detach destroyed=%s finishing=%s bg=%08x tags=%d watches=%d%n",
                    destroyed, finishing, color(page.root()), page.root().tags(), page.root().fixtureAttachWatches());
            check(WindowManagerGlobal.getInstance().getWindowViews().contains(page.root()), "dying root remains globally discoverable until doRemoveView");
            invoke(owner(), "discoverRegisteredWindows"); c.app.configure(); c.pump();
            check(color(page.root()) == applied && page.root().fixtureLayoutWatches() == 0,
                    "discovery/configuration cannot reactivate a dying attached window");
            check(Handler.pending() == 0, "native detach wait never polls the main queue");
            var atDetach = new View.OnAttachStateChangeListener() {
                @Override public void onViewAttachedToWindow(View view) { }
                @Override public void onViewDetachedFromWindow(View view) {
                    check(view.isAttachedToWindow() && color(view) == applied, "listener executes before AttachInfo clears and must still see exit colors");
                }
            };
            page.root().addOnAttachStateChangeListener(atDetach);
            page.manager().fixtureDetach(page.root());
            check(!page.root().isAttachedToWindow() && color(page.root()) == applied, "detach callback itself does not restore inside native dispatch");
            Handler.drain(); page.root().removeOnAttachStateChangeListener(atDetach);
            System.out.printf("actual detach destroyed=%s finishing=%s bg=%08x tags=%d watches=%d bytes=%d/%d%n",
                    destroyed, finishing, color(page.root()), page.root().tags(), page.root().fixtureAttachWatches(), c.resources.cacheBytes.used(), baseline);
            check(color(page.root()) == NATIVE && page.root().tags() == 0 && page.root().fixtureAttachWatches() == 0,
                    "actual detach restores and releases every old-window view state");
            check(page.activity().getWindow().getStatusBarColor() == NATIVE && c.resources.cacheBytes.used() == baseline,
                    "old Window bars and the weighted journal release after actual detach");
            check(Handler.pending() == 0, "actual detach retirement finishes without polling");
        }
    }
    private static void closeFailure() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump(); Page page = page(c);
            page.manager().removeView(page.root()); MonetServices service = owner();
            page.root().fixtureFailAttachWatchRemove = true;
            c.disable();
            check(!service.cleanupComplete() && page.root().fixtureAttachWatches() == 1,
                    "failed detach-listener removal keeps explicit cleanup responsibility");
            check(c.resources.owned.used() != 0 && Handler.pending() == 0, "failed close retains ownership but never self-retries");
            page.root().fixtureFailAttachWatchRemove = false; c.disable();
            check(service.cleanupComplete() && page.root().fixtureAttachWatches() == 0 && color(page.root()) == NATIVE,
                    "next explicit close retries the retained listener independently");
            page.manager().fixtureDetach(page.root()); Handler.drain();
            check(page.root().tags() == 0, "native detach after close cannot revive a closed owner");
        }
        System.out.println("PASS deferred close, listener removal failure and explicit cleanup retry");
    }
    private static void reattach() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump(); Page page = page(c);
            int expected = color(page.root());
            for (int cycle = 0; cycle < 24; cycle++) {
                page.manager().removeView(page.root());
                page.manager().fixtureDetach(page.root());
                // Re-add before the posted retirement gets a turn; native host executes once.
                page.manager().addView(page.root(), new WindowManager.LayoutParams()); c.pump();
                check(color(page.root()) == expected && page.root().fixtureAttachWatches() == 0,
                        "same-operation actual detach/re-add preserves its native baseline and drops the obsolete exit event");
                check((Integer) invoke(owner(), "rootCount") <= 32 && Handler.pending() == 0,
                        "24 reattachments respect shared roots and become idle");
            }
            c.disable(); check(color(page.root()) == NATIVE && page.root().tags() == 0,
                    "reused old Window restores its original native state on close");
            page.manager().fixtureDetach(page.root());
        }
        System.out.println("PASS 24 actual detach/re-add operations before retirement, no lost baseline");
    }
    private static void capacity() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump();
            int applied = color(c.root); var exits = new ArrayList<Page>();
            for (int index = 0; index < 32; index++) {
                Page page = page(c); page.manager().removeView(page.root()); exits.add(page);
                check((Integer) invoke(owner(), "rootCount") <= 32, "detach events share the existing 32-root limit");
            }
            check((Integer) invoke(owner(), "rootCount") == 32, "32 pending native exits fill the root reservation");
            var manager = new WindowManagerImpl(c.activity.getWindow()); manager.fixtureDeferDetach = true;
            manager.addView(c.root, new WindowManager.LayoutParams()); manager.removeView(c.root); Handler.drain();
            check(c.root.fixtureAttachWatches() == 0 && color(c.root) == applied,
                    "detach watch refusal preserves attached old colors instead of restoring early");
            check((Integer) invoke(owner(), "rootCount") == 32 && Handler.pending() == 0,
                    "refused window may not allocate a 33rd draw/retirement/event root or poll");
            manager.fixtureDetach(c.root); Handler.drain();
            check(color(c.root) == applied, "refused watcher honestly requires another real control event");
            c.app.configure(); c.pump();
            check(color(c.root) == NATIVE && c.root.tags() == 0,
                    "next real configuration runs the bounded fallback after refused actual detach");
            MonetServices service = owner();
            Field refused = MonetServices.class.getDeclaredField("exitWatchRefused"); refused.setAccessible(true);
            Field pass = MonetServices.class.getDeclaredField("retirementPass"); pass.setAccessible(true);
            check(!refused.getBoolean(service), "recovered refusal resets the control fallback gate");
            long retirementPass = pass.getLong(service);
            for (int cycle = 0; cycle < 4; cycle++) { c.app.configure(); c.pump(); }
            check(pass.getLong(service) == retirementPass && Handler.pending() == 0,
                    "unrelated controls after recovery do not start new journal retirement sweeps");
            c.disable();
            for (Page page : exits) {
                check(page.root().fixtureAttachWatches() == 0 && page.root().tags() == 0 && color(page.root()) == NATIVE,
                        "feature close removes all admitted exit listeners and retained state");
                page.manager().fixtureDetach(page.root());
            }
        }
        System.out.println("PASS 32 shared roots, safe watcher refusal and next-control bounded fallback");
    }
    private static void barsIdentity() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); Window old = c.activity.getWindow();
            old.setStatusBarColor(0xff101010); old.setNavigationBarColor(0xff202020);
            c.enable(); c.app.resume(c.activity); c.pump();
            int appliedStatus = old.getStatusBarColor(), appliedNavigation = old.getNavigationBarColor();
            var replacement = new Window(c.activity);
            replacement.setStatusBarColor(0xff313131); replacement.setNavigationBarColor(0xff424242);
            Field window = Activity.class.getDeclaredField("window"); window.setAccessible(true); window.set(c.activity, replacement);
            replacement.getDecorView().setBackground(new ColorDrawable(NATIVE)); c.app.resume(c.activity); c.pump();
            check(replacement.getStatusBarColor() == appliedStatus && replacement.getNavigationBarColor() == appliedNavigation,
                    "two distinct native Window baselines intentionally share the applied palette colors");
            c.disable();
            check(old.getStatusBarColor() == 0xff101010 && old.getNavigationBarColor() == 0xff202020,
                    "obsolete Window responsibility cannot be lost during Decor replacement");
            check(replacement.getStatusBarColor() == 0xff313131 && replacement.getNavigationBarColor() == 0xff424242,
                    "old Bars snapshot must never restore through Activity's replacement Window");
            old.detachDecor(); replacement.detachDecor();
        }
        System.out.println("PASS exact old/new Window system-bar identities and different native baselines");
    }
    private static void clearActivity(Object metadata) throws Exception {
        Field field = metadata.getClass().getDeclaredField("activity"); field.setAccessible(true);
        ((java.lang.ref.WeakReference<?>) field.get(metadata)).clear();
    }
    private static void weakOwner() throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump();
            long baseline = c.resources.cacheBytes.used(); Page page = page(c);
            View child = surface(page.activity()); page.root().addView(child); c.pump();
            check(child.getTag(TAG) != null && color(child) != NATIVE, "old window owns a live child before weak owner expiry");
            int applied = color(page.root()); MonetServices service = owner();
            Field windows = MonetServices.class.getDeclaredField("windows"); windows.setAccessible(true);
            boolean found = false;
            for (Object metadata : List.copyOf((List<?>) windows.get(service))) {
                Field decor = metadata.getClass().getDeclaredField("decor"); decor.setAccessible(true);
                if (((java.lang.ref.WeakReference<?>) decor.get(metadata)).get() == page.root()) {
                    clearActivity(metadata); found = true;
                }
            }
            check(found, "exact old-window metadata exists before its weak Activity disappears");
            Object state = page.root().getTag(TAG);
            check(state != null, "exit root has a paid original-color journal"); clearActivity(state);
            clearActivity(child.getTag(TAG));
            page.manager().removeView(page.root());
            page.root().removeView(child); Handler.drain();
            // This is explicit weak-reference expiry, not a claim of forced device GC timing.
            check(child.getTag(TAG) == null && color(child) == NATIVE,
                    "the removed child no longer belongs to the attached exit, even with an expired Activity");
            check(page.root().isAttachedToWindow() && color(page.root()) == applied,
                    "weak Activity expiry cannot restore a still-attached exit root early");
            page.manager().fixtureDetach(page.root()); Handler.drain();
            check(color(page.root()) == NATIVE && page.root().tags() == 0
                            && page.root().fixtureAttachWatches() == 0 && c.resources.cacheBytes.used() == baseline,
                    "actual detach owns cleanup even after Activity weak references have expired");
            check(page.activity().getWindow().getStatusBarColor() == NATIVE
                            && page.activity().getWindow().getNavigationBarColor() == NATIVE,
                    "precise old Window bar snapshots restore without a live Activity reference");
            check(Handler.pending() == 0, "weak-owner cleanup finishes without another resume or polling");
        }
        System.out.println("PASS weak Activity expiry keeps exit frames and actual detach releases exact root/bar ownership");
    }
    private static View surface(Activity activity) {
        var view = new View(activity);
        view.setBackground(new ColorDrawable(NATIVE));
        return view;
    }

    private static void removedChild(boolean exiting) {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump();
            long baseline = c.resources.cacheBytes.used();
            Page page = page(c);
            long pageOnly = c.resources.cacheBytes.used();
            int applied = color(page.root());
            var group = new ViewGroup(page.activity());
            View leaf = surface(page.activity()); group.addView(leaf);
            page.root().addView(group); c.pump();
            check(color(leaf) != NATIVE && leaf.getTag(TAG) != null && c.resources.cacheBytes.used() > pageOnly,
                    "subtree descendant has a retained original color and charge");
            if (exiting) page.manager().removeView(page.root());
            else c.app.stop(page.activity());
            // The Decor's scheduled walk no longer contains this subtree.
            page.root().removeView(group);
            Handler.drain();
            check(color(leaf) == NATIVE && leaf.getTag(TAG) == null, "removal retires a subtree from its stopped/exit window");
            check(exiting ? color(page.root()) == applied : color(page.root()) == NATIVE,
                    "ordinary stop restores attached content; a native exit preserves its own frames");
            check(c.resources.cacheBytes.used() == (exiting ? pageOnly : baseline) && Handler.pending() == 0,
                    "only actual native restoration frees the child's weighted journal, without polling");
            if (!exiting) page.manager().removeView(page.root());
            page.manager().fixtureDetach(page.root()); Handler.drain();
            check(c.resources.cacheBytes.used() == baseline, "actual detach repays the remaining exit ownership");
        }
        System.out.println("PASS removed subtree from " + (exiting ? "deferred exit" : "ordinary stopped window"));
    }

    private static int journalSize(MonetServices service) throws Exception {
        Field journal = MonetServices.class.getDeclaredField("journal"); journal.setAccessible(true);
        return ((List<?>) journal.get(service)).size();
    }

    private static int viewLimitReports(MonetRuntimeChecks.Case c) {
        return (int) c.resources.errors.stream().filter(error ->
                error.getClass().getSimpleName().equals("ViewCapacityExceeded")).count();
    }

    private static void viewLimit(boolean failRestore) throws Exception {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump();
            Page page = page(c);
            var obsolete = new TextView(page.activity());
            int nativeText = obsolete.getTextColors().getDefaultColor();
            page.root().addView(obsolete); c.pump();
            check(obsolete.getTag(TAG) != null && obsolete.getTextColors().getDefaultColor() != nativeText,
                    "an old view has real restore work before reaching capacity");
            MonetServices service = owner();
            // Use genuinely painted small icon states so journal slots, not bytes or the per-frame batch limit, run out.
            for (int remaining = MonetServices.MAX_VIEWS - journalSize(service); remaining > 0;) {
                int count = Math.min(remaining, 160);
                var group = new ViewGroup(c.activity);
                for (int index = 0; index < count; index++) group.addView(new WeImageView(c.activity));
                c.root.addView(group); ViewTreeObserver.drawAll();
                remaining -= count;
                check(journalSize(service) == MonetServices.MAX_VIEWS - remaining, "paint batch acquires actual journal entries");
            }
            var survivor = (WeImageView) ((ViewGroup) c.root.getChildAt(0)).getChildAt(0);
            int survivorColor = survivor.getIconColor();
            check(survivorColor != NATIVE_ICON && c.resources.errors.isEmpty() && Handler.pending() == 0,
                    "exact slot limit is valid; visible native writes remain independently owned");

            page.manager().removeView(page.root());
            obsolete.failText = failRestore;
            page.root().removeView(obsolete);
            var replacement = new WeImageView(c.activity); c.root.addView(replacement);
            ViewTreeObserver.drawAll();
            check(journalSize(service) == MonetServices.MAX_VIEWS && replacement.getTag(TAG) == null
                            && replacement.getIconColor() == NATIVE_ICON && viewLimitReports(c) == 0,
                    "a full journal rejects the whole draw without claiming exhaustion before queued restoration");
            Handler.drain();
            if (failRestore) {
                check(c.resources.errors.stream().anyMatch(IllegalStateException.class::isInstance)
                                && viewLimitReports(c) == 1 && journalSize(service) == MonetServices.MAX_VIEWS
                                && obsolete.getTag(TAG) != null && ViewTreeObserver.pending() == 0,
                        "failed restore keeps the slot paid and reports genuine exhaustion, without firing a redraw");
                obsolete.failText = false;
            } else {
                check(journalSize(service) == MonetServices.MAX_VIEWS - 1 && obsolete.getTag(TAG) == null
                                && obsolete.getTextColors().getDefaultColor() == nativeText && ViewTreeObserver.pending() == 1,
                        "successful compare-restore frees one slot and re-arms one active draw");
                ViewTreeObserver.drawAll();
                check(journalSize(service) == MonetServices.MAX_VIEWS && replacement.getIconColor() != NATIVE_ICON
                                && c.resources.errors.isEmpty() && ViewTreeObserver.pending() == 0,
                        "retry uses ordinary admission; recoverable capacity pressure is not logged as exhaustion");
                var extra = new WeImageView(c.activity); c.root.addView(extra); ViewTreeObserver.drawAll();
                check(extra.getTag(TAG) == null && extra.getIconColor() == NATIVE_ICON && viewLimitReports(c) == 1,
                        "hard capacity refusal still reports when there is no retirement to free space");
            }
            check(survivor.getIconColor() == survivorColor && survivor.getTag(TAG) != null
                            && Handler.pending() == 0 && ViewTreeObserver.pending() == 0,
                    "no live state eviction and no repeated or delayed draw loop");
            page.manager().fixtureDetach(page.root());
            c.disable();
            check(obsolete.getTag(TAG) == null && obsolete.getTextColors().getDefaultColor() == nativeText
                            && survivor.getIconColor() == NATIVE_ICON && replacement.getIconColor() == NATIVE_ICON,
                    "explicit feature close restores all remaining original values, including failed cleanup debt");
        }
        System.out.println("PASS full view journal: " + (failRestore ? "failure retains accounting" : "retire/re-admit and hard refusal"));
    }

    private static void ordinaryStop() {
        try (var c = new MonetRuntimeChecks.Case()) {
            settings(c); c.enable(); c.app.resume(c.activity); c.pump(); c.app.stop(c.activity); c.pump();
            check(color(c.root) == NATIVE && c.root.fixtureAttachWatches() == 0,
                    "ordinary stopped-but-not-removed window retains its previous explicit native restore semantics");
            c.app.resume(c.activity); c.pump(); check(color(c.root) != NATIVE, "authoritative resume can reactivate the ordinary stopped window");
        }
        System.out.println("PASS ordinary stop remains independent of removed/finishing exit windows");
    }
}
