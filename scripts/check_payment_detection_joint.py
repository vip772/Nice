"""Production root + state + primary/DB detection joint behavior on explicit host doubles.
No installed-host, real network, settings persistence or Android acceptance claim.
"""
from pathlib import Path
import ast, subprocess, tempfile
root=Path(__file__).resolve().parents[1]
# Reuse the explicitly declared root component doubles, without running its test program.
module=ast.parse((root/'scripts/check_payment_root_lifecycle.py').read_text())
prefix=[]
for node in module.body:
 if isinstance(node,ast.With): break
 prefix.append(node)
namespace={'__file__':str(root/'scripts/check_payment_root_lifecycle.py'),'__name__':'joint_fixtures'}
exec(compile(ast.Module(body=prefix,type_ignores=[]),str(root/'scripts/check_payment_root_lifecycle.py'),'exec'),namespace)
fixtures=namespace['fixtures'];stdlib=namespace['stdlib'];compiler=namespace['compiler']
def literals(name):
 tree=ast.parse((root/'scripts'/name).read_text())
 return next(ast.literal_eval(n.value) for n in tree.body if isinstance(n,ast.Assign) and any(isinstance(t,ast.Name) and t.id=='fixtures' for t in n.targets))
payload=literals('check_payment_message_payload.py')
for name,content in payload.items():
 if name!='PayloadChecks.java':fixtures[name]=content
# Database fixture setup includes the three transaction implementations and canonical methods.
dbmodule=ast.parse((root/'scripts/check_payment_database_runtime.py').read_text());dbprefix=[]
for node in dbmodule.body:
 if isinstance(node,ast.With):break
 dbprefix.append(node)
dbnamespace={'__file__':str(root/'scripts/check_payment_database_runtime.py'),'__name__':'db_fixtures'}
exec(compile(ast.Module(body=dbprefix,type_ignores=[]),'db_fixtures','exec'),dbnamespace)
for name,content in dbnamespace['fixtures'].items():
 if name.startswith(('android/','com/tencent/')) or name.endswith('/PaymentResources.java'):fixtures[name]=content
for name in ['com/nice/mm/runtime/host/payment/PaymentMessagePayload.java','com/nice/mm/runtime/features/redpacket/detect/RedPacketMessageHook.java','com/nice/mm/runtime/features/redpacket/detect/RedPacketDatabaseHook.java']:
 fixtures.pop(name,None)
