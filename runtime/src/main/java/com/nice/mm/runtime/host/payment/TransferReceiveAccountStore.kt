package com.nice.mm.runtime.host.payment

import android.content.Context
import com.nice.mm.runtime.config.TransferAccountMetadataStore
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.runtime.host.HostEnvironment
import org.json.JSONArray
import org.json.JSONObject

data class TransferReceiveAccount(
    val key: String,
    val name: String,
    val accountType: Int,
    val subChannelId: Long,
    val bindSerial: String,
    val available: Boolean
)

/** pl account matching and response parsing. Host-account metadata is excluded from configuration backups. */
class TransferReceiveAccountStore(
    private val feature: FeatureContext,
    private val host: Context,
    private val directory: PaymentDirectory,
    api: WeChatTransferApi
) : AutoCloseable {
    @Volatile private var accounts = list(host, directory.account())
    init {
        feature.own(this)
        feature.after(api.accountParser) { call ->
            val json = call.argument(0) as? JSONObject ?: return@after
            val snapshot = json.toString()
            if (snapshot.length > MAX_JSON) { report(); return@after }
            try { feature.submit {
                directory.verifyAccount()
                captureItem(JSONObject(snapshot))
            } } catch (failure: RuntimeException) { feature.report(failure) }
        }
    }
    fun find(key: String?): TransferReceiveAccount? = find(accounts, key)
    fun captureResponse(response: JSONObject?): List<TransferReceiveAccount> {
        HostEnvironment.requireWorker()
        if (response == null || !feature.isActive()) return emptyList()
        val result = ArrayList<TransferReceiveAccount>()
        var visited = 0
        fun collect(value: Any?, depth: Int) {
            if (depth > 32 || ++visited > 4096) throw IllegalArgumentException("Transfer account response capacity")
            when (value) {
                is JSONObject -> {
                    result += parseItem(value)
                    val keys = value.keys()
                    while (keys.hasNext()) collect(value.opt(keys.next()), depth + 1)
                }
                is JSONArray -> for (index in 0 until value.length()) collect(value.opt(index), depth + 1)
            }
            require(result.size <= 128) { "Transfer account capacity" }
        }
        collect(response, 0)
        val distinct = result.distinctBy { it.key }
        if (distinct.isNotEmpty()) save(distinct)
        return distinct
    }
    @Synchronized private fun captureItem(json: JSONObject) {
        val parsed = parseItem(json)
        if (parsed.isNotEmpty()) save(accounts + parsed)
    }
    @Synchronized private fun save(values: List<TransferReceiveAccount>) {
        HostEnvironment.requireWorker()
        directory.verifyAccount()
        if (!feature.isActive()) return
        val distinct = values.associateBy { it.key }.values.toList()
        require(distinct.size <= 128)
        val encoded = encode(distinct)
        require(encoded.length <= MAX_JSON)
        if (!feature.isActive()) return
        TransferAccountMetadataStore.write(host, directory.account(), encoded)
        if (feature.isActive()) accounts = distinct
    }
    private fun report() { feature.report(IllegalStateException("Transfer account capture capacity")) }

    override fun close() { accounts = emptyList() }

    companion object {
        const val DEFAULT_KEY = "default"
        const val LQT_KEY = "preset:lqt"
        const val BUSINESS_KEY = "preset:business"
        private const val MAX_JSON = 65536
        @JvmStatic fun list(context: Context, account: String): List<TransferReceiveAccount> {
            HostEnvironment.requireWorker()
            if (account.isBlank()) return emptyList()
            val raw = TransferAccountMetadataStore.read(context, account)
            if (raw.isBlank() || raw.length > MAX_JSON) return emptyList()
            return runCatching {
                val array = JSONArray(raw)
                require(array.length() <= 128)
                (0 until array.length()).mapNotNull { index ->
                    val item = array.optJSONObject(index) ?: return@mapNotNull null
                    val name = item.optString("name").trim()
                    if (name.isBlank() || name.length > 512) return@mapNotNull null
                    val type = item.optInt("accountType")
                    val subId = item.optLong("subChannelId")
                    TransferReceiveAccount("$type:$subId", name, type, subId,
                        item.optString("bindSerial"), item.optBoolean("available", true))
                }.distinctBy { it.key }
            }.getOrDefault(emptyList())
        }
        fun find(accounts: List<TransferReceiveAccount>, key: String?): TransferReceiveAccount? {
            if (key.isNullOrBlank() || key == DEFAULT_KEY) return null
            val available = accounts.filter { it.available }
            return when (key) {
                LQT_KEY -> available.firstOrNull { normalizeName(it.name).contains("零钱通") }
                BUSINESS_KEY -> available.firstOrNull {
                    val name = normalizeName(it.name)
                    name.contains("经营") || name.contains("商户")
                }
                else -> available.firstOrNull { it.key == key }
            }
        }
        private fun parseItem(json: JSONObject): List<TransferReceiveAccount> {
            if (!json.has("recv_channel_type") || !json.has("recv_channel_name")) return emptyList()
            val type = json.optInt("recv_channel_type", 0)
            val name = json.optString("recv_channel_name").trim()
            if (name.isBlank()) return emptyList()
            require(name.length <= 256)
            val available = json.optInt("recv_channel_avail_state", 1) == 1
            val bindSerial = json.optString("bind_serial")
            require(bindSerial.length <= 1024)
            val subInfo = json.optJSONObject("sub_recv_channel_info")
            val defaultSubId = subInfo?.optLong("default_sub_recv_channel_id", 0L) ?: 0L
            return buildList {
                add(TransferReceiveAccount("$type:$defaultSubId", name, type, defaultSubId, bindSerial, available))
                val subList = subInfo?.optJSONArray("sub_recv_channel_list")
                if (subList != null) {
                    require(subList.length() <= 127)
                    for (index in 0 until subList.length()) {
                        val sub = subList.optJSONObject(index) ?: continue
                        val subId = sub.optLong("id", 0L)
                        val subName = sub.optString("name").trim()
                        if (subName.isBlank()) continue
                        require(subName.length <= 256)
                        add(TransferReceiveAccount("$type:$subId", "$name · $subName".take(512), type, subId, bindSerial, available))
                    }
                }
            }
        }
        private fun normalizeName(value: String): String = value.replace(" ", "").trim()
        private fun encode(accounts: List<TransferReceiveAccount>): String = JSONArray().apply {
            accounts.forEach { account -> put(JSONObject().apply {
                put("name", account.name); put("accountType", account.accountType)
                put("subChannelId", account.subChannelId); put("bindSerial", account.bindSerial)
                put("available", account.available)
            }) }
        }.toString()
    }
}
