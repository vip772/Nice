"""SDK/API102 compile plus production quick settings, termination and related-owner regressions.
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
from quick_terminate_fixtures import extend as terminate_extend, version8080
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
fixtures = game_extend(forward_extend(swipe_extend(message_extend(profile_extend(balance_extend(namespace['fixtures'], root))))))
fixtures = terminate_extend(fixtures)
java, kotlin, libs, deps = (namespace[key] for key in ('java', 'kotlin', 'libs', 'deps'))


inventory = json.loads((root / 'docs/evidence/quick-terminate/host-3180-inventory.json').read_text())
for item in inventory:
    assert hashlib.sha256(Path(item['dex']).read_bytes()).hexdigest() == item['sha256']
contracts = {item['class']: item for item in inventory}
assert contracts['Lcom/tencent/mm/ui/wg;']['super'] == 'Lcom/tencent/mm/ui/tools/hd;'
def has_method(owner, name, signature):
    assert any(m['name'] == name and m['signature'] == signature and not m['flags'] & (8 | 1024)
               for m in contracts[owner]['methods']), (owner, name, signature)
has_method('Lcom/tencent/mm/ui/tools/hd;', 'd', '(I)Z')
has_method('Lcom/tencent/mm/ui/tools/hd;', 'a', '()V')
has_method('Lcom/tencent/mm/ui/rg;', 'getView', '(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;')
has_method('Lcom/tencent/mm/ui/wg;', 'onItemClick', '(Landroid/widget/AdapterView;Landroid/view/View;IJ)V')
has_method('Lcom/tencent/mm/ui/ug;', '<init>', '(ILjava/lang/String;Ljava/lang/String;II)V')
has_method('Lcom/tencent/mm/ui/tg;', '<init>', '(Lcom/tencent/mm/ui/ug;)V')
for owner,name,kind in [('Lcom/tencent/mm/ui/wg;','s','Landroid/util/SparseArray;'),
                        ('Lcom/tencent/mm/ui/wg;','r','Lcom/tencent/mm/ui/rg;'),
                        ('Lcom/tencent/mm/ui/rg;','d','Lcom/tencent/mm/ui/wg;'),
                        ('Lcom/tencent/mm/ui/tg;','b','Lcom/tencent/mm/ui/ug;'),('Lcom/tencent/mm/ui/ug;','c','I')]:
    assert any(f['name']==name and f['type']==kind and not f['flags']&8 for f in contracts[owner]['fields'])
print('PASS retained 3180 DEX hashes, exact hierarchy, show/click/render/dismiss/constructors and menu/adapter fields', flush=True)
ui = root / 'app/src/main/java/com/nice/mm/ui'
screens, app, page = ((ui / name).read_text() for name in ('FeatureScreens.kt', 'NiceApp.kt', 'QuickTerminatePage.kt'))
advanced = screens.split('category == Categories.ADVANCED', 1)[1].split('category == Categories.CHAT', 1)[0]
assert 'QuickTerminateSettings.ROUTE' in advanced and 'QuickTerminateSettings.TITLE' in advanced
assert 'QuickTerminatePage(model)' in screens
# Check both exact operands in the same advanced branch, independent of later routes.
for key in ('QuickTerminateSettings', 'QuickSettingsSettings'):
    operand = 'featureRoute == com.nice.mm.core.feature.' + key + '.ROUTE'
    assert app.count(operand) == 1
    branch = app.split(operand, 1)[1]
    assert branch.lstrip().startswith(('||', '->')) and branch.split('->', 1)[1].strip().split()[0] == 'Categories.ADVANCED.route'
compact_page = ''.join(page.split())
for key in ('S', 'Q'):
    switch = (f'FeatureSwitchCard(title={key}.TITLE,checked=model.value({key}.ENABLED),'
              f'enabled=!model.busy,){{model.update({key}.ENABLED,it)}}')
    assert compact_page.count(switch) == 1, f'Expected one independently bound {key} switch'
assert 'QuickTerminateSettings.ID' in (root / 'runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java').read_text()
assert 'bodyMedium' not in page and 'navigate' not in page
assert 'QuickSettingsSettings.ROUTE' in screens and 'QuickSettingsSettings.ROUTE' in app
assert 'QuickSettingsFeature.install' in (root / 'runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java').read_text()
entry = (root / 'runtime/src/main/java/com/nice/mm/runtime/entry/SettingsEntry.java').read_text()
launcher = entry.split('private boolean launch(', 1)[1].split('private static boolean allowedRoute', 1)[0]
assert 'HOST_SESSION' in launcher and 'com.nice.mm.CONNECT' in launcher and 'ReceiverTransport.remote(transport)' in launcher
assert 'if (route != null)' in launcher and 'FLAG_ACTIVITY_NEW_TASK' in launcher
assert 'owner.launch(owner.application, null)' in entry.split('public static boolean openSettings()', 1)[1].split('public static boolean openRoute', 1)[0]
print('PASS shared existing settings page with two direct switches/no descriptions and session/transport-preserving root settings launch', flush=True)



def run(work):
    # The retained 3180 forward/mention/recall graph now checks the kernel service return type.
    fixtures['gp0/j1.java'] = fixtures['gp0/j1.java'].replace('public static Object v(Class<?> key)',
                                                          'public static lp0.a v(Class<?> key)')
    fixtures['lp0/a.java'] = 'package lp0;public interface a {}'
    fixtures['tn3/c4.java'] = 'package tn3;public interface c4 extends lp0.a {}'
    retained = os.environ.get('NICE_TERMINATE_SDK_CLASSES')
    if retained:
        sdk, dependencies = load_sdk(retained)
    else:
        sdk = work / 'sdk'
        sdk.mkdir(exist_ok=True)
        cp = ':'.join(map(str, [sdk, *deps]))
        subprocess.run(['java', '-Xmx640m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                        'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                        '-jvm-target', '17', '-classpath', cp, '-d', str(sdk), *map(str, kotlin + java)], check=True)
        subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(sdk), *map(str, java)], check=True)
        print('PASS current production core/runtime/script SDK/API102 compile', flush=True)
        dependencies = deps
    cp = ':'.join(map(str, [work, sdk, *dependencies]))
    paths = []
    for name, text in fixtures.items():
        path = work / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    paths.extend(root / 'runtime/src/test/java/com/nice/mm/runtime' / name for name in (
        'PaymentInstallationBudgetChecks.java', 'TransferInstallationBudgetChecks.java'))
    paths.extend((root / 'scripts/fixtures/balance').glob('*.java'))
    # ChatBinding8080Checks uses the separate nm5/qw5 declarations in check_message_details_8080.py.
    paths.extend(path for path in (root / 'scripts/fixtures/message').glob('*.java')
                 if path.name != 'ChatBinding8080Checks.java')
    paths.extend((root / 'scripts/fixtures/forward').glob('*.java'))
    paths.append(root / 'scripts/fixtures/forward/im/t6.java')
    paths.extend((root / 'scripts/fixtures/gameemoji').glob('*.java'))
    paths.extend((root / 'scripts/fixtures/terminate').glob('*.java'))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', str(work), *map(str, paths)], check=True)
    alias = work / 'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix', b'viewitems/if'))
    xml = next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
    runtime_cp = ':'.join(map(str, [xml, os.environ.get('NICE_TEST_JSON_JAR', '/tmp/join-json-20240303.jar')])) + ':' + cp
    for suite in ('QuickTerminateChecks', 'QuickSettingsChecks', 'PlPlusMenuChecks', 'QuickTerminateCombinationChecks', 'ModificationBudgetChecks'):
        subprocess.run(['java', '-Dnice.install.source=' + str(source), '-Dnice.install.files=' + str(work / 'host-files'),
                        '-Dnice.profile.files=' + str(work / 'profile-files'), '-cp', runtime_cp,
                        'com.nice.mm.runtime.' + suite], check=True, timeout=120)

    result = subprocess.run(['java', '-cp', runtime_cp, 'com.nice.mm.runtime.QuickTerminateChecks', 'exit-fallback'],
                            capture_output=True, text=True, timeout=30)
    assert result.returncode == 0 and 'FALLBACK_KILL_RETURNED' in result.stdout, result.stdout + result.stderr
    print('PASS original System.exit(0) fallback in isolated JVM after current-pid kill returns', flush=True)

    # 8080 uses wg/ug for different roles; never load both host generations in one JVM.
    current = work / 'v8080'
    current.mkdir(exist_ok=True)
    current_paths = []
    for name, text in version8080(fixtures).items():
        path = current / 'fixtures' / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        current_paths.append(path)
    current_paths.extend((root / 'scripts/fixtures/terminate/v8080').glob('*.java'))
    current_paths.append(root / 'scripts/fixtures/dpi/DensityHooks.java')
    current_cp = ':'.join(map(str, [current, work, sdk, *dependencies]))
    subprocess.run(['javac', '--release', '17', '-cp', current_cp, '-d', str(current), *map(str, current_paths)], check=True)
    subprocess.run(['java', '-cp', current_cp, 'com.nice.mm.runtime.QuickTerminate8080Checks'], check=True, timeout=120)


if os.environ.get('NICE_TERMINATE_WORK'):
    work = Path(os.environ['NICE_TERMINATE_WORK'])
    work.mkdir(parents=True, exist_ok=True)
    run(work)
else:
    with tempfile.TemporaryDirectory(prefix='nice-quick-terminate-') as temporary:
        run(Path(temporary))
print('PASS 8078/8080 quick settings and termination; explicit platform/process doubles, no device/performance acceptance')
