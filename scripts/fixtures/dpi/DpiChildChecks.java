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

/** Real child controller/grant/hooks/lifecycle; explicit host identity/platform doubles, no APK/ART recognition. */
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
        check(android.os.Handler.pending() == 0, "child cancels expiry and retry callbacks");
    }
    private static void licenseRecovery() throws Exception {
        Application app = new Application();
        app.resolver.snapshot = snapshot(false);
        var license = app.resolver.license;
        license.expires = 0;
        HostChildRuntime runtime = new HostChildRuntime(app, DensityHooks.api(), "com.tencent.mm:tools");
        runtime.start(); drain(runtime);
        FeatureRegistry registry = (FeatureRegistry) field(runtime, "features");
        check(!registry.authorized() && app.resolver.calls == 0 && app.resolver.observers.size() == 1,
                "denied child waits on observer without reading defaults");
        check(android.os.Handler.pending() == 0 && DensityHooks.hooks.isEmpty(), "denied child does not poll");
        app.resolver.snapshot = snapshot(true);
        for (int cycle = 0; cycle < 20; cycle++) {
            license.expires = android.os.SystemClock.elapsedRealtime() + 200;
            app.resolver.notifyConfig(); drain(runtime);
            check(registry.authorized() && DensityHooks.hooks.size() == 22 && app.resources.impl.config.densityDpi == 320,
                    "valid grant restores the first authorized DPI configuration");
            check(android.os.Handler.onlyExpiry(license.expires) && app.resolver.observers.size() == 1, "one expiry and observer");
            app.resolver.snapshot = snapshot(false);
            Runnable late = android.os.Handler.captured();
            license.expires += 100;
            app.resolver.notifyConfig(); drain(runtime);
            int reads = license.reads;
            late.run(); drain(runtime);
            check(registry.authorized() && license.reads == reads && android.os.Handler.onlyExpiry(license.expires),
                    "renewal discards the old expiry and does not read again");
            // LicenseAuthority sends 1 + expires. Preserve the same observer and latched config.
            license.expires = com.nice.mm.core.license.OfflineLicenseVerifier.PERMANENT_EXPIRY - 1;
            app.resolver.notifyConfig(); drain(runtime);
            reads = license.reads;
            late.run(); drain(runtime);
            check(registry.authorized() && license.reads == reads && android.os.Handler.pending() == 0
                    && app.resolver.observers.size() == 1, "permanent child grant cancels expiry, no re-read");
            license.expires = android.os.SystemClock.elapsedRealtime() + 300;
            app.resolver.notifyConfig(); drain(runtime);
            check(android.os.Handler.onlyExpiry(license.expires), "finite after permanent re-arms exactly once");
            android.os.Handler.advance(300); drain(runtime);
            check(!registry.authorized() && DensityHooks.hooks.isEmpty(), "expiry releases child hooks");
            check(app.resources.impl.config.densityDpi == 320, "previous resource changes remain restart-bound");
            var nativeConfig = new android.content.res.Configuration();
            var nativeMetrics = new android.util.DisplayMetrics();
            nativeConfig.densityDpi = nativeMetrics.densityDpi = 480;
            nativeMetrics.density = 3f;
            app.resources.updateConfiguration(nativeConfig, nativeMetrics);
            check(app.resources.impl.config.densityDpi == 480 && app.resources.impl.metrics.densityDpi == 480,
                    "expired child does not intercept native resource updates");
            check(android.os.Handler.pending() == 0 && app.resolver.observers.size() == 1, "expiry retains just the observer");
        }
        close(runtime);
        check(app.resolver.observers.isEmpty() && app.callbacks.isEmpty(), "close removes observers");
        System.out.println("PASS child grant, permanent transitions, expiry and recovery, 20 cycles, stale callback, subsequent native DPI updates and release");
    }
    private static void runningOutage() throws Exception {
        Application app = new Application();
        Bundle valid = snapshot(true);
        app.resolver.snapshot = valid;
        HostChildRuntime runtime = new HostChildRuntime(app, DensityHooks.api(), "com.tencent.mm:tools");
        runtime.start(); drain(runtime);
        try {
            FeatureRegistry registry = (FeatureRegistry) field(runtime, "features");
            var license = app.resolver.license;
            for (int i = 0; i < 20; i++) {
                int before = license.reads;
                license.transportFailure = (i % 2 == 0);
                app.resolver.snapshot = license.transportFailure ? valid : null;
                app.resolver.notifyConfig(); drain(runtime);
                check(!registry.authorized() && registry.fullyStopped() && DensityHooks.hooks.isEmpty(),
                        "running child stops rather than using a cached license or snapshot");
                check(android.os.Handler.pending() == 1 && android.os.Handler.nextDelay() == 250,
                        "each new outage replaces the expiry with one retry");
                license.transportFailure = false;
                app.resolver.snapshot = valid;
                android.os.Handler.advance(250); drain(runtime);
                check(license.reads == before + 2 && registry.authorized() && DensityHooks.hooks.size() == 22,
                        "headless child revalidates and installs once without resume");
                check(android.os.Handler.onlyExpiry(license.expires) && app.resolver.observers.size() == 1
                        && app.broadcasts == 0, "no duplicate timer, observer or grant request");
            }
            app.resolver.snapshot = null;
            app.resolver.notifyConfig(); drain(runtime);
            license.expires = 0;
            int calls = app.resolver.calls;
            android.os.Handler.advance(250); drain(runtime);
            check(!registry.authorized() && android.os.Handler.pending() == 0 && app.resolver.calls == calls,
                    "a real denial during recovery stops the window before any snapshot");
        } finally { close(runtime); }
        System.out.println("PASS child in-process transport/snapshot recovery, 20 cycles and denial during retry");
    }
    public static void main(String[] args) throws Exception {
        licenseRecovery();
        runningOutage();
        for(boolean granted:new boolean[]{true,false}) {
            Application app=new Application();app.granted=granted;app.resolver.snapshot=snapshot(true);
            HostChildRuntime runtime=new HostChildRuntime(app,DensityHooks.api(),"com.tencent.mm:appbrand0");runtime.start();runtime.start();drain(runtime);
            check(DensityHooks.hooks.size()==22 && app.resources.impl.config.densityDpi==320,"granted/handshake path installs real DPI only");
            check(app.broadcasts==(granted?0:1),"existing grant avoids handshake; fallback one fixed-host request");
            FeatureRegistry registry=(FeatureRegistry)field(runtime,"features");
            check(registry.states().keySet().equals(Set.of(DpiSettings.ID, DisableHotUpdateSettings.ID)),"child registers only DPI/hot-update definitions");
            check(app.callbacks.size()==1 && app.resolver.observers.size()==1,"one lifecycle signal and one shared observer");
            int calls=app.resolver.calls, identityChecks=app.currentChecks;app.resolver.snapshot=snapshot(false);
            for(int cycle=0;cycle<20;cycle++){app.callbacks.get(0).onActivityResumed(null);drain(runtime);}
            check(app.currentChecks==identityChecks+20 && app.captures==1,"healthy resume checks current identity once, startup captures once");
            check(app.resolver.calls==calls && DensityHooks.hooks.size()==22 && android.os.Handler.onlyExpiry(app.resolver.license.expires),
                    "editing config is restart-bound; healthy resume does not read config or poll");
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
        check(DensityHooks.hooks.size()==22,"headless child recovers configuration on bounded retry without Activity resume");
        check(unavailable.broadcasts==0 && unavailable.resolver.calls==2 && android.os.Handler.onlyExpiry(unavailable.resolver.license.expires),
                "existing grant: one read per attempt, no broadcasts or polling");
        close(recovering);
        Application denied=new Application();denied.granted=false;denied.grantFailure=true;denied.resolver.snapshot=snapshot(true);
        HostChildRuntime waiting=new HostChildRuntime(denied,DensityHooks.api(),"com.tencent.mm:tools");waiting.start();drain(waiting);
        check(denied.broadcasts==1 && denied.resolver.calls==0 && DensityHooks.hooks.isEmpty(),"denied child must not read before grant");
        denied.grantFailure=false;android.os.Handler.advance(250);drain(waiting);
        check(denied.broadcasts==2 && denied.resolver.calls==1 && DensityHooks.hooks.size()==22,
                "headless child retries denied grant and uses first valid snapshot");
        close(waiting);check(android.os.Handler.pending()==0,"headless child cancels remaining config retry");
        // Controller-level recovery must retain the first valid restart snapshot after install failure.
        for (int position = 1; position <= 22; position++) {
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
            check(DensityHooks.hooks.size() == 22 && failed.resources.impl.config.densityDpi == 320,
                    "lifecycle retry restores the same restart-bound configuration");
            close(retrying); check(failed.callbacks.isEmpty(), "retrying child releases lifecycle registration");
        }
        for(int change=0;change<3;change++) {
            Application app=new Application();app.resolver.snapshot=snapshot(true);
            HostChildRuntime runtime=new HostChildRuntime(app,DensityHooks.api(),"com.tencent.mm:tools");runtime.start();drain(runtime);
            check(DensityHooks.hooks.size()==22,"identity change starts from installed child");
            int calls=app.resolver.calls, identityChecks=app.currentChecks;
            var stale=app.callbacks.get(0);
            if(change==0)app.hostBuild++;
            else if(change==1)app.hostLoader=new ClassLoader(app.hostLoader){};
            else app.hostElement=new Object();
            stale.onActivityResumed(null);drain(runtime);
            check(((java.util.concurrent.atomic.AtomicBoolean)field(runtime,"closed")).get(),"identity change closes child runtime");
            close(runtime);
            check(app.currentChecks==identityChecks+1 && app.captures==1 && app.resolver.calls==calls,
                    "changed identity is checked without recapture or configuration read");
            check(app.callbacks.isEmpty() && android.os.Handler.pending()==0,
                    "identity change unregisters lifecycle and leaves no retry");
            // DPI is restart-bound: unhooking does not restore previously mutated resource values.
            var nativeConfig=new android.content.res.Configuration();nativeConfig.densityDpi=600;
            var nativeMetrics=new android.util.DisplayMetrics();nativeMetrics.densityDpi=600;nativeMetrics.density=3.75f;
            app.resources.updateConfiguration(nativeConfig,nativeMetrics);
            check(app.resources.impl.config.densityDpi==600 && app.resources.impl.metrics.densityDpi==600,
                    "closed child no longer intercepts subsequent native resource updates");
            stale.onActivityResumed(null);
            check(app.currentChecks==identityChecks+1 && app.resolver.calls==calls && DensityHooks.hooks.isEmpty(),
                    "late resume cannot revive invalidated child");
        }
        Application unknownBuild=new Application();unknownBuild.knownBuild=false;unknownBuild.resolver.snapshot=snapshot(true);
        HostChildRuntime unknown=new HostChildRuntime(unknownBuild,DensityHooks.api(),"com.tencent.mm:tools");unknown.start();drain(unknown);close(unknown);
        check(unknownBuild.captures==1 && unknownBuild.resolver.calls==0 && unknownBuild.callbacks.isEmpty(),
                "explicit unknown build at version 3180 exits before configuration or hooks");
        Application unsupported=new Application();unsupported.packages.info.versionCode=3181;unsupported.resolver.snapshot=snapshot(true);
        HostChildRuntime old=new HostChildRuntime(unsupported,DensityHooks.api(),"com.tencent.mm:tools");old.start();drain(old);close(old);
        check(unsupported.resolver.calls==0 && unsupported.callbacks.isEmpty(),"unsupported version has no configuration/hook setup");
        try {new HostChildRuntime(new Application(),DensityHooks.api(),"another.package:push");throw new AssertionError("unsupported child accepted");}
        catch(IllegalArgumentException expected){check(true,"foreign package process refused");}
        System.out.println("PASS real HostChildRuntime/config grant/lifecycle/managed installer: " + checks + " assertions; healthy resume identity-only checks, build/loader/element invalidation and unknown-build exit; explicit host identity/snapshot/Binder/platform doubles, not APK recognition, ART or real subprocess/IPC acceptance");
    }
}