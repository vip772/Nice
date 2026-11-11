package com.nice.mm

import android.app.Application
import android.net.Uri
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.FeatureCatalog
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Application-only background owner. No Activity, view or document stream is retained. */
class SettingsModel(application: Application) : AndroidViewModel(application) {
    var configuration by mutableStateOf<Map<String, Any>>(ConfigStore.SCHEMA.defaults())
        private set
    fun <T : Any> value(key: com.nice.mm.core.config.SettingKey<T>): T =
        key.type().cast(configuration[key.id()]) ?: key.defaultValue()
    fun <T : Any> update(key: com.nice.mm.core.config.SettingKey<T>, value: T, deferred: Boolean = false) {
        if (cleared || busy) return
        require(key.accepts(value))
        pendingUpdates[key.id()] = value
        configuration = configuration + (key.id() to value)
        enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
        if (deferred) {
            deferredWrite = true
            main.removeCallbacks(commitEdits)
            main.postDelayed(commitEdits, 400)
        } else flushEdits()
    }
    private var deferredWrite = false
    private val commitEdits = Runnable { flushEdits() }
    fun flushEdits() {
        main.removeCallbacks(commitEdits)
        deferredWrite = false
        drainUpdates()
    }
    // Main-thread state; repeated changes to one key coalesce while a write is running.
    private val pendingUpdates = linkedMapOf<String, Any>()
    private var confirmedConfiguration = ConfigStore.SCHEMA.defaults()
    private var operating = false
    private var loaded = false
    private fun drainUpdates() {
        if (operating || cleared || deferredWrite || pendingUpdates.isEmpty()) return
        val batch = pendingUpdates.toMap()
        pendingUpdates.clear()
        operate("", blocking = false) {
            store.updateAll(batch)
            // A committed setting remains valid if the host connection has closed.
            try { host?.send(0, Bundle()) } catch (_: RuntimeException) { }
        }
    }
    var enabledFeatures by mutableStateOf<List<FeatureCatalog.Entry>>(emptyList())
        private set
    val enabledFeatureCount: Int
        get() = enabledFeatures.size
    var loggingEnabled by mutableStateOf(false)
        private set
    var diagnostics by mutableStateOf(Bundle())
        private set
    var message by mutableStateOf("")
        private set
    var busy by mutableStateOf(false)
        private set
    private var host: android.os.ResultReceiver? = null
    fun attachHost(receiver: android.os.ResultReceiver) { host = receiver }
    fun detachHost() { host = null; clearPaymentContacts(); cancelTransferAccounts(); transferAccountChoices = emptyList() }
    private var reloadPending = false
    private val store = ConfigStore(application)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cleared = false
    private val worker = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { task -> Thread(task, "Nice-settings") }, ThreadPoolExecutor.AbortPolicy()).apply {
        allowCoreThreadTimeOut(true)
    }

    init { reload() }

    private fun operate(success: String, blocking: Boolean = true, status: Boolean = blocking, completed: (() -> Unit)? = null, action: () -> Unit) {
        if (operating || cleared) return
        operating = true
        busy = blocking
        try {
            worker.execute {
                try {
                    action()
                    val configuration = store.read()
                    val activeFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
                    val enabled = configuration[ConfigSchema.LOGGING_ENABLED.id()] == true
                    val snapshot = if (status) getApplication<Application>().contentResolver
                        .call(ConfigStore.URI, "status", null, null) ?: error("诊断读取失败") else null
                    check(snapshot == null || snapshot.getBoolean("ok")) { "诊断读取失败" }
                    if (!cleared) main.post {
                        if (!cleared) {
                            confirmedConfiguration = configuration
                            loaded = true
                            this.configuration = configuration + pendingUpdates
                            enabledFeatures = if (pendingUpdates.isEmpty()) activeFeatures else
                                FeatureCatalog.enabled(ConfigStore.SCHEMA, this.configuration)
                            if (snapshot != null) diagnostics = snapshot
                            loggingEnabled = enabled
                            message = success
                            busy = false
                            operating = false
                            completed?.invoke()
                            drainUpdates()
                            drainReload()
                        }
                    }
                } catch (_: Exception) {
                    if (!cleared) main.post {
                        if (!cleared) {
                            configuration = confirmedConfiguration + pendingUpdates
                            enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
                            message = "操作失败，文件可能损坏或无法访问，请检查后重试。"
                            busy = false
                            operating = false
                            drainUpdates()
                            drainReload()
                        }
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            operating = false
            busy = false
            configuration = confirmedConfiguration + pendingUpdates
            enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
            message = "任务已停止"
        }
    }

    fun connectionFailed() { message = "宿主连接授权失败，请检查微信安装状态后重新从微信入口打开。" }
    private fun drainReload() {
        if (reloadPending && !operating) { reloadPending = false; reload() }
    }
    fun reload() {
        if (operating) { reloadPending = true; return }
        operate("", blocking = !loaded, status = true) { }
    }
    fun savePaymentSettings(changes: Map<String, Any>) {
        if (cleared || busy) return
        val patch = com.nice.mm.core.feature.AutoRedPacketSettings.patch(configuration, changes)
        pendingUpdates.putAll(patch)
        configuration = configuration + patch
        enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
        flushEdits()
    }
    fun saveTransferSettings(changes: Map<String, Any>) {
        if (cleared || busy) return
        val patch = com.nice.mm.core.feature.AutoTransferSettings.patch(configuration, changes)
        pendingUpdates.putAll(patch)
        configuration = configuration + patch
        enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
        flushEdits()
    }
    fun selectTransferRingtone(uri: Uri) {
        importReplyMedia(uri, 4) { reference ->
            saveTransferSettings(mapOf("transfer_notify_sound_mode" to 1, "transfer_notify_sound_uri" to reference))
        }
    }
    var transferAccountChoices by mutableStateOf<List<Pair<String, String>>>(emptyList())
        private set
    private var transferAccountsGeneration = 0L
    fun cancelTransferAccounts() { transferAccountsGeneration++; main.removeCallbacks(transferAccountsTimeout) }
    private val transferAccountsTimeout = Runnable { transferAccountsGeneration++ }
    fun loadTransferAccounts() {
        cancelTransferAccounts()
        transferAccountChoices = emptyList()
        val generation = transferAccountsGeneration
        val receiver = host ?: return
        val reply = object : android.os.ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                if (cleared || generation != transferAccountsGeneration) return
                main.removeCallbacks(transferAccountsTimeout)
                val keys = data?.getStringArrayList("keys") ?: return
                val names = data.getStringArrayList("names") ?: return
                if (code != 0 || keys.size != names.size || keys.size > 128 || keys.distinct().size != keys.size ||
                    keys.any { it.length > 128 } || names.any { it.length > 512 }) return
                transferAccountChoices = keys.indices.map { keys[it] to names[it] }
            }
        }
        main.postDelayed(transferAccountsTimeout, 10000)
        try { receiver.send(21, Bundle().apply {
            putParcelable("reply", com.nice.mm.runtime.config.ReceiverTransport.remote(reply))
        }) } catch (_: RuntimeException) { cancelTransferAccounts() }
    }
    fun importReplyMedia(uri: Uri, mode: Int, save: (String) -> Unit) {
        var reference = ""
        operate("媒体已选择", status = false, completed = { save(reference) }) {
            require(mode in 3..7)
            val app = getApplication<Application>()
            val mime = app.contentResolver.getType(uri).orEmpty()
            val expected = when (mode) { 3, 6 -> "image/"; 4 -> "audio/"; 5 -> "video/"; else -> "" }
            require(expected.isEmpty() || mime.startsWith(expected)) { "文件类型不匹配" }
            val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,10}")) } ?: "bin"
            reference = com.nice.mm.runtime.config.PaymentMediaStore(app).importDocument(app, uri, extension)
        }
    }
    fun selectPaymentRingtone(uri: Uri?, custom: Boolean) = operate("铃声已保存", status = false) {
        val application = getApplication<Application>()
        val reference = if (custom && uri != null) {
            val type = application.contentResolver.getType(uri).orEmpty()
            require(type.startsWith("audio/")) { "请选择音频文件" }
            val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(type)
                ?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,10}")) } ?: "audio"
            com.nice.mm.runtime.config.PaymentMediaStore(application).importDocument(application, uri, extension)
        } else uri?.toString().orEmpty()
        val changes = mapOf("hb_notify_sound_mode" to if (custom) 1 else 0, "hb_notify_sound_uri" to reference)
        store.updatePaymentSettings(changes)
    }
    data class PaymentContact(val id: String, val name: String, val avatar: String = "") {
        val group: Boolean get() = id.endsWith("@chatroom") || id.endsWith("@im.chatroom")
    }
    var paymentContacts by mutableStateOf<List<PaymentContact>>(emptyList())
        private set
    var paymentContactsLoading by mutableStateOf(false)
        private set
    var paymentContactsError by mutableStateOf("")
        private set
    private val avatarWorker = ThreadPoolExecutor(2, 2, 10, TimeUnit.SECONDS, ArrayBlockingQueue(32),
        { task -> Thread(task, "Nice-contact-avatar") }, ThreadPoolExecutor.AbortPolicy()).apply { allowCoreThreadTimeOut(true) }
    private val avatarCache = object : android.util.LruCache<String, android.graphics.Bitmap>(2 * 1024 * 1024) {
        override fun sizeOf(key: String, value: android.graphics.Bitmap) = value.allocationByteCount
    }
    private var avatarGeneration = 0L
    private fun clearContactAvatars() {
        avatarGeneration++
        avatarCache.evictAll()
        avatarWorker.queue.clear()
    }
    fun loadContactAvatar(contact: PaymentContact, callback: (android.graphics.Bitmap?) -> Unit): () -> Unit {
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val generation = avatarGeneration
        val key = "$contactAccount/${contact.id}/${contact.avatar}"
        val cached = avatarCache.get(key)
        if (cached != null) callback(cached)
        else if (contact.avatar.isNotEmpty()) try {
            avatarWorker.execute {
                val image = runCatching { ContactAvatarDecoder.load(contact.avatar) { active.get() && !cleared } }.getOrNull()
                main.post {
                    if (!cleared && generation == avatarGeneration && active.get()) {
                        if (image != null) avatarCache.put(key, image)
                        callback(image)
                    }
                }
            }
        } catch (_: RejectedExecutionException) { /* Visible row keeps its placeholder under load. */ }
        return { active.set(false) }
    }
    private var contactAccount = ""
    private var contactCachedAt = 0L
    private var cachedContacts: List<PaymentContact> = emptyList()
    private var contactGeneration = 0L
    fun cancelPaymentContacts() {
        contactGeneration++
        main.removeCallbacks(contactTimeout)
        paymentContactsLoading = false
    }
    private val contactIds = HashSet<String>()
    private val contactTimeout = Runnable {
        contactGeneration++
        paymentContactsLoading = false
        paymentContactsError = "好友与群聊读取超时，请重试"
    }
    fun clearPaymentContacts() {
        contactGeneration++
        main.removeCallbacks(contactTimeout)
        paymentContactsLoading = false
        paymentContacts = emptyList()
        contactAccount = ""
        cachedContacts = emptyList()
        contactCachedAt = 0L
        clearContactAvatars()
        contactIds.clear()
        paymentContactsError = ""
    }
    fun loadPaymentContacts(force: Boolean = false) {
        cancelPaymentContacts()
        paymentContactsError = ""
        contactIds.clear()
        val staged = ArrayList<PaymentContact>()
        val previous = cachedContacts
        paymentContacts = emptyList()
        val generation = contactGeneration
        val receiver = host
        if (receiver == null) { paymentContactsError = "微信连接不可用，请从微信重新进入"; return }
        paymentContactsLoading = true
        fun page(offset: Int, account: String) {
            main.removeCallbacks(contactTimeout)
            main.postDelayed(contactTimeout, 10000)
            val reply = object : android.os.ResultReceiver(main) {
                override fun onReceiveResult(code: Int, data: Bundle?) {
                    if (cleared || generation != contactGeneration) return
                    main.removeCallbacks(contactTimeout)
                    val ids = data?.getStringArrayList("ids")
                    val names = data?.getStringArrayList("names")
                    val avatars = data?.getStringArrayList("avatars")
                    val identity = data?.getString("account").orEmpty()
                    val malformed = ids == null || names == null || avatars == null || avatars.size != ids.size || avatars.any { it.length > 4096 } || ids.size != names.size || ids.size > 20 ||
                        ids.any { it.isBlank() || it.length > 512 } || names.any { it.length > 256 } ||
                        ids.distinct().size != ids.size || ids.any { it in contactIds }
                    if (code != 0 || malformed || identity.isBlank() ||
                        (account.isNotEmpty() && account != identity)) {
                        paymentContactsLoading = false
                        paymentContactsError = "好友与群聊读取失败，请重试"
                        return
                    }
                    if (contactAccount != identity) {
                        paymentContacts = emptyList()
                        clearContactAvatars()
                        contactCachedAt = 0L
                        contactAccount = identity
                    }
                    contactIds.addAll(ids)
                    staged.addAll(ids.indices.map { PaymentContact(ids[it], names[it], avatars[it]) })
                    if (data.getBoolean("more") && staged.size < 20000) page(offset + ids.size, identity)
                    else {
                        paymentContactsLoading = false
                        cachedContacts = staged.toList()
                        paymentContacts = cachedContacts
                        contactCachedAt = android.os.SystemClock.elapsedRealtime()
                        if (data.getBoolean("more")) paymentContactsError = "列表超过20000项，未全部加载"
                    }
                }
            }
            try { receiver.send(20, Bundle().apply {
                putInt("offset", offset)
                putString("account", account)
                putParcelable("reply", com.nice.mm.runtime.config.ReceiverTransport.remote(reply))
            }) } catch (_: RuntimeException) {
                main.removeCallbacks(contactTimeout)
                paymentContactsLoading = false
                paymentContactsError = "微信连接不可用，请重新进入"
            }
        }
        val check = object : android.os.ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                if (cleared || generation != contactGeneration) return
                main.removeCallbacks(contactTimeout)
                val account = data?.getString("account").orEmpty()
                if (code != 0 || account.isBlank()) {
                    cachedContacts = emptyList()
                    contactCachedAt = 0L
                    clearContactAvatars()
                    paymentContactsLoading = false
                    paymentContactsError = "账户校验失败，请重试"
                    paymentContacts = emptyList()
                    return
                }
                val sameAccount = account == contactAccount
                if (!sameAccount) {
                    paymentContacts = emptyList(); cachedContacts = emptyList(); clearContactAvatars(); contactCachedAt = 0L
                    contactAccount = account
                }
                if (sameAccount) paymentContacts = previous
                if (!force && contactCachedAt > 0 && android.os.SystemClock.elapsedRealtime() - contactCachedAt < 300000) {
                    paymentContactsLoading = false
                } else page(0, account)
            }
        }
        main.postDelayed(contactTimeout, 10000)
        try { receiver.send(20, Bundle().apply {
            putBoolean("identityOnly", true)
            putParcelable("reply", com.nice.mm.runtime.config.ReceiverTransport.remote(check))
        }) } catch (_: RuntimeException) {
            cancelPaymentContacts(); paymentContacts = emptyList(); paymentContactsError = "微信连接不可用"
        }
    }
    fun resetPaymentStatistics() = operate("红包统计已清零", status = false) {
        store.resetPaymentStatistics()
    }
    fun export(uri: Uri) = operate("配置导出成功") {
        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use(store::exportBackup)
            ?: error("无法打开文件")
    }
    fun updateLoggingEnabled(enabled: Boolean) = operate(if (enabled) "日志已开启" else "日志已关闭") {
        store.update(ConfigSchema.LOGGING_ENABLED.id(), enabled)
    }
    fun clearLogs() = operate("日志已清空") {
        val result = getApplication<Application>().contentResolver
            .call(ConfigStore.URI, "clear-logs", null, null) ?: error("日志清空失败")
        check(result.getBoolean("ok")) { "日志清空失败" }
    }
    fun exportLogs(uri: Uri) = operate("日志导出成功") {
        val snapshot = getApplication<Application>().contentResolver
            .call(ConfigStore.URI, "status", null, null) ?: error("日志读取失败")
        check(snapshot.getBoolean("ok")) { "日志读取失败" }
        val content = snapshot.getStringArrayList("logs").orEmpty().joinToString("\n", postfix = "\n")
        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.bufferedWriter(Charsets.UTF_8)?.use {
            it.write(content)
        } ?: error("无法打开导出文件")
    }
    fun restore(uri: Uri) = operate("配置导入成功，已移除的历史选项不会恢复。") {
        getApplication<Application>().contentResolver.openInputStream(uri)?.use(store::restore)
            ?: error("无法打开文件")
    }
    override fun onCleared() {
        clearPaymentContacts()
        cancelTransferAccounts()
        avatarWorker.shutdownNow()
        // Preserve the final edit even if the Activity closes before the debounce or
        // while an older write is running. The worker only retains Application data.
        main.removeCallbacks(commitEdits)
        val finalBatch = pendingUpdates.toMap()
        pendingUpdates.clear()
        cleared = true
        if (finalBatch.isNotEmpty()) {
            val finalStore = store
            val finalHost = host
            worker.execute {
                try {
                    finalStore.updateAll(finalBatch)
                    try { finalHost?.send(0, Bundle()) } catch (_: RuntimeException) { }
                } catch (_: Exception) { /* UI owner has closed; committed settings remain intact. */ }
            }
        }
        worker.shutdown()
        main.removeCallbacksAndMessages(null)
    }
}
