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
 public static void main(String[] args) throws Exception {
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
  for(int i=0;i<700;i++) burst.listener.onActivityResumed(null);
  unblock.countDown(); check(ran.await(2,TimeUnit.SECONDS));
  merge.close(); scheduler.close(); check(count.get()==1);
  System.out.println("PASS: real registry failure/recovery generations, idle gate, late callbacks, unregister retry, register rollback and 700-event control merge; Android lifecycle is substituted");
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
