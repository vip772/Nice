package com.nice.mm.runtime;

import android.app.Application;
import com.nice.mm.core.config.ConfigSchema;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ResourceBudget;
import com.nice.mm.runtime.features.dpi.DpiFeature;
import fixture.DensityHooks;
import fixture.PinusClassLoader;
import java.lang.reflect.*;
import java.util.*;

/** Current installer/real resource managers; child-first Pinus boundary double, not WebView pixels. */
public final class DpiXwebChecks {
    private static int checks;
    private static final String KERNEL = "org.chromium.ui.display.PhysicalDisplayAndroid";
    private static void check(boolean value, String label) {
        checks++;
        if (!value) throw new AssertionError(label);
    }
    private static Method scale(ClassLoader loader) throws Exception {
        return Class.forName(KERNEL, false, loader).getDeclaredMethod("getForcedDIPScale");
    }
    private static float read(Method method) throws Throwable {
        try { return (Float) method.invoke(null); }
        catch (InvocationTargetException failure) { throw failure.getCause(); }
    }
    private static FeatureDefinition definition() {
        return FeatureDefinitions.all().stream().filter(d -> d.id().equals(DpiSettings.ID)).findFirst().orElseThrow();
    }
    private static Map<String,Object> config(boolean enabled, int target) {
        var result = new TreeMap<String,Object>(ConfigSchema.standard().defaults());
        result.put(DpiSettings.ENABLED.id(), enabled); result.put(DpiSettings.DPI.id(), target);
        return result;
    }
    private static FeatureRegistry registry(RuntimeServices services, List<Throwable> errors, int target) {
        var registry = new FeatureRegistry(ConfigSchema.standard(), services, "com.tencent.mm:appbrand0", errors::add);
        registry.register(definition(), ctx -> DpiFeature.install(ctx, new Application()));
        registry.apply(config(true,target),3180);
        return registry;
    }
    private static long used(RuntimeServices services) throws Exception {
        Field field = RuntimeServices.class.getDeclaredField("handles"); field.setAccessible(true);
        return ((ResourceBudget) field.get(services)).used(DpiSettings.ID);
    }
    private static void coldAndWarm() throws Throwable {
        for (boolean warm : new boolean[]{false,true}) for (int target : new int[]{120,400,500,960}) {
            for (int cycle=0; cycle<20; cycle++) {
                n76.k.a.c = warm ? new PinusClassLoader() : null;
                int calls=n76.k.a.calls;
                var errors=new ArrayList<Throwable>();
                try (RuntimeServices services=new RuntimeServices(DensityHooks.api(),errors::add)) {
                    var registry=registry(services,errors,target);
                    check("ENABLED".equals(registry.states().get(DpiSettings.ID)),"DPI installed");
                    check(n76.k.a.calls==calls,"installation does not invoke kernel acquisition or start XWeb");
                    check(used(services)==(warm?22:21),"fixed 21, lazy 1 budget is exact");
                    if (!warm) {
                        check(n76.k.a.b()==null && used(services)==21,"null host loader adds no hook");
                        n76.k.a.c=new PinusClassLoader();
                    }
                    ClassLoader loader=n76.k.a.b();
                    Method scale=scale(loader);
                    check(scale.getDeclaringClass().getClassLoader()==loader,"kernel target belongs to actual child loader");
                    check(read(scale)==target/160f && used(services)==22,"render scale set to requested DPI, no extra multiplier");
                    int installed=DensityHooks.install;
                    for (int i=0;i<20;i++) { check(n76.k.a.b()==loader,"loader identity unchanged"); }
                    check(DensityHooks.install==installed,"repeated acquisition never duplicates kernel hooks");
                    Field cached=scale.getDeclaringClass().getDeclaredField("sForcedDIPScale");
                    cached.setFloat(null,0f); // Native-side creation clears/reloads its own forced-scale cache.
                    check(read(scale)==target/160f,"kernel cache reset cannot erase return adaptation");
                    check(read(scale(DpiXwebChecks.class.getClassLoader()))==0f,"unrelated same-name class is not patched");
                    var late=DensityHooks.hooks.get(scale);
                    registry.close();
                    check(DensityHooks.hooks.isEmpty() && used(services)==0,"close releases fixed and lazy resources");
                    check(read(scale)==0f,"unhook preserves native getter instead of leaving a global forced value");
                    check(DensityHooks.invoke(late,scale,null,new Object[]{},a->1.5f).equals(1.5f),"late closed-generation callback is inert");
                    check(errors.isEmpty(),"normal acquisition has no errors");
                }
            }
        }
    }
    private static void failureAndIsolation() throws Throwable {
        for (String failure : List.of("capacity","missing","overlap","replacement")) {
            n76.k.a.c=null;
            var errors=new ArrayList<Throwable>();
            try (RuntimeServices services=new RuntimeServices(DensityHooks.api(),errors::add)) {
                var registry=registry(services,errors,400);
                check(used(services)==21,"deferred start fixed budget");
                ClassLoader loader = failure.equals("missing") ? new ClassLoader(null) { } : new PinusClassLoader();
                AutoCloseable peer=null;
                Method target=null;
                Object identity=null;
                if (failure.equals("overlap")) {
                    target=scale(loader);
                    peer=services.modify(target,MonetSettings.ID,FeatureInvocation::proceed);
                    identity=DensityHooks.hooks.get(target);
                }
                if (failure.equals("capacity")) DensityHooks.failAt=DensityHooks.install+1;
                n76.k.a.c=loader;
                check(n76.k.a.b()==loader,"module failure does not replace native loader result");
                if (failure.equals("replacement")) {
                    check(used(services)==22,"first loader acquired");
                    n76.k.a.c=new PinusClassLoader();
                    check(n76.k.a.b()==n76.k.a.c,"second loader returned unchanged");
                }
                DensityHooks.failAt=0;
                check(!errors.isEmpty() && !"ENABLED".equals(registry.states().get(DpiSettings.ID)),"failed kernel contract is not reported enabled");
                check(used(services)==0,"deferred failure rolls back all DPI resources");
                if (peer!=null) {
                    check(DensityHooks.hooks.size()==1 && DensityHooks.hooks.get(target)==identity,"rollback preserves preexisting owner");
                    peer.close();
                }
                registry.close();
                check(DensityHooks.hooks.isEmpty(),"failed acquisition leaves no hooks");
            } finally { DensityHooks.failAt=0; }
        }
        n76.k.a.c=null;
        var errors=new ArrayList<Throwable>();
        try(RuntimeServices services=new RuntimeServices(DensityHooks.api(),errors::add)) {
            var registry=registry(services,errors,400);
            Method acquisition=n76.l.class.getDeclaredMethod("b");
            DensityHooks.failTarget=acquisition;
            try { n76.k.a.b(); throw new AssertionError("native loader error swallowed"); }
            catch(RuntimeException failure) {check(failure==DensityHooks.HOST_FAILURE,"native loader exception identity");}
            finally {DensityHooks.failTarget=null;}
            check(used(services)==21,"native failure does not allocate a lazy target");
            registry.close();
            n76.k.a.c=new PinusClassLoader();
            check(n76.k.a.b()==n76.k.a.c && DensityHooks.hooks.isEmpty(),"late acquisition after close cannot install");
        }
    }
    public static void main(String[] args) throws Throwable {
        try { coldAndWarm(); failureAndIsolation(); }
        finally { n76.k.a.c=new PinusClassLoader(); DensityHooks.failAt=0; DensityHooks.failTarget=null; }
        System.out.println("PASS DPI Pinus loader/render contract: "+checks+" assertions, 160 cold/warm cycles; real installer/managers, child-first loader, lazy budget, cache reset, rollback/independence and late-close checks; not ART/Chromium pixels/device acceptance");
    }
}
