package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import android.view.ViewGroup;
import androidx.viewpager.widget.ViewPager;
import com.nice.mm.core.config.BackupPolicy;
import com.nice.mm.core.config.ConfigCodec;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.config.SettingKey;
import com.nice.mm.core.feature.FeatureDefinitions;
import com.nice.mm.core.feature.FeatureEnvironment;
import com.nice.mm.core.feature.FeatureRegistry;
import com.nice.mm.core.feature.FloatingHomeBarSettings;
import com.nice.mm.core.host.DexLocator;
import com.nice.mm.core.host.HostCapabilities;
import com.nice.mm.core.host.HostCapability;
import com.nice.mm.core.host.HostIdentity;
import com.nice.mm.core.host.HostProfile;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.host.HostDomains;
import com.nice.mm.runtime.host.HostEnvironment;
import com.nice.mm.runtime.host.homebar.HomeBarRenderResources;
import com.nice.mm.runtime.host.homebar.HomeBarIconLoader;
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
import java.util.Set;
import java.util.concurrent.atomic.AtomicReference;

/** Production owner lifecycle and fixed native pages against explicit host and Android JVM bodies. */
public final class HomeBarRuntimeChecks {
    private static final String OWNER = FloatingHomeBarSettings.ID;
    private static final com.nice.mm.core.feature.FeatureEnvironment ENV = AppearanceEnvironment.selected(
            HostCapability.HOME_BAR_RENDER, HostCapability.FOUR_PAGE_IMMERSIVE);
    private static final List<Integer> NATIVE_PAGES = List.of(0, 1, 2, 3);
    private static final Map<Executable, XposedInterface.Hooker> HOOKS = new HashMap<>();
    private record PagerCall(int page, boolean smooth) { }
    private static final List<PagerCall> PAGER_CALLS = new ArrayList<>();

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
        PAGER_CALLS.clear();
        PagerTrace.dispatcher = (target, receiver, arguments, host) -> {
            PagerTrace.NativeCall tracedHost = next -> {
                if (receiver instanceof ViewPager
                        && (target.getName().equals("setCurrentItem") || target.getName().equals("setCurrentItemNotify"))) {
                    PAGER_CALLS.add(new PagerCall((Integer) next[0], (Boolean) next[1]));
                }
                return host.run(next);
            };
            XposedInterface.Hooker hooker = HOOKS.get(target);
            if (hooker == null) return tracedHost.run(arguments);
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
                            yield tracedHost.run(next);
                        }
                        case "proceedWith" -> {
                            check(++hostCalls[0] == 1, "One intercepted native call proceeds at most once");
                            yield tracedHost.run((Object[]) values[1]);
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
    private static void reenterPositionBar() {
        try {
            var ownerField = com.nice.mm.runtime.host.homebar.HomeBarOwner.class.getDeclaredField("activeOwner");
            ownerField.setAccessible(true);
            Object owner = ownerField.get(null);
            var windowsField = owner.getClass().getDeclaredField("windows");
            windowsField.setAccessible(true);
            Object session = ((Map<?, ?>) windowsField.get(owner)).values().iterator().next();
            Method position = session.getClass().getDeclaredMethod("positionBar");
            position.setAccessible(true);
            position.invoke(session);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError("Could not dispatch reentrant positionBar callback", failure);
        }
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
                    registry.apply(configuration, ENV);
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
            onMain(() -> registry.apply(configuration, ENV));
        }

        void retryDisableOnMain() throws Throwable {
            onMain(() -> registry.apply(configuration, ENV));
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

    private static String ownerCleanupState() throws Exception {
        Class<?> ownerType = com.nice.mm.runtime.host.homebar.HomeBarOwner.class;
        var activeField = ownerType.getDeclaredField("activeOwner");
        activeField.setAccessible(true);
        var owner = (com.nice.mm.runtime.host.homebar.HomeBarOwner) activeField.get(null);
        if (owner == null) return "activeOwner=null";
        var ledger = (com.nice.mm.core.lifecycle.DeferredCleanup) field(owner, "ledger");
        var render = (HomeBarRenderResources) field(owner, "renderResources");
        return "ownerComplete=" + owner.cleanupComplete()
                + ",closed=" + field(owner, "closed")
                + ",complete=" + field(owner, "complete")
                + ",registered=" + field(owner, "registered")
                + ",cleanupPending=" + field(owner, "cleanupPending")
                + ",retirementPending=" + field(owner, "retirementPending")
                + ",windows=" + ((Map<?, ?>) field(owner, "windows")).size()
                + ",ledgerComplete=" + ledger.cleanupComplete()
                + ",renderOutstanding=" + render.outstanding();
    }

    private static void assertZero(Fixture fixture) throws Exception {
        check(HOOKS.isEmpty(), "All physical hooks retired");
        Map<String, Long> charges = new HashMap<>();
        for (String resource : List.of("handles", "ownedHandles", "capabilityLeases", "cacheBytes", "cacheEntries"))
            charges.put(resource, used(fixture.services, resource, OWNER));
        check(charges.values().stream().allMatch(amount -> amount == 0L),
                "Zero feature charges after cleanup; used=" + charges + ", state="
                        + fixture.registry.states() + ", errors=" + fixture.errors
                        + ", lifecycle=" + fixture.application.lifecycleSnapshot()
                        + ", ownerDetails=" + ownerCleanupState());
        check(fixture.application.lifecycleSnapshot().isEmpty(), "Activity lifecycle callback unregistered");
    }

    private static void admissionAndRecovery() throws Throwable {
        installDispatcher();
        for (var environment : List.of(new FeatureEnvironment(HostProfile.UNKNOWN, ENV.capabilities()),
                new FeatureEnvironment(ENV.profile(), Set.of(HostCapability.DEX)),
                new FeatureEnvironment(ENV.profile(), Set.of(HostCapability.HOME_BAR_RENDER)))) {
            try (var fixture = new Fixture()) {
                fixture.configuration.put(FloatingHomeBarSettings.ENABLED.id(), true);
                for (int attempt = 0; attempt < 2; attempt++) {
                    onMain(() -> fixture.registry.apply(fixture.configuration, environment));
                    Handler.drain();
                    check("UNSUPPORTED".equals(fixture.registry.states().get(OWNER)), "Missing contract refused");
                    assertZero(fixture);
                    fixture.enableOnWorker();
                    check(!HOOKS.isEmpty(), "Fresh worker installation after contract recovery");
                }
                fixture.disableOnMain();
                assertZero(fixture);
                check(fixture.errors.isEmpty(), "Contract-loss cleanup: " + fixture.errors);
            }
        }
        System.out.println("PASS home bar: unknown, missing DEX/render, contract loss and same-setting recovery");
    }

    private static void customAppearanceToggle() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            List<String> labels = List.of("消息", "好友", "动态", "个人");
            List<String> references = List.of(reference('a'), reference('b'), reference('c'), reference('d'));
            for (int index = 0; index < FloatingHomeBarSettings.SLOTS.size(); index++) {
                var slot = FloatingHomeBarSettings.SLOTS.get(index);
                fixture.configuration.put(slot.label().id(), labels.get(index));
                fixture.configuration.put(slot.icon().id(), references.get(index));
            }
            fixture.enableOnWorker();
            Handler.drain();
            var active = com.nice.mm.runtime.host.homebar.HomeBarOwner.class.getDeclaredField("activeOwner");
            active.setAccessible(true);
            Object owner = active.get(null);
            var defaults = (com.nice.mm.runtime.host.homebar.HomeBarUi.Configuration) field(owner, "appearance");
            check(defaults.labels().isEmpty() && defaults.iconReferences().isEmpty(),
                    "Disabled customization keeps stored PNGs and labels out of runtime appearance");
            int descriptors = android.os.ParcelFileDescriptor.fixtureOpened.get();
            Map<Executable, XposedInterface.Hooker> hooks = Map.copyOf(HOOKS);
            fixture.configuration.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), true);
            fixture.applyOnWorker();
            Handler.drain();
            var custom = (com.nice.mm.runtime.host.homebar.HomeBarUi.Configuration) field(owner, "appearance");
            check(custom.labels().equals(labels) && custom.iconReferences().equals(references),
                    "Enabled customization exposes all four stored slots without changing logical pages");
            fixture.configuration.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), false);
            fixture.applyOnWorker();
            Handler.drain();
            createHome(fixture);
            var ui = renderer();
            check(ui.configuration.labels().isEmpty() && ui.configuration.iconReferences().isEmpty()
                            && ui.configuration.label(0, "主页").equals("主页")
                            && ui.configuration.iconReference(0).isEmpty()
                            && android.os.ParcelFileDescriptor.fixtureOpened.get() == descriptors,
                    "A mounted bar uses defaults and performs no PNG reads while customization is off");
            for (int index = 0; index < FloatingHomeBarSettings.SLOTS.size(); index++) {
                var slot = FloatingHomeBarSettings.SLOTS.get(index);
                check(fixture.configuration.get(slot.icon().id()).equals(references.get(index))
                                && fixture.configuration.get(slot.label().id()).equals(labels.get(index)),
                        "Turning customization off preserves each saved PNG reference and label");
                fixture.configuration.put(slot.icon().id(), "");
            }
            for (int cycle = 0; cycle < 20; cycle++) {
                fixture.configuration.put(FloatingHomeBarSettings.NATIVE_ICONS.id(), cycle % 2 == 0);
                for (boolean enabled : List.of(true, false)) {
                    fixture.configuration.put(FloatingHomeBarSettings.CUSTOM_ICONS.id(), enabled);
                    fixture.applyOnWorker();
                    Handler.drain();
                    check(renderer() == ui && active.get(null) == owner && HOOKS.equals(hooks)
                                    && "ENABLED".equals(fixture.registry.states().get(OWNER)),
                            "Customization updates retain the installed owner, renderer and physical hooks");
                    check(ui.configuration.labels().equals(enabled ? labels : List.of())
                                    && ui.configuration.nativeIcons() == (cycle % 2 == 0)
                                    && ui.tabs.stream().map(tab -> tab.logicalIndex()).toList().equals(NATIVE_PAGES),
                            "Live label toggles preserve native icon selection and the four native page identities");
                }
            }
            fixture.disableOnMain();
            Handler.drain();
            fixture.retryDisableOnMain();
            assertZero(fixture);
            check(fixture.errors.isEmpty(), "Customization toggles produce no lifecycle errors: " + fixture.errors);
        }
        com.nice.mm.host.homebar.ComposeHomeBar.reset();
        System.out.println("PASS custom home-bar appearance: four-slot preservation, disabled PNG I/O, 20 live on/off cycles, stable owner/hooks/native pages and zero cleanup debt; explicit renderer/platform doubles");
    }

    private static void fixedPagesAndRetry() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        PagerTrace.reset();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();

            final MainTabUI[] mainTabRef = new MainTabUI[1];
            final FrostedContentView[] frostRef = new FrostedContentView[1];
            onMain(() -> {
                LauncherUI activity = new LauncherUI();
                MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
                check(field(mainTab, "mViewPager") == null && field(mainTab, "mTabsAdapter") == null,
                        "The native constructor has not created the pager or adapter");
                ViewGroup decor = (ViewGroup) activity.getWindow().getDecorView();
                FrostedContentView frost = new FrostedContentView(activity);
                frost.nativeState(true, 4, 11, 12, 13);
                mainTab.nativePages.add(frost);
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
            Object nativeAdapter = pager.getAdapter();
            Map<Integer, Object> nativeFragments = new HashMap<>(mainTab.o);
            List<String> nativePagerEvents = List.copyOf(PagerTrace.events);
            int nativeAttaches = PagerTrace.attachCalls;
            int nativeDetaches = PagerTrace.detachCalls;
            Method countMethod = nativeAdapter.getClass().getDeclaredMethod("getCount");
            check(((Number) invokeNative(countMethod, nativeAdapter, new Object[0])).intValue() == 4,
                    "The native adapter retains its original four-page count");
            check(pager.liveLogicalPages().equals(NATIVE_PAGES)
                            && renderer().tabs.stream().map(tab -> tab.logicalIndex()).toList().equals(NATIVE_PAGES),
                    "The original native pages and renderer both use fixed native order");
            check(!HOOKS.containsKey(countMethod)
                            && HOOKS.keySet().stream().noneMatch(target -> target.getDeclaringClass() == nativeAdapter.getClass()
                                    && target.getName().equals("getItem")),
                    "Page management no longer hooks native adapter count or item creation");
            check(nativeBottom.getChildCount() == 0 && nativeBottom.getVisibility() == android.view.View.GONE,
                    "Native children are detached only while the owned bar is attached");
            check(used(fixture.services, "handles", OWNER) == 20L
                            && used(fixture.services, "ownedHandles", OWNER) == 3L,
                    "Seventeen subscriptions, two capability leases and one owner use the exact declared partitions");
            check(used(fixture.services, "cacheBytes", OWNER) == 256L
                            && used(fixture.services, "cacheEntries", OWNER) == 1L,
                    "The actual renderer reservation is charged before use");

            for (int page : List.of(3, 1, 2, 0)) {
                int nativeChanges = mainTab.nativeChanges;
                PAGER_CALLS.clear();
                onMain(() -> renderer().callbacks.select(page));
                check(mainTab.nativeChanges == nativeChanges + 1
                                && pager.getCurrentItem() == page && renderer().state.targetIndex() == page,
                        "Selecting native tab " + page + " preserves its index and performs one host change");
                check(PAGER_CALLS.equals(List.of(new PagerCall(page, false))),
                        "Native click keeps the original smooth flag for native page " + page + "; calls=" + PAGER_CALLS);
            }
            Method change = MainTabUI.class.getDeclaredMethod("a", int.class);
            PAGER_CALLS.clear();
            onMain(() -> invokeNative(change, mainTab, new Object[] {2}));
            check(pager.getCurrentItem() == 2 && renderer().state.targetIndex() == 2
                            && PAGER_CALLS.equals(List.of(new PagerCall(2, false))),
                    "Programmatic native selection keeps its index and does not inherit click animation");
            Method scrolled = nativeAdapter.getClass().getDeclaredMethod("onPageScrolled", int.class, float.class, int.class);
            for (int page : List.of(0, 1, 2)) {
                onMain(() -> invokeNative(scrolled, nativeAdapter, new Object[] {page, 0.375f, 37}));
                check(renderer().state.selectedIndex() == page && renderer().state.scrollOffset() == 0.375f,
                        "Native swipe progress stays in page space at " + page);
                final int destination = page + 1;
                onMain(() -> {
                    pager.setCurrentItem(destination, false);
                    invokeNative(scrolled, nativeAdapter, new Object[] {destination, 0f, 0});
                });
                check(pager.getCurrentItem() == destination
                                && renderer().state.selectedIndex() == destination
                                && renderer().state.targetIndex() == destination && renderer().state.scrollOffset() == 0f,
                        "Settled native swipe publishes the same selected and target page " + destination);
            }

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
            fixture.applyOnWorker();
            Handler.drain();
            check(renderer() == liveRenderer && HOOKS.size() == nativeHooks
                            && renderer().configuration.scalePercent() == 150
                            && !renderer().configuration.floating(),
                    "Appearance updates flow through the production configure hook without reinstalling owner or targets");
            PAGER_CALLS.clear();
            onMain(() -> liveRenderer.callbacks.select(1));
            check(pager.getCurrentItem() == 1 && liveRenderer.state.targetIndex() == 1
                            && PAGER_CALLS.equals(List.of(new PagerCall(1, false))),
                    "Disabling click animation retains native page identity and the host's immediate flag");
            onMain(() -> invokeNative(change, mainTab, new Object[] {3}));
            check(pager.getCurrentItem() == 3 && liveRenderer.state.targetIndex() == 3,
                    "Immediate selection updates the real target without requiring a scroll callback");
            check(pager.getAdapter() == nativeAdapter && mainTab.o.equals(nativeFragments)
                            && pager.liveLogicalPages().equals(NATIVE_PAGES),
                    "Ordinary configuration and navigation retain the same adapter and original page objects");

            liveRenderer.failCloseOnce = true;
            fixture.disableOnMain();
            check("FAILED".equals(fixture.registry.states().get(OWNER))
                            && used(fixture.services, "cacheBytes", OWNER) == 256L,
                    "Incomplete renderer disposal retains the actual owner and graphics charge");
            check(pager.getAdapter() == nativeAdapter && pager.getCurrentItem() == 3,
                    "A cleanup retry never detaches or remaps the native adapter");
            fixture.retryDisableOnMain();

            check("DISABLED".equals(fixture.registry.states().get(OWNER)), "Explicit control retry completes cleanup");
            check(pager.getAdapter() == nativeAdapter && pager.getAdapter().getCount() == 4
                            && pager.liveLogicalPages().equals(NATIVE_PAGES) && mainTab.o.equals(nativeFragments),
                    "Closing preserves the original native adapter, page count and fragment objects");
            check(pager.getCurrentItem() == 3,
                    "Closing preserves the immediate native selection without rebuilding or selecting another page");
            check(PagerTrace.attachCalls == nativeAttaches && PagerTrace.detachCalls == nativeDetaches
                            && PagerTrace.events.equals(nativePagerEvents),
                    "Navigation, configuration and cleanup add no pager detach, cache clear or adapter reattachment");
            check(nativeBottom.getChildCount() == 4 && nativeBottom.getVisibility() == android.view.View.VISIBLE,
                    "Native bottom children and visibility return after cleanup retry");
            check(nativeBottom.unread == 7, "Latest host unread value is handed back to the native bottom bar");
            check(frost.getFrostedEnabled() && frost.getBlurRadius() == 21,
                    "Frost enabled state is restored while the host's latest blur radius remains");
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        check(HOOKS.isEmpty(), "No native hooks survive fixture shutdown");
        System.out.println("PASS production HomeBarOwner/FeatureRegistry: fixed four-page click/swipe identity, animation scope, unchanged native adapter/fragments on close, unread/frost handoff, retained renderer cleanup debt/retry and zero residue");
    }

    private static void repeatedReopenings() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            for (int round = 0; round < 20; round++) {
                fixture.enableOnWorker();
                MainTabUI mainTab = createHome(fixture);
                var liveRenderer = renderer();
                check(liveRenderer.view().getParent() != null && liveRenderer.compositionReady
                                && liveRenderer.mountedCalls >= 1,
                        "Renderer establishes its composition in reopen cycle " + round);
                int mountedBeforeHandoff = liveRenderer.mountedCalls;
                fixture.configuration.put(FloatingHomeBarSettings.FLOATING.id(), false);
                fixture.applyOnWorker();
                Handler.drain();
                check(renderer() == liveRenderer && liveRenderer.compositionReady
                                && liveRenderer.view().getParent() == bottom(mainTab),
                        "Normal mode moves the same live composition into native bottom in cycle " + round);
                fixture.configuration.put(FloatingHomeBarSettings.FLOATING.id(), true);
                fixture.applyOnWorker();
                Handler.drain();
                check(renderer() == liveRenderer && liveRenderer.compositionReady
                                && liveRenderer.view().getParent() == pager(mainTab).getParent()
                                && liveRenderer.mountedCalls == mountedBeforeHandoff + 2,
                        "Floating mode remounts the same live composition without recreation in cycle " + round);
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

    private static void retiredPageConfigurations() throws Throwable {
        for (boolean backup : List.of(false, true)) for (String enabled : List.of("3,0", "")) {
            HOOKS.clear();
            installDispatcher();
            PagerTrace.reset();
            try (Fixture fixture = new Fixture()) {
                // Encode actual old local/backup bytes and cross the production compatibility boundary.
                // The permissive writer is only an input constructor; production decode owns validation.
                String orderId = OWNER + ".tab_order";
                String enabledId = OWNER + ".enabled_tabs";
                var keys = new ArrayList<SettingKey<?>>(fixture.schema.keys());
                keys.add(new SettingKey<>(orderId, OWNER, String.class, "0,1,2,3", 1,
                        BackupPolicy.INCLUDE, value -> true));
                keys.add(new SettingKey<>(enabledId, OWNER, String.class, "0,1,2,3", 1,
                        BackupPolicy.INCLUDE, value -> true));
                fixture.configuration.put(FloatingHomeBarSettings.SCALE_PERCENT.id(), 125);
                var expected = Map.copyOf(fixture.configuration);
                var oldValues = new HashMap<String, Object>(fixture.configuration);
                oldValues.put(orderId, "3,1,0,2");
                oldValues.put(enabledId, enabled);
                byte[] encoded = ConfigCodec.encode(new ConfigSchema(keys), oldValues, backup);
                var migrated = ConfigCodec.decodeCurrentOrLegacy(encoded, backup);
                check(migrated.equals(expected) && !migrated.containsKey(orderId) && !migrated.containsKey(enabledId),
                        "Retirement discards only old page fields while preserving live configuration");
                fixture.configuration.clear();
                fixture.configuration.putAll(migrated);
                fixture.enableOnWorker();
                MainTabUI mainTab = createHome(fixture);
                ViewPager pager = pager(mainTab);
                Object nativeAdapter = pager.getAdapter();
                int attached = PagerTrace.attachCalls;
                check(pager.getAdapter().getCount() == 4 && pager.liveLogicalPages().equals(NATIVE_PAGES)
                                && renderer().tabs.stream().map(tab -> tab.logicalIndex()).toList().equals(NATIVE_PAGES),
                        "Old sorted/partly-hidden/all-hidden " + (backup ? "backup" : "local")
                                + " values always render all four pages in native order");
                check(renderer().view().getParent() != null && renderer().configuration.scalePercent() == 125
                                && used(fixture.services, "cacheBytes", OWNER) == 256L,
                        "Old all-hidden values cannot suppress the new renderer or its graphics reservation");
                for (int page : NATIVE_PAGES) {
                    onMain(() -> renderer().callbacks.select(page));
                    check(pager.getCurrentItem() == page && renderer().state.targetIndex() == page,
                            "Every fixed page remains selectable after retired configuration migration");
                }
                fixture.disableOnMain();
                check("DISABLED".equals(fixture.registry.states().get(OWNER))
                                && bottom(mainTab).getVisibility() == android.view.View.VISIBLE
                                && bottom(mainTab).getChildCount() == 4,
                        "Migrated configuration closes with original native navigation restored");
                check(pager.getAdapter() == nativeAdapter && pager.getCurrentItem() == 3
                                && PagerTrace.detachCalls == 0 && PagerTrace.attachCalls == attached,
                        "Migrated configuration never rebuilds or remaps the native adapter on close");
                assertZero(fixture);
                com.nice.mm.host.homebar.ComposeHomeBar.reset();
            }
        }
        System.out.println("PASS production old local/backup codec migration: sorted/partly-hidden/all-hidden fields discarded, nine live settings retained, fixed four-page rendering/navigation and unchanged adapter on close");
    }

    /** A native view may outlive/reparent between window sessions; ownership is per feature. */
    private static void transferredFrostOwnership() throws Throwable {
        String immersive = "four_page_immersive";
        String immersiveKey = com.nice.mm.core.feature.ImmersiveSettings.ENABLE.id();
        Class<?> slotType = Class.forName("com.nice.mm.runtime.host.immersive.BackgroundBeautySettings$Slot");
        Object wechat = Arrays.stream(slotType.getEnumConstants())
                .filter(value -> value.toString().equals("WECHAT")).findFirst().orElseThrow();
        for (boolean closeOldFirst : new boolean[]{true, false}) for (int round=0; round<20; round++) {
            HOOKS.clear(); installDispatcher();
            try (Fixture fixture = new Fixture()) {
                fixture.registerImmersiveChrome();
                fixture.configuration.put(immersiveKey, true);
                fixture.enableOnWorker();
                LauncherUI first = new LauncherUI();
                LauncherUI second = new LauncherUI();
                MainTabUI firstTab = first.getHomeUI().getMainTabUI();
                MainTabUI secondTab = second.getHomeUI().getMainTabUI();
                FrostedContentView frost = new FrostedContentView(first);
                frost.nativeState(true, 4, 11, 12, 13);
                Method chrome = fixture.immersiveRuntime.getClass().getDeclaredMethod("applyNativeChrome", android.view.View.class, slotType);
                chrome.setAccessible(true);
                onMain(() -> {
                    firstTab.nativePages.add(frost);
                    invokeNative(MainTabUI.class.getDeclaredMethod("d"), firstTab, new Object[0]);
                    invokeReflect(chrome, fixture.immersiveRuntime, new Object[]{frost, wechat});
                    pager(firstTab).removeView(frost);
                    secondTab.nativePages.add(frost);
                    invokeNative(MainTabUI.class.getDeclaredMethod("d"), secondTab, new Object[0]);
                });
                Handler.drain();
                check(fixture.errors.isEmpty(), "A transferred native view must not consume a third feature owner: " + fixture.errors);
                var ownerField = com.nice.mm.runtime.host.homebar.HomeBarOwner.class.getDeclaredField("activeOwner");
                ownerField.setAccessible(true);
                Object owner = ownerField.get(null);
                @SuppressWarnings("unchecked") Map<Object,Object> windows = (Map<Object,Object>)field(owner,"windows");
                check(windows.size()==2, "Both real window sessions remain admitted");
                Object retiring = windows.get(closeOldFirst ? firstTab : secondTab);
                onMain(() -> {
                    Method close = retiring.getClass().getDeclaredMethod("close"); close.setAccessible(true);
                    check(Boolean.TRUE.equals(invokeReflect(close,retiring,new Object[0])), "One window releases successfully");
                    check(!frost.rawEnabled() && frost.getFrostedEnabled(), "A surviving window and immersive keep native frost suppressed");
                });
                fixture.configuration.put(immersiveKey,false);
                fixture.applyOnWorker(); Handler.drain(); fixture.applyOnWorker();
                onMain(() -> check(!frost.rawEnabled(), "Closing immersive cannot restore another window's claim"));
                onMain(() -> { frost.failBeforeWrite = true; });
                fixture.disableOnMain();
                check("FAILED".equals(fixture.registry.states().get(OWNER))
                                && used(fixture.services,"ownedHandles",OWNER)>0,
                        "Failed last-window restore retains feature cleanup debt and charge");
                fixture.retryDisableOnMain();
                check("DISABLED".equals(fixture.registry.states().get(OWNER)),"Explicit retry releases transferred-view debt");
                onMain(() -> check(frost.rawEnabled() && frost.getFrostedEnabled(), "Last feature restores native logical request"));
                assertZero(fixture);
                check(!fixture.errors.isEmpty(),"Original injected restoration failure remains reported");
            }
        }
        System.out.println("PASS production frost view transfer: 40 two-window/immersive cycles, either window close, surviving feature suppression, final restore and no owner-capacity expansion; JVM view reparent bodies, not device cause/pixels");
    }
    private static void exactFrostScopeAndReplacement() throws Throwable {
        HOOKS.clear(); installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            MainTabUI tab = createHome(fixture);
            Method configure = FrostedContentView.class.getDeclaredMethod("a", boolean.class, int.class, float.class);
            onMain(() -> {
                ViewGroup decor = (ViewGroup) tab.a.getWindow().getDecorView();
                FrostedContentView unrelated = new FrostedContentView(tab.a);
                decor.addView(unrelated);
                invokeNative(configure, unrelated, new Object[]{true, 4, 0.5f});
                check(unrelated.rawEnabled(), "Unrelated Activity frost is not claimed by the bottom bar");
                android.widget.FrameLayout nested = new android.widget.FrameLayout(tab.a);
                pager(tab).addView(nested);
                decor.removeView(unrelated);
                nested.addView(unrelated);
                invokeNative(configure, unrelated, new Object[]{true, 4, 0.5f});
                check(unrelated.rawEnabled(), "Nested chat frost is not a direct native pager page");
                FrostedContentView previous = null;
                for (int round = 0; round < 24; round++) {
                    if (previous != null) pager(tab).removeView(previous);
                    FrostedContentView next = new FrostedContentView(tab.a);
                    pager(tab).addView(next);
                    invokeNative(configure, next, new Object[]{true, 4, 0.5f});
                    check(!next.rawEnabled() && next.getFrostedEnabled(), "Direct native page is suppressed");
                    if (previous != null) check(previous.rawEnabled(), "Departed page is restored before replacement claim");
                    previous = next;
                }
            });
            check(fixture.errors.isEmpty(), "Replacement does not accumulate restoration slots: " + fixture.errors);
            fixture.disableOnMain(); assertZero(fixture);
        }
        System.out.println("PASS exact native frost scope: decor/nested exclusion, 24 page replacements and zero cleanup charge; JVM contract, not device pixels");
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
                        fixture.configuration.put(homeFirst ? homeKey : immersiveKey, true);
                        fixture.applyOnWorker();
                        LauncherUI activity = new LauncherUI();
                        MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
                        FrostedContentView frost = new FrostedContentView(activity);
                        frost.nativeState(true, 4, 11, 12, 13);
                        onMain(() -> mainTab.nativePages.add(frost));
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
                            check(pager(mainTab).getCurrentItem() == 0 && logicalTabs.get(activity) == 0,
                                    "Actual immersive change observer and pager share native page zero");
                            pager(mainTab).setCurrentItem(3, false);
                            check(logicalTabs.get(activity) == 3 && renderer().state.targetIndex() == 3,
                                    "Actual immersive and home-bar selected observers share native page three");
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
                        onMain(() -> fixture.registry.apply(fixture.configuration, ENV));
                        check("DISABLED".equals(fixture.registry.states().get(first))
                                        && "ENABLED".equals(fixture.registry.states().get(last)),
                                "Closing one actual owner preserves its peer: " + fixture.registry.states());
                        onMain(() -> {
                            check(!frost.rawEnabled() && frost.getFrostedEnabled(), "Surviving owner keeps suppression");
                            frost.failBeforeWrite = true;
                        });
                        fixture.configuration.put(closeHomeFirst ? immersiveKey : homeKey, false);
                        onMain(() -> fixture.registry.apply(fixture.configuration, ENV));
                        check("FAILED".equals(fixture.registry.states().get(last))
                                        && used(fixture.services, "ownedHandles", last) > 0,
                                "Failed final restoration retains the actual owner's cleanup debt and charge");
                        onMain(() -> fixture.registry.apply(fixture.configuration, ENV));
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

    private static void recoveryAndMountFailures() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            LauncherUI activity = new LauncherUI();
            MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
            AtomicReference<Integer> recoveryRequests = new AtomicReference<>(0);
            try (var signals = com.nice.mm.runtime.platform.HostRecoverySignals.open(
                    fixture.application, () -> false, () -> recoveryRequests.updateAndGet(count -> count + 1))) {
                onMain(() -> signals.onActivityResumed(activity));
                fixture.enableOnWorker();
                Handler.drain();
                onMain(() -> fixture.application.resume(activity));
                check(field(mainTab, "mViewPager") == null && fixture.errors.isEmpty()
                                && com.nice.mm.host.homebar.ComposeHomeBar.created.isEmpty()
                                && "ENABLED".equals(fixture.registry.states().get(OWNER)),
                        "Bootstrap and resume before native creation safely skip the null pager");
                com.nice.mm.host.homebar.ComposeHomeBar.reenterPositionOnce = HomeBarRuntimeChecks::reenterPositionBar;
                onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), mainTab, new Object[0]));
                check(renderer().mountedCalls == 1 && renderer().compositionReady
                                && com.nice.mm.host.homebar.ComposeHomeBar.reenterPositionOnce == null
                                && fixture.errors.isEmpty(),
                        "A synchronous mount callback reentering positionBar does not recursively remount Compose");
                Handler.drain();
                check(renderer().compositionReady && renderer().mountedCalls == 1
                                && renderer().view().getParent() != null,
                        "Successful native creation establishes composition after the original hierarchy exists");
                fixture.disableOnMain();
                check(recoveryRequests.get() == 1 && Handler.pending() == 0
                                && used(fixture.services, "ownedHandles", OWNER) == 0L,
                        "Synchronous owner cleanup releases its retained slot before signalling the control worker: "
                                + ownerCleanupState());
            }
            fixture.applyOnWorker();
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        for (boolean attachAfterWrite : List.of(false, true)) {
            HOOKS.clear();
            installDispatcher();
            try (Fixture fixture = new Fixture()) {
                fixture.enableOnWorker();
                com.nice.mm.host.homebar.ComposeHomeBar.failAttachAfterWriteOnce = attachAfterWrite;
                com.nice.mm.host.homebar.ComposeHomeBar.failMountOnce = !attachAfterWrite;
                MainTabUI mainTab = createHome(fixture);
                var failedRenderer = renderer();
                LauncherUIBottomTabView nativeBottom = bottom(mainTab);
                check("FAILED".equals(fixture.registry.states().get(OWNER)) && !fixture.errors.isEmpty(),
                        "Failed composition/partial attachment invalidates its production generation");
                check(nativeBottom.getVisibility() == android.view.View.VISIBLE
                                && nativeBottom.getChildCount() == 4
                                && ((Number) field(nativeBottom, "removals")).intValue() == 0,
                        "Failed mounting never removes original native children and leaves navigation visible");
                if (!attachAfterWrite) {
                    check(failedRenderer.nativeChildrenAtFailedMount == 4
                                    && failedRenderer.nativeVisibilityAtFailedMount == android.view.View.VISIBLE,
                            "At the exact failing mounted callback all native children and visibility remain intact");
                }
                check(failedRenderer.cleanupComplete() && failedRenderer.view().getParent() == null
                                && pager(mainTab).getAdapter().getCount() == 4
                                && pager(mainTab).liveLogicalPages().equals(NATIVE_PAGES),
                        "Failure after parent assignment fully disposes the retained renderer without changing native pages");
                fixture.disableOnMain();
                assertZero(fixture);
                com.nice.mm.host.homebar.ComposeHomeBar.reset();
            }
        }
        System.out.println("PASS production bootstrap/resume with null pager, create-after-host mount, exact pre-suppression mount failure snapshot and partial-parent-write rollback");
    }

    private static void workerDeferredCleanupWindow() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            MainTabUI mainTab = createHome(fixture);
            var retiring = renderer();
            int created = com.nice.mm.host.homebar.ComposeHomeBar.created.size();
            fixture.configuration.put(FloatingHomeBarSettings.ENABLED.id(), false);
            fixture.applyOnWorker();
            check("FAILED".equals(fixture.registry.states().get(OWNER))
                            && Handler.pending() == 1 && !retiring.cleanupComplete() && !retiring.callbacks.active()
                            && used(fixture.services, "cacheBytes", OWNER) == 256L
                            && used(fixture.services, "cacheEntries", OWNER) == 1L
                            && used(fixture.services, "capabilityLeases", OWNER) == 1L
                            && used(fixture.services, "ownedHandles", OWNER) > 0L,
                    "Worker close retains the generation, renderer and all graphics/lease charges until queued main cleanup");
            check(fixture.errors.isEmpty(), "The worker-to-main cleanup window is pending without an error: " + fixture.errors);
            fixture.configuration.put(FloatingHomeBarSettings.ENABLED.id(), true);
            fixture.applyOnWorker();
            check("FAILED".equals(fixture.registry.states().get(OWNER))
                            && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created
                            && Handler.pending() == 1 && !retiring.cleanupComplete()
                            && used(fixture.services, "cacheBytes", OWNER) == 256L
                            && used(fixture.services, "capabilityLeases", OWNER) == 1L && fixture.errors.isEmpty(),
                    "Reopening before main cleanup stays blocked, owned and silent without a second renderer or cleanup task");
            fixture.configuration.put(FloatingHomeBarSettings.ENABLED.id(), false);
            Handler.drain();
            check(retiring.cleanupComplete() && retiring.view().getParent() == null
                            && Handler.pending() == 0 && used(fixture.services, "cacheBytes", OWNER) == 0L
                            && used(fixture.services, "cacheEntries", OWNER) == 0L && fixture.errors.isEmpty(),
                    "Actual queued main disposal releases graphics without fabricating a cleanup error");
            fixture.applyOnWorker();
            check("DISABLED".equals(fixture.registry.states().get(OWNER)) && fixture.errors.isEmpty()
                            && bottom(mainTab).getChildCount() == 4
                            && bottom(mainTab).getVisibility() == android.view.View.VISIBLE,
                    "The control-worker retry completes the same generation and restores native navigation");
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS production worker-to-main cleanup window: silent pending, retained generation/graphics/lease, blocked reopen and final zero");
    }

    private static void deferredCleanupSignal() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            MainTabUI mainTab = createHome(fixture);
            var retiring = renderer();
            retiring.deferCloseUntilSignal = true;
            fixture.disableOnMain();
            check("FAILED".equals(fixture.registry.states().get(OWNER))
                            && !retiring.cleanupComplete() && !retiring.callbacks.active()
                            && used(fixture.services, "cacheBytes", OWNER) == 256L
                            && used(fixture.services, "ownedHandles", OWNER) > 0L,
                    "Cancelling a live renderer retains its graphics and owner charge until actual completion");
            check(fixture.errors.isEmpty(), "Signalled renderer disposal remains pending without an error: " + fixture.errors);
            check(Handler.pending() == 0, "Incomplete disposal does not arm polling or cleanup retries");
            retiring.finishClose();
            retiring.finishClose();
            check(Handler.pending() == 1 && !retiring.cleanupComplete()
                            && used(fixture.services, "cacheBytes", OWNER) == 256L,
                    "Repeated actual-completion signals merge into one queued main cleanup without premature release");
            Handler.drain();
            check(retiring.cleanupComplete() && retiring.view().getParent() == null
                            && used(fixture.services, "cacheBytes", OWNER) == 0L && Handler.pending() == 0,
                    "The signalled main cleanup releases the actual renderer reservation without polling");
            fixture.retryDisableOnMain();
            check("DISABLED".equals(fixture.registry.states().get(OWNER))
                            && bottom(mainTab).getChildCount() == 4
                            && bottom(mainTab).getVisibility() == android.view.View.VISIBLE,
                    "The existing control retry reconciles the completed owner with native navigation restored");
            check(fixture.errors.isEmpty(), "Pending disposal completion and reconciliation emit no error");
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS production delayed renderer termination: retained accounting, no polling, coalesced completion signal, actual main cleanup and existing control reconciliation");
    }

    private static void scrollNativePage(MainTabUI mainTab, int position) throws Throwable {
        Object adapter = pager(mainTab).getAdapter();
        Method scrolled = adapter.getClass().getDeclaredMethod("onPageScrolled", int.class, float.class, int.class);
        onMain(() -> invokeNative(scrolled, adapter, new Object[] {position, 0f, 0}));
    }

    private static void windowScopedAuxiliaryEvents() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.configuration.put(FloatingHomeBarSettings.AUTO_HIDE.id(), true);
            fixture.enableOnWorker();
            MainTabUI tabA = createHome(fixture);
            var rendererA = renderer();
            LauncherUI activityA = (LauncherUI) tabA.a;
            var taskbarA = new com.tencent.mm.plugin.taskbar.ui.b0(activityA);
            Method panel = com.tencent.mm.plugin.taskbar.ui.b0.class.getDeclaredMethod("m",
                    boolean.class, boolean.class, int.class, int.class);
            onMain(() -> invokeNative(panel, taskbarA, new Object[] {true, true, 0, 0}));
            check(taskbarA.opens == 1 && rendererA.state.recentHidden(),
                    "Opening recent apps without any header animation hides the owning bar");
            int openingUpdates = rendererA.updateCalls;
            onMain(() -> invokeNative(panel, taskbarA, new Object[] {true, false, 0, 0}));
            check(taskbarA.opens == 2 && rendererA.updateCalls == openingUpdates,
                    "Duplicate panel state does not republish");

            MainTabUI tabB = createHome(fixture);
            var rendererB = renderer();
            LauncherUI activityB = (LauncherUI) tabB.a;
            check(!rendererB.state.recentHidden(), "A newly created window does not inherit another window's recent hide");
            activityA.windowFocus = false;
            activityB.windowFocus = true;
            var taskbarB = new com.tencent.mm.plugin.taskbar.ui.b0(activityB);
            onMain(() -> invokeNative(panel, taskbarB, new Object[] {true, false, 0, 0}));
            check(rendererA.state.recentHidden() && rendererB.state.recentHidden(),
                    "Independent recent-use hide events update both owners only after their own event");

            Method closeRecent = com.tencent.mm.plugin.taskbar.ui.b0.class.getDeclaredMethod("n", boolean.class);
            onMain(() -> invokeNative(closeRecent, taskbarA, new Object[] {true}));
            check(taskbarA.closes == 1 && !rendererA.state.recentHidden() && rendererB.state.recentHidden(),
                    "Closing Activity A's recent-use panel does not reveal Activity B's bar");
            onMain(() -> invokeNative(panel, taskbarA, new Object[] {true, false, 0, 0}));
            int updatesBeforeClose = rendererA.updateCalls;
            onMain(() -> invokeNative(panel, taskbarA, new Object[] {false, false, 0, 0}));
            check(taskbarA.closes == 2 && rendererA.updateCalls == updatesBeforeClose + 1
                            && !rendererA.state.recentHidden() && rendererB.state.recentHidden(),
                    "Closing through the native dispatcher publishes the closed panel once");

            scrollNativePage(tabA, 1);
            check(!rendererA.state.recentHidden() && rendererB.state.recentHidden(),
                    "A retired page event clears only its own recent-use state");
            scrollNativePage(tabA, 0);
            scrollNativePage(tabB, 0);

            // Actual pager ancestry must win even when the inflater exposes an application context.
            var list = new com.tencent.mm.ui.conversation.ConversationListView(fixture.application);
            ((android.view.ViewGroup)field(tabA, "mViewPager")).addView(list);
            list.addView(new android.view.View(activityA));
            Method listState = com.tencent.mm.ui.conversation.ConversationListView.class.getDeclaredMethod(
                    "onScrollStateChanged", android.widget.AbsListView.class, int.class);
            Method listScroll = com.tencent.mm.ui.conversation.ConversationListView.class.getDeclaredMethod(
                    "onScroll", android.widget.AbsListView.class, int.class, int.class, int.class);
            onMain(() -> {
                invokeNative(listState, list, new Object[] {list, 1});
                invokeNative(listScroll, list, new Object[] {list, 0, 1, 10});
                invokeNative(listScroll, list, new Object[] {list, 1, 1, 10});
            });
            check(rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                    "Background Activity A list/state callbacks cannot hide focused Activity B's bar");

            scrollNativePage(tabA, 1);
            scrollNativePage(tabA, 0);
            var recycler = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(fixture.application);
            ((android.view.ViewGroup)field(tabA, "mViewPager")).addView(recycler);
            recycler.addView(new android.view.View(activityA));
            var recyclerOwner = new po5.y();
            Method recyclerScroll = po5.y.class.getDeclaredMethod("onScrolled",
                    androidx.recyclerview.widget.RecyclerView.class, int.class, int.class);
            Method recyclerState = po5.y.class.getDeclaredMethod("onScrollStateChanged",
                    androidx.recyclerview.widget.RecyclerView.class, int.class);
            onMain(() -> {
                // AndroidX writes the live state before dispatching listener callbacks. Exercise
                // the consumed-dy observer without first delivering the separate state callback.
                recycler.scrollState = 1;
                invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, 0});
            });
            check(!rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                    "A dragging callback with zero consumed dy changes neither window");
            onMain(() -> invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, 1}));
            check(rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                    "A live RecyclerView drag hides the owning home bar without a prior state callback");
            onMain(() -> invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, -1}));
            check(!rendererA.state.scrollHidden(), "Negative consumed dy restores the same window's bar");
            for (boolean hidden : new boolean[] {false, true}) {
                onMain(() -> {
                    recycler.scrollState = 1;
                    invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, hidden ? 1 : -1});
                });
                for (int state : new int[] {2, 0}) {
                    for (int dy : new int[] {1, -1}) {
                        onMain(() -> {
                            // Do not deliver a separate stop callback: the live state must override
                            // any previously retained dragging identity in either direction.
                            recycler.scrollState = state;
                            invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, dy});
                        });
                        check(rendererA.state.scrollHidden() == hidden && !rendererB.state.scrollHidden(),
                                "Settling/idle consumed dy preserves visible and hidden states without a state callback: "
                                        + state + "/" + dy + "/" + hidden);
                    }
                }
            }
            onMain(() -> {
                recycler.scrollState = 1;
                invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, -1});
                recycler.scrollState = 0;
                invokeNative(recyclerState, recyclerOwner, new Object[] {recycler, 0});
                invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, 1});
            });
            check(!rendererA.state.scrollHidden(), "Idle layout replay cannot hide the bar");

            // Deliberately conflicting Activity context: the actual B pager ancestry must win.
            var recyclerB = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(activityA);
            ((android.view.ViewGroup)field(tabB, "mViewPager")).addView(recyclerB);
            var recyclerOwnerB = new po5.y();
            onMain(() -> {
                recyclerB.scrollState = 1;
                invokeNative(recyclerScroll, recyclerOwnerB, new Object[] {recyclerB, 0, 1});
            });
            check(!rendererA.state.scrollHidden() && rendererB.state.scrollHidden(),
                    "B pager ancestry wins over A context and hides only B");
            onMain(() -> {
                recycler.scrollState = 1;
                invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, 1});
                invokeNative(recyclerScroll, recyclerOwnerB, new Object[] {recyclerB, 0, -1});
            });
            check(rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                    "B negative consumed dy restores only B while A remains hidden");

            var orphanRecycler = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(fixture.application);
            var foreignRecycler = new com.tencent.mm.ui.conversation.recycler.ConversationRecyclerView(new LauncherUI());
            for (var unowned : List.of(orphanRecycler, foreignRecycler)) {
                for (int dy : new int[] {1, -1}) {
                    onMain(() -> {
                        unowned.scrollState = 1;
                        invokeNative(recyclerScroll, recyclerOwner, new Object[] {unowned, 0, dy});
                    });
                    check(rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                            "A live drag without pager or registered Activity ownership changes neither window");
                }
            }
            onMain(() -> invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, -1}));
            check(!rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                    "A negative consumed dy restores only A after unrelated list callbacks");
            // These production hooks observe conversation lists only, never contacts/discover/me.
            // Keep live DRAGGING here so the page guard, not the idle-state guard, is tested.
            for (int page : new int[] {1, 2, 3}) {
                scrollNativePage(tabA, page);
                onMain(() -> {
                    invokeNative(listState, list, new Object[] {list, 1});
                    invokeNative(listScroll, list, new Object[] {list, 3, 1, 10});
                    recycler.scrollState = 1;
                    invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, 30});
                });
                check(!rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                        "Inactive conversation live-drag callbacks cannot hide contacts/discover/me or the peer window");
            }
            scrollNativePage(tabA, 0);
            onMain(() -> invokeNative(recyclerScroll, recyclerOwner, new Object[] {recycler, 0, 1}));
            check(rendererA.state.scrollHidden() && !rendererB.state.scrollHidden(),
                    "Returning home accepts live consumed dy without a new state callback");
            fixture.disableOnMain();
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS two-window recent-use/list/recycler callbacks: live dragging without state callback, zero dy, settling/idle preservation, pager-over-context identity, unowned rejection, inactive-page guard and independent close");
    }

    private static void twoWindowMountFailureIsolation() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            MainTabUI tabA = createHome(fixture);
            var rendererA = renderer();
            int hooks = HOOKS.size();
            LauncherUI activityB = new LauncherUI();
            MainTabUI tabB = activityB.getHomeUI().getMainTabUI();
            com.nice.mm.host.homebar.ComposeHomeBar.failMountOnce = true;
            onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), tabB, new Object[0]));
            Handler.drain();
            var failed = renderer();
            check("ENABLED".equals(fixture.registry.states().get(OWNER)) && rendererA.callbacks.active()
                            && !failed.callbacks.active() && failed.cleanupComplete() && failed.view().getParent() == null
                            && HOOKS.size() == hooks && used(fixture.services, "cacheBytes", OWNER) == 256L,
                    "Second-window mount failure cleans only that session and keeps the active owner charged correctly");
            check(bottom(tabB).getChildCount() == 4 && bottom(tabB).getVisibility() == android.view.View.VISIBLE
                            && pager(tabA).getAdapter().getCount() == 4,
                    "Failed second-window composition restores B's native UI and leaves A's adapter intact");
            onMain(() -> fixture.application.resume(activityB));
            Handler.drain();
            var recovered = renderer();
            check(recovered != failed && recovered.compositionReady && recovered.view().getParent() != null
                            && rendererA.callbacks.active() && "ENABLED".equals(fixture.registry.states().get(OWNER))
                            && used(fixture.services, "cacheBytes", OWNER) == 512L,
                    "A later Activity resume retries B without reinstalling or replacing A");
            fixture.disableOnMain();
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS second-window mount failure: B rolls back locally, A stays active, later resume recovers B, exact shared hooks/accounting preserved");
    }

    private static void secondWindowGraphicsRefusalIsIsolated() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            MainTabUI tabA = createHome(fixture);
            var rendererA = renderer();
            int hooks = HOOKS.size();
            LauncherUI activityB = new LauncherUI();
            MainTabUI tabB = activityB.getHomeUI().getMainTabUI();
            com.nice.mm.host.homebar.ComposeHomeBar.failReserveOnce = true;
            onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), tabB, new Object[0]));
            Handler.drain();
            check("ENABLED".equals(fixture.registry.states().get(OWNER)) && rendererA.callbacks.active()
                            && HOOKS.size() == hooks && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == 1
                            && used(fixture.services, "cacheBytes", OWNER) == 256L,
                    "Second-window ResourceBudget refusal rolls back only B and preserves A's exact charge/hooks");
            check(bottom(tabB).getChildCount() == 4 && bottom(tabB).getVisibility() == android.view.View.VISIBLE
                            && pager(tabA).getAdapter().getCount() == 4 && !fixture.errors.isEmpty(),
                    "Rejected second renderer leaves native B visible, A navigable and the refusal reportable");
            onMain(() -> rendererA.callbacks.select(3));
            check(pager(tabA).getCurrentItem() == 3 && rendererA.state.targetIndex() == 3,
                    "Existing A navigation remains live after B's graphics reservation is rejected");
            fixture.disableOnMain();
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS second-window graphics ResourceBudget rejection: failed lease rollback, B native restore and uninterrupted A hooks/navigation/charge");
    }

    private static void firstWindowGraphicsRefusalStaysRecoverable() throws Throwable {
        for (int cycle=0; cycle<20; cycle++) {
            HOOKS.clear(); installDispatcher();
            try (Fixture fixture=new Fixture()) {
                fixture.enableOnWorker();
                int[] recoveries={0};
                fixture.services.setRecovery(()->recoveries[0]++);
                int hooks=HOOKS.size();
                LauncherUI activity=new LauncherUI();
                MainTabUI tab=activity.getHomeUI().getMainTabUI();
                ResourceBudget budget=(ResourceBudget)field(fixture.services,"cacheBytes");
                try (AutoCloseable pressure=budget.reserve(OWNER,136L*1024*1024)) {
                    onMain(()->invokeNative(MainTabUI.class.getDeclaredMethod("d"),tab,new Object[0]));
                    Handler.drain();
                    check("ENABLED".equals(fixture.registry.states().get(OWNER)) && recoveries[0]==0
                                    && HOOKS.size()==hooks && com.nice.mm.host.homebar.ComposeHomeBar.created.isEmpty(),
                            "First-window admission refusal keeps the installed owner; no immediate generation retry");
                    check(bottom(tab).getChildCount()==4 && bottom(tab).getVisibility()==android.view.View.VISIBLE
                                    && budget.used(OWNER)==136L*1024*1024,
                            "Failed renderer preserves native navigation and every pre-existing byte charge");
                }
                onMain(()->fixture.application.start(activity)); Handler.drain();
                check(renderer().callbacks.active() && renderer().compositionReady && recoveries[0]==0
                                && used(fixture.services,"cacheBytes",OWNER)==256L && HOOKS.size()==hooks,
                        "After pressure drains, a real STARTED event recovers without reinstalling hooks");
                fixture.disableOnMain(); assertZero(fixture);
            }
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS first-window real byte-budget refusal: 20 cycles, unchanged generation/hooks/native UI, no retry loop, STARTED recovery and zero residue");
    }
    private static void thirdWindowCapacityIsIsolated() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            MainTabUI tabA = createHome(fixture);
            var rendererA = renderer();
            MainTabUI tabB = createHome(fixture);
            var rendererB = renderer();
            int hooks = HOOKS.size();
            check(used(fixture.services, "cacheBytes", OWNER) == 512L, "Two admitted windows pay two renderer reservations");

            LauncherUI activityC = new LauncherUI();
            MainTabUI tabC = activityC.getHomeUI().getMainTabUI();
            onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), tabC, new Object[0]));
            Handler.drain();
            check("ENABLED".equals(fixture.registry.states().get(OWNER)) && HOOKS.size() == hooks
                            && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == 2
                            && rendererA.callbacks.active() && rendererB.callbacks.active(),
                    "A third window is refused locally without aborting the shared generation");
            check(bottom(tabC).getChildCount() == 4 && bottom(tabC).getVisibility() == android.view.View.VISIBLE
                            && used(fixture.services, "cacheBytes", OWNER) == 512L,
                    "Capacity refusal leaves C's native bar intact and allocates no renderer resources");
            onMain(() -> fixture.application.destroy(activityC));
            check("ENABLED".equals(fixture.registry.states().get(OWNER)) && rendererA.callbacks.active()
                            && rendererB.callbacks.active() && HOOKS.size() == hooks,
                    "Destroying an unowned over-capacity Activity cannot affect existing sessions");
            onMain(() -> rendererA.callbacks.select(1));
            onMain(() -> rendererB.callbacks.select(2));
            check(pager(tabA).getCurrentItem() == 1 && pager(tabB).getCurrentItem() == 2,
                    "Both admitted windows remain navigable after capacity rejection");
            fixture.disableOnMain();
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS third-window capacity rejection: no generation failure, no extra renderer/charge, A/B state and hooks remain intact through C destroy");
    }

    private static void windowRetirementWithSurvivor() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            MainTabUI survivorTab = createHome(fixture);
            var survivor = renderer();
            var survivorBottom = bottom(survivorTab);
            var survivorContent = (ViewGroup) pager(survivorTab).getParent();
            var oldContents = new ArrayList<ViewGroup>();
            var oldBottoms = new ArrayList<LauncherUIBottomTabView>();
            int hookCount = HOOKS.size();
            for (int cycle = 0; cycle < 20; cycle++) {
                LauncherUI retiringActivity = new LauncherUI();
                MainTabUI retiringTab = retiringActivity.getHomeUI().getMainTabUI();
                ViewGroup originalContent = (ViewGroup) retiringActivity.getWindow().getDecorView();
                originalContent.setClipChildren(true);
                originalContent.setClipToPadding(true);
                onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), retiringTab, new Object[0]));
                Handler.drain();
                var retiring = renderer();
                var originalBottom = bottom(retiringTab);
                oldContents.add(originalContent);
                oldBottoms.add(originalBottom);
                check(retiring != survivor && retiring.compositionReady
                                && used(fixture.services, "cacheBytes", OWNER) == 512L,
                        "Two independent windows hold their actual renderer reservations in cycle " + cycle);
                retiring.deferCloseUntilSignal = true;
                int errors = fixture.errors.size();
                onMain(() -> fixture.application.destroy(retiringActivity));
                check("ENABLED".equals(fixture.registry.states().get(OWNER))
                                && !retiring.callbacks.active() && survivor.callbacks.active()
                                && !retiring.cleanupComplete() && survivor.compositionReady
                                && used(fixture.services, "cacheBytes", OWNER) == 512L,
                        "A retiring window keeps its charge while the same owner and peer remain enabled");
                onMain(() -> {
                    retiring.callbacks.select(1);
                    retiring.callbacks.failure(new IllegalStateException("late retired-window renderer fixture"));
                });
                check(fixture.errors.size() == errors && survivor.callbacks.active()
                                && "ENABLED".equals(fixture.registry.states().get(OWNER)) && HOOKS.size() == hookCount,
                        "Retired-window callbacks cannot invalidate or reinstall the surviving window");
                retiring.finishClose();
                retiring.finishClose();
                check(Handler.pending() == 1, "Retired-window completion uses one bounded main cleanup slot");
                Handler.drain();
                check(retiring.cleanupComplete() && retiring.view().getParent() == null
                                && used(fixture.services, "cacheBytes", OWNER) == 256L
                                && survivor.callbacks.active() && Handler.pending() == 0,
                        "Signalled retirement releases only the old window while the peer remains live");
                for (int index = 0; index < oldContents.size(); index++) {
                    check(oldContents.get(index).getClipChildren() && oldContents.get(index).getClipToPadding()
                                    && oldBottoms.get(index).getVisibility() == android.view.View.VISIBLE
                                    && oldBottoms.get(index).getChildCount() == 4,
                            "Strongly retained old native content/visibility claims restore after cycle " + cycle);
                }
                check(!survivorContent.getClipChildren() && !survivorContent.getClipToPadding()
                                && survivorBottom.getVisibility() == android.view.View.GONE
                                && survivor.view().getParent() == survivorContent,
                        "Retiring old windows never restores or detaches the survivor's native resources");
                onMain(() -> survivor.callbacks.select(2));
                check(pager(survivorTab).getCurrentItem() == 2 && survivor.state.targetIndex() == 2,
                        "Surviving fixed-page navigation stays functional in retirement cycle " + cycle);
            }
            LauncherUI failingActivity = new LauncherUI();
            MainTabUI failingTab = failingActivity.getHomeUI().getMainTabUI();
            onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), failingTab, new Object[0]));
            Handler.drain();
            var failingRenderer = renderer();
            failingRenderer.throwCloseOnce = true;
            int errorsBeforeFailure = fixture.errors.size();
            onMain(() -> fixture.application.destroy(failingActivity));
            check("ENABLED".equals(fixture.registry.states().get(OWNER)) && survivor.callbacks.active()
                            && !failingRenderer.callbacks.active() && !failingRenderer.cleanupComplete()
                            && used(fixture.services, "cacheBytes", OWNER) == 512L
                            && fixture.errors.size() == errorsBeforeFailure + 1 && Handler.pending() == 1,
                    "One retiring renderer exception is reported and retained without invalidating its survivor");
            Handler.drain();
            check(failingRenderer.cleanupComplete() && failingRenderer.view().getParent() == null
                            && used(fixture.services, "cacheBytes", OWNER) == 256L
                            && "ENABLED".equals(fixture.registry.states().get(OWNER))
                            && survivor.callbacks.active() && HOOKS.size() == hookCount,
                    "A bounded retirement retry releases only the failed window and leaves the live peer untouched");
            check(fixture.errors.size() == errorsBeforeFailure + 1,
                    "Successful retirement retry does not duplicate the original cleanup report");
            check(fixture.errors.size() == 1, "Only the injected retiring-window cleanup exception was reported: " + fixture.errors);
            fixture.disableOnMain();
            assertZero(fixture);
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS production two-window retirement: 20 strongly retained old native trees, restored per-window mutations, inactive late failures, signalled cleanup and uninterrupted peer navigation/accounting");
    }

    private static void renderingFailureRetiresOnlyItsWindow(boolean capacity) throws Throwable {
        for (int cycle = 0; cycle < 20; cycle++) {
            HOOKS.clear();
            installDispatcher();
            try (Fixture fixture = new Fixture()) {
                fixture.enableOnWorker();
                MainTabUI survivorTab = createHome(fixture);
                var survivor = renderer();
                LauncherUI activity = new LauncherUI();
                MainTabUI failingTab = activity.getHomeUI().getMainTabUI();
                onMain(() -> invokeNative(MainTabUI.class.getDeclaredMethod("d"), failingTab, new Object[0]));
                Handler.drain();
                var failing = renderer();
                int hooks = HOOKS.size();
                int created = com.nice.mm.host.homebar.ComposeHomeBar.created.size();
                int errors = fixture.errors.size();
                var cause = new IllegalStateException("LayoutNode should be attached to an owner");
                final RuntimeException failure;
                if (capacity) {
                    try {
                        failing.callbacks.reserve(136L * 1024 * 1024);
                        throw new AssertionError("Expected real production graphics budget refusal");
                    } catch (java.util.concurrent.RejectedExecutionException rejected) {
                        failure = rejected;
                    }
                } else failure = new com.nice.mm.runtime.host.homebar.HomeBarUi.RenderingFailure(cause);
                onMain(() -> failing.callbacks.failure(failure));
                check(!failing.callbacks.active() && failing.closeCalls == 0 && Handler.pending() == 1,
                        "Draw failure invalidates immediately but never disposes inside the draw callback");
                check(fixture.errors.size() == errors + 1 && fixture.errors.get(errors) == failure
                                && (capacity || failure.getCause() == cause),
                        "One original cause is preserved for the failed window");
                onMain(() -> failing.callbacks.failure(failure));
                check(fixture.errors.size() == errors + 1 && Handler.pending() == 1,
                        "Late callbacks cannot report or schedule the same failed renderer again");
                Handler.drain();
                check(failing.cleanupComplete() && failing.view().getParent() == null
                                && bottom(failingTab).getChildCount() == 4
                                && bottom(failingTab).getVisibility() == android.view.View.VISIBLE,
                        "Deferred cleanup restores the failed window's complete native bottom bar");
                check(survivor.callbacks.active() && HOOKS.size() == hooks
                                && used(fixture.services, "cacheBytes", OWNER) == 256L
                                && "ENABLED".equals(fixture.registry.states().get(OWNER))
                                && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created,
                        "No automatic reinstall loop, peer teardown, hook loss or false resource release");
                onMain(() -> survivor.callbacks.select(3));
                check(pager(survivorTab).getCurrentItem() == 3,
                        "Unaffected window remains navigable after its peer's drawing failure");
                fixture.disableOnMain();
                assertZero(fixture);
            }
            com.nice.mm.host.homebar.ComposeHomeBar.reset();
        }
        System.out.println("PASS production owner draw/resource-failure retirement: 20 two-window cycles, deferred native restoration, preserved cause, no reinstall loop, late callbacks and peer isolation");
    }

    @SuppressWarnings("unchecked")
    private static void coldRegistrationOrder() throws Throwable {
        // Real binding/registry ordering; installer bodies are explicit event-trace doubles.
        // Actual owner install/cleanup/host execution remains covered by the suites below.
        for (int round = 0; round < 20; round++) {
            try (Fixture fixture = new Fixture(); FeatureRegistry registry = new FeatureRegistry(
                    fixture.schema, fixture.services, "com.tencent.mm", fixture.errors::add)) {
                RuntimeFeatures.register(registry, fixture.application);
                List<String> catalog = FeatureDefinitions.all().stream().map(item -> item.id()).toList();
                List<String> expected = new ArrayList<>(catalog);
                expected.remove(OWNER); expected.add(0, OWNER);
                expected.remove(com.nice.mm.core.feature.DpiSettings.ID);
                expected.add(0, com.nice.mm.core.feature.DpiSettings.ID);
                Map<String, com.nice.mm.core.feature.FeatureDefinition> definitions =
                        (Map<String, com.nice.mm.core.feature.FeatureDefinition>) field(registry, "definitions");
                check(new ArrayList<>(definitions.keySet()).equals(expected),
                        "Density prerequisite precedes first-visible navigation, preserving every other relative order");
                check(FeatureDefinitions.all().stream().map(item -> item.id()).toList().equals(catalog),
                        "Runtime priority never reorders the settings catalog");
                List<String> selected = List.of(com.nice.mm.core.feature.DpiSettings.ID, OWNER, "message_bubble", "home_text_color", "message_text_color");
                Map<String, FeatureRegistry.Installer> installers =
                        (Map<String, FeatureRegistry.Installer>) field(registry, "installers");
                List<String> events = new ArrayList<>();
                Map<String, Object> config = new HashMap<>(fixture.schema.defaults());
                for (var definition : FeatureDefinitions.all()) {
                    if (selected.contains(definition.id()))
                        definition.activationSwitches().forEach(key -> config.put(key.id(), true));
                    // This suite tests registry order, not unrelated native installers. Include
                    // always-installed base hooks and the default-on shortcut in the same trace.
                    installers.put(definition.id(), context -> events.add(definition.id()));
                }
                List<String> enabled = expected.stream()
                        .filter(id -> definitions.get(id).requiresInstallation(config)).toList();
                check(selected.size() == 5 && enabled.containsAll(selected),
                        "DPI prerequisite and all three existing preceding features are included");
                check(enabled.contains(com.nice.mm.core.feature.ChatToolbarSettings.ID)
                                && enabled.contains(com.nice.mm.core.feature.QuickSettingsSettings.ID),
                        "Production base toolbar hooks and default-on shortcut remain in the registration trace");
                List<String> admitted = enabled.stream().filter(id -> definitions.get(id).requirements().contracts()
                        .stream().allMatch(r -> !r.required() || ENV.supports(r.capability()))).toList();
                check(admitted.containsAll(selected) && admitted.contains(com.nice.mm.core.feature.QuickSettingsSettings.ID),
                        "Prioritized display owners and shortcut must be admitted");
                if (ENV.profile() == com.nice.mm.core.host.HostProfile.V8078_3180)
                    check(admitted.equals(enabled), "The complete prior graph must stay eligible");
                registry.apply(config, ENV);
                check(events.equals(admitted), "Real registry apply honors first-visible installation order");
                registry.apply(config, ENV);
                check(events.equals(admitted), "Unchanged settings never reinstall the prioritized feature");
                config.put(FloatingHomeBarSettings.ENABLED.id(), false);
                registry.apply(config, ENV);
                check(events.equals(admitted), "Turning the bar off does not reinstall another feature");
                check(fixture.errors.isEmpty(), "Priority introduces no registration or capacity failure");
            }
        }
        System.out.println("PASS actual RuntimeFeatures/FeatureRegistry priority: 20 cycles, catalog and other relative order preserved, off/unchanged independent; installer bodies are trace doubles");
    }
    private static void coldStartedRecovery() throws Throwable {
        for (boolean attached : List.of(false, true)) for (int round = 0; round < 20; round++) {
            HOOKS.clear(); installDispatcher();
            try (Fixture fixture = new Fixture()) {
                LauncherUI activity = new LauncherUI();
                MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
                // Native hierarchy already created before the module's install callback.
                // Deliberately bypass the not-yet-installed native-create interception.
                onMain(() -> mainTab.d());
                activity.metrics.bounds = new android.graphics.Rect(0, 0, 1440, 3120);
                pager(mainTab).layout(0, 0, 0, 0);
                com.nice.mm.host.homebar.ComposeHomeBar.useAppGraphics = true;
                pager(mainTab).attached = attached;
                check(pager(mainTab).isAttachedToWindow() == attached, "Explicit platform attachment flag matches scenario");
                fixture.enableOnWorker();
                Handler.drain();
                check(com.nice.mm.host.homebar.ComposeHomeBar.created.isEmpty(),
                        "No resumed Activity is invented by bootstrap");
                onMain(() -> fixture.application.start(activity));
                var bar = renderer();
                check(bar.compositionReady && bar.mountedCalls == 1 && bar.view().getParent() != null
                                && bottom(mainTab).getVisibility() == android.view.View.GONE
                                && bottom(mainTab).getChildCount() == 0,
                        "STARTED recovers existing native hierarchy before RESUMED or attachment");
                onMain(() -> {
                    var source = pager(mainTab);
                    source.layout(0, 0, 1440, 3120);
                    check(bar.graphics.checkSource(source.getWidth(), source.getHeight()),
                            "First full pager frame must not retire the installed window");
                });
                Handler.drain();
                check(bar.callbacks.active() && fixture.errors.isEmpty() && bar.closeCalls == 0
                                && bottom(mainTab).getVisibility() == android.view.View.GONE,
                        "First layout keeps floating navigation without menu, config refresh or resume");
                int hooks = HOOKS.size();
                onMain(() -> {fixture.application.start(activity);fixture.application.resume(activity);});
                Handler.drain();
                check(renderer() == bar && bar.mountedCalls == 1 && HOOKS.size() == hooks
                                && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == 1,
                        "Repeated STARTED/RESUMED does not create, mount, or hook twice");
                fixture.disableOnMain();
                check(bottom(mainTab).getChildCount() == 4
                                && bottom(mainTab).getVisibility() == android.view.View.VISIBLE,
                        "Closing a pre-attachment session restores all native navigation");
                assertZero(fixture);
                onMain(() -> {fixture.application.start(activity);fixture.application.resume(activity);});
                check(com.nice.mm.host.homebar.ComposeHomeBar.created.size() == 1
                                && fixture.errors.isEmpty(), "Closed lifecycle callbacks cannot remount");
                com.nice.mm.host.homebar.ComposeHomeBar.reset();
            }
        }
        System.out.println("PASS production STARTED recovery: 40 attached/unattached cycles, pre-RESUMED mount, repeated callbacks, native restoration, no resources or late remount; renderer is explicit double");
    }
    private static void fullImmersiveInstallation() throws Throwable {
        installDispatcher();
        String immersive = "four_page_immersive";
        Map<String, String> switches = Map.of(OWNER, FloatingHomeBarSettings.ENABLED.id(),
                immersive, com.nice.mm.core.feature.ImmersiveSettings.ENABLE.id());
        Method changed = com.tencent.mm.plugin.taskbar.ui.b0.class.getDeclaredMethod(
                "m", boolean.class, boolean.class, int.class, int.class);
        Method closed = com.tencent.mm.plugin.taskbar.ui.b0.class.getDeclaredMethod("n", boolean.class);
        for (boolean homeFirst : new boolean[] {true, false})
            for (boolean closeHomeFirst : new boolean[] {true, false})
                for (int round = 0; round < 20; round++) {
                    try (Fixture fixture = new Fixture()) {
                        var definition = FeatureDefinitions.all().stream()
                                .filter(item -> item.id().equals(immersive)).findFirst().orElseThrow();
                        fixture.registry.register(definition, context ->
                                com.nice.mm.runtime.features.home.ImmersiveFeature.install(context, fixture.application));
                        // A non-entry image enables the real full hook installer without starting
                        // image IO or inventing a resumed Activity in this installer regression.
                        fixture.configuration.put("four_page_immersive.contacts",
                                "nice-media:" + "a".repeat(64) + ".png");
                        for (String id : homeFirst ? List.of(OWNER, immersive) : List.of(immersive, OWNER)) {
                            fixture.configuration.put(switches.get(id), true);
                            fixture.applyOnWorker();
                            Handler.drain();
                            check("ENABLED".equals(fixture.registry.states().get(id)),
                                    "Real full installer failed: " + fixture.registry.states() + " " + fixture.errors);
                        }
                        check(fixture.errors.isEmpty(), "No full installation errors: " + fixture.errors);
                        var changedHook = HOOKS.get(changed);
                        var closedHook = HOOKS.get(closed);
                        check(changedHook != null && closedHook != null,
                                "Both exact native recent-task entry points installed once");
                        check(used(fixture.services, "afterSubscriptions", OWNER) == 10L,
                                "Home bar pays all ten read-only success-observation subscriptions");
                        check(!SharedHomeBarTargets.accepts(changed, OWNER)
                                        && !SharedHomeBarTargets.accepts(closed, immersive),
                                "Pure observations do not gain modification-sharing permission");
                        var taskbar = new com.tencent.mm.plugin.taskbar.ui.b0(fixture.application);
                        onMain(() -> invokeNative(changed, taskbar, new Object[] {true, false, 0, 0}));
                        onMain(() -> invokeNative(closed, taskbar, new Object[] {false}));
                        check(taskbar.opens == 1 && taskbar.closes == 1 && !taskbar.P,
                                "Each host task transition executes exactly once with original arguments");
                        String first = closeHomeFirst ? OWNER : immersive;
                        String last = closeHomeFirst ? immersive : OWNER;
                        fixture.configuration.put(switches.get(first), false);
                        fixture.applyOnWorker();
                        Handler.drain();
                        fixture.applyOnWorker();
                        check("DISABLED".equals(fixture.registry.states().get(first))
                                        && "ENABLED".equals(fixture.registry.states().get(last)),
                                "Closing either real owner retains its peer");
                        check(HOOKS.get(changed) == changedHook && HOOKS.get(closed) == closedHook,
                                "Peer close retains original physical observation hooks");
                        onMain(() -> invokeNative(changed, taskbar, new Object[] {true, false, 0, 0}));
                        onMain(() -> invokeNative(closed, taskbar, new Object[] {false}));
                        check(taskbar.opens == 2 && taskbar.closes == 2,
                                "Remaining owner still permits one original host call");
                        fixture.configuration.put(switches.get(last), false);
                        fixture.applyOnWorker();
                        Handler.drain();
                        fixture.applyOnWorker();
                        assertZero(fixture);
                        for (String id : List.of(OWNER, immersive))
                            for (String resource : List.of("handles", "ownedHandles", "capabilityLeases",
                                    "cacheBytes", "cacheEntries", "afterSubscriptions"))
                                check(used(fixture.services, resource, id) == 0L,
                                        "Full-install cleanup releases " + id + " " + resource);
                        check(fixture.errors.isEmpty(), "No complete install/close errors: " + fixture.errors);
                    }
                }
        System.out.println("PASS real full immersive + home-bar installers: both enable/close orders x20 (80 cycles), exact taskbar m/n success observations, single host execution and physical identity, independent cleanup and zero quotas; JVM platform bodies, not ART/pixels");
    }

    private static void emptyIconRequestAdvancesPendingWindow() throws Throwable {
        HOOKS.clear();
        installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            var activeOwnerField = com.nice.mm.runtime.host.homebar.HomeBarOwner.class.getDeclaredField("activeOwner");
            activeOwnerField.setAccessible(true);
            Object owner = activeOwnerField.get(null);
            var context = (com.nice.mm.core.feature.FeatureContext) field(owner, "context");
            var resources = (HomeBarRenderResources) field(owner, "renderResources");
            List<Object> delivered = new ArrayList<>();
            var loader = new HomeBarIconLoader(context, fixture.application, resources,
                    (window, generation, icons) -> delivered.add(window), () -> { });
            Class<?> requestType = Class.forName(HomeBarIconLoader.class.getName() + "$Request");
            var constructor = requestType.getDeclaredConstructor(Object.class);
            constructor.setAccessible(true);
            Object stale = constructor.newInstance("retired-window");
            Object pending = constructor.newInstance("surviving-window");
            var generation = requestType.getDeclaredField("generation");
            generation.setAccessible(true);
            generation.setLong(stale, 2L);
            generation.setLong(pending, 1L);
            var isPending = requestType.getDeclaredField("pending");
            isPending.setAccessible(true);
            isPending.setBoolean(pending, true);
            @SuppressWarnings("unchecked") Map<Object, Object> requests = (Map<Object, Object>) field(loader, "requests");
            requests.put("retired-window", stale);
            requests.put("surviving-window", pending);
            Method finish = HomeBarIconLoader.class.getDeclaredMethod("finishWithoutTask", requestType, long.class);
            finish.setAccessible(true);
            finish.invoke(loader, stale, 1L); // Deliberately stale: completion must still pump the peer.
            Handler.drain();
            check(delivered.equals(List.of("surviving-window")),
                    "A stale empty-icon completion still pumps and delivers the other window's pending empty request: "
                            + delivered);
            loader.close();
            check(loader.cleanupComplete(), "Empty-only loader closes without task or graphics debt");
            fixture.disableOnMain();
            assertZero(fixture);
        }
        System.out.println("PASS HomeBarIconLoader empty-reference pump: stale first-window completion delivers second-window pending result; explicit JVM Handler/Owner doubles");
    }

    private record IconDelivery(Object window, long generation, List<String> references) { }

    /** Real loader/context/central budgets; only descriptor data and Android decoding are synthetic. */
    private static final class IconLoaderFixture implements AutoCloseable {
        final Fixture fixture = new Fixture();
        final com.nice.mm.core.feature.FeatureContext context;
        final HomeBarRenderResources resources;
        final List<IconDelivery> deliveries = new ArrayList<>();
        final java.util.concurrent.Semaphore exits = new java.util.concurrent.Semaphore(0);
        final HomeBarIconLoader loader;
        final int opened = android.os.ParcelFileDescriptor.fixtureOpened.get();
        final int closed = android.os.ParcelFileDescriptor.fixtureClosed.get();

        IconLoaderFixture() throws Throwable {
            HOOKS.clear();
            installDispatcher();
            android.content.ContentResolver.descriptorImages.clear();
            fixture.enableOnWorker();
            Handler.drain();
            var active = com.nice.mm.runtime.host.homebar.HomeBarOwner.class.getDeclaredField("activeOwner");
            active.setAccessible(true);
            Object owner = active.get(null);
            context = (com.nice.mm.core.feature.FeatureContext) field(owner, "context");
            resources = (HomeBarRenderResources) field(owner, "renderResources");
            loader = new HomeBarIconLoader(context, fixture.application, resources, (window, generation, icons) -> {
                check(Looper.myLooper() == Looper.getMainLooper(), "Icon ownership is delivered on main");
                deliveries.add(new IconDelivery(window, generation, List.copyOf(icons.keySet())));
                com.nice.mm.runtime.host.homebar.HomeBarUi.releaseIcons(icons);
            }, () -> {
                if (Looper.myLooper() != Looper.getMainLooper()) exits.release();
            });
            graphics(0, 0);
        }

        android.graphics.BitmapFactory.DescriptorImage image(char token, int size, boolean blocked) {
            var image = new android.graphics.BitmapFactory.DescriptorImage(size, size,
                    new android.graphics.Bitmap(size, size, 0));
            if (blocked) image.decodeRelease = new java.util.concurrent.CountDownLatch(1);
            android.content.ContentResolver.descriptorImages.put(
                    com.nice.mm.runtime.config.PaymentMediaStore.uriForReference(reference(token)).toString(), image);
            return image;
        }

        int tasks() throws Exception {
            var tasks = (com.nice.mm.core.lifecycle.TaskOwner) field(context, "tasks");
            return tasks == null ? 0 : tasks.size();
        }

        void exited() throws InterruptedException {
            check(exits.tryAcquire(5, java.util.concurrent.TimeUnit.SECONDS), "Admitted icon task actually exits");
        }

        void graphics(long entries, long bytes) throws Exception {
            check(used(fixture.services, "cacheEntries", OWNER) == entries
                            && used(fixture.services, "cacheBytes", OWNER) == bytes
                            && resources.outstanding() == entries,
                    "Real graphics accounting: entries=" + entries + ", bytes=" + bytes);
        }

        void descriptors(int count) {
            check(android.os.ParcelFileDescriptor.fixtureOpened.get() - opened == count
                            && android.os.ParcelFileDescriptor.fixtureClosed.get() - closed == count,
                    "Every bounds/decode descriptor closes exactly once");
        }

        void finish() throws Throwable {
            onMain(loader::close);
            check(loader.cleanupComplete() && tasks() == 0, "Loader has no admitted task, callback or disposal debt");
            graphics(0, 0);
            fixture.disableOnMain();
            Handler.drain();
            fixture.retryDisableOnMain();
            assertZero(fixture);
            check(fixture.errors.isEmpty(), "No synthetic loader lifecycle errors: " + fixture.errors);
        }

        @Override public void close() {
            for (var image : android.content.ContentResolver.descriptorImages.values())
                if (image.decodeRelease != null) image.decodeRelease.countDown();
            loader.close();
            Handler.drain();
            fixture.close();
            android.content.ContentResolver.descriptorImages.clear();
        }
    }

    private static String reference(char token) { return "nice-media:" + String.valueOf(token).repeat(64) + ".png"; }

    private static void decoding(android.graphics.BitmapFactory.DescriptorImage image) throws InterruptedException {
        check(image.decodeEntered.await(5, java.util.concurrent.TimeUnit.SECONDS), "Worker reaches controlled descriptor decode");
    }

    private static void iconLoaderSerialLatestAndLateDelivery() throws Throwable {
        try (IconLoaderFixture test = new IconLoaderFixture()) {
            Object first = new Object(), second = new Object();
            var retired = test.image('a', 16, true);
            var superseded = test.image('b', 12, false);
            var latest = test.image('c', 8, true);
            onMain(() -> test.loader.request(first, List.of(reference('a'))));
            decoding(retired);
            onMain(() -> {
                test.loader.request(second, List.of(reference('b')));
                test.loader.request(second, List.of(reference('c')));
            });
            check(test.tasks() == 1 && latest.decodeCalls.get() == 0 && superseded.boundsCalls.get() == 0,
                    "Both windows share one admitted task and only the latest peer request waits");
            boolean rejected = false;
            try { test.context.submit(() -> { throw new AssertionError("No second feature task may run"); }); }
            catch (java.util.concurrent.RejectedExecutionException expected) { rejected = true; }
            check(rejected, "Actual FeatureContext enforces the feature's one-task capacity");
            retired.decodeRelease.countDown();
            test.exited();
            check(test.tasks() == 0 && latest.boundsCalls.get() == 0 && test.deliveries.isEmpty(),
                    "Actual task exit cannot advance the peer while first main delivery remains queued");
            test.graphics(1, 16 * 16 * 4);
            onMain(() -> test.loader.remove(first));
            check(latest.boundsCalls.get() == 0, "Retiring a window does not bypass delivery backpressure");
            Handler.drain();
            decoding(latest);
            check(retired.bitmap.isRecycled() && test.deliveries.isEmpty()
                            && superseded.boundsCalls.get() == 0 && test.tasks() == 1,
                    "Late retired result is disposed; only latest peer generation starts after main consumes it");
            test.graphics(1, 8 * 8 * 4);
            latest.decodeRelease.countDown();
            test.exited();
            check(test.deliveries.isEmpty(), "Peer result also waits for main ownership transfer");
            Handler.drain();
            check(test.deliveries.size() == 1 && test.deliveries.get(0).window() == second
                            && test.deliveries.get(0).generation() == 2L
                            && test.deliveries.get(0).references().equals(List.of(reference('c')))
                            && latest.bitmap.isRecycled(),
                    "Latest pending peer result alone transfers ownership and releases its bitmap");
            test.descriptors(4);
            test.finish();
        }
    }

    private static void emptyIconRequestCancelsDecode() throws Throwable {
        try (IconLoaderFixture test = new IconLoaderFixture()) {
            Object window = new Object();
            var blocked = test.image('2', 16, true);
            onMain(() -> test.loader.request(window, List.of(reference('2'))));
            decoding(blocked);
            var future = (java.util.concurrent.Future<?>) field(field(test.loader, "activeTicket"), "future");
            onMain(() -> test.loader.request(window, List.of()));
            Handler.drain();
            check(future.isCancelled() && test.tasks() == 1 && test.deliveries.isEmpty(),
                    "Turning custom icons off cancels decode while retaining its running task and graphics charge");
            test.graphics(1, 16 * 16 * 4);
            blocked.decodeRelease.countDown();
            test.exited();
            check(test.tasks() == 0 && blocked.bitmap.isRecycled() && test.deliveries.isEmpty(),
                    "Cancelled decode recycles its actual bitmap before the empty appearance is delivered");
            test.graphics(0, 0);
            Handler.drain();
            check(test.deliveries.size() == 1 && test.deliveries.get(0).window() == window
                            && test.deliveries.get(0).generation() == 2L
                            && test.deliveries.get(0).references().isEmpty(),
                    "Only the latest empty appearance reaches the same window; late PNGs cannot reappear");
            test.descriptors(2);
            test.finish();
        }
    }

    private static void iconLoaderCloseWaitsForActualExit() throws Throwable {
        try (IconLoaderFixture test = new IconLoaderFixture()) {
            var blocked = test.image('d', 16, true);
            var ignored = test.image('e', 8, false);
            Object window = new Object();
            onMain(() -> test.loader.request(window, List.of(reference('d'))));
            decoding(blocked);
            Object ticket = field(test.loader, "activeTicket");
            var future = (java.util.concurrent.Future<?>) field(ticket, "future");
            onMain(test.loader::close);
            onMain(() -> test.loader.request(new Object(), List.of(reference('e'))));
            check(future.isCancelled() && future.isDone() && test.tasks() == 1
                            && !test.loader.cleanupComplete() && ignored.boundsCalls.get() == 0,
                    "Cancel/done and close retain the still-running task and reject later windows");
            test.graphics(1, 16 * 16 * 4);
            check(android.os.ParcelFileDescriptor.fixtureOpened.get() - test.opened == 2
                            && android.os.ParcelFileDescriptor.fixtureClosed.get() - test.closed == 1,
                    "Blocked worker still owns its pixel descriptor after bounds descriptor closed");
            blocked.decodeRelease.countDown();
            test.exited();
            check(test.tasks() == 0 && blocked.bitmap.isRecycled() && !test.loader.cleanupComplete(),
                    "Actual worker exit disposes cancelled pixels but queued completion still prevents cleanup");
            test.graphics(0, 0);
            Handler.drain();
            check(test.deliveries.isEmpty() && test.loader.cleanupComplete(),
                    "Closed loader consumes late completion without delivering to a retired window");
            test.descriptors(2);
            test.finish();
        }
    }

    private static void iconLoaderValidationFailureRetainsGraphicsDebt() throws Throwable {
        try (IconLoaderFixture test = new IconLoaderFixture()) {
            var invalid = test.image('f', 16, false);
            invalid.bitmap.fixtureAllocation = 4 * FloatingHomeBarSettings.MAX_ICON_DIMENSION
                    * FloatingHomeBarSettings.MAX_ICON_DIMENSION + 4;
            invalid.bitmap.fixtureRefuseRecycle = true;
            var good = test.image('1', 8, false);
            onMain(() -> test.loader.request(new Object(), List.of(reference('f'), reference('1'))));
            test.exited();
            check(invalid.decodeCalls.get() == 1 && invalid.bitmap.fixtureRecycleCalls > 0
                            && !invalid.bitmap.isRecycled(),
                    "Allocation validation failure attempts recycle on the actual decoded object");
            test.graphics(2, (16 * 16 + 8 * 8) * 4);
            List<?> debts = (List<?>) field(test.loader, "pendingDisposals");
            check(debts.size() == 1, "Rejected recycle retains exactly one disposal debt");
            Object debt = debts.get(0);
            check(debt instanceof com.nice.mm.runtime.host.homebar.HomeBarUi.IconBitmap
                            && ((com.nice.mm.runtime.host.homebar.HomeBarUi.IconBitmap) debt).bitmap() == invalid.bitmap,
                    "Decode failure retains its original bitmap and original reservation together");
            Handler.drain();
            check(test.deliveries.size() == 1
                            && test.deliveries.get(0).references().equals(List.of(reference('1')))
                            && good.bitmap.isRecycled(),
                    "One invalid slot does not prevent the healthy slot's main-thread delivery");
            test.graphics(1, 16 * 16 * 4);
            onMain(test.loader::close);
            check(!test.loader.cleanupComplete() && !test.loader.cleanupComplete()
                            && ((List<?>) field(test.loader, "pendingDisposals")).get(0) == debt,
                    "Repeated cleanup refusal retains the same debt object and its graphics charge");
            test.graphics(1, 16 * 16 * 4);
            invalid.bitmap.fixtureRefuseRecycle = false;
            check(test.loader.cleanupComplete() && invalid.bitmap.isRecycled()
                            && ((List<?>) field(test.loader, "pendingDisposals")).isEmpty(),
                    "Allowing recycle clears the same decoded object's debt without re-decoding");
            int attempts = invalid.bitmap.fixtureRecycleCalls;
            check(test.loader.cleanupComplete() && invalid.bitmap.fixtureRecycleCalls == attempts
                            && invalid.decodeCalls.get() == 1, "Successful disposal is idempotent");
            test.descriptors(4);
            test.finish();
        }
    }

    private static final class ResizeActivity extends LauncherUI {
        boolean destroyed, finishing;
        @Override public boolean isDestroyed() { return destroyed; }
        @Override public boolean isFinishing() { return finishing; }
    }

    private static MainTabUI sourceResizeHome(Fixture fixture, ResizeActivity activity) throws Throwable {
        MainTabUI mainTab = activity.getHomeUI().getMainTabUI();
        onMain(() -> {
            // Match cold STARTED recovery: native creation predates this lifecycle callback.
            mainTab.d();
            activity.metrics.bounds = new android.graphics.Rect(0, 0, 720, 1200);
            pager(mainTab).layout(0, 0, 720, 1200);
            fixture.application.start(activity);
        });
        Handler.drain();
        check(renderer().graphics != null && renderer().callbacks.active(),
                "Resize scenario uses the actual app allocator and an active production window");
        return mainTab;
    }

    private static void growSource(ResizeActivity activity, MainTabUI mainTab,
                                   com.nice.mm.host.homebar.ComposeHomeBar.Renderer original) throws Throwable {
        onMain(() -> {
            activity.metrics.bounds = new android.graphics.Rect(0, 0, 1080, 2400);
            pager(mainTab).layout(0, 0, 1080, 2400);
            check(!original.graphics.checkSource(1080, 2400) && !original.graphics.checkSource(1080, 2400),
                    "A larger valid source is rejected before recording and duplicate checks are inert");
        });
    }

    private static void sourceResizeRecreatesOnlyItsWindow() throws Throwable {
        HOOKS.clear(); installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            com.nice.mm.host.homebar.ComposeHomeBar.useAppGraphics = true;
            ResizeActivity peerActivity = new ResizeActivity(), activity = new ResizeActivity();
            MainTabUI peerTab = sourceResizeHome(fixture, peerActivity);
            var peer = renderer();
            MainTabUI mainTab = sourceResizeHome(fixture, activity);
            var original = renderer();
            var nativePager = pager(mainTab);
            Object nativeAdapter = field(mainTab, "mTabsAdapter");
            int hooks = HOOKS.size(), created = com.nice.mm.host.homebar.ComposeHomeBar.created.size();
            long charged = used(fixture.services, "cacheBytes", OWNER);
            onMain(() -> { fixture.application.resume(activity); fixture.application.pause(activity); });
            growSource(activity, mainTab, original);
            check(!original.callbacks.active() && original.closeCalls == 0 && Handler.pending() == 1
                            && used(fixture.services, "cacheBytes", OWNER) == charged
                            && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created,
                    "Resize invalidates only its source and retains the complete old charge outside the draw callback");
            check(fixture.errors.isEmpty(), "Ordinary viewport growth is not a feature error: " + fixture.errors);
            Handler.drain();
            var replacement = renderer();
            check(replacement != original && original.cleanupComplete() && original.view().getParent() == null
                            && replacement.activity == activity && replacement.compositionReady
                            && replacement.graphics.checkSource(1080, 2400)
                            && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created + 1,
                    "A paused but STARTED Activity gets one fresh renderer only after actual old cleanup");
            check(peer.callbacks.active() && peer.closeCalls == 0 && HOOKS.size() == hooks
                            && pager(mainTab) == nativePager && field(mainTab, "mTabsAdapter") == nativeAdapter
                            && bottom(mainTab).getChildCount() == 0 && replacement.tabs.stream()
                                    .map(com.nice.mm.runtime.host.homebar.HomeBarUi.Tab::logicalIndex).toList().equals(NATIVE_PAGES)
                            && "ENABLED".equals(fixture.registry.states().get(OWNER)) && fixture.errors.isEmpty(),
                    "Readmission preserves peer, native pager/adapter/pages, hooks and feature state");
            onMain(() -> peer.callbacks.select(3));
            check(pager(peerTab).getCurrentItem() == 3, "The peer remains navigable during source readmission");
            int settled = com.nice.mm.host.homebar.ComposeHomeBar.created.size();
            Handler.drain();
            onMain(() -> check(replacement.graphics.checkSource(1080, 2400), "Settled source fits its new reservation"));
            check(Handler.pending() == 0 && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == settled,
                    "Settled dimensions do not schedule another renderer or polling work");
            fixture.disableOnMain();
            assertZero(fixture);
        } finally { com.nice.mm.host.homebar.ComposeHomeBar.reset(); }
    }

    private static void sourceResizeWaitsForActualCleanup() throws Throwable {
        for (boolean failedClose : List.of(false, true)) {
            HOOKS.clear(); installDispatcher();
            try (Fixture fixture = new Fixture()) {
                fixture.enableOnWorker();
                com.nice.mm.host.homebar.ComposeHomeBar.useAppGraphics = true;
                ResizeActivity activity = new ResizeActivity();
                MainTabUI mainTab = sourceResizeHome(fixture, activity);
                var original = renderer();
                original.deferCloseUntilSignal = true;
                original.throwCloseOnce = failedClose;
                int created = com.nice.mm.host.homebar.ComposeHomeBar.created.size();
                long charged = used(fixture.services, "cacheBytes", OWNER);
                growSource(activity, mainTab, original);
                Handler.drain();
                check(!original.cleanupComplete() && !original.callbacks.active() && Handler.pending() == 0
                                && used(fixture.services, "cacheBytes", OWNER) == charged
                                && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created
                                && fixture.errors.size() == (failedClose ? 1 : 0),
                        "Deferred or failed disposal retains the same renderer, resize request and charge without polling");
                if (failedClose) check(fixture.errors.get(0) instanceof IllegalStateException,
                        "The actual cleanup exception remains reported instead of being mistaken for viewport growth");
                original.finishClose(); original.finishClose();
                check(Handler.pending() == 1 && !original.cleanupComplete()
                                && used(fixture.services, "cacheBytes", OWNER) == charged,
                        "Repeated completion signals coalesce and cannot return graphics before main cleanup");
                Handler.drain();
                var replacement = renderer();
                check(original.cleanupComplete() && replacement != original && replacement.callbacks.active()
                                && replacement.graphics.checkSource(1080, 2400)
                                && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created + 1
                                && fixture.errors.size() == (failedClose ? 1 : 0) && Handler.pending() == 0,
                        "Actual cleanup completion consumes the retained resize once, including after a close failure");
                fixture.disableOnMain();
                assertZero(fixture);
            } finally { com.nice.mm.host.homebar.ComposeHomeBar.reset(); }
        }
    }

    private static void sourceResizeSurvivesPeerCleanupFailure() throws Throwable {
        HOOKS.clear(); installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            com.nice.mm.host.homebar.ComposeHomeBar.useAppGraphics = true;
            ResizeActivity peerActivity = new ResizeActivity(), activity = new ResizeActivity();
            MainTabUI peerTab = sourceResizeHome(fixture, peerActivity);
            var peer = renderer();
            MainTabUI mainTab = sourceResizeHome(fixture, activity);
            var original = renderer();
            int created = com.nice.mm.host.homebar.ComposeHomeBar.created.size(), hooks = HOOKS.size();
            peer.throwCloseOnce = true;
            growSource(peerActivity, peerTab, peer);
            growSource(activity, mainTab, original);
            check(Handler.pending() == 1, "Two resizing windows share one bounded cleanup callback");
            Handler.drain();
            var replacement = renderer();
            check(original.cleanupComplete() && replacement != original && replacement.activity == activity
                            && replacement.callbacks.active() && replacement.graphics.checkSource(1080, 2400)
                            && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created + 1,
                    "A peer close exception cannot skip readmission of the window whose cleanup really completed");
            check(!peer.cleanupComplete() && !peer.callbacks.active() && fixture.errors.size() == 1
                            && fixture.errors.get(0) instanceof IllegalStateException && HOOKS.size() == hooks
                            && "ENABLED".equals(fixture.registry.states().get(OWNER)) && Handler.pending() == 0,
                    "The failing peer retains its own restoration debt and reports the real cleanup exception once");
            peer.finishClose();
            Handler.drain();
            check(peer.cleanupComplete() && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created + 2
                            && renderer().activity == peerActivity && renderer().callbacks.active()
                            && renderer().graphics.checkSource(1080, 2400) && replacement.callbacks.active()
                            && fixture.errors.size() == 1 && Handler.pending() == 0,
                    "The peer's later cleanup signal independently completes its retained resize request");
            fixture.disableOnMain();
            assertZero(fixture);
        } finally { com.nice.mm.host.homebar.ComposeHomeBar.reset(); }
    }

    private static void sourceResizeBudgetRefusalDoesNotLoop() throws Throwable {
        HOOKS.clear(); installDispatcher();
        try (Fixture fixture = new Fixture()) {
            fixture.enableOnWorker();
            com.nice.mm.host.homebar.ComposeHomeBar.useAppGraphics = true;
            ResizeActivity activity = new ResizeActivity();
            MainTabUI mainTab = sourceResizeHome(fixture, activity);
            var original = renderer();
            int created = com.nice.mm.host.homebar.ComposeHomeBar.created.size(), hooks = HOOKS.size();
            long limit = FeatureDefinitions.all().stream().filter(item -> item.id().equals(OWNER))
                    .findFirst().orElseThrow().budget().cacheBytes();
            long retainedBytes = limit - used(fixture.services, "cacheBytes", OWNER);
            AutoCloseable retained = original.callbacks.reserve(retainedBytes);
            try {
                growSource(activity, mainTab, original);
                Handler.drain();
                check(original.cleanupComplete() && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created
                                && bottom(mainTab).getChildCount() == 4
                                && bottom(mainTab).getVisibility() == android.view.View.VISIBLE
                                && used(fixture.services, "cacheBytes", OWNER) == retainedBytes
                                && used(fixture.services, "cacheEntries", OWNER) == 1,
                        "A real readmission refusal restores native navigation and preserves only the unrelated held permit");
                check(fixture.errors.size() == 1 && fixture.errors.get(0).getClass() == java.util.concurrent.RejectedExecutionException.class
                                && "ENABLED".equals(fixture.registry.states().get(OWNER)) && HOOKS.size() == hooks,
                        "True byte-capacity rejection remains an error without failing the entire feature");
                Handler.drain();
                check(Handler.pending() == 0 && fixture.errors.size() == 1
                                && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created,
                        "Failed fresh admission does not retry itself or duplicate diagnostics");
            } finally { retained.close(); }
            onMain(() -> fixture.application.start(activity));
            Handler.drain();
            check(com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created + 1
                            && renderer().callbacks.active() && renderer().graphics.checkSource(1080, 2400)
                            && fixture.errors.size() == 1,
                    "A later real STARTED event can admit the released capacity without a new feature generation");
            fixture.disableOnMain();
            assertZero(fixture);
        } finally { com.nice.mm.host.homebar.ComposeHomeBar.reset(); }
    }

    private static void sourceResizeHonorsLateLifecycleChanges() throws Throwable {
        for (String transition : List.of("stopped", "destroyed", "finishing", "disabled")) {
            HOOKS.clear(); installDispatcher();
            try (Fixture fixture = new Fixture()) {
                fixture.enableOnWorker();
                com.nice.mm.host.homebar.ComposeHomeBar.useAppGraphics = true;
                ResizeActivity activity = new ResizeActivity();
                MainTabUI mainTab = sourceResizeHome(fixture, activity);
                var original = renderer();
                original.deferCloseUntilSignal = true;
                int created = com.nice.mm.host.homebar.ComposeHomeBar.created.size();
                growSource(activity, mainTab, original);
                Handler.drain();
                check(!original.cleanupComplete(), "Lifecycle transition occurs while the old renderer still owns graphics");
                switch (transition) {
                    case "stopped" -> onMain(() -> fixture.application.stop(activity));
                    case "destroyed" -> onMain(() -> { activity.destroyed = true; fixture.application.destroy(activity); });
                    case "finishing" -> activity.finishing = true;
                    case "disabled" -> fixture.disableOnMain();
                    default -> throw new AssertionError(transition);
                }
                original.finishClose(); original.finishClose();
                Handler.drain();
                check(original.cleanupComplete() && original.view().getParent() == null
                                && com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created
                                && used(fixture.services, "cacheBytes", OWNER) == 0
                                && used(fixture.services, "cacheEntries", OWNER) == 0
                                && fixture.errors.isEmpty() && Handler.pending() == 0,
                        "Late cleanup releases graphics without remounting a " + transition + " Activity");
                if (transition.equals("stopped")) {
                    onMain(() -> fixture.application.start(activity));
                    Handler.drain();
                    check(com.nice.mm.host.homebar.ComposeHomeBar.created.size() == created + 1
                                    && renderer().callbacks.active() && renderer().graphics.checkSource(1080, 2400),
                            "A stopped source waits for its next real STARTED event before rebuilding");
                }
                fixture.disableOnMain();
                assertZero(fixture);
            } finally { com.nice.mm.host.homebar.ComposeHomeBar.reset(); }
        }
    }

    private static void sourceResizeChecks() throws Throwable {
        sourceResizeRecreatesOnlyItsWindow();
        sourceResizeWaitsForActualCleanup();
        sourceResizeSurvivesPeerCleanupFailure();
        sourceResizeBudgetRefusalDoesNotLoop();
        sourceResizeHonorsLateLifecycleChanges();
        System.out.println("PASS production source resize: deferred readmission, peer isolation, actual cleanup/backpressure, real capacity refusal without a loop, stopped/destroyed/finishing/disabled late completion and zero charges; renderer/platform bodies are explicit doubles");
    }

    private static void syntheticIconLoaderChecks() throws Throwable {
        emptyIconRequestAdvancesPendingWindow();
        iconLoaderSerialLatestAndLateDelivery();
        emptyIconRequestCancelsDecode();
        iconLoaderCloseWaitsForActualExit();
        iconLoaderValidationFailureRetainsGraphicsDebt();
        System.out.println("PASS real HomeBarIconLoader: feature-wide task/delivery backpressure, latest peer and late isolation, close waits for exit, rejected recycle retains graphics until same-object retry; synthetic descriptor/codec bodies only");
    }

    public static void main(String[] args) throws Throwable {
        if (args.length == 1) {
            switch (args[0]) {
                case "icon-loader" -> syntheticIconLoaderChecks();
                case "immersive-install" -> fullImmersiveInstallation();
                case "frost-window-handoff" -> transferredFrostOwnership();
                case "cold-order" -> coldRegistrationOrder();
                case "cold-started" -> coldStartedRecovery();
                case "source-resize" -> sourceResizeChecks();
                default -> throw new IllegalArgumentException("Unknown suite: " + args[0]);
            }
            return;
        }
        admissionAndRecovery();
        customAppearanceToggle();
        syntheticIconLoaderChecks();
        fullImmersiveInstallation();
        coldRegistrationOrder();
        coldStartedRecovery();
        sourceResizeChecks();
        renderingFailureRetiresOnlyItsWindow(false);
        renderingFailureRetiresOnlyItsWindow(true);
        recoveryAndMountFailures();
        workerDeferredCleanupWindow();
        deferredCleanupSignal();
        windowScopedAuxiliaryEvents();
        twoWindowMountFailureIsolation();
        firstWindowGraphicsRefusalStaysRecoverable();
        secondWindowGraphicsRefusalIsIsolated();
        thirdWindowCapacityIsIsolated();
        windowRetirementWithSurvivor();
        sharedFrostOwnership();
        transferredFrostOwnership();
        exactFrostScopeAndReplacement();
        fixedPagesAndRetry();
        partialChildrenAndDeferredRenderer();
        retiredPageConfigurations();
        repeatedReopenings();
    }

    private HomeBarRuntimeChecks() { }
}
