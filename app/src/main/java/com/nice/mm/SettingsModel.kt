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
    fun <T : Any> update(key: com.nice.mm.core.config.SettingKey<T>, value: T) = operate("设置已保存") {
        require(key.accepts(value))
        store.update(key.id(), value)
        host?.send(0, Bundle())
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
    private var reloadPending = false
    private val store = ConfigStore(application)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cleared = false
    private val worker = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { task -> Thread(task, "Nice-settings") }, ThreadPoolExecutor.AbortPolicy()).apply {
        allowCoreThreadTimeOut(true)
    }

    init { reload() }

    private fun operate(success: String, action: () -> Unit) {
        if (busy || cleared) return
        busy = true
        try {
            worker.execute {
                try {
                    action()
                    val configuration = store.read()
                    val activeFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
                    val enabled = configuration[ConfigSchema.LOGGING_ENABLED.id()] == true
                    val snapshot = getApplication<Application>().contentResolver
                        .call(ConfigStore.URI, "status", null, null) ?: error("诊断读取失败")
                    check(snapshot.getBoolean("ok")) { "诊断读取失败" }
                    if (!cleared) main.post {
                        if (!cleared) {
                            this.configuration = configuration
                            enabledFeatures = activeFeatures
                            diagnostics = snapshot
                            loggingEnabled = enabled
                            message = success
                            busy = false
                            drainReload()
                        }
                    }
                } catch (_: Exception) {
                    if (!cleared) main.post {
                        if (!cleared) { message = "操作失败，文件可能损坏或无法访问，请检查后重试。"; busy = false; drainReload() }
                    }
                }
            }
        } catch (_: RejectedExecutionException) { busy = false; message = "任务已停止" }
    }

    fun connectionFailed() { message = "宿主连接授权失败，请检查微信安装状态后重新从微信入口打开。" }
    private fun drainReload() {
        if (reloadPending) { reloadPending = false; reload() }
    }
    fun reload() {
        if (busy) { reloadPending = true; return }
        operate("") { store.read() }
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
        cleared = true
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
    }
}
