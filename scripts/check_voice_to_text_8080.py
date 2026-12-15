"""Compile current voice conversion owner and exercise both native profiles on explicit JVM doubles."""
import argparse,json,re,subprocess
from pathlib import Path
import check_forward as forward
from check_voice_extension import extend
ROOT=Path(__file__).resolve().parents[1]
P=ROOT/'runtime/src/main/java/com/nice/mm/runtime'
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk-classes',type=Path,required=True)
p.add_argument('--work',type=Path,required=True)
p.add_argument('--manifest',action='store_true')
a=p.parse_args();work=a.work.resolve();work.mkdir(parents=True,exist_ok=False)
meta=json.loads((a.sdk_classes/'validation.json').read_text());baseline=Path(meta['classes_dir']);deps=list(map(Path,meta['dependencies']))
current=work/'current';current.mkdir()
java=list((ROOT/'core/src/main/java').rglob('*.java'))+[P/n for n in ('RuntimeServices.java','SharedDatabaseWrites.java','SharedFloatingTargets.java','SharedEntryLifecycleTargets.java','SharedForwardTargets.java','SharedChatBindings.java','host/chat/ChatBindingContract.java','host/versions/HostCapabilityManifest.java')]
kotlin=[P/'host/voice'/n for n in ('VoiceAccount.kt','VoiceMainQueue.kt','VoiceToTextGate.kt','VoiceToTextRuntime.kt')]+[P/'features/voice/VoiceToTextFeature.kt']
cp=':'.join(map(str,[current,baseline,*deps]));libs=':'.join(map(str,Path('/tmp/pl-kotlin-libs').glob('*.jar')))
subprocess.run(['java','-Xmx640m','-cp',libs,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-Xfriend-paths='+str(baseline),'-classpath',cp,'-d',str(current),*map(str,kotlin+java)],check=True)
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(current),*map(str,java)],check=True)
fixtures=extend(forward.fixtures)
# Keep only the existing conversion checks. Preview/send/player bodies belong to other migration owners.
driver=(ROOT/'scripts/fixtures/voice/VoiceExtensionRuntimeChecks.java').read_text().split('    static ForwardPickerChecks.Client preview(')[0]
driver=driver.replace('            if (d.id().equals(PREVIEW)) s.registry.register(d, c -> VoicePreviewFeature.install(c, s.app));','')
driver=driver.replace('s.registry.register(d, c -> VoiceToTextFeature.install(c, s.app));','s.registry.register(pending(d), c -> VoiceToTextFeature.install(c, s.app));')
driver+='''
    static FeatureDefinition pending(FeatureDefinition d) {
        return Boolean.getBoolean("nice.manifest")?d:d.withRequirements(FeatureRequirements.required("local pending voice contract",com.nice.mm.core.host.HostCapability.VOICE_TO_TEXT,com.nice.mm.core.host.HostCapability.DIRECTORY));
    }
    static void lifecycle() throws Throwable {
        try(var s=new Session(false)) {
            register(s);s.services.setRecovery(()->{});
            s.values.put(VoiceToTextSettings.ENABLED.id(),true);s.values.put(VoiceToTextSettings.CHATS.id(),"friend");
            for(String absent:new String[]{"","  ",null}) {
                b41.y1.current=absent;s.apply();
                check(s.registry.states().get(TEXT).equals("WAITING"),"Account waits");
                check(nativeHooks.isEmpty()&&charged(s,"cacheBytes",TEXT)==0&&s.errors.isEmpty(),"Waiting owns no resources");
            }
            b41.y1.current="account-a";b41.y1.failure=new b41.c();s.apply();
            check(s.registry.states().get(TEXT).equals("WAITING")&&s.errors.isEmpty(),"Exact account gate exception waits");
            b41.y1.failure=new IllegalStateException("ordinary failure");s.apply();
            check(!s.errors.isEmpty(),"Ordinary host exception remains visible");
            b41.y1.failure=null;s.errors.clear();s.apply();enabled(s,TEXT);
            var chat=new gk5.d();var root=new View(s.app);
            bind(s,root,chat,message(900,"friend"));b41.y1.current="account-b";Handler.expire();
            check(chat.c.component.calls.isEmpty()&&s.registry.needsRecovery(),"Account change cancels old pending conversion");
            s.apply();Handler.drain();s.apply();enabled(s,TEXT);
            bind(s,root,chat,message(900,"friend"));Handler.expire();check(chat.c.component.calls.equals(List.of(900L)),"New account resets dedup");
            chat.c.component.queued=true;bind(s,root,chat,message(901,"friend"));Handler.expire();check(chat.c.component.calls.size()==1,"Native queued conversion untouched");
            chat.c.component.queued=false;bind(s,root,chat,message(902,"friend"));root.attached=false;Handler.expire();root.attached=true;
            check(chat.c.component.calls.size()==1,"Detached row rejected");
            s.values.put(VoiceToTextSettings.ENABLED.id(),false);s.apply();Handler.drain();s.apply();
            failAt=1;attempts=0;s.values.put(VoiceToTextSettings.ENABLED.id(),true);s.apply();failAt=-1;Handler.drain();
            check(!s.errors.isEmpty()&&nativeHooks.isEmpty(),"Hook failure rolls back");
            s.values.put(VoiceToTextSettings.ENABLED.id(),false);s.apply();Handler.drain();s.apply();s.errors.clear();
            s.values.put(VoiceToTextSettings.ENABLED.id(),true);s.apply();enabled(s,TEXT);
            check(s.errors.isEmpty(),"Retry after install failure");
        } finally {b41.y1.current="fixture-account";b41.y1.failure=null;failAt=-1;}
        System.out.println("PASS voice account WAITING/exact exception/ordinary error/account epoch/native queue/detach/install failure/recovery");
    }
    public static void main(String[] args)throws Throwable{text();lifecycle();}
}
'''
fixtures['com/nice/mm/runtime/VoiceExtensionRuntimeChecks.java']=driver
# These large unrelated suites need not be compiled or executed for conversion.
for key in list(fixtures):
    if key.startswith('com/nice/mm/runtime/') and any(x in key for x in ('VoiceTransferRuntimeChecks','VoicePlaybackChecks','VoicePlaybackActionChecks','ForwardVoicePlayerChecks','FakeVoiceDurationRuntimeChecks')):del fixtures[key]
