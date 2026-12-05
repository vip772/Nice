"""Real profile installer and related production installers; SDK/API102 plus explicit JVM boundaries.
No Gradle/APK/R8 and no device acceptance. NICE_PROFILE_WORK retains classes for focused reruns.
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
fixtures = message_extend(profile_extend(balance_extend(namespace['fixtures'], root)), worker_sender=False)
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
inventory = json.loads((root / 'docs/evidence/profile-extension/host-target-inventory.json').read_text())
for dex, digest in {(entry['dex'], entry['dex_sha256']) for entry in inventory['classes']}:
    assert hashlib.sha256(Path(dex).read_bytes()).hexdigest() == digest, dex
signatures = {entry['class']: {(method['name'], method['signature']) for method in entry['methods']}
              for entry in inventory['classes']}
expected = {
    'Lcom/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference;': [('B', '(Landroid/view/View;)V')],
    'Lcom/tencent/mm/chatroom/ui/ChatroomInfoUI;': [('initView', '()V'), ('onPreferenceTreeClick', '(Lcom/tencent/mm/ui/base/preference/q;Lcom/tencent/mm/ui/base/preference/Preference;)Z')],
    'Lqn/o;': [('doScene', '(Lcom/tencent/mm/network/s;Lcom/tencent/mm/modelbase/u0;)I'), ('onGYNetEnd', '(IIILjava/lang/String;Lcom/tencent/mm/network/y0;[B)V')],
    'Lqn/w;': [('onGYNetEnd', '(IIILjava/lang/String;Lcom/tencent/mm/network/y0;[B)V')],
    'Lcom/tencent/mm/plugin/remittance/model/i;': [('H', '(IIILjava/lang/String;Lcom/tencent/mm/network/y0;[B)V')],
    'Lcom/tencent/mm/ui/base/preference/Preference;': [('J', '(Ljava/lang/String;)V'), ('S', '(Ljava/lang/CharSequence;)V'), ('P', '(Ljava/lang/CharSequence;)V')],
    'Lcom/tencent/mm/ui/base/preference/g0;': [('d', '(Lcom/tencent/mm/ui/base/preference/Preference;I)V'), ('h', '(Ljava/lang/String;)Lcom/tencent/mm/ui/base/preference/Preference;'), ('m', '(Ljava/lang/String;)I'), ('u', '(Lcom/tencent/mm/ui/base/preference/Preference;)Z')],
}
for wrapper in ('Lkh5/z;', 'Lkh5/b0;', 'Lb83/l;'):
    expected[wrapper] = [('q', '(Ljava/lang/String;Landroid/content/ContentValues;Ljava/lang/String;[Ljava/lang/String;)I')]
    expected[wrapper].extend((name, '(Ljava/lang/String;Ljava/lang/String;Landroid/content/ContentValues;)J') for name in ('l', 'm', 'w'))
for owner, methods in expected.items():
    assert set(methods).issubset(signatures[owner]), owner
# Repair adapter contracts are extracted from the same retained original host, not fixture guesses.
repair = root / 'docs/evidence/profile-extension/repair'
contract = json.loads((repair / 'native-contract.json').read_text())
for item in [*contract['classes'], contract['username_reference']]:
    dex = item.get('dex', item.get('reference_dex'))
    assert hashlib.sha256(Path(dex).read_bytes()).hexdigest() == item['dex_sha256'], dex
field_contracts = {item['class']: {(field['name'], field['type']) for field in item['fields']}
                   for item in contract['classes']}
assert {('K', 'Lcom/tencent/mm/storage/y3;'), ('M', 'Ljava/lang/String;')} <= field_contracts[
    'Lcom/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference;']
assert {('J', 'Lcom/tencent/mm/plugin/profile/ui/NormalProfileHeaderPreference;'),
        ('G', 'Landroid/view/View;'), ('I', 'Landroid/view/View$OnTouchListener;'),
        *[(name, 'Landroid/widget/TextView;') for name in ('m', 'o', 'l', 'h')]} <= field_contracts['Lqy3/ab;']
import zipfile
with zipfile.ZipFile(contract['layout']['apk']) as archive:
    assert hashlib.sha256(archive.read(contract['layout']['path'])).hexdigest() == contract['layout']['sha256']
assert hashlib.sha256((repair / contract['layout']['text_file']).read_bytes()).hexdigest() == contract['layout']['text_sha256']
print('PASS retained 3180 profile DEX method, bound identity and native holder/layout contracts', flush=True)

def run(work):
    import shutil
    sdk = work / 'sdk'
    if sdk.exists(): shutil.rmtree(sdk)
    sdk.mkdir()
    cp = ':'.join(map(str, [sdk, *deps]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', str(sdk),
                    *map(str, kotlin), *map(str, java)], check=True)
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
    paths.extend(root / 'scripts/fixtures/balance' / name for name in ('CustomBalanceRuntimeChecks.java',))
    paths.extend((root / 'scripts/fixtures/profile').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    command = ['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work),
               '-Dnice.profile.files=' + str(work / 'profile-files'),
               '-cp', os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar') + ':' + cp,
               'com.nice.mm.runtime.ProfileExtensionChecks']
    # Independent suites keep the original per-process deadline and avoid recompiling production.
    for arguments in ([], ['--binding-files']):
        subprocess.run(command + arguments, check=True, timeout=60)

if os.environ.get('NICE_PROFILE_WORK'):
    work = Path(os.environ['NICE_PROFILE_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-profile-extension-') as temporary:
        run(Path(temporary))
print('PASS real profile production installer lifecycle and compatibility; explicit Android/WeChat/native entry fixtures; no device acceptance')
