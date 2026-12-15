"""Actual dual-profile declarations with current renderer and explicit JVM platform bodies."""
from pathlib import Path
import argparse
import json
import subprocess
from check_immersive_desktop import platform_fixtures

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk', type=Path, required=True)
p.add_argument('--work', type=Path, required=True)
p.add_argument('--inventory-8080', type=Path, required=True)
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
host = ROOT/'runtime/src/main/java/com/nice/mm/runtime'
java = [*(ROOT/'core/src/main/java').rglob('*.java'), host/'RuntimeServices.java',
        *host.glob('Shared*.java'), host/'host/versions/HostCapabilityManifest.java',
        host/'host/versions/v8080/GameEmojiDispatch.java', host/'host/chat/ChatBindingContract.java']
run(['javac', '--release', '17', '-cp', cp, '-d', current, *java])
run(['java', '-Xmx512m', '-cp', ':'.join(map(str, Path('/tmp/pl-kotlin-libs').glob('*.jar'))),
     'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect', '-jvm-target', '17',
     '-Xfriend-paths='+str(sdk), '-classpath', cp, '-d', current,
     *(host/'host/immersive').glob('*.kt')])
fixtures = platform_fixtures()
driver = ROOT/'scripts/fixtures/immersive'
for profile in ('8078', '8080'):
    work = a.work/profile
    platform, native, tests = (work/name for name in ('platform','native','tests'))
    tests.mkdir(parents=True)
    cpath = ':'.join(map(str, [platform, tests, native, current, sdk, *dependencies]))
    sources = dict(fixtures)
    for folder in ('balance','message','forward','gameemoji','terminate','home'):
        for f in (ROOT/'scripts/fixtures'/folder).glob('*.java'):
            if f.name not in ('SnsFakeSharedChecks.java','PlPlusMenuChecks.java','ChatBinding8080Checks.java'):
                sources['checks/'+f.name] = f.read_text()
    for name in ('PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java'):
        sources['checks/'+name] = (ROOT/'runtime/src/test/java/com/nice/mm/runtime'/name).read_text()
    for name in ('ImmersiveDesktopChecks.java','ImmersiveInstallRegressionChecks.java',
                 'ImmersiveRuntimeRegressionChecks.java','ImmersiveWindowOwnershipChecks.java',
                 'ImmersiveBackgroundResumeChecks.java','ViewGroupTouchSharingChecks.java'):
        sources['checks/'+name] = (driver/name).read_text()
    if profile == '8080':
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
                text=text.replace('package jo5;', 'package cp5;').replace('class y0 ', 'class a1 ').replace(' y0(', ' a1(')
            if name.endswith('component/a3.java'):
                text=text.replace('class v2 ', 'class a3 ').replace(' v2(', ' a3(')
            if name.endswith('/ChattingUIFragment.java') or name.endswith('/SideOwnerChecks.java'):
                text=text.replace('a1()', 'Z0()').replace('c1()', 'b1()')
            if name.endswith('/ImmersiveRuntimeRegressionChecks.java'):
                text=text.replace('getMethod("a1")','getMethod("Z0")').replace('getMethod("c1")','getMethod("b1")')
            if name.endswith('/b0.java') or name.endswith('/ImmersiveDesktopChecks.java'):
                import re
                for old,new in [('P','R'),('x0','G1'),('I','K'),('u','w'),('v','x'),('q','s')]:
                    text=re.sub(r'\b'+old+r'\b',new,text)
            if name.endswith('/t.java') and 'taskbar' in name:
                text=text.replace('View a()', 'View c()')
            if name.endswith('/ImmersiveDesktopChecks.java'):
                text=text.replace('public View a()', 'public View c()')
            updated[name]=text
        sources=updated
    # Test-only admission, without publishing any runtime manifest capability.
    for name,text in list(sources.items()):
        if name.endswith('Checks.java'):
            text=text.replace('registry.apply(values, 3180)', 'registry.apply(values, SideOwnerChecks.ENV)')
            text=text.replace('registry.apply(session.values,3180)', 'registry.apply(session.values,SideOwnerChecks.ENV)')
            text=text.replace('registry.apply(session.values, 3180)', 'registry.apply(session.values, SideOwnerChecks.ENV)')
        if name.endswith('/SideOwnerChecks.java'):
            marker='public final class SideOwnerChecks {'
            text=text.replace(marker,marker+'\n static final com.nice.mm.core.feature.FeatureEnvironment ENV = new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.V'+profile+('_3220' if profile=='8080' else '_3180')+', java.util.Set.of(com.nice.mm.core.host.HostCapability.values()));')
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
    run(['java','-ea','-Djava.awt.headless=true','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
         '-Dnice.install.files='+str(work/'host-files'),'-cp',cpath,'com.nice.mm.runtime.ImmersiveDesktopChecks'])
    install_cp=':'.join(map(str,[native,platform,tests,current,sdk,*dependencies]))
    run(['java','-ea','-Djava.awt.headless=true','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
         '-Dnice.install.files='+str(work/'install-files'),'-cp',install_cp,'com.nice.mm.runtime.ImmersiveInstallRegressionChecks'])
    for check in ('ImmersiveRuntimeRegressionChecks','ViewGroupTouchSharingChecks','ImmersiveBackgroundResumeChecks'):
        run(['java','-ea','-Djava.awt.headless=true','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
             '-Dnice.install.files='+str(work/check),'-cp',cpath,'com.nice.mm.runtime.'+check])
    print('PASS',profile,'desktop production renderer and cleanup on explicit JVM/native declaration boundaries',flush=True)
