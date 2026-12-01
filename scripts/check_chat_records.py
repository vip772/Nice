"""Current production chat-record installers, shared consumers and business regression.
Requires an explicitly supplied SDK for unchanged dependencies. All changed core/runtime
and chat-record/floating Kotlin are recompiled against real Android/API102 signatures.
Android/WeChat/SQLite bodies are JVM doubles: not ART/UI/SQLite or performance acceptance.
"""
from pathlib import Path
import argparse
import ast
import hashlib
import json
import os
import subprocess
import tempfile
from floating_install_fixtures import extend as floating_extend
from chat_record_fixtures import extend as chat_extend

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'

def prefix(path, stop):
    nodes = []
    for node in ast.parse(path.read_text()).body:
        if stop(node):
            break
        nodes.append(node)
    ns = {'__file__': str(path)}
    exec(compile(ast.Module(nodes, type_ignores=[]), str(path), 'exec'), ns)
    return ns

def run(sdk, work, repair_case=None, input_startup_only=False):
    assert (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file()
    forward = prefix(ROOT / 'scripts/check_forward.py', lambda n: isinstance(n, ast.FunctionDef) and n.name == 'run')
    floating = prefix(ROOT / 'scripts/check_immersive_first_chat.py', lambda n: isinstance(n, ast.FunctionDef) and n.name == 'sdk_inputs')
    fixtures = dict(forward['fixtures'])
    fixtures.update(floating_extend(floating['fixtures']))
    fixtures = chat_extend(fixtures, ROOT)
    deps, libs = forward['deps'], forward['libs']
    current, platform, tests = (work / n for n in ('current', 'platform', 'tests'))
    for folder in (current, platform, tests):
        folder.mkdir(parents=True, exist_ok=False)
    java = list((ROOT / 'core/src/main/java').rglob('*.java'))
    java += [P / n for n in ('RuntimeServices.java', 'SharedDatabaseWrites.java', 'SharedFloatingTargets.java', 'SharedEntryLifecycleTargets.java',
                            'SharedForwardTargets.java', 'SharedChatBindings.java', 'RuntimeFeatures.java')]

    kotlin = [p for folder in ('chatrecord', 'inputhint', 'editmsg', 'floating') for p in (P / 'host' / folder).glob('*.kt')]
    kotlin += [p for folder in ('inputhint', 'editmsg') for p in (P / 'features' / folder).glob('*.kt')]
    drivers = [ROOT / 'scripts/fixtures/floating/FloatingInstallerChecks.java',
               ROOT / 'scripts/fixtures/floating/FloatingNavigationOwner.java',
               ROOT / 'scripts/fixtures/chatrecord/ChatRecordChecks.java',
               ROOT / 'scripts/fixtures/chatrecord/EditMessageRepairChecks.java',
               ROOT / 'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
               ROOT / 'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java']
    sql_check = ROOT / 'scripts/check_edit_message_sql.py'
    inputs = java + kotlin + drivers + [Path(__file__), ROOT / 'scripts/chat_record_fixtures.py', sql_check]
    inputs += list((ROOT / 'scripts/fixtures/chatrecord/platform').rglob('*.java'))
    before = {str(p.relative_to(ROOT)): p.read_bytes() for p in inputs}
    cp = ':'.join(map(str, [current, sdk, *deps]))
    subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
                    '-classpath', cp, '-d', str(current), *map(str, kotlin + java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(current), *map(str, java)], check=True)
    paths = []
    for name, text in fixtures.items():
        path = platform / 'sources' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    cp = ':'.join(map(str, [platform, tests, current, sdk, Path(os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')), *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(platform), *map(str, paths)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(tests), *map(str, drivers)], check=True)
    suites = [('com.nice.mm.runtime.ChatRecordChecks', ['input-startup'])] if input_startup_only else [('com.nice.mm.runtime.EditMessageRepairChecks', [repair_case])] if repair_case else [
        ('com.nice.mm.runtime.ChatRecordChecks', []), ('com.nice.mm.runtime.EditMessageRepairChecks', [])]
    for suite, arguments in suites:
        subprocess.run(['java', '-ea', '-Dnice.install.source=' + str(ROOT / 'scripts/check_custom_balance.py'),
                        '-Dnice.install.files=' + str(work / 'files'), '-cp', cp,
                        suite, *arguments], check=True, timeout=150)
    subprocess.run(['python3', str(sql_check), '--output', str(work / 'preview-sql.json')], check=True)
    after = {str(p.relative_to(ROOT)): p.read_bytes() for p in inputs}
    changed = [name for name in before if before[name] != after[name]]
    assert not changed, 'Inputs changed during regression: ' + ', '.join(changed)
    (work / 'inputs.json').write_text(json.dumps(list(before), indent=2) + '\n')
    hashes = {name: hashlib.sha256(content).hexdigest() for name, content in before.items()}
    (work / 'input-sha256.json').write_text(json.dumps(hashes, indent=2) + '\n')
    print('PASS unchanged worktree inputs:', len(before), '; SHA256 manifest:', work / 'input-sha256.json', flush=True)
    print('PASS current input/edit installers and explicit host/platform doubles; not ART/UI/SQLite/performance', flush=True)

if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', type=Path, required=True)
    parser.add_argument('--work', type=Path)
    parser.add_argument('--repair-case', help='Run one named local-edit repair regression only')
    parser.add_argument('--input-startup-only', action='store_true', help='Run the actual input-installer cold-start regression only')
    args = parser.parse_args()
    if args.work:
        run(args.sdk, args.work, args.repair_case, args.input_startup_only)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-chat-record-') as temp:
            run(args.sdk, Path(temp), args.repair_case, args.input_startup_only)
