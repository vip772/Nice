import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.FeatureCatalog
import com.nice.mm.core.feature.ScriptPluginSettings
import java.util.concurrent.RejectedExecutionException

/** Explicit queues/storage; the marked methods are copied unchanged from production. */
class Queue {
    val tasks = java.util.ArrayDeque<() -> Unit>()
    var reject = false

    fun execute(action: () -> Unit) {
        if (reject) throw RejectedExecutionException()
        tasks.add(action)
    }

    fun post(action: () -> Unit) { tasks.add(action) }
    fun one() { tasks.removeFirst().invoke() }
    fun drain() { while (tasks.isNotEmpty()) one() }
}

class Bundle(private val values: Map<String, Any> = emptyMap()) {
    fun getString(key: String) = values[key] as? String
    fun getBoolean(key: String) = values[key] == true
    @Suppress("UNCHECKED_CAST")
    fun getStringArrayList(key: String) = (values[key] as? List<String>)?.let(::ArrayList)
    fun logs() = getStringArrayList("logs").orEmpty()
}

data class Uri(val value: String)

class Resolver {
    var clearCalls = 0
    var statusCalls = 0
    var failClear = false
    var statusFailure = ""
    var failOutput = false
    var logs = listOf("fixture historical error")
    val exports = linkedMapOf<Uri, java.io.ByteArrayOutputStream>()

    @Suppress("UNUSED_PARAMETER")
    fun call(uri: String, method: String, arg: String?, extras: Any?): Bundle? =
        when (method) {
            "clear-logs" -> {
                clearCalls++
                if (failClear) error("fixture clear refused")
                logs = emptyList()
                Bundle(mapOf("ok" to true))
            }
            "status" -> {
                statusCalls++
                when (statusFailure) {
                    "throw" -> error("fixture status unavailable")
                    "null" -> null
                    "not-ok" -> Bundle(mapOf("ok" to false))
                    else -> snapshot()
                }
            }
            else -> error("Unsupported fixture operation")
        }

    @Suppress("UNUSED_PARAMETER")
    fun openOutputStream(uri: Uri, mode: String): java.io.OutputStream? =
        if (failOutput) null else java.io.ByteArrayOutputStream().also { exports[uri] = it }

    fun snapshot() = Bundle(mapOf(
        "ok" to true,
        "logs" to logs,
        "feature.pinned_groups" to "ENABLED",
        "feature.script_plugins" to "DISABLED",
        "state" to "已加载",
    ))
}

class Application(val contentResolver: Resolver)
object MonetUiTheme { fun resolve(application: Application, configuration: Map<String, Any>) = "fixture-theme" }

class ConfigStore {
    companion object {
        val SCHEMA = ConfigSchema.standard()
        const val URI = "fixture-config"
    }

    var config: Map<String, Any> = SCHEMA.defaults() + (ConfigSchema.LOGGING_ENABLED.id() to true)
    var reads = 0
    var updates = 0
    var failUpdate = false
    var failRead = false

    fun read(): Map<String, Any> {
        reads++
        if (failRead) error("fixture configuration read failed")
        return config
    }

    fun update(id: String, value: Any) {
        if (failUpdate) error("fixture configuration write failed")
        updates++
        config = SCHEMA.validate(config + (id to value))
    }
}

class Model(val resolver: Resolver) {
    val main = Queue()
    val worker = Queue()
    val store = ConfigStore()
    private val application = Application(resolver)
    @Suppress("UNCHECKED_CAST") fun <T> getApplication(): T = application as T

    var configuration = store.config
    var enabledFeatures: List<FeatureCatalog.Entry> = FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
    var monetTheme: String? = null
    var monetThemeResolved = false
    var loggingEnabled = true
    var diagnostics = resolver.snapshot()
    var diagnosticsUnavailable = false
    val busyWrites = mutableListOf<Boolean>()
    var busy = false
        set(value) { field = value; busyWrites += value }
    var operating = false
    var cleared = false
    var loaded = true
    var message = ""
    var pluginRefreshPending = false
    var pluginDeletePending: String? = null
    var confirmedConfiguration = configuration
    val pendingUpdates = linkedMapOf<String, Any>()
    var reloadPending = false
    var completions = 0

    // These drains are outside this fixture's scope; reload below is real production code.
    fun drainUpdates() = Unit
    fun drainPluginRefresh() = Unit

    /* PRODUCTION_METHODS */

    fun commitWithCompletion() = operate("配置已保存", status = true, completed = { completions++ }) {
        store.update(ConfigSchema.LOGGING_ENABLED.id(), false)
    }

    fun idle() {
        repeat(10) {
            worker.drain()
            main.drain()
            if (worker.tasks.isEmpty() && main.tasks.isEmpty()) return
        }
        error("Fixture operation did not quiesce")
    }
}

