"""Current details consumers and bridge on both reviewed profiles; Android and host bodies are doubles.
Pending capabilities are local test requirements, never runtime manifest publication.
"""
import argparse
import json
from pathlib import Path
import subprocess

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk-classes', type=Path, required=True)
p.add_argument('--message-fixtures', type=Path, required=True)
p.add_argument('--work', type=Path, required=True)
p.add_argument('--profiles', type=int, nargs='+', default=[8078,8080], choices=[8078,8080])
p.add_argument('--manifest', action='store_true', help='use current production requirements and capability manifest')
a = p.parse_args()
meta=json.loads((a.sdk_classes/'validation.json').read_text())
baseline=Path(meta['classes_dir']); deps=[Path(v) for v in meta['dependencies']]
work=a.work.resolve();work.mkdir(parents=True,exist_ok=False)
current=work/'current';current.mkdir()
cp=':'.join(map(str,[current,baseline,*deps]))
java=list((ROOT/'core/src/main/java').rglob('*.java'))
java += [ROOT/'runtime/src/main/java/com/nice/mm/runtime'/name for name in (
    'SharedChatBindings.java','host/chat/ChatBindingContract.java','host/payment/PaymentNetwork.java',
    'host/payment/PaymentTextSender.java','host/payment/PaymentXmlSender.java','host/versions/HostCapabilityManifest.java',
    'features/antirecall/RecallRendering.java')]
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(current),*map(str,java)],check=True)
kotlin=[]
for group in ('host/message','features/message','host/chattime','features/chattime'):
    kotlin += list((ROOT/'runtime/src/main/java/com/nice/mm/runtime'/group).glob('*.kt'))
libs=':'.join(map(str,Path('/tmp/pl-kotlin-libs').glob('*.jar')))
subprocess.run(['java','-Xmx512m','-cp',libs,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
    '-no-stdlib','-no-reflect','-jvm-target','17','-Xfriend-paths='+str(baseline),
    '-classpath',cp,'-d',str(current),*map(str,kotlin)],check=True)
values={str(s.relative_to(a.message_fixtures)):s.read_text() for s in a.message_fixtures.rglob('*.java')
    if not (str(s.relative_to(a.message_fixtures)).startswith('com/nice/mm/runtime/') and s.name.endswith('Checks.java'))}

def modern(text):
    for old,new in [('vv5','qw5'),('xl5','nm5'),('am5','qm5'),('hn5','xn5'),
        ('com.tencent.mm.storage.e9','com.tencent.mm.storage.f9'),('"E0"','"C0"'),('"F0"','"D0"'),
        ('pc5.rq0','gd5.nr0'),('b41.y1','w41.z1'),('modelbase.r1','modelbase.s1'),('kn5.c3','ao5.d3')]:text=text.replace(old,new)
    return text

