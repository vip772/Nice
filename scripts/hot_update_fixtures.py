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
 public static boolean full,empty,fail; public static int opened,closed,scans;
 public static void reset(){full=empty=fail=false;opened=closed=scans=0;}
 public static List<String> methods(DexQuery q){
 scans++;if(fail)throw new IllegalStateException("DEX sentinel");if(empty)return List.of();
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
'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;import com.nice.mm.core.host.*;import java.util.*;
public final class HostEnvironment {public static void requireWorker(){}
 public static HostIdentity capture(android.app.Application app){return new HostIdentity("com.tencent.mm","com.tencent.mm",3180,1,app.getClassLoader(),List.of(new HostIdentity.Source("base.apk",1,1)));}
}''',
'com/nice/mm/runtime/host/HostLocators.java': '''package com.nice.mm.runtime.host;import com.nice.mm.core.host.*;
public final class HostLocators {public static HostDirectory directory(HostIdentity id){throw new UnsupportedOperationException("directory outside hot-update test");}
 public static DexLocator open(HostIdentity id){return new DexLocator(id,s->{fixture.HostDex.opened++;return new DexLocator.Backend(){
 public java.util.List<String> methods(DexQuery q){return fixture.HostDex.methods(q);}
 public void close(){fixture.HostDex.closed++;}
 };},()->{},128);}
}''',
}
