"""Check reviewed payload fields and execute real decoder with explicit signature doubles."""
from pathlib import Path
import subprocess,tempfile,hashlib,json
root=Path(__file__).resolve().parents[1];decoded=Path('/sdcard/Download/wechat8078_decoded')
expected={'pc5/k4':{'e':'Lpc5/q16;','f':'Lpc5/q16;','h':'Lpc5/q16;'},'pc5/q16':{'d':'Ljava/lang/String;'},'com/tencent/mm/modelbase/p0':{'a':'Lpc5/k4;'}}
evidence={}
for name,fields in expected.items():
 found=list(decoded.glob('smali*/'+name+'.smali'));assert len(found)==1
 p=found[0];text=p.read_text();declarations=[line for line in text.splitlines() if line.startswith('.field ')]
 for field,typ in fields.items():assert any(line.endswith(' '+field+':'+typ) and ' static ' not in line for line in declarations),(name,field)
 evidence[str(p.relative_to(decoded))]=hashlib.sha256(p.read_bytes()).hexdigest()
fixtures={
'pc5/q16.java':'package pc5;public class q16 {public String d; public q16(String s){d=s;}}',
'pc5/p35.java':'package pc5;public class p35 {}',
'com/tencent/mm/modelbase/q0.java':'package com.tencent.mm.modelbase;public class q0 {}',
'tn3/e5.java':'package tn3;public interface e5 {}',
'com/tencent/mm/plugin/messenger/foundation/a2.java':'''package com.tencent.mm.plugin.messenger.foundation;
public class a2 {public static com.tencent.mm.modelbase.q0 b(com.tencent.mm.modelbase.p0 p,pc5.p35 s,tn3.e5 c){throw new AssertionError("must not invoke");}
public void c(pc5.k4 p,Object o,int i,pc5.p35 s,tn3.e5 c){throw new AssertionError("must not invoke");}}''',
'pc5/k4.java':'package pc5;public class k4 {public q16 e,f,h;public int m;}',
'com/tencent/mm/modelbase/p0.java':'package com.tencent.mm.modelbase;public class p0 {public final pc5.k4 a;public p0(pc5.k4 m){a=m;}}',
'com/nice/mm/runtime/host/HostEnvironment.java':'package com.nice.mm.runtime.host;public class HostEnvironment {public static void requireWorker(){}}',
'PayloadChecks.java':'''import com.nice.mm.runtime.host.payment.PaymentMessagePayload;
public class PayloadChecks {static void check(boolean b){if(!b)throw new AssertionError();}
public static void main(String[] args)throws Exception {
var decoder=new PaymentMessagePayload(3180,PayloadChecks.class.getClassLoader());
check(decoder.entryPoints().size()==2);
var m=new pc5.k4();m.e=new pc5.q16("sender");m.f=new pc5.q16("room@chatroom");m.h=new pc5.q16("<wcpayinfo>payload</wcpayinfo>");
check(decoder.accepts(pc5.k4.class));check(decoder.accepts(com.tencent.mm.modelbase.p0.class));check(!decoder.accepts(Object.class));
check(decoder.unwrap(m)==m);check(decoder.unwrap(new com.tencent.mm.modelbase.p0(m))==m);
check(decoder.content(m).equals(m.h.d));check(decoder.from(m).equals("sender"));check(decoder.to(m).equals("room@chatroom"));
check(decoder.unwrap(null)==null);check(decoder.unwrap(new Object())==null);check(decoder.unwrap(new com.tencent.mm.modelbase.p0(null))==null);
m.h=null;check(decoder.content(m)==null);check(decoder.content(new Object())==null);
try{new PaymentMessagePayload(3179,PayloadChecks.class.getClassLoader());throw new AssertionError();}catch(IllegalArgumentException expected){}
System.out.println("PASS: real payload adapter direct/wrapper identity, exact string fields, null/foreign and version rejection; explicit doubles, not host invocation");}}'''}
with tempfile.TemporaryDirectory(prefix='nice-payment-payload-') as tmp:
 path=Path(tmp);sources=[]
 for name,text in fixtures.items():
  p=path/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);sources.append(p)
 sources.append(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentMessagePayload.java')
 subprocess.run(['javac','--release','17','-Xlint:all','-Werror','-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp,'PayloadChecks'],check=True)
(root/'docs/evidence/auto-redpacket/message-payload-3180.json').write_text(json.dumps({'version':3180,'files':evidence,'limitations':'Selected smali fields and JVM doubles; adapter wired into fallback message business; full business compilation pending; no device acceptance'},indent=2)+'\n')