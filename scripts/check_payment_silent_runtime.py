"""Exercise production SilentHandler + State + native scene/network adapters on JVM.
Only Android scheduling, feature executor/hooks/settings and host classes are doubles;
this is business regression, not installed WeChat acceptance or an APK build.
"""
from pathlib import Path
import argparse, ast, subprocess, tempfile
root = Path(__file__).resolve().parents[1]
p = argparse.ArgumentParser(description=__doc__)
p.add_argument('--kotlin-libs', type=Path, required=True)
p.add_argument('--version', type=int, choices=(3180,3220), default=3180)
a = p.parse_args()
network = ast.parse((root/'scripts/check_payment_network_runtime.py').read_text())
fixtures = next(ast.literal_eval(n.value) for n in network.body if isinstance(n, ast.Assign) and any(isinstance(t, ast.Name) and t.id == 'fixtures' for t in n.targets))
for name in ['NetworkChecks.java']:
    fixtures.pop(name)
fixtures['android/text/TextUtils.java'] = 'package android.text; public class TextUtils {public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}}'
fixtures['com/nice/mm/core/feature/FeatureContext.java'] = '''package com.nice.mm.core.feature;
public class FeatureContext {
 public boolean active=true,reject; public final java.util.concurrent.ConcurrentLinkedQueue<Runnable> work=new java.util.concurrent.ConcurrentLinkedQueue<>();
 public boolean isActive(){return active;} public void own(AutoCloseable c){}
 public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return new com.nice.mm.core.lifecycle.BudgetCache<>();}
 public void submit(Runnable r){if(reject)throw new java.util.concurrent.RejectedExecutionException();work.add(r);}
 public void drain(){int guard=100;while(!work.isEmpty()){if(--guard==0)throw new AssertionError();work.remove().run();}}
}'''
fixtures['com/nice/mm/runtime/features/redpacket/core/RedPacketSettings.java'] = '''package com.nice.mm.runtime.features.redpacket.core;
public class RedPacketSettings {public boolean enabled=true,silent=true,skip;
 public Object getPaymentHooks(){return null;} public boolean isEnabled(){return enabled;}
 public boolean isSilentGrabEnabled(){return silent;}public boolean shouldSkipPrivateChat(String s){return skip;}}'''
fixtures['com/nice/mm/runtime/host/payment/PaymentResources.java'] = '''package com.nice.mm.runtime.host.payment;
import com.nice.mm.core.feature.*;import java.lang.reflect.*;import java.util.*;import java.util.function.*;
public class PaymentResources {public static PaymentResources last;public boolean closed,reject;
 final FeatureContext c;public final Map<Executable,Consumer<FeatureInvocation>> hooks=new HashMap<>();
 public final Map<String,Runnable> tasks=new LinkedHashMap<>(); public final Map<String,Long> delays=new HashMap<>();
 public PaymentResources(FeatureContext c,Object h){this.c=c;last=this;}public boolean isClosed(){return closed||!c.isActive();}
 public void close(){closed=true;tasks.clear();hooks.clear();} public void reportStage(Throwable failure){}
 public void before(Executable m,Consumer<FeatureInvocation> f){hooks.put(m,f);}
 public boolean post(String k,long d,Runnable f){if(reject||isClosed())return false;tasks.put(k,f);delays.put(k,d);return true;}
 public void cancel(String k){tasks.remove(k);delays.remove(k);}public void fire(String prefix){String k=tasks.keySet().stream().filter(x->x.startsWith(prefix)).findFirst().orElseThrow();tasks.remove(k).run();c.drain();}
 public void callback(Object r,org.json.JSONObject j,int error){var f=hooks.entrySet().stream().filter(e->e.getKey().getDeclaringClass()==r.getClass()).findFirst().orElseThrow().getValue();
 f.accept(new FeatureInvocation(){public Object receiver(){return r;}public Object argument(int i){return i==0?error:i==2?j:"";}public int argumentCount(){return 3;}public void argument(int i,Object o){}public Object proceed(){return null;}public Object proceedWith(Object r,Object[] a){return null;}});}
}'''
fixtures['org/json/JSONObject.java'] = '''package org.json;public class JSONObject {final java.util.Map<String,Object> data=new java.util.HashMap<>();public JSONObject put(String k,Object v){data.put(k,v);return this;}public String getString(String k){Object v=data.get(k);if(v==null)throw new IllegalArgumentException();return v.toString();}public int optInt(String k,int d){try{return Integer.parseInt(getString(k));}catch(Exception e){return d;}}}'''
fixtures['com/tencent/mm/modelbase/r1.java'] = '''package com.tencent.mm.modelbase;public class r1 {public final java.util.List<m1> sent=new java.util.ArrayList<>();public boolean accepted=true;public boolean fail;public Runnable onSend;
 public boolean h(m1 r,int d){sent.add(r);if(onSend!=null)onSend.run();if(fail)throw new IllegalStateException();return accepted;}}'''
