package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import androidx.viewpager.widget.ViewPager;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.homebar.HomeBarRenderResources;
import com.tencent.mm.ui.FrostedContentView;
import com.tencent.mm.ui.LauncherUIBottomTabView;
import com.tencent.mm.ui.MainTabUI;
import com.tencent.mm.ui.PagerTrace;
import com.tencent.mm.ui.LauncherUI;
import io.github.libxposed.api.XposedInterface;
import java.lang.reflect.Executable;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

/** Production owner lifecycle/page restoration against explicit 3180 and Android JVM bodies. */
public final class HomeBarRuntimeChecks {
    private static final String OWNER = FloatingHomeBarSettings.ID;
    private static final Map<Executable, XposedInterface.Hooker> HOOKS = new HashMap<>();

    @FunctionalInterface private interface ThrowingAction { void run() throws Throwable; }

    private static void check(boolean value, String message) {
        if (!value) throw new AssertionError(message);
    }

    private static Object proxy(Class<?> type, InvocationHandler handler) {
        return Proxy.newProxyInstance(type.getClassLoader(), new Class<?>[] {type}, handler);
    }

    private static XposedInterface api() {
        return (XposedInterface) proxy(XposedInterface.class, (self, method, arguments) -> {
            if (!method.getName().equals("hook")) throw new AssertionError("Unexpected API call: " + method);
            Executable target = (Executable) arguments[0];
            return proxy(XposedInterface.HookBuilder.class, (builder, operation, values) -> {
                if (!operation.getName().equals("intercept")) return builder;
                check(HOOKS.putIfAbsent(target, (XposedInterface.Hooker) values[0]) == null,
                        "One production native hook per executable");
                return proxy(XposedInterface.HookHandle.class, (handle, action, ignored) -> {
                    if (action.getName().equals("unhook")) HOOKS.remove(target);
                    return action.getName().equals("getExecutable") ? target : null;
                });
            });
        });
    }

    private static void installDispatcher() {
        PagerTrace.dispatcher = (target, receiver, arguments, host) -> {
            XposedInterface.Hooker hooker = HOOKS.get(target);
            if (hooker == null) return host.run(arguments);
            List<Object> chainArguments = new ArrayList<>(Arrays.asList(arguments));
            int[] hostCalls = {0};
            XposedInterface.Chain chain = (XposedInterface.Chain) proxy(XposedInterface.Chain.class,
                    (self, method, values) -> switch (method.getName()) {
                        case "getThisObject" -> receiver;
                        case "getExecutable" -> target;
                        case "getArgs" -> chainArguments;
                        case "proceed" -> {
                            check(++hostCalls[0] == 1, "One intercepted native call proceeds at most once");
                            Object[] next = values == null || values.length == 0
                                    ? arguments : (Object[]) values[0];
                            yield host.run(next);
                        }
                        case "proceedWith" -> {
                            check(++hostCalls[0] == 1, "One intercepted native call proceeds at most once");
                            yield host.run((Object[]) values[1]);
                        }
                        default -> throw new AssertionError("Unexpected chain call: " + method);
                    });
            return hooker.intercept(chain);
        };
    }

    private static Object invokeNative(Method method, Object receiver, Object[] arguments) throws Throwable {
        return PagerTrace.invoke(method, receiver, arguments, next -> invokeReflect(method, receiver, next));
    }

