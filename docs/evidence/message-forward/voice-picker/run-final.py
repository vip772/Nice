"""Run the allowed final checks and bind results to stable non-document inputs; no Gradle/APK."""
from pathlib import Path
import concurrent.futures
import datetime
import hashlib
import json
import os
import subprocess

root = Path('/root/Nice')
evidence = Path(__file__).resolve().parent / 'final'
evidence.mkdir(exist_ok=True)

def save(name, data):
    (evidence / name).write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n')

def snapshot():
    names = subprocess.check_output(['git', 'ls-files', '--cached', '--others', '--exclude-standard', '-z'], cwd=root).decode().split('\0')
    return {name: hashlib.sha256((root / name).read_bytes()).hexdigest() for name in sorted(set(names))
            if name and (root / name).is_file() and not name.startswith('docs/') and not name.endswith('.md')}

before = snapshot()
save('inputs-before.json', before)
checks = [
    ('forward', 'scripts/check_forward.py'),
    ('compose', 'scripts/check_payment_page_sdk.py'),
    ('project', 'scripts/check_project.py'),
    ('provider', 'scripts/check_forward_provider.py'),
    ('contacts-sql', 'scripts/check_forward_contacts_sql.py'),
    ('avatar', 'scripts/check_forward_avatar.py'),
    ('host-audit', 'docs/evidence/message-forward/voice-picker/host-3180-audit.py'),
]

def run(item):
    name, script = item
    command = ['python3', '-u', script]
    env = dict(os.environ, PYTHONDONTWRITEBYTECODE='1', NICE_FORWARD_WORK='/tmp/nice-forward-voice-picker-delivery-work')
    record = dict(name=name, command=command, started_at=datetime.datetime.now(datetime.timezone.utc).isoformat(), log=name + '.log')
    with (evidence / (name + '.log')).open('w') as log:
        try:
            record['exit_code'] = subprocess.run(command, cwd=root, stdout=log, stderr=subprocess.STDOUT, env=env, timeout=420).returncode
        except subprocess.TimeoutExpired:
            record['exit_code'] = 124
            log.write('\nFinal check timed out after 420 seconds\n')
    record['finished_at'] = datetime.datetime.now(datetime.timezone.utc).isoformat()
    save(name + '.json', record)
    return record

with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    results = list(pool.map(run, checks))
after = snapshot()
save('inputs-after.json', after)
save('results.json', dict(checks=results, inputs_count=len(before), inputs_unchanged=before == after,
                          all_passed=all(item['exit_code'] == 0 for item in results),
                          platform='SDK/API102/Compose, JVM and SQLite fixtures, static only; no Gradle/APK/R8/ART/device/performance'))