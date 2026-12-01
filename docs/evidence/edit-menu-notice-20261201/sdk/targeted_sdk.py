"""Prepare or run a targeted SDK37/API102 check for edit-menu and announcement changes.

Default execution only prints a plan and checks required artifacts. Real compiler
processes require --compile and a fresh --work directory. The repository and the
historical class directories are always read-only inputs.
"""
from __future__ import annotations

import argparse
import hashlib
import json
import os
from pathlib import Path
import shutil
import subprocess
import sys
import time

ROOT = Path('/root/Nice')
SDK = Path('/tmp/nice-friend-direct-136-final-sdk')
PREVIOUS = Path('/tmp/nice-notice-friend-final-sdk-20261201')
PREVIOUS_CLASSES = PREVIOUS / 'current'
FULL_EVIDENCE = ROOT / 'docs/evidence/friend-direct/final/sdk-final'
MAVEN = Path('/tmp/nice-homebar-sdk-deps')
ANDROID = Path('/tmp/nice-android37-sdk/android.jar')
API102 = Path('/tmp/nice-stage2/api102.jar')
STDLIB = MAVEN / 'org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.jar'
KOTLIN_SOURCES = (
    'runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingChatHeader.kt',
    'runtime/src/main/java/com/nice/mm/runtime/host/floating/HeaderVisuals.kt',
)
JAVA_SOURCES = ('runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetServices.java',)
TARGETS = set(KOTLIN_SOURCES + JAVA_SOURCES)
EXPECTED_PREVIOUS_SOURCES = TARGETS - set(JAVA_SOURCES) | {
    'runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectDialog.kt',
}
COMPILER_JARS = tuple(MAVEN / name for name in (
    'org/jetbrains/kotlin/kotlin-compiler-embeddable/2.4.20/kotlin-compiler-embeddable-2.4.20.jar',
    'org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.jar',
    'org/jetbrains/kotlin/kotlin-script-runtime/2.4.20/kotlin-script-runtime-2.4.20.jar',
    'org/jetbrains/kotlin/kotlin-daemon-embeddable/2.4.20/kotlin-daemon-embeddable-2.4.20.jar',
    'org/jetbrains/kotlin/kotlin-build-tools-api/2.4.20/kotlin-build-tools-api-2.4.20.jar',
    'org/jetbrains/kotlin/kotlin-reflect/2.4.20/kotlin-reflect-2.4.20.jar',
    'org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/kotlinx-coroutines-core-jvm-1.9.0.jar',
    'org/jetbrains/annotations/23.0.0/annotations-23.0.0.jar',
))


def load_json(path: Path):
    return json.loads(path.read_text(encoding='utf-8'))


