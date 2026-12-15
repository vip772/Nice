"""Production dual-version transfer API + PaymentNetwork; explicit host/context/queue doubles."""
from pathlib import Path
import ast
import argparse
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--version', type=int, choices=(3180,3220), default=3180)
version=parser.parse_args().version
libs = Path('/tmp/pl-kotlin-libs')
json_jar = Path('/tmp/join-json-20240303.jar')
tree = ast.parse((root / 'scripts/check_payment_network_runtime.py').read_text())
fixtures = next(ast.literal_eval(node.value) for node in tree.body if isinstance(node, ast.Assign)
                and any(isinstance(target, ast.Name) and target.id == 'fixtures' for target in node.targets))
fixtures = {name: text for name, text in fixtures.items()
            if name.startswith(('android/', 'gp0/', 'com/tencent/', 'com/nice/mm/runtime/host/', 'com/nice/mm/core/lifecycle/'))}
fixtures['com/nice/mm/core/feature/FeatureContext.java'] = '''package com.nice.mm.core.feature;
import java.lang.reflect.*;import java.util.*;import java.util.concurrent.*;import java.util.function.*;
public class FeatureContext {
 public boolean active=true,reject;public final List<Throwable> errors=new ArrayList<>();
 public final List<AutoCloseable> owned=new ArrayList<>();public final Map<Executable,Consumer<FeatureInvocation>> callbacks=new HashMap<>();
 public boolean isActive(){return active;}public void own(AutoCloseable c){owned.add(c);}
 public void after(Executable target,Consumer<FeatureInvocation> callback){callbacks.put(target,callback);}
 public void report(Throwable failure){errors.add(failure);}
 public Future<?> submit(Runnable action){if(reject)throw new RejectedExecutionException();if(active)action.run();return CompletableFuture.completedFuture(null);}
 public <K,V> com.nice.mm.core.lifecycle.BudgetCache<K,V> cache(){return new com.nice.mm.core.lifecycle.BudgetCache<>();}
 public void fire(Executable target,Object receiver,Object...args){
  if(target.getDeclaringClass().isInstance(receiver))try{((Method)target).invoke(receiver,args);}catch(ReflectiveOperationException e){throw new AssertionError(e);}
  var callback=callbacks.get(target);if(callback!=null&&active)callback.accept(new FeatureInvocation(){
  public Object receiver(){return receiver;}public Object argument(int i){return args[i];}public int argumentCount(){return args.length;}
  public void argument(int i,Object v){args[i]=v;}public Object result(){return null;}public Object proceed(){throw new AssertionError();}public Object proceedWith(Object receiver,Object[] arguments){throw new AssertionError();}
 });}
}'''
fixtures['com/nice/mm/runtime/host/payment/PaymentMainQueue.kt'] = '''package com.nice.mm.runtime.host.payment
class PaymentMainQueue: AutoCloseable {
 val callbacks = linkedMapOf<String, () -> Unit>()
 var reject = false
 var lastDelay = 0L
 fun post(id: String, delay: Long, action: () -> Unit): Boolean { lastDelay = delay; if(reject)return false; callbacks[id] = action; return true }
 fun cancel(id: String) { callbacks.remove(id) }
 override fun close() { callbacks.clear() }
 companion object { lateinit var last: PaymentMainQueue; @JvmStatic fun open(feature: com.nice.mm.core.feature.FeatureContext) = PaymentMainQueue().also { last = it; feature.own(it) } }
}'''
fixtures['com/tencent/mm/plugin/remittance/model/a1.java'] = 'package com.tencent.mm.plugin.remittance.model;public class a1 {}'
fixtures['com/tencent/mm/plugin/remittance/model/h1.java'] = '''package com.tencent.mm.plugin.remittance.model;
public class h1 extends com.tencent.mm.modelbase.m1 {public static h1 last;public static Object[] arguments;
 public h1(int scene,String tx,String id,int time,String room,String attach){last=this;arguments=new Object[]{scene,tx,id,time,room,attach};}
 public static a1 I(org.json.JSONObject item){return new a1();}
 public void onGYNetEnd(int error,String message,org.json.JSONObject response){}
}'''
fixtures['com/tencent/mm/plugin/remittance/model/n0.java'] = '''package com.tencent.mm.plugin.remittance.model;
public class n0 extends com.tencent.mm.modelbase.m1 {public static Object[] arguments;public static int longCalls,shortCalls;public static boolean fail;
 public static n0 last; public String process;
 public com.tencent.mm.plugin.wallet_core.utils.x e;
 public String h="";
 public com.tencent.mm.plugin.remittance.model.m0 i;
 public boolean jump;
 public boolean isJumpRemind(){return jump;}
 public void onGYNetEnd(int error,String message,org.json.JSONObject response){
  if(error!=0||response==null)return;
  var window=response.optJSONObject("intercept_win");
  e=window==null?null:new com.tencent.mm.plugin.wallet_core.utils.x(window.optInt("win_type"));
  h=response.optString("half_page_info");
  i=response.has("open_minimch_guide")?new com.tencent.mm.plugin.remittance.model.m0():null;
 }

 public n0(String tx,String id,int fee,String op,String user,int time,String continuation,String room,int account,String bind,java.util.Map<String,String> subtitles,long subId,String display,String attach){
  last=this;longCalls++;if(fail)throw new IllegalStateException("constructor failure fixture");arguments=new Object[]{tx,id,fee,op,user,time,continuation,room,account,bind,subtitles,subId,display,attach};}
 public n0(String tx,String id,int fee,String op,String user,int time,String room,int account,String bind,java.util.Map<String,String> subtitles,long subId,String display,String attach){shortCalls++;}
 public void setProcessName(String name){process=name;}
}'''
fixtures['com/tencent/mm/plugin/wallet_core/utils/x.java'] = 'package com.tencent.mm.plugin.wallet_core.utils;public class x {public int d;public x(int kind){d=kind;}}'
fixtures['com/tencent/mm/plugin/remittance/model/m0.java'] = 'package com.tencent.mm.plugin.remittance.model;public class m0 {}'
fixtures['TransferApiChecks.kt'] = '''import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.payment.*
import com.tencent.mm.plugin.remittance.model.h1
import com.tencent.mm.plugin.remittance.model.n0
import org.json.JSONObject

fun main() {
 val context=FeatureContext()
 val loader=Thread.currentThread().contextClassLoader
 val network=PaymentNetwork(context,3180,loader)
 val host=com.tencent.mm.modelbase.r1()
 gp0.j1.current=host
 val api=WeChatTransferApi(context,3180,loader,network)
 val params=TransferOperationParams("tx","id",250,"payer",900,"room@chatroom",9,"binding",77,"continue","attach","display",mapOf("good" to "value","" to "ignored"))
 check(api.receive(params))
 check(n0.arguments.toList()==listOf("tx","id",250,"confirm","payer",900,"continue","room@chatroom",9,"binding",mapOf("good" to "value"),77L,"display","attach"))
 check(api.refund(params)&&n0.arguments[3]=="refuse")
 val count=n0.longCalls
 n0.fail=true
 check(!api.receive(params)&&n0.longCalls==count+1&&n0.shortCalls==0)
 n0.fail=false
 val sends=host.calls
 host.failure=IllegalStateException()
 check(!api.receive(params)&&host.calls==sends+1)
 host.failure=null
 check(!api.operate("invalid",params)&&host.calls==sends+1)
 val query=TransferQueryParams("tx","id",900,"room@chatroom","attach")
 val response=h1::class.java.getDeclaredMethod("onGYNetEnd",Int::class.javaPrimitiveType,String::class.java,JSONObject::class.java)
 var calls=0
 var result: WeChatTransferApi.QueryResult?=null
 check(api.query(query){calls++;result=it})
 check(h1.arguments.toList()==listOf(0,"tx","id",900,"room@chatroom","attach"))
 val request=h1.last
 val timeout=PaymentMainQueue.last.callbacks.values.single()
 context.fire(response,Any(),0,"ignored",JSONObject())
 check(calls==0)
 context.fire(response,request,0,"do not retain",JSONObject().put("ok",true))
 timeout()
 check(calls==1&&result!!.response!!.getBoolean("ok")&&PaymentMainQueue.last.callbacks.isEmpty())
 check(api.query(query,1){calls++;result=it})
 check(PaymentMainQueue.last.lastDelay==1000L)
 val expired=h1.last
 PaymentMainQueue.last.callbacks.values.single()()
 context.fire(response,expired,0,"",JSONObject())
 check(calls==2&&result==null)
 PaymentMainQueue.last.callbacks.clear()
 check(api.query(query){calls++;result=it})
 context.fire(response,h1.last,0,"",JSONObject().put("oversized","x".repeat(262144)))
 check(calls==3&&result==null&&PaymentMainQueue.last.callbacks.isEmpty())
 PaymentMainQueue.last.reject=true
 check(!api.query(query){error("rejected timer callback")})
 PaymentMainQueue.last.reject=false
 host.accepted=false
 check(!api.query(query){error("rejected network callback")})
 host.accepted=true
 val operationResponse=n0::class.java.getDeclaredMethod("onGYNetEnd",Int::class.javaPrimitiveType,String::class.java,JSONObject::class.java)
 var receipts=0
 var confirmed=false
 check(api.receive(params){receipts++;confirmed=it})
 check(receipts==0) // queue acceptance cannot be counted as a receipt
 val operation=n0.last
 val operationTimeout=PaymentMainQueue.last.callbacks.values.single()
 context.fire(operationResponse,Any(),0,"ignored",JSONObject())
 check(receipts==0)
 context.fire(operationResponse,operation,0,"ignored",JSONObject())
 operationTimeout()
 context.fire(operationResponse,operation,0,"duplicate",JSONObject())
 check(receipts==1&&confirmed&&PaymentMainQueue.last.callbacks.isEmpty())
 for(body in listOf(JSONObject().put("intercept_win",JSONObject().put("win_type",1)),JSONObject().put("half_page_info","continue"),JSONObject().put("open_minimch_guide",JSONObject()))) {
  check(api.receive(params){receipts++;confirmed=it})
  context.fire(operationResponse,n0.last,0,"",body)
  check(!confirmed)
 }
 check(api.receive(params){receipts++;confirmed=it})
 context.fire(operationResponse,n0.last,7,"",JSONObject())
 check(!confirmed)
 check(api.receive(params){receipts++;confirmed=it})
 val expiredOperation=n0.last
 PaymentMainQueue.last.callbacks.values.single()()
 context.fire(operationResponse,expiredOperation,0,"",JSONObject())
 check(!confirmed&&receipts==6)
 check(api.receive(params){receipts++;confirmed=it});n0.last.jump=true
 context.fire(operationResponse,n0.last,0,"",JSONObject());check(!confirmed)
 check(api.receive(params){receipts++;confirmed=it})
 context.fire(operationResponse,n0.last,0,"",JSONObject().put("intercept_win",JSONObject().put("win_type",0)).put("real_name_info",JSONObject().put("guide_flag","1")))
 check(confirmed&&receipts==8) // native ignores guide_flag and a disabled window
 PaymentMainQueue.last.callbacks.clear()
 repeat(32){check(api.receive(params){receipts++})}
 check(!api.receive(params){error("operation capacity")})
 val lateOperation=n0.last
 repeat(32){check(api.query(query){calls++})}
 check(!api.query(query){error("over capacity callback")})
 val late=PaymentMainQueue.last.callbacks.values.first()
 val last=h1.last
 api.close()
 late();context.fire(response,last,0,"",JSONObject());context.fire(operationResponse,lateOperation,0,"",JSONObject())
 check(receipts==8)
 check(calls==3&&PaymentMainQueue.last.callbacks.isEmpty()&&!api.canQuery()&&!api.receive(params))
 context.active=false
 println("PASS production transfer API/network: exact 3180 operation/query argument mapping, confirm/refuse, constructor failure once without overload retry, native send once, response identity/dedup, timeout, oversized-response fallback, timer/network rejection, 32-query bound and late-close isolation; explicit platform/host/context/queue doubles, not payment acceptance")
}
'''
with tempfile.TemporaryDirectory(prefix='nice-transfer-api-') as temporary:
    work = Path(temporary)
    paths = []
    for name, text in fixtures.items():
        if version == 3220:
            for old,new in [('3180','3220'),('modelbase/m1','modelbase/n1'),('modelbase/r1','modelbase/s1'),('modelbase.m1','modelbase.n1'),('modelbase.r1','modelbase.s1'),('class m1','class n1'),('class r1','class s1'),('h(m1 ','h(n1 '),('gp0','zp0'),('utils/x','utils/d0'),('utils.x','utils.d0'),('class x ','class d0 '),('public x(','public d0(')]:
                name=name.replace(old,new);text=text.replace(old,new)
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    java = [path for path in paths if path.suffix == '.java']
    java += [root / name for name in ['core/src/main/java/com/nice/mm/core/feature/FeatureInvocation.java',
                                      'core/src/main/java/com/nice/mm/core/host/HostReflection.java',
                                      'core/src/main/java/com/nice/mm/core/host/versions/HostVersions.java',
                                     'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentNetwork.java']]
    cp = ':'.join(map(str, [work, libs / 'kotlin-stdlib-2.4.0.jar', json_jar]))
    subprocess.run(['javac', '--release', '17', '-cp', cp, '-d', temporary, *map(str, java)], check=True)
    kotlin = [path for path in paths if path.suffix == '.kt']
    kotlin += [root / 'runtime/src/main/java/com/nice/mm/runtime/host/payment' / name
               for name in ['WeChatTransferApi.kt', 'TransferOperationParams.kt', 'TransferQueryParams.kt']]
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', temporary, *map(str, kotlin)], check=True)
    subprocess.run(['java', '-cp', cp, 'TransferApiChecksKt'], check=True, timeout=30)
