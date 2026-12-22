"""Production HostRuntime/control/registry + RuntimeDiagnostics; explicit Android, API, service and installer doubles.
Exercises startup ordering, actual failed-generation recovery, status persistence and report reordering.
No Android/WeChat execution or APK build. --json-jar can override local org.json.
"""
from pathlib import Path
import argparse
import ast
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--json-jar', type=Path, default=Path('/tmp/join-json-20240303.jar'))
args = parser.parse_args()
def literal(name):
    tree = ast.parse((root / 'scripts' / name).read_text())
    return next(ast.literal_eval(node.value) for node in tree.body if isinstance(node, ast.Assign)
                and any(isinstance(target, ast.Name) and target.id == 'fixtures' for target in node.targets))
base = literal('check_logging.py')
fixtures = {name: text for name, text in base.items() if name in ('android/os/Bundle.java', 'android/util/AtomicFile.java')}
fixtures['android/os/Bundle.java'] = fixtures['android/os/Bundle.java'].replace('    public void putBoolean', '''    public int getInt(String key,int fallback) {return values.get(key) instanceof Integer i?i:fallback;}
    public long getLong(String key,long fallback) {return values.get(key) instanceof Long l?l:fallback;}
    public boolean getBoolean(String key) {return Boolean.TRUE.equals(values.get(key));}
    public boolean getBoolean(String key, boolean fallback) {Object value=values.get(key);return value instanceof Boolean ? (Boolean)value : fallback;}
    public byte[] getByteArray(String key) {return (byte[])values.get(key);}
    public void putBoolean''')
