package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.groupbar.GroupBarServices;
import com.nice.mm.runtime.host.monet.MonetUiTheme;
import java.lang.reflect.*;
import java.util.*;

/** Production installer and owner; Android/native/database bodies are explicitly JVM fixtures. */
public final class PinnedGroupInstallChecks {
    private static final boolean modern = Boolean.getBoolean("nice.pinned.modern");
    private static final HostProfile profile = modern ? HostProfile.V8080_3220 : HostProfile.V8078_3180;
    private static final FeatureEnvironment environment = HostCapabilityManifest.environment(profile);
    private static void check(boolean value) { if (!value) throw new AssertionError(); }
    private static void check(boolean value, String reason) { if (!value) throw new AssertionError(reason); }
    private static Object active() throws Exception {
        Field field = GroupBarServices.class.getDeclaredField("active"); field.setAccessible(true); return field.get(null);
    }
    private static void drain(FeatureRegistry registry) throws Exception {
        for (int count = 0; count < 40; count++) {
            Handler.drain(); registry.close();
            if (active() == null && RuntimeHookChecks.hooks.isEmpty()) return;
            Thread.sleep(2);
        }
        throw new AssertionError("Pending pinned-group resources " + registry.states());
    }
    private static void backdropChecks(Application application) throws Exception {
        android.os.Looper.fixtureMainThread = true;
        try {
        var first = new com.tencent.mm.plugin.taskbar.ui.TaskBarContainer(application);
        var type = Class.forName("com.tencent.mm.plugin.taskbar.ui.TaskBarContainer");
        Class<?> contract = Class.forName("com.nice.mm.runtime.host.groupbar.GroupBarBackdrop$Companion$Contract");
        var constructor = contract.getDeclaredConstructor(Class.class, boolean.class); constructor.setAccessible(true);
        Object binding = constructor.newInstance(type, modern);
        var method = contract.getDeclaredMethod("forTaskBar", Object.class); method.setAccessible(true);
        AutoCloseable a = (AutoCloseable) method.invoke(binding, first);
        AutoCloseable b = (AutoCloseable) method.invoke(binding, first);
        check(first.y.fixtureColor() == 0xffd8d8d8);
        first.y.setDrawColor(0xff123456);
        check(first.y.fixtureColor() == 0xff123456 && first.y.nativeWrites == 1,
                "hidden backdrop preserves original host writes");
        var setVisible = a.getClass().getDeclaredMethod("setVisible", boolean.class); setVisible.setAccessible(true);
        setVisible.invoke(a, true);
        check(first.y.fixtureColor() == 0x00123456 && first.y.nativeWrites == 2,
                "visible pinned owner removes only the native painter fill");
        first.y.setDrawColor(0xff345678);
        check(first.y.fixtureColor() == 0x00345678 && first.y.nativeWrites == 3,
                "native runtime repaint remains transparent and executes once");
        setVisible.invoke(b, true);
        setVisible.invoke(a, false);
        check(first.y.fixtureColor() == 0x00345678,
                "closing one of two visible owners does not restore beneath the other");
        setVisible.invoke(b, false);
        check(first.y.fixtureColor() == 0xff345678 && first.y.nativeWrites == 4,
                "last owner compare-restores latest native color");
        setVisible.invoke(a, true);
        first.y.setDrawColor(0xff778899);
        first.y.nativeSetDrawColor(0xffaabbcc);
        setVisible.invoke(a, false);
        check(first.y.fixtureColor() == 0xffaabbcc,
                "external host paint write is preserved by compare-before-restore");
        a.close(); b.close();
        } finally { android.os.Looper.fixtureMainThread = false; }
    }
    // Execute the real Session visibility/binding method, without constructing unrelated Android widgets.
    private static void sessionBackdropChecks(Application application) throws Exception {
        android.os.Looper.fixtureMainThread = true;
        try {
            Class<?> runtimeType = Class.forName("com.nice.mm.runtime.host.groupbar.GroupBarRuntime");
            Class<?> sessionType = Class.forName(runtimeType.getName() + "$Session");
            var unsafeField = sun.misc.Unsafe.class.getDeclaredField("theUnsafe"); unsafeField.setAccessible(true);
            var allocator = (sun.misc.Unsafe) unsafeField.get(null);
            Object session = allocator.allocateInstance(sessionType);
            var first = new com.tencent.mm.plugin.taskbar.ui.TaskBarContainer(application);
            Class<?> contract = Class.forName("com.nice.mm.runtime.host.groupbar.GroupBarBackdrop$Companion$Contract");
            var constructor = contract.getDeclaredConstructor(Class.class, boolean.class); constructor.setAccessible(true);
            Object binding = constructor.newInstance(first.getClass(), modern);
            var forTaskBar = contract.getDeclaredMethod("forTaskBar", Object.class); forTaskBar.setAccessible(true);
            AutoCloseable owner = (AutoCloseable) forTaskBar.invoke(binding, first);
            var backdrop = sessionType.getDeclaredField("backdrop"); backdrop.setAccessible(true); backdrop.set(session, owner);
            var sync = sessionType.getDeclaredMethod("syncBackdropVisible", boolean.class); sync.setAccessible(true);
            sync.invoke(session, true);
            check(first.y.fixtureColor() == 0x00d8d8d8, "actual Session activates existing background owner");
            int writes = first.y.nativeWrites;
            for (int i = 0; i < 120; i++) sync.invoke(session, true);
            check(first.y.nativeWrites == writes, "stable Session visibility causes no repeated native writes");
            sync.invoke(session, false);
            check(first.y.fixtureColor() == 0xffd8d8d8, "actual Session hides and restores background owner");
            var release = sessionType.getDeclaredMethod("releaseBackdrop"); release.setAccessible(true); release.invoke(session);
            check(backdrop.get(session) == null, "actual Session releases background lease");
        } finally { android.os.Looper.fixtureMainThread = false; }
    }
    private static void transitionBackdropPalette(Application application) throws Exception {
        MonetUiTheme.configure(application, Map.of("monet_color.enabled", true, "monet_color.source", "CUSTOM",
                "monet_color.seed", "#008877", "monet_color.mode", "LIGHT"));
        android.os.Looper.fixtureMainThread = true;
        try {
            var taskbar = new com.tencent.mm.plugin.taskbar.ui.TaskBarContainer(application);
            Class<?> contract = Class.forName("com.nice.mm.runtime.host.groupbar.GroupBarBackdrop$Companion$Contract");
            var constructor = contract.getDeclaredConstructor(Class.class, boolean.class); constructor.setAccessible(true);
            var forTaskBar = contract.getDeclaredMethod("forTaskBar", Object.class); forTaskBar.setAccessible(true);
            var binding = constructor.newInstance(taskbar.getClass(), modern);
            try (AutoCloseable owner = (AutoCloseable) forTaskBar.invoke(binding, taskbar)) {
                var visible = owner.getClass().getDeclaredMethod("setVisible", boolean.class); visible.setAccessible(true);
                var role = com.nice.mm.core.feature.MonetPalette.Role.BACKGROUND;
                int themed = MonetUiTheme.current(application).color(role, 0xffededed);
                check(themed != 0xffededed, "fixture enables native backdrop mapping");
                visible.invoke(owner, true);
                taskbar.y.setDrawColor(0xffededed);
                check(taskbar.y.fixtureColor() == 0x00ededed, "visible overlay still owns transparency");
                visible.invoke(owner, false);
                check(taskbar.y.fixtureColor() == themed, "hiding the group bar hands off to themed native painter");
                taskbar.y.setDrawColor(0x80111111);
                check(taskbar.y.fixtureColor() == ((themed & 0x00ffffff) | 0x80000000),
                        "transition writer preserves native animation alpha on the themed fill");
                visible.invoke(owner, true);
                taskbar.y.setDrawColor(0x00111111);
                visible.invoke(owner, false);
                check(taskbar.y.fixtureColor() == 0x00111111, "a genuinely transparent host update stays transparent");
                int writes = taskbar.y.nativeWrites;
                for (int i = 0; i < 120; i++) visible.invoke(owner, false);
                check(taskbar.y.nativeWrites == writes, "stable hidden state issues no native setter calls");
                taskbar.y.setDrawColor(0xff7a7396);
                check(taskbar.y.fixtureColor() == 0xff7a7396, "unverified special color is not remapped");
                taskbar.y.setDrawColor(0xffededed);
                MonetUiTheme.clear();
                visible.invoke(owner, false);
                check(taskbar.y.fixtureColor() == 0xffededed, "turning off Monet restores unchanged native backdrop");
            }
            check(taskbar.y.fixtureColor() == 0xffededed, "close leaves the native backdrop intact");
        } finally { android.os.Looper.fixtureMainThread = false; MonetUiTheme.clear(); }
    }