    private static Object invokeReflect(Method method, Object receiver, Object[] arguments) throws Throwable {
        try { return method.invoke(receiver, arguments); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }

    private static Object field(Object receiver, String name) throws Exception {
        var field = receiver.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(receiver);
    }

    private static long used(RuntimeServices services, String resource, String owner) throws Exception {
        var budget = (ResourceBudget) field(services, resource);
        return budget.used(owner);
    }

    private static void registerCapabilities(RuntimeServices services, Application application) throws Exception {
        HostCapabilities capabilities = (HostCapabilities) field(services, "capabilities");
        HostIdentity identity = new HostIdentity("com.tencent.mm", "com.tencent.mm", 3180L, 0L,
                application.getClassLoader(), List.of(new HostIdentity.Source("fixture", 0L, 0L)));
        capabilities.register(HostDomains.DEX, () -> new DexLocator(identity,
                source -> new DexLocator.Backend() {
                    public List<String> methods(com.nice.mm.core.host.DexQuery query) { return List.of(); }
                    public void close() { }
                }, HostEnvironment::requireWorker, 8));
        capabilities.register(HostDomains.HOME_BAR_RENDER, () -> new HomeBarRenderResources(
                (ResourceBudget) field(services, "cacheBytes"),
                (ResourceBudget) field(services, "cacheEntries")));
    }

    private static final class Fixture implements AutoCloseable {
        final Application application = new Application();
        final List<Throwable> errors = new ArrayList<>();
        final RuntimeServices services = new RuntimeServices(api(), errors::add);
        final ConfigSchema schema = ConfigSchema.standard();
        final FeatureRegistry registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
        final Map<String, Object> configuration = new HashMap<>(schema.defaults());

        Fixture() throws Exception {
            services.setRecovery(() -> { });
            registerCapabilities(services, application);
            var definition = FeatureDefinitions.all().stream()
                    .filter(item -> item.id().equals(OWNER)).findFirst().orElseThrow();
            registry.register(definition,
                    context -> com.nice.mm.runtime.features.floating.FloatingHomeBarFeature.install(context, application));
        }

        Object immersiveRuntime;

        void registerImmersiveChrome() {
            var definition = FeatureDefinitions.all().stream()
                    .filter(item -> item.id().equals("four_page_immersive")).findFirst().orElseThrow();
            registry.register(definition, context -> {
                // Exercise the production native-chrome component without unrelated image/host hooks.
                // Full immersive installation is covered by check_immersive_first_chat.py.
                var constructor = com.nice.mm.runtime.host.immersive.ImmersiveServices.class
                        .getDeclaredConstructor(com.nice.mm.core.feature.FeatureContext.class, Application.class);
                constructor.setAccessible(true);
                var component = (com.nice.mm.runtime.host.immersive.ImmersiveServices)
                        constructor.newInstance(context, application);
                context.own(component);
                Class<?> type = Class.forName("com.nice.mm.runtime.host.immersive.BackgroundBeautyRuntime");
                var runtimeConstructor = type.getDeclaredConstructor(component.getClass());
                runtimeConstructor.setAccessible(true);
                immersiveRuntime = runtimeConstructor.newInstance(component);
                var member = component.getClass().getDeclaredField("runtime");
                member.setAccessible(true);
                member.set(component, immersiveRuntime);
                // The full start/updateBackgroundHooks path enables this gate before tab events.
                // Supply that component precondition here; full startup is tested separately.
                var rendering = type.getDeclaredField("backgroundRenderingEnabled");
                rendering.setAccessible(true);
                rendering.setBoolean(immersiveRuntime, true);
                Method tabs = type.getDeclaredMethod("installTabHooks");
                tabs.setAccessible(true);
                check(Boolean.TRUE.equals(tabs.invoke(immersiveRuntime)),
                        "Actual immersive tab callbacks install against the shared native targets");
            });
        }

        void enableOnWorker() throws Throwable {
            configuration.put(FloatingHomeBarSettings.ENABLED.id(), true);
            applyOnWorker();
            check("ENABLED".equals(registry.states().get(OWNER)),
                    "Production feature installs on worker: " + registry.states() + " errors=" + errors);
        }

        void applyOnWorker() throws Throwable {
            AtomicReference<Throwable> failure = new AtomicReference<>();
            Thread worker = new Thread(() -> {
                try {
                    registry.apply(configuration, 3180L);
                    com.nice.mm.runtime.host.homebar.HomeBarOwner.configure(configuration);
                }
                catch (Throwable problem) { failure.set(problem); }
            }, "home-bar-fixture-worker");
            worker.start();
            worker.join();
            if (failure.get() != null) throw failure.get();
        }

        void disableOnMain() throws Throwable {
            configuration.put(FloatingHomeBarSettings.ENABLED.id(), false);
            onMain(() -> registry.apply(configuration, 3180L));
        }

        void retryDisableOnMain() throws Throwable {
            onMain(() -> registry.apply(configuration, 3180L));
        }

        @Override public void close() {
            try { onMain(registry::close); }
            catch (Throwable failure) { throw new AssertionError(failure); }
            services.close();
        }
    }

    private static void onMain(ThrowingAction action) throws Throwable {
        AtomicReference<Throwable> failure = new AtomicReference<>();
        Looper.onMain(() -> {
            try { action.run(); }
            catch (Throwable problem) { failure.set(problem); }
        });
        if (failure.get() != null) throw failure.get();
    }

    private static MainTabUI createHome(Fixture fixture) throws Throwable {
        LauncherUI activity = new LauncherUI();
        MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
        Method create = MainTabUI.class.getDeclaredMethod("d");
        onMain(() -> invokeNative(create, mainTab, new Object[0]));
        Handler.drain();
        return mainTab;
    }

    private static ViewPager pager(MainTabUI mainTab) throws Exception {
        return (ViewPager) field(mainTab, "mViewPager");
    }

    private static LauncherUIBottomTabView bottom(MainTabUI mainTab) throws Exception {
        ViewGroup content = (ViewGroup) pager(mainTab).getParent();
        LauncherUIBottomTabView result = null;
        for (int index = 0; index < content.getChildCount(); index++) {
            var child = content.getChildAt(index);
            if (child instanceof LauncherUIBottomTabView candidate) {
                check(result == null, "Exactly one native bottom bar");
                result = candidate;
            }
        }
        return result;
    }

    private static com.nice.mm.host.homebar.ComposeHomeBar.Renderer renderer() {
        List<com.nice.mm.host.homebar.ComposeHomeBar.Renderer> created =
                com.nice.mm.host.homebar.ComposeHomeBar.created;
        return created.get(created.size() - 1);
    }

    private static void assertZero(Fixture fixture) throws Exception {
        check(HOOKS.isEmpty(), "All physical hooks retired");
        for (String name : List.of("handles", "ownedHandles", "capabilityLeases", "cacheBytes", "cacheEntries"))
            check(used(fixture.services, name, OWNER) == 0L, "Zero " + name + " charge after cleanup");
        check(fixture.application.lifecycleSnapshot().isEmpty(), "Activity lifecycle callback unregistered");
    }

    private static void mappedPagesAndRetry() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.configuration.put(FloatingHomeBarSettings.TAB_ORDER.id(), "3,1,0,2");
            fixture.configuration.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "3,0");
            fixture.enableOnWorker();

