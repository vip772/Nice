"""Frozen worktree verification; SDK/Compose + JVM only, no Gradle/APK/device/CI."""
from pathlib import Path
import argparse
import hashlib
import json
import os
import subprocess
import sys
from datetime import datetime

ROOT = Path(__file__).resolve().parents[3]
MODULES = ('core', 'runtime', 'script-engine', 'app')


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def snapshot(phases):
    sdk_only = phases == ['sdk']
    paths = [p for module in MODULES for p in (ROOT / module / ('src/main' if sdk_only else 'src')).rglob('*')
             if p.is_file() and p.suffix in ('.java', '.kt', '.xml')]
    if sdk_only:
        paths += [ROOT / 'scripts' / name for name in ('check_home_bar_ui.py', 'android_dependency_metadata.py',
                                                      'check_home_bar_content.py')]
    else:
        paths += [p for p in (ROOT / 'scripts').rglob('*') if p.is_file()
                  and '__pycache__' not in p.parts and p.suffix not in ('.pyc', '.pyo')]
    paths += [ROOT / 'AGENTS.md', ROOT / 'build.gradle.kts', ROOT / 'settings.gradle.kts',
              ROOT / 'gradle.properties', *[ROOT / module / 'build.gradle.kts' for module in MODULES],
              Path(__file__).resolve()]
    return {p.relative_to(ROOT).as_posix(): digest(p) for p in sorted(set(paths))}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--work', type=Path, required=True)
    parser.add_argument('--phase', choices=('sdk', 'local', 'behavior', 'restore', 'native'), action='append')
    args = parser.parse_args()
    work = args.work.resolve()
    work.mkdir(parents=True, exist_ok=True)
    phases = args.phase or ['sdk', 'local', 'behavior', 'restore', 'native']
    before = snapshot(phases)
    records = []
    result_file = work / ('verification-' + '-'.join(phases) + '.json')
    if result_file.exists():
        raise FileExistsError('Use fresh evidence path: ' + str(result_file))
    (work / ('inputs-before-' + '-'.join(phases) + '.json')).write_text(json.dumps(before, indent=2) + '\n')

    def execute(label, command, timeout=900):
        log = work / (label + '.log')
        if log.exists():
            raise FileExistsError('Refuse to overwrite evidence: ' + str(log))
        receipt = {'label': label, 'command': command, 'cwd': str(ROOT), 'log': str(log),
                   'startedAt': datetime.now().astimezone().isoformat(), 'exitCode': None}
        records.append(receipt)
        result_file.write_text(json.dumps({'status': 'RUNNING', 'commands': records}, indent=2) + '\n')
        print('START', label, receipt['startedAt'], flush=True)
        try:
            with log.open('x') as output:
                finished = subprocess.run(command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT,
                                          timeout=timeout, env={**os.environ, 'PYTHONDONTWRITEBYTECODE': '1',
                                                               'PYTHONUNBUFFERED': '1'})
            receipt['exitCode'] = finished.returncode
        except subprocess.TimeoutExpired:
            receipt['error'] = 'TIMEOUT'
            receipt['exitCode'] = 124
        except Exception as failure:
            receipt['error'] = type(failure).__name__
            receipt['exitCode'] = 125
        receipt['finishedAt'] = datetime.now().astimezone().isoformat()
        print('END', label, 'EXIT', receipt['exitCode'], receipt['finishedAt'], flush=True)
        result_file.write_text(json.dumps({'status': 'RUNNING', 'commands': records}, indent=2) + '\n')
        return receipt['exitCode'] == 0

    script = lambda name: str(ROOT / 'scripts' / name)
    sdk = work / 'sdk'
    sdk_inputs = work / 'sdk-report/inputs.json'
    failure = None
    try:
        if 'sdk' in phases:
            execute('sdk', [sys.executable, script('check_home_bar_ui.py'), '--report-dir', str(work / 'sdk-report'),
                            '--classes-dir', str(sdk)])
        if 'local' in phases:
            execute('project', [sys.executable, script('check_project.py')])
            execute('resources', [sys.executable, script('check_custom_notification_resources.py'), '--work', str(work / 'resources')])
            execute('images', [sys.executable, script('check_custom_notification_images.py'), '--work', str(work / 'images')])
            execute('room-names', [sys.executable, script('check_payment_room_names.py')])
        if 'behavior' in phases or 'restore' in phases:
            sdk_report = json.loads((work / 'sdk-report/result.json').read_text())
            if sdk_report['returncode'] != 0 or sdk_report['changed_inputs']:
                raise AssertionError('Current unchanged SDK compilation is required')
        if 'behavior' in phases:
            execute('notification', [sys.executable, script('check_custom_notification.py'), '--sdk', str(sdk),
                                     '--sdk-inputs', str(sdk_inputs), '--work', str(work / 'notification')])
        if 'restore' in phases:
            runtime_report = json.loads((work / 'notification/latest-result.json').read_text())
            if runtime_report['status'] != 'PASS':
                raise AssertionError('Current notification behavior receipt is required')
            execute('restore', [sys.executable, script('check_custom_notification_restore.py'), '--sdk', str(sdk),
                                '--sdk-inputs', str(sdk_inputs), '--runtime-classes', runtime_report['classes'],
                                '--work', str(work / 'restore')])
        if 'native' in phases:
            execute('native3180', [sys.executable, script('inspect_custom_notification_host.py'), '--output', str(work / 'native3180')])
    except Exception as error:
        failure = {'type': type(error).__name__, 'detail': str(error)}
    finally:
        after = snapshot(phases)
        drift = sorted(p for p in before.keys() | after.keys() if before.get(p) != after.get(p))
        (work / ('inputs-after-' + '-'.join(phases) + '.json')).write_text(json.dumps(after, indent=2) + '\n')
        result = {'status': 'FAIL' if failure or drift or any(r['exitCode'] != 0 for r in records) else 'PASS',
                  'phases': phases, 'commands': records, 'inputCount': len(before), 'drift': drift,
                  'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(),
                  'scope': 'Current production/test worktree; real SDK/API102/Compose types and explicit JVM platform/host doubles. No Gradle/APK, CI, phone operations, ART/OS delivery, pixels or long-term performance.'}
        if failure:
            result['failure'] = failure
        result_file.write_text(json.dumps(result, indent=2) + '\n')
        print('RESULT', result['status'], result_file, 'inputs', len(before), 'drift', drift, flush=True)
    return 0 if result['status'] == 'PASS' else 1


if __name__ == '__main__':
    raise SystemExit(main())
