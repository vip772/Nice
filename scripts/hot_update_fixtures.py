"""Explicit host classes and DEX enumeration boundaries, not native DexKit or ART."""
FIXTURES = {
'com/tencent/mm/plugin/hp/util/TinkerSyncResponse.java': '''package com.tencent.mm.plugin.hp.util;
public final class TinkerSyncResponse {
    private final Integer f;
    public TinkerSyncResponse(Integer kind) { f = kind; }
}''',
'fixture/HostDex.java': '''package fixture;
import com.nice.mm.core.host.DexQuery;
import java.util.*;
public final class HostDex {
    public static boolean empty, fail, current, ambiguous, wrongOwner;
    public static int opened, closed, scans, missing;
    public static final List<String> queries = new ArrayList<>();
    public static void reset() {
        empty = fail = current = ambiguous = wrongOwner = false;
        opened = closed = scans = missing = 0;
        queries.clear();
    }
    public static List<String> methods(DexQuery q) {
        scans++;
        queries.add(q.id());
        if (fail) throw new IllegalStateException("DEX sentinel");
        if (empty) return List.of();
        String auto = current ? "Lxf3/d0;->" : "Lge3/d0;->";
        String manual = current ? "Lhw4/x;->" : "Lov4/x;->";
        String response = "Lcom/tencent/mm/plugin/hp/util/TinkerSyncResponse;";
        if (q.id().equals("disable_hot_update.auto_download")) {
            if (missing == 1) return List.of();
            String other = (current ? "Lge3/d0;->" : "Lxf3/d0;->") + "j()V";
            if (ambiguous) return List.of(auto + "j()V", other);
            return List.of(wrongOwner ? other : auto + "j()V");
        }
        if (q.id().equals(current ? "disable_hot_update.upgrade.v8080" : "disable_hot_update.upgrade")) {
            if (q.revision() != (current ? 1 : 2) || !q.anchors().equals(List.of(
                    "onReceiveUpgradePatch. try to start apply", "verify patch signature failed, tinker.")))
                throw new AssertionError("apply anchors must belong to the same method");
            return missing == 2 ? List.of() : List.of(auto + (current ? "f" : "e") + "(Ljava/io/File;)V");
        }
        if (q.id().equals("disable_hot_update.manual_download"))
            return missing == 3 ? List.of() : List.of(manual + "f(" + response + ")V");
        if (q.id().equals("disable_hot_update.manual"))
            return missing == 4 ? List.of() : List.of(manual + "a(Ljava/lang/String;" + response + ")V");
        throw new AssertionError("wrong family or retired query: " + q.id());
    }
}''',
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

for auto, apply, manual in [('ge3', 'e', 'ov4'), ('xf3', 'f', 'hw4')]:
    FIXTURES[f'{auto}/d0.java'] = f'''package {auto};
import com.tencent.mm.plugin.hp.util.TinkerSyncResponse;
public final class d0 {{
    private final TinkerSyncResponse d;
    public d0(TinkerSyncResponse response) {{ d = response; }}
    public final void j() {{ }}
    public final void {apply}(java.io.File patch) {{ }}
}}'''
    FIXTURES[f'{manual}/x.java'] = f'''package {manual};
import com.tencent.mm.plugin.hp.util.TinkerSyncResponse;
public final class x {{
    public final void f(TinkerSyncResponse response) {{ }}
    public final void a(String path, TinkerSyncResponse response) {{ }}
}}'''
