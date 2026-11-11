"""Execute production Kotlin Stats/State and recovery, explicit context/platform/config doubles."""
from pathlib import Path
import subprocess
import tempfile
import argparse
root=Path(__file__).resolve().parents[1]
parser=argparse.ArgumentParser(description=__doc__)
parser.add_argument('--kotlin-libs',required=True,type=Path)
args=parser.parse_args()
compiler=':'.join(map(str,args.kotlin_libs.glob('*.jar')))
stdlib=args.kotlin_libs/'kotlin-stdlib-2.4.0.jar'
fixtures={
'TextUtils.java': 'package android.text; public class TextUtils {public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}}',
'Looper.java': 'package android.os; public class Looper {private static final Looper MAIN=new Looper();public static boolean main;public static Looper myLooper(){return main?MAIN:null;}public static Looper getMainLooper(){return MAIN;}}',
'FeatureContext.java': '''package com.nice.mm.core.feature;
import java.util.*;import java.util.concurrent.*;
public class FeatureContext {public boolean active=true,reject;public final Queue<Runnable> tasks=new ArrayDeque<>();private final List<AutoCloseable> owned=new ArrayList<>();
public boolean isActive(){return active;}public void own(AutoCloseable c){owned.add(c);}public void report(Throwable t){}
public Future<?> submit(Runnable r){if(reject||!active)throw new RejectedExecutionException();tasks.add(r);return CompletableFuture.completedFuture(null);}
public void drain(){while(!tasks.isEmpty())tasks.remove().run();}public void close()throws Exception{active=false;for(AutoCloseable c:owned)c.close();tasks.clear();}}
''',
'PaymentMainQueue.java': '''package com.nice.mm.runtime.host.payment;
import com.nice.mm.core.feature.FeatureContext;import java.util.*;
public class PaymentMainQueue implements AutoCloseable {public static final Queue<Runnable> pending=new ArrayDeque<>();public static PaymentMainQueue open(FeatureContext c){PaymentMainQueue q=new PaymentMainQueue();c.own(q);return q;}
public boolean post(String k,long d,Runnable r){pending.add(r);return true;}public void close(){pending.clear();}}
''',
'Rule.kt': 'package com.nice.mm.runtime.features.redpacket.core\nclass RedPacketEffectiveRule { fun retainedBytes(): Long = 512L }',
'StatsChecks.kt': '''import com.nice.mm.core.feature.*
import com.nice.mm.runtime.features.redpacket.core.*
import com.nice.mm.runtime.host.payment.PaymentMainQueue
import java.util.function.*
class Configuration: PaymentConfiguration {
    var refuse=false;var lose=false;var counters=0;var amount=0
    val durable=mutableSetOf<String>();val amounts=mutableSetOf<String>()
    override fun snapshot()=PaymentSettingSnapshot(emptyMap<String,Any>(),emptySet<String>())
    override fun recordCounter(identity:String,success:Boolean,completion:Consumer<PaymentTransactions.Result>):Boolean {
        if(refuse)return false
        if(durable.add(identity)) counters++
        completion.accept(if(lose)PaymentTransactions.Result.FAILED else PaymentTransactions.Result.COMMITTED)
        return true
    }
    override fun recordAmount(url:String,fen:Int,completion:Consumer<PaymentTransactions.Result>):Boolean {
        if(refuse)return false
        if(amounts.add(PaymentStatistics.amountIdentity(url)))amount+=fen
        completion.accept(if(lose)PaymentTransactions.Result.FAILED else PaymentTransactions.Result.COMMITTED)
        return true
    }
    override fun hasAmount(url:String)=amounts.contains(PaymentStatistics.amountIdentity(url))
    override fun update(changes:Map<String,Any>)=error("generic update forbidden")
    override fun updateConfirmed(changes:Map<String,Any>,completion:Consumer<Boolean>)=error("generic update forbidden")
    override fun transact(derive:java.util.function.Function<PaymentSettingSnapshot,Map<String,Any>>,completion:Consumer<PaymentTransactions.Result>)=error("generic counter transaction forbidden")
}
fun main(){
    val context=FeatureContext();val config=Configuration();val state=RedPacketState(context);val stats=RedPacketStats(context,config,state)
    val url="wx?sendid=one";config.refuse=true
    check(stats.incrementSuccess(url));check(!stats.incrementSuccess("other?sendId=one"));check(config.counters==0)
    config.refuse=false
    PaymentMainQueue.pending.remove().run();check(config.counters==1)
    check(!stats.incrementSuccess(url));check(config.counters==1)
    config.lose=true;check(stats.incrementSuccess("wx?sendid=lost"));check(config.counters==2)
    config.lose=false
    var rounds=0;while(PaymentMainQueue.pending.isNotEmpty()&&rounds++<60)PaymentMainQueue.pending.remove().run()
    check(config.counters==2)
    context.reject=true;check(stats.incrementFailure("wx?sendid=failed","fallback"));check(config.counters==2)
    context.reject=false
    rounds=0;while(PaymentMainQueue.pending.isNotEmpty()&&rounds++<60){PaymentMainQueue.pending.remove().run();context.drain()}
    check(config.counters==3)
    stats.incrementFailure(url,"fallback");context.drain();check(config.counters==3)
    config.lose=true;stats.recordAmount("1.25",url);check(config.amount==125)
    config.lose=false;rounds=0;while(PaymentMainQueue.pending.isNotEmpty()&&rounds++<60)PaymentMainQueue.pending.remove().run()
    check(config.amount==125&&state.hasAmountRecorded(url))
    context.close();check(!stats.incrementSuccess("late"));check(PaymentMainQueue.pending.isEmpty())
    println("PASS: actual Kotlin Stats/State success dedup, refusal recovery, same-sendId URLs, lost counter/amount receipts, failure worker rejection, success suppression and close; configuration/platform doubles")
}
'''
}
with tempfile.TemporaryDirectory(prefix='nice-payment-stats-') as temporary:
    work=Path(temporary)
    java=[];kotlin=[]
    for name,content in fixtures.items():
        target=work/name;target.write_text(content)
        (java if name.endswith('.java') else kotlin).append(str(target))
    java=[str(work/n) for n in fixtures if n.endswith('.java')]
    # Compile all production core first; overlay the context test double afterwards.
    subprocess.run(['javac','--release','17','-d',str(work),*map(str,(root/'core/src/main/java').rglob('*.java'))],check=True)
    subprocess.run(['javac','--release','17','-cp',str(work),'-d',str(work),*java],check=True)
    kotlin += [str(root/'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core'/n) for n in ('RedPacketState.kt','RedPacketStats.kt')]
    subprocess.run(['java','-Xmx384m','-cp',compiler,'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler','-no-stdlib','-no-reflect','-jvm-target','17','-classpath',str(work)+':'+str(stdlib),'-d',str(work),*kotlin],check=True)
    subprocess.run(['java','-cp',str(work)+':'+str(stdlib),'StatsChecksKt'],check=True,timeout=30)
