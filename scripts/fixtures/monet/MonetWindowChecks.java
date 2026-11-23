package com.nice.mm.runtime.host.monet;

import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.mm.plugin.wallet.WalletPanel;
import com.tencent.mm.plugin.wallet.WalletUI;
import com.tencent.mm.ui.LauncherUI;
import fixture.Hooks;
import fixture.NiceRoots;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.check;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.color;
import static com.nice.mm.runtime.host.monet.MonetRuntimeChecks.text;

/** Window identity, not a View's Context, establishes the native styling boundary. */
final class MonetWindowChecks {
    private static final int BACKDROP = 0xffededed;
    private static final int SURFACE = 0xffffffff;
    private static final int TEXT = 0xff000000;
    private static final int HOST_TEXT = 0xff333333;

    @FunctionalInterface private interface Check { void run() throws Throwable; }
    private record Scenario(String name, Check check) { }

    static void run() throws Throwable {
        var scenarios = List.of(
                new Scenario("startup window retains native colors", MonetWindowChecks::startupWindow),
                new Scenario("application decor after Activity resume", () -> decor(false)),
                new Scenario("wrapped application decor at Launcher bootstrap", () -> decor(true)),
                new Scenario("mixed context descendants and foreign boundaries", MonetWindowChecks::mixedTree),
                new Scenario("four same-Activity fragment attachments", MonetWindowChecks::fragmentAttachments),
                new Scenario("cached tabs use the successful selection signal", MonetWindowChecks::cachedTabSelection),
                new Scenario("destroy and closed-generation callbacks", MonetWindowChecks::destroyAndClose));
        var aggregate = new AssertionError("Monet window ownership regressions failed");
        for (Scenario scenario : scenarios) {
            try {
                scenario.check().run();
                System.out.println("PASS window repair: " + scenario.name());
            } catch (AssertionError failure) {
                System.err.println("FAIL window repair: " + scenario.name() + ": " + failure.getMessage());
                aggregate.addSuppressed(failure);
            }
        }
        if (aggregate.getSuppressed().length != 0) throw aggregate;
    }

