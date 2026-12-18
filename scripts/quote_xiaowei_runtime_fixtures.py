"""UI transport, source lookup and SDK bridge doubles for the production operation owner."""
from quote_xiaowei_fixtures import FIXTURES


def fixtures(*, include_queue=True):
    values = {name: text for name, text in FIXTURES.items() if not name.startswith(
        ('fi5/', 'pt/', 'ep3/', 'w41/', 'ta0/', 'xa0/', 'lt5/',
         'com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiRuntime.java'))}
    values.update({
        'android/os/RemoteException.java': '''package android.os;public class RemoteException extends Exception {
private static final long serialVersionUID=1L;}''',
        'android/os/IBinder.java': '''package android.os;public interface IBinder {
interface DeathRecipient {void binderDied();}void linkToDeath(DeathRecipient r,int f)throws RemoteException;
boolean unlinkToDeath(DeathRecipient r,int f);}''',
        'android/os/Binder.java': '''package android.os;public class Binder implements IBinder {
public DeathRecipient death;public void linkToDeath(DeathRecipient r,int f){death=r;}
public boolean unlinkToDeath(DeathRecipient r,int f){if(r!=death)throw new AssertionError();death=null;return true;}}''',
        'android/os/Bundle.java': '''package android.os;public class Bundle {
private final java.util.Map<String,Object> v=new java.util.HashMap<>();
public void putInt(String k,int n){v.put(k,n);}public int getInt(String k,int d){return v.get(k) instanceof Integer n?n:d;}
public void putLong(String k,long n){v.put(k,n);}public long getLong(String k){return v.get(k) instanceof Long n?n:0;}
public void putString(String k,String s){v.put(k,s);}public String getString(String k){return (String)v.get(k);}
public void putParcelable(String k,Object o){v.put(k,o);}public Object getParcelable(String k){return v.get(k);}
public void putBinder(String k,IBinder b){v.put(k,b);}public IBinder getBinder(String k){return (IBinder)v.get(k);}
public void putAll(Bundle b){v.putAll(b.v);}}
''',
        'android/content/Intent.java': '''package android.content;public class Intent {
public static final int FLAG_ACTIVITY_NEW_TASK=1;public final android.os.Bundle extras=new android.os.Bundle();
public Intent setClassName(String p,String c){return this;}public Intent addFlags(int f){return this;}
public Intent putExtra(String k,Object o){extras.putParcelable(k,o);return this;}
public Intent putExtra(String k,String s){extras.putString(k,s);return this;}
public Intent putExtra(String k,int n){extras.putInt(k,n);return this;}
public Intent putExtras(android.os.Bundle b){extras.putAll(b);return this;}}''',
        'android/app/Activity.java': 'package android.app;public class Activity {}',
        'android/app/Application.java': '''package android.app;public class Application extends android.content.Context {
public interface ActivityLifecycleCallbacks {
 void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityStopped(Activity a);
 void onActivityCreated(Activity a,android.os.Bundle b);void onActivityStarted(Activity a);
 void onActivitySaveInstanceState(Activity a,android.os.Bundle b);void onActivityDestroyed(Activity a);
}
public ActivityLifecycleCallbacks lifecycle; public boolean detachFailure;
public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks l){
 if(lifecycle!=null)throw new AssertionError("duplicate listener");lifecycle=l;}
public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks l){
 if(lifecycle!=l)throw new AssertionError("wrong owner");
 if(detachFailure)throw new IllegalStateException("busy");lifecycle=null;}
public android.content.Intent launched;public int launches;public static java.io.File root;
public ClassLoader getClassLoader(){return getClass().getClassLoader();}
public java.io.File getCacheDir(){return root;}public void startActivity(android.content.Intent i){launched=i;launches++;}}''',
        'android/os/ResultReceiver.java': '''package android.os;public class ResultReceiver {
public ResultReceiver(Handler h){}protected void onReceiveResult(int c,Bundle b){}
public void send(int c,Bundle b){onReceiveResult(c,b);}}''',
        'android/os/ParcelFileDescriptor.java': '''package android.os;public class ParcelFileDescriptor implements AutoCloseable {
public static final int MODE_READ_ONLY=1;public final java.io.File file;public boolean closed;
private ParcelFileDescriptor(java.io.File f){file=f;}
public static ParcelFileDescriptor open(java.io.File f,int m)throws java.io.IOException{
if(Looper.onMain)throw new AssertionError("PFD open on main");if(!f.isFile())throw new java.io.IOException();return new ParcelFileDescriptor(f);}
public void close()throws java.io.IOException{closed=true;}}''',
        'android/os/Handler.java': '''package android.os;public class Handler {
private static final java.util.ArrayDeque<Runnable> QUEUE=new java.util.ArrayDeque<>();
public Handler(Looper ignored){}public boolean post(Runnable r){QUEUE.addLast(r);return true;}
private static final java.util.Map<Runnable,Long> delayed=new java.util.LinkedHashMap<>();
public boolean postDelayed(Runnable r,long delay){if(delay<=0)return post(r);delayed.put(r,delay);return true;}
public void removeCallbacks(Runnable r){QUEUE.remove(r);delayed.remove(r);}
public static void expire(){expire(Long.MAX_VALUE);}
public static void expire(long delay){for(Runnable r:new java.util.ArrayList<>(delayed.keySet()))
 if(delayed.getOrDefault(r,Long.MAX_VALUE)<=delay && delayed.remove(r)!=null)r.run();}
public static void drain(){boolean old=Looper.onMain;Looper.onMain=true;try{
for(int i=0;!QUEUE.isEmpty();i++){if(i>32)throw new AssertionError("unbounded main loop");QUEUE.removeFirst().run();}
}finally{Looper.onMain=old;}}}''',
        'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;
public final class FeatureContext {
public boolean active=true;public int recoveries;public final java.util.List<Throwable> errors=new java.util.ArrayList<>();
public FeatureInterceptor interceptor;public final java.util.List<AutoCloseable> owned=new java.util.ArrayList<>();
private final java.util.ArrayDeque<Runnable> work=new java.util.ArrayDeque<>();
public com.nice.mm.core.host.HostProfile hostProfile(){return com.nice.mm.core.host.HostProfile.V8080_3220;}
public void requireHostCapability(com.nice.mm.core.host.HostCapability ignored){}
public boolean isActive(){return active;}public String id(){return "quote_xiaowei";}
public void report(Throwable e){if(active)errors.add(e);}public void reportCleanup(Throwable e){errors.add(e);}
public interface Installer {void install(FeatureContext context)throws Exception;}
public void quoteXiaoweiTurns(Installer installer)throws Exception{installer.install(this);}
public void requestCleanup(){recoveries++;}public void requestReinstallation(){active=false;recoveries++;}
public interface Registration{AutoCloseable register()throws Exception;}
public AutoCloseable lifecycle;public boolean refuseListener;
public void listen(Registration r)throws Exception{
 AutoCloseable acquired=r.register();
 if(refuseListener || lifecycle!=null){acquired.close();throw new java.util.concurrent.RejectedExecutionException();}
 lifecycle=acquired;}
public void releaseListener()throws Exception{if(lifecycle!=null){lifecycle.close();lifecycle=null;}}
public void own(AutoCloseable o){owned.add(o);}public void modify(java.lang.reflect.Executable e,FeatureInterceptor c){
interceptor=call->isActive()?c.invoke(call):call.proceed();}
public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(com.nice.mm.core.lifecycle.DeferredCleanup o){
return new com.nice.mm.core.lifecycle.BudgetCache<>(new com.nice.mm.core.lifecycle.ResourceBudget(262144,262144,1),id(),1);}
public java.util.concurrent.Future<?> submit(Runnable r,Runnable exit){
if(!active||work.size()>=2)throw new java.util.concurrent.RejectedExecutionException();
java.util.concurrent.FutureTask<Void> f=new java.util.concurrent.FutureTask<>(()->{if(active)r.run();},null);
work.add(()->{try{f.run();}finally{exit.run();}});return f;}
public java.util.concurrent.Future<?> submit(Runnable r){return submit(r,()->{});}
public void flush(){while(!work.isEmpty())work.removeFirst().run();}}''',
        'com/nice/mm/runtime/config/ReceiverTransport.java': '''package com.nice.mm.runtime.config;
public final class ReceiverTransport {public static android.os.ResultReceiver remote(android.os.ResultReceiver r){return r;}}''',
        'com/nice/mm/runtime/host/monet/MonetUiTheme.java': '''package com.nice.mm.runtime.host.monet;
public final class MonetUiTheme {public static android.content.Intent attach(android.content.Intent i){return i;}}''',
        'android/widget/Toast.java': '''package android.widget;public class Toast {
public static final int LENGTH_SHORT=0;public static String last;
public static Toast makeText(android.content.Context c,String text,int t){last=text;return new Toast();}
public void show(){}}''',
        'com/nice/mm/runtime/host/quotexiaowei/QuoteImageSender.java': '''package com.nice.mm.runtime.host.quotexiaowei;
final class QuoteImageSender implements QuoteXiaoweiRuntime.Sender {
QuoteImageSender(com.nice.mm.core.feature.FeatureContext c,android.app.Application a){}
public void send(String a,String t,String o,java.io.File f,java.util.function.BooleanSupplier c,Runnable d,
java.util.function.Consumer<Boolean> done){throw new AssertionError("Owner checks inject their sender");}
public void close(){}public boolean cleanupComplete(){return true;}}''',
        'com/nice/mm/runtime/host/quotexiaowei/QuoteXiaoweiBridge.java': '''package com.nice.mm.runtime.host.quotexiaowei;
final class QuoteXiaoweiBridge implements QuoteXiaoweiRuntime.Bridge {
QuoteXiaoweiBridge(com.nice.mm.core.feature.FeatureContext c,android.app.Application a,
java.util.function.BooleanSupplier current,java.util.function.BooleanSupplier filesUnused){}
public void start(String op,QuoteSourceMedia.Input image,String prompt,Listener listener){
throw new AssertionError("Owner checks inject their bridge");}
public void close(){}public boolean cleanupComplete(){return true;}}''',
        'com/nice/mm/runtime/host/quotexiaowei/QuoteSourceMedia.java': '''package com.nice.mm.runtime.host.quotexiaowei;
final class QuoteSourceMedia {
static final class ImageFailure extends java.io.IOException {
 private static final long serialVersionUID=1L;final String hint;
 ImageFailure(String hint){super("private diagnostic");this.hint=hint;}}
record Input(String localImage,String fileId,String aesKey,String md5,String fileType,String quotedText,Original download){
Input(String path,String id,String key,String md5,String type,String text){this(path,id,key,md5,type,text,null);}
boolean text(){return quotedText!=null;}
Input(String localImage,String fileId,String aesKey,String md5){this(localImage,fileId,aesKey,md5,"1",null);}}
static Original pending;
static final class Original {
 java.util.function.Consumer<Boolean> callback; boolean attached,immediate,failDetach; int starts,removals,reads;
 void start(java.util.function.Consumer<Boolean> cb){
  if(!android.os.Looper.onMain)throw new AssertionError("off-main gallery start");
  starts++;attached=true;callback=cb;if(immediate)finish(true);}
 void finish(boolean success){attached=false;callback.accept(success);}
 boolean attached(){return attached;}
 void detach()throws java.io.IOException{
  if(!android.os.Looper.onMain)throw new AssertionError("off-main gallery detach");
  removals++;if(failDetach)throw new java.io.IOException();attached=false;}
}
public static boolean current=true,eligible=true,failPrepare,textSource;public final java.lang.reflect.Method quote;
QuoteSourceMedia(com.nice.mm.core.feature.FeatureContext c,android.app.Application a,
com.nice.mm.core.lifecycle.DeferredCleanup o)throws Exception{quote=String.class.getMethod("toString");}
static boolean quoted=true;boolean hasQuote(Object o)throws IllegalAccessException{return quoted;}
String account(){return "account-a";}boolean currentIdentity(){return current;}
void requireCurrent(){if(!current)throw new IllegalStateException();}
com.nice.mm.core.xiaowei.QuoteXiaoweiOperation.Source capture(Object o){return eligible?new com.nice.mm.core.xiaowei.QuoteXiaoweiOperation.Source("fixed@chatroom",10,20,textSource):null;}
Input prepare(com.nice.mm.core.xiaowei.QuoteXiaoweiOperation.Source s,java.io.File f,java.util.function.BooleanSupplier g,Original completed)throws Exception{
com.nice.mm.runtime.host.HostEnvironment.requireWorker();if(failPrepare)throw new ImageFailure("无法识别图片格式");
if(s.text()){if(f!=null)throw new AssertionError("unexpected picture file");return new Input(null,null,null,null,null,"original sentence");}
if(pending!=null){
 if(completed==null)return new Input(f.getAbsolutePath(),"id","key","md5","1",null,pending);
 if(completed!=pending||f.length()!=0||!g.getAsBoolean())throw new AssertionError("wrong gallery resume");
 completed.reads++;}
java.nio.file.Files.write(f.toPath(),new byte[]{1,2,3});return new Input(f.getAbsolutePath(),"file-id","aes-key","0123456789abcdef0123456789abcdef");}
static void validate(java.io.File f){com.nice.mm.runtime.host.HostEnvironment.requireWorker();if(!f.isFile())throw new IllegalStateException();}}''',
    })
    if not include_queue:
        return values
    owner = 'com/nice/mm/core/feature/FeatureContext.java'
    values[owner] = values[owner].replace('public void releaseListener()',
        'public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){throw new AssertionError("Unowned cache");}' + 'public void releaseListener()')
    values.update({
        'com/tencent/mm/modelbase/n1.java': 'package com.tencent.mm.modelbase; public class n1 {}',
        'q61/s0.java': '''package q61; public final class s0 extends com.tencent.mm.modelbase.n1 {
public final String talker, text;
public s0(String who,String what,int type,int flags,long id,String source){
 if(type!=1 || flags!=0 || id!=0 || !source.isEmpty())throw new AssertionError();
 talker=who;text=what;}
public s0(String who,String what,int type,int flags,Object at,String source){throw new AssertionError("Copied mentions");}}''',
        'com/tencent/mm/modelbase/s1.java': '''package com.tencent.mm.modelbase; public class s1 {
public static int count; public static q61.s0 last; public static boolean reject,uncertain;
public boolean h(n1 request,int delay){if(delay!=0)throw new AssertionError();count++;last=(q61.s0)request;
 if(uncertain)throw new IllegalStateException(); return !reject;}}''',
        'zp0/j1.java': '''package zp0; public class j1 { public static Runnable before;
public static com.tencent.mm.modelbase.s1 e(){if(before!=null)before.run();return new com.tencent.mm.modelbase.s1();}}''',
    })
    return values
