"""Actual notification/avatar installers and services JVM regressions. Current SDK required; no Gradle/APK."""
from pathlib import Path
import argparse
import hashlib
import json
import subprocess
import sys
import uuid

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[1]
PREFIXES = ('core/src/main/java/', 'runtime/src/main/java/', 'script-engine/src/main/java/')
SUITES = ('startup-fallback', 'native-dnd-keyword', 'filters-sound', 'three-installer-coexistence',
          'message-sharing', 'capacity-rollback', 'account-late', 'delivery-merge', 'action-security',
          'reply-failure-late', 'filter-source-boundaries', 'publication-handoff', 'cleanup-handoff',
          'preparation-lifecycle', 'acknowledgement-failures', 'native-cold-readiness', 'builder-fallback-contract',
          'native-payload-selection', 'profile-rule-ownership')


def hashes(paths, relative_to=None):
    return {(p.relative_to(relative_to).as_posix() if relative_to else str(p)):
            hashlib.sha256(p.read_bytes()).hexdigest() for p in sorted(set(paths))}


def production_inputs():
    return [p for prefix in PREFIXES for p in (ROOT / prefix).rglob('*') if p.suffix in ('.java', '.kt')]


def validation_inputs():
    # The fixture graph includes AST-loaded literal maps and a retained host inventory JSON.
    # Freeze the complete scripts/fixture source set, including additions/removals, rather than
    # silently omitting a newly imported producer or a file overwritten in the generated ABI map.
    return [*ROOT.joinpath('scripts').glob('*.py'),
            *(p for p in ROOT.joinpath('scripts/fixtures').rglob('*')
              if p.is_file() and '__pycache__' not in p.parts and p.suffix != '.pyc'),
            ROOT / 'docs/evidence/auto-redpacket/step03-hook-inventory-3180.json']


def sdk_classes(sdk):
    return hashes(sdk.rglob('*.class'), sdk)


def changed_inputs(before, after):
    return sorted(name for name in before.keys() | after.keys() if before.get(name) != after.get(name))


