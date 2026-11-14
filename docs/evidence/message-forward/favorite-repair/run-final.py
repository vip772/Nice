"""Allowed final SDK/JVM/static checks with fixed input hashes; never invokes Gradle or APK build."""
from pathlib import Path
import concurrent.futures
import datetime
import hashlib
import json
import os
import subprocess
import sys

root = Path(__file__).resolve().parents[4]
folder = Path(__file__).resolve().parent
evidence = folder / 'final'
evidence.mkdir(exist_ok=True)
def save(name, data):
    (evidence / name).write_text(json.dumps(data, ensure_ascii=False, indent=2) + '\n')
def snapshot():
    names = subprocess.check_output(['git', 'ls-files', '--cached', '--others', '--exclude-standard', '-z'], cwd=root).decode().split('\0')
    selected = {name for name in names if name and not name.startswith('docs/') and not name.endswith('.md')}
    selected.update(str(path.relative_to(root)) for path in (folder/'host-3180-audit.py', folder/'run-final.py', folder/'native-body-review.json'))
    return {name: hashlib.sha256((root/name).read_bytes()).hexdigest() for name in sorted(selected) if (root/name).is_file()}
checks = [('forward', 'scripts/check_forward.py'), ('swipe', 'scripts/check_swipe_quote.py'),
          ('project', 'scripts/check_project.py'), ('host-audit', str((folder/'host-3180-audit.py').relative_to(root)))]
before = snapshot()
save('inputs-before.json', before)
def run(item):
    name, script = item
    command = ['python3', '-u', script]
    record = dict(name=name, command=command, started_at=datetime.datetime.now(datetime.timezone.utc).isoformat(), log=name+'.log')
    env = dict(os.environ, PYTHONDONTWRITEBYTECODE='1', NICE_FORWARD_WORK='/tmp/nice-favorite-final-work')
    with (evidence/(name+'.log')).open('w') as log:
        try: record['exit_code'] = subprocess.run(command, cwd=root, stdout=log, stderr=subprocess.STDOUT, env=env, timeout=600).returncode
        except subprocess.TimeoutExpired:
            record['exit_code'] = 124
            log.write('\nCheck exceeded 600 seconds\n')
    record['finished_at'] = datetime.datetime.now(datetime.timezone.utc).isoformat()
    save(name+'.json', record)
    print(name, 'exit', record['exit_code'], flush=True)
    return record
with concurrent.futures.ThreadPoolExecutor(max_workers=2) as pool:
    results = list(pool.map(run, checks))
after = snapshot()
save('inputs-after.json', after)
passed = before == after and all(item['exit_code'] == 0 for item in results)
save('results.json', dict(checks=results, inputs_count=len(before), inputs_unchanged=before == after, all_passed=passed,
                          platform='SDK/API102/JVM/static and real DEX declarations only; no Gradle/APK/R8/ART/device/performance acceptance'))
print('PASS fixed-input final checks' if passed else 'FAIL final checks', len(before), 'inputs', flush=True)
sys.exit(0 if passed else 1)
