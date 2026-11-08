package com.nice.mm

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.runtime.config.ConfigStore
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit
import java.util.concurrent.RejectedExecutionException
import android.os.Handler
import android.os.Looper

/** Application-only worker; never retains an Activity or document callback. */
class SettingsModel(application: Application) : AndroidViewModel(application) {
    var values: Map<String, Any> by mutableStateOf(emptyMap())
        private set
    var message by mutableStateOf("正在读取配置")
        private set
    var hostStatus by mutableStateOf("尚无本次设置进程的宿主读取记录")
        private set
    var busy by mutableStateOf(false)
        private set
    var healthy by mutableStateOf(false)
        private set
    private val store = ConfigStore(application)
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var cleared = false
    private val worker = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { task -> Thread(task, "Nice-settings") }, ThreadPoolExecutor.AbortPolicy()).apply {
        allowCoreThreadTimeOut(true)
    }
    init { runOperation("配置已读取") { store.read() } }
    private fun runOperation(success: String, operation: () -> Map<String, Any>) {
        if (busy || cleared) return
        busy = true
        try {
            worker.execute {
                try {
                    val result = operation()
                    val status = getApplication<Application>().contentResolver.call(ConfigStore.URI, "status", null, null)
                    val seen = status?.getLong("lastSeen") ?: 0L
                    val host = if (seen > 0L) "微信已读取配置；版本码 ${status?.getLong("version")}。记录距今 ${(android.os.SystemClock.elapsedRealtime() - seen) / 1000} 秒，并非持续在线证明。"
                        else "尚无本次设置进程的宿主读取记录"
                    main.post { if (!cleared) { values = result; hostStatus = host; healthy = true; message = success; busy = false } }
                } catch (_: Exception) {
                    main.post { if (!cleared) {
                        healthy = false; message = "操作失败，请检查文件或重试；可使用重置恢复默认安全状态。"; busy = false
                    } }
                }
            }
        } catch (_: RejectedExecutionException) { busy = false; message = "任务已停止" }
    }
    fun update(id: String, enabled: Boolean) = runOperation("配置已保存；已发送变更通知，宿主接收待验证") {
        store.update(id, enabled); store.read()
    }
    fun reload() = runOperation("配置已重新读取") { store.read() }
    fun reset() = runOperation("已重置：模块关闭，安全模式开启") { store.reset(); store.read() }
    fun export(uri: Uri) = runOperation("备份导出成功") {
        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use { store.exportBackup(it) }
            ?: error("无法打开文件")
        store.read()
    }
    fun restore(uri: Uri) = runOperation("恢复成功；模块保持关闭，安全模式开启") {
        getApplication<Application>().contentResolver.openInputStream(uri)?.use { store.restore(it) }
            ?: error("无法打开文件")
        store.read()
    }
    override fun onCleared() {
        cleared = true
        worker.shutdownNow()
        main.removeCallbacksAndMessages(null)
    }
}