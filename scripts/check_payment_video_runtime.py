"""Run production video ownership against explicit Android/native-task doubles."""
from pathlib import Path
import subprocess, tempfile

root = Path(__file__).resolve().parents[1]
fixtures = {
    'android/os/Handler.java': 'package android.os;public class Handler {public void removeCallbacksAndMessages(Object token){}}',
    'android/content/Context.java': 'package android.content; public class Context { public Context getApplicationContext(){return this;} public java.io.File getCacheDir(){return new java.io.File(System.getProperty("java.io.tmpdir"));}}',
    'android/graphics/Bitmap.java': 'package android.graphics; public class Bitmap {public enum CompressFormat {JPEG} public boolean compress(CompressFormat f,int q,java.io.OutputStream o)throws Exception{o.write(1);return true;}public void recycle(){}}',
    'android/media/MediaMetadataRetriever.java': 'package android.media; public class MediaMetadataRetriever {public static final int METADATA_KEY_DURATION=1,OPTION_CLOSEST_SYNC=2;public void setDataSource(String p){}public String extractMetadata(int k){return "1000";}public android.graphics.Bitmap getScaledFrameAtTime(long t,int o,int w,int h){return new android.graphics.Bitmap();}public void release(){}}',
    'com/nice/mm/core/feature/FeatureContext.java': 'package com.nice.mm.core.feature; public class FeatureContext {public volatile boolean active=true;public final java.util.List<AutoCloseable> owned=new java.util.ArrayList<>();public final java.util.List<Throwable> errors=new java.util.concurrent.CopyOnWriteArrayList<>();public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return null;}public String id(){return "video-test";}public boolean isActive(){return active;}public void report(Throwable t){errors.add(t);}public void reportCleanup(Throwable t){errors.add(t);}public void own(AutoCloseable c){owned.add(c);}public void close()throws Exception{active=false;for(var c:owned)c.close();}}',
    'com/nice/mm/runtime/host/HostEnvironment.java': 'package com.nice.mm.runtime.host;public class HostEnvironment {public static void requireWorker(){}}',
    'com/nice/mm/runtime/host/payment/PaymentComponentQueue.java': 'package com.nice.mm.runtime.host.payment;public class PaymentComponentQueue {public static final java.util.List<Runnable> jobs=new java.util.concurrent.CopyOnWriteArrayList<>();public static volatile boolean reject;public PaymentComponentQueue(com.nice.mm.core.feature.FeatureContext c){}public boolean post(Runnable r){if(reject)return false;jobs.add(r);return true;}public void close(){jobs.clear();}public static void drain(){var copy=java.util.List.copyOf(jobs);jobs.clear();for(var r:copy)r.run();}}',
    's61/v2.java': 'package s61;public class v2 {public String a;private String q;public long n;public v2(String name,String talker,long id){a=name;q=talker;n=id;}public String i(){return q;}}',
    's61/d3.java': 'package s61;public class d3 {public static final java.util.Map<String,v2> records=new java.util.concurrent.ConcurrentHashMap<>();public static volatile boolean fail;public static volatile Runnable onRemove;public static v2 h(String n){return records.get(n);}public static void e(String n){if(onRemove!=null)onRemove.run();if(fail)throw new IllegalStateException("rollback");records.remove(n);}}',
    'qs5/d2.java': 'package qs5;public class d2 {public final android.os.Handler t=new android.os.Handler();public android.content.Context b;public int d,e;public String f,g,h;public boolean j,l;public static int sequence,completed;public static volatile boolean fail,prepareFail,noRow,wrongRecipient,invalidId;public Object doInBackground(Object[] args){if(prepareFail)throw new IllegalStateException("prepare");return "video"+(++sequence);}public void onPostExecute(Object result){if(fail)throw new IllegalStateException("completion");completed++;if(!noRow)s61.d3.records.put((String)result,new s61.v2((String)result,wrongRecipient?"other":h,invalidId?0:sequence));}}',
    'VideoChecks.java': '''import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.payment.*;import java.util.*;import java.util.concurrent.*;import java.util.concurrent.atomic.*;
public class VideoChecks {
 static void check(boolean b){if(!b)throw new AssertionError(Thread.currentThread().getStackTrace()[2].toString());}
 static void eq(List<Boolean> got,boolean... expected){check(got.size()==expected.length);for(int i=0;i<expected.length;i++)check(got.get(i)==expected[i]);}
 static void waitFor(java.util.function.BooleanSupplier c)throws Exception{long end=System.nanoTime()+3_000_000_000L;while(!c.getAsBoolean()&&System.nanoTime()<end)Thread.sleep(2);check(c.getAsBoolean());}
 static void await(PaymentVideoSender s)throws Exception{waitFor(s::cleanupComplete);}
 static void waitQueued()throws Exception{waitFor(()->!PaymentComponentQueue.jobs.isEmpty());}
 static PaymentVideoSender sender(FeatureContext o)throws Exception{return new PaymentVideoSender(o,new android.content.Context(),3180,VideoChecks.class.getClassLoader());}
 static java.io.File input()throws Exception{var f=java.io.File.createTempFile("video-test", ".mp4");java.nio.file.Files.write(f.toPath(),new byte[]{1});return f;}
 static final class Call {final List<Boolean> callbacks=new CopyOnWriteArrayList<>();final AtomicReference<Boolean> result=new AtomicReference<>();final AtomicReference<Throwable> failure=new AtomicReference<>();Thread thread;}
 static Call begin(PaymentVideoSender s,java.io.File f,java.util.function.BooleanSupplier guard){Call c=new Call();c.thread=new Thread(()->{try{c.result.set(s.send("talker",f.getPath(),guard,c.callbacks::add));}catch(Throwable t){c.failure.set(t);}});c.thread.setDaemon(true);c.thread.start();return c;}
 static void join(Call c)throws Exception{c.thread.join(3000);check(!c.thread.isAlive());if(c.failure.get()!=null)throw new AssertionError(c.failure.get());}
  static void reset(){PaymentComponentQueue.jobs.clear();PaymentComponentQueue.reject=false;qs5.d2.sequence=0;qs5.d2.completed=0;qs5.d2.fail=false;qs5.d2.prepareFail=false;qs5.d2.noRow=false;qs5.d2.wrongRecipient=false;qs5.d2.invalidId=false;s61.d3.fail=false;s61.d3.onRemove=null;s61.d3.records.clear();}
  static void pendingDuringRollback(java.io.File file)throws Exception{
   reset();var owner=new FeatureContext();var sender=sender(owner);var live=new AtomicBoolean(true);
   var first=begin(sender,file,live::get);waitQueued();var second=begin(sender,file,live::get);
   waitFor(()->PaymentComponentQueue.jobs.size()==2);live.set(false);
   var entered=new CountDownLatch(1);var leave=new CountDownLatch(1);
   s61.d3.onRemove=()->{entered.countDown();try{check(leave.await(3,TimeUnit.SECONDS));}catch(InterruptedException e){throw new AssertionError(e);}};
   PaymentComponentQueue.jobs.remove(0).run();check(entered.await(3,TimeUnit.SECONDS));
   PaymentComponentQueue.jobs.remove(0).run();check(!sender.cleanupComplete()&&first.callbacks.isEmpty()&&second.callbacks.isEmpty());
   leave.countDown();join(first);join(second);eq(first.callbacks,false);eq(second.callbacks,false);await(sender);
   check(owner.errors.isEmpty()&&qs5.d2.completed==0);owner.close();
  }
  public static void main(String[] args)throws Exception{
   var file=input();try{
    pendingDuringRollback(file);
   // Legacy two-argument API remains asynchronous and queue-based.
   reset();var owner=new FeatureContext();var s=sender(owner);check(s.send("talker",file.getPath()));check(PaymentComponentQueue.jobs.size()==1);check(s61.d3.records.isEmpty());
   PaymentComponentQueue.drain();await(s);check(qs5.d2.completed==1);owner.close();

   // Checked admission is not completion: worker waits for main callback and verifies new row.
   reset();owner=new FeatureContext();s=sender(owner);var call=begin(s,file,()->true);waitQueued();check(call.callbacks.isEmpty());check(call.thread.isAlive());
   PaymentComponentQueue.drain();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,true);check(s61.d3.records.size()==1);await(s);owner.close();

   // Operation invalidated before native entry rolls back and resolves exactly once after cleanup.
   reset();owner=new FeatureContext();s=sender(owner);var live=new AtomicBoolean(true);call=begin(s,file,live::get);waitQueued();live.set(false);
   PaymentComponentQueue.drain();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,false);await(s);check(s61.d3.records.isEmpty());owner.close();

   // Synchronous guard, queue rejection and preparation failure each notify once.
   reset();owner=new FeatureContext();s=sender(owner);call=begin(s,file,()->false);join(call);check(Boolean.FALSE.equals(call.result.get()));eq(call.callbacks,false);owner.close();
   reset();owner=new FeatureContext();s=sender(owner);PaymentComponentQueue.reject=true;call=begin(s,file,()->true);join(call);check(Boolean.FALSE.equals(call.result.get()));eq(call.callbacks,false);await(s);owner.close();
   reset();owner=new FeatureContext();s=sender(owner);qs5.d2.prepareFail=true;call=begin(s,file,()->true);call.thread.join(3000);check(!call.thread.isAlive());check(call.failure.get() instanceof IllegalStateException);eq(call.callbacks,false);qs5.d2.prepareFail=false;await(s);owner.close();

   // A pre-existing local filename is not sent or deleted by collision rollback.
   reset();s61.d3.records.put("video1",new s61.v2("video1","other",77));owner=new FeatureContext();s=sender(owner);call=begin(s,file,()->true);join(call);check(Boolean.FALSE.equals(call.result.get()));eq(call.callbacks,false);check(s61.d3.records.containsKey("video1"));owner.close();

   // Main close cancels queued callback; rollback resolves the waiting worker exactly once.
   reset();owner=new FeatureContext();s=sender(owner);call=begin(s,file,()->true);waitQueued();owner.close();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,false);await(s);check(s61.d3.records.isEmpty());

   // Native invocation returning without a valid new recipient/local-id row is not success.
   reset();owner=new FeatureContext();s=sender(owner);qs5.d2.wrongRecipient=true;call=begin(s,file,()->true);waitQueued();PaymentComponentQueue.drain();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,false);check(s61.d3.records.containsKey("video1"));check("other".equals(s61.d3.records.get("video1").i()));owner.close();
   reset();owner=new FeatureContext();s=sender(owner);qs5.d2.invalidId=true;call=begin(s,file,()->true);waitQueued();PaymentComponentQueue.drain();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,false);check(s61.d3.records.containsKey("video1"));check(s61.d3.records.get("video1").n==0);owner.close();
   reset();owner=new FeatureContext();s=sender(owner);qs5.d2.noRow=true;call=begin(s,file,()->true);waitQueued();PaymentComponentQueue.drain();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,false);check(s61.d3.records.isEmpty());owner.close();

   // Native post exception fails checked verification without claiming delivery.
   reset();owner=new FeatureContext();s=sender(owner);qs5.d2.fail=true;call=begin(s,file,()->true);waitQueued();PaymentComponentQueue.drain();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,false);qs5.d2.fail=false;await(s);check(s61.d3.records.isEmpty());owner.close();
   // A failed pre-native rollback remains charged until close cleanup can retry.
   reset();owner=new FeatureContext();s=sender(owner);call=begin(s,file,()->true);waitQueued();s61.d3.fail=true;owner.close();join(call);check(Boolean.TRUE.equals(call.result.get()));eq(call.callbacks,false);check(!s.cleanupComplete());check(s61.d3.records.isEmpty());s61.d3.fail=false;s.close();await(s);check(s61.d3.records.isEmpty());eq(call.callbacks,false);
    System.out.println("PASS: production video async legacy API, checked event wait and same-worker row verification, exactly-once callbacks, target/id failure, preflight collision, guard/close cancellation, preparation/queue/native failure, rollback debt/retry and concurrent rollback handoff");
  }finally{file.delete();}
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='nice-video-check-') as temporary:
    work = Path(temporary)
    sources = []
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    sources += list((root / 'core/src/main/java/com/nice/mm/core/lifecycle').glob('*.java'))
    sources += [root / 'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
                root / 'core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java',
                root / 'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentVideo8080.java',
                root / 'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentVideoSender.java']
    subprocess.run(['javac', '--release', '17', '-d', temporary, *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', temporary, 'VideoChecks'], check=True)
