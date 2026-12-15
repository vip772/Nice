"""Compile current production with Android SDK/API102; exercise real media installers on JVM boundaries.
Android widgets, scheduling, database rows and native host method bodies are fixtures. No Gradle/APK/device use.
"""
from pathlib import Path
import ast
import hashlib
import json
import os
import shutil
import subprocess
import tempfile
from balance_coexistence_fixtures import extend as balance_extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend
from media_feature_fixtures import extend as media_extend
from sdk_validation import load_sdk
from half_album_fixtures import extend as half_album_extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = half_album_extend(media_extend(message_extend(profile_extend(balance_extend(namespace['fixtures'], root)))))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))

def run(work):
    retained = os.environ.get('NICE_MEDIA_SDK_CLASSES')
    if retained:
        sdk, classpath_dependencies = load_sdk(retained)
    else:
        sdk = work / 'sdk'
        classpath_dependencies = deps
    if not retained and not os.environ.get('NICE_MEDIA_FIXTURE_ONLY'):
        if sdk.exists():
            shutil.rmtree(sdk)
        sdk.mkdir(parents=True)
        cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                        *map(str, kotlin), *map(str, java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        print('PASS current complete core/runtime/script-engine SDK/API102 compilation', flush=True)
    cp = ':'.join(map(str, [work, sdk, *classpath_dependencies]))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    cp = str(xml) + ':' + cp
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend(root / 'scripts/fixtures/balance' / name for name in ('CustomBalanceRuntimeChecks.java','BalanceCoexistenceChecks.java'))
    paths.extend((root / 'scripts/fixtures/media').rglob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True, cwd=work)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    for suite in ('com.nice.mm.runtime.MediaFeatureChecks', 'com.nice.mm.runtime.host.media.MediaCacheChecks',
                  'com.nice.mm.runtime.MediaSharingChecks', 'com.nice.mm.runtime.MediaCombinationChecks',
                  'com.nice.mm.runtime.HalfScreenAlbumChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work),
                        '-Dnice.profile.files=' + str(work / 'profile-files'),
                        '-cp', str(xml) + ':' + os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp,
                        suite], check=True, timeout=60)

if __name__ == '__main__':
    if os.environ.get('NICE_MEDIA_WORK'):
        work = Path(os.environ['NICE_MEDIA_WORK'])
        work.mkdir(parents=True, exist_ok=True)
        run(work)
    else:
        with tempfile.TemporaryDirectory(prefix='nice-media-features-') as temporary:
            run(Path(temporary))
    print('PASS media production installers and JVM host/platform regression; device and performance acceptance pending')
