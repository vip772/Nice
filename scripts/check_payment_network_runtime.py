"""Run real PaymentNetwork with explicit JVM host/context/Looper doubles; no native host invocation."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
fixtures={
'android/os/Looper.java':'''package android.os;
public final class Looper { private static final Looper MAIN=new Looper();
public static boolean main; public static Looper getMainLooper(){return MAIN;}
public static Looper myLooper(){return main?MAIN:null;} }''',
'com/nice/mm/core/feature/FeatureContext.java':'''package com.nice.mm.core.feature;
public final class FeatureContext { public boolean active=true; public boolean isActive(){return active;} }''',
'com/nice/mm/runtime/host/HostEnvironment.java':'''package com.nice.mm.runtime.host;
public final class HostEnvironment {public static void requireWorker(){
if(android.os.Looper.myLooper()==android.os.Looper.getMainLooper())throw new IllegalStateException();}}''',
'com/tencent/mm/modelbase/m1.java':'package com.tencent.mm.modelbase; public class m1 {}',
'com/tencent/mm/modelbase/r1.java':'''package com.tencent.mm.modelbase;
public class r1 { public int calls; public int delay=-1; public boolean accepted=true;
public RuntimeException failure; public Error error;
public boolean h(m1 request,int delay){calls++;this.delay=delay;
if(failure!=null)throw failure;if(error!=null)throw error;return accepted;} }''',
'gp0/j1.java':'''package gp0;
public final class j1 { public static com.tencent.mm.modelbase.r1 current;
public static Runnable onGet; public static int gets;
public static com.tencent.mm.modelbase.r1 e(){gets++;if(onGet!=null)onGet.run();return current;} }''',
'v51/r0.java':'''package v51;public class r0 extends com.tencent.mm.modelbase.m1 {public static Object[] last;public static int constructions;public static RuntimeException failure;public r0(String t,String c,int type,int flags,long value,String source){this(t,c,type,flags,(Object)value,source);}public r0(String t,String c,int type,int flags,Object value,String source){constructions++;if(failure!=null)throw failure;last=new Object[]{t,c,type,flags,value,source};}}''',
# Compile actual HostReflection rather than duplicating invocation exception handling.
'com/nice/mm/core/lifecycle/BudgetCache.java':'''package com.nice.mm.core.lifecycle;
public class BudgetCache<K,V>{public V get(K k){return null;}public void put(K k,V v,long size){}}''',
'NetworkChecks.java':'''import com.nice.mm.core.feature.FeatureContext;
import com.nice.mm.runtime.host.payment.PaymentNetwork;
import com.tencent.mm.modelbase.*;
public final class NetworkChecks {
static void check(boolean ok){if(!ok)throw new AssertionError();}
public static void main(String[] args)throws Exception {
var context=new FeatureContext();var loader=NetworkChecks.class.getClassLoader();
try{new PaymentNetwork(context,3179,loader);throw new AssertionError();}catch(IllegalArgumentException expected){}
var network=new PaymentNetwork(context,3180,loader);var request=new m1();
var first=new r1();gp0.j1.current=first;check(network.send(request));check(first.calls==1&&first.delay==0);
var second=new r1();gp0.j1.current=second;check(network.send(request));check(first.calls==1&&second.calls==1);
second.accepted=false;check(!network.send(request));check(second.calls==2);
var failure=new IllegalStateException();second.failure=failure;
try{network.send(request);throw new AssertionError();}catch(IllegalStateException expected){check(expected==failure);}
check(second.calls==3);second.failure=null;var error=new LinkageError();second.error=error;
try{network.send(request);throw new AssertionError();}catch(LinkageError expected){check(expected==error);}check(second.calls==4);second.error=null;
int gets=gp0.j1.gets;
try{network.send(new Object());throw new AssertionError();}catch(IllegalArgumentException expected){}check(gp0.j1.gets==gets);
context.active=false;check(!network.send(request));check(gp0.j1.gets==gets);
context.active=true;gp0.j1.current=null;check(!network.send(request));
gp0.j1.current=second;gp0.j1.onGet=()->context.active=false;
check(!network.send(request));check(second.calls==4);gp0.j1.onGet=null;context.active=true;
second.accepted=true;var texts=new com.nice.mm.runtime.host.payment.PaymentTextSender(context,3180,loader);
check(texts.sendText("talker","hello"));check(v51.r0.last[2].equals(1)&&v51.r0.last[3].equals(0));
check(texts.sendTextWithAtList("group@chatroom","hello",java.util.List.of("alice")));
check(v51.r0.last[3].equals(1)&&((java.util.Map<?,?>)v51.r0.last[4]).get("atuserlist").equals("<![CDATA[alice]]>"));
int constructions=v51.r0.constructions;context.active=false;check(!texts.sendText("t","x"));check(constructions==v51.r0.constructions);context.active=true;
v51.r0.failure=new IllegalStateException();try{texts.sendText("t","x");throw new AssertionError();}catch(IllegalStateException expected){check(expected==v51.r0.failure);}check(v51.r0.constructions==constructions+1);v51.r0.failure=null;
android.os.Looper.main=true;gets=gp0.j1.gets;
try{network.send(request);throw new AssertionError();}catch(IllegalStateException expected){}
check(gp0.j1.gets==gets);
try{new PaymentNetwork(context,3180,loader);throw new AssertionError();}catch(IllegalStateException expected){}
System.out.println("PASS: real PaymentNetwork account queue replacement, native rejection, single invocation on Exception/Error, closed/late-close/null queue, foreign request, worker/version guards; explicit JVM doubles, not host acceptance");
}}
'''}
# HostReflection's metadata cache is not exercised here; only its production invoke is.
fixtures['com/nice/mm/core/feature/FeatureContext.java']=fixtures['com/nice/mm/core/feature/FeatureContext.java'].replace('public boolean active=true;', 'public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return new com.nice.mm.core.lifecycle.BudgetCache<>();} public boolean active=true;')
for version in (3180, 3220):
 with tempfile.TemporaryDirectory(prefix='nice-payment-network-') as tmp:
  path=Path(tmp);sources=[]
  for name,text in fixtures.items():
   if version == 3220:
    for old,new in [('3180','3220'),('modelbase/m1','modelbase/n1'),('modelbase/r1','modelbase/s1'),
                    ('modelbase.m1','modelbase.n1'),('modelbase.r1','modelbase.s1'),
                    ('class m1','class n1'),('class r1','class s1'),('new m1','new n1'),('new r1','new s1'),
                    ('h(m1 ','h(n1 '),('gp0','zp0'),('v51','q61'),('r0','s0')]:
     name=name.replace(old,new);text=text.replace(old,new)
   p=path/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);sources.append(p)
  sources.extend(root/name for name in ('runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentNetwork.java','runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentTextSender.java','core/src/main/java/com/nice/mm/core/host/HostReflection.java','core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java'))
  subprocess.run(['javac','--release','17','-Xlint:all','-Werror','-d',tmp,*map(str,sources)],check=True)
  subprocess.run(['java','-cp',tmp,'NetworkChecks'],check=True)
  print('PASS native network/text version',version,flush=True)
