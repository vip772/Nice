"""Final current-tree checks for footer parameter recovery and exterior-only shadows.
No Gradle, APK build, phone operations or CI polling. Explicit JVM platform bodies.
"""
from pathlib import Path
import argparse
import datetime
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[4]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--output', required=True, type=Path)
a = p.parse_args()
OUT = a.output.resolve()
OUT.mkdir(parents=True, exist_ok=True)
BASE = 'd7f308c93592e882812f3df304c576a0a1560a03'
WORK = Path(tempfile.mkdtemp(prefix='nice-footer-parameter-final-'))


def snapshot():
    return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
            for folder in ('core', 'runtime', 'script-engine', 'app', 'scripts')
            for path in sorted((ROOT / folder).rglob('*'))
            if path.is_file() and path.suffix in ('.java', '.kt', '.py', '.kts', '.xml', '.pro')
            and 'build' not in path.parts and '__pycache__' not in path.parts}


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
    ('floating-runtime', ['python3', '-u', 'scripts/check_floating_runtime.py', '--sdk', str(WORK / 'sdk')]),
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
    for source, name in [(WORK / 'sdk-input-sha256.json', 'sdk-input-sha256.json'),
                         (WORK / 'install/input-sha256.json', 'installer-input-sha256.json')]:
        if source.is_file():
            shutil.copyfile(source, OUT / name)
    save('summary.json', dict(base=BASE, version='1.0.119', version_code=128, results=results,
         input_count=len(before), inputs_unchanged=before == after,
         all_passed=len(results) == len(commands) and all(row['exit_code'] == 0 for row in results)))
assert before == after, 'Verification inputs changed'
print('PASS five final groups with unchanged working-tree inputs:', len(before), flush=True)
