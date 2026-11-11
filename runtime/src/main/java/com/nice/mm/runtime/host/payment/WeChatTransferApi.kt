package com.nice.mm.runtime.host.payment

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostEnvironment
import org.json.JSONObject
import java.lang.reflect.Constructor
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Modifier
import java.util.IdentityHashMap

/** Verified 3180 request mapping. Metadata is resolved once; requests and callbacks belong to one generation. */
class WeChatTransferApi(
    private val feature: FeatureContext,
    version: Long,
    loader: ClassLoader,
    private val dispatcher: PaymentNetwork
) : AutoCloseable {
    data class QueryResult(val errorCode: Int, val errorMessage: String, val response: JSONObject?)
    private data class Pending(val id: String, val callback: (QueryResult?) -> Unit)

    private val operationConstructor: Constructor<*>
    private val queryConstructor: Constructor<*>
    private val processName: java.lang.reflect.Method?
    val accountParser: java.lang.reflect.Method
    private val queue = PaymentMainQueue.open(feature)
    private val pendingQueries = IdentityHashMap<Any, Pending>()
    private var sequence = 0L
    @Volatile private var closed = false

    init {
        HostEnvironment.requireWorker()
        require(version == 3180L)
        val operation = Class.forName("com.tencent.mm.plugin.remittance.model.n0", false, loader)
        val operationTypes = arrayOf(String::class.java, String::class.java, Int::class.javaPrimitiveType!!,
            String::class.java, String::class.java, Int::class.javaPrimitiveType!!, String::class.java,
            String::class.java, Int::class.javaPrimitiveType!!, String::class.java, Map::class.java,
            Long::class.javaPrimitiveType!!, String::class.java, String::class.java)
        operationConstructor = operation.getDeclaredConstructor(*operationTypes).apply { isAccessible = true }
        processName = runCatching { operation.getMethod("setProcessName", String::class.java) }.getOrNull()
        val query = Class.forName("com.tencent.mm.plugin.remittance.model.h1", false, loader)
        queryConstructor = query.getDeclaredConstructor(Int::class.javaPrimitiveType, String::class.java,
            String::class.java, Int::class.javaPrimitiveType, String::class.java, String::class.java)
            .apply { isAccessible = true }
        val response = query.getDeclaredMethod("onGYNetEnd", Int::class.javaPrimitiveType,
            String::class.java, JSONObject::class.java)
        require(response.returnType == Void.TYPE && !Modifier.isStatic(response.modifiers))
        accountParser = query.getDeclaredMethod("I", JSONObject::class.java)
        require(Modifier.isStatic(accountParser.modifiers) &&
            accountParser.returnType.name == "com.tencent.mm.plugin.remittance.model.a1")
        accountParser.isAccessible = true
        feature.own(this)
        feature.after(response) { call ->
            val request = call.receiver() ?: return@after
            val pending = synchronized(pendingQueries) { pendingQueries.remove(request) } ?: return@after
            queue.cancel(pending.id)
            val error = (call.argument(0) as? Number)?.toInt() ?: -1
            val raw = (call.argument(2) as? JSONObject)?.toString().orEmpty()
            val withinCapacity = raw.length <= MAX_RESPONSE_CHARACTERS
            if (!withinCapacity) feature.report(IllegalStateException("Transfer response capacity"))
            complete(pending) {
                if (withinCapacity) QueryResult(error, "", raw.takeIf(String::isNotEmpty)?.let(::JSONObject)) else null
            }
        }
    }

    fun canOperate(): Boolean = !closed && feature.isActive()
    fun canQuery(): Boolean = canOperate()
    fun receive(params: TransferOperationParams?): Boolean = operate("confirm", params)
    fun refund(params: TransferOperationParams?): Boolean = operate("refuse", params)
    fun lastFailureReason(): String = "request"

    fun query(params: TransferQueryParams?, timeoutMs: Long = 7000L, callback: (QueryResult?) -> Unit): Boolean {
        HostEnvironment.requireWorker()
        if (!canQuery() || params == null || params.transactionId.isBlank() || params.transId.isBlank()) return false
        val request = construct(queryConstructor, arrayOf(0, params.transactionId, params.transId,
            params.invalidTime, params.groupUsername, params.transferAttach)) ?: return false
        val pending = synchronized(pendingQueries) {
            if (closed || pendingQueries.size >= MAX_QUERIES) return false
            Pending("transfer-query:${++sequence}", callback).also { pendingQueries[request] = it }
        }
        try {
            if (!queue.post(pending.id, timeoutMs.coerceIn(1000L, 60000L)) {
                val expired = synchronized(pendingQueries) { pendingQueries.remove(request) }
                if (expired != null) complete(expired) { null }
            }) {
                synchronized(pendingQueries) { pendingQueries.remove(request) }
                return false
            }
            if (canQuery() && dispatcher.send(request)) return true
        } catch (failure: Exception) { feature.report(failure) }
        queue.cancel(pending.id)
        synchronized(pendingQueries) { pendingQueries.remove(request) }
        return false
    }

    private fun complete(pending: Pending, result: () -> QueryResult?) {
        try { feature.submit { if (!closed && feature.isActive()) pending.callback(result()) } }
        catch (failure: RuntimeException) { feature.report(failure) }
    }

    fun operate(op: String?, params: TransferOperationParams?): Boolean {
        HostEnvironment.requireWorker()
        if (!canOperate() || params == null || (op != "confirm" && op != "refuse") ||
            params.transactionId.isBlank() || params.transId.isBlank() || params.username.isBlank()) return false
        val subtitles = params.subTitleClicked?.filter { it.key.isNotBlank() && it.value.isNotBlank() }
            ?.takeIf { it.isNotEmpty() }
        val request = construct(operationConstructor, arrayOf(params.transactionId, params.transId,
            params.totalFee, op, params.username, params.invalidTime, params.leftButtonContinue,
            params.groupUsername, params.recvAccountType, params.bindSerial, subtitles,
            params.subRecvChannelId, params.displayName, params.transferAttach)) ?: return false
        runCatching { processName?.invoke(request, "RemittanceProcess") }
        return try { canOperate() && dispatcher.send(request) }
        catch (failure: Exception) { feature.report(failure); false }
    }

    private fun construct(constructor: Constructor<*>, arguments: Array<Any?>): Any? = try {
        constructor.newInstance(*arguments)
    } catch (failure: InvocationTargetException) {
        // A failed host constructor must never be retried through another overload.
        feature.report(failure.targetException)
        null
    } catch (failure: ReflectiveOperationException) {
        feature.report(failure)
        null
    }

    override fun close() {
        closed = true
        try { queue.close() } finally { synchronized(pendingQueries) { pendingQueries.clear() } }
    }

    companion object {
        private const val MAX_QUERIES = 32
        private const val MAX_RESPONSE_CHARACTERS = 262144
    }
}
