"""Execute real toast ownership against explicit JVM platform/queue substitutes."""
from pathlib import Path
import runpy
import subprocess
import tempfile
root = Path(__file__).resolve().parents[1]
# Reuse fixtures without rerunning independent sound regressions.
fixtures = runpy.run_path(str(root/'scripts/check_payment_sound.py'))['fixtures'].copy()
fixtures.pop('SoundChecks.java')
fixtures['android/widget/Toast.java'] = '''package android.widget; import android.content.Context;import android.os.Looper;public class Toast {
public static final int LENGTH_SHORT=0;public static Toast last;public static Runnable onShow;public static boolean failShow,failCancel;public boolean visible;
public static Toast makeText(Context c,String t,int d){if(!Looper.main.get())throw new AssertionError("toast thread");return last=new Toast();}
public void show(){visible=true;if(onShow!=null)onShow.run();if(failShow)throw new RuntimeException();}
public void cancel(){if(!Looper.main.get())throw new AssertionError("cancel thread");if(failCancel)throw new RuntimeException();visible=false;}}
'''
fixtures['ToastChecks.java'] = '''import android.widget.Toast;import android.os.Handler;import android.content.Context;import com.nice.mm.core.feature.FeatureContext;import com.nice.mm.runtime.host.payment.*;import com.nice.mm.core.lifecycle.ResourceBudget;import java.lang.reflect.*;import java.util.concurrent.*;
public class ToastChecks {
static ResourceBudget budget()throws Exception{Field f=PaymentToastResources.class.getDeclaredField("BUDGET");f.setAccessible(true);return(ResourceBudget)f.get(null);}
static void check(boolean b){if(!b)throw new AssertionError();}
static PaymentToastResources create()throws Exception{Toast.onShow=null;Toast.failShow=false;Toast.failCancel=false;Handler.reject=false;PaymentMainQueue.reject=false;PaymentMainQueue.rejectDelayed=false;return new PaymentToastResources(new FeatureContext(),new Context());}
public static void main(String[]args)throws Exception{
var receipts=new java.util.ArrayList<Boolean>();
var receiptOwner=create();check(receiptOwner.show("receipt",receipts::add));check(receipts.isEmpty());PaymentMainQueue.latest.drain();check(receipts.equals(java.util.List.of(true)));receiptOwner.close();Handler.drain();check(receipts.size()==1);
receiptOwner=create();receipts.clear();receiptOwner.show("cancel before show",receipts::add);receiptOwner.close();Handler.drain();check(receipts.equals(java.util.List.of(false)));
receiptOwner=create();receipts.clear();Toast.failShow=true;Toast.failCancel=true;receiptOwner.show("show fault",receipts::add);PaymentMainQueue.latest.drain();check(receipts.equals(java.util.List.of(false)));check(budget().used()==1);Toast.failCancel=false;receiptOwner.close();Handler.drain();check(budget().used()==0&&receipts.size()==1);
receiptOwner=create();receipts.clear();var allowed=new java.util.concurrent.atomic.AtomicBoolean(true);receiptOwner.show("suppressed",receipts::add,allowed::get);allowed.set(false);PaymentMainQueue.latest.drain();check(receipts.equals(java.util.List.of(false))&&budget().used()==0);receiptOwner.close();Handler.drain();
var t=create();check(!t.show("x".repeat(8193)));check(budget().used()==0);t.show("hello");PaymentMainQueue.latest.drain();check(Toast.last.visible);PaymentMainQueue.latest.delayed();check(!Toast.last.visible&&budget().used()==0);t.close();Handler.drain();
t=create();t.show("queued");t.close();Handler.drain();check(budget().used()==0);PaymentMainQueue.latest.drain();
t=create();var close=t;Toast.onShow=close::close;t.show("reentrant");PaymentMainQueue.latest.drain();Handler.drain();check(!Toast.last.visible&&budget().used()==0);
t=create();Toast.failShow=true;t.show("fault");PaymentMainQueue.latest.drain();check(!Toast.last.visible&&budget().used()==0);t.close();Handler.drain();
t=create();t.show("cancel fault");PaymentMainQueue.latest.drain();Toast.failCancel=true;t.close();Handler.drain();check(budget().used()==1);Toast.failCancel=false;t.close();Handler.drain();check(budget().used()==0);
t=create();t.show("reject cleanup");PaymentMainQueue.latest.drain();Handler.reject=true;t.close();check(budget().used()==1);Handler.reject=false;t.close();Handler.drain();check(budget().used()==0);
t=create();PaymentMainQueue.reject=true;check(!t.show("reject"));check(budget().used()==0);t.close();Handler.drain();
t=create();PaymentMainQueue.rejectDelayed=true;t.show("stop rejected");PaymentMainQueue.latest.drain();check(!Toast.last.visible&&budget().used()==0);t.close();Handler.drain();
t=create();for(int i=0;i<4;i++)t.show("capacity");var next=create();try{next.show("overflow");throw new AssertionError();}catch(RejectedExecutionException expected){}t.close();next.close();Handler.drain();check(budget().used()==0);
System.out.println("PASS: actual toast adapter main-thread display/cancel, oversized text, close queued/visible/reentrant, faults, queue rejection, retry cleanup and cross-generation capacity; platform and queue doubles, not Android");}}
'''
with tempfile.TemporaryDirectory(prefix='nice-payment-toast-') as temporary:
    path=Path(temporary);files=[]
    for name,content in fixtures.items():
        target=path/name;target.parent.mkdir(parents=True,exist_ok=True);target.write_text(content);files.append(str(target))
    files += [str(root/'core/src/main/java/com/nice/mm/core/lifecycle/DeferredCleanup.java'),str(root/'core/src/main/java/com/nice/mm/core/lifecycle/ResourceBudget.java'),str(root/'runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentToastResources.java')]
    subprocess.run(['javac','-d',str(path/'out'),*files],check=True)
    subprocess.run(['java','-cp',str(path/'out'),'ToastChecks'],check=True,timeout=20)
