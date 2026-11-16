import com.nice.mm.core.config.ConfigSchema
import com.nice.mm.core.feature.FeatureCatalog
import java.util.concurrent.RejectedExecutionException

/** Explicit queues and storage; inserted functions are unchanged production method bodies. */
class Queue {
    val tasks = java.util.ArrayDeque<() -> Unit>()
    var reject = false

    fun execute(action: () -> Unit) {
        if (reject) throw RejectedExecutionException()
        tasks.add(action)
    }

    fun post(action: () -> Unit) {
        tasks.add(action)
    }

    fun one() {
        tasks.removeFirst().invoke()
    }

    fun drain() {
        while (tasks.isNotEmpty()) one()
    }
}

class Data(private val values: Map<String, Any> = emptyMap()) {
    fun getString(key: String) = values[key] as? String

    fun getBoolean(key: String) = values[key] == true

    fun logs() = values["logs"] as? List<*> ?: emptyList<String>()
}

class Resolver {
    var clearCalls = 0
    var statusCalls = 0
    var failClear = false
    var failStatus = false
    var logs = listOf("fixture historical error")

    fun call(uri: String, method: String, arg: String?, extras: Any?): Data? =
        when (method) {
            "clear-logs" -> {
                clearCalls++
                if (failClear) error("fixture clear refused")
                logs = emptyList()
                Data(mapOf("ok" to true))
            }
            "status" -> {
                statusCalls++
                if (failStatus) error("fixture status unavailable")
                snapshot()
            }
            else -> error("Unsupported fixture operation")
        }

    fun snapshot() =
        Data(
            mapOf(
                "ok" to true,
                "logs" to logs,
                "feature.pinned_groups" to "ENABLED",
                "feature.script_plugins" to "DISABLED",
                "state" to "已加载",
            )
        )
}

class Application(val contentResolver: Resolver)

class ConfigStore {
    companion object {
        val SCHEMA = ConfigSchema.standard()
        const val URI = "fixture-config"
    }

    var config: Map<String, Any> = SCHEMA.defaults() + (ConfigSchema.LOGGING_ENABLED.id() to true)

    fun read() = config
}

class Model(val resolver: Resolver) {
    val main = Queue()
    val worker = Queue()
    val store = ConfigStore()
    private val application = Application(resolver)

    @Suppress("UNCHECKED_CAST") fun <T> getApplication(): T = application as T

    var configuration = store.config
    var enabledFeatures: List<FeatureCatalog.Entry> =
        FeatureCatalog.enabled(ConfigStore.SCHEMA, configuration)
    var loggingEnabled = true
    var diagnostics = resolver.snapshot()
    val busyWrites = mutableListOf<Boolean>()
    var busy = false
        set(value) {
            field = value
            busyWrites += value
        }

    var operating = false
    var cleared = false
    var loaded = true
    var message = ""
    var pluginRefreshPending = false
    var pluginDeletePending: String? = null
    var confirmedConfiguration = configuration
    val pendingUpdates = linkedMapOf<String, Any>()
    var reloadPending = false

    fun drainUpdates() = Unit

    fun drainPluginRefresh() = Unit

    /* PRODUCTION_METHODS */
    fun idle() {
        repeat(10) {
            worker.drain()
            main.drain()
            if (worker.tasks.isEmpty() && main.tasks.isEmpty()) return
        }
        error("Fixture operation did not quiesce")
    }
}

fun main() {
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
        check(
            model.loggingEnabled &&
                model.diagnostics.getString("feature.pinned_groups") == "ENABLED"
        )
        check(model.busyWrites.none { it })
    }
    resolver.logs = listOf("keep after failed clear")
    model.diagnostics = resolver.snapshot()
    val previous = model.diagnostics
    resolver.failClear = true
    model.clearLogs()
    model.idle()
    check(
        model.diagnostics === previous &&
            !model.operating &&
            !model.busy &&
            model.message != "日志已清空"
    )
    resolver.failClear = false
    resolver.failStatus = true
    model.clearLogs()
    model.idle()
    check(model.diagnostics === previous && !model.operating && !model.busy)
    resolver.failStatus = false
    model.clearLogs()
    model.idle()
    check(model.diagnostics.logs().isEmpty() && model.message == "日志已清空")
    resolver.logs = listOf("old")
    model.clearLogs()
    model.reload()
    check(model.reloadPending)
    model.worker.one()
    resolver.logs = listOf("new host event after clear snapshot")
    model.main.one()
    check(!model.busy && model.worker.tasks.size == 1)
    model.idle()
    check(model.diagnostics.logs() == resolver.logs && !model.operating && !model.reloadPending)
    model.worker.reject = true
    model.clearLogs()
    check(!model.operating && !model.busy)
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
    println(
        "PASS 20 production clear/operate cycles: busy never pulses, real snapshot read, in-flight dedup, status/clear failure recovery, queued host refresh preserves new logs, task refusal and late-page guard"
    )
}
