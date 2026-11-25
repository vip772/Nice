"""Final Nice 1.0.117 device-feedback repair checks; no Gradle/APK/device/CI."""
from pathlib import Path
import datetime
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[5]
EVIDENCE = Path(__file__).resolve().parent
WORK = Path(tempfile.mkdtemp(prefix='nice-floating-device-final-'))


def fingerprints():
    return {
        str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
        for folder in ('core', 'runtime', 'script-engine', 'app', 'scripts')
        for path in sorted((ROOT / folder).rglob('*'))
        if path.is_file() and path.suffix in ('.java', '.kt', '.py', '.kts', '.xml', '.pro')
        and 'build' not in path.parts and '__pycache__' not in path.parts
    }


def save(name, value):
    (EVIDENCE / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


if (EVIDENCE / 'inputs-before.json').exists():
    raise SystemExit('Use a fresh evidence directory; never overwrite verification results')
before = fingerprints()
save('inputs-before.json', before)
save('work.json', {'work': str(WORK), 'sdk': str(WORK / 'sdk')})
save('baseline.json', {
    'head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip(),
    'origin_dev': subprocess.check_output(['git', 'rev-parse', 'origin/dev'], cwd=ROOT, text=True).strip(),
    'version': '1.0.117', 'version_code': 126,
})
commands = [
    ('sdk-immersive', ['python3', '-u', 'scripts/check_immersive_first_chat.py']),
    ('floating-runtime', ['python3', '-u', 'scripts/check_floating_runtime.py', '--sdk', str(WORK / 'sdk')]),
    ('floating-install', ['python3', '-u', 'scripts/check_floating_install.py', '--sdk', str(WORK / 'sdk'), '--work', str(WORK / 'install')]),
    ('floating-header', ['python3', '-u', 'scripts/check_floating_header.py', '--sdk', str(WORK / 'sdk'), '--work', str(WORK / 'header')]),
    ('compose', ['python3', '-u', 'scripts/check_payment_page_sdk.py']),
    ('native', ['python3', '-u', 'scripts/check_floating_native_contracts.py', '--output', str(EVIDENCE / 'native-contracts.json')]),
    ('project-final', ['python3', '-u', 'scripts/check_project.py']),
]
results = []
try:
    for name, command in commands:
        started = datetime.datetime.now(datetime.timezone.utc).isoformat()
        begin = time.monotonic()
        print('RUN', name, flush=True)
        with (EVIDENCE / (name + '.log')).open('w') as log:
            result = subprocess.run(command, cwd=ROOT,
                                    env=dict(os.environ, NICE_CHAT_WORK=str(WORK), PYTHONDONTWRITEBYTECODE='1'),
                                    stdout=log, stderr=subprocess.STDOUT)
        meta = dict(name=name, command=command, exit_code=result.returncode,
                    seconds=round(time.monotonic() - begin, 2), started=started,
                    finished=datetime.datetime.now(datetime.timezone.utc).isoformat())
        save(name + '.result.json', meta)
        results.append(meta)
        print(json.dumps(meta), flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
finally:
    after = fingerprints()
    save('inputs-after.json', after)
    stamp = WORK / 'sdk-input-sha256.json'
    if stamp.is_file():
        shutil.copyfile(stamp, EVIDENCE / 'sdk-input-sha256.json')
    save('summary.json', dict(results=results, input_count=len(before), inputs_unchanged=before == after,
                              all_passed=len(results) == len(commands) and all(row['exit_code'] == 0 for row in results)))
if before != after:
    raise RuntimeError('Inputs changed during final repair verification')
print('PASS all final repair checks; unchanged inputs:', len(before), flush=True)
