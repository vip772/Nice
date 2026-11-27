"""Frozen current-tree checks; offline locked SDK/Compose, no Gradle/APK/phone/CI."""
from pathlib import Path
from datetime import datetime
import hashlib
import importlib.util
import json
import os
import re
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent
WORK = Path('/tmp/nice-avatar-menu-final-20261127')
SDK = WORK / 'sdk'
BASE = '9430470f9de4a3c8a4ae6a79c9ad7ff95263e08d'
LOCK = ROOT / 'docs/evidence/floating-extension/homebar-stack-settings-20261126/compile-dependencies.json'
CACHE = Path('/tmp/nice-homebar-sdk-deps')
MODULES = ('core', 'runtime', 'script-engine', 'app')
METADATA = tuple(ROOT / name for name in ('build.gradle.kts', 'settings.gradle.kts', 'app/build.gradle.kts',
    'core/build.gradle.kts', 'runtime/build.gradle.kts', 'script-engine/build.gradle.kts', 'gradle.properties',
    'app/src/main/AndroidManifest.xml'))
sys.path.insert(0, str(ROOT / 'scripts'))


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def inputs():
    return sorted(set([p for module in MODULES for p in (ROOT / module / 'src').rglob('*')
                       if p.is_file() and p.suffix in ('.java', '.kt', '.xml')] +
                      [p for p in (ROOT / 'scripts').rglob('*') if p.is_file() and '__pycache__' not in p.parts] +
                      list(METADATA) + [Path(__file__).resolve(), LOCK]))


def snapshot(paths):
    return {str(p.relative_to(ROOT)): digest(p) for p in paths}


def save(name, value):
    with (HERE / name).open('x') as stream:
        json.dump(value, stream, ensure_ascii=False, indent=2)
        stream.write('\n')


assert ROOT == Path('/root/workspace/Nice')
assert not WORK.exists() and not (HERE / 'final-results.json').exists(), 'Refuse overwriting verification evidence'
WORK.mkdir()
normalize = lambda data: re.sub(rb'version(Name|Code)\s*=\s*[^\r\n]+', rb'version\1=VERSION', data)
for path in METADATA[:-1]:
    previous = subprocess.check_output(['git', 'show', BASE + ':' + str(path.relative_to(ROOT))], cwd=ROOT)
    assert normalize(previous) == normalize(path.read_bytes()), path
rows = json.loads(LOCK.read_text())
for row in rows:
    path = CACHE / row['path']
    assert path.is_file() and digest(path) == row['sha256'], path
files = [CACHE / row['path'] for row in rows if Path(row['path']).suffix in ('.jar', '.aar')]
dependency_paths = [CACHE / row['path'] for row in rows] + [Path('/tmp/nice-android37-sdk/android.jar'),
    Path('/tmp/nice-stage2/api102.jar')]
dependency_hashes = {str(path): digest(path) for path in dependency_paths}
sources = inputs()
before = snapshot(sources)
save('final-inputs-before.json', before)
results = []


def run(name, command):
    print('START', name, datetime.now().astimezone().isoformat(), flush=True)
    with (HERE / (name + '.log')).open('x') as log:
        result = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
    entry = {'name': name, 'argv': command, 'exitCode': result.returncode}
    results.append(entry)
    print('END', name, result.returncode, flush=True)
    return result.returncode


run('project', ['python3', 'scripts/check_project.py'])
run('restore', ['python3', 'scripts/check_payment_restore_runtime.py'])
spec = importlib.util.spec_from_file_location('avatar_menu_sdk', ROOT / 'scripts/check_home_bar_ui.py')
checker = importlib.util.module_from_spec(spec)
spec.loader.exec_module(checker)
checker.resolve = lambda: (files, rows)  # Exact same dependency declarations + SHA256-verified offline lock.
os.environ['NICE_ANDROID37_JAR'] = '/tmp/nice-android37-sdk/android.jar'
sys.argv = ['check_home_bar_ui.py', '--report-dir', str(HERE / 'sdk'), '--classes-dir', str(SDK)]
print('START full SDK/Compose', datetime.now().astimezone().isoformat(), flush=True)
try:
    checker.main()
    compile_rc = 0
except SystemExit as error:
    compile_rc = error.code if isinstance(error.code, int) else 1
results.append({'name': 'sdk', 'entrypoint': 'scripts/check_home_bar_ui.py', 'exitCode': compile_rc,
                'resolver': 'unchanged dependency declarations and SHA256-verified offline dependency lock'})
print('END full SDK/Compose', compile_rc, flush=True)
if compile_rc == 0:
    compiled = json.loads((HERE / 'sdk/inputs.json').read_text())
    manifest = {name: checksum for name, checksum in compiled.items() if Path(name).parts[0] != 'app'}
    (WORK / 'sdk-inputs.json').write_text(json.dumps(manifest, indent=2) + '\n')
    run('avatar', ['python3', 'scripts/check_custom_avatar.py', '--reuse-sdk', str(WORK)])
    java = WORK / 'BudgetReport.java'
    java.write_text('''import com.nice.mm.core.feature.*;public class BudgetReport{public static void main(String[] args){
      var p=new FeatureResourcePlan(FeatureDefinitions.all());System.out.println("features="+p.features());
      for(var component:FeatureBudget.class.getRecordComponents())try{
        long total=0;for(var d:FeatureDefinitions.all())total+=((Number)component.getAccessor().invoke(d.budget())).longValue();
        System.out.println(component.getName()+"="+total);
      }catch(Exception e){throw new RuntimeException(e);}
      System.out.println("avatar="+p.budget("custom_friend_avatar"));
      System.out.println("cacheLimit="+FeatureResourcePlan.MAX_CACHE_BYTES);
    }}''')
    run('budget-compile', ['javac', '--release', '17', '-cp', str(SDK), '-d', str(WORK), str(java)])
    run('budget', ['java', '-cp', str(WORK) + ':' + str(SDK), 'BudgetReport'])
run('diff-check', ['git', 'diff', '--check'])
after = snapshot(inputs())
save('final-inputs-after.json', after)
changed = sorted(name for name in set(before) | set(after) if before.get(name) != after.get(name))
deps_after = {str(path): digest(path) for path in dependency_paths}
exit_code = int(bool(changed or deps_after != dependency_hashes or any(row['exitCode'] for row in results)))
save('final-results.json', {'baseline': BASE, 'results': results, 'inputCount': len(before),
    'changedInputs': changed, 'dependencies': dependency_hashes, 'dependenciesUnchanged': deps_after == dependency_hashes,
    'finishedAt': datetime.now().astimezone().isoformat(), 'exitCode': exit_code,
    'boundary': 'Actual production code and real SDK/API102/Compose compilation; runtime Android/contact/native Hook transports are explicit JVM doubles; no AGP/R8, ART, pixels, notification delivery or device performance acceptance'})
print('FINAL', exit_code, 'inputs', len(before), 'drift', changed, flush=True)
raise SystemExit(exit_code)
