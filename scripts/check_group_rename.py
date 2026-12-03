"""Production rename lane/text, real core lifecycle and explicit Android queue doubles.
No device/ART, network, Gradle or APK. SDK whole-source check is separate.
"""
from pathlib import Path
import subprocess
import tempfile
from group_rename_directory_fixtures import build
from group_rename_install_fixtures import build as install_fixtures

ROOT = Path(__file__).resolve().parents[1]
LIBS = Path('/tmp/pl-kotlin-libs')
FIXTURES = {
    'android/os/Looper.java': '''package android.os;
public final class Looper { public static Looper getMainLooper(){return new Looper();} }''',
    'android/os/Handler.java': '''package android.os;
import java.util.*;
public final class Handler {
 public static boolean accept = true;
 private static final List<Runnable> QUEUE = new ArrayList<>();
 public Handler(Looper looper) { }
 public boolean postDelayed(Runnable task, long delay) { synchronized(QUEUE){if(!accept)return false;QUEUE.add(task);return true;} }
 public void removeCallbacks(Runnable task){synchronized(QUEUE){QUEUE.removeIf(item -> item == task);}}
 public static void fire(){List<Runnable> pending;synchronized(QUEUE){pending=new ArrayList<>(QUEUE);QUEUE.clear();}pending.forEach(Runnable::run);}
 public static int size(){synchronized(QUEUE){return QUEUE.size();}}
}''',
    'com/nice/mm/core/RenameHarness.java': '''package com.nice.mm.core;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.lifecycle.*;
import java.lang.reflect.Executable;
import java.util.*;
import java.util.function.Consumer;
public final class RenameHarness implements AutoCloseable {
 public final List<Throwable> errors = new java.util.concurrent.CopyOnWriteArrayList<>();
 public final FeatureRegistry registry;
 public FeatureContext context;
 public RenameHarness(){
  var definition = FeatureDefinitions.all().stream().filter(d -> d.id().equals(GroupRenameMonitorSettings.ID)).findFirst().orElseThrow();
  var schema = FeatureDefinitions.schema(List.of(definition));
  FeatureResources services = new FeatureResources(){
   public TaskOwner tasks(String id, Consumer<Throwable> errors){throw new UnsupportedOperationException();}
   public <K,V> BudgetCache<K,V> cache(String id){throw new UnsupportedOperationException();}
   public AutoCloseable own(String id, AutoCloseable handle){return handle;}
   public AutoCloseable observe(Executable method,String id,Consumer<Executable> action){throw new UnsupportedOperationException();}
  };
  registry = new FeatureRegistry(schema, services, "com.tencent.mm", errors::add);
  registry.register(definition, value -> context=value);
  var values=new HashMap<String,Object>(schema.defaults());values.put(GroupRenameMonitorSettings.NOTICE_ENABLE.id(),true);
  registry.apply(values,3180L);
 }
 public void close(){registry.close();}
}''',
    'com/nice/mm/runtime/host/grouprename/GroupRenameLinks.kt': '''package com.nice.mm.runtime.host.grouprename
// URI dispatch itself is SDK/static checked, not modeled by this pure text check.
internal object GroupRenameLinks { fun install(feature: com.nice.mm.core.feature.FeatureContext, loader: ClassLoader) { }
 fun uri(member: String, room: String) = "fixture:$member?room=$room" }
''',
}


def main():
    with tempfile.TemporaryDirectory(prefix='nice-rename-check-') as temporary:
        out = Path(temporary)
        java = list((ROOT / 'core/src/main/java').rglob('*.java'))
        kotlin = []
        for name, text in (FIXTURES | build() | install_fixtures()).items():
            path = out / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            (java if path.suffix == '.java' else kotlin).append(path)
        subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(out), *map(str, java)], check=True, timeout=120)
        production = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/grouprename'
        kotlin += [production / name for name in ('GroupRenameResources.kt', 'GroupRenameText.kt', 'GroupRenameDirectory.kt', 'GroupRenameMonitorServices.kt')]
        kotlin.extend(sorted((ROOT / 'scripts/fixtures/grouprename').glob('*.kt')))
        compiler = ['java', '-Xmx512m', '-cp', ':'.join(map(str, LIBS.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
        cp = ':'.join(map(str, [out, LIBS / 'kotlin-stdlib-2.4.0.jar']))
        subprocess.run([*compiler, '-classpath', cp, '-d', str(out), *map(str, kotlin)], check=True, timeout=120)
        subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.host.grouprename.GroupRenameRuntimeChecksKt'], check=True, timeout=60)
    print('PASS production rename resource/text checks; Android dispatch and native host remain explicit boundaries')


if __name__ == '__main__':
    main()
