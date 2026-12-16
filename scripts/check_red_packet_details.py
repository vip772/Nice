"""Current production installer/manager behavior with explicit Android and 3180 ABI doubles.
SDK input membership and content must match the retained full production compilation.
No Gradle, APK, ART, real红包 or performance acceptance.
"""
import argparse
import subprocess
import tempfile
from pathlib import Path
from red_packet_details_fixtures import FIXTURES
from sdk_validation import load_sdk

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
args = parser.parse_args()
classes, deps = load_sdk(args.sdk_classes)
json_jar = Path('/tmp/join-json-20240303.jar')
with tempfile.TemporaryDirectory(prefix='nice-red-packet-details-') as temporary:
    out = Path(temporary)
    sources = []
    for name, text in FIXTURES.items():
        path = out / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        sources.append(path)
    sources.append(ROOT / 'scripts/fixtures/dpi/DensityHooks.java')
    sources.extend((ROOT / 'scripts/fixtures/redpacketdetails').glob('*.java'))
    cp = ':'.join(map(str, [out, classes, json_jar, *deps]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, sources)], check=True)
    subprocess.run(['java', '-Xmx256m', '-cp', cp, 'com.nice.mm.runtime.RedPacketDetailsChecks'], check=True, timeout=90)

screens = (ROOT / 'app/src/main/java/com/nice/mm/ui/FeatureScreens.kt').read_text()
app = (ROOT / 'app/src/main/java/com/nice/mm/ui/NiceApp.kt').read_text()
page = (ROOT / 'app/src/main/java/com/nice/mm/ui/RedPacketDetailsPage.kt').read_text()
assert 'navigate(com.nice.mm.core.feature.RedPacketDetailsSettings.ROUTE)' in screens
assert 'RedPacketDetailsPage(model)' in screens
assert 'featureRoute == com.nice.mm.core.feature.RedPacketDetailsSettings.ROUTE -> Categories.TRANSFER.route' in app
assert 'FeatureSwitchCard(S.TITLE, model.value(S.ENABLED), !model.busy)' in page
assert 'MaterialTheme.typography' in page
print('PASS Nice shared switch/category/search definition/back route contracts; native rendering not tested')
