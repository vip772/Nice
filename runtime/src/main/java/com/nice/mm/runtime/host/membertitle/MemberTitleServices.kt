package com.nice.mm.runtime.host.membertitle

import android.app.Activity
import android.app.Application
import android.content.ContentValues
import android.content.Context
import android.content.ContextWrapper
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.MemberTitleSettings as S
import com.nice.mm.core.host.HostCapability
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.lifecycle.KeyedCallbacks
import com.nice.mm.core.lifecycle.ResourceBudget
import com.nice.mm.core.membertitle.MemberTitleModel
import com.nice.mm.runtime.config.ConfigStore
import com.nice.mm.runtime.config.MemberTitleConfigProtocol
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import java.util.LinkedHashMap
import java.util.concurrent.RejectedExecutionException
import java.util.concurrent.atomic.AtomicBoolean

/** One independent enable generation. Hooks only inspect memory; directory/IPC stay on shared workers. */
class MemberTitleServices private constructor(
    private val feature: FeatureContext,
    private val application: Application,
) : DeferredCleanup {
    private val closed = AtomicBoolean()
    private val cleaned = AtomicBoolean()
    private val handler = Handler(Looper.getMainLooper())
    private val callbacks = KeyedCallbacks(object : KeyedCallbacks.Dispatcher {
        override fun enqueue(callback: Runnable, delayMillis: Long) = handler.postDelayed(callback, delayMillis)
        override fun remove(callback: Runnable) = handler.removeCallbacks(callback)
    }, CALLBACK_BUDGET, S.ID, 8, ::isActive, feature::report)
    private val contract = MemberTitleContract(application.classLoader, feature.hostProfile())
    private val directory = MemberTitleDirectory(feature.capability(HostDomains.DIRECTORY).get())
    private val cache = feature.cache<String, Any>()
    @Volatile private var settings = MemberTitleModel.read { key -> feature.setting(key) }
    private val rows = MemberTitleRows(contract::allows) { view, binding ->
        try { edit(view, binding) } catch (failure: Exception) { feature.report(failure) }
    }
    private val pending = LinkedHashMap<String, MutableSet<String>>()
    private val loading = AtomicBoolean()
    private val refreshing = AtomicBoolean()
    private val saving = AtomicBoolean()
    private val requestedAt = LinkedHashMap<String, Long>()
    private val dataEpoch = java.util.concurrent.atomic.AtomicLong()
    private var editor: MemberTitleEditor? = null
    @Volatile private var cleanupQueued = false
    private var configuration = S.ALL_SETTINGS.associate { it.id() to feature.setting(it) }

    private data class Room(val roles: MemberTitleRoles, val names: Map<String, String>, val time: Long, val epoch: Long) {
        fun weight() = roles.retainedBytes() + names.entries.sumOf { 128L + it.key.length * 2L + it.value.length * 2L }
    }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
        override fun onActivityStarted(activity: Activity) = Unit
        override fun onActivityResumed(activity: Activity) { invalidate() }
        override fun onActivityPaused(activity: Activity) = Unit
        override fun onActivityStopped(activity: Activity) = Unit
        override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
        override fun onActivityDestroyed(activity: Activity) {
            if (!isActive()) return
            try { if (editor?.activity === activity) { editor?.close(); editor = null } }
            catch (failure: Exception) { feature.report(failure) }
            rows.snapshot().forEach { (view, binding) ->
                try { if (activityOf(view.context) === activity) rows.remove(view, binding) }
                catch (failure: Exception) { feature.report(failure) }
            }
        }
    }

    private fun isActive() = !closed.get() && feature.isActive

    private fun start() {
        // Covers at most 128 row snapshots, settings/override indexes and the pending-room ledger.
        cache.put(LEDGER, rows, 3L * 1024 * 1024)
        feature.listen {
            application.registerActivityLifecycleCallbacks(lifecycle)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(lifecycle) }
        }
        feature.modify(contract.binder) { call ->
            if (isActive() && Looper.myLooper() == Looper.getMainLooper()) {
                try { contract.view(call.argument(0))?.let { rows.remove(it) } }
                catch (failure: Exception) { feature.report(failure) }
            }
            val result = call.proceed()
            if (isActive() && Looper.myLooper() == Looper.getMainLooper()) {
                try { bound(call) } catch (failure: Exception) { feature.report(failure) }
            }
            result
        }
        feature.modify(contract.refresh) { call ->
            val result = call.proceed()
            if (isActive()) {
                if (Looper.myLooper() == Looper.getMainLooper()) refreshed(call.receiver())
                else callbacks.post("native-refresh", 0) { refreshRows() }
            }
            result
        }
        installDatabaseObservers()
    }

    private fun bound(call: FeatureInvocation) {
        val view = contract.view(call.argument(0)) ?: return
        // Always retire a recycled row, including non-group, outgoing and invalid bind paths.
        rows.remove(view)
        val chat = call.argument(1) ?: return
        val room = contract.room(chat)
        val member = call.argument(3) as? String ?: return
        if (!MemberTitleModel.isRoomId(room) || !MemberTitleModel.isMemberId(member) || member != member.trim()
            || member == directory.account || contract.isOutgoing(call.argument(2))) return
        val component = contract.component(chat) ?: return
        if (!contract.allows(component)) return
        val binding = rows.bind(view, room, member, chat, component) ?: return
        render(view, binding)
    }

    private fun valid(view: TextView, binding: MemberTitleRows.Binding): Boolean =
        isActive() && rows.isCurrent(view, binding) && contract.isRoom(binding.chat.get(), binding.room)

    private fun render(view: TextView, binding: MemberTitleRows.Binding) {
        if (!valid(view, binding)) { rows.remove(view, binding); return }
        val allowed = contract.allows(binding.component.get())
        if (!allowed) { rows.render(view, binding, null, "", false); return }
        val room = (cache.get(binding.room) as? Room)?.takeIf { it.epoch == dataEpoch.get() }
        if (room == null) {
            request(binding.room, if (rows.needsName(view)) binding.member else null)
            return
        }
        val badge = settings.badge(binding.room, binding.member, room.roles.role(binding.member))
        val fallback = room.names[binding.member].orEmpty()
        rows.render(view, binding, badge, fallback, true)
        val needsName = rows.needsName(view)
        if (SystemClock.elapsedRealtime() - room.time > ROLE_TTL || needsName && !room.names.containsKey(binding.member))
            request(binding.room, if (needsName) binding.member else null)
    }

    private fun refreshed(component: Any?) {
        rows.snapshot().forEach { (view, binding) ->
            if (binding.component.get() === component) render(view, binding)
        }
        invalidate()
    }

    private fun refreshRows() {
        if (!isActive()) return
        rows.snapshot().forEach { (view, binding) ->
            try {
                // A prefetched native row can attach later without another username bind.
                render(view, binding)
            } catch (failure: Exception) { feature.report(failure) }
        }
    }

    private fun request(room: String, name: String?) {
        if (!isActive()) return
        synchronized(requestedAt) {
            val last = requestedAt[room]
            if (cache.get(room) == null && last != null && SystemClock.elapsedRealtime() - last < FAILURE_BACKOFF) return
        }
        synchronized(pending) {
            if (!pending.containsKey(room) && pending.size >= MAX_ROOMS) return
            val names = pending.getOrPut(room) { linkedSetOf() }
            if (name != null && names.size < MemberTitleRows.MAX_ROWS) names.add(name)
        }
        scheduleLoad()
    }

    private fun scheduleLoad() {
        if (!isActive() || !loading.compareAndSet(false, true)) return
        try {
            feature.submit {
                var changed = false
                val epoch = dataEpoch.get()
                try {
                    if (!directory.sameAccount()) { feature.requestReinstallation(); return@submit }
                    val batch = synchronized(pending) {
                        pending.map { it.key to it.value.toSet() }.also { pending.clear() }
                    }
                    for ((id, names) in batch) {
                        if (!isActive()) break
                        val now = SystemClock.elapsedRealtime()
                        val previous = cache.get(id) as? Room
                        val recentlyFailed = synchronized(requestedAt) {
                            val last = requestedAt[id] ?: Long.MIN_VALUE / 2
                            if (now - last < FAILURE_BACKOFF && previous == null) true
                            else {
                                if (!requestedAt.containsKey(id) && requestedAt.size >= MAX_ROOMS) requestedAt.remove(requestedAt.keys.first())
                                requestedAt[id] = now
                                false
                            }
                        }
                        if (recentlyFailed) continue
                        try {
                            val roles = directory.roles(id)
                            val resolved = LinkedHashMap(previous?.names.orEmpty())
                            names.forEach { member ->
                                if (isActive()) {
                                    if (!resolved.containsKey(member) && resolved.size >= MemberTitleRows.MAX_ROWS)
                                        resolved.remove(resolved.keys.first())
                                    resolved[member] = directory.displayName(id, member)
                                }
                            }
                            val next = Room(roles, resolved.toMap(), now, epoch)
                            if (next.weight() > MAX_ROOM_WEIGHT) throw RejectedExecutionException("Member title room snapshot capacity")
                            if (!isActive() || dataEpoch.get() != epoch) break
                            synchronized(cache) {
                                if (dataEpoch.get() == epoch) {
                                    cache.remove(id)
                                    if (cache.size() >= MAX_ROOMS + 1) cache.removeIf { key, _ -> key != LEDGER }
                                    cache.put(id, next, next.weight())
                                    changed = true
                                }
                            }
                        } catch (failure: Exception) { feature.report(failure) }
                    }
                } catch (failure: Exception) { feature.report(failure) }
                finally {
                    val more = synchronized(pending) {
                        loading.set(false)
                        pending.isNotEmpty()
                    }
                    // Failed or throttled work never schedules itself again through a UI refresh.
                    if (changed) callbacks.post("loaded", 0) { refreshRows() }
                    if (more) scheduleLoad()
                }
            }
        } catch (failure: RejectedExecutionException) {
            loading.set(false)
            feature.report(failure)
        }
    }

    /** Native refresh and chatroom writes coalesce; no idle polling or recurring timer. */
    private fun invalidate() {
        if (!isActive()) return
        dataEpoch.incrementAndGet()
        if (!refreshing.compareAndSet(false, true)) return
        try {
            feature.submit {
                try {
                    if (!directory.sameAccount()) { feature.requestReinstallation(); return@submit }
                    synchronized(cache) { cache.removeIf { key, _ -> key != LEDGER } }
                    synchronized(requestedAt) { requestedAt.clear() }
                } catch (failure: Exception) { feature.report(failure) }
                finally {
                    refreshing.set(false)
                    callbacks.post("invalidate", 0) { refreshRows() }
                }
            }
        } catch (failure: RejectedExecutionException) {
            refreshing.set(false)
            feature.report(failure)
        }
    }

    private fun installDatabaseObservers() {
        val values = ContentValues::class.java
        val strings = Array<String>::class.java
        for (name in listOf("com.tencent.wcdb.database.SQLiteDatabase", "com.tencent.wcdb.compat.SQLiteDatabase", "android.database.sqlite.SQLiteDatabase")) {
            val type = try { Class.forName(name, false, application.classLoader) } catch (_: ClassNotFoundException) { continue }
            val methods = listOf(
                type.getDeclaredMethod("insertWithOnConflict", String::class.java, String::class.java, values, Int::class.javaPrimitiveType),
                type.getDeclaredMethod("updateWithOnConflict", String::class.java, values, String::class.java, strings, Int::class.javaPrimitiveType),
                type.getDeclaredMethod("delete", String::class.java, String::class.java, strings),
            )
            methods.forEach { method ->
                feature.after(method) { call ->
                    val table = call.argument(0) as? String
                    val result = (call.result() as? Number)?.toLong()
                    val success = result != null && if (method.name == "insertWithOnConflict") result >= 0 else result > 0
                    if (table.equals("chatroom", ignoreCase = true) && success) invalidate()
                }
            }
        }
    }

    private fun editorActive(binding: MemberTitleRows.Binding): Boolean = try {
        isActive() && contract.isRoom(binding.chat.get(), binding.room) && contract.allows(binding.component.get())
    } catch (failure: Exception) { feature.report(failure); false }

    private fun edit(view: TextView, binding: MemberTitleRows.Binding) {
        if (!valid(view, binding) || !view.isAttachedToWindow || !contract.allows(binding.component.get())) return
        val activity = activityOf(view.context)?.takeUnless { it.isFinishing || it.isDestroyed } ?: return
        editor?.close()
        val before = settings.customEntries().get(binding.room, binding.member)
        val role = (cache.get(binding.room) as? Room)?.roles?.role(binding.member)
        val label = when (role) { MemberTitleModel.Role.OWNER -> "群主"; MemberTitleModel.Role.ADMIN -> "管理员"; else -> "群员" }
        val next = MemberTitleEditor(activity, before, binding.member, label, { editorActive(binding) }) { title, color, textColor, done ->
            if (!editorActive(binding) || !saving.compareAndSet(false, true)) { done(false, "请稍后重试"); return@MemberTitleEditor }
            try {
                val request = MemberTitleConfigProtocol.encode(binding.room, binding.member, before, title, color, textColor)
                feature.submit {
                    var ok = false
                    var error: String? = null
                    try {
                        if (isActive() && directory.sameAccount()) {
                            val result = application.contentResolver.call(ConfigStore.URI, MemberTitleConfigProtocol.METHOD, null, request)
                            ok = result?.getBoolean("ok") == true
                            if (!ok) error = "配置已变化或功能已停用，请重新打开后编辑"
                        }
                    } catch (failure: Exception) { feature.report(failure); error = "保存失败，请重试" }
                    finally {
                        saving.set(false)
                        callbacks.post("saved", 0) { if (isActive()) done(ok, error) }
                    }
                }
            } catch (failure: RejectedExecutionException) { saving.set(false); done(false, "任务繁忙，请稍后重试") }
            catch (failure: IllegalArgumentException) { saving.set(false); done(false, "名称或颜色格式无效") }
        }
        editor = next
        try { next.show() }
        catch (failure: Exception) { next.close(); throw failure }
    }

    private fun applyConfiguration(values: Map<String, Any>) {
        if (!isActive()) return
        val selected = S.ALL_SETTINGS.associate { it.id() to values.getValue(it.id()) }
        if (selected == configuration) return
        val next = MemberTitleModel.read(selected)
        configuration = selected
        settings = next
        callbacks.post("configuration", 0) { refreshRows() }
    }

    override fun close() {
        if (closed.compareAndSet(false, true)) {
            callbacks.close()
            synchronized(pending) { pending.clear() }
        }
        if (cleaned.get()) return
        if (Looper.myLooper() == Looper.getMainLooper()) cleanOnMain()
        else synchronized(cleaned) {
            if (!cleanupQueued) {
                cleanupQueued = true
                if (!CLEANUP.post { cleanupQueued = false; cleanOnMain() }) cleanupQueued = false
            }
        }
    }
    private fun cleanOnMain() {
        var failed = false
        try { editor?.close(); editor = null } catch (failure: Throwable) { failed = true; feature.report(failure) }
        try { rows.close { contract.allows(it.component.get()) } }
        catch (failure: Throwable) { failed = true; feature.report(failure) }
        if (!failed) {
            if (active === this) active = null
            cleaned.set(true)
        }
    }
    override fun cleanupComplete() = cleaned.get() && callbacks.outstandingCount() == 0

    companion object {
        private const val LEDGER = "#ledger"
        private const val MAX_ROOMS = 4
        private const val MAX_ROOM_WEIGHT = 256L * 1024
        private const val ROLE_TTL = 30_000L
        private const val FAILURE_BACKOFF = 3_000L
        private val CLEANUP = Handler(Looper.getMainLooper())
        private val CALLBACK_BUDGET = ResourceBudget(16, 16, 1)
        @Volatile private var active: MemberTitleServices? = null
        @JvmStatic fun install(feature: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            feature.requireHostCapability(HostCapability.MEMBER_TITLE)
            feature.requireHostCapability(HostCapability.DIRECTORY)
            check(active == null) { "Previous member title resources still owned" }
            val owner = MemberTitleServices(feature, application)
            active = owner
            try { feature.own(owner); owner.start() }
            catch (failure: Throwable) { owner.close(); throw failure }
        }
        @JvmStatic fun configure(values: Map<String, Any>) { active?.applyConfiguration(values) }
        private fun activityOf(context: Context): Activity? {
            var value = context
            repeat(16) {
                if (value is Activity) return value as Activity
                val next = (value as? ContextWrapper)?.baseContext ?: return null
                if (next === value) return null
                value = next
            }
            return null
        }
    }
}
