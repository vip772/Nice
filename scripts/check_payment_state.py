"""Run actual RedPacketState on JVM; Android/context/rule are explicit test substitutes."""
from pathlib import Path
import argparse
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--kotlin-libs', required=True, type=Path)
args = parser.parse_args()
stdlib = args.kotlin_libs / 'kotlin-stdlib-2.4.0.jar'
compiler = ':'.join(map(str, args.kotlin_libs.glob('*.jar')))
with tempfile.TemporaryDirectory(prefix='nice-payment-state-') as temporary:
    work = Path(temporary)
    sources = {
        'TextUtils.java': '''package android.text;
public final class TextUtils {
    public static boolean isEmpty(CharSequence value) { return value == null || value.length() == 0; }
}''',
        'FeatureContext.java': '''package com.nice.mm.core.feature;
public final class FeatureContext {
    public volatile boolean active = true;
    public boolean isActive() { return active; }
    public void own(AutoCloseable resource) { }
}''',
        'RedPacketEffectiveRule.kt': '''package com.nice.mm.runtime.features.redpacket.core
class RedPacketEffectiveRule { fun retainedBytes(): Long = 512L }''',
        'StateChecks.kt': '''import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.features.redpacket.core.RedPacketState
import java.util.concurrent.RejectedExecutionException

fun info(id: String, url: String = "url", content: String = "") = com.nice.mm.core.feature.PaymentRequestInfo(id, content, url, url, "group", 1, 1, "", "", false)
fun rejected(action: () -> Unit) {
    try { action(); error("admission unexpectedly succeeded") }
    catch (_: RejectedExecutionException) { }
}
fun main() {
    val weighted = RedPacketState(FeatureContext())
    rejected { weighted.contentMap["oversized"] = "x".repeat(32769) }
    check(weighted.contentMap.isEmpty())
    var admitted = 0
    try { repeat(512) { weighted.contentMap["large$it"] = "x".repeat(32768); admitted++ } }
    catch (_: RejectedExecutionException) { }
    check(admitted in 1..511)
    weighted.contentMap.clear()
    check(weighted.markDetected("refill", "sender", "ok", "talker"))
    weighted.close()
    val owner = RedPacketState(FeatureContext())
    val attempted = java.util.concurrent.CountDownLatch(1)
    val completed = java.util.concurrent.CountDownLatch(1)
    val direct = Thread {
        attempted.countDown()
        owner.senderMap["direct"] = "value"
        completed.countDown()
    }
    synchronized(owner) {
        direct.start()
        check(attempted.await(5, java.util.concurrent.TimeUnit.SECONDS))
        check(!completed.await(100, java.util.concurrent.TimeUnit.MILLISECONDS))
    }
    direct.join(5000)
    check(completed.count == 0L)
    owner.close()
    val recent = RedPacketState(FeatureContext())
    val retainedField = recent.javaClass.getDeclaredField("retained").apply { isAccessible = true }
    val budget = retainedField.get(recent) as com.nice.mm.core.lifecycle.StateCapacity
    repeat(40) {
        check(recent.markDetected("recent$it", "s", "x".repeat(1000 + it), "t"))
        recent.contentMap.clear(); recent.senderMap.clear(); recent.talkerMap.clear()
    }
    check(recent.recentContents.size == 30)
    check(budget.used() == recent.recentContents.sumOf { 40L + it.length * 2L })
    recent.close()
    check(budget.used() == 0L)
    val context = FeatureContext()
    val state = RedPacketState(context)
    repeat(512) { state.talkerMap["full$it"] = "group" }
    rejected { state.markDetected("url", "sender", "content", "group") }
    check(!state.contentMap.containsKey("url") && !state.senderMap.containsKey("url"))
    check(state.recentContents.isEmpty())
    val stateRetained = retainedField.get(state) as com.nice.mm.core.lifecycle.StateCapacity
    val beforeRollback = stateRetained.used()
    state.contentMap["existing"] = ""
    state.senderMap["existing"] = "original sender"
    val withExisting = stateRetained.used()
    rejected { state.markDetected("existing", "new sender", "filled content", "missing talker") }
    check(state.contentMap["existing"] == "" && state.senderMap["existing"] == "original sender")
    check(stateRetained.used() == withExisting && state.recentContents.isEmpty())
    state.contentMap.remove("existing"); state.senderMap.remove("existing")
    check(stateRetained.used() == beforeRollback)
    state.talkerMap.clear()
    check(state.markDetected("url", "", "", ""))
    check(!state.markDetected("url", "sender", "updated", "group"))
    check(state.senderMap["url"] == "sender" && state.contentMap["url"] == "updated")
    check(state.talkerMap["url"] == "group" && state.recentContents.size == 1)
    repeat(512) { state.processedRedBags.add("full$it") }
    rejected { state.markProcessed("wx?sendid=rollback") }
    check(!state.processedRedBagIds.contains("rollback"))
    state.processedRedBags.clear()
    check(state.markProcessed("wx?sendid=same"))
    check(!state.markProcessed("other?sendId=same"))
    check(state.hasProcessed("other?sendId=same"))
    repeat(512) { state.silentReceiveRetryMap["full$it"] = 0 }
    rejected { state.beginSilentReceive("receive", info("receive"), 0) }
    check(!state.silentRedPacketMap.containsKey("receive") && !state.silentReceivingSet.contains("receive"))
    state.silentReceiveRetryMap.clear()
    check(state.beginSilentReceive("receive", info("receive"), 0))
    check(!state.beginSilentReceive("receive", info("receive", "other"), 2))
    check(state.silentReceiveRetryMap["receive"] == 0)
    state.contentMap.remove("url")
    check(state.markDetected("url", "sender", "original xml", "group"))
    val old = Any()
    check(state.attachReceiveRequest(old, info("receive")))
    val retry = state.prepareReceiveRetry("receive")!!
    check(retry.attempt == 1 && state.prepareReceiveRetry("receive") == null)
    check(!state.beginSilentReceive("receive", info("receive"), 0))
    check(!state.attachReceiveRequest(Any(), info("receive")))
    check(state.beginSilentOpen(old, "receive") == null)
    check(state.beginSilentReceive("receive", retry.info, retry.attempt))
    class EqualRequest {
        override fun equals(other: Any?) = other is EqualRequest
        override fun hashCode() = 1
    }
    val first = EqualRequest()
    val second = EqualRequest()
    check(state.attachReceiveRequest(first, info("receive")))
    check(state.attachReceiveRequest(second, info("receive")))
    check(state.beginSilentOpen(Any(), "receive") == null)
    check(state.beginSilentOpen(first, "wrong") == null)
    check(state.beginSilentOpen(first, "receive") != null)
    check(state.beginSilentOpen(second, "receive") == null)
    check(state.detachReceiveRequest(second) == null)
    val opening = Any()
    check(state.attachOpenRequest("receive", opening))
    check(state.reserveOpenRetry("receive", Any()) == 0)
    check(state.reserveOpenRetry("receive", opening) == 1)
    check(state.reserveOpenRetry("receive", opening) == 0)
    check(!state.finishSilent("receive", Any()))
    check(state.finishSilent("receive", opening))
    check(!state.finishSilent("receive", opening))
    check(state.openRequest("receive") == null && !state.silentRedPacketMap.containsKey("receive"))
    check(state.silentReceiveRetryMap.isEmpty() && state.silentOpeningSet.isEmpty())
    check(state.contentMap["url"] == "original xml")
    rejected { info("oversize", content = "x".repeat(32769)) }
    val bytes = RedPacketState(context)
    repeat(31) {
        val id = "b$it"
        check(bytes.beginSilentReceive(id, info(id), 0))
        check(bytes.attachReceiveRequest(Any(), info(id, content = "x".repeat(32768))))
    }
    check(bytes.beginSilentReceive("overflow", info("overflow"), 0))
    rejected { bytes.attachReceiveRequest(Any(), info("overflow", content = "x".repeat(32768))) }
    bytes.cleanupSilentPacket("b0")
    check(bytes.attachReceiveRequest(Any(), info("overflow", content = "x".repeat(32768))))
    bytes.close()
    try { info("immutable").put("openReq", Any()); error("mutable request") }
    catch (_: UnsupportedOperationException) { }
    repeat(40) {
        val concurrent = RedPacketState(context)
        check(concurrent.beginSilentReceive("race", info("race"), 0))
        val start = java.util.concurrent.CountDownLatch(1)
        val accepted = java.util.concurrent.atomic.AtomicInteger()
        val threads = List(8) { Thread {
            start.await()
            if (concurrent.prepareReceiveRetry("race") != null) accepted.incrementAndGet()
        } }
        threads.forEach { it.start() }
        start.countDown()
        threads.forEach { it.join(5000); check(!it.isAlive) }
        check(accepted.get() == 1)
        check(!concurrent.beginSilentReceive("race", info("race"), 0))
        concurrent.cleanupSilentPacket("race")
        check(!concurrent.beginSilentReceive("race", info("race"), 1))
        concurrent.close()
    }
    val packets = RedPacketState(context)
    repeat(31) { check(packets.beginSilentReceive("p$it", info("p$it", content = "x".repeat(32768)), 0)) }
    rejected { packets.beginSilentReceive("last", info("last", content = "x".repeat(32768)), 0) }
    check(!packets.silentRedPacketMap.containsKey("last") && !packets.silentReceiveRetryMap.containsKey("last"))
    packets.cleanupSilentPacket("p0")
    check(packets.beginSilentReceive("last", info("last", content = "x".repeat(32768)), 0))
    check(!packets.beginSilentReceive("mismatch", info("other"), 0))
    check(!packets.beginSilentReceive("retry", info("retry"), 3))
    packets.close()
    state.close()
    check(!state.attachReceiveRequest(Any(), info("receive")))
    state.close()
    check(!state.markDetected("late", "s", "c", "t"))
    check(!state.markProcessed("late?sendid=late"))
    check(!state.markNotified("late") && !state.markAmountRecorded("late"))
    check(state.contentMap.isEmpty() && state.processedRedBags.isEmpty() && state.recentContents.isEmpty())
    repeat(40) {
        val raced = RedPacketState(context)
        val start = java.util.concurrent.CountDownLatch(1)
        var failure: Throwable? = null
        val writer = Thread {
            try { start.await(); repeat(80) { raced.markDetected("u$it", "s", "c", "t") } }
            catch (error: Throwable) { failure = error }
        }
        writer.start()
        start.countDown()
        raced.close()
        writer.join(5000)
        check(!writer.isAlive && failure == null)
        check(raced.contentMap.isEmpty() && raced.senderMap.isEmpty() && raced.recentContents.isEmpty())
    }
    context.active = false
    val inactive = RedPacketState(context)
    check(!inactive.markProcessed("wx?sendid=inactive"))
    check(!inactive.markFailedNotified("inactive"))
    println("PASS: state rollback, request identity, sibling/late callback rejection, completion release, byte rejection/reuse and close race")
}''',
    }
    for name, content in sources.items():
        (work / name).write_text(content)
    subprocess.run(['javac', '--release', '17', '-d', temporary,
                    str(work / 'TextUtils.java'), str(work / 'FeatureContext.java'),
                    str(root / 'core/src/main/java/com/nice/mm/core/lifecycle/BoundedStateMap.java'),
                    str(root / 'core/src/main/java/com/nice/mm/core/lifecycle/StateCapacity.java'), str(root / 'core/src/main/java/com/nice/mm/core/feature/PaymentRequestInfo.java')], check=True)
    subprocess.run(['java', '-Xmx384m', '-cp', compiler, 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', temporary + ':' + str(stdlib),
                    '-d', temporary, str(work / 'RedPacketEffectiveRule.kt'),
                    str(root / 'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core/RedPacketState.kt'),
                    str(work / 'StateChecks.kt')], check=True)
    (work / 'JavaStateBoundary.java').write_text('''
import com.nice.mm.runtime.features.redpacket.core.RedPacketState;
import com.nice.mm.core.feature.PaymentRequestInfo;
final class JavaStateBoundary {
    static void verify(RedPacketState state, Object request, PaymentRequestInfo info) {
        java.util.Map<String,Object> fields = state.silentRedPacketMap.get(info.sendId());
        state.attachReceiveRequest(request, info.forTalker(null));
        state.detachReceiveRequest(request);
        RedPacketState.ReceiveRetry retry = state.prepareReceiveRetry(info.sendId());
        if (retry != null) state.beginSilentReceive(info.sendId(), retry.getInfo(), retry.getAttempt());
        state.beginSilentOpen(request, info.sendId());
        state.attachOpenRequest(info.sendId(), request);
        state.matchesOpenRequest(info.sendId(), request);
        state.reserveOpenRetry(info.sendId(), request);
        state.finishSilent(info.sendId(), request);
        state.cleanupSilentPacket(info.sendId());
    }
}
''')
    subprocess.run(['javac', '--release', '17', '-cp', temporary + ':' + str(stdlib),
                    '-d', temporary, str(work / 'JavaStateBoundary.java')], check=True)
    subprocess.run(['java', '-cp', temporary + ':' + str(stdlib), 'StateChecksKt'], check=True)
print('Android/production FeatureContext, opaque host object graph sizes and full host integration remain unverified; byte charges are conservative text estimates, not a process memory bound.')
