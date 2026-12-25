"""Explicit JVM-only Android and host field protocol doubles."""
fixtures = {
'android/os/Bundle.java': '''package android.os;
public class Bundle {
 private final java.util.Map<String,Object> values=new java.util.HashMap<>();
 public void putString(String k,String v){values.put(k,v);}public String getString(String k){return (String)values.get(k);}
 public String getString(String k,String fallback){String v=getString(k);return v==null?fallback:v;}
 public void putBoolean(String k,boolean v){values.put(k,v);}public boolean getBoolean(String k){return Boolean.TRUE.equals(values.get(k));}
 public boolean getBoolean(String k,boolean fallback){Object value=values.get(k);return value instanceof Boolean flag?flag:fallback;}
 public void putByteArray(String k,byte[] v){values.put(k,v);}public byte[] getByteArray(String k){return (byte[])values.get(k);}
 public void putBundle(String k,Bundle v){values.put(k,v);}public Bundle getBundle(String k){return (Bundle)values.get(k);}
 public void putInt(String k,int v){values.put(k,v);}
 public int getInt(String k,int fallback){return values.get(k) instanceof Integer i?i:fallback;}
 public long getLong(String k,long fallback){return values.get(k) instanceof Long l?l:fallback;}
 public void putLong(String k,long v){values.put(k,v);}public long getLong(String k){Object v=values.get(k);return v instanceof Number n?n.longValue():0L;}
}''',
'android/os/SystemClock.java': '''package android.os;
public final class SystemClock {
 public static long sleep;
 public static long elapsedRealtime(){return Handler.now+sleep;}
 public static long elapsedRealtimeNanos(){return System.nanoTime();}
}''',
'android/content/LicenseAuthority.java': '''package android.content;
import android.os.Bundle;
import android.os.SystemClock;
public final class LicenseAuthority {
 public long expires=86_400_000L;
 public boolean unavailable, transportFailure;
 public int reads;
 public Bundle read(){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("license IPC on main");
  reads++;
  if(transportFailure)throw new IllegalArgumentException("private fixture detail");
  if(unavailable)return null;
  long now=SystemClock.elapsedRealtime();
  Bundle reply=new Bundle();reply.putBoolean("ok",true);reply.putInt("licenseProtocol",1);
  reply.putBoolean("authorized",expires>now);reply.putLong("verifiedAt",1+now);
  reply.putLong("expiresAt",expires>now?1+expires:0);return reply;
 }
}''',
'android/os/Looper.java': '''package android.os;
public final class Looper {
 private static final Looper MAIN=new Looper();private static final ThreadLocal<Boolean> UI=ThreadLocal.withInitial(()->false);
 public static Looper getMainLooper(){return MAIN;}public static Looper myLooper(){return UI.get()?MAIN:null;}
 public static void onMain(Runnable action){boolean old=UI.get();UI.set(true);try{action.run();}finally{UI.set(old);}}
}''',
'android/os/Handler.java': '''package android.os;
public final class Handler {
 private record Task(Handler owner,Runnable action,long at,long sequence){}
 private static final java.util.List<Task> tasks=new java.util.ArrayList<>();
 public static final java.util.List<Long> delays=new java.util.ArrayList<>();
 public static long now,sequence;public static int instances,maximum;public static boolean rejecting;
 public Handler(){instances++;}public Handler(Looper looper){instances++;}
 public boolean post(Runnable action){return postDelayed(action,0);}
 public boolean postDelayed(Runnable action,long delay){synchronized(Handler.class){if(rejecting)return false;delays.add(delay);tasks.add(new Task(this,action,now+delay,++sequence));maximum=Math.max(maximum,tasks.size());return true;}}
 public void removeCallbacks(Runnable action){synchronized(Handler.class){tasks.removeIf(t->t.owner==this&&t.action==action);}}
 public void removeCallbacksAndMessages(Object token){synchronized(Handler.class){tasks.removeIf(t->t.owner==this);}}
 public static synchronized int pending(){return tasks.size();}
 public static synchronized boolean onlyExpiry(long deadline){
  return tasks.size()==1 && tasks.get(0).at+SystemClock.sleep==deadline;
 }
 public static synchronized Runnable recoveryWithExpiry(long deadline){
  if(tasks.size()!=2 || tasks.stream().filter(t->t.at+SystemClock.sleep==deadline).count()!=1)throw new AssertionError("expected one retry and one expiry");
  return tasks.stream().filter(t->t.at+SystemClock.sleep!=deadline).findFirst().orElseThrow().action;
 }
 public static synchronized long nextDelay(){return tasks.stream().mapToLong(t->t.at-now).min().orElse(-1);}
 public static synchronized Runnable captured(){if(tasks.size()!=1)throw new AssertionError("regression: exactly one callback to capture");return tasks.get(0).action;}
 public static void drain(){advance(0);}
 public static void advance(long amount){if(amount<0)throw new IllegalArgumentException();long end; synchronized(Handler.class){end=now+amount;}
  for(int count=0;count<1000;count++){
   Task next;synchronized(Handler.class){next=tasks.stream().filter(t->t.at<=end).min(java.util.Comparator.comparingLong(Task::at).thenComparingLong(Task::sequence)).orElse(null);if(next==null){now=end;return;}tasks.remove(next);now=next.at;}
   Looper.onMain(next.action);
  }throw new AssertionError("regression: unbounded virtual callbacks");
 }
 public static synchronized void reset(){if(!tasks.isEmpty())throw new AssertionError("regression: previous test leaked callbacks");now=0;SystemClock.sleep=0;sequence=0;instances=0;maximum=0;rejecting=false;delays.clear();}
}''',
'android/app/Activity.java':'package android.app;public class Activity {}',
'android/app/Application.java':'''package android.app;
public class Application extends android.content.Context {
 public com.nice.mm.core.host.HostProfile profile=com.nice.mm.core.host.HostProfile.V8078_3180;
 public interface ActivityLifecycleCallbacks {
  void onActivityCreated(Activity a,android.os.Bundle b);void onActivityStarted(Activity a);void onActivityResumed(Activity a);void onActivityPaused(Activity a);void onActivityStopped(Activity a);void onActivitySaveInstanceState(Activity a,android.os.Bundle b);void onActivityDestroyed(Activity a);
 }
 public volatile ActivityLifecycleCallbacks listener;public int registrations,removals;public boolean failRegister,failRemove;
 public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks next){listener=next;registrations++;if(failRegister)throw new IllegalStateException("register");}
 public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks value){removals++;if(failRemove)throw new IllegalStateException("remove");if(listener==value)listener=null;}
}''',
'android/database/SQLException.java': 'package android.database;public class SQLException extends RuntimeException {private static final long serialVersionUID=1L;}',
'android/database/Cursor.java': '''package android.database;public interface Cursor extends AutoCloseable {
 int FIELD_TYPE_INTEGER=1,FIELD_TYPE_FLOAT=2,FIELD_TYPE_STRING=3;
 default int getType(int column){throw new UnsupportedOperationException("analysis cursor outside startup fixture");}
 default double getDouble(int column){throw new UnsupportedOperationException("analysis cursor outside startup fixture");}
 boolean moveToFirst();boolean moveToNext();boolean isNull(int column);String getString(int column);byte[] getBlob(int column);void close();
 // Startup checks only read the scalar account column; analysis query bodies are outside this fixture.
 default int getColumnIndexOrThrow(String name){throw new UnsupportedOperationException("analysis cursor outside startup fixture");}
 default long getLong(int column){throw new UnsupportedOperationException("numeric cursor outside startup fixture");}
 default int getInt(int column){throw new UnsupportedOperationException("numeric cursor outside startup fixture");}
}''',
'com/nice/mm/runtime/host/monet/MonetServices.java': 'package com.nice.mm.runtime.host.monet;public final class MonetServices {public static void configurePalette(android.app.Application app,java.util.Map<String,Object> values){}}',
'com/nice/mm/runtime/host/chattime/ChatTimeStyleRuntime.java': 'package com.nice.mm.runtime.host.chattime;public final class ChatTimeStyleRuntime {public static void configure(java.util.Map<String,Object> values){}}',
'com/nice/mm/runtime/host/HostEnvironment.java':'''package com.nice.mm.runtime.host;
public final class HostEnvironment {public static void requireWorker(){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new IllegalStateException("main-thread fixture");}}''',
'b41/u1.java':'package b41;public class u1 {public static String l(String member,String group){return member;}}',
'gp0/j1.java':'''package gp0;
public class j1 {
 public static b0 storage;public static RuntimeException failure;public static int calls;
 public static b0 x(){calls++;if(failure!=null)throw failure;return storage;}
 public static void ready(){failure=null;storage=new b0();storage.f=new qf5.k0();}
}''',
'gp0/b0.java':'package gp0;public class b0 {public qf5.k0 f;}',
'qf5/k0.java':'''package qf5;
public class k0 {public Object a=new Object();public static String account="fixture-account";public static int opened,closed;public static RuntimeException queryFailure;
 public android.database.Cursor B(String sql,String[] args){if(queryFailure!=null)throw queryFailure;opened++;
 return new android.database.Cursor(){public boolean moveToFirst(){return true;}public boolean moveToNext(){return false;}public boolean isNull(int i){return false;}public String getString(int i){return account;}public byte[] getBlob(int i){return new byte[0];}public void close(){closed++;}};}
}''',
'kh5/z.java':'package kh5;public class z extends qf5.k0 {}',
'b83/l.java':'package b83;public class l extends qf5.k0 {}',
'kh5/b0.java':'package kh5;public class b0 extends qf5.k0 {public Holder b;public static class Holder {public Object a,b;}}',
'android/os/Process.java': 'package android.os;public class Process {public static int uid=10123;public static int myUid(){return uid;}public static int myPid(){return 9;}public static boolean is64Bit(){return true;}}',
'android/content/pm/PackageManager.java': 'package android.content.pm;public class PackageManager {public static final int PERMISSION_GRANTED=0;public PackageInfo getPackageInfo(String name,int flags){return new PackageInfo();}}',
'android/content/ComponentName.java': 'package android.content;public record ComponentName(String pkg,String name){}',
'android/content/Intent.java': '''package android.content;
public class Intent {
 public static final int FLAG_GRANT_READ_URI_PERMISSION=1,FLAG_INCLUDE_STOPPED_PACKAGES=32,FLAG_RECEIVER_FOREGROUND=0x10000000;
 public android.os.ResultReceiver callback;public ComponentName component;public int flags;
 public void setComponent(ComponentName next){component=next;}public void addFlags(int bits){flags|=bits;}
 public void putExtra(String key,android.os.ResultReceiver receiver){if(!key.equals("com.nice.mm.CONFIG_READY"))throw new AssertionError(key);callback=receiver;}
 @SuppressWarnings("unchecked") public <T> T getParcelableExtra(String key){return (T)callback;}
}''',
'android/content/Context.java':'''package android.content;
public class Context {
 public ContentResolver resolver;
 public int uid=10123;public volatile int broadcasts,settingsInstalls;
 public volatile boolean allowGrant=true,deferGrant,grantCheckFailed,orderedOnly;
 public volatile Runnable pendingGrant;
 public java.util.function.Consumer<android.os.ResultReceiver> reconnect;
 public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}
 public android.content.pm.ApplicationInfo getApplicationInfo(){var a=new android.content.pm.ApplicationInfo();a.uid=uid;return a;}
 public String getPackageName(){return "com.tencent.mm";}
 public ClassLoader getClassLoader(){return getClass().getClassLoader();}
 public ContentResolver getContentResolver(){return resolver;}
 public int checkUriPermission(Object uri,int pid,int callerUid,int flags){
  if(uri!=com.nice.mm.runtime.config.ConfigStore.URI||pid!=9||callerUid!=uid||flags!=1)throw new AssertionError("wrong profile/permission check");
  if(grantCheckFailed)throw new SecurityException("fixture grant check");return resolver.granted?0:-1;
 }
 public void grantUriPermission(String pkg,Object uri,int flags){
  if(!pkg.equals("com.tencent.mm")||uri!=com.nice.mm.runtime.config.ConfigStore.URI||flags!=1)throw new AssertionError("grant changed target/URI/flags");
  if(!allowGrant)throw new SecurityException("fixture profile denial");resolver.granted=true;
 }
 public void sendOrderedBroadcast(Intent intent,String permission,BroadcastReceiver callback,Object handler,int initial,String data,android.os.Bundle extra){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("grant requested on main");
  if(!"com.nice.mm".equals(intent.component.pkg())||!"com.nice.mm.runtime.config.ConfigConnectionReceiver".equals(intent.component.name())
    ||intent.flags!=(Intent.FLAG_INCLUDE_STOPPED_PACKAGES|Intent.FLAG_RECEIVER_FOREGROUND)||initial!=1)throw new AssertionError("wrong grant transport");
  broadcasts++;Runnable finish=()->{
   var receiver=new com.nice.mm.runtime.config.ConfigConnectionReceiver();
   if(orderedOnly)intent.callback=null;
   receiver.onReceive(this,intent);callback.result=receiver.getResultCode();callback.onReceive(this,intent);
  };
  if(deferGrant){if(pendingGrant!=null)throw new AssertionError("multiple broadcasts in flight");pendingGrant=finish;}
  else finish.run();
 }
}''',
'android/content/BroadcastReceiver.java': 'package android.content;public abstract class BroadcastReceiver {public int result=1;public abstract void onReceive(Context context,Intent intent);public int getResultCode(){return result;}public void setResultCode(int code){result=code;}public boolean isOrderedBroadcast(){return true;}}',
'com/nice/mm/runtime/entry/SettingsEntry.java': '''package com.nice.mm.runtime.entry;public class SettingsEntry implements AutoCloseable {
 public static SettingsEntry prepare(android.app.Application app,ClassLoader loader,com.nice.mm.core.feature.FeatureEnvironment environment,
        com.nice.mm.core.lifecycle.ResourceScope resources,java.util.function.Consumer<Throwable> errors,java.util.function.Consumer<android.os.ResultReceiver> ready){
  if(app.profile!=environment.profile()||!environment.supports(com.nice.mm.core.host.HostCapability.SETTINGS_ENTRY))throw new AssertionError("entry profile");
  var owner=new SettingsEntry(app);
  if(app.reconnect!=null||!resources.own(owner))throw new AssertionError("entry ownership");
  app.reconnect=ready;return owner;
 }
 private final android.app.Application app;private SettingsEntry(android.app.Application app){this.app=app;}
 public void installNativeItem(io.github.libxposed.api.XposedInterface api,ClassLoader loader,com.nice.mm.core.lifecycle.ResourceScope resources,java.util.function.Consumer<Throwable> errors){app.settingsInstalls++;}
 public boolean isNativeReady(){return app.settingsInstalls>0;}public boolean isBridgeReady(){return app.reconnect!=null;}public boolean canRetryNativeInstall(){return true;}
 public void close(){app.reconnect=null;}
}''',
'android/content/ContentResolver.java':'''package android.content;
public final class ContentResolver {
 public final LicenseAuthority license=new LicenseAuthority();
 public volatile java.util.Map<String,Object> configuration=com.nice.mm.core.config.ConfigSchema.standard().defaults();
 public boolean providerVisible; public int connectionCalls;
 public volatile boolean configFail,reportFail,granted,requireGrant;public volatile int snapshots;public android.database.ContentObserver observer;
 public final java.util.List<android.os.Bundle> reports=new java.util.concurrent.CopyOnWriteArrayList<>();
 public void registerContentObserver(Object uri,boolean descendants,android.database.ContentObserver next){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("observer registered on main");
  if(requireGrant&&!granted)throw new SecurityException("no same-profile read grant");observer=next;
 }
 public void unregisterContentObserver(android.database.ContentObserver previous){if(observer==previous)observer=null;}
 public android.os.Bundle call(Object uri,String method,String arg,android.os.Bundle request){
  if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new AssertionError("provider called on main");
  if(method.equals("connect")){
   connectionCalls++;
   if(!providerVisible)throw new IllegalArgumentException("unavailable provider");
   granted=true;var response=new android.os.Bundle();response.putBoolean("ok",true);return response;
  }
  if(requireGrant&&!granted)throw new SecurityException("no same-profile read grant");
  if(method.equals("license-status"))return license.read();
  var reply=new android.os.Bundle();if(method.equals("report")){if(reportFail)throw new IllegalArgumentException("report unavailable");reports.add(request);reply.putBoolean("ok",true);return reply;}
  if(!method.equals("snapshot"))throw new AssertionError(method);snapshots++;if(configFail)throw new IllegalStateException("config fixture");
  try{reply.putByteArray("config",com.nice.mm.core.config.ConfigCodec.encode(com.nice.mm.core.config.ConfigSchema.standard(),configuration,true));}catch(java.io.IOException e){throw new IllegalStateException(e);}
  reply.putBoolean("ok",true);reply.putString("paymentEpoch","first");return reply;
 }
}''',
}
