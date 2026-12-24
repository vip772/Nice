package fixture;

import android.app.Application;
import androidx.appcompat.app.AppCompatActivity;
import com.android.dx.stock.ProxyBuilder;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.ResourceScope;
import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.host.HostContactPage;
import com.nice.mm.runtime.host.HostGroupMembersPage;
import com.nice.mm.runtime.host.HostTransferAccounts;
import com.nice.mm.runtime.host.groupbar.GroupBarPicker;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.runtime.plugin.PluginManagement;
import com.nice.mm.runtime.plugin.PluginProtocol;
import com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI;
import com.tencent.mm.plugin.setting.ui.setting_new.settings.SettingAdditionHeaderSearch;
import com.tencent.mm.plugin.setting.ui.setting_new.settings.SettingGroupMain;
import com.tencent.mm.plugin.setting.ui.setting_new.settings.SettingGroupPersonalInfo;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Set;

/** Real entry/scope; interception, dex proxy and Android bodies are explicit doubles. */
public final class SettingsEntryLateChecks {
    private static int assertions;
    private static void check(boolean value, String reason) {
        assertions++;
        if (!value) throw new AssertionError(reason);
    }
    private static Method method(String name, Class<?>... args) throws Exception {
        return r94.i.class.getMethod(name, args);
    }
    private static Object invoke(InvocationHandler handler, Object item, String name) throws Throwable {
        return handler.invoke(item, method(name), null);
    }
    private static android.os.ResultReceiver root(android.content.Intent intent) {
        check("com.nice.mm".equals(intent.packageName) && "com.nice.mm.MainActivity".equals(intent.component), "Nice root");
        check(intent.flags == (android.content.Intent.FLAG_ACTIVITY_NEW_TASK | android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK)
                && !intent.extras.containsKey("com.nice.mm.ROUTE"), "root flags without subroute");
        check(intent.extras.get("com.nice.mm.HOST_SESSION") instanceof android.os.IBinder, "lifetime attached");
        return (android.os.ResultReceiver) intent.extras.get("com.nice.mm.CONNECT");
    }
    private static Object modern(InvocationHandler handler, Object item, String name) throws Throwable {
        return handler.invoke(item, fb4.f.class.getMethod(name), null);
    }
    private static void currentEntry(Application app, ClassLoader loader) throws Throwable {
        var full = HostCapabilityManifest.environment(HostProfile.V8080_3220);
        int groups = full.supports(HostCapability.PINNED_GROUPS) ? 1 : 0;
        int notifications = full.supports(HostCapability.CUSTOM_NOTIFICATION) ? 1 : 0;
        int plugins = full.supports(HostCapability.SCRIPT_PLUGINS) ? 1 : 0;
        check(full.supports(HostCapability.DEX) && full.supports(HostCapability.DIRECTORY)
                && full.supports(HostCapability.PAYMENT_AUTO_TRANSFER) && !full.supports(HostCapability.LEGACY_CONTRACTS),
                "modern picker prerequisites without blanket legacy");
        var errors = new ArrayList<Throwable>();
        var activity = new AppCompatActivity();
        var imports = MainSettingsUI.class.getDeclaredMethod("superImportUIComponents", HashSet.class);
        var position = SettingGroupPersonalInfo.class.getDeclaredMethod("R7");
        var factory = hb4.g.class.getDeclaredMethod("b", AppCompatActivity.class);
        var click = fb4.f.class.getMethod("g8", android.content.Context.class, android.view.View.class, int.class);
        for (int cycle = 0; cycle < 20; cycle++) {
            var scope = new ResourceScope(7, errors::add, true);
            int[] reconnect = {0};
            var owner = SettingsEntry.prepare(app, loader, full, scope, errors::add, reply -> reconnect[0]++);
            check(scope.size() == 2 + groups && HostContactPage.lastProfile == HostProfile.V8080_3220, "only current transports");
            check(SettingsEntry.openSettings(), "direct launch before native registration");
            var transport = root(app.last);
            transport.send(0, null);
            check(reconnect[0] == 1, "refresh without picker");
            int count = HostContactPage.requests;
            transport.send(20, new android.os.Bundle());
            check(HostContactPage.requests == count + 1, "ordinary directory available");
            int[] refused = {0};
            var request = new android.os.Bundle();
            request.values.put("scope", "custom_notification");
            request.values.put("reply", new android.os.ResultReceiver(null) {
                @Override protected void onReceiveResult(int code, android.os.Bundle data) {
                    check(code == 1 && data == null, "explicit unsupported reply");
                    refused[0]++;
                }
            });
            int accounts = HostTransferAccounts.requests;
            int pinned = GroupBarPicker.requests, members = HostGroupMembersPage.requests;
            int scripts = PluginManagement.requests;
            for (int code = 20; code <= 24; code++) transport.send(code, request);
            check(refused[0] == 4 - groups - 2 * notifications - plugins && HostContactPage.requests == count + 1 + notifications,
                    "only supported requests dispatched");
            check(PluginManagement.requests == scripts + plugins, "independent plugin transport");
            check(HostTransferAccounts.requests == accounts + 1 && HostTransferAccounts.lastProfile == full.profile(), "account picker profile");
            check(GroupBarPicker.requests == pinned + groups && HostGroupMembersPage.requests == members + notifications,
                    "notification and pinned groups use distinct transports");
            var api = new FakeApi();
            api.failUnhook = false;
            owner.installNativeItem(api, loader, scope, errors::add);
            check(scope.size() == 6 + groups && api.callbacks.size() == 4, "transports and four native leases");
            var classes = new HashSet<Class<?>>();
            for (int n = 0; n < 2; n++) api.fire(imports, new MainSettingsUI(), new Object[]{classes}, () -> {
                classes.add(SettingGroupMain.class); return null;
            });
            check(classes.equals(Set.of(SettingGroupMain.class, fb4.ProxyItem.class)), "page preserves native class and de-duplicates");
            var personal = new SettingGroupPersonalInfo();
            var place = (na4.u) api.fire(position, personal, new Object[0], personal::R7);
            check(place.a == SettingGroupMain.class && place.b == fb4.ProxyItem.class, "personal follows proxy");
            var item = new fb4.ProxyItem(activity);
            var handler = ProxyBuilder.getInvocationHandler(item);
            var slot = (na4.u) modern(handler, item, "R7");
            check(slot.a == place.a && slot.b == SettingAdditionHeaderSearch.class, "proxy follows search header");
            check("com.nice.mm.settings".equals(modern(handler, item, "Q7")) && "Nice".equals(modern(handler, item, "S7")), "current key/title");
            check(modern(handler, item, "U7") == place.a && modern(handler, item, "T7").equals(0), "parent and no resource lookup");
            check(modern(handler, item, "b8").equals(1) && modern(handler, item, "P7").equals(1), "level and kind");
            check(modern(handler, item, "M7").equals("other") && modern(handler, item, "N7").equals(true)
                    && modern(handler, item, "X7").equals(0) && modern(handler, item, "c8").equals("subtitle"), "old names preserved as native");
            int before = activity.launches;
            handler.invoke(item, click, new Object[]{activity, null, 0});
            check(activity.launches == before + 1 && root(activity.last) == transport, "native click shares the direct root bridge");
            var original = new HashMap<String,Object>();
            original.put("other", personal);
            var result = (HashMap<?,?>) api.fire(factory, new hb4.g(), new Object[]{activity}, () -> original);
            check(result.get("other") == personal && original.size() == 1
                    && result.get("com.nice.mm.settings") instanceof fb4.ProxyItem, "independent key index");
            int proceeds = api.proceeds;
            try {
                api.fire(imports, null, new Object[]{classes}, () -> {throw new IllegalStateException("native");});
                throw new AssertionError("missing native import error");
            } catch (IllegalStateException expected) {
                check("native".equals(expected.getMessage()) && api.proceeds == proceeds + 1, "host exception propagated once");
            }
            scope.close();
            transport.send(0, null);
            handler.invoke(item, click, new Object[]{activity, null, 0});
            check(activity.launches == before + 1 && reconnect[0] == 1 && modern(handler, item, "Q7") == null, "late callbacks inert");
            check(!SettingsEntry.openSettings() && scope.size() == 0 && api.callbacks.isEmpty(), "all resources released");
            pickersReleased();
        }
        check(errors.isEmpty(), "no unexpected current-entry errors");
    }
    private static void pickersReleased() {
        check(HostContactPage.active == 0 && HostGroupMembersPage.active == 0 && HostTransferAccounts.active == 0
                && GroupBarPicker.active == 0 && PluginManagement.active == 0, "all settings pickers released");
    }
    private static void independentPickers(Application app, ClassLoader loader) {
        for (var profile : java.util.List.of(HostProfile.V8078_3180, HostProfile.V8080_3220)) {
            for (int mask = 0; mask < 128; mask++) {
                var caps = java.util.EnumSet.of(HostCapability.SETTINGS_ENTRY);
                if ((mask & 1) != 0) caps.add(HostCapability.DIRECTORY);
                if ((mask & 2) != 0) caps.add(HostCapability.PAYMENT_AUTO_TRANSFER);
                if ((mask & 4) != 0) caps.add(HostCapability.PINNED_GROUPS);
                if ((mask & 8) != 0) caps.add(HostCapability.CUSTOM_NOTIFICATION);
                if ((mask & 16) != 0) caps.add(HostCapability.DEX);
                if ((mask & 32) != 0) caps.add(HostCapability.LEGACY_CONTRACTS);
                if ((mask & 64) != 0) caps.add(HostCapability.SCRIPT_PLUGINS);
                int directory = mask & 1, accounts = directory & (mask >> 1), pinned = directory & (mask >> 2);
                int notifications = directory & (mask >> 3) & (mask >> 4);
                int plugins = mask >> 6;
                int before = HostTransferAccounts.requests, contacts = HostContactPage.requests;
                int groups = GroupBarPicker.requests, members = HostGroupMembersPage.requests, scripts = PluginManagement.requests;
                var request = new android.os.Bundle();
                request.values.put("scope", "custom_notification");
                int[] refusals = {0};
                request.values.put("reply", new android.os.ResultReceiver(null) {
                    @Override protected void onReceiveResult(int code, android.os.Bundle data) {
                        check(code == 1 && data == null, "picker unavailable"); refusals[0]++;
                    }
                });
                android.os.ResultReceiver transport;
                var deletes = new ArrayList<android.os.ResultReceiver>();
                try (var scope = new ResourceScope(1 + directory + pinned, failure -> {throw new AssertionError(failure);}, true)) {
                    SettingsEntry.prepare(app, loader, new FeatureEnvironment(profile, caps), scope,
                            failure -> {throw new AssertionError(failure);}, deletes::add);
                    check(SettingsEntry.openSettings(), "picker-independent root");
                    transport = root(app.last);
                    check(scope.size() == 1 + directory + pinned && HostContactPage.active == directory
                            && HostTransferAccounts.active == accounts && GroupBarPicker.active == pinned
                            && HostGroupMembersPage.active == notifications && PluginManagement.active == plugins, "no unused picker");
                    transport.send(20, new android.os.Bundle());
                    for (int code = 20; code <= 24; code++) transport.send(code, request);
                    check(HostContactPage.requests == contacts + directory + notifications
                            && (directory == 0 || HostContactPage.lastProfile == profile), "ordinary directory independent of notifications");
                    check(HostTransferAccounts.requests == before + accounts && (accounts == 0 || HostTransferAccounts.lastProfile == profile),
                            "directory and transfer capability both required");
                    check(GroupBarPicker.requests == groups + pinned && (pinned == 0 || GroupBarPicker.lastProfile == profile), "pinned capability");
                    check(HostGroupMembersPage.requests == members + notifications && (notifications == 0 || HostGroupMembersPage.lastProfile == profile),
                            "notification scope and member pages require both directory and dex");
                    check(PluginManagement.requests == scripts + plugins && refusals[0] == 5 - accounts - pinned - 2 * notifications - plugins,
                            "no legacy fallback across capabilities or builds");
                    request.values.put("action", PluginProtocol.DELETE);
                    transport.send(22, request);
                    check(deletes.size() == plugins, "only supported plugin delete asks for reconnect");
                }
                int rejected = refusals[0];
                for (int code = 20; code <= 24; code++) transport.send(code, request);
                deletes.forEach(callback -> callback.send(0, null));
                check(PluginManagement.requests == scripts + plugins && refusals[0] == rejected
                        && HostTransferAccounts.requests == before + accounts && GroupBarPicker.requests == groups + pinned
                        && HostContactPage.requests == contacts + directory + notifications
                        && HostGroupMembersPage.requests == members + notifications, "all late picker requests isolated");
                pickersReleased();
            }
        }
    }
    private static void retryAfterCompleteNativeRollback(Application app, ClassLoader loader) throws Throwable {
        var full = HostCapabilityManifest.environment(HostProfile.V8078_3180);
        var errors = new ArrayList<Throwable>();
        try (var scope = new ResourceScope(7, errors::add, true)) {
            var owner = SettingsEntry.prepare(app, loader, full, scope, errors::add, ignored -> {});
            var api = new FakeApi();
            api.failUnhook = false;
            api.failAt = 2;
            try {
                owner.installNativeItem(api, loader, scope, errors::add);
                throw new AssertionError("first native generation should fail");
            } catch (IllegalStateException expected) {
                check("fixture install failure".equals(expected.getMessage()), "preserve first native failure");
            }
            check(owner.isBridgeReady() && owner.canRetryNativeInstall() && !owner.isNativeReady()
                    && api.callbacks.isEmpty(), "complete rollback keeps direct bridge and permits bounded retry");
            api.failAt = 0;
            owner.installNativeItem(api, loader, scope, errors::add);
            int attempts = api.attempts;
            owner.installNativeItem(api, loader, scope, errors::add);
            check(owner.isNativeReady() && api.callbacks.size() == 4 && api.attempts == attempts,
                    "recovery installs one complete native generation and never duplicates it");
            check(errors.isEmpty(), "complete rollback has no cleanup errors");
        }
    }
    private static void refusalAndRollback(Application app, ClassLoader loader) throws Throwable {
        for (var profile : HostProfile.values()) {
            var full = HostCapabilityManifest.environment(profile);
            var caps = new HashSet<>(full.capabilities());
            caps.remove(HostCapability.SETTINGS_ENTRY);
            if (profile == HostProfile.UNKNOWN) caps.addAll(Set.of(HostCapability.values()));
            var errors = new ArrayList<Throwable>();
            try (var scope = new ResourceScope(7, errors::add, true)) {
                try {
                    SettingsEntry.prepare(app, loader, new FeatureEnvironment(profile, caps), scope, errors::add, ignored -> {});
                    throw new AssertionError("entry accepted without capability");
                } catch (UnsupportedOperationException expected) {
                    check(scope.size() == 0 && !SettingsEntry.isReady(), "no entry for unsupported build/capability");
                }
            }
            if (profile == HostProfile.UNKNOWN) continue;
            int base = full.supports(HostCapability.PINNED_GROUPS) ? 3 : 2;
            for (int fail = 0; fail <= 5; fail++) {
                var scope = new ResourceScope(fail == 0 ? base + 3 : base + 4, errors::add, true);
                var owner = SettingsEntry.prepare(app, loader, full, scope, errors::add, ignored -> {});
                var api = new FakeApi();
                api.failAt = Math.min(fail, 4);
                api.failUnhook = fail == 5;
                try {
                    owner.installNativeItem(api, loader, scope, errors::add);
                    throw new AssertionError("installation should fail");
                } catch (java.util.concurrent.RejectedExecutionException expected) {
                    check(fail == 0 && api.attempts == 3, "over capacity refused before fourth native acquisition");
                } catch (IllegalStateException expected) {
                    check(fail != 0 && "fixture install failure".equals(expected.getMessage()), "original install failure");
                }
                int debt = fail == 5 ? 3 : 0;
                check(scope.size() == base + debt && api.callbacks.size() == debt && errors.size() == debt, "only failed unhooks retained");
                check(SettingsEntry.openSettings(), "failure isolated from direct launch");
                if (debt != 0) {
                    var classes = new HashSet<Class<?>>();
                    api.fire(MainSettingsUI.class.getMethod("superImportUIComponents", HashSet.class), null, new Object[]{classes}, () -> null);
                    check(classes.isEmpty(), "partially installed callback cannot publish a proxy");
                }
                api.failUnhook = false;
                scope.close();
                check(scope.size() == 0 && api.callbacks.isEmpty() && !SettingsEntry.isReady(), "rollback debt released on retirement");
                pickersReleased();
            }
            var family = new FeatureEnvironment(profile, Set.of(), full.capabilities());
            var api = new FakeApi();
            api.failUnhook = false;
            try (var scope = new ResourceScope(7, errors::add, true)) {
                var owner = SettingsEntry.prepare(app, loader, family, scope, errors::add, ignored -> {});
                owner.installNativeItem(api, loader, scope, errors::add);
                check(owner.isNativeReady() && api.callbacks.size() == 4 && SettingsEntry.openSettings(),
                        "family evidence still resolves native settings and bridge");
            }
            check(api.callbacks.isEmpty() && !SettingsEntry.isReady(), "family owner released");
            var rootOnly = new FeatureEnvironment(profile, Set.of(HostCapability.SETTINGS_ENTRY));
            try (var scope = new ResourceScope(1, errors::add, true)) {
                SettingsEntry.prepare(app, loader, rootOnly, scope, errors::add, ignored -> {});
                check(SettingsEntry.openSettings() && scope.size() == 1, "root independent of directory and legacy services");
            }
        }
    }
    public static void main(String[] args) throws Throwable {
        Application app = new Application();
        AppCompatActivity activity = new AppCompatActivity();
        ClassLoader loader = SettingsEntryLateChecks.class.getClassLoader();
        ArrayList<Throwable> errors = new ArrayList<>();
        var environment = HostCapabilityManifest.environment(HostProfile.V8078_3180);
        ResourceScope scope = new ResourceScope(7, errors::add, true);
        SettingsEntry owner = SettingsEntry.prepare(app, loader, environment, scope, errors::add, reply -> { });
        FakeApi api = new FakeApi();
        owner.installNativeItem(api, loader, scope, errors::add);
        check(SettingsEntry.isReady(), "prepared bridge ready");
        check(scope.size() == 7 && api.callbacks.size() == 4, "owner/transports and exact four hooks owned");
        ja4.ProxyItem item = new ja4.ProxyItem(activity);
        InvocationHandler handler = ProxyBuilder.getInvocationHandler(item);
        check(handler != null && ProxyBuilder.setters == 1, "live constructor attaches handler");
        check("com.nice.mm.settings".equals(invoke(handler, item, "M7")), "live key");
        check("Nice".equals(invoke(handler, item, "O7")), "live title");
        check(Integer.valueOf(1).equals(invoke(handler, item, "L7")), "live enabled contract");
        check(Integer.valueOf(1).equals(invoke(handler, item, "X7")), "live visibility contract");
        check(Integer.valueOf(0).equals(invoke(handler, item, "P7")), "live no fake title resource");
        int locations = r94.u.constructions;
        check(invoke(handler, item, "N7") instanceof r94.u && r94.u.constructions == locations + 1, "live placement created");
        check(invoke(handler, item, "Q7") == com.tencent.mm.plugin.setting.ui.setting_new.settings.SettingGroupMain.class, "live group");
        handler.invoke(item, method("c8", android.content.Context.class, android.view.View.class, int.class),
                new Object[]{activity, null, 0});
        check(activity.launches == 1 && r94.i.nativeClicks == 0, "live click launches Nice only");
        check(root(activity.last) != null && HostContactPage.lastProfile == HostProfile.V8078_3180, "legacy launch and directory profile");
        Method factory = la4.g.class.getMethod("b", AppCompatActivity.class);
        HashMap<String,Object> original = new HashMap<>();
        original.put("native", new Object());
        Object live = api.fire(factory, new la4.g(), new Object[]{activity}, () -> original);
        check(live != original && ((HashMap<?,?>)live).containsKey("com.nice.mm.settings")
                && !original.containsKey("com.nice.mm.settings"), "live factory copies index");

        scope.close();
        check(!SettingsEntry.isReady(), "scope closes bridge despite unhook failure");
        check(scope.size() == 4 && api.callbacks.size() == 4 && errors.size() == 4,
                "failed hooks remain owned and reported");
        int setters = ProxyBuilder.setters, proceeds = api.proceeds;
        ja4.ProxyItem late = new ja4.ProxyItem(activity);
        check(api.proceeds == proceeds + 1, "retained constructor proceeds exactly once");
        check(ProxyBuilder.setters == setters && ProxyBuilder.getInvocationHandler(late) == null,
                "closed constructor does not attach old handler");
        Object sentinel = new Object();
        Object constructorResult = api.fire(ja4.ProxyItem.class.getConstructor(AppCompatActivity.class), late,
                new Object[0], () -> sentinel);
        check(constructorResult == sentinel && ProxyBuilder.setters == setters, "constructor return preserved");
        // Poison the old location: late abstract N7 must never dereference or construct it.
        var location = SettingsEntry.class.getDeclaredField("location");
        location.setAccessible(true);
        location.set(owner, null);
        locations = r94.u.constructions;
        check(invoke(handler, item, "N7") == null && r94.u.constructions == locations, "closed abstract placement never uses old metadata");
        check(invoke(handler, item, "M7") == null, "closed abstract key neutral");
        check(Integer.valueOf(0).equals(invoke(handler, item, "L7")), "closed abstract enabled neutral");
        check(Integer.valueOf(0).equals(invoke(handler, item, "X7")), "closed abstract visibility neutral");
        check("native-title".equals(invoke(handler, item, "O7")), "closed concrete title calls native super");
        check(invoke(handler, item, "Q7") == r94.i.class, "closed concrete group calls native super");
        int clicks = r94.i.nativeClicks, launches = activity.launches;
        handler.invoke(item, method("c8", android.content.Context.class, android.view.View.class, int.class),
                new Object[]{activity, null, 0});
        check(r94.i.nativeClicks == clicks + 1 && activity.launches == launches, "closed concrete click native only");
        check(Boolean.FALSE.equals(invoke(handler, item, "bool")), "closed abstract boolean boxed false");
        check(Byte.valueOf((byte)0).equals(invoke(handler, item, "octet")), "closed abstract byte boxed zero");
        check(Short.valueOf((short)0).equals(invoke(handler, item, "small")), "closed abstract short boxed zero");
        check(Character.valueOf('\0').equals(invoke(handler, item, "character")), "closed abstract char boxed zero");
        check(Long.valueOf(0).equals(invoke(handler, item, "large")), "closed abstract long boxed zero");
        check(Float.valueOf(0).equals(invoke(handler, item, "single")), "closed abstract float boxed zero");
        check(Double.valueOf(0).equals(invoke(handler, item, "decimal")), "closed abstract double boxed zero");
        check(invoke(handler, item, "nothing") == null, "closed abstract void neutral");
        check("arg".equals(handler.invoke(item, method("echo", String.class), new Object[]{"arg"})), "native args preserved");
        try {
            invoke(handler, item, "fail");
            throw new AssertionError("native failure swallowed");
        } catch (IllegalStateException expected) {
            check("native-failure".equals(expected.getMessage()), "native super failure preserved");
        }
        HashSet<Class<?>> classes = new HashSet<>();
        Method imports = com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI.class
                .getMethod("superImportUIComponents", HashSet.class);
        api.fire(imports, null, new Object[]{classes}, () -> null);
        check(classes.isEmpty(), "closed retained import does not add proxy");
        Object after = api.fire(factory, null, new Object[]{activity}, () -> original);
        check(after == original && ProxyBuilder.setters == setters, "closed retained factory returns native index");
        api.failUnhook = false;
        scope.close();
        check(scope.size() == 0 && api.callbacks.isEmpty() && api.unhookAttempts == 8, "retry releases failed hooks exactly");

        // Close while constructor proceeds: both constructor wrapper and factory must recheck.
        ResourceScope racedScope = new ResourceScope(8, errors::add, true);
        SettingsEntry racedOwner = SettingsEntry.prepare(app, loader, environment, racedScope, errors::add, reply -> { });
        FakeApi racedApi = new FakeApi();
        racedOwner.installNativeItem(racedApi, loader, racedScope, errors::add);
        ja4.ProxyItem reopened = new ja4.ProxyItem(activity);
        InvocationHandler reopenedHandler = ProxyBuilder.getInvocationHandler(reopened);
        check(SettingsEntry.isReady() && "Nice".equals(invoke(reopenedHandler, reopened, "O7")), "new owner activates fresh handler");
        check(invoke(handler, item, "M7") == null, "old handler stays inactive after reopen");
        owner.close();
        check(SettingsEntry.isReady(), "closing old owner again preserves fresh bridge");
        racedApi.duringConstruction = racedOwner::close;
        setters = ProxyBuilder.setters;
        Object raced = racedApi.fire(factory, null, new Object[]{activity}, () -> original);
        check(raced == original && ProxyBuilder.setters == setters, "close during constructor prevents both setters and factory insertion");
        check(!SettingsEntry.isReady(), "raced owner remains inactive");
        racedApi.failUnhook = false;
        racedScope.close();
        check(racedScope.size() == 0 && racedApi.callbacks.isEmpty(), "raced scope releases all owned resources");
        check(errors.size() == 4, "late callbacks introduced no new reported failure");
        currentEntry(app, loader);
        independentPickers(app, loader);
        refusalAndRollback(app, loader);
        retryAfterCompleteNativeRollback(app, loader);
        System.out.println("PASS " + assertions + " settings-entry checks: 8078/8080, placement and root launch, 20 reopen cycles, capability refusal, 4 installation failures per profile, capacity and rollback, failed unhook retry, concrete super, abstract neutral, constructor-close race; Android/dex/interception doubles");
    }
}
