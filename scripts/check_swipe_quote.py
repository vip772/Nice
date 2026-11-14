"""Production SDK/API102 compile and swipe/related-feature JVM regressions.
Android scheduling/views, host records and native hooks are explicit fixtures. No APK/ART acceptance.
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
from swipe_quote_fixtures import extend as swipe_extend

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = swipe_extend(message_extend(profile_extend(balance_extend(namespace['fixtures'], root))))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
inventory = json.loads((root / 'docs/evidence/swipe-quote/host-3180-inventory.json').read_text())
for dex, digest in {(item['dex'], item['sha256']) for item in inventory}:
    assert hashlib.sha256(Path(dex).read_bytes()).hexdigest() == digest
contracts = {item['class']: {(m['name'], m['signature']) for m in item['methods']} for item in inventory}
expected = {
    'Lcom/tencent/mm/ui/chatting/adapter/k;': [('E0', '(Lvv5/s0;I)V')],
    'Landroidx/recyclerview/widget/RecyclerView;': [('onInterceptTouchEvent', '(Landroid/view/MotionEvent;)Z'), ('onTouchEvent', '(Landroid/view/MotionEvent;)Z')],
    'Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;': [('onAttachedToWindow', '()V'), ('onDetachedFromWindow', '()V'), ('V1', '(Ljava/lang/String;JLp95/i;)V')],
    'Lcom/tencent/mm/ui/transmit/MsgRetransmitUI;': [('i7', '(Ljava/lang/String;)V')],
    'Lcom/tencent/mm/ui/chatting/ChattingUIFragment;': [('a1', '()V'), ('c1', '()V')],
    'Lcom/tencent/mm/storage/f9;': [('O3', '(Ljava/lang/String;J)Lcom/tencent/mm/storage/e9;'), ('Za', '(Ljava/lang/String;)Ljava/lang/String;')],
    'Lv61/d1;': [('h', '(Ljava/lang/String;Ljava/lang/String;)Ljava/lang/String;'), ('u', '(Ljava/lang/String;IILcom/tencent/mm/storage/e9;Ljava/lang/String;)Z'), ('b', '(Ljava/lang/String;)Z'), ('k', '(Ljava/lang/String;)Lv61/c1;')],
    'Lpv/p0;': [('ej', '(Lou5/x;Ljava/lang/String;Z)Ljava/lang/String;')],
    'Ll51/l0;': [('C2', '(Lcom/tencent/mm/storage/e9;)Ljava/lang/String;')],
    'Lwb0/b;': [('tj', '(Ljava/lang/String;Z)Ljava/lang/String;')],
    'Lqi0/d;': [('kj', '(Ljava/lang/String;)Ljava/lang/String;')],
}
for owner, signatures in expected.items():
    for signature in signatures:
        assert signature in contracts[owner], (owner, signature)
print('PASS retained 3180 DEX digests and exact gesture/chat/message/media declarations', flush=True)

def run(work):
    sdk = work / 'sdk'
    if sdk.exists(): shutil.rmtree(sdk)
    sdk.mkdir()
    cp = ':'.join(map(str, [sdk, *deps]))
    extra = list((root / 'scripts/fixtures/swipe').glob('*.kt'))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                    *map(str, kotlin), *map(str, extra), *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
    cp = ':'.join(map(str, [work, sdk, *deps]))
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend(root / 'scripts/fixtures/balance' / name for name in ('CustomBalanceRuntimeChecks.java', 'ModificationBudgetChecks.java'))
    paths.extend((root / 'scripts/fixtures/message').glob('*.java'))
    paths.extend((root / 'scripts/fixtures/swipe').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = ':'.join(map(str, [xml, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
    for suite in ('ModificationBudgetChecks', 'ChatBindingChecks', 'MessageDetailsChecks', 'SwipeQuoteChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work),
                        '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)

if os.environ.get('NICE_SWIPE_WORK'):
    work = Path(os.environ['NICE_SWIPE_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-swipe-quote-') as temporary:
        run(Path(temporary))
print('PASS production swipe and shared owners; explicit JVM host/platform boundaries; no device/performance acceptance')