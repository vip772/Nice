package com.nice.mm.runtime;

import android.app.Application;
import android.os.Handler;
import android.os.Looper;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.ControlScheduler;
import com.nice.mm.runtime.host.HostDirectory;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.*;

public final class DatabaseStartupChecks {
    private static final String MARKER = "com.nice.mm.core.host.HostNotReadyException";
    private static final String DB = RuntimeFeatures.DATABASE, OK = RuntimeFeatures.HEALTHY;
    private static final List<Long> DELAYS = List.of(250L,500L,1000L,2000L,4000L);
    private static java.nio.file.Path badSignature;
    private static final class Failure { final String feature; final Throwable error; Failure(String f,Throwable e){feature=f;error=e;} }
    static void check(boolean value,String message){if(!value)throw new AssertionError("regression: "+message);}
    static Object field(Object target,String name)throws Exception{var f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    static Throwable thrown(Throwing action)throws Exception{try{action.run();}catch(Throwable failure){return failure;}throw new AssertionError("regression: expected exception");}
    interface Throwing {void run()throws Exception;}
    static void marker(Throwable failure,String description){check(failure.getClass().getName().equals(MARKER),description+" exact readiness marker, got "+failure);}
    static boolean waiting(FeatureRegistry registry)throws Exception{return (boolean)FeatureRegistry.class.getMethod("waitingForHost").invoke(registry);}
    static void changed(HostRecoverySignals signals)throws Exception{HostRecoverySignals.class.getMethod("dependenciesChanged").invoke(signals);Handler.drain();}
    static HostRecoverySignals signals(Application app,BooleanSupplier needed,BooleanSupplier wait,Runnable refresh)throws Exception{
        return (HostRecoverySignals)HostRecoverySignals.class.getMethod("open",Application.class,BooleanSupplier.class,BooleanSupplier.class,Runnable.class).invoke(null,app,needed,wait,refresh);
    }
    static FeatureRegistry registry(RuntimeServices services,List<Failure> errors,boolean tagged)throws Exception{
        if(!tagged)return new FeatureRegistry(ConfigSchema.standard(),services,"com.tencent.mm",error->errors.add(new Failure("legacy",error)));
        return (FeatureRegistry)FeatureRegistry.class.getMethod("withFeatureErrors",ConfigSchema.class,FeatureResources.class,String.class,BiConsumer.class)
                .invoke(null,ConfigSchema.standard(),services,"com.tencent.mm",(BiConsumer<String,Throwable>)(id,error)->errors.add(new Failure(id,error)));
    }
    static Map<String,Object> config(boolean database,boolean healthy){
        var values=new HashMap<String,Object>(ConfigSchema.standard().defaults());
        for(var definition:FeatureDefinitions.all()){
            if(definition.id().equals(DB)||definition.id().equals(OK)){
                boolean on=definition.id().equals(DB)?database:healthy;
                for(var key:definition.activationSwitches())values.put(key.id(),on);
            }
        }
        return values;
    }
    static RuntimeServices services(){return new RuntimeServices(new io.github.libxposed.api.XposedInterface(),failure->{throw new AssertionError(failure);});}
    static void reset(){Handler.reset();RuntimeFeatures.reset();gp0.j1.storage=null;gp0.j1.failure=null;gp0.j1.calls=0;qf5.k0.queryFailure=null;qf5.k0.account="fixture-account";qf5.k0.opened=0;qf5.k0.closed=0;}
    static FeatureRegistry register(RuntimeServices services,List<Failure> errors,boolean tagged)throws Exception{
        var registry=registry(services,errors,tagged);RuntimeFeatures.register(registry,new Application());return registry;
    }
    static void noLeases(RuntimeServices services)throws Exception{
        check((int)field(services.capabilities,"leases")==0,"all production capability leases released");
        check(services.owned.used()==0,"all production resource budget permits released");
    }
    static void baselineBehavior()throws Exception{
        reset();var services=services();var errors=new ArrayList<Failure>();var registry=register(services,errors,false);
        try{
            gp0.j1.storage=new gp0.b0();registry.apply(config(true,false),3180);
            check("WAITING".equals(registry.states().get(DB)),"cold null database must be WAITING; actual="+registry.states().get(DB));
            check(errors.isEmpty(),"expected startup wait produces no lifecycle error");
        }finally{registry.close();services.close();}
        System.out.println("PASS behavioral baseline gate: actual null host field becomes quiet WAITING");
    }
    static void directoryClassification()throws Exception{
        reset();Class<?> type=Class.forName(MARKER);
        check(Modifier.isFinal(type.getModifiers())&&type.getSuperclass()==IllegalStateException.class,"readiness marker is final IllegalStateException");
        check(type.getConstructor().newInstance()!=null,"public no-arg readiness constructor");
        var directory=new HostDirectory(DatabaseStartupChecks.class.getClassLoader());
        marker(thrown(directory::databaseIdentity),"storage null");
        gp0.j1.storage=new gp0.b0();marker(thrown(directory::databaseIdentity),"f database null");
        var original=new IllegalStateException("real host fixture");gp0.j1.failure=original;
        check(thrown(directory::databaseIdentity)==original,"HostReflection preserves real host IllegalStateException identity");
        gp0.j1.ready();Object identity=gp0.j1.storage.f;check(directory.databaseIdentity()==identity,"ready wrapper identity returned");
        qf5.k0.queryFailure=original;check(thrown(directory::account)==original,"query host error remains ordinary exception");qf5.k0.queryFailure=null;
        check(directory.account().equals("fixture-account")&&qf5.k0.opened==qf5.k0.closed,"real query and cursor ownership exercised");
        var mainFailure=new Throwable[1];Looper.onMain(()->{try{directory.databaseIdentity();}catch(Throwable failure){mainFailure[0]=failure;}});
        check(mainFailure[0] instanceof IllegalStateException&&!mainFailure[0].getClass().getName().equals(MARKER),"worker-thread rejection is not WAITING");
        Throwable unsupported=thrown(directory::writeDatabaseIdentity);
        check(unsupported instanceof IllegalStateException&&!unsupported.getClass().getName().equals(MARKER),"unsupported write-wrapper error remains failure");
        qf5.k0.account=" ";marker(thrown(directory::account),"blank account");qf5.k0.account="fixture-account";
        for(qf5.k0 wrapper:List.of(new kh5.z(),new b83.l())){
            gp0.j1.storage.f=wrapper;wrapper.a=null;marker(thrown(directory::writeDatabaseIdentity),"known wrapper missing writable");
            wrapper.a=new Object();check(directory.writeDatabaseIdentity()==wrapper.a,"known wrapper returns exact live writable identity");
        }
        var split=new kh5.b0();gp0.j1.storage.f=split;marker(thrown(directory::writeDatabaseIdentity),"split holder null");
        split.b=new kh5.b0.Holder();marker(thrown(directory::writeDatabaseIdentity),"split both writable handles null");
        split.b.b=new Object();check(directory.writeDatabaseIdentity()==split.b.b,"split backup handle used");
        split.b.a=new Object();check(directory.writeDatabaseIdentity()==split.b.a,"split primary handle preferred");
        gp0.j1.storage.f=(qf5.k0)identity;check(qf5.k0.opened==qf5.k0.closed,"blank account query closes cursor");
        directory.close();check(thrown(directory::databaseIdentity) instanceof RejectedExecutionException,"closed directory rejection is not WAITING");
        ClassLoader missing=new ClassLoader(DatabaseStartupChecks.class.getClassLoader()){
            protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{if(name.equals("b41.u1"))throw new ClassNotFoundException(name);return super.loadClass(name,resolve);}
        };
        check(thrown(()->new HostDirectory(missing)) instanceof ClassNotFoundException,"constructor reflection error remains ordinary failure");
        try(var wrong=new java.net.URLClassLoader(new java.net.URL[]{badSignature.toUri().toURL()},DatabaseStartupChecks.class.getClassLoader()){
            protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{
                if(!name.equals("b41.u1"))return super.loadClass(name,resolve);
                Class<?> result=findLoadedClass(name);if(result==null)result=findClass(name);if(resolve)resolveClass(result);return result;
            }
        }){
            check(thrown(()->new HostDirectory(wrong)) instanceof NoSuchMethodException,"real member-name signature mismatch is not readiness");
        }
        System.out.println("PASS actual HostDirectory: storage/f null marker, ready identity, host exception identity, cursor close, worker/closed/write/reflection failures");
    }
    static final class Session implements AutoCloseable {
        final Application app=new Application();final RuntimeServices services=services();final List<Failure> errors=new CopyOnWriteArrayList<>();
        final FeatureRegistry registry;final ControlScheduler control;final HostRecoverySignals signals;
        volatile Map<String,Object> values=config(true,true);volatile boolean closed;volatile int refreshes;
        Session()throws Exception{
            registry=register(services,errors,true);
            control=new ControlScheduler(8,()->{},failure->errors.add(new Failure("control",failure)));
            signals=signals(app,()->!closed&&registry.needsRecovery(),()->{try{return !closed&&waiting(registry);}catch(Exception e){throw new AssertionError(e);}},this::request);
        }
        void request(){if(!closed)control.submit("refresh",()->{if(closed)return;refreshes++;registry.apply(values,3180);try{changed(signals);}catch(Exception e){throw new AssertionError(e);}});}
        void flush()throws Exception{for(int i=0;i<3;i++){var done=new CountDownLatch(1);control.submit(null,done::countDown);check(done.await(4,TimeUnit.SECONDS),"control worker flush");}Handler.drain();}
        void apply()throws Exception{request();flush();}
        void tick(long delay)throws Exception{Handler.advance(delay);flush();}
        void resume()throws Exception{Looper.onMain(()->app.listener.onActivityResumed(null));flush();}
        public void close()throws Exception{closed=true;signals.close();control.close();check(control.awaitTermination(4,TimeUnit.SECONDS),"control terminated");registry.close();services.close();noLeases(services);check(Handler.pending()==0,"session no residual callbacks");}
    }
    static void coldStarts(int rounds)throws Exception{
        for(int round=0;round<rounds;round++){
            reset();if(round%2==1)gp0.j1.storage=new gp0.b0();
            try(var s=new Session()){
                s.apply();check("WAITING".equals(s.registry.states().get(DB))&&waiting(s.registry),"cold registry waits");
                check(s.registry.needsRecovery(),"WAITING retains lifecycle event recovery gate");
                check(RuntimeFeatures.successes(DB)==0&&RuntimeFeatures.releases(DB)==1,"partial installer rolled back, no successful install reported");
                check(RuntimeFeatures.attempts(OK)==1&&"ENABLED".equals(s.registry.states().get(OK)),"healthy companion stays enabled");
                var lease=RuntimeFeatures.directoryLeases.get(OK);var directory=lease.get();int opens=s.services.openedDirectories;
                var stale=RuntimeFeatures.generations.get(DB).get(0);var lateCalls=new int[1];Runnable staleCallback=stale.guard(()->lateCalls[0]++);
                int readyAt=round%5;
                for(int retry=0;retry<=readyAt;retry++){
                    check(Handler.pending()==1&&Handler.nextDelay()==DELAYS.get(retry),"exact bounded retry delay "+retry);
                    if(retry==readyAt)gp0.j1.ready();
                    s.tick(DELAYS.get(retry));
                    check(RuntimeFeatures.attempts(OK)==1&&lease.get()==directory&&s.services.openedDirectories==opens,"waiting rollback preserves another feature directory lease");
                }
                check(RuntimeFeatures.successes(DB)==1&&"ENABLED".equals(s.registry.states().get(DB)),"null to ready installs without new resume");
                check(!waiting(s.registry)&&!s.registry.needsRecovery()&&Handler.pending()==0,"success cancels retry window");
                check(s.errors.isEmpty(),"cold wait is quiet");staleCallback.run();check(lateCalls[0]==0&&!stale.isActive(),"rolled-back generation rejects late callback");
                int attempts=RuntimeFeatures.attempts(DB);s.tick(100_000);check(RuntimeFeatures.attempts(DB)==attempts,"no idle polling after successful install");
                check(Handler.instances==1&&Handler.maximum<=1,"one Handler and at most one callback");
            }
        }
        System.out.println("PASS "+rounds+" cold-start rounds alternating storage/f null; all five readiness arrival points; no resume needed; healthy generation/shared directory lease retained");
    }
    static void finiteWindowAndResume()throws Exception{
        reset();try(var s=new Session()){
            s.apply();for(long delay:DELAYS)s.tick(delay);
            check(s.refreshes==6&&RuntimeFeatures.attempts(DB)==6,"initial attempt plus exactly five scheduled retries");
            check(Handler.delays.equals(DELAYS)&&Handler.pending()==0,"exact 250/500/1000/2000/4000ms window exhausted");
            s.tick(1_000_000);for(int i=0;i<20;i++)changed(s.signals);
            check(s.refreshes==6&&Handler.pending()==0,"always-null exhaustion remains stopped after dependency notifications");
            s.resume();check(s.refreshes==7&&Handler.nextDelay()==250,"next Activity resume reopens one finite window");
            for(long delay:DELAYS)s.tick(delay);
            check(s.refreshes==12&&Handler.pending()==0,"second window also stops after five retries");
            check(RuntimeFeatures.attempts(OK)==1&&s.errors.isEmpty()&&Handler.maximum==1,"exhaustion is quiet and healthy feature unchanged");
        }
        System.out.println("PASS always-null 5-retry bound, zero residual callbacks, no dependency-notification restart, next-resume finite restart");
    }
    static void cancellation()throws Exception{
        for(String mode:List.of("feature","configuration","runtime")){
            reset();var s=new Session();try{
                s.apply();Runnable late=Handler.captured();int attempts=RuntimeFeatures.attempts(DB);
                if(mode.equals("feature")){s.values=config(false,true);s.apply();check(!waiting(s.registry),"feature disable clears wait");}
                if(mode.equals("configuration")){s.registry.close();changed(s.signals);}
                if(mode.equals("runtime")){s.close();}
                check(Handler.pending()==0,"cancel timer after "+mode);Looper.onMain(late);Handler.advance(100_000);
                if(!s.closed)s.flush();check(RuntimeFeatures.attempts(DB)==attempts&&Handler.pending()==0,"late callback cannot reinstall after "+mode);
            }finally{if(!s.closed)s.close();}
        }
        reset();var app=new Application();var needed=new java.util.concurrent.atomic.AtomicBoolean(true);var refreshes=new int[1];
        var legacy=HostRecoverySignals.open(app,needed::get,()->refreshes[0]++);var late=app.listener;
        changed(legacy);Handler.advance(100_000);check(refreshes[0]==0&&Handler.instances==0,"legacy three-argument API has no timers");
        late.onActivityResumed(null);check(refreshes[0]==1,"legacy resume refresh preserved");needed.set(false);late.onActivityResumed(null);check(refreshes[0]==1,"legacy needed gate preserved");
        app.failRemove=true;check(thrown(legacy::close) instanceof IllegalStateException,"unregister failure exposed");needed.set(true);late.onActivityResumed(null);check(refreshes[0]==1,"close guard before unregister succeeds");
        app.failRemove=false;legacy.close();check(app.listener==null,"legacy unregister retry");
        System.out.println("PASS feature/config/runtime cancellation and manually delivered late callbacks; legacy event-only overload and unregister retry");
    }
    static void asynchronousInvalidationAndStaleWindow()throws Exception{
        reset();gp0.j1.ready();try(var s=new Session()){
            s.apply();var old=RuntimeFeatures.generations.get(DB).get(0);
            check(!s.registry.needsRecovery(),"ready registry starts with no recovery pending");
            old.abortInstallation();check(s.registry.needsRecovery(),"async abort updates event gate before another apply");
            s.resume();check(RuntimeFeatures.attempts(DB)==2&&!s.registry.needsRecovery(),"next resume replaces only invalidated generation");
            old.abortInstallation();check(!s.registry.needsRecovery(),"stale abort cannot dirty current gate");
            check(RuntimeFeatures.attempts(OK)==1,"async abort preserves healthy consumer");
        }
        reset();try(var s=new Session()){
            s.apply();Runnable expired=Handler.captured();
            s.values=config(false,true);s.apply();check(Handler.pending()==0,"disable cancels first wait window");
            s.values=config(true,true);s.apply();Runnable current=Handler.captured();
            check(current!=expired,"new wait callback has distinct identity");int attempts=RuntimeFeatures.attempts(DB);
            Looper.onMain(expired);s.flush();check(RuntimeFeatures.attempts(DB)==attempts&&Handler.captured()==current,"old wait callback cannot steal or trigger new wait window");
            gp0.j1.ready();s.tick(250);check("ENABLED".equals(s.registry.states().get(DB)),"current window remains able to install");
        }
        System.out.println("PASS asynchronous abort recovery gate, stale generation isolation and expired timer cannot consume a new wait window");
    }
    static void ordinaryFailureAndDirtyCleanup()throws Exception{
        reset();var errors=new ArrayList<Failure>();var services=services();var registry=register(services,errors,true);
        try{
            gp0.j1.ready();var host=new IllegalStateException("host actual");gp0.j1.failure=host;registry.apply(config(true,true),3180);
            check("FAILED".equals(registry.states().get(DB))&&!waiting(registry)&&registry.needsRecovery(),"real host IllegalStateException is FAILED without WAITING");
            check(errors.stream().anyMatch(e->e.feature.equals(DB)&&e.error==host),"actual failing feature ID and exact host exception reported");
            check("ENABLED".equals(registry.states().get(OK)),"ordinary failure does not affect companion");
            gp0.j1.failure=null;registry.apply(config(true,true),3180);check("ENABLED".equals(registry.states().get(DB)),"ordinary failure remains event retryable");
        }finally{registry.close();services.close();noLeases(services);}
        reset();errors=new ArrayList<>();services=services();registry=registry(services,errors,true);
        ClassLoader missing=new ClassLoader(DatabaseStartupChecks.class.getClassLoader()){
            protected Class<?> loadClass(String name,boolean resolve)throws ClassNotFoundException{if(name.equals("gp0.j1"))throw new ClassNotFoundException(name);return super.loadClass(name,resolve);}
        };
        var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals(DB)).findFirst().orElseThrow();
        registry.register(definition,context->{try(var directory=new HostDirectory(missing)){directory.databaseIdentity();}});
        try{
            registry.apply(config(true,false),3180);
            check("FAILED".equals(registry.states().get(DB))&&!waiting(registry),"real reflection error cannot become WAITING");
            check(errors.size()==1&&errors.get(0).feature.equals(DB)&&errors.get(0).error instanceof ClassNotFoundException,"reflection error keeps feature ID");
        }finally{registry.close();services.close();noLeases(services);}
        reset();services=services();errors=new ArrayList<>();registry=register(services,errors,true);
        try{
            services.blockDirtyCleanup=true;RuntimeFeatures.dirty=true;registry.apply(config(true,true),3180);
            check("FAILED".equals(registry.states().get(DB))&&!waiting(registry),"readiness marker with incomplete cleanup must remain FAILED");
            check(services.capabilities.state(RuntimeServices.DIRTY)==HostCapabilities.State.FAILED,"failed final capability close retains FAILED domain");
            check((int)field(services.capabilities,"leases")==2,"dirty lease plus healthy directory lease stay charged");
            check(services.owned.used(DB)==1,"failed cleanup owned permit stays charged");
            check(!RuntimeFeatures.generations.get(DB).get(0).isActive(),"dirty failed generation invalidated");
            check(errors.stream().allMatch(e->e.feature.equals(DB))&&errors.size()>=2,"cleanup and marker failures retain owner ID");
            int attempts=RuntimeFeatures.attempts(DB);registry.apply(config(true,true),3180);
            check(RuntimeFeatures.attempts(DB)==attempts&&services.owned.used(DB)==1,"blocked cleanup prevents new generation, keeps permit");
            check(RuntimeFeatures.attempts(OK)==1,"cleanup failure preserves healthy generation");
            services.blockDirtyCleanup=false;gp0.j1.ready();RuntimeFeatures.dirty=false;registry.apply(config(true,true),3180);
            check("ENABLED".equals(registry.states().get(DB))&&!waiting(registry),"explicit retry releases old resources before successful install");
            check(services.capabilities.state(RuntimeServices.DIRTY)==HostCapabilities.State.IDLE&&services.owned.used(DB)==2,"old dirty lease/permit released before new generation owns its handle and directory lease");
            check(services.dirtyOpens==1,"cleanup retry never opens a duplicate dirty capability");
        }finally{services.blockDirtyCleanup=false;registry.close();services.close();noLeases(services);}
        System.out.println("PASS real host/reflection failures are FAILED with owner IDs; failed rollback retains capability and budget charges, blocks replacement until explicit cleanup retry");
    }
    static void flush(HostRuntime runtime)throws Exception{
        var control=(ControlScheduler)field(runtime,"control");
        for(int i=0;i<5;i++){var done=new CountDownLatch(1);control.submit(null,done::countDown);check(done.await(4,TimeUnit.SECONDS),"runtime worker flush");}
        Handler.drain();
    }
    static android.os.Bundle status(Application app){var reports=app.resolver.reports;check(!reports.isEmpty(),"runtime reports current health");return reports.get(reports.size()-1);}
    static HostRuntime runtime(Application app)throws Exception{
        app.resolver=new android.content.ContentResolver();app.resolver.configuration=config(true,true);
        var runtime=new HostRuntime(app,new io.github.libxposed.api.XposedInterface());runtime.start();flush(runtime);return runtime;
    }
    static void close(HostRuntime runtime)throws Exception{
        runtime.close();check(((ControlScheduler)field(runtime,"control")).awaitTermination(4,TimeUnit.SECONDS),"runtime cleanup terminated");
        check(Handler.pending()==0,"runtime close cancels all recovery callbacks");noLeases((RuntimeServices)field(runtime,"services"));
    }
    static void realRuntime()throws Exception{
        reset();var app=new Application();var runtime=runtime(app);
        try{
            var registry=(FeatureRegistry)field(runtime,"features");var services=(RuntimeServices)field(runtime,"services");
            check(status(app).getString("state").equals("等待微信初始化"),"actual HostRuntime WAITING health text");
            check(status(app).getString("feature."+DB).equals("WAITING")&&status(app).getString("feature."+OK).equals("ENABLED"),"runtime reports partial waiting/healthy truth");
            check(RuntimeFeatures.successes(DB)==0&&RuntimeFeatures.attempts(OK)==1,"waiting is not reported as installed; companion installed once");
            check(app.resolver.reports.stream().noneMatch(b->"error".equals(b.getString("event"))),"ordinary lifecycle error suppressed during expected startup wait");
            check(waiting(registry)&&Handler.pending()==2,"runtime calls dependenciesChanged after initial refresh");
            var healthy=RuntimeFeatures.directoryLeases.get(OK);var directory=healthy.get();gp0.j1.ready();
            Handler.advance(250);flush(runtime);
            check("ENABLED".equals(registry.states().get(DB))&&"已加载".equals(status(app).getString("state")),"real runtime timer resumes installer without Activity event");
            check(RuntimeFeatures.attempts(OK)==1&&healthy.get()==directory&&services.openedDirectories==1,"runtime recovery preserves shared directory and healthy installation");
            int snapshots=app.resolver.snapshots;Handler.advance(100_000);flush(runtime);
            check(app.resolver.snapshots==snapshots&&Handler.onlyExpiry(app.resolver.license.expires),"runtime idle after ready");
        }finally{close(runtime);check(app.listener==null&&app.resolver.observer==null,"runtime listeners/observer removed");}
        for(String mode:List.of("feature","config","close")){
            reset();app=new Application();runtime=runtime(app);boolean ended=false;
            try{
                Runnable late=Handler.recoveryWithExpiry(app.resolver.license.expires);int attempts=RuntimeFeatures.attempts(DB);
                if(mode.equals("feature")){app.resolver.configuration=config(false,true);app.resolver.observer.onChange(false);flush(runtime);check("已加载".equals(status(app).getString("state")),"feature disable health recovers");}
                if(mode.equals("config")){app.resolver.configFail=true;app.resolver.observer.onChange(false);flush(runtime);check("加载或功能异常".equals(status(app).getString("state")),"configuration loss preserves existing failure health");}
                if(mode.equals("close")){close(runtime);ended=true;}
                Runnable reconnect = mode.equals("config") ? Handler.captured() : null;
                if (reconnect != null) check(reconnect != late && Handler.nextDelay() == 250,
                        "connection recovery replaces, rather than inherits, the old dependency timer");
                else check(mode.equals("feature") ? Handler.onlyExpiry(app.resolver.license.expires) : Handler.pending()==0,
                        "real runtime cancels pending after " + mode);
                int snapshots = app.resolver.snapshots;
                Looper.onMain(late);
                if (reconnect == null) Handler.advance(100_000);
                if (!ended) flush(runtime);
                check(RuntimeFeatures.attempts(DB)==attempts && app.resolver.snapshots==snapshots,
                        "retired callback cannot load a snapshot or start the database after " + mode);
                if (reconnect == null) check(mode.equals("feature") ? Handler.onlyExpiry(app.resolver.license.expires) : Handler.pending()==0,
                        "late callback leaves timers unchanged after " + mode);
                else {
                    check(Handler.captured() == reconnect, "late database retry cannot steal the connection window");
                    app.resolver.configFail=false;gp0.j1.ready();app.listener.onActivityResumed(null);flush(runtime);
                    check("已加载".equals(status(app).getString("state")),"config loss still recovers on lifecycle event");
                }
            }finally{if(!ended)close(runtime);}
        }
        System.out.println("PASS actual HostRuntime/control/recovery wiring: WAITING Chinese health, partial feature truth, quiet startup, timer-only install, idle suppression, feature/config/close cancellation and late callbacks");
    }
    public static void main(String[] args)throws Exception{
        badSignature=java.nio.file.Path.of(args[1]);
        baselineBehavior();directoryClassification();coldStarts(Integer.parseInt(args[0]));finiteWindowAndResume();cancellation();asynchronousInvalidationAndStaleWindow();ordinaryFailureAndDirtyCleanup();realRuntime();
        check(Handler.pending()==0,"final no pending callbacks");
        System.out.println("PASS database startup production JVM regression; no sleeps or wall-clock timer waits");
    }
}
