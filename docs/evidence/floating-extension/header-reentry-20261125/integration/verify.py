"""Fresh verification of 1.0.119 on origin/dev system-time-style, no Gradle/APK/device."""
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
WORK = Path(tempfile.mkdtemp(prefix='nice-header-sync-119-'))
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
before = snapshot()
save('inputs-before.json', before)
save('work.json', {'work': str(WORK), 'sdk': str(WORK / 'sdk')})
remote_paths = subprocess.check_output(['git', 'diff', '--name-only', BASE + '^..' + BASE], cwd=ROOT, text=True).splitlines()
preserved = {}
for path in remote_paths:
    if path in ('AGENTS.md', 'README.md', 'app/build.gradle.kts'):
        continue
    expected = hashlib.sha256(subprocess.check_output(['git', 'show', BASE + ':' + path], cwd=ROOT)).hexdigest()
    assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == expected, path
    preserved[path] = expected
backup = Path('/tmp/nice-header-pre-sync-jvnw08vn')
local_hashes = json.loads((backup / 'hashes.json').read_text())
local_sources = {path: digest for path, digest in local_hashes.items() if path.startswith(('runtime/', 'scripts/'))}
assert len(local_sources) == 7
for path, digest in local_sources.items():
    assert hashlib.sha256((ROOT / path).read_bytes()).hexdigest() == digest, path
save('preservation.json', {'base': BASE, 'remote_changed_files': len(remote_paths),
    'remote_preserved': preserved, 'local_preserved_sources': local_sources,
    'intentional_metadata_updates': ['AGENTS.md', 'README.md', 'app/build.gradle.kts'],
    'backup': str(backup), 'merge': 'fetch then merge --ff-only origin/dev; no stash/reset'})
commands = [
    ('sdk-immersive', ['python3', '-u', 'scripts/check_immersive_first_chat.py']),
    ('floating-header', ['python3', '-u', 'scripts/check_floating_header.py', '--sdk', str(WORK / 'sdk'), '--work', str(WORK / 'header')]),
    ('floating-runtime', ['python3', '-u', 'scripts/check_floating_runtime.py', '--sdk', str(WORK / 'sdk')]),
    ('floating-install', ['python3', '-u', 'scripts/check_floating_install.py', '--sdk', str(WORK / 'sdk'), '--work', str(WORK / 'install')]),
    ('message-time', ['python3', '-u', 'scripts/check_message_details.py']),
    ('compose', ['python3', '-u', 'scripts/check_payment_page_sdk.py']),
    ('project', ['python3', '-u', 'scripts/check_project.py']),
]
results = []
try:
    for name, command in commands:
        print('RUN', name, flush=True)
        env = dict(os.environ, NICE_CHAT_WORK=str(WORK), PYTHONDONTWRITEBYTECODE='1')
        if name == 'message-time':
            env['NICE_MESSAGE_WORK'] = str(WORK / 'message')
            assert not (WORK / 'message').exists(), 'Use a fresh message test directory'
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
    save('summary.json', dict(base=BASE, version='1.0.119', version_code=128, results=results,
        input_count=len(before), inputs_unchanged=before == after,
        all_passed=len(results) == len(commands) and all(row['exit_code'] == 0 for row in results)))
assert before == after, 'Current verification inputs changed'
print('PASS all seven integration groups; unchanged inputs:', len(before), flush=True)
