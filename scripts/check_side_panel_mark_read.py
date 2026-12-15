"""Targeted real side-panel Kotlin SDK compilation + old production negative control; no Gradle/APK."""
from pathlib import Path
import argparse
import hashlib
import importlib.util
import json
import subprocess
import uuid

ROOT = Path(__file__).resolve().parents[1]
SIDE = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/sidepanel'
FIXTURE = ROOT / 'scripts/fixtures/side-panel-mark-read'
CHANGED = [SIDE / name for name in ('PanelMarkRead.kt', 'PanelServices.kt', 'HomeSidePanelPageLauncher.kt')]


def body(text, signature):
    start = text.index(signature)
    opening = text.index('{', start)
    depth = 1
    end = opening + 1
    while depth:
        depth += (text[end] == '{') - (text[end] == '}')
        end += 1
    return text[start:end]


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('--sdk', type=Path, required=True)
    p.add_argument('--sdk-inputs', type=Path, required=True)
    p.add_argument('--work', type=Path, required=True)
    p.add_argument('--old-ref', default='8dc1f368a8f4fc7896da162e46fd59a9a7df79e1')
    a = p.parse_args()
    run = a.work / ('run-' + uuid.uuid4().hex[:10])
    run.mkdir(parents=True)
    receipts = []
    print('Evidence:', run, flush=True)

    def execute(command, label, expected=0):
        result = subprocess.run(list(map(str, command)), capture_output=True, text=True, timeout=120)
        (run / (label + '.log')).write_text(result.stdout + result.stderr)
        receipts.append({'label': label, 'command': list(map(str, command)), 'exitCode': result.returncode})
        (run / 'commands.json').write_text(json.dumps(receipts, indent=2) + '\n')
        if expected == 'nonzero':
            assert result.returncode != 0, 'Old production unexpectedly passed'
        else:
            assert result.returncode == expected, label + '\n' + result.stdout + result.stderr
        return result

    saved = json.loads(a.sdk_inputs.read_text())
    # Reuse the expensive complete SDK only when every untouched production source is identical.
    drift = [name for name, digest in saved.items() if name.endswith(('.kt', '.java'))
             and name.startswith(('core/', 'runtime/', 'script-engine/'))
             and (not (ROOT / name).is_file() or hashlib.sha256((ROOT / name).read_bytes()).hexdigest() != digest)]
    assert set(drift) <= {str(path.relative_to(ROOT)) for path in CHANGED}, drift
    deps = Path('/tmp/nice-homebar-sdk-deps')
    stdlib = deps / 'org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.jar'
    compiler_jars = [*deps.glob('org/jetbrains/kotlin/kotlin-compiler-embeddable/2.4.20/*.jar'),
                     stdlib, *deps.glob('org/jetbrains/kotlin/kotlin-script-runtime/2.4.20/*.jar'),
                     *deps.glob('org/jetbrains/kotlin/kotlin-reflect/1.6.10/*.jar'),
                     *deps.glob('org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/*.jar'),
                     *deps.glob('org/jetbrains/annotations/13.0/*.jar')]
    android = Path('/tmp/nice-android37-sdk/android.jar')
    assert android.is_file() and stdlib.is_file() and len(compiler_jars) >= 5
    compiler = ['java', '-Xmx384m', '-cp', ':'.join(map(str, compiler_jars)),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
    sdk_output = run / 'sdk-current'
    sdk_output.mkdir()
    cp = ':'.join(map(str, [a.sdk, android, stdlib]))
    execute([*compiler, '-Xfriend-paths=' + str(a.sdk), '-classpath', cp, '-d', sdk_output, *CHANGED], 'sdk-current')

    source, java, owner, checks = behavior_sources(run)
    old = source / 'old/PanelMarkRead.kt'
    old.parent.mkdir()
    original = subprocess.run(['git', 'show', a.old_ref + ':' + str(CHANGED[0].relative_to(ROOT))],
                              cwd=ROOT, capture_output=True, text=True, check=True).stdout
    assert 'Native unread storage unavailable' in original and 'ArrayDeque' in original
    old.write_text(original)
    for label, target in [('current', CHANGED[0]), ('old-production', old)]:
        output = run / label
        output.mkdir()
        behavior_cp = ':'.join(map(str, [output, a.sdk, stdlib]))
        execute([*compiler, '-classpath', behavior_cp, '-d', output, target, owner, checks, *java], label + '-kotlin')
        execute(['javac', '--release', '17', '-cp', behavior_cp, '-d', output, *java], label + '-java')
        result = execute(['java', '-ea', '-cp', behavior_cp,
                          'com.nice.mm.runtime.host.sidepanel.PanelMarkReadChecksKt'], label + '-behavior',
                         'nonzero' if label == 'old-production' else 0)
        if label == 'old-production':
            assert 'IllegalStateException: Native unread storage unavailable' in result.stderr
            assert 'PanelMarkRead.nativeStorage' in result.stderr
        else:
            print(result.stdout, end='')
    result = {'status': 'PASS', 'sdkDriftRecompiled': drift, 'oldRef': a.old_ref,
              'scope': 'Three current complete production Kotlin files compile against real SDK37 + unchanged SDK dependencies. Real PanelMarkRead, MessageStorage, HostReflection and MethodDescriptor execute against explicit Android/WeChat/owner/DB doubles. requestClearUnread and tryExecute are extracted real bodies; PageLauncher delegation is source-checked. No ART/R8/OS notification/real DB/device/long-term performance acceptance.',
              'commands': receipts}
    (run / 'result.json').write_text(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
    print('PASS SDK37 targeted Kotlin+Java, old production fails in nativeStorage; result:', run / 'result.json')


def behavior_sources(run):
    spec = importlib.util.spec_from_file_location('side_mark_fixtures', FIXTURE / 'fixtures.py')
    fixtures = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(fixtures)
    source = run / 'src'
    java = []
    for name, text in fixtures.JAVA.items():
        path = source / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        java.append(path)
    owner_text = fixtures.OWNER.replace('// EXTRACTED_REQUEST',
        'private val clearingUnread = AtomicBoolean()\n' + body(CHANGED[1].read_text(), 'internal fun requestClearUnread()'))
    owner_text = owner_text.replace('// EXTRACTED_EXECUTOR', body(CHANGED[1].read_text(), 'fun tryExecute('))
    owner = source / 'PanelServices.kt'
    owner.write_text(owner_text)
    launcher = CHANGED[2].read_text()
    assert 'return owner.requestClearUnread()' in body(launcher, 'fun openShortcut(')
    java += [ROOT / path for path in (
        'runtime/src/main/java/com/nice/mm/runtime/platform/MessageStorage.java',
        'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
        'core/src/main/java/com/nice/mm/core/host/MethodDescriptor.java')]
    # Old production's DEX capability is an explicit boundary returning actual l4.b0 metadata.
    domains = source / 'HostDomains.java'
    domains.write_text('package com.nice.mm.runtime.host;public class HostDomains {public static final Object DEX=new Object();}')
    java.append(domains)
    checks = FIXTURE / 'PanelMarkReadChecks.kt'
    return source, java, owner, checks


if __name__ == '__main__':
    main()