def digest(path: Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()


def write_json(path: Path, value):
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def historical_inputs():
    """Use source proofs to avoid repeating the 880-input full production build."""
    full = load_json(FULL_EVIDENCE / 'result.json')
    if full['returncode'] != 0 or full['changed_inputs']:
        raise RuntimeError('Full SDK source proof was unsuccessful or changed during its run')
    original = load_json(FULL_EVIDENCE / 'inputs.json')
    previous = load_json(PREVIOUS / 'result.json')
    if previous['returncode'] != 0 or previous['input_drift']:
        raise RuntimeError('Previous overlay source proof was unsuccessful or changed during its run')
    if set(previous['compiled_files']) != EXPECTED_PREVIOUS_SOURCES:
        raise RuntimeError('Previous overlay source scope differs from the reviewed three-file build')
    latest = load_json(PREVIOUS / 'before.json')
    if set(original) != set(latest):
        raise RuntimeError('Full SDK and previous overlay source manifests have different keys')
    prior_changes = {name for name in original if original[name] != latest[name]}
    if prior_changes - EXPECTED_PREVIOUS_SOURCES:
        raise RuntimeError('Previous overlay changed additional dependencies: ' + repr(sorted(prior_changes)))
    return latest


def classpath(paths) -> str:
    return os.pathsep.join(map(str, paths))


def commands(work: Path):
    classes = work / 'classes'
    # Current Kotlin first, then the successful previous three-file overlay,
    # then the full 136 build. No wildcard directory can inject an old stdlib.
    kotlin_cp = (PREVIOUS_CLASSES, SDK, ANDROID, API102, STDLIB)
    kotlin = [
        'java', '-Xmx512m', '-cp', classpath(COMPILER_JARS),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
        '-jvm-target', '17', '-module-name', 'nice_edit_announcement_validation',
        '-Xfriend-paths=' + ','.join(map(str, (PREVIOUS_CLASSES, SDK))),
        '-classpath', classpath(kotlin_cp), '-d', str(classes),
        *[str(ROOT / name) for name in KOTLIN_SOURCES],
        # Java source participates as a symbol source, while javac emits its
        # bytecode in the second stage against the newly emitted Kotlin types.
        *[str(ROOT / name) for name in JAVA_SOURCES],
    ]
    java = [
        'javac', '--release', '17', '-proc:none', '-implicit:none', '-sourcepath', '',
        '-classpath', classpath((classes, *kotlin_cp)), '-d', str(classes),
        *[str(ROOT / name) for name in JAVA_SOURCES],
    ]
    return {'kotlin': kotlin, 'java': java}


def required_artifacts():
    return [
        ANDROID, API102, *COMPILER_JARS,
        SDK / 'com/nice/mm/core/feature/FeatureContext.class',
        SDK / 'com/nice/mm/runtime/host/monet/MonetServices.class',
        SDK / 'com/nice/mm/runtime/host/floating/FloatingMutationLedger.class',
        SDK / 'com/nice/mm/runtime/host/floating/FloatingHeaderTargets.class',
        PREVIOUS_CLASSES / 'com/nice/mm/runtime/host/floating/FloatingChatHeader.class',
        PREVIOUS_CLASSES / 'com/nice/mm/runtime/host/floating/FloatingChatCardVisuals.class',
        PREVIOUS_CLASSES / 'com/nice/mm/runtime/host/frienddirect/FriendDirectDialog.class',
    ]


def run(command, log: Path, timeout: int):
    start = time.monotonic()
    with log.open('w', encoding='utf-8') as stream:
        try:
            code = subprocess.run(command, cwd=ROOT, stdout=stream,
                                  stderr=subprocess.STDOUT, timeout=timeout).returncode
        except subprocess.TimeoutExpired:
            stream.write('\nSDK stage exceeded its explicit timeout.\n')
            code = 124
    return {'returncode': code, 'elapsed_seconds': round(time.monotonic() - start, 3),
            'log': str(log)}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path,
                        default=Path('/tmp/nice-edit-announcement-validation/final-sdk'))
    parser.add_argument('--compile', action='store_true',
                        help='Actually invoke K2 and javac; otherwise print plan only')
    args = parser.parse_args()
    work = args.work.resolve()
    for tool in ('java', 'javac'):
        if shutil.which(tool) is None:
            raise RuntimeError('Required executable is missing: ' + tool)
    missing = [str(path) for path in required_artifacts() if not path.is_file()]
    missing.extend(str(ROOT / name) for name in sorted(TARGETS) if not (ROOT / name).is_file())
    if missing:
        raise RuntimeError('Missing reviewed artifacts: ' + repr(missing))
    baseline = historical_inputs()
    invocation = commands(work)
    plan = {
        'mode': 'compile' if args.compile else 'plan-only',
        'android_api': 37, 'xposed_api': 102, 'kotlin_version': '2.4.20',
        'artifact_preflight': 'pass',
        'source_manifest_count': len(baseline),
        'source_manifest': str(PREVIOUS / 'before.json'),
        'full_sdk': str(SDK), 'previous_overlay': str(PREVIOUS_CLASSES),
        'compiled_kotlin_sources': list(KOTLIN_SOURCES),
        'compiled_java_sources': list(JAVA_SOURCES),
        'classpath_precedence': ['current/classes', str(PREVIOUS_CLASSES), str(SDK)],
        'commands': invocation,
        'gradle': False, 'apk': False,
        'boundary': 'Real Android SDK/API102 type compilation; ART/R8, pixels, touch and long-run performance require device acceptance',
    }
    if not args.compile:
        print(json.dumps(plan, ensure_ascii=False, indent=2))
        return 0
    if work.exists() and (not work.is_dir() or any(work.iterdir())):
        raise RuntimeError('Use a fresh empty output directory; old outputs are never overwritten')
    # This one read of the full source set pays for reuse of the expensive full
    # SDK compilation. A second read after compilation verifies the freeze.
    before = {name: digest(ROOT / name) for name in baseline}
    changed = {name for name in before if before[name] != baseline[name]}
    if changed - TARGETS:
        raise RuntimeError('Additional SDK dependencies changed: ' + repr(sorted(changed - TARGETS)))
    work.mkdir(parents=True, exist_ok=True)
    (work / 'classes').mkdir()
    write_json(work / 'plan.json', plan)
    write_json(work / 'inputs-before.json', before)
    stages = {'kotlin': run(invocation['kotlin'], work / 'kotlin.log', 240)}
    if stages['kotlin']['returncode'] == 0:
        stages['java'] = run(invocation['java'], work / 'java.log', 120)
    drift = [name for name in before if digest(ROOT / name) != before[name]]
    code = next((stage['returncode'] for stage in stages.values() if stage['returncode']), 0)
    if code == 0 and drift:
        code = 1
    result = {
        'returncode': code,
        'stages': stages,
        'compiled_files': sorted(TARGETS),
        'changed_from_reused_overlay': sorted(changed),
        'reused_source_count': len(baseline) - len(changed),
        'input_drift': drift,
        'sdk': str(SDK), 'previous_overlay': str(PREVIOUS_CLASSES),
        'android_api': 37, 'xposed_api': 102, 'kotlin_version': '2.4.20',
        'gradle': False, 'apk': False, 'boundary': plan['boundary'],
    }
    write_json(work / 'result.json', result)
    print(json.dumps(result, ensure_ascii=False, indent=2))
    if code:
        for stage in stages.values():
            if stage['returncode']:
                print(Path(stage['log']).read_text(encoding='utf-8')[-14000:])
    return code


if __name__ == '__main__':
    try:
        sys.exit(main())
    except Exception as failure:
        print(type(failure).__name__ + ': ' + str(failure), file=sys.stderr)
        sys.exit(1)
