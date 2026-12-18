"""Actual dual-profile declarations with current renderer and explicit JVM platform bodies."""
from pathlib import Path
import argparse
import json
import re
import subprocess
from check_immersive_desktop import platform_fixtures
from immersive_footer_fixtures import footer_fixtures

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk', type=Path, required=True)
p.add_argument('--work', type=Path, required=True)
p.add_argument('--inventory-8080', type=Path, required=True)
p.add_argument('--profiles', nargs='+', choices=('8078', '8080'), default=('8078', '8080'))
p.add_argument('--candidate', action='store_true', help='8080: supply only the pending display contract')
p.add_argument('--display-only-8080', action='store_true',
               help='Separate 8080 display regression, not the six-owner swipe/mention/recall graph')
a = p.parse_args()
a.work.mkdir(parents=True, exist_ok=False)
meta = json.loads((a.sdk/'validation.json').read_text())
sdk = Path(meta['classes_dir'])
current = a.work/'current'
current.mkdir()
dependencies = [Path('/tmp/join-json-20240303.jar'), *map(Path, meta['dependencies'])]
cp = ':'.join(map(str, [current, sdk, *dependencies]))
def run(cmd):
    subprocess.run(list(map(str, cmd)), cwd=ROOT, check=True)

def check_footer_layout(work, sources, classpath, jvm, driver):
    out = work/'footer-layout'
    paths = [driver/'ImmersiveFooterLayoutChecks.java']
    for name, text in footer_fixtures(sources).items():
        path = out/'sources'/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    run(['javac', '--release', '17', '-cp', classpath, '-d', out, *paths])
    run([*jvm, '-Dnice.install.files='+str(out/'files'), '-cp', str(out)+':'+classpath,
         'com.nice.mm.runtime.ImmersiveFooterLayoutChecks'])

def chat_runtime_classpath(work, sources, classpath):
    # The shared display fixtures retain legacy source dependencies. Both chat suites
    # need one 3220 Footer, message type and storage provider for all active owners.
    from check_swipe_8080 import host as swipe_host
    from check_anti_recall_profiles import support as recall_host, modernize
    selected = {name: text for name, text in swipe_host(True).items()
                if name.startswith(('gp3/', 'eq0/', 'q71/', 'ep3/', 'fi5/', 'mc0/',
                                    'vv/', 'uv/', 'jv5/', 'g61/', 'ga5/')) or name in (
                    'com/tencent/mm/storage/f9.java', 'com/tencent/mm/storage/g9.java',
                    'com/tencent/mm/plugin/messenger/foundation/h2.java', 'w41/z1.java',
                    'com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java')}
    selected.update({name: text for name, text in recall_host(True).items()
                     if name.startswith(('ao5/', 'com/tencent/mm/ui/chatting/viewitems/',
                                         'w41/', 'zp0/', 'gg5/'))})
    # Preserve the display queue signature alongside the 3220 database and service getters.
    kernel = 'zp0/j1.java'
    selected[kernel] = selected[kernel].rstrip()[:-1] + sources[kernel].split('{', 1)[1]
    store = 'com/tencent/mm/storage/g9.java'
    selected[store] = selected[store].replace('long yb(', 'long Zb(').replace('int Qc(', 'int Sd(')
    for key in ('xw3/l.java', 'xw3/n.java'):
        selected[modernize(key)] = modernize(sources[key])
    retransmit = 'com/tencent/mm/ui/transmit/MsgRetransmitUI.java'
    selected[retransmit] = sources[retransmit].replace('void i7(', 'void D7(')
    test = 'checks/ImmersiveRuntimeRegressionChecks.java'
    driver = sources[test]
    for old, new in [('vv5.s0', 'qw5.s0'), ('storage.e9', 'storage.f9'), ('am5.d', 'qm5.d'),
                     ('hn5.a', 'xn5.a'), ('"E0"', '"C0"')]:
        driver = driver.replace(old, new)
    selected[test] = driver
    out = work/'chat-3220'
    paths = []
    for name, text in selected.items():
        path = out/'sources'/name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    run(['javac', '--release', '17', '-cp', classpath, '-d', out, *paths])
    return str(out) + ':' + classpath

host = ROOT/'runtime/src/main/java/com/nice/mm/runtime'
java = [*(ROOT/'core/src/main/java').rglob('*.java'), host/'RuntimeServices.java',
        *host.glob('Shared*.java'), host/'host/versions/HostCapabilityManifest.java',
        host/'host/home/HomeScrollTitleSuppression.java', *host.glob('host/monet/*.java'),
        *host.glob('features/home/*.java'), *host.glob('host/homecapsule/*.java'),
        host/'features/homecapsule/HomeCapsuleFeature.java',
        host/'platform/MessageStorage.java',
        host/'host/versions/v8080/GameEmojiDispatch.java', host/'host/chat/ChatBindingContract.java']