    private static void startupWindow() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            c.enable();
            var splash = new com.tencent.mm.app.WeChatSplashActivity(c.app);
            var root = (ViewGroup) splash.getWindow().getDecorView();
            root.setBackground(new ColorDrawable(0xff000000));
            var label = label(splash); root.addView(label);
            int status = splash.getWindow().getStatusBarColor();
            c.app.resume(splash); c.pump();
            assertNative(label, "startup child must keep native colors");
            check(color(root) == 0xff000000 && root.tags() == 0, "startup root must remain untouched");
            check(splash.getWindow().getStatusBarColor() == status, "startup status bar must remain native");
        }
    }
    private static void custom(MonetRuntimeChecks.Case c) {
        c.configuration.put(MonetSettings.SOURCE.id(), MonetSettings.CUSTOM);
        c.configuration.put(MonetSettings.MODE.id(), MonetSettings.LIGHT);
    }

    private static ViewGroup panel(Context context) {
        var panel = new ViewGroup(context);
        panel.setBackground(new ColorDrawable(SURFACE));
        return panel;
    }

    private static TextView label(Context context) {
        var label = new TextView(context);
        label.setBackground(new ColorDrawable(SURFACE));
        label.setTextColor(TEXT);
        return label;
    }

    private static void assertThemed(TextView view, String message) {
        check(color(view) != SURFACE && text(view) != TEXT && view.tags() > 0, message);
    }

    private static void assertNative(TextView view, String message) {
        check(color(view) == SURFACE && text(view) == TEXT && view.tags() == 0, message);
    }

    private static void assertInstalled(MonetRuntimeChecks.Case c) {
        check("ENABLED".equals(c.registry.states().get(MonetSettings.ID)), "feature installer must succeed first");
        check(!Hooks.installed.isEmpty(), "fixture must drive installed production callbacks");
        check(c.resources.errors.isEmpty(), "fixture installed without a diagnostic failure");
    }

    private static String hex(int color) { return "%08x".formatted(color); }

    private static void decor(boolean bootstrap) {
        try (var c = new MonetRuntimeChecks.Case(app -> bootstrap ? new ContextWrapper(app) : app)) {
            custom(c);
            ViewGroup middle = panel(bootstrap ? c.app : new ContextWrapper(c.app));
            middle.setId(android.R.id.content);
            TextView fromActivity = label(c.activity);
            TextView fromWrapper = label(new ContextWrapper(c.activity));
            TextView fromApplication = label(c.app);
            middle.addView(fromActivity);
            middle.addView(fromWrapper);
            middle.addView(fromApplication);
            c.root.addView(middle);
            check(c.root.isAttachedToWindow() && c.root.getContext().getApplicationContext() == c.app,
                    "a real window root can carry an Application-only context");
            if (!bootstrap) LauncherUI.current = null; // Exercise ActivityLifecycle, not the singleton fallback.
            c.enable();
            if (!bootstrap) {
                check(color(c.root) == BACKDROP, "before resume the Activity is not discovered through the singleton");
                c.app.resume(c.activity);
                c.pump();
            } else {
                check(c.app.resumeCount == 0, "bootstrap path does not rely on a new Activity resume");
            }
            assertInstalled(c);
            System.out.printf("Window probe [%s]: decor=%s/%s middle=%s/%s childBg=%s,%s,%s; hooks=%d errors=%d%n",
                    bootstrap ? "bootstrap" : "resume", c.root.getContext().getClass().getSimpleName(), hex(color(c.root)),
                    middle.getContext().getClass().getSimpleName(), hex(color(middle)), hex(color(fromActivity)),
                    hex(color(fromWrapper)), hex(color(fromApplication)), Hooks.installed.size(), c.resources.errors.size());
            check(color(c.root) != BACKDROP && color(middle) != SURFACE,
                    "lifecycle owner must admit application-context decor and intermediate native panel");
            assertThemed(fromActivity, "Activity-context descendant was lost under an application-only node");
            assertThemed(fromWrapper, "wrapped Activity descendant was lost under an application-only node");
            assertThemed(fromApplication, "application-context descendant in a known host window was not bound");
            check(c.activity.getWindow().getStatusBarColor() != BACKDROP, "system bar uses the same window owner");
            c.disable();
            check(color(c.root) == BACKDROP && color(middle) == SURFACE, "app-context native panel and decor restore");
            assertNative(fromActivity, "disable restores Activity descriptor");
            assertNative(fromWrapper, "disable restores wrapped Activity descriptor");
            assertNative(fromApplication, "disable restores application-context descriptor");
        }
    }

    private static void mixedTree() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            ViewGroup middle = panel(c.app);
            ViewGroup nested = panel(new ContextWrapper(c.app));
            TextView valid = label(new ContextWrapper(c.activity));
            TextView appControl = label(new ContextWrapper(c.app));
            nested.addView(valid);
            nested.addView(appControl);
            middle.addView(nested);
            c.root.addView(middle);
            var web = new WebView(new ContextWrapper(c.app));
            var walletPanel = new WalletPanel(c.activity);
            walletPanel.setBackground(new ColorDrawable(SURFACE));
            walletPanel.addView(label(c.activity));
            nested.addView(walletPanel);
            var excluded = List.<ViewGroup>of(web, new NiceRoots.GroupBar(c.app),
                    new NiceRoots.Home(c.activity), new NiceRoots.SidePanel(new ContextWrapper(c.app)));
            for (ViewGroup boundary : excluded) {
                boundary.setBackground(new ColorDrawable(SURFACE));
                boundary.addView(label(c.activity));
                nested.addView(boundary);
            }
            var wallet = new WalletUI(c.app, new ContextWrapper(c.app));
            wallet.getWindow().getDecorView().setBackground(new ColorDrawable(BACKDROP));
            TextView walletLabel = label(new ContextWrapper(wallet));
            ((ViewGroup) wallet.getWindow().getDecorView()).addView(walletLabel);
            var notResumed = new LauncherUI(c.app, c.app);
            LauncherUI.current = c.activity;
            TextView otherWindow = label(c.app);
            ((ViewGroup) notResumed.getWindow().getDecorView()).addView(otherWindow);
            TextView detached = label(new ContextWrapper(c.activity));
            c.enable();
            c.app.resume(wallet);
            c.pump();
            assertInstalled(c);
            check(color(c.root) != BACKDROP, "Activity-context decor control group must be colored");
            check(color(middle) != SURFACE && color(nested) != SURFACE,
                    "even after an Activity-context decor binds, application-only intermediate roots must not prune their children");
            assertThemed(valid, "wrapped Activity label in mixed subtree should be colored");
            assertThemed(appControl, "wrapped app-context label in mixed subtree should be colored");
            for (ViewGroup boundary : excluded) {
                check(color(boundary) == SURFACE && boundary.tags() == 0, "excluded root claimed: " + boundary.getClass());
                assertNative((TextView) boundary.getChildAt(0), "excluded root's native-looking child claimed: " + boundary.getClass());
            }
            check(color(walletPanel) != SURFACE, "payment chrome container is eligible independently of its page name");
            assertThemed((TextView)walletPanel.getChildAt(0), "payment chrome label should be colored");
            assertThemed(walletLabel, "resumed payment window has explicit ownership while its embedded media stays protected");
            assertNative(otherWindow, "eligible but unregistered second window must not be claimed");
            assertNative(detached, "Activity context cannot grant ownership to a detached control");
            nested.removeView(valid);
            web.addView(valid);
            valid.setTextColor(HOST_TEXT);
            valid.setBackground(new ColorDrawable(SURFACE));
            c.pump();
            check(text(valid) == HOST_TEXT && color(valid) == SURFACE,
                    "an older binding may not recolor setters once the View moves below a protected ancestor");
        }
    }

    private static void fragmentAttachments() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            var container = panel(c.activity);
            container.setId(android.R.id.content);
            c.root.addView(container);
            c.enable();
            assertInstalled(c);
            @SuppressWarnings("unchecked") List<String> tabs = List.of("微信", "通讯录", "发现", "我");
            int resumes = c.app.resumeCount;
            ViewGroup prior = null;
            for (String tab : tabs) {
                if (prior != null) container.removeView(prior);
                ViewGroup retired = panel(c.activity);
                TextView retiredLabel = label(new ContextWrapper(c.activity));
                retired.addView(retiredLabel);
                container.addView(retired);
                container.removeView(retired);
                ViewGroup fragment = panel(new ContextWrapper(c.app));
                TextView fromApp = label(c.app);
                TextView fromActivity = label(new ContextWrapper(c.activity));
                fragment.addView(fromApp);
                fragment.addView(fromActivity);
                for (int i = 0; i < 80; i++) fragment.addView(new View(c.app));
                container.addView(fragment);
                check(android.view.ViewTreeObserver.pending() == 1, "same-window child attachments coalesce into one posted drain");
                drainBounded(12, "four-main-page attachment work must yield and become idle");
                check(c.app.resumeCount == resumes, "same-window tab switches must not fake an Activity lifecycle event");
                assertThemed(fromApp, "new application-context " + tab + " fragment did not receive the window owner");
                assertThemed(fromActivity, "new wrapped Activity label in " + tab + " not reached");
                assertNative(retiredLabel, "removed unvisited subtree must be rejected even with an Activity context");
                prior = fragment;
            }
            TextView inserted = label(new ContextWrapper(c.app));
            prior.addView(inserted);
            drainBounded(8, "later child must finish in the same bounded queue");
            assertThemed(inserted, "new descendant must inherit ownership from a parent with no Activity context");
            check(Handler.pending() == 0 && android.view.ViewTreeObserver.pending() == 0, "tab ownership has no idle replay");
        }
    }

    private static void cachedTabSelection() throws Throwable {
        try (var c = new MonetRuntimeChecks.Case(ContextWrapper::new)) {
            custom(c);
            var tabs = new com.tencent.mm.ui.LauncherUIBottomTabView(c.app);
            c.root.addView(tabs);
            var pages = new java.util.ArrayList<ViewGroup>();
            for (int i = 0; i < 4; i++) { ViewGroup page = panel(c.app); pages.add(page); c.root.addView(page); }
            c.enable();
            int resumes = c.app.resumeCount;
            var method = tabs.getClass().getMethod("setTo", int.class);
            tabs.nativeSelection = index -> {
                if (index >= 0 && index < pages.size())
                    pages.get(index).setBackgroundDrawable(new ColorDrawable(SURFACE));
            };
            for (int i = 0; i < pages.size(); i++) {
                int nativeCalls = Hooks.calls.getOrDefault(method, 0);
                tabs.setTo(i);
                check(Hooks.calls.get(method) == nativeCalls + 1, "native tab selection executes once");
                check(color(pages.get(i)) == SURFACE, "success observer must only queue styling, not mutate host state");
                check(android.view.ViewTreeObserver.pending() == 1, "cached tab selection queues one owned refresh");
                drainBounded(8, "cached native tabs finish and become idle");
                check(color(pages.get(i)) != SURFACE, "cached tab native background rewrite must be recolored");
            }
            check(c.app.resumeCount == resumes, "cached tab changes must not require Activity resume");
            tabs.setTo(7);
            check(Handler.pending() == 0 && android.view.ViewTreeObserver.pending() == 0, "invalid tab index does not wake styling");
            var expected = new IllegalStateException("native tab failure");
            tabs.selectionFailure = expected;
            try { tabs.setTo(0); throw new AssertionError("native selection failure swallowed"); }
            catch (IllegalStateException failure) { check(failure == expected, "tab failure identity is preserved"); }
            check(Handler.pending() == 0 && android.view.ViewTreeObserver.pending() == 0, "failed tab selection is never a successful observation");
        }
    }

    private static void destroyAndClose() throws Throwable {
        try (var c = new MonetRuntimeChecks.Case(ContextWrapper::new)) {
            custom(c);
            ViewGroup panel = panel(c.app);
            TextView existing = label(new ContextWrapper(c.app));
            panel.addView(existing);
            c.root.addView(panel);
            c.enable();
            assertInstalled(c);
            assertThemed(existing, "destroy fixture must first color an application-context descendant");
            int themedBeforeDestroy = color(existing);
            c.app.beforeDetach = () -> check(color(existing) == themedBeforeDestroy,
                    "destroy callback must not reveal native colors while the old decor is still attached");
            var added = ViewGroup.class.getDeclaredMethod("onViewAdded", View.class);
            var staleAdd = Hooks.installed.get(added);
            var staleLifecycle = c.app.lifecycles.get(0);
            TextView pending = label(c.app);
            ViewGroup pendingTree = panel(c.app);
            pendingTree.addView(pending);
            panel.addView(pendingTree);
            check(android.view.ViewTreeObserver.pending() == 1, "late subtree is queued before Activity destroy; leaf updates themselves remain synchronous");
            c.app.destroy(c.activity);
            check(color(existing) == themedBeforeDestroy, "destroy returns before decor detach; attached subtree must still be themed");
            c.pump();
            c.app.beforeDetach = null;
            assertNative(existing, "destroy restores every owned native property after the obsolete decor is detached");
            assertNative(pending, "destroy drops queued work instead of styling an obsolete window");
            staleLifecycle.onActivityResumed(c.activity);
            TextView tooLate = label(c.app);
            panel.addView(tooLate);
            c.pump();
            assertNative(tooLate, "destroyed window may not regain an owner after a late callback");
            c.disable();
            check(staleAdd != null, "late dispatcher exercises the installed generation guard");
            var live = new LauncherUI(c.app, c.app);
            var liveRoot = (ViewGroup) live.getWindow().getDecorView();
            c.enable();
            TextView fromOldGeneration = label(c.app);
            var calls = new AtomicInteger();
            Hooks.invoke(staleAdd, added, liveRoot, new Object[]{fromOldGeneration}, args -> {
                calls.incrementAndGet();
                return null;
            });
            check(calls.get() == 1 && Handler.pending() == 0 && android.view.ViewTreeObserver.pending() == 0, "a retired generation must call the host once without scheduling UI work");
            assertNative(fromOldGeneration, "old callback must not apply color in a new generation");
        }
    }

    private static void drainBounded(int maxSteps, String message) {
        int steps = 0;
        while (Handler.step()) check(++steps <= maxSteps, message);
        android.view.ViewTreeObserver.drawAll();
    }
}