extra=[ROOT/'runtime/src/test/java/com/nice/mm/runtime'/n for n in ('PaymentInstallationBudgetChecks.java','TransferInstallationBudgetChecks.java')]
extra += [s for folder in ('balance','message','forward','forward/im') for s in (ROOT/'scripts/fixtures'/folder).glob('*.java') if s.name != 'ChatBinding8080Checks.java']
for version in (8078,8080):
    folder=work/str(version);platform=folder/'platform';platform.mkdir(parents=True)
    values=dict(fixtures)
    for s in extra:values[str(s.relative_to(ROOT))]=s.read_text()
    # Use explicit environments in the shared Session, preserving the original production installer.
    profile='V8078_3180' if version==8078 else 'V8080_3220'
    env='com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(com.nice.mm.core.host.HostProfile.'+profile+')' if a.manifest else 'new FeatureEnvironment(com.nice.mm.core.host.HostProfile.'+profile+',Set.of(com.nice.mm.core.host.HostCapability.values()))'
    for key in values:
        if key.endswith('ForwardChecks.java'):values[key]=values[key].replace('registry.apply(values,3180);','registry.apply(values,'+env+');')
    if version==8080:
        tokens={'gk5':'wk5','am5':'qm5','hn5':'xn5','b41':'w41','y1':'z1','im':'lm','c8':'d8'}
        def modern(t):
            t=re.sub(r'\b('+'|'.join(tokens)+r')\b',lambda m:tokens[m.group()],t)
            t=t.replace('com.tencent.mm.storage.e9','com.tencent.mm.storage.f9').replace('com/tencent/mm/storage/e9','com/tencent/mm/storage/f9')
            return t
        # Convert only the conversion fixture graph, leaving unrelated menu/storage bodies explicit old doubles.
        changed=['im/c8.java','hn5/a.java','am5/d.java','gk5/d.java','ak5/l2.java','b41/c.java','b41/y1.java','com/tencent/mm/ui/chatting/manager/c.java','com/tencent/mm/ui/chatting/component/vo.java']
        modernValues={}
        for key in changed:
            text=modern(values[key]);name=modern(key)
            if key=='ak5/l2.java':text=text.replace('ak5','qk5').replace('l2','n2');name='qk5/n2.java'
            if key.endswith('manager/c.java'):text=text.replace('component.vo','component.gp').replace('ak5.l2','qk5.n2').replace('Object a(','ho.e a(')
            if key.endswith('component/vo.java'):text=text.replace('class vo','class gp').replace('ak5.l2','qk5.n2').replace('void b(','void w0(');name=name.replace('/vo.java','/gp.java')
            if key=='im/c8.java':text=text.replace('int z0()','int A0()')
            modernValues[name]=text
        modernValues['com/tencent/mm/storage/f9.java']=modern(values['com/tencent/mm/storage/e9.java']).replace('class e9','class f9').replace('boolean Z1()','boolean a2()')
        modernValues['com/nice/mm/runtime/VoiceExtensionRuntimeChecks.java']=modern(values['com/nice/mm/runtime/VoiceExtensionRuntimeChecks.java']).replace('viewitems.bq','viewitems.gq')
        for old,new in [('nq','sq'),('bq','gq')]:
            key='com/tencent/mm/ui/chatting/viewitems/'+old+'.java';text=modern(values[key]).replace('class '+old,'class '+new)
            if old=='nq':text=text.replace('boolean o(','boolean p(')
            modernValues['com/tencent/mm/ui/chatting/viewitems/'+new+'.java']=text
        sessionKey=next(key for key in values if key.endswith('/ForwardChecks.java'))
        modernValues[sessionKey]=values[sessionKey]
        values=modernValues
        values['ho/e.java']='package ho;public interface e {}'
        values['qk5/n2.java']=values['qk5/n2.java'].replace('interface n2 {}','interface n2 extends ho.e {}')
    paths=[]
    for name,text in values.items():
        path=folder/'fixtures'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    run_cp=':'.join(map(str,[platform,current,work/'8078/platform',baseline,*deps]))
    subprocess.run(['javac','--release','17','-cp',run_cp,'-d',str(platform),*map(str,paths)],check=True)
    subprocess.run(['java','-ea','-Dnice.manifest='+str(a.manifest).lower(),'-Dnice.install.files='+str(folder/'files'),'-cp',run_cp,'com.nice.mm.runtime.VoiceExtensionRuntimeChecks'],check=True,timeout=60)
    print('PASS voice conversion profile',version,flush=True)
