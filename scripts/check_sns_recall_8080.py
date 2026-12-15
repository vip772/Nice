"""Current SNS recall consumers on two reviewed host ABIs, with explicit Android/native doubles.
The 3220 capability is local until all suites pass; production requirements remain unchanged.
"""
import argparse
import importlib.util
import json
import re
from pathlib import Path
import subprocess
import sys

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk', type=Path, default=Path('/tmp/nice-wechat8080-sdk-final'))
p.add_argument('--work', type=Path, required=True)
p.add_argument('--profiles', nargs='+', type=int, choices=[8078,8080], default=[8078,8080])
p.add_argument('--manifest', action='store_true')
a = p.parse_args()
meta = json.loads((a.sdk / 'validation.json').read_text())
a.work.mkdir(parents=True, exist_ok=False)
current = a.work / 'current'; current.mkdir()
cp = ':'.join([str(current), meta['classes_dir'], *meta['dependencies']])
runtime = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
java = list((ROOT / 'core/src/main/java').rglob('*.java'))
java += list((runtime / 'features/sns').glob('*.java')) + list((runtime / 'host/sns').glob('*.java'))
java.append(runtime / 'host/snsfake/LocalPostIds.java')
java += [runtime / 'host/versions/HostCapabilityManifest.java', runtime / 'SharedSnsTargets.java', runtime / 'SharedChatBindings.java']
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(current),*map(str,java)],check=True)
sys.path.insert(0, str(ROOT / 'scripts/fixtures/sns'))
spec = importlib.util.spec_from_file_location('sns_abis',ROOT / 'scripts/fixtures/sns/install_fixtures.py')
fixtures = importlib.util.module_from_spec(spec);spec.loader.exec_module(fixtures)
values = fixtures.extend(ROOT)

