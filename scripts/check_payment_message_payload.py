"""Check reviewed payload fields and execute real decoder with explicit signature doubles."""
from pathlib import Path
import subprocess,tempfile,hashlib,json,re
root=Path(__file__).resolve().parents[1];decoded=Path('/sdcard/Download/wechat8078_decoded')
expected={'pc5/k4':{'e':'Lpc5/q16;','f':'Lpc5/q16;','h':'Lpc5/q16;','m':'I','o':'I'},'pc5/q16':{'d':'Ljava/lang/String;'},'com/tencent/mm/modelbase/p0':{'a':'Lpc5/k4;'}}
evidence={}
for name,fields in expected.items():
 found=list(decoded.glob('smali*/'+name+'.smali'));assert len(found)==1
 p=found[0];text=p.read_text();declarations=[line for line in text.splitlines() if line.startswith('.field ')]
 for field,typ in fields.items():assert any(line.endswith(' '+field+':'+typ) and ' static ' not in line for line in declarations),(name,field)
 evidence[str(p.relative_to(decoded))]=hashlib.sha256(p.read_bytes()).hexdigest()
# Both m and o are ints; verify their meaning in the real AddMsg implementation.
owners=list(decoded.glob('smali*/com/tencent/mm/plugin/messenger/foundation/a2.smali'));assert len(owners)==1
owner=owners[0];implementation=owner.read_text()
assert re.search(
 r'->getCreateTime\(\)J\s+move-result-wide v14\s+'
 r'iget v5, v3, Lpc5/k4;->o:I\s+move-object v11, v7\s+'
 r'int-to-long v6, v5\s+const-wide/16 v17, 0x3e8\s+mul-long v6, v6, v17',
 implementation), '3180 AddMsg creation-time semantics changed'
assert 'diff:%d imgstatus:%d' in implementation
assert re.search(r'iget v7, v3, Lpc5/k4;->m:I\s+'
 r'invoke-static[^\n]+\s+move-result-object v7\s+'
 r'const/16 v10, 0xa\s+aput-object v7, v5, v10', implementation)
evidence[str(owner.relative_to(decoded))]=hashlib.sha256(owner.read_bytes()).hexdigest()
fixtures={
'pc5/q16.java':'package pc5;public class q16 {public String d; public q16(String s){d=s;}}',
'pc5/p35.java':'package pc5;public class p35 {}',
'com/tencent/mm/modelbase/q0.java':'package com.tencent.mm.modelbase;public class q0 {}',
'tn3/e5.java':'package tn3;public interface e5 {}',
'com/tencent/mm/plugin/messenger/foundation/a2.java':'''package com.tencent.mm.plugin.messenger.foundation;
public class a2 {public static com.tencent.mm.modelbase.q0 b(com.tencent.mm.modelbase.p0 p,pc5.p35 s,tn3.e5 c){throw new AssertionError("must not invoke");}
public void c(pc5.k4 p,Object o,int i,pc5.p35 s,tn3.e5 c){throw new AssertionError("must not invoke");}}''',
'pc5/k4.java':'package pc5;public class k4 {public q16 e,f,h;public int m,o;}',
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
for(int status:new int[]{0,1,2,Integer.MAX_VALUE}) {
 m.m=status;m.o=1800000000;
 if(decoder.createTime(m)!=1800000000L)throw new AssertionError("Creation time must come from o, independently of image status m");
 check(decoder.createTime(decoder.unwrap(new com.tencent.mm.modelbase.p0(m)))==1800000000L);
}
m.m=1;m.o=-1;check(decoder.createTime(m)==4294967295L);
m.o=Integer.MIN_VALUE;check(decoder.createTime(m)==2147483648L);
m.o=0;check(decoder.createTime(m)==0L);
check(decoder.unwrap(null)==null);check(decoder.unwrap(new Object())==null);check(decoder.unwrap(new com.tencent.mm.modelbase.p0(null))==null);
m.h=null;check(decoder.content(m)==null);check(decoder.content(new Object())==null);
try{new PaymentMessagePayload(3179,PayloadChecks.class.getClassLoader());throw new AssertionError();}catch(IllegalArgumentException expected){}
System.out.println("PASS: real payload adapter direct/wrapper identity, exact string fields, createTime=o independent of image status m, unsigned seconds/zero, null/foreign and version rejection; explicit doubles, not host invocation");}}'''}
with tempfile.TemporaryDirectory(prefix='nice-payment-payload-') as tmp:
 path=Path(tmp);sources=[]
 for name,text in fixtures.items():
  p=path/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);sources.append(p)
 sources.append(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentMessagePayload.java')
 sources.append(root/'core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java')
 subprocess.run(['javac','--release','17','-Xlint:all','-Werror','-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp,'PayloadChecks'],check=True)
output=root/'docs/evidence/auto-transfer/message-time-repair/payload-3180.json'
output.parent.mkdir(parents=True,exist_ok=True)
output.write_text(json.dumps({'version':3180,'files':evidence,
 'create_time':{'field':'pc5.k4.o:I','unit':'unsigned epoch seconds',
 'host_evidence':'a2.b compares getCreateTime() with k4.o * 1000',
 'excluded_field':'pc5.k4.m:I (image status)'},
 'limitations':'Selected 3180 smali declarations and AddMsg semantics plus production decoder with explicit JVM host fixtures; no native Hook, Android/R8 or device/payment acceptance'},indent=2)+'\n')
