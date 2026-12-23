package com.nice.mm

import android.app.Application
import android.net.Uri
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.referentialEqualityPolicy
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import com.nice.mm.core.license.OfflineLicenseDeadline
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.license.OfflineLicenseClient
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.ScriptPluginSettings
import com.nice.mm.core.feature.CustomFriendAvatarSettings as CustomAvatarSettings
import com.nice.mm.core.feature.CustomNotificationSettings as NotificationSettings
import com.nice.mm.runtime.plugin.PluginProtocol
import com.nice.mm.core.feature.FeatureCatalog
import com.nice.mm.contacts.ContactDirectory
import com.nice.mm.contacts.ContactDirectoryDispatch
import com.nice.mm.contacts.ContactDirectoryState
import com.nice.mm.contacts.ContactSnapshotStore
import com.nice.mm.contacts.PaymentContact
import com.nice.mm.contacts.ReceiverContactDirectoryTransport
import java.util.concurrent.ArrayBlockingQueue
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.ThreadPoolExecutor
import java.util.concurrent.TimeUnit

/** Application-only background owner. No Activity, view or document stream is retained. */
class SettingsModel(application: Application) : AndroidViewModel(application) {
    var licenseChecked by mutableStateOf(false)
        private set
    var licenseAuthorized by mutableStateOf(false)
        private set
    var licenseDeviceId by mutableStateOf("")
        private set
    var licenseHostVersion by mutableStateOf("")
        private set
    var licenseActivatedAt by mutableLongStateOf(0L)
        private set
    var licenseExpiresAt by mutableLongStateOf(0L)
        private set
    var licenseFailure by mutableStateOf("UNAVAILABLE")
        private set
    var licenseBusy by mutableStateOf(false)
        private set
    var licenseMessage by mutableStateOf("")
        private set
    private var licenseExpiryRefresh: Runnable? = null
    private var licenseDeadlineElapsed by mutableLongStateOf(0L)
    val licenseIsActive: Boolean
        get() = OfflineLicenseDeadline.active(
            licenseAuthorized, licenseDeadlineElapsed, android.os.SystemClock.elapsedRealtime())
    var configuration by mutableStateOf<Map<String, Any>>(ConfigStore.SCHEMA.defaults())
        private set
    var monetTheme by mutableStateOf<MonetUiTheme.Snapshot?>(null)
        private set
    var monetThemeResolved by mutableStateOf(false)
        private set

    fun resetMessageDetails() {
        if (cleared || busy) return
        val defaults = com.nice.mm.core.feature.MessageDetailsSettings.ALL_SETTINGS.associate { it.id() to it.defaultValue() }
        pendingUpdates.putAll(defaults)
        configuration = configuration + defaults
        enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
        flushEdits()
    }

    fun resetMonet() {
        updateAll(com.nice.mm.core.feature.MonetSettings.defaults())
    }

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
    /** Queue host cleanup; records remain intact until the host confirms its own work. */
    fun requestSnsFakeClear(id: String, reset: Boolean) {
        if (cleared || busy) return
        val keys = com.nice.mm.core.feature.SnsFakeSettings.keys(id)
        val token = value(keys.clear())
        if (token == Int.MAX_VALUE) {
            message = "清理请求编号已达上限，未写入新请求。"
            return
        }
        val settings = when (id) {
            com.nice.mm.core.feature.SnsFakeSettings.LIKE_ID -> com.nice.mm.core.feature.SnsFakeSettings.LIKE_SETTINGS
            com.nice.mm.core.feature.SnsFakeSettings.COMMENT_ID -> com.nice.mm.core.feature.SnsFakeSettings.COMMENT_SETTINGS
            else -> com.nice.mm.core.feature.SnsFakeSettings.FORWARD_SETTINGS
        }
        val changes = linkedMapOf<com.nice.mm.core.config.SettingKey<*>, Any>()
        if (reset) settings.filter { it != keys.records() && it != keys.clear() }
            .forEach { changes[it] = it.defaultValue() }
        changes[keys.clear()] = token + 1
        updateAll(changes)
    }

