"""Run actual Compose 1.12.1 parent resolution and the owned production Recomposer on JVM.

Only Android view/platform bodies are substituted. No Gradle, APK, native rendering or ART.
Requires an unchanged dependency SDK/cache; affected engine sources are freshly compiled.
"""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import subprocess
import zipfile

ROOT = Path(__file__).resolve().parents[1]
FIXTURES = ROOT / 'scripts/fixtures/home_bar_compose_mount'
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk', type=Path, required=True, help='Fresh completed production SDK/classes from check_home_bar_ui.py')
parser.add_argument('--production-inputs', type=Path, required=True, help='Matching compile/inputs.json receipt')
parser.add_argument('--deps-lock', type=Path, default=Path('/tmp/nice-build-minsdk-final-20261126/compile/dependencies.json'))
parser.add_argument('--work', type=Path, required=True)
args = parser.parse_args()
args.work.mkdir(parents=True, exist_ok=False)
current = args.work / 'current'
platform = args.work / 'platform'
tests = args.work / 'tests'
for path in (current, platform, tests): path.mkdir()
inputs = [Path(__file__), *FIXTURES.glob('*.py'), *FIXTURES.glob('*.java'), *FIXTURES.glob('*.kt'),
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/HomeBarCompositionEngine.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/ComposeHomeBar.kt',
          ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarUi.java',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/RenderResources.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/HomeBarHostView.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/HomeBarVisibility.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/HomeBarDrawGuard.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/FloatingBottomBar.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/animation/DampedDragAnimation.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/animation/DragTargetUpdates.kt',
          ROOT / 'app/src/main/java/com/nice/mm/host/homebar/animation/InteractiveHighlight.kt']
production_inputs = json.loads(args.production_inputs.read_text())
for source in inputs:
    if source.is_relative_to(ROOT / 'app/src') or source.is_relative_to(ROOT / 'runtime/src'):
        assert production_inputs.get(str(source.relative_to(ROOT))) == hashlib.sha256(source.read_bytes()).hexdigest(), source
assert (args.sdk / 'com/nice/mm/host/homebar/ComposeHomeBar.class').is_file(), 'Missing compiled production renderer'

def fingerprint():
    return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest() for path in sorted(inputs)}

before = fingerprint()
(args.work / 'inputs-before.json').write_text(json.dumps(before, indent=2) + '\n')
lock = json.loads(args.deps_lock.read_text())
files = []
dependencies = []
for row in lock:
    path = Path('/tmp/nice-homebar-sdk-deps') / row['path']
    assert hashlib.sha256(path.read_bytes()).hexdigest() == row['sha256'], path
    if path.suffix not in ('.jar', '.aar'): continue
    files.append(path)
    if path.suffix == '.aar':
        jar = args.sdk / (path.name + '.jar')
        with zipfile.ZipFile(path) as archive:
            if 'classes.jar' not in archive.namelist(): continue
            assert hashlib.sha256(jar.read_bytes()).digest() == hashlib.sha256(archive.read('classes.jar')).digest(), jar
        dependencies.append(jar)
    else:
        dependencies.append(path)
compiler = [path for path in files if path.suffix == '.jar' and any(name in path.name for name in
    ('kotlin-compiler-embeddable-', 'kotlin-stdlib-', 'kotlin-reflect-', 'kotlin-script-runtime-',
     'kotlin-daemon-embeddable-', 'kotlinx-coroutines-core-jvm-', 'annotations-'))]
compose_plugin = next(path for path in files if path.name.startswith('kotlin-compose-compiler-plugin-embeddable-'))
# Compiler/daemon/build-tool artifacts are never part of the runtime under test.
runtime_deps = [path for path in dependencies if not any(name in path.name for name in
    ('kotlin-compiler-', 'kotlin-compose-compiler-plugin-', 'kotlin-daemon-', 'kotlin-build-tools-api-'))]
android = Path('/tmp/nice-android37-sdk/android.jar')
classpath = ':'.join(map(str, [platform, tests, current, args.sdk, *runtime_deps, android]))
production_classpath = ':'.join(map(str, [current, args.sdk, *runtime_deps, android, platform, tests]))
spec = importlib.util.spec_from_file_location('compose_mount_platform', FIXTURES / 'platform.py')
module = importlib.util.module_from_spec(spec)
spec.loader.exec_module(module)
sources = []
for name, content in module.SOURCES.items():
    path = platform / 'sources' / name
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(content)
    sources.append(path)
receipts = []
with (args.work / 'verification.log').open('w') as log:
    def run(command):
        result = subprocess.run(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
        log.write('COMMAND: ' + ' '.join(map(str, command)) + '\n' + result.stdout + '\nexit: ' + str(result.returncode) + '\n')
        log.flush()
        print(result.stdout, end='', flush=True)
        receipts.append({'command': list(map(str, command)), 'returncode': result.returncode})
        if result.returncode: raise SystemExit(result.returncode)
    run(['javac', '--release', '17', '-cp', classpath, '-d', str(platform), *map(str, sources)])
    run(['javac', '--release', '17', '-cp', classpath, '-d', str(tests), str(FIXTURES / 'ParentContextChecks.java')])
    run(['java', '-Xmx512m', '-cp', ':'.join(map(str, compiler)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
         '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xplugin=' + str(compose_plugin),
         '-Xfriend-paths=' + str(args.sdk), '-classpath', production_classpath, '-d', str(current),
         str(ROOT / 'app/src/main/java/com/nice/mm/host/homebar/ComposeHomeBar.kt'),
         str(ROOT / 'app/src/main/java/com/nice/mm/host/homebar/HomeBarCompositionEngine.kt'),
         str(FIXTURES / 'CompositionEngineChecks.kt'), str(FIXTURES / 'RendererCleanupChecks.java')])
    # Production compilation above uses real SDK; only test code targets platform doubles.
    run(['java', '-Xmx512m', '-cp', ':'.join(map(str, compiler)), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
         '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-Xfriend-paths=' + str(args.sdk),
         '-classpath', classpath, '-d', str(tests), str(FIXTURES / 'NativeHostDrawChecks.kt')])
    run(['javac', '--release', '17', '-cp', classpath, '-d', str(tests),
         str(FIXTURES / 'RendererCleanupChecks.java'), str(FIXTURES / 'HomeBarVisibilityChecks.java')])
    run(['java', '-ea', '-cp', classpath, 'com.nice.mm.host.homebar.HomeBarVisibilityChecks'])
    run(['java', '-ea', '-cp', classpath, 'com.nice.mm.host.homebar.CompositionEngineChecksKt'])
    run(['java', '-ea', '-cp', classpath, 'com.nice.mm.host.homebar.NativeHostDrawChecksKt'])
after = fingerprint()
(args.work / 'inputs-after.json').write_text(json.dumps(after, indent=2) + '\n')
assert before == after, 'Affected sources changed during check'
(args.work / 'result.json').write_text(json.dumps({'commands': receipts, 'input_count': len(before),
    'changed_inputs': [], 'dependency_count_including_bom': len(lock), 'gradle': False, 'apk': False,
    'art': False, 'pixels': False, 'scope': 'Original Compose AAR parent resolver + production engine with real Recomposer/coroutines; Android platform doubles'}, indent=2) + '\n')
print('PASS real Compose host-mount/owned-engine checks; no Gradle, ART or native rendering claim', flush=True)
