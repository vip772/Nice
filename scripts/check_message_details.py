"""SDK/API102 compilation + real message installer/shared adapter/bridge JVM regression.
Android widgets, Binder transport and 3180 method bodies are explicit test boundaries.
No Gradle/APK/R8, ART/real messages or performance acceptance.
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

root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_custom_balance.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.With):
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = message_extend(profile_extend(balance_extend(namespace['fixtures'], root)))
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
inventory = json.loads((root / 'docs/evidence/message-details/host-3180-inventory.json').read_text())
access = json.loads((root / 'docs/evidence/message-details/host-message-access.json').read_text())
for item in access:
    assert hashlib.sha256(Path(item['dex']).read_bytes()).hexdigest() == item['sha256']
message = next(item for item in access if item['class'] == 'Lim/c8;')
for name, kind in [('field_msgId', 'J'), ('field_msgSvrId', 'J'), ('field_createTime', 'J'), ('field_type', 'I'), ('field_isSend', 'I'), ('field_content', 'Ljava/lang/String;'), ('field_talker', 'Ljava/lang/String;')]:
    assert (name, kind) in {(field['name'], field['type']) for field in message['fields']}
for dex, digest in {(item['dex'], item['sha256']) for item in inventory}:
    assert hashlib.sha256(Path(dex).read_bytes()).hexdigest() == digest, dex
contracts = {item['class']: {(method['name'], method['signature']) for method in item['methods']} for item in inventory}
expected = {
    'Lxl5/g;': ('h', '(Lvv5/s0;Lvv5/c;IIZLjava/util/List;)V'),
    'Lcom/tencent/mm/ui/chatting/adapter/k;': ('E0', '(Lvv5/s0;I)V'),
    'Lcom/tencent/mm/view/recyclerview/WxRecyclerAdapter;': ('F0', '(Lvv5/s0;ILjava/util/List;)V'),
    'Lcom/tencent/mm/plugin/record/ui/h0;': ('getView', '(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;'),
}
for owner, method in expected.items():
    assert method in contracts[owner], (owner, method)
assert ('I', 'I') in {(f['name'], f['type']) for item in inventory if item['class'] == 'Lpc5/rq0;' for f in item['fields']}
print('PASS retained host 3180 DEX digests and exact binding/record method+field declarations', flush=True)

def run(work):
    sdk = work / 'sdk'
    import shutil
    if sdk.exists(): shutil.rmtree(sdk)
    sdk.mkdir()
    cp = ':'.join(map(str, [sdk, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                    *map(str, kotlin), str(root / 'scripts/fixtures/message/MessageTypeLabelsChecks.kt'),
                    *map(str, java)], check=True)
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    subprocess.run(['java', '-cp', ':'.join(map(str, [xml, sdk, *deps])),
                    'com.nice.mm.runtime.host.message.MessageTypeLabelsChecksKt'], check=True)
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
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    runtime_cp = os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp
    for suite in ('ModificationBudgetChecks', 'ChatBindingChecks', 'MessageDetailsChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work),
                        '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=60)

if os.environ.get('NICE_MESSAGE_WORK'):
    work = Path(os.environ['NICE_MESSAGE_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-message-details-') as temporary:
        run(Path(temporary))
print('PASS production message-details lifecycle, shared hook and ephemeral bridge regression; explicit JVM platform/host boundaries; no device acceptance')