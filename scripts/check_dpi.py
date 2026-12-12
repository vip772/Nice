"""DPI production installer/resource-manager regression against explicit Android/WeChat/API dispatch doubles.
Requires a separate current-source SDK/API102 compilation directory; this never builds an APK.
"""
from pathlib import Path
import argparse
import json
import subprocess
import tempfile
from dpi_fixtures import FIXTURES
from dpi_child_fixtures import FIXTURES as CHILD_FIXTURES
from dpi_sizing_fixtures import FIXTURES as SIZING_FIXTURES
FIXTURES = {**FIXTURES, **CHILD_FIXTURES, **SIZING_FIXTURES}

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
args = parser.parse_args()
metadata = json.loads((args.sdk_classes / 'validation.json').read_text())
assert not metadata['changed_inputs'], 'SDK inputs changed during compilation'
assert (args.sdk_classes / 'runtime/com/nice/mm/runtime/RuntimeServices.class').is_file()
with tempfile.TemporaryDirectory(prefix='nice-dpi-check-') as tmp:
    output = Path(tmp)
    doubles = []
    for name, content in FIXTURES.items():
        path = output / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content + '\n')
        doubles.append(path)
    sources = list((ROOT / 'core/src/main/java').rglob('*.java'))
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    # Recompile the real managers and target callbacks from this worktree, not a Git revision.
    sources += [runtime / 'RuntimeServices.java', runtime / 'HostChildRuntime.java', *runtime.glob('Shared*.java')]
    sources += [runtime / 'platform/HostRecoverySignals.java', runtime / 'config/ConfigConnectionReceiver.java']
    sources += list((runtime / 'host/dpi').glob('*.java'))
    sources += list((runtime / 'features/dpi').glob('*.java'))
    sources += list((ROOT / 'scripts/fixtures/dpi').glob('*.java'))
    cp = ':'.join(map(str, [output, args.sdk_classes / "runtime", *metadata['dependencies']]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp,
                    *map(str, sources + doubles)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.DpiSizingChecks'], check=True, timeout=60)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.DpiStartupChecks'], check=True, timeout=60)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.DpiRuntimeChecks'], check=True, timeout=60)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.DpiChildChecks'], check=True, timeout=60)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.DpiXwebChecks'], check=True, timeout=60)
print('PASS current-source DPI installer, native dispatch doubles, schema and budgets; no Android/ART/real visual or performance acceptance')
