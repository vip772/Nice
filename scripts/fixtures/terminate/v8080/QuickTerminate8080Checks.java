package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.os.Process;
import android.util.SparseArray;
import android.view.View;
import android.widget.ImageView;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.features.terminate.QuickSettingsFeature;
import com.nice.mm.runtime.features.terminate.QuickTerminateFeature;
import com.nice.mm.runtime.host.terminate.CircledNDrawable;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.tencent.mm.ui.*;
import fixture.DensityHooks;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.RejectedExecutionException;

/** Production registry/menu/shared manager with explicit Android/process/8080 host doubles. */
public final class QuickTerminate8080Checks {
    private static final String ID = QuickTerminateSettings.ID;
    private static final String SETTINGS = QuickSettingsSettings.ID;
    private static final FeatureEnvironment HOST = HostCapabilityManifest.environment(HostProfile.V8080_3220);
    private static int checks;
    private static final Method SHOW, CLICK, RENDER;
    static {
        try {
            SHOW = com.tencent.mm.ui.tools.kd.class.getDeclaredMethod("d", int.class);
            CLICK = zg.class.getDeclaredMethod("onItemClick", android.widget.AdapterView.class, View.class, int.class, long.class);
            RENDER = ug.class.getDeclaredMethod("getView", int.class, View.class, android.view.ViewGroup.class);
        } catch (Exception failure) { throw new ExceptionInInitializerError(failure); }
    }
    private static void check(boolean value, String reason) {
        checks++;
        if (!value) throw new AssertionError(reason);
    }
    private static Object call(Method method, Object receiver, Object... arguments) throws Throwable {
        var hook = DensityHooks.hooks.get(method);
        var body = (DensityHooks.Body) args -> {
            try { return method.invoke(receiver, args); }
            catch (InvocationTargetException failure) { throw failure.getCause(); }
        };
        return hook == null ? body.run(arguments) : DensityHooks.invoke(hook, method, receiver, arguments, body);
    }
    private static Object mainCall(Method method, Object receiver, Object... arguments) {
        Object[] result = {null};
        Looper.onMain(() -> {
            try { result[0] = call(method, receiver, arguments); }
            catch (RuntimeException | Error failure) { throw failure; }
            catch (Throwable failure) { throw new AssertionError(failure); }
        });
        return result[0];
    }
    private static SparseArray<wg> original() {
        var items = new SparseArray<wg>();
        items.put(0, new wg(new xg(10, "扫一扫", "", 1, 0)));
        items.put(1, new wg(new xg(20, "收付款", "", 2, 0)));
        return items;
    }
    private static ResourceBudget budget(RuntimeServices services, String name) throws Exception {
        Field field = RuntimeServices.class.getDeclaredField(name);
        field.setAccessible(true);
        return (ResourceBudget) field.get(services);
    }
    private static final class Session implements AutoCloseable {
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(DensityHooks.api(), errors::add);
        final FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        final Map<String,Object> values = new HashMap<>(ConfigSchema.standard().defaults());
        Session() {
            var app = new Application();
            for (var definition : FeatureDefinitions.all()) {
                if (ID.equals(definition.id())) registry.register(definition, c -> QuickTerminateFeature.install(c, app));
                if (SETTINGS.equals(definition.id())) registry.register(definition, c -> QuickSettingsFeature.install(c, app));
            }
            SettingsEntry.opens = 0;
            SettingsEntry.available = true;
            SettingsEntry.failLaunch = false;
            Process.kills = 0;
            Process.failing = true;
        }
        void apply(FeatureEnvironment environment) {
            registry.apply(values, environment);
            Handler.drain();
            registry.apply(values, environment);
        }
        void enabled(boolean terminate, boolean settings) {
            values.put(QuickTerminateSettings.ENABLED.id(), terminate);
            values.put(QuickSettingsSettings.ENABLED.id(), settings);
            apply(HOST);
        }
        void active(boolean terminate, boolean settings) throws Exception {
            int owners = (terminate ? 1 : 0) + (settings ? 1 : 0);
            check(DensityHooks.hooks.keySet().equals(Set.of(SHOW, CLICK, RENDER)), "three exact physical hooks");
            var handles = budget(services, "handles");
            check(handles.used() == 3 + 4 * owners && handles.used("plus_menu_sharing") == 2
                    && handles.used("chat_binding_observers") == 1, "shared handle peak");
            check(handles.used(ID) == (terminate ? 4 : 0) && handles.used(SETTINGS) == (settings ? 4 : 0)
                    && budget(services, "ownedHandles").used() == owners
                    && budget(services, "afterSubscriptions").used() == owners, "independent owner and observer accounting");
            check(Handler.pending() == 0, "no residual work after transition");
        }
        void released() throws Exception {
            check(DensityHooks.hooks.isEmpty(), "all native menu targets released");
            check(budget(services, "handles").used() == 0 && budget(services, "ownedHandles").used() == 0
                            && budget(services, "afterSubscriptions").used() == 0,
                    "menu subscriptions and owned cleanup released");
            check(Handler.pending() == 0, "no pending main cleanup");
        }
        public void close() throws Exception {
            registry.close();
            Handler.drain();
            registry.close();
            services.close();
            released();
        }
    }
    private static void admission() throws Exception {
        try (var s = new Session()) {
            var plugin = FeatureDefinitions.all().stream().filter(d -> ScriptPluginSettings.ID.equals(d.id())).findFirst().orElseThrow();
            s.registry.register(plugin, c -> { throw new AssertionError("8080 PL installer reached"); });
            s.values.put(ScriptPluginSettings.ENABLED.id(), true);
            s.values.put(QuickTerminateSettings.ENABLED.id(), true);
            s.apply(HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            check(s.registry.states().values().stream().allMatch("UNSUPPORTED"::equals), "unknown profile fails closed");
            s.released();
            for (Method target : List.of(SHOW, CLICK)) {
                var lease = s.services.plPlusMenuModification(target, ScriptPluginSettings.ID, FeatureInvocation::proceed);
                check(DensityHooks.hooks.keySet().equals(Set.of(target)), "Only exact managed PL target installed");
                lease.close(); s.released();
            }
            var noPlugins = new HashSet<>(HOST.capabilities());
            noPlugins.remove(HostCapability.SCRIPT_PLUGINS);
            s.apply(new FeatureEnvironment(HOST.profile(), noPlugins));
            check(s.registry.states().get(ScriptPluginSettings.ID).equals("UNSUPPORTED")
                    && s.registry.states().get(SETTINGS).equals("ENABLED"), "settings does not admit PL");
            s.values.put(ScriptPluginSettings.ENABLED.id(), false);
            s.active(true, true);
            int installed = DensityHooks.install;
            var menu = new zg(original());
            mainCall(SHOW, menu, 0);
            for (Method target : List.of(SHOW, CLICK, RENDER)) {
                try {
                    s.services.modify(target, ScriptPluginSettings.ID, FeatureInvocation::proceed);
                    throw new AssertionError("8080 unrestricted modification shared a managed hook");
                } catch (IllegalArgumentException wrongLane) {
                    check(!target.equals(RENDER), "Only managed show and click have a dedicated lane");
                } catch (RejectedExecutionException conflict) {
                    check(target.equals(RENDER), "Only render conflicts with a successful observation");
                }
                s.active(true, true);
            }
            var missingEntry = new HashSet<>(HOST.capabilities());
            missingEntry.remove(HostCapability.SETTINGS_ENTRY);
            s.apply(new FeatureEnvironment(HOST.profile(), missingEntry));
            var status = s.registry.featureStatuses().get(SETTINGS);
            check(status.runtimeState().equals("UNSUPPORTED") && status.missingRequired().equals(Set.of(HostCapability.SETTINGS_ENTRY))
                    && menu.s.size() == 3 && menu.s.get(2).b.a.equals("一键强停"), "entry loss retires only the shortcut");
            s.active(true, false);
            s.apply(HOST);
            mainCall(SHOW, menu, 0);
            check(menu.s.size() == 4 && menu.s.get(3).b.a.equals("Nice") && DensityHooks.install == installed,
                    "entry restoration reuses existing physical hooks");
            var missingMenu = new HashSet<>(HOST.capabilities());
            missingMenu.remove(HostCapability.QUICK_TERMINATE_MENU);
            s.apply(new FeatureEnvironment(HOST.profile(), missingMenu));
            for (String id : List.of(ID, SETTINGS)) {
                var state = s.registry.featureStatuses().get(id);
                check(state.runtimeState().equals("UNSUPPORTED") && state.missingRequired().equals(Set.of(HostCapability.QUICK_TERMINATE_MENU)),
                        "neither action can bypass absent menu capability");
            }
            check(menu.s.size() == 2 && s.errors.isEmpty(), "unavailable menu restores native rows");
            s.released();
            s.apply(new FeatureEnvironment(HOST.profile(), Set.of(), HOST.capabilities()));
            s.active(true, true);
            mainCall(SHOW, menu, 0);
            check(menu.s.size() == 4 && menu.s.get(3).b.a.equals("Nice"), "3220 family admits both owners");
            s.apply(HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            s.released();
        }
        System.out.println("PASS 8080 dual required capabilities, loss/recovery, unknown profile, PL and conflicting modifier refusals");
    }
    private static void contracts() throws Exception {
        check(zg.class.getSuperclass() == com.tencent.mm.ui.tools.kd.class, "8080 helper superclass");
        check(zg.class.getDeclaredField("s").getType() == SparseArray.class
                        && zg.class.getDeclaredField("r").getType() == ug.class,
                "helper item and adapter fields");
        check(ug.class.getDeclaredField("d").getType() == zg.class
                        && wg.class.getDeclaredField("b").getType() == xg.class
                        && xg.class.getDeclaredField("c").getType() == int.class,
                "adapter/helper and wrapper/item/id fields");
        for (Method target : List.of(SHOW, CLICK)) {
            check(SharedPlusMenuTargets.accepts(target, ID), "quick_terminate admitted for exact 8080 modification");
            check(SharedPlusMenuTargets.accepts(target, SETTINGS) && SharedPlusMenuTargets.order(target, ID)
                    < SharedPlusMenuTargets.order(target, SETTINGS), "terminate outside settings for either install order");
            check(SharedPlusMenuTargets.accepts(target, ScriptPluginSettings.ID)
                    && SharedPlusMenuTargets.order(target, SETTINGS) < SharedPlusMenuTargets.order(target, ScriptPluginSettings.ID)
                    && !SharedPlusMenuTargets.accepts(target, "unreviewed"), "managed PL order and unrelated rejection");
        }
        for (Method target : List.of(RENDER, com.tencent.mm.ui.tools.kd.class.getDeclaredMethod("d", String.class),
                zg.class.getDeclaredMethod("onItemClick", View.class))) {
            for (String owner : List.of(ID, SETTINGS, ScriptPluginSettings.ID))
                check(!SharedPlusMenuTargets.accepts(target, owner), "render and overloads cannot enter shared modification");
        }
    }
    private static void menuBehavior() throws Exception {
        try (var session = new Session()) {
            session.enabled(true, false);
            check("ENABLED".equals(session.registry.states().get(ID)), "production registry admits 8080 manifest");
            check(DensityHooks.hooks.keySet().equals(Set.of(SHOW, CLICK, RENDER)), "two modification targets and render observation installed");

            var nativeItems = original();
            var menu = new zg(nativeItems);
            check(Boolean.TRUE.equals(mainCall(SHOW, menu, 0)) && menu.shows == 1, "show calls host once");
            check(nativeItems.size() == 2 && menu.s != nativeItems && menu.s.size() == 3,
                    "8080 menu copies aliased host items and appends one row");
            wg owned = menu.s.get(2);
            check(owned.b.a.equals("一键强停") && owned.b.b == android.R.drawable.ic_lock_power_off,
                    "new row uses expected item schema, title and icon");
            mainCall(SHOW, menu, 0);
            check(menu.s.size() == 3 && menu.s.get(2) == owned, "repeated show preserves row identity");

            mainCall(CLICK, menu, null, null, 0, 0L);
            check(menu.clicks == 1 && menu.lastId == 10 && Process.kills == 0,
                    "ordinary click reaches host exactly once");
            View row = (View) mainCall(RENDER, menu.r, 2, null, null);
            var icon = (android.widget.ImageView) row.findViewById(0x7f0a3896);
            check(icon != null && icon.getImageTintList().getDefaultColor() == -1
                            && icon.getDrawable().tint() == -1,
                    "successful render tints the owned icon at the 8080 view ID");
            check(row.findViewById(0x7f0a38f8) == null, "3180 icon ID is absent from the 8080 row");
            mainCall(CLICK, menu, null, row, 2, 0L);
            check(menu.dismisses == 1 && Process.kills == 1 && menu.clicks == 1,
                    "owned click dismisses and attempts kill without native private-ID dispatch");
            session.enabled(false, false);
            check(menu.s.size() == 2, "disable removes only the owned row");
            check(session.errors.size() == 1 && session.errors.get(0) instanceof SecurityException,
                    "expected process-kill failure is isolated");
        }
        System.out.println("PASS 8080 menu schema/show/click/render, exact owner admission and negative owners; production Registry/RuntimeServices with explicit host/Android/process doubles");
    }
    private static void checkAction(zg menu, int position, boolean settings) {
        var item = menu.s.get(position).b;
        check(item.a.equals(settings ? "Nice" : "一键强停") && item.b == (settings
                ? android.R.drawable.ic_menu_preferences : android.R.drawable.ic_lock_power_off), "correct action title/resource");
        int renders = menu.r.renders;
        View row = (View) mainCall(RENDER, menu.r, position, null, null);
        ImageView icon = row.findViewById(0x7f0a3896);
        check(menu.r.renders == renders + 1 && (icon.getDrawable() instanceof CircledNDrawable) == settings
                && icon.filter == -1 && icon.getDrawable().tint() == -1 && icon.getImageTintList().getDefaultColor() == -1,
                "single render of the right isolated white icon");
        int opens = SettingsEntry.opens, kills = Process.kills, dismisses = menu.dismisses, clicks = menu.clicks;
        mainCall(CLICK, menu, null, row, position, 0L);
        check(menu.clicks == clicks && menu.dismisses == dismisses + 1 && SettingsEntry.opens == opens + (settings ? 1 : 0)
                && Process.kills == kills + (settings ? 0 : 1), "only the selected private action dispatched once");
    }
    private static void settingsBehavior() throws Exception {
        try (var s = new Session()) {
            s.apply(HOST);
            s.active(false, true);
            var menu = new zg(original());
            SettingsEntry.available = false;
            mainCall(SHOW, menu, 0);
            check(menu.s.size() == 2 && menu.shows == 1, "unready bridge suppresses shortcut");
            SettingsEntry.available = true;
            mainCall(SHOW, menu, 0);
            check(menu.s.size() == 3 && menu.s.get(2).b.a.equals("Nice"), "default settings only");
            checkAction(menu, 2, true);
            var view = (View) mainCall(RENDER, menu.r, 2, null, null);
            SettingsEntry.available = false;
            mainCall(CLICK, menu, null, view, 2, 0L);
            check(s.errors.isEmpty() && SettingsEntry.opens == 1 && menu.clicks == 0, "closed bridge never routes a private ID");
            SettingsEntry.available = true;
            SettingsEntry.failLaunch = true;
            mainCall(CLICK, menu, null, view, 2, 0L);
            check(s.errors.size() == 1 && s.errors.get(0) instanceof android.content.ActivityNotFoundException,
                    "real launch failure type is preserved");
            SettingsEntry.failLaunch = false;
            menu.failDismiss = true;
            mainCall(CLICK, menu, null, view, 2, 0L);
            check(SettingsEntry.opens == 1 && Process.kills == 0 && menu.clicks == 0 && s.errors.size() == 1,
                    "failed dismiss never launches and errors remain bounded per generation");
            menu.failDismiss = false;
            int installed = DensityHooks.install;
            s.values.put(ConfigSchema.LOGGING_ENABLED.id(), true);
            s.apply(HOST);
            check(DensityHooks.install == installed, "unrelated configuration preserves active hooks");
            checkAction(menu, 2, true);
        }
        System.out.println("PASS 8080 shortcut alone, default-on, bridge readiness/recovery, launch and dismiss failures");
    }
    private static void coexistence() throws Exception {
        for (boolean terminateFirst : List.of(false, true)) for (boolean terminateClosesFirst : List.of(false, true)) {
            try (var s = new Session()) {
                s.enabled(false, false);
                for (int round = 0; round < 20; round++) {
                    var nativeItems = original();
                    var menu = new zg(nativeItems);
                    mainCall(SHOW, menu, 0);
                    check(menu.s == nativeItems && menu.shows == 1, "fully disabled menu is untouched");
                    s.enabled(terminateFirst, !terminateFirst);
                    s.active(terminateFirst, !terminateFirst);
                    int installed = DensityHooks.install;
                    s.enabled(true, true);
                    s.active(true, true);
                    mainCall(SHOW, menu, 0);
                    check(menu.s.size() == 4 && nativeItems.size() == 2 && menu.s.get(0) == nativeItems.get(0)
                            && menu.s.get(1) == nativeItems.get(1), "both rows appended in order to a native copy");
                    var power = menu.s.get(2);
                    var nice = menu.s.get(3);
                    var copy = new SparseArray<wg>();
                    for (int i = 0; i < 4; i++) copy.put(i, menu.s.get(i));
                    menu.s = copy;
                    mainCall(SHOW, menu, 0);
                    check(menu.s.size() == 4 && menu.s.get(2) == power && menu.s.get(3) == nice && menu.shows == 3,
                            "repeated show of a copied array retains both exact rows");
                    checkAction(menu, 3, true);
                    checkAction(menu, 2, false);
                    var nativeRow = (View) mainCall(RENDER, menu.r, 1, null, null);
                    mainCall(CLICK, menu, null, nativeRow, 1, 0L);
                    ImageView icon = nativeRow.findViewById(0x7f0a3896);
                    check(icon.getImageTintList() == null && ImageView.SHARED.tint == 0xff222222
                            && menu.lastId == 20 && menu.clicks == 1, "ordinary icon untouched, host click once");
                    s.enabled(!terminateClosesFirst, terminateClosesFirst);
                    s.active(!terminateClosesFirst, terminateClosesFirst);
                    check(DensityHooks.install == installed && menu.s.size() == 3 && menu.s.get(2) == (terminateClosesFirst ? nice : power),
                            "first close retains the other owner, exact row and hooks");
                    checkAction(menu, 2, terminateClosesFirst);
                    check(s.errors.size() == 1 && s.errors.get(0) instanceof SecurityException, "only expected process double denial");
                    s.errors.clear();
                    s.enabled(false, false);
                    check(menu.s.size() == 2 && menu.s.get(0) == nativeItems.get(0) && menu.s.get(1) == nativeItems.get(1)
                            && s.errors.isEmpty(), "last close leaves original rows and no errors");
                    s.released();
                }
            }
        }
        System.out.println("PASS 8080 80 cycles, both enable/close orders, default/disabled, icons and clicks after either close; handles 7/11/7/0");
    }
    private static void retiredView() throws Exception {
        for (boolean settingsFirst : List.of(false, true)) try (var s = new Session()) {
            s.enabled(!settingsFirst, settingsFirst);
            var menu = new zg(original());
            mainCall(SHOW, menu, 0);
            var old = (View) mainCall(RENDER, menu.r, 2, null, null);
            s.enabled(true, true);
            mainCall(SHOW, menu, 0);
            s.values.put(settingsFirst ? QuickSettingsSettings.ENABLED.id() : QuickTerminateSettings.ENABLED.id(), false);
            s.registry.apply(s.values, HOST);
            check(Handler.pending() == 1 && menu.s.size() == 4, "disabled row awaits main-thread removal");
            mainCall(CLICK, menu, null, old, 2, 0L);
            check(Process.kills == 0 && SettingsEntry.opens == 0 && menu.clicks == 0,
                    "retiring view cannot dispatch its private ID to native during cleanup");
            Handler.drain();
            s.apply(HOST);
            check(menu.s.size() == 3 && menu.s.get(2).b.a.equals(settingsFirst ? "一键强停" : "Nice"),
                    "surviving action moves to retired position");
            mainCall(CLICK, menu, null, old, 2, 0L);
            check(Process.kills == 0 && SettingsEntry.opens == 0 && menu.clicks == 0,
                    "retired view cannot trigger the surviving action");
            menu.r.reuseView = true;
            var current = (View) mainCall(RENDER, menu.r, 2, old, null);
            mainCall(CLICK, menu, null, current, 2, 0L);
            check(current == old && Process.kills == (settingsFirst ? 1 : 0) && SettingsEntry.opens == (settingsFirst ? 0 : 1)
                    && menu.clicks == 0, "same view rebound to survivor can still be selected");
            var ordinary = (View) mainCall(RENDER, menu.r, 0, current, null);
            mainCall(CLICK, menu, null, ordinary, 0, 0L);
            check(ordinary == old && menu.clicks == 1 && menu.lastId == 10, "same view rebound to ordinary row passes through");
        }
        System.out.println("PASS 8080 both retired views blocked pending cleanup and after compaction; same-view rebind to survivor/native");
    }
    private static void failures() throws Exception {
        for (boolean settings : List.of(false, true)) for (int step = 1; step <= 3; step++) try (var s = new Session()) {
            s.values.put(QuickTerminateSettings.ENABLED.id(), !settings);
            s.values.put(QuickSettingsSettings.ENABLED.id(), settings);
            DensityHooks.failAt = DensityHooks.install + step;
            try { s.registry.apply(s.values, HOST); }
            finally { DensityHooks.failAt = 0; }
            check(s.registry.states().get(settings ? SETTINGS : ID).equals("FAILED") && s.errors.size() == 1,
                    "each individual installation failure is visible");
            check(DensityHooks.hooks.isEmpty() && Handler.pending() == 1 && budget(s.services, "handles").used() == 1,
                    "partial installation rolls back, retaining only pending main cleanup");
            Handler.drain();
            s.enabled(false, false);
            s.released();
            s.enabled(!settings, settings);
            s.active(!settings, settings);
        }
        try (var s = new Session()) {
            s.enabled(true, true);
            var menu = new zg(original());
            mainCall(SHOW, menu, 0);
            for (Method target : List.of(SHOW, CLICK, RENDER)) {
                int before = DensityHooks.failedCalls;
                DensityHooks.failTarget = target;
                try {
                    if (target == SHOW) mainCall(target, menu, 0);
                    else if (target == CLICK) mainCall(target, menu, null, null, 0, 0L);
                    else mainCall(target, menu.r, 3, null, null);
                    throw new AssertionError("host exception suppressed");
                } catch (RuntimeException failure) {
                    check(failure == DensityHooks.HOST_FAILURE && DensityHooks.failedCalls == before + 1,
                            "host failure propagated once without a retry");
                } finally { DensityHooks.failTarget = null; }
            }
            check(s.errors.isEmpty() && Process.kills == 0 && SettingsEntry.opens == 0, "no action on host errors");
            menu.r.failing = true;
            s.values.put(QuickSettingsSettings.ENABLED.id(), false);
            s.registry.apply(s.values, HOST);
            Handler.drain();
            check(budget(s.services, "ownedHandles").used() == 2 && budget(s.services, "handles").used(SETTINGS) == 1,
                    "failed refresh retains only the retiring shortcut owner beside live termination");
            checkAction(menu, 2, false);
            s.values.put(QuickSettingsSettings.ENABLED.id(), true);
            s.registry.apply(s.values, HOST);
            check(s.registry.states().get(SETTINGS).equals("FAILED") && Handler.pending() == 1,
                    "new generation cannot bypass charged detach");
            menu.r.failing = false;
            Handler.drain();
            s.apply(HOST);
            mainCall(SHOW, menu, 0);
            s.active(true, true);
            checkAction(menu, 3, true);
            s.enabled(false, true);
            var view = (View) mainCall(RENDER, menu.r, 2, null, null);
            int opens = SettingsEntry.opens;
            DensityHooks.failUnhook = true;
            s.values.put(QuickSettingsSettings.ENABLED.id(), false);
            try { s.registry.apply(s.values, HOST); }
            finally { DensityHooks.failUnhook = false; }
            check(s.registry.states().get(SETTINGS).equals("FAILED") && budget(s.services, "handles").used() == 7,
                    "failed last unsubscribe retains all physical and per-owner charges until cleanup");
            mainCall(CLICK, menu, null, view, 2, 0L);
            check(menu.clicks == 0 && SettingsEntry.opens == opens, "retained native callback has no active action");
            Handler.drain();
            s.apply(HOST);
            s.released();
        }
        System.out.println("PASS 8080 six install failures, host errors, independent failed detach, blocked reopen and last unhook retry");
    }
    private static void capacity() throws Exception {
        try (var s = new Session()) {
            s.apply(HOST);
            boolean[] returned = {false};
            try {
                s.services.own(SETTINGS, () -> returned[0] = true);
                throw new AssertionError("second settings owner admitted");
            } catch (RejectedExecutionException expected) {
                check(returned[0], "unaccepted ownership was returned");
            }
            var nativeItems = original();
            for (int i = 2; i < 31; i++) nativeItems.put(i, new wg(new xg(100 + i, "host", "", i, 0)));
            var menu = new zg(nativeItems);
            mainCall(SHOW, menu, 0);
            check(nativeItems.size() == 31 && menu.s.size() == 32, "32nd item fits exactly");
            s.enabled(true, true);
            mainCall(SHOW, menu, 0);
            check(menu.s.size() == 32 && s.errors.size() == 1 && s.errors.get(0) instanceof RejectedExecutionException,
                    "33rd item rejected without disturbing the original owner");
            checkAction(menu, 31, true);
            s.enabled(true, false);
            mainCall(SHOW, menu, 0);
            checkAction(menu, 31, false);
            s.enabled(false, false);
            check(menu.s.size() == 31 && menu.s.get(30) == nativeItems.get(30), "native rows restored after capacity refusal");
            s.released();
        }
        System.out.println("PASS 8080 owned-handle rejection and return, 32/33-row capacity, recovery with other action intact");
    }
    public static void main(String[] args) throws Exception {
        contracts();
        admission();
        menuBehavior();
        settingsBehavior();
        coexistence();
        retiredView();
        failures();
        capacity();
        System.out.println("PASS 8080 quick settings and termination: " + checks + " assertions; no Android/ART/device acceptance");
    }
}
