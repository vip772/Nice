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
import com.nice.mm.runtime.entry.SettingsEntry
import com.nice.mm.runtime.host.HostDirectory
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import java.lang.ref.WeakReference
import java.util.concurrent.atomic.AtomicBoolean

/** Same source friend/group predicate. Worker snapshot lets the first menu populate synchronously. */
internal class AvatarMenu(
    private val feature: FeatureContext,
    private val application: Application,
    private val resources: AvatarResources
) : AutoCloseable {
    @Volatile private var closed = false
    @Volatile private var eligible: Set<String> = emptySet()
    private val refreshing = AtomicBoolean()
    private data class Binding(val id: String, val activity: WeakReference<Activity>)
    private val byItem = AvatarWeakMap<MenuItem, Binding>(4)
    private var currentMenu = WeakReference<ContextMenu>(null)
    private var currentTarget: Binding? = null
    private var directory: HostDirectory? = null
    private var account: WeakReference<Any>? = null
    private var query: java.lang.reflect.Method? = null

    fun install(targets: AvatarTargets) {
        HostEnvironment.requireWorker()
        directory = feature.capability(HostDomains.DIRECTORY).get()
        val db = requireNotNull(directory).databaseIdentity()
        account = WeakReference(db)
        query = HostReflection.findMethod(db.javaClass, "B", String::class.java, Array<String>::class.java)
        reload()
        val owner = Class.forName("com.tencent.mm.ui.conversation.s3", false, application.classLoader)
        val idField = owner.getDeclaredField("g").apply { check(type == String::class.java); isAccessible = true }
        val activityField = owner.getDeclaredField("f").apply { check(type == Activity::class.java); isAccessible = true }
        feature.modify(targets.menuCreate()) { call ->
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
        val dismiss = owner.getDeclaredMethod("onDismiss").apply { check(returnType == Void.TYPE); isAccessible = true }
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
        if (id !in eligible) return
        val group = if (menu.size() == 0) 0 else menu.getItem(0).groupId
        val item = menu.add(group, ITEM_ID, 0, "设置自定义头像")
        moveToFront(menu, item)
        synchronized(byItem) { byItem[item] = Binding(id, WeakReference(activity)) }
    }
    private fun refresh() {
        if (!active() || !refreshing.compareAndSet(false, true)) return
        try {
            feature.submit {
                try { if (active()) reload() }
                catch (error: Exception) { publish(emptySet()); feature.report(error) }
                finally { refreshing.set(false) }
            }
        } catch (error: Exception) { refreshing.set(false); feature.report(error) }
    }
    private fun reload() {
        HostEnvironment.requireWorker()
        val current = requireNotNull(directory).databaseIdentity()
        if (current !== account?.get()) { eligible = emptySet(); feature.requestReinstallation(); return }
        // Same WeChatContactApi.isFriend query; groups require getContact existence and suffix only.
        val sql = "SELECT substr(r.username,1,513) FROM rcontact r WHERE " +
            "(r.verifyFlag=0 AND (r.type & 1)!=0 AND (r.type & 8)=0 AND (r.type & 32)=0 " +
            "AND r.username NOT LIKE '%chatroom' AND (r.encryptUsername!='' OR r.username=(SELECT value FROM userinfo WHERE id=2))) " +
            "OR r.username LIKE '%@chatroom' OR r.username LIKE '%@im.chatroom' ORDER BY r.username LIMIT 4097"
        val next = LinkedHashSet<String>()
        var chars = 0
        (HostReflection.invoke(requireNotNull(query), current, sql, emptyArray<String>()) as? Cursor)?.use { cursor ->
            while (cursor.moveToNext()) {
                check(active()) { "Avatar menu generation closed" }
                val id = cursor.getString(0)
                check(S.validId(id) && next.size < 4096 && chars + id.length <= 512 * 1024) {
                    "Avatar menu identity capacity"
                }
                chars += id.length
                next.add(id)
            }
        } ?: error("Avatar menu contacts unavailable")
        publish(next)
    }
    private fun publish(next: Set<String>) {
        if (active() && eligible != next) {
            eligible = next.toSet()
            // A newly added/deleted contact must update the menu already on screen, not
            // require a second long press. The queued action retains no host UI objects.
            resources.update("menu") {
                if (active()) {
                    val menu = currentMenu.get()
                    val target = currentTarget
                    val activity = target?.activity?.get()
                    if (menu != null && target != null && activity != null &&
                        !activity.isFinishing && !activity.isDestroyed) add(menu, activity, target.id)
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
        eligible = emptySet(); directory = null; account?.clear(); query = null
    }
    companion object { private const val ITEM_ID = 0x7A1001 }
}
