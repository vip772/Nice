"""Run the unchanged contacts entry once, retaining its exit and both input snapshots."""
from pathlib import Path
import ast
import hashlib
import json
import os
import subprocess
import sys
import time

ROOT = Path('/root/Nice')
WORK = Path('/tmp/nice-cn-resume-contacts-20261129/attempt-02').resolve()
ENTRY = ROOT / 'scripts/check_custom_notification_contacts.py'
LIBS = Path('/tmp/pl-kotlin-libs')
DEPS = [LIBS / name for name in (
    'kotlin-compiler-embeddable-2.4.0.jar', 'kotlin-script-runtime-2.4.0.jar',
    'kotlin-daemon-embeddable-2.4.0.jar', 'kotlin-reflect-1.6.10.jar',
    'annotations-23.0.0.jar', 'kotlin-stdlib-2.4.0.jar',
    'kotlinx-coroutines-core-jvm-1.8.0.jar')]


def dump(name, data):
    target = WORK / name
    with target.open('x', encoding='utf-8') as stream:
        stream.write(json.dumps(data, ensure_ascii=False, indent=2) + '\n')


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest() if path.is_file() else None


def exact_entry_inputs():
    """Evaluate only the unchanged entry's declarations of its tracked input set."""
    tree = ast.parse(ENTRY.read_text(encoding='utf-8'), filename=str(ENTRY))
    main = next(node for node in tree.body if isinstance(node, ast.FunctionDef) and node.name == 'main')
    declarations = []
    for node in main.body:
        names = [target.id for target in getattr(node, 'targets', []) if isinstance(target, ast.Name)]
        target = getattr(node, 'target', None)
        if 'tracked' in names or isinstance(target, ast.Name) and target.id == 'tracked':
            declarations.append(node)
    assert len(declarations) == 4, 'tracked input declaration changed: inspect rather than weaken'
    context = {'ROOT': ROOT, 'FIXTURES': ROOT / 'scripts/fixtures/custom-notification-contacts',
               'Path': Path, '__file__': str(ENTRY)}
    code = compile(ast.Module(body=declarations, type_ignores=[]), str(ENTRY), 'exec')
    exec(code, context)
    tracked = context['tracked']
    assert len(tracked) == len(set(tracked)), 'duplicate entry inputs'
    return tracked


def running_entries():
    matches = []
    for item in Path('/proc').iterdir():
        if not item.name.isdigit() or int(item.name) == os.getpid():
            continue
        try:
            argv = (item / 'cmdline').read_bytes().split(b'\0')
        except OSError:
            continue
        args = [arg.decode(errors='replace') for arg in argv if arg]
        if any(arg == str(ENTRY) or arg == 'scripts/check_custom_notification_contacts.py' for arg in args):
            matches.append({'pid': int(item.name), 'args': args})
    return matches


def main():
    assert WORK == Path('/tmp/nice-cn-resume-contacts-20261129/attempt-02')
    WORK.mkdir(parents=True, exist_ok=True)
    assert not (WORK / 'started.json').exists(), 'Do not rerun an existing attempt'
    other = running_entries()
    if other:
        raise RuntimeError('Same contact task already running: ' + json.dumps(other))
    tracked = exact_entry_inputs()
    before = {str(path.relative_to(ROOT)): digest(path) for path in tracked}
    deps_before = {str(path): digest(path) for path in DEPS}
    assert all(before.values()) and all(deps_before.values()), 'required input missing'
    dump('inputs-before.json', before)
    dump('dependencies-before.json', deps_before)
    command = ['python3', 'scripts/check_custom_notification_contacts.py', '--output', str(WORK / 'contacts.json')]
    metadata = {'command': command, 'cwd': str(ROOT), 'started_at': time.time(),
                'input_count': len(before), 'dependency_count': len(deps_before)}
    dump('started.json', metadata)
    dump('command.json', command)
    env = {**os.environ, 'PYTHONDONTWRITEBYTECODE': '1'}
    timed_out = False
    with (WORK / 'contacts.log').open('x', encoding='utf-8') as output:
        output.write('COMMAND ' + json.dumps(command, ensure_ascii=False) + '\n')
        output.flush()
        child = subprocess.Popen(command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT, text=True, env=env)
        dump('process.json', {'pid': child.pid, 'parent': os.getpid()})
        try:
            exit_code = child.wait(timeout=300)
        except subprocess.TimeoutExpired:
            timed_out = True
            # A verification timeout is retained as unknown; no automatic retry follows.
            child.terminate()
            exit_code = child.wait(timeout=10)
    after_tracked = exact_entry_inputs()
    after = {str(path.relative_to(ROOT)): digest(path) for path in after_tracked}
    deps_after = {str(path): digest(path) for path in DEPS}
    dump('inputs-after.json', after)
    dump('dependencies-after.json', deps_after)
    drift = sorted(key for key in before.keys() | after.keys() if before.get(key) != after.get(key))
    dependency_drift = sorted(key for key in deps_before.keys() | deps_after.keys() if deps_before.get(key) != deps_after.get(key))
    receipt_path = WORK / 'contacts.json'
    receipt = json.loads(receipt_path.read_text()) if receipt_path.is_file() else {}
    receipt_matches = receipt.get('input_sha256') == before == after
    passed = exit_code == 0 and not timed_out and not drift and not dependency_drift and receipt_matches
    result = {**metadata, 'finished_at': time.time(), 'process_exit_code': exit_code,
              'timed_out': timed_out, 'status': 'passed' if passed else 'failed',
              'input_drift': drift, 'dependency_drift': dependency_drift,
              'entry_receipt_matches_both_snapshots': receipt_matches,
              'entry_receipt_exit_code': receipt.get('exit_code'),
              'log': str(WORK / 'contacts.log'), 'entry_receipt': str(receipt_path),
              'jvm_stdout': receipt.get('jvm_stdout'),
              'existing_payment_directory_stdout': receipt.get('existing_payment_directory_stdout'),
              'boundaries': receipt.get('boundaries', ['Incomplete run; inspect retained log'])}
    dump('result.json', result)
    print(json.dumps(result, ensure_ascii=False, indent=2), flush=True)
    return 0 if passed else 1


if __name__ == '__main__':
    raise SystemExit(main())