def modern(text):
    # Native model getters have different meanings under the same old names.
    text=re.sub(r'\bY0\(', 'X0(', text)
    text=re.sub(r'\bV0\(', 'U0(', text)
    text=re.sub(r'\bW0\(', 'V0(', text)
    text=re.sub(r'\bZ0\(', 'Y0(', text)
    text=re.sub(r'\bi1\(', 'h1(', text)
    # Isolate the event class rename from the unrelated modelbase queue s1.
    text=text.replace('zs3.s1','yt3.r1').replace('zs3/s1','yt3/r1')
    if text.startswith('package zs3;'):
        text=re.sub(r'\bs1\b','r1',text)
    pairs = [('pc5.uf6','gd5.mg6'),('pc5/uf6','gd5/mg6'),('class uf6','class mg6'),('new uf6','new mg6'),
        ('pc5.af6','gd5.sf6'),('pc5/af6','gd5/sf6'),('class af6','class sf6'),('af6 f','sf6 f'),
        ('pc5.bf6','gd5.tf6'),('pc5/bf6','gd5/tf6'),('class bf6','class tf6'),
        ('pc5.gh6','gd5.zh6'),('pc5/gh6','gd5/zh6'),('class gh6','class zh6'),
        ('pc5.ni6','gd5.gj6'),('pc5/ni6','gd5/gj6'),('class ni6','class gj6'),
        ('b41','w41'),('y1','z1'),('gp0','zp0'),
        ('modelbase.m1','modelbase.n1'),('modelbase/m1','modelbase/n1'),('class m1','class n1'),
        ('modelbase.r1','modelbase.s1'),('modelbase/r1','modelbase/s1'),('h(m1 ','h(n1 '),('d(m1 ','d(n1 '),
        ('platformtools.q3','platformtools.n3'),('platformtools/q3','platformtools/n3'),('class q3','class n3'),
        ('im.ua','lm.ua'),('im/ua','lm/ua'),('im.t6','lm.t6'),('im/t6','lm/t6'),('package im;','package lm;'),
        ('jk4','cl4'),('lk4','el4'),('fk4.m2','yk4.o2'),('fk4/m2','yk4/o2'),('package fk4;','package yk4;'),('class m2','class o2'),
        ('vv5','qw5'),('jp0','cq0'),('qf5','gg5'),('tf5','jg5'),('sf5','hg5'),('hi4','aj4'),
        ('zs3.l0','yt3.k0'),('zs3/l0','yt3/k0'),('enum l0','enum k0'),('List<l0>','List<k0>'),
        ('zs3.z1','yt3.z1'),('zs3/z1','yt3/z1'),('package zs3;','package yt3;'),('void q(s1 ','void n(r1 '),
        ('at3','zt3'),('storage.p2','storage.r2'),('storage/p2','storage/r2'),('class p2','class r2'),('public p2(','public r2('),('final p2 d=new p2','final r2 d=new r2'),
        (' Jj(', ' mk('),('.Jj(','.mk('),(' L1(',' V1('),('.L1(','.V1('),(' Y4(',' A5('),('"Y4"','"A5"'),
        ('int q(String','int p(String'),('store.d.q(', 'store.d.p('),(' s0(', ' x0('),('.s0(','.x0('),
        (' G7(', ' K7('),(' z5(', ' N5('),(' Z7(', ' d8('),('void q(zs3.s1','void n(yt3.r1'),
        ('"q", yt3.r1','"n", yt3.r1')]
    for old,new in pairs:text=text.replace(old,new)
    if text.startswith('package com.tencent.mm.modelbase;'):
        text=text.replace('class r1','class s1')
    for old,new in [('uf6','mg6'),('af6','sf6'),('bf6','tf6'),('gh6','zh6'),('ni6','gj6')]:
        if text.startswith('package pc5;') and ('class '+new) in text:
            text=text.replace('package pc5;','package gd5;')
    # Holder s0 must retain its constructor/class name.
    text=text.replace('qw5.x0','qw5.s0')
    # Native 3220 snapshot-load is r; move the fixture-only callback reference away from that name.
    text=text.replace('list.r','list.fixtureAdapter').replace('public int q,n;','public int r,n;')
    text=text.replace('component.h2 r;','component.h2 fixtureAdapter;').replace('owner;r=new','owner;fixtureAdapter=new')
    text=text.replace('q=load;','r=load;').replace('q!=load','r!=load').replace('else fixtureCallback', 'else fixtureCallback')
    text=text.replace('if(fixtureCallback==null)r.q(event)','if(fixtureCallback==null)fixtureAdapter.n(event)')
    text=text.replace('list.q =','list.r =').replace('fixtureAdapter.q(', 'fixtureAdapter.n(')
    text=text.replace('super.q(event)','super.n(event)').replace('void q(yt3.r1','void n(yt3.r1').replace('void q(r1 ','void n(r1 ')
    text=text.replace('Y4','A5').replace('h2.q','h2.n').replace('m2.p','o2.p').replace('CAS/Z7','CAS/d8')
    return text

