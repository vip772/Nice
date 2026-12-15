"""Current auto-cache and exact AddMsg adapter across two host JVM ABIs; no device use."""
from pathlib import Path
import ast
import os
import subprocess
import sys
import tempfile
from balance_coexistence_fixtures import extend as balance_extend
from profile_extension_fixtures import extend as profile_extend
from message_details_fixtures import extend as message_extend
from media_feature_fixtures import extend as media_extend

ROOT=Path(__file__).resolve().parents[1]
source=ROOT/'scripts/check_custom_balance.py'
nodes=[]
for node in ast.parse(source.read_text()).body:
    if isinstance(node,ast.With):break
    nodes.append(node)
ns={'__file__':str(source)}
exec(compile(ast.Module(body=nodes,type_ignores=[]),str(source),'exec'),ns)
base=media_extend(message_extend(profile_extend(balance_extend(ns['fixtures'],ROOT))))
sdk=Path(os.environ.get('NICE_GROUP_SDK','/tmp/nice-wechat8080-sdk-final/runtime'))
xml=next(Path('/root/.gradle/caches/modules-2/files-2.1/net.sf.kxml/kxml2/2.3.0').glob('*/*.jar'))
manifest='--manifest' in sys.argv
for modern in (False,True):
    fixtures=dict(base)
    for name in ('MediaFeatureChecks.java','MediaSharingChecks.java','MediaCacheChecks.java'):
        fixtures['com/nice/mm/runtime/'+name]=(ROOT/'scripts/fixtures/media'/name).read_text()
    session='com/nice/mm/runtime/MediaFeatureChecks.java'
    fixtures[session]=fixtures[session].replace('List.of("auto_cache","auto_original_image","auto_merge","auto_view_original")','List.of("auto_cache")')
    fixtures[session]=fixtures[session].replace('AutoOriginalImage8080Checks.run();','')
    fixtures[session]=fixtures[session].replace('registry.register(d,c->','registry.register(d.withRequirements(FeatureRequirements.required("Cache exact fixture",com.nice.mm.core.host.HostCapability.DIRECTORY,com.nice.mm.core.host.HostCapability.AUTO_CACHE)),c->')
    checks='com/nice/mm/runtime/MediaCacheChecks.java'
    fixtures[checks]=fixtures[checks].replace('.findFirst().orElseThrow();','.findFirst().orElseThrow().withRequirements(FeatureRequirements.required("Cache exact fixture",com.nice.mm.core.host.HostCapability.DIRECTORY,com.nice.mm.core.host.HostCapability.AUTO_CACHE));')
    if manifest:
        for name in (session,checks):
            fixtures[name]=fixtures[name].replace('.withRequirements(FeatureRequirements.required("Cache exact fixture",com.nice.mm.core.host.HostCapability.DIRECTORY,com.nice.mm.core.host.HostCapability.AUTO_CACHE))','')
    if modern:
        mapping=[('com.tencent.mm.storage.f9','com.tencent.mm.storage.__STORE__'),('com.tencent.mm.storage.e9','com.tencent.mm.storage.f9'),('com.tencent.mm.storage.__STORE__','com.tencent.mm.storage.g9'),
            ('pc5.p35','gd5.e55'),('pc5.q16','gd5.q26'),('pc5.k4','gd5.k4'),('package pc5;','package gd5;'),
            ('kh5.z','ai5.b0'),('package kh5;','package ai5;'),('tn3','gp3'),('gp0','zp0'),('lp0','eq0'),
            ('com.tencent.mm.modelbase.r1','com.tencent.mm.modelbase.s1'),('com.tencent.mm.modelbase.m1','com.tencent.mm.modelbase.n1'),
            ('l51.t0','g61.s0'),('package l51;','package g61;'),('k04','l14'),('s61.d3','n71.b2'),('s61.v2','n71.u1'),('package s61;','package n71;')]
        pathmap=[('/storage/f9.java','/storage/__STORE__.java'),('/storage/e9.java','/storage/f9.java'),('/storage/__STORE__.java','/storage/g9.java'),
            ('pc5/p35.java','gd5/e55.java'),('pc5/q16.java','gd5/q26.java'),('pc5/k4.java','gd5/k4.java'),
            ('kh5/z.java','ai5/b0.java'),('tn3/','gp3/'),('gp0/','zp0/'),('lp0/','eq0/'),
            ('/modelbase/r1.java','/modelbase/s1.java'),('/modelbase/m1.java','/modelbase/n1.java'),
            ('l51/t0.java','g61/s0.java'),('k04/','l14/'),('s61/d3.java','n71/b2.java'),('s61/v2.java','n71/u1.java')]
        special={
            'com/tencent/mm/storage/f9.java':[('class f9','class g9'),('e9','f9'),(' O3(',' U3('),(' Za(',' mb(')],
            'com/tencent/mm/storage/e9.java':[('class e9','class f9'),('public e9(','public f9(')],
            'pc5/p35.java':[('class p35','class e55')],
            'pc5/q16.java':[('q16','q26')], 'pc5/k4.java':[('q16','q26')],
            'kh5/z.java':[('class z ','class b0 ')],
            'com/tencent/mm/plugin/messenger/foundation/h2.java':[(' lj(',' Oj(')],
            'com/tencent/mm/pluginsdk/model/app/k0.java':[('String s(','String u(')],
            'com/tencent/mm/modelbase/r1.java':[('class r1 ','class s1 '),('m1','n1')],
            'com/tencent/mm/modelbase/m1.java':[('class m1 ','class n1 ')],
            'l51/t0.java':[('class t0 ','class s0 '),('public t0(','public s0(')],
            's61/d3.java':[('class d3 ','class b2 '),('v2','u1'),(' K(',' F(')],
            's61/v2.java':[('class v2 ','class u1 '),('public v2(','public u1(')],
        }
        converted={}
        for name,text in fixtures.items():
            if name.startswith('pc5/') and name not in ('pc5/p35.java','pc5/q16.java','pc5/k4.java'):
                converted[name]=text
                continue
            for old,new in special.get(name,[]):text=text.replace(old,new)
            if name=='com/tencent/mm/storage/ba.java':text=text.replace('e9','f9')
            if name=='com/tencent/mm/modelbase/v0.java':text=text.replace('m1 request','n1 request')
            for old,new in mapping:text=text.replace(old,new)
            if name==checks:text=text.replace('private static e9 ', 'private static f9 ').replace('new e9()', 'new f9()').replace('server,e9 stored','server,f9 stored')
            for old,new in pathmap:name=name.replace(old,new)
            converted[name]=text
        fixtures=converted
        fixtures[checks]=fixtures[checks].replace('new NativeMediaCache(store,APP.getClassLoader())','new NativeMediaCache(store,APP.getClassLoader(),com.nice.mm.core.host.HostProfile.V8080_3220)')
        env='new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,Set.of(com.nice.mm.core.host.HostCapability.DIRECTORY,com.nice.mm.core.host.HostCapability.AUTO_CACHE))'
        if manifest:env='com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8080_3220)'
        for name in (session,checks):fixtures[name]=fixtures[name].replace(',3180)',','+env+')')
        fixtures['zp0/j1.java']=fixtures['zp0/j1.java'].replace('new com.tencent.mm.modelbase.r1()', 'new com.tencent.mm.modelbase.s1()')
    elif manifest:
        for name in (session,checks):fixtures[name]=fixtures[name].replace(',3180)',',com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.V8078_3180))')
    with tempfile.TemporaryDirectory(prefix='nice-cache8080-') as tmp:
        out=Path(tmp);paths=[]
        for name,text in fixtures.items():
            path=out/'fixtures'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
        paths += [ROOT/'runtime/src/test/java/com/nice/mm/runtime'/name for name in ('PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java')]
        paths += [ROOT/'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java']
        production=list((ROOT/'core/src/main/java').rglob('*.java'))
        runtime=ROOT/'runtime/src/main/java/com/nice/mm/runtime'
        production += [runtime/'host/media'/name for name in ('AutoCacheRuntime.java','CacheStore.java','CacheMessage.java','NativeMediaCache.java','MediaBindings.java')]
        production += [runtime/'features/media/AutoCacheFeature.java',runtime/'host/payment/PaymentMessagePayload.java',runtime/'SharedPaymentMessages.java']
        production += [runtime/'host/versions/HostCapabilityManifest.java']
        cp=':'.join(map(str,[xml,out,sdk,*ns['deps']]))
        subprocess.run(['javac','--release','17','-cp',cp,'-d',tmp,*map(str,production),*map(str,paths)],check=True,timeout=120)
        for suite in ('com.nice.mm.runtime.host.media.MediaCacheChecks','com.nice.mm.runtime.MediaSharingChecks'):
            subprocess.run(['java','-Dnice.install.source='+str(source),'-Dnice.install.files='+tmp,'-cp',cp,suite],check=True,timeout=90)
        print('PASS',3220 if modern else 3180,'current cache production and shared AddMsg;', 'published manifest' if manifest else 'dedicated capability fixture',flush=True)
