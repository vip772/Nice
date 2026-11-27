"""Verify the frozen remote-integrated working tree with offline SDK/Compose tooling.

Only the original checker's network resolver is replaced by its verified dependency
lock after checking the current dependency declarations. All AAR, duplicate-class,
full K2/Compose, javac and actual renderer bytecode guards remain unchanged.
Run the current Compose mount checker once only after the full compiler succeeds.
No Gradle, APK, CI or phone operations; no production/other checker writes.
"""
from pathlib import Path
from datetime import datetime
import hashlib
import importlib.util
import json
import os
import re
import subprocess
import sys
import traceback

ROOT = Path(__file__).resolve().parents[5]
HERE = Path(__file__).resolve().parent
WORK = Path('/tmp/nice-avatar-integrated-20261127')
SDK = WORK / 'sdk'
COMPILE_REPORT = HERE / 'compile'
MOUNT_WORK = WORK / 'compose-mount'
CACHE = Path('/tmp/nice-homebar-sdk-deps')
LOCK = ROOT / 'docs/evidence/floating-extension/homebar-stack-settings-20261126/compile-dependencies.json'
BASE = 'e4a3504b7043e61e09866227302656d56c9cab72'
ANDROID = Path('/tmp/nice-android37-sdk/android.jar')
API = Path('/tmp/nice-stage2/api102.jar')
MODULES = ('core', 'runtime', 'script-engine', 'app')
METADATA = tuple(ROOT / path for path in (
    'build.gradle.kts', 'settings.gradle.kts', 'app/build.gradle.kts',
    'core/build.gradle.kts', 'runtime/build.gradle.kts',
    'script-engine/build.gradle.kts', 'gradle.properties',
    'app/src/main/AndroidManifest.xml'))
sys.path.insert(0, str(ROOT / 'scripts'))


def now():
    return datetime.now().astimezone().isoformat()


def checksum(path):
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def save(path, data):
    with path.open('x') as stream:
        json.dump(data, stream, ensure_ascii=False, indent=2)
        stream.write('\n')


def production_sources():
    return sorted(path for module in MODULES for suffix in ('*.java', '*.kt')
                  for path in (ROOT / module / 'src/main/java').rglob(suffix))


def script_sources():
    # Record all validation scripts/fixtures, not only their top-level entrypoints.
    return sorted(path for path in (ROOT / 'scripts').rglob('*')
                  if path.is_file() and '__pycache__' not in path.parts
                  and path.suffix not in ('.pyc', '.pyo'))


def snapshot(paths):
    return {str(path): checksum(path) for path in sorted(set(paths))}