    /** Publish related settings together so every queued write sees the complete patch. */
    fun updateAll(changes: Map<com.nice.mm.core.config.SettingKey<*>, Any>) {
        if (cleared || busy || changes.isEmpty()) return
        val patch = linkedMapOf<String, Any>()
        changes.forEach { (key, value) ->
            require(key.accepts(value))
            patch[key.id()] = value
        }
        pendingUpdates.putAll(patch)
        configuration = configuration + patch
        enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
        flushEdits()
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
        val snsCleanup = listOf(
            com.nice.mm.core.feature.SnsFakeSettings.LIKE_CLEAR_REQUEST,
            com.nice.mm.core.feature.SnsFakeSettings.COMMENT_CLEAR_REQUEST,
            com.nice.mm.core.feature.SnsFakeSettings.FORWARD_CLEAR_REQUEST,
        ).any { it.id() in batch }
        operate(if (snsCleanup) "清理请求已写入，等待微信处理；此提示不代表清理完成。" else "", blocking = false) {
            store.updateAll(batch)
            // A committed setting remains valid if the host connection has closed.
            try { host?.send(0, Bundle()) } catch (_: RuntimeException) { }
            if (batch.keys.any { it == ScriptPluginSettings.ENABLED.id() || it == ScriptPluginSettings.SELECTED.id() }) main.post {
                pluginRefreshPending = true
                drainPluginRefresh()
            }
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
    var diagnosticsUnavailable by mutableStateOf(false)
        private set
    var message by mutableStateOf("")
        private set
    var hostConnectionUnavailable by mutableStateOf(false)
        private set
    var hostConnectionRetrying by mutableStateOf(false)
        private set
    var busy by mutableStateOf(false)
        private set
    var pluginSnapshot by mutableStateOf(Bundle())
        private set
    var pluginBusy by mutableStateOf(false)
        private set
    var pluginSettingsReturn by mutableStateOf(false)
        private set
    private var pluginVisible = false
    private var pluginForeground = false
    private val pluginClient = android.os.Binder()
    private var pluginAction = 0
    private var pluginWatch = ""
    private var pluginRefreshPending = false
    private var pluginDeletePending: String? = null
    private var pluginDeleted: String? = null
    var pluginShare by mutableStateOf<android.app.PendingIntent?>(null)
        private set

    fun pluginsVisible(visible: Boolean) {
        pluginVisible = visible
        if (visible) { pluginRefreshPending = true; drainPluginRefresh() }
        else { pluginSettingsReturn = false; stopPluginWatch(); releasePluginShare() }
    }
    fun pluginsResumed() {
        pluginForeground = true
        if (pluginVisible) { pluginRefreshPending = true; drainPluginRefresh() }
    }
    private fun stopPluginWatch() {
        val watch = pluginWatch
        pluginWatch = ""
        if (pluginAction == PluginProtocol.LIST && pluginBusy) {
            pluginSequence++
            pluginTimeout?.let(main::removeCallbacks)
            pluginTimeout = null
            pluginBusy = false
        }
        if (watch.isEmpty()) return
        try { host?.send(22, Bundle().apply {
            putInt("action", PluginProtocol.UNWATCH); putString("watch", watch)
            putParcelable("reply", com.nice.mm.runtime.config.ReceiverTransport.remote(object : android.os.ResultReceiver(null) {}))
        }) } catch (_: RuntimeException) { }
    }
    private fun drainPluginRefresh() {
        if (operating || pendingUpdates.isNotEmpty() || pluginBusy || cleared) return
        pluginDeleted?.let { id ->
            pluginDeleted = null
            val key = ScriptPluginSettings.ORDER
            val order = value(key).split("\n").filter { it.isNotEmpty() && it != id }
            update(key, ScriptPluginSettings.order(order))
            return
        }
        pluginDeletePending?.let { id ->
            pluginDeletePending = null
            pluginRequest(PluginProtocol.DELETE, id)
            return
        }
        if (!pluginRefreshPending || !pluginVisible || !pluginForeground) return
        pluginRefreshPending = false
        pluginRequest()
    }
    private var pluginSequence = 0L
    private var pluginTimeout: Runnable? = null
    private fun pluginRequest(action: Int = PluginProtocol.LIST, id: String = "") {
        if (cleared || pluginBusy) return
        val receiver = host ?: run { message = "微信连接已断开，请从微信重新进入 Nice。"; return }
        stopPluginWatch()
        val sequence = ++pluginSequence
        val watch = if (action == PluginProtocol.LIST) java.util.UUID.randomUUID().toString() else ""
        pluginWatch = watch
        pluginAction = action
        pluginBusy = true
        val timeout = Runnable {
            if (sequence == pluginSequence) {
                pluginBusy = false; pluginTimeout = null
                message = "插件操作超时，返回页面后可重新获取状态。"
                pluginSequence++; stopPluginWatch(); drainPluginRefresh()
            }
        }
        pluginTimeout = timeout
        main.postDelayed(timeout, if (action == PluginProtocol.LIST) 5000 else 30000)
        val reply = object : android.os.ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                if (cleared || sequence != pluginSequence || watch.isNotEmpty() && watch != pluginWatch) {
                    discardPluginShare(data)
                    return
                }
                main.removeCallbacks(timeout); pluginTimeout = null; pluginBusy = false
                if (code == 0 && data != null) {
                    if (action == PluginProtocol.SHARE) {
                        @Suppress("DEPRECATION")
                        val launch = data.getParcelable<android.app.PendingIntent>("share")
                        if (launch != null && pluginVisible && pluginForeground) pluginShare = launch
                        else {
                            launch?.cancel()
                            message = "分享页面已关闭，可返回后重试。"
                        }
                    } else if (action == PluginProtocol.OPEN_SETTINGS) {
                        if (pluginVisible && pluginForeground) {
                            pluginSettingsReturn = true
                            return
                        }
                    } else {
                        if (data.containsKey("plugins")) pluginSnapshot = data
                        if (action == PluginProtocol.DELETE) { pluginDeleted = id; message = "插件已删除" }
                    }
                } else message = when (code) {
                    2 -> "插件任务繁忙，请稍后重新进入页面。"
                    3 -> "插件资源尚未释放，文件未删除，请稍后重试。"
                    4 -> "插件文件删除未完成，请检查目录权限后重试。"
                    5 -> "分享临时文件已达容量上限，请稍后再试。"
                    PluginProtocol.SETTINGS_UNAVAILABLE -> "插件未运行或没有可用的设置入口。"
                    else -> "插件操作失败，请检查运行日志、目录与分享容量。"
                }
                if (action != PluginProtocol.LIST) pluginRefreshPending = true
                drainPluginRefresh()
            }
        }
        val data = Bundle().apply {
            putInt("action", action); putString("id", id); putString("watch", watch)
            putBinder("client", pluginClient)
            putParcelable("reply", com.nice.mm.runtime.config.ReceiverTransport.remote(reply))
        }
        try { receiver.send(22, data) } catch (_: RuntimeException) {
            main.removeCallbacks(timeout); pluginTimeout = null; pluginBusy = false
            pluginSequence++; stopPluginWatch(); message = "插件连接不可用。"
        }
    }
    fun setPluginSelected(id: String, enabled: Boolean) {
        val key = ScriptPluginSettings.SELECTED
        val ids = ScriptPluginSettings.selected(value(key)).toMutableSet()
        if (enabled) ids.add(id) else ids.remove(id)
        update(key, ScriptPluginSettings.selection(ids))
    }
    fun movePlugin(id: String, direction: Int) {
        if (pluginBusy || direction != -1 && direction != 1) return
        @Suppress("DEPRECATION")
        val available = pluginSnapshot.getParcelableArrayList<Bundle>("plugins").orEmpty().map { it.getString("id", "") }
        val key = ScriptPluginSettings.ORDER
        val order = ScriptPluginSettings.displayOrder(value(key), available).toMutableList()
        val index = order.indexOf(id)
        if (index < 0 || index + direction !in order.indices) return
        java.util.Collections.swap(order, index, index + direction)
        update(key, ScriptPluginSettings.order(order))
    }
    fun deletePlugin(id: String) {
        if (pluginBusy || busy || pluginDeletePending != null || !ScriptPluginSettings.validId(id)) return
        pluginDeletePending = id
        setPluginSelected(id, false)
        drainPluginRefresh()
    }
    fun sharePlugin(id: String) { if (!busy && !operating) pluginRequest(PluginProtocol.SHARE, id) }
    fun openPluginSettings(id: String) {
        if (!busy && !operating && pluginVisible && pluginForeground && ScriptPluginSettings.validId(id))
            pluginRequest(PluginProtocol.OPEN_SETTINGS, id)
    }
    fun consumePluginSettingsReturn(): Boolean {
        val requested = pluginSettingsReturn
        pluginSettingsReturn = false
        return requested && pluginVisible && pluginForeground && !cleared
    }
    fun pluginShareConsumed(success: Boolean) {
        if (!success) pluginShare?.cancel()
        pluginShare = null
        message = if (success) "请在微信选择好友并确认发送。" else "微信分享页打开失败，请重新尝试。"
    }
    private fun discardPluginShare(data: Bundle?) {
        @Suppress("DEPRECATION")
        val launch = data?.getParcelable<android.app.PendingIntent>("share")
        launch?.cancel()
    }
    private fun releasePluginShare() {
        pluginShare?.cancel()
        pluginShare = null
    }
    private fun cancelPluginRequest() {
        stopPluginWatch()
        pluginSequence++; pluginTimeout?.let(main::removeCallbacks); pluginTimeout = null
        pluginBusy = false; pluginSnapshot = Bundle(); pluginRefreshPending = false; pluginSettingsReturn = false
        releasePluginShare(); pluginDeletePending = null; pluginDeleted = null
    }
    private var host: android.os.ResultReceiver? = null
    private var hostGeneration = 0L
    fun isAttachedHost(receiver: android.os.ResultReceiver): Boolean = host === receiver
    fun attachHost(receiver: android.os.ResultReceiver) {
        hostGeneration++
        cancelPluginRequest()
        hostConnectionRetrying = false
        hostConnectionUnavailable = false
        host = receiver
        contactDirectory.attach(ReceiverContactDirectoryTransport(receiver))
        notificationContactDirectory.attach(ReceiverContactDirectoryTransport(receiver, "custom_notification"))
    }
    fun requestPinnedGroupPage(data: Bundle): Boolean {
        val receiver = host ?: return false
        return try { receiver.send(23, data); true } catch (_: RuntimeException) { false }
    }
    /** Notification member pages have their own host owner, session and budget (not pinned groups). */
    fun requestCustomNotificationGroupMembers(data: Bundle): Boolean {
        if (cleared) return false
        val receiver = host ?: return false
        return try { receiver.send(24, data); true } catch (_: RuntimeException) { false }
    }
    fun preparePaymentContacts() { contactDirectory.prepare() }
    fun detachHost() { hostGeneration++; cancelPluginRequest(); hostConnectionRetrying = false; host = null; clearPaymentContacts(); clearNotificationContacts(); cancelTransferAccounts(); transferAccountChoices = emptyList() }
    fun connectionRestored() {
        hostConnectionRetrying = false
        hostConnectionUnavailable = false
        message = ""
    }
    fun dismissConnectionWarning() { hostConnectionUnavailable = false }
    fun retryHostConnection() {
        if (cleared || hostConnectionRetrying) return
        val receiver = host ?: run { connectionFailed(); return }
        val generation = hostGeneration
        hostConnectionRetrying = true
        val reply = object : android.os.ResultReceiver(main) {
            override fun onReceiveResult(code: Int, data: Bundle?) {
                if (cleared || generation != hostGeneration || host !== receiver) return
                hostConnectionRetrying = false
                if (code == 0) { connectionRestored(); reload() } else connectionFailed()
            }
        }
        try {
            receiver.send(0, Bundle().apply {
                putParcelable("reply", com.nice.mm.runtime.config.ReceiverTransport.remote(reply))
            })
        } catch (_: RuntimeException) {
            hostConnectionRetrying = false
            connectionFailed()
        }
    }
    private val main = Handler(Looper.getMainLooper())
    private var observing = false
    private val storageChanged = Runnable { reload() }
    private val storageObserver = object : android.database.ContentObserver(main) {
        override fun onChange(selfChange: Boolean) {
            main.removeCallbacks(storageChanged)
            if (observing && !cleared) main.postDelayed(storageChanged, 120)
        }
    }
    fun startObserving() {
        if (observing || cleared) return
        val resolver = getApplication<Application>().contentResolver
        try {
            resolver.registerContentObserver(ConfigStore.URI, false, storageObserver)
            resolver.registerContentObserver(ConfigStore.STATUS_URI, false, storageObserver)
            observing = true
        } catch (_: RuntimeException) {
            try { resolver.unregisterContentObserver(storageObserver) } catch (_: RuntimeException) { }
            message = "状态监听暂不可用，重新进入页面可刷新。"
        }
    }
    fun stopObserving() {
        pluginForeground = false
        pluginSettingsReturn = false
        stopPluginWatch()
        releasePluginShare()
        if (!observing) return
        observing = false
        main.removeCallbacks(storageChanged)
        try { getApplication<Application>().contentResolver.unregisterContentObserver(storageObserver) }
        catch (_: RuntimeException) { /* Lifecycle exit must still release local work. */ }
    }
    private var reloadPending = false
    private val store = ConfigStore(application)
    @Volatile private var cleared = false
    private val worker = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(4),
        { task -> Thread(task, "Nice-settings") }, ThreadPoolExecutor.AbortPolicy()).apply {
        allowCoreThreadTimeOut(true)
    }

    init { reload(); refreshLicense() }

    /** Revoke the UI gate at the monotonic deadline before scheduling worker-side authority I/O. */
    private fun scheduleLicenseExpiry() {
        licenseExpiryRefresh?.let(main::removeCallbacks)
        licenseExpiryRefresh = null
        if (!licenseAuthorized) return
        val deadline = licenseDeadlineElapsed
        if (deadline == OfflineLicenseDeadline.PERMANENT_DEADLINE) return
        val remaining = OfflineLicenseDeadline.remaining(
            licenseAuthorized, deadline, android.os.SystemClock.elapsedRealtime())
        val callback = Runnable {
            if (cleared || licenseDeadlineElapsed != deadline) return@Runnable
            licenseAuthorized = false
            licenseDeadlineElapsed = 0L
            licenseExpiryRefresh = null
            licenseFailure = "EXPIRED"
            refreshLicense()
        }
        if (remaining > 0L && main.postDelayed(callback, remaining)) {
            licenseExpiryRefresh = callback
        } else {
            licenseAuthorized = false
            licenseDeadlineElapsed = 0L
            licenseFailure = if (remaining == 0L) "EXPIRED" else "UNAVAILABLE"
        }
    }

    /** Authorization I/O is restricted to the existing bounded settings worker. */
    fun refreshLicense() {
        if (cleared) return
        // Handler time pauses in deep sleep. Revoke synchronously when returning to the screen.
        if (licenseIsActive) {
            // Partial sleep also changes the uptime delay until the same elapsed deadline.
            scheduleLicenseExpiry()
            return
        }
        if (licenseAuthorized) {
            licenseAuthorized = false
            licenseDeadlineElapsed = 0L
            licenseFailure = "EXPIRED"
            scheduleLicenseExpiry()
        }
        if (!licenseBusy) requestLicense(null)
    }

    fun activateLicense(code: String) {
        if (cleared || licenseBusy || licenseIsActive) return
        if (code.isBlank() || code.length > OfflineLicenseClient.MAX_CODE_CHARS) return
        requestLicense(code.trim())
    }

    // The host may not have published diagnostics yet on the first unlicensed launch.
    @Suppress("DEPRECATION")
    private fun installedHostVersion(): String = try {
        getApplication<Application>().packageManager.getPackageInfo("com.tencent.mm", 0).versionName.orEmpty()
    } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
        ""
    } catch (_: RuntimeException) {
        // A failed package lookup must not leave the authorization request busy.
        ""
    }

    private fun requestLicense(code: String?) {
        licenseBusy = true
        licenseMessage = ""
        try {
            worker.execute {
                val result = try {
                    if (code == null) OfflineLicenseClient.read(getApplication())
                    else OfflineLicenseClient.install(getApplication(), code)
                } catch (_: Exception) { null }
                val hostVersion = if (code == null && result?.authorized != true) installedHostVersion() else null
                if (!cleared) main.post {
                    if (cleared) return@post
                    licenseBusy = false
                    licenseChecked = true
                    if (hostVersion != null) licenseHostVersion = hostVersion
                    licenseDeadlineElapsed = result?.deadlineElapsedMillis ?: 0L
                    licenseAuthorized = result?.authorized == true
                    if (result != null) licenseDeviceId = result.deviceId
                    licenseActivatedAt = result?.activatedAtMillis ?: 0L
                    licenseExpiresAt = result?.expiresAtMillis ?: 0L
                    licenseFailure = result?.failure ?: "UNAVAILABLE"
                    scheduleLicenseExpiry()
                    if (code != null) {
                        if (licenseIsActive) {
                            if (hostConnectionUnavailable) retryHostConnection() else reload()
                        } else {
                            licenseMessage = "授权码无效、已过期或授权服务不可用，请检查后重试。"
                        }
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            licenseBusy = false
            licenseChecked = true
            licenseAuthorized = false
            licenseDeadlineElapsed = 0L
            licenseFailure = "UNAVAILABLE"
            licenseMessage = "操作队列繁忙，请稍后重试。"
            scheduleLicenseExpiry()
        }
    }

    // Independent of configuration loading; never includes exception messages or setting values.
    private fun readDiagnostics(): Bundle? = try {
        getApplication<Application>().contentResolver
            .call(ConfigStore.URI, "status", null, null)?.takeIf { it.getBoolean("ok") }
    } catch (_: Exception) { null }

    private fun operate(
        success: String,
        blocking: Boolean = true,
        status: Boolean = blocking,
        refreshConfiguration: Boolean = true,
        completed: (() -> Unit)? = null,
        action: () -> Unit
    ) {
        if (cleared) return
        if (operating) {
            if (success.isNotBlank()) message = "已有操作正在处理，请稍后重试。"
            return
        }
        operating = true
        busy = blocking
        try {
            worker.execute {
                try {
                    action()
                    val configuration = if (refreshConfiguration) store.read() else null
                    val theme = configuration?.let {
                        try { MonetUiTheme.resolve(getApplication<Application>(), it) }
                        catch (_: RuntimeException) { null }
                    }
                    val activeFeatures = configuration?.let { FeatureCatalog.enabled(ConfigStore.SCHEMA, it) }.orEmpty()
                    val snapshot = if (status) readDiagnostics() else null
                    val statusUnavailable = status && snapshot == null
                    if (!cleared) main.post {
                        if (!cleared) {
                            if (configuration != null) {
                                monetTheme = theme
                                monetThemeResolved = true
                                confirmedConfiguration = configuration
                                loaded = true
                                if (listOf(ScriptPluginSettings.ENABLED, ScriptPluginSettings.SELECTED).any {
                                    this.configuration[it.id()] != configuration[it.id()]
                                }) pluginRefreshPending = true
                                this.configuration = configuration + pendingUpdates
                                enabledFeatures = if (pendingUpdates.isEmpty()) activeFeatures else
                                    FeatureCatalog.enabled(ConfigStore.SCHEMA, this.configuration)
                                loggingEnabled = configuration[ConfigSchema.LOGGING_ENABLED.id()] == true
                            }
                            if (snapshot != null) {
                                if (diagnostics.getString("feature.script_plugins") != snapshot.getString("feature.script_plugins"))
                                    pluginRefreshPending = true
                                diagnostics = snapshot
                            }
                            if (status) diagnosticsUnavailable = statusUnavailable
                            message = when {
                                statusUnavailable && success.isBlank() -> "配置已刷新；运行状态暂不可用。"
                                statusUnavailable -> "$success；运行状态暂不可用。"
                                else -> success
                            }
                            busy = false
                            operating = false
                            completed?.invoke()
                            drainUpdates()
                            drainReload()
                            drainPluginRefresh()
                        }
                    }
                } catch (_: Exception) {
                    val snapshot = if (refreshConfiguration) readDiagnostics() else null
                    if (!cleared) main.post {
                        if (!cleared) {
                            if (snapshot != null) diagnostics = snapshot
                            if (refreshConfiguration) diagnosticsUnavailable = snapshot == null
                            monetThemeResolved = true
                            pluginDeletePending = null
                            configuration = confirmedConfiguration + pendingUpdates
                            enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
                            message = if (!refreshConfiguration)
                                "操作失败，文件可能损坏或无法访问，请检查后重试。"
                            else if (snapshot != null)
                                "配置操作失败，可能为格式不兼容、文件损坏或存储不可用；已有配置未重置，已读取可用运行状态。"
                            else "配置操作失败，可能为格式不兼容、文件损坏或存储不可用；已有配置未重置，运行状态也暂不可用。"
                            busy = false
                            operating = false
                            drainUpdates()
                            drainReload()
                            drainPluginRefresh()
                        }
                    }
                }
            }
        } catch (_: RejectedExecutionException) {
            monetThemeResolved = true
            operating = false
            busy = false
            pluginDeletePending = null
            configuration = confirmedConfiguration + pendingUpdates
            enabledFeatures = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
            message = "任务已停止"
        }
    }

    fun connectionFailed() {
        hostConnectionRetrying = false
        hostConnectionUnavailable = true
        message = "Nice 尚未连上微信配置；设置不会被清除，可重试连接或返回微信后重新打开。"
    }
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
    var homeCities by mutableStateOf<List<com.nice.mm.runtime.host.home.HomeCitySearch.City>>(emptyList())
        private set
    var homeCitiesLoading by mutableStateOf(false)
        private set
    private var homeCitiesGeneration = 0L
    fun cancelHomeCities() { homeCitiesGeneration++; homeCitiesLoading = false }
    fun searchHomeCities(query: String) {
        if (cleared || homeCitiesLoading || query.isBlank()) return
        val ticket = ++homeCitiesGeneration
        homeCitiesLoading = true
        homeCities = emptyList()
        try { contactWorker.execute {
            val result = runCatching { com.nice.mm.runtime.host.home.HomeCitySearch.search(query.take(80)) }
            main.post {
                if (!cleared && ticket == homeCitiesGeneration) {
                    homeCitiesLoading = false
                    homeCities = result.getOrDefault(emptyList())
                    if (homeCities.isEmpty()) message = if (result.isFailure) "城市查询暂不可用，请稍后重试。" else "未找到城市，可尝试拼音或英文名称。"
                }
            }
        } } catch (_: RejectedExecutionException) { homeCitiesLoading = false; message = "查询繁忙，请稍后重试。" }
    }
    /** All notification text edits compare their opened snapshot before committing on the worker. */
    fun saveCustomNotification(
        key: com.nice.mm.core.config.SettingKey<String>,
        expected: String,
        encoded: String,
        completed: () -> Unit,
    ): Boolean {
        require(key in listOf(NotificationSettings.RULES, NotificationSettings.DEFAULT_PRIVATE, NotificationSettings.DEFAULT_GROUP, NotificationSettings.DEFAULT_OFFICIAL))
        require(key.accepts(encoded))
        if (cleared || busy || operating || pendingUpdates.isNotEmpty()) {
            message = "已有设置正在保存，请稍后重试。"
            return false
        }
        operate("通知规则已保存", status = false, completed = completed) {
            check(store.updateCustomNotification(key, expected, encoded)) { "Notification configuration changed" }
            try { host?.send(0, Bundle()) } catch (_: RuntimeException) { }
        }
        return true
    }

    /** Import only on an explicit rule save, then commit its complete JSON in one atomic update. */
    fun saveCustomNotificationRingtone(
        key: com.nice.mm.core.config.SettingKey<String>,
        expected: String,
        encoded: String,
        talker: String?,
        uri: Uri,
        completed: () -> Unit,
    ): Boolean {
        require(key in listOf(NotificationSettings.RULES, NotificationSettings.DEFAULT_PRIVATE, NotificationSettings.DEFAULT_GROUP, NotificationSettings.DEFAULT_OFFICIAL))
        require(key.accepts(encoded))
        if (cleared || busy || operating || pendingUpdates.isNotEmpty()) {
            message = "已有设置正在保存，请稍后重试。"
            return false
        }
        operate("通知规则已保存", status = false, completed = completed) {
            val app = getApplication<Application>()
            check(store.read()[key.id()] == expected) { "Notification configuration changed" }
            val mime = app.contentResolver.getType(uri).orEmpty()
            require(mime.startsWith("audio/"))
            val extension = android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                ?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,10}")) } ?: "audio"
            val reference = com.nice.mm.runtime.config.PaymentMediaStore(app).importDocument(
                app, uri, extension, NotificationSettings.MAX_RINGTONE_BYTES,
            ) { file -> com.nice.mm.runtime.config.PaymentMediaStore.validateNotificationRingtone(file) }
            val prepared = if (key == NotificationSettings.RULES) {
                val array = org.json.JSONArray(encoded)
                var matches = 0
                for (index in 0 until array.length()) {
                    val rule = array.getJSONObject(index)
                    if (rule.getString("talker") == talker) { rule.put("ringtone", reference); matches++ }
                }
                check(matches == 1)
                array.toString()
            } else org.json.JSONObject(encoded).put("ringtone", reference).toString()
            require(key.accepts(prepared))
            check(store.updateCustomNotification(key, expected, prepared)) { "Notification configuration changed" }
            try { host?.send(0, Bundle()) } catch (_: RuntimeException) { }
        }
        return true
    }
    fun importCustomAvatar(id: String, uri: Uri) {
        if (!CustomAvatarSettings.validId(id)) { message = "联系人标识无效，未更改头像。"; return }
        val entries = CustomAvatarSettings.entries(value(CustomAvatarSettings.ENTRIES))
        if (id !in entries && entries.size >= CustomAvatarSettings.MAX_AVATARS) {
            message = "最多设置 ${CustomAvatarSettings.MAX_AVATARS} 个自定义头像，请先恢复不再使用的头像。"
            return
        }
        operate("自定义头像已保存", status = false) {
            val reference = com.nice.mm.runtime.config.CustomAvatarMedia.importDocument(getApplication(), uri)
            store.updateCustomAvatar(id, reference)
            try { host?.send(0, Bundle()) } catch (_: RuntimeException) { }
        }
    }
    fun restoreCustomAvatar(id: String) {
        if (!CustomAvatarSettings.validId(id) || cleared || busy) return
        operate("已恢复微信头像", status = false) {
            store.updateCustomAvatar(id, "")
            try { host?.send(0, Bundle()) } catch (_: RuntimeException) { }
        }
    }
    fun importHomeBarIcon(slot: com.nice.mm.core.feature.FloatingHomeBarSettings.Slot, uri: Uri) {
        operate("底栏图标已保存", status = false) {
            val reference = com.nice.mm.runtime.config.HomeBarIconMedia.importDocument(getApplication(), uri)
            store.update(slot.icon().id(), reference)
            try { host?.send(0, Bundle()) } catch (_: RuntimeException) { }
        }
    }
    fun importBubbleImage(slot: com.nice.mm.core.feature.MessageBubbleSettings.Slot, uri: Uri) {
        var reference = ""
        operate("气泡图片已选择", status = false, completed = { update(slot.setting(), reference) }) {
            val app = getApplication<Application>()
            reference = com.nice.mm.runtime.config.PaymentMediaStore(app).importDocument(app, uri, "image",
                com.nice.mm.core.feature.MessageBubbleSettings.MAX_FILE_BYTES) { file ->
                com.nice.mm.runtime.config.BubbleMediaValidation.validateImage(file)
            }
        }
    }
    fun importHomeMedia(key: com.nice.mm.core.config.SettingKey<String>, uri: Uri, allowVideo: Boolean) {
        require(key in listOf(com.nice.mm.core.feature.HomeExtensionSettings.HOME_EXTENSION_PHOTO,
            com.nice.mm.core.feature.HomeExtensionSettings.HOME_CALENDAR_BACKGROUND,
            com.nice.mm.core.feature.HomeExtensionSettings.HOME_MUSIC_AVATAR,
            com.nice.mm.core.feature.HomeExtensionSettings.HOME_MUSIC_THREE_AVATAR,
            com.nice.mm.core.feature.HomeExtensionSettings.HOME_MUSIC_STYLE2_BACKGROUND) ||
            key.featureId() == com.nice.mm.core.feature.HomeSidePanelSettings.ID ||
            key.featureId() == com.nice.mm.core.feature.ImmersiveSettings.ID)
        var reference = ""
        operate("媒体已选择", status = false, completed = { update(key, reference) }) {
            val app = getApplication<Application>()
            val mime = app.contentResolver.getType(uri).orEmpty()
            require(mime.startsWith("image/") || allowVideo && mime.startsWith("video/"))
            val extension = if (mime.startsWith("video/")) "video" else
                android.webkit.MimeTypeMap.getSingleton().getExtensionFromMimeType(mime)
                    ?.lowercase()?.takeIf { it.matches(Regex("[a-z0-9]{1,10}")) } ?: "image"
            reference = com.nice.mm.runtime.config.PaymentMediaStore(app).importDocument(app, uri, extension)
        }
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
    private var contactState by mutableStateOf(ContactDirectoryState(), referentialEqualityPolicy())
    var paymentContactsVersion by mutableLongStateOf(0L)
        private set
    val paymentContacts: List<PaymentContact> get() = contactState.contacts
    val paymentContactsLoading: Boolean get() = contactState.loading
    val paymentContactsError: String get() = contactState.error
    val paymentContactsStatus: String get() = contactState.status
    val paymentContactsAccount: String get() = contactState.account
    val paymentContactsVerified: Boolean get() = contactState.verified
    private var notificationContactState by mutableStateOf(ContactDirectoryState(), referentialEqualityPolicy())
    var notificationContactsVersion by mutableLongStateOf(0L)
        private set
    var notificationContactsAccountEpoch by mutableLongStateOf(0L)
        private set
    val notificationContacts: List<PaymentContact> get() = notificationContactState.contacts
    val notificationContactsLoading: Boolean get() = notificationContactState.loading
    val notificationContactsError: String get() = notificationContactState.error
    val notificationContactsStatus: String get() = notificationContactState.status
    val notificationContactsAccount: String get() = notificationContactState.account
    val notificationContactsVerified: Boolean get() = notificationContactState.verified
    private val contactWorker = ThreadPoolExecutor(1, 1, 10, TimeUnit.SECONDS, ArrayBlockingQueue(2),
        { task -> Thread(task, "Nice-contact-directory") }, ThreadPoolExecutor.AbortPolicy()).apply {
        allowCoreThreadTimeOut(true)
    }
    private var contactTimeout: Runnable? = null
    private var notificationContactTimeout: Runnable? = null
    private val contactDirectory = ContactDirectory(
        ContactSnapshotStore { java.io.File(application.noBackupFilesDir, "contact-directory") },
        contactWorker,
        object : ContactDirectoryDispatch {
            override fun post(action: () -> Unit) { main.post { if (!cleared) action() } }
            override fun armTimeout(action: () -> Unit) {
                cancelTimeout()
                contactTimeout = Runnable { action() }.also { main.postDelayed(it, 10000) }
            }
            override fun cancelTimeout() {
                contactTimeout?.let(main::removeCallbacks)
                contactTimeout = null
            }
        },
        changed = { next ->
            if (next.account != contactState.account) clearContactAvatars()
            if (next.contacts !== contactState.contacts) paymentContactsVersion++
            contactState = next
        }
    )
    private val notificationContactDirectory = ContactDirectory(
        ContactSnapshotStore(notification = true) { java.io.File(application.noBackupFilesDir, "notification-contact-directory") },
        contactWorker,
        object : ContactDirectoryDispatch {
            override fun post(action: () -> Unit) { main.post { if (!cleared) action() } }
            override fun armTimeout(action: () -> Unit) {
                cancelTimeout()
                notificationContactTimeout = Runnable { action() }.also { main.postDelayed(it, 10000) }
            }
            override fun cancelTimeout() {
                notificationContactTimeout?.let(main::removeCallbacks)
                notificationContactTimeout = null
            }
        },
        changed = { next ->
            if (next.account != notificationContactState.account) notificationContactsAccountEpoch++
            if (next.contacts !== notificationContactState.contacts) notificationContactsVersion++
            notificationContactState = next
        }
    )
    fun loadPaymentContacts(force: Boolean = false) { contactDirectory.load(force) }
    fun cancelPaymentContacts() { contactDirectory.cancel() }
    fun clearPaymentContacts() { contactDirectory.detach() }
    fun loadNotificationContacts(force: Boolean = false) { notificationContactDirectory.load(force) }
    fun verifyNotificationContacts(callback: (Boolean) -> Unit): () -> Unit = notificationContactDirectory.verifySelection(callback)
    fun cancelNotificationContacts() { notificationContactDirectory.cancel() }
    fun clearNotificationContacts() { notificationContactDirectory.detach() }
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
    fun loadContactAvatar(
        contact: PaymentContact,
        account: String = contactState.account,
        callback: (android.graphics.Bitmap?) -> Unit,
    ): () -> Unit {
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val generation = avatarGeneration
        val key = "$account/${contact.id}/${contact.avatar}"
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
    /** Shares the bounded settings-avatar worker/cache; no document I/O or decode on Compose's thread. */
    fun loadCustomAvatar(reference: String, callback: (android.graphics.Bitmap?) -> Unit): () -> Unit {
        val active = java.util.concurrent.atomic.AtomicBoolean(true)
        val generation = avatarGeneration
        val key = "custom-avatar:$reference"
        val cached = avatarCache.get(key)
        if (cached != null) callback(cached)
        else if (reference.matches(Regex("nice-media:[a-f0-9]{64}\\.png"))) try {
            avatarWorker.execute {
                val image = runCatching {
                    if (!active.get() || cleared) return@runCatching null
                    val file = com.nice.mm.runtime.config.PaymentMediaStore(getApplication())
                        .resolve(reference.removePrefix(com.nice.mm.runtime.config.PaymentMediaStore.PREFIX))
                    val options = android.graphics.BitmapFactory.Options().apply { inJustDecodeBounds = true }
                    android.graphics.BitmapFactory.decodeFile(file.absolutePath, options)
                    require(options.outWidth in 1..CustomAvatarSettings.MAX_DIMENSION && options.outWidth == options.outHeight)
                    options.inSampleSize = 1
                    while (options.outWidth / options.inSampleSize > 128) options.inSampleSize *= 2
                    options.inJustDecodeBounds = false
                    if (active.get() && !cleared) android.graphics.BitmapFactory.decodeFile(file.absolutePath, options) else null
                }.getOrNull()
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
    fun resetPaymentStatistics() = operate("红包记录已清空", status = true) {
        store.resetPaymentStatistics()
    }
    fun resetTransferStatistics() = operate("收款记录已清空", status = true) {
        store.clearTransferRecords()
    }
    fun export(uri: Uri) = operate("配置导出成功") {
        getApplication<Application>().contentResolver.openOutputStream(uri, "wt")?.use(store::exportBackup)
            ?: error("无法打开文件")
    }
    fun updateLoggingEnabled(enabled: Boolean) = operate(if (enabled) "日志已开启" else "日志已关闭") {
        store.update(ConfigSchema.LOGGING_ENABLED.id(), enabled)
    }
    fun clearLogs() = operate("日志已清空", blocking = false, status = true, refreshConfiguration = false) {
        val result = getApplication<Application>().contentResolver
            .call(ConfigStore.URI, "clear-logs", null, null) ?: error("日志清空失败")
        check(result.getBoolean("ok")) { "日志清空失败" }
    }
    fun exportLogs(uri: Uri) = operate("日志导出成功", status = false, refreshConfiguration = false) {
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
        licenseExpiryRefresh?.let(main::removeCallbacks)
        licenseExpiryRefresh = null
        cancelPluginRequest()
        stopObserving()
        contactDirectory.close()
        notificationContactDirectory.close()
        cancelTransferAccounts()
        cancelHomeCities()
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
