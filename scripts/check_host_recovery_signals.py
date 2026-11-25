"""Run production lifecycle adapter and real core registry with explicit Android lifecycle substitutes."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
fixtures = {
    'android/app/Activity.java': 'package android.app; public class Activity {}',
    'android/os/Bundle.java': 'package android.os; public class Bundle {}',
    'android/os/Looper.java': 'package android.os;public class Looper {public static Looper getMainLooper(){return new Looper();}}',
    'android/os/Handler.java': 'package android.os;public class Handler {public Handler(Looper looper){}public boolean postDelayed(Runnable action,long delay){throw new AssertionError("Legacy event-only adapter must not arm timers");}public void removeCallbacks(Runnable action){}}',
    'android/app/Application.java': '''package android.app;
import android.os.Bundle;
public class Application {
 public interface ActivityLifecycleCallbacks {
  void onActivityCreated(Activity a, Bundle b); void onActivityStarted(Activity a);
  void onActivityResumed(Activity a); void onActivityPaused(Activity a);
  void onActivityStopped(Activity a); void onActivitySaveInstanceState(Activity a, Bundle b);
  void onActivityDestroyed(Activity a);
 }
 public ActivityLifecycleCallbacks listener;
 public int registrations, removals;
 public boolean failRegister, failRemove;
 public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks value) {
  listener=value; registrations++; if(failRegister) throw new IllegalStateException();
 }
 public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks value) {
  removals++; if(failRemove) throw new IllegalStateException();
  if(listener==value) listener=null;
 }
}''',
    'com/nice/mm/core/HostRecoveryChecks.java': '''package com.nice.mm.core;
import android.app.Application;
import com.nice.mm.runtime.platform.HostRecoverySignals;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.ControlScheduler;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
public final class HostRecoveryChecks {
 static void check(boolean value) { if(!value) throw new AssertionError(); }
 static void await(CountDownLatch latch) {
  try { if(!latch.await(3,TimeUnit.SECONDS)) throw new AssertionError("Timed out waiting for controlled lifecycle boundary"); }
  catch(InterruptedException failure) { Thread.currentThread().interrupt(); throw new AssertionError(failure); }
 }
 static void cleanupTokens() {
  var absent=HostRecoverySignals.uiCleanupToken();
  var firstApp=new Application();var firstCalls=new AtomicInteger();
  var first=HostRecoverySignals.open(firstApp,()->false,firstCalls::incrementAndGet);
  var firstToken=HostRecoverySignals.uiCleanupToken();
  HostRecoverySignals.uiCleanupCompleted(absent);check(firstCalls.get()==0);
  // Capture before the first Activity resume, while needed is still false.
  HostRecoverySignals.uiCleanupCompleted(firstToken);check(firstCalls.get()==1);
  var secondApp=new Application();var secondCalls=new AtomicInteger();
  var second=HostRecoverySignals.open(secondApp,()->false,secondCalls::incrementAndGet);
  var secondToken=HostRecoverySignals.uiCleanupToken();
  first.onActivityResumed(new android.app.Activity());
  HostRecoverySignals.uiCleanupCompleted(firstToken);
  check(firstCalls.get()==1 && secondCalls.get()==0);
  first.close();HostRecoverySignals.uiCleanupCompleted(secondToken);check(secondCalls.get()==1);
  var broken=new Application();broken.failRegister=true;
  try { HostRecoverySignals.open(broken,()->false,()->{throw new AssertionError();});throw new AssertionError(); }
  catch(IllegalStateException expected) { }
  HostRecoverySignals.uiCleanupCompleted(secondToken);check(secondCalls.get()==2);
  second.close();HostRecoverySignals.uiCleanupCompleted(secondToken);check(secondCalls.get()==2);
  var rejecting=HostRecoverySignals.open(new Application(),()->false,()->{throw new RejectedExecutionException();});
  HostRecoverySignals.uiCleanupCompleted(HostRecoverySignals.uiCleanupToken());rejecting.close();
 }
 static void cleanupBeforeFailedPublication() throws Exception {
  var enabled=new SettingKey<Boolean>("cleanup.enabled","cleanup",Boolean.class,false,1,BackupPolicy.INCLUDE,v->true);
  var parameter=new SettingKey<Integer>("cleanup.parameter","cleanup",Integer.class,0,1,BackupPolicy.INCLUDE,v->true);
  var schema=new ConfigSchema(List.of(enabled,parameter));
  var probed=new CountDownLatch(1);var release=new CountDownLatch(1);var done=new AtomicBoolean();
  var probes=new AtomicInteger();
  var oldUi=new com.nice.mm.core.lifecycle.DeferredCleanup() {
   public void close() { }
   public boolean cleanupComplete() {
    boolean ready=done.get();
    // close() retains it once; enable() probes again, then main completes before FAILED is published.
    if(probes.incrementAndGet()==2) {probed.countDown();await(release);}
    return ready;
   }
  };
  FeatureResources resources=new FeatureResources() {
   public com.nice.mm.core.lifecycle.TaskOwner tasks(String id,java.util.function.Consumer<Throwable> errors) {throw new AssertionError();}
   public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(String id) {throw new AssertionError();}
   public AutoCloseable own(String id,AutoCloseable handle) {return handle;}
   public AutoCloseable observe(java.lang.reflect.Executable method,String id,java.util.function.Consumer<java.lang.reflect.Executable> callback) {throw new AssertionError();}
  };
  var registry=new FeatureRegistry(schema,resources,"com.tencent.mm",failure->{throw new AssertionError(failure);});
  var installs=new AtomicInteger();
  registry.register(new FeatureDefinition("cleanup","Cleanup","","cleanup",enabled,List.of(enabled,parameter),Set.of("com.tencent.mm"),Set.of(3180L),2),context->{
   if(installs.incrementAndGet()==1) context.own(oldUi);
  });
  registry.apply(Map.of(enabled.id(),true),3180L);check(!registry.needsRecovery());
  var next=Map.<String,Object>of(enabled.id(),true,parameter.id(),1);
  var refreshed=new CountDownLatch(1);var applies=new AtomicInteger();var sawFailed=new AtomicBoolean();
  var failures=new ConcurrentLinkedQueue<Throwable>();
  var control=new ControlScheduler(8,()->{},failures::add);
  Runnable apply=()->{
   int attempt=applies.incrementAndGet();registry.apply(next,3180L);
   if(attempt==1) sawFailed.set("FAILED".equals(registry.states().get("cleanup")) && registry.needsRecovery());
   if(attempt==2) refreshed.countDown();
  };
  var signals=HostRecoverySignals.open(new Application(),registry::needsRecovery,()->control.submit("refresh",apply));
  var token=HostRecoverySignals.uiCleanupToken();
  try {
   control.submit("refresh",apply);await(probed);
   check(!registry.needsRecovery());done.set(true);
   HostRecoverySignals.uiCleanupCompleted(token);release.countDown();await(refreshed);
   check(sawFailed.get() && installs.get()==2 && applies.get()==2 && !registry.needsRecovery());
   check("ENABLED".equals(registry.states().get("cleanup")) && failures.isEmpty());
  } finally {
   release.countDown();signals.close();control.close();check(control.awaitTermination(3,TimeUnit.SECONDS));registry.close();
  }
 }
 public static void main(String[] args) throws Exception {
  cleanupTokens();cleanupBeforeFailedPublication();
  var enabled=new SettingKey<Boolean>("test.enabled","test",Boolean.class,false,1,BackupPolicy.INCLUDE,v->true);
  var schema=new ConfigSchema(List.of(enabled));
  var services=new FeatureContextChecks.Services();
  var registry=new FeatureRegistry(schema,services,"com.tencent.mm",error->{});
  var unavailable=new AtomicBoolean(false);
  var attempts=new AtomicInteger(); var releases=new AtomicInteger();
  FeatureContext[] generation=new FeatureContext[1];
  registry.register(new FeatureDefinition("test","Test","","test",enabled,List.of(enabled),Set.of("com.tencent.mm"),Set.of(3180L),8),context->{
   attempts.incrementAndGet(); context.own(releases::incrementAndGet);
   if(unavailable.get()) throw new IllegalStateException();
   generation[0]=context;
  });
  var on=Map.<String,Object>of(enabled.id(),true);
  registry.apply(on,3180L); var old=generation[0];
  unavailable.set(true); old.requestReinstallation(); registry.apply(on,3180L);
  check(!old.isActive() && registry.needsRecovery() && attempts.get()==2 && releases.get()==2);
  var app=new Application(); var refreshes=new AtomicInteger();
  // The fixed weak replay slot follows real resume identity and retires exactly.
  var replay=HostRecoverySignals.open(app,()->false,()->{throw new AssertionError();});
  var firstActivity=new android.app.Activity();var nextActivity=new android.app.Activity();
  check(HostRecoverySignals.resumedActivity()==null);
  replay.onActivityResumed(firstActivity);check(HostRecoverySignals.resumedActivity()==firstActivity);
  replay.onActivityResumed(nextActivity);replay.onActivityPaused(firstActivity);
  check(HostRecoverySignals.resumedActivity()==nextActivity);
  replay.onActivityStopped(nextActivity);check(HostRecoverySignals.resumedActivity()==null);
  replay.onActivityResumed(firstActivity);replay.onActivityDestroyed(firstActivity);
  check(HostRecoverySignals.resumedActivity()==null);
  replay.onActivityResumed(firstActivity);replay.close();replay.onActivityResumed(nextActivity);
  check(HostRecoverySignals.resumedActivity()==null);app.registrations=app.removals=0;
  var configUnavailable=new AtomicBoolean(false);
  var signals=HostRecoverySignals.open(app,()->configUnavailable.get() || registry.needsRecovery(),()->{refreshes.incrementAndGet();registry.apply(on,3180L);configUnavailable.set(false);});
  var late=app.listener;
  late.onActivityResumed(null);
  check(attempts.get()==3 && registry.needsRecovery() && releases.get()==3);
  unavailable.set(false); late.onActivityResumed(null);
  check(attempts.get()==4 && !registry.needsRecovery() && generation[0].isActive());
  old.requestReinstallation(); check(generation[0].isActive());
  for(int i=0;i<700;i++) late.onActivityResumed(null);
  check(attempts.get()==4 && refreshes.get()==2 && app.registrations==1);
  configUnavailable.set(true); registry.close();
  late.onActivityResumed(null);
  check(!configUnavailable.get() && generation[0].isActive() && attempts.get()==5);
  unavailable.set(true); generation[0].requestReinstallation(); registry.apply(on,3180L);
  check(registry.needsRecovery());
  app.failRemove=true;
  try { signals.close(); throw new AssertionError(); } catch(IllegalStateException expected) {}
  int before=attempts.get(); late.onActivityResumed(null); check(attempts.get()==before);
  app.failRemove=false; signals.close(); check(app.listener==null && app.removals==2);
  registry.apply(Map.of(enabled.id(),false),3180L); check(!registry.needsRecovery());
  registry.close(); services.close();
  var broken=new Application(); broken.failRegister=true;
  try { HostRecoverySignals.open(broken,()->true,()->{throw new AssertionError();}); throw new AssertionError(); }
  catch(IllegalStateException expected) {}
  check(broken.listener==null && broken.removals==1);
  // Real control scheduler merges a burst while the worker is occupied.
  var entered=new CountDownLatch(1); var unblock=new CountDownLatch(1); var ran=new CountDownLatch(1);
  var count=new AtomicInteger();
  var scheduler=new ControlScheduler(8,()->{},error->{throw new AssertionError(error);});
  scheduler.submit(null,()->{entered.countDown(); try { if(!unblock.await(2,TimeUnit.SECONDS)) throw new AssertionError(); } catch(InterruptedException e) {throw new AssertionError(e);} });
  check(entered.await(2,TimeUnit.SECONDS));
  var burst=new Application();
  var merge=HostRecoverySignals.open(burst,()->true,()->scheduler.submit("refresh",()->{count.incrementAndGet();ran.countDown();}));
  var mergeToken=HostRecoverySignals.uiCleanupToken();
  for(int i=0;i<700;i++) {burst.listener.onActivityResumed(null);HostRecoverySignals.uiCleanupCompleted(mergeToken);}
  unblock.countDown(); check(ran.await(2,TimeUnit.SECONDS));
  merge.close(); scheduler.close(); check(count.get()==1);
  System.out.println("PASS: weak runtime cleanup tokens, completion-before-FAILED registry race with coalesced successor, failure/recovery generations, idle gate, late callbacks, unregister retry, register rollback and 700 paired resume/cleanup events merged; Android lifecycle is substituted");
 }
}''',
}
with tempfile.TemporaryDirectory(prefix='nice-host-recovery-') as tmp:
    tmp = Path(tmp)
    paths = []
    for name, text in fixtures.items():
        path = tmp / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    sources = list((root / 'core/src').rglob('*.java'))
    sources.append(root / 'runtime/src/main/java/com/nice/mm/runtime/platform/HostRecoverySignals.java')
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(tmp), *map(str, sources + paths)], check=True)
    subprocess.run(['java', '-cp', str(tmp), 'com.nice.mm.core.HostRecoveryChecks'], check=True)
