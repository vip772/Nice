"""Execute real XML/payload adapters for both exact builds with explicit host doubles."""
from pathlib import Path
import subprocess
import tempfile

ROOT = Path(__file__).resolve().parents[1]
fixtures = {
    'android/util/Pair.java': '''package android.util; public class Pair<A,B>{public final A first;public final B second;
 public Pair(A a,B b){first=a;second=b;}}''',
    'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;public class FeatureContext{
 public boolean active=true;public boolean isActive(){return active;}
 public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return new com.nice.mm.core.lifecycle.BudgetCache<>();}}''',
    'com/nice/mm/core/lifecycle/BudgetCache.java': '''package com.nice.mm.core.lifecycle;public class BudgetCache<K,V>{
 public V get(K k){return null;}public void put(K k,V v,long w){}}''',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;public class HostEnvironment{
 public static boolean main;public static void requireWorker(){if(main)throw new IllegalStateException("worker");}}''',
    'dx0/r.java': '''package dx0;public class r{public static Runnable onParse;public static boolean reject;
 public static RuntimeException failure;public static String xml;public static r v(String s){xml=s;if(failure!=null)throw failure;
 if(onParse!=null)onParse.run();return reject?null:new r();}}''',
    'com/tencent/mm/plugin/msg/MsgIdTalker.java': '''package com.tencent.mm.plugin.msg;public class MsgIdTalker{
 public long id;public String talker;public MsgIdTalker(long i,String t){id=i;talker=t;}}''',
    'com/tencent/mm/pluginsdk/model/app/k0.java': '''package com.tencent.mm.pluginsdk.model.app;public class k0{
 public static Object[] last;public static int sends;public static RuntimeException failure;
 public static android.util.Pair<Integer,Long> result=new android.util.Pair<>(0,1L);
 public static android.util.Pair<Integer,Long> M(dx0.r app,String appid,String name,String talker,String path,byte[] thumb,
 String client,String s1,String s2,com.tencent.mm.plugin.msg.MsgIdTalker id,boolean f,String s3,String source){
 sends++;last=new Object[]{app,appid,name,talker,path,thumb,client,s1,s2,id,f,s3,source};if(failure!=null)throw failure;return result;}}''',
    'pc5/q16.java': 'package pc5;public class q16{public String d;public q16(String v){d=v;}}',
    'pc5/k4.java': 'package pc5;public class k4{public q16 e,f,h;public int m,o;}',
    'pc5/p35.java': 'package pc5;public class p35{}',
    'tn3/e5.java': 'package tn3;public interface e5{}',
    'com/tencent/mm/modelbase/p0.java': '''package com.tencent.mm.modelbase;public class p0{public pc5.k4 a;
 public p0(pc5.k4 v){a=v;}}''',
    'com/tencent/mm/modelbase/q0.java': 'package com.tencent.mm.modelbase;public class q0{}',
    'com/tencent/mm/plugin/messenger/foundation/a2.java': '''package com.tencent.mm.plugin.messenger.foundation;public class a2{
 public static com.tencent.mm.modelbase.q0 b(com.tencent.mm.modelbase.p0 p,pc5.p35 s,tn3.e5 c){throw new AssertionError();}
 public void c(pc5.k4 p,Object o,int f,pc5.p35 s,tn3.e5 c){throw new AssertionError();}}''',
    'SenderChecks.java': '''import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.feature.FeatureContext;
 import com.tencent.mm.pluginsdk.model.app.k0;public class SenderChecks{static int checks;
 static void check(boolean b){checks++;if(!b)throw new AssertionError("check "+checks);}
 public static void main(String[] args)throws Exception{
 var context=new FeatureContext();var loader=SenderChecks.class.getClassLoader();var sender=new PaymentXmlSender(context,3180,loader);
 String source="<msgsource><atuserlist>alice</atuserlist></msgsource>";
 for(int cycle=0;cycle<20;cycle++){
 String xml="<appmsg appid='app'><title>fixture</title><sourcedisplayname><![CDATA[origin]]></sourcedisplayname></appmsg>"+source;
 check(sender.sendXml("room@chatroom",xml));check(dx0.r.xml.equals("<msg>"+xml+"</msg>"));
 check(k0.last[1].equals("app")&&k0.last[2].equals("origin")&&k0.last[3].equals("room@chatroom"));
 check(k0.last[12].equals(source));var id=(com.tencent.mm.plugin.msg.MsgIdTalker)k0.last[9];check(id.id==0&&id.talker.equals("room@chatroom"));
 check(k0.last[4].equals("")&&k0.last[5]==null&&k0.last[6].toString().startsWith("Nice_xml_")&&k0.last[10].equals(false));}
 int before=k0.sends;context.active=false;check(!sender.sendXml("t","<appmsg/>"));check(k0.sends==before);context.active=true;
 check(!sender.sendXml("t","<appmsg/>",()->false));check(!sender.sendXml("t","plain"));check(k0.sends==before);
 dx0.r.reject=true;check(!sender.sendXml("t","<appmsg/>"));dx0.r.reject=false;
 dx0.r.onParse=()->context.active=false;check(!sender.sendXml("t","<appmsg/>"));check(k0.sends==before);context.active=true;dx0.r.onParse=null;
 check(!sender.sendXml("t","<appmsg/>",new java.util.function.BooleanSupplier(){int n;public boolean getAsBoolean(){return ++n<3;}}));check(k0.sends==before);
 k0.result=new android.util.Pair<>(1,1L);check(!sender.sendXml("t","<appmsg/>"));k0.result=new android.util.Pair<>(0,-1L);check(!sender.sendXml("t","<appmsg/>"));
 var failure=new IllegalStateException("native");k0.failure=failure;before=k0.sends;
 try{sender.sendXml("t","<appmsg/>");throw new AssertionError();}catch(IllegalStateException e){check(e==failure);}check(k0.sends==before+1);k0.failure=null;
 dx0.r.failure=failure;before=k0.sends;try{sender.sendXml("t","<appmsg/>");throw new AssertionError();}catch(IllegalStateException e){check(e==failure);}check(k0.sends==before);dx0.r.failure=null;
 try{new PaymentXmlSender(context,999,loader);throw new AssertionError();}catch(IllegalArgumentException e){check(true);}
 var payload=new PaymentMessagePayload(3180,loader);var p=new pc5.k4();p.e=new pc5.q16("from");p.f=new pc5.q16("to");p.h=new pc5.q16("body");
 check(payload.entryPoints().size()==2&&payload.unwrap(p)==p&&payload.unwrap(new com.tencent.mm.modelbase.p0(p))==p);
 check(payload.from(p).equals("from")&&payload.to(p).equals("to")&&payload.content(p).equals("body"));
 for(int status:new int[]{0,1,Integer.MAX_VALUE})for(int seconds:new int[]{0,1800000000,-1,Integer.MIN_VALUE}){p.m=status;p.o=seconds;check(payload.createTime(p)==Integer.toUnsignedLong(seconds));}
 check(payload.unwrap(null)==null&&payload.unwrap(new Object())==null&&payload.content(new Object())==null);
 p.h=null;check(payload.content(p)==null);try{new PaymentMessagePayload(999,loader);throw new AssertionError();}catch(IllegalArgumentException e){check(true);}
 com.nice.mm.runtime.host.HostEnvironment.main=true;try{sender.sendXml("t","<appmsg/>");throw new AssertionError();}catch(IllegalStateException e){check(true);}
 System.out.println("PASS XML/payload "+checks+" assertions, 20 cycles, all send args/source/identity/result, cancellation/once-only/worker, exact AddMsg fields/unsigned time; explicit host doubles");}}''',
}
for version in (3180, 3220):
    with tempfile.TemporaryDirectory(prefix='nice-senders-') as temporary:
        work = Path(temporary)
        sources = []
        for name, text in fixtures.items():
            if version == 3220:
                for old, new in [('3180', '3220'), ('dx0', 'xx0'), ('pc5', 'gd5'), ('q16', 'q26'),
                                 ('p35', 'e55'), ('tn3', 'gp3'), (' M(', ' O(')]:
                    name, text = name.replace(old, new), text.replace(old, new)
            path = work / name
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
            sources.append(path)
        sources += [ROOT / p for p in ('runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentXmlSender.java',
            'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentMessagePayload.java',
            'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
            'core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java')]
        subprocess.run(['javac', '--release', '17', '-d', str(work), *map(str, sources)], check=True)
        subprocess.run(['java', '-cp', str(work), 'SenderChecks'], check=True, timeout=30)
        print('PASS exact build', version, flush=True)
