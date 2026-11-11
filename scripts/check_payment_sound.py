"""Execute production sound ownership with fault-injectable platform/task doubles, not Android."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
fixtures = {
'android/content/Context.java': '''package android.content; public class Context { public Context getApplicationContext(){return this;} }''',
'android/net/Uri.java': '''package android.net; public class Uri {}''',
'android/os/Looper.java': '''package android.os; public class Looper { public static final ThreadLocal<Boolean> main=ThreadLocal.withInitial(()->false); }''',
'android/os/SystemClock.java': '''package android.os; public class SystemClock { public static long now; public static long elapsedRealtime(){return now;} }''',
'android/os/Handler.java': '''package android.os; import java.util.*; public class Handler {
public static boolean reject; public static final Queue<Runnable> queue=new java.util.concurrent.ConcurrentLinkedQueue<>();
public Handler(Looper l){} public boolean post(Runnable r){if(reject)return false;queue.add(r);return true;}
public static void drain(){Looper.main.set(true);try{while(!queue.isEmpty())queue.remove().run();}finally{Looper.main.set(false);}}
}'''.replace('public Handler(Looper l){}','public Handler(Looper l){}'),
'android/media/AudioManager.java': '''package android.media; public class AudioManager {public static final int STREAM_NOTIFICATION=5;}''',
'android/media/Ringtone.java': '''package android.media; import android.os.Looper; public class Ringtone {
public boolean playing,failPlay,failStop; public Runnable onPlay; public int stops;
public void setStreamType(int t){} public void play(){if(!Looper.main.get())throw new AssertionError("play thread");playing=true;if(onPlay!=null)onPlay.run();if(failPlay)throw new RuntimeException();}
public void stop(){if(!Looper.main.get())throw new AssertionError("stop thread");stops++;if(failStop)throw new RuntimeException();playing=false;}
}''',
'android/media/RingtoneManager.java': '''package android.media; import android.content.Context; import android.net.Uri; import android.os.Looper;
public class RingtoneManager {public static Ringtone next;public static Runnable duringLoad;public static boolean fail;
public static Ringtone getRingtone(Context c,Uri u){if(Looper.main.get())throw new AssertionError("load on main");if(duringLoad!=null)duringLoad.run();if(fail)throw new RuntimeException();return next;}}
''',
'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature; import java.util.*;import java.util.concurrent.*;
public class FeatureContext {public boolean active=true,reject;public int errors; public final Queue<FutureTask<?>> workers=new ArrayDeque<>();
public String id(){return "sound";}public boolean isActive(){return active;} public void own(AutoCloseable c){} public void report(Throwable t){errors++;}
public Future<?> submit(Runnable r){if(reject)throw new RejectedExecutionException();FutureTask<?> f=new FutureTask<>(()->{if(active)r.run();},null);workers.add(f);return f;}
public void drain(){while(!workers.isEmpty())workers.remove().run();}}
''',
'com/nice/mm/runtime/host/payment/PaymentMainQueue.java': '''package com.nice.mm.runtime.host.payment; import java.util.*;import android.os.Looper;import com.nice.mm.core.feature.FeatureContext;
public class PaymentMainQueue {public static boolean reject, rejectDelayed; public static PaymentMainQueue latest;boolean closed;final FeatureContext c;
final Queue<Runnable> now=new ArrayDeque<>(),later=new ArrayDeque<>(); PaymentMainQueue(FeatureContext c){this.c=c;}
public static PaymentMainQueue open(FeatureContext c){return latest=new PaymentMainQueue(c);}public boolean post(String k,long d,Runnable r){if(closed||reject||d>0&&rejectDelayed)return false;(d>0?later:now).add(r);return true;}
public void drain(){Looper.main.set(true);try{while(!now.isEmpty()){Runnable r=now.remove();if(!closed&&c.active)r.run();}}finally{Looper.main.set(false);}}
public void delayed(){now.addAll(later);later.clear();drain();}public void close(){closed=true;now.clear();later.clear();}}
''',
'SoundChecks.java': '''import android.media.*;import android.os.*;import android.net.Uri;import android.content.Context;import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.lifecycle.ResourceBudget;import java.lang.reflect.*;import java.util.concurrent.*;
public class SoundChecks {
static ResourceBudget budget()throws Exception{Field f=PaymentSoundResources.class.getDeclaredField("BUDGET");f.setAccessible(true);return(ResourceBudget)f.get(null);}
static void check(boolean b){if(!b)throw new AssertionError();}static Uri uri=new Uri();
static PaymentSoundResources create(FeatureContext c)throws Exception{SystemClock.now+=5000;RingtoneManager.next=new Ringtone();RingtoneManager.duringLoad=null;RingtoneManager.fail=false;Handler.reject=false;PaymentMainQueue.reject=false;PaymentMainQueue.rejectDelayed=false;return new PaymentSoundResources(c,new Context());}
public static void main(String[]args)throws Exception{
FeatureContext c=new FeatureContext();var s=create(c);check(s.play(uri));check(!s.play(uri));c.drain();var r=RingtoneManager.next;PaymentMainQueue.latest.drain();check(r.playing);PaymentMainQueue.latest.delayed();check(!r.playing&&budget().used()==0);s.close();Handler.drain();
c=new FeatureContext();s=create(c);s.play(uri);s.close();Handler.drain();c.drain();check(budget().used()==0);
c=new FeatureContext();s=create(c);var closing=s;RingtoneManager.duringLoad=()->{closing.close();Handler.drain();};s.play(uri);c.drain();Handler.drain();check(!RingtoneManager.next.playing&&budget().used()==0);
c=new FeatureContext();s=create(c);var playClosing=s;r=RingtoneManager.next;r.onPlay=()->playClosing.close();s.play(uri);c.drain();PaymentMainQueue.latest.drain();Handler.drain();check(!r.playing&&budget().used()==0);
c=new FeatureContext();s=create(c);r=RingtoneManager.next;r.failPlay=true;s.play(uri);c.drain();PaymentMainQueue.latest.drain();check(!r.playing&&budget().used()==0);s.close();Handler.drain();
c=new FeatureContext();s=create(c);r=RingtoneManager.next;r.failStop=true;s.play(uri);c.drain();PaymentMainQueue.latest.drain();s.close();Handler.drain();check(budget().used()==1);r.failStop=false;s.close();Handler.drain();check(budget().used()==0);
c=new FeatureContext();s=create(c);s.play(uri);c.drain();Handler.reject=true;s.close();check(budget().used()==1);Handler.reject=false;s.close();Handler.drain();check(budget().used()==0);
c=new FeatureContext();s=create(c);c.reject=true;try{s.play(uri);throw new AssertionError();}catch(RejectedExecutionException expected){}check(budget().used()==0);s.close();Handler.drain();
c=new FeatureContext();s=create(c);PaymentMainQueue.reject=true;s.play(uri);c.drain();Handler.drain();check(budget().used()==0);s.close();Handler.drain();
c=new FeatureContext();s=create(c);PaymentMainQueue.rejectDelayed=true;s.play(uri);c.drain();PaymentMainQueue.latest.drain();check(!RingtoneManager.next.playing&&budget().used()==0);s.close();Handler.drain();
// Running loaders retain their reservations until they actually exit.
for(int round=0;round<40;round++){
c=new FeatureContext();s=create(c);CountDownLatch entered=new CountDownLatch(1),exit=new CountDownLatch(1);
RingtoneManager.duringLoad=()->{entered.countDown();try{if(!exit.await(5,TimeUnit.SECONDS))throw new AssertionError();}catch(InterruptedException e){throw new AssertionError(e);}};
s.play(uri);Thread worker=new Thread(c::drain);worker.start();check(entered.await(5,TimeUnit.SECONDS));s.close();Handler.drain();check(budget().used()==1);exit.countDown();worker.join(5000);check(!worker.isAlive());Handler.drain();check(budget().used()==0);
}
c=new FeatureContext();s=create(c);for(int i=0;i<4;i++){SystemClock.now+=1300;s.play(uri);}SystemClock.now+=1300;try{s.play(uri);throw new AssertionError();}catch(RejectedExecutionException expected){}s.close();Handler.drain();c.drain();check(budget().used()==0);
FeatureContext first=new FeatureContext(),second=new FeatureContext();var a=create(first);var b=create(second);
for(int i=0;i<2;i++){SystemClock.now+=1300;a.play(uri);SystemClock.now+=1300;b.play(uri);}
var third=create(new FeatureContext());try{third.play(uri);throw new AssertionError();}catch(RejectedExecutionException expected){}
a.close();b.close();third.close();Handler.drain();first.drain();second.drain();check(budget().used()==0);
c=new FeatureContext();s=create(c);RingtoneManager.fail=true;s.play(uri);c.drain();check(budget().used()==0);s.close();Handler.drain();
System.out.println("PASS: actual sound adapter loading/play threads, debounce, close before/during load and play, 40 in-flight close races, queue rejection, load/play/stop faults, retry cleanup, capacity and cross-generation budget; platform/task doubles, not Android");}}
'''
}
fixtures['android/os/Looper.java'] = fixtures['android/os/Looper.java'].replace('public class Looper {','public class Looper { public static Looper getMainLooper(){return new Looper();}')
def main():
    with tempfile.TemporaryDirectory(prefix='nice-payment-sound-') as temporary:
        path=Path(temporary)
        files=[]
        for name,content in fixtures.items():
            target=path/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(content);files.append(str(target))
        files += [str(root/'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java'),str(root/'core/src/main/java/com/nice/mm/core/lifecycle/ResourceBudget.java'),str(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentSoundResources.java')]
        subprocess.run(['javac','-d',str(path/'out'),*files],check=True)
        subprocess.run(['java','-cp',str(path/'out'),'SoundChecks'],check=True,timeout=45)

# Production notifier/avatar SDK compilation belongs to check_payment_rules_compile.py.
if __name__ == "__main__":
    main()
