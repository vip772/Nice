"""Explicit host classes and DEX enumeration boundaries, not native DexKit or ART."""
FIXTURES = {
'com/tencent/mm/plugin/hp/util/TinkerSyncResponse.java': 'package com.tencent.mm.plugin.hp.util;public final class TinkerSyncResponse { }',
'com/tencent/tinker/lib/service/PatchResult.java': 'package com.tencent.tinker.lib.service;public final class PatchResult { }',
'com/tencent/mm/hotpatch/LegacyTinkerCore.java': '''package com.tencent.mm.hotpatch;
public final class LegacyTinkerCore {public static class PatchService {
 public void a(com.tencent.tinker.lib.service.PatchResult result){}
 public void unrelated(String value){}
}}''',
'fixture/PatchTargets.java': '''package fixture;import java.io.File;import com.tencent.mm.plugin.hp.util.TinkerSyncResponse;
public final class PatchTargets {
 public static void manual(String path,TinkerSyncResponse response){}
 public static void manualSecond(String path,TinkerSyncResponse response){}
 public static int manualWrong(String path,TinkerSyncResponse response){return 1;}
 public static void onGYNetEnd(int code,Object request){}
 public static int unrelated(){return 1;}
''' + chr(10).join('public static %s c%d(TinkerSyncResponse response){%s}' % (t,i,body) for i,(t,body) in enumerate([
 ('int','return 9;'),('Integer','return 9;'),('boolean','return true;'),('Boolean','return true;'),
 ('long','return 9L;'),('Long','return 9L;'),('Object','return new Object();'),('void',''),
 *[('int','return 9;')]*8])) + chr(10) + chr(10).join('public static void u%d(File patch){}'%i for i in range(16)) + chr(10)+"}",
'fixture/HostDex.java': '''package fixture;import com.nice.mm.core.host.*;import java.util.*;
public final class HostDex {
  public static boolean full,empty,fail,current; public static int opened,closed,scans,missing;
  public static final java.util.List<String> queries=new ArrayList<>();
  public static void reset(){full=empty=fail=current=false;opened=closed=scans=missing=0;queries.clear();}
  public static List<String> methods(DexQuery q){
  scans++;queries.add(q.id());if(fail)throw new IllegalStateException("DEX sentinel");if(empty)return List.of();
  if(current){
   if(q.id().equals("disable_hot_update.consumer"))return missing==1?List.of():List.of("Lxf3/p;->c(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V");
   if(q.id().equals("disable_hot_update.upgrade.v8080"))return missing==2?List.of():List.of("Lxf3/d0;->f(Ljava/io/File;)V");
   if(q.id().equals("disable_hot_update.manual"))return missing==3?List.of():List.of("Lhw4/x;->a(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V");
   throw new AssertionError("8080 must not query the 8078 upgrade anchors: "+q.id());
  }
 var r=new ArrayList<String>();String base="Lfixture/PatchTargets;->";
 if(q.id().endsWith("consumer")){
 String[] returns={"I","Ljava/lang/Integer;","Z","Ljava/lang/Boolean;","J","Ljava/lang/Long;","Ljava/lang/Object;","V"};
 for(int i=0;i<(full?16:8);i++)r.add(base+"c"+i+"(Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)"+returns[i<8?i:0]);
 }else if(q.id().endsWith("upgrade")){
 for(int i=0;i<(full?16:1);i++)r.add(base+"u"+i+"(Ljava/io/File;)V");
 if(!full)r.add(base+"onGYNetEnd(ILjava/lang/Object;)V");
 }else if(q.id().endsWith("manual")){
 r.add(base+"manualWrong(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)I");
 r.add(base+"manual(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V");
 r.add(base+"manualSecond(Ljava/lang/String;Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;)V");
 }return r;
 }
}''',
'xf3/p.java': '''package xf3;public final class p {
 public static void c(com.tencent.mm.plugin.hp.util.TinkerSyncResponse response){}
 public static void c(String unrelated){} }''',
'xf3/d0.java': '''package xf3;public final class d0 {public final void f(java.io.File patch){} }''',
'hw4/x.java': '''package hw4;public final class x {
 public final void a(String path,com.tencent.mm.plugin.hp.util.TinkerSyncResponse response){} }''',
'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;import com.nice.mm.core.host.*;import java.util.*;
/** Explicit reviewed-profile double; real APK/loader recognition is tested by check_host_build.py. */
public final class HostEnvironment {public static void requireWorker(){}
 private static HostIdentity snapshot(android.app.Application app){
  long code=app.packages.info.getLongVersionCode();
  var source=new HostIdentity.Source("/fixture/hot-update.apk",1,app.hostBuild);
  var build=new HostBuildInfo("com.tencent.mm",code,code==3220?"8.0.80":"8.0.78",app.hostBuild,
   List.of(new HostBuildInfo.SourceInventory(source,List.of(),0)),true);
  return new HostIdentity(build,"com.tencent.mm",app.getClassLoader(),
   List.of(new HostIdentity.LoaderSource(app.getClassLoader(),app.hostElement,source)),
   !app.knownBuild?HostProfile.UNKNOWN:code==3220?HostProfile.V8080_3220:code==3180?HostProfile.V8078_3180:HostProfile.UNKNOWN,
   app.knownBuild&&app.hostBuild==1);
 }
 public static HostIdentity capture(android.app.Application app){return snapshot(app);}
 public static void requireCurrent(android.app.Application app,HostIdentity expected){
  if(!expected.sameRuntime(snapshot(app)))throw new IllegalStateException("fixture host changed");
 }
}''',
'com/nice/mm/runtime/host/HostLocators.java': '''package com.nice.mm.runtime.host;import com.nice.mm.core.host.*;
public final class HostLocators {public static HostDirectory directory(HostIdentity id){throw new UnsupportedOperationException("directory outside hot-update test");}
  public static DexLocator open(HostIdentity id,Runnable check){return new DexLocator(id,s->{fixture.HostDex.opened++;return new DexLocator.Backend(){
 public java.util.List<String> methods(DexQuery q){return fixture.HostDex.methods(q);}
 public void close(){fixture.HostDex.closed++;}
  };},()->{},128,check);}
}''',
}
