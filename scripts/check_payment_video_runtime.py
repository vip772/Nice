"""Run production video ownership against explicit Android/native-task doubles."""
from pathlib import Path
import subprocess, tempfile
root = Path(__file__).resolve().parents[1]
fixtures = {
'android/os/Handler.java': 'package android.os;public class Handler {public void removeCallbacksAndMessages(Object token){}}',
'android/content/Context.java': 'package android.content; public class Context { public Context getApplicationContext(){return this;} public java.io.File getCacheDir(){return new java.io.File(System.getProperty("java.io.tmpdir"));}}',
'android/graphics/Bitmap.java': 'package android.graphics; public class Bitmap {public enum CompressFormat {JPEG} public boolean compress(CompressFormat f,int q,java.io.OutputStream o)throws Exception{o.write(1);return true;}public void recycle(){}}',
'android/media/MediaMetadataRetriever.java': 'package android.media; public class MediaMetadataRetriever {public static final int METADATA_KEY_DURATION=1,OPTION_CLOSEST_SYNC=2;public void setDataSource(String p){}public String extractMetadata(int k){return "1000";}public android.graphics.Bitmap getScaledFrameAtTime(long t,int o,int w,int h){return new android.graphics.Bitmap();}public void release(){}}',
'com/nice/mm/core/feature/FeatureContext.java': 'package com.nice.mm.core.feature; public class FeatureContext {public volatile boolean active=true;public final java.util.List<AutoCloseable> owned=new java.util.ArrayList<>();public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return null;}public String id(){return "video-test";}public boolean isActive(){return active;}public void report(Throwable t){}public void own(AutoCloseable c){owned.add(c);}public void close()throws Exception{active=false;for(var c:owned)c.close();}}',
'com/nice/mm/runtime/host/HostEnvironment.java': 'package com.nice.mm.runtime.host;public class HostEnvironment {public static void requireWorker(){}}',
'com/nice/mm/runtime/host/payment/PaymentComponentQueue.java': 'package com.nice.mm.runtime.host.payment;public class PaymentComponentQueue {public static final java.util.List<Runnable> jobs=new java.util.ArrayList<>();public static boolean reject;public PaymentComponentQueue(com.nice.mm.core.feature.FeatureContext c){}public boolean post(Runnable r){if(reject)return false;jobs.add(r);return true;}public void close(){jobs.clear();}public static void drain(){var copy=java.util.List.copyOf(jobs);jobs.clear();for(var r:copy)r.run();}}',
'qs5/d2.java': 'package qs5;public class d2 {public final android.os.Handler t=new android.os.Handler();public android.content.Context b;public int d,e;public String f,g,h;public boolean j,l;public static int sequence,completed;public static boolean fail;public Object doInBackground(Object[] args){String n="video"+(++sequence);s61.d3.records.add(n);return n;}public void onPostExecute(Object result){if(fail)throw new IllegalStateException();completed++;s61.d3.records.remove((String)result);}}',
's61/d3.java': 'package s61;public class d3 {public static final java.util.Set<String> records=java.util.concurrent.ConcurrentHashMap.newKeySet();public static volatile boolean fail;public static void e(String n){if(fail)throw new IllegalStateException();records.remove(n);}}',
'VideoChecks.java': '''import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.payment.*;
public class VideoChecks {
static void check(boolean b){if(!b)throw new AssertionError();}
static void await(PaymentVideoSender sender)throws Exception {long end=System.nanoTime()+2_000_000_000L;while(!sender.cleanupComplete()&&System.nanoTime()<end)Thread.sleep(5);check(sender.cleanupComplete());}
public static void main(String[] args)throws Exception{
var file=java.io.File.createTempFile("video-test", ".mp4");java.nio.file.Files.write(file.toPath(),new byte[]{1});
try {
var owner=new FeatureContext();var sender=new PaymentVideoSender(owner,new android.content.Context(),3180,VideoChecks.class.getClassLoader());
check(sender.send("talker",file.getPath()));owner.close();await(sender);check(s61.d3.records.isEmpty());check(qs5.d2.completed==0);sender.close();
owner=new FeatureContext();sender=new PaymentVideoSender(owner,new android.content.Context(),3180,VideoChecks.class.getClassLoader());
PaymentComponentQueue.reject=true;check(!sender.send("talker",file.getPath()));check(sender.cleanupComplete());check(s61.d3.records.isEmpty());PaymentComponentQueue.reject=false;
check(sender.send("talker",file.getPath()));check(sender.send("talker",file.getPath()));
qs5.d2.fail=true;PaymentComponentQueue.jobs.remove(0).run();awaitFailure();check(s61.d3.records.size()==1);qs5.d2.fail=false;PaymentComponentQueue.drain();await(sender);check(qs5.d2.completed==1);owner.close();
owner=new FeatureContext();sender=new PaymentVideoSender(owner,new android.content.Context(),3180,VideoChecks.class.getClassLoader());
check(sender.send("talker",file.getPath()));s61.d3.fail=true;owner.close();Thread.sleep(50);check(!sender.cleanupComplete());check(!s61.d3.records.isEmpty());s61.d3.fail=false;sender.close();await(sender);check(s61.d3.records.isEmpty());
System.out.println("PASS: production video close-after-queue rollback, rejection, completion-failure isolation, success, failed cleanup retention/retry and repeated close; Android/native task doubles");
}finally{file.delete();}}
static void awaitFailure()throws Exception{long end=System.nanoTime()+2_000_000_000L;while(s61.d3.records.size()!=1&&System.nanoTime()<end)Thread.sleep(5);check(s61.d3.records.size()==1);}
}'''
}
with tempfile.TemporaryDirectory(prefix='nice-video-check-') as temporary:
    work=Path(temporary)
    sources=[]
    for name,text in fixtures.items():
        path=work/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);sources.append(path)
    sources += list((root/'core/src/main/java/com/nice/mm/core/lifecycle').glob('*.java'))
    sources += [root/'core/src/main/java/com/nice/mm/core/host/HostReflection.java',root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentVideoSender.java']
    subprocess.run(['javac','--release','17','-d',temporary,*map(str,sources)],check=True)
    subprocess.run(['java','-cp',temporary,'VideoChecks'],check=True)