            final MainTabUI[] mainTabRef = new MainTabUI[1];
            final FrostedContentView[] frostRef = new FrostedContentView[1];
            onMain(() -> {
                LauncherUI activity = new LauncherUI();
                MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
                ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
                FrostedContentView frost = new FrostedContentView(activity);
                frost.nativeState(true, 4, 11, 12, 13);
                decor.addView(frost);
                Method create = MainTabUI.class.getDeclaredMethod("d");
                invokeNative(create, mainTab, new Object[0]);
                mainTabRef[0] = mainTab;
                frostRef[0] = frost;
            });
            Handler.drain();

            MainTabUI mainTab = mainTabRef[0];
            if (!fixture.errors.isEmpty()) {
                for (Throwable failure : fixture.errors) failure.printStackTrace();
                throw new AssertionError("Production owner initialization failed: " + fixture.registry.states());
            }
            ViewPager pager = pager(mainTab);
            LauncherUIBottomTabView nativeBottom = bottom(mainTab);
            Method countMethod = pager.getAdapter().getClass().getDeclaredMethod("getCount");
            check(((Number) invokeNative(countMethod, pager.getAdapter(), new Object[0])).intValue() == 2,
                    "Ordered enabled pages replace the native count");
            check(pager.liveLogicalPages().equals(List.of(3, 0)), "Native adapter receives the frozen logical page order");
            check(nativeBottom.getChildCount() == 0 && nativeBottom.getVisibility() == android.view.View.GONE,
                    "Native children are detached only while the owned bar is attached");
            check(used(fixture.services, "handles", OWNER) == 25L
                            && used(fixture.services, "ownedHandles", OWNER) == 3L,
                    "Declared hook, capability and owner partitions cover the installed generation exactly");
            check(used(fixture.services, "cacheBytes", OWNER) == 256L
                            && used(fixture.services, "cacheEntries", OWNER) == 1L,
                    "The actual renderer reservation is charged before use");

            Method change = MainTabUI.class.getDeclaredMethod("a", int.class);
            onMain(() -> invokeNative(change, mainTab, new Object[] {0}));
            check(pager.getCurrentItem() == 1 && renderer().state.targetIndex() == 1,
                    "Immediate native selection updates the mapped pager target without requiring scroll callbacks");

            Method unread = LauncherUIBottomTabView.class.getDeclaredMethod("k", int.class);
            onMain(() -> invokeNative(unread, nativeBottom, new Object[] {7}));
            check(nativeBottom.unread == 0 && renderer().state.unread() == 7,
                    "Unread updates are intercepted once and published to the renderer");

