package com.nice.mm.runtime.host.home

import com.nice.mm.core.feature.MonetPalette.Role
import com.nice.mm.core.host.HostProfile
import com.nice.mm.core.host.MethodDescriptor
import com.nice.mm.runtime.host.monet.MonetUiTheme
import android.app.Activity
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.*
import java.lang.ref.WeakReference
import java.net.URL
import java.net.HttpURLConnection
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.WeakHashMap

/** A native header preserves ListView scrolling and header-position accounting. */
internal class HomeExtensionRuntime(private val context: HomeServices) {
    private val services = context
    private val HomeMusic = services.music
    private val HomeWeather = services.weather
    private val prefs = HomeExtensionSettings.preferences(context.hostContext())
    private val main = services.main
    private val worker = services.worker
    private val avatarWorker = services.worker
    // Registry/callbacks stay on main. Only the bounded completion slot crosses threads.
    private class AvatarRequest(val callbacks: MutableList<(Bitmap?) -> Unit>) {
        @Volatile var result: Result<Bitmap?>? = null
    }
    private val avatarRequests = mutableMapOf<String, AvatarRequest>()
    private val avatarDisk by lazy { java.io.File(context.hostContext().cacheDir, "nice-home-contact-avatars").apply { mkdirs() } }
    private val musicDataKeys = setOf("title", "artist", "url", "cover", "lyric", "source", "source_id", "music_favorites", HomeExtensionSettings.LYRIC_X, HomeExtensionSettings.LYRIC_Y, HomeExtensionSettings.LYRIC_COLOR, HomeExtensionSettings.LYRIC_ALPHA)
    private val sessions = WeakHashMap<ListView, Session>()
    private val avatars = HomeBitmapCache(services.feature, "avatar", 4 * 1024 * 1024)
    @Volatile private var destroyed = false
    private val listener = SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
        if (!destroyed && (key == null || key !in musicDataKeys)) main.post {
            if (!destroyed) sessions.values.toList().forEach { it.safeRender() }
        }
    }
    private val updateRecent = Runnable { if (!destroyed && !prefs.getBoolean(HomeExtensionSettings.FAVORITES, false)) sessions.values.toList().forEach { it.invalidateContacts() } }
    // MainUI's ListView branch invokes cp5.a1.X(ListView). The RecyclerView path has no
    // ListView header or convertView to guard. Resolve the new binding once on the installer.
    private val modernBinding = when (services.feature.hostProfile()) {
        HostProfile.V8078_3180 -> null
        HostProfile.V8080_3220 -> MethodDescriptor.resolve(
            "Lcp5/a1;->getView(ILandroid/view/View;Landroid/view/ViewGroup;)Landroid/view/View;",
            context.hostClassLoader(),
        ).also { check(!java.lang.reflect.Modifier.isStatic(it.modifiers) && !java.lang.reflect.Modifier.isAbstract(it.modifiers)) }
        else -> error("Unsupported homepage profile")
    }
    fun install() {
        prefs.registerOnSharedPreferenceChangeListener(listener)
        val owner = Class.forName("com.tencent.mm.ui.conversation.ConversationListView", false, context.hostClassLoader())
        // Both builds inherit setAdapter from ListView; retain its framework identity.
        val adapter = ListView::class.java.getDeclaredMethod("setAdapter", ListAdapter::class.java)
        check(owner.getMethod("setAdapter", ListAdapter::class.java) == adapter)
        val attached = owner.getDeclaredMethod("onAttachedToWindow")
        check(attached.returnType == Void.TYPE && !java.lang.reflect.Modifier.isStatic(attached.modifiers))
        for (method in listOf(adapter, attached)) services.feature.after(method) { call ->
            val list = call.receiver() as? ListView
            if (list != null && owner.isInstance(list)) scheduleAttach(list)
        }
    }

    fun mediaReady() { sessions.values.toList().forEach { it.mediaReady() } }
    internal fun refreshTheme() {
        if (!destroyed) sessions.values.toList().forEach { it.safeRender() }
    }
    fun resumed(activity: Activity) {
        if (destroyed || activity.javaClass.name != "com.tencent.mm.ui.LauncherUI") return
        attachVisibleLists()
        sessions.values.toList().forEach { it.safeRender(); it.invalidateContacts() }
    }
    fun activityDestroyed(activity: Activity) {
        val stale = sessions.entries.filter { it.key.context === activity }
        stale.forEach { (list, session) -> session.dispose(); list.removeHeaderView(session.root); sessions.remove(list) }
        pruneAdapterObservers(null)
    }
    // Run once per enable, not on scroll: existing lists do not receive setAdapter again.
    fun attachVisibleLists() {
        val activity = services.currentActivity() ?: return
        if (activity.isFinishing || activity.isDestroyed) return
        fun visit(view: View) {
            if (view is ListView && view.javaClass.name == "com.tencent.mm.ui.conversation.ConversationListView") scheduleAttach(view)
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
        }
        activity.window?.decorView?.let(::visit)
    }
    private val pendingAttach = java.util.Collections.newSetFromMap(WeakHashMap<ListView, Boolean>())
    private fun scheduleAttach(list: ListView) {
        if (Looper.myLooper() != Looper.getMainLooper() || destroyed || pendingAttach.size >= 2 || !pendingAttach.add(list)) return
        (list.context as? Activity)?.let(services::rememberActivity)
        val accepted = main.post {
            pendingAttach.remove(list)
            // Never change header indices while WeChat initializes its own title/task headers.
            if (!destroyed && list.adapter != null && list.isAttachedToWindow) attach(list)
        }
        if (!accepted) pendingAttach.remove(list)
    }
    private fun attach(list: ListView) {
        if (destroyed || !services.isActive()) return
        // Refuse an unowned third list before registering any per-adapter resource.
        if (sessions[list] == null && sessions.size >= 2) return
        runCatching { installRecycleGuard(list) }.onFailure {
            services.feature.report(it); services.feature.abortInstallation(); return
        }
        sessions[list]?.let { it.safeRender(); return }
        if (list.adapter == null) return
        if (sessions.size >= 2) return
        runCatching {
            val session = Session(list)
            sessions[list] = session
            try { list.addHeaderView(session.root, null, false) } catch (error: Throwable) { sessions.remove(list); throw error }
            main.post { session.safeRender() }
        }.onFailure { services.feature.report(it); services.feature.abortInstallation() }
    }
    private val guardedAdapters = mutableSetOf<java.lang.reflect.Method>()
    private val adapterClasses = mutableSetOf<Class<*>>()
    // Owned by this runtime through HomeServices; obsolete adapters must not consume lifetime slots.
    private class AdapterObservation(adapter: BaseAdapter, val observer: android.database.DataSetObserver) : AutoCloseable {
        val adapter = WeakReference(adapter)
        override fun close() { adapter.get()?.unregisterDataSetObserver(observer) }
    }
    private val observedAdapters = ArrayList<AdapterObservation>(2)
    private fun nativeAdapter(list: ListView): ListAdapter? {
        var adapter = list.adapter
        while (adapter is HeaderViewListAdapter) adapter = adapter.wrappedAdapter
        return adapter
    }
    private fun pruneAdapterObservers(incoming: ListView?) {
        for (entry in observedAdapters.toList()) {
            val adapter = entry.adapter.get()
            if (adapter != null && (incoming?.let(::nativeAdapter) === adapter || sessions.keys.any { nativeAdapter(it) === adapter })) continue
            entry.close() // Keep a failed unregister in the same charged ledger for shutdown retry.
            observedAdapters.remove(entry)
        }
    }
    private fun installRecycleGuard(list: ListView) {
        var adapter = list.adapter ?: return
        while (adapter is HeaderViewListAdapter) adapter = adapter.wrappedAdapter ?: return
        val adapterClass = adapter.javaClass
        pruneAdapterObservers(list)
        if (adapterClass in adapterClasses && (adapter !is BaseAdapter || observedAdapters.any { it.adapter.get() === adapter })) return
        val method = if (modernBinding != null) {
            check(adapterClass == modernBinding.declaringClass) { "Unsupported homepage adapter" }
            modernBinding
        } else {
            val binding = com.nice.mm.core.host.HostReflection.findMethod(adapterClass, "getView", Integer.TYPE, View::class.java, android.view.ViewGroup::class.java)
            val ownerName = binding.declaringClass.name
            check((ownerName == "jo5.y0" || ownerName.startsWith("com.tencent.mm.ui.conversation.")) &&
                binding.returnType == View::class.java && !java.lang.reflect.Modifier.isStatic(binding.modifiers) &&
                !java.lang.reflect.Modifier.isAbstract(binding.modifiers)) { "Unsupported homepage adapter" }
            binding
        }
        if (method !in guardedAdapters) {
            check(guardedAdapters.size < 2) { "Homepage adapter capacity" }
            services.feature.modify(method) { call ->
                val recycled = call.argument(1) as? View
                if (recycled != null && HomeExtensionSurface.contains(recycled)) call.argument(1, null)
                call.proceed()
            }
            guardedAdapters += method
        }
        adapterClasses += adapterClass
        if (adapter is BaseAdapter && observedAdapters.none { it.adapter.get() === adapter }) {
            val observer = object : android.database.DataSetObserver() {
                override fun onChanged() {
                    if (destroyed || !services.isActive()) return
                    main.removeCallbacks(updateRecent)
                    main.postDelayed(updateRecent, 600)
                }
            }
            check(observedAdapters.size < 2) { "Homepage observer capacity" }
            val entry = AdapterObservation(adapter, observer)
            observedAdapters.add(entry) // Retain partial platform registration for owned cleanup.
            adapter.registerDataSetObserver(observer)
        }
    }
    private var cleanupFailure: Throwable? = null
    private fun releaseSafely(action: () -> Unit) {
        try { action() } catch (error: Throwable) {
            cleanupFailure = error
            runCatching { HomeLog.e("[Nice:HomeExtension] 资源释放失败", error) }
        }
    }
    fun destroy() {
        if (Looper.myLooper() != Looper.getMainLooper()) { main.post { destroy() }; return }
        destroyed = true
        cleanupFailure = null
        releaseSafely { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
        observedAdapters.toList().forEach { entry -> releaseSafely {
            entry.close()
            observedAdapters.remove(entry)
        } }
        guardedAdapters.clear()
        adapterClasses.clear()
        releaseSafely { main.removeCallbacksAndMessages(null) }
        val ownedSessions = sessions.toList()
        ownedSessions.forEach { (list, session) ->
            releaseSafely { session.dispose() }
            releaseSafely { list.removeHeaderView(session.root) }
            if (cleanupFailure == null) sessions.remove(list)
        }


        pendingAttach.clear()
        avatarRequests.values.forEach { it.result = null }
        avatarRequests.clear()
        releaseSafely { avatars.close() }
        cleanupFailure?.let { throw it }
    }
    private fun requestAvatar(url: String, callback: (Bitmap?) -> Unit) {
        if (destroyed || !services.isActive()) return
        avatars.get(url)?.let { callback(it); return }
        avatarRequests[url]?.let { if (it.callbacks.size < 16) it.callbacks.add(callback) else callback(null); return }
        if (avatarRequests.size >= 16) { callback(null); return }
        val request = AvatarRequest(mutableListOf(callback))
        avatarRequests[url] = request
        try { avatarWorker.execute {
            if (destroyed || !services.isActive()) return@execute
            val result = runCatching {
                val disk = java.io.File(avatarDisk, java.security.MessageDigest.getInstance("SHA-256").digest(url.toByteArray()).joinToString("") { "%02x".format(it) } + ".jpg")
                // Disk entries are external input too: enforce the download's size/decode
                // bound before allocating pixels. A corrupt cache must not shadow a good URL.
                if (disk.isFile) {
                    val cached = if (disk.length() in 1..(512 * 1024)) {
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeFile(disk.path, bounds)
                        if (bounds.outWidth > 0 && bounds.outHeight > 0) {
                            var sample = 1
                            while (bounds.outWidth / sample > 128 || bounds.outHeight / sample > 128) sample *= 2
                            BitmapFactory.decodeFile(disk.path, BitmapFactory.Options().apply { inSampleSize = sample })
                        } else null
                    } else null
                    if (cached != null) return@runCatching cached
                    disk.delete()
                }
                val address = URL(url)
                require(address.protocol == "http" || address.protocol == "https")
                val connection = services.track(address.openConnection() as HttpURLConnection)
                try {
                    connection.connectTimeout = 4000; connection.readTimeout = 4000
                    connection.inputStream.use { input ->
                        val bytes = input.readBytesLimited(512 * 1024) ?: return@runCatching null
                        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
                        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return@runCatching null
                        var sample = 1
                        while (bounds.outWidth / sample > 128 || bounds.outHeight / sample > 128) sample *= 2
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
                            ?.also { bitmap ->
                                runCatching {
                                    val temp = java.io.File(disk.path + ".tmp")
                                    try { temp.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 90, it) }; temp.renameTo(disk) }
                                    finally { temp.delete() }
                                    // Bound disk use, retaining the most recently downloaded avatars.
                                    avatarDisk.listFiles()?.filter { it.extension == "jpg" }?.sortedByDescending { it.lastModified() }?.drop(128)?.forEach { it.delete() }
                                }
                            } // Missing/invalid image uses the existing backup URL/placeholder path.
                    }
                } finally { connection.disconnect(); services.untrack(connection) }
            }
            request.result = result
            if (!destroyed && services.isActive()) main.post { deliverAvatar(url, request) }
        } } catch (_: java.util.concurrent.RejectedExecutionException) {
            request.result = Result.success(null)
            deliverAvatar(url, request)
        }
    }
    private fun deliverAvatar(url: String, request: AvatarRequest) {
        val result = request.result ?: return
        if (avatarRequests[url] !== request) return
        avatarRequests.remove(url)
        request.result = null
        if (destroyed || !services.isActive()) return
        result.exceptionOrNull()?.let { HomeLog.e("[Nice:HomeExtension] 头像加载失败", it) }
        result.getOrNull()?.let { avatars.put(url, it) }
        request.callbacks.forEach { callback ->
            runCatching { callback(result.getOrNull()) }
                .onFailure { HomeLog.e("[Nice:HomeExtension] 头像回调失败", it) }
        }
    }
    private fun deliverCompletedAvatars() {
        // A refused UI receipt must not strand requests/targets. Drain on existing
        // visibility/focus events, without timers or another download.
        avatarRequests.toList().forEach { (url, request) -> deliverAvatar(url, request) }
    }
    private data class Contact(val id: String, val name: String, val avatar: String, val group: Boolean, val fallbackAvatar: String)
    private inner class Session(list: ListView) {
        private val ctx = list.context
        val root: LinearLayout = object : LinearLayout(ctx), HomeExtensionSurface.Root {
            override fun onAttachedToWindow() {
                super.onAttachedToWindow()
                observeContactVisibility()
                post { refreshVisibleContacts() }
            }
            override fun onDetachedFromWindow() {
                stopContactVisibility()
                super.onDetachedFromWindow()
            }
            override fun onWindowVisibilityChanged(visibility: Int) {
                super.onWindowVisibilityChanged(visibility)
                if (visibility != View.VISIBLE) media?.setPlayback(false) else {
                    updatePlayback()
                    post { refreshVisibleContacts() }
                }
            }
            override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
                super.onWindowFocusChanged(hasWindowFocus)
                updatePlayback()
                if (hasWindowFocus) {
                    refreshVisibleContacts()
                    safeRender()
                }
            }
        }.apply { orientation = LinearLayout.VERTICAL }
        private var week = LocalDate.now()
        private var today = week
        private var media: HomeMediaView? = null
        private var loadedConfig = ""
        private var refreshing = false
        private var renderQueued = false
        private var renderedSignature: String? = null
        private var playbackFrame: View? = null
        private var photoHolder: View? = null
        private var photoSignature: String? = null
        private val mediaVisibleRect = android.graphics.Rect()
        private fun updatePlayback() {
            val current = media ?: return
            if (!current.needsPlaybackChecks) return
            val frame = playbackFrame
            current.ensurePlayback(frame != null && frame.isShown && frame.hasWindowFocus() && frame.getGlobalVisibleRect(mediaVisibleRect))
        }
        private var scrollObserver: android.view.ViewTreeObserver? = null
        private var scrollListener: android.view.ViewTreeObserver.OnScrollChangedListener? = null
        private val contactVisibleArea = android.graphics.Rect()
        private var contactObserver: android.view.ViewTreeObserver? = null
        private var contactsWereVisible = false
        private val contactScroll = android.view.ViewTreeObserver.OnScrollChangedListener {
            val visible = contactsVisible()
            if (visible && !contactsWereVisible) refreshVisibleContacts()
            contactsWereVisible = visible
        }
        private fun contactsVisible(): Boolean {
            val panel = contactsPanel ?: return false
            return panel.isAttachedToWindow && panel.isShown && panel.hasWindowFocus() &&
                panel.getGlobalVisibleRect(contactVisibleArea)
        }
        private fun observeContactVisibility() {
            if (destroyed) return
            stopContactVisibility()
            contactObserver = root.viewTreeObserver.also { it.addOnScrollChangedListener(contactScroll) }
        }
        private fun stopContactVisibility() {
            contactObserver?.takeIf { it.isAlive }?.removeOnScrollChangedListener(contactScroll)
            contactObserver = null
            contactsWereVisible = false
        }
        private fun refreshVisibleContacts() {
            if (!contactsVisible()) return
            deliverCompletedAvatars()
            if (contactsDirty) { contactsDirty = false; updateContactsPanel() }
            refreshContactsIfNeeded()
            retryMissingAvatars()
        }
        fun dispose() {
            releaseSafely { stopContactVisibility() }
            releaseSafely { clearMedia() }
            root.removeAllViews()
            cardCache.clear()
            renderConfig = emptyMap<String, Any>()
            renderedSignature = null
            contactsGeneration++
            activeAvatarTargets.clear()
            missingAvatars.clear()
            avatarTargets.clear()
            contactsPanel = null
            cache = emptyList()
        }
        private fun clearMedia() {
            releaseSafely { scrollListener?.let { callback -> scrollObserver?.takeIf { it.isAlive }?.removeOnScrollChangedListener(callback) } }
            scrollListener = null; scrollObserver = null; playbackFrame = null
            media?.onPlaybackRequirementChanged = null
            releaseSafely { media?.dispose(); media = null }
            photoHolder = null; photoSignature = null
        }
        fun invalidateContacts() { loadedAt = 0L; safeRender() }
        @Volatile private var loading = false
        private var cache = emptyList<Contact>()
        private var contactsPanel: View? = null
        private var contactsGeneration = 0
        private val activeAvatarTargets = mutableSetOf<ImageView>()
        private val missingAvatars = mutableSetOf<String>()
        private val avatarTargets = mutableMapOf<String, Pair<WeakReference<ImageView>, List<String>>>()
        fun mediaReady() { renderedSignature = null; cardCache.clear(); safeRender() }
        private var contactsDirty = false
        private var loadedAt = 0L
        private var renderedTheme: MonetUiTheme.Colors? = null
        private fun cardSurface(): Int = if (dark()) 0xff202328.toInt() else Color.WHITE
        private val textForegroundColor: Int
            get() {
                val original = if (dark()) Color.WHITE else Color.rgb(35, 39, 45)
                val theme = renderedTheme ?: return original
                return MonetUiTheme.readable(theme.color(Role.ON_SURFACE, original), original,
                    theme.color(Role.SURFACE, cardSurface()), cardSurface())
            }
        private fun dark() = ctx.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
        private fun dp(value: Int) = (value * ctx.resources.displayMetrics.density).toInt()
        private fun text(value: String, size: Float = 14f, exposed: Boolean = false) = TextView(ctx).apply {
            text = value; textSize = size; setTextColor(this@Session.textForegroundColor); gravity = Gravity.CENTER
            HomeForeground.label(this, exposed)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
        }
        private fun card(alphaKey: String, calendar: Boolean = false) = (if (calendar) AdjustableCalendarPanel(ctx) else LinearLayout(ctx)).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(if(compactCard) 6 else 14), dp(10), dp(if(compactCard) 6 else 14), dp(10))
            background = GradientDrawable().apply {
                cornerRadius = dp(18).toFloat()
                val opaque = cardSurface()
                val color = renderedTheme?.color(Role.SURFACE, opaque) ?: opaque
                val alpha = prefs.getInt(alphaKey, 75).coerceIn(0, 100) * 255 / 100
                setColor((alpha shl 24) or (color and 0x00ffffff))
            }
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { setMargins(dp(12), dp(5), dp(12), dp(5)) }
        }
        fun safeRender() {
            if (destroyed || !services.isActive() || renderQueued) return
            renderQueued = true
            val accepted = main.post {
                renderQueued = false
                if (!destroyed && !refreshing) {
                    refreshing = true
                    try {
                        render()
                    } catch (error: Throwable) {
                        HomeLog.e("[Nice:HomeExtension] 刷新失败", error)
                    } finally {
                        refreshing = false
                    }
                }
            }
            if (!accepted) renderQueued = false
        }
        private fun render() {
            if (destroyed || !services.isActive()) return
            val theme = MonetUiTheme.current(ctx)
            if (renderedTheme !== theme) {
                renderedTheme = theme
                renderedSignature = null
                cardCache.remove("calendar")
                cardCache.remove("contacts")
                cardCache.remove("weather")
            }
            val date = LocalDate.now()
            if (today != date) { today = date; week = date }
            renderConfig = prefs.all.filterKeys { it !in musicDataKeys }
            val signature = listOf(renderConfig.toSortedMap().toString(), today.toString(),
                (if (prefs.getBoolean(HomeExtensionSettings.WEATHER, false)) System.currentTimeMillis() / (30*60_000L) else 0L).toString(),
                ctx.resources.configuration.uiMode.toString(),
                HomeImages.revision(ctx, HomeExtensionSettings.PHOTO_SLOT).toString()).joinToString("|")
            if (signature == renderedSignature) {
                updatePlayback()
                refreshContactsIfNeeded()
                return
            }
            root.removeAllViews()
            val enabled = prefs.getBoolean(HomeExtensionSettings.ENABLE, false)
            val calendar = enabled && prefs.getBoolean(HomeExtensionSettings.CALENDAR, true)
            val recent = enabled && (prefs.getBoolean(HomeExtensionSettings.FAVORITES, false) || prefs.getBoolean(HomeExtensionSettings.RECENT, true))
            val photo = enabled && prefs.getBoolean(HomeExtensionSettings.PHOTO, false)
            val weather = enabled && prefs.getBoolean(HomeExtensionSettings.WEATHER, false)
            val music = enabled && prefs.getBoolean(HomeExtensionSettings.MUSIC, false)
            if (!photo) clearMedia()
            root.visibility = if (calendar || recent || photo || weather || music) View.VISIBLE else View.GONE
            root.layoutParams = AbsListView.LayoutParams(-1, if (calendar || recent || photo || weather || music) -2 else 0)
            val active = setOfNotNull(if(calendar) "calendar" else null, if(recent) "contacts" else null,
                if(photo) "photo" else null, if(weather) "weather" else null, if(music) "music" else null)
            val order = HomeExtensionSettings.order(prefs.getString(HomeExtensionSettings.ORDER, null))
            val rows = order.map { listOf(it) }
            rows.map { it.filter { id -> id in active } }.filter { it.isNotEmpty() }.forEach { row ->
                val cards = row.map { id ->
                    compactCard = row.size == 2
                    val cardKey = cardSignature(id, compactCard)
                    val cached = cardCache[id]?.takeIf { it.first == cardKey }?.second
                    if (cached != null && id != "photo") {
                        (cached.parent as? android.view.ViewGroup)?.removeView(cached)
                        root.addView(cached)
                    } else when(id) {
                        "calendar" -> renderCalendar()
                        "contacts" -> renderRecent()
                        "photo" -> renderPhoto()
                        "weather" -> root.addView(HomeWeather.card(ctx, compactCard))
                        "music" -> root.addView(HomeMusic.card(ctx, compactCard))
                    }
                    root.getChildAt(root.childCount - 1).also {
                        root.removeView(it)
                        cardCache[id] = cardKey to it
                    }
                }
                if(cards.size == 1) {
                    cards[0].layoutParams = LinearLayout.LayoutParams(-1, -2).apply {
                        if(row[0] != "photo") setMargins(dp(12), dp(5), dp(12), dp(5))
                    }
                    root.addView(cards[0])
                }
            }
            cardCache.keys.retainAll(active)
            if (!recent) { contactsPanel = null; contactsGeneration++ }
            compactCard = false
            main.post { refreshVisibleContacts() }
            renderedSignature = signature
            refreshContactsIfNeeded()
        }
        private var renderConfig: Map<String, *> = emptyMap<String, Any>()
        private val cardCache = mutableMapOf<String, Pair<String, View>>()
        private fun cardSignature(id: String, compact: Boolean): String {
            val keys = when(id) {
                "calendar" -> setOf("greeting", "calendar_alpha", "calendar_effect", "calendar_effect_style", "home_calendar_background", "transforms")
                "contacts" -> setOf("favorites", "recent", "favorite_ids", "recent_alpha", "avatar_orbit", "orbit_color", "orbit_size", "orbit_gap")
                else -> emptySet()
            }
            val values = renderConfig.filterKeys { key ->
                key in keys || (id == "calendar" && key.startsWith("calendar_")) ||
                    (id == "music" && (key.startsWith("music_") || key.startsWith("home_music_")) && key !in musicDataKeys) ||
                    (id == "weather" && key.startsWith("weather"))
            }.toSortedMap()
            return "$compact|${ctx.resources.configuration.uiMode}|$values|" +
                (if (id == "calendar") today.toString() else "") +
                (if (id == "weather") (System.currentTimeMillis() / (30 * 60_000L)).toString() else "")
        }
        private fun refreshContactsIfNeeded() {
            if (!contactsVisible()) return
            if (!prefs.getBoolean(HomeExtensionSettings.ENABLE, false)) return
            if (!prefs.getBoolean(HomeExtensionSettings.FAVORITES, false) && !prefs.getBoolean(HomeExtensionSettings.RECENT, true)) return
            val config = prefs.getBoolean(HomeExtensionSettings.FAVORITES, false).toString() + prefs.getString(HomeExtensionSettings.FAVORITE_IDS, "")
            if (!loading && (config != loadedConfig || System.currentTimeMillis() - loadedAt > 30_000)) loadContacts(config)
        }
        private var compactCard = false
        private fun renderCalendar() {
            val exposed = prefs.getInt(HomeExtensionSettings.CALENDAR_ALPHA, 75) < 100 ||
                !prefs.getString(CalendarBackground.SLOT, null).isNullOrBlank()
            fun labelText(value: String, size: Float = 14f) = text(value, size, exposed)
            val panel = card(HomeExtensionSettings.CALENDAR_ALPHA, calendar = true).apply { clipChildren = false; clipToPadding = false }
            // Decode/cache on the existing worker. Each callback belongs to this
            // panel only: replaced/removed panels must not receive stale results.
            val backgroundRevision = HomeImages.revision(ctx, CalendarBackground.SLOT)
            worker.execute {
                val bitmap = CalendarBackground.load(ctx)
                if (bitmap != null) main.post {
                    if (!destroyed && cardCache["calendar"]?.second === panel &&
                        backgroundRevision == HomeImages.revision(ctx, CalendarBackground.SLOT)) {
                        (panel as AdjustableCalendarPanel).setBackgroundImage(bitmap, dp(18).toFloat(),
                            prefs.getInt(HomeExtensionSettings.CALENDAR_ALPHA, 75).coerceIn(0, 100) * 255 / 100,
                            backgroundRevision)
                    }
                }
            }
            val title = LinearLayout(ctx).apply { gravity = Gravity.CENTER_VERTICAL; if(compactCard) orientation = LinearLayout.VERTICAL }
            title.addView(labelText(week.format(DateTimeFormatter.ofPattern("yyyy年 M月")), if(compactCard) 13f else 18f).apply { gravity = Gravity.START or Gravity.CENTER_VERTICAL }, if(compactCard) LinearLayout.LayoutParams(-1, dp(26)) else LinearLayout.LayoutParams(0, dp(40), 1f))
            title.addView(labelText(prefs.getString(HomeExtensionSettings.GREETING, HomeExtensionSettings.DEFAULT_GREETING).orEmpty()).apply { gravity = Gravity.END or Gravity.CENTER_VERTICAL; maxLines = 2 }, if(compactCard) LinearLayout.LayoutParams(-1, dp(32)) else LinearLayout.LayoutParams(0, dp(40), 1.5f))
            panel.addView(title)
            val days = LinearLayout(ctx).apply { clipChildren = false; clipToPadding = false }
            val monday = week.minusDays((week.dayOfWeek.value - 1).toLong())
            repeat(7) { index ->
                val date = monday.plusDays(index.toLong())
                val column = LinearLayout(ctx).apply { clipChildren = false; clipToPadding = false; orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER }
                column.addView(labelText(listOf("一", "二", "三", "四", "五", "六", "日")[index], 12f), LinearLayout.LayoutParams(-1, dp(24)))
                val dayView = if (date == today) CalendarTodayView(ctx,
                    prefs.getBoolean(HomeExtensionSettings.CALENDAR_EFFECT, false),
                    prefs.getInt(HomeExtensionSettings.CALENDAR_EFFECT_STYLE, 0).coerceIn(0, 2)
                ).apply {
                    text = date.dayOfMonth.toString(); textSize = if(compactCard) 14f else 19f
                    gravity = Gravity.CENTER; importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_YES
                } else labelText(date.dayOfMonth.toString(), if(compactCard) 14f else 19f)
                column.addView(dayView.apply {
                    contentDescription = date.toString()
                    if (date == today) {
                        val originalFill = 0xFF07A86A.toInt()
                        val fill = renderedTheme?.color(Role.PRIMARY, originalFill) ?: originalFill
                        val ink = renderedTheme?.color(Role.ON_PRIMARY, Color.WHITE) ?: Color.WHITE
                        setTextColor(MonetUiTheme.readable(ink, Color.WHITE, fill, originalFill))
                        background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(fill) }
                    }
                }, LinearLayout.LayoutParams(if(compactCard) -1 else dp(36), dp(36)))
                val lunar = android.icu.util.ChineseCalendar().apply { timeInMillis = date.atTime(12, 0).atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli() }
                val day = lunar.get(android.icu.util.Calendar.DAY_OF_MONTH)
                val numbers = listOf("一", "二", "三", "四", "五", "六", "七", "八", "九", "十")
                val label = when(day) { 10 -> "初十"; 20 -> "二十"; 30 -> "三十"; else -> listOf("初", "十", "廿")[(day - 1) / 10] + numbers[(day - 1) % 10] }
                column.addView(labelText(label, if(compactCard) 9f else 11f), LinearLayout.LayoutParams(-1, dp(24)))
                days.addView(column, LinearLayout.LayoutParams(0, dp(90), 1f))
            }
            panel.addView(days)
            root.addView(panel)
        }
        private fun renderRecent() {
            val exposed = prefs.getInt(HomeExtensionSettings.RECENT_ALPHA, 75) < 100
            fun labelText(value: String, size: Float = 14f) = text(value, size, exposed)
            contactsDirty = false
            missingAvatars.clear(); avatarTargets.clear(); activeAvatarTargets.clear()
            val panel = card(HomeExtensionSettings.RECENT_ALPHA)
            val config = prefs.getBoolean(HomeExtensionSettings.FAVORITES, false).toString() + prefs.getString(HomeExtensionSettings.FAVORITE_IDS, "")
            val contacts = if (loadedConfig == config) cache.take(8) else emptyList()
            if (contacts.isEmpty()) panel.addView(labelText(if (loadedAt == 0L) "正在加载最近会话…" else "暂无最近会话"), LinearLayout.LayoutParams(-1, dp(70)))
            else {
                val orbitEnabled = prefs.getBoolean(HomeExtensionSettings.AVATAR_ORBIT, true)
                val row = if (orbitEnabled) ContactOrbitRow(ctx) else LinearLayout(ctx)
                val token = ++contactsGeneration
                contacts.forEach { contact ->
                    val column = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER; setPadding(dp(3), dp(5), dp(3), dp(4)) }
                    val avatar = ImageView(ctx).apply {
                        contentDescription = contact.name
                        scaleType = ImageView.ScaleType.CENTER_CROP
                        background = GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(0xFF8BA59D.toInt()) }
                        clipToOutline = true
                        setImageResource(android.R.drawable.sym_def_app_icon)
                    }
                    if (row is ContactOrbitRow) column.addView(row.wrap(avatar), LinearLayout.LayoutParams(dp(row.avatarExtentDp), dp(row.avatarExtentDp)))
                    else column.addView(avatar, LinearLayout.LayoutParams(dp(46), dp(46)))
                    column.addView(labelText(contact.name, 11f).apply { maxLines = 1; ellipsize = android.text.TextUtils.TruncateAt.END }, LinearLayout.LayoutParams(dp(66), dp(27)))
                    avatar.isClickable = true
                    avatar.foreground = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(0x3307A86A), null, android.graphics.drawable.GradientDrawable().apply { cornerRadius = dp(14).toFloat(); setColor(Color.WHITE) })
                    avatar.setOnClickListener {
                        val opened = runCatching {
                            val activity = services.currentActivity() as? Activity
                            if (activity != null) {
                                activity.startActivity(android.content.Intent().setClassName(ctx.packageName, "com.tencent.mm.ui.chatting.ChattingUI").putExtra("Chat_User", contact.id).putExtra("finish_direct", true))
                                true
                            } else false
                        }.getOrDefault(false)
                        if (!opened) Toast.makeText(ctx, "暂时无法打开此会话", Toast.LENGTH_SHORT).show()
                    }
                    row.addView(column, LinearLayout.LayoutParams(dp(if (row is ContactOrbitRow) maxOf(72, row.avatarExtentDp + 6) else 72), -2))
                    val urls = listOf(contact.avatar, contact.fallbackAvatar).filter { it.isNotBlank() }.distinct()
                    avatarTargets[contact.id] = WeakReference(avatar) to urls
                    if (urls.isNotEmpty()) loadAvatar(urls.first(), avatar, token, fallback = urls.getOrNull(1))
                    else missingAvatars += contact.id
                }
                panel.addView(HorizontalScrollView(ctx).apply { isHorizontalScrollBarEnabled = false; addView(row) })
            }
            contactsPanel = panel
            root.addView(panel)
        }
        private fun renderPhoto() {
            val file = HomeImages.photoFile(ctx, HomeExtensionSettings.PHOTO_SLOT)
            if (file == null) { clearMedia(); root.addView(text("请在首页扩展中添加照片或视频"), LinearLayout.LayoutParams(-1, dp(70))); return }
            val revision = HomeImages.revision(ctx, HomeExtensionSettings.PHOTO_SLOT)
            val signature = listOf(compactCard.toString(), file.path, revision.toString(), prefs.getInt(HomeExtensionSettings.PHOTO_WIDTH, 100).toString(),
                prefs.getInt(HomeExtensionSettings.PHOTO_HEIGHT, 180).toString(), prefs.getInt(HomeExtensionSettings.PHOTO_ALPHA, 100).toString()).joinToString("|")
            if (photoSignature == signature && photoHolder != null) {
                (photoHolder?.parent as? android.view.ViewGroup)?.removeView(photoHolder)
                root.addView(photoHolder)
                root.post { updatePlayback() }
                return
            }
            clearMedia()
            val view = HomeMediaView(ctx, recoverPlayback = true, adjustablePhoto = true)
            media = view
            val frame = FrameLayout(ctx).apply {
                background = GradientDrawable().apply { cornerRadius = dp(18).toFloat(); setColor(Color.TRANSPARENT) }
                clipToOutline = true
                addView(view, FrameLayout.LayoutParams(-1, -1))
                alpha = prefs.getInt(HomeExtensionSettings.PHOTO_ALPHA, 100).coerceIn(0, 100) / 100f
            }
            val width = prefs.getInt(HomeExtensionSettings.PHOTO_WIDTH, 100).coerceIn(30, 100)
            val holder = LinearLayout(ctx).apply { gravity = Gravity.CENTER; setPadding(dp(if(compactCard) 0 else 12), dp(if(compactCard) 0 else 5), dp(if(compactCard) 0 else 12), dp(if(compactCard) 0 else 5)) }
            holder.addView(frame, LinearLayout.LayoutParams(0, dp(prefs.getInt(HomeExtensionSettings.PHOTO_HEIGHT, 180).coerceIn(80, 500)), width.toFloat()))
            if (width < 100) { holder.weightSum = 100f }
            photoHolder = holder
            photoSignature = signature
            root.addView(holder)
            view.load(file, HomeImages.revision(ctx, HomeExtensionSettings.PHOTO_SLOT))
            playbackFrame = frame
            fun playback() { runCatching { updatePlayback() }.onFailure { HomeLog.e("[Nice:HomeExtension] 媒体播放状态更新失败", it) } }
            val callback = android.view.ViewTreeObserver.OnScrollChangedListener { playback() }
            scrollObserver = root.viewTreeObserver
            scrollListener = callback
            scrollObserver?.addOnScrollChangedListener(callback)
            view.onPlaybackRequirementChanged = {
                if (media === view && !view.needsPlaybackChecks) {
                    scrollObserver?.takeIf { it.isAlive }?.removeOnScrollChangedListener(callback)
                    scrollListener = null; scrollObserver = null
                } else if (media === view) playback()
            }
            frame.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> playback() }
            frame.addOnAttachStateChangeListener(object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { playback() }
                override fun onViewDetachedFromWindow(v: View) { main.post { if (!frame.isAttachedToWindow) view.setPlayback(false) } }
            })
            frame.post { playback() }
        }
        private fun loadContacts(config: String) {
            loading = true
            try { worker.execute {
                val result = runCatching {
                    val contacts = services.contacts
                    val conversations = services.contacts
                    val favorites = config.startsWith("true")
                    val ids = if (favorites) HomeExtensionSettings.favorites(config.removePrefix("true")) else conversations.getRecentConversationUsernames(200)
                    // Keep the exact native friendship filter and source order. Only batch
                    // presentation data for the final eight selected rows.
                    val selected = ids.asSequence().filter { favorites || contacts.isGroup(it) || contacts.isFriend(it) }.take(8).toList()
                    val byId = contacts.getContactsByIds(selected).associateBy { it.wxId }
                    selected.map { id ->
                        val group = contacts.isGroup(id)
                        val item = byId[id]
                        // The batch API supplies placeholders for absent rcontact rows.
                        // Keep legacy avatar lookup for those rows (img_flag may still exist).
                        val placeholder = item == null || (item.type == 0 && item.nickname.isBlank() &&
                            item.remarkName.isBlank() && item.avatarUrl.isBlank() && item.avatarBackupUrl.isBlank())
                        if (placeholder) {
                            Contact(id, contacts.getDisplayName(id).orEmpty().ifBlank { id },
                                contacts.getAvatarUrl(id, false).orEmpty(), group, contacts.getAvatarUrl(id, true).orEmpty())
                        } else {
                            Contact(id, item!!.displayName().ifBlank { id },
                                item.avatarBackupUrl.ifBlank { item.avatarUrl }, group,
                                item.avatarUrl.ifBlank { item.avatarBackupUrl })
                        }
                    }
                }
                val delivered = !destroyed && main.post {
                    loading = false
                    if (destroyed || !services.isActive()) return@post
                    val currentConfig = prefs.getBoolean(HomeExtensionSettings.FAVORITES, false).toString() + prefs.getString(HomeExtensionSettings.FAVORITE_IDS, "")
                    if (currentConfig != config) { refreshContactsIfNeeded(); return@post }
                    result.onSuccess { next ->
                        val changed = next != cache || loadedConfig != config
                        cache = next; loadedConfig = config; loadedAt = System.currentTimeMillis()
                        if (changed) {
                            if (contactsVisible()) updateContactsPanel() else contactsDirty = true
                        } else retryMissingAvatars()
                    }.onFailure {
                        // Keep the last good list; allow another attempt after a short backoff.
                        loadedAt = System.currentTimeMillis() - 25_000L
                        HomeLog.e("[Nice:HomeExtension] 联系人刷新失败，保留缓存", it)
                    }
                }
                // Admission can fail after the worker has finished. A later visible event
                // must be able to request fresh data instead of waiting for a lost callback.
                if (!delivered) loading = false
            } } catch (failure: java.util.concurrent.RejectedExecutionException) {
                loading = false
                loadedAt = System.currentTimeMillis() - 25_000L
                services.feature.report(failure)
            }
        }
        private fun updateContactsPanel() {
            val old = contactsPanel ?: return
            val parent = old.parent as? android.view.ViewGroup ?: return
            val index = parent.indexOfChild(old)
            val params = old.layoutParams
            val previousCompact = compactCard
            compactCard = false
            try {
                renderRecent()
                val replacement = contactsPanel ?: return
                root.removeView(replacement)
                parent.removeView(old)
                parent.addView(replacement, index, params)
                cardCache["contacts"] = cardSignature("contacts", compactCard) to replacement
            } finally { compactCard = previousCompact }
        }
        private fun retryMissingAvatars() {
            if (!contactsVisible()) return
            for (id in missingAvatars.toList()) {
                val entry = avatarTargets[id] ?: continue
                val view = entry.first.get() ?: continue
                val urls = entry.second
                if (urls.isNotEmpty()) loadAvatar(urls.first(), view, contactsGeneration, fallback = urls.getOrNull(1))
            }
        }
        private fun loadAvatar(url: String, target: ImageView, token: Int, attempt: Int = 0, fallback: String? = null) {
            avatars.get(url)?.let { target.setImageBitmap(it); missingAvatars.removeAll { avatarTargets[it]?.first?.get() === target }; return }
            if (!contactsVisible()) {
                avatarTargets.entries.firstOrNull { it.value.first.get() === target }?.key?.let { missingAvatars.add(it) }
                return
            }
            if (!activeAvatarTargets.add(target)) return
            val id = avatarTargets.entries.firstOrNull { it.value.first.get() === target }?.key
            if (id != null) missingAvatars.add(id)
            val ref = WeakReference(target)
            requestAvatar(url) { bitmap ->
                val view = ref.get()
                if (view != null) activeAvatarTargets.remove(view)
                if (!destroyed && contactsGeneration == token && view != null) {
                    if (bitmap != null) { view.setImageBitmap(bitmap); if (id != null) missingAvatars.remove(id) }
                    else if (fallback != null) loadAvatar(fallback, view, token, attempt)
                    else if (attempt < 2) {
                        activeAvatarTargets.add(view)
                        val accepted = main.postDelayed({
                            ref.get()?.let {
                                activeAvatarTargets.remove(it)
                                if (!destroyed && contactsGeneration == token && contactsVisible()) loadAvatar(url, it, token, attempt + 1)
                            }
                        }, (attempt + 1) * 2000L)
                        if (!accepted) activeAvatarTargets.remove(view)
                    }
                }
            }
        }
    }
}

private fun java.io.InputStream.readBytesLimited(limit: Int): ByteArray? {
    val output = java.io.ByteArrayOutputStream()
    val buffer = ByteArray(8192)
    while (true) {
        val count = read(buffer)
        if (count < 0) return output.toByteArray()
        if (output.size() + count > limit) return null
        output.write(buffer, 0, count)
    }
}
