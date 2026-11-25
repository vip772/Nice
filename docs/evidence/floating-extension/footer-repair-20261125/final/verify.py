"""Frozen working-tree verification for Footer recovery/fade/first-color repair; no Gradle/APK/device."""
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
OUT = Path(__file__).resolve().parent
BASE = 'f24d2791738c30014ac36538f7479c5803cd3941'
WORK = Path(tempfile.mkdtemp(prefix='nice-footer-repair-final-'))


def snapshot():
    inputs = {str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
              for folder in ('core', 'runtime', 'script-engine', 'app', 'scripts')
              for p in sorted((ROOT / folder).rglob('*'))
              if p.is_file() and p.suffix in ('.java', '.kt', '.py', '.kts', '.xml', '.pro')
              and 'build' not in p.parts and '__pycache__' not in p.parts}
    inputs.update({str(p.relative_to(ROOT)): hashlib.sha256(p.read_bytes()).hexdigest()
                   for p in sorted(OUT.glob('*.py'))})
    return inputs


def save(name, value):
    with (OUT / name).open('x', encoding='utf-8') as stream:
        stream.write(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


assert subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip() == BASE
before = snapshot()
save('inputs-before.json', before)
save('work.json', {'work': str(WORK), 'sdk': str(WORK / 'sdk')})
commands = [
    ('sdk-immersive', ['python3', '-u', 'scripts/check_immersive_first_chat.py']),
    ('floating-install', ['python3', '-u', 'scripts/check_floating_install.py', '--sdk', str(WORK / 'sdk'), '--work', str(WORK / 'install')]),
    ('floating-header', ['python3', '-u', 'scripts/check_floating_header.py', '--sdk', str(WORK / 'sdk'), '--work', str(WORK / 'header')]),
    ('floating-runtime', ['python3', '-u', 'scripts/check_floating_runtime.py', '--sdk', str(WORK / 'sdk')]),
    ('host-recovery', ['python3', '-u', 'scripts/check_host_recovery_signals.py']),
    ('database-startup', ['python3', '-u', 'scripts/check_host_database_startup.py']),
    ('recovery-consumers', ['python3', '-u', str(OUT / 'recovery-consumers.py'), '--sdk', str(WORK / 'sdk')]),
    ('native-contracts', ['python3', '-u', 'scripts/check_floating_native_contracts.py', '--output', str(OUT / 'native-contracts.json')]),
    ('project', ['python3', '-u', 'scripts/check_project.py']),
]
results = []
try:
    for name, command in commands:
        assert snapshot() == before, 'Inputs changed before ' + name
        print('RUN', name, flush=True)
        env = dict(os.environ, NICE_CHAT_WORK=str(WORK), PYTHONDONTWRITEBYTECODE='1')
        started = datetime.datetime.now(datetime.timezone.utc).isoformat()
        begin = time.monotonic()
        with (OUT / (name + '.log')).open('x') as log:
            result = subprocess.run(command, cwd=ROOT, env=env, stdout=log, stderr=subprocess.STDOUT)
        meta = dict(name=name, command=command, exit_code=result.returncode,
                    seconds=round(time.monotonic() - begin, 2), started=started,
                    finished=datetime.datetime.now(datetime.timezone.utc).isoformat())
        results.append(meta)
        save(name + '.result.json', meta)
        print(json.dumps(meta), flush=True)
        if result.returncode:
            raise SystemExit(result.returncode)
finally:
    after = snapshot()
    save('inputs-after.json', after)
    stamp = WORK / 'sdk-input-sha256.json'
    if stamp.is_file():
        shutil.copyfile(stamp, OUT / 'sdk-input-sha256.json')
    if (WORK / 'install/input-sha256.json').is_file():
        shutil.copyfile(WORK / 'install/input-sha256.json', OUT / 'installer-input-sha256.json')
    save('summary.json', dict(base=BASE, version='1.0.119', version_code=128, results=results,
        input_count=len(before), inputs_unchanged=before == after,
        all_passed=len(results) == len(commands) and all(row['exit_code'] == 0 for row in results)))
assert before == after, 'Current verification inputs changed'
print('PASS nine final groups, including full Monet in project; unchanged inputs:', len(before), flush=True)
