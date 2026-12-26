package com.nice.mm.runtime.host.sidepanel

import android.app.Activity
import android.graphics.Color
import android.graphics.Rect
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.nice.mm.runtime.host.home.HomeScrollTitleSuppression
import com.nice.mm.runtime.host.sidepanel.PanelLog as HLog
import com.nice.mm.runtime.host.sidepanel.PanelReflection as KavaReflector
import com.nice.mm.runtime.host.sidepanel.PanelServices as FeatureContext
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicBoolean

internal class HomeSidePanelRuntime(private val context: FeatureContext) {
    private val active = AtomicBoolean(true)

    private fun isActive() = active.get() && context.isActive()

    private fun postActive(action: () -> Unit) {
        if (isActive()) handler.post { if (isActive()) action() }
    }

    private val HOME_TITLE = Regex("""微信(?:[（(]\d+\+?[）)])?""")
    private val installedAt = android.os.SystemClock.uptimeMillis()
    private val handler = context.main
    private val sessions = Collections.synchronizedMap(WeakHashMap<Activity, Session>())

    private var scrollTitleContract: HomeScrollTitleSuppression.Contract? = null
    private var tabFields: TabFields? = null

    /** Resolve once, not on layout or pre-draw. Do not hold the Activity or a page instance. */
    private class TabFields(launcher: Class<*>) {
        private val home = launcher.getDeclaredField("i").apply { isAccessible = true }
        private val tabs = home.type.getDeclaredField("t").apply { isAccessible = true }
        private val page = tabs.type.getDeclaredField("e").apply { isAccessible = true }

        init {
            check(home.type.name == "com.tencent.mm.ui.HomeUI" &&
                tabs.type.name == "com.tencent.mm.ui.MainTabUI" && page.type == Integer.TYPE)
            check(listOf(home, tabs, page).none { Modifier.isStatic(it.modifiers) })
        }

