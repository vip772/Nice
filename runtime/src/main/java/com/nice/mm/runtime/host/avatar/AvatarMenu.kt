package com.nice.mm.runtime.host.avatar

import android.app.Activity
import android.app.Application
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.view.ContextMenu
import android.view.MenuItem
import com.nice.mm.core.feature.CustomFriendAvatarSettings as S
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.entry.SettingsEntry
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.concurrent.atomic.AtomicBoolean

/** Same source friend/group predicate. Worker snapshot lets the first menu populate synchronously. */
internal class AvatarMenu(
    private val feature: FeatureContext,
    private val application: Application,
    private val resources: AvatarResources
) : DeferredCleanup {
    @Volatile private var closed = false
    private data class Snapshot(val ids: Set<String>, val complete: Boolean, val checkedTarget: String? = null)
    @Volatile private var snapshot = Snapshot(emptySet(), false)
    private val refreshing = AtomicBoolean()
    @Volatile private var reading = false
    private data class Binding(val id: String, val activity: WeakReference<Activity>)
    private val byItem = AvatarWeakMap<MenuItem, Binding>(4)
    private var currentMenu = WeakReference<ContextMenu>(null)
    private var currentTarget: Binding? = null
    private var directory: HostDirectory? = null
    private var account: WeakReference<Any>? = null
    private var query: java.lang.reflect.Method? = null

    fun prepare() {
        HostEnvironment.requireWorker()
        directory = feature.capability(HostDomains.DIRECTORY, this).get()
        val db = requireNotNull(directory).databaseIdentity()
        account = WeakReference(db)
        query = HostReflection.findMethod(db.javaClass, "B", String::class.java, Array<String>::class.java).apply {
            check(returnType == Cursor::class.java && !Modifier.isStatic(modifiers))
        }
    }
    fun install(targets: AvatarTargets) {
        HostEnvironment.requireWorker()
        // Contact availability is a menu concern, not a prerequisite for avatar rendering.
        reloadSafely(null)
        val create = targets.menuCreate()
        val owner = create.declaringClass
        val idField = owner.getDeclaredField("g").apply { check(type == String::class.java && !Modifier.isStatic(modifiers)); isAccessible = true }
        val activityField = owner.getDeclaredField("f").apply { check(type == Activity::class.java && !Modifier.isStatic(modifiers)); isAccessible = true }
        feature.modify(create) { call ->
            val result = call.proceed()
            if (active()) runCatching {
                val menu = call.argument(0) as? ContextMenu
                val id = idField.get(call.receiver()) as? String
                val activity = activityField.get(call.receiver()) as? Activity
                if (menu != null && activity != null && id != null && S.validId(id)) {
                    add(menu, activity, id)
                    refresh() // Coalesced revalidation; no database work in the menu callback.
                }
            }.onFailure(feature::report)
            result
        }
        feature.modify(targets.menuClick()) { call ->
            val item = call.argument(0) as? MenuItem
            val binding = item?.let { synchronized(byItem) { byItem.remove(it) } }
            if (active() && item?.itemId == ITEM_ID && binding != null) {
                val activity = binding.activity.get()
                if (activity != null && !activity.isFinishing && !activity.isDestroyed) {
                    SettingsEntry.openRoute(S.ROUTE + "/edit/" + Uri.encode(binding.id))
                }
                null
            } else call.proceed()
        }
        val dismiss = owner.getDeclaredMethod("onDismiss").apply {
            check(returnType == Void.TYPE && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
            isAccessible = true
        }
        feature.after(dismiss) {
            // Selection may follow native dismissal. Keep only the bounded weak click binding.
            currentMenu.clear()
            currentTarget = null
        }
        feature.listen {
            val callbacks = object : Application.ActivityLifecycleCallbacks {
                override fun onActivityResumed(activity: Activity) { if (active()) refresh() }
                override fun onActivityCreated(activity: Activity, state: Bundle?) = Unit
                override fun onActivityStarted(activity: Activity) = Unit
                override fun onActivityPaused(activity: Activity) = Unit
                override fun onActivityStopped(activity: Activity) = Unit
                override fun onActivitySaveInstanceState(activity: Activity, state: Bundle) = Unit
                override fun onActivityDestroyed(activity: Activity) = Unit
            }
            application.registerActivityLifecycleCallbacks(callbacks)
            AutoCloseable { application.unregisterActivityLifecycleCallbacks(callbacks) }
        }
    }
    private fun add(menu: ContextMenu, activity: Activity, id: String) {
        synchronized(byItem) { byItem.clear() }
        currentMenu.get()?.takeUnless { it === menu }?.removeItem(ITEM_ID)
        currentMenu = WeakReference(menu)
        currentTarget = Binding(id, WeakReference(activity))
        menu.removeItem(ITEM_ID)
        if (id !in snapshot.ids) return
        val group = if (menu.size() == 0) 0 else menu.getItem(0).groupId
        val item = menu.add(group, ITEM_ID, 0, "设置自定义头像")
        moveToFront(menu, item)
        synchronized(byItem) { byItem[item] = Binding(id, WeakReference(activity)) }
    }
    private fun refresh() {
        if (!active() || !refreshing.compareAndSet(false, true)) return
        val target = currentTarget?.id // Copy only the identity into the worker, never host UI objects.
        try {
            feature.submit {
                // Cancellation before entry needs no lease debt. A reader that actually entered
                // keeps its lease through cursor close, even if the worker ignores interruption.
                reading = true
                try { if (active()) reloadSafely(target) }
                finally {
                    reading = false
                    refreshing.set(false)
                    if (active()) updateMenu() // A new target may need its own bounded lookup.
                }
            }
        } catch (error: Exception) { refreshing.set(false); feature.report(error) }
    }
    private fun reloadSafely(target: String?) {
        try { reload(target) }
        catch (error: Exception) {
            publish(Snapshot(emptySet(), false, target))
            feature.report(error)
        }
    }
    private fun reload(target: String?) {
        HostEnvironment.requireWorker()
        val current = requireNotNull(directory).databaseIdentity()
        if (current !== account?.get()) {
            publish(Snapshot(emptySet(), true))
            feature.requestReinstallation()
            return
        }
        val next = LinkedHashSet<String>()
        var chars = 0
        var scanned = 0
        var complete = true
        (HostReflection.invoke(requireNotNull(query), current, SNAPSHOT_SQL, emptyArray<String>()) as? Cursor)?.use { cursor ->
            while (cursor.moveToNext()) {
                if (!active()) return
                if (++scanned > MAX_IDS) { complete = false; break }
                val id = cursor.getString(0)
                if (!S.validId(id) || id in next) continue
                if (chars + id.length > MAX_CHARS) { complete = false; break }
                chars += id.length
                next.add(id)
            }
        } ?: throw MenuContactsUnavailable()
        // A bounded snapshot is an optimization, never an account-size eligibility limit.
        if (!complete && target != null && target !in next) {
            val found = (HostReflection.invoke(requireNotNull(query), current, TARGET_SQL, arrayOf(target)) as? Cursor)?.use {
                it.moveToFirst() && it.getString(0) == target
            } ?: throw MenuContactsUnavailable()
            if (found) {
                val iterator = next.iterator()
                while (next.size >= MAX_IDS || chars + target.length > MAX_CHARS) {
                    chars -= iterator.next().length
                    iterator.remove()
                }
                next.add(target)
            }
        }
        if (!active()) return
        if (requireNotNull(directory).databaseIdentity() !== current) {
            publish(Snapshot(emptySet(), true))
            feature.requestReinstallation()
            return
        }
        publish(Snapshot(next, complete, target))
    }
    private fun publish(next: Snapshot) {
        // Initial preparation has no attached menu. Refresh publishes once, in its finally.
        if (active()) snapshot = next
    }
    private fun updateMenu() {
        // Reuse one coalesced main-thread slot; a changed target is queried at most once per refresh.
        resources.update("menu") {
            if (active()) {
                val menu = currentMenu.get()
                val target = currentTarget
                val activity = target?.activity?.get()
                if (menu != null && target != null && activity != null &&
                    !activity.isFinishing && !activity.isDestroyed) {
                    val current = snapshot
                    val hasOwnedItem = synchronized(byItem) { byItem.isNotEmpty() }
                    // Native selection may retain the actual MenuItem across a refresh/dismissal.
                    if ((target.id in current.ids) != hasOwnedItem) add(menu, activity, target.id)
                    if (!current.complete && target.id !in current.ids && current.checkedTarget != target.id) refresh()
                }
            }
        }
    }
    private fun moveToFront(menu: ContextMenu, item: MenuItem) {
        var type: Class<*>? = menu.javaClass
        repeat(8) {
            val current = type ?: return
            check(current.declaredFields.size <= 128) { "Avatar menu metadata capacity" }
            for (field in current.declaredFields) {
                if (!java.util.List::class.java.isAssignableFrom(field.type)) continue
                runCatching {
                    field.isAccessible = true
                    @Suppress("UNCHECKED_CAST") val items = field.get(menu) as? MutableList<Any?> ?: return@runCatching
                    check(items.size <= 128) { "Avatar menu item capacity" }
                    val index = items.indexOfFirst { it === item }
                    if (index > 0) items.add(0, items.removeAt(index))
                    if (index >= 0) return
                }
            }
            type = current.superclass
        }
    }
    private fun active() = !closed && feature.isActive() && feature.setting(S.CONVERSATION_MENU)
    override fun close() {
        closed = true
        currentMenu.get()?.removeItem(ITEM_ID)
        currentMenu.clear()
        currentTarget = null
        synchronized(byItem) { byItem.clear() }
        snapshot = Snapshot(emptySet(), false); directory = null; account?.clear(); query = null
    }
    override fun cleanupComplete(): Boolean = !reading
    private class MenuContactsUnavailable : IllegalStateException()
    companion object {
        private const val ITEM_ID = 0x7A1001
        private const val MAX_IDS = 4096
        private const val MAX_CHARS = 512 * 1024
        // Same source isFriend predicate; group eligibility requires an existing rcontact row.
        private const val ELIGIBILITY_SQL = "(r.verifyFlag=0 AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0 " +
            "AND r.username NOT LIKE '%chatroom' AND (r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2))) " +
            "OR r.username LIKE '%@chatroom' OR r.username LIKE '%@im.chatroom'"
        private const val SNAPSHOT_SQL = "SELECT substr(r.username,1,513) FROM rcontact r WHERE (" +
            ELIGIBILITY_SQL + ") ORDER BY r.username LIMIT 4097"
        private const val TARGET_SQL = "SELECT substr(r.username,1,513) FROM rcontact r WHERE r.username=? AND (" +
            ELIGIBILITY_SQL + ") LIMIT 1"
    }
}
