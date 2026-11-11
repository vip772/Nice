"""Execute production transfer feedback and reply budgets; explicit platform/transport/queue doubles."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
fixtures = {
    'android/content/Context.java': 'package android.content; public class Context {}',
    'com/nice/mm/core/feature/FeatureContext.java': '''package com.nice.mm.core.feature;
import java.util.*;import java.util.concurrent.*;
public class FeatureContext {
 public boolean active=true,deferred,reject;
 public final Queue<Runnable> workers=new ArrayDeque<>();
 public final List<Throwable> errors=new ArrayList<>();
 public final List<AutoCloseable> owned=new ArrayList<>();
 public String id(){return "auto_transfer";}
 public boolean isActive(){return active;}
 public void own(AutoCloseable value){owned.add(value);}
 public void report(Throwable value){errors.add(value);}
 public Future<?> submit(Runnable action){if(reject)throw new RejectedExecutionException();if(deferred)workers.add(action);else if(active)action.run();return CompletableFuture.completedFuture(null);}
}''',
    'com/nice/mm/runtime/features/transfer/AutoTransferSettings.kt': '''package com.nice.mm.runtime.features.transfer
class AutoTransferSettings(val context: com.nice.mm.core.feature.FeatureContext) {
 fun isEnabled()=context.isActive()
 fun getString(key:String, default:String)=default
 companion object { const val NOTIFY_SOUND_MODE_CUSTOM=1;const val KEY_TIME_FORMAT="time";const val DEFAULT_TIME_FORMAT="yyyy-MM-dd HH:mm:ss" }
}''',
    'com/nice/mm/runtime/features/transfer/TransferModels.kt': '''package com.nice.mm.runtime.features.transfer
import com.nice.mm.runtime.features.redpacket.core.RedPacketReplyStep
data class TransferMessageInfo(val payerUsername:String="payer",val amount:Double=2.5)
data class TransferEffectiveRule(val steps:List<RedPacketReplyStep>,val groupSteps:List<RedPacketReplyStep> = steps,
 val notifySystemEnabled:Boolean=false,val notifyToastEnabled:Boolean=false,val notifySoundEnabled:Boolean=false,
 val notifyText:String="{amount}/{sender}/{talker}/{time}",val notifyToastText:String="toast",
 val notifySoundMode:Int=0,val notifySoundUri:String="") {
 fun replyStepsFor(group:Boolean)=if(group)groupSteps else steps
}
''',
    'com/nice/mm/runtime/features/redpacket/core/ReplyModels.kt': '''package com.nice.mm.runtime.features.redpacket.core
data class RedPacketReplyStep(val mode:Int,val content:String,val delay:Long=0) { fun nextDelayMillis()=delay }
object RedPacketRuleConfig { const val REPLY_TEXT=1;const val REPLY_AT_SENDER=2;const val REPLY_IMAGE=3;const val REPLY_VOICE=4;const val REPLY_VIDEO=5;const val REPLY_EMOJI=6;const val REPLY_FILE=7;const val REPLY_XML=8;const val REPLY_FAVORITE=9 }
''',
    'com/nice/mm/runtime/host/payment/FeedbackPlatform.kt': '''package com.nice.mm.runtime.host.payment
import com.nice.mm.core.feature.FeatureContext
import android.content.Context
object Sends {val values=mutableListOf<String>();var during:(()->Unit)?=null;var accept=true
 fun send(value:String):Boolean {values+=value;during?.invoke();return accept}}
data class TransferObservedMessage(val talker:String="friend",val sender:String="payer",val content:String="message",val group:Boolean=false)
class PaymentDirectory { var changed=false;fun verifyAccount(){check(!changed)};fun displayName(id:String)="name:$id";fun memberDisplayName(talker:String,sender:String)="member:$sender" }
class PaymentMainQueue:AutoCloseable {
 val callbacks=linkedMapOf<String,()->Unit>();var reject=false
 fun post(key:String,delay:Long,action:()->Unit):Boolean {if(reject)return false;callbacks[key]=action;return true}
 fun runNext(){val key=callbacks.keys.first();val action=callbacks.remove(key)!!;action()}
 override fun close(){callbacks.clear()}
 companion object {val queues=mutableListOf<PaymentMainQueue>();fun open(feature:FeatureContext)=PaymentMainQueue().also{queues+=it;feature.own(it)} }
}
class TransferNotifier(feature:FeatureContext,context:Context) {
 fun sendNotice(title:String,text:String,toastText:String,talker:String,key:String,salt:Int,system:Boolean,toast:Boolean,sound:Boolean,vibrate:Boolean,uri:String){notices+=text}
 companion object {val notices=mutableListOf<String>()}
}
class PaymentMediaFiles(feature:FeatureContext,context:Context) {fun resolve(value:String)="resolved:$value"}
object PaymentTemplateTimeFormatter {fun format(pattern:String,time:Long)="formatted-time"}
class PaymentTextSender(feature:FeatureContext,version:Long,loader:ClassLoader) {
 fun sendText(talker:String,text:String)=Sends.send("text:$text")
 fun sendTextWithAtList(talker:String,text:String,ids:List<String>)=Sends.send("at:${ids.joinToString()}:$text")
}
class PaymentXmlSender(feature:FeatureContext,version:Long,loader:ClassLoader) {fun sendXml(talker:String,text:String)=Sends.send("xml:$text")}
''',
    'TransferFeedbackChecks.kt': '''import com.nice.mm.core.feature.*
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.runtime.features.transfer.*
import com.nice.mm.runtime.features.redpacket.core.RedPacketReplyStep
import com.nice.mm.runtime.host.payment.*
import java.util.concurrent.RejectedExecutionException

fun used():Long {
 val field=PaymentReplyCapacity::class.java.getDeclaredField("CHAINS");field.isAccessible=true
 return (field.get(null) as ResourceBudget).used()
}
fun reserve(count:Int):List<AutoCloseable> = (0 until count).map{PaymentReplyCapacity.reserve("auto_transfer",1)}
fun fullCapacity() {val permits=reserve(32);try {try{PaymentReplyCapacity.reserve("auto_transfer",1);error("capacity bypass")}catch(expected:RejectedExecutionException){}}finally{permits.forEach{it.close()}};check(used()==0L)}
fun main() {
 val loader=Thread.currentThread().contextClassLoader
 fun create(feature:FeatureContext=FeatureContext(),directory:PaymentDirectory=PaymentDirectory()):TransferSuccessFeedback = TransferSuccessFeedback(feature,android.content.Context(),3180,loader,AutoTransferSettings(feature),directory)
 val message=TransferObservedMessage()
 val info=TransferMessageInfo()
 val one=TransferEffectiveRule(listOf(RedPacketReplyStep(1,"one")))
 val feature=FeatureContext();val feedback=create(feature);val queue=PaymentMainQueue.queues.last()
 feedback.onReceived("ordered",message,info,TransferEffectiveRule(listOf(RedPacketReplyStep(1,"first"),RedPacketReplyStep(1,"second"))))
 check(used()==1L && queue.callbacks.size==1)
 queue.runNext();check(Sends.values.last()=="text:first" && queue.callbacks.size==1 && used()==1L)
 queue.runNext();check(Sends.values.last()=="text:second" && queue.callbacks.isEmpty());fullCapacity()
 feedback.onReceived("notice",message,info,TransferEffectiveRule(emptyList(),notifySystemEnabled=true))
 check(TransferNotifier.notices.last()=="2.50/name:payer/name:friend/formatted-time");fullCapacity()
 feedback.onReceived("group",message.copy(talker="room@chatroom",group=true),info,TransferEffectiveRule(one.steps,emptyList()))
 check(queue.callbacks.isEmpty());fullCapacity()
 val modes=(1..9).map {mode->RedPacketReplyStep(mode,if(mode==2)"{@sender} hello" else "payload")}
 feedback.onReceived("media",message,info,TransferEffectiveRule(modes))
 repeat(modes.size){queue.runNext()}
 check(Sends.values.takeLast(9)==listOf("text:payload","at:payer:@name:payer\u2005 hello","image:resolved:payload","voice:resolved:payload","video:resolved:payload","emoji:resolved:payload","file:resolved:payload","xml:payload","favorite:payload"));fullCapacity()
 repeat(32){feedback.onReceived("pending:$it",message,info,one)}
 check(queue.callbacks.size==32 && used()==32L)
 try{feedback.onReceived("overflow",message,info,one);error("reply capacity bypass")}catch(expected:RejectedExecutionException){}
 val late=queue.callbacks.values.first();val sent=Sends.values.size
 feedback.close();late();check(Sends.values.size==sent && queue.callbacks.isEmpty());fullCapacity()
 queue.reject=true;feedback.onReceived("closed",message,info,one);fullCapacity()
 val refusedFeature=FeatureContext();val refused=create(refusedFeature);val refusedQueue=PaymentMainQueue.queues.last()
 refusedQueue.reject=true;refused.onReceived("timer-reject",message,info,one);fullCapacity()
 refusedQueue.reject=false;refusedFeature.reject=true;refused.onReceived("worker-reject",message,info,one);refusedQueue.runNext();fullCapacity()
 check(refusedFeature.errors.size==1);refused.close()
 val pendingFeature=FeatureContext();pendingFeature.deferred=true;val pending=create(pendingFeature);val pendingQueue=PaymentMainQueue.queues.last()
 pending.onReceived("queued",message,info,one);pendingQueue.runNext();check(pendingFeature.workers.size==1 && used()==1L)
 val before=Sends.values.size;pending.close();pendingFeature.workers.remove().run();check(Sends.values.size==before);fullCapacity()
 val changedDirectory=PaymentDirectory();val changedFeature=FeatureContext();val changed=create(changedFeature,changedDirectory);val changedQueue=PaymentMainQueue.queues.last()
 changed.onReceived("account",message,info,one);changedDirectory.changed=true
 changedQueue.runNext();check(Sends.values.size==before && changedFeature.errors.size==1);fullCapacity();changed.close()
 val running=create();val runningQueue=PaymentMainQueue.queues.last()
 Sends.during={running.close();check(used()==1L);val held=reserve(31);try {try{PaymentReplyCapacity.reserve("auto_transfer",1);error("running permit released early")}catch(expected:RejectedExecutionException){}}finally{held.forEach{it.close()}}}
 running.onReceived("reentrant",message,info,one);runningQueue.runNext();Sends.during=null;fullCapacity()
 val failed=create();val failedQueue=PaymentMainQueue.queues.last();Sends.accept=false
 failed.onReceived("send-failure",message,info,one);failedQueue.runNext();fullCapacity();failed.close();Sends.accept=true
 val red=(0 until 32).map{PaymentReplyCapacity.reserve("auto_redpacket",1)}
 try{val independent=create();independent.onReceived("independent",message,info,one);check(used()==33L);independent.close();check(used()==32L)}finally{red.forEach{it.close()}}
 fullCapacity()
 println("PASS production transfer feedback/reply budgets: ordered completion, template notification, explicit-empty group, nine send modes, 32-chain rejection, delayed/worker close isolation, timer/worker/send failures, account invalidation, reentrant close retains executing lease, and independent other-owner quota; explicit platform/transport/queue/model doubles, no device or payment acceptance")
}
''',
}
for name, mode, extra in [('Image', 'image', ',context:Context'), ('Voice', 'voice', ',context:Context'),
                          ('Video', 'video', ',context:Context'), ('Emoji', 'emoji', ''),
                          ('File', 'file', ''), ('Favorite', 'favorite', ',context:Context')]:
    suffix = ',directory:PaymentDirectory' if name == 'Favorite' else ''
    fixtures[f'com/nice/mm/runtime/host/payment/Payment{name}Sender.kt'] = (
        'package com.nice.mm.runtime.host.payment\nimport com.nice.mm.core.feature.FeatureContext\n'
        'import android.content.Context\n'
        f'class Payment{name}Sender(feature:FeatureContext{extra},version:Long,loader:ClassLoader{suffix})'
        f' {{fun send(talker:String,value:String)=Sends.send("{mode}:$value")}}\n'
    )
with tempfile.TemporaryDirectory(prefix='nice-transfer-feedback-') as temporary:
    work = Path(temporary)
    paths = []
    for name, content in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(content)
        paths.append(path)
    java = [path for path in paths if path.suffix == '.java']
    java += [root / 'core/src/main/java/com/nice/mm/core/feature/PaymentReplyCapacity.java',
             root / 'core/src/main/java/com/nice/mm/core/lifecycle/ResourceBudget.java']
    subprocess.run(['javac', '--release', '17', '-d', temporary, *map(str, java)], check=True)
    kotlin = [path for path in paths if path.suffix == '.kt']
    kotlin.append(root / 'runtime/src/main/java/com/nice/mm/runtime/features/transfer/TransferSuccessFeedback.kt')
    cp = ':'.join(map(str, [work, libs / 'kotlin-stdlib-2.4.0.jar']))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))),
                    'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler', '-no-stdlib', '-no-reflect',
                    '-jvm-target', '17', '-classpath', cp, '-d', temporary, *map(str, kotlin)], check=True)
    subprocess.run(['java', '-cp', cp, 'TransferFeedbackChecksKt'], check=True, timeout=30)
