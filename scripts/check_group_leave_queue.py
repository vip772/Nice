"""Actual PaymentMainQueue/KeyedCallbacks partition boundaries with explicit Handler/context doubles."""
from pathlib import Path
import subprocess
import tempfile
ROOT=Path(__file__).resolve().parents[1]
FIXTURES={
'android/os/Looper.java': 'package android.os; public final class Looper {private static final Looper MAIN=new Looper();public static Looper getMainLooper(){return MAIN;}}',
'android/os/Handler.java': '''package android.os; public final class Handler {
 public static final java.util.List<Runnable> jobs=new java.util.ArrayList<>(); public Handler(Looper l){}
 public boolean postDelayed(Runnable r,long d){jobs.add(r);return true;} public void removeCallbacks(Runnable r){jobs.remove(r);}
}''',
'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature; public final class FeatureContext {
 public boolean active=true; public final java.util.List<AutoCloseable> owned=new java.util.ArrayList<>();public final java.util.List<Throwable> errors=new java.util.ArrayList<>(); private final String id;
 public FeatureContext(String id){this.id=id;}public String id(){return id;}public boolean isActive(){return active;}
 public void own(AutoCloseable c){owned.add(c);}public void report(Throwable t){errors.add(t);}
}''',
'QueueChecks.java': '''import com.nice.mm.runtime.host.payment.PaymentMainQueue;import com.nice.mm.core.feature.FeatureContext;import android.os.Handler;
public final class QueueChecks {
 static int checks; static void check(boolean b,String m){checks++;if(!b)throw new AssertionError(m);}
 public static void main(String[]args)throws Exception{
  for(boolean reverse:new boolean[]{false,true})for(int round=0;round<24;round++){
   PaymentMainQueue group,pay;
   if(reverse){pay=PaymentMainQueue.open(new FeatureContext("auto_redpacket"));group=PaymentMainQueue.open(new FeatureContext("group_leave_monitor"));}
   else{group=PaymentMainQueue.open(new FeatureContext("group_leave_monitor"));pay=PaymentMainQueue.open(new FeatureContext("auto_redpacket"));}
   for(int i=0;i<65;i++)check(group.post("g"+i,1,()->{}),"monitor exact65");
   check(!group.post("overflow",1,()->{}),"monitor66 refused whole");
   for(int i=0;i<128;i++)check(pay.post("p"+i,1,()->{}),"legacy owner retains128");
   check(!pay.post("overflow",1,()->{}),"legacy129 refused");
   if(reverse){pay.close();check(group.pendingCount()==65,"legacy close leaves monitor");group.close();}
   else{group.close();check(pay.pendingCount()==128,"monitor close leaves legacy");pay.close();}
   check(Handler.jobs.isEmpty(),"all callbacks removed");group.close();pay.close();
  }
  var old=PaymentMainQueue.open(new FeatureContext("group_leave_monitor"));
  var newer=PaymentMainQueue.open(new FeatureContext("group_leave_monitor"));
  final boolean[] inside={false};
  check(old.post("running",0,()->{old.close();for(int i=0;i<64;i++)check(newer.post("n"+i,1,()->{}),"old executing permits64");check(!newer.post("blocked",1,()->{}),"old executing still charged");inside[0]=true;}),"old queued");
  Runnable callback=Handler.jobs.remove(0);callback.run();check(inside[0],"real callback entered");
  check(newer.post("after-exit",1,()->{}),"actual exit releases old permit");check(!newer.post("66",1,()->{}),"aggregate new generation bounded");newer.close();
  var c=new FeatureContext("auto_transfer");var transfer=PaymentMainQueue.open(c);int[] calls={0};check(transfer.post("late",0,()->calls[0]++),"late callback queued");Runnable late=Handler.jobs.remove(0);c.active=false;late.run();check(calls[0]==0,"inactive callback suppressed");transfer.close();
  check(Handler.jobs.isEmpty(),"no retained jobs");System.out.println("PASS "+checks+" actual main-queue checks: monitor65/66, legacy128/129, 48 bidirectional generations/independent close, aggregate old running callback charge until actual exit and late guard; explicit Handler/context doubles");
 }
}'''
}
with tempfile.TemporaryDirectory(prefix='nice-monitor-queue-') as tmp:
    files=[]
    for name,text in FIXTURES.items():
        p=Path(tmp)/name;p.parent.mkdir(parents=True,exist_ok=True);p.write_text(text);files.append(str(p))
    sources=[ROOT/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentMainQueue.java',
             *[ROOT/'core/src/main/java/com/nice/mm/core/lifecycle'/name for name in ['ResourceBudget.java','KeyedCallbacks.java']]]
    subprocess.run(['javac','--release','17','-Xlint:all','-Werror','-d',tmp,*files,*map(str,sources)],check=True)
    subprocess.run(['java','-cp',tmp,'QueueChecks'],check=True)