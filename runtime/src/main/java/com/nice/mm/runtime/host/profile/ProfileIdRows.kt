package com.nice.mm.runtime.host.profile

import android.app.Activity
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import android.widget.Toast
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.ProfileExtensionSettings
import com.nice.mm.core.host.HostReflection
import com.nice.mm.core.lifecycle.DeferredCleanup
import java.lang.ref.WeakReference

/** Original Preference insertion, anchoring, copy and eight-attempt click binding. */
internal class ProfileIdRows(
    private val context: FeatureContext,
    private val resources: ProfileResources,
) : DeferredCleanup {
    private val screens = arrayOfNulls<WeakReference<Activity>>(8)

    private data class RenderedClick(
        val view: WeakReference<TextView>,
        val listener: View.OnClickListener,
        val title: String,
        val clickable: Boolean,
        val focusable: Int,
    )

    private val renderedClicks = ArrayList<RenderedClick>(8)
    @Volatile private var cleaned = false
    private var cleanupScheduled = false
    private val LABEL = "微信 ID"
    private val CONTACT_USER = "Contact_User"
    private val CONTACT_USERNAME = "Contact_Username"
    private val ROOM_INFO_ID = "RoomInfo_Id"
    private val CHATROOM_PREF_KEY = "nice_profile_id"
    private val CHATROOM_BIND_RETRY_LIMIT = 8
    private val modern = context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220
    private val CHATROOM_ANCHOR_PREF_KEYS =
        arrayOf("expand_room_member", "see_room_member", "room_name")

    enum class ProfileKind {
        CONTACT,
        CHATROOM,
    }

    fun install(loader: ClassLoader) {
        val type = Class.forName("com.tencent.mm.chatroom.ui.ChatroomInfoUI", false, loader)
        val init =
            ProfileReflection.findMethod(type, "initView")
                ?: error("Profile init signature unavailable")
        check(init.returnType == Void.TYPE)
        context.modify(init) { call ->
            val result = call.proceed()
            val activity = call.receiver() as? Activity
            if (activity != null && context.setting(ProfileExtensionSettings.SHOW_ID)) {
                val id = resolveProfileId(activity, ProfileKind.CHATROOM)
                if (id != null) {
                    val weak = WeakReference(activity)
                    resources.post("chatroom-inject", 0) {
                        weak
                            .get()
                            ?.takeUnless { it.isFinishing || it.isDestroyed }
                            ?.let { injectChatroomPreferenceId(it, id) }
                    }
                }
            }
            result
        }
        val click =
            ProfileReflection.findMethod(
                    type,
                    "onPreferenceTreeClick",
                    loader.loadClass("com.tencent.mm.ui.base.preference.q"),
                    loader.loadClass("com.tencent.mm.ui.base.preference.Preference"),
                )
                ?.takeIf { it.returnType == Boolean::class.javaPrimitiveType }
                ?: error("Profile click signature unavailable")
        context.modify(click) { call ->
            val activity = call.receiver() as? Activity
            if (activity != null && preferenceKey(call.argument(1)) == CHATROOM_PREF_KEY) {
                resolveProfileId(activity, ProfileKind.CHATROOM)?.let {
                    copyProfileId(activity, it)
                }
                true
            } else call.proceed()
        }
    }

    private fun injectChatroomPreferenceId(activity: Activity, profileId: String) {
        if (!resources.isActive) return
        if (screens.none { it?.get() === activity }) {
            val index = screens.indexOfFirst { it?.get() == null }
            if (index < 0) {
                resources.reportStage()
                return
            }
            screens[index] = WeakReference(activity)
        }
        val screen = ProfileReflection.invokeMethod(activity, "getPreferenceScreen") ?: return
        val existing = findPreference(screen, CHATROOM_PREF_KEY)
        if (existing != null) {
            bindPreference(existing, profileId)
            notifyPreferenceChanged(screen)
            bindRenderedChatroomRow(activity, profileId)
            return
        }
        val preferenceClass =
            ProfileReflection.loadClass(
                "com.tencent.mm.ui.base.preference.Preference",
                activity.classLoader,
            ) ?: return
        val preference =
            ProfileReflection.newInstance(
                ProfileReflection.findConstructor(preferenceClass, Context::class.java),
                activity,
            ) ?: return
        bindPreference(preference, profileId)
        val anchor = findChatroomAnchorPreference(screen)
        if (!addPreferenceBeforeAnchor(screen, preference, anchor)) {
            resources.reportStage()
            return
        }
        bindRenderedChatroomRow(activity, profileId)
    }

    private fun findChatroomAnchorPreference(screen: Any): Any? {
        for (key in CHATROOM_ANCHOR_PREF_KEYS) {
            findPreference(screen, key)?.let {
                return it
            }
        }
        return null
    }

    private fun findPreference(screen: Any, key: String): Any? {
        val preference =
            (screen.javaClass.classLoader ?: error("Profile preference loader unavailable"))
                .loadClass("com.tencent.mm.ui.base.preference.Preference")
        val method =
            ProfileReflection.findMethod(screen.javaClass, "h", String::class.java)?.takeIf {
                it.returnType == preference
            } ?: error("Profile preference lookup unavailable")
        return ProfileReflection.invokeOrThrow(method, screen, key)
    }

    private fun addPreferenceBeforeAnchor(screen: Any, preference: Any, anchor: Any?): Boolean {
        val method =
            ProfileReflection.findMethod(screen.javaClass, "m", String::class.java)?.takeIf {
                it.returnType == Int::class.javaPrimitiveType
            } ?: error("Profile preference index unavailable")
        fun index(key: String): Int? =
            (ProfileReflection.invokeOrThrow(method, screen, key) as? Int)?.takeIf { it >= 0 }
        val position =
            anchor?.let { preferenceKey(it)?.let(::index) }
                ?: CHATROOM_ANCHOR_PREF_KEYS.firstNotNullOfOrNull(::index)
                ?: 0
        val add =
            ProfileReflection.findMethod(
                    screen.javaClass,
                    "d",
                    preference.javaClass,
                    Int::class.javaPrimitiveType!!,
                )
                ?.takeIf { it.returnType == Void.TYPE }
                ?: error("Profile preference insertion unavailable")
        // g0.d already notifies its adapter. Do not issue a second layout pass.
        ProfileReflection.invokeOrThrow(add, screen, preference, position)
        return true
    }

    private fun setPreferenceKey(preference: Any, key: String) {
        val method =
            ProfileReflection.findMethod(preference.javaClass, if (modern) "H" else "J", String::class.java)
                ?: error("Profile preference key signature unavailable")
        ProfileReflection.invokeOrThrow(method, preference, key)
    }

    private fun bindPreference(preference: Any, profileId: String) {
        // Verified 3180 Preference: J sets key, S title, P summary. No mutation-based probing.
        val title =
            ProfileReflection.findMethod(preference.javaClass, if (modern) "R" else "S", CharSequence::class.java)
                ?: error("Profile preference title signature unavailable")
        val summary =
            ProfileReflection.findMethod(preference.javaClass, if (modern) "N" else "P", CharSequence::class.java)
                ?: error("Profile preference summary signature unavailable")
        ProfileReflection.invokeOrThrow(title, preference, "$LABEL：$profileId")
        ProfileReflection.invokeOrThrow(summary, preference, "")
        setPreferenceKey(preference, CHATROOM_PREF_KEY)
    }

    private fun bindRenderedChatroomRow(activity: Activity, profileId: String, attempt: Int = 0) {
        val weak = WeakReference(activity)
        resources.post("chatroom-bind", if (attempt == 0) 0L else 120L) {
            val activity =
                weak.get()?.takeUnless { it.isFinishing || it.isDestroyed } ?: return@post
            val decor = activity.window?.decorView as? ViewGroup ?: return@post
            val title = "$LABEL：$profileId"
            val titleView =
                findTextView(decor) { it == title }
                    ?: findTextView(decor) { it.startsWith("$LABEL：") && it.contains(profileId) }
            if (titleView != null) {
                bindRenderedClickTargets(titleView, activity, profileId)
                return@post
            }
            if (attempt + 1 < CHATROOM_BIND_RETRY_LIMIT) {
                bindRenderedChatroomRow(activity, profileId, attempt + 1)
            }
        }
    }

    private fun clickListener(view: View): View.OnClickListener? {
        val info =
            HostReflection.findField(View::class.java, "mListenerInfo").get(view) ?: return null
        return HostReflection.findField(info.javaClass, "mOnClickListener").get(info)
            as? View.OnClickListener
    }

    private fun restoreRenderedClick(binding: RenderedClick) {
        val view = binding.view.get() ?: return
        // A recycled row or another owner may already have replaced our listener.
        if (clickListener(view) !== binding.listener) return
        view.setOnClickListener(null)
        view.isClickable = binding.clickable
        view.focusable = binding.focusable
    }

    private fun restoreRenderedClicks() {
        var failure: Throwable? = null
        val iterator = renderedClicks.iterator()
        while (iterator.hasNext()) {
            try {
                restoreRenderedClick(iterator.next())
                iterator.remove()
            } catch (error: Throwable) {
                failure = error
            }
        }
        failure?.let { throw it }
    }

    private fun bindRenderedClickTargets(
        titleView: TextView,
        activity: Activity,
        profileId: String,
    ) {
        val title = "$LABEL：$profileId"
        renderedClicks.removeAll { it.view.get() == null }
        val previous = renderedClicks.firstOrNull { it.view.get() === titleView }
        if (previous != null) {
            if (previous.title == title && clickListener(titleView) === previous.listener) return
            restoreRenderedClick(previous)
            renderedClicks.remove(previous)
        }
        // The native Preference click hook handles the whole row. A title fallback must never
        // replace a host listener or change parent containers, sibling rows or the list itself.
        if (clickListener(titleView) != null) return
        if (renderedClicks.size >= 8) {
            resources.reportStage()
            return
        }
        val weak = WeakReference(activity)
        val listener =
            View.OnClickListener { view ->
                if (resources.isActive && (view as? TextView)?.text?.toString() == title)
                    weak.get()?.let { copyProfileId(it, profileId) }
            }
        val binding =
            RenderedClick(
                WeakReference(titleView),
                listener,
                title,
                titleView.isClickable,
                titleView.focusable,
            )
        renderedClicks.add(binding)
        titleView.setOnClickListener(listener)
        titleView.isClickable = true
        titleView.isFocusable = false
    }

    private fun preferenceKey(preference: Any?): String? =
        preference?.let { ProfileReflection.readField(it, "q") as? String }

    private fun notifyPreferenceChanged(screen: Any) {
        val notify =
            ProfileReflection.findMethod(screen.javaClass, "notifyDataSetChanged")
                ?: error("Profile preference notification unavailable")
        ProfileReflection.invokeOrThrow(notify, screen)
    }

    fun resolveProfileId(activity: Activity, kind: ProfileKind): String? {
        val intent = activity.intent
        val direct =
            when (kind) {
                ProfileKind.CONTACT ->
                    firstNonBlank(
                        intent.getStringExtra(CONTACT_USER),
                        intent.getStringExtra(CONTACT_USERNAME),
                    )
                ProfileKind.CHATROOM -> intent.getStringExtra(ROOM_INFO_ID)
            }
        if (!direct.isNullOrBlank()) return direct.trim()
        val extras = intent.extras ?: return null
        for (key in extras.keySet()) {
            val value = runCatching { extras.getString(key) }.getOrNull()?.trim().orEmpty()
            if (value.isBlank()) continue
            if (kind == ProfileKind.CHATROOM && isChatroomId(value)) return value
            if (kind == ProfileKind.CONTACT && isPossibleContactId(value)) return value
        }
        return null
    }

    private fun firstNonBlank(vararg values: String?): String? {
        return values.firstOrNull { !it.isNullOrBlank() }?.trim()
    }

    private fun isChatroomId(value: String): Boolean {
        return value.endsWith("@chatroom") || value.endsWith("@im.chatroom")
    }

    private fun isPossibleContactId(value: String): Boolean {
        return WeChatIdRules.isLikelyContactId(value)
    }

    private fun copyProfileId(activity: Activity, profileId: String) {
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        clipboard?.setPrimaryClip(ClipData.newPlainText(LABEL, profileId))
        Toast.makeText(activity, "已复制ID", Toast.LENGTH_SHORT).show()
    }

    private fun findTextView(group: ViewGroup, predicate: (String) -> Boolean): TextView? {
        var visited = 0
        fun walk(view: View, depth: Int): TextView? {
            if (++visited > 512 || depth > 16) return null
            if (view is TextView && predicate(view.text?.toString().orEmpty())) return view
            if (view is ViewGroup)
                for (index in 0 until view.childCount) {
                    if (visited >= 512) break
                    walk(view.getChildAt(index), depth + 1)?.let {
                        return it
                    }
                }
            return null
        }
        return walk(group, 0)
    }

    override fun close() {
        synchronized(this) {
            if (cleaned || cleanupScheduled) return
            cleanupScheduled = true
        }
        try {
            resources.cleanup("id-cleanup") {
                try {
                    restoreRenderedClicks()
                    screens.forEach { weak ->
                        weak?.get()?.let { activity ->
                            val screen =
                                ProfileReflection.invokeMethod(activity, "getPreferenceScreen")
                            val preference = screen?.let { findPreference(it, CHATROOM_PREF_KEY) }
                            if (screen != null && preference != null) {
                                val remove =
                                    ProfileReflection.findMethod(
                                            screen.javaClass,
                                            "u",
                                            preference.javaClass,
                                        )
                                        ?.takeIf {
                                            it.returnType == Boolean::class.javaPrimitiveType
                                        } ?: error("Profile preference removal unavailable")
                                check(
                                    ProfileReflection.invokeOrThrow(remove, screen, preference) ==
                                        true
                                ) {
                                    "Profile preference removal failed"
                                }
                            }
                        }
                    }
                    screens.fill(null)
                    cleaned = true
                } finally {
                    synchronized(this) { cleanupScheduled = false }
                }
            }
        } catch (failure: Throwable) {
            synchronized(this) { cleanupScheduled = false }
            throw failure
        }
    }

    override fun cleanupComplete() = cleaned
}
