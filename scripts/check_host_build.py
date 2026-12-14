"""JDK-only production host-build/cache checks; Android/dalvik below are explicit doubles."""
from pathlib import Path
import argparse
import subprocess
import tempfile

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--host-apk', type=Path, required=True)
args = parser.parse_args()
root = Path(__file__).resolve().parents[1]
stubs = {
    'android/os/Build.java': 'package android.os; public class Build { public static class VERSION { public static int SDK_INT=37; } }',
    'android/os/Looper.java': 'package android.os; public class Looper { private static final Looper MAIN=new Looper(); public static Looper myLooper(){return null;} public static Looper getMainLooper(){return MAIN;} }',
    'android/content/pm/PackageInfo.java': 'package android.content.pm; public class PackageInfo { public int versionCode=3180; public String versionName="8.0.78"; public long lastUpdateTime=1; public long getLongVersionCode(){return versionCode;} }',
    'android/content/pm/ApplicationInfo.java': 'package android.content.pm; public class ApplicationInfo { public String sourceDir; public String[] splitSourceDirs; }',
    'android/content/pm/PackageManager.java': 'package android.content.pm; public class PackageManager { public final PackageInfo info=new PackageInfo(); public PackageInfo getPackageInfo(String p,int flags){return info;} }',
    'android/app/Application.java': '''package android.app; public class Application {
        public ClassLoader loader; public final android.content.pm.PackageManager pm=new android.content.pm.PackageManager();
        public final android.content.pm.ApplicationInfo info=new android.content.pm.ApplicationInfo();
        public String getPackageName(){return "com.tencent.mm";} public static String getProcessName(){return "com.tencent.mm";}
        public android.content.pm.PackageManager getPackageManager(){return pm;}
        public android.content.pm.ApplicationInfo getApplicationInfo(){return info;} public ClassLoader getClassLoader(){return loader;}
    }''',
    'dalvik/system/DexFile.java': 'package dalvik.system; public class DexFile { private final String name; public DexFile(String name){this.name=name;} public String getName(){return name;} }',
    'dalvik/system/BaseDexClassLoader.java': '''package dalvik.system; public class BaseDexClassLoader extends ClassLoader {
        private final PathList pathList=new PathList(); public BaseDexClassLoader(){super(null);}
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
            public static void main(String[] args)throws Exception {
                var app=new android.app.Application(); app.info.sourceDir=args[0];
                var loader=new PathClassLoader(); var first=new BaseDexClassLoader.Element(args[0]); loader.entries(first); app.loader=loader;
                var identity=HostEnvironment.capture(app); check(identity.profile()==HostProfile.V8078_3180);
                check(HostEnvironment.capture(app)==identity); HostEnvironment.requireCurrent(app,identity);
                loader.entries(new BaseDexClassLoader.Element(args[0])); stale(app,identity);
                var replacement=HostEnvironment.capture(app); check(replacement.profile().recognized()&&!identity.sameRuntime(replacement));
                loader.entries(first,new BaseDexClassLoader.Element(args[1])); stale(app,replacement);
                check(!HostEnvironment.capture(app).profile().recognized());
                loader.entries(new BaseDexClassLoader.Element(null)); check(!HostEnvironment.capture(app).profile().recognized());
                loader.entries(first); app.pm.info.versionCode=3181; check(!HostEnvironment.capture(app).profile().recognized()); stale(app,identity);
                app.pm.info.versionCode=3179; check(!HostEnvironment.capture(app).profile().recognized());
                app.pm.info.versionCode=3180; app.pm.info.lastUpdateTime++; stale(app,identity);
                check(HostEnvironment.capture(app).profile().recognized());
                app.loader=new PathClassLoader(){}; check(!HostEnvironment.capture(app).profile().recognized());
                app.loader=new ClassLoader(){}; check(!HostEnvironment.capture(app).profile().recognized());
                System.out.println("PASS: real APK ZIP inventory; exact recognized/unknown, cached capture reuse, same-loader element replacement, extra patch source, missing DexFile, upgrade/downgrade/update, custom loader refusal; Android/dalvik are doubles");
            }
        }''',
}
with tempfile.TemporaryDirectory(prefix='nice-host-build-runtime-') as tmp:
    work = Path(tmp)
    sources = list((root / 'core/src/main/java').rglob('*.java'))
    sources += [root / 'core/src/test/java/com/nice/mm/core' / (name + '.java')
                for name in ('HostBuildChecks', 'HostFoundationChecks', 'DexExactMethodsChecks')]
    sources += [root / 'runtime/src/main/java/com/nice/mm/runtime/host' / name for name in
                ('HostEnvironment.java', 'ColdStartDexIndex.java', 'versions/v8078/HostBuildEvidence.java')]
    for name, text in stubs.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text + '\n')
        sources.append(path)
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(work), *map(str, sources)], check=True)
    for suite in ('HostBuildChecks', 'HostFoundationChecks', 'DexExactMethodsChecks'):
        subprocess.run(['java', '-cp', str(work), 'com.nice.mm.core.' + suite], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(work), 'com.nice.mm.runtime.host.HostEnvironmentChecks',
                    str(args.host_apk.resolve()), str(Path(__file__).resolve())], check=True, timeout=30)
print('PASS targeted host production sources; no Gradle/APK/ART validation')
