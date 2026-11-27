"""Foreground recovery after two unreported background interruptions; no guard bypass.

Use the original complete checker, verified offline dependency lock, original JVM
heap and all compiler flags. No prior SDK directory contains reusable .class output.
This wrapper records subprocess start events durably before waiting for each one.
"""
from pathlib import Path
from datetime import datetime
import importlib.util
import json
import os
import sys

HERE = Path(__file__).resolve().parent
REPORT = HERE / 'foreground-20261127T0925'
WORK = Path('/tmp/nice-avatar-app-sdk-20261127T0925')


def main():
    assert not REPORT.exists() and not WORK.exists(), 'Refuse overwriting existing evidence/output'
    with (HERE / 'foreground-recovery-reason-20261127T0925.json').open('x') as stream:
        json.dump({'time': datetime.now().astimezone().isoformat(), 'priorJobs': ['bash-ef168b05fe484bcd', 'bash-4b83583a1d154691'], 'status': 'Both job ids unknown after continuation; neither process nor return code/result nor production class output remains', 'observedExitCodes': [None, None], 'cause': 'Not established; kernel/cgroup diagnostics unavailable; do not claim OOM', 'recovery': 'Run complete original checker in foreground once; no active compiler or reusable output was found', 'work': str(WORK)}, stream, ensure_ascii=False, indent=2)
        stream.write('\n')
    journal = (HERE / 'foreground-20261127T0925-commands.jsonl').open('x', buffering=1)
    def audit(event, args):
        if event == 'subprocess.Popen':
            journal.write(json.dumps({'time': datetime.now().astimezone().isoformat(), 'executable': str(args[0]), 'argv': list(map(str, args[1])), 'cwd': str(args[2]) if args[2] else None}) + '\n')
            journal.flush()
            os.fsync(journal.fileno())
    sys.addaudithook(audit)
    spec = importlib.util.spec_from_file_location('avatar_full_foreground', HERE / 'compile_current_locked.py')
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    module.REPORT = REPORT
    module.WORK = WORK
    module.SDK = WORK / 'sdk'
    original_snapshot = module.snapshot
    module.snapshot = lambda paths: original_snapshot([*paths, Path(__file__).resolve()])
    print('FOREGROUND START', datetime.now().astimezone().isoformat(), flush=True)
    code = module.main()
    print('FOREGROUND END', datetime.now().astimezone().isoformat(), 'EXIT', code, flush=True)
    journal.close()
    return code


if __name__ == '__main__':
    sys.exit(main())
