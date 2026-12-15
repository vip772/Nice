package com.nice.mm.runtime.host.customnotification;

import android.os.Handler;
import android.os.SystemClock;
import android.media.Ringtone;
import android.media.RingtoneManager;
import com.nice.mm.core.config.*;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.*;
import java.util.function.Consumer;

/** Real FeatureRegistry/owners/tasks/KeyedCallbacks; dispatcher, ringtone and context are explicit doubles. */
public final class NotificationOwnerResourceChecks {
    static final String ID="custom_notification";
    static int checks;
    static void check(boolean value,String label){checks++;if(!value)throw new AssertionError(label);}
    static Object field(Object target,String name)throws Exception{Field f=target.getClass().getDeclaredField(name);f.setAccessible(true);return f.get(target);}
    static ResourceBudget staticBudget(Class<?> type)throws Exception{Field f=type.getDeclaredField("BUDGET");f.setAccessible(true);return (ResourceBudget)f.get(null);}
    static final class Resources implements FeatureResources,AutoCloseable {
        final SharedTasks shared=new SharedTasks(2,Map.of(ID,8L));
        final List<TaskOwner> owners=new ArrayList<>();
        public TaskOwner tasks(String id,Consumer<Throwable> errors){TaskOwner owner=shared.open(id,8,errors);owners.add(owner);return owner;}
        public <K,V> BudgetCache<K,V> cache(String id){throw new UnsupportedOperationException();}
        public AutoCloseable own(String id,AutoCloseable owner){return owner;}
        public AutoCloseable observe(Executable target,String id,Consumer<Executable> observer){throw new UnsupportedOperationException();}
        void settle()throws Exception{
            for(TaskOwner owner:List.copyOf(owners)){
                Future<?>[] futures;synchronized(owner){futures=((Set<?>)field(owner,"tasks")).toArray(new Future<?>[0]);}
                for(Future<?> future:futures)try{future.get(5,TimeUnit.SECONDS);}catch(CancellationException expected){}
                // A cancelled Future may still be inside the platform loader. Wait for
                // TaskOwner to observe the worker's actual return before draining UI cleanup.
                long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
                while(owner.size()!=0){
                    if(System.nanoTime()>=deadline)throw new AssertionError("ringtone worker did not exit");
                    TimeUnit.MILLISECONDS.sleep(1);
                }
            }
        }
        public void close(){shared.close();}
    }
    static final class Run implements AutoCloseable {
        final Resources resources=new Resources();
        final List<Throwable> errors=new CopyOnWriteArrayList<>();
        final SettingKey<Boolean> enabled=new SettingKey<>(ID+".enabled",ID,Boolean.class,false,1,BackupPolicy.INCLUDE,v->true);
        final FeatureDefinition definition=new FeatureDefinition(ID,"owners","owners","owners",enabled,List.of(enabled),Set.of("host"),Set.of(3180L),4,new FeatureBudget(0,2,2,0,8,0,0,0,0,0));
        final FeatureRegistry registry=new FeatureRegistry(new ConfigSchema(List.of(enabled)),resources,"host",errors::add);
        CustomNotificationMainQueue main;CustomNotificationSounds sounds;int installs;
        Run(){registry.register(definition,feature->{installs++;main=new CustomNotificationMainQueue(feature);sounds=new CustomNotificationSounds(feature,new android.content.Context(),main);});}
        void on(){registry.apply(Map.of(enabled.id(),true),3180);}
        void off(){registry.apply(Map.of(enabled.id(),false),3180);}
        void settle()throws Exception{resources.settle();Handler.drain();}
        void sound() {SystemClock.now+=1200;sounds.play("");}
        public void close()throws Exception{
            RingtoneManager.entered=null;if(RingtoneManager.release!=null)RingtoneManager.release.countDown();RingtoneManager.release=null;
            Handler.reject=false;Handler.failRemove=false;Ringtone.failStop=false;
            for(int i=0;i<3;i++){registry.close();settle();}resources.close();
            check(Handler.queue.isEmpty(),"no callback residue");
            check(staticBudget(CustomNotificationMainQueue.class).used()==0&&staticBudget(CustomNotificationSounds.class).used()==0,"all actual static owner partitions repaid");
        }
    }
    static void queueLimitsAndLate()throws Exception{
        try(Run run=new Run()){
            run.on();AtomicInteger calls=new AtomicInteger();
            for(int i=0;i<160;i++)check(run.main.post("q"+i,0,calls::incrementAndGet),"exact callback capacity "+i);
            check(!run.main.post("over",0,calls::incrementAndGet),"161st callback refused");
            check(staticBudget(CustomNotificationMainQueue.class).used()==160,"160 callbacks remain charged");
            check(run.main.post("q0",0,calls::incrementAndGet)&&staticBudget(CustomNotificationMainQueue.class).used()==160,"same queued key replaces at fixed charge");
            List<Runnable> late=List.copyOf(Handler.queue);run.off();
            check(run.main.cleanupComplete()&&staticBudget(CustomNotificationMainQueue.class).used()==0,"close drains captures and returns queued permits");
            for(Runnable stale:late)stale.run();check(calls.get()==0,"late platform runnables cannot execute retired captures");
            run.on();Handler.reject=true;
            check(!run.main.post("rejected",0,calls::incrementAndGet)&&staticBudget(CustomNotificationMainQueue.class).used()==0,"dispatcher refusal repays unaccepted callback");
            Handler.reject=false;Handler.failRemove=true;check(run.main.post("remove",0,calls::incrementAndGet),"callback admitted before failed removal");run.main.cancel("remove");
            check(staticBudget(CustomNotificationMainQueue.class).used()==0,"failed platform removal retains no action or budget");Handler.failRemove=false;Handler.drain();check(calls.get()==0,"stale unremoved callback is inert");
        }
        System.out.println("PASS actual notification main queue 160/161, replace, platform refusal repayment, failed removal and late callbacks");
    }
    static void runningCallback()throws Exception{
        try(Run run=new Run()){
            run.on();CountDownLatch entered=new CountDownLatch(1),release=new CountDownLatch(1);AtomicInteger calls=new AtomicInteger();
            run.main.post("running",0,()->{entered.countDown();try{if(!release.await(5,TimeUnit.SECONDS))throw new AssertionError("callback timeout");}catch(InterruptedException failure){throw new AssertionError(failure);}calls.incrementAndGet();});
            Runnable action=Handler.queue.remove(0);Thread thread=new Thread(action,"main-callback-fixture");thread.start();
            check(entered.await(5,TimeUnit.SECONDS),"actual callback entered deterministic running barrier");
            try{run.off();run.on();check(run.installs==1&&!run.main.cleanupComplete()&&staticBudget(CustomNotificationMainQueue.class).used()==1,"running callback remains charged and prevents generation reopen");}
            finally{release.countDown();thread.join(5000);}
            check(!thread.isAlive()&&calls.get()==1,"running callback actually exited once");run.on();check(run.installs==2,"reopen only after actual callback exit");
        }
        System.out.println("PASS running callback/close/reopen gate with actual KeyedCallbacks and FeatureController");
    }
    static void soundFailuresAndLoading()throws Exception{
        try(Run run=new Run()){
            run.on();Ringtone.failStop=true;int before=Ringtone.plays;run.sound();run.settle();
            check(Ringtone.plays==before+1&&staticBudget(CustomNotificationSounds.class).used()==1,"failed stop retains actual sound permit");
            run.off();Handler.drain();run.on();check(run.installs==1&&!run.sounds.cleanupComplete(),"failed ringtone cleanup prevents new generation");
            Ringtone.failStop=false;run.off();Handler.drain();run.on();check(run.installs==2&&staticBudget(CustomNotificationSounds.class).used()==0,"explicit cleanup retry repays before replacement");
        }
        try(Run run=new Run()){
            run.on();RingtoneManager.entered=new CountDownLatch(2);RingtoneManager.release=new CountDownLatch(1);int played=Ringtone.plays;
            for(int i=0;i<4;i++)run.sound();
            check(RingtoneManager.entered.await(5,TimeUnit.SECONDS),"both real shared workers reached ringtone loading barrier");
            check(staticBudget(CustomNotificationSounds.class).used()==4,"four loading/pending sounds reach exact sound limit");run.sound();
            check(staticBudget(CustomNotificationSounds.class).used()==4,"fifth sound refuses without extra permit");
            try{run.off();Handler.drain();run.on();check(run.installs==1&&!run.sounds.cleanupComplete(),"in-flight sound loads prevent reopen after close");}
            finally{RingtoneManager.entered=null;RingtoneManager.release.countDown();}
            run.settle();run.off();Handler.drain();run.on();check(run.installs==2&&Ringtone.plays==played,"late loaded old ring never plays and reopens after actual stop/exit");
        }
        try(Run run=new Run()){
            run.on();Handler.reject=true;run.sound();run.resources.settle();
            check(staticBudget(CustomNotificationSounds.class).used()==1&&!run.sounds.cleanupComplete(),"rejected start and cleanup post retain ringtone ownership");
            run.off();Handler.reject=false;run.off();Handler.drain();run.on();check(run.installs==2&&staticBudget(CustomNotificationSounds.class).used()==0,"platform recovery allows cleanup and generation retry");
        }
        System.out.println("PASS sound 4/5 boundary, loading/pending cancellation, failed stop/start/cleanup queue holding and retry, retired load never plays");
    }
    static void repeat()throws Exception{
        try(Run run=new Run()){
            for(int i=0;i<20;i++){run.on();AtomicInteger calls=new AtomicInteger();run.main.requirePost("live",0,calls::incrementAndGet);run.sound();run.settle();check(calls.get()==1,"current queue executes once");run.off();run.settle();check(run.main.cleanupComplete()&&run.sounds.cleanupComplete(),"cycle cleanup complete "+i);}
            check(run.installs==20,"twenty real owner generations installed and cleaned");
        }
        System.out.println("PASS 20 actual notification queue/sound owner generations and shared worker cleanup");
    }
    public static void main(String[] args)throws Exception{queueLimitsAndLate();runningCallback();soundFailuresAndLoading();repeat();System.out.println("PASS actual notification owners/core resource checks="+checks+"; explicit dispatcher/ringtone doubles, not Android playback/thread/ART measurements");}
}
