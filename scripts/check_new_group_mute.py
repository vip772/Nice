"""New-group-mute real installer/manager regression with explicit host/API102 doubles.
Requires a fresh, input-identity-checked SDK compilation; never invokes Gradle or builds an APK.
"""
from pathlib import Path
import argparse
import subprocess
import tempfile
from sdk_validation import load_sdk
from dpi_fixtures import FIXTURES as ANDROID
from dpi_child_fixtures import FIXTURES as CHILD
from new_group_mute_fixtures import FIXTURES as HOST
from new_group_mute_coexistence_fixtures import FIXTURES as RELATED

ROOT = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk-classes', type=Path, required=True)
args = parser.parse_args()
# Cross-file UI checks keep a new leaf from opening correctly but returning to the wrong category.
screens = (ROOT / 'app/src/main/java/com/nice/mm/ui/FeatureScreens.kt').read_text()
app = (ROOT / 'app/src/main/java/com/nice/mm/ui/NiceApp.kt').read_text()
page = (ROOT / 'app/src/main/java/com/nice/mm/ui/NewGroupMutePage.kt').read_text()
assert 'navigate(com.nice.mm.core.feature.NewGroupMuteSettings.ROUTE)' in screens
assert 'NewGroupMutePage(model)' in screens
parent = app.split('featureRoute == com.nice.mm.core.feature.NewGroupMuteSettings.ROUTE ||', 1)[1].split('->', 1)[1]
assert parent.lstrip().startswith('Categories.GROUP.route')
assert 'FeatureSwitchCard(S.TITLE, model.value(S.ENABLED), !model.busy)' in page
assert 'heightIn(min = 52.dp)' in screens
print('PASS new group mute shared switch/page/category/back navigation source contracts', flush=True)
classes, dependencies = load_sdk(args.sdk_classes)
with tempfile.TemporaryDirectory(prefix='nice-new-group-mute-') as temporary:
    output = Path(temporary)
    sources = []
    for name, content in {**ANDROID, **CHILD, **HOST, **RELATED}.items():
        path = output / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        sources.append(path)
    sources += [ROOT / 'scripts/fixtures/dpi/DensityHooks.java']
    sources += list((ROOT / 'scripts/fixtures/groupmute').glob('*.java'))
    cp = ':'.join(map(str, [output, classes, *dependencies]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, sources)], check=True)
    for suite in ('NewGroupMuteRuntimeChecks', 'NewGroupMuteCoexistenceChecks'):
        subprocess.run(['java', '-cp', cp, 'com.nice.mm.runtime.' + suite], check=True, timeout=90)
