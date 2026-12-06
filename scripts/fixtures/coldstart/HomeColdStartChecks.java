package com.nice.mm.runtime;

import android.app.Application;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import com.nice.mm.core.feature.*;
import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.ImmersiveRuntimeRegressionChecks.*;

/** Production owners and renderer. Explicit platform doubles, not a device-cause claim. */
public final class HomeColdStartChecks {
    private static int assertions;
    private static void require(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    private static com.tencent.mm.ui.LauncherUI launcher(Application app) {
        var launcher = new com.tencent.mm.ui.LauncherUI();
        launcher.application = app;
        var decor = new FrameLayout(launcher);
        decor.setId(android.R.id.content);
        launcher.window.decor = decor;
        com.tencent.mm.ui.LauncherUI.instance = launcher;
        return launcher;
    }
    private static void home() throws Exception {
        for (int round = 0; round < 20; round++) {
            try (var s = new HomeExtensionChecks.Session()) {
                var activity = launcher(s.app);
                var list = new com.tencent.mm.ui.conversation.ConversationListView(activity);
                // Host already created/attached/set its adapter before Nice hooks installed.
                list.setAdapter(new com.tencent.mm.ui.conversation.o2());
                ((ViewGroup) activity.window.decor).addView(list);
                Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityResumed(activity)));
                s.enable(true);
                Handler.drain();
                require(list.headers == 1, "Late install must attach existing conversation header without resume/settings round " + round);
                require(s.errors.isEmpty(), "Cold home has no errors: " + s.errors);
                Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityResumed(activity)));
                Handler.drain();
                require(list.headers == 1, "Later resume must not duplicate native header");
                s.enable(false);
                require(list.headers == 0, "Close restores native header count");
                s.enable(true);
                require(list.headers == 1, "Reopen adopts still-visible list without new native events");
                s.enable(false);
                Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityDestroyed(activity)));
                com.tencent.mm.ui.LauncherUI.instance = null;
            } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
        }
        homeBoundaries();
        System.out.println("PASS home cold late-install, future resume idempotence, invalid/missing launcher and queued-close/reopen boundaries, 20 cycles each: " + assertions + " assertions");
    }
    private static void homeBoundaries() throws Exception {
        for (String state : java.util.List.of("missing", "finishing", "destroyed", "foreign-application")) {
            for (int round = 0; round < 20; round++) {
                try (var s = new HomeExtensionChecks.Session()) {
                    var activity = launcher(s.app);
                    var list = new com.tencent.mm.ui.conversation.ConversationListView(activity);
                    list.setAdapter(new com.tencent.mm.ui.conversation.o2());
                    ((ViewGroup) activity.window.decor).addView(list);
                    switch (state) {
                        case "missing" -> com.tencent.mm.ui.LauncherUI.instance = null;
                        case "finishing" -> activity.finishing = true;
                        case "destroyed" -> activity.destroyed = true;
                        case "foreign-application" -> activity.application = new Application();
                    }
                    s.enable(true);
                    require(list.headers == 0, "Bootstrap must reject " + state + " launcher");
                    require(s.errors.isEmpty(), "Rejected bootstrap must preserve healthy lifecycle registration");
                    activity.finishing = false;
                    activity.destroyed = false;
                    activity.application = s.app;
                    Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityResumed(activity)));
                    Handler.drain();
                    require(list.headers == 1, "Future valid native resume recovers after " + state);
                    s.enable(false);
                    require(list.headers == 0, "Recovered launcher closes without residual header");
                } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
            }
        }
        for (int round = 0; round < 20; round++) {
            try (var s = new HomeExtensionChecks.Session()) {
                var activity = launcher(s.app);
                var list = new com.tencent.mm.ui.conversation.ConversationListView(activity);
                list.setAdapter(new com.tencent.mm.ui.conversation.o2());
                ((ViewGroup) activity.window.decor).addView(list);
                s.values.put(HomeExtensionSettings.ENABLED.id(), true);
                s.registry.apply(s.values, 3180);
                require(Handler.pending() > 0 && list.headers == 0, "Bootstrap is queued, not executed on control worker");
                s.values.put(HomeExtensionSettings.ENABLED.id(), false);
                s.registry.apply(s.values, 3180);
                Handler.drain();
                s.enable(false);
                require(list.headers == 0 && HomeExtensionChecks.active() == null,
                        "Close before main dispatch must not attach an invalidated generation");
                s.enable(true);
                require(list.headers == 1 && s.errors.isEmpty(), "Fresh generation alone adopts existing launcher");
                s.enable(false);
                require(list.headers == 0, "Queued-close/reopen restores owned header");
            } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
        }
    }
    private static void immersive() throws Exception {
        for (int round = 0; round < 20; round++) {
            try (var s = new SideOwnerChecks.Session("four_page_immersive")) {
                var activity = launcher(s.app);
                FrameLayout decor = (FrameLayout) activity.window.decor;
                var pager = new com.tencent.mm.ui.base.CustomViewPager(activity);
                decor.addView(pager);
                // Retained native chat fragment must never select the homepage page-root.
                activity.cachedFragment = new com.tencent.mm.ui.chatting.CachedChatFragment();
                var root = new FrameLayout(activity);
                var opaqueRoot = new ColorDrawable(0xffeeddcc);
                root.setBackground(opaqueRoot);
                var list = new com.tencent.mm.view.recyclerview.WxRecyclerView(activity);
                var opaqueList = new ColorDrawable(0xffeeddcc);
                list.setBackground(opaqueList);
                // Device-owned content chain: LinearLayout -> FrameLayout -> imk.
                // The solid content color varies with host theme; icons/feedback are not surfaces.
                var content = new LinearLayout(activity);
                var opaqueContent = new ColorDrawable(round % 3 == 0 ? 0xfff2e1d4
                        : round % 3 == 1 ? 0xff232323 : 0xffffffff);
                content.setBackground(opaqueContent);
                var inner = new FrameLayout(activity);
                var marker = new LinearLayout(activity);
                marker.setId(0x7f0a4330);
                marker.setVisibility(android.view.View.GONE);
                root.addView(content); content.addView(inner); inner.addView(list); inner.addView(marker);
                var unrelated = new LinearLayout(activity);
                var opaqueUnrelated = new ColorDrawable(0xfff2e1d4);
                unrelated.setBackground(opaqueUnrelated); root.addView(unrelated);
                list.addView(new FrameLayout(activity));
                pager.addView(root);
                var fragment = new com.tencent.mm.ui.contact.address.MvvmAddressUIFragment();
                fragment.root = root;
                fragment.activity = activity;
                activity.home.main.o.put(1, fragment);
                activity.home.main.e = 1;
                activity.tab = 1;
                s.values.put("four_page_immersive.contacts", image(91));
                // No rememberFragmentRoot test-only injection: bootstrap must read native chain.
                Looper.onMain(() -> s.app.lifecycle.forEach(l -> l.onActivityResumed(activity)));
                s.enable(true);
                awaitWorker(s.owner);
                require(shown(activity) == 91, "Contacts decor receives selected bitmap; errors=" + s.errors);
                require(root.getBackground() != opaqueRoot, "Cold contacts root must be adopted through MainTabUI, not cached chat");
                require(list.getBackground() != opaqueList, "Cold contacts opaque inner list is prepared without settings return");
                require(content.getBackground() != opaqueContent,
                        "Cold contacts solid content container must be owned independent of theme color");
                require(unrelated.getBackground() == opaqueUnrelated,
                        "Same-color unrelated layout is not made transparent");
                require(s.errors.isEmpty(), "Cold immersive has no errors: " + s.errors);
                // Closing restores only this feature, including the pre-existing native root.
                s.enable(false);
                require(root.getBackground() == opaqueRoot && list.getBackground() == opaqueList
                                && content.getBackground() == opaqueContent,
                        "Native page and content backgrounds restore on close");
                com.tencent.mm.ui.LauncherUI.instance = null;
            } finally { com.tencent.mm.ui.LauncherUI.instance = null; }
        }
        System.out.println("PASS immersive native homepage-chain late bootstrap and 20 cleanup cycles: " + assertions + " assertions");
    }
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("home or immersive");
        if (args[0].equals("home")) home();
        else if (args[0].equals("immersive")) immersive();
        else throw new IllegalArgumentException(args[0]);
        require(nativeHooks.isEmpty(), "No physical hooks after close");
    }
}
