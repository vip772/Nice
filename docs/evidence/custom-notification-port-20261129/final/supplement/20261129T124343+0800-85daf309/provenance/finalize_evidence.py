"""Publish final small evidence only after each required check has passed."""
from pathlib import Path
from datetime import datetime
import hashlib
import json
import subprocess
import sys

ROOT = Path('/root/Nice')
WORK = Path('/tmp/nice-cn-delivery-20261129')
DEST = ROOT / 'docs/evidence/custom-notification-port-20261129/final'
RECEIPTS = {
    'sdk': WORK / 'accepted-04/sdk-report/result.json',
    'project': WORK / 'project-final/project-result.json',
    'notification': WORK / 'accepted-07/notification/latest-result.json',
    'restoration': WORK / 'accepted-07/restore/latest-result.json',
    'consumers': WORK / 'consumers-accepted/consumers-ca4df92f66/result.json',
    'editor': WORK / 'editor-accepted/save-a1e2173c63/result.json',
    'contacts': Path('/tmp/nice-cn-resume-contacts-20261129/attempt-02/result.json'),
    'resources': Path('/tmp/nice-notification-resource-audit-20261129/resources-473922feb2/result.json'),
    'images': Path('/tmp/nice-custom-notification-continuation-20261129/images-final-02/images-fb154e1ee9/result.json'),
    'quickread': Path('/tmp/nice-cn-resume-quickread-20261129/run-4695819f8f/result.json'),
    'network-room-names': WORK / 'shared-accepted/result.json',
    'native3180': Path('/tmp/nice-custom-notification-continuation-20261129/native-final-02/result.json'),
}

