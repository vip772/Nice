package com.nice.mm.runtime;

import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;

import android.app.Activity;
import android.os.Handler;

import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.runtime.host.immersive.ImmersiveCall;
import com.nice.mm.runtime.host.immersive.ImmersiveHook;
import com.nice.mm.runtime.host.immersive.ImmersiveHooks;

import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.atomic.AtomicInteger;

/** Reproduces adapter self-conflict and queued main-thread work after generation shutdown. */
public final class HomeSideRepairChecks {
    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static FeatureDefinition definition() {
        return FeatureDefinitions.all().stream()
                .filter(d -> d.id().equals("four_page_immersive"))
                .findFirst()
                .orElseThrow();
    }

    static Object call(Object object, String prefix, Object... arguments) throws Exception {
        Method method =
                Arrays.stream(object.getClass().getDeclaredMethods())
                        .filter(
                                m ->
                                        m.getName().startsWith(prefix)
                                                && m.getParameterCount() == arguments.length)
                        .findFirst()
                        .orElseThrow();
        method.setAccessible(true);
        try {
            return method.invoke(object, arguments);
        } catch (InvocationTargetException e) {
            if (e.getCause() instanceof Exception x) throw x;
            throw new AssertionError(e.getCause());
        }
    }

    static Object invoke(Method method, Object receiver, Object... args) throws Exception {
        try {
            return QuickTerminateChecks.invoke(method, receiver, args);
        } catch (Exception e) {
            throw e;
        } catch (Throwable e) {
            throw new AssertionError(e);
        }
    }

    static void phases() throws Exception {
        Method method = SideOwnerChecks.Chat.class.getDeclaredMethod("value", int.class);
        for (boolean reverse : new boolean[] {false, true})
            for (int cycle = 0; cycle < 20; cycle++) {
                var errors = new ArrayList<Throwable>();
                try (var services = new RuntimeServices(api(), errors::add)) {
                    var registry =
                            new FeatureRegistry(
                                    ConfigSchema.standard(),
                                    services,
                                    "com.tencent.mm",
                                    errors::add);
                    var values = new HashMap<String, Object>(ConfigSchema.standard().defaults());
                    var trace = new ArrayList<String>();
                    var observations = new AtomicInteger();
                    registry.register(
                            definition(),
                            context -> {
                                var hooks = new ImmersiveHooks(context);
                                var handles = new ArrayList<AutoCloseable>();
                                var before =
                                        new ImmersiveHook() {
                                            @Override
                                            public void beforeHookedMethod(ImmersiveCall param) {
                                                trace.add("before");
                                                int value = (Integer) param.getArgs()[0];
                                                if (value == 7) param.setResult(70);
                                                else if (value >= 0) param.getArgs()[0] = value + 1;
                                            }

                                            @Override
                                            public void afterHookedMethod(ImmersiveCall param) {
                                                trace.add("restore");
                                            }
                                        };
                                kotlin.jvm.functions.Function1<ImmersiveCall, kotlin.Unit> after =
                                        param -> {
                                            observations.incrementAndGet();
                                            trace.add("after:" + param.getResult());
                                            return kotlin.Unit.INSTANCE;
                                        };
                                if (reverse) {
                                    handles.add(hooks.hook(method, before));
                                    handles.add(hooks.after(method, after));
                                } else {
                                    handles.add(hooks.after(method, after));
                                    handles.add(hooks.hook(method, before));
                                }
                                context.own(
                                        () -> {
                                            for (int i = handles.size() - 1; i >= 0; i--)
                                                handles.get(i).close();
                                        });
                            });
                    values.put("four_page_immersive.enable", true);
                    registry.apply(values, 3180);
                    check(
                            registry.states().get("four_page_immersive").equals("ENABLED"),
                            "Same-target before/after install " + errors);
                    check(nativeHooks.size() == 1, "One physical target after observer promotion");
                    var receiver = new SideOwnerChecks.Chat();
                    Object result = invoke(method, receiver, 2);
                    check(
                            result.equals(3) && receiver.calls == 1 && observations.get() == 1,
                            "Native once and observer result");
                    check(
                            trace.equals(List.of("before", "restore", "after:3")),
                            "Phase order " + trace);
                    trace.clear();
                    result = invoke(method, receiver, 7);
                    check(
                            result.equals(70) && receiver.calls == 1 && observations.get() == 2,
                            "Source short circuit preserved");
                    trace.clear();
                    try {
                        QuickTerminateChecks.invoke(method, receiver, -1);
                        throw new AssertionError("host error lost");
                    } catch (Throwable e) {
                        check(
                                e == SideOwnerChecks.Chat.FAILURE,
                                "Original host exception identity");
                    }
                    check(
                            trace.equals(List.of("before", "restore")),
                            "Restore on failure, no success notification");
                    registry.close();
                    check(
                            nativeHooks.isEmpty() && errors.isEmpty(),
                            "Phase resources released " + errors);
                }
            }
        System.out.println(
                "PASS real immersive adapter: observation→modification and reverse, source"
                    + " short-circuit/host-once/exception/restore semantics, 40 reopen cycles with"
                    + " no self-conflict");
    }

