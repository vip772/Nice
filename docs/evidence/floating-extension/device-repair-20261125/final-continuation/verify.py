"""Resume only checks missing after 1.0.117 final-rerun was interrupted."""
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
PREVIOUS = EVIDENCE.parent / 'final-rerun'
WORK = Path(tempfile.mkdtemp(prefix='nice-floating-device-resume-'))


def fingerprints():
    return {str(path.relative_to(ROOT)): hashlib.sha256(path.read_bytes()).hexdigest()
            for folder in ('core', 'runtime', 'script-engine', 'app', 'scripts')
            for path in sorted((ROOT / folder).rglob('*'))
            if path.is_file() and path.suffix in ('.java', '.kt', '.py', '.kts', '.xml', '.pro')
            and 'build' not in path.parts and '__pycache__' not in path.parts}


def save(name, value):
    target = EVIDENCE / name
    if target.exists():
        raise RuntimeError('Refusing to overwrite evidence: ' + str(target))
    target.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n')


before = fingerprints()
assert before == json.loads((PREVIOUS / 'inputs-before.json').read_text()), 'Frozen inputs changed'
previous_work = Path(json.loads((PREVIOUS / 'work.json').read_text())['work'])
sdk = previous_work / 'sdk'
assert (sdk / 'com/nice/mm/runtime/RuntimeServices.class').is_file()
sdk_inputs = json.loads((previous_work / 'sdk-input-sha256.json').read_text())
assert all(Path(name).is_file() and hashlib.sha256(Path(name).read_bytes()).hexdigest() == value
           for name, value in sdk_inputs.items()), 'Retained SDK source/dependency inputs changed'
retained = [json.loads((PREVIOUS / (name + '.result.json')).read_text())
            for name in ('sdk-immersive', 'floating-runtime', 'floating-install')]
assert all(row['exit_code'] == 0 for row in retained)
save('inputs-before.json', before)
save('work.json', {'work': str(WORK), 'sdk': str(sdk), 'retained_results': '../final-rerun',
                   'sdk_source_and_dependency_hashes_verified': len(sdk_inputs)})
save('recovery.json', {
    'checked_at': datetime.datetime.now(datetime.timezone.utc).isoformat(),
    'previous_batch': '../final-rerun',
    'completed_groups': [row['name'] for row in retained],
    'interrupted_group': 'floating-header',
    'observation': 'No verifier/compiler remained; header log was empty and no header result or batch summary existed.',
    'action': 'Keep original evidence untouched, reuse successful groups after input validation, run four missing checks into fresh evidence/output directories.'
})
shutil.copyfile(previous_work / 'sdk-input-sha256.json', EVIDENCE / 'sdk-input-sha256.json')
commands = [
    ('floating-header', ['python3', '-u', 'scripts/check_floating_header.py', '--sdk', str(sdk), '--work', str(WORK / 'header')]),
    ('compose', ['python3', '-u', 'scripts/check_payment_page_sdk.py']),
    ('native', ['python3', '-u', 'scripts/check_floating_native_contracts.py', '--output', str(EVIDENCE / 'native-contracts.json')]),
    ('project-final', ['python3', '-u', 'scripts/check_project.py']),
]
results = []
try:
    for name, command in commands:
        print('RUN', name, flush=True)
        started = datetime.datetime.now(datetime.timezone.utc).isoformat()
        begin = time.monotonic()
        with (EVIDENCE / (name + '.log')).open('x') as log:
            result = subprocess.run(command, cwd=ROOT, env=dict(os.environ, NICE_CHAT_WORK=str(previous_work),
                                     PYTHONDONTWRITEBYTECODE='1'), stdout=log, stderr=subprocess.STDOUT)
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
    save('summary.json', dict(retained_results=retained, results=results,
                              retained_evidence='../final-rerun', input_count=len(before),
                              inputs_unchanged=before == after,
                              all_passed=len(results) == len(commands) and all(row['exit_code'] == 0 for row in results)))
assert before == after, 'Inputs changed during continuation'
print('PASS all seven final groups; frozen inputs:', len(before), flush=True)