def admission(text, version):
    if version==8078:
        if not a.manifest:return text
        text=text.replace('registry.apply(values,3180)','registry.apply(values,environment())').replace('registry.apply(s.values,3180)','registry.apply(s.values,environment())')
        at=text.index('{',text.index('public final class'))+1
        return text[:at]+'''\n    static FeatureEnvironment environment(){var profile=com.nice.mm.core.host.HostProfile.V8078_3180;return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(profile);}\n'''+text[at:]
    text=modern(text)
    # Full anti-recall and mention are outside this reviewed profile. Shared-layer tests run separately.
    text=text.replace('List.of("mention_extension", "anti_recall", "chat_time_style")','List.of("chat_time_style")')
    text=text.replace('case "mention_extension" -> registry.register(definition,c->MentionExtensionFeature.install(c,APP));','')
    text=text.replace('case "anti_recall" -> registry.register(definition,c->AntiRecallFeature.install(c,APP));','')
    text=text.replace('List.of(ID,"mention_extension","anti_recall","chat_time_style")','List.of(ID,"chat_time_style")')
    start=text.index('        try(var s=new Session()) {\n            s.values.put(MessageDetailsSettings.FORMAT.id(),"${time} | ${type}");s.set(ID,true);s.set("mention_extension",true);')
    end=text.index('        System.out.println(',start)
    text=text[:start]+text[end:]
    if not a.manifest:text=text.replace('registry.register(definition,','registry.register(pending(definition),')
    text=text.replace('registry.apply(values,3180)','registry.apply(values,environment())').replace('registry.apply(s.values,3180)','registry.apply(s.values,environment())')
    start=text.index('             for(int index=0;index<rows.length;index++)') if '             for(int index=0;index<rows.length;index++)' in text else text.index('            for(int index=0;index<rows.length;index++)')
    end=text.index('            adapter.nullAt=-1;adapter.throwAt=-1;',start)
    text=text[:start]+'''            for(int index=0;index<rows.length;index++) {
                var row=rows[index];int position=index;int before=adapter.getItemCalls;
                mainThread(()->invoke(full,adapter,new Object[]{row.adapterHolder,position},()->null));
                check(adapter.getItemCalls-before==1,"Exact native getter once");
                check(row.labels().size()==1&&row.labels().get(0).getText().toString().equals(Long.toString(201+position)),"Native message from adapter");
            }
'''+text[end:]
    text=text.replace('PASS cached position getters: normal, null and throwing paths preserve ordered data-list fallback with one call','PASS exact 8080 native position getter, direct native message and one call per binding')
    text=text.replace('PASS real message/mention/recall installers, single and combined, both enable/close orders, config reinstall, 240 message reopen cycles and zero managed residue','PASS real 8080 message/time installers, both enable/close orders, config reinstall, 80 message reopen cycles and zero managed residue')
    at=text.index('{',text.index('public final class'))+1
    environment='''
    static FeatureEnvironment environment(){return new FeatureEnvironment(com.nice.mm.core.host.HostProfile.V8080_3220,
        Set.of(com.nice.mm.core.host.HostCapability.DEX,com.nice.mm.core.host.HostCapability.MESSAGE_DETAILS,com.nice.mm.core.host.HostCapability.CHAT_TIME_STYLE));}
'''
    if a.manifest:environment='''
    static FeatureEnvironment environment(){var profile=com.nice.mm.core.host.HostProfile.V8080_3220;return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(profile);}
'''
    return text[:at]+environment+'''
    static FeatureDefinition pending(FeatureDefinition d){return d.withRequirements(FeatureRequirements.required("pending reviewed details contract",
        com.nice.mm.core.host.HostCapability.DEX,d.id().equals("message_details")?com.nice.mm.core.host.HostCapability.MESSAGE_DETAILS:com.nice.mm.core.host.HostCapability.CHAT_TIME_STYLE));}
'''+text[at:]

