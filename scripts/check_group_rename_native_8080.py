"""Actual rename Sender/Notices on two exact native service/card ABIs; no network or device."""
from pathlib import Path
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
ns = {'__file__': str(root / 'scripts/check_group_rename.py'), '__name__': 'fixture_import'}
exec(compile((root / 'scripts/check_group_rename.py').read_text(), ns['__file__'], 'exec'), ns)
for modern in (False, True):
    provider = 'zx3' if modern else 'xw3'
    profile = 'V8080_3220' if modern else 'V8078_3180'
    method = 'F' if modern else 'D'
    fixtures = {
      'com/nice/mm/core/RenameHarness.java': ns['FIXTURES']['com/nice/mm/core/RenameHarness.java'].replace('registry.apply(values,3180L);',
        f'registry.apply(values,new FeatureEnvironment(com.nice.mm.core.host.HostProfile.{profile},Set.of(com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR)));').replace('.findFirst().orElseThrow();',
        '.findFirst().orElseThrow().withRequirements(FeatureRequirements.required("rename native fixture",com.nice.mm.core.host.HostCapability.GROUP_RENAME_MONITOR));'),
      'com/nice/mm/runtime/host/HostEnvironment.java': 'package com.nice.mm.runtime.host;public class HostEnvironment {public static void requireWorker(){}}',
      'com/nice/mm/runtime/host/payment/PaymentTextSender.java': '''package com.nice.mm.runtime.host.payment;
       public class PaymentTextSender {public static long version;public static int texts,ats;public static String content;public static java.util.List<String> members;
       public PaymentTextSender(com.nice.mm.core.feature.FeatureContext c,long v,ClassLoader l){version=v;}
       public boolean sendText(String r,String t,java.util.function.BooleanSupplier active){if(!active.getAsBoolean())return false;texts++;content=t;return true;}
       public boolean sendTextWithAtList(String r,String t,java.util.List<String> ids,java.util.function.BooleanSupplier active){if(!active.getAsBoolean())return false;ats++;content=t;members=ids;return true;}}''',
      'com/tencent/mm/opensdk/modelmsg/WXMediaMessage.java': '''package com.tencent.mm.opensdk.modelmsg;public class WXMediaMessage {public interface IMediaObject{}public IMediaObject mediaObject;public String title,description;public byte[] thumbData;}''',
      'com/tencent/mm/opensdk/modelmsg/WXWebpageObject.java': 'package com.tencent.mm.opensdk.modelmsg;public class WXWebpageObject implements WXMediaMessage.IMediaObject {public String webpageUrl;}',
      'com/tencent/mm/pluginsdk/model/app/k0.java': f'''package com.tencent.mm.pluginsdk.model.app;public class k0 {{public static int calls,result=1;public static String room,app;public static com.tencent.mm.opensdk.modelmsg.WXMediaMessage message;
       public static int {method}(com.tencent.mm.opensdk.modelmsg.WXMediaMessage m,String id,String name,String r,int n,String t){{if(!id.equals("wx4310bbd51be7d979")||!name.equals("WeChat")||n!=2)throw new AssertionError();calls++;message=m;room=r;return result;}}}}''',
      provider+'/n.java': f'package {provider};public class n {{public static n e=new n();public Object get(){{return new l();}}}}',
      provider+'/l.java': f'package {provider};public class l {{public static int calls;public static String room,text;public void a(String r,String t,String extra){{if(!extra.isEmpty())throw new AssertionError();calls++;room=r;text=t;}}}}',
      'Links.kt': '''package com.nice.mm.runtime.host.grouprename
internal object GroupRenameLinks {fun uri(member:String, room:String)="fixture:$member?room=$room"}''',
      'Checks.kt': f'''package com.nice.mm.runtime.host.grouprename
import com.nice.mm.core.RenameHarness
import com.nice.mm.runtime.host.payment.PaymentTextSender as T
import com.tencent.mm.pluginsdk.model.app.k0 as K
fun main() {{RenameHarness().use {{ host ->
 var active=true
 val sender=GroupRenameSender(host.context,host.javaClass.classLoader,{{active}},{{_,id -> "name:$id"}})
 check(T.version=={3220 if modern else 3180}L)
 sender.sendText("r@chatroom","hello [AtWx=a]");check(T.ats==1&&T.members==listOf("a")&&T.content.contains("@name:a"))
 sender.sendCard("r@chatroom","title","description", "");check(K.calls==1&&K.room=="r@chatroom"&&K.message.title=="title")
 K.result=-1;sender.sendCard("r@chatroom","title","description", "");check(T.texts==1&&T.content=="title\\ndescription")
 val notices=GroupRenameNotices(host.context,host.javaClass.classLoader)
 notices.insert("r@chatroom","notice"){{active}};check({provider}.l.calls==1&&{provider}.l.text=="notice")
 active=false;sender.sendText("r@chatroom","late");sender.sendCard("r@chatroom","late","late", "");notices.insert("r@chatroom","late"){{active}}
 check(K.calls==2&&T.ats==1&&{provider}.l.calls==1)
 sender.close();check(host.errors.isEmpty())
 }};println("PASS {profile} actual rename sender/notices: version, AtWx, webpage arguments, negative fallback, current guard and close")}}'''
    }
    with tempfile.TemporaryDirectory(prefix='nice-rename-native8080-') as temp:
        out = Path(temp); java = list((root / 'core/src/main/java').rglob('*.java')); kotlin = []
        for name, text in fixtures.items():
            path = out / name; path.parent.mkdir(parents=True, exist_ok=True); path.write_text(text)
            (java if path.suffix == '.java' else kotlin).append(path)
        subprocess.run(['javac', '--release', '17', '-d', temp, *map(str, java)], check=True, timeout=120)
        kotlin += [root / 'runtime/src/main/java/com/nice/mm/runtime/host/grouprename' / n for n in ('GroupRenameSender.kt','GroupRenameNotices.kt','GroupRenameText.kt')]
        libs=ns['LIBS']; cp=temp+':'+str(libs/'kotlin-stdlib-2.4.0.jar')
        compiler=['java','-Xmx512m','-cp',':'.join(map(str,libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17']
        subprocess.run([*compiler,'-classpath',cp,'-d',temp,*map(str,kotlin)],check=True,timeout=120)
        subprocess.run(['java','-cp',cp,'com.nice.mm.runtime.host.grouprename.ChecksKt'],check=True,timeout=60)
