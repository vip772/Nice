"""Dual-profile real floating installers and query/store on explicit JVM native boundaries."""
from pathlib import Path
import argparse
import ast
import json
import re
import subprocess
from floating_install_fixtures import extend as floating
from group_statistics_fixtures import extend as statistics

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk', type=Path, required=True)
p.add_argument('--work', type=Path, required=True)
p.add_argument('--manifest', action='store_true')
a = p.parse_args()
a.work.mkdir(parents=True, exist_ok=False)
meta = json.loads((a.sdk/'validation.json').read_text())
sdk = Path(meta['classes_dir']); deps = meta['dependencies']
source = ROOT/'scripts/check_immersive_first_chat.py'
nodes = []
for n in ast.parse(source.read_text()).body:
    if isinstance(n, ast.FunctionDef) and n.name == 'sdk_inputs': break
    nodes.append(n)
ns = {'__file__':str(source)}
exec(compile(ast.Module(nodes, type_ignores=[]), str(source), 'exec'), ns)
floating_base = floating(ns['fixtures'])
base = statistics(floating_base)
header_source = ROOT/'scripts/check_floating_header.py'
header_ns = {'fixtures':dict(floating_base)}
header_nodes = [n for n in ast.parse(header_source.read_text()).body if 107 <= n.lineno <= 134]
exec(compile(ast.Module(header_nodes,type_ignores=[]),str(header_source),'exec'),header_ns)
header_base = header_ns['fixtures']
current = a.work/'current'; current.mkdir()
java = list((ROOT/'core/src/main/java').rglob('*.java'))
java += [P/'RuntimeServices.java', *P.glob('Shared*.java'),
         P/'host/versions/v8080/GameEmojiDispatch.java',P/'host/versions/HostCapabilityManifest.java',
         P/'host/chat/ChatBindingContract.java',P/'host/HostDirectory.java',P/'host/HostEnvironment.java',
         * (P/'host/groupstatistics').glob('*.java'),
         * (P/'features/floating').glob('*.java'),
         *[P/x for x in ('host/monet/MonetSurfaceHandoff.java','host/monet/MonetUiTheme.java',
           'host/monet/MonetColorPolicy.java','host/WindowStatusBarHandoff.java','host/WindowLayoutHandoff.java',
           'platform/HostRecoverySignals.java')]]
kotlin = sorted((P/'host/floating').glob('*.kt'))
cp = ':'.join(map(str,[current,sdk,*deps]))
def run(cmd): subprocess.run(list(map(str,cmd)),check=True,cwd=a.work)
compiler = ['java','-Xmx512m','-cp',':'.join(map(str,Path('/tmp/pl-kotlin-libs').glob('*.jar'))),
            'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17']
run([*compiler,'-Xfriend-paths='+str(sdk),'-classpath',cp,'-d',current,*kotlin,*java])
run(['javac','--release','17','-cp',cp,'-d',current,*java])
print('PASS current floating/core/shared/query/store SDK/API102 compilation; unchanged dependencies retained',flush=True)
driver_paths = [ROOT/'scripts/fixtures/floating'/(name+'.java') for name in (
    'FloatingInstallerChecks','FloatingNavigationOwner','FloatingFooterRecoveryChecks',
    'FloatingFooterRenderingChecks','FloatingFooterShadowChecks')]
