"""Recompile current input/edit owners and run both profiles with explicit Android/native/SQL doubles.
Pending mode uses local capability requirements and never publishes runtime capabilities.
"""
import argparse
import ast
import json
from pathlib import Path
import re
import subprocess
from check_chat_records import prefix, floating_extend, chat_extend

ROOT = Path(__file__).resolve().parents[1]
P = ROOT / 'runtime/src/main/java/com/nice/mm/runtime'
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--sdk-classes', type=Path, required=True)
p.add_argument('--work', type=Path, required=True)
p.add_argument('--profiles', type=int, nargs='+', choices=[8078,8080], default=[8078,8080])
p.add_argument('--manifest', action='store_true')
a = p.parse_args()
meta = json.loads((a.sdk_classes/'validation.json').read_text())
baseline = Path(meta['classes_dir']); deps = list(map(Path,meta['dependencies']))
work = a.work.resolve(); work.mkdir(parents=True,exist_ok=False)
current = work/'current'; current.mkdir()
java = list((ROOT/'core/src/main/java').rglob('*.java'))
java += [P/name for name in ('RuntimeServices.java','SharedDatabaseWrites.java','SharedFloatingTargets.java',
    'SharedEntryLifecycleTargets.java','SharedForwardTargets.java','SharedChatBindings.java','RuntimeFeatures.java',
    'host/chat/ChatBindingContract.java','platform/MessageStorage.java','host/versions/HostCapabilityManifest.java')]
kotlin = [s for folder in ('host/chatrecord','host/inputhint','host/editmsg','host/floating','features/inputhint','features/editmsg')
    for s in (P/folder).glob('*.kt')]
cp = ':'.join(map(str,[current,baseline,*deps]))
libs = ':'.join(map(str,Path('/tmp/pl-kotlin-libs').glob('*.jar')))
subprocess.run(['java','-Xmx640m','-cp',libs,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib',
    '-no-reflect','-jvm-target','17','-Xfriend-paths='+str(baseline),'-classpath',cp,'-d',str(current),*map(str,kotlin+java)],check=True)
subprocess.run(['javac','--release','17','-cp',cp,'-d',str(current),*map(str,java)],check=True)
forward = prefix(ROOT/'scripts/check_forward.py',lambda n:isinstance(n,ast.FunctionDef) and n.name=='run')
floating = prefix(ROOT/'scripts/check_immersive_first_chat.py',lambda n:isinstance(n,ast.FunctionDef) and n.name=='sdk_inputs')
fixtures = dict(forward['fixtures']); fixtures.update(floating_extend(floating['fixtures']))
fixtures = chat_extend(fixtures,ROOT)
# The current storage adapter checks the real kernel API return contract.
fixtures['gp0/j1.java']=fixtures['gp0/j1.java'].replace('public static Object v(Class<?> key)', 'public static lp0.a v(Class<?> key)')
fixtures['com/tencent/mm/plugin/messenger/foundation/h2.java']=fixtures['com/tencent/mm/plugin/messenger/foundation/h2.java'].replace(
    'implements tn3.c4','implements tn3.c4,lp0.a')
fixtures['lp0/a.java']='package lp0; public interface a {}'

def modern(text):
    # Simultaneous class-name substitutions keep native message f9 separate from storage g9.
    tokens={'f9':'g9','e9':'f9','qf5':'gg5','vn3':'ip3','gp0':'zp0','lp0':'eq0','tn3':'gp3',
        'kj5':'ak5','i4':'h4','ps':'ws','Za':'mb','Z0':'q1','b1':'a1','lj':'Oj','input':'m'}
    text=re.sub(r'\b('+'|'.join(tokens)+r')\b',lambda m:tokens[m.group()],text)
    return text

