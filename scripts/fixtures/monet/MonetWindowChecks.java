package com.nice.mm.runtime.host.monet;

import android.app.Activity;
import android.app.Application;
import android.content.Context;
import android.content.ContextWrapper;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.WebView;
import android.widget.TextView;
import com.nice.mm.core.feature.MonetPalette;
import com.nice.mm.core.feature.MonetSettings;
import com.tencent.kinda.framework.crossprocess.KindaUseCaseHostActivity;
import com.tencent.kinda.framework.widget.base.KindaWrapBankEditActivity;
import com.tencent.kinda.framework.widget.base.KindaWrapProfessionActivity;
import com.tencent.mm.plugin.wallet.WalletPanel;
import com.tencent.mm.plugin.wallet.WalletUI;
import com.tencent.mm.ui.LauncherUI;
import fixture.Hooks;
import fixture.NiceRoots;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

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
                new Scenario("Kinda native host and protected web content", () -> kindaWindow(KindaUseCaseHostActivity::new)),
                new Scenario("Kinda native bank selection", () -> kindaWindow(KindaWrapBankEditActivity::new)),
                new Scenario("Kinda native profession selection", () -> kindaWindow(KindaWrapProfessionActivity::new)),
                new Scenario("menu patch light native resources", () -> popupMenu(false)),
                new Scenario("menu patch dark native resources", () -> popupMenu(true)),
                new Scenario("menu repeated enable, dismiss, close and native replacement", MonetWindowChecks::menuLifecycle),
                new Scenario("MallIndexUIv2 header follows light palette", () -> mallHeader(false)),
                new Scenario("MallIndexUIv2 header follows dark palette", () -> mallHeader(true)),
                new Scenario("application decor after Activity resume", () -> decor(false)),
                new Scenario("wrapped application decor at Launcher bootstrap", () -> decor(true)),
                new Scenario("native WebView chrome with protected XWeb content", MonetWindowChecks::webChrome),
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
    private static void kindaWindow(Function<Application, Activity> create) {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c); c.enable();
            var activity = create.apply(c.app);
            var root = (ViewGroup) activity.getWindow().getDecorView();
            var nativeLabel = label(activity); root.addView(nativeLabel);
            var web = new WebView(activity); root.addView(web);
            var webLabel = label(activity); web.addView(webLabel);
            c.app.resume(activity); c.pump();
            assertThemed(nativeLabel, "the exact native Kinda host uses the registered palette");
            assertNative(webLabel, "the WebView subtree remains outside Monet ownership");
            c.disable();
            assertNative(nativeLabel, "closing Monet restores the Kinda native child");
        }
    }
    private static void mallHeader(boolean dark) {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            c.configuration.put(MonetSettings.MODE.id(), dark ? MonetSettings.DARK : MonetSettings.LIGHT);
            int nativeFill = 0xff2aae67;
            int headerId = 0x7f0a37a8;
            var lookalike = new View(c.activity);
            lookalike.setId(headerId);
            lookalike.setBackground(mallFill(nativeFill));
            c.root.addView(lookalike);
            c.enable();
            var activity = new com.tencent.mm.plugin.mall.ui.MallIndexUIv2(c.app);
            var root = (ViewGroup) activity.getWindow().getDecorView();
            var header = new ViewGroup(activity);
            header.setId(headerId);
            var nativeShape = mallFill(nativeFill);
            header.setBackground(nativeShape);
            header.setPadding(1, 2, 3, 4);
            var whiteLabel = new TextView(activity);
            whiteLabel.setTextColor(0xffffffff);
            header.addView(whiteLabel);
            root.addView(header);
            c.app.resume(activity); c.pump();
            var applied = (android.graphics.drawable.GradientDrawable) header.getBackground();
            var palette = MonetPalette.custom(MonetPalette.parseSeed(MonetSettings.DEFAULT_SEED), dark);
            var role = dark ? MonetPalette.Role.PRIMARY_CONTAINER : MonetPalette.Role.PRIMARY;
            int fill = applied.getColor().getDefaultColor();
            check(applied != nativeShape && fill == palette.color(role),
                    "mall header takes the palette role without mutating the native drawable");
            check(MonetPalette.contrast(0xffffffff, fill) >= 4.5
                            && MonetPalette.contrast(text(whiteLabel), fill) >= 4.5,
                    "native white artwork and mapped labels remain readable");
            check(applied.getCornerRadius() == 8f && header.getPaddingBottom() == 4,
                    "wallet round corners and padding are preserved");
            check(lookalike.getBackground() instanceof android.graphics.drawable.GradientDrawable other
                            && other.getColor().getDefaultColor() == nativeFill,
                    "matching view id and fill on another activity are not claimed");
            c.disable();
            check(header.getBackground() instanceof android.graphics.drawable.GradientDrawable restored
                            && restored.getColor().getDefaultColor() == nativeFill
                            && nativeShape.getColor().getDefaultColor() == nativeFill && header.tags() == 0,
                    "disable restores the wallet fill and removes ownership");
        }
    }

    private static android.graphics.drawable.GradientDrawable mallFill(int color) {
        var shape = new android.graphics.drawable.GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(8f);
        return shape;
    }

    private static void popupMenu(boolean night) {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            c.configuration.put(MonetSettings.SEED.id(), "#6750A4");
            c.app.getResources().getConfiguration().uiMode = night ? 32 : 16;
            int resource = 0x7f0816c5;
            c.app.getResources().drawable(resource, new android.graphics.drawable.NinePatchDrawable("native-menu-cfs"));
            c.enable();
            var manager = new android.view.WindowManagerImpl(null);
            var params = new android.view.WindowManager.LayoutParams();
            params.token = c.root.getWindowToken();
            var popup = new ViewGroup(c.app);
            var shell = new android.widget.PopupWindow.PopupBackgroundView(c.app);
            shell.setBackgroundResource(resource); shell.setPadding(1, 2, 3, 4);
            var unknown = new android.widget.PopupWindow.PopupBackgroundView(c.app);
            unknown.setBackground(new android.graphics.drawable.NinePatchDrawable("unverified-menu"));
            popup.addView(shell); popup.addView(unknown);
            manager.addView(popup, params); c.pump();
            var filter = MonetRuntimeChecks.filter(shell.getBackground());
            check(filter instanceof android.graphics.ColorMatrixColorFilter,
                    "the verified menu patch in its native wrapper acquires a fill filter");
            float[] matrix = ((android.graphics.ColorMatrixColorFilter) filter).matrix;
            var palette = com.nice.mm.core.feature.MonetPalette.custom(0xff6750a4, false);
            int target = palette.color(com.nice.mm.core.feature.MonetPalette.Role.SURFACE);
            int fill = night ? 44 : 255;
            check(Math.round(fill * matrix[0]) == (target >>> 16 & 255)
                    && Math.round(fill * matrix[6]) == (target >>> 8 & 255)
                    && Math.round(fill * matrix[12]) == (target & 255)
                    && matrix[4] == 0 && matrix[9] == 0 && matrix[14] == 0 && matrix[18] == 1,
                    "fill follows palette; black shadow and alpha remain unchanged");
            check(shell.getPaddingBottom() == 4 && MonetRuntimeChecks.filter(unknown.getBackground()) == null,
                    "padding and unrelated patches remain native");
            manager.removeView(popup); Handler.drain();
            check(MonetRuntimeChecks.filter(shell.getBackground()) == null, "dismiss restores the menu background");
        }
    }
    private static void menuLifecycle() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            int resource = 0x7f0816c5;
            c.app.getResources().drawable(resource, new android.graphics.drawable.NinePatchDrawable("native-menu-cfs"));
            var manager = new android.view.WindowManagerImpl(null);
            var params = new android.view.WindowManager.LayoutParams();
            params.token = c.root.getWindowToken();
            for (int round = 0; round < 20; round++) {
                c.enable();
                var popup = new ViewGroup(c.app);
                var shell = new android.widget.PopupWindow.PopupBackgroundView(c.app);
                shell.setBackgroundResource(resource);
                var original = shell.getBackground();
                popup.addView(shell);
                manager.addView(popup, params); c.pump();
                var applied = (android.graphics.drawable.NinePatchDrawable) shell.getBackground();
                check(applied != original && MonetRuntimeChecks.filter(applied) != null, "menu styles on each opening");
                boolean nativeReplacement = round % 3 == 1;
                if (round % 3 == 0) {
                    manager.removeView(popup); Handler.drain();
                    check(MonetRuntimeChecks.filter(applied) == null, "dismiss removes the filter from the detached drawable");
                    c.disable();
                } else {
                    if (nativeReplacement) {
                        original = new android.graphics.drawable.NinePatchDrawable("native-replacement");
                        shell.setBackground(original); c.pump();
                    }
                    c.disable();
                    manager.removeView(popup);
                }
                check(nativeReplacement ? shell.getBackground() == original
                                : shell.getBackground() instanceof android.graphics.drawable.NinePatchDrawable restored
                                && restored.fixturePatch() == applied.fixturePatch(),
                        "cleanup preserves the native patch or the exact host replacement");
                check(MonetRuntimeChecks.filter(applied) == null && MonetRuntimeChecks.filter(shell.getBackground()) == null
                                && shell.tags() == 0,
                        "close leaves no menu filter on live or retired drawables and no view ownership tag");
                check(c.resources.cacheBytes.used() == 0 && c.resources.cacheEntries.used() == 0,
                        "close returns all journal reservations before reopening");
            }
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

    private static void webChrome() {
        try (var c = new MonetRuntimeChecks.Case()) {
            custom(c);
            c.enable();
            var activity = new com.tencent.mm.plugin.webview.ui.tools.MMWebViewUI(c.app);
            var root = (ViewGroup) activity.getWindow().getDecorView();
            var chrome = new com.tencent.mm.plugin.webview.ui.tools.WebViewKeyboardLinearLayout(activity);
            chrome.setBackground(new ColorDrawable(SURFACE));
            var nativeLabel = label(activity);
            chrome.addView(nativeLabel);
            var web = new com.tencent.mm.ui.widget.MMWebView(activity);
            web.setBackground(new ColorDrawable(SURFACE));
            var webChild = label(activity);
            web.addView(webChild);
            chrome.addView(web);
            root.addView(chrome);
            c.app.resume(activity);
            c.pump();
            check(color(chrome) != SURFACE, "verified keyboard layout must not prune native WebView chrome");
            assertThemed(nativeLabel, "native sibling of the renderer participates in the normal palette");
            check(color(web) == SURFACE && web.tags() == 0, "XWeb renderer itself must remain untouched");
            assertNative(webChild, "XWeb renderer descendants must remain untouched");
            c.disable();
            check(color(chrome) == SURFACE && chrome.tags() == 0, "close restores the native wrapper");
            assertNative(nativeLabel, "close restores the native chrome sibling");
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