            FrostedContentView frost = frostRef[0];
            Method frostMethod = FrostedContentView.class.getDeclaredMethod("a", boolean.class, int.class, float.class);
            onMain(() -> invokeNative(frostMethod, frost, new Object[] {true, 19, 0.5f}));
            onMain(() -> {
                check(!frost.rawEnabled() && frost.getFrostedEnabled() && frost.nativeCalls == 1
                                && frost.getBlurRadius() == 19,
                        "Frost suppression retains logical host state, call count and style arguments");
                boolean logical = frost.getFrostedEnabled();
                invokeNative(frostMethod, frost, new Object[] {logical, 21, 0.5f});
                check(logical && !frost.rawEnabled() && frost.getFrostedEnabled(),
                        "Native layout getter-to-a-to-setter feedback never rebases to temporary false");
            });

            var liveRenderer = renderer();
            int nativeHooks = HOOKS.size();
            fixture.configuration.put(FloatingHomeBarSettings.SCALE_PERCENT.id(), 150);
            fixture.configuration.put(FloatingHomeBarSettings.FLOATING.id(), false);
            fixture.configuration.put(FloatingHomeBarSettings.TAB_ORDER.id(), "0,1,2,3");
            fixture.configuration.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "0,1,2,3");
            fixture.applyOnWorker();
            Handler.drain();
            check(renderer() == liveRenderer && HOOKS.size() == nativeHooks
                            && renderer().configuration.scalePercent() == 150
                            && !renderer().configuration.floating(),
                    "Appearance updates flow through the production configure hook without reinstalling owner or targets");
            check(((Number) invokeNative(countMethod, pager.getAdapter(), new Object[0])).intValue() == 2
                            && pager.liveLogicalPages().equals(List.of(3, 0)),
                    "Structural configuration stays frozen until a fresh native page set is created");

            PagerTrace.failFragmentClearOnce = true;
            fixture.disableOnMain();
            check("FAILED".equals(fixture.registry.states().get(OWNER)) && pager.getAdapter() == null,
                    "Failed positional-cache clearing retains the owner and reports failed cleanup");
            fixture.retryDisableOnMain();

            check("DISABLED".equals(fixture.registry.states().get(OWNER)), "Explicit control retry completes cleanup");
            check(pager.getAdapter().getCount() == 4 && pager.liveLogicalPages().equals(List.of(0, 1, 2, 3)),
                    "Native positional cache is rebuilt with all original pages");
            check(pager.getCurrentItem() == 0,
                    "Closing after an immediate selection restores the actual mapped page, not a stale settled index");
            check(nativeBottom.getChildCount() == 4 && nativeBottom.getVisibility() == android.view.View.VISIBLE,
                    "Native bottom children and visibility return after cleanup retry");
            check(nativeBottom.unread == 7, "Latest host unread value is handed back to the native bottom bar");
            check(frost.getFrostedEnabled() && frost.getBlurRadius() == 21,
                    "Frost enabled state is restored while the host's latest blur radius remains");
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        check(HOOKS.isEmpty(), "No native hooks survive fixture shutdown");
        System.out.println("PASS production HomeBarOwner/FeatureRegistry: ordered page mapping, immediate selection restore, unread/frost handoff, failed pager-cache clear retry, zero resource residue");
    }

    private static void repeatedReopenings() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            for (int round = 0; round < 20; round++) {
                fixture.configuration.put(FloatingHomeBarSettings.TAB_ORDER.id(), "0,1,2,3");
                fixture.configuration.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "0,1,2,3");
                fixture.enableOnWorker();
                MainTabUI mainTab = createHome(fixture);
                check(renderer().view().getParent() != null, "Renderer attached in reopen cycle " + round);
                fixture.disableOnMain();
                check("DISABLED".equals(fixture.registry.states().get(OWNER)),
                        "Independent disable succeeds in reopen cycle " + round);
                check(bottom(mainTab).getChildCount() == 4, "Native children restored in cycle " + round);
                assertZero(fixture);
                com.nice.mm.host.homebar.ComposeHomeBar.reset();
            }
        }
        System.out.println("PASS production HomeBarOwner: 20 install/render/disable cycles leave no hook, capability, graphics, listener or native-view residue");
    }

    private static void partialChildrenAndDeferredRenderer() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            LauncherUIBottomTabView.failRemovalAt = 2;
            MainTabUI mainTab = createHome(fixture);
            LauncherUIBottomTabView nativeBottom = bottom(mainTab);
            check("FAILED".equals(fixture.registry.states().get(OWNER)),
                    "Partial native child removal invalidates the failed generation");
            check(nativeBottom.getChildCount() == 4, "Partial removal restores every native child");
            for (int index = 0; index < 4; index++)
                check(nativeBottom.getChildAt(index).getTag().equals(index),
                        "Partial removal preserves original native child index " + index);
            fixture.disableOnMain();
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();

            fixture.enableOnWorker();
            mainTab = createHome(fixture);
            var renderer = renderer();
            renderer.failCloseOnce = true;
            fixture.disableOnMain();
            check("FAILED".equals(fixture.registry.states().get(OWNER))
                            && used(fixture.services, "cacheBytes", OWNER) == 256L,
                    "Incomplete renderer disposal keeps its owner and graphics reservation");
            onMain(() -> renderer.callbacks.select(1));
            check(!renderer.callbacks.active(), "Old renderer callbacks are inactive during cleanup");
            fixture.retryDisableOnMain();
            check(renderer.cleanupComplete(), "Same retained renderer completes disposal on explicit retry");
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        } finally { LauncherUIBottomTabView.failRemovalAt = 0; }
        System.out.println("PASS production partial native-child removal restores original order; incomplete renderer disposal retains graphics and isolates late callbacks until retry");
    }

    private static void allHidden() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.configuration.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "");
            fixture.enableOnWorker();
            MainTabUI mainTab = createHome(fixture);
            LauncherUIBottomTabView nativeBottom = bottom(mainTab);
            check(nativeBottom.getVisibility() == android.view.View.GONE && nativeBottom.getChildCount() == 0,
                    "Empty page selection hides the whole navigation bar");
            check(pager(mainTab).liveLogicalPages().equals(List.of(0, 1, 2, 3)),
                    "All-hidden source behavior keeps native page content");
            check(used(fixture.services, "cacheBytes", OWNER) == 0L,
                    "All-hidden selection creates no unnecessary renderer");
            fixture.disableOnMain();
            check(nativeBottom.getVisibility() == android.view.View.VISIBLE && nativeBottom.getChildCount() == 4,
                    "Closing all-hidden selection restores native navigation");
            assertZero(fixture);
        }
        System.out.println("PASS production all-hidden page selection: native content retained, no graphics allocation, whole navigation restored on close");
    }

    private static void sharedFrostOwnership() throws Throwable {
        final String immersive = "four_page_immersive";
        final String homeKey = FloatingHomeBarSettings.ENABLED.id();
        final String immersiveKey = com.nice.mm.core.feature.ImmersiveSettings.ENABLE.id();
        Class<?> slotType = Class.forName("com.nice.mm.runtime.host.immersive.BackgroundBeautySettings$Slot");
        Object wechat = Arrays.stream(slotType.getEnumConstants())
                .filter(value -> value.toString().equals("WECHAT")).findFirst().orElseThrow();
        for (boolean homeFirst : new boolean[] {true, false})
            for (boolean closeHomeFirst : new boolean[] {true, false})
                for (int round = 0; round < 20; round++) {
                    HOOKS.clear();
                    installDispatcher();
                    try (Fixture fixture = new Fixture()) {
                        fixture.registerImmersiveChrome();
                        fixture.configuration.put(FloatingHomeBarSettings.TAB_ORDER.id(), "3,1,0,2");
                        fixture.configuration.put(FloatingHomeBarSettings.ENABLED_TABS.id(), "3,0");
                        fixture.configuration.put(homeFirst ? homeKey : immersiveKey, true);
                        fixture.applyOnWorker();
                        LauncherUI activity = new LauncherUI();
                        MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
                        FrostedContentView frost = new FrostedContentView(activity);
                        frost.nativeState(true, 4, 11, 12, 13);
                        onMain(() -> ((ViewGroup) activity.getWindow().getDecorView()).addView(frost));
                        if (homeFirst) {
                            onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), mainTab, new Object[0]));
                            fixture.configuration.put(immersiveKey, true);
                            fixture.applyOnWorker();
                        }
                        Method chrome = fixture.immersiveRuntime.getClass().getDeclaredMethod(
                                "applyNativeChrome", android.view.View.class, slotType);
                        chrome.setAccessible(true);
                        onMain(() -> invokeReflect(chrome, fixture.immersiveRuntime, new Object[] {frost, wechat}));
                        if (!homeFirst) {
                            fixture.enableOnWorker();
                            onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), mainTab, new Object[0]));
                        }
                        Handler.drain();
                        onMain(() -> {
                            @SuppressWarnings("unchecked")
                            Map<Object, Integer> logicalTabs = (Map<Object, Integer>)
                                    field(fixture.immersiveRuntime, "launcherTabIndices");
                            invokeNative(MainTabUI.class.getDeclaredMethod("a", int.class), mainTab, new Object[] {0});
                            check(pager(mainTab).getCurrentItem() == 1 && logicalTabs.get(activity) == 0,
                                    "Actual immersive change observer sees logical page zero after home-bar remap");
                            pager(mainTab).setCurrentItem(0, false);
                            check(logicalTabs.get(activity) == 3 && renderer().state.targetIndex() == 0,
                                    "Actual immersive selected observer receives logical page three, not pager position zero");
                            check(!frost.rawEnabled() && frost.getFrostedEnabled(),
                                    "Both actual owners share one logical request while native frost is suppressed");
                            for (boolean afterWrite : new boolean[] {false, true}) {
                                frost.failBeforeWrite = !afterWrite;
                                frost.failAfterWrite = afterWrite;
                                try { frost.setFrostedEnabled(false); throw new AssertionError("Expected host setter failure"); }
                                catch (IllegalStateException expected) { }
                                check(!frost.rawEnabled() && frost.getFrostedEnabled(),
                                        "Failed native setter never publishes an uncompleted logical request");
                            }
                            frost.setFrostedEnabled(false);
                            check(!frost.getFrostedEnabled(), "A successful native false remains authoritative");
                            frost.setFrostedEnabled(true);
                            Method configure = FrostedContentView.class.getDeclaredMethod("a", boolean.class, int.class, float.class);
                            invokeNative(configure, frost, new Object[] {frost.getFrostedEnabled(), 23, 0.5f});
                            check(!frost.rawEnabled() && frost.getFrostedEnabled() && frost.getBlurRadius() == 23,
                                    "Native getter/configure/setter feedback preserves the real request and geometry");
                        });
                        String first = closeHomeFirst ? OWNER : immersive;
                        String last = closeHomeFirst ? immersive : OWNER;
                        fixture.configuration.put(closeHomeFirst ? homeKey : immersiveKey, false);
                        onMain(() -> fixture.registry.apply(fixture.configuration, 3180L));
                        check("DISABLED".equals(fixture.registry.states().get(first))
                                        && "ENABLED".equals(fixture.registry.states().get(last)),
                                "Closing one actual owner preserves its peer: " + fixture.registry.states());
                        onMain(() -> {
                            check(!frost.rawEnabled() && frost.getFrostedEnabled(), "Surviving owner keeps suppression");
                            frost.failBeforeWrite = true;
                        });
                        fixture.configuration.put(closeHomeFirst ? immersiveKey : homeKey, false);
                        onMain(() -> fixture.registry.apply(fixture.configuration, 3180L));
                        check("FAILED".equals(fixture.registry.states().get(last))
                                        && used(fixture.services, "ownedHandles", last) > 0,
                                "Failed final restoration retains the actual owner's cleanup debt and charge");
                        onMain(() -> fixture.registry.apply(fixture.configuration, 3180L));
                        check("DISABLED".equals(fixture.registry.states().get(last)), "Explicit retry completes final frost restoration");
                        onMain(() -> check(frost.rawEnabled() && frost.getFrostedEnabled() && frost.getBlurRadius() == 23,
                                "Last owner restores the shared native request without reverting style"));
                        assertZero(fixture);
                        for (String resource : List.of("handles", "ownedHandles", "capabilityLeases", "cacheBytes", "cacheEntries"))
                            check(used(fixture.services, resource, immersive) == 0L, "Immersive zero " + resource);
                        com.nice.mm.host.homebar.ComposeHomeBar.reset();
                    }
                }
        System.out.println("PASS actual HomeBarOwner + immersive native-chrome component: both enable/close orders, 80 cycles, logical getter feedback, native false/true requests, before/after-write failures, retained final-restore debt/retry and zero charges; explicit JVM rendering boundary");
    }

    public static void main(String[] args) throws Throwable {
        sharedFrostOwnership();
        mappedPagesAndRetry();
        partialChildrenAndDeferredRenderer();
        allHidden();
        repeatedReopenings();
    }

    private HomeBarRuntimeChecks() { }
}
