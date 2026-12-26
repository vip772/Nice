"""Dual-profile homepage colour renderer on explicit native/platform boundaries."""
import argparse
import json
import re
import subprocess
from pathlib import Path
from home_text_color_fixtures import build

ROOT = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk', type=Path, required=True)
p.add_argument('--fixtures', type=Path, required=True, help='Retained chat-display platform source graph')
p.add_argument('--work', type=Path, required=True)
p.add_argument('--manifest', action='store_true')
a = p.parse_args()
a.work.mkdir(parents=True, exist_ok=False)
meta = json.loads((a.sdk/'validation.json').read_text())
sdk = Path(meta['classes_dir']); deps = meta['dependencies']
host = ROOT/'runtime/src/main/java/com/nice/mm/runtime'
current = a.work/'current'; current.mkdir()
cp = ':'.join(map(str,[current,sdk,*deps]))
java = list((ROOT/'core/src/main/java').rglob('*.java'))
java += [host/'RuntimeServices.java', *host.glob('Shared*.java'),
         host/'host/versions/v8080/GameEmojiDispatch.java', host/'host/versions/HostCapabilityManifest.java',
         host/'host/chat/ChatBindingContract.java']
def run(cmd): subprocess.run(list(map(str,cmd)), check=True, cwd=a.work)
run(['javac','--release','17','-cp',cp,'-d',current,*java])
kotlin = [*(host/'host/homecolor').glob('*.kt'),*(host/'features/homecolor').glob('*.kt'),
          host/'host/message/MessageTargets.kt',*(host/'host/textcolor').glob('*.kt'),
          *(host/'features/textcolor').glob('*.kt')]
compiler = ['java','-Xmx512m','-cp',':'.join(map(str,Path('/tmp/pl-kotlin-libs').glob('*.jar'))),
            'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17']
run([*compiler,'-Xfriend-paths='+str(sdk),'-classpath',cp,'-d',current,*kotlin])
print('PASS current core/managers/homecolour SDK/API102 compilation; unchanged SDK dependencies retained',flush=True)
base = {str(f.relative_to(a.fixtures/'textcolor/src')):f.read_text()
        for f in (a.fixtures/'textcolor/src').rglob('*.java')
        if not f.name.endswith('Checks.java') and f.name not in ('TickerView.java','WcPayMoneyLoadingView.java')}