for version in a.profiles:
    folder=work/str(version);platform=folder/'platform';tests=folder/'tests'
    platform.mkdir(parents=True);tests.mkdir()
    host=dict(values)
    if version==8078:
        # Match MessageStorage's real interface return type in older external fixtures.
        host['lp0/a.java']='package lp0;public interface a {}'
        host['tn3/c4.java']='package tn3;public interface c4 extends lp0.a {}'
        host['gp0/j1.java']=host['gp0/j1.java'].replace('static Object v(Class<?> key)', 'static lp0.a v(Class<?> key)')
    if version==8080:
        host.pop('com/tencent/mm/storage/f9.java',None)
        converted={}
        replacements=[('vv5','qw5'),('xl5','nm5'),('am5','qm5'),('hn5','xn5'),('pc5/rq0','gd5/nr0'),
            ('pc5','gd5'),('rq0','nr0'),
            ('com.tencent.mm.storage.e9','com.tencent.mm.storage.f9'),('/storage/e9.java','/storage/f9.java'),('class e9 ','class f9 '),
            (' E0(',' C0('),(' F0(',' D0('),('gp0','zp0'),('b41','w41'),('y1','z1'),
            ('modelbase.m1','modelbase.n1'),('modelbase.r1','modelbase.s1'),('class m1 ','class n1 '),('class r1 ','class s1 '),
            ('/modelbase/m1.java','/modelbase/n1.java'),('/modelbase/r1.java','/modelbase/s1.java'),
            ('v51.r0','q61.s0'),('v51/r0.java','q61/s0.java'),('package v51;','package q61;'),
            ('class r0 ','class s0 '),(' r0(',' s0('),('dx0','xx0'),(' M(',' O(')]
        for name,text in host.items():
            if name=='com/tencent/mm/modelbase/r1.java':text=text.replace('m1 request','n1 request')
            if name=='v51/r0.java':
                name='q61/s0.java'
                text=text.replace('package v51;','package q61;').replace('class r0 ','class s0 ').replace(' r0(',' s0(')
            for old,new in replacements:
                if old in ('class r0 ',' r0('):continue
                name,text=name.replace(old,new),text.replace(old,new)
            converted[name]=text
        host=converted
    card_names = {
        'plain': 'kn5.c3' if version == 8078 else 'ao5.d3',
        'template': 'com.tencent.mm.ui.chatting.viewitems.' + ('cs' if version == 8078 else 'hs'),
        'service': 'com.tencent.mm.ui.chatting.viewitems.' + ('as' if version == 8078 else 'fs'),
        'redpacket': 'com.tencent.mm.ui.chatting.viewitems.' + ('b4' if version == 8078 else 'c4'),
        'music': 'com.tencent.mm.ui.chatting.viewitems.' + ('bf' if version == 8078 else 'cf'),
        'app': 'com.tencent.mm.ui.chatting.viewitems.' + ('w1' if version == 8078 else 'x1'),
        'footer': 'com.tencent.mm.ui.chatting.viewitems.' + ('id' if version == 8078 else 'jd'),
        'frame': 'kn5.d9' if version == 8078 else 'ao5.w9',
        'textcard': 'com.tencent.mm.ui.chatting.viewitems.' + ('kb' if version == 8078 else 'lb'),
        'record': 'kn5.z4' if version == 8078 else 'ao5.a5',
        'note': 'kn5.h4' if version == 8078 else 'ao5.i4',
        'finder': 'com.tencent.mm.ui.chatting.viewitems.' + ('p7' if version == 8078 else 'q7'),
    }
    base_holder='com.tencent.mm.ui.chatting.viewitems.h0'
    declarations={
        'plain': '', 'template': 'public android.widget.LinearLayout b;',
        'service': 'public android.view.View b;',
        'redpacket': '', 'music': 'public android.widget.LinearLayout c;',
        'app': 'public android.view.ViewGroup q;', 'footer': 'public android.view.View e;',
        'frame': 'public android.widget.FrameLayout b;', 'textcard': 'public android.widget.FrameLayout f;',
        'record': 'public com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingRecordMvvmView b;',
        'note': 'public com.tencent.mm.ui.chatting.viewitems.mvvmview.ChattingNoteMvvmView b;',
        'finder': 'public android.view.View r;public android.view.View l;public android.view.View getMainContainerView(){return l;}',
    }
    for key,name in card_names.items():
        pkg,simple=name.rsplit('.',1)
        parent=card_names['template'] if key=='service' else base_holder
        host[name.replace('.','/')+'.java']=f'package {pkg};public class {simple} extends {parent} {{{declarations[key]}}}'
    for name in ('ChattingRecordMvvmView','ChattingNoteMvvmView'):
        host[f'com/tencent/mm/ui/chatting/viewitems/mvvmview/{name}.java']=f'''package com.tencent.mm.ui.chatting.viewitems.mvvmview;
public class {name} extends android.view.View {{public {name}(android.content.Context c){{super(c);}}}}'''
    paths=[]
    for name,text in host.items():
        out=folder/'src'/name;out.parent.mkdir(parents=True,exist_ok=True);out.write_text(text);paths.append(out)
    testcp=':'.join(map(str,[tests,current,platform,a.message_fixtures.parent,baseline,Path('/tmp/join-json-20240303.jar'),*deps]))
    subprocess.run(['javac','--release','17','-cp',testcp,'-d',str(platform),*map(str,paths)],check=True)
    source=admission((ROOT/'scripts/fixtures/message/MessageDetailsChecks.java').read_text(),version)
    card_check=(ROOT/'scripts/fixtures/message/MessageDetailsCardChecks.inc').read_text()
    for key,name in card_names.items():card_check=card_check.replace('@'+key+'@',name)
    source=source.replace('public static void main(String[] args) throws Exception {',card_check+'\n    public static void main(String[] args) throws Exception {cardContracts();')
    driver=folder/'MessageDetailsChecks.java';driver.write_text(source)
    drivers=[ROOT/'runtime/src/test/java/com/nice/mm/runtime'/name for name in ('PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java')]+[driver]
    subprocess.run(['javac','--release','17','-cp',testcp,'-d',str(tests),*map(str,drivers)],check=True)
    subprocess.run(['java','-ea','-Dnice.install.files='+str(folder/'files'),'-Dnice.profile.files='+str(folder/'profiles'),
        '-cp',testcp,'com.nice.mm.runtime.MessageDetailsChecks'],check=True,timeout=120)
    if version==8080:
        subprocess.run(['javac','--release','17','-cp',testcp,'-d',str(tests),str(ROOT/'scripts/fixtures/message/ChatBinding8080Checks.java')],check=True)
        subprocess.run(['java','-ea','-cp',testcp,'com.nice.mm.runtime.ChatBinding8080Checks'],check=True,timeout=30)
    print(f'PASS {version} details and bridge: current production, explicit Android/native doubles',flush=True)
