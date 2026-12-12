package com.nice.mm.runtime;

import android.app.Application;
import android.os.Bundle;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ControlScheduler;
import fixture.DensityHooks;
import java.lang.reflect.Field;
import java.util.*;
import java.util.concurrent.*;

/** Real child controller, grant receiver, managed hooks and lifecycle adapter, explicit platform/Binder doubles. */
public final class DpiChildChecks {
    private static int checks;
    private static void check(boolean value, String label) { checks++; if (!value) throw new AssertionError(label); }
    private static Object field(Object owner, String name) throws Exception {
        Field field=owner.getClass().getDeclaredField(name);field.setAccessible(true);return field.get(owner);
    }
    private static Bundle snapshot(boolean enabled) throws Exception {
        var values=new TreeMap<String,Object>(ConfigSchema.standard().defaults());
        values.put(DpiSettings.ENABLED.id(),enabled);values.put(DpiSettings.DPI.id(),320);
        Bundle result=new Bundle();result.putBoolean("ok",true);result.putByteArray("config",ConfigCodec.encode(ConfigSchema.standard(),values,true));return result;
    }
    private static void drain(HostChildRuntime runtime) throws Exception {
        ControlScheduler control=(ControlScheduler)field(runtime,"control");
        for(int i=0;i<3;i++) {
            CountDownLatch barrier=new CountDownLatch(1);
            try { control.submit(null,barrier::countDown);check(barrier.await(5,TimeUnit.SECONDS),"control drains"); }
            catch(RejectedExecutionException closed) { check(control.awaitTermination(5,TimeUnit.SECONDS),"closed worker terminates");return; }
        }
    }
    private static void close(HostChildRuntime runtime) throws Exception {
        runtime.close();check(((ControlScheduler)field(runtime,"control")).awaitTermination(5,TimeUnit.SECONDS),"child worker stops");
        check(DensityHooks.hooks.isEmpty(),"child cleanup returns hooks");
    }
    public static void main(String[] args) throws Exception {
        for(boolean granted:new boolean[]{true,false}) {
            Application app=new Application();app.granted=granted;app.resolver.snapshot=snapshot(true);
            HostChildRuntime runtime=new HostChildRuntime(app,DensityHooks.api(),"com.tencent.mm:appbrand0");runtime.start();runtime.start();drain(runtime);
            check(DensityHooks.hooks.size()==18 && app.resources.impl.config.densityDpi==320,"granted/handshake path installs real DPI only");
            check(app.broadcasts==(granted?0:1),"existing grant avoids handshake; fallback one fixed-host request");
            FeatureRegistry registry=(FeatureRegistry)field(runtime,"features");
            check(registry.states().keySet().equals(Set.of(DpiSettings.ID, DisableHotUpdateSettings.ID)),"child registers only DPI/hot-update definitions");
            check(app.callbacks.size()==1,"one lifecycle signal, no config observer");
            int calls=app.resolver.calls;app.resolver.snapshot=snapshot(false);app.callbacks.get(0).onActivityResumed(null);drain(runtime);
            check(app.resolver.calls==calls && DensityHooks.hooks.size()==18,"editing config is restart-bound, no child polling");
            close(runtime);check(app.callbacks.isEmpty(),"child unregisters recovery");
            Application next=new Application();next.resolver.snapshot=snapshot(false);
            HostChildRuntime disabled=new HostChildRuntime(next,DensityHooks.api(),"com.tencent.mm:appbrand0");disabled.start();drain(disabled);close(disabled);
            check(next.callbacks.isEmpty() && next.resources.impl.config.densityDpi==480,"restart applies disabled and releases child resources");
        }
        Application unavailable=new Application();unavailable.resolver.snapshot=null;
        HostChildRuntime recovering=new HostChildRuntime(unavailable,DensityHooks.api(),"com.tencent.mm:tools");recovering.start();drain(recovering);
        check(DensityHooks.hooks.isEmpty() && unavailable.callbacks.size()==1,"missing config not guessed/default-latched");
        unavailable.resolver.snapshot=snapshot(true);
        android.os.Handler.advance(250);drain(recovering);
        check(DensityHooks.hooks.size()==18,"headless child recovers configuration on bounded retry without Activity resume");
        check(unavailable.broadcasts==0 && unavailable.resolver.calls==2 && android.os.Handler.pending()==0,
                "existing grant: one read per attempt, no broadcasts or idle callbacks");
        close(recovering);
        Application denied=new Application();denied.granted=false;denied.grantFailure=true;denied.resolver.snapshot=snapshot(true);
        HostChildRuntime waiting=new HostChildRuntime(denied,DensityHooks.api(),"com.tencent.mm:tools");waiting.start();drain(waiting);
        check(denied.broadcasts==1 && denied.resolver.calls==0 && DensityHooks.hooks.isEmpty(),"denied child must not read before grant");
        denied.grantFailure=false;android.os.Handler.advance(250);drain(waiting);
        check(denied.broadcasts==2 && denied.resolver.calls==1 && DensityHooks.hooks.size()==18,
                "headless child retries denied grant and uses first valid snapshot");
        close(waiting);check(android.os.Handler.pending()==0,"headless child cancels remaining config retry");
        // Controller-level recovery must retain the first valid restart snapshot after install failure.
        for (int position = 1; position <= 18; position++) {
            Application failed = new Application(); failed.resolver.snapshot = snapshot(true);
            DensityHooks.install = 0; DensityHooks.failAt = position;
            HostChildRuntime retrying = new HostChildRuntime(failed, DensityHooks.api(), "com.tencent.mm:tools");
            retrying.start(); drain(retrying);
            FeatureRegistry registry = (FeatureRegistry) field(retrying, "features");
            check("FAILED".equals(registry.states().get(DpiSettings.ID)), "child reports failed installation");
            check(DensityHooks.hooks.isEmpty() && failed.resources.impl.config.densityDpi == 480,
                    "all child install positions roll back without partial density");
            DensityHooks.failAt = 0;
            failed.resolver.snapshot = snapshot(false); // A later edit cannot replace the latched enabled snapshot.
            failed.callbacks.get(0).onActivityResumed(null); drain(retrying);
            check(DensityHooks.hooks.size() == 18 && failed.resources.impl.config.densityDpi == 320,
                    "lifecycle retry restores the same restart-bound configuration");
            close(retrying); check(failed.callbacks.isEmpty(), "retrying child releases lifecycle registration");
        }
        Application unsupported=new Application();unsupported.packages.info.versionCode=3181;unsupported.resolver.snapshot=snapshot(true);
        HostChildRuntime old=new HostChildRuntime(unsupported,DensityHooks.api(),"com.tencent.mm:tools");old.start();drain(old);close(old);
        check(unsupported.resolver.calls==0 && unsupported.callbacks.isEmpty(),"unsupported version has no configuration/hook setup");
        try {new HostChildRuntime(new Application(),DensityHooks.api(),"another.package:push");throw new AssertionError("unsupported child accepted");}
        catch(IllegalArgumentException expected){check(true,"foreign package process refused");}
        System.out.println("PASS real HostChildRuntime/config grant/lifecycle/managed installer: " + checks + " assertions; snapshot/Binder/platform doubles, not real Android subprocess or IPC acceptance");
    }
}