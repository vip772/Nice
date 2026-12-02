"""Pure Java bounded commit ownership checks; no Android/device transaction claim."""
from pathlib import Path
import subprocess,tempfile
root=Path(__file__).resolve().parents[1]
source='''import com.nice.mm.runtime.host.payment.PaymentCommitBuffer;
public class Checks {
 static int delivered;
 public static void transactionEnd(){}
 static void check(boolean value){if(!value)throw new AssertionError();}
 public static void main(String[] args){
  Object db=new Object(),root=new Object(),child=new Object();
  var buffer=new PaymentCommitBuffer();
  buffer.add(db,root,()->delivered++);buffer.ending(db,child,root,true);buffer.ended(db);check(delivered==0);
  buffer.ending(db,root,root,true);buffer.ended(db);check(delivered==1);buffer.ended(db);check(delivered==1);
  root=new Object();buffer.add(db,root,()->delivered++);buffer.ending(db,root,root,false);buffer.ended(db);check(delivered==1);
  root=new Object();for(int i=0;i<256;i++)buffer.add(db,root,()->delivered++);
  try{buffer.add(db,root,()->{});throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
  buffer.ending(db,root,root,false);
  for(int i=0;i<16;i++)buffer.add(new Object(),new Object(),()->{});
  try{buffer.add(new Object(),new Object(),()->{});throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
  buffer.close();buffer.close();
  var first=new PaymentCommitBuffer();var second=new PaymentCommitBuffer();var third=new PaymentCommitBuffer();
  first.add(new Object(),new Object(),2L*1024*1024,()->{});second.add(new Object(),new Object(),2L*1024*1024,()->{});
  try{third.add(new Object(),new Object(),1,()->{});throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
  first.close();third.add(new Object(),new Object(),2L*1024*1024,()->{});second.close();third.close();buffer.ended(db);check(delivered==1);
  buffer.add(db,root,()->delivered++);buffer.ending(db,root,root,true);buffer.ended(db);check(delivered==1);
  var running=new PaymentCommitBuffer();var occupied=new PaymentCommitBuffer();var contender=new PaymentCommitBuffer();
  Object runningDb=new Object(),runningRoot=new Object();
  occupied.add(new Object(),new Object(),2L*1024*1024,()->{});
  running.add(runningDb,runningRoot,2L*1024*1024,()->{
    running.close();
    try{contender.add(new Object(),new Object(),1,()->{});throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
  });running.ending(runningDb,runningRoot,runningRoot,true);running.ended(runningDb);
  contender.add(new Object(),new Object(),2L*1024*1024,()->{});occupied.close();contender.close();
  var isolated=new PaymentCommitBuffer();Object isolatedDb=new Object(),isolatedRoot=new Object();
  isolated.add(isolatedDb,isolatedRoot,()->{throw new IllegalStateException();});
  isolated.add(isolatedDb,isolatedRoot,()->delivered++);
  isolated.ending(isolatedDb,isolatedRoot,isolatedRoot,true);
  try{isolated.ended(isolatedDb);throw new AssertionError();}catch(IllegalStateException expected){}
  check(delivered==2);
  isolated.add(isolatedDb,new Object(),2L*1024*1024,()->{});isolated.close();
  var listenerWrites=new PaymentCommitBuffer();Object listenerDb=new Object(),listenerRoot=new Object();
  listenerWrites.add(listenerDb,listenerRoot,()->delivered++);
  listenerWrites.ending(listenerDb,listenerRoot,listenerRoot,true);
  listenerWrites.add(listenerDb,listenerRoot,()->delivered++);
  listenerWrites.ended(listenerDb);check(delivered==4);listenerWrites.close();
  var eventA=new PaymentCommitBuffer();var eventB=new PaymentCommitBuffer();var eventC=new PaymentCommitBuffer();
  Object eventDbA=new Object(),eventRootA=new Object(),eventDbB=new Object(),eventRootB=new Object();
  for(int i=0;i<256;i++){eventA.add(eventDbA,eventRootA,0,()->{});eventB.add(eventDbB,eventRootB,0,()->{});}
  try{eventC.add(new Object(),new Object(),0,()->{});throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
  eventA.close();eventB.close();eventC.add(new Object(),new Object(),0,()->{});eventC.close();
  var txA=new PaymentCommitBuffer();var txB=new PaymentCommitBuffer();var txC=new PaymentCommitBuffer();
  for(int i=0;i<16;i++){txA.add(new Object(),new Object(),0,()->{});txB.add(new Object(),new Object(),0,()->{});}
  try{txC.add(new Object(),new Object(),0,()->{});throw new AssertionError();}catch(java.util.concurrent.RejectedExecutionException expected){}
  txA.close();txB.close();txC.add(new Object(),new Object(),0,()->{});txC.close();
  var failed=new PaymentCommitBuffer();Object failDb=new Object(),failRoot=new Object();
  failed.add(failDb,failRoot,2L*1024*1024,()->{throw new AssertionError("failed transaction delivered");});
  failed.ending(failDb,failRoot,failRoot,true);failed.failed(failDb);failed.failed(failDb);failed.ended(failDb);
  failed.add(failDb,new Object(),2L*1024*1024,()->{});failed.close();
  var threadOwned=new PaymentCommitBuffer();Object sharedDb=new Object(),ownedRoot=new Object();
  threadOwned.add(sharedDb,ownedRoot,()->delivered++);
  Thread foreignThread=new Thread(()->threadOwned.failed(sharedDb));foreignThread.start();
  try{foreignThread.join(2000);}catch(InterruptedException e){throw new AssertionError(e);}
  check(!foreignThread.isAlive());
  int beforeThread=delivered;threadOwned.ending(sharedDb,ownedRoot,ownedRoot,true);threadOwned.ended(sharedDb);
  check(delivered==beforeThread+1);threadOwned.close();

  var integrated=new PaymentCommitBuffer();Object integratedDb=new Object(),integratedRoot=new Object();
  java.util.Map<java.lang.reflect.Executable,com.nice.mm.core.feature.FeatureInterceptor> nativeHooks=new java.util.HashMap<>();
  var registry=new com.nice.mm.core.feature.PaymentHookRegistry(nativeHooks::put,()->true,ignored->{},1,3);
  try {
   var target=Checks.class.getMethod("transactionEnd");
   registry.subscribe(target,false,call->integrated.ending(call.receiver(),integratedRoot,integratedRoot,true));
   registry.subscribe(target,true,call->integrated.ended(call.receiver()));
   registry.subscribeFailure(target,call->integrated.failed(call.receiver()));
   var hostFailure=new IllegalStateException("host end failure");
   integrated.add(integratedDb,integratedRoot,2L*1024*1024,()->{throw new AssertionError();});
   var invocation=new com.nice.mm.core.feature.FeatureInvocation(){
    public Object receiver(){return integratedDb;}public int argumentCount(){return 0;}
    public Object argument(int i){throw new AssertionError();}public void argument(int i,Object value){throw new AssertionError();}
    public Object proceed(){throw hostFailure;}public Object proceedWith(Object receiver,Object[] args){return proceed();}
   };
   try{nativeHooks.get(target).invoke(invocation);throw new AssertionError();}
   catch(Throwable failure){check(failure==hostFailure);}
   integrated.ended(integratedDb);
   integrated.add(integratedDb,new Object(),2L*1024*1024,()->{});
   check(nativeHooks.size()==1&&registry.callbackCount()==3);
  }catch(Exception failure){throw new AssertionError(failure);}
  finally{integrated.close();registry.close();}
  System.out.println("PASS: nested deferral, commit exactly once, rollback, 256 event/16 transaction rejection, 2MiB local/4MiB cross-generation byte rejection and release, close releases and late work rejection");
 }
}'''
with tempfile.TemporaryDirectory(prefix='nice-commit-') as tmp:
 p=Path(tmp)/'Checks.java';p.write_text(source)
 subprocess.run(['javac','--release','17','-d',tmp,*map(str,(root/'core/src/main/java').rglob('*.java')),str(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentCommitBuffer.java'),str(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentTransactionCapacity.java'),str(p)],check=True)
 subprocess.run(['java','-cp',tmp,'Checks'],check=True,timeout=20)