        fun isHome(activity: Activity): Boolean {
            val current = home.get(activity) ?: return false
            return page.getInt(tabs.get(current) ?: return false) == 0
        }
    }
    private val prefs = context.preferences
    private val listener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (
                key == null ||
                    key == HomeSidePanelSettings.KEY_SHOW_PROFILE ||
                    key == HomeSidePanelSettings.KEY_ENABLE ||
                    key == HomeSidePanelSettings.KEY_SIGNATURE ||
                    key == HomeSidePanelSettings.KEY_SHORTCUTS
            ) {
                postActive {
                    sessions.values.toList().forEach {
                        if (key == HomeSidePanelSettings.KEY_SHORTCUTS) it.refreshShortcuts()
                        it.refresh()
                    }
                }
            }
        }

    private val effectPrefs = prefs
    private val effectListener =
        android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key?.startsWith("avatar_effect_") == true)
                postActive { sessions.values.toList().forEach { it.refreshEffect() } }
        }

    fun install() {
        if (!isActive()) return
        effectPrefs.registerOnSharedPreferenceChangeListener(effectListener)
        prefs.registerOnSharedPreferenceChangeListener(listener)
        val launcher = Class.forName("com.tencent.mm.ui.LauncherUI", false, context.hostClassLoader())
        if (context.modern) {
            tabFields = TabFields(launcher)
            scrollTitleContract = HomeScrollTitleSuppression.Contract(context.hostClassLoader(), true)
        } else {
            scrollTitleContract = runCatching {
                HomeScrollTitleSuppression.Contract(context.hostClassLoader())
            }.onFailure(context.feature::report).getOrNull()
        }
        context.feature.modify(
            View::class.java.getDeclaredMethod("setVisibility", Int::class.javaPrimitiveType!!)
        ) { call ->
            if (isActive()) HomeScrollTitleSuppression.intercept(call) else call.proceed()
        }
        hook(launcher, "onCreate", arrayOf(Bundle::class.java)) {
            (it.thisObject as? Activity)?.let(::attach)
        }
        hook(launcher, "onPause", emptyArray()) {
            (it.thisObject as? Activity)?.let { activity -> sessions[activity]?.pauseEffect() }
        }
        hook(launcher, "onResume", emptyArray()) {
            (it.thisObject as? Activity)?.let { activity ->
                attach(activity)
                sessions[activity]?.resumeEffect()
            }
        }
        hook(launcher, "onDestroy", emptyArray()) { (it.thisObject as? Activity)?.let(::detach) }
        hook(launcher, "onWindowFocusChanged", arrayOf(Boolean::class.javaPrimitiveType!!)) {
            (it.thisObject as? Activity)?.let { activity ->
                if (it.args.firstOrNull() == true) {
                    attach(activity)
                    sessions[activity]?.resumeEffect()
                } else sessions[activity]?.pauseEffect()
            }
        }
        bootstrapHomepage(launcher)
    }

    private fun bootstrapHomepage(launcher: Class<*>) {
        // Both lifecycle trackers may be installed after the first resume/focus.
        // Resolve the verified native accessor once; never scan the view tree here.
        val getInstance = requireNotNull(KavaReflector.findMethod(launcher, "getInstance"))
        check(Modifier.isStatic(getInstance.modifiers) && getInstance.returnType == launcher)
        val bootstrap =
            object : Runnable {
                private var attempts = 0

                override fun run() {
                    if (!isActive() || sessions.isNotEmpty()) return
                    attempts++
                    fun usable(activity: Activity): Boolean =
                        isLauncher(activity) && !activity.isFinishing && !activity.isDestroyed
                    val current =
                        context.currentActivity()?.takeIf(::usable)
                            ?: (KavaReflector.invoke(getInstance, null) as? Activity)?.takeIf(
                                ::usable
                            )
                    current?.let(::attachNow)
                    // Installation-only, at most 40 attempts / 9.75 seconds. destroy()
                    // clears this Handler; the active gate also rejects raced callbacks.
                    if (isActive() && sessions.isEmpty() && attempts < 40) {
                        handler.postDelayed(this, 250L)
                    }
                }
            }
        postActive { bootstrap.run() }
    }

    private fun hook(
        owner: Class<*>,
        name: String,
        params: Array<Class<*>>,
        action: (PanelActivityCall) -> Unit,
    ) {
        val method = requireNotNull(KavaReflector.findMethodRecursive(owner, name, *params))
        check(method.returnType == Void.TYPE && !Modifier.isStatic(method.modifiers))
        context.feature.after(method) { call ->
            if (isActive() && Looper.myLooper() == Looper.getMainLooper())
                action(
                    PanelActivityCall(
                        call.receiver(),
                        Array(call.argumentCount()) { call.argument(it) },
                    )
                )
        }
    }

    fun onChatChanged(activity: Activity, entered: Boolean) {
        postActive { sessions[activity]?.setChatVisible(entered) }
    }

    fun attach(activity: Activity) {
        if (!isActive() || !isLauncher(activity)) return
        if (Looper.myLooper() == Looper.getMainLooper()) attachNow(activity)
        else postActive { attachNow(activity) }
    }

    private fun attachNow(activity: Activity) {
        if (!isActive() || !isLauncher(activity) || activity.isFinishing || activity.isDestroyed)
            return
        context.rememberLauncher(activity)
        sessions[activity]?.let {
            it.recoverFromResume()
            return
        }
        runCatching {
                if (sessions.size >= 2) {
                    val previous = sessions.entries.first()
                    previous.value.detach()
                    sessions.remove(previous.key)
                }
                val session = Session(activity)
                sessions[activity] = session
                try {
                    session.attach()
                } catch (failure: Throwable) {
                    runCatching { session.detach() }.onSuccess { sessions.remove(activity) }
                    throw failure
                }
            }
            .onFailure { HLog.e("[Nice:HomeSidePanel] attach failed", it) }
    }

    private fun detach(activity: Activity) {
        postActive {
            sessions[activity]?.let {
                it.detach()
                sessions.remove(activity)
            }
        }
    }

    fun invalidate() {
        active.set(false)
    }

    fun activityDestroyed(activity: Activity) {
        sessions[activity]?.let { session ->
            runCatching {
                    session.detach()
                    sessions.remove(activity)
                }
                .onFailure(context.feature::report)
        }
    }

    fun destroy() {
        invalidate()
        prefs.unregisterOnSharedPreferenceChangeListener(effectListener)
        prefs.unregisterOnSharedPreferenceChangeListener(listener)
        handler.removeCallbacksAndMessages(null)
        var failure: Throwable? = null
        sessions.entries.toList().forEach { (activity, session) ->
            try {
                session.detach()
                sessions.remove(activity)
            } catch (error: Throwable) {
                failure = error
                context.feature.report(error)
            }
        }
        failure?.let { throw it }
    }

    fun refreshTheme() {
        if (isActive()) sessions.values.toList().forEach { it.refreshTheme() }
    }

    fun refreshCards() {
        postActive {
            sessions.values.toList().forEach {
                it.refreshCards()
                it.refresh()
            }
        }
    }

    private fun isLauncher(activity: Activity): Boolean =
        activity.application === context.application && activity.javaClass.name == "com.tencent.mm.ui.LauncherUI"

    private inner class Session(private val activity: Activity) {
        private val decor = activity.window.decorView as ViewGroup
        private val drawer = HomeSidePanelDrawer(activity, context) { close() }
        private var header: ViewGroup? = null
        private var avatarEffect: AvatarHeaderEffect? = null
        private var effectTarget: View? = null
        private var effectContent: View? = null
        private val nativeTitles = WeakHashMap<View, android.graphics.drawable.Drawable?>()

        private fun showProfile(): Boolean =
            prefs.getBoolean(HomeSidePanelSettings.KEY_SHOW_PROFILE, true)

        private fun restoreNativeTitle() {
            if (nativeTitles.isEmpty()) return
            avatarEffect?.stop()
            nativeTitles.entries.toList().forEach { (view, original) ->
                if (view.foreground === avatarEffect) view.foreground = original
            }
            nativeTitles.clear()
        }

        private fun bindNativeTitle(visible: Boolean) {
            if (!visible) {
                restoreNativeTitle()
                return
            }
            val host = header?.parent as? ViewGroup ?: findActionBarContent(decor) ?: return
            val titleRoot = host.findViewById<View>(hostResourceId("gp")) ?: return
            fun titleText(view: View): TextView? {
                if (view is TextView && view.text.toString().trim().startsWith("微信")) return view
                if (view is ViewGroup)
                    for (i in 0 until view.childCount) titleText(view.getChildAt(i))?.let {
                        return it
                    }
                return null
            }
            val text = titleText(titleRoot) ?: return
            val target =
                if (titleRoot is TextView) titleRoot.parent as? ViewGroup ?: titleRoot
                else titleRoot
            if (effectTarget !== target) {
                restoreNativeTitle()
                avatarEffect?.stop()
                avatarEffect = null
                effectTarget = target
            }
            effectContent = text
            if (!nativeTitles.containsKey(target)) nativeTitles[target] = target.foreground
        }

        fun refreshTheme() { drawer.refreshTheme() }

        fun refreshShortcuts() {
            drawer.refreshShortcuts()
        }

        fun refreshCards() {
            drawer.refreshAll()
        }

        private var effectPaused = false

        fun pauseEffect() {
            drawer.setActive(false)
            effectPaused = true
            avatarEffect?.stop()
        }

        fun resumeEffect() {
            drawer.setActive(true)
            effectPaused = false
            refreshEffect()
        }

        fun refreshEffect() {
            val root =
                if (showProfile()) header?.findViewWithTag<View>("nice_side_avatar_effect")
                else effectTarget
            root ?: return
            val keys = PanelAvatarSettings
            val show =
                attached &&
                    !effectPaused &&
                    root.isShown &&
                    root.hasWindowFocus() &&
                    (!chatVisible || retainsHomeTitle()) &&
                    isWechatTab() &&
                    HomeSidePanelSettings.enabled(prefs) &&
                    (effectPrefs.getBoolean(keys.KEY_AVATAR_EFFECT, false) ||
                        effectPrefs.getBoolean(keys.KEY_AVATAR_LIGHTNING, false))
            if (!show) {
                avatarEffect?.stop()
                if (root.foreground === avatarEffect) root.foreground = null
                return
            }
            val effect =
                avatarEffect
                    ?: AvatarHeaderEffect(
                            root,
                            if (showProfile()) avatar else effectContent,
                            ::isActive,
                        )
                        .also { avatarEffect = it }
            if (root.foreground !== effect) root.foreground = effect
            effect.update(
                effectPrefs.getString(keys.KEY_AVATAR_COLOR, PanelPalette.DEFAULT).orEmpty(),
                effectPrefs.getInt(keys.KEY_AVATAR_SPEED, 2400),
                effectPrefs.getFloat(keys.KEY_AVATAR_WIDTH, 1.4f),
                effectPrefs.getBoolean(keys.KEY_AVATAR_LIGHTNING, false),
            )
        }

        private val replacedTitles = WeakHashMap<View, Int>()
        private var scrollTitleLease: HomeScrollTitleSuppression.Lease? = null

        private fun restoreScrollTitle() {
            scrollTitleLease?.close()
            scrollTitleLease = null
        }

        private fun restoreTitles() {
            replacedTitles.entries.toList().forEach { (view, visibility) ->
                if (view.visibility == View.INVISIBLE) view.visibility = visibility
            }
            replacedTitles.clear()
        }

        // Fixed IDs for this Activity's host resources: never resolve names in global-layout
        // callbacks.
        private val hostResourceIds = HashMap<String, Int>()

        private fun hostResourceId(name: String): Int =
            hostResourceIds.getOrPut(name) {
                activity.resources.getIdentifier(name, "id", activity.packageName)
            }

        // The chat ENTER event precedes the transition. Retain the home presentation until
        // the bound native title actually changes; a separate home toolbar stays owned by home.
        private fun retainsHomeTitle(): Boolean {
            val host = header?.parent as? ViewGroup ?: return false
            val titleId = hostResourceId("gp")
            if (titleId == 0) return false
            val title = host.findViewById<View>(titleId) ?: return false
            fun isHomeText(view: View): Boolean {
                if (view is TextView)
                    return HOME_TITLE.matches(view.text?.toString()?.trim().orEmpty())
                if (view is ViewGroup)
                    for (i in 0 until view.childCount) {
                        if (isHomeText(view.getChildAt(i))) return true
                    }
                return false
            }
            return isHomeText(title)
        }

        private fun updateTitleSpace(visible: Boolean) {
            if (!visible) {
                restoreTitles()
                return
            }
            val host = header?.parent as? ViewGroup ?: return
            val titleId = hostResourceId("gp")
            if (titleId == 0) return
            val title = host.findViewById<View>(titleId) ?: return
            if (!replacedTitles.containsKey(title)) replacedTitles[title] = title.visibility
            if (title.visibility != View.INVISIBLE) title.visibility = View.INVISIBLE
        }

        private fun updateScrollableTitle() {
            val contract = scrollTitleContract ?: return
            val current = scrollTitleLease?.row()
            if (current?.isAttachedToWindow == true && current.rootView === decor) {
                scrollTitleLease?.ensure()
                return
            }

            // The TaskBar header may be outside the attached child set while scrolled.
            // Reuse the existing layout-driven discovery while a title is unbound.
            fun find(view: View, depth: Int): View? {
                if (depth > 24) return null
                if (contract.isTaskBar(view)) return contract.row(view)
                if (view is ViewGroup) {
                    for (index in 0 until view.childCount) {
                        find(view.getChildAt(index), depth + 1)?.let { return it }
                    }
                }
                return null
            }
            val row = find(decor, 0) ?: return
            if (row !== current) {
                restoreScrollTitle()
                scrollTitleLease = contract.acquire(
                    row, HomeScrollTitleSuppression.Owner.SIDE_PANEL,
                )
            }
            scrollTitleLease?.ensure()
        }

        private fun sizeHeader(): Boolean {
            val root = header ?: return false
            val host = root.parent as? ViewGroup ?: return false
            val density = activity.resources.displayMetrics.density
            fun dp(value: Int) = (value * density + .5f).toInt()
            val verticalPadding = ((host.height - dp(58)) / 2).coerceIn(0, dp(9))
            if (root.paddingTop != verticalPadding)
                root.setPadding(dp(13), verticalPadding, dp(18), verticalPadding)
            header?.findViewWithTag<View>("nice_side_avatar_effect")?.let { wrap ->
                val side = minOf(dp(58), host.height).coerceAtLeast(dp(38))
                if (wrap.layoutParams.width != side || wrap.layoutParams.height != side) {
                    wrap.layoutParams = LinearLayout.LayoutParams(side, side)
                }
                val image = wrap.findViewWithTag<View>("nice_side_avatar") ?: avatar
                if (image != null) {
                    val imageSide = minOf(dp(38), side)
                    val imageLp = image.layoutParams as? android.widget.FrameLayout.LayoutParams
                    if (
                        imageLp == null ||
                            imageLp.width != imageSide ||
                            imageLp.height != imageSide ||
                            imageLp.gravity != Gravity.CENTER
                    ) {
                        image.layoutParams =
                            android.widget.FrameLayout.LayoutParams(
                                imageSide,
                                imageSide,
                                Gravity.CENTER,
                            )
                    }
                }
            }

            val nick = name ?: return false
            if (host.width <= 0 || host.height < dp(38)) return false
            val buttonsId = hostResourceId("coz")
            val buttons = if (buttonsId != 0) host.findViewById<View>(buttonsId) else null
            val right =
                if (buttons != null && buttons.visibility == View.VISIBLE && buttons.width > 0)
                    buttons.left - dp(8)
                else host.width - dp(14)
            val available = (right - dp(14)).coerceAtLeast(dp(48))
            val textWidth =
                kotlin.math.ceil(nick.paint.measureText(nick.text.toString()).toDouble()).toInt()
            val statusWidth =
                status?.let {
                    kotlin.math.ceil(it.paint.measureText(it.text.toString()).toDouble()).toInt()
                } ?: 0
            val desired =
                root.paddingLeft +
                    dp(58) +
                    dp(10) +
                    maxOf(textWidth, statusWidth) +
                    root.paddingRight
            val width = minOf(desired, available)
            val lp = root.layoutParams
            if (lp is RelativeLayout.LayoutParams) {
                lp.removeRule(RelativeLayout.CENTER_IN_PARENT)
                lp.addRule(RelativeLayout.CENTER_VERTICAL)
                lp.addRule(RelativeLayout.ALIGN_PARENT_START)
                val left = ((host.width - width) / 2).coerceIn(dp(14), maxOf(dp(14), right - width))
                if (lp.width != width || lp.marginStart != left) {
                    lp.width = width
                    lp.marginStart = left
                    root.layoutParams = lp
                }
            }
            return true
        }

        private var avatar: ImageView? = null
        private var name: TextView? = null
        private var status: TextView? = null
        private var attached = false
        private var chatVisible = false
        private var headerAttempts = 0
        private val avatarLoading = AtomicBoolean(false)
        private var avatarUrl: String? = null
        private var retainedAvatar: android.graphics.Bitmap? = null
        private var lastEdgeEnabled: Boolean? = null
        private val avatarRetry = Runnable { if (attached) loadAvatar() }
        private var loadedAvatarAccount: String? = null
        private var nextAvatarAttemptAt = 0L
        private var headerRetryPending = false
        private var lastHomeVisible: Boolean? = null
        private var profileRefreshAt = 0L
        private var titleScanAt = 0L
        private val layoutListener =
            ViewTreeObserver.OnGlobalLayoutListener { if (attached && isActive()) refresh() }

        private val titleHandoffListener =
            ViewTreeObserver.OnPreDrawListener {
                if (
                    attached &&
                        chatVisible &&
                        header?.visibility == View.VISIBLE &&
                        !retainsHomeTitle()
                )
                    refresh()
                true
            }

        fun attach() {
            if (attached) return
            attached = true
            decor.viewTreeObserver.addOnGlobalLayoutListener(layoutListener)
            decor.viewTreeObserver.addOnPreDrawListener(titleHandoffListener)
            drawer.attachTo(decor)
            refresh()
        }

        fun recoverFromResume() {
            if (!attached || !isActive()) return
            resumeEffect()
            refresh()
            decor.postOnAnimation {
                if (attached && isActive()) {
                    refresh()
                    refreshEffect()
                }
            }
        }

        fun refresh() {
            if (!attached || !isActive()) return
            val enabled = HomeSidePanelSettings.enabled(prefs)
            // LauncherUI 的首页标题在不同微信版本中可能由自定义 View/Compose 渲染，
            // 不能依赖查找文本“微信”来决定边缘触摸层是否显示。
            val homeVisible = enabled && !chatVisible

            val stateChanged = lastHomeVisible != homeVisible
            if (stateChanged) drawer.setEnabled(homeVisible)
            val profile = enabled && showProfile()
            val edgeEnabled = homeVisible && !profile
            drawer.setEdgeEnabled(edgeEnabled)
            if (header != null && header?.parent == null) header = null
            val wechatTab = enabled && isWechatTab()
            val headerVisible = wechatTab && (!chatVisible || retainsHomeTitle())
            if (headerVisible && !chatVisible) ensureHeader()
            val profileVisible = headerVisible && profile
            val headerReady = if (headerVisible) sizeHeader() else false
            val targetVisibility =
                when {
                    !profileVisible -> View.GONE
                    headerReady -> View.VISIBLE
                    else -> View.INVISIBLE
                }
            if (header?.visibility != targetVisibility) header?.visibility = targetVisibility
            updateTitleSpace(profileVisible)
            bindNativeTitle(headerVisible && !profile)
            if (profileVisible && effectTarget !== header) {
                avatarEffect?.stop()
                avatarEffect = null
                effectTarget = header
            }
            val now = android.os.SystemClock.uptimeMillis()
            if (now >= profileRefreshAt) {
                profileRefreshAt = now + 1500L
                val currentName = accountName()
                if (name?.text?.toString() != currentName) name?.text = currentName
                if (homeVisible) loadAvatar()
            }
            if (status?.text?.toString() != "在线") status?.text = "在线"
            if (!wechatTab) {
                if (scrollTitleLease != null) {
                    runCatching { restoreScrollTitle() }.onFailure(context.feature::report)
                }
                titleScanAt = 0L
            } else if (headerVisible && (stateChanged || now >= titleScanAt)) {
                titleScanAt = now + 1000L
                runCatching { updateScrollableTitle() }.onFailure(context.feature::report)
            }
            if (Build.VERSION.SDK_INT >= 29 && lastEdgeEnabled != edgeEnabled) {
                decor.setSystemGestureExclusionRects(
                    if (edgeEnabled) listOf(Rect(0, 0, dp(64), decor.height.coerceAtLeast(1)))
                    else emptyList()
                )
            }
            lastEdgeEnabled = edgeEnabled
            lastHomeVisible = homeVisible
            refreshEffect()
        }

        fun setChatVisible(visible: Boolean) {
            chatVisible = visible
            refresh()
            if (visible) drawer.close(false)
        }

        fun detach() {
            attached = false
            handler.removeCallbacks(avatarRetry)
            if (Build.VERSION.SDK_INT >= 29) decor.setSystemGestureExclusionRects(emptyList())
            restoreNativeTitle()
            avatarEffect?.stop()
            avatarEffect = null
            if (decor.viewTreeObserver.isAlive) {
                decor.viewTreeObserver.removeOnGlobalLayoutListener(layoutListener)
                decor.viewTreeObserver.removeOnPreDrawListener(titleHandoffListener)
            }
            drawer.detach()
            effectTarget = null
            effectContent = null
            restoreScrollTitle()
            restoreTitles()
            (header?.parent as? ViewGroup)?.removeView(header)
            header = null
            avatar = null
            retainedAvatar = null
            lastHomeVisible = null
        }

        private fun close() {
            drawer.close(true)
        }

        private fun ensureHeader() {
            val host = findActionBarContent(decor)
            if (host == null) {
                if (!headerRetryPending && headerAttempts++ < 8) {
                    headerRetryPending = true
                    decor.postOnAnimation {
                        headerRetryPending = false
                        if (attached && isActive()) refresh()
                    }
                }
                return
            }
            headerAttempts = 0
            if (header?.parent === host) return
            restoreTitles()
            (header?.parent as? ViewGroup)?.removeView(header)
            header = null
            avatarEffect?.stop()
            avatarEffect = null
            val old = host.findViewWithTag<View>("nice_side_avatar_header")
            if (old is ViewGroup) {
                header = old
                collect(old)
                return
            }
            val root =
                object : LinearLayout(activity), PanelSurface.Root {}.apply {
                    tag = "nice_side_avatar_header"
                    minimumHeight = 0
                    clipChildren = false
                    clipToPadding = false
                    setPadding(dp(13), dp(9), dp(18), dp(9))
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    isClickable = true
                    setOnClickListener { drawer.toggle() }
                }
            val iv =
                ImageView(activity).apply {
                    tag = "nice_side_avatar"
                    background =
                        GradientDrawable().apply {
                            shape = GradientDrawable.OVAL
                            setColor(Color.rgb(210, 210, 210))
                        }
                    scaleType = ImageView.ScaleType.CENTER_CROP
                    clipToOutline = true
                    outlineProvider = ViewOutlineProvider.BACKGROUND
                }
            retainedAvatar?.takeUnless { it.isRecycled }?.let(iv::setImageBitmap)
            val avatarWrap =
                android.widget.FrameLayout(activity).apply {
                    tag = "nice_side_avatar_effect"
                    clipChildren = false
                    clipToPadding = false
                }
            avatarWrap.addView(
                iv,
                android.widget.FrameLayout.LayoutParams(dp(38), dp(38), Gravity.CENTER),
            )
            root.addView(avatarWrap, LinearLayout.LayoutParams(dp(58), dp(58)))
            val text =
                LinearLayout(activity).apply {
                    orientation = LinearLayout.VERTICAL
                    setPadding(dp(10), 0, 0, 0)
                }
            val nick =
                TextView(activity).apply {
                    tag = "nice_side_avatar_name"
                    setTextColor(if (night()) Color.WHITE else Color.rgb(30, 30, 30))
                    textSize = 14f
                    typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
                    maxLines = 1
                    ellipsize = android.text.TextUtils.TruncateAt.END
                }
            val st =
                TextView(activity).apply {
                    tag = "nice_side_avatar_status"
                    setTextColor(Color.rgb(7, 193, 96))
                    textSize = 11.5f
                    maxLines = 1
                }
            text.addView(nick)
            text.addView(st)
            text.setOnClickListener { drawer.toggle() }
            root.addView(text, LinearLayout.LayoutParams(0, -2, 1f))
            val lp: ViewGroup.LayoutParams =
                if (host is RelativeLayout) {
                    RelativeLayout.LayoutParams(-2, -2).apply {
                        addRule(RelativeLayout.CENTER_IN_PARENT)
                    }
                } else {
                    LinearLayout.LayoutParams(-2, -2).apply { gravity = Gravity.CENTER }
                }
            host.addView(root, lp)
            header = root
            avatar = iv
            name = nick
            status = st

            root.post {
                if (attached && isActive() && header === root) {
                    val rect = Rect()
                    val visible = root.getGlobalVisibleRect(rect)
                }
            }
        }

        private fun collect(root: View) {
            avatar = root.findViewWithTag("nice_side_avatar")
            name = root.findViewWithTag("nice_side_avatar_name")
            status = root.findViewWithTag("nice_side_avatar_status")
        }

        private fun accountName(): String = context.profileName

        private fun loadAvatar() {
            context.loadProfile { bitmap ->
                if (isActive() && attached && bitmap != null) {
                    retainedAvatar = bitmap
                    avatar?.setImageBitmap(bitmap)
                    drawer.setAvatar(bitmap)
                    if (name?.text?.toString() != context.profileName)
                        name?.text = context.profileName
                }
            }
        }

        private fun findActionBarContent(root: ViewGroup): ViewGroup? {
            // Both builds: Toolbar's custom title hb, nested gp title and right-side buttons coz.
            val customId = hostResourceId("hb")
            if (customId != 0) {
                val custom = root.findViewById<View>(customId)
                if (
                    custom is RelativeLayout &&
                        custom.parent?.javaClass?.name?.contains("Toolbar") == true
                )
                    return custom
            }
            val id = hostResourceId("ih")
            if (id != 0)
                root.findViewById<ViewGroup>(id)?.let {
                    return it
                }
            val toolbarId = hostResourceId("ez")
            if (toolbarId != 0)
                root.findViewById<ViewGroup>(toolbarId)?.let { tb ->
                    for (i in 0 until tb.childCount) if (tb.getChildAt(i) is ViewGroup)
                        return tb.getChildAt(i) as ViewGroup
                    return tb
                }
            var found: ViewGroup? = null
            fun walk(v: View, depth: Int) {
                if (found != null || depth > 10) return
                if (v is ViewGroup && v.javaClass.name.contains("Toolbar")) {
                    found = v
                    return
                }
                if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1)
            }
            walk(root, 0)
            return found
        }

        private fun isWechatTab(): Boolean {
            tabFields?.let { return it.isHome(activity) }
            val home = KavaReflector.readField(activity, "i") ?: return false
            val tabs = KavaReflector.readField(home, "t") ?: return false
            return (KavaReflector.readField(tabs, "e") as? Int) == 0
        }

        private fun dp(value: Int): Int =
            (value * activity.resources.displayMetrics.density + .5f).toInt()

        private fun night(): Boolean = (activity.resources.configuration.uiMode and 0x30) == 0x20
    }
}