def write_json(path, value):
    path.write_text(json.dumps(value, indent=2) + '\n')


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--sdk', required=True, type=Path, help='Current complete runtime/core/script SDK classes')
    parser.add_argument('--sdk-inputs', required=True, type=Path, help='Exact relative-path source hash manifest for SDK')
    parser.add_argument('--work', required=True, type=Path, help='Retain generated ABI doubles, logs, receipts and failures')
    parser.add_argument('--suite', action='append', choices=SUITES)
    args = parser.parse_args()
    args.work.mkdir(parents=True, exist_ok=True)
    run = args.work / ('run-' + uuid.uuid4().hex[:10])
    run.mkdir()
    commands, before, after = [], {}, {}
    dependencies = []
    failure = None
    print('Notification verification evidence:', run, flush=True)
    try:
        # Snapshot producers before importing them: module-level reads are inputs too.
        before['checkInputs'] = hashes(validation_inputs(), ROOT)
        before['productionInputs'] = hashes(production_inputs(), ROOT)
        before['sdkInputsManifest'] = hashes([args.sdk_inputs])
        before['sdkClasses'] = sdk_classes(args.sdk)
        saved = json.loads(args.sdk_inputs.read_text())
        saved = {name: value for name, value in saved.items()
                 if name.startswith(PREFIXES) and name.endswith(('.java', '.kt'))}
        changed = changed_inputs(saved, before['productionInputs'])
        if changed:
            write_json(run / 'sdk-mismatch.json', {'status': 'FAIL', 'changed': changed,
                       'reason': 'SDK is not current worktree; no behavioral success may be reported'})
            raise AssertionError('SDK source drift: ' + ', '.join(changed))
        assert (args.sdk / 'com/nice/mm/runtime/host/customnotification/CustomNotificationRuntime.class').is_file(), \
            'Real notification runtime class is absent; no empty/static success'
        from avatar_runtime_fixtures import production_inputs as fixture_inputs
        from custom_notification_fixtures import build
        ns = fixture_inputs()
        assert hashes([*ns['java'], *ns['kotlin']], ROOT) == before['productionInputs'], \
            'Fixture producer changed the complete production source set'
        dependencies = [*ns['deps'], Path('/tmp/join-json-20240303.jar')]
        before['dependencies'] = hashes(dependencies)
        write_json(run / 'inputs-before.json', before)
        output = run / 'classes'
        output.mkdir()
        generated = []
        for name, text in build(ns['fixtures']).items():
            path = run / 'src' / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            generated.append(path)
        write_json(run / 'generated-inputs.json', hashes(generated, run / 'src'))
        fixture_root = ROOT / 'scripts/fixtures/custom-notification'
        suites = [fixture_root / name for name in ('NotificationJvmBridge.java', 'NotificationActionFixture.java',
                  'CustomNotificationActionChecks.java', 'CustomNotificationNativeChecks.java', 'CustomNotificationChecks.java')]
        cp = ':'.join(map(str, [output, args.sdk, *ns['deps']]))
        runtime_cp = ':'.join(map(str, [output, Path('/tmp/join-json-20240303.jar'), args.sdk, *ns['deps']]))

        def execute(command, label, timeout):
            log_path = run / (label + '.log')
            receipt = {'command': command, 'exitCode': None, 'status': 'RUNNING',
                       'timeoutSeconds': timeout, 'log': str(log_path)}
            commands.append(receipt)
            write_json(run / 'commands.json', commands)
            try:
                with log_path.open('w') as log:
                    result = subprocess.run(command, stdout=log, stderr=subprocess.STDOUT, timeout=timeout)
                receipt.update(exitCode=result.returncode, status='PASS' if result.returncode == 0 else 'FAIL')
            except subprocess.TimeoutExpired:
                receipt['status'] = 'TIMEOUT'
                raise
            except BaseException as error:
                receipt.update(status='ERROR', errorType=type(error).__name__)
                raise
            finally:
                write_json(run / 'commands.json', commands)
            if result.returncode:
                print(log_path.read_text()[-16000:], flush=True)
                raise RuntimeError(f'{label} exit {result.returncode}; retained {log_path}')

        execute(['javac', '--release', '17', '-cp', cp, '-d', str(output),
                 *map(str, [*generated, *suites])], 'fixture-compile', 120)
        execute(['java', '-ea', '-Dnice.install.files=' + str(run / 'files'),
                 '-Dnice.install.source=' + str(Path(__file__)), '-cp', runtime_cp,
                 'com.nice.mm.runtime.CustomNotificationChecks', *(args.suite or [])], 'behavior', 300)
    except BaseException as error:
        failure = error
    finally:
        # A failing suite or compiler still gets immutable before/after receipts and its exact command.
        write_json(run / 'inputs-before.json', before)
        producers = {'checkInputs': lambda: hashes(validation_inputs(), ROOT),
                     'productionInputs': lambda: hashes(production_inputs(), ROOT),
                     'sdkInputsManifest': lambda: hashes([args.sdk_inputs]),
                     'sdkClasses': lambda: sdk_classes(args.sdk),
                     'dependencies': lambda: hashes(dependencies)}
        drift = {}
        for label, capture in producers.items():
            if label not in before:
                continue
            try:
                after[label] = capture()
                changes = changed_inputs(before[label], after[label])
                if changes:
                    drift[label] = changes
            except Exception as error:
                after[label] = {'snapshotError': type(error).__name__, 'detail': str(error)}
                drift[label] = ['snapshot failed; inputs cannot be accepted']
        write_json(run / 'inputs-after.json', after)
        result = {'status': 'FAIL' if failure or drift else 'PASS', **before,
                  'drift': drift, 'sdk': str(args.sdk), 'classes': str(run / 'classes'),
                  'commands': commands, 'suites': args.suite or list(SUITES),
                  'scope': 'Actual current notification/custom-avatar/round-avatar installers, registry, services, '
                           'shared adapters and owners. Android/WeChat/native Hook/notification/DB/send/read ABI are '
                           'explicit doubles; message-sharing peers use real owner IDs with test callbacks. '
                           'No ART/OS delivery/pixels/ringtone decoding/account-device behavior/GC/60-minute performance.'}
        if failure:
            result['failure'] = {'type': type(failure).__name__, 'detail': str(failure)}
        write_json(run / 'result.json', result)
        # Never leave an older PASS at latest-result after a failed or timed-out invocation.
        write_json(args.work / 'latest-result.json', result)
    if failure:
        raise failure
    assert not drift, 'Inputs changed while checking; no acceptance; retained ' + str(run / 'result.json')
    print((run / 'behavior.log').read_text(), end='')
    print('PASS frozen current production/check/dependencies/SDK class bytes; result:', run / 'result.json', flush=True)


if __name__ == '__main__':
    main()
