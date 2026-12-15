"""Offline payment roots and lifecycle using the published manifest and retained SDK dependencies.
Host declarations, native interception and Android are doubles.
"""
from pathlib import Path
import argparse
import ast
import json
import re
import subprocess
import sys

ROOT=Path(__file__).resolve().parents[1]
sys.path.insert(0,str(ROOT/'scripts'))
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--sdk',type=Path,required=True)
parser.add_argument('--work',type=Path,required=True)
parser.add_argument('--overlay',type=Path,help='Reuse this session current payment overlay after fixture-only changes')
parser.add_argument('--version',type=int,choices=(3180,3220),help='Run one build after fixture-only corrections')
args=parser.parse_args()
work=args.work.resolve();work.mkdir(parents=True,exist_ok=True)
assert not any(work.iterdir()), 'Use fresh output'
metadata=json.loads((args.sdk/'validation.json').read_text())
assert metadata['result']=='PASS' and not metadata['changed_inputs'], 'Need a successful retained SDK receipt'
sdk=Path(metadata['classes_dir']);deps=[Path(p) for p in metadata['dependencies']]
libs=Path('/tmp/pl-kotlin-libs')
overlay=work/'current';overlay.mkdir()
runtime=ROOT/'runtime/src/main/java/com/nice/mm/runtime'
java=list((ROOT/'core/src/main/java').rglob('*.java'))
java+=list(runtime.glob('*.java'))
# Compile HostRuntime's current entry contract and profile-bound picker constructors together.
java += [runtime / name for name in ('entry/SettingsEntry.java', 'host/HostTransferAccounts.java',
                                    'host/HostGroupMembersPage.java', 'host/HostContactPage.java')]
for folder in ['host/payment','features/redpacket','features/transfer','host/versions']:
    java+=list((runtime/folder).rglob('*.java'))
kotlin=[runtime/'host/groupbar/GroupBarPicker.kt']
for folder in ['host/payment','features/redpacket','features/transfer']:
    kotlin+=list((runtime/folder).rglob('*.kt'))
cp=':'.join(map(str,[overlay,sdk,*deps]))
if args.overlay:
    overlay=args.overlay.resolve()
    assert (overlay/'com/nice/mm/runtime/host/payment/PaymentVideo8080.class').is_file()
else:
    print('Current working tree:',len(java),'Java,',len(kotlin),'Kotlin inputs',flush=True)
    subprocess.run(['java','-Xmx512m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',cp,'-d',str(overlay),*map(str,kotlin),*map(str,java)],check=True)
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(overlay),*map(str,java)],check=True)
old=ROOT/'scripts/check_payment_installation_budget.py'
nodes=[]
for node in ast.parse(old.read_text()).body:
    if isinstance(node,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='java' for t in node.targets):break
    nodes.append(node)
ns={'__file__':str(old)}
exec(compile(ast.Module(nodes,type_ignores=[]),str(old),'exec'),ns)
fixtures=ns['fixtures']
# Android identity capture and directory data are doubles. The application class loader
# sees the selected host declarations only; no device lookup is performed.
fixtures['com/nice/mm/runtime/host/HostEnvironment.java']='''package com.nice.mm.runtime.host;public final class HostEnvironment{
 public static void requireWorker(){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new IllegalStateException();}
 public static com.nice.mm.core.host.HostIdentity capture(android.app.Application a){return new com.nice.mm.core.host.HostIdentity("com.tencent.mm","com.tencent.mm",3180,0,a.getClassLoader(),java.util.List.of(new com.nice.mm.core.host.HostIdentity.Source("fixture.apk",1,1)));}}
'''
fixtures['android/content/Context.java']=fixtures['android/content/Context.java'].replace(
    'public Context getApplicationContext()', 'public <T> T getSystemService(Class<T> type){return null;}public Context getApplicationContext()')
fixtures['android/content/ContentResolver.java']=fixtures['android/content/ContentResolver.java'].replace(
    'public static final java.util.Set<String> records=',
    'public static byte[] config;public static final java.util.Set<String> records=').replace(
    'if(method.equals("transfer-record")){', '''if(method.equals("payment-snapshot")){
   android.os.Bundle reply=new android.os.Bundle();reply.putBoolean("ok",true);
   reply.putString("epoch","00000000-0000-0000-0000-000000000000");reply.putByteArray("config",config);return reply;
  }if(method.equals("transfer-record")){''')

# Translate identifiers once, never substrings (e.g. e9 -> f9 must not then become g9).
# Unrelated packages reuse a1, h6, o and x; those declarations are mapped only at their origin.
identifiers = {
    '3180':'3220', 'pc5':'gd5', 'q16':'q26', 'p35':'e55', 'tn3':'gp3', 'dx0':'xx0',
    'm1':'n1', 'r1':'s1', 'f9':'g9', 'e9':'f9', 'gp0':'zp0', 'v51':'q61',
    'r0':'s0', 'ph5':'fi5', 'rn3':'ep3', 'qs5':'lt5', 'v5':'d5', 'b41':'w41', 'k7':'l7',
    'ij':'Mj', 'v61':'q71', 'd1':'e1', 'qv':'vv', 'pv':'uv', 'ou5':'jv5', 'ej':'Hj',
    'b72':'i82', 'fj':'Ij', 'Y':'Z', 'p95':'ga5', 'tc2':'be2', 'mr0':'is0', 'rq0':'nr0',
}