run(['javac', '--release', '17', '-cp', cp, '-d', current, *java])
run(['java', '-Xmx512m', '-cp', ':'.join(map(str, Path('/tmp/pl-kotlin-libs').glob('*.jar'))),
     'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
     '-Xfriend-paths='+str(sdk), '-classpath', cp, '-d', current,
     *(host/'host/immersive').glob('*.kt'),
     *(host/'host/home'/name for name in ('HomeServices.kt','HomeExtensionRuntime.kt','HomeContacts.kt')),
     *(host/'host/sidepanel'/name for name in ('PanelServices.kt', 'HomeSidePanelRuntime.kt',
                                               'HomeSidePanelPageLauncher.kt', 'PanelMarkRead.kt'))])
fixtures = platform_fixtures()
driver = ROOT/'scripts/fixtures/immersive'
for profile in a.profiles:
    jvm = ['java', '-ea', '-Djava.awt.headless=true', '-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
           '-Dnice.profile='+('V8080_3220' if profile == '8080' else 'V8078_3180'),
           '-Dnice.candidate='+str(a.candidate).lower()]
    work = a.work/profile
    platform, native, tests = (work/name for name in ('platform','native','tests'))
    tests.mkdir(parents=True)
    cpath = ':'.join(map(str, [platform, tests, native, current, sdk, *dependencies]))
    sources = dict(fixtures)
    if profile == '8078':
        # Exact return type for the original swipe/mention/recall installation graph.
        sources['lp0/a.java'] = 'package lp0; public interface a {}'
        sources['tn3/c4.java'] = 'package tn3; public interface c4 extends lp0.a {}'
        sources['gp0/j1.java'] = sources['gp0/j1.java'].replace('static Object v(Class<?> key)',
                                                                'static lp0.a v(Class<?> key)')
    for folder in ('balance','message','forward','gameemoji','terminate','home'):
        for f in (ROOT/'scripts/fixtures'/folder).glob('*.java'):
            if f.name not in ('SnsFakeSharedChecks.java','PlPlusMenuChecks.java','ChatBinding8080Checks.java'):
                sources['checks/'+f.name] = f.read_text()
    for name in ('PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java'):
        sources['checks/'+name] = (ROOT/'runtime/src/test/java/com/nice/mm/runtime'/name).read_text()
    for name in ('AppearanceEnvironment.java', 'ImmersiveDesktopChecks.java','ImmersiveInstallRegressionChecks.java',
                 'ImmersiveRuntimeRegressionChecks.java','ImmersiveWindowOwnershipChecks.java',
                 'ImmersiveBackgroundResumeChecks.java','ImmersiveFirstChatChecks.java',
                 'ViewGroupTouchSharingChecks.java'):
        sources['checks/'+name] = (driver/name).read_text()
    if profile == '8080':
        from immersive_8080_fixtures import add_display_host
        add_display_host(sources)
        sources['checks/ImmersiveDisplay8080Checks.java'] = (driver/'ImmersiveDisplay8080Checks.java').read_text()
        replacements = [('ui.v5','ui.t5'),('ui/v5','ui/t5'),
                        ('ui.uf','ui.wf'),('ui/uf','ui/wf'),
                        ('ui.gk','ui.ok'),('ui/gk','ui/ok'),
                        ('component.v2','component.a3'),('component/v2','component/a3'),
                        ('jo5.y0','cp5.a1'),('jo5/y0','cp5/a1')]
        updated = {}
        for name, text in sources.items():
            for old,new in replacements:
                name=name.replace(old,new);text=text.replace(old,new)
            for old,new in [('v5','t5'),('uf','wf'),('gk','ok')]:
                if name=='com/tencent/mm/ui/'+new+'.java':
                    text=text.replace('class '+old+' ', 'class '+new+' ').replace(' '+old+'(', ' '+new+'(')
            if name=='cp5/a1.java':
                text=text.replace('package jo5;', 'package cp5;').replace('class y0 ', 'class a1 ').replace(' y0(', ' a1(').replace('void Y(', 'void X(')
            if name.endswith('/HomeExtensionChecks.java'):
                text=text.replace('adapter.Y(list)', 'adapter.X(list)')
            if name.endswith('component/a3.java'):
                text=text.replace('class v2 ', 'class a3 ').replace(' v2(', ' a3(')
            if name.endswith('/ChattingUIFragment.java') or name.endswith('/SideOwnerChecks.java'):
                text=text.replace('a1()', 'Z0()').replace('c1()', 'b1()')
            if name.endswith('/ImmersiveRuntimeRegressionChecks.java'):
                text=text.replace('getMethod("a1")','getMethod("Z0")').replace('getMethod("c1")','getMethod("b1")')
            if name.endswith('taskbar/ui/b0.java') or name.endswith('/ImmersiveDesktopChecks.java'):
                for old,new in [('P','R'),('x0','G1'),('I','K'),('u','w'),('v','x'),('q','s')]:
                    text=re.sub(r'\b'+old+r'\b',new,text)
            if name.endswith('/t.java') and 'taskbar' in name:
                text=text.replace('View a()', 'View c()')
            if name.endswith('/ImmersiveDesktopChecks.java'):
                text=text.replace('public View a()', 'public View c()')
            updated[name]=text
        sources=updated
    # Include every apply (some drivers use s.values) and the exact environment of this host.
    for name,text in list(sources.items()):
        if name.startswith('checks/Immersive') or name.endswith('/SideOwnerChecks.java'):
            text = re.sub(r'(registry\.apply\((?:session\.|s\.)?values,\s*)3180\)', r'\1SideOwnerChecks.ENV)', text)
            text = text.replace('FeatureContext.class.getDeclaredConstructors()[0]',
                    'FeatureContext.class.getDeclaredConstructor(FeatureDefinition.class, Map.class, '
                    'FeatureController.Session.class, FeatureResources.class, java.util.function.Consumer.class, FeatureEnvironment.class)')
            text = text.replace('(java.util.function.Consumer<Throwable>) errors::add);',
                                '(java.util.function.Consumer<Throwable>) errors::add, SideOwnerChecks.ENV);')
        if name.endswith('/SideOwnerChecks.java'):
            marker='public final class SideOwnerChecks {'
            text=text.replace(marker, marker+'\n static final com.nice.mm.core.feature.FeatureEnvironment ENV = '
                              'AppearanceEnvironment.selected(com.nice.mm.core.host.HostCapability.FOUR_PAGE_IMMERSIVE);')
            text=text.replace('3180,', 'ENV.profile().versionCode(),')
        sources[name]=text
    paths=[]
    for name,text in sources.items():
        f=platform/'sources'/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);paths.append(f)
    exports='java.base/jdk.internal.org.objectweb.asm=ALL-UNNAMED'
    run(['javac','--add-exports',exports,'-cp',cpath,'-d',tests,driver/'ImmersiveNativeFixtures.java'])
    inventory = a.inventory_8080 if profile=='8080' else ROOT/'docs/evidence/home-side/immersive-install/host-3180-declarations.json'
    run(['java','--add-exports',exports,'-cp',cpath,'ImmersiveNativeFixtures',inventory,native,'--desktop-state'])
    run(['javac','--release','17','-cp',cpath,'-d',platform,*paths])
    alias=platform/'com/tencent/mm/ui/chatting/viewitems/ix.class'
    alias.with_name('if.class').write_bytes(alias.read_bytes().replace(b'viewitems/ix',b'viewitems/if'))
    run([*jvm,
         '-Dnice.install.files='+str(work/'host-files'),'-cp',cpath,'com.nice.mm.runtime.ImmersiveDesktopChecks'])
    install_cp=':'.join(map(str,[native,platform,tests,current,sdk,*dependencies]))
    run([*jvm,
         '-Dnice.install.files='+str(work/'install-files'),'-cp',install_cp,'com.nice.mm.runtime.ImmersiveInstallRegressionChecks'])
    checks = ['HomeVisibilitySharingChecks', 'ViewGroupTouchSharingChecks', 'ImmersiveFirstChatChecks']
    if profile == '8080':
        checks.append('ImmersiveDisplay8080Checks')
    chat_checks = ('ImmersiveRuntimeRegressionChecks', 'ImmersiveBackgroundResumeChecks')
    chat_cp = cpath
    if profile == '8078' or not a.display_only_8080:
        if profile == '8080':
            chat_cp = chat_runtime_classpath(work, sources, cpath)
        checks.extend(chat_checks)
    else:
        print('8080 display-only: full swipe/mention/recall graph NOT RUN', flush=True)
    for check in checks:
        runtime_cp = chat_cp if check in chat_checks else cpath
        run([*jvm, '-Dnice.install.files='+str(work/check),'-cp',runtime_cp,'com.nice.mm.runtime.'+check])
    check_footer_layout(work, sources, cpath, jvm, driver)
    print('PASS',profile,'desktop production renderer and cleanup on explicit JVM/native declaration boundaries',flush=True)