    static void failedInstallRollback() throws Exception {
        Method method = SideOwnerChecks.Chat.class.getDeclaredMethod("value", int.class);
        for (int offset : new int[] {1, 2}) {
            var errors = new ArrayList<Throwable>();
            try (var services = new RuntimeServices(api(), errors::add)) {
                var registry =
                        new FeatureRegistry(
                                ConfigSchema.standard(), services, "com.tencent.mm", errors::add);
                var values = new HashMap<String, Object>(ConfigSchema.standard().defaults());
                registry.register(
                        definition(),
                        context -> {
                            var adapter = new ImmersiveHooks(context);
                            context.own(adapter.after(method, param -> kotlin.Unit.INSTANCE));
                            context.own(adapter.hook(method, new ImmersiveHook() {}));
                        });
                values.put("four_page_immersive.enable", true);
                failAt = attempts + offset;
                try {
                    registry.apply(values, 3180);
                } finally {
                    failAt = -1;
                }
                check(
                        registry.states().get("four_page_immersive").equals("FAILED")
                                && nativeHooks.isEmpty(),
                        "Observer/install promotion failure rolls back");
                errors.clear();
                registry.apply(values, 3180);
                check(
                        registry.states().get("four_page_immersive").equals("ENABLED")
                                && nativeHooks.size() == 1,
                        "Recovery uses same settings, no toggle");
                registry.close();
                check(nativeHooks.isEmpty(), "No callback retained by aborted adapter");
            }
        }
        System.out.println(
                "PASS observer/native-promotion installation failures rollback all handles and"
                    + " recover without a setting toggle");
    }

