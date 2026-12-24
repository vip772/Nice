"""SDK/API102 compile plus production game, mention, shared adapter and ownership regressions.
Android scheduling/Binder, native interception and host bodies are explicit JVM fixtures; no APK/ART.
"""
from pathlib import Path
import ast
import hashlib
import json
import os
import subprocess
import tempfile
from balance_coexistence_fixtures import extend as balance_extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend
from swipe_quote_fixtures import extend as swipe_extend
from forward_fixtures import extend as forward_extend
from game_emoji_fixtures import extend as game_extend
from text_mention_fixtures import extend as text_extend
from sdk_validation import load_sdk

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = text_extend(game_extend(forward_extend(swipe_extend(message_extend(profile_extend(balance_extend(namespace['fixtures'], root)))))))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))


inventory = json.loads((root / 'docs/evidence/game-emoji/host-3180-inventory.json').read_text())
for item in inventory:
    assert hashlib.sha256(Path(item['dex']).read_bytes()).hexdigest() == item['sha256']
contracts = {item['class']: item for item in inventory}
assert contracts['Lcom/tencent/mm/storage/emotion/EmojiInfo;']['super'] == 'Lim/w2;'
fields = {field['name']: field['type'] for field in contracts['Lim/w2;']['fields']}
for name in ('md5', 'content', 'name', 'svrid', 'groupId', 'designerID', 'thumbUrl'):
    assert fields['field_' + name] == 'Ljava/lang/String;'
for name in ('size', 'catalog', 'reserved3', 'reserved4', 'source'):
    assert fields['field_' + name] == 'I'
assert contracts['Lcom/tencent/mm/feature/emoji/b0;']['methods'] == [{
    'name': 'sj', 'signature': '(Ljava/lang/String;Lcom/tencent/mm/storage/emotion/EmojiInfo;Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/plugin/msg/MsgIdTalker;Lp95/d;I)V', 'flags': 1}]
assert contracts['Lb72/h;']['methods'] == [{
    'name': 'Y', 'signature': '(Ljava/lang/String;Lcom/tencent/mm/storage/emotion/EmojiInfo;Lcom/tencent/mm/storage/e9;Lp95/d;I)V', 'flags': 1}]
print('PASS retained 3180 DEX hashes, exact sender/caller and all twelve inherited field types', flush=True)


def run(work):
    retained = os.environ.get('NICE_GAME_SDK_CLASSES')
    if retained:
        sdk, classpath_dependencies = load_sdk(retained)
    else:
        sdk = work / 'sdk'
        sdk.mkdir(exist_ok=True)
        cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk), *map(str, kotlin + java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        print('PASS current production core/runtime/script SDK/API102 compile', flush=True)
        classpath_dependencies = deps
    cp = ':'.join(map(str, [work, sdk, *classpath_dependencies]))
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend((root / 'scripts/fixtures/balance').glob('*.java'))
    # The 3220-only binding driver runs with its own ABI in check_message_details_8080.py.
    paths.extend(path for path in (root / 'scripts/fixtures/message').glob('*.java')
                 if path.name != 'ChatBinding8080Checks.java')
    paths.extend((root / 'scripts/fixtures/forward').glob('*.java'))
    # SnsFakeSharedChecks now lives in this suite directory and references the
    # retained exact-signature native getter fixture; top-level glob omits it.
    paths.append(root / 'scripts/fixtures/forward/im/t6.java')
    paths.extend((root / 'scripts/fixtures/gameemoji').glob('*.java'))
    paths.append(root / 'scripts/fixtures/text-mention/SpecifiedMentionInstallationChecks.java')
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = ':'.join(map(str, [xml, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
    suites = ('GameEmojiChecks', 'GameEmojiSharingChecks', 'GameEmojiCombinationChecks',
              'BalanceCoexistenceChecks', 'ForwardCombinationChecks', 'ModificationBudgetChecks',
              'ChatBindingChecks', 'ForwardSharedChecks', 'SnsFakeSharedChecks', 'SpecifiedMentionInstallationChecks')
    if os.environ.get('NICE_SPECIFIED_MENTION_ONLY') == '1':
        suites = ('SpecifiedMentionInstallationChecks',)
    for suite in suites:
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work / 'host-files'),
                        '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)


if os.environ.get('NICE_GAME_WORK'):
    work = Path(os.environ['NICE_GAME_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-game-emoji-') as temporary:
        run(Path(temporary))
print('PASS game-result and related owners; explicit platform doubles, no device/performance acceptance')