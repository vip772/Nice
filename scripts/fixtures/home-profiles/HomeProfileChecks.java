package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import android.view.ViewGroup;
import android.widget.*;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.runtime.features.home.HomeExtensionFeature;
import com.nice.mm.runtime.features.home.HomeSidePanelFeature;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.home.HomeServices;
import com.nice.mm.runtime.host.sidepanel.HomeSidePanelDrawer;
import com.nice.mm.runtime.host.sidepanel.PanelServices;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.plugin.taskbar.ui.TaskBarContainer;
import com.tencent.mm.ui.LauncherUI;
import com.tencent.mm.ui.chatting.ChattingUIFragment;
import com.tencent.mm.ui.component.UIComponentActivity;
import com.tencent.mm.ui.conversation.ConversationListView;
import java.lang.reflect.Method;
import java.util.*;
import java.util.concurrent.CopyOnWriteArrayList;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
import static com.nice.mm.runtime.QuickTerminateChecks.onMain;

/** Real feature installers, lifecycle and shared adapters. Host/UI, drawer rendering and native calls are doubles. */
public final class HomeProfileChecks {
    private static final String HOME = HomeExtensionSettings.ID, SIDE = HomeSidePanelSettings.ID;
    private static final HostProfile MODERN = HostProfile.V8080_3220;
    private static int assertions;

    private static void require(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }

    private static FeatureDefinition definition(String id) {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(id)).findFirst().orElseThrow();
    }

    private static final class Toolbar extends FrameLayout {
        Toolbar(LauncherUI activity) { super(activity); }
    }

    private static final class Session implements AutoCloseable {
        final Application app = new Application();
        final List<Throwable> errors = new CopyOnWriteArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String, Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        final HostCapabilities domains;
        final FeatureEnvironment env;
        HostDirectory directory;
        FeatureContext home, side;
        int installs;

        Session(FeatureEnvironment env) throws Exception {
            this.env = env;
            domains = (HostCapabilities)field(services, RuntimeServices.class, "capabilities");
            domains.register(HostDomains.DIRECTORY, () -> directory = new HostDirectory());
            domains.register(HostDomains.DEX, () -> new DexLocator(new HostIdentity("com.tencent.mm", "com.tencent.mm",
                    env.profile().versionCode(), 1, getClass().getClassLoader(), List.of(new HostIdentity.Source("fixture.dex", 1, 1))),
                    source -> { throw new AssertionError("Both verified chat fast paths must resolve"); }, () -> {}, 16));
            registry.register(definition(HOME), c -> { installs++; home = c; HomeExtensionFeature.install(c, app); });
            registry.register(definition(SIDE), c -> { installs++; side = c; HomeSidePanelFeature.install(c, app); });
            values.put(HomeExtensionSettings.CALENDAR.id(), false);
            values.put(HomeExtensionSettings.RECENT.id(), false);
            values.put(HomeExtensionSettings.PHOTO.id(), true);
        }

        void request(boolean extension, boolean panel) {
            values.put(HomeExtensionSettings.ENABLED.id(), extension);
            values.put(HomeSidePanelSettings.ENABLE.id(), panel);
            registry.apply(values, env);
        }

        void enable(boolean extension, boolean panel) throws Exception {
            for (int i = 0; i < 200; i++) {
                request(extension, panel);
                Handler.drain();
                if (registry.states().get(HOME).equals(extension ? "ENABLED" : "DISABLED") &&
                        registry.states().get(SIDE).equals(panel ? "ENABLED" : "DISABLED")) return;
                Thread.sleep(2);
            }
            throw new AssertionError(registry.states().toString(), errors.isEmpty() ? null : errors.get(0));
        }

        void healthy() {
            if (!errors.isEmpty()) throw new AssertionError("unexpected production exception", errors.get(0));
        }

        public void close() throws Exception {
            LauncherUI.instance = null;
            failAt = -1; failTarget = null; failUnhookTarget = null; app.failUnregister = false;
            for (int i = 0; i < 200; i++) {
                registry.close(); Handler.drain();
                if (registry.states().values().stream().allMatch("DISABLED"::equals)) break;
                Thread.sleep(2);
            }
            require(registry.states().values().stream().allMatch("DISABLED"::equals), "feature cleanup complete");
            require(domains.state(HostDomains.DIRECTORY) == HostCapabilities.State.IDLE &&
                    domains.state(HostDomains.DEX) == HostCapabilities.State.IDLE, "all domain leases released");
            require(app.callbacks() == 0 && Handler.pending() == 0 && HomeSidePanelDrawer.attached == 0,
                    "no lifecycle, drawer or queued work remains");
            require(budget(services, RuntimeServices.class, "ownedHandles") == 0, "owned handles returned");
            services.close(); released(services);
        }
    }

    private static void gate(FeatureEnvironment env) throws Exception {
        for (HostCapability missing : List.of(HostCapability.HOME_SIDE_PANEL, HostCapability.HOME_EXTENSION,
                HostCapability.DEX, HostCapability.DIRECTORY)) {
            var reduced = new HashSet<>(env.capabilities());
            reduced.remove(missing);
            try (var s = new Session(new FeatureEnvironment(env.profile(), reduced))) {
                boolean home = missing == HostCapability.HOME_EXTENSION || missing == HostCapability.DIRECTORY;
                boolean side = missing != HostCapability.HOME_EXTENSION;
                s.request(home, side);
                require(s.installs == 0 && nativeHooks.isEmpty(), "missing contract stops before owner creation: " + missing);
                if (home) require(s.registry.states().get(HOME).equals("UNSUPPORTED"), "home capability denied");
                if (side) require(s.registry.states().get(SIDE).equals("UNSUPPORTED"), "side capability denied");
            }
        }
        try (var s = new Session(new FeatureEnvironment(HostProfile.UNKNOWN, env.capabilities()))) {
            s.request(true, true);
            require(s.installs == 0 && nativeHooks.isEmpty(), "unknown profile has no owners");
        }
    }

    private static void cycle(FeatureEnvironment env, boolean sideFirst, boolean closeSideFirst) throws Exception {
        boolean modern = env.profile() == MODERN;
        try (var s = new Session(env)) {
            s.enable(false, false);
            require(nativeHooks.isEmpty(), "defaults off");
            var activity = new LauncherUI(); activity.application = s.app;
            var decor = new FrameLayout(activity); activity.window.decor = decor;
            var toolbar = new Toolbar(activity); decor.addView(toolbar);
            var host = new RelativeLayout(activity); host.setId(0x7f0a0153); toolbar.addView(host);
            var fixed = new TextView(activity); fixed.setId(0x7f0a013a); fixed.setText("微信"); host.addView(fixed);
            var task = new TaskBarContainer(activity); decor.addView(task);
            if (modern) {
                task.p.setId(0x7f0a163a);
                ((View)task.o.getParent()).setId(0x7f0a046e);
            }
            var list = new ConversationListView(activity); decor.addView(list);
            var adapter = modern ? new cp5.a1() : new jo5.y0();
            if (modern) ((cp5.a1)adapter).X(list); else ((jo5.y0)adapter).Y(list);
            LauncherUI.instance = activity;
            s.enable(!sideFirst, sideFirst); s.healthy();
            require(nativeHooks.size() == (sideFirst ? 8 : 4), "single-owner hook count");
            s.enable(true, true); s.healthy();
            require(nativeHooks.size() == 12 && s.app.callbacks() == 2, "independent owners and hooks");
            require(HomeSidePanelDrawer.attached == 1 && HomeSidePanelDrawer.enabled, "bootstrap adopts visible host");
            require(fixed.getVisibility() == 4 && task.p.getVisibility() == View.GONE, "correct fixed and scroll titles");
            require(list.headers == 1 && adapter.observers.size() == 1, "cold header and adapter observer");
            var row = adapter.getClass().getDeclaredMethod("getView", int.class, View.class, ViewGroup.class);
            require(nativeHooks.containsKey(row), "profile-specific row selected");
            var header = (ViewGroup)list.owned.get(0);
            require(header.getVisibility() == View.VISIBLE && header.getChildCount() == 1, "photo card visible");
            onMain(row, adapter, 0, header, list);
            require(adapter.getClass().getField("received").get(adapter) == null, "own header isolated");
            var ordinary = new View(activity);
            onMain(row, adapter, 1, ordinary, list);
            require(adapter.getClass().getField("received").get(adapter) == ordinary &&
                    adapter.getClass().getField("calls").getInt(adapter) == 2, "ordinary row and host once");
            var enter = ChattingUIFragment.class.getDeclaredMethod(modern ? "Z0" : "a1");
            var exit = ChattingUIFragment.class.getDeclaredMethod(modern ? "b1" : "c1");
            require(nativeHooks.containsKey(enter) && nativeHooks.containsKey(exit) &&
                    nativeHooks.containsKey(UIComponentActivity.class.getDeclaredMethod("onWindowFocusChanged", boolean.class)),
                    "correct chat and inherited focus methods");
            var chat = new ChattingUIFragment();
            onMain(enter, chat); Handler.drain(); require(!HomeSidePanelDrawer.enabled, "chat disables drawer");
            onMain(exit, chat); Handler.drain(); require(HomeSidePanelDrawer.enabled, "chat exit restores drawer");
            var listener = decor.getViewTreeObserver().global.iterator().next();
            activity.i.t.e = 1; Looper.onMain(listener::onGlobalLayout);
            require(fixed.getVisibility() == View.VISIBLE && task.p.getVisibility() == View.VISIBLE, "tab departure restores titles");
            activity.i.t.e = 0; Looper.onMain(listener::onGlobalLayout);
            require(fixed.getVisibility() == 4 && task.p.getVisibility() == View.GONE, "tab return reclaims titles");
            int before = attempts;
            s.values.put(HomeExtensionSettings.PHOTO.id(), false);
            s.values.put(HomeSidePanelSettings.SIGNATURE.id(), "fixture");
            s.request(true, true); HomeServices.configure(s.values); PanelServices.configure(s.values); Handler.drain();
            require(header.getVisibility() == View.GONE && header.getChildCount() == 0 && attempts == before, "live config, no reinstall");
            s.values.put(HomeExtensionSettings.PHOTO.id(), true); HomeServices.configure(s.values); Handler.drain();
            require(header.getVisibility() == View.VISIBLE && list.headers == 1, "same header restored");
            var oldHome = s.home; var oldSide = s.side;
            var oldObserver = adapter.observers.iterator().next();
            s.enable(closeSideFirst, !closeSideFirst); s.healthy();
            require(nativeHooks.size() == (closeSideFirst ? 4 : 8) && s.app.callbacks() == 1, "only surviving owner remains");
            require(list.headers == (closeSideFirst ? 1 : 0) && HomeSidePanelDrawer.enabled != closeSideFirst,
                    "independent header and drawer close");
            require(s.domains.state(HostDomains.DIRECTORY) == HostCapabilities.State.READY, "survivor retains directory");
            s.enable(false, false);
            require(!oldHome.isActive() && !oldSide.isActive() && list.headers == 0 && adapter.observers.isEmpty(), "old generation inactive");
            require(fixed.getVisibility() == View.VISIBLE && task.p.getVisibility() == View.VISIBLE && host.getChildCount() == 1,
                    "all titles restored and injected title removed");
            require(decor.getViewTreeObserver().global.isEmpty() && decor.getViewTreeObserver().pre.isEmpty(), "layout callbacks removed");
            s.enable(true, true);
            Looper.onMain(() -> { listener.onGlobalLayout(); oldObserver.onChanged(); }); Handler.drain();
            require(s.home != oldHome && s.side != oldSide && list.headers == 1 && adapter.observers.size() == 1,
                    "late callbacks isolated after reopen");
            Looper.onMain(() -> s.app.lifecycle.forEach(callback -> callback.onActivityDestroyed(activity)));
            Handler.drain(); s.healthy();
            require(list.headers == 0 && HomeSidePanelDrawer.attached == 0 && task.p.getVisibility() == View.VISIBLE,
                    "destroy releases both views without disabling features");
        }
    }

    private static void failures(FeatureEnvironment env) throws Exception {
        try (var s = new Session(env)) {
            s.enable(true, true);
            var active = HomeExtensionChecks.active();
            var contacts = HomeExtensionChecks.call(active, "getContacts");
            var before = s.home;
            s.directory.wrapper = new kh5.z();
            try {
                HomeExtensionChecks.call(contacts, "getRecentConversationUsernames", 8);
                throw new AssertionError("changed account accepted");
            } catch (IllegalStateException expected) {
                require(!before.isActive() && s.side.isActive(), "account invalidates only owning extension");
            }
            s.enable(false, true); s.enable(true, true);
            require(s.home != before && s.home.isActive(), "new account can be adopted independently");
        }
        for (boolean side : new boolean[]{false, true}) {
            for (int i = 1; i <= (side ? 8 : 3); i++) try (var s = new Session(env)) {
                failAt = attempts + i;
                try { s.request(!side, side); Handler.drain(); } finally { failAt = -1; }
                require(!s.errors.isEmpty() && nativeHooks.isEmpty(), "partial install rollback " + i);
                s.enable(false, false); s.errors.clear(); s.enable(!side, side); s.healthy();
            }
            try (var s = new Session(env)) {
                s.enable(!side, side);
                failUnhookTarget = nativeHooks.keySet().iterator().next();
                s.request(false, false); Handler.drain(); s.request(false, false);
                require(s.registry.states().get(side ? SIDE : HOME).equals("FAILED") && nativeHooks.containsKey(failUnhookTarget)
                        && budget(s.services, RuntimeServices.class, "handles") > 0, "failed unhook remains charged");
                failUnhookTarget = null; s.enable(false, false); require(nativeHooks.isEmpty(), "retry removed last hook");
            }
        }
        for (boolean foreign : new boolean[]{true, false}) try (var s = new Session(env)) {
            s.enable(true, true);
            var list = new ConversationListView(s.app);
            var adapter = (env.profile() == MODERN) ^ foreign ? new cp5.a1() : new jo5.y0();
            if (!foreign) failTarget = adapter.getClass().getDeclaredMethod("getView", int.class, View.class, ViewGroup.class);
            try { onMain(ListView.class.getDeclaredMethod("setAdapter", ListAdapter.class), list, adapter); Handler.drain(); }
            finally { failTarget = null; }
            require(!s.home.isActive() && s.side.isActive() && list.headers == 0 && adapter.observers.isEmpty(),
                    "wrong profile or failed dynamic guard fails closed, side survives");
            s.enable(false, true);
            require(nativeHooks.size() == 8, "no leaked homepage hooks");
        }
    }

    public static void main(String[] args) throws Exception {
        for (var profile : List.of(HostProfile.V8078_3180, MODERN)) {
            var env = HostCapabilityManifest.environment(profile);
            require(profile != MODERN || !env.supports(HostCapability.LEGACY_CONTRACTS), "no legacy grants");
            require(env.supports(HostCapability.HOME_SIDE_PANEL) && env.supports(HostCapability.HOME_EXTENSION), "home contracts present");
            gate(env);
            for (boolean sideFirst : new boolean[]{false, true}) for (boolean closeSideFirst : new boolean[]{false, true})
                for (int round = 0; round < 20; round++) cycle(env, sideFirst, closeSideFirst);
            failures(env);
            System.out.println("PASS " + profile + " published: 80 two-owner cycles, late bootstrap, titles, chat, account change, "
                    + "live config, cleanup, wrong-profile adapter, 11 static and 1 dynamic failure points, unhook retry");
        }
        HomeQueueRejectionChecks.main(new String[0]);
        HomeExtensionChecks.adapterTurnover(); HomeExtensionChecks.adapterObserverFailures();
        HomeExtensionChecks.nativeHomepageAdapter(); HomeExtensionChecks.persistence();
        HomeSurfaceSharingChecks.run();
        System.out.println("PASS dual-profile homepage assertions=" + assertions + "; fixtures do not prove ART or pixels");
    }
}
