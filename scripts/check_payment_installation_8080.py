"""Current payment overlay plus dual-build full installer regression on retained SDK dependencies.
This is explicitly provisional capability injection, not formal manifest admission or full SDK validation.
"""
from pathlib import Path
import argparse
import ast
import json
import subprocess
import tempfile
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
sdk=Path(metadata['classes_dir']);deps=[Path(p) for p in metadata['dependencies']]
libs=Path('/tmp/pl-kotlin-libs')
overlay=work/'current';overlay.mkdir()
java=list((ROOT/'core/src/main/java').rglob('*.java'))
java+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime').glob('*.java'))
for folder in ['host/payment','features/redpacket','features/transfer','host/versions']:
    java+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime'/folder).rglob('*.java'))
kotlin=[]
for folder in ['host/payment','features/redpacket','features/transfer']:
    kotlin+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime'/folder).rglob('*.kt'))
cp=':'.join(map(str,[overlay,sdk,*deps]))
if args.overlay:
    overlay=args.overlay.resolve()
    assert (overlay/'com/nice/mm/runtime/host/payment/PaymentVideo8080.class').is_file()
else:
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
# The only Nice fixture in runtime is Android identity capture; native loader inspection
# cannot run on JVM. Production compilation above uses the actual HostEnvironment.
fixtures['com/nice/mm/runtime/host/HostEnvironment.java']='''package com.nice.mm.runtime.host;public final class HostEnvironment{
 public static void requireWorker(){if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new IllegalStateException();}
 public static com.nice.mm.core.host.HostIdentity capture(android.app.Application a){return new com.nice.mm.core.host.HostIdentity("com.tencent.mm","com.tencent.mm",3180,0,a.getClassLoader(),java.util.List.of(new com.nice.mm.core.host.HostIdentity.Source("fixture.apk",1,1)));}}
'''
for version in ([args.version] if args.version else (3180,3220)):
    test=work/str(version);test.mkdir()
    current=dict(fixtures)
    if version==3220:
        # Native task declarations are the separately validated exact 3220 fixture graph.
        video=ROOT/'scripts/check_payment_video_8080.py';prefix=[]
        for node in ast.parse(video.read_text()).body:
            if isinstance(node,ast.With):break
            prefix.append(node)
        vn={'__file__':str(video)};exec(compile(ast.Module(prefix,type_ignores=[]),str(video),'exec'),vn)
        video_fixtures={n:t for n,t in vn['fixtures'].items() if not n.startswith(('android/','com/nice/')) and n!='Video8080Checks.java'}
    for name in ['PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java']:
        current['com/nice/mm/runtime/'+name]=(ROOT/'runtime/src/test/java/com/nice/mm/runtime'/name).read_text()
    sources=[]
    for name,text in current.items():
        if version==3220:
            for old,new in [('3180','3220'),('pc5','gd5'),('q16','q26'),('p35','e55'),('tn3','gp3'),('dx0','xx0'),
                            ('modelbase.m1','modelbase.n1'),('modelbase/m1','modelbase/n1'),('class m1','class n1'),('h(m1 ','h(n1 '),
                            ('modelbase.r1','modelbase.s1'),('modelbase/r1','modelbase/s1'),('class r1','class s1'),('List<m1>','List<n1>'),
                            ('storage.f9','storage.g9'),('storage/f9','storage/g9'),('class f9','class g9'),('storage.e9','storage.f9'),('storage/e9','storage/f9'),('class e9','class f9'),
                            ('Bb(','Cd('),('"Bb"','"Cd"'),('gp0','zp0'),('v51','q61'),('r0','s0'),('ph5','fi5'),('rn3','ep3'),(' a1 ',' c1 '),('rn3/a1','ep3/c1'),('a1.java','c1.java'),('ep3.a1','ep3.c1'),('interface a1','interface c1'),
                            ('qs5.v5','lt5.d5'),('qs5/v5','lt5/d5'),('class v5','class d5'),('b41.k7','w41.l7'),('b41/k7','w41/l7'),('interface k7','interface l7'),(' ij(',' Mj('),
                            ('v61','q71'),('d1','e1'),('qv','vv'),('pv','uv'),('ou5','jv5'),(' ej(',' Hj('),('b72','i82'),(' fj(',' Ij('),(' String v()',' String w()'),(' void Y(',' void Z('),('p95','ga5'),
                            ('tc2','be2'),('n5','q5'),('k6','r6'),('q3','u3'),('y2','a3'),('fav.o','fav.n'),('fav/o','fav/n'),('interface o','interface n'),(' sj(',' Vj('),('fav.ui.x5','fav.ui.i6'),('fav/ui/x5','fav/ui/i6'),('class x5','class i6'),
                            ('utils/x','utils/d0'),('utils.x','utils.d0'),('class x ','class d0 '),('public x(','public d0('),(' Pair M(',' Pair O('),(' int D(',' int F(')]:
                name=name.replace(old,new);text=text.replace(old,new)
        if name.endswith(('PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java')):
            text=text.replace('check(installed[0] && errors.isEmpty(), "Full production root installed");','for(var failure:errors)failure.printStackTrace();check(installed[0] && errors.isEmpty(), "Full production root installed");')
            # Fixture capabilities include pending payment contracts intentionally. Final admission
            # is tested separately only after the reviewed manifest publishes them.
            text=text.replace('registry.apply(values, '+str(version)+')','registry.apply(values, new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.'+('V8078_3180' if version==3180 else 'V8080_3220')+', java.util.Set.of(com.nice.mm.core.host.HostCapability.values())))')
        path=test/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);sources.append(path)
    # Apply native 3220 video declarations after remapping old installer declarations.
    if version==3220:
        for name,text in video_fixtures.items():
            if name=='com/tencent/mm/plugin/msg/MsgIdTalker.java':
                text=text.replace('public MsgIdTalker(long id,String t)', 'public MsgIdTalker(){this(0,"");}public MsgIdTalker(long id,String t)')
            if name=='zp0/j1.java':continue
            path=test/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text)
            if path not in sources:sources.append(path)
    tcp=':'.join(map(str,[test,overlay,sdk,*deps]))
    subprocess.run(['javac','--release','17','-cp',tcp,'-d',str(test),*map(str,sources)],check=True)
    subprocess.run(['java','-Dnice.install.source='+str(Path(__file__).resolve()),'-Dnice.install.files='+str(test),'-cp','/tmp/join-json-20240303.jar:'+tcp,'com.nice.mm.runtime.PaymentInstallationBudgetChecks'],check=True,timeout=90)
    print('PASS installation build',version,'provisional capabilities; current overlay, retained other dependencies',flush=True)