for version in a.profiles:
    folder = a.work / str(version); folder.mkdir()
    sources = dict(values)
    sources.update({str(s.relative_to(ROOT/'scripts/fixtures/sns')):s.read_text() for s in (ROOT/'scripts/fixtures/sns').glob('*.java')})
    if version == 8080:
        sources = {modern(k):modern(v) for k,v in sources.items()}
        # The local environment grants only this un-published contract, without LEGACY.
        env = ('com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220)' if a.manifest else
            'new com.nice.mm.core.feature.FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,java.util.Set.of(com.nice.mm.core.host.HostCapability.SNS_ANTI_RECALL))')
        for name,text in list(sources.items()):
            text=text.replace(', 3180)', ', '+env+')').replace(',3180)',','+env+')')
            sources[name]=text
    elif a.manifest:
        env='com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8078_3180)'
        sources={name:text.replace(', 3180)', ', '+env+')').replace(',3180)',','+env+')') for name,text in sources.items()}
    sources['SnsAdmissionChecks.java']='''package com.nice.mm.runtime;
import com.nice.mm.core.feature.*;
import com.nice.mm.core.host.*;
import com.nice.mm.core.lifecycle.*;
import java.lang.reflect.*;
import java.util.*;
import java.util.function.*;
public final class SnsAdmissionChecks {
 static void check(boolean value,String message){if(!value)throw new AssertionError(message);}
 public static void main(String[] args)throws Exception {
  var definition=FeatureDefinitions.all().stream().filter(d->d.id().equals("sns_anti_recall")).findFirst().orElseThrow();
  for(HostProfile profile:List.of(HostProfile.V8078_3180,HostProfile.V8080_3220))for(int mode=0;mode<3;mode++){
   var caps=new HashSet<>(Set.of(HostCapability.values()));
   if(mode!=1)caps.remove(HostCapability.SNS_ANTI_RECALL);
   var environment=new FeatureEnvironment(mode==1?HostProfile.UNKNOWN:profile,caps);
   int[] calls={0},touches={0};var errors=new ArrayList<Throwable>();
   FeatureResources resources=new FeatureResources(){
    AssertionError touched(){touches[0]++;return new AssertionError("refused SNS acquired resource");}
    public TaskOwner tasks(String id,Consumer<Throwable> error){throw touched();}
    public <K,V> BudgetCache<K,V> cache(String id){throw touched();}
    public AutoCloseable own(String id,AutoCloseable handle){throw touched();}
    public AutoCloseable observe(Executable method,String id,Consumer<Executable> callback){throw touched();}
   };
   var schema=FeatureDefinitions.schema(List.of(definition));var values=new HashMap<String,Object>(schema.defaults());
   values.put(SnsAntiRecallSettings.ENABLED.id(),true);
   try(var registry=new FeatureRegistry(schema,resources,"com.tencent.mm",errors::add)){
    registry.register(mode==2?definition.withRequirements(FeatureRequirements.required("force actual SNS installer guard",HostCapability.DEX)):definition,context->{
      calls[0]++;com.nice.mm.runtime.features.sns.SnsAntiRecallFeature.install(context,SnsAdmissionChecks.class.getClassLoader());
    });
    registry.apply(values,environment);
    check(calls[0]==(mode==2?1:0),"registry / real installer boundary");
    check(touches[0]==0&&RuntimeHookChecks.hooks.isEmpty(),"zero hooks/resources on refused contract");
    if(mode!=2)check(registry.states().get("sns_anti_recall").equals("UNSUPPORTED"),"unsupported SNS");
    else check(!errors.isEmpty(),"forced direct installer guard");
   }
  }
  System.out.println("PASS SNS admission: both profiles missing-cap with all other grants, UNKNOWN and forced actual installer guard; zero hooks/resources");
 }
}'''
    paths=[]
    for name,text in sources.items():
        target=folder/'src'/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(text);paths.append(target)
    support = folder / 'support';support.mkdir()
    support_paths=[s for s in (ROOT/'runtime/src/test/java').rglob('*.java')
        if s.parent.name!='plugin' and s.name not in ('PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java','PluginServiceChecks.java','PluginHostChecks.java')]
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(support),*map(str,support_paths)],check=True)
    testcp = ':'.join([str(folder),str(support),cp])
    subprocess.run(['javac','--release','17','-cp',testcp,'-d',str(folder),*map(str,paths)],check=True)
    for suite in ('SnsAdmissionChecks','SnsInstallChecks','SnsSharingChecks','SnsRefreshChecks','SnsReplacementChecks','SnsImproveChecks','SnsStartupChecks','SnsWriteChecks'):
        subprocess.run(['java','-cp',str(folder)+':/tmp/join-json-20240303.jar:'+str(support)+':'+cp,'com.nice.mm.runtime.'+suite],check=True,timeout=120)
    print('PASS',version,'SNS recall current production; explicit native bodies',flush=True)