fixtures.update({
 'com/nice/mm/runtime/host/chattoolbar/ChatToolbarRuntime.java': 'package com.nice.mm.runtime.host.chattoolbar;public final class ChatToolbarRuntime {public static void configure(java.util.Map<String,Object> configuration){}}',
 # Feature configuration services are outside this HostRuntime/status fixture's behavior boundary.
 'com/nice/mm/runtime/host/menugrid/MessageMenuGridRuntime.java': 'package com.nice.mm.runtime.host.menugrid;public final class MessageMenuGridRuntime {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/entryvisibility/EntryVisibilityRuntime.java': 'package com.nice.mm.runtime.host.entryvisibility;public final class EntryVisibilityRuntime {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/homebar/HomeBarOwner.java': 'package com.nice.mm.runtime.host.homebar;public final class HomeBarOwner {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/monet/MonetServices.java': 'package com.nice.mm.runtime.host.monet;public final class MonetServices {public static void configurePalette(android.content.Context context,java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/voice/VoicePanelRuntime.java': 'package com.nice.mm.runtime.host.voice;public final class VoicePanelRuntime {public static volatile java.util.Map<String,Object> last=java.util.Map.of();public static void configure(java.util.Map<String,Object> values){last=java.util.Map.copyOf(values);}}',
 'com/nice/mm/runtime/host/inputhint/InputHintRuntime.java': 'package com.nice.mm.runtime.host.inputhint;public final class InputHintRuntime {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/chattime/ChatTimeStyleRuntime.java': 'package com.nice.mm.runtime.host.chattime;public final class ChatTimeStyleRuntime {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/monet/MonetUiTheme.java': 'package com.nice.mm.runtime.host.monet;public final class MonetUiTheme {public static volatile boolean fail;public static volatile java.util.Map<String,Object> configuration=java.util.Map.of();public static void configure(android.app.Application app,java.util.Map<String,Object> values){if(fail)throw new IllegalStateException("fixture palette unavailable");configuration=java.util.Map.copyOf(values);}public static void clear(){configuration=java.util.Map.of();}}',
 'com/nice/mm/runtime/host/membertitle/MemberTitleServices.java': 'package com.nice.mm.runtime.host.membertitle;public final class MemberTitleServices {public static volatile java.util.Map<String,Object> lastConfiguration=java.util.Map.of();public static void configure(java.util.Map<String,Object> configuration){lastConfiguration=java.util.Map.copyOf(configuration);}}',
 'com/nice/mm/runtime/host/conversationanalysis/ConversationAnalysisRuntimeConfig.java': 'package com.nice.mm.runtime.host.conversationanalysis;public final class ConversationAnalysisRuntimeConfig {public static void configure(android.os.Bundle values){}}',
 'com/nice/mm/runtime/host/groupbar/GroupBarServices.java': 'package com.nice.mm.runtime.host.groupbar;public final class GroupBarServices {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/sidepanel/PanelServices.java': 'package com.nice.mm.runtime.host.sidepanel;public final class PanelServices {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/immersive/ImmersiveServices.java': 'package com.nice.mm.runtime.host.immersive;public final class ImmersiveServices {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/host/home/HomeServices.java': 'package com.nice.mm.runtime.host.home;public final class HomeServices {public static void configure(java.util.Map<String,Object> configuration){}}',
 'com/nice/mm/runtime/plugin/HostPluginRuntime.java': 'package com.nice.mm.runtime.plugin;public final class HostPluginRuntime {public static void configure(java.util.Map<String,Object> configuration){}}',
 'android/os/SystemClock.java': 'package android.os;public class SystemClock {public static long elapsedRealtimeNanos(){return System.nanoTime();}}',
 'android/os/Build.java': 'package android.os;public class Build {public static class VERSION {public static int SDK_INT=36;public static String RELEASE="test";}}',
 'android/os/Process.java': 'package android.os;public class Process {public static boolean is64Bit(){return true;}}',
 'android/util/Log.java': 'package android.util;public class Log {public static final int ERROR=6;}',
 'android/database/ContentObserver.java': 'package android.database;public class ContentObserver {public ContentObserver(Object handler){}public void onChange(boolean selfChange){}}',
 'android/content/pm/PackageInfo.java': 'package android.content.pm;public class PackageInfo {public int versionCode=3180;public String versionName="8.0.78";public long getLongVersionCode(){return versionCode;}}',
 'android/content/pm/ApplicationInfo.java': 'package android.content.pm;public class ApplicationInfo {public int uid=1,minSdkVersion=26,targetSdkVersion=36;public String sourceDir="fixture";public CharSequence loadLabel(PackageManager manager){return "WeChat";}}',
 'android/content/pm/PackageManager.java': 'package android.content.pm;public class PackageManager {public static class NameNotFoundException extends Exception {private static final long serialVersionUID=1L;}public PackageInfo getPackageInfo(String name,int flags)throws NameNotFoundException{return new PackageInfo();}}',
 'android/os/ResultReceiver.java': 'package android.os;public class ResultReceiver {public ResultReceiver(Object handler){}protected void onReceiveResult(int code,Bundle data){}public void send(int code,Bundle data){onReceiveResult(code,data);}}',
 'android/content/ComponentName.java': 'package android.content;public class ComponentName {public ComponentName(String pkg,String name){}}',
 'android/content/Intent.java': 'package android.content;public class Intent {public static final int FLAG_INCLUDE_STOPPED_PACKAGES=1,FLAG_RECEIVER_FOREGROUND=2;public android.os.ResultReceiver callback;public void setComponent(ComponentName name){}public void addFlags(int flags){}public void putExtra(String key,android.os.ResultReceiver receiver){callback=receiver;}}',
 'android/content/BroadcastReceiver.java': 'package android.content;public abstract class BroadcastReceiver {public abstract void onReceive(Context context,Intent intent);public int getResultCode(){return 0;}}',
 'android/content/Context.java': '''package android.content;
public class Context {
 public static java.io.File directory;
 public java.io.File getFilesDir(){return directory;}
 public android.content.pm.PackageManager getPackageManager(){return new android.content.pm.PackageManager();}
 public android.content.pm.ApplicationInfo getApplicationInfo(){return new android.content.pm.ApplicationInfo();}
 public String getPackageName(){return "com.tencent.mm";}
 public ClassLoader getClassLoader(){return getClass().getClassLoader();}
 public ContentResolver resolver;
 public ContentResolver getContentResolver(){return resolver;}
 public void sendOrderedBroadcast(Intent intent,String permission,BroadcastReceiver callback,Object handler,int code,String data,android.os.Bundle extra){intent.callback.send(0,null);callback.onReceive(this,intent);}
}''',
 'android/app/Application.java': 'package android.app;public class Application extends android.content.Context {}',
 'android/content/ContentResolver.java': '''package android.content;
import android.os.Bundle;import com.nice.mm.core.config.*;import com.nice.mm.runtime.config.RuntimeDiagnostics;
public final class ContentResolver {
 public final LicenseAuthority license=new LicenseAuthority();
 public volatile java.util.Map<String,Object> configuration=ConfigSchema.standard().defaults();
 public volatile String epoch="first";public volatile boolean configFail,reportFail;
 public final java.util.List<Bundle> reports=new java.util.concurrent.CopyOnWriteArrayList<>();
 public final java.util.concurrent.atomic.AtomicInteger snapshots=new java.util.concurrent.atomic.AtomicInteger();
 public android.database.ContentObserver observer;
 public void registerContentObserver(Object uri,boolean descendants,android.database.ContentObserver observer){this.observer=observer;}
 public void unregisterContentObserver(android.database.ContentObserver observer){if(this.observer==observer)this.observer=null;}
 public Bundle call(Object uri,String method,String arg,Bundle data){
  Bundle reply=new Bundle();
  if(method.equals("license-status"))return license.read();
  if(method.equals("snapshot")){
   snapshots.incrementAndGet();
   if(configFail)throw new IllegalStateException("fixture config unavailable");
   try{reply.putByteArray("config",ConfigCodec.encode(ConfigSchema.standard(),configuration,true));}catch(java.io.IOException e){throw new IllegalStateException(e);}
   reply.putString("paymentEpoch",epoch);reply.putBoolean("ok",true);return reply;
  }
  if(method.equals("report")){
   reports.add(data);if(reportFail)return reply;
   try{var diagnostics=new RuntimeDiagnostics(new Context());var report=RuntimeDiagnostics.class.getDeclaredMethod("report",Bundle.class,boolean.class);report.setAccessible(true);report.invoke(diagnostics,data,true);}catch(ReflectiveOperationException e){throw new IllegalStateException(e);}
   reply.putBoolean("ok",true);return reply;
  }
  throw new AssertionError(method);
 }
}''',
 'com/nice/mm/runtime/BuildConfig.java': 'package com.nice.mm.runtime;public class BuildConfig {public static boolean NICE_ENTRY_DIAGNOSTICS;}',
 'io/github/libxposed/api/XposedInterface.java': '''package io.github.libxposed.api;public class XposedInterface {
 public String getFrameworkName(){return "fixture";}public String getFrameworkVersion(){return "test";}public long getFrameworkVersionCode(){return 1;}
 public int getApiVersion(){return 102;}public long getFrameworkProperties(){return 0;}
 public final java.util.List<String> observed=new java.util.concurrent.CopyOnWriteArrayList<>();
 public boolean throwOnLog;
 public void log(int level,String tag,String text){
  if(throwOnLog)throw new IllegalStateException("logger unavailable");
  if(text.startsWith("NiceEntryDiag "))observed.add(text);
 }
}''',
 'com/nice/mm/runtime/config/ConfigStore.java': 'package com.nice.mm.runtime.config;public class ConfigStore {public static final Object URI=new Object();public static final com.nice.mm.core.config.ConfigSchema SCHEMA=com.nice.mm.core.config.ConfigSchema.standard();}',
 'com/nice/mm/runtime/config/ConfigConnectionReceiver.java': 'package com.nice.mm.runtime.config;public class ConfigConnectionReceiver {public static final String REPLY="reply";public static boolean hasReadGrant(android.content.Context context){return false;}public static void requestReadGrant(android.content.Context context,java.util.function.IntConsumer onComplete){onComplete.accept(0);}}',
 'com/nice/mm/runtime/config/ReceiverTransport.java': 'package com.nice.mm.runtime.config;public class ReceiverTransport {public static android.os.ResultReceiver remote(android.os.ResultReceiver receiver){return receiver;}}',
 'com/nice/mm/runtime/entry/SettingsEntry.java': '''package com.nice.mm.runtime.entry;public class SettingsEntry {
 public static int prepared,installed,closed;
 public static boolean isReady(){return installed>closed;}
 public static com.nice.mm.core.feature.FeatureEnvironment supplied;
 public static SettingsEntry prepare(android.app.Application app,ClassLoader loader,com.nice.mm.core.feature.FeatureEnvironment environment,com.nice.mm.core.lifecycle.ResourceScope resources,java.util.function.Consumer<Throwable> errors,java.util.function.Consumer<android.os.ResultReceiver> ready){supplied=environment;prepared++;return new SettingsEntry();}
 public void installNativeItem(io.github.libxposed.api.XposedInterface api,ClassLoader loader,com.nice.mm.core.lifecycle.ResourceScope resources,java.util.function.Consumer<Throwable> errors){installed++;}
 public boolean isNativeReady(){return true;}public boolean isBridgeReady(){return true;}public boolean canRetryNativeInstall(){return true;}
 public void close(){closed++;}
}''',
 'com/nice/mm/runtime/platform/HostRecoverySignals.java': '''package com.nice.mm.runtime.platform;public class HostRecoverySignals implements AutoCloseable {
 public static java.util.function.BooleanSupplier needed,waiting;public static Runnable refresh,hostCheck;
 public static HostRecoverySignals open(android.app.Application app,java.util.function.BooleanSupplier needed,java.util.function.BooleanSupplier waiting,Runnable refresh,Runnable hostCheck){HostRecoverySignals.needed=needed;HostRecoverySignals.waiting=waiting;HostRecoverySignals.refresh=refresh;HostRecoverySignals.hostCheck=hostCheck;return new HostRecoverySignals();}
 public void dependenciesChanged(){}public void resetRetryWindow(){}public void close(){}
}''',
 'com/nice/mm/runtime/RuntimeServices.java': '''package com.nice.mm.runtime;
public class RuntimeServices implements com.nice.mm.core.feature.FeatureResources,AutoCloseable {
 public static volatile com.nice.mm.core.feature.FeatureEnvironment environment=knownEnvironment();
 public static volatile boolean current=true;public static int currentChecks;
 public static com.nice.mm.core.feature.FeatureEnvironment knownEnvironment(){return new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8078_3180,java.util.EnumSet.allOf(com.nice.mm.core.host.HostCapability.class));}
 public com.nice.mm.core.feature.FeatureEnvironment hostEnvironment(){return environment;}
 public long hostVersion(){return 3180;}
 public boolean hostCurrent(java.util.function.Consumer<String> diagnostic){currentChecks++;if(!current)environment=new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.UNKNOWN,java.util.Set.of());return current;}
 public RuntimeServices(io.github.libxposed.api.XposedInterface api,java.util.function.Consumer<Throwable> errors){}
 public void initializeHost(android.app.Application app,java.util.function.Consumer<String> diagnostic){}public void setRecovery(Runnable action){}
 public com.nice.mm.core.lifecycle.TaskOwner tasks(String id,java.util.function.Consumer<Throwable> errors){throw new AssertionError("No business tasks in status fixture");}
 public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(String id){throw new AssertionError();}
 public AutoCloseable own(String id,AutoCloseable resource){return resource;}
 public AutoCloseable observe(java.lang.reflect.Executable target,String id,java.util.function.Consumer<java.lang.reflect.Executable> action){throw new AssertionError();}
 public void close(){}
}''',
 'com/nice/mm/runtime/RuntimeFeatures.java': '''package com.nice.mm.runtime;
import com.nice.mm.core.feature.*;
public class RuntimeFeatures {
 public static volatile boolean unavailable=true,optionalFixture;public static volatile int attempts;
 public static void register(FeatureRegistry registry,android.app.Application app){
  for(var original:FeatureDefinitions.all()){
   var definition=optionalFixture&&original.id().equals("auto_transfer") ? original.withRequirements(new FeatureRequirements(java.util.List.of(
    CapabilityRequirement.required(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS),
    CapabilityRequirement.optional(com.nice.mm.core.host.HostCapability.HOME_BAR_RENDER,"Fixture-only native transfer fallback")),"Optional status persistence fixture")) : original;
   registry.register(definition,context->{
    if(definition.id().equals("auto_transfer")){attempts++;if(unavailable)throw new IllegalStateException("fixture database not initialized");}
   });
  }
 }
}''',
 'com/nice/mm/runtime/HostStatusChecks.java': '''package com.nice.mm.runtime;
import android.os.Bundle;import com.nice.mm.core.config.*;import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.HostCapability;import com.nice.mm.core.host.HostProfile;
import com.nice.mm.runtime.host.versions.HostCapabilityManifest;import com.nice.mm.runtime.entry.SettingsEntry;
import com.nice.mm.runtime.config.RuntimeDiagnostics;import com.nice.mm.runtime.platform.HostRecoverySignals;
import java.lang.reflect.*;import java.util.*;import java.util.concurrent.*;
public class HostStatusChecks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static Object field(Object object,String name)throws Exception{var f=HostRuntime.class.getDeclaredField(name);f.setAccessible(true);return f.get(object);}
 static void flush(HostRuntime runtime)throws Exception {
  var control=(com.nice.mm.core.lifecycle.ControlScheduler)field(runtime,"control");
  var latch=new CountDownLatch(1);control.submit(null,latch::countDown);check(latch.await(4,TimeUnit.SECONDS));
 }
 @FunctionalInterface interface CheckedAction { void run() throws Exception; }
 static void withWorkerHeld(com.nice.mm.core.lifecycle.ControlScheduler control, CheckedAction action)throws Exception {
  var entered=new CountDownLatch(1);var release=new CountDownLatch(1);
  control.submit(null,()->{
   entered.countDown();try{check(release.await(4,TimeUnit.SECONDS));}
   catch(InterruptedException interrupted){Thread.currentThread().interrupt();throw new AssertionError(interrupted);}
  });
  try{check(entered.await(4,TimeUnit.SECONDS));action.run();}finally{release.countDown();}
 }
 static void refresh(HostRuntime runtime)throws Exception {HostRecoverySignals.refresh.run();flush(runtime);flush(runtime);}
 static Bundle status()throws Exception{return new RuntimeDiagnostics(new android.content.Context()).snapshot();}
 static Bundle report(String session,long started,long sequence,String event,String health){var b=new Bundle();b.putString("session",session);b.putLong("startedAt",started);b.putLong("sequence",sequence);b.putString("event",event);b.putString("state",health);return b;}
 static void capabilityStatusChecks(Map<String,Object> config)throws Exception {
  // The build evidence and service resource installation are explicit doubles; admission is production.
  var missing=java.util.EnumSet.allOf(com.nice.mm.core.host.HostCapability.class);missing.remove(com.nice.mm.core.host.HostCapability.DIRECTORY);
  int attempts=RuntimeFeatures.attempts;
  for(boolean unknown:new boolean[]{true,false}) {
   java.nio.file.Files.deleteIfExists(new java.io.File(android.content.Context.directory,"runtime-status.json").toPath());
   RuntimeServices.environment=new FeatureEnvironment(unknown?com.nice.mm.core.host.HostProfile.UNKNOWN:com.nice.mm.core.host.HostProfile.V8078_3180,missing);
   var app=new android.app.Application();var resolver=new android.content.ContentResolver();app.resolver=resolver;resolver.configuration=config;
   var runtime=new HostRuntime(app,new io.github.libxposed.api.XposedInterface());runtime.start();flush(runtime);flush(runtime);flush(runtime);
   check("UNSUPPORTED".equals(status().getString("feature.auto_transfer")));
   check("部分功能未适配".equals(status().getString("state"))&&RuntimeFeatures.attempts==attempts);
   var registry=(FeatureRegistry)field(runtime,"features");
   check(registry.featureStatuses().get("auto_transfer").availability()==FeatureStatus.Availability.UNSUPPORTED);
   if(!unknown){
    check("ENABLED".equals(status().getString("feature.quick_settings")));
    check(registry.featureStatuses().get("auto_transfer").missingRequired().equals(Set.of(com.nice.mm.core.host.HostCapability.DIRECTORY)));
   }
   RuntimeServices.environment=RuntimeServices.knownEnvironment();refresh(runtime);
   check("ENABLED".equals(status().getString("feature.auto_transfer"))&&++attempts==RuntimeFeatures.attempts);
   check(!HostRecoverySignals.needed.getAsBoolean());
   runtime.close();check(((com.nice.mm.core.lifecycle.ControlScheduler)field(runtime,"control")).awaitTermination(4,TimeUnit.SECONDS));
  }
  java.nio.file.Files.deleteIfExists(new java.io.File(android.content.Context.directory,"runtime-status.json").toPath());
  RuntimeFeatures.optionalFixture=true;
  var optionalMissing=java.util.EnumSet.allOf(com.nice.mm.core.host.HostCapability.class);optionalMissing.remove(com.nice.mm.core.host.HostCapability.HOME_BAR_RENDER);
  RuntimeServices.environment=new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8078_3180,optionalMissing);
  var app=new android.app.Application();var resolver=new android.content.ContentResolver();app.resolver=resolver;resolver.configuration=config;
  var runtime=new HostRuntime(app,new io.github.libxposed.api.XposedInterface());runtime.start();flush(runtime);flush(runtime);flush(runtime);
  if(!"PARTIAL".equals(status().getString("feature.auto_transfer"))||!"部分功能可用".equals(status().getString("state")))
   throw new AssertionError("Partial fixture: "+status().getString("feature.auto_transfer")+" / "+status().getString("state")+" / "+((FeatureRegistry)field(runtime,"features")).states());
  check(((FeatureRegistry)field(runtime,"features")).featureStatuses().get("auto_transfer").availability()==FeatureStatus.Availability.PARTIAL);
  RuntimeServices.environment=RuntimeServices.knownEnvironment();refresh(runtime);
  check("ENABLED".equals(status().getString("feature.auto_transfer"))&&"已加载".equals(status().getString("state")));
  int before=RuntimeServices.currentChecks,entryClosed=com.nice.mm.runtime.entry.SettingsEntry.closed;
  check(!HostRecoverySignals.needed.getAsBoolean());RuntimeServices.current=false;
  var control=(com.nice.mm.core.lifecycle.ControlScheduler)field(runtime,"control");
  withWorkerHeld(control,()->{for(int i=0;i<20;i++)HostRecoverySignals.hostCheck.run();check(control.pendingCount()==1);});
  flush(runtime);flush(runtime);
  check(RuntimeServices.currentChecks>before&&"UNSUPPORTED".equals(status().getString("feature.auto_transfer")));
  check(com.nice.mm.runtime.entry.SettingsEntry.closed>entryClosed);
  Object retiredEntryScope=field(runtime,"settingsResources");
  check(retiredEntryScope==null||((com.nice.mm.core.lifecycle.ResourceScope)retiredEntryScope).isClosed());
  runtime.close();check(((com.nice.mm.core.lifecycle.ControlScheduler)field(runtime,"control")).awaitTermination(4,TimeUnit.SECONDS));
  RuntimeServices.current=true;RuntimeServices.environment=RuntimeServices.knownEnvironment();RuntimeFeatures.optionalFixture=false;
 }
 static void checkEntryDiagnostics()throws Exception {
  for(int mode=0;mode<3;mode++){
   BuildConfig.NICE_ENTRY_DIAGNOSTICS=mode!=0;
   var api=new io.github.libxposed.api.XposedInterface();api.throwOnLog=mode==2;
   var app=new android.app.Application();var resolver=new android.content.ContentResolver();app.resolver=resolver;
   resolver.configuration=new HashMap<String,Object>(ConfigSchema.standard().defaults());
   resolver.configFail=true;resolver.reportFail=true;
   RuntimeServices.environment=RuntimeServices.knownEnvironment();RuntimeServices.current=true;
   var runtime=new HostRuntime(app,api);
   try {
    runtime.start();flush(runtime);flush(runtime);flush(runtime);
    check((boolean)field(runtime,"configurationUnavailable"));
    if(mode==1)check(api.observed.stream().anyMatch(x->x.contains("event=SNAPSHOT_FAILED ")));
    resolver.configFail=false;resolver.reportFail=false;refresh(runtime);
    check(!(boolean)field(runtime,"configurationUnavailable"));
    resolver.configFail=true;refresh(runtime);resolver.configFail=false;refresh(runtime);
    for(int i=0;i<20;i++)refresh(runtime);
    RuntimeServices.current=false;HostRecoverySignals.hostCheck.run();flush(runtime);
    check((boolean)field(runtime,"settingsEntryRetired"));
    check("UNSUPPORTED".equals(((FeatureRegistry)field(runtime,"features")).featureStatuses().get(QuickSettingsSettings.ID).runtimeState()));
    if(mode==1){
     for(String event:List.of("START","SETTINGS_READY","GRANT_OK","SNAPSHOT_FAILED","REPORT_FAILED","SNAPSHOT_OK","CONFIG_READY","CONFIG_RECOVERED","REPORT_OK","REPORT_RECOVERED","QUICK_ENABLED","RETIRED","QUICK_UNSUPPORTED"))
      if(api.observed.stream().filter(x->x.contains(" event="+event+" ")).count()!=1) throw new AssertionError(event+" "+api.observed);
     check(api.observed.stream().anyMatch(x->x.contains("site=resume")));
     check(api.observed.stream().anyMatch(x->x.contains("missing_entry=true missing_menu=true")));
     check(api.observed.size()<=HostEntryProbe.Event.values().length);
     check(api.observed.stream().allMatch(x->x.contains("start_ns=")&&x.contains("at_ns=")&&x.length()<=1024&&!x.contains("fixture config")));
    }else check(api.observed.isEmpty());
   } finally {
    runtime.close();check(((com.nice.mm.core.lifecycle.ControlScheduler)field(runtime,"control")).awaitTermination(4,TimeUnit.SECONDS));
    RuntimeServices.current=true;RuntimeServices.environment=RuntimeServices.knownEnvironment();
    BuildConfig.NICE_ENTRY_DIAGNOSTICS=false;
   }
  }
  System.out.println("PASS entry diagnostic: opt-out, provider failure and recovery, retired + quick unsupported, bounded output, broken logger");
 }
 static void checkSettingsEntry()throws Exception {
  for(var profile:HostProfile.values()) {
   var published=HostCapabilityManifest.environment(profile);
   for(var removed:List.of(HostCapability.DIRECTORY,HostCapability.SETTINGS_ENTRY,HostCapability.QUICK_TERMINATE_MENU)) {
    var caps=new HashSet<>(published.capabilities());caps.remove(removed);
    if(profile==HostProfile.UNKNOWN)caps.addAll(Set.of(HostCapability.values()));
    RuntimeServices.environment=new FeatureEnvironment(profile,caps);
    var resolver=new android.content.ContentResolver();var app=new android.app.Application();app.resolver=resolver;
    var config=new HashMap<String,Object>(ConfigSchema.standard().defaults());
    check(Boolean.TRUE.equals(config.put(QuickSettingsSettings.ENABLED.id(),false)));
    resolver.configuration=config;
    int prepared=SettingsEntry.prepared,installed=SettingsEntry.installed;
    var runtime=new HostRuntime(app,new io.github.libxposed.api.XposedInterface());
    try {
     runtime.start();flush(runtime);flush(runtime);flush(runtime);
     boolean root=profile.recognized() && removed!=HostCapability.SETTINGS_ENTRY;
     check(SettingsEntry.prepared==prepared+(root?1:0)&&SettingsEntry.installed==installed+(root?1:0));
     if(root)check(SettingsEntry.supplied.equals(RuntimeServices.environment));
     var registry=(FeatureRegistry)field(runtime,"features");
     for(int cycle=0;cycle<20;cycle++) {
      boolean on=(cycle%2)==0;config.put(QuickSettingsSettings.ENABLED.id(),on);refresh(runtime);
      var status=registry.featureStatuses().get(QuickSettingsSettings.ID);
      check(status.installationRequested()==on);
      boolean supported=root&&removed!=HostCapability.QUICK_TERMINATE_MENU;
      check((status.availability()==FeatureStatus.Availability.AVAILABLE)==supported);
      check((on&&supported)=="ENABLED".equals(status.runtimeState()));
     }
     check(SettingsEntry.prepared==prepared+(root?1:0)&&SettingsEntry.installed==installed+(root?1:0));
    } finally {
     runtime.close();check(((com.nice.mm.core.lifecycle.ControlScheduler)field(runtime,"control")).awaitTermination(4,TimeUnit.SECONDS));
    }
   }
  }
  RuntimeServices.environment=RuntimeServices.knownEnvironment();
  System.out.println("PASS HostRuntime main settings independent of shortcut and directory; 8078/8080/unknown, missing capabilities, 20 refresh toggles each; entry/installer doubles");
 }
 public static void main(String[] args)throws Exception {
  android.content.Context.directory=new java.io.File(args[0]);
  var app=new android.app.Application();var resolver=new android.content.ContentResolver();app.resolver=resolver;
  var config=new HashMap<String,Object>(ConfigSchema.standard().defaults());config.putAll(AutoTransferSettings.patch(config,Map.of("transfer_auto_enable",true)));resolver.configuration=config;
  var runtime=new HostRuntime(app,new io.github.libxposed.api.XposedInterface());runtime.start();flush(runtime);flush(runtime);flush(runtime);
  check(RuntimeFeatures.attempts==1&&HostRecoverySignals.needed.getAsBoolean());
  check(status().getString("state").equals("部分功能异常"));
  check(status().getString("feature.auto_transfer").equals("FAILED"));
  check(((FeatureRegistry)field(runtime,"features")).featureStatuses().get("auto_transfer").availability()==FeatureStatus.Availability.INSTALL_FAILED);
  check(status().getString("framework").equals("fixture") && status().getString("hostCode").equals("3180"));
  check("DISABLED".equals(status().getString("feature.member_title")));
   check(Boolean.FALSE.equals(com.nice.mm.runtime.host.membertitle.MemberTitleServices.lastConfiguration.get(MemberTitleSettings.ENABLED.id())));
   check(Boolean.FALSE.equals(com.nice.mm.runtime.host.voice.VoicePanelRuntime.last.get(FakeVoiceDurationSettings.ENABLED.id())));
   config.put(FakeVoiceDurationSettings.ENABLED.id(),true);
   config.put(FakeVoiceDurationSettings.SECONDS.id(),37);
   RuntimeFeatures.unavailable=false;refresh(runtime);
   check(Boolean.TRUE.equals(com.nice.mm.runtime.host.voice.VoicePanelRuntime.last.get(FakeVoiceDurationSettings.ENABLED.id())));
   check(Integer.valueOf(37).equals(com.nice.mm.runtime.host.voice.VoicePanelRuntime.last.get(FakeVoiceDurationSettings.SECONDS.id())));
   config.put(FakeVoiceDurationSettings.ENABLED.id(),false);
  check(RuntimeFeatures.attempts==2&&status().getString("state").equals("已加载"));
  check(status().getString("feature.auto_transfer").equals("ENABLED"));
  check(status().getString("framework").equals("fixture") && status().getString("hostVersion").equals("8.0.78"));
  check(status().getStringArrayList("logs").size()==1); // failure retained; successful load and state updates are not history
  check(!HostRecoverySignals.needed.getAsBoolean());
  var error=HostRuntime.class.getDeclaredMethod("enqueueError",String.class,Throwable.class);error.setAccessible(true);
  var budget=(com.nice.mm.core.lifecycle.ErrorBudget)field(runtime,"errorBudget");
  // Pin the just-spent budget so a slow test machine cannot reopen the window.
  var last=budget.getClass().getDeclaredField("last");last.setAccessible(true);
  last.setLong(budget,System.nanoTime()+TimeUnit.MINUTES.toNanos(1));
  var previousLogs=status().getStringArrayList("logs");
  com.nice.mm.runtime.host.monet.MonetUiTheme.fail=true;refresh(runtime);
   check(!HostRecoverySignals.needed.getAsBoolean() && "ENABLED".equals(status().getString("feature.auto_transfer")));
   check(com.nice.mm.runtime.host.monet.MonetUiTheme.configuration.isEmpty());
   com.nice.mm.runtime.host.monet.MonetUiTheme.fail=false;refresh(runtime);
   int before=resolver.reports.size();for(int i=0;i<20;i++)refresh(runtime);
  check(resolver.reports.size()==before&&RuntimeFeatures.attempts==2);
  resolver.configFail=true;refresh(runtime);check(HostRecoverySignals.needed.getAsBoolean());
  if (!"加载或功能异常".equals(status().getString("state")) ||
          !"DISABLED".equals(status().getString("feature.auto_transfer")))
   throw new AssertionError("Error budget suppressed actual configuration failure state");
  check(previousLogs.equals(status().getStringArrayList("logs")));
  check(resolver.reports.size()==before+1&&resolver.reports.get(before).getString("event").equals("state"));
  refresh(runtime);check(resolver.reports.size()==before+1); // Same outage, no repeated health write.
  resolver.configFail=false;refresh(runtime);check(status().getString("state").equals("已加载"));
  check(resolver.reports.size()==before+2);
  // A delayed error describing an earlier generation must publish current health only.
  var admitted=budget.getClass().getDeclaredField("admitted");admitted.setAccessible(true);admitted.setBoolean(budget,false);
  error.invoke(runtime,"feature.lifecycle",new IllegalStateException("fixture message must not be logged"));flush(runtime);
  check(status().getString("state").equals("已加载"));
  var recoveredLogs=status().getStringArrayList("logs");
  check(recoveredLogs.size()==previousLogs.size()+1 && recoveredLogs.stream().noneMatch(line->line.contains("fixture message")));
  // Reset generation reopens redpacket owner but keeps transfer installation unchanged.
  resolver.epoch="second";refresh(runtime);check(RuntimeFeatures.attempts==3);

  var control=(com.nice.mm.core.lifecycle.ControlScheduler)field(runtime,"control");
  var connect=HostRuntime.class.getDeclaredMethod("connectFromSettings",android.os.ResultReceiver.class);connect.setAccessible(true);
  var replyCode=new java.util.concurrent.atomic.AtomicInteger(-1);
  connect.invoke(runtime,new android.os.ResultReceiver(null) {
   @Override protected void onReceiveResult(int result,Bundle ignored){replyCode.set(result);}
  });
  flush(runtime);check(replyCode.get()==0);
  int reads=resolver.snapshots.get();
  withWorkerHeld(control, () -> {
   resolver.observer.onChange(false);
   for(int i=0;i<20;i++)connect.invoke(runtime,(Object)null);
   if (control.pendingCount()!=1) throw new AssertionError("Observer and reply-less refresh did not coalesce");
  });
  flush(runtime);check(resolver.snapshots.get()==reads+1);

  int reportsAtClose=resolver.reports.size();
  withWorkerHeld(control, () -> {
   admitted.setBoolean(budget,false);
   error.invoke(runtime,"feature.lifecycle",new IllegalStateException());
   check(control.pendingCount()==1);
   runtime.close();
  });
  check(control.awaitTermination(4,TimeUnit.SECONDS));
  check(resolver.observer==null);
  if (resolver.reports.size()!=reportsAtClose || !"已加载".equals(status().getString("state")))
   throw new AssertionError("Queued diagnostic wrote after close");
  // Storage ordering: old reports never overwrite a newer report/session; current errors still persist.
  var diagnostics=new RuntimeDiagnostics(new android.content.Context());var accept=RuntimeDiagnostics.class.getDeclaredMethod("report",Bundle.class,boolean.class);accept.setAccessible(true);
  for(var feature:FeatureDefinitions.all()) {
   var sample=report("33333333-3333-3333-3333-333333333333",System.currentTimeMillis()+1000,1,"state","已加载");
   sample.putString("feature."+feature.id(),"ENABLED");
   accept.invoke(diagnostics,sample,false);
   check(status().getString("feature."+feature.id()).equals("ENABLED"));
   java.nio.file.Files.deleteIfExists(new java.io.File(android.content.Context.directory, "runtime-status.json").toPath());
  }
  long waitingAt=System.currentTimeMillis()+500;
  var waiting=report("44444444-4444-4444-4444-444444444444",waitingAt,1,"loaded","等待微信初始化");
  waiting.putString("feature.auto_transfer","WAITING");accept.invoke(diagnostics,waiting,true);
  check(status().getString("state").equals("等待微信初始化")&&status().getString("feature.auto_transfer").equals("WAITING"));
  var waitingLogs=status().getStringArrayList("logs");check(waitingLogs.isEmpty());
  var ready=report("44444444-4444-4444-4444-444444444444",waitingAt,2,"state","已加载");
  ready.putString("feature.auto_transfer","ENABLED");accept.invoke(diagnostics,ready,true);
  check(status().getString("feature.auto_transfer").equals("ENABLED")&&status().getStringArrayList("logs").equals(waitingLogs));
  java.nio.file.Files.deleteIfExists(new java.io.File(android.content.Context.directory,"runtime-status.json").toPath());
  long now=System.currentTimeMillis()+1000;String session="11111111-1111-1111-1111-111111111111";
  accept.invoke(diagnostics,report(session,now,1,"loaded","已加载"),true);
  accept.invoke(diagnostics,report(session,now,3,"state","已加载"),true);
  accept.invoke(diagnostics,report(session,now,2,"error","加载或功能异常"),true);
  check(status().getString("state").equals("已加载"));
  accept.invoke(diagnostics,report("22222222-2222-2222-2222-222222222222",now-1,99,"error","加载或功能异常"),true);
  check(status().getString("state").equals("已加载"));
  accept.invoke(diagnostics,report(session,now,4,"error","部分功能异常"),true);
  check(status().getString("state").equals("部分功能异常"));
  var tied=report("33333333-3333-3333-3333-333333333333",now,1,"loaded","已加载");tied.putLong("startedElapsed",2);
  accept.invoke(diagnostics,tied,true);check(status().getString("state").equals("已加载"));
  var older=report(session,now,5,"error","加载或功能异常");older.putLong("startedElapsed",1);
  accept.invoke(diagnostics,older,true);check(status().getString("state").equals("已加载"));
  // Report failure must not close already functional business installations.
  RuntimeFeatures.unavailable=false;var app2=new android.app.Application();var r2=new android.content.ContentResolver();r2.reportFail=true;app2.resolver=r2;
  r2.configuration=config;var runtime2=new HostRuntime(app2,new io.github.libxposed.api.XposedInterface());runtime2.start();flush(runtime2);flush(runtime2);
  check(HostRecoverySignals.needed.getAsBoolean());r2.reportFail=false;refresh(runtime2);check(!HostRecoverySignals.needed.getAsBoolean());
  runtime2.close();check(((com.nice.mm.core.lifecycle.ControlScheduler)field(runtime2,"control")).awaitTermination(4,TimeUnit.SECONDS));
  capabilityStatusChecks(config);
  checkSettingsEntry();
  checkEntryDiagnostics();
  System.out.println("PASS production HostRuntime + real control/registry + RuntimeDiagnostics: UNKNOWN build, required capability isolation/recovery, optional PARTIAL (custom fixture), invalidated identity, install_failed truth, startup failure, event recovery, delayed error after recovery, unchanged-state suppression, config loss/reconnect, reset isolation, close, report failure/retry, persisted current error, out-of-order/session rejection; explicit platform/API/services/installers doubles, not device acceptance");
 }
}'''
})
clock = literal('fixtures/database-startup/platform.py')
for name in ('android/os/Handler.java', 'android/os/Looper.java', 'android/os/SystemClock.java', 'android/content/LicenseAuthority.java'):
    fixtures[name] = clock[name]
with tempfile.TemporaryDirectory(prefix='nice-host-status-') as temporary:
    work = Path(temporary)
    sources = list((root / 'core/src/main/java').rglob('*.java'))
    sources += [root / 'runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java',
                root / 'runtime/src/main/java/com/nice/mm/runtime/HostEntryProbe.java',
                root / 'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java',
                root / 'runtime/src/main/java/com/nice/mm/runtime/license/OfflineLicenseClient.java',
                root / 'runtime/src/main/java/com/nice/mm/runtime/license/OfflineLicenseExpiry.java',
                root / 'runtime/src/main/java/com/nice/mm/runtime/config/RuntimeDiagnostics.java']
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    cp = str(work) + ':' + str(args.json_jar)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, sources)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.HostStatusChecks', temporary], check=True, timeout=35)
