package com.nice.mm.runtime;

import android.app.Application;
import android.content.res.*;
import android.util.DisplayMetrics;
import android.view.Display;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.dpi.DpiFeature;
import fixture.DensityHooks;
import java.lang.reflect.*;
import java.util.*;

/** Real installer/context/registry/RuntimeServices; only native API and Android/3180 boundaries are doubles. */
public final class DpiRuntimeChecks {
    private static int checks;
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
    private static FeatureDefinition definition() {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(DpiSettings.ID)).findFirst().orElseThrow();
    }
    private static TreeMap<String,Object> values(boolean enabled) {
        var values = new TreeMap<String,Object>(ConfigSchema.standard().defaults());
        values.put(DpiSettings.ENABLED.id(), enabled); values.put(DpiSettings.DPI.id(), 320);
        return values;
    }
    private static FeatureRegistry registry(RuntimeServices services, Application app, String process, List<Throwable> errors) {
        FeatureRegistry registry = new FeatureRegistry(ConfigSchema.standard(), services, process, errors::add);
        registry.register(definition(), context -> DpiFeature.install(context, app));
        return registry;
    }
    private static long used(RuntimeServices services, String name) throws Exception {
        Field field = RuntimeServices.class.getDeclaredField(name); field.setAccessible(true);
        return ((ResourceBudget) field.get(services)).used(DpiSettings.ID);
    }
    private static void metric(DisplayMetrics value) {
        check(value.densityDpi == 320 && value.density == 2f && Math.abs(value.scaledDensity - 2.4f) < .001f, "density/font ratio");
        check(value.widthPixels == 1080 && value.heightPixels == 2400 && value.xdpi == 440f && value.ydpi == 441f, "physical pixels/physical DPI unchanged");
    }
    private static void config(Configuration value) {
        check(value.densityDpi == 320 && value.screenWidthDp == 540 && value.screenHeightDp == 1200
                && value.smallestScreenWidthDp == 540, "density/screen dp transformed exactly once");
        check(value.fontScale == 1.2f && value.uiMode == 32 && value.orientation == 1, "font scale/theme/orientation preserved");
    }
    private static void behavior(Application app) throws Throwable {
        config(app.resources.getConfiguration()); metric(app.resources.getDisplayMetrics());
        int updates = app.resources.impl.updates;
        for (int i=0; i<100; i++) { config(app.resources.getConfiguration()); metric(app.resources.getDisplayMetrics()); }
        check(app.resources.impl.updates == updates, "settled getters never reschedule a resource update");
        metric(new le5.f().e()); check(le5.f.d().densityDpi == 480, "original getter remains physical outside mini update");
        check(le5.f.saved.densityDpi == 480 && le5.f.saved.density == 3f, "WeChat original snapshot retained");
        Configuration original = new Configuration(); config(new le5.f().b(original));
        check(original.densityDpi == 480 && original.screenWidthDp == 360, "configuration input is not mutated");
        DisplayMetrics physical = new DisplayMetrics(); metric(new xc1.f().a(physical, new Configuration()));
        check(physical.densityDpi == 480, "agent output adapted, borrowed input untouched");
        Display display = new Display(); DisplayMetrics output = new DisplayMetrics();
        display.getMetrics(output); check(output.densityDpi == 480, "Display baseline remains native"); display.getRealMetrics(output); check(output.densityDpi == 480, "real Display baseline remains native");
        metric(com.tencent.mm.plugin.appbrand.platform.window.activity.r0.D(null, true));
        var alternate = new af.g() { };
        metric(alternate.getDisplayMetrics());
        check(alternate.saved.densityDpi == 480, "alternate native cache is borrowed, never rewritten");
        DisplayMetrics viewport = alternate.getVDisplayMetrics(false);
        check(viewport.density == 2f && viewport.widthPixels == 640 && viewport.heightPixels == 900,
                "alternate window preserves its own viewport with requested logical density");
        check(alternate.getVDisplayMetrics(true).widthPixels == 1280, "wide native viewport preserved");
        DisplayMetrics half = new com.tencent.mm.plugin.appbrand.widget.halfscreen.f().getVDisplayMetrics();
        check(half.densityDpi == 320 && half.density == 2f && half.scaledDensity == 2.4f,
                "half-screen mini-program uses the same logical density");
        check(half.widthPixels == 640 && half.heightPixels == 900 && half.xdpi == 440f,
                "half-screen mini-program retains its native viewport and physical DPI");
        check(com.tencent.mm.plugin.appbrand.widget.halfscreen.f.saved.densityDpi == 480,
                "window metrics source is never mutated");
        var mini = new com.tencent.mm.plugin.appbrand.ui.w9();
        config(mini.getConfiguration()); metric(mini.getDisplayMetrics());
        mini.c(new Configuration(), new DisplayMetrics(), true);
        config(mini.getConfiguration()); metric(mini.getDisplayMetrics());
        check(mini.impl.config.densityDpi == 320 && mini.impl.metrics.densityDpi == 320, "mini independent cache and underlying resource agree");
        var wrapper = new le5.j(); config(wrapper.getConfiguration()); metric(wrapper.getDisplayMetrics());
        var impl = new ResourcesImpl(); Configuration incoming = new Configuration(); DisplayMetrics metrics = new DisplayMetrics();
        impl.updateConfiguration(incoming,metrics,null); config(impl.config); metric(impl.metrics);
        check(incoming.densityDpi == 480 && metrics.densityDpi == 480, "framework update inputs copied");
        impl.updateConfiguration(null,null,null); check(impl.updates == 2, "null delta update preserves native invocation");
        Method nativeMethod = le5.f.class.getMethod("e"); DensityHooks.failTarget = nativeMethod;
        int calls = DensityHooks.nativeCalls;
        try { new le5.f().e(); throw new AssertionError("host error swallowed"); }
        catch (RuntimeException failure) { check(failure == DensityHooks.HOST_FAILURE, "host error identity"); }
        finally { DensityHooks.failTarget = null; }
        check(DensityHooks.nativeCalls == calls + 1, "host exception not replayed");
    }
    private static void cycles() throws Throwable {
        var errors = new ArrayList<Throwable>();
        try (RuntimeServices services = new RuntimeServices(DensityHooks.api(), errors::add)) {
            var app = new Application(); var registry = registry(services,app,"com.tencent.mm",errors);
            for (int i=0; i<20; i++) {
                registry.apply(values(true),3180);
                check(registry.states().get(DpiSettings.ID).equals("ENABLED") && DensityHooks.hooks.size() == 22, "all 22 declarations installed");
                check(used(services,"handles") == 22, "exact handle charge");
                if (i == 0) behavior(app);
                Method method = le5.f.class.getDeclaredMethod("e");
                var late = DensityHooks.hooks.get(method);
                registry.apply(values(false),3180);
                check(DensityHooks.hooks.isEmpty() && used(services,"handles") == 0, "close releases all hooks/handles");
                DisplayMetrics output = new DisplayMetrics();
                Object unchanged = DensityHooks.invoke(late,method,new le5.f(),new Object[]{},a->output);
                check(unchanged == output, "late callback preserves result identity");
                check(output.densityDpi == 480, "late old-generation callback cannot modify");
                check(app.resources.impl.config.densityDpi == 320, "restart-bound resources are not falsely claimed restored on unhook");
            }
            registry.close();
        }
        check(errors.isEmpty(), "no normal lifecycle error: " + errors);
    }
    private static void failures() throws Exception {
        for (int position=1; position<=22; position++) {
            DensityHooks.install=0; DensityHooks.failAt=position;
            var errors = new ArrayList<Throwable>(); var app = new Application();
            try (RuntimeServices services = new RuntimeServices(DensityHooks.api(),errors::add)) {
                var registry = registry(services,app,"com.tencent.mm",errors); registry.apply(values(true),3180);
                check(registry.states().get(DpiSettings.ID).equals("FAILED") && !errors.isEmpty(), "failure reported at " + position);
                check(DensityHooks.hooks.isEmpty() && used(services,"handles") == 0, "partial install rolls back at " + position);
                check(app.resources.impl.config.densityDpi == 480, "not armed during partial install");
                DensityHooks.failAt=0; registry.apply(values(true),3180);
                check(DensityHooks.hooks.size() == 22, "next control event retries clean generation");
                registry.close(); check(DensityHooks.hooks.isEmpty(), "recovered close");
            }
        }
        var errors = new ArrayList<Throwable>();
        try (RuntimeServices services = new RuntimeServices(DensityHooks.api(),errors::add)) {
            var registry=registry(services,new Application(),"com.tencent.mm",errors); registry.apply(values(true),3180);
            DensityHooks.failUnhook=true; registry.apply(values(false),3180);
            check(registry.states().get(DpiSettings.ID).equals("FAILED") && used(services,"handles") == 22, "failed cleanup retains all charges");
            int before=DensityHooks.install; registry.apply(values(true),3180);
            check(DensityHooks.install == before && used(services,"handles") == 22, "old debt blocks new generation");
            DisplayMetrics output=new le5.f().e(); check(output.densityDpi == 480,"failed-unhook callbacks already inactive");
            DensityHooks.failUnhook=false; registry.apply(values(false),3180);
            check(DensityHooks.hooks.isEmpty() && used(services,"handles") == 0,"cleanup retry returns charges"); registry.close();
        }
    }
    private static void capacity() throws Exception {
        var original=definition(); var budget=original.budget();
        var reduced=new FeatureDefinition(original.category(),original.id(),original.title(),original.keywords(),original.route(),
                original.enabled(),original.settings(),original.processes(),original.versions(),original.resourceLimit(),
                new FeatureBudget(21,21,0,0,0,0,0,0,0,0));
        var errors=new ArrayList<Throwable>();var app=new Application();
        try(RuntimeServices services=new RuntimeServices(DensityHooks.api(),errors::add,List.of(reduced))) {
            var registry=new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",errors::add);
            registry.register(reduced,ctx->DpiFeature.install(ctx,app));registry.apply(values(true),3180);
            check(registry.states().get(DpiSettings.ID).equals("FAILED") && !errors.isEmpty(),"21 refuses 22nd target");
            check(DensityHooks.hooks.isEmpty() && used(services,"handles")==0 && app.resources.impl.config.densityDpi==480,"capacity refusal unarmed/full rollback");
            registry.close();
        }
        check(budget.modifyingTargets()==22,"production not enlarged for tests");
    }
    private static void processes() throws Exception {
        for(String process:DpiSettings.PROCESSES) {
            var errors=new ArrayList<Throwable>();
            try(RuntimeServices services=new RuntimeServices(DensityHooks.api(),errors::add,List.of(definition()))) {
                var registry=registry(services,new Application(),process,errors);registry.apply(values(true),3180);
                check(DensityHooks.hooks.size()==22 && errors.isEmpty(),"process-specific DPI-only budget " + process);
                registry.close();check(DensityHooks.hooks.isEmpty(),"process domain cleanup");
            }
        }
        for(String process:new String[]{"com.tencent.mm:push","other.app","com.tencent.mm:recovery"}) {
            var errors=new ArrayList<Throwable>();
            try(RuntimeServices services=new RuntimeServices(DensityHooks.api(),errors::add,List.of(definition()))) {
                var registry=registry(services,new Application(),process,errors);registry.apply(values(true),3180);
                check(DensityHooks.hooks.isEmpty() && registry.states().get(DpiSettings.ID).equals("UNSUPPORTED"),"unsupported process does not patch");registry.close();
            }
        }
    }
    public static void consumer() { }
    private static void coexistence() throws Throwable {
        Method consumer = DpiRuntimeChecks.class.getDeclaredMethod("consumer");
        Method target = le5.f.class.getDeclaredMethod("e");
        List<Method> targets = List.of(target,
                ke5.a.class.getDeclaredMethod("f", android.content.Context.class, int.class),
                th5.a.class.getDeclaredMethod("e", android.content.res.Resources.class, int.class, float.class),
                com.tencent.mm.plugin.appbrand.platform.window.activity.r0.class.getDeclaredMethod("D", android.app.Activity.class, boolean.class),
                com.tencent.mm.plugin.appbrand.widget.halfscreen.f.class.getDeclaredMethod("getVDisplayMetrics"));
        for (boolean dpiFirst : new boolean[]{true,false}) for (boolean closeDpiFirst : new boolean[]{true,false}) {
            var errors = new ArrayList<Throwable>();
            try (RuntimeServices services = new RuntimeServices(DensityHooks.api(),errors::add)) {
                var app = new Application(); var registry = registry(services,app,"com.tencent.mm",errors);
                for (int i=0; i<20; i++) {
                    if (dpiFirst) registry.apply(values(true),3180);
                    AutoCloseable peer = services.modify(consumer, MonetSettings.ID, call -> call.proceed());
                    var identity = DensityHooks.hooks.get(consumer);
                    if (!dpiFirst) registry.apply(values(true),3180);
                    check(DensityHooks.hooks.size() == 23, "22 DPI targets plus one independent owner coexist");
                    config(app.getResources().getConfiguration()); // Indirect shared resource values preserve theme fields.
                    check(DensityHooks.invoke(identity,consumer,null,new Object[]{},a->42).equals(42), "peer host result survives");
                    for (Method checked : targets) try { services.modify(checked,MonetSettings.ID,FeatureInvocation::proceed);throw new AssertionError("cross-owner overlap accepted"); }
                    catch(java.util.concurrent.RejectedExecutionException expected) { check(DensityHooks.hooks.get(consumer)==identity,"conflict does not replace active peer"); }
                    if (closeDpiFirst) {
                        registry.apply(values(false),3180);
                        check(DensityHooks.hooks.size()==1 && DensityHooks.hooks.get(consumer)==identity,"DPI close preserves peer identity");peer.close();
                    } else {
                        peer.close();check(DensityHooks.hooks.size()==22,"peer close preserves all DPI hooks");registry.apply(values(false),3180);
                    }
                    check(DensityHooks.hooks.isEmpty(),"both closing orders release only own quotas");
                }
                registry.close();
                check(errors.isEmpty(),"coexistence without module callback errors");
            }
        }
        // Reverse overlap: an existing owner's physical target remains untouched by DPI rollback.
        for (Method checked : targets) {
            var errors = new ArrayList<Throwable>();
            try (RuntimeServices services = new RuntimeServices(DensityHooks.api(),errors::add)) {
                AutoCloseable peer = services.modify(checked,MonetSettings.ID,FeatureInvocation::proceed);
                var identity = DensityHooks.hooks.get(checked);
                var app = new Application();var registry=registry(services,app,"com.tencent.mm",errors);registry.apply(values(true),3180);
                check(registry.states().get(DpiSettings.ID).equals("FAILED") && DensityHooks.hooks.size()==1
                        && DensityHooks.hooks.get(checked)==identity,"reverse conflict retains existing physical owner");
                check(used(services,"handles")==0 && app.resources.impl.config.densityDpi==480,"reverse conflict not armed and no leaked DPI quota");
                registry.close();peer.close();
            }
        }
    }
    public static void main(String[] args) throws Throwable {
        cycles();failures();capacity();processes();coexistence();
        System.out.println("PASS DPI production installer/RuntimeServices: " + checks + " assertions; 22 targets, 20 cycles, all 22 install failures, cleanup debt/retry, capacity, 11 registry process domains and 80 two-owner/both-close-order cycles; Android/WeChat/API dispatch doubles, not ART/device acceptance");
    }
}
