package com.nice.mm.runtime.host.profile

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Shader
import android.util.TypedValue
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.HostReflection
import com.nice.mm.runtime.host.monet.MonetServices
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference
import java.util.concurrent.CopyOnWriteArrayList

/** Shared insertion point for rows rendered by NormalProfileHeaderPreference. */
internal class ProfileHeader(
    private val context: FeatureContext,
    private val resources: ProfileResources,
    private val targets: ProfileTargets,
) : com.nice.mm.core.lifecycle.DeferredCleanup {
    interface Provider {
        fun getHeaderText(activity: Activity, profile: ProfileIdentity): String?

        fun getHeaderColorSpec(activity: Activity): String? = null
    }

    private class Row(val owner: Any, val text: String, val color: String?)

    /** Host fields are resolved once per installation on the control worker. */
    private class NativeBinding(loader: ClassLoader, headerType: Class<*>, modern: Boolean) {
        private val holderType = loader.loadClass(if (modern) "rz3.ab" else "qy3.ab")
        private val contact = HostReflection.findField(headerType, "K")
        private val group = HostReflection.findField(headerType, "M")
        private val username = HostReflection.findMethod(contact.type, if (modern) "a1" else "b1")
        private val owner = HostReflection.findField(holderType, "J")
        private val root = HostReflection.findField(holderType, "G")
        private val touch = HostReflection.findField(holderType, "I")
        private val templates =
            listOf("m", "o", "l", "h").map { HostReflection.findField(holderType, it) }

        init {
            check(group.type == String::class.java && username.returnType == String::class.java)
            check(owner.type == headerType && root.type == View::class.java)
            check(touch.type == View.OnTouchListener::class.java)
            check(templates.all { TextView::class.java.isAssignableFrom(it.type) })
        }

        fun identity(activity: Activity, header: Any): ProfileIdentity? =
            ProfileIdentity.resolve(
                activity,
                contact.get(header)?.let { username.invoke(it) as? String },
                group.get(header) as? String,
            )

        fun template(header: Any, viewRoot: ViewGroup): Pair<TextView, View.OnTouchListener?>? {
            val holder = viewRoot.tag ?: return null
            if (
                !holderType.isInstance(holder) ||
                    owner.get(holder) !== header ||
                    root.get(holder) !== viewRoot
            )
                return null
            for (field in templates) {
                val row = field.get(holder) as? TextView ?: continue
                val parent = row.parent as? LinearLayout ?: continue
                if (parent.orientation != LinearLayout.VERTICAL) continue
                var ancestor: View? = parent
                repeat(16) {
                    if (ancestor === viewRoot)
                        return row to (touch.get(holder) as? View.OnTouchListener)
                    ancestor = ancestor?.parent as? View
                }
            }
            return null
        }
    }

    private var native: NativeBinding? = null
    private val ROW_TAG = Any()
    private val roots = arrayOfNulls<WeakReference<ViewGroup>>(8)
    @Volatile private var closing = false
    private var cleanupScheduled = false
    private val providers = CopyOnWriteArrayList<Provider>()
    @Volatile private var currentActivity: WeakReference<Activity>? = null
    @Volatile private var currentHeader: WeakReference<View.OnLongClickListener>? = null
    @Volatile private var currentRoot: WeakReference<View>? = null
    @Volatile private var currentGroupId: String? = null
    @Volatile private var currentMemberId: String? = null

    fun install(loader: ClassLoader) {
        val modern = context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220
        val type =
            loader.loadClass("com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference")
        val method =
            ProfileReflection.findDeclaredMethod(type, if (modern) "x" else "B", View::class.java)?.takeIf {
                it.returnType == Void.TYPE
            }
                ?: if (modern) error("Profile header signature unavailable") else targets.locate(
                    DexQuery(
                        "profile_extension.header",
                        1,
                        listOf("[onBindView] never attach!"),
                        type.name,
                        "void",
                        listOf("android.view.View"),
                        0,
                    )
                )
        native = NativeBinding(loader, type, modern)
        context.modify(method) { call ->
            val result = call.proceed()
            runCatching {
                    bind(call.receiver() as? View.OnLongClickListener, call.argument(0) as? View)
                }
                .onFailure { resources.report(it) }
            result
        }
    }

    fun addProvider(provider: Provider) {
        providers.addIfAbsent(provider)
    }

    fun removeProvider(provider: Provider) {
        providers.remove(provider)
    }

    fun refreshCurrentGroupProfile(groupId: String) {
        if (currentGroupId != groupId) return
        currentMemberId?.let { refreshCurrentProfile(groupId, it) }
    }

    fun refreshCurrentProfile(groupId: String?, memberId: String) {
        if (currentGroupId != groupId || currentMemberId != memberId) return
        resources.post("header-refresh", 0) {
            val activity = currentActivity?.get() ?: return@post
            val header = currentHeader?.get() ?: return@post
            val root = currentRoot?.get() ?: return@post
            if (
                currentGroupId == groupId &&
                    currentMemberId == memberId &&
                    !activity.isFinishing &&
                    !activity.isDestroyed
            )
                bind(header, root)
        }
    }

    private fun bind(header: View.OnLongClickListener?, root: View?) {
        if (closing || !resources.isActive || header == null || root == null) return
        val viewRoot = root as? ViewGroup ?: return
        if (roots.none { it?.get() === viewRoot }) {
            val slot = roots.indexOfFirst { it?.get() == null }
            if (slot < 0) {
                resources.reportStage()
                return
            }
            roots[slot] = WeakReference(viewRoot)
        }
        val existingRows = findViews(viewRoot) { (it.tag as? Row)?.owner === ROW_TAG }
        if (providers.isEmpty()) {
            existingRows.forEach { (it.parent as? ViewGroup)?.removeView(it) }
            return
        }
        var context = root.context
        while (context is ContextWrapper && context !is Activity) context = context.baseContext
        val activity = context as? Activity ?: return
        currentActivity = WeakReference(activity)
        currentHeader = WeakReference(header)
        currentRoot = WeakReference(root)
        val profile =
            native?.identity(activity, header)
                ?: ProfileIdentity.resolve(activity, null, null)
                ?: return
        currentGroupId = profile.groupId
        currentMemberId = profile.memberId
        // 3180 stores these rows and their touch handler in qy3.ab. This path does not
        // depend on Android hidden fields or on the identity of instrumented listeners.
        val binding = native?.template(header, viewRoot) ?: listenerTemplate(viewRoot, header)
        if (binding == null) {
            resources.reportStage()
            return
        }
        val (template, touch) = binding
        val parent = template.parent as LinearLayout
        val rows =
            providers.mapNotNull { provider ->
                val text =
                    runCatching { provider.getHeaderText(activity, profile) }
                        .onFailure { resources.report(it) }
                        .getOrNull() ?: return@mapNotNull null
                Row(ROW_TAG, text, provider.getHeaderColorSpec(activity))
            }
        if (
            rows.size == existingRows.size &&
                rows.indices.all { index ->
                    val previous = existingRows[index].tag as? Row
                    val row = existingRows[index] as? TextView
                    row?.parent === parent &&
                        previous?.text == rows[index].text &&
                        previous.color == rows[index].color &&
                        (!rows[index].color.isNullOrBlank() ||
                            MonetServices.nativeTextColors(row) == MonetServices.nativeTextColors(template)) &&
                        matchesTemplate(row, template)
                }
        )
            return
        existingRows.forEach { (it.parent as? ViewGroup)?.removeView(it) }
        rows.forEach { data ->
            val row =
                TextView(template.context).apply {
                    id = View.generateViewId()
                    tag = data
                    layoutParams =
                        LinearLayout.LayoutParams(
                            template.layoutParams as LinearLayout.LayoutParams
                        )
                    setTextSize(TypedValue.COMPLEX_UNIT_PX, template.textSize)
                    setTextColor(MonetServices.nativeTextColors(template))
                    typeface = template.typeface
                    gravity = template.gravity
                    includeFontPadding = template.includeFontPadding
                    textDirection = template.textDirection
                    setPaddingRelative(
                        template.paddingStart,
                        template.paddingTop,
                        template.paddingEnd,
                        template.paddingBottom,
                    )
                    setLineSpacing(template.lineSpacingExtra, template.lineSpacingMultiplier)
                    this.text = data.text
                    applyColorSpec(this, data.color)
                    if (touch != null) setOnTouchListener(touch)
                    setOnLongClickListener {
                        val ownId = id
                        try {
                            id = template.id
                            header.onLongClick(this)
                        } finally {
                            id = ownId
                        }
                    }
                }
            parent.addView(row)
        }
    }

    private fun listenerTemplate(
        root: ViewGroup,
        header: View.OnLongClickListener,
    ): Pair<TextView, View.OnTouchListener?>? {
        val templates =
            findViews(root) { it is TextView && listenerInfoLongClick(it) === header }
                .filterIsInstance<TextView>()
        val parent =
            templates.map { it.parent }.distinct().singleOrNull() as? LinearLayout ?: return null
        if (parent.orientation != LinearLayout.VERTICAL) return null
        val row = templates.firstOrNull() ?: return null
        return row to listenerInfoTouch(row)
    }

    private fun matchesTemplate(row: TextView, template: TextView): Boolean {
        val old = row.layoutParams as? LinearLayout.LayoutParams ?: return false
        val current = template.layoutParams as? LinearLayout.LayoutParams ?: return false
        return row.textSize == template.textSize &&
            row.typeface == template.typeface &&
            row.gravity == template.gravity &&
            row.includeFontPadding == template.includeFontPadding &&
            row.textDirection == template.textDirection &&
            row.paddingStart == template.paddingStart &&
            row.paddingTop == template.paddingTop &&
            row.paddingEnd == template.paddingEnd &&
            row.paddingBottom == template.paddingBottom &&
            row.lineSpacingExtra == template.lineSpacingExtra &&
            row.lineSpacingMultiplier == template.lineSpacingMultiplier &&
            old.width == current.width &&
            old.height == current.height &&
            old.weight == current.weight &&
            old.gravity == current.gravity &&
            old.leftMargin == current.leftMargin &&
            old.topMargin == current.topMargin &&
            old.rightMargin == current.rightMargin &&
            old.bottomMargin == current.bottomMargin
    }

    private fun applyColorSpec(view: TextView, raw: String?) {
        val parts =
            raw.orEmpty()
                .split(',')
                .mapNotNull { runCatching { Color.parseColor(it.trim()) }.getOrNull() }
                .take(3)
        MonetUiTheme.protectForeground(view, parts.isNotEmpty())
        if (parts.isEmpty()) return
        val singleColor = parts.all { it == parts[0] }
        view.paint.shader =
            if (singleColor) null
            else LinearGradient(0f, 0f, 1000f, 0f, parts.toIntArray(), null, Shader.TileMode.CLAMP)
        if (singleColor) view.setTextColor(parts[0])
    }

    private fun listenerInfo(view: View): Any? = ProfileReflection.readField(view, "mListenerInfo")

    private fun listenerInfoLongClick(view: View): Any? =
        listenerInfo(view)?.let { ProfileReflection.readField(it, "mOnLongClickListener") }

    private fun listenerInfoTouch(view: View): View.OnTouchListener? =
        listenerInfo(view)?.let {
            ProfileReflection.readField(it, "mOnTouchListener") as? View.OnTouchListener
        }

    private fun findViews(root: ViewGroup, predicate: (View) -> Boolean): List<View> {
        val result = ArrayList<View>()
        var visited = 0
        fun walk(view: View, depth: Int) {
            if (++visited > 512 || depth > 16) return
            if (predicate(view)) result += view
            if (view is ViewGroup)
                for (i in 0 until view.childCount) {
                    if (visited >= 512) break
                    walk(view.getChildAt(i), depth + 1)
                }
        }
        walk(root, 0)
        return result
    }

    @Volatile private var cleaned = false

    override fun cleanupComplete() = cleaned

    override fun close() {
        closing = true
        providers.clear()
        synchronized(this) {
            if (cleaned || cleanupScheduled) return
            cleanupScheduled = true
        }
        try {
            resources.cleanup("header-cleanup") {
                try {
                    roots.forEach { weak ->
                        weak?.get()?.let { view ->
                            findViews(view) { (it.tag as? Row)?.owner === ROW_TAG }
                                .forEach { (it.parent as? ViewGroup)?.removeView(it) }
                        }
                    }
                    roots.fill(null)
                    currentActivity = null
                    currentHeader = null
                    currentRoot = null
                    currentGroupId = null
                    currentMemberId = null
                    native = null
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
}