key='com/nice/mm/runtime/host/payment/PaymentResources.java'
fixtures[key]=fixtures[key].replace('public static Object[] arguments','public boolean post(String k,long d,Runnable r){if(closed)return false;r.run();return true;}public static Object[] arguments').replace('public void close(){closed=true;}','public void close(){closed=true;}')
key='com/nice/mm/runtime/host/payment/PaymentDirectory.java'
fixtures[key]=fixtures[key].replace('public void verifyAccount(){}','public void verifyAccount(){}public boolean observesCore(Object db){return true;}public boolean observes(Object db){return true;}public String databaseType(){return "com.tencent.wcdb.compat.SQLiteDatabase";}public void accountChanged(){}public java.util.List<String> groups(){return java.util.List.of();}public String groupForRow(String row){return "room@chatroom";}')
key='com/nice/mm/runtime/features/redpacket/core/RedPacketSettings.java'
fixtures[key]=fixtures[key].replace('KEY_LOG_ENABLE="log"','KEY_ENABLE="enabled",KEY_LOG_ENABLE="log"').replace('return d;}public int getInt','return k.equals(KEY_ENABLE)||d;}public int getInt').replace('public void requireHealthy(){}','public void requireHealthy(){}public void invalidateInstallation(){throw new AssertionError("unexpected invalidation");}')
# Route all subscriptions through the production shared registry, with a fake native installer.
key='com/nice/mm/runtime/host/payment/PaymentResources.java'
fixtures[key]="""package com.nice.mm.runtime.host.payment;import java.util.*;import java.lang.reflect.*;import java.util.function.*;import com.nice.mm.core.feature.*;public class PaymentResources {
 public static final Map<Executable,FeatureInterceptor> physical=new LinkedHashMap<>();
 public static final PaymentHookRegistry registry=new PaymentHookRegistry(physical::put,()->true,t->{throw new AssertionError(t);},32,128);
 final FeatureContext context;boolean closed;final List<AutoCloseable> subscriptions=new ArrayList<>();final List<Runnable> releases=new ArrayList<>();
 public PaymentResources(FeatureContext c,Object h){context=c;}public boolean isClosed(){return closed||!context.isActive();}
 public void register(Runnable r){releases.add(r);}public void report(Throwable t){throw new AssertionError(t);}public void reportStage(Throwable failure){throw new AssertionError();}
 public void before(Executable m,Consumer<FeatureInvocation> c)throws Exception{subscriptions.add(registry.subscribe(m,false,x->{if(!isClosed())c.accept(x);}));}
 public void after(Executable m,Consumer<FeatureInvocation> c)throws Exception{subscriptions.add(registry.subscribe(m,true,x->{if(!isClosed())c.accept(x);}));}
 public void failed(Executable m,Consumer<FeatureInvocation> c)throws Exception{subscriptions.add(registry.subscribeFailure(m,x->{if(!isClosed())c.accept(x);}));}
 public void close(){closed=true;for(var s:subscriptions)try{s.close();}catch(Exception e){throw new AssertionError(e);}subscriptions.clear();for(var r:releases)r.run();releases.clear();}
 public boolean post(String k,long d,Runnable r){if(isClosed())return false;r.run();return true;}
 public static Object[] arguments(FeatureInvocation c){Object[] a=new Object[c.argumentCount()];for(int i=0;i<a.length;i++)a[i]=c.argument(i);return a;}
}"""
fixtures.pop('RootChecks.java')
fixtures['JointChecks.java']='''import com.nice.mm.runtime.features.redpacket.core.*;import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.feature.*;import java.lang.reflect.*;import android.content.ContentValues;
public class JointChecks {
 static void check(boolean b){if(!b)throw new AssertionError();}
 static FeatureInvocation call(Object receiver,Object result,Object... args){return new FeatureInvocation(){public Object receiver(){return receiver;}public Object result(){return result;}public int argumentCount(){return args.length;}public Object argument(int i){return args[i];}public void argument(int i,Object v){}public Object proceed() throws Throwable {if(result instanceof Throwable failure)throw failure;if(result instanceof Runnable action){action.run();return null;}return result;}public Object proceedWith(Object r,Object[] a)throws Throwable{return proceed();}};}
 static void primary(String id)throws Exception{String xml=xml(id);var message=new pc5.k4();message.e=new pc5.q16("sender");message.f=new pc5.q16("room@chatroom");message.h=new pc5.q16(xml);for(var e:PaymentResources.physical.entrySet())if(e.getKey().getName().equals("c")){try{e.getValue().invoke(call(null,null,message));}catch(Throwable t){throw new AssertionError(t);}return;}throw new AssertionError();}
 static String xml(String id){return "<msg><appmsg><type>2001</type><wcpayinfo><nativeurl>wxpay://receive?sendid="+id+"</nativeurl></wcpayinfo></appmsg></msg>";}
 static void write(com.tencent.wcdb.compat.SQLiteDatabase db,String id)throws Exception{var values=new ContentValues();values.put("content",xml(id));values.put("talker","room@chatroom");values.put("sendTalker","sender");var method=db.getClass().getDeclaredMethod("insertWithOnConflict",String.class,String.class,ContentValues.class,int.class);try{PaymentResources.physical.get(method).invoke(call(db,1L,"message",null,values,0));}catch(Throwable t){throw new AssertionError(t);}}
 static void end(com.tencent.wcdb.compat.SQLiteDatabase db,boolean failed)throws Exception{var method=db.getClass().getDeclaredMethod("endTransaction");var hostFailure=new IllegalStateException();var call=call(db,failed?hostFailure:(Runnable)()->db.mTransactionStack.set(null));try{PaymentResources.physical.get(method).invoke(call);if(failed)throw new AssertionError();}catch(Throwable failure){check(failed&&failure==hostFailure);db.mTransactionStack.set(null);}}
 public static void main(String[] args)throws Exception{
  Probe.reset();var c=new FeatureContext();var r=new RedPacketHooker(c,new android.content.Context(),JointChecks.class.getClassLoader(),3180,null);r.hookAll();var db=new com.tencent.wcdb.compat.SQLiteDatabase();
  var tx=new com.tencent.wcdb.compat.SQLiteDatabase.Transaction();tx.markedSuccessful=true;db.mTransactionStack.set(tx);primary("both");check(Probe.receives==1);write(db,"both");check(Probe.receives==1);end(db,false);check(Probe.receives==1);primary("both");check(Probe.receives==1);
  tx=new com.tencent.wcdb.compat.SQLiteDatabase.Transaction();tx.markedSuccessful=true;db.mTransactionStack.set(tx);write(db,"fallback");check(Probe.receives==1);end(db,false);check(Probe.receives==2);
  tx=new com.tencent.wcdb.compat.SQLiteDatabase.Transaction();db.mTransactionStack.set(tx);write(db,"rollback");end(db,false);check(Probe.receives==2);
  tx=new com.tencent.wcdb.compat.SQLiteDatabase.Transaction();db.mTransactionStack.set(tx);primary("primary-before-rollback");write(db,"primary-before-rollback");end(db,false);check(Probe.receives==3);
  tx=new com.tencent.wcdb.compat.SQLiteDatabase.Transaction();tx.markedSuccessful=true;db.mTransactionStack.set(tx);write(db,"failed");end(db,true);check(Probe.receives==3);check(c.recoveryRequests==1&&!c.isActive());primary("after-failed-end");write(db,"after-failed-end");check(Probe.receives==3);
  r.destroy();primary("late");write(db,"late");check(Probe.receives==3);check(PaymentResources.registry.callbackCount()==0);c.abortInstallation();PaymentResources.registry.close();
  System.out.println("PASS: production registry/root/state/primary parser/DB buffer joint dedup, fallback commit only, DB rollback/failed end, primary immediate semantics and late close; network/settings/account/host are explicit doubles");
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-detection-joint-') as tmp:
 out=Path(tmp);sources=[]
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,(root/'core/src/main/java').rglob('*.java'))],check=True)
 for name,content in fixtures.items():
  p=out/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(content);sources.append(p)
 pre=[p for p in sources if p.name in ('FeatureContext.java','TextUtils.java','RedPacketEffectiveRule.java')]
 subprocess.run(['javac','--release','17','-cp',tmp,'-d',tmp,*map(str,pre)],check=True)
 subprocess.run(['java','-Xmx384m','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',tmp+':'+str(stdlib),'-d',tmp,str(root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core/RedPacketState.kt')],check=True)
 sources += [root/'runtime/src/main/java/com/nice/mm/runtime/host/payment'/n for n in ['PaymentMessagePayload.java','RedPacketParser.java','PaymentReflection.java','PaymentGroups.java','PaymentWhereIdentity.java','PaymentCommitBuffer.java','PaymentSqlTransactions.java','PaymentTransactionCapacity.java']]
 sources += [root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket'/n for n in ['core/RedPacketHooker.java','detect/RedPacketMessageHook.java','detect/RedPacketDatabaseHook.java']]
 # Replace the lifecycle fixture reflector with production reflection for both real detectors.
 sources=[p for p in sources if not(p.is_relative_to(out) and p.name=='PaymentReflection.java')]
 subprocess.run(['javac','--release','17','-cp',tmp+':'+str(stdlib),'-d',tmp,*map(str,sources)],check=True)
 subprocess.run(['java','-cp',tmp+':'+str(stdlib),'JointChecks'],check=True,timeout=20)