def invoke_checker():
    spec = importlib.util.spec_from_file_location('integrated_homebar_ui', ROOT / 'scripts/check_home_bar_ui.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    assert module.ROOT.resolve() == ROOT.resolve()
    module.resolve = lambda: (files, rows)
    os.environ['NICE_ANDROID37_JAR'] = str(ANDROID)
    sys.argv = ['check_home_bar_ui.py', '--report-dir', str(COMPILE_REPORT), '--classes-dir', str(SDK)]
    try:
        module.main()
        return 0
    except SystemExit as error:
        return error.code if isinstance(error.code, int) else 1
    except Exception:
        traceback.print_exc()
        return 1


if __name__ == '__main__':
    assert ROOT == Path('/root/workspace/Nice'), ROOT
    assert not WORK.exists(), 'Refuse old compiler output: ' + str(WORK)
    assert not COMPILE_REPORT.exists(), 'Refuse overwriting compile evidence'
    assert not (HERE / 'execution.json').exists(), 'This is a one-shot verification receipt'
    WORK.mkdir()
    COMPILE_REPORT.mkdir()
    journal = (HERE / 'commands.jsonl').open('x', buffering=1)
    commands = []

    def audit(event, args):
        if event == 'subprocess.Popen':
            item = {'time': now(), 'executable': str(args[0]),
                    'argv': list(map(str, args[1])), 'cwd': str(args[2]) if args[2] else None}
            commands.append(item)
            journal.write(json.dumps(item, ensure_ascii=False) + '\n')
            journal.flush()
            os.fsync(journal.fileno())

    sys.addaudithook(audit)
    # The successful lock is applicable only while all dependency declarations are
    # identical. VersionName/Code are deliberately regenerated from this worktree.
    normalized = lambda data: re.sub(rb'version(Name|Code)\s*=\s*[^\r\n]+', rb'version\1=VERSION', data)
    metadata_match = {}
    for path in METADATA[:-1]:
        previous = subprocess.check_output(['git', 'show', BASE + ':' + str(path.relative_to(ROOT))], cwd=ROOT)
        metadata_match[str(path.relative_to(ROOT))] = normalized(previous) == normalized(path.read_bytes())
    assert all(metadata_match.values()), metadata_match
    rows = json.loads(LOCK.read_text())
    for row in rows:
        path = CACHE / row['path']
        assert path.is_file() and checksum(path) == row['sha256'], path
    files = [CACHE / row['path'] for row in rows if Path(row['path']).suffix in ('.jar', '.aar')]
    assert ANDROID.is_file() and API.is_file()
    sources = production_sources()
    scripts = script_sources()
    historical_runners = [ROOT / 'docs/evidence/custom-avatar/app-sdk-review-20261127T001200' / name
                          for name in ('foreground_compile_20261127T0925.py', 'compile_current_locked.py')]
    inputs = [*sources, *scripts, *METADATA, LOCK, *[CACHE / row['path'] for row in rows],
              ANDROID, API, Path(__file__).resolve(), *historical_runners]
    before = snapshot(inputs)
    save(HERE / 'all-inputs-before.json', before)
    source_before = {str(path.relative_to(ROOT)): before[str(path)] for path in sources}
    script_before = {str(path.relative_to(ROOT)): before[str(path)] for path in scripts}
    save(HERE / 'production-inputs-before.json', source_before)
    save(HERE / 'script-inputs-before.json', script_before)
    save(HERE / 'execution.json', {
        'start': now(), 'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(),
        'branch': subprocess.check_output(['git', 'branch', '--show-current'], cwd=ROOT, text=True).strip(),
        'productionCount': len(sources), 'scriptFixtureCount': len(scripts),
        'dependencyArtifactCount': len(files), 'dependencyLockRowCount': len(rows),
        'versionName': re.search(r'versionName\s*=\s*"([^"]+)"', (ROOT / 'app/build.gradle.kts').read_text()).group(1),
        'versionCode': int(re.search(r'versionCode\s*=\s*(\d+)', (ROOT / 'app/build.gradle.kts').read_text()).group(1)),
        'classes': str(SDK), 'androidJar': str(ANDROID), 'api102': str(API),
        'offlineDependencyLock': str(LOCK), 'metadataBaseline': BASE,
        'metadataEqualExceptAppVersion': metadata_match,
        'scope': 'Current full K2/Compose + javac + all original guards, then real Compose JVM mount; no Gradle/APK/device/CI'})
    print('INTEGRATED SDK START', now(), len(sources), 'production inputs', flush=True)
    compile_rc = invoke_checker()
    (HERE / 'compile.rc').write_text(str(compile_rc) + '\n')
    print('INTEGRATED SDK END', now(), 'EXIT', compile_rc, flush=True)
    after_compile = snapshot(inputs)
    save(HERE / 'all-inputs-after-compile.json', after_compile)
    set_changes = sorted(set(production_sources()) ^ set(sources))
    script_set_changes = sorted(set(script_sources()) ^ set(scripts))
    changed_compile = [name for name in before if before[name] != after_compile.get(name)]
    compile_valid = compile_rc == 0 and not changed_compile and not set_changes and not script_set_changes
    save(HERE / 'compile-verification.json', {
        'exitCode': compile_rc, 'allInputCount': len(before), 'changedInputs': changed_compile,
        'productionSetChanges': list(map(str, set_changes)), 'scriptSetChanges': list(map(str, script_set_changes)),
        'validForCurrentWorkingTree': compile_valid,
        'beforeSha256': checksum(HERE / 'all-inputs-before.json'),
        'afterSha256': checksum(HERE / 'all-inputs-after-compile.json')})
    mount_rc = None
    if compile_valid:
        reuse = {name: value for name, value in source_before.items()
                 if Path(name).parts[0] in ('core', 'runtime', 'script-engine')}
        save(WORK / 'sdk-inputs.json', reuse)
        save(HERE / 'reuse.json', {'work': str(WORK), 'sdk': str(SDK), 'manifest': str(WORK / 'sdk-inputs.json'),
             'manifestSha256': checksum(WORK / 'sdk-inputs.json'), 'productionInputCount': len(reuse),
             'compileInputs': str(COMPILE_REPORT / 'inputs.json'), 'depsLock': str(COMPILE_REPORT / 'dependencies.json'),
             'note': 'Manifest generated only from this successful, unchanged current production compile; no historical SDK manifest used.'})
        mount_command = ['python3', str(ROOT / 'scripts/check_home_bar_compose_mount.py'),
                         '--sdk', str(SDK), '--production-inputs', str(COMPILE_REPORT / 'inputs.json'),
                         '--deps-lock', str(COMPILE_REPORT / 'dependencies.json'), '--work', str(MOUNT_WORK)]
        print('COMPOSE MOUNT START', now(), flush=True)
        with (HERE / 'compose-mount.log').open('x') as output:
            mount_rc = subprocess.run(mount_command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT).returncode
        (HERE / 'compose-mount.rc').write_text(str(mount_rc) + '\n')
        print('COMPOSE MOUNT END', now(), 'EXIT', mount_rc, flush=True)
        # Copy exact checker-native receipts into the repository; retained classes
        # and generated platform doubles stay in /tmp beside the compiler output.
        for name in ('inputs-before.json', 'inputs-after.json', 'result.json', 'verification.log'):
            path = MOUNT_WORK / name
            if path.is_file():
                (HERE / ('compose-mount-' + name)).write_bytes(path.read_bytes())
    after = snapshot(inputs)
    save(HERE / 'all-inputs-after.json', after)
    current_sources = snapshot(production_sources())
    current_scripts = snapshot(script_sources())
    final_set_changes = sorted(set(current_sources) ^ {str(path) for path in sources})
    final_script_set_changes = sorted(set(current_scripts) ^ {str(path) for path in scripts})
    changed = [name for name in before if before[name] != after.get(name)]
    save(HERE / 'commands.json', commands)
    save(HERE / 'class-output-sha256.json', {str(path.relative_to(SDK)): checksum(path) for path in sorted(SDK.rglob('*.class'))})
    final_rc = compile_rc or (mount_rc if mount_rc is not None else 3) or (3 if changed or final_set_changes or final_script_set_changes else 0)
    save(HERE / 'verification.json', {
        'end': now(), 'compileExitCode': compile_rc, 'composeMountExitCode': mount_rc,
        'allInputCount': len(before), 'productionCount': len(sources), 'scriptFixtureCount': len(scripts),
        'changedInputs': changed, 'productionSetChanges': final_set_changes,
        'scriptSetChanges': final_script_set_changes, 'validForCurrentWorkingTree': final_rc == 0,
        'classCount': len(list(SDK.rglob('*.class'))),
        'beforeSha256': checksum(HERE / 'all-inputs-before.json'),
        'afterSha256': checksum(HERE / 'all-inputs-after.json'), 'exitCode': final_rc,
        'boundary': 'Source type/bytecode and real Compose/coroutines JVM checks with Android platform doubles; not AGP/Lint/R8, ART, actual pixels/touch/notifications or device performance.'})
    journal.close()
    print('ALL CHECKS END', now(), 'EXIT', final_rc, 'source/dep/script drift', changed, flush=True)
    raise SystemExit(final_rc)