def sha(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()

def load(path):
    return json.loads(path.read_text())

def require_pass(name, report):
    if name == 'sdk':
        assert report['returncode'] == report['kotlin_returncode'] == report['java_returncode'] == 0
        assert not report['changed_inputs']
    else:
        assert str(report.get('status', '')).lower() in ('pass', 'passed'), (name, report.get('status'))
    for command in report.get('commands', []):
        assert command.get('exitCode', command.get('exit_code', 0)) == 0, (name, command)
    for field in ('drift', 'input_drift', 'dependency_drift'):
        assert not report.get(field), (name, field, report[field])

reports = {name: load(path) for name, path in RECEIPTS.items()}
for name, report in reports.items():
    require_pass(name, report)

# Verify the exact final source/check set, as well as the current complete SDK source manifest.
project_before = load(WORK / 'project-final/inputs-before-project.json')
project_after = load(WORK / 'project-final/inputs-after-project.json')
assert project_before == project_after
assert all((ROOT / name).is_file() and sha(ROOT / name) == value for name, value in project_before.items())
sdk_sources = load(WORK / 'accepted-04/sdk-report/inputs.json')
assert all(sha(ROOT / name) == value for name, value in sdk_sources.items())
for group in ('productionInputs', 'checkInputs'):
    for name, value in reports['notification'][group].items():
        assert sha(ROOT / name) == value, (group, name)
for name, value in load(Path('/tmp/nice-cn-resume-contacts-20261129/attempt-02/inputs-before.json')).items():
    assert sha(ROOT / name) == value, ('contacts', name)

assert not DEST.exists(), 'Evidence already exists; do not overwrite it'
DEST.mkdir()
index = []

def copy(source, relative):
    source = Path(source)
    target = DEST / relative
    assert source.is_file(), str(source)
    assert not target.exists(), str(target)
    target.parent.mkdir(parents=True, exist_ok=True)
    data = source.read_bytes()
    with target.open('xb') as stream:
        stream.write(data)
    assert sha(source) == sha(target)
    index.append({'source': str(source), 'path': target.relative_to(ROOT).as_posix(), 'sha256': sha(target), 'bytes': len(data)})
    return target.relative_to(ROOT).as_posix()

checks = {}
for name, path in RECEIPTS.items():
    copied = copy(path, name + '/result.json')
    report = reports[name]
    logs = []
    for number, command in enumerate(report.get('commands', [])):
        log = command.get('log')
        if log and Path(log).is_file():
            logs.append(copy(Path(log), name + '/logs/' + str(number) + '-' + Path(log).name))
    checks[name] = {'status': 'PASS', 'receipt': copied, 'logs': logs,
                    'recordedInputCount': report.get('inputCount', report.get('input_count', report.get('input_count'))),
                    'commandExitCodes': [command.get('exitCode', command.get('exit_code', 0)) for command in report.get('commands', [])]}

extras = {
    'sdk/inputs.json': WORK / 'accepted-04/sdk-report/inputs.json',
    'sdk/dependencies.json': WORK / 'accepted-04/sdk-report/dependencies.json',
    'sdk/android-requirements.json': WORK / 'accepted-04/sdk-report/android-requirements.json',
    'sdk/verification-sdk.json': WORK / 'accepted-04/verification-sdk.json',
    'sdk/compiler.log': WORK / 'accepted-04/sdk.log',
    'project/inputs-before.json': WORK / 'project-final/inputs-before-project.json',
    'project/inputs-after.json': WORK / 'project-final/inputs-after-project.json',
    'notification/verification-behavior-restore.json': WORK / 'accepted-07/verification-behavior-restore.json',
    'contacts/entry-receipt.json': Path('/tmp/nice-cn-resume-contacts-20261129/attempt-02/contacts.json'),
    'contacts/contacts.log': Path('/tmp/nice-cn-resume-contacts-20261129/attempt-02/contacts.log'),
    'resource-review.json': Path('/tmp/nice-cn-resume-resource-20261129/resource-review.json'),
    'resource-input-audit.json': Path('/tmp/nice-cn-resume-resource-20261129/receipt-audit.json'),
    'host3180-audit.json': Path('/tmp/nice-cn-resume-resource-20261129/host3180-audit.json'),
    'editor/delivery.json': Path('/tmp/nice-cn-resume-ui-20261129/delivery.json'),
    'quickread/delivery.json': Path('/tmp/nice-cn-resume-quickread-20261129/accepted04-delivery.json'),
    'runtime/source-freeze.json': Path('/tmp/nice-cn-resume-runtime-fixes-20261129/source-freeze.json'),
    'runtime/fixes.patch': Path('/tmp/nice-cn-resume-runtime-fixes-20261129/runtime-fixes.patch'),
    'fixture-diagnosis.json': Path('/tmp/nice-cn-resume-notify-abi-20261129/diagnosis.json'),
    'history/sdk-interrupted.json': WORK / 'verification-sdk.json',
    'history/pre-boxing-notification.log': WORK / 'sdk-attempt-02/notification.log',
    'history/pre-lifecycle-notification.log': WORK / 'accepted-03/notification.log',
    'history/pre-account-expectation-notification.log': WORK / 'accepted-04/notification.log',
    'history/editor-pre-fix.json': Path('/tmp/nice-custom-notification-editor-snapshot-20261129/pre-fix/save-b1df0ddb88/result.json'),
    'history/contacts-interrupted.json': Path('/tmp/nice-cn-resume-contacts-20261129/interruption-audit.json'),
    'history/consumer-close-failure.log': Path('/tmp/nice-cn-resume-consumers-20261129/accepted-final/consumers-8027a53c7c/behavior.log'),
    'history/pre-async-account-cleanup-notification.log': WORK / 'accepted-05/notification.log',
    'history/restore-missing-api-dependency.log': WORK / 'accepted-06/restore.log',
}
for relative, path in extras.items():
    copy(path, relative)

head = subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip()
branch = subprocess.check_output(['git', 'branch', '--show-current'], cwd=ROOT, text=True).strip()
assert subprocess.run(['git', 'diff', '--check'], cwd=ROOT).returncode == 0
assert subprocess.run(['git', 'diff', '--cached', '--quiet'], cwd=ROOT).returncode == 0
assert head == 'daac72c08f9fda7763d68054fded3ca9cbebe1ae' and branch == 'dev'
result = {'status': 'PASS_LOCAL_VALIDATION', 'completedAt': datetime.now().astimezone().isoformat(),
          'head': head, 'branch': branch, 'versionName': '1.0.135', 'versionCode': 144,
          'sourceChecklist': {'completed': 4, 'total': 4}, 'checks': checks,
          'finalProjectInputs': len(project_before), 'sdkSourceInputs': len(sdk_sources),
          'budget': {'oldDeclarationsBytes': 501841920, 'newDeclarationsBytes': 535396352,
                     'deltaMiB': 32, 'oldCeilingMiB': 479, 'newCeilingMiB': 511, 'remainingKiB': 416,
                     'meaning': 'Resource admission envelope, not measured RAM'},
          'git': {'staging': False, 'committed': False, 'pushed': False, 'indexEmpty': True},
          'platform': {'gradle': False, 'apk': False, 'ciTracked': False, 'phoneOperated': False,
                       'androidR8': 'PENDING', 'artAndSystemDelivery': 'PENDING', 'realUiAndActions': 'PENDING', 'devicePerformance60min': 'PENDING'},
          'knownBoundaries': ['Unprepared main-thread DND/mention state retains native notification ownership without replay.',
                              'An avatar shape-factor cold miss may publish the first notification without a custom avatar; warming never mutates/replays it.'],
          'evidence': index}
output = ROOT / 'docs/evidence/custom-notification-port-20261129/results.json'
assert not output.exists(), 'Do not overwrite prior delivery'
with output.open('x') as stream:
    stream.write(json.dumps(result, ensure_ascii=False, indent=2) + '\n')
print('PASS final evidence', output, 'checks', len(checks), 'files', len(index), 'source inputs', len(project_before), flush=True)
