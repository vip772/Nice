"""Child lifecycle/config isolation only; explicit host identity and Binder/platform doubles.
Production build recognition/DEX evidence is exercised separately by check_host_build.py.
"""
from pathlib import Path
from check_host_database_startup import literal_fixtures

_clock = literal_fixtures(Path(__file__).resolve().parent / 'fixtures/database-startup/platform.py')
FIXTURES = {
**{name: _clock[name] for name in ('android/os/Looper.java', 'android/os/Handler.java')},
'android/net/Uri.java': 'package android.net; public class Uri {public final String text; private Uri(String s){text=s;} public static Uri parse(String s){return new Uri(s);} }',
'android/os/Build.java': 'package android.os;public class Build {public static class VERSION {public static final int SDK_INT=36;} }',
'android/os/Process.java': 'package android.os;public class Process {public static int myPid(){return 1;}public static int myUid(){return 10001;} }',
'android/os/Bundle.java': '''package android.os;import java.util.*;public class Bundle {
 private final Map<String,Object> data=new HashMap<>();
 public boolean getBoolean(String key){return Boolean.TRUE.equals(data.get(key));}public void putBoolean(String key,boolean v){data.put(key,v);}
 public byte[] getByteArray(String key){return (byte[])data.get(key);}public void putByteArray(String key,byte[] v){data.put(key,v);}
}''',
'android/os/ResultReceiver.java': '''package android.os;public class ResultReceiver {
 public ResultReceiver(Handler h){} protected void onReceiveResult(int code,Bundle data){}public void send(int code,Bundle data){onReceiveResult(code,data);} }''',
'android/content/ComponentName.java': '''package android.content;public class ComponentName {
 public final String packageName,className;public ComponentName(String p,String c){packageName=p;className=c;} }''',
'android/content/Intent.java': '''package android.content;import java.util.*;public class Intent {
 public static final int FLAG_GRANT_READ_URI_PERMISSION=1,FLAG_INCLUDE_STOPPED_PACKAGES=32,FLAG_RECEIVER_FOREGROUND=0x10000000;
 public ComponentName component;public int flags;private final Map<String,Object> values=new HashMap<>();
 public Intent setComponent(ComponentName c){component=c;return this;}public Intent addFlags(int f){flags|=f;return this;}
 public Intent putExtra(String key,android.os.ResultReceiver value){values.put(key,value);return this;}
 @SuppressWarnings("unchecked") public <T> T getParcelableExtra(String key){return (T)values.get(key);}
}''',
'android/content/BroadcastReceiver.java': '''package android.content;public abstract class BroadcastReceiver {
 private int result;public abstract void onReceive(Context c,Intent i);public int getResultCode(){return result;}
 public boolean isOrderedBroadcast(){return true;}public void setResultCode(int r){result=r;} }''',
'android/content/pm/PackageInfo.java': 'package android.content.pm;public class PackageInfo {public int versionCode=3180;public long getLongVersionCode(){return versionCode;} }',
'android/content/pm/PackageManager.java': '''package android.content.pm;public class PackageManager {public static final int PERMISSION_GRANTED=0;
 public final PackageInfo info=new PackageInfo();public PackageInfo getPackageInfo(String name,int flags){if(!name.equals("com.tencent.mm"))throw new AssertionError();return info;} }''',
'android/database/ContentObserver.java': '''package android.database; public abstract class ContentObserver {public ContentObserver(android.os.Handler h){} public void onChange(boolean selfChange){} }''',
'android/content/ContentResolver.java': '''package android.content;import android.net.Uri;import android.os.Bundle;
public class ContentResolver {public volatile Bundle snapshot;public int calls;
 public final java.util.List<android.database.ContentObserver> observers=new java.util.ArrayList<>();
 public void registerContentObserver(Uri uri,boolean descendants,android.database.ContentObserver observer){if(!observers.add(observer))throw new AssertionError();}
 public void unregisterContentObserver(android.database.ContentObserver observer){observers.remove(observer);}
 public void notifyConfig(){for(var observer:java.util.List.copyOf(observers))observer.onChange(false);}
 public Bundle call(Uri uri,String method,String arg,Bundle extras){calls++;if(!method.equals("snapshot"))throw new AssertionError("child must not publish main-process status");return snapshot;}
}''',
'android/content/Context.java': '''package android.content;
public class Context {
 public final android.content.res.Resources baseResources=new android.content.res.Resources();
 public android.content.res.Resources getResources(){return baseResources;}
 public boolean granted=true,grantFailure;public int broadcasts;public final android.content.pm.PackageManager packages=new android.content.pm.PackageManager();
 public final ContentResolver resolver=new ContentResolver();
 public int checkUriPermission(android.net.Uri uri,int pid,int uid,int flags){return granted?0:-1;}
 public void grantUriPermission(String pkg,android.net.Uri uri,int flags){if(!pkg.equals("com.tencent.mm")||flags!=1)throw new AssertionError();if(grantFailure)throw new SecurityException();granted=true;}
 public android.content.pm.PackageManager getPackageManager(){return packages;}public ContentResolver getContentResolver(){return resolver;}
 public void sendOrderedBroadcast(Intent intent,String permission,BroadcastReceiver complete,android.os.Handler handler,int result,String data,android.os.Bundle extras){
 broadcasts++;if(!intent.component.packageName.equals("com.nice.mm")||!intent.component.className.equals("com.nice.mm.runtime.config.ConfigConnectionReceiver"))throw new AssertionError("non-fixed handshake");
 new com.nice.mm.runtime.config.ConfigConnectionReceiver().onReceive(this,intent);complete.setResultCode(grantFailure?1:0);complete.onReceive(this,intent);}
}''',
'android/app/Application.java': '''package android.app;import android.content.res.Resources;import android.os.Bundle;import java.util.*;
public class Application extends android.content.Context {
 public final Resources resources=new Resources();public final List<ActivityLifecycleCallbacks> callbacks=new ArrayList<>();
 public ClassLoader hostLoader=getClass().getClassLoader();public Object hostElement=new Object();
 public long hostBuild=1;public boolean knownBuild=true;public int captures,currentChecks;
 public ClassLoader getClassLoader(){return hostLoader;} public Resources getResources(){return resources;}
 public void registerActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){callbacks.add(c);}public void unregisterActivityLifecycleCallbacks(ActivityLifecycleCallbacks c){callbacks.remove(c);}
 public interface ActivityLifecycleCallbacks {
 void onActivityCreated(Activity a,Bundle b);void onActivityStarted(Activity a);void onActivityResumed(Activity a);void onActivityPaused(Activity a);
 void onActivityStopped(Activity a);void onActivitySaveInstanceState(Activity a,Bundle b);void onActivityDestroyed(Activity a);}
}''',
# This identity double deliberately bypasses APK/ART recognition; never production build evidence.
'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
 import com.nice.mm.core.host.*;import java.util.List;
 public final class HostEnvironment {
  public static void requireWorker(){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new IllegalStateException("main-thread fixture");}
  private static HostIdentity snapshot(android.app.Application app){
   long version=app.packages.info.getLongVersionCode();
   var source=new HostIdentity.Source("/fixture/child-lifecycle.apk",1,app.hostBuild);
   var build=new HostBuildInfo("com.tencent.mm",version,"explicit-child-fixture",app.hostBuild,
    List.of(new HostBuildInfo.SourceInventory(source,List.of(),0)),true);
   return new HostIdentity(build,"com.tencent.mm:tools",app.getClassLoader(),
    List.of(new HostIdentity.LoaderSource(app.getClassLoader(),app.hostElement,source)),
    version==3180&&app.knownBuild?HostProfile.V8078_3180:HostProfile.UNKNOWN);
  }
  public static HostIdentity capture(android.app.Application app){requireWorker();app.captures++;return snapshot(app);}
  public static void requireCurrent(android.app.Application app,HostIdentity expected){
   requireWorker();app.currentChecks++;
   if(!expected.sameRuntime(snapshot(app)))throw new IllegalStateException("fixture host identity changed");
  }
 }''',
# Cross-loader Parcel/Binder transport is explicitly outside this local regression.
'com/nice/mm/runtime/config/ReceiverTransport.java': '''package com.nice.mm.runtime.config;public final class ReceiverTransport {
 public static android.os.ResultReceiver remote(android.os.ResultReceiver local){return local;} }''',
}