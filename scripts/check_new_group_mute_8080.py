"""Real new-group-mute adapters and installer against two exact JVM ABIs.
RuntimeServices dependencies reuse the retained SDK; current core/native adapter sources compile here.
"""
from pathlib import Path
import ast
import os
import subprocess
import sys
import tempfile
from dpi_fixtures import FIXTURES as ANDROID
from dpi_child_fixtures import FIXTURES as CHILD
from new_group_mute_fixtures import FIXTURES as HOST
from new_group_mute_coexistence_fixtures import FIXTURES as RELATED
ROOT=Path(__file__).resolve().parents[1]
source=ROOT/'scripts/check_group_member_history.py'
nodes=[]
for node in ast.parse(source.read_text()).body:
 if isinstance(node,ast.FunctionDef) and node.name=='run':break
 nodes.append(node)
ns={'__file__':str(source)}
exec(compile(ast.Module(body=nodes,type_ignores=[]),str(source),'exec'),ns)
sdk=Path(os.environ.get('NICE_GROUP_SDK','/tmp/nice-wechat8080-sdk-final/runtime'))
manifest='--manifest' in sys.argv
profile_coexistence='--profile-coexistence' in sys.argv
mapping={
 'pc5.yt4':'gd5.rw4','pc5.zz':'gd5.j00','pc5.a00':'gd5.k00','pc5.q16':'gd5.q26',
 'package pc5;':'package gd5;','class yt4':'class rw4','class zz':'class j00','class a00':'class k00','class q16':'class q26',
 'q16 d':'q26 d','zz L1':'j00 M1','LinkedList<a00>':'LinkedList<k00>',
 'x91':'sa1','b41.u1':'w41.v1','b41.y1':'w41.z1','b41.md':'w41.od',
 'package b41;':'package w41;','class u1':'class v1','class y1':'class z1','class md':'class od',
 'List<String> m(':'List<String> n(','boolean t(':'boolean u(','u1.class':'v1.class','"t"':'"u"',
 'w41.v1.t(':'w41.v1.u(',
 'tn3':'gp3','gp0':'zp0','lp0':'eq0','vf0':'kg0','uf0':'jg0','ph5':'fi5','pe5':'ff5','od5':'ee5','lb2':'tc2',
 'com.tencent.mm.storage.y3':'com.tencent.mm.storage.z3','com.tencent.mm.storage.j4':'com.tencent.mm.storage.k4',
 'class y3':'class z3',' y3 ':' z3 ','new y3()':'new z3()','class j4':'class k4',' y3(':' z3(',
 ' cj()':' Fj()',' bj(':' Ej(',
 '.Z1':'.a2','.L1':'.M1','String Z1':'String a2','int i2,h2':'int j2,i2',
}
pathmap={'pc5/yt4':'gd5/rw4','pc5/zz':'gd5/j00','pc5/a00':'gd5/k00','pc5/q16':'gd5/q26',
 'x91/':'sa1/','b41/u1':'w41/v1','b41/y1':'w41/z1','b41/md':'w41/od',
 'tn3/':'gp3/','gp0/':'zp0/','lp0/':'eq0/','vf0/':'kg0/','uf0/':'jg0/','ph5/':'fi5/','pe5/':'ff5/','od5/':'ee5/','lb2/':'tc2/',
 '/storage/y3':'/storage/z3','/storage/j4':'/storage/k4'}
for modern in (False,True):
 fixtures={**ANDROID,**CHILD,**HOST,**RELATED}
 fixturecheck=(ROOT/'scripts/fixtures/groupmute/NewGroupMuteRuntimeChecks.java').read_text()
 concurrent=(ROOT/'scripts/fixtures/groupmute/NewGroupMuteCoexistenceChecks.java').read_text()
 if not profile_coexistence:
  concurrent=concurrent.replace('profileCoexistence(); concurrentCapacity(); closeDuringSubmission();','concurrentCapacity(); closeDuringSubmission();')
  concurrent=concurrent.replace('80 dual-owner cycles, both enable/close orders, eight-callback exact/+1 capacity','eight-callback exact/+1 capacity')
 elif not manifest:
  concurrent=concurrent.replace('definition(PROFILE), c ->', 'definition(PROFILE).withRequirements(FeatureRequirements.required("Profile observer fixture",com.nice.mm.core.host.HostCapability.PROFILE_EXTENSION)), c ->')
 if modern:
  converted={}
  for name,text in fixtures.items():
   if name=='qn/o.java':
    name='tn/p.java';text=text.replace('package qn;', 'package tn;').replace('class o ', 'class p ').replace('public o(', 'public p(').replace('o.class','p.class')
   for old,new in pathmap.items():name=name.replace(old,new)
   for old,new in mapping.items():text=text.replace(old,new)
   text=text.replace('y3','z3')
   converted[name]=text
  fixtures=converted
  for old,new in mapping.items():fixturecheck=fixturecheck.replace(old,new)
  for old,new in mapping.items():concurrent=concurrent.replace(old,new)
  concurrent=concurrent.replace('new qn.o(', 'new tn.p(')
  env='com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220)' if manifest else 'new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,Set.of(com.nice.mm.core.host.HostCapability.NEW_GROUP_MUTE))'
  fixturecheck=fixturecheck.replace(', 3180)',', '+env+')').replace(',3180)',', '+env+')')
  if not manifest:
   fixturecheck=fixturecheck.replace('.findFirst().orElseThrow();','.findFirst().orElseThrow().withRequirements(FeatureRequirements.required("Exact mute business fixture",com.nice.mm.core.host.HostCapability.NEW_GROUP_MUTE));')
  fixturecheck=fixturecheck.replace('o.resourceLimit(),smaller);','o.resourceLimit(),smaller).withRequirements(o.requirements());')
  concurrent=concurrent.replace('registry.apply(values,version);', 'registry.apply(values,'+env+');')
  if profile_coexistence and not manifest:
   concurrent=concurrent.replace('registry.apply(values,'+env+');', 'registry.apply(values,new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,Set.of(com.nice.mm.core.host.HostCapability.NEW_GROUP_MUTE,com.nice.mm.core.host.HostCapability.PROFILE_EXTENSION)));')
 fixtures['com/nice/mm/runtime/NewGroupMuteCoexistenceChecks.java']=concurrent
 fixtures['com/nice/mm/runtime/NewGroupMuteRuntimeChecks.java']=fixturecheck
 with tempfile.TemporaryDirectory(prefix='nice-mute8080-') as temp:
  out=Path(temp);paths=[]
  for name,text in fixtures.items():
   path=out/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
  paths.append(ROOT/'scripts/fixtures/dpi/DensityHooks.java')
  production=list((ROOT/'core/src/main/java').rglob('*.java'))
  production+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/groupmute').glob('*.java'))
  production+=list((ROOT/'runtime/src/main/java/com/nice/mm/runtime/features/groupmute').glob('*.java'))
  production.append(ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java')
  cp=':'.join(map(str,[out,sdk,*ns['deps']]))
  if profile_coexistence:
   host=ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/profile'
   production += [host/'ProfileResources.java']
   kotlin=[host/name for name in ('InitialGroupJoinObserver.kt','JoinTimeRecovery.kt','ProfileCache.kt','ProfileReflection.kt')]
   subprocess.run(['java','-Xmx512m','-cp',':'.join(map(str,ns['libs'].glob('*.jar'))),
    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17',
    '-classpath',cp,'-Xfriend-paths='+str(sdk),'-d',str(out),*map(str,kotlin),*map(str,production),*map(str,paths)],check=True,timeout=180)
  subprocess.run(['javac','--release','17','-cp',cp,'-d',str(out),*map(str,production),*map(str,paths)],check=True,timeout=120)
  subprocess.run(['java','-cp',cp,'com.nice.mm.runtime.NewGroupMuteRuntimeChecks'],check=True,timeout=90)
  subprocess.run(['java','-cp',cp,'com.nice.mm.runtime.NewGroupMuteCoexistenceChecks'],check=True,timeout=90)
  print('PASS',3220 if modern else 3180,'published manifest' if manifest and modern else 'exact installer/native ABI',flush=True)
