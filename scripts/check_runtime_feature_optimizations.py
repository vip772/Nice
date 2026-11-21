"""Focused current/archived production regressions using an existing full SDK/JVM work directory.

Only the selected production Kotlin is overlaid; existing platform/host bodies remain explicit
JVM doubles. Music tests replace download/attachment decoding, not the view coordination.
No Gradle, APK, ART, device timing, raw DEX validation or CI work is performed here.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
HOST = Path('runtime/src/main/java/com/nice/mm/runtime/host')
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--work', type=Path, required=True, help='completed SDK/platform/native output')
parser.add_argument('--suite', choices=('home', 'music', 'records', 'diagnostics'), required=True)
parser.add_argument('--scenario', help='one homepage/music regression, or full for existing homepage suite')
parser.add_argument('--production-revision', help='compile these actual production files from Git')
options = parser.parse_args()
work = options.work.resolve()
libs = Path('/tmp/pl-kotlin-libs')
compiler = [libs / name for name in (
    'kotlin-compiler-embeddable-2.4.0.jar', 'kotlin-stdlib-2.4.0.jar',
    'kotlin-reflect-1.6.10.jar', 'kotlinx-coroutines-core-jvm-1.8.0.jar', 'annotations-23.0.0.jar')]
deps = [work / 'sdk', Path('/usr/lib/android-sdk/platforms/android-36/android.jar'),
        Path('/tmp/nice-stage2/api102.jar'), libs / 'kotlin-stdlib-2.4.0.jar']
for item in [*compiler, *deps[1:], work / 'platform/com/nice/mm/runtime/HomeExtensionChecks.class']:
    if not item.is_file():
        raise FileNotFoundError(item)


def run(command, **kwargs):
    subprocess.run(list(map(str, command)), cwd=ROOT, check=True, **kwargs)


with tempfile.TemporaryDirectory(prefix='nice-feature-optimization-') as temp:
    output = Path(temp)
    source_root = ROOT
    if options.production_revision:
        revision = subprocess.check_output(['git', 'rev-parse', '--verify', '--end-of-options',
                                            options.production_revision + '^{commit}'], cwd=ROOT, text=True).strip()
        source_root = output / 'production'
        selected = {
            'home': [HOST / 'home/HomeExtensionRuntime.kt'],
            'music': [HOST / 'home/HomeMusicPaintedView.kt'],
            'records': [HOST / 'snsfake/FakeRecordStore.kt'],
            'diagnostics': [HOST / 'home/HomeExtensionRuntime.kt', HOST / 'groupbar/GroupBarRuntime.kt',
                            HOST / 'groupbar/GroupBarPlatform.kt'],
        }[options.suite]
        for relative in selected:
            target = source_root / relative
            target.parent.mkdir(parents=True, exist_ok=True)
            target.write_bytes(subprocess.check_output(['git', 'show', f'{revision}:{relative}'], cwd=ROOT))
        print('Production source: actual Git ' + revision, flush=True)
    else:
        selected = {
            'home': [HOST / 'home/HomeExtensionRuntime.kt'],
            'music': [HOST / 'home/HomeMusicPaintedView.kt'],
            'records': [HOST / 'snsfake/FakeRecordStore.kt'],
            'diagnostics': [HOST / 'home/HomeExtensionRuntime.kt', HOST / 'groupbar/GroupBarRuntime.kt',
                            HOST / 'groupbar/GroupBarPlatform.kt'],
        }[options.suite]
        print('Production source: current working tree', flush=True)
    run(['java', '-Xmx512m', '-cp', ':'.join(map(str, compiler)),
         'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
         f'-Xfriend-paths={work / "sdk"}', '-classpath', ':'.join(map(str, deps)),
         '-d', output, *[source_root / relative for relative in selected]])
    if options.suite == 'diagnostics':
        classes = [output / 'com/nice/mm/runtime/host/home/HomeExtensionRuntime.class',
                   output / 'com/nice/mm/runtime/host/home/HomeExtensionRuntime$Session.class']
        if options.scenario != 'groupbar':
            for item in classes:
                assert b'android/os/SystemClock' not in item.read_bytes(), 'Discarded homepage timing still executes'
        if options.scenario != 'timing':
            bytecode = subprocess.check_output(['javap', '-c', '-p', '-classpath', str(output),
                                                'com.nice.mm.runtime.host.groupbar.GroupBarRuntime'], text=True)
            assert 'GroupBarLog.w:' not in bytecode, 'No-op warning still constructs its message'
        print('PASS compiled homepage has no discarded timing; compiled groupbar has no no-op warning call')
    else:
        classpath = ':'.join(map(str, [output, Path('/tmp/join-json-20240303.jar'), work / 'platform',
                                      work / 'tests', work / 'native', *deps]))
        fixtures = []
        if options.suite == 'home':
            fixtures = [ROOT / 'scripts/fixtures/home' / name for name in
                        ('HomeQueueRejectionChecks.java', 'HomeExtensionChecks.java')]
            suite = 'HomeExtensionChecks' if options.scenario == 'full' else 'HomeQueueRejectionChecks'
        elif options.suite == 'records':
            fixtures = [ROOT / 'scripts/fixtures/home-optimization/SnsFakeRecordChecks.java']
            suite = 'SnsFakeRecordChecks'
        else:
            generated = output / 'stubs/com/nice/mm/runtime/host/home'
            generated.mkdir(parents=True)
            downloads = generated / 'HomeDownloads.java'
            downloads.write_text('''package com.nice.mm.runtime.host.home;
public final class HomeDownloads {
 public static final HomeDownloads INSTANCE=new HomeDownloads();
 public static java.util.concurrent.CountDownLatch entered,release;
 public android.graphics.Bitmap bitmap(HomeServices owner,String url)throws Exception{
  if(entered!=null)entered.countDown();if(release!=null&&!release.await(3,java.util.concurrent.TimeUnit.SECONDS))throw new AssertionError("download not released");
  return new android.graphics.Bitmap(16,16,1);
 }
}''')
            images = generated / 'HomeImages.java'
            images.write_text('''package com.nice.mm.runtime.host.home;
public final class HomeImages {
 public static final HomeImages INSTANCE=new HomeImages();
 public static String reference="";public static final java.util.concurrent.atomic.AtomicInteger loads=new java.util.concurrent.atomic.AtomicInteger();
 public java.util.List<String> getSlots(){return java.util.List.of();}
 public java.util.Map<String,java.io.File> prepare(HomeServices owner,java.util.Map<String,? extends Object> values){return java.util.Map.of();}
 public String reference(android.content.Context context,String slot){return reference;}
 public boolean hasImage(android.content.Context context,String slot){return !reference.isEmpty();}
 public android.graphics.Bitmap load(android.content.Context context,String slot){loads.incrementAndGet();return reference.isEmpty()?null:new android.graphics.Bitmap(16,16,loads.get());}
}''')
            fixtures = [downloads, images, ROOT / 'scripts/fixtures/home-optimization/HomeMusicLoadChecks.java']
            suite = 'HomeMusicLoadChecks'
        run(['javac', '--release', '17', '-encoding', 'UTF-8', '-cp', classpath, '-d', output, *fixtures])
        arguments = [options.scenario] if options.scenario and options.scenario != 'full' else []
        run(['java', '-ea', f'-Dnice.install.source={ROOT / "scripts/check_custom_balance.py"}',
             f'-Dnice.install.files={output / "files"}', f'-Dnice.profile.files={output / "profiles"}',
             '-cp', classpath, 'com.nice.mm.runtime.' + suite, *arguments], timeout=120)
print('PASS focused production checks; retained SDK/host doubles, no ART/pixels/performance acceptance')
