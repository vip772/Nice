"""Production hot-update installer, lifecycle, DPI coexistence and private-process tests.
Native DexKit, Android/Binder and API102 dispatch are explicit doubles; no APK/ART claims.
"""
from pathlib import Path
import argparse
from sdk_validation import load_sdk
import subprocess
import tempfile
from dpi_fixtures import FIXTURES as DPI
from dpi_child_fixtures import FIXTURES as CHILD
from dpi_sizing_fixtures import FIXTURES as SIZING
from hot_update_fixtures import FIXTURES as HOT
ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
args = parser.parse_args()
classes, dependencies = load_sdk(args.sdk_classes)
with tempfile.TemporaryDirectory(prefix='nice-hot-update-') as tmp:
    output = Path(tmp)
    doubles = []
    for name, content in {**DPI, **CHILD, **SIZING, **HOT}.items():
        path = output / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content + '\n')
        doubles.append(path)
    runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
    sources = list((ROOT / 'core/src/main/java').rglob('*.java'))
    sources += [runtime / 'RuntimeServices.java', runtime / 'HostChildRuntime.java', *runtime.glob('Shared*.java')]
    sources += [runtime / 'platform/HostRecoverySignals.java', runtime / 'config/ConfigConnectionReceiver.java']
    sources += list((runtime / 'host/dpi').glob('*.java')) + list((runtime / 'features/dpi').glob('*.java'))
    sources += list((runtime / 'features/hotupdate').glob('*.java'))
    sources += list((runtime / 'host/hotupdate').glob('*.java'))
    sources += [ROOT / 'scripts/fixtures/dpi/DensityHooks.java', *list((ROOT / 'scripts/fixtures/hotupdate').glob('*.java'))]
    cp = ':'.join(map(str, [output, classes, *dependencies]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', tmp, *map(str, sources + doubles)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.HotUpdateRuntimeChecks'], check=True, timeout=90)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.HotUpdate8080Checks'], check=True, timeout=90)
