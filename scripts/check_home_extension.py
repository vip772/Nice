"""Homepage SDK/API102 plus real ownership/Hook behavior. Android/host bodies are explicit JVM doubles."""
from pathlib import Path
import ast
import hashlib
import json
import os
import subprocess
import tempfile
from home_extension_fixtures import extend
root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_quick_terminate.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'run':
        break
    nodes.append(node)
namespace = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), namespace)
fixtures = extend(namespace['fixtures'])
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))
inventory = json.loads((root / 'docs/evidence/home-extension/host-3180-inventory.json').read_text())
for item in inventory:
    assert hashlib.sha256(Path(item['dex']).read_bytes()).hexdigest() == item['sha256']
contracts = {item['class']: item for item in inventory}
assert contracts['Lcom/tencent/mm/ui/conversation/ConversationListView;']['super'] == 'Landroid/widget/ListView;'
assert not any(m['name'] == 'setAdapter' for m in contracts['Lcom/tencent/mm/ui/conversation/ConversationListView;']['methods'])
assert any(m['name'] == 'onAttachedToWindow' and m['signature'] == '()V' for m in contracts['Lcom/tencent/mm/ui/conversation/ConversationListView;']['methods'])
assert any(m['name'] == 'getView' and m['signature'] == '(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;' for m in contracts['Lcom/tencent/mm/ui/conversation/o2;']['methods'])
print('PASS retained 3180 DEX hashes, ListView inheritance, attach and native conversation adapter declarations', flush=True)
repair_inventory = root / 'docs/evidence/home-extension/header-repair/host-3180-inventory.json'
repair_contracts = json.loads(repair_inventory.read_text())
for item in repair_contracts:
    assert hashlib.sha256(Path(item['dex']).read_bytes()).hexdigest() == item['sha256']
actual = next(item for item in repair_contracts if item['class'] == 'Ljo5/y0;')
assert actual['super'] == 'Landroid/widget/BaseAdapter;'
for name, signature in (
        ('Y', '(Landroid/widget/ListView;)V'),
        ('getView', '(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')):
    assert any(m['name'] == name and m['signature'] == signature and m['flags'] & 1 and not m['flags'] & (8 | 1024)
               for m in actual['methods'])
print('PASS retained 3180 actual MainUI adapter jo5.y0, native Y(ListView) binding and concrete getView signature', flush=True)

def run(work):
    sdk_deps = deps
    if os.environ.get('NICE_HOME_SDK'):
        from sdk_validation import load_sdk
        sdk, sdk_deps = load_sdk(Path(os.environ['NICE_HOME_SDK']))
        print('PASS exact current production inputs matched retained SDK; only platform and test bodies are compiled below', flush=True)
    else:
        sdk = work / 'sdk'
        sdk.mkdir(exist_ok=True)
        cp = ':'.join(map(str, [sdk, *sdk_deps]))
        subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
            'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
            '-classpath', cp, '-d', str(sdk), *map(str, kotlin + java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        print('PASS all current production core/runtime/script SDK/API102 compilation; no production substitutions', flush=True)
    cp = ':'.join(map(str, [work, sdk, *sdk_deps]))
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    for folder in ('balance', 'message', 'forward', 'gameemoji', 'terminate', 'home'):
        # This graph supplies 3180 classes. The separate 3220 chat driver requires its own host ABI.
        paths.extend(path for path in (root / 'scripts/fixtures' / folder).glob('*.java')
                     if path.name not in ('SnsFakeSharedChecks.java', 'ChatBinding8080Checks.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml_candidates = list(Path('/root/.gradle/caches').glob('**/kxml*.jar'))
    runtime_cp = ':'.join(map(str, [*xml_candidates, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
    def check_home(directory, classpath, main):
        subprocess.run(['java', '-Dnice.install.source=' + str(root / 'scripts/check_custom_balance.py'),
            '-Dnice.install.files=' + str(directory / 'host-files'),
            '-Dnice.profile.files=' + str(directory / 'profile-files'),
            '-cp', classpath, 'com.nice.mm.runtime.' + main], check=True, timeout=120)

    check_home(work, runtime_cp, 'HomeExtensionChecks')
    # Keep the synthetic HTTP handler and android.media doubles out of other JVMs.
    music = work / 'music'
    music.mkdir(exist_ok=True)
    sources = (root / 'scripts/fixtures/home-music').glob('*.java')
    subprocess.run(['javac', '--release', '17', '-cp', runtime_cp, '-d', str(music), *map(str, sources)], check=True)
    check_home(music, str(music) + ':' + runtime_cp, 'HomeMusicPlaybackChecks')

if os.environ.get('NICE_HOME_WORK'):
    work = Path(os.environ['NICE_HOME_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-home-extension-') as temporary:
        run(Path(temporary))
print('PASS homepage local behavior; Android/R8/ART, actual media/network/pixels and performance remain unverified')