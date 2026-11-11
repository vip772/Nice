"""Production transfer root/parser/rules/settings with real registry; explicit host/API/feedback doubles."""
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
libs = Path('/tmp/pl-kotlin-libs')
stdlib = libs / 'kotlin-stdlib-2.4.0.jar'
json_jar = Path('/tmp/join-json-20240303.jar')
fixtures = {
    'android/app/Application.java': 'package android.app; public class Application {}',
    'android/text/TextUtils.java': 'package android.text; public class TextUtils {public static boolean isEmpty(CharSequence s){return s==null||s.length()==0;}}',
    'com/nice/mm/runtime/host/HostEnvironment.java': '''package com.nice.mm.runtime.host;
public record HostEnvironment(String process,long version,ClassLoader loader) {
 public static HostEnvironment capture(android.app.Application app){return new HostEnvironment("com.tencent.mm",3180,HostEnvironment.class.getClassLoader());}
}''',
    'com/nice/mm/runtime/host/payment/PaymentTemplateTimeFormatter.java': 'package com.nice.mm.runtime.host.payment; public class PaymentTemplateTimeFormatter {public static final String DEFAULT_PATTERN="yyyy-MM-dd HH:mm:ss";}',
    'com/nice/mm/runtime/host/payment/PaymentDirectory.kt': '''package com.nice.mm.runtime.host.payment
class PaymentDirectory(context: com.nice.mm.core.feature.FeatureContext) {
 fun account() = "self"
 fun verifyAccount() {}
}''',
    'com/nice/mm/runtime/host/payment/PaymentMainQueue.kt': '''package com.nice.mm.runtime.host.payment
class PaymentMainQueue: AutoCloseable {
 val callbacks = mutableMapOf<String, () -> Unit>()
 fun post(key: String, delay: Long, action: () -> Unit): Boolean { callbacks[key] = action; return true }
 override fun close() { callbacks.clear() }
 companion object { val queues = mutableListOf<PaymentMainQueue>(); fun open(context: com.nice.mm.core.feature.FeatureContext) = PaymentMainQueue().also { queues += it } }
}''',
    'com/nice/mm/runtime/host/payment/PaymentNetwork.kt': '''package com.nice.mm.runtime.host.payment
class PaymentNetwork(context: com.nice.mm.core.feature.FeatureContext, version: Long, loader: ClassLoader)''',
    'com/nice/mm/runtime/host/payment/WeChatTransferApi.kt': '''package com.nice.mm.runtime.host.payment
import org.json.JSONObject
class WeChatTransferApi(context: com.nice.mm.core.feature.FeatureContext, version: Long, loader: ClassLoader, network: PaymentNetwork) {
 data class QueryResult(val errorCode: Int, val response: JSONObject?)
 fun canOperate() = true
 fun canQuery() = true
 fun lastFailureReason() = ""
 fun receive(params: TransferOperationParams, callback: ((Boolean)->Unit)? = null): Boolean { operations += "confirm" to params; if(accept) receipt=callback; return accept }
 fun refund(params: TransferOperationParams): Boolean { operations += "refuse" to params; return accept }
 fun query(params: TransferQueryParams, callback: (QueryResult?) -> Unit): Boolean { queries++; queryCallback = callback; return true }
 companion object { val operations = mutableListOf<Pair<String,TransferOperationParams>>(); var accept = true; var receipt: ((Boolean)->Unit)? = null; var queries = 0; var queryCallback: ((QueryResult?) -> Unit)? = null }
}''',
    'com/nice/mm/runtime/host/payment/TransferReceiveAccountStore.kt': '''package com.nice.mm.runtime.host.payment
import org.json.JSONObject
data class TransferReceiveAccount(val key: String, val name: String, val accountType: Int, val subChannelId: Long, val bindSerial: String, val available: Boolean)
class TransferReceiveAccountStore(context: com.nice.mm.core.feature.FeatureContext, application: android.app.Application, directory: PaymentDirectory, api: WeChatTransferApi) {
 fun find(key: String?) = find(cached, key)
 fun captureResponse(response: JSONObject?) = cached
 companion object {
  const val DEFAULT_KEY = "default"
  var cached = emptyList<TransferReceiveAccount>()
  fun find(accounts: List<TransferReceiveAccount>, key: String?) = accounts.firstOrNull { it.key == key && it.available }
 }
}''',
    'com/nice/mm/runtime/host/payment/TransferMessageObserver.kt': '''package com.nice.mm.runtime.host.payment
data class TransferObservedMessage(val talker: String,val sender: String,val content: String,val group: Boolean,val outgoing: Boolean,val createTime: Long)
class TransferMessageObserver(context: com.nice.mm.core.feature.FeatureContext, version: Long, loader: ClassLoader, directory: PaymentDirectory, consume: (TransferObservedMessage) -> Unit) {
 init { callback = consume }
 companion object { var callback: ((TransferObservedMessage) -> Unit)? = null }
}''',
    'com/nice/mm/runtime/features/transfer/TransferSuccessFeedback.kt': '''package com.nice.mm.runtime.features.transfer
import com.nice.mm.runtime.host.payment.*
class TransferSuccessFeedback(context: com.nice.mm.core.feature.FeatureContext, application: android.app.Application, version: Long, loader: ClassLoader, settings: AutoTransferSettings, directory: PaymentDirectory) {
 fun onReceived(key: String, message: TransferObservedMessage, info: TransferMessageInfo, rule: TransferEffectiveRule) { notices++ }
 companion object { var notices = 0 }
}''',
    'com/nice/mm/runtime/host/payment/TransferRecords.kt': """package com.nice.mm.runtime.host.payment
class TransferRecords(feature: com.nice.mm.core.feature.FeatureContext, app: android.app.Application) {
 fun prepare(): String = "epoch"
 fun received(key: String, fen: Int, epoch: String?) { check(fen==250&&epoch=="epoch"); recorded++ }
 companion object { var recorded=0 }
}""",
    'TransferBehaviorChecks.kt': '''package com.nice.mm.core
import com.nice.mm.core.config.*
import com.nice.mm.core.feature.*
import com.nice.mm.runtime.features.transfer.AutoTransferFeature
import com.nice.mm.runtime.features.transfer.TransferMessageParser
import com.nice.mm.runtime.features.transfer.TransferRuleResolver
import com.nice.mm.runtime.features.transfer.TransferSuccessFeedback
import com.nice.mm.runtime.features.transfer.AutoTransferSettings as RuntimeSettings
import com.nice.mm.runtime.host.payment.*

fun main() {
 val schema = ConfigSchema.standard()
 val values = schema.defaults().toMutableMap()
 var redInstalls = 0
 var redCloses = 0
 var settings: RuntimeSettings? = null
 val errors = mutableListOf<Throwable>()
 val services = FeatureContextChecks.Services()
 val registry = FeatureRegistry(schema, services, "com.tencent.mm", { errors += it })
 for (definition in FeatureDefinitions.all()) {
  registry.register(definition) { context ->
   if (definition.id() == "auto_transfer") { settings = RuntimeSettings(context); AutoTransferFeature.install(context, android.app.Application()) }
   else if (definition.id() == "auto_redpacket") { redInstalls++; context.own { redCloses++ } }
  }
 }
 fun patch(vararg changes: Pair<String,Any>) { values.putAll(AutoTransferSettings.patch(values, changes.toMap())); registry.apply(values,3180) }
 fun xml(id: String, subtype: String = "1", payer: String = "payer", receiver: String = "self") = "<msg><appmsg><wcpayinfo><transcationid>tx$id</transcationid><transferid>$id</transferid><payer_username>$payer</payer_username><receiver_username>$receiver</receiver_username><total_fee>250</total_fee><paysubtype>$subtype</paysubtype><transfer_attach>attach</transfer_attach></wcpayinfo></appmsg></msg>"
 fun emit(id: String, subtype: String = "1", payer: String = "payer", receiver: String = "self", time: Long = System.currentTimeMillis(), outgoing: Boolean = false, talker: String = "payer") {
  TransferMessageObserver.callback!!(TransferObservedMessage(talker,payer,xml(id,subtype,payer,receiver),talker.endsWith("@chatroom"),outgoing,time))
 }
 registry.apply(values,3180)
 check(TransferMessageObserver.callback == null)
 values.putAll(AutoRedPacketSettings.patch(values,mapOf("hb_auto_enable" to true))); registry.apply(values,3180)
 check(redInstalls == 1)
 patch("transfer_auto_enable" to true)
 val start = WeChatTransferApi.operations.size
 for (type in listOf("1","7","21","27","")) emit("pending$type",type)
 check(WeChatTransferApi.operations.size == start + 5)
 emit("pending1"); emit("done","3"); emit("old",time=System.currentTimeMillis()-180000); emit("out",outgoing=true)
 emit("self",payer="self"); emit("other",receiver="other")
 check(WeChatTransferApi.operations.size == start + 5)
 check(TransferSuccessFeedback.notices==0&&com.nice.mm.runtime.host.payment.TransferRecords.recorded==0)
 WeChatTransferApi.receipt!!(false)
 check(TransferSuccessFeedback.notices==0)
 emit("receipt-success")
 WeChatTransferApi.receipt!!(true)
 check(TransferSuccessFeedback.notices==1&&com.nice.mm.runtime.host.payment.TransferRecords.recorded==1)
 val oldReceipt=WeChatTransferApi.receipt!!
 emit("seconds",time=System.currentTimeMillis()/1000)
 check(WeChatTransferApi.operations.last().second.totalFee == 250)
 check(WeChatTransferApi.operations.last().second.transferAttach == "attach")
 patch("transfer_mode" to 1,"transfer_whitelist" to "friend", "transfer_refund_rejected" to true)
 emit("blocked")
 oldReceipt(true)
 check(TransferSuccessFeedback.notices==1)
 check(WeChatTransferApi.operations.last().first == "refuse")
 patch("transfer_whitelist" to "room@chatroom")
 emit("group",talker="room@chatroom")
 check(WeChatTransferApi.operations.last().first == "confirm")
 patch("transfer_mode" to 0,"transfer_amount_enable" to true,"transfer_amount_cond" to 0,"transfer_amount_value" to "2")
 emit("amount")
 check(WeChatTransferApi.operations.last().first == "refuse")
 patch("transfer_amount_action" to 1)
 emit("amount-allow")
 check(WeChatTransferApi.operations.last().first == "confirm")
 patch("transfer_amount_enable" to false,"transfer_keyword_mode" to 1,"transfer_keywords" to "missing")
 emit("keyword")
 check(WeChatTransferApi.operations.last().first == "refuse")
 patch("transfer_keyword_mode" to 0,"transfer_quiet_enable" to true,"transfer_quiet_start_second" to 0,"transfer_quiet_end_second" to 86399)
 emit("quiet")
 check(WeChatTransferApi.operations.last().first == "refuse")
 patch("transfer_quiet_enable" to false,"transfer_receive_account" to "9:7")
 emit("query")
 check(WeChatTransferApi.queries == 1)
 TransferReceiveAccountStore.cached = listOf(TransferReceiveAccount("9:7","account",9,7,"binding",true))
 WeChatTransferApi.queryCallback!!(WeChatTransferApi.QueryResult(0,org.json.JSONObject()))
 check(WeChatTransferApi.operations.last().second.recvAccountType == 9)
 check(WeChatTransferApi.operations.last().second.bindSerial == "binding")
 check(WeChatTransferApi.operations.last().second.subRecvChannelId == 7L)
 patch("transfer_receive_account" to "missing")
 emit("query-fallback")
 WeChatTransferApi.queryCallback!!(null)
 check(WeChatTransferApi.operations.last().second.recvAccountType == 0)
 patch("transfer_receive_account" to "default", "transfer_delay_ms" to 100)
 val beforeDelay = WeChatTransferApi.operations.size
 emit("delay")
 val late = PaymentMainQueue.queues.last().callbacks.values.last()
 patch("transfer_auto_enable" to false)
 late()
 check(WeChatTransferApi.operations.size == beforeDelay)
 check(redInstalls == 1 && redCloses == 0)
 repeat(20) { patch("transfer_auto_enable" to true); patch("transfer_auto_enable" to false) }
 check(redInstalls == 1 && redCloses == 0)
 patch("transfer_auto_enable" to true,"transfer_delay_ms" to 0)
 values.putAll(AutoRedPacketSettings.patch(values,mapOf("hb_auto_enable" to false))); registry.apply(values,3180)
 emit("independent")
 check(WeChatTransferApi.operations.size == beforeDelay + 1)
 patch("transfer_reply_items_v1" to "[{\\"mode\\":1,\\"content\\":\\"ok\\",\\"delayMs\\":10}]")
 check(TransferRuleResolver.legacyRule(settings!!).groupReplySteps.size == 1)
 patch("transfer_reply_group_items_v1" to "[]")
 check(TransferRuleResolver.legacyRule(settings!!).groupReplySteps.isEmpty())
 val templates = "[{\\"id\\":\\"rule\\",\\"name\\":\\"template\\",\\"enabled\\":true,\\"delayMs\\":123}]"
 patch("transfer_rule_templates_v1" to templates,"transfer_rule_default_template_id" to "rule")
 check(TransferRuleResolver(settings!!).resolve("payer","payer").delayMs == 123L)
 patch("transfer_rule_bindings_v1" to "[{\\"targetId\\":\\"payer\\",\\"enabled\\":false,\\"templateId\\":\\"rule\\"}]")
 check(!TransferRuleResolver(settings!!).resolve("payer","payer").enabled)
 val restored = ConfigCodec.decode(schema,ConfigCodec.encode(schema,values,true),true)
 check(AutoTransferSettings.snapshot(restored) == AutoTransferSettings.snapshot(values))
 check(!AutoRedPacketSettings.snapshot(restored).getBoolean("hb_auto_enable",true))
 // Controlled monotonic timestamps against the real root cleanup, no sleeps or clock mutation.
 val callback = TransferMessageObserver.callback!!
 val rootField = callback.javaClass.declaredFields.first { it.type == AutoTransferFeature::class.java }.apply { isAccessible = true }
 val root = rootField.get(callback)
 val mapField = AutoTransferFeature::class.java.getDeclaredField("handledTransfers").apply { isAccessible = true }
 @Suppress("UNCHECKED_CAST") val handled = mapField.get(root) as com.nice.mm.core.lifecycle.BoundedStateMap<String,Long>
 val cleanup = AutoTransferFeature::class.java.getDeclaredMethod("cleanupHandledTransfers", java.lang.Long.TYPE).apply { isAccessible = true }
 val begun = AutoTransferFeature::class.java.getDeclaredField("handledCleanupStarted").apply { isAccessible = true }
 val last = AutoTransferFeature::class.java.getDeclaredField("lastHandledCleanupNanos").apply { isAccessible = true }
 val ttl = 3600_000_000_000L
 val interval = 60_000_000_000L
 handled.clear(); begun.setBoolean(root, false)
 repeat(64) { handled["expired-$it"] = -ttl - 1 }
 handled["boundary"] = -ttl
 cleanup.invoke(root, 0L)
 check(handled.size == 1 && handled["boundary"] != null)
 repeat(64) { handled["rate-$it"] = -ttl - 1 }
 cleanup.invoke(root, interval - 1)
 check(handled.size == 65)
 cleanup.invoke(root, interval)
 check(handled.isEmpty())
 handled.clear(); begun.setBoolean(root, false)
 val beforeWrap = Long.MAX_VALUE - interval / 2
 repeat(64) { handled["wrap-$it"] = beforeWrap - ttl - 1 }
 cleanup.invoke(root, beforeWrap)
 check(handled.isEmpty())
 repeat(64) { handled["wrap-rate-$it"] = beforeWrap - ttl - 1 }
 cleanup.invoke(root, beforeWrap + interval - 1)
 check(handled.size == 64)
 cleanup.invoke(root, beforeWrap + interval)
 check(handled.isEmpty())
 // Full tables keep live markers, reject overflow and release expired markers on the next scan.
 handled.clear(); begun.setBoolean(root, false)
 repeat(4096) { handled["capacity-$it"] = 0L }
 try { handled["overflow"] = 0L; error("Unbounded transfer table") }
 catch (_: java.util.concurrent.RejectedExecutionException) { }
 cleanup.invoke(root, ttl)
 check(handled.size == 4096)
 cleanup.invoke(root, ttl + interval)
 check(handled.isEmpty())
 registry.close(); services.close()
 check(handled.isEmpty())
 try { handled["late"] = 0L; error("Late table mutation") }
 catch (_: java.util.concurrent.RejectedExecutionException) { }
 check(services.handles.used() == 0L && errors.isEmpty())
 check(TransferMessageParser.parse(xml("alias").replace("transferid","trans_id"),"fallback")!!.transId == "alias")
 println("PASS production transfer root/parser/rules/settings + real registry: pending subtypes, duplicate/history/self/receiver/outgoing filters, seconds timestamp, white/group/amount/keyword/quiet refusal, account query/cache/fallback, delayed-close guards, 20 independent toggles, redpacket disable isolation, group inheritance vs empty, template/default/chat precedence and backup round trip; monotonic TTL boundary/one-minute scan limit/negative and wrapped clock/4096 capacity/late close; explicit host/API/feedback/queue doubles, not real payment acceptance")
}
'''
}
with tempfile.TemporaryDirectory(prefix='nice-transfer-behavior-') as temporary:
    work = Path(temporary)
    paths = []
    for name, text in fixtures.items():
        path = work / name
        path.parent.mkdir(parents=True, exist_ok=True)
        path.write_text(text)
        paths.append(path)
    java = list((root / 'core/src/main/java').rglob('*.java'))
    java += list((root / 'core/src/test/java').rglob('*.java'))
    java += [path for path in paths if path.suffix == '.java']
    subprocess.run(['javac', '--release', '17', '-d', temporary, *map(str, java)], check=True)
    transfer = root / 'runtime/src/main/java/com/nice/mm/runtime/features/transfer'
    kotlin = [transfer / name for name in ['AutoTransferFeature.kt', 'AutoTransferSettings.kt', 'TransferRuleConfig.kt', 'TransferMessageParser.kt']]
    kotlin += [root / 'runtime/src/main/java/com/nice/mm/runtime/features/redpacket/core' / name for name in ['RedPacketRuleConfig.kt', 'RedPacketSettings.kt']]
    parser_fixture = work / 'RedPacketParser.java'
    parser_fixture.write_text('package com.nice.mm.runtime.host.payment; public class RedPacketParser { public static String normalizeUsername(String text) {return text == null ? "" : text.trim();} }')
    subprocess.run(['javac', '--release', '17', '-d', temporary, str(parser_fixture)], check=True)
    kotlin += [root / 'runtime/src/main/java/com/nice/mm/runtime/host/payment' / name for name in ['TransferOperationParams.kt', 'TransferQueryParams.kt']]
    kotlin += [path for path in paths if path.suffix == '.kt']
    cp = ':'.join(map(str, [work, stdlib, json_jar]))
    subprocess.run(['java', '-Xmx512m', '-cp', ':'.join(map(str, libs.glob('*.jar'))), 'org.jetbrains.kotlin.cli.jvm.K2JVMCompiler',
                    '-no-stdlib', '-no-reflect', '-jvm-target', '17', '-classpath', cp, '-d', temporary, *map(str, kotlin)], check=True)
    subprocess.run(['java', '-cp', cp, 'com.nice.mm.core.TransferBehaviorChecksKt'], check=True, timeout=30)
