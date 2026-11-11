"""Execute real notification ownership and cleanup pool with explicit Android/context doubles."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
fixtures = {
'android/os/Looper.java': '''package android.os; public class Looper {static final Looper MAIN=new Looper(); public static final ThreadLocal<Boolean> main=ThreadLocal.withInitial(()->false);public static Looper getMainLooper(){return MAIN;} public static Looper myLooper(){return main.get()?MAIN:null;}}''',
'android/content/Context.java': 'package android.content; public class Context {}',
'android/content/Intent.java': 'package android.content; public class Intent {}',
'android/app/Notification.java': 'package android.app; public class Notification {}',
'android/service/notification/StatusBarNotification.java': '''package android.service.notification;public class StatusBarNotification {final int id;final String tag;public StatusBarNotification(int i,String t){id=i;tag=t;}public String getTag(){return tag;}public int getId(){return id;}}''',
'android/app/NotificationManager.java': '''package android.app;import java.util.concurrent.*;import android.os.Looper;import android.service.notification.StatusBarNotification;
public class NotificationManager {public final ConcurrentMap<Integer,Notification> active=new ConcurrentHashMap<>();public final ConcurrentMap<Integer,String> tags=new ConcurrentHashMap<>();public volatile boolean failNotify,failCancel;public Runnable duringNotify,duringQuery;public CountDownLatch cancelEntered,cancelExit;
public void notify(String tag,int id,Notification n){if(Looper.main.get())throw new AssertionError("notify on main");active.put(id,n);tags.put(id,tag);if(duringNotify!=null)duringNotify.run();if(failNotify)throw new RuntimeException();}
public void cancel(String t,int id){if(Looper.main.get())throw new AssertionError("cancel on main");if(cancelEntered!=null){cancelEntered.countDown();try{if(!cancelExit.await(5,TimeUnit.SECONDS))throw new AssertionError();}catch(InterruptedException e){throw new AssertionError(e);}}if(failCancel)throw new RuntimeException();if(t.equals(tags.get(id))){active.remove(id);tags.remove(id);}}
public StatusBarNotification[] getActiveNotifications(){var snapshot=active.keySet().stream().map(id->new StatusBarNotification(id,tags.get(id))).toArray(StatusBarNotification[]::new);if(duringQuery!=null)duringQuery.run();return snapshot;}}
''',
'android/app/PendingIntent.java': '''package android.app;import android.content.*;public class PendingIntent {public static final int FLAG_UPDATE_CURRENT=1,FLAG_IMMUTABLE=2;public final int code;public volatile boolean cancelled,failCancel;PendingIntent(int c){code=c;} public static PendingIntent getActivities(Context c,int code,Intent[] intents,int f){return new PendingIntent(code);}public void cancel(){if(failCancel)throw new RuntimeException();cancelled=true;}}''',
'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;public class FeatureContext {public volatile boolean active=true;public String feature="auto_redpacket";public String id(){return feature;}public boolean isActive(){return active;}public void own(AutoCloseable c){}public void report(Throwable t){}}''',
'NotificationChecks.java': '''import android.app.*;import android.content.*;import android.os.Looper;import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.core.lifecycle.*;import com.nice.mm.runtime.host.payment.*;import java.lang.reflect.*;import java.util.concurrent.*;
public class NotificationChecks {
static ResourceBudget budget()throws Exception{Field f=PaymentNotificationResources.class.getDeclaredField("BUDGET");f.setAccessible(true);return(ResourceBudget)f.get(null);}
static void check(boolean b){if(!b)throw new AssertionError();}static void waitFor(java.util.function.BooleanSupplier p)throws Exception{long end=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);while(!p.getAsBoolean()){if(System.nanoTime()>end)throw new AssertionError("timeout");Thread.sleep(2);}}
static PendingIntent intent(PaymentNotificationResources r,PaymentNotificationResources.Entry e){return r.contentIntent(e,new Context(),new Intent[]{new Intent()});}
static void clear(PaymentNotificationResources r)throws Exception{r.close();waitFor(()->{try{return budget().used()==0;}catch(Exception e){throw new RuntimeException(e);}});}
public static void main(String[]args)throws Exception{
var c=new FeatureContext();var r=new PaymentNotificationResources(c);var nm=new NotificationManager();var e=r.begin(nm);var pi=intent(r,e);check(r.publish(e,new Notification()));r.finish(e,true);check(budget().used()==1);clear(r);check(pi.cancelled&&nm.active.isEmpty());
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);r.finish(e,false);check(pi.cancelled&&budget().used()==0);clear(r);
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);nm.failNotify=true;try{r.publish(e,new Notification());throw new AssertionError();}catch(RuntimeException expected){}r.finish(e,false);check(pi.cancelled&&nm.active.isEmpty()&&budget().used()==0);clear(r);
// Close reentrantly from the notify platform call, after the platform has already posted.
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);var closing=r;nm.duringNotify=closing::close;check(!r.publish(e,new Notification()));r.finish(e,false);check(pi.cancelled&&nm.active.isEmpty()&&budget().used()==0);clear(r);
// A publication which completes during a platform query must not be reaped by its old snapshot.
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();var idle=r.begin(nm);intent(r,idle);r.publish(idle,new Notification());r.finish(idle,true);var inflight=r.begin(nm);var liveIntent=intent(r,inflight);var snapshotOwner=r;var pending=inflight;nm.duringQuery=()->{snapshotOwner.publish(pending,new Notification());snapshotOwner.finish(pending,true);};var extra=r.begin(nm);check(!liveIntent.cancelled&&nm.active.size()==2);nm.duringQuery=null;r.finish(extra,false);clear(r);
// Isolate notification and PendingIntent cancellation failures; retain the charged entry.
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);check(r.publish(e,new Notification()));nm.failCancel=true;r.finish(e,false);check(pi.cancelled&&budget().used()==1);nm.failCancel=false;clear(r);
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);check(r.publish(e,new Notification()));pi.failCancel=true;r.finish(e,false);check(nm.active.isEmpty()&&budget().used()==1);pi.failCancel=false;clear(r);
// User dismissal releases old intent at next admission; unrelated notifications survive.
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);r.publish(e,new Notification());r.finish(e,true);nm.active.clear();var next=r.begin(nm);check(pi.cancelled&&budget().used()==1);r.finish(next,false);clear(r);
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();for(int i=0;i<16;i++){e=r.begin(nm);intent(r,e);r.publish(e,new Notification());r.finish(e,true);}var newer=new PaymentNotificationResources(new FeatureContext());try{newer.begin(nm);throw new AssertionError();}catch(RejectedExecutionException expected){}clear(r);clear(newer);
for(int i=0;i<40;i++){r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);var owner=r;var entry=e;var manager=nm;CountDownLatch entered=new CountDownLatch(1),exit=new CountDownLatch(1);nm.duringNotify=()->{entered.countDown();try{if(!exit.await(5,TimeUnit.SECONDS))throw new AssertionError();}catch(InterruptedException x){throw new AssertionError(x);}};Thread t=new Thread(()->{boolean keep=false;try{keep=owner.publish(entry,new Notification());}finally{owner.finish(entry,keep);}});t.start();check(entered.await(5,TimeUnit.SECONDS));r.close();check(budget().used()==1);exit.countDown();t.join(5000);check(!t.isAlive()&&pi.cancelled&&manager.active.isEmpty());clear(r);}
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();Looper.main.set(true);try{r.begin(nm);throw new AssertionError();}catch(IllegalStateException expected){}finally{Looper.main.set(false);}clear(r);
// Shared platform manager: owner tags, per-feature quotas and closing either side stay independent.
for(boolean transferFirst:new boolean[]{false,true}){
 var redContext=new FeatureContext();var transferContext=new FeatureContext();transferContext.feature="auto_transfer";
 var red=new PaymentNotificationResources(redContext);var transfer=new PaymentNotificationResources(transferContext);
 var shared=new NotificationManager();
 for(int i=0;i<16;i++){var redEntry=red.begin(shared);red.publish(redEntry,new Notification());red.finish(redEntry,true);var transferEntry=transfer.begin(shared);transfer.publish(transferEntry,new Notification());transfer.finish(transferEntry,true);}
 check(budget().used()==32&&shared.active.size()==32);
 for(var owner:new PaymentNotificationResources[]{red,transfer})try{owner.begin(shared);throw new AssertionError();}catch(RejectedExecutionException expected){}
 var first=transferFirst?transfer:red;var second=transferFirst?red:transfer;first.close();
 waitFor(()->{try{return budget().used()==16;}catch(Exception ex){throw new RuntimeException(ex);}});
 check(shared.active.size()==16&&shared.tags.values().stream().allMatch((transferFirst?"Nice.auto_redpacket":"Nice.auto_transfer")::equals));
 second.close();waitFor(()->{try{return budget().used()==0;}catch(Exception ex){throw new RuntimeException(ex);}});check(shared.active.isEmpty());
}
// A blocked cleanup pool rejects excess submissions without releasing their resources.
Field poolField=PaymentNotificationResources.class.getDeclaredField("CLEANUP");poolField.setAccessible(true);SharedTasks pool=(SharedTasks)poolField.get(null);var blockers=new java.util.ArrayList<TaskOwner>();CountDownLatch running=new CountDownLatch(1),unblock=new CountDownLatch(1);
for(int i=0;i<8;i++){var blocker=pool.open("test-block:"+i,1,x->{});blockers.add(blocker);blocker.submit(()->{running.countDown();try{unblock.await();}catch(InterruptedException x){Thread.currentThread().interrupt();}});}check(running.await(5,TimeUnit.SECONDS));
r=new PaymentNotificationResources(new FeatureContext());nm=new NotificationManager();e=r.begin(nm);pi=intent(r,e);r.publish(e,new Notification());r.finish(e,true);r.close();check(budget().used()==1&&!pi.cancelled);unblock.countDown();for(TaskOwner blocker:blockers)waitFor(()->blocker.size()==0);for(TaskOwner blocker:blockers)blocker.close();clear(r);check(pi.cancelled&&nm.active.isEmpty());
System.out.println("PASS: real notification owner and cleanup executor; publish/rollback, partial cancellation faults, dismissal reuse, capacity across generations, 40 close/publication races, worker guard, two-feature tags/quotas and both close orders; Android/context doubles, not device verification");}}
'''
}
with tempfile.TemporaryDirectory(prefix='nice-notification-') as temporary:
    path=Path(temporary);sources=[]
    for name,content in fixtures.items():
        target=path/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(content);sources.append(str(target))
    sources += [str(root/'core/src/main/java/com/nice/mm/core/lifecycle'/name) for name in ('DeferredCleanup.java','ResourceBudget.java','SharedTasks.java','TaskOwner.java')]
    sources.append(str(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentNotificationResources.java'))
    subprocess.run(['javac','-d',str(path/'out'),*sources],check=True)
    subprocess.run(['java','-cp',str(path/'out'),'NotificationChecks'],check=True,timeout=30)
