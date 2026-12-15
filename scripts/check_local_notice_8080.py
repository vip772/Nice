"""Focused actual LocalSystemMessages + RuntimeServices scopes on 3180/3220 ABI doubles."""
from pathlib import Path
import ast
import os
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
source = root / 'scripts/check_group_member_history.py'
nodes = []
for node in ast.parse(source.read_text()).body:
    if isinstance(node, ast.FunctionDef) and node.name == 'run': break
    nodes.append(node)
ns = {'__file__': str(source)}
exec(compile(ast.Module(body=nodes, type_ignores=[]), str(source), 'exec'), ns)
sdk = Path(os.environ.get('NICE_GROUP_SDK', '/tmp/nice-wechat8080-sdk-final/runtime'))
for modern in (False, True):
    fixtures = dict(ns['fixtures'])
    message = 'f9' if modern else 'e9'
    storage = 'g9' if modern else 'f9'
    clock = 'w41.ba' if modern else 'b41.aa'
    clock_name = 'o' if modern else 'n'
    provider = 'zx3' if modern else 'xw3'
    insert = 'Zb' if modern else 'yb'
    fixtures[f'com/tencent/mm/storage/{message}.java'] = f'''package com.tencent.mm.storage; public class {message} {{
      public String field_talker,field_content,field_reserved,G; public int field_type;public boolean q;public long time;}}'''
    fixtures[f'com/tencent/mm/storage/{storage}.java'] = f'''package com.tencent.mm.storage; public class {storage} {{
      public long {insert}({message} msg){{return 73L;}}}}'''
    fixtures[clock.replace('.', '/')+'.java'] = f'''package {clock.split('.')[0]};public class {clock.split('.')[1]} {{public static long {clock_name}(String room,long time){{return 123L;}}}}'''
    fixtures[provider+'/n.java'] = f'package {provider};public class n {{public static n e=new n();public Object get(){{return new l();}}}}'
    fixtures[provider+'/l.java'] = f'''package {provider};public class l {{
      public static com.tencent.mm.storage.{message} last;public static boolean fail;
      public void a(String room,String content,String unused) {{if(fail)throw new IllegalStateException("native");try{{
        var msg=new com.tencent.mm.storage.{message}();msg.field_talker=room;msg.field_content=content;msg.field_type=10000;
        msg.time=((Number)com.nice.mm.runtime.LocalNotice8080Checks.invoke({clock}.class.getMethod("{clock_name}",String.class,long.class),null,room,123L)).longValue();
        com.nice.mm.runtime.LocalNotice8080Checks.invoke(com.tencent.mm.storage.{storage}.class.getMethod("{insert}",com.tencent.mm.storage.{message}.class),new com.tencent.mm.storage.{storage}(),msg);last=msg;
      }}catch(Throwable e){{throw new IllegalStateException(e);}}}}}}'''
    check = '''package com.nice.mm.runtime;
import java.lang.reflect.*;import java.util.*;import com.nice.mm.core.feature.*;import com.nice.mm.core.host.*;
import com.nice.mm.runtime.platform.LocalSystemMessages;import static com.nice.mm.runtime.PaymentInstallationBudgetChecks.*;
public class LocalNotice8080Checks {
 static void check(boolean b,String m){if(!b)throw new AssertionError(m);}
 public static Object invoke(Method m,Object receiver,Object...args)throws Throwable {
  var hook=nativeHooks.get(m);if(hook==null)return m.invoke(receiver,args);
  var chain=(io.github.libxposed.api.XposedInterface.Chain)Proxy.newProxyInstance(LocalNotice8080Checks.class.getClassLoader(),new Class<?>[]{io.github.libxposed.api.XposedInterface.Chain.class},(s,op,v)->switch(op.getName()){
   case "getArgs"->Arrays.asList(args);case "getThisObject"->receiver;case "proceed","proceedWith"->m.invoke(receiver,v==null||v.length==0?args:(Object[])v[v.length-1]);default->throw new AssertionError(op);});return hook.intercept(chain);
 }
 public static void main(String[] args)throws Exception {
  var schema=com.nice.mm.core.config.ConfigSchema.standard();var values=new HashMap<String,Object>(schema.defaults());
  values.put(AntiRecallSettings.ENABLED.id(),true);values.put(MentionExtensionSettings.ENABLED.id(),true);
  var errors=new ArrayList<Throwable>();var adapters=new ArrayList<LocalSystemMessages>();
  try(var services=new RuntimeServices(api(),errors::add)) {
   var registry=new FeatureRegistry(schema,services,"com.tencent.mm",errors::add);
   for(var d:FeatureDefinitions.all())if(Set.of("anti_recall","mention_extension").contains(d.id()))
    registry.register(d.withRequirements(FeatureRequirements.required("Explicit native scope business fixture",HostCapability.DIRECTORY)),c->adapters.add(new LocalSystemMessages(c,LocalNotice8080Checks.class.getClassLoader())));
   var env=new FeatureEnvironment(HostProfile.PROFILE,Set.of(HostCapability.DIRECTORY));registry.apply(values,env);
   check(errors.isEmpty()&&adapters.size()==2,"two native notice owners: "+errors);check(nativeHooks.size()==2,"two shared physical scopes");
   check(adapters.get(0).insert("room@chatroom","notice",789L,"identity")==73L,"actual stored ID");
   check(PROVIDER.l.last.time==789L&&PROVIDER.l.last.q&&"identity".equals(PROVIDER.l.last.field_reserved),"time and reserved stamp");
   PROVIDER.l.fail=true;try{adapters.get(1).insert("room@chatroom","notice",999L,"other");throw new AssertionError("native failure");}catch(IllegalStateException expected){}finally{PROVIDER.l.fail=false;}
   ((PROVIDER.l)PROVIDER.n.e.get()).a("room@chatroom","host","");check(PROVIDER.l.last.time==123L&&PROVIDER.l.last.field_reserved==null,"exception exits scopes and host passes through");
   values.put(AntiRecallSettings.ENABLED.id(),false);registry.apply(values,env);check(nativeHooks.size()==2,"other owner remains");
   values.put(MentionExtensionSettings.ENABLED.id(),false);registry.apply(values,env);check(nativeHooks.isEmpty(),"last owner releases scopes");registry.close();check(errors.isEmpty(),"scope errors");
  }
  System.out.println("PASS PROFILE actual native notice adapter: two owners, scoped time/reserved/actual msgId, exception exit, host passthrough and independent release");
 }
}'''.replace('PROVIDER', provider).replace('PROFILE', 'V8080_3220' if modern else 'V8078_3180')
    fixtures['com/nice/mm/runtime/LocalNotice8080Checks.java'] = check
    with tempfile.TemporaryDirectory(prefix='nice-local-notice-8080-') as tmp:
        work=Path(tmp);paths=[]
        # Only native/Android classes needed by the RuntimeServices test API helper.
        for name,text in fixtures.items():
            path=work/'fixtures'/name;path.parent.mkdir(parents=True,exist_ok=True);path.write_text(text);paths.append(path)
        paths += list((root/'core/src/main/java').rglob('*.java'))
        paths += [root/'runtime/src/main/java/com/nice/mm/runtime/platform/LocalSystemMessages.java',
                  root/'runtime/src/test/java/com/nice/mm/runtime/PaymentInstallationBudgetChecks.java',
                  root/'runtime/src/test/java/com/nice/mm/runtime/TransferInstallationBudgetChecks.java',
                  root/'scripts/fixtures/balance/CustomBalanceRuntimeChecks.java']
        cp=':'.join(map(str,[work,sdk,*ns['deps']]))
        subprocess.run(['javac','--release','17','-cp',cp,'-d',tmp,*map(str,paths)],check=True,cwd=work)
        subprocess.run(['java','-cp','/tmp/join-json-20240303.jar:'+cp,'com.nice.mm.runtime.LocalNotice8080Checks'],check=True,cwd=work,timeout=60)
