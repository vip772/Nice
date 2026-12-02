"""Execute extracted unread lifecycle code with real SharedTasks/TaskOwner and old production controls."""
from pathlib import Path
import argparse
import json
import subprocess
import uuid

ROOT = Path(__file__).resolve().parents[1]
SIDE = ROOT / 'runtime/src/main/java/com/nice/mm/runtime/host/sidepanel'
OLD = '8dc1f368a8f4fc7896da162e46fd59a9a7df79e1'


def block(text, signature):
    start = text.index(signature)
    opening = text.index('{', start)
    end, depth = opening + 1, 1
    while depth:
        depth += (text[end] == '{') - (text[end] == '}')
        end += 1
    return text[start:end]


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', required=True, type=Path)
    args = parser.parse_args()
    run = args.work / ('run-' + uuid.uuid4().hex[:10])
    run.mkdir(parents=True)
    print('Evidence:', run, flush=True)
    deps = Path('/tmp/nice-homebar-sdk-deps')
    stdlib = deps / 'org/jetbrains/kotlin/kotlin-stdlib/2.4.20/kotlin-stdlib-2.4.20.jar'
    jars = [stdlib, *deps.glob('org/jetbrains/kotlin/kotlin-compiler-embeddable/2.4.20/*.jar'),
            *deps.glob('org/jetbrains/kotlin/kotlin-script-runtime/2.4.20/*.jar'),
            *deps.glob('org/jetbrains/kotlin/kotlin-reflect/1.6.10/*.jar'),
            *deps.glob('org/jetbrains/kotlinx/kotlinx-coroutines-core-jvm/1.9.0/*.jar'),
            *deps.glob('org/jetbrains/annotations/13.0/*.jar')]
    compiler = ['java', '-Xmx256m', '-cp', ':'.join(map(str, jars)),
                'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17']
    java = [ROOT / 'core/src/main/java/com/nice/mm/core/lifecycle' / name
            for name in ('DeferredCleanup.java', 'SharedTasks.java', 'TaskOwner.java')]
    checks = ROOT / 'scripts/fixtures/side-panel-mark-read/UnreadLifecycleChecks.kt'
    receipts = []

    def execute(command, name, expected=0):
        result = subprocess.run(list(map(str, command)), capture_output=True, text=True, timeout=90)
        (run / (name + '.log')).write_text(result.stdout + result.stderr)
        receipts.append({'label': name, 'command': list(map(str, command)), 'exitCode': result.returncode})
        (run / 'commands.json').write_text(json.dumps(receipts, indent=2) + '\n')
        assert result.returncode == expected, name + '\n' + result.stdout + result.stderr
        return result

    current = (SIDE / 'PanelServices.kt').read_text()
    old = subprocess.run(['git', 'show', OLD + ':' + str((SIDE / 'PanelServices.kt').relative_to(ROOT))],
                         cwd=ROOT, capture_output=True, text=True, check=True).stdout
    old_launcher = subprocess.run(['git', 'show', OLD + ':' + str((SIDE / 'HomeSidePanelPageLauncher.kt').relative_to(ROOT))],
                                  cwd=ROOT, capture_output=True, text=True, check=True).stdout
    old_gate = block(old_launcher, 'if (shortcut == HomeSidePanelSettings.Shortcut.CLEAR_UNREAD)')
    old_gate = old_gate[old_gate.index('{') + 1:-1]
    template = '''package com.nice.mm.runtime.host.sidepanel
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.SharedTasks
import java.util.concurrent.atomic.AtomicBoolean
class Feature {
 val errors=java.util.concurrent.CopyOnWriteArrayList<Throwable>()
 fun id()="home_side_panel"
 fun report(t:Throwable){errors.add(t)}
 fun own(value:AutoCloseable){}
}
class PanelServices {
 val feature=Feature()
 @Volatile var active=true
 internal val worker=PanelExecutor(this)
 val calls=java.util.concurrent.atomic.AtomicInteger()
 var action:()->Unit={}
 fun clearUnread(){calls.incrementAndGet();action()}
 fun isActive()=active
 companion object {val currentWork=ThreadLocal<PanelServices>()}
 REQUEST
}
EXECUTOR
object Shortcut {
 SHORTCUT
}
'''
    for label, services in [('current', current), ('old', old)]:
        folder = run / label
        folder.mkdir()
        request = ('private val clearingUnread=AtomicBoolean()\n' + block(current, 'internal fun requestClearUnread()')) if label == 'current' else ''
        shortcut = 'fun request(owner:PanelServices):Boolean = owner.requestClearUnread()' if label == 'current' else (
            'private val clearing=AtomicBoolean(false)\nfun request(owner:PanelServices):Boolean {\nif(!owner.isActive())return false\n' + old_gate + '\n}')
        source = folder / 'Lifecycle.kt'
        source.write_text(template.replace('REQUEST', request).replace('EXECUTOR', block(services, 'internal class PanelExecutor(')).replace('SHORTCUT', shortcut))
        cp = str(folder) + ':' + str(stdlib)
        execute([*compiler, '-classpath', cp, '-d', folder, source, checks, *java], label + '-kotlin')
        execute(['javac', '--release', '17', '-cp', cp, '-d', folder, *java], label + '-java')
        command = ['java', '-ea', '-cp', cp, 'com.nice.mm.runtime.host.sidepanel.UnreadLifecycleChecksKt']
        if label == 'current':
            print(execute(command, 'current-behavior').stdout, end='')
        else:
            for mode, message in [('old-rejection', 'saturated request must return false'),
                                  ('old-cancel', 'new generation must not inherit old global clearing flag')]:
                result = execute([*command, mode], mode, 1)
                assert message in result.stderr
    (run / 'result.json').write_text(json.dumps({'status': 'PASS', 'oldRef': OLD,
        'scope': 'Extracted current requestClearUnread and entire PanelExecutor class; real DeferredCleanup/SharedTasks/TaskOwner. Owner/FeatureContext/clearUnread are minimal doubles. Old complete PanelExecutor plus exact CLEAR_UNREAD branch and global gate are extracted from fixed production commit. No Android/ART/real UI or performance claim.',
        'commands': receipts}, ensure_ascii=False, indent=2) + '\n')
    print('PASS real task lifecycle and two deterministic old-production failures:', run / 'result.json')


if __name__ == '__main__':
    main()