    static void lateFrame() throws Exception {
        try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
            session.enable(true);
            Object owner = session.owner;
            Object runtime = field(owner, owner.getClass(), "runtime");
            Object worker = call(owner, "getWorker");
            Activity activity = new Activity();
            Method schedule =
                    runtime.getClass()
                            .getDeclaredMethod("scheduleRefresh", Activity.class, int.class);
            schedule.setAccessible(true);
            schedule.invoke(runtime, activity, 0);
            Method apply = runtime.getClass().getDeclaredMethod("applyForActivity", Activity.class);
            apply.setAccessible(true);
            session.values.put("four_page_immersive.enable", false);
            session.registry.apply(session.values, 3180);
            // Drain old decor queue and call the stale frame before deferred main cleanup finishes.
            apply.invoke(runtime, activity);
            AtomicInteger executed = new AtomicInteger();
            call(worker, "execute", (Runnable) executed::incrementAndGet);
            Handler.drain();
            session.enable(false);
            check(
                    executed.get() == 0,
                    "Closed worker rejects stale task without a main-thread exception");
            check(session.errors.isEmpty(), "No stale owner error " + session.errors);
        }
        System.out.println(
                "PASS late immersive decor frame and task after disable: generation guard before UI"
                    + " cleanup, no Owner unavailable main-thread crash");
    }

    static void lateSideLayout() throws Exception {
        try (var session = new SideOwnerChecks.Session("home_side_panel")) {
            session.enable(true);
            Object runtime = field(session.owner, session.owner.getClass(), "runtime");
            var activity = new com.tencent.mm.ui.LauncherUI();
            activity.application = session.app;
            activity.window.decor = new android.widget.FrameLayout(activity);
            Class<?> type =
                    Class.forName(
                            "com.nice.mm.runtime.host.sidepanel.HomeSidePanelRuntime$Session");
            Constructor<?> constructor =
                    Arrays.stream(type.getDeclaredConstructors())
                            .filter(c -> c.getParameterCount() == 2)
                            .findFirst()
                            .orElseThrow();
            constructor.setAccessible(true);
            Object ui = constructor.newInstance(runtime, activity);
            Field attached = type.getDeclaredField("attached");
            attached.setAccessible(true);
            attached.set(ui, true);
            var callback =
                    (android.view.ViewTreeObserver.OnGlobalLayoutListener)
                            field(ui, type, "layoutListener");
            session.values.put("home_side_panel.enable", false);
            session.registry.apply(session.values, 3180);
            callback.onGlobalLayout();
            Handler.drain();
            session.enable(false);
            callback.onGlobalLayout();
            session.enable(true);
            callback.onGlobalLayout();
            session.enable(false);
            check(
                    session.errors.isEmpty(),
                    "Old side callback neither crashes nor reads new generation " + session.errors);
        }
        System.out.println(
                "PASS actual side Session layout callback after disable/active-null/reopen: no"
                    + " global-owner lookup and no old-generation UI mutation");
    }

    static void shortcuts() throws Exception {
        try (var session = new SideOwnerChecks.Session("home_side_panel")) {
            session.enable(true);
            Activity activity = new Activity();
            activity.application = session.app;
            Class<?> routes =
                    Class.forName("com.nice.mm.runtime.host.sidepanel.HomeSidePanelPageLauncher");
            Object instance = routes.getField("INSTANCE").get(null);
            Method open =
                    Arrays.stream(routes.getMethods())
                            .filter(m -> m.getName().equals("openShortcut"))
                            .findFirst()
                            .orElseThrow();
            Class<?> choice =
                    Class.forName(
                            "com.nice.mm.runtime.host.sidepanel.HomeSidePanelSettings$Shortcut");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object settings = Enum.valueOf((Class) choice, "SETTINGS");
            @SuppressWarnings({"unchecked", "rawtypes"})
            Object service = Enum.valueOf((Class) choice, "SERVICE");
            check(
                    Boolean.TRUE.equals(open.invoke(instance, activity, settings, session.owner)),
                    "Settings shortcut opens");
            check(
                    android.content.Context.launched.className.equals(
                            "com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI"),
                    "Verified 3180 settings class");
            check(
                    Boolean.TRUE.equals(open.invoke(instance, activity, service, session.owner)),
                    "Service shortcut opens");
            check(
                    android.content.Context.launched.className.equals(
                            "com.tencent.mm.plugin.mall.ui.MallIndexUIv2"),
                    "Source service class retained");
            session.enable(false);
            int before = android.content.Context.launches;
            check(
                    Boolean.FALSE.equals(open.invoke(instance, activity, settings, session.owner))
                            && before == android.content.Context.launches,
                    "Closed shortcut cannot act for a new generation");
        }
        System.out.println(
                "PASS production settings/service shortcut routes and closed-owner rejection, no"
                    + " host UI automation");
    }

    static void selectedBackground() throws Exception {
        try (var session = new SideOwnerChecks.Session("four_page_immersive")) {
            session.values.put(
                    "four_page_immersive.wechat", "nice-media:" + "a".repeat(64) + ".png");
            // This exercises the production Hook installation branches; media I/O is deliberately
            // refused.
            session.enable(true);
            check(
                    session.registry.states().get("four_page_immersive").equals("ENABLED"),
                    "Selected-image installs production renderer " + session.errors);
            check(
                    nativeHooks.size() > 2,
                    "Selected background installs real renderer targets, not only fragment"
                        + " observers");
            session.enable(false);
        }
        System.out.println(
                "PASS selected-background production installation and cleanup; actual decoded"
                    + " pixels remain device-only");
    }

    public static void run() throws Exception {
        phases();
        failedInstallRollback();
        lateFrame();
        lateSideLayout();
        shortcuts();
        selectedBackground();
    }
}
