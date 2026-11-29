"""Record one frozen project-check invocation; no Gradle/APK/device operations."""
from pathlib import Path
from datetime import datetime
import hashlib
import importlib.util
import json
import os
import subprocess
import sys

ROOT = Path('/root/Nice')
import argparse
parser = argparse.ArgumentParser()
parser.add_argument('--work', type=Path, required=True)
WORK = parser.parse_args().work.resolve()
WORK.mkdir(parents=True, exist_ok=True)
spec = importlib.util.spec_from_file_location('notification_final_verification', ROOT / 'docs/evidence/custom-notification-port-20261129/run_verification.py')
verification = importlib.util.module_from_spec(spec)
spec.loader.exec_module(verification)

def write(name, value):
    with (WORK / name).open('x') as stream:
        stream.write(json.dumps(value, ensure_ascii=False, indent=2) + '\n')

before = verification.snapshot(['project'])
write('inputs-before-project.json', before)
command = [sys.executable, '-B', '-u', str(ROOT / 'scripts/check_project.py')]
receipt = {'command': command, 'cwd': str(ROOT), 'startedAt': datetime.now().astimezone().isoformat(), 'exitCode': None, 'log': str(WORK / 'project.log')}
print('START project', receipt['startedAt'], flush=True)
try:
    with (WORK / 'project.log').open('x') as output:
        result = subprocess.run(command, cwd=ROOT, stdout=output, stderr=subprocess.STDOUT, timeout=900,
                                env={**os.environ, 'PYTHONDONTWRITEBYTECODE': '1', 'PYTHONUNBUFFERED': '1'})
    receipt['exitCode'] = result.returncode
except subprocess.TimeoutExpired:
    receipt.update(exitCode=124, error='TIMEOUT')
except Exception as error:
    receipt.update(exitCode=125, error=type(error).__name__)
receipt['finishedAt'] = datetime.now().astimezone().isoformat()
after = verification.snapshot(['project'])
write('inputs-after-project.json', after)
drift = sorted(name for name in before.keys() | after.keys() if before.get(name) != after.get(name))
result = {'status': 'PASS' if receipt['exitCode'] == 0 and not drift else 'FAIL', 'commands': [receipt],
          'inputCount': len(before), 'drift': drift,
          'runnerSha256': hashlib.sha256(Path(__file__).read_bytes()).hexdigest(),
          'scope': 'Current worktree full check_project.py entrypoint, source guardrails and production core/JVM behavior; no Gradle/APK, ART, system notifications, UI pixels or long-term performance claim.'}
write('project-result.json', result)
print('RESULT project', result['status'], 'EXIT', receipt['exitCode'], 'inputs', len(before), 'drift', drift, flush=True)
raise SystemExit(0 if result['status'] == 'PASS' else 1)