scene_tree = ast.parse((root/'scripts/check_payment_scene_types.py').read_text())
expected = next(ast.literal_eval(n.value) for n in scene_tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='expected' for t in n.targets))
for name, (_, parameters) in expected.items():
    fields = ','.join(x.split()[-1] for x in parameters.split(','))
    fixtures['com/tencent/mm/plugin/luckymoney/model/'+name+'.java'] = ('package com.tencent.mm.plugin.luckymoney.model;public class '+name+' extends com.tencent.mm.modelbase.m1 {public Object[] args;public '+name+'('+parameters+'){args=new Object[]{'+fields+'};}public void onGYNetEnd(int a,String b,org.json.JSONObject c){}}')
fixtures['SilentChecks.java'] = '''import com.nice.mm.core.feature.*;import com.nice.mm.runtime.host.payment.*;import com.nice.mm.runtime.features.redpacket.core.*;import com.nice.mm.runtime.features.redpacket.grab.*;import org.json.*;
public class SilentChecks {
 static void ok(boolean b){if(!b)throw new AssertionError();}
 static class Run {FeatureContext c=new FeatureContext();RedPacketSettings settings=new RedPacketSettings();RedPacketState state=new RedPacketState(c);com.tencent.mm.modelbase.r1 queue=new com.tencent.mm.modelbase.r1();RedPacketSilentHandler h;PaymentResources r;int stats,notices,failures;String amount;
 Run()throws Exception {gp0.j1.current=queue;h=new RedPacketSilentHandler(c,new PaymentSceneTypes(3180,getClass().getClassLoader()),settings,state,new PaymentNetwork(c,3180,getClass().getClassLoader()),u->stats++,(v,t,u)->{notices++;amount=v;},(t,u,id,s)->failures++);r=PaymentResources.last;h.hookReceiveCallback();h.hookOpenCallback();}
 void start(String id,boolean union){h.tryReceive(union?"<sceneid>1005</sceneid>":"", "g@chatroom","wx?sendid="+id+"&msgtype=1&channelid=1"+(union?"&sceneid=1005":""));c.drain();}
 Object last(){return queue.sent.get(queue.sent.size()-1);}
 void received(Object req,String id){r.callback(req,new JSONObject().put("sendId",id).put("timingIdentifier","token"),0);c.drain();}
 void opened(Object req,String id,int error,int fen){r.callback(req,new JSONObject().put("sendId",id).put("amount",fen).put("receiveStatus",2),error);}
 void close(){h.destroy();state.close();}
 }
 public static void main(String[] args)throws Exception {
 for(boolean union:new boolean[]{false,true}){Run x=new Run();x.settings.silent=false;String url="wx?sendid=override&msgtype=1&channelid=1"+(union?"&sceneid=1005":"");x.state.ruleMap.put(url,new RedPacketEffectiveRule(true,1));x.start("override",union);ok(x.queue.sent.size()==1);x.received(x.last(),"override");ok(x.queue.sent.size()==2);x.opened(x.last(),"override",0,99);ok(x.stats==1&&x.notices==1);x.close();}
 {Run x=new Run();x.state.ruleMap.put("wx?sendid=ui&msgtype=1&channelid=1",new RedPacketEffectiveRule(true,0));x.start("ui",false);ok(x.queue.sent.isEmpty());x.close();}
 {Run x=new Run();x.state.ruleMap.put("wx?sendid=off&msgtype=1&channelid=1",new RedPacketEffectiveRule(false,1));x.start("off",false);ok(x.queue.sent.isEmpty());x.close();}
 for(boolean union:new boolean[]{false,true}){Run x=new Run();x.start("a",union);Object receive=x.last();ok(receive.getClass().getSimpleName().equals(union?"o6":"n6"));
 Object[] receiveArgs=(Object[])receive.getClass().getField("args").get(receive);ok(receiveArgs[2].equals("a")&&receiveArgs[4].equals(1));
 x.start("a",union);ok(x.queue.sent.size()==1);x.c.reject=true;x.h.tryReceive("","g@chatroom","wx?sendid=a");ok(x.state.silentReceivingSet.contains("a"));x.c.reject=false;
 x.received(receive,"wrong");ok(x.queue.sent.size()==1);x.received(receive,"a");Object open=x.last();ok(open.getClass().getSimpleName().equals(union?"i6":"h6"));
 Object[] openArgs=(Object[])open.getClass().getField("args").get(open);ok(openArgs[2].equals("a")&&openArgs[8].equals("token"));
 x.received(receive,"a");ok(x.queue.sent.size()==2);x.opened(open,"wrong",0,123);ok(x.stats==0);x.opened(open,"a",0,123);x.opened(open,"a",0,123);ok(x.stats==1&&x.notices==1&&"1.23".equals(x.amount));ok(x.state.silentRedPacketMap.isEmpty()&&x.r.tasks.isEmpty());x.close();}
 for(boolean throwing:new boolean[]{false,true}){Run x=new Run();x.queue.accepted=false;x.queue.fail=throwing;x.start("reject",false);ok(x.r.delays.values().contains(900L));x.r.fire("redpacket_receive_retry");ok(x.r.delays.values().contains(1800L));x.r.fire("redpacket_receive_retry");ok(x.queue.sent.size()==3&&x.failures==1&&x.state.silentRedPacketMap.isEmpty());x.close();}
 {Run x=new Run();x.start("timeout",false);Object old=x.last();ok(x.r.delays.values().contains(4500L));x.r.fire("redpacket_receive_timeout");x.received(old,"timeout");ok(x.queue.sent.size()==1);x.r.fire("redpacket_receive_retry");x.r.fire("redpacket_receive_timeout");x.r.fire("redpacket_receive_retry");x.r.fire("redpacket_receive_timeout");ok(x.queue.sent.size()==3&&x.failures==1);x.close();}
 for(boolean throwing:new boolean[]{false,true}){Run x=new Run();x.start("open",false);x.queue.accepted=false;x.queue.fail=throwing;x.received(x.last(),"open");Object open=x.last();ok(x.r.delays.values().contains(1200L));x.r.fire("redpacket_open_retry");ok(x.last()==open&&x.queue.sent.size()==3&&x.failures==1);x.close();}
 {Run x=new Run();x.start("openTimeout",false);x.received(x.last(),"openTimeout");Object open=x.last();x.r.fire("redpacket_open_timeout");x.r.fire("redpacket_open_retry");ok(x.last()==open);x.r.fire("redpacket_open_timeout");ok(x.failures==1&&x.state.silentRedPacketMap.isEmpty());x.opened(open,"openTimeout",0,100);ok(x.stats==0);x.close();}
 for(int error:new int[]{0,1}){Run x=new Run();x.start("bad",false);x.received(x.last(),"bad");x.opened(x.last(),"bad",error,error==0?0:100);ok(x.stats==0&&x.notices==0&&x.failures==1);x.close();}
 {Run x=new Run();x.start("busy",false);x.c.reject=true;x.received(x.last(),"busy");ok(x.failures==1&&x.state.silentRedPacketMap.isEmpty());x.close();}
 {Run x=new Run();x.r.reject=true;x.start("timer",false);ok(x.state.silentRedPacketMap.isEmpty()&&x.failures==1);x.close();}
 {Run x=new Run();x.start("close",false);Object request=x.last();var callback=x.r.hooks.entrySet().stream().filter(e->e.getKey().getDeclaringClass()==request.getClass()).findFirst().orElseThrow().getValue();x.h.destroy();callback.accept(new FeatureInvocation(){public Object receiver(){return request;}public Object argument(int i){return i==2?new JSONObject().put("sendId","close").put("timingIdentifier","old"):0;}public int argumentCount(){return 3;}public void argument(int i,Object v){}public Object proceed(){return null;}public Object proceedWith(Object r,Object[] a){return null;}});ok(x.state.silentRedPacketMap.isEmpty()&&x.r.tasks.isEmpty());x.c.drain();x.h.tryReceive("","g@chatroom","wx?sendid=close");x.c.drain();ok(x.queue.sent.size()==1);x.state.close();Run next=new Run();next.start("close",false);ok(next.queue.sent.size()==1);next.close();}
 {Run x=new Run();x.start("disabled",false);x.settings.silent=false;x.r.fire("redpacket_receive_timeout");ok(x.queue.sent.size()==1&&x.state.silentRedPacketMap.isEmpty());x.close();}
 {Run x=new Run();x.start("duplicate",false);x.settings.skip=true;x.start("duplicate",false);ok(x.state.silentReceivingSet.contains("duplicate"));x.close();}
 {Run x=new Run();x.h.tryReceive("","g@chatroom","wx?sendid=queued");x.h.destroy();x.c.drain();ok(x.queue.sent.isEmpty()&&x.state.silentRedPacketMap.isEmpty());x.state.close();}
 {Run x=new Run();x.start("late",false);Object stale=x.last();x.r.fire("redpacket_receive_timeout");x.r.fire("redpacket_receive_retry");x.received(stale,"late");ok(x.queue.sent.size()==2);x.received(x.last(),"late");ok(x.queue.sent.size()==3);x.close();}
 {Run x=new Run();x.start("concurrent",false);Object request=x.last();Thread a=new Thread(()->x.h.tryReceive("","g@chatroom","wx?sendid=concurrent"));Thread b=new Thread(()->x.h.tryReceive("","g@chatroom","wx?sendid=concurrent"));a.start();b.start();a.join();b.join();x.c.drain();ok(x.queue.sent.size()==1);x.received(request,"concurrent");Object open=x.last();Thread first=new Thread(()->x.opened(open,"concurrent",0,100));Thread second=new Thread(()->x.opened(open,"concurrent",0,100));first.start();second.start();first.join();second.join();ok(x.stats==1&&x.notices==1);x.close();}
 {Run x=new Run();x.start("failedTwice",false);x.received(x.last(),"failedTwice");Object open=x.last();Thread first=new Thread(()->x.opened(open,"failedTwice",0,0));Thread second=new Thread(()->x.opened(open,"failedTwice",0,0));first.start();second.start();first.join();second.join();ok(x.stats==0&&x.failures==1);x.close();}
 System.out.println("PASS: production silent business ordinary/Union parameters, duplicate and foreign identity, receive 3/open 2 finite attempts, send rejection/exception, 4500ms timeouts, late callbacks, amount/count/failure, worker/timer rejection, close/reopen and setting disable; explicit host/executor/hook doubles, no device acceptance");
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-silent-') as tmp:
    out=Path(tmp); sources=[]
    for name,text in fixtures.items():
        if a.version == 3220:
            for old,new in [('3180','3220'),('modelbase/m1','modelbase/n1'),('modelbase/r1','modelbase/s1'),('modelbase.m1','modelbase.n1'),('modelbase.r1','modelbase.s1'),('class m1','class n1'),('class r1','class s1'),('new m1','new n1'),('new r1','new s1'),('h(m1 ','h(n1 '),('List<m1>','List<n1>'),('gp0','zp0'),('v51','q61'),('r0','s0')]:
                name=name.replace(old,new);text=text.replace(old,new)
        f=out/name;f.parent.mkdir(parents=True,exist_ok=True);f.write_text(text);sources.append(f)
    check=sources.pop(sources.index(out/'SilentChecks.java'))
    production=['core/src/main/java/com/nice/mm/core/feature/FeatureInvocation.java','core/src/main/java/com/nice/mm/core/feature/PaymentRequestInfo.java','core/src/main/java/com/nice/mm/core/lifecycle/BoundedStateMap.java','core/src/main/java/com/nice/mm/core/lifecycle/StateCapacity.java','core/src/main/java/com/nice/mm/core/host/HostReflection.java']
    adapters=root/'runtime/src/main/java/com/nice/mm/runtime/host/payment'
    sources += [root/s for s in production]
    sources += [root/'core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java']
    sources += [adapters/s for s in ['PaymentSceneTypes.java','PaymentNetwork.java','PaymentReflection.java','RedPacketReflector.java','RedPacketParser.java']]
    subprocess.run(['javac','--release','17','-d',tmp,*map(str,sources)],check=True)
    rule=out/'RedPacketEffectiveRule.kt';rule.write_text('package com.nice.mm.runtime.features.redpacket.core\nclass RedPacketEffectiveRule(val enabled: Boolean = true, val grabMode: Int = 1) { fun retainedBytes(): Long = 512L }')
    stdlib=a.kotlin_libs/'kotlin-stdlib-2.4.0.jar'
    subprocess.run(['java','-Xmx384m','-cp',':'.join(map(str,a.kotlin_libs.glob('*.jar'))),'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',tmp+':'+str(stdlib),'-d',tmp,str(rule),str(root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core/RedPacketState.kt')],check=True)
    subprocess.run(['javac','--release','17','-cp',tmp+':'+str(stdlib),'-d',tmp,str(root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/grab/RedPacketSilentHandler.java'),str(check)],check=True)
    subprocess.run(['java','-cp',tmp+':'+str(stdlib),'SilentChecks'],check=True)
