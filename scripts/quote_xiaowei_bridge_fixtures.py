"""Small bridge-only substitutes; they model scheduling and terminal ownership, not JNI correctness.

Work counts queued/running jobs until its body exits, before afterExit, like TaskOwner.
Session has no work-pool task; Store's initial/event read has one, like the production adapter.
Source copy uses real files with a tiny fake bounds validator. Native requests never run.
"""

FIXTURES = {
    'android/app/Application.java': '''package android.app;
public class Application {private final java.io.File root;public Application(java.io.File root){this.root=root;}
public ClassLoader getClassLoader(){return getClass().getClassLoader();}public java.io.File getCacheDir(){return root;}}''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public final class HostEnvironment {public static String lane="test";
public static void requireWorker(){if(!lane.equals("worker"))throw new AssertionError("worker required: "+lane);}
public static void requireControl(){if(!lane.equals("control"))throw new AssertionError("control required: "+lane);}
public static void in(String next,Runnable action){String old=lane;lane=next;try{action.run();}finally{lane=old;}}}''',
    'com/nice/mm/core/lifecycle/ControlScheduler.java': '''package com.nice.mm.core.lifecycle;
public final class ControlScheduler {public static boolean isControlThread(){return com.nice.mm.runtime.host.HostEnvironment.lane.equals("control");}}''',
    'com/nice/mm/core/feature/QuoteXiaoweiSettings.java': '''package com.nice.mm.core.feature;
public final class QuoteXiaoweiSettings {public static final String ID="quote_xiaowei";}''',
    'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;
import com.nice.mm.core.lifecycle.*;import com.nice.mm.runtime.host.HostEnvironment;import java.util.*;
public final class FeatureContext {
private record Job(Runnable body,Runnable exit){}
public boolean active=true,reject,failCache;public int outstanding,peak,submitted,cleanupRequests,entered,skipped,exited;
public final List<Throwable> errors=new ArrayList<>();public final List<AutoCloseable> owned=new ArrayList<>();
public final ResourceBudget bytes=new ResourceBudget(Map.of("quote_xiaowei",8L*1024*1024));
private final ArrayDeque<Job> queue=new ArrayDeque<>();
public boolean isActive(){return active;}public void own(AutoCloseable value){owned.add(value);}
public void reportCleanup(Throwable error){errors.add(error);}public void requestCleanup(){cleanupRequests++;}
public <K,V> BudgetCache<K,V> cache(){return cache(null);}
public <K,V> BudgetCache<K,V> cache(DeferredCleanup owner){
if(failCache)throw new java.util.concurrent.RejectedExecutionException("fixture cache rejection");
BudgetCache<K,V> cache=new BudgetCache<>(bytes,"quote_xiaowei",8);
owned.add(new DeferredCleanup(){private boolean done;public void close(){if(!done&&(owner==null||owner.cleanupComplete())){cache.close();done=true;}}
public boolean cleanupComplete(){return done;}});return cache;}
public java.util.concurrent.Future<?> submit(Runnable body,Runnable exit){
if(!active||reject)throw new java.util.concurrent.RejectedExecutionException("fixture admission rejection");
submitted++;outstanding++;peak=Math.max(peak,outstanding);queue.add(new Job(body,exit));
return java.util.concurrent.CompletableFuture.completedFuture(null);}
public int queued(){return queue.size();}
public void one(){Job job=queue.removeFirst();HostEnvironment.in("worker",()->{try{if(active){entered++;job.body.run();}else skipped++;}
finally{outstanding--;try{job.exit.run();}finally{exited++;}}});}
public void flush(){for(int n=0;!queue.isEmpty();n++){if(n>64)throw new AssertionError("unbounded worker pump");one();}}
public void scopeClose(){active=false;HostEnvironment.in("control",()->{
for(int i=owned.size()-1;i>=0;i--){try{owned.get(i).close();}catch(Exception error){throw new AssertionError(error);}}});}
}''',
    'com/tencent/mm/vfs/z6.java': '''package com.tencent.mm.vfs;
public class z6 {public static java.io.InputStream E(String path)throws java.io.IOException{
com.nice.mm.runtime.host.HostEnvironment.requireWorker();return new java.io.FileInputStream(path);}}''',
    'com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiRuntime.java': '''package com.nice.mm.runtime.host.quotexiaowei;
final class QuoteXiaoweiRuntime {@SuppressWarnings("try") interface Bridge extends com.nice.mm.core.lifecycle.DeferredCleanup {
interface Listener {default void originalReady(){}void progress(String text);void result(String path);void error();}
void start(String op,QuoteSourceMedia.Input image,String prompt,Listener listener)throws Exception;
default void presentationChanged(boolean shown){}}}''',
    'com/nice/mm/runtime/host/quotexiaowei/QuoteSourceMedia.java': '''package com.nice.mm.runtime.host.quotexiaowei;
import java.io.*;import java.util.function.BooleanSupplier;import com.nice.mm.runtime.host.HostEnvironment;
final class QuoteSourceMedia {
record Input(String localImage,String fileId,String aesKey,String md5,String fileType){}
static int copies,validations;static Runnable duringCopy=()->{};
static void copy(InputStream input,File target,BooleanSupplier current)throws IOException {
HostEnvironment.requireWorker();copies++;duringCopy.run();byte[] buffer=new byte[64];long total=0;
try(FileOutputStream output=new FileOutputStream(target)){for(int n;(n=input.read(buffer))>=0;){
if(!current.getAsBoolean())throw new IOException("retired copy");total+=n;
if(total>com.nice.mm.runtime.config.QuoteXiaoweiProtocol.MAX_IMAGE_BYTES)throw new IOException("capacity");output.write(buffer,0,n);}}
if(total==0||!current.getAsBoolean())throw new IOException("empty or retired");}
static void validate(File file)throws IOException {HostEnvironment.requireWorker();validations++;
if(!file.isFile()||file.length()<3)throw new IOException("fake bounds invalid");
try(FileInputStream input=new FileInputStream(file)){if(input.read()!='I'||input.read()!='M'||input.read()!='G')throw new IOException("fake bounds invalid");}}
}''',
    'com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiDownload.java': '''package com.nice.mm.runtime.host.quotexiaowei;
import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.HostEnvironment;
final class QuoteXiaoweiDownload implements com.nice.mm.core.lifecycle.DeferredCleanup {
record Result(boolean success,String path){}
static final java.util.List<QuoteXiaoweiDownload> all=new java.util.ArrayList<>();
final FeatureContext context;final Runnable changed;java.util.function.Consumer<Result> consumer;
boolean pending,closed,throwRequest;int calls,closes;String url,fileId,aesKey,fileType;
QuoteXiaoweiDownload(FeatureContext c,android.app.Application a,Runnable r){context=c;changed=r;all.add(this);}
void request(String u,String f,String k,String t,long id,java.util.function.Consumer<Result> completion){
HostEnvironment.requireWorker();if(calls!=0||closed)throw new AssertionError("replayed native request");
if(id!=0)throw new AssertionError("unverified long");calls++;url=u;fileId=f;aesKey=k;fileType=t;consumer=completion;pending=true;
if(throwRequest)throw new IllegalStateException("fixture entered throw");}
void finish(boolean success,String path){HostEnvironment.in("callback",()->{pending=false;
var target=consumer;consumer=null;if(!closed&&context.isActive()&&target!=null)target.accept(new Result(success,path));changed.run();});}
public void close(){HostEnvironment.requireControl();closes++;closed=true;consumer=null;changed.run();}
public boolean cleanupComplete(){return closed&&!pending;}
}''',
    'com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiSession.java': '''package com.nice.mm.runtime.host.quotexiaowei;
import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.HostEnvironment;
final class QuoteXiaoweiSession implements com.nice.mm.core.lifecycle.DeferredCleanup {
interface Listener{void query(long query,long answer,String trace);void error();void cleanupReady();}
static QuoteXiaoweiSession last;static boolean failConstruction,queryOnStart;static Runnable constructing=()->{};
final Listener listener;boolean pending,closed;int starts,closes;boolean shown;Runnable cleanupProbe=()->{};
QuoteXiaoweiSession(FeatureContext c,android.app.Application a,java.util.function.BooleanSupplier current,Listener l){
listener=l;last=this;constructing.run();if(failConstruction)throw new IllegalStateException("fixture constructor failure");}
void start(String op,QuoteSourceMedia.Input input,String prompt){HostEnvironment.requireWorker();
if(closed||starts!=0)throw new AssertionError("invalid native start");starts++;pending=true;
if(queryOnStart)listener.query(71,91,"owned-trace");}
void report(long query,String trace){HostEnvironment.in("callback",()->listener.query(query,91,trace));}
void ack(){pending=false;HostEnvironment.in("callback",listener::cleanupReady);}
void presentationChanged(boolean visible){shown=visible;}
public void close(){HostEnvironment.requireControl();closed=true;closes++;}
public boolean cleanupComplete(){cleanupProbe.run();return closed&&!pending;}
}''',
    'com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiStore.java': '''package com.nice.mm.runtime.host.quotexiaowei;
import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.core.xiaowei.QuoteXiaoweiCards;
import com.nice.mm.runtime.host.HostEnvironment;
final class QuoteXiaoweiStore implements com.nice.mm.core.lifecycle.DeferredCleanup {
static final long STATE_BYTES=5L*1024*1024;static QuoteXiaoweiStore last;static Runnable onWatch=()->{};
interface Listener{void image(QuoteXiaoweiCards.Image image)throws Exception;void error(Throwable error);void exited();}
final FeatureContext context;final Listener listener;final java.util.function.BooleanSupplier current;
boolean closed;int reads,watches,pending,closes;long query;String trace;
QuoteXiaoweiStore(FeatureContext c,ClassLoader l,java.util.function.BooleanSupplier live,Listener result){
context=c;current=live;listener=result;last=this;}
void watch(long id,String key){HostEnvironment.requireWorker();watches++;query=id;trace=key;enqueue(null);onWatch.run();}
void emit(QuoteXiaoweiCards.Image image){enqueue(image);}
private void enqueue(QuoteXiaoweiCards.Image image){pending++;try{context.submit(()->{reads++;
if(!closed&&current.getAsBoolean()&&image!=null){try{listener.image(image);}catch(Exception error){listener.error(error);}}},
()->{pending--;listener.exited();});}catch(RuntimeException error){pending--;throw error;}}
public void close(){HostEnvironment.requireControl();closed=true;closes++;}
public boolean cleanupComplete(){return closed&&pending==0;}
}''',
}
