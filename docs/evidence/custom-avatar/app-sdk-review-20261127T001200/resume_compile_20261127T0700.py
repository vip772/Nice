"""Recover the interrupted compile in fresh directories, preserving all prior evidence.

The old job no longer exists, no compiler process remains, no return code was
published and its retained SDK has zero production .class files. It is not reusable.
Use the already read original full-check driver without weakening any guard.
"""
from pathlib import Path
from datetime import datetime
import importlib.util
import json
import os
import subprocess
import sys

HERE = Path(__file__).resolve().parent
ROOT = HERE.parents[3]
REPORT = HERE / 'recovery-20261127T0700'
WORK = Path('/tmp/nice-avatar-app-sdk-20261127T0700')
OLD = HERE / 'current-locked-attempt-sdk37-cache'
JOURNAL = HERE / 'recovery-20261127T0700-commands.jsonl'


def stamp():
    return datetime.now().astimezone().isoformat()


def main():
    assert not REPORT.exists() and not WORK.exists(), 'Never overwrite prior evidence or compiler output'
    old_sdk = Path('/tmp/nice-avatar-app-sdk-20261127T0023/sdk')
    old_class_count = sum(1 for _ in old_sdk.rglob('*.class'))
    assert old_class_count == 0, 'Old output appeared; inspect before resuming'
    assert not (OLD / 'result.json').exists(), 'A result appeared; inspect rather than repeat compilation'
    receipt = {'time': stamp(), 'previousJobId': 'bash-ef168b05fe484bcd', 'previousJobLookup': 'unknown job on continuation', 'compilerProcessesObserved': 0, 'previousLogBytes': (HERE / 'current-sdk37-cache-compile.log').stat().st_size, 'previousReturnCode': None, 'previousResultExists': False, 'previousProductionClassCount': old_class_count, 'status': 'interrupted; no success or failure exit code can be inferred', 'recoveryReason': 'No complete compiler output exists for permitted avatar-only incremental compilation', 'newWork': str(WORK), 'newReport': str(REPORT)}
    with (HERE / 'interrupted-compile-20261127T0700.json').open('x') as stream:
        json.dump(receipt, stream, ensure_ascii=False, indent=2)
        stream.write('\n')
    journal = JOURNAL.open('x', buffering=1)
    def audit(event, args):
        if event == 'subprocess.Popen':
            journal.write(json.dumps({'time': stamp(), 'executable': str(args[0]), 'argv': list(map(str, args[1])), 'cwd': str(args[2]) if args[2] else None}, ensure_ascii=False) + '\n')
            journal.flush()
            os.fsync(journal.fileno())
    sys.addaudithook(audit)
    spec = importlib.util.spec_from_file_location('avatar_complete_compile_recovery', HERE / 'compile_current_locked.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.REPORT = REPORT
    module.WORK = WORK
    module.SDK = WORK / 'sdk'
    original_snapshot = module.snapshot
    module.snapshot = lambda paths: original_snapshot([*paths, Path(__file__).resolve()])
    print('RECOVERY START', stamp(), 'fresh output', str(module.SDK), flush=True)
    result = module.main()
    print('RECOVERY END', stamp(), 'exit', result, flush=True)
    journal.close()
    return result


if __name__ == '__main__':
    sys.exit(main())
