"""Production forward SDK compile and JVM lifecycle/contract checks. No Gradle/APK/ART."""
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
from swipe_quote_fixtures import extend as swipe_extend
from forward_fixtures import extend as forward_extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = forward_extend(swipe_extend(message_extend(profile_extend(balance_extend(namespace['fixtures'], root)))))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))

def run(work):
    sdk = work / 'sdk'
    if sdk.exists():
        shutil.rmtree(sdk)
    sdk.mkdir()
    cp = ':'.join(map(str, [sdk, *deps]))
    subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                    *map(str, kotlin), *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
    print('PASS current production core/runtime/script SDK/API102 compile', flush=True)
    cp = ':'.join(map(str, [work, sdk, *deps]))
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend(root / 'scripts/fixtures/balance' / name for name in ('CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java', 'BalanceCoexistenceChecks.java'))
    paths.extend((root / 'scripts/fixtures/message').glob('*.java'))
    paths.extend((root / 'scripts/fixtures/forward').glob('*.java'))
    paths.extend((root / 'scripts/fixtures/forward/im').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = ':'.join(map(str, [xml, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
    for suite in ('ConversationAnalysisMenuChecks', 'SnsFakeSharedChecks', 'ChatBindingChecks', 'ForwardChecks', 'ForwardContactChecks', 'ForwardPickerChecks', 'ForwardVoiceChecks', 'ForwardFavoriteChecks', 'ForwardSnsMenuChecks', 'ForwardSnsEditorChecks', 'ForwardDownloadsChecks', 'ForwardSharedChecks', 'ForwardOwnershipChecks', 'ForwardCombinationChecks', 'ForwardShareFilesChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work / 'host-files'),
                        '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)

if os.environ.get('NICE_FORWARD_WORK'):
    work = Path(os.environ['NICE_FORWARD_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-forward-check-') as temporary:
        run(Path(temporary))
print('PASS forward checks; Android/native bodies are fixtures, no device/performance acceptance')