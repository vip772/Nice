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
    'android/content/pm/ApplicationInfo.java': 'package android.content.pm; public class ApplicationInfo { public String sourceDir; public String[] splitSourceDirs; }',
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
        private final PathList pathList=new PathList(); public BaseDexClassLoader(){this(null);}
        public BaseDexClassLoader(ClassLoader parent){super(parent);}
        public void entries(Object... values){pathList.dexElements=values;}
        public static class PathList { private Object[] dexElements=new Object[0]; }
        public static class Element { private final DexFile dexFile; public Element(String path){dexFile=path==null?null:new DexFile(path);} }
    }''',
    'dalvik/system/PathClassLoader.java': 'package dalvik.system; public class PathClassLoader extends BaseDexClassLoader {}',
    'com/nice/mm/runtime/host/HostEnvironmentChecks.java': '''package com.nice.mm.runtime.host;
         import com.nice.mm.core.host.*;
         import dalvik.system.*;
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
                 check(identity.profile()==expected&&identity.profile().versionCode()==versionCode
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
                     app.pm.info.versionCode=versionCode+delta; unknown(app); stale(app,identity); app.pm.info.versionCode=versionCode;
                 }
                 app.packageName="com.tencent.mm.other"; unknown(app); app.packageName="com.tencent.mm";
                 loader.entries(new BaseDexClassLoader.Element(null)); unknown(app); loader.entries(first);
                 app.loader=new PathClassLoader(){}; unknown(app); app.loader=loader;
                 app.loader=new ClassLoader(){}; unknown(app); app.loader=loader;

                 identity=HostEnvironment.capture(app);
                 app.pm.info.lastUpdateTime++; stale(app,identity);
                 check(HostEnvironment.capture(app).profile()==expected);
             }
             // Test names and paths model diagnostic classification only. No Tinker code runs here.
             static final class TinkerClassLoader extends PathClassLoader {}
             static void checkRefusedInput(String apk,String extra)throws Exception {
                 var app=new android.app.Application();var lines=new java.util.ArrayList<String>();
                 app.info.sourceDir=apk;app.pm.info.versionCode=3220;app.pm.info.versionName="8.0.80";
                 var loader=new PathClassLoader();app.loader=loader;
                 var first=new BaseDexClassLoader.Element(apk);loader.entries(first);
                 var id=HostEnvironment.capture(app,lines::add);
                 check(id.profile()==HostProfile.V8080_3220&&lines.get(0).contains("tinker_at=unobserved"));
                 loader.entries(first,new BaseDexClassLoader.Element(extra));
                 try{HostEnvironment.requireCurrent(app,id,lines::add);throw new AssertionError();}
                 catch(IllegalStateException expected){check(lines.get(1).contains("reject=loader_verification"));}
                 check(!HostEnvironment.capture(app,lines::add).profile().recognized());
                 for(String line:lines.subList(1,3))check(line.contains("loader=extra_source depth=0 index=1")
                         &&line.contains("tinker_at=extra_source")&&line.contains("tinker_path=seen"));
                 app.loader=new TinkerClassLoader();
                 check(!HostEnvironment.capture(app,lines::add).profile().recognized());
                 check(lines.get(3).contains("loader=loader_type")&&lines.get(3).contains("tinker_at=loader_type"));
                 app.loader=new BaseDexClassLoader(new TinkerClassLoader());
                 check(!HostEnvironment.capture(app,lines::add).profile().recognized());
                 check(lines.get(4).contains("tinker_class=seen")&&lines.get(4).contains("tinker_at=unobserved"));
                 check(lines.stream().noneMatch(x->x.contains(apk)||x.contains(extra)||x.contains("private-sample")));
                 System.out.println("PASS first refusal: extra path at capture and recheck, loader type vs unrelated parent; loader and path doubles only");
             }
             static void checkEntryEvidence(String apk,String other,String badZip)throws Exception {
                 var app=new android.app.Application();var lines=new java.util.ArrayList<String>();
                 app.info.sourceDir=apk;app.pm.info.versionCode=3220;app.pm.info.versionName="8.0.80";
                 var loader=new PathClassLoader();app.loader=loader;
                 var first=new BaseDexClassLoader.Element(apk);loader.entries(first);
                 HostIdentity id=HostEnvironment.capture(app,lines::add);
                 check(id.profile()==HostProfile.V8080_3220&&lines.size()==1);
                 check(lines.get(0).contains("inventory=match loader=verified")&&lines.get(0).contains("zip=15664 dex=18"));
                 check(HostEnvironment.capture(app,lines::add)==id&&lines.get(1).contains("cache=true"));
                 check(HostEnvironment.capture(app,x->{throw new IllegalStateException("sink error");})==id);
                 loader.entries(new BaseDexClassLoader.Element(apk));
                 try{HostEnvironment.requireCurrent(app,id,lines::add);throw new AssertionError();}
                 catch(IllegalStateException expected){check(lines.get(2).contains("reject=element_instance_0"));}
                 loader.entries(first,new BaseDexClassLoader.Element(other));
                 var unknown=HostEnvironment.capture(app,lines::add);
                 check(!unknown.profile().recognized()&&lines.get(3).contains("inventory=match loader=extra_source"));
                 try{HostEnvironment.requireCurrent(app,unknown,lines::add);throw new AssertionError();}
                 catch(IllegalStateException expected){check(lines.get(4).contains("reject=initial_unknown"));}
                 loader.entries(new Object());
                 check(!HostEnvironment.capture(app,lines::add).profile().recognized());
                 check(lines.get(5).contains("loader=dexFile_NoSuchFieldException"));
                 loader.entries(new BaseDexClassLoader.Element(badZip+"/tinker/private-sample.dex"));
                 check(!HostEnvironment.capture(app,lines::add).profile().recognized());
                 check(lines.get(6).contains("tinker_path=seen")&&lines.get(6).contains("loader=dex_source_")
                         &&lines.get(6).contains("tinker_at=unobserved"));
                 app.loader=new PathClassLoader(){};
                 check(!HostEnvironment.capture(app,lines::add).profile().recognized());
                 check(lines.get(7).contains("loader=loader_type"));
                 app.loader=loader;app.info.sourceDir=badZip;loader.entries(new BaseDexClassLoader.Element(badZip));
                 check(!HostEnvironment.capture(app,lines::add).profile().recognized());
                 check(lines.get(8).contains("io=ZipException")&&lines.get(8).contains("loader=verified"));
                 check(lines.stream().noneMatch(x->x.contains(apk)||x.contains(other)||x.contains(badZip)||x.contains("private-sample")));
                 System.out.println("PASS diagnostic gate: real 3220 inventory, cache, failed writer, replaced element, extra source, unknown, reflection, path redaction, custom loader, ZIP failure");
             }
             public static void main(String[] args)throws Exception {
                 String apk78=args[0], apk80=args.length>1&&!args[1].isEmpty()?args[1]:null;
                 String invalidInventory=args[2];
                 checkProfile(apk78,apk80==null?invalidInventory:apk80,3180,"8.0.78",HostProfile.V8078_3180);
                 if(apk80!=null){
                     checkProfile(apk80,apk78,3220,"8.0.80",HostProfile.V8080_3220);
                     checkEntryEvidence(apk80,apk78,invalidInventory);
                     checkRefusedInput(apk80,args[3]);
                 }
                 System.out.println("PASS: real APK inventories; exact 8.0.78/3180"+(apk80==null?"":" and 8.0.80/3220")+
                     " profiles, cross-inventory and wrong-code/package refusal, cached capture reuse, same-loader element replacement, extra loader source, missing DexFile, updateTime stale and custom loader refusal; Android/dalvik are doubles");
             }
         }''',
}
with tempfile.TemporaryDirectory(prefix='nice-host-build-runtime-') as tmp:
    work = Path(tmp)
    extra = work / 'tinker' / 'private-sample.dex'
    extra.parent.mkdir()
    extra.touch()
    sources = list((root / 'core/src/main/java').rglob('*.java'))
    sources += [root / 'core/src/test/java/com/nice/mm/core' / (name + '.java')
                for name in ('HostBuildChecks', 'HostFoundationChecks', 'DexExactMethodsChecks')]
    sources += [root / 'runtime/src/main/java/com/nice/mm/runtime/host' / name for name in
                ('HostEnvironment.java', 'ColdStartDexIndex.java', 'versions/v8078/HostBuildEvidence.java',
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
                    str(Path(__file__).resolve()), str(extra)], check=True, timeout=30)
print('PASS targeted host production sources; no Gradle/APK/ART validation')