base.update(build(a.fixtures))
driver = (ROOT/'scripts/fixtures/homecolor/HomeTextColorChecks.java').read_text()
for profile in ('8078','8080'):
    work = a.work/profile; work.mkdir(); platform=work/'platform';platform.mkdir(); tests=work/'tests';tests.mkdir()
    sources=dict(base);text=driver
    if profile=='8080':
        # ChatBindingContract needs the mapped holder, item binder and message fields.
        # The retained 3180 f9 is a store, so it cannot stand in for the 3220 message.
        for name in ('vv5/s0.java', 'xl5/g.java', 'com/tencent/mm/storage/e9.java'):
            sources[name] = (a.fixtures/'fixtures'/name).read_text()
        mapping=[('com.tencent.mm.ui.conversation.o2','cp5.a1'),('com/tencent/mm/ui/conversation/o2','cp5/a1'),
                 ('package com.tencent.mm.ui.conversation;public class o2','package cp5;public class a1'),
                 ('jo5','cp5'),('cp5/i0','cp5/j0'),('cp5.i0','cp5.j0'),('class i0 ','class j0 '),
                 ('cp5.z','cp5.a0'),('cp5/z','cp5/a0'),
                 ('storage.k4','storage.l4'),('storage/k4','storage/l4'),
                 ('ui.gd','ui.kd'),('ui/gd','ui/kd'),('class gd ','class kd ')]
        updated={}
        for name,source in sources.items():
            for old,new in mapping:name=name.replace(old,new);source=source.replace(old,new)
            if name=='cp5/a0.java':source=source.replace('class z ', 'class a0 ')
            if name=='cp5/j0.java':source=source.replace(',z item', ',a0 item')
            if name=='com/tencent/mm/storage/l4.java':source=source.replace('class k4 ', 'class l4 ')
            updated[name]=source
        sources=updated
        sources.pop('com/tencent/mm/storage/f9.java',None)
        replacements=[('vv5','qw5'),('xl5','nm5'),('storage.e9','storage.f9'),('storage/e9','storage/f9'),
                      ('class e9 ','class f9 '),('ui.gk','ui.ok'),('ui/gk','ui/ok'),('class gk ','class ok '),
                      (' gk()',' ok()'),('E0','C0'),('F0','D0')]
        updated={}
        for name,source in sources.items():
            for old,new in replacements:name=name.replace(old,new);source=source.replace(old,new)
            source=re.sub(r'\be9\b','f9',source)
            updated[name]=source
        sources=updated
        sources['qw5/c.java']='package qw5;public class c {}'
        sources['qm5/d.java']='package qm5;public class d extends qw5.c {public xn5.a d;}'
        sources['xn5/a.java']='package xn5;public class a {public com.tencent.mm.storage.f9 b;}'
        sources['com/tencent/mm/ui/chatting/adapter/k.java']='''package com.tencent.mm.ui.chatting.adapter;
          public class k extends com.tencent.mm.view.recyclerview.WxRecyclerAdapter {
            public void C0(qw5.s0 h,int p){}@Override public Object getItem(int p){return super.getItem(p);}}'''
        # 8080 only capsule and colour own this exact native target. Exercise each
        # physical subscription once; contacts/preference retain immersive peers.
        text=text.replace('sharedHomeChain();sharedSurfaceBindings();', 'sharedCapsule();sharedSurfaceBindings();')
        start=text.index('    private static void sharedSurfaceBindings()')
        end=text.index('    private static void sharedHomeChain()',start)
        text=text[:start]+'''
        private static void sharedSurfaceBindings() throws Throwable {
          for(boolean colorFirst:new boolean[]{true,false})for(boolean closeColorFirst:new boolean[]{true,false})try(var run=new Run()) {
            run.register("four_page_immersive",c->{throw new AssertionError("peer installer must remain inactive");});
            for(int cycle=0;cycle<20;cycle++) {
              int[] observations={0};var peers=new ArrayList<AutoCloseable>();
              if(colorFirst)run.apply(true);
              for(Class<?> type:List.of(com.tencent.mm.ui.contact.e.class,com.tencent.mm.ui.base.preference.g0.class))
                peers.add(run.services.after(adapter(type),"four_page_immersive",call->{
                  check(call.result()==call.argument(1),"peer observes exact native row");observations[0]++;
                }));
              if(!colorFirst)run.apply(true);
              run.healthy();
              for(Class<?> type:List.of(com.tencent.mm.ui.contact.e.class,com.tencent.mm.ui.base.preference.g0.class)) {
                Row row=new Row();if(type==com.tencent.mm.ui.contact.e.class){row.title.setTag("kbq");row.subtitle.setTag("kjp");}
                int before=observations[0];run.invoke(adapter(type),type.getConstructor().newInstance(),new Object[]{0,row.root,row.root},()->row.root);
                check(row.title.getCurrentTextColor()==TITLE&&observations[0]==before+1,"real colour and direct shared-manager peer");
              }
              if(closeColorFirst){run.apply(false);check(nativeHooks.size()==2,"peer physical bindings survive colour close");}
              for(var peer:peers)peer.close();
              if(!closeColorFirst){Row row=new Row();run.bind(row);Handler.drain();check(row.title.getCurrentTextColor()==TITLE,"colour survives peer close");run.apply(false);}
              check(nativeHooks.isEmpty(),"no shared bindings remain");
            }
          }
          System.out.println("PASS 80 contacts/preference shared-manager peer cycles; actual immersive installer is not exercised");
        }
        '''+text[end:]
        text=text[:text.rfind('}')]+'''
        static void sharedCapsule() throws Throwable {
          for(boolean colorFirst:new boolean[]{true,false})for(boolean closeColorFirst:new boolean[]{true,false})try(var run=new Run()) {
            int[] observed={0};run.register("home_capsule_list",c->c.after(legacy(),call->{observed[0]++;}));
            for(int cycle=0;cycle<20;cycle++) {
              if(colorFirst)run.apply(true);
              run.values.put("home_capsule_list.enabled",true);run.flush();
              if(!colorFirst)run.apply(true);
              Row row=new Row();int before=observed[0];run.bind(row);Handler.drain();run.healthy();
              check(row.title.getCurrentTextColor()==TITLE&&observed[0]==before+1,"colour+capsule exact shared native row");
              if(closeColorFirst)run.apply(false);
              run.values.put("home_capsule_list.enabled",false);run.flush();
              if(!closeColorFirst){run.bind(row);Handler.drain();check(row.title.getCurrentTextColor()==TITLE,"colour survives peer close");run.apply(false);}
              check(nativeHooks.isEmpty(),"shared capsule no residue");
            }
          }
          System.out.println("PASS 80 colour/capsule exact sharing cycles; capsule callback is explicit observer double");
        }
        '''+text[text.rfind('}'):]
        for old,new in mapping:text=text.replace(old,new)
    text=text.replace('registry.apply(values, 3180)', 'registry.apply(values, environment())')
    profile_id='V8078_3180' if profile=='8078' else 'V8080_3220'
    environment=('com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.'+profile_id+')'
                 if a.manifest else 'explicitEnvironment()')
    at=text.rfind('}')
    text=text[:at]+'static FeatureEnvironment environment() {return '+environment+';}\n'+text[at:]
    at=text.rfind('}')
    text=text[:at]+'''static FeatureEnvironment explicitEnvironment() {
        var caps=java.util.EnumSet.allOf(com.nice.mm.core.host.HostCapability.class);
        '''+('caps.remove(com.nice.mm.core.host.HostCapability.LEGACY_CONTRACTS);' if profile=='8080' else '')+'''
        return new FeatureEnvironment(com.nice.mm.core.host.HostProfile.'''+profile_id+''',caps);
    }\n'''+text[at:]
    at=text.rfind('}')
    text=text[:at]+'''
    static void admission() throws Throwable {
      for(boolean unknown:new boolean[]{false,true})try(var run=new Run()) {
        var caps=java.util.EnumSet.allOf(com.nice.mm.core.host.HostCapability.class);
        caps.remove(com.nice.mm.core.host.HostCapability.HOME_TEXT_COLOR);
        run.values.put(HomeTextColorSettings.ENABLED.id(),true);
        run.registry.apply(run.values,new FeatureEnvironment(unknown?com.nice.mm.core.host.HostProfile.UNKNOWN:
          com.nice.mm.core.host.HostProfile.'''+profile_id+''',caps));
        Handler.drain();check(nativeHooks.isEmpty(),"missing cap/unknown rejected before native hooks");
        check(!"ENABLED".equals(run.registry.states().get(ID)),"rejected before renderer");
      }
      System.out.println("PASS real definition rejects missing HOME_TEXT_COLOR and unknown profile before hooks");
    }
    '''+text[at:]
    text=text.replace('sourceBranches(); modernAndFixed();', 'admission(); sourceBranches(); modernAndFixed();')
    paths=[]
    for name,source in sources.items():
        path=work/'src'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(source);paths.append(path)
    testcp=':'.join(map(str,[tests,current,platform,a.fixtures,sdk,Path('/tmp/join-json-20240303.jar'),*deps]))
    run(['javac','--release','17','-cp',testcp,'-d',platform,*paths])
    generated=work/'HomeTextColorChecks.java';generated.write_text(text)
    run(['javac','--release','17','-cp',testcp,'-d',tests,
         ROOT/'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
         ROOT/'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java',generated])
    run(['java','-ea','-Dnice.install.files='+str(work/'files'),'-cp',testcp,'com.nice.mm.runtime.HomeTextColorChecks'])
    print('PASS homepage colour '+profile+'; JVM boundaries, not ART/pixels',flush=True)
