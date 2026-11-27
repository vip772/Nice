"""Fresh complete SDK/API102/Compose + javac using verified existing Maven artifacts.

Reuse the repository's unchanged real compiler, duplicate-class, Android AAR and
compiled content-target guards; only substitute its network resolver with a verified
lock whose dependency declarations match. Preserve the obsolete-checker failure.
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

ROOT = Path(__file__).resolve().parents[4]
HERE = Path(__file__).resolve().parent
REPORT = HERE / 'current-locked-attempt-sdk37-cache'
WORK = Path('/tmp/nice-avatar-app-sdk-20261127T0023')
SDK = WORK / 'sdk'
CACHE = Path('/tmp/nice-homebar-sdk-deps')
LOCK = ROOT / 'docs/evidence/floating-extension/homebar-stack-settings-20261126/compile-dependencies.json'
BASE = 'e4a3504b7043e61e09866227302656d56c9cab72'
sys.path.insert(0, str(ROOT / 'scripts'))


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


def snapshot(paths):
    return {str(path): checksum(path) for path in sorted(set(paths))}


def main():
    REPORT.mkdir(exist_ok=False)
    WORK.mkdir(exist_ok=False)
    metadata = [ROOT / name for name in ['build.gradle.kts', 'settings.gradle.kts', 'app/build.gradle.kts', 'core/build.gradle.kts', 'runtime/build.gradle.kts', 'script-engine/build.gradle.kts', 'gradle.properties']]
    normalize = lambda data: re.sub(rb'version(Name|Code)\s*=\s*[^\r\n]+', rb'version\1=VERSION', data)
    for path in metadata:
        old = subprocess.check_output(['git', 'show', BASE + ':' + str(path.relative_to(ROOT))], cwd=ROOT)
        assert normalize(old) == normalize(path.read_bytes()), str(path)
    rows = json.loads(LOCK.read_text())
    for row in rows:
        path = CACHE / row['path']
        assert path.is_file() and checksum(path) == row['sha256'], str(path)
    files = [CACHE / row['path'] for row in rows if not row['path'].endswith('.pom')]
    real_sdk = Path('/tmp/nice-android37-sdk/android.jar')
    api = Path('/tmp/nice-stage2/api102.jar')
    assert real_sdk.is_file() and api.is_file()
    sources = []
    for module in ('core', 'runtime', 'script-engine', 'app'):
        for extension in ('*.java', '*.kt'):
            sources.extend(sorted((ROOT / module / 'src/main/java').rglob(extension)))
    scripts = [ROOT / 'scripts/check_home_bar_ui.py', ROOT / 'scripts/android_dependency_metadata.py', ROOT / 'scripts/check_home_bar_content.py', Path(__file__).resolve()]
    inputs = [*sources, *metadata, *scripts, LOCK, *[CACHE / row['path'] for row in rows], real_sdk, api, ROOT / 'app/src/main/AndroidManifest.xml']
    before = snapshot(inputs)
    save(REPORT / 'all-inputs-before.json', before)
    save(REPORT / 'execution.json', {'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(), 'time': datetime.now().astimezone().isoformat(), 'sourceCount': len(sources), 'dependencyCount': len(files), 'sdk': str(real_sdk), 'api102': str(api), 'classes': str(SDK), 'scope': 'Original check_home_bar_ui.main with verified offline resolver; complete K2/Compose and all production javac; original Android metadata, duplicate-class and actual compiled renderer guards retained; no Gradle/APK/device'})
    commands = []
    def audit(event, args):
        if event == 'subprocess.Popen':
            commands.append({'executable': str(args[0]), 'argv': list(map(str, args[1])), 'cwd': str(args[2]) if args[2] else None})
    sys.addaudithook(audit)
    spec = importlib.util.spec_from_file_location('avatar_current_homebar_ui', ROOT / 'scripts/check_home_bar_ui.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    assert module.ROOT.resolve() == ROOT.resolve()
    module.resolve = lambda: (files, rows)
    os.environ['NICE_ANDROID37_JAR'] = str(real_sdk)
    sys.argv = ['check_home_bar_ui.py', '--report-dir', str(REPORT), '--classes-dir', str(SDK)]
    code = 0
    try:
        module.main()
    except SystemExit as error:
        code = error.code if isinstance(error.code, int) else 1
        print('CHECKER SYSTEM EXIT', error.code, flush=True)
    except Exception:
        code = 1
        import traceback
        traceback.print_exc()
    after = snapshot(inputs)
    save(REPORT / 'all-inputs-after.json', after)
    changed = [name for name in before if before[name] != after.get(name)]
    current_sources = {str(path): checksum(path) for module_name in ('core', 'runtime', 'script-engine', 'app') for extension in ('*.java', '*.kt') for path in sorted((ROOT / module_name / 'src/main/java').rglob(extension))}
    before_sources = {str(path): before[str(path)] for path in sources}
    source_set_changed = sorted(set(current_sources) ^ set(before_sources))
    save(REPORT / 'commands.json', commands)
    save(REPORT / 'verification.json', {'checkerExitCode': code, 'allInputCount': len(before), 'changedInputs': changed, 'sourceSetChanges': source_set_changed, 'allInputsUnchanged': not changed and not source_set_changed, 'validForCurrentWorkingTree': code == 0 and not changed and not source_set_changed, 'beforeManifestSha256': checksum(REPORT / 'all-inputs-before.json'), 'afterManifestSha256': checksum(REPORT / 'all-inputs-after.json')})
    if code == 0 and not changed and not source_set_changed:
        # Exact manifest shape expected by check_custom_avatar.py --reuse-sdk.
        reuse = {str(path.relative_to(ROOT)): before[str(path)] for path in sources if path.relative_to(ROOT).parts[0] in ('core', 'runtime', 'script-engine')}
        save(WORK / 'sdk-inputs.json', reuse)
        save(REPORT / 'reuse.json', {'work': str(WORK), 'sdk': str(SDK), 'manifest': str(WORK / 'sdk-inputs.json'), 'manifestSha256': checksum(WORK / 'sdk-inputs.json'), 'productionInputCount': len(reuse), 'dependencyLock': str(REPORT / 'dependencies.json'), 'actualCompilerAndJavacCommands': str(REPORT / 'commands.json'), 'newDependencies': [str(path) for path in files], 'sdkJar': str(real_sdk), 'api102Jar': str(api), 'note': 'Avatar reuse checker supplies its own fixture-time dependencies; compilation was against the locked graph recorded here, not the older android36 classpath.'})
    print(json.dumps({'exitCode': code, 'changedInputs': changed, 'sourceSetChanges': source_set_changed, 'report': str(REPORT), 'classes': str(SDK)}, ensure_ascii=False, indent=2), flush=True)
    return code or (3 if changed or source_set_changed else 0)


if __name__ == '__main__':
    sys.exit(main())
