"""Execute production pre-DB message hook and payload decoder with explicit host/hook doubles."""
from pathlib import Path
import ast,subprocess,tempfile
root=Path(__file__).resolve().parents[1]
def fixtures_from(name):
 tree=ast.parse((root/'scripts'/name).read_text())
 node=next(n.value for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='fixtures' for t in n.targets))
 return ast.literal_eval(node)
fixtures=fixtures_from('check_payment_message_payload.py')
fixtures.pop('PayloadChecks.java')
db=fixtures_from('check_payment_database_runtime.py')
for name in ('android/text/TextUtils.java','com/nice/mm/core/feature/FeatureContext.java','com/nice/mm/runtime/host/payment/PaymentResources.java'):
 fixtures[name]=db[name]
fixtures['com/nice/mm/runtime/features/redpacket/core/RedPacketSettings.java']='''package com.nice.mm.runtime.features.redpacket.core;
public class RedPacketSettings {public static final String KEY_ENABLE="enabled";public boolean enabled=true;public int invalidated;public boolean isEnabled(){return enabled;}public boolean getBoolean(String k,boolean d){return enabled;}public class Hooks{public void invalidateInstallation(){invalidated++;}}public Hooks getPaymentHooks(){return new Hooks();}}'''
fixtures['Checks.java']='''import com.nice.mm.runtime.features.redpacket.detect.RedPacketMessageHook;
import com.nice.mm.runtime.features.redpacket.core.RedPacketSettings;
import com.nice.mm.runtime.host.payment.*;
import com.nice.mm.core.feature.*;
public class Checks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static int delivered;static String sender,talker,xml;
 static void fire(String name,Object message){
  for(var entry:PaymentResources.befores.entrySet())if(entry.getKey().getName().equals(name)){
   entry.getValue().accept(new FeatureInvocation(){public Object result(){return null;}public Object receiver(){return null;}public int argumentCount(){return 1;}public Object argument(int i){return message;}public void argument(int i,Object v){}public Object proceed(){return null;}public Object proceedWith(Object o,Object[] a){return null;}});return;
  }throw new AssertionError();
 }
 public static void main(String[] args)throws Exception{
  var settings=new RedPacketSettings();var context=new FeatureContext();
  var hook=new RedPacketMessageHook(context,new PaymentMessagePayload(3180,Checks.class.getClassLoader()),settings,()->"self",(s,x,f,t,u,e)->{delivered++;sender=f;talker=t;xml=x;},s->{if(s.contains("wxpay:")||s.contains("SECRET"))throw new AssertionError("content diagnostic");});
  hook.install();hook.install();check(PaymentResources.befores.size()==2);
  String content="<msg><appmsg><wcpayinfo><nativeurl>wxpay://receive?sendid=1</nativeurl></wcpayinfo></appmsg></msg>";
  var message=new pc5.k4();message.e=new pc5.q16("alice");message.f=new pc5.q16("room@chatroom");message.h=new pc5.q16(content);
  fire("b",new com.tencent.mm.modelbase.p0(message));check(delivered==1&&sender.equals("alice")&&talker.equals("room@chatroom")&&xml.equals(content));
  fire("c",message);check(delivered==2);
  settings.enabled=false;fire("c",message);check(delivered==2);settings.enabled=true;
  fire("b",null);fire("c",new Object());check(delivered==2);
  message.h=new pc5.q16("SECRET"+"x".repeat(262144));fire("c",message);check(delivered==2&&settings.invalidated==1);
  message.h=new pc5.q16(content);hook.destroy();fire("c",message);check(delivered==2);
  System.out.println("PASS: production pre-DB direct/wrapper parsing, group/sender, duplicate install, disabled/foreign/null/oversize and late close; no host transaction or root dedup acceptance");
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-message-runtime-') as tmp:
 sources=[];out=Path(tmp)
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,(root/'core/src/main/java').rglob('*.java'))],check=True)
 for name,content in fixtures.items():
  p=out/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);sources.append(p)
 sources += [root/'runtime/src/main/java/com/nice/mm/runtime/host/payment'/name for name in ('PaymentMessagePayload.java','PaymentReflection.java','RedPacketParser.java')]
 sources.append(root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/detect/RedPacketMessageHook.java')
 subprocess.run(['javac','--release','17','-cp',tmp,'-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp,'Checks'],check=True,timeout=20)