def driver(text,version):
    if version==8080:
        text=modern(text)
        # Only the audited native menu creation peers have 8080 sharing permission.
        text=text.replace('List.of("message_forward", "script_plugins", "conversation_analysis")','List.of("message_forward")')
    text=re.sub(r'\.apply\(([^,\n]+),\s*3180\)',r'.apply(\1, ChatRecordChecks.environment())',text)
    if 'public final class ChatRecordChecks' not in text:return text
    text=text.replace('registry.register(definition(id),','registry.register(pending(definition(id)),')
    text=text.replace('registry.register(definition(other),','registry.register(pending(definition(other)),')
    # RuntimeFeatures is real; local pending mode changes only these two definitions, not installers.
    text=text.replace('RuntimeFeatures.register(registry, app);','''RuntimeFeatures.register(registry, app);
                var reviewed=(Map<String,FeatureDefinition>)field(registry,"definitions");
                reviewed.keySet().retainAll(List.of(HINT,EDIT));
                if (!MANIFEST) {
                    var definitions=(Map<String,FeatureDefinition>)field(registry,"definitions");
                    for(String id:List.of(HINT,EDIT))definitions.put(id,pending(definition(id)));
                }''')
    at=text.index('{',text.index('public final class'))+1
    profile='V8078_3180' if version==8078 else 'V8080_3220'
    extra=''
    if version==8080:
        text=text.replace('inputHintStartup(); hintAndStatistics();','modernInputContract(); inputHintStartup(); hintAndStatistics();')
        extra='''
    static void modernInputContract() throws Throwable {
        reset();
        Method menu=com.tencent.mm.ui.chatting.viewitems.o0.class.getDeclaredMethod("a",ak5.h4.class,View.class,android.view.ContextMenu.ContextMenuInfo.class);
        for(String owner:List.of(EDIT,"message_forward"))check(SharedForwardTargets.accepts(menu,owner),"Reviewed 8080 menu owner admitted: "+owner);
        for(String owner:List.of("script_plugins","conversation_analysis","mention_extension","voice_preview","message_menu_grid"))
            check(!SharedForwardTargets.accepts(menu,owner),"Unreviewed 8080 menu owner rejected: "+owner);
        try(Session s=new Session()) {
            s.values.put(InputHintSettings.STATISTICS.id(),false);
            s.values.put(InputHintSettings.TEMPLATE.id(),"exact modern hint");
            s.set(HINT,true);s.healthy(HINT);
            var footer=new ChatFooter(s.app,null);var input=new nu5.w();input.setHint("native wrapper hint");footer.m=input;
            Method attached=ChatFooter.class.getDeclaredMethod("onAttachedToWindow");
            onMain(()->{try{nativeCall(attached,footer,new Object[0],()->null);}catch(Throwable e){throw new RuntimeException(e);}});
            s.settle();check(input.getHint().toString().equals("exact modern hint"),"Exact m:nu5.i supports non-TextView input");
            s.set(HINT,false);check(input.getHint().toString().equals("native wrapper hint"),"Non-View wrapper restores native hint");
            footer.m=null;s.set(HINT,true);
            onMain(()->{try{nativeCall(attached,footer,new Object[0],()->null);}catch(Throwable e){throw new RuntimeException(e);}});
            s.settle();s.healthy(HINT);s.set(HINT,false);
        }
        System.out.println("PASS 8080 exact m:nu5.i non-TextView hint, null late input and restore");
    }
'''
    return text[:at]+extra+f'''
    static final boolean MANIFEST={str(a.manifest).lower()};
    static FeatureEnvironment environment(){{
        var profile=com.nice.mm.core.host.HostProfile.{profile};
        if(MANIFEST)return com.nice.mm.runtime.host.versions.HostCapabilityManifest.environment(profile);
        return new FeatureEnvironment(profile,Set.of(com.nice.mm.core.host.HostCapability.values()));
    }}
    static FeatureDefinition pending(FeatureDefinition d){{
        if(d.id().equals(HINT)||d.id().equals(EDIT)){{if(MANIFEST)return d;return d.withRequirements(FeatureRequirements.required("local pending input/edit contract",
            com.nice.mm.core.host.HostCapability.DEX,d.id().equals(HINT)?com.nice.mm.core.host.HostCapability.INPUT_HINT:com.nice.mm.core.host.HostCapability.EDIT_MESSAGE));
        }}
        return d.withRequirements(FeatureRequirements.required("shared peer body is a boundary double",com.nice.mm.core.host.HostCapability.DEX));
    }}
'''+text[at:]

