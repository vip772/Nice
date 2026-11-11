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
    fun detachHost() { host = null }
    private var reloadPending = false
    private val store = ConfigStore(application)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cleared = false
    private val worker = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { task -> Thread(task, "Nice-settings") }, ThreadPoolExecutor.AbortPolicy()).apply {
        allowCoreThreadTimeOut(true)
    }

    init { reload() }

    private fun operate(success: String, blocking: Boolean = true, status: Boolean = blocking, action: () -> Unit) {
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
    // Decode on the existing bounded worker; playback and cleanup belong to the UI thread.
    private var ringtonePreview: android.media.Ringtone? = null
    private val previewGeneration = java.util.concurrent.atomic.AtomicLong()
    private val stopPreview = Runnable { stopPaymentRingtone() }
    fun previewPaymentRingtone(reference: String) {
        stopPaymentRingtone()
        val generation = previewGeneration.get()
        try {
            worker.execute {
                val application = getApplication<Application>()
                val uri = when {
                    reference.startsWith(com.nice.mm.runtime.config.PaymentMediaStore.PREFIX) ->
                        com.nice.mm.runtime.config.PaymentMediaStore.uriForReference(reference)
                    reference.isBlank() -> android.media.RingtoneManager.getDefaultUri(android.media.RingtoneManager.TYPE_NOTIFICATION)
                    else -> Uri.parse(reference)
                }
                val loaded = runCatching { android.media.RingtoneManager.getRingtone(application, uri) }.getOrNull()
                if (!main.post {
                    if (cleared || generation != previewGeneration.get()) {
                        runCatching { loaded?.stop() }
                    } else {
                        ringtonePreview = loaded
                        runCatching { loaded?.play() }
                        main.postDelayed(stopPreview, 3500)
                    }
                }) runCatching { loaded?.stop() }
            }
        } catch (_: RejectedExecutionException) { }
    }
    fun stopPaymentRingtone() {
        previewGeneration.incrementAndGet()
        main.removeCallbacks(stopPreview)
        runCatching { ringtonePreview?.stop() }
        ringtonePreview = null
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
        stopPaymentRingtone()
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
