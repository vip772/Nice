"""Run the new separated-header regression against the actual 1.0.116 source."""
from pathlib import Path
import datetime
import hashlib
import json
import os
import subprocess
import tempfile
import time

ROOT = Path(__file__).resolve().parents[4]
EVIDENCE = Path(__file__).resolve().parent
BASE = '460b859c1bf6a41301eccd312ce5d63c5a623565'
SOURCE = 'runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingChatHeader.kt'
LOG = EVIDENCE / 'header-before.log'
RESULT = EVIDENCE / 'header-before.result.json'
assert not LOG.exists() and not RESULT.exists(), 'Never overwrite earlier control evidence'
sdk = Path(json.loads((EVIDENCE / 'final-rerun/work.json').read_text())['sdk'])
old = subprocess.check_output(['git', 'show', BASE + ':' + SOURCE], cwd=ROOT)
started = datetime.datetime.now(datetime.timezone.utc).isoformat()
begin = time.monotonic()
with tempfile.TemporaryDirectory(prefix='nice-floating-header-before-') as temporary:
    work = Path(temporary)
    old_source = work / 'FloatingChatHeader.kt'
    old_source.write_bytes(old)
    command = ['python3', '-u', 'scripts/check_floating_header.py', '--sdk', str(sdk),
               '--header-source', str(old_source), '--work', str(work / 'checks')]
    with LOG.open('x') as output:
        process = subprocess.run(command, cwd=ROOT, env=dict(os.environ, PYTHONDONTWRITEBYTECODE='1'),
                                 stdout=output, stderr=subprocess.STDOUT)
text = LOG.read_text()
expected = process.returncode != 0 and 'PASS actual header default/integrated/separated/invalid style transitions' in text and 'Native left replacement rebuilds through registered detach callbacks without reapply or geometry change' in text
RESULT.write_text(json.dumps(dict(command=command, baseline=BASE, source=SOURCE,
                                 source_sha256=hashlib.sha256(old).hexdigest(), exit_code=process.returncode,
                                 expected_failure=expected, started=started,
                                 finished=datetime.datetime.now(datetime.timezone.utc).isoformat(),
                                 seconds=round(time.monotonic() - begin, 2)), indent=2) + '\n')
assert expected, 'Old header did not fail at the expected native-part replacement assertion'
print('PASS negative control: actual old header handles explicit separated layout, then fails the registered-detach replacement assertion', flush=True)
