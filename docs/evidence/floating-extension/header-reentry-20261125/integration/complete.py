"""Finish only the three unverified groups after restoring required KXML; no Gradle/APK/device."""
from pathlib import Path
import datetime
import hashlib
import json
import os
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[5]
OUT = Path(__file__).resolve().parent
WORK = Path(tempfile.mkdtemp(prefix='nice-header-sync-119-completion-'))
BASE = 'b85247ddde6115c3dbfb9e0fb3e8a2de631389b8'


def snapshot():
    return {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
            for folder in ('core', 'runtime', 'script-engine', 'app', 'scripts')
            for p in sorted((ROOT / folder).rglob('*'))
            if p.is_file() and p.suffix in ('.java', '.kt', '.py', '.kts', '.xml', '.pro')
            and 'build' not in p.parts and '__pycache__' not in p.parts}


def save(name, value):
    with (OUT / name).open('x') as stream:
        stream.write(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


assert subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip() == BASE
original = json.loads((OUT / 'summary.json').read_text())
assert original['inputs_unchanged'] and not original['all_passed']
assert [r['name'] for r in original['results']] == ['sdk-immersive', 'floating-header', 'floating-runtime', 'floating-install', 'message-time']
assert all(r['exit_code'] == 0 for r in original['results'][:4])
assert original['results'][-1]['exit_code'] == 1
before = snapshot()
assert before == json.loads((OUT / 'inputs-before.json').read_text())
assert before == json.loads((OUT / 'inputs-after.json').read_text())
dependency = json.loads((OUT / 'kxml-dependency.json').read_text())
assert hashlib.sha256(Path(dependency['cache_path']).read_bytes()).hexdigest() == dependency['sha256']
save('completion-inputs-before.json', before)
save('completion-work.json', {'work': str(WORK), 'message': str(WORK / 'message')})
commands = [
    ('message-time', ['python3', '-u', 'scripts/check_message_details.py']),
    ('compose', ['python3', '-u', 'scripts/check_payment_page_sdk.py']),
    ('project', ['python3', '-u', 'scripts/check_project.py']),
]
results = list(original['results'][:4])
try:
    for name, command in commands:
        print('RUN', name, flush=True)
        env = dict(os.environ, PYTHONDONTWRITEBYTECODE='1')
        if name == 'message-time':
            env['NICE_MESSAGE_WORK'] = str(WORK / 'message')
            assert not (WORK / 'message').exists(), 'Fresh directory prevents deleting any prior SDK output'
        started = datetime.datetime.now(datetime.timezone.utc).isoformat()
        begin = time.monotonic()
        with (OUT / (name + '-completion.log')).open('x') as log:
            result = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
        meta = dict(name=name, command=command, exit_code=result.returncode,
                    seconds=round(time.monotonic() - begin, 2), started=started,
                    finished=datetime.datetime.now(datetime.timezone.utc).isoformat(),
                    log=name + '-completion.log')
        results.append(meta)
        save(name + '-completion.result.json', meta)
        print(json.dumps(meta), flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
finally:
    after = snapshot()
    save('completion-inputs-after.json', after)
    save('completion-summary.json', dict(base=BASE, version='1.0.119', version_code=128,
        results=results, original_run='summary.json',
        retained_failure='message-time.log: missing KXML runtime; restored published artifact without skipping parser smoke',
        input_count=len(before), inputs_unchanged=before == after,
        original_inputs_match=before == json.loads((OUT / 'inputs-before.json').read_text()),
        all_passed=len(results) == 7 and all(row['exit_code'] == 0 for row in results)))
assert before == after, 'Verification inputs changed'
print('PASS all seven integration groups on identical inputs:', len(before), flush=True)