private var failures = 0
private fun regression(name: String, test: () -> Unit) {
    try {
        test()
        println("PASS $name")
    } catch (failure: Throwable) {
        failures++
        println("FAIL $name: ${failure.javaClass.simpleName}: ${failure.message}")
    }
}

fun main() {
    regression("20 clear cycles stay nonblocking and publish one real status snapshot") {
        val resolver = Resolver()
        val model = Model(resolver)
        repeat(20) { round ->
            resolver.logs = listOf("fixture-$round")
            model.diagnostics = resolver.snapshot()
            val original = model.diagnostics
            val clears = resolver.clearCalls
            val reads = resolver.statusCalls
            model.clearLogs()
            check(model.operating && !model.busy && model.diagnostics === original)
            model.clearLogs()
            check(model.worker.tasks.size == 1 && resolver.clearCalls == clears)
            model.worker.one()
            check(model.diagnostics === original && !model.busy && model.operating)
            model.main.one()
            check(!model.busy && !model.operating && model.diagnostics.logs().isEmpty())
            check(resolver.clearCalls == clears + 1 && resolver.statusCalls == reads + 1)
            check(model.loggingEnabled && model.diagnostics.getString("feature.pinned_groups") == "ENABLED")
            check(model.busyWrites.none { it })
        }
    }
    regression("log clearing does not reread unrelated configuration") {
        val model = Model(Resolver())
        model.store.failRead = true
        model.clearLogs()
        model.idle()
        check(model.store.reads == 0 && model.message == "日志已清空")
    }
    for (mode in listOf("throw", "null", "not-ok")) {
        regression("committed configuration survives optional status $mode") {
            val resolver = Resolver().apply { statusFailure = mode }
            val model = Model(resolver)
            val previous = model.diagnostics
            model.updateLoggingEnabled(false)
            check(model.busy && model.operating && model.store.updates == 0)
            model.worker.one()
            check(model.store.config[ConfigSchema.LOGGING_ENABLED.id()] == false && model.loggingEnabled)
            model.main.one()
            check(model.configuration[ConfigSchema.LOGGING_ENABLED.id()] == false) { "committed UI configuration rolled back" }
            check(model.confirmedConfiguration == model.store.config && !model.loggingEnabled)
            check(model.loaded && !model.operating && !model.busy)
            check(model.diagnostics === previous && model.diagnosticsUnavailable)
            check(model.message.contains("日志已关闭") && model.message.contains("运行状态暂不可用"))
            check(model.store.updates == 1 && resolver.statusCalls == 1)
        }
    }
    regression("optional status failure still completes a successful action") {
        val model = Model(Resolver().apply { statusFailure = "throw" })
        model.commitWithCompletion()
        model.idle()
        check(model.completions == 1 && model.confirmedConfiguration == model.store.config)
    }
    regression("optional status failure preserves newer pending settings") {
        val model = Model(Resolver().apply { statusFailure = "throw" })
        model.updateLoggingEnabled(false)
        model.pendingUpdates[ScriptPluginSettings.ENABLED.id()] = true
        model.idle()
        check(model.configuration[ConfigSchema.LOGGING_ENABLED.id()] == false)
        check(model.configuration[ScriptPluginSettings.ENABLED.id()] == true)
        check(model.confirmedConfiguration[ScriptPluginSettings.ENABLED.id()] == false)
        check(model.enabledFeatures == FeatureCatalog.enabled(ConfigStore.SCHEMA, model.configuration))
    }
    regression("failed clear preserves diagnostics and does not request status") {
        val resolver = Resolver().apply { failClear = true }
        val model = Model(resolver)
        val previous = model.diagnostics
        model.clearLogs()
        model.idle()
        check(model.diagnostics === previous && resolver.logs.isNotEmpty())
        check(!model.operating && !model.busy && model.message.contains("操作失败"))
        check(resolver.statusCalls == 0)
    }
    regression("failed configuration action retains settings and reads independent status") {
        val resolver = Resolver()
        val model = Model(resolver)
        model.store.failUpdate = true
        model.updateLoggingEnabled(false)
        model.idle()
        check(model.configuration == model.confirmedConfiguration && model.loggingEnabled)
        check(model.store.updates == 0 && resolver.statusCalls == 1)
        check(!model.diagnosticsUnavailable && model.diagnostics.getString("state") == "已加载")
        check(!model.operating && !model.busy && model.message.contains("操作失败"))
    }
    for (mode in listOf("", "throw", "null", "not-ok")) {
        regression("configuration read failure keeps independent diagnostics: $mode") {
            val resolver = Resolver().apply { statusFailure = mode }
            val model = Model(resolver)
            val confirmed = model.confirmedConfiguration
            resolver.logs = listOf("fresh independent status")
            model.store.failRead = true
            model.reload()
            model.idle()
            check(model.store.reads == 1 && model.store.updates == 0 && resolver.statusCalls == 1)
            check(model.configuration == confirmed && model.confirmedConfiguration == confirmed)
            check(model.diagnosticsUnavailable == mode.isNotEmpty())
            if (mode.isEmpty()) check(model.diagnostics.logs() == resolver.logs)
            check(model.message.contains("配置操作失败") && model.message.contains("未重置"))
            check(!model.message.contains("fixture") && !model.operating && !model.busy)
            model.store.failRead = false
            resolver.statusFailure = ""
            model.reload()
            model.idle()
            check(!model.diagnosticsUnavailable && model.message.isBlank())
            check(model.store.reads == 2 && resolver.statusCalls == 2)
        }
    }
    regression("clear success with unavailable status remains successful and refresh recovers") {
        val resolver = Resolver().apply { statusFailure = "throw" }
        val model = Model(resolver)
        val previous = model.diagnostics
        model.clearLogs()
        model.idle()
        check(resolver.logs.isEmpty() && model.diagnostics === previous)
        check(model.diagnosticsUnavailable && model.message.contains("日志已清空"))
        check(!model.operating && model.busyWrites.none { it })
        resolver.statusFailure = ""
        model.reload()
        model.idle()
        check(!model.diagnosticsUnavailable && model.diagnostics.logs().isEmpty())
        check(model.message.isBlank() && resolver.statusCalls == 2)
    }
    regression("queued host reload preserves logs arriving after the clear snapshot") {
        val resolver = Resolver()
        val model = Model(resolver)
        model.clearLogs()
        model.reload()
        check(model.reloadPending)
        model.worker.one()
        resolver.logs = listOf("new host event after clear snapshot")
        model.main.one()
        check(!model.busy && model.worker.tasks.size == 1)
        model.idle()
        check(model.diagnostics.logs() == resolver.logs && !model.operating && !model.reloadPending)
    }
    regression("export reads status once and writes UTF-8 without refreshing configuration") {
        val resolver = Resolver().apply { logs = listOf("日志甲", "second line") }
        val model = Model(resolver)
        val original = model.diagnostics
        val uri = Uri("fixture-export")
        model.exportLogs(uri)
        check(model.operating && model.busy && resolver.statusCalls == 0)
        model.idle()
        check(resolver.statusCalls == 1) { "export read status ${resolver.statusCalls} times" }
        check(model.store.reads == 0)
        check(resolver.exports.getValue(uri).toString("UTF-8") == "日志甲\nsecond line\n")
        check(model.message == "日志导出成功" && model.diagnostics === original)
        check(!model.operating && !model.busy)
    }
    regression("mandatory export status and output failures still fail") {
        for (mode in listOf("throw", "null", "not-ok", "output")) {
            val resolver = Resolver().apply {
                if (mode == "output") failOutput = true else statusFailure = mode
            }
            val model = Model(resolver)
            val original = model.diagnostics
            model.exportLogs(Uri("failed-export-$mode"))
            model.idle()
            check(model.message.contains("操作失败") && model.diagnostics === original)
            check(resolver.statusCalls == 1 && !model.operating && !model.busy)
            check(resolver.exports.isEmpty())
        }
    }
    regression("busy user operations report feedback without enqueuing or writing") {
        val resolver = Resolver()
        val model = Model(resolver)
        model.clearLogs()
        model.updateLoggingEnabled(false)
        check(model.message.contains("正在处理") && model.worker.tasks.size == 1 && model.store.updates == 0)
        model.exportLogs(Uri("busy-export"))
        check(model.message.contains("正在处理") && resolver.exports.isEmpty())
        model.idle()
        model.updateLoggingEnabled(false)
        model.clearLogs()
        check(model.message.contains("正在处理") && model.worker.tasks.size == 1)
        model.idle()
        check(model.store.updates == 1 && resolver.clearCalls == 1)
    }
    regression("task rejection recovers and a closed page ignores late publication") {
        val resolver = Resolver()
        val model = Model(resolver)
        model.worker.reject = true
        model.clearLogs()
        check(!model.operating && !model.busy && model.message == "任务已停止")
        model.worker.reject = false
        model.clearLogs()
        model.idle()
        resolver.logs = listOf("late")
        val beforeExit = model.diagnostics
        model.clearLogs()
        model.worker.one()
        model.cleared = true
        model.main.drain()
        check(model.diagnostics === beforeExit && model.busyWrites.none { it })
    }
    check(failures == 0) { "$failures model regressions failed" }
}
