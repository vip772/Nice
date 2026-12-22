package com.nice.mm.runtime;

import android.app.Application;
import android.os.Bundle;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import com.nice.mm.runtime.features.hotupdate.DisableHotUpdateFeature;
import com.nice.mm.runtime.features.dpi.DpiFeature;
import fixture.DensityHooks;
import fixture.HostDex;
import fixture.PatchTargets;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;

/** Production installers/controllers/managers with explicit Android, DEX and native hook doubles. */
public final class HotUpdateRuntimeChecks {
    private static int checks;
    private static final String HOT=DisableHotUpdateSettings.ID;
    private static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    private static FeatureDefinition definition(String id){return FeatureDefinitions.all().stream().filter(d->d.id().equals(id)).findFirst().orElseThrow();}
    private static TreeMap<String,Object> values(boolean hot,boolean dpi){
        var v=new TreeMap<String,Object>(ConfigSchema.standard().defaults());v.put(DisableHotUpdateSettings.ENABLED.id(),hot);
        v.put(DpiSettings.ENABLED.id(),dpi);v.put(DpiSettings.DPI.id(),320);return v;
    }
    private static Object field(Object value,String name)throws Exception{Field f=value.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(value);}
    private static long used(RuntimeServices s,String name)throws Exception{return ((ResourceBudget)field(s,name)).used(HOT);}
    private static Set<Method> expectedTargets(boolean hot, boolean dpi) throws Exception {
        var targets = new HashSet<Method>();
        if (hot) {
            for (int index = 0; index < 8; index++) targets.add(PatchTargets.class.getMethod("c" + index,
                    com.tencent.mm.plugin.hp.util.TinkerSyncResponse.class));
            targets.add(PatchTargets.class.getMethod("u0", java.io.File.class));
            targets.add(PatchTargets.class.getMethod("manual", String.class,
                    com.tencent.mm.plugin.hp.util.TinkerSyncResponse.class));
            targets.add(com.tencent.mm.hotpatch.LegacyTinkerCore.PatchService.class.getMethod("a",
                    com.tencent.tinker.lib.service.PatchResult.class));
        }
        if (dpi) {
            Class<?> metrics = android.util.DisplayMetrics.class, config = android.content.res.Configuration.class;
            for (Class<?> type : List.of(android.content.res.Resources.class, le5.j.class,
                    com.tencent.mm.plugin.appbrand.widget.a.class, com.tencent.mm.plugin.appbrand.ui.w9.class)) {
                targets.add(type.getMethod("getDisplayMetrics"));
                targets.add(type.getMethod("getConfiguration"));
            }
            targets.add(le5.f.class.getMethod("e"));
            targets.add(le5.f.class.getMethod("d"));
            targets.add(le5.f.class.getMethod("b", config));
            targets.add(android.content.res.ResourcesImpl.class.getMethod("updateConfiguration", config, metrics,
                    android.content.res.CompatibilityInfo.class));
            targets.add(android.content.res.Resources.class.getMethod("updateConfiguration", config, metrics));
            targets.add(xc1.f.class.getMethod("a", metrics, config));
            targets.add(com.tencent.mm.plugin.appbrand.ui.w9.class.getMethod("c", config, metrics, boolean.class));
            targets.add(com.tencent.mm.plugin.appbrand.platform.window.activity.r0.class.getMethod("D",
                    android.app.Activity.class, boolean.class));
            targets.add(com.tencent.mm.plugin.appbrand.widget.halfscreen.f.class.getMethod("getVDisplayMetrics"));
            targets.add(af.g.class.getMethod("getDisplayMetrics"));
            targets.add(af.g.class.getMethod("getVDisplayMetrics", boolean.class));
            targets.add(ke5.a.class.getMethod("f", android.content.Context.class, int.class));
            targets.add(th5.a.class.getMethod("e", android.content.res.Resources.class, int.class, float.class));
            targets.add(n76.l.class.getMethod("b"));
            targets.add(Class.forName("org.chromium.ui.display.PhysicalDisplayAndroid", false, n76.k.a.c)
                    .getMethod("getForcedDIPScale"));
        }
        return targets;
    }
    private static void selection(boolean hot, boolean dpi, String label) throws Exception {
        check(DensityHooks.hooks.keySet().equals(expectedTargets(hot, dpi)), label + ": exact hot/DPI targets");
    }
    private static void released(RuntimeServices s)throws Exception{
        check(DensityHooks.hooks.isEmpty(),"all physical hooks released");
        for(String n:List.of("handles","ownedHandles","capabilityLeases"))check(used(s,n)==0,"released "+n);
        check(HostDex.opened==HostDex.closed,"every temporary DEX backend closed");
    }
    private static FeatureRegistry registry(RuntimeServices s,Application app,List<Throwable> errors,boolean dpi)throws Exception{
        s.initializeHost(app);var r=new FeatureRegistry(ConfigSchema.standard(),s,"com.tencent.mm",errors::add);
        r.register(definition(HOT),ctx->DisableHotUpdateFeature.install(ctx,app));
        if(dpi)r.register(definition(DpiSettings.ID),ctx->DpiFeature.install(ctx,app));return r;
    }
    private static void blocked()throws Throwable{
        for(var entry:List.copyOf(DensityHooks.hooks.entrySet())){
            Method m=(Method)entry.getKey();Object result=DensityHooks.invoke(entry.getValue(),m,null,new Object[m.getParameterCount()],args->{throw new AssertionError("patch body ran");});
            Class<?> t=m.getReturnType();Object expected;
            if(t==int.class||t==Integer.class)expected=0;
            else if(t==boolean.class||t==Boolean.class)expected=false;
            else if(t==long.class||t==Long.class)expected=0L;
            else expected=null;
            check(Objects.equals(result,expected),"source blocked return "+m);
        }
        check(!DensityHooks.hooks.containsKey(PatchTargets.class.getMethod("onGYNetEnd",int.class,Object.class)),"general network callback untouched");
        check(!DensityHooks.hooks.containsKey(PatchTargets.class.getMethod("manualSecond",String.class,com.tencent.mm.plugin.hp.util.TinkerSyncResponse.class)),"only first valid manual target");
        check(!DensityHooks.hooks.containsKey(PatchTargets.class.getMethod("manualWrong",String.class,com.tencent.mm.plugin.hp.util.TinkerSyncResponse.class)),"manual return filter");
    }
    private static void cycles()throws Throwable{
        HostDex.reset();var errors=new ArrayList<Throwable>();
        try(var s=new RuntimeServices(DensityHooks.api(),errors::add)){
            var r=registry(s,new Application(),errors,false);
            for(int i=0;i<20;i++){
                r.apply(values(true,false),3180);check(DensityHooks.hooks.size()==11,"consumer/file/manual/legacy installed");
                check("ENABLED".equals(r.states().get(HOT)),"enabled state");
                check(used(s,"handles")==12&&used(s,"capabilityLeases")==1,"11 hooks plus DEX lease charged");
                if(i==0)blocked();
                var m=PatchTargets.class.getMethod("c0",com.tencent.mm.plugin.hp.util.TinkerSyncResponse.class);var late=DensityHooks.hooks.get(m);
                r.apply(values(false,false),3180);released(s);
                check(DensityHooks.invoke(late,m,null,new Object[]{null},args->7).equals(7),"late old-generation callback proceeds");
            }r.close();
        }check(errors.isEmpty(),"no normal lifecycle errors");
    }
    private static void failures()throws Exception{
        for(int position=1;position<=11;position++){
            HostDex.reset();DensityHooks.install=0;DensityHooks.failAt=position;var errors=new ArrayList<Throwable>();
            try(var s=new RuntimeServices(DensityHooks.api(),errors::add)){
                var r=registry(s,new Application(),errors,false);r.apply(values(true,false),3180);
                check("FAILED".equals(r.states().get(HOT))&&!errors.isEmpty(),"each install position reports failure");released(s);
                DensityHooks.failAt=0;r.apply(values(true,false),3180);check(DensityHooks.hooks.size()==11,"retry installs after rollback");r.close();released(s);
            }
        }
        HostDex.reset();var errors=new ArrayList<Throwable>();
        try(var s=new RuntimeServices(DensityHooks.api(),errors::add)){
            var r=registry(s,new Application(),errors,false);r.apply(values(true,false),3180);
            DensityHooks.failUnhook=true;r.apply(values(false,false),3180);
            check("FAILED".equals(r.states().get(HOT))&&used(s,"handles")>=11,"failed cleanup remains charged");
            int before=DensityHooks.install;r.apply(values(true,false),3180);check(before==DensityHooks.install,"old debt blocks new generation");
            DensityHooks.failUnhook=false;r.apply(values(false,false),3180);released(s);r.close();
        }
        HostDex.reset();HostDex.fail=true;errors.clear();
        try(var s=new RuntimeServices(DensityHooks.api(),errors::add)){
            var r=registry(s,new Application(),errors,false);r.apply(values(true,false),3180);
            check("FAILED".equals(r.states().get(HOT)),"real scan failure is not optional absence");released(s);r.close();
        }
        HostDex.reset();HostDex.empty=true;errors.clear();
        try(var s=new RuntimeServices(DensityHooks.api(),errors::add)){
            var r=registry(s,new Application(),errors,false);r.apply(values(true,false),3180);
            check(DensityHooks.hooks.size()==1&&"ENABLED".equals(r.states().get(HOT)),"optional DEX paths missing retains Legacy service");r.close();released(s);
        }
    }
    private static void capacity()throws Exception{
        for(boolean reduced:new boolean[]{false,true}){
            HostDex.reset();HostDex.full=true;var original=definition(HOT);
            var d=reduced?new FeatureDefinition(original.category(),original.id(),original.title(),original.keywords(),original.route(),
                original.enabled(),original.settings(),original.processes(),original.versions(),original.resourceLimit(),
                new FeatureBudget(33,35,1,0,0,0,0,1,0,0)):original;
            var errors=new ArrayList<Throwable>();
            try(var s=new RuntimeServices(DensityHooks.api(),errors::add,List.of(d))){
                var app=new Application();s.initializeHost(app);var r=new FeatureRegistry(ConfigSchema.standard(),s,"com.tencent.mm",errors::add);
                r.register(d,c->DisableHotUpdateFeature.install(c,app));r.apply(values(true,false),3180);
                if(reduced)check("FAILED".equals(r.states().get(HOT))&&DensityHooks.hooks.isEmpty(),"33 refuses target 34 and rolls back");
                else check(DensityHooks.hooks.size()==34&&used(s,"handles")==35&&errors.isEmpty(),"exact declared maximum admitted");
                r.close();released(s);
            }
        }HostDex.reset();
    }
    private static void coexistence()throws Throwable{
        for(boolean hotFirst:new boolean[]{true,false}){
            HostDex.reset();var errors=new ArrayList<Throwable>();
            try(var s=new RuntimeServices(DensityHooks.api(),errors::add)){
                var app=new Application();var r=registry(s,app,errors,true);
                for(int i=0;i<20;i++){
                    r.apply(values(hotFirst,!hotFirst),3180);selection(hotFirst,!hotFirst,"independent single enable");
                    r.apply(values(true,true),3180);selection(true,true,"both functions coexist");
                    r.apply(values(!hotFirst,hotFirst),3180);selection(!hotFirst,hotFirst,"closing first preserves second");
                    if(hotFirst)check(app.resources.getDisplayMetrics().densityDpi==320,"DPI remains active after hot-update close");else blocked();
                    r.apply(values(false,false),3180);released(s);
                }r.close();check(errors.isEmpty(),"both activation orders have no errors");
            }
        }
    }
    private static Bundle snapshot(boolean hot,boolean dpi)throws Exception{
        Bundle b=new Bundle();b.putBoolean("ok",true);b.putByteArray("config",ConfigCodec.encode(ConfigSchema.standard(),values(hot,dpi),true));return b;
    }
    private static void drain(HostChildRuntime r)throws Exception{
        ControlScheduler c=(ControlScheduler)field(r,"control");
        for(int i=0;i<3;i++){CountDownLatch latch=new CountDownLatch(1);try{c.submit(null,latch::countDown);check(latch.await(5,TimeUnit.SECONDS),"child lane drains");}
            catch(RejectedExecutionException done){check(c.awaitTermination(5,TimeUnit.SECONDS),"child lane terminates");return;}}
    }
    private static void child()throws Exception{
        for(String process:List.of("com.tencent.mm:push","com.tencent.mm:tools")){
            HostDex.reset();var app=new Application();app.resolver.snapshot=snapshot(true,process.endsWith(":tools"));
            var r=new HostChildRuntime(app,DensityHooks.api(),process);r.start();drain(r);
            boolean dpi=process.endsWith(":tools");selection(true,dpi,"private process installs applicable definitions only");
            check(app.resolver.observers.size()==1,"one managed configuration observer");
            app.resolver.snapshot=null;app.resolver.notifyConfig();drain(r);
            selection(false,false,"unavailable snapshot retires business hooks without latching defaults");
            check(app.resolver.observers.size()==1 && android.os.Handler.pending()==0,
                    "snapshot failure retains the observer but cancels expiry");
            app.resolver.snapshot=snapshot(true,dpi);app.resolver.notifyConfig();drain(r);
            selection(true,dpi,"valid snapshot recovers both eligible owners");
            app.resolver.license.expires=0;app.resolver.notifyConfig();drain(r);
            selection(false,false,"license denial releases hot-update and DPI together");
            check(app.resolver.observers.size()==1 && android.os.Handler.pending()==0,
                    "one observer remains for license recovery without polling");
            app.resolver.license.expires=android.os.SystemClock.elapsedRealtime()+60_000;
            app.resolver.notifyConfig();drain(r);
            selection(true,dpi,"renewal reinstalls exactly the applicable owners");
            app.granted=false;
            app.resolver.snapshot=snapshot(false,dpi);app.resolver.notifyConfig();drain(r);
            check(app.broadcasts==1 && app.granted && (dpi
                    ? android.os.Handler.onlyExpiry(app.resolver.license.expires) : android.os.Handler.pending()==0),
                    "live child reconnects on grant loss without returning to startup timers");
            selection(false,dpi,"disabling hot-update preserves only DPI targets");
            check(app.resolver.observers.size()==(dpi?1:0),
                    "only a surviving DPI generation needs the shared license observer");
            r.close();check(((ControlScheduler)field(r,"control")).awaitTermination(5,TimeUnit.SECONDS),"child closes");
            check(DensityHooks.hooks.isEmpty() && app.callbacks.isEmpty() && app.resolver.observers.isEmpty()
                    && android.os.Handler.pending()==0, "child releases hooks, recovery, observer and expiry");
        }
        HostDex.reset();var app=new Application();app.resolver.snapshot=snapshot(false,false);
        var r=new HostChildRuntime(app,DensityHooks.api(),"com.tencent.mm:push");r.start();drain(r);
        check(app.callbacks.isEmpty()&&app.resolver.observers.isEmpty()&&HostDex.opened==0,"disabled private process exits without DEX/persistent listener");
    }
    public static void main(String[] args)throws Throwable{
        cycles();failures();capacity();coexistence();child();
        System.out.println("PASS production hot-update installer/return semantics/20 cycles/all install failures/late callback/cleanup debt/exact capacity/DPI both orders/child observer: "+checks+" assertions; explicit DEX/Android/native doubles, not ART or device acceptance");
    }
}