def modern_fixtures(source):
    mapped = {}
    for name, text in source.items():
        if name.startswith(('s61/', 'qs5/d2.')):
            continue  # the old video contract must not satisfy a 3220 lookup
        tokens = identifiers.copy()
        if name.startswith(('rn3/', 'qs5/v5.')):
            tokens['a1'] = 'c1'
        if name.startswith(('tc2/', 'com/tencent/mm/plugin/fav/')):
            tokens.update(h6='r6', h5='q5', m3='u3', s2='a3', o='n', x5='i6', sj='Vj', H='K')
        if name.startswith(('com/tencent/mm/plugin/wallet_core/utils/', 'com/tencent/mm/plugin/remittance/model/')):
            tokens['x'] = 'd0'
        if name == 'com/tencent/mm/pluginsdk/model/app/k0.java':
            tokens.update(M='O', D='F')
        if name == 'b72/h.java':
            tokens['v'] = 'w'
        # Only an unrelated storage owner for the coexistence test, not the mention installer.
        # 3220 declares a(f9, boolean, boolean):long, not the tentative Cd(f9, boolean).
        if name == 'com/tencent/mm/storage/f9.java':
            text = text.replace('Bb(e9 message,boolean notify)', 'a(e9 message,boolean notify,boolean flag)')
        if name.endswith('/TransferInstallationBudgetChecks.java'):
            text = text.replace('getDeclaredMethod("Bb",', 'getDeclaredMethod("a",').replace(
                'Class.forName("com.tencent.mm.storage.e9"), boolean.class);',
                'Class.forName("com.tencent.mm.storage.e9"), boolean.class, boolean.class);')
            assert '"Bb"' not in text and 'boolean.class, boolean.class);' in text, name

        def remap(value):
            return re.sub(r'\b\w+\b', lambda m: tokens.get(m[0], m[0]), value)

        target = remap(name)
        assert target not in mapped, target
        mapped[target] = remap(text)

    video = ROOT/'scripts/check_payment_video_8080.py'
    prefix = []
    for node in ast.parse(video.read_text()).body:
        if isinstance(node, ast.With):
            break
        prefix.append(node)
    vn = {'__file__':str(video)}
    exec(compile(ast.Module(prefix,type_ignores=[]),str(video),'exec'),vn)
    for name, text in vn['fixtures'].items():
        if name.startswith(('android/', 'com/nice/')) or name in ('Video8080Checks.java', 'fi5/n0.java'):
            continue  # keep the installation-only service double that rejects business lookups
        if name == 'zp0/j1.java':
            # j1 also owns the queue declaration; neither service may run during installation.
            text = mapped[name].replace('class j1 {', 'class j1 {public static f b(){throw new AssertionError();}')
        mapped[name] = text
    return mapped


for version in ([args.version] if args.version else (3180,3220)):
    test=work/str(version);test.mkdir()
    current=dict(fixtures)
    for name in ['PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java']:
        text=(ROOT/'runtime/src/test/java/com/nice/mm/runtime'/name).read_text()
        assert 'registry.apply(values, 3180)' in text, name
        text=text.replace('registry.apply(values, 3180)', 'registry.apply(values, PaymentProfileChecks.ENV)')
        text=text.replace('private static void awaitMessages(', 'static void awaitMessages(')
        current['com/nice/mm/runtime/'+name]=text
    if version==3220:
        current=modern_fixtures(current)
        print('3220: adjacent storage target is a synthetic owner only, not mention feature validation',flush=True)
    sources=[ROOT/'scripts/fixtures/payment_installation/PaymentProfileChecks.java']
    for name,text in current.items():
        path=test/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);sources.append(path)
    tcp=':'.join(map(str,[test,overlay,sdk,*deps]))
    subprocess.run(['javac','--release','17','-cp',tcp,'-d',str(test),*map(str,sources)],check=True)
    profile='V8078_3180' if version==3180 else 'V8080_3220'
    subprocess.run(['java','-Dnice.install.source='+str(Path(__file__).resolve()),'-Dnice.install.files='+str(test),
                    '-Dnice.install.profile='+profile,
                    '-cp','/tmp/join-json-20240303.jar:'+tcp,'com.nice.mm.runtime.PaymentProfileChecks'],check=True,timeout=90)
    print('PASS installation build',version,'published manifest',
          'reused overlay' if args.overlay else 'fresh overlay', 'retained other dependencies; offline doubles',flush=True)
