"""Check media navigation and the actual Compose weighted-list measurement; no Gradle/APK/device."""
from pathlib import Path
import hashlib
import re
import subprocess
import tempfile
import zipfile

root = Path(__file__).resolve().parents[1]
ui = root / 'app/src/main/java/com/nice/mm/ui'
libs = Path('/tmp/pl-kotlin-libs')
fixtures = root / 'scripts/fixtures/media-ui'

# Composition placement is verified statically; real MeasurePolicy behavior is executed below.
features = (ui / 'FeaturesPage.kt').read_text()
start = features.index('    if (route == MediaFeatureNavigation.CACHE_CHATS_ROUTE) {')
end = features.index('    }', start)
assert start < features.index('    Page(modifier) {')
assert 'AutoCacheChatSelectionPage(model, navigate, modifier)' in features[start:end]
assert 'return' in features[start:end]
screens = (ui / 'FeatureScreens.kt').read_text()
chat_section = screens.split('category == Categories.CHAT', 1)[1].split('category == Categories.TRANSFER', 1)[0]
assert 'navigate(MediaFeatureNavigation.GROUP_ROUTE)' in chat_section
assert 'MediaFeatureCards' not in screens
assert 'if (route in MediaFeatureNavigation.featureRoutes)' in screens
media = (ui / 'MediaFeaturePage.kt').read_text()
assert 'AlertDialog' not in media and 'PaymentChoiceRow("缓存类型"' in media
entry_block = media.split('private val mediaEntries = listOf(', 1)[1].split(')', 1)[0]
assert re.findall(r'(Auto\w+Settings)\.ROUTE', entry_block) == [
    'AutoCacheSettings', 'AutoViewOriginalSettings', 'AutoOriginalImageSettings', 'AutoMergeSettings']
assert 'selectionKey = AutoCacheSettings.CHATS' in media
assert 'model.update(AutoCacheSettings.CHATS, selected)' in media
app = (ui / 'NiceApp.kt').read_text()
assert app.index('mediaParent != null -> mediaParent') < app.index("featureRoute?.contains('/')")
assert 'featureRoute == MediaFeatureNavigation.GROUP_ROUTE -> Categories.CHAT.route' in app
print('PASS static media composition wiring: grouped category, ordered entries, full-height picker outside Page, existing dropdown, own setting key and back-handler priority', flush=True)

with tempfile.TemporaryDirectory(prefix='nice-media-ui-') as temporary:
    work = Path(temporary)
    core = list((root / 'core/src/main/java').rglob('*.java'))
    subprocess.run(['javac', '--release', '17', '-d', temporary, *map(str, core)], check=True)
    deps = list(Path('/root/.gradle/caches/9.7.0/transforms').glob('*/transformed/*/jars/classes.jar'))
    deps.extend([libs / 'kotlin-stdlib-2.4.0.jar', Path('/usr/lib/android-sdk/platforms/android-36/android.jar')])
    classpath = ':'.join(map(str, [work, *deps]))
    sources = [ui / 'MediaFeatureNavigation.kt', *sorted(fixtures.glob('*.kt'))]
    subprocess.run([
        'java', '-Xmx512m', '-cp', ':'.join(map(str, sorted(libs.glob('*.jar')))),
        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
        '-jvm-target', '17', '-classpath', classpath, '-d', temporary, *map(str, sources),
    ], check=True)
    for suite in ('MediaNavigationChecksKt', 'PickerMeasureChecksKt'):
        subprocess.run(['java', '-cp', classpath, 'com.nice.mm.ui.' + suite], check=True, timeout=20)
    for path in deps:
        if path.suffix != '.jar':
            continue
        with zipfile.ZipFile(path) as archive:
            if 'androidx/compose/foundation/layout/ColumnMeasurePolicy.class' in archive.namelist():
                print('COMPOSE_LAYOUT_JAR_SHA256', hashlib.sha256(path.read_bytes()).hexdigest())
                break
print('PASS media navigation/measurement checks; real Android rendering, Binder and device acceptance remain separate')