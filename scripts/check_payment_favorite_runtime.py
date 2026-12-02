"""Production favorite download/VFS lifecycle with explicit host and scheduling doubles."""
from pathlib import Path
import tempfile, subprocess
root=Path(__file__).resolve().parents[1]
f={
'android/content/Context.java':'package android.content;public class Context {public Context getApplicationContext(){return this;}public java.io.File getCacheDir(){return new java.io.File(System.getProperty("java.io.tmpdir"));}}',
'android/os/SystemClock.java':'package android.os;public class SystemClock {public static long now;public static long elapsedRealtime(){return now;}}',
'android/text/Html.java':'package android.text;public class Html {public static final int FROM_HTML_MODE_LEGACY=0;public static CharSequence fromHtml(String s,int mode){return s;}}',
'com/nice/mm/core/feature/FeatureContext.java':'package com.nice.mm.core.feature;public class FeatureContext {public boolean active=true,reject;public final java.util.List<Runnable> jobs=new java.util.ArrayList<>();public final java.util.List<AutoCloseable> owned=new java.util.ArrayList<>();public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return null;}public String id(){return "favorite";}public boolean isActive(){return active;}public void own(AutoCloseable c){owned.add(c);}public void report(Throwable t){}public void reportCleanup(Throwable t){}public void submit(Runnable r){submit(r,()->{});}public void submit(Runnable r,Runnable afterExit){if(reject)throw new java.util.concurrent.RejectedExecutionException();jobs.add(()->{try{if(active)r.run();}finally{afterExit.run();}});}public void drain(){var copy=java.util.List.copyOf(jobs);jobs.clear();for(var r:copy)r.run();}public void close()throws Exception{active=false;for(var c:owned)c.close();}}',
'com/nice/mm/runtime/host/HostEnvironment.java':'package com.nice.mm.runtime.host;public class HostEnvironment {public static void requireWorker(){}}',
'com/nice/mm/runtime/host/payment/PaymentDirectory.java':'package com.nice.mm.runtime.host.payment;public class PaymentDirectory {public boolean changed;public void verifyAccount(){if(changed)throw new IllegalStateException();}}',
'com/nice/mm/runtime/host/payment/PaymentFileSender.java':'package com.nice.mm.runtime.host.payment;public class PaymentFileSender {public PaymentFileSender(com.nice.mm.core.feature.FeatureContext c,long v,ClassLoader l){}public boolean sendMiniProgram(String a,String b,String c,String d,String e,String f){return true;}}',
'com/nice/mm/runtime/host/payment/PaymentVoiceSender.java':'package com.nice.mm.runtime.host.payment;public class PaymentVoiceSender {public static int sent;public PaymentVoiceSender(com.nice.mm.core.feature.FeatureContext c,android.content.Context h,long v,ClassLoader l){}public boolean send(String a,String b){sent++;return true;}}',
'com/nice/mm/runtime/host/payment/PaymentComponentQueue.java':'package com.nice.mm.runtime.host.payment;public class PaymentComponentQueue {public static final java.util.List<Runnable> jobs=new java.util.ArrayList<>();public static boolean reject;public PaymentComponentQueue(com.nice.mm.core.feature.FeatureContext c){}public boolean postDelayed(Runnable r,long d){if(reject)return false;jobs.add(r);return true;}public void close(){jobs.clear();}public static void drain(){var copy=java.util.List.copyOf(jobs);jobs.clear();for(var r:copy)r.run();}}',
'ph5/n0.java':'package ph5;public class n0 {public static Object c(Class<?> c){return new com.tencent.mm.plugin.fav.o();}}',
'tc2/h6.java':'package tc2;public interface h6 {}',
'com/tencent/mm/plugin/fav/o.java':'package com.tencent.mm.plugin.fav;public class o implements tc2.h6 {public tc2.h5 sj(){return new tc2.h5();}}',
'tc2/h5.java':'package tc2;public class h5 {public tc2.m3 H(long id){return id==1?m3.item:null;}}',
'tc2/m3.java':'package tc2;public class m3 {public static final m3 item=new m3();public long field_localId=1;public int field_type=3;public String field_xml="";public pc5.mr0 field_favProto=new pc5.mr0();}',
'pc5/mr0.java':'package pc5;public class mr0 {public java.util.List<rq0> f=java.util.List.of(new rq0());}',
'pc5/rq0.java':'package pc5;public class rq0 {public Object fallback;}',
'tc2/s2.java':'package tc2;public class s2 {public static int downloads;public static String y(pc5.rq0 d){return "vfs://favorite";}public static void F0(m3 m,boolean b){downloads++;}}',
'com/tencent/mm/plugin/fav/ui/x5.java':'package com.tencent.mm.plugin.fav.ui;public class x5 {public static void j(android.content.Context c,String a,String b,boolean x,tc2.m3 m,Runnable r){}}',
'com/tencent/mm/vfs/z6.java':'package com.tencent.mm.vfs;public class z6 {public static boolean exists,fail;public static long bytes=1;public static int closed;public static boolean j(String p){return exists;}public static java.io.InputStream E(String p){return new java.io.InputStream(){long left=bytes;public int read(){if(left--<=0)return -1;return 1;}public int read(byte[] b,int o,int n)throws java.io.IOException{if(fail)throw new java.io.IOException();if(left<=0)return -1;int count=(int)Math.min(n,left);left-=count;return count;}public void close(){closed++;}};}}',
'FavoriteChecks.java':'''import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.feature.FeatureContext;
public class FavoriteChecks {
static void check(boolean b){if(!b)throw new AssertionError();}
static PaymentFavoriteSender create(FeatureContext c,PaymentDirectory d)throws Exception{return new PaymentFavoriteSender(c,new android.content.Context(),3180,FavoriteChecks.class.getClassLoader(),d);}
static long permits(String field)throws Exception{var f=PaymentFavoriteSender.class.getDeclaredField(field);f.setAccessible(true);return ((com.nice.mm.core.lifecycle.ResourceBudget)f.get(null)).used();}
public static void main(String[] args)throws Exception{
var c=new FeatureContext();var d=new PaymentDirectory();var s=create(c,d);
var resolver=PaymentFavoriteSender.class.getDeclaredMethod("resolveVoicePath",Object.class,Object.class);resolver.setAccessible(true);var data=new pc5.rq0();var cycle=new Object[2];cycle[0]=cycle;var audio=java.io.File.createTempFile("favorite-fallback-",".silk");cycle[1]=audio.getAbsolutePath();data.fallback=cycle;check(audio.getAbsolutePath().equals(resolver.invoke(s,tc2.m3.item,data)));audio.delete();
check(s.send("a","1"));check(s.send("a","1"));check(c.jobs.size()==1&&permits("DOWNLOADS")==1);c.drain();check(tc2.s2.downloads==1);android.os.SystemClock.now=60001;PaymentComponentQueue.drain();c.drain();check(permits("DOWNLOADS")==0&&PaymentVoiceSender.sent==0);c.close();
c=new FeatureContext();d=new PaymentDirectory();s=create(c,d);check(s.send("a","1"));d.changed=true;c.drain();check(tc2.s2.downloads==1&&permits("DOWNLOADS")==0);c.close();
c=new FeatureContext();d=new PaymentDirectory();s=create(c,d);c.reject=true;try{s.send("a","1");throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}check(permits("DOWNLOADS")==0);c.close();
c=new FeatureContext();d=new PaymentDirectory();s=create(c,d);check(s.send("a","1"));c.drain();check(permits("DOWNLOADS")==1);c.close();PaymentComponentQueue.drain();check(permits("DOWNLOADS")==0);
c=new FeatureContext();d=new PaymentDirectory();s=create(c,d);com.tencent.mm.vfs.z6.exists=true;check(s.send("a","1"));check(PaymentVoiceSender.sent==1&&com.tencent.mm.vfs.z6.closed==1&&permits("VFS_COPIES")==0);
com.tencent.mm.vfs.z6.bytes=11L*1024*1024;check(!s.send("a","1"));check(PaymentVoiceSender.sent==1&&com.tencent.mm.vfs.z6.closed==2&&permits("VFS_COPIES")==0);
com.tencent.mm.vfs.z6.fail=true;try{s.send("a","1");throw new AssertionError();}catch(java.io.IOException expected){}check(com.tencent.mm.vfs.z6.closed==3&&permits("VFS_COPIES")==0);c.close();c.close();
check(permits("DOWNLOADS")==0&&permits("ACTIVE_DOWNLOADS")==0);System.out.println("PASS: production favorite duplicate coalescing, elapsed deadline, account change, worker rejection, queued close, VFS success/oversize/read failure and permit release; host/Android/voice doubles");}}
'''
}
with tempfile.TemporaryDirectory(prefix='nice-favorite-') as tmp:
 sources=[]
 for name,text in f.items():
  p=Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);sources.append(str(p))
 sources += [str(root/'core/src/main/java/com/nice/mm/core/lifecycle/BudgetCache.java'),str(root/'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java')]
 sources += [str(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentFavoriteSender.java'),str(root/'core/src/main/java/com/nice/mm/core/host/HostReflection.java'),str(root/'core/src/main/java/com/nice/mm/core/lifecycle/ResourceBudget.java')]
 subprocess.run(['javac','--release','17','-d',tmp,*sources],check=True)
 subprocess.run(['java','-cp',tmp,'FavoriteChecks'],check=True,timeout=30)
