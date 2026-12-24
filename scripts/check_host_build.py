"""JDK-only production host-build/cache checks; Android/dalvik below are explicit doubles."""
from pathlib import Path
import argparse
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host-apk', type=Path, required=True)
parser.add_argument('--host-8080-apk', type=Path, help='Optional real WeChat 8.0.80/3220 APK')
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
stubs = {
    'android/os/Build.java': 'package android.os; public class Build { public static class VERSION { public static int SDK_INT=37; } }',
    'android/os/Looper.java': 'package android.os; public class Looper { private static final Looper MAIN=new Looper(); public static Looper myLooper(){return null;} public static Looper getMainLooper(){return MAIN;} }',
    'android/content/pm/PackageInfo.java': 'package android.content.pm; public class PackageInfo { public int versionCode; public String versionName; public long lastUpdateTime=1; public long getLongVersionCode(){return versionCode;} }',
    'android/content/pm/ApplicationInfo.java': 'package android.content.pm; public class ApplicationInfo { public String sourceDir, dataDir; public String[] splitSourceDirs; }',
    'android/content/pm/PackageManager.java': 'package android.content.pm; public class PackageManager { public final PackageInfo info=new PackageInfo(); public PackageInfo getPackageInfo(String p,int flags){return info;} }',
    'android/app/Application.java': '''package android.app; public class Application {
        public ClassLoader loader; public final android.content.pm.PackageManager pm=new android.content.pm.PackageManager();
        public final android.content.pm.ApplicationInfo info=new android.content.pm.ApplicationInfo();
        public String packageName="com.tencent.mm";
        public String getPackageName(){return packageName;} public static String getProcessName(){return "com.tencent.mm";}
        public android.content.pm.PackageManager getPackageManager(){return pm;}
        public android.content.pm.ApplicationInfo getApplicationInfo(){return info;} public ClassLoader getClassLoader(){return loader;}
    }''',
    'dalvik/system/DexFile.java': 'package dalvik.system; public class DexFile { private final String name; public DexFile(String name){this.name=name;} public String getName(){return name;} }',
    'dalvik/system/BaseDexClassLoader.java': '''package dalvik.system; public class BaseDexClassLoader extends ClassLoader {
        private final PathList pathList=new PathList(); public BaseDexClassLoader(){super(null);}
        public BaseDexClassLoader(ClassLoader parent){super(parent);}
        public void define(byte[] bytes){defineClass(null,bytes,0,bytes.length);}
        public void entries(Object... values){pathList.dexElements=values;}
        public static class PathList { private Object[] dexElements=new Object[0]; }
        public static class Element { private final DexFile dexFile; public Element(String path){dexFile=path==null?null:new DexFile(path);} }
    }''',
    'dalvik/system/PathClassLoader.java': 'package dalvik.system; public class PathClassLoader extends BaseDexClassLoader {}',
    'dalvik/system/DelegateLastClassLoader.java': '''package dalvik.system;
        public class DelegateLastClassLoader extends BaseDexClassLoader {
            public DelegateLastClassLoader(ClassLoader parent){super(parent);}
        }''',
    'probe/Patched.java': 'package probe; public class Patched {public boolean target(){return true;}}',
    'probe/Base.java': 'package probe; public class Base {public boolean unchanged(){return true;}}',
    'com/nice/mm/runtime/host/HostEnvironmentChecks.java': '''package com.nice.mm.runtime.host;
         import com.nice.mm.core.host.*;
         import dalvik.system.*;
         import java.util.List;
         public final class HostEnvironmentChecks {
             static void check(boolean b){if(!b)throw new AssertionError();}
             static void stale(android.app.Application app,HostIdentity id){try{HostEnvironment.requireCurrent(app,id);throw new AssertionError("stale accepted");}catch(IllegalStateException expected){}}
             static HostIdentity capture(android.app.Application app,String apk,int versionCode,String versionName,String packageName)throws Exception {
                 app.info.sourceDir=apk; app.packageName=packageName;
                 app.pm.info.versionCode=versionCode; app.pm.info.versionName=versionName;
                 return HostEnvironment.capture(app);
             }
             static void unknown(android.app.Application app)throws Exception{check(!HostEnvironment.capture(app).profile().recognized());}
             static void checkProfile(String apk,String otherApk,int versionCode,String versionName,HostProfile expected)throws Exception {
                 var app=new android.app.Application();
                 var loader=new PathClassLoader(); var first=new BaseDexClassLoader.Element(apk); loader.entries(first); app.loader=loader;
                 var identity=capture(app,apk,versionCode,versionName,"com.tencent.mm");
                 check(identity.exactBuild()&&identity.profile()==expected&&identity.profile().versionCode()==versionCode
                     &&identity.buildInfo().versionName().equals(versionName));
                 check(HostEnvironment.capture(app)==identity); HostEnvironment.requireCurrent(app,identity);

                 loader.entries(new BaseDexClassLoader.Element(apk)); stale(app,identity);
                 var replacement=HostEnvironment.capture(app); check(replacement.profile()==expected&&!identity.sameRuntime(replacement));

                 // A different real APK must not inherit this profile from its version metadata.
                 loader.entries(new BaseDexClassLoader.Element(otherApk));
                 check(capture(app,otherApk,versionCode,versionName,"com.tencent.mm").profile()==HostProfile.UNKNOWN);
                 loader.entries(first);
                 identity=capture(app,apk,versionCode,versionName,"com.tencent.mm"); check(identity.profile()==expected);
                 loader.entries(first,new BaseDexClassLoader.Element(otherApk)); stale(app,identity); unknown(app);
                 loader.entries(first);

                 for(int delta:new int[]{-1,1}){
                     app.pm.info.versionCode=versionCode+delta; stale(app,identity);
                     var revision=HostEnvironment.capture(app);
                     check(revision.profile()==expected&&!revision.exactBuild()&&revision.version()==versionCode+delta);
                     check(revision.profile().versionCode()==versionCode);
                     app.pm.info.versionCode=versionCode;
                 }
                 for(String suffix:List.of(".1",".28004E33","-28005034"," (0x28005035)","(28004E34)")){
                     app.pm.info.versionName=versionName+suffix; stale(app,identity);
                     var revision=HostEnvironment.capture(app);
                     check(revision.profile()==expected&&!revision.exactBuild()&&!revision.sameRuntime(identity));
                 }
                 for(String invalid:List.of("","8.0.77","8.0.79","8.0.81","8.0.780","8.0.800","8.0.80x","8.0.78.","x8.0.80")){
                     app.pm.info.versionName=invalid; unknown(app);
                 }
                 app.pm.info.versionName=versionName;
                 app.pm.info.versionCode=versionCode==3180?3220:3180; unknown(app);
                 app.pm.info.versionCode=0; unknown(app); app.pm.info.versionCode=versionCode;
                 loader.entries(first,first); unknown(app); loader.entries(first);
                 app.packageName="com.tencent.mm.other"; unknown(app); app.packageName="com.tencent.mm";
                 loader.entries(new BaseDexClassLoader.Element(null)); unknown(app); loader.entries(first);
                 app.loader=new PathClassLoader(){}; unknown(app); app.loader=loader;
                 app.loader=new ClassLoader(){}; unknown(app); app.loader=loader;

                 identity=HostEnvironment.capture(app);
                 app.pm.info.lastUpdateTime++; stale(app,identity);
                 check(HostEnvironment.capture(app).profile()==expected);
             }
             public static void main(String[] args)throws Exception {
                 String apk78=args[0], apk80=args.length>1&&!args[1].isEmpty()?args[1]:null;
                 String invalidInventory=args[2];
                 checkProfile(apk78,apk80==null?invalidInventory:apk80,3180,"8.0.78",HostProfile.V8078_3180);
                 if(apk80!=null) checkProfile(apk80,apk78,3220,"8.0.80",HostProfile.V8080_3220);
                 if(apk80!=null) TinkerHostChecks.run(apk78,apk80,java.nio.file.Path.of(args[3]));
                 System.out.println("PASS: real APK inventories; exact 8.0.78/3180"+(apk80==null?"":" and 8.0.80/3220")+
                     " profiles, build labels and actual code changes, cross-inventory, conflicting code, wrong family/package refusal, cached capture reuse, same-loader element replacement, extra loader source, missing DexFile, updateTime stale and custom loader refusal; Android/dalvik are doubles");
             }
         }''',
}
with tempfile.TemporaryDirectory(prefix='nice-host-build-runtime-') as tmp:
    work = Path(tmp)
    sources = list((root / 'core/src/main/java').rglob('*.java'))
    sources.append(root / 'scripts/fixtures/host-adaptation/TinkerHostChecks.java')
    sources += [root / 'core/src/test/java/com/nice/mm/core' / (name + '.java')
                for name in ('HostBuildChecks', 'HostFoundationChecks', 'DexExactMethodsChecks')]
    sources += [root / 'runtime/src/main/java/com/nice/mm/runtime/host' / name for name in
                ('HostEnvironment.java', 'ColdStartDexIndex.java', 'versions/HostCapabilityManifest.java',
                 'versions/v8078/HostBuildEvidence.java',
                 'versions/v8080/HostBuildEvidence.java', 'versions/HostBuildProfiles.java')]
    for name, text in stubs.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text + '\n')
        sources.append(path)
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(work), *map(str, sources)], check=True)
    for suite in ('HostBuildChecks', 'HostFoundationChecks', 'DexExactMethodsChecks'):
        subprocess.run(['java', '-cp', str(work), 'com.nice.mm.core.' + suite], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(work), 'com.nice.mm.runtime.host.HostEnvironmentChecks',
                    str(args.host_apk.resolve()),
                    str(args.host_8080_apk.resolve()) if args.host_8080_apk else '',
                    str(Path(__file__).resolve()), str(work)], check=True, timeout=30)
print('PASS targeted host production sources; no Gradle/APK/ART validation')
