package com.nice.mm.runtime.host.dpi;
import android.app.Application;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.util.DisplayMetrics;
import com.nice.mm.core.feature.DpiSettings;
import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.core.feature.FeatureInvocation;
import com.nice.mm.core.host.HostCapability;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
/** Restart-bound process-local density. No system setting, retained window, scan, worker or timer. */
public final class DpiRuntime {
    private final FeatureContext context;
    private final int dpi;
    private final ThreadLocal<Boolean> updating = new ThreadLocal<>();
    private final ThreadLocal<Boolean> appbrandUpdating = new ThreadLocal<>();
    private volatile boolean armed;
    private ClassLoader xwebLoader;
    private DpiRuntime(FeatureContext context) { this.context = context; dpi = context.setting(DpiSettings.DPI); }
    public static void install(FeatureContext context, Application application, boolean mainProcess) throws Exception {
        context.requireHostCapability(HostCapability.DPI_ADJUST);
        DpiContract contract = DpiContract.forProfile(context.hostProfile());
        DpiRuntime runtime = new DpiRuntime(context);
        ClassLoader loader = application.getClassLoader();
        DpiNativeSizing sizing = new DpiNativeSizing(loader, contract);
        DpiPreferenceRows rows = mainProcess ? new DpiPreferenceRows(loader, contract) : null;
        // Resolve every required target before installing. A missing/changed signature fails closed.
        Class<?> density = Class.forName(contract.density(), false, loader);
        List<Method> resourceGetters = new ArrayList<>();
        for (Class<?> type : List.of(Resources.class, Class.forName(contract.resources(), false, loader),
                Class.forName("com.tencent.mm.plugin.appbrand.widget.a", false, loader),
                Class.forName(contract.appbrandResources(), false, loader))) {
            for (String name : List.of("getDisplayMetrics", "getConfiguration")) {
                Method method = type.getMethod(name);
                if (method.getReturnType() != (name.equals("getDisplayMetrics") ? DisplayMetrics.class : Configuration.class)
                        || Modifier.isStatic(method.getModifiers()))
                    throw new NoSuchMethodException("Density getter signature changed");
                if (!resourceGetters.contains(method)) resourceGetters.add(method);
            }
        }
        Method effective = exact(density, "e", DisplayMetrics.class, false);
        Method original = exact(density, "d", DisplayMetrics.class, true);
        Method config = exact(density, "b", Configuration.class, false, Configuration.class);
        Class<?> impl = Class.forName("android.content.res.ResourcesImpl");
        Method update = exact(impl, "updateConfiguration", void.class, false, Configuration.class,
                DisplayMetrics.class, Class.forName("android.content.res.CompatibilityInfo"));
        Method capsule = exact(Class.forName(contract.capsule(), false, loader), "a", DisplayMetrics.class, false,
                DisplayMetrics.class, Configuration.class);
        Method appbrandUpdate = exact(Class.forName(contract.appbrandResources(), false, loader),
                "c", void.class, false, Configuration.class, DisplayMetrics.class, boolean.class);
        Method resourcesUpdate = exact(Resources.class, "updateConfiguration", void.class, false,
                Configuration.class, DisplayMetrics.class);
        // AppBrand window metrics bypass Resources and read Display directly. Adapt only these
        // returned UI copies; the device metrics used by WeChat's restart check stay untouched.
        Method appbrandWindow = exact(Class.forName(
                "com.tencent.mm.plugin.appbrand.platform.window.activity.r0", false, loader),
                contract.windowMetrics(), DisplayMetrics.class, true, android.app.Activity.class, boolean.class);
        Method appbrandHalfScreen = exact(Class.forName(
                "com.tencent.mm.plugin.appbrand.widget.halfscreen.f", false, loader),
                "getVDisplayMetrics", DisplayMetrics.class, false);
        // The alternate window manager seeds its own metrics directly from Display.
        Class<?> alternateWindow = Class.forName(contract.alternateWindow(), false, loader);
        Method alternateMetrics = exact(alternateWindow, "getDisplayMetrics", DisplayMetrics.class, false);
        Method alternateViewport = exact(alternateWindow, "getVDisplayMetrics", DisplayMetrics.class, false, boolean.class);
        // Pinus uses a separate runtime ClassLoader. Observe its exact acquisition boundary,
        // before callers can initialize the renderer; never hook global ClassLoader/Display.
        Class<?> pinus = Class.forName(contract.pinus(), false, loader);
        Method coreLoader = exact(pinus, "b", ClassLoader.class, false);
        Field currentLoader = pinus.getDeclaredField("c");
        Field channel = Class.forName(contract.channel(), false, loader).getDeclaredField("a");
        if (currentLoader.getType() != ClassLoader.class || Modifier.isStatic(currentLoader.getModifiers())
                || channel.getType() != pinus || !Modifier.isStatic(channel.getModifiers()))
            throw new NoSuchFieldException("XWeb loader contract changed");
        currentLoader.setAccessible(true); channel.setAccessible(true);
        if (resourceGetters.size() != 7) throw new NoSuchMethodException("Density getter declaration changed");
        for (Method method : resourceGetters) context.modify(method, runtime::resource);
        for (Method method : List.of(effective, capsule, appbrandWindow, appbrandHalfScreen, alternateMetrics, alternateViewport)) context.modify(method, call -> {
            Object result = call.proceed();
            if (!runtime.live() || !(result instanceof DisplayMetrics source)) return result;
            // Never overwrite WeChat's saved physical/system metrics with our target.
            if (DpiValues.matches(source, runtime.dpi)) return result;
            DisplayMetrics copy = new DisplayMetrics(); copy.setTo(source);
            DpiValues.metrics(copy, runtime.dpi); return copy;
        });
        context.modify(config, call -> {
            runtime.inputs(call);
            Object result = call.proceed();
            if (!runtime.live() || !(result instanceof Configuration source)) return result;
            if (source.densityDpi == runtime.dpi) return result;
            Configuration copy = new Configuration(source); DpiValues.configuration(copy, runtime.dpi); return copy;
        });
        context.modify(update, runtime::update);
        context.modify(resourcesUpdate, runtime::update);
        // Display metrics are the device baseline used by WeChat's density-change restart check.
        // Never replace getMetrics/getRealMetrics, nor the general original-density getter.
        // Only the AppBrand resources c() consumes d() as its private UI cache seed.
        context.modify(original, call -> {
            Object result = call.proceed();
            if (runtime.live() && Boolean.TRUE.equals(runtime.appbrandUpdating.get())
                    && result instanceof DisplayMetrics metrics) DpiValues.metrics(metrics, runtime.dpi);
            return result;
        });
        context.modify(appbrandUpdate, runtime::appbrandUpdate);
        context.modify(sizing.dimension, call -> {
            if (!runtime.live() || !(call.argument(0) instanceof android.content.Context source)) return call.proceed();
            // The native dimension getter caches pixels without a density key. Read the current resource
            // instead of reusing or rewriting another density's native cache entry.
            Resources resources = source.getResources();
            resources.getConfiguration();
            return resources.getDimensionPixelSize((Integer) call.argument(1));
        });
        context.modify(sizing.drawable, call -> {
            if (runtime.live()) sizing.scale(call);
            return call.proceed();
        });
        if (rows != null) context.modify(rows.bind, call -> {
            if (!runtime.live()) return call.proceed();
            int height = rows.targetHeight(call.receiver(), runtime.dpi);
            if (height <= 0 || !runtime.live()) return call.proceed();
            if (rows.stale(call.argument(0), height)) call.argument(0, null);
            Object result = call.proceed(); // native null branch inflates and binds once
            if (runtime.live()) rows.afterBind(call.receiver(), result, height);
            return result;
        });
        context.modify(coreLoader, call -> {
            Object result = call.proceed(); // Host loading and exceptions are never intercepted.
            if (runtime.live() && result instanceof ClassLoader core) {
                try { runtime.installXwebDensity(core); }
                catch (Exception | LinkageError failure) {
                    // A changed runtime/denied hook is a failed generation, not silent success.
                    runtime.context.report(failure);
                    runtime.armed = false;
                    runtime.context.abortInstallation();
                }
            }
            return result;
        });
        // A partial installation has no density side effects. Callback guards also cover late close.
        runtime.armed = true;
        // Adopt an already acquired loader without calling b() or starting XWeb ourselves.
        Object activeChannel = channel.get(null);
        if (activeChannel != null && currentLoader.get(activeChannel) instanceof ClassLoader core)
            runtime.installXwebDensity(core);
        // Touch the application resources once. Existing/new contexts are repaired by the same getters
        // and ResourcesImpl update path; no retained Context/Activity, timer or tree scan.
        application.getResources().getConfiguration();
    }
    private synchronized void installXwebDensity(ClassLoader loader) throws Exception {
        if (!live() || xwebLoader == loader) return;
        if (xwebLoader != null) throw new IllegalStateException("XWeb core replacement requires restart");
        // One lazy, generation-owned target. The kernel owns its cached scale; only adapt
        // the return value so native-side recreation cannot erase the requested density.
        Method scale = exact(Class.forName("org.chromium.ui.display.PhysicalDisplayAndroid", false, loader),
                "getForcedDIPScale", float.class, true);
        context.modify(scale, call -> {
            Object original = call.proceed();
            return live() ? dpi / 160f : original;
        });
        xwebLoader = loader;
    }
    private boolean live() { return armed && context.isActive(); }
    private Object update(FeatureInvocation call) throws Throwable {
        inputs(call);
        return call.proceed();
    }
    private Object appbrandUpdate(FeatureInvocation call) throws Throwable {
        if (!live()) return call.proceed();
        Boolean previous = appbrandUpdating.get();
        appbrandUpdating.set(Boolean.TRUE);
        try {
            return update(call);
        } finally {
            if (previous == null) appbrandUpdating.remove();
            else appbrandUpdating.set(previous);
        }
    }
    private void inputs(FeatureInvocation call) {
        if (!live()) return;
        if (call.argument(0) instanceof Configuration source && source.densityDpi != dpi) {
            Configuration copy = new Configuration(source); DpiValues.configuration(copy, dpi); call.argument(0, copy);
        }
        if (call.argumentCount() > 1 && call.argument(1) instanceof DisplayMetrics source && !DpiValues.matches(source, dpi)) {
            DisplayMetrics copy = new DisplayMetrics(); copy.setTo(source); DpiValues.metrics(copy, dpi); call.argument(1, copy);
        }
    }
    @SuppressWarnings("deprecation")
    private Object resource(FeatureInvocation call) throws Throwable {
        Object result = call.proceed();
        // The common, already-correct getter does not touch thread-local state.
        boolean changed = result instanceof DisplayMetrics metrics ? !DpiValues.matches(metrics, dpi)
                : result instanceof Configuration configuration && configuration.densityDpi != dpi;
        if (!changed || !live() || Boolean.TRUE.equals(updating.get())) return result;
        Resources resources = (Resources) call.receiver();
        updating.set(Boolean.TRUE);
        try {
            // Update native AssetManager/ResourcesImpl selection, not only the Java metric fields.
            Configuration config = new Configuration(resources.getConfiguration());
            DisplayMetrics metrics = new DisplayMetrics(); metrics.setTo(resources.getDisplayMetrics());
            DpiValues.configuration(config, dpi); DpiValues.metrics(metrics, dpi);
            if (live()) resources.updateConfiguration(config, metrics);
            if (!live()) return result;
            if (result instanceof DisplayMetrics value) DpiValues.metrics(value, dpi);
            else if (result instanceof Configuration value) DpiValues.configuration(value, dpi);
        } finally { updating.remove(); }
        return result;
    }
    private static Method exact(Class<?> type, String name, Class<?> result, boolean isStatic, Class<?>... parameters)
            throws NoSuchMethodException {
        Method method = type.getDeclaredMethod(name, parameters);
        if (method.getReturnType() != result || Modifier.isStatic(method.getModifiers()) != isStatic)
            throw new NoSuchMethodException("Density target signature changed");
        return method;
    }
}