for version in a.profiles:
    folder=work/str(version);platform=folder/'platform';tests=folder/'tests'
    platform.mkdir(parents=True);tests.mkdir()
    values=dict(fixtures)
    if version==8080:
        values={modern(name):modern(text) for name,text in values.items()}
        key='com/tencent/mm/pluginsdk/ui/chat/ChatFooter.java'
        values[key]=values[key].replace('public android.widget.TextView m;','public nu5.i m;')
        values['nu5/i.java']='''package nu5; public interface i {
            CharSequence getHint();void setHint(CharSequence value);CharSequence getText();
        }'''
        values['nu5/w.java']='''package nu5; public class w implements i {
            private CharSequence hint;public CharSequence getHint(){return hint;}
            public void setHint(CharSequence value){hint=value;}public CharSequence getText(){return "";}
        }'''
        values['android/widget/TextView.java']=values['android/widget/TextView.java'].replace(
            'public class TextView extends','public class TextView extends',1).replace(
            'extends android.view.View {','extends android.view.View implements nu5.i {',1)
        key='com/tencent/mm/storage/f9.java'
        text=values[key]
        setter='public void a1(String value){field_content=value;o=true;com.nice.mm.runtime.ChatRecordWrites.setters++;com.nice.mm.runtime.ChatRecordDb.trace.add("a1");}'
        assert setter in text
        text=text.replace(setter,'public int contentSetterCalls;@Override public void a1(String value){contentSetterCalls++;super.a1(value);}')
        text=text.replace('public boolean o;','').replace('field_talker, field_content, field_reserved','field_talker, field_reserved')
        text=text.replace('public class f9 {','public class f9 extends lm.d8 {')
        assert 'extends lm.d8' in text
        values[key]=text
        values['lm/d8.java']='package lm; public class d8 {public String field_content;public boolean o;'+setter+'}'
    paths=[]
    for name,text in values.items():
        path=platform/'sources'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
    cp=':'.join(map(str,[platform,tests,current,baseline,Path('/tmp/join-json-20240303.jar'),*deps]))
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(platform),*map(str,paths)],check=True)
    drivers=[]
    for path in [ROOT/'scripts/fixtures/floating/FloatingInstallerChecks.java',ROOT/'scripts/fixtures/floating/FloatingNavigationOwner.java',
            ROOT/'scripts/fixtures/chatrecord/ChatRecordChecks.java',ROOT/'scripts/fixtures/chatrecord/EditMessageRepairChecks.java',
            ROOT/'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
            ROOT/'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java']:
        out=tests/'sources'/path.name;out.parent.mkdir(exist_ok=True);out.write_text(driver(path.read_text(),version));drivers.append(out)
    subprocess.run(['javac','--release','17','-cp',cp,'-d',str(tests),*map(str,drivers)],check=True)
    for suite in ('ChatRecordChecks','EditMessageRepairChecks'):
        print('RUN',version,suite,'production manifest' if a.manifest else 'local pending',flush=True)
        subprocess.run(['java','-ea','-Dnice.install.source='+str(ROOT/'scripts/check_custom_balance.py'),
            '-Dnice.install.files='+str(folder/'files'),'-cp',cp,'com.nice.mm.runtime.'+suite],check=True,timeout=240)
subprocess.run(['python3',str(ROOT/'scripts/check_edit_message_sql.py'),'--output',str(work/'preview-sql.json')],check=True)
print('PASS dual-profile current input/edit owners; native/Android/SQL bodies are doubles, not ART/UI acceptance',flush=True)