    public static void main(String[] args) throws Exception {
        FeatureDefinition definition = RuntimeHookChecks.definition("pinned_groups");
        for (int cycle = 0; cycle < 25; cycle++) {
            var errors = new ArrayList<Throwable>();
            var services = new RuntimeServices(RuntimeHookChecks.api(), errors::add);
            Field field = RuntimeServices.class.getDeclaredField("capabilities"); field.setAccessible(true);
            ((HostCapabilities) field.get(services)).register(HostDomains.DIRECTORY, HostDirectory::new);
            var registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
            registry.register(definition, context -> com.nice.mm.runtime.features.groupbar.PinnedGroupFeature.install(context, new Application()));
            var config = new HashMap<String,Object>(ConfigSchema.standard().defaults());
            registry.apply(config, environment); check(active() == null && RuntimeHookChecks.hooks.isEmpty());
            config.put(PinnedGroupSettings.ENABLED.id(), true);
            for (var cap : List.of(HostCapability.PINNED_GROUPS, HostCapability.DIRECTORY)) {
                var available = new HashSet<>(environment.capabilities());
                available.remove(cap);
                registry.apply(config, new FeatureEnvironment(profile, available));
                check(registry.states().get("pinned_groups").equals("UNSUPPORTED"));
                check(active() == null && RuntimeHookChecks.hooks.isEmpty());
            }
            registry.apply(config, environment);
            if (!errors.isEmpty()) throw new AssertionError("Installation failed", errors.get(0));
            check(registry.states().get("pinned_groups").equals("ENABLED"), registry.states().toString());
            String source = modern ? "cp5.e" : "jo5.e";
            check(RuntimeHookChecks.hooks.keySet().stream().filter(e -> e.getDeclaringClass().getName().equals(source)).count() == 2);
            backdropChecks(new Application());
            sessionBackdropChecks(new Application());
            transitionBackdropPalette(new Application());
            Object previous = active();
            check(previous != null && RuntimeHookChecks.hooks.size() > 20 && RuntimeHookChecks.hooks.size() < 60);
            int count = RuntimeHookChecks.hooks.size();
            config.put(PinnedGroupSettings.STYLE.id(), cycle % 2);
            config.put(PinnedGroupSettings.TRANSPARENCY.id(), cycle);
            registry.apply(config, environment); GroupBarServices.configure(config);
            check(active() == previous && RuntimeHookChecks.hooks.size() == count);
            config.put(PinnedGroupSettings.ENABLED.id(), false);
            registry.apply(config, cycle % 2 == 0 ? environment : HostCapabilityManifest.environment(HostProfile.UNKNOWN));
            drain(registry);
            Field targets = RuntimeServices.class.getDeclaredField("modifying"); targets.setAccessible(true);
            check(((RuntimeServices.ModificationTargets) targets.get(services)).size() == 0);
            services.close();
            check(errors.isEmpty());
        }
        var errors = new ArrayList<Throwable>();
        var services = new RuntimeServices(RuntimeHookChecks.api(), errors::add);
        Field field = RuntimeServices.class.getDeclaredField("capabilities"); field.setAccessible(true);
        ((HostCapabilities)field.get(services)).register(HostDomains.DIRECTORY, HostDirectory::new);
        var registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
        registry.register(definition, context -> com.nice.mm.runtime.features.groupbar.PinnedGroupFeature.install(context, new Application()));
        var config = new HashMap<String,Object>(ConfigSchema.standard().defaults()); config.put(PinnedGroupSettings.ENABLED.id(), true);
        RuntimeHookChecks.failInstall = true;
        try { registry.apply(config,environment); check(registry.states().get("pinned_groups").equals("FAILED")); }
        finally { RuntimeHookChecks.failInstall = false; }
        drain(registry); services.close();
        for (String stage : List.of("database", "account", "write")) {
            for (int round = 0; round < 20; round++) {
                var startupErrors = new ArrayList<Throwable>();
                var startupServices = new RuntimeServices(RuntimeHookChecks.api(), startupErrors::add);
                Field capability = RuntimeServices.class.getDeclaredField("capabilities"); capability.setAccessible(true);
                ((HostCapabilities)capability.get(startupServices)).register(HostDomains.DIRECTORY, HostDirectory::new);
                var startup = new FeatureRegistry(ConfigSchema.standard(), startupServices, "com.tencent.mm", startupErrors::add);
                startup.register(definition, context -> com.nice.mm.runtime.features.groupbar.PinnedGroupFeature.install(context, new Application()));
                HostDirectory.ready = !stage.equals("database"); HostDirectory.accountReady = !stage.equals("account"); HostDirectory.writeReady = !stage.equals("write");
                try {
                    startup.apply(config, environment);
                    check(startup.states().get("pinned_groups").equals("WAITING") && startup.waitingForHost());
                    check(active() == null && RuntimeHookChecks.hooks.isEmpty() && startupErrors.isEmpty());
                    HostDirectory.ready = true; HostDirectory.accountReady = true; HostDirectory.writeReady = true;
                    startup.apply(config, environment);
                    check(startup.states().get("pinned_groups").equals("ENABLED") && !startup.waitingForHost());
                    check(active() != null && !RuntimeHookChecks.hooks.isEmpty());
                } finally {
                    HostDirectory.ready = true; HostDirectory.accountReady = true; HostDirectory.writeReady = true;
                    drain(startup); startupServices.close();
                }
                check(startupErrors.isEmpty());
            }
        }
        System.out.println("PASS real pinned installer: 20 database-null, 20 empty-account and 20 missing-write cold waits; no owner/hook leaks; explicit ready retry installs normally");
        System.out.println("PASS production pinned-group installer: default off, 25 full enable/close cycles, live config keeps owner/targets, native-install failure rollback, no active owner or hooks after cleanup (explicit platform/host doubles)");
    }
}
