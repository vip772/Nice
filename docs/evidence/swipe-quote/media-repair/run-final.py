"""Allowed final swipe media checks, tied to unchanged source and verification inputs; no APK."""
from pathlib import Path
import concurrent.futures
import datetime
import hashlib
import json
import os
import subprocess

root = Path(__file__).resolve().parents[4]
evidence = Path(__file__).resolve().parent / 'final'
evidence.mkdir(exist_ok=True)

def save(name, value):
    (evidence / name).write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

def snapshot():
    names = subprocess.check_output(['git', 'ls-files', '--cached', '--others', '--exclude-standard', '-z'], cwd=root).decode().split('\0')
    return {name: hashlib.sha256((root / name).read_bytes()).hexdigest() for name in sorted(set(names))
            if name and (root / name).is_file() and not name.endswith('.md')
            and (not name.startswith('docs/') or name in {
                'docs/evidence/swipe-quote/media-repair/host-3180-audit.py',
                'docs/evidence/swipe-quote/media-repair/run-final.py',
                'docs/evidence/swipe-quote/host-3180-inventory.json',
            })}

before = snapshot()
save('inputs-before.json', before)
checks = [
    ('swipe', 'scripts/check_swipe_quote.py'),
    ('forward', 'scripts/check_forward.py'),
    ('project', 'scripts/check_project.py'),
    ('host-audit', 'docs/evidence/swipe-quote/media-repair/host-3180-audit.py'),
]

def run(item):
    name, script = item
    command = ['python3', '-u', script]
    env = dict(os.environ, PYTHONDONTWRITEBYTECODE='1',
               NICE_SWIPE_WORK='/tmp/nice-swipe-media-final-work',
               NICE_FORWARD_WORK='/tmp/nice-swipe-media-forward-final-work')
    record = dict(name=name, command=command, started_at=datetime.datetime.now(datetime.timezone.utc).isoformat(), log=name + '.log')
    with (evidence / record['log']).open('w') as log:
        try:
            record['exit_code'] = subprocess.run(command, cwd=root, env=env, stdout=log, stderr=subprocess.STDOUT, timeout=420).returncode
        except subprocess.TimeoutExpired:
            record['exit_code'] = 124
            log.write('\nFinal check exceeded 420 seconds\n')
    record['finished_at'] = datetime.datetime.now(datetime.timezone.utc).isoformat()
    save(name + '.json', record)
    return record

with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    results = list(pool.map(run, checks))
after = snapshot()
save('inputs-after.json', after)
passed = before == after and all(item['exit_code'] == 0 for item in results)
summary = dict(checks=results, inputs_count=len(before), inputs_unchanged=before == after, all_passed=passed,
               platform='SDK/API102 and JVM fixtures, source guardrails and read-only host DEX; no Gradle/APK/R8/ART/device/performance acceptance')
save('results.json', summary)
print(json.dumps(summary, ensure_ascii=False), flush=True)
raise SystemExit(0 if passed else 1)