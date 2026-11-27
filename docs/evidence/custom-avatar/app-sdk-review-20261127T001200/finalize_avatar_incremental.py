"""Finalize an otherwise successful retained full compile after avatar-only Kotlin drift.

Never rerun full production compilation or accept unrelated input changes. Recompile
all avatar Kotlin with the exact full-check compiler and classpath; every dependency,
other production input and non-avatar class must stay identical. Preserve old reports.
"""
from pathlib import Path
import hashlib
import json
import subprocess
import sys
from datetime import datetime

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
STAGE = HERE / 'current-locked-attempt-sdk37-cache'
REPORT = HERE / 'final-avatar-incremental'
WORK = Path('/tmp/nice-avatar-app-sdk-20261127T0023')
SDK = WORK / 'sdk'
PREFIXES = ('runtime/src/main/java/com/nice/mm/runtime/host/avatar/', 'runtime/src/main/java/com/nice/mm/runtime/features/avatar/')


def digest(path):
    value = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            value.update(block)
    return value.hexdigest()


def save(path, data):
    with path.open('x') as stream:
        json.dump(data, stream, ensure_ascii=False, indent=2)
        stream.write('\n')


def class_hashes():
    return {str(path.relative_to(SDK)): digest(path) for path in SDK.rglob('*') if path.is_file() and path.suffix in ('.class', '.kotlin_module')}


def is_avatar_class(name):
    return name.startswith(('com/nice/mm/runtime/host/avatar/', 'com/nice/mm/runtime/features/avatar/')) or name == 'META-INF/main.kotlin_module'


def main():
    REPORT.mkdir(exist_ok=False)
    full = json.loads((STAGE / 'result.json').read_text())
    assert full['kotlin_returncode'] == full['java_returncode'] == 0, full
    assert full['content_target_verified'] and full['duplicate_classes'] == 0, full
    baseline = json.loads((STAGE / 'all-inputs-before.json').read_text())
    before = {name: digest(Path(name)) for name in baseline}
    changes = [name for name in baseline if baseline[name] != before[name]]
    assert changes, 'Expected recorded avatar-only source drift; do not manufacture an incremental pass'
    changed_relative = [str(Path(name).relative_to(ROOT)) for name in changes]
    assert all(name.startswith(PREFIXES) and name.endswith('.kt') for name in changed_relative), changed_relative
    baseline_sources = set(json.loads((STAGE / 'inputs.json').read_text()))
    sources = sorted(path for prefix in PREFIXES for path in (ROOT / prefix).rglob('*.kt'))
    current_all_sources = {str(path.relative_to(ROOT)) for module in ('core', 'runtime', 'script-engine', 'app') for extension in ('*.java', '*.kt') for path in (ROOT / module / 'src/main/java').rglob(extension)}
    assert baseline_sources == current_all_sources, 'Production source set changed'
    save(REPORT / 'all-inputs-before.json', before)
    save(REPORT / 'incremental-driver-input.json', {str(Path(__file__).resolve()): digest(Path(__file__).resolve())})
    commands = json.loads((STAGE / 'commands.json').read_text())
    full_command = next(row['argv'] for row in commands if 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler' in row['argv'])
    source_start = full_command.index('-d') + 2
    command = full_command[:source_start] + ['-Xfriend-paths=' + str(SDK)] + list(map(str, sources))
    old_classes = class_hashes()
    save(REPORT / 'compiled-classes-before.json', old_classes)
    save(REPORT / 'command.json', {'command': command, 'sources': [str(path.relative_to(ROOT)) for path in sources], 'changedFullCompileInputs': changed_relative, 'start': datetime.now().astimezone().isoformat()})
    with (REPORT / 'compiler.log').open('x') as log:
        result = subprocess.run(command, cwd=ROOT, stdout=log, stderr=subprocess.STDOUT)
        log.write('\nEXIT_CODE ' + str(result.returncode) + '\n')
    with (REPORT / 'compiler.rc').open('x') as stream:
        stream.write(str(result.returncode) + '\n')
    after = {name: digest(Path(name)) for name in baseline}
    save(REPORT / 'all-inputs-after.json', after)
    now_classes = class_hashes()
    save(REPORT / 'compiled-classes-after.json', now_classes)
    class_changes = sorted(name for name in set(old_classes) | set(now_classes) if old_classes.get(name) != now_classes.get(name))
    assert not any(not is_avatar_class(name) for name in class_changes), 'Non-avatar compiled output changed'
    assert result.returncode == 0, 'Avatar Kotlin recompile failed; see retained compiler log'
    assert before == after, 'Inputs changed during final avatar compile'
    assert {str(path.relative_to(ROOT)) for module in ('core', 'runtime', 'script-engine', 'app') for extension in ('*.java', '*.kt') for path in (ROOT / module / 'src/main/java').rglob(extension)} == baseline_sources, 'Source set changed during compile'
    # Exact runtime-only source manifest shape required by --reuse-sdk.
    reuse = {relative: after[str(ROOT / relative)] for relative in sorted(baseline_sources) if relative.startswith(('core/', 'runtime/', 'script-engine/'))}
    manifest = WORK / 'sdk-inputs.json'
    assert not manifest.exists(), 'Refuse overwriting an existing accepted SDK manifest'
    save(manifest, reuse)
    receipt = {'fullKotlinExitCode': full['kotlin_returncode'], 'fullJavacExitCode': full['java_returncode'], 'incrementalKotlinExitCode': result.returncode, 'originalFullCompileDrift': changed_relative, 'allOtherFullInputsUnchanged': True, 'incrementalInputsUnchanged': before == after, 'fullProductionSourceCount': len(baseline_sources), 'runtimeReuseInputCount': len(reuse), 'allInputCount': len(after), 'avatarSourcesRecompiled': len(sources), 'compiledOutputChanges': class_changes, 'nonAvatarCompiledOutputUnchanged': True, 'work': str(WORK), 'sdk': str(SDK), 'sdkInputs': str(manifest), 'sdkInputsSha256': digest(manifest), 'finalManifestSha256': digest(REPORT / 'all-inputs-after.json'), 'fullCompileReport': str(STAGE), 'exactFullCommands': str(STAGE / 'commands.json'), 'dependencyLock': str(STAGE / 'dependencies.json'), 'end': datetime.now().astimezone().isoformat(), 'validForCurrentWorkingTree': True, 'boundary': 'Real source-level SDK/API102/Compose and javac plus precise avatar Kotlin refresh; no Gradle/APK/R8/ART/UI/native notification delivery or performance acceptance'}
    save(REPORT / 'result.json', receipt)
    print(json.dumps(receipt, ensure_ascii=False, indent=2), flush=True)


if __name__ == '__main__':
    main()
