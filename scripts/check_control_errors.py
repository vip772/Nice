"""Run production ControlScheduler including nonfatal command/reporter errors; no Android boundary."""
import argparse
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--production-revision', help='compile the scheduler at this Git revision')
options = parser.parse_args()
relative = Path('core/src/main/java/com/nice/mm/core/lifecycle/ControlScheduler.java')
with tempfile.TemporaryDirectory(prefix='nice-control-errors-') as temporary:
    output = Path(temporary)
    production = ROOT / relative
    if options.production_revision:
        revision = subprocess.check_output(
            ['git', 'rev-parse', '--verify', '--end-of-options', options.production_revision + '^{commit}'],
            cwd=ROOT, text=True).strip()
        production = output / 'production/ControlScheduler.java'
        production.parent.mkdir()
        production.write_bytes(subprocess.check_output(['git', 'show', f'{revision}:{relative}'], cwd=ROOT))
        print('Production scheduler: ' + revision, flush=True)
    subprocess.run(['javac', '--release', '17', '-Xlint:all', '-Werror', '-d', str(output),
                    str(production), str(ROOT / 'core/src/test/java/com/nice/mm/core/ControlChecks.java')],
                   check=True)
    subprocess.run(['java', '-ea', '-cp', str(output), 'com.nice.mm.core.ControlChecks'], check=True, timeout=30)
