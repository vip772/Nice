"""Continue the interrupted batch, retaining the original failure and five unaffected successes.
Only the database fixture changed; production/compiler/first-five test inputs must still match.
No Gradle, APK construction, device action or CI tracking.
"""
from pathlib import Path
import datetime
import hashlib
import json
import os
import subprocess
import time

ROOT = Path(__file__).resolve().parents[5]
PRIOR = Path(__file__).resolve().parent
OUT = PRIOR / 'continued'
BASE = 'f24d2791738c30014ac36538f7479c5803cd3941'
FIXTURE = 'scripts/fixtures/database-startup/platform.py'
RUNNER = str(Path(__file__).resolve().relative_to(ROOT))


def digest(path):
    return hashlib.sha256(path.read_bytes()).hexdigest()


def snapshot():
    values = {str(p.relative_to(ROOT)): digest(p)
              for folder in ('core', 'runtime', 'script-engine', 'app', 'scripts')
              for p in sorted((ROOT / folder).rglob('*'))
              if p.is_file() and p.suffix in ('.java', '.kt', '.py', '.kts', '.xml', '.pro')
              and 'build' not in p.parts and '__pycache__' not in p.parts}
    values.update({str(p.relative_to(ROOT)): digest(p) for p in sorted(PRIOR.glob('*.py'))})
    return values


def save(name, value):
    with (OUT / name).open('x', encoding='utf-8') as stream:
        stream.write(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


assert subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=ROOT, text=True).strip() == BASE
old = json.loads((PRIOR / 'inputs-before.json').read_text())
assert old == json.loads((PRIOR / 'inputs-after.json').read_text())
before = snapshot()
changed = sorted(n for n, h in old.items() if before.get(n) != h)
added = sorted(set(before) - set(old))
assert changed == [FIXTURE], changed
assert added == [RUNNER], added
prior = json.loads((PRIOR / 'summary.json').read_text())
assert prior['inputs_unchanged'] and not prior['all_passed']
assert [r['name'] for r in prior['results']] == ['sdk-immersive', 'floating-install', 'floating-header', 'floating-runtime', 'host-recovery', 'database-startup']
assert all(r['exit_code'] == 0 for r in prior['results'][:5])
assert prior['results'][5]['exit_code'] == 1
stamp = json.loads((PRIOR / 'sdk-input-sha256.json').read_text())
assert all(Path(n).is_file() and digest(Path(n)) == h for n, h in stamp.items()), 'SDK production/dependency drift'
WORK = Path(json.loads((PRIOR / 'work.json').read_text())['work'])
sdk = WORK / 'sdk'
assert (sdk / 'com/nice/mm/runtime/HostRuntime.class').is_file()
assert (sdk / 'com/nice/mm/runtime/host/floating/FloatingFooterRecovery.class').is_file()
OUT.mkdir()  # Refuse to overwrite a previous continuation.
save('inputs-before.json', before)
save('reuse-proof.json', dict(original='final/summary.json', changed=changed, added=added,
    original_inputs_unchanged=True, sdk_input_count=len(stamp), sdk_inputs_match=True,
    sdk=str(sdk), meaning='First five results retained for byte-identical production and their test inputs; only database-specific fixture and this continuation runner differ. Original database compilation failure remains unchanged.'))
commands = [
    ('database-startup', ['python3', '-u', 'scripts/check_host_database_startup.py']),
    ('recovery-consumers', ['python3', '-u', str(PRIOR / 'recovery-consumers.py'), '--sdk', str(sdk)]),
    ('native-contracts', ['python3', '-u', 'scripts/check_floating_native_contracts.py', '--output', str(OUT / 'native-contracts.json')]),
    ('project', ['python3', '-u', 'scripts/check_project.py']),
]
results = [dict(r, reused_from='final/' + r['name'] + '.result.json') for r in prior['results'][:5]]
try:
    for name, command in commands:
        assert snapshot() == before, 'Inputs changed before ' + name
        print('RUN', name, flush=True)
        started = datetime.datetime.now(datetime.timezone.utc).isoformat()
        begin = time.monotonic()
        with (OUT / (name + '.log')).open('x') as stream:
            result = subprocess.run(command, cwd=ROOT,
                env=dict(os.environ, PYTHONDONTWRITEBYTECODE='1'), stdout=stream, stderr=subprocess.STDOUT)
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
    save('summary.json', dict(base=BASE, version='1.0.119', version_code=128, results=results,
        input_count=len(before), inputs_unchanged=before == after,
        reused_groups=5, rerun_groups=len(results) - 5,
        all_passed=len(results) == 9 and before == after and all(r['exit_code'] == 0 for r in results)))
assert before == after, 'Continuation verification inputs changed'
print('PASS nine groups: five SHA256-verified unaffected results and four continued groups; unchanged inputs:', len(before), flush=True)