driver_paths += [ROOT/'scripts/fixtures/groupstatistics/GroupStatisticsRuntimeChecks.java']
drivers = {f.name:f.read_text() for f in driver_paths}
drivers['FloatingHeaderSeparatedChecks.java']=(ROOT/'scripts/fixtures/floating_header/FloatingHeaderSeparatedChecks.java').read_text()
for modern in (False, True):
    profile = 'V8080_3220' if modern else 'V8078_3180'
    work=a.work/('8080' if modern else '8078');work.mkdir()
    platform=work/'platform';platform.mkdir();tests=work/'tests';tests.mkdir()
    sources=dict(base); header_sources=dict(header_base); checks=dict(drivers)
    if modern:
        replacements=[('C1','r1'),('s2','f2'),('n2','a2'),('chat.b9','chat.t8'),('chat/b9','chat/t8'),
          ('class b9 ','class t8 '),('lv5','gw5'),('n;->F()I','n;->E()I'),('int F()','int E()'),
          ('"F"','"E"'),('ScrollLayout;->b(','ScrollLayout;->c('),
          ('ChattingScrollLayout.class.getDeclaredMethod("b"', 'ChattingScrollLayout.class.getDeclaredMethod("c"'),
          ('void b(int y,boolean','void c(int y,boolean'),('tree.scroll.b(', 'tree.scroll.c('),('void a1()','void Z0()'),('"a1"','"Z0"'),
          (' o7()',' M7()'),('gp0','zp0'),('b41.y1','w41.z1'),('b41/y1','w41/z1'),
          ('package b41;public class y1','package w41;public class z1'),
          ('b41.u1','w41.v1'),('b41/u1','w41/v1'),('package b41;public class u1','package w41;public class v1'),
          ('String l(String room','String m(String room')]
        for collection in (sources,header_sources,checks):
            updated={}
            for name,text in collection.items():
                for old,new in replacements:name=name.replace(old,new);text=text.replace(old,new)
                for old,new in [('0x7f0a0f94','0x7f0a0f9b'),('0x7f0a1c39','0x7f0a1c3e'),
                    ('0x7f0a0f6a','0x7f0a0f71'),('0x7f0a021c','0x7f0a0217'),
                    ('0x7f0a021a','0x7f0a0215'),('0x7f0a5ac8','0x7f0a59a1'),
                    ('0x7f0a3ee3','0x7f0a3e8c'),('0x7f0a6ec8','0x7f0a6d8c')]:text=text.replace(old,new)
                updated[name]=text
            collection.clear();collection.update(updated)
        # The 3220 database wrapper has a real distinct superclass and storage return ABI.
        text=sources['zp0/j1.java'];start=text.index('public static class Db {')
        db=text[start+len('public static class Db {'):].rsplit('}}',1)[0]
        sources['gg5/k0.java']='package gg5;public class k0 {'+db+'}'
        sources['zp0/j1.java']='''package zp0;public class j1 {
          public static volatile boolean ready=true;public static boolean a(){return ready;}
          public static final b0 storage=new b0();public static b0 x(){return storage;}}'''
        sources['zp0/b0.java']='package zp0;public class b0 {public gg5.k0 f=new gg5.k0();}'
        checks={k:v.replace('import zp0.j1.Db;','import gg5.k0;').replace('Db','k0') for k,v in checks.items()}
        checks={k:v.replace('new HostDirectory(getClass().getClassLoader())',
                  'new HostDirectory(getClass().getClassLoader(),HostProfile.V8080_3220)') for k,v in checks.items()}
    env=('com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(HostProfile.'+profile+')'
         if a.manifest else 'explicitEnvironment()')
    for name,text in checks.items():
        if name in ('FloatingInstallerChecks.java','GroupStatisticsRuntimeChecks.java'):
            text=text.replace('registry.apply(values, 3180)', 'registry.apply(values, environment())')
            at=text.rfind('}')
            text=text[:at]+'''static FeatureEnvironment overrideEnvironment;
              static FeatureEnvironment environment(){return overrideEnvironment!=null ? overrideEnvironment : '''+env+''';}
              static FeatureEnvironment explicitEnvironment(){
                var caps=EnumSet.allOf(HostCapability.class);
                '''+('caps.remove(HostCapability.LEGACY_CONTRACTS);' if modern else '')+'''
                return new FeatureEnvironment(HostProfile.'''+profile+''',caps);}
              '''+text[at:]
        checks[name]=text
    paths=[]
    for name,text in sources.items():
        path=work/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    testcp=':'.join(map(str,[tests,platform,current,sdk,Path('/tmp/join-json-20240303.jar'),*deps]))
    run(['javac','--release','17','-cp',testcp,'-d',platform,*paths])
    paths=[]
    for name,text in checks.items():
        if name=='FloatingHeaderSeparatedChecks.java':continue
        path=work/'checks'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    run(['javac','--release','17','-cp',testcp,'-d',tests,*paths])
    # The historical floating renderer uses its original fixed window-coordinate body.
    # Statistics has a separate ancestor-coordinate body for overlay geometry; keep
    # each suite's native boundary intact instead of changing its expected values.
    geometry=work/'floating-geometry';geometry.mkdir()
    view=geometry/'View.java';view.write_text(floating_base['android/view/View.java'])
    run(['javac','--release','17','-cp',testcp,'-d',geometry,view])
    for suite in ('FloatingInstallerChecks','FloatingFooterRecoveryChecks','FloatingFooterRenderingChecks',
                  'FloatingFooterShadowChecks','GroupStatisticsRuntimeChecks'):
        suitecp=testcp if suite=='GroupStatisticsRuntimeChecks' else str(geometry)+':'+testcp
        run(['java','-ea','-Djava.awt.headless=true','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
              '-Dnice.install.files='+str(work/'files'),'-cp',suitecp,'com.nice.mm.runtime.'+suite])
    header=work/'header';header.mkdir();paths=[]
    for name,text in header_sources.items():
        path=header/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    headercp=str(header)+':'+testcp
    run(['javac','--release','17','-cp',headercp,'-d',header,*paths])
    driver=header/'FloatingHeaderSeparatedChecks.java';driver.write_text(checks['FloatingHeaderSeparatedChecks.java'])
    run(['javac','--release','17','-cp',headercp,'-d',header,driver])
    run(['java','-ea','-Djava.awt.headless=true','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
         '-Dnice.install.files='+str(work/'header-files'),'-cp',headercp,'com.nice.mm.runtime.FloatingHeaderSeparatedChecks'])
    gate=work/'Gates.java'
    gate.write_text('''package com.nice.mm.runtime;
      import com.nice.mm.core.host.*;import com.nice.mm.core.feature.*;import java.util.*;
      public class Gates {public static void main(String[] args)throws Exception{
        for(String owner:List.of("floating_chat_header","floating_chat_footer","floating_group_statistics")){
          HostCapability cap=HostCapability.valueOf(owner.toUpperCase());
          for(boolean unknown:new boolean[]{false,true}){
            var caps=EnumSet.allOf(HostCapability.class);caps.remove(HostCapability.LEGACY_CONTRACTS);
            if(!unknown)caps.remove(cap);
            var env=new FeatureEnvironment(unknown?HostProfile.UNKNOWN:HostProfile.'''+profile+''',caps);
            if(owner.equals("floating_group_statistics")){
              GroupStatisticsRuntimeChecks.overrideEnvironment=env;
              Class<?> type=Class.forName("com.nice.mm.runtime.GroupStatisticsRuntimeChecks$Session");
              var ctor=type.getDeclaredConstructor();ctor.setAccessible(true);
              try(var session=(AutoCloseable)ctor.newInstance()){
                var set=type.getDeclaredMethod("set",String.class,boolean.class);set.setAccessible(true);set.invoke(session,owner,true);
                if(!FloatingInstallerChecks.hooks.isEmpty())throw new AssertionError("Statistics gate installed native hooks");
              }finally{GroupStatisticsRuntimeChecks.overrideEnvironment=null;}
            }else{
              FloatingInstallerChecks.overrideEnvironment=env;
              try(var session=new FloatingInstallerChecks.Session()){
                session.set(owner,true);
                if(!FloatingInstallerChecks.hooks.isEmpty()||session.handles().used()!=0)throw new AssertionError("Floating gate acquired resources");
              }finally{FloatingInstallerChecks.overrideEnvironment=null;}
            }
          }
        }System.out.println("PASS three independent missing-capability and UNKNOWN gates: zero native hooks/resources");
      }}''')
    run(['javac','--release','17','-cp',testcp,'-d',tests,gate])
    run(['java','-ea','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
         '-Dnice.install.files='+str(work/'gate-files'),'-cp',testcp,'com.nice.mm.runtime.Gates'])
    print('PASS floating '+profile+' real installers/query/store; native/platform doubles, not ART/pixels',flush=True)
