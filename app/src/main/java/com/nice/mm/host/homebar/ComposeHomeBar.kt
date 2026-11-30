package com.nice.mm.host.homebar

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.os.Looper
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitLongPressOrCancellation
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.AndroidUiDispatcher
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalResources
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.ViewModelStore
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.lifecycle.setViewTreeViewModelStoreOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.composables.icons.materialsymbols.MaterialSymbols
import com.composables.icons.materialsymbols.outlined.Contacts
import com.composables.icons.materialsymbols.outlined.Explore
import com.composables.icons.materialsymbols.outlined.Home
import com.composables.icons.materialsymbols.outlined.Person
import com.composables.icons.materialsymbols.outlinedfilled.Contacts
import com.composables.icons.materialsymbols.outlinedfilled.Explore
import com.composables.icons.materialsymbols.outlinedfilled.Home
import com.composables.icons.materialsymbols.outlinedfilled.Person
import com.nice.mm.runtime.host.homebar.HomeBarUi
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.ui.theme.NiceTheme
import java.lang.reflect.Method
import java.util.LinkedHashMap

/** A session-owned renderer. Runtime owns host navigation and forwards the real lifecycle. */
class ComposeHomeBar private constructor(
    private val activity: Activity,
    private val pager: View,
    private val tabs: List<HomeBarUi.Tab>,
    configuration: HomeBarUi.Configuration,
    initialState: HomeBarUi.State,
    private val callbacks: HomeBarUi.Callbacks,
) : HomeBarUi, LifecycleOwner, SavedStateRegistryOwner, ViewModelStoreOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry
    override val viewModelStore = ViewModelStore()
    private var configuration by mutableStateOf(configuration)
    private var theme by mutableStateOf(MonetUiTheme.snapshot())
    private var state by mutableStateOf(initialState)
    private var customIcons by mutableStateOf<Map<String, HomeBarUi.IconBitmap>>(emptyMap())
    private val resources = RenderResources(callbacks)
    private var hostView: HomeBarHostView? = null
    private var barVisibility: HomeBarVisibility? = null
    private var composeView: ComposeView? = null
    private var compositionEngine: HomeBarCompositionEngine? = null
    private var closing = false
    private var complete = false
    private val drawGuard = HomeBarDrawGuard(
        { !closing && resources.active() && callbacks.active() },
        { callbacks.failure(HomeBarUi.RenderingFailure(it)) },
    )
    private var compositionDisposed = false
    private var lifecycleDestroyed = false
    private var storesCleared = false

    init {
        requireMainThread()
        require(tabs.isNotEmpty() && tabs.size <= 4)
        savedState.performAttach()
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.CREATED
        try {
            val host = HomeBarHostView(activity, drawGuard)
            hostView = host
            barVisibility = HomeBarVisibility(host)
            applyVisibility(initialState, configuration, animate = false)
            host.clipChildren = false
            host.clipToPadding = false
            val view = ComposeView(activity)
            // Retain the view before allocating or installing content so partial setup is retryable.
            composeView = view
            resources.ensureGraphics(pager, activity, tabs.size)
            val moduleResources = activity.createPackageContext("com.nice.mm", 0).resources
            val engine = HomeBarCompositionEngine(
                AndroidUiDispatcher.CurrentThread,
                onFailure = callbacks::failure,
                onTerminated = callbacks::cleanupReady,
            )
            // Retain the engine before starting its coroutine so partial setup remains cleanable.
            compositionEngine = engine
            view.apply {
                setViewTreeLifecycleOwner(this@ComposeHomeBar)
                setViewTreeSavedStateRegistryOwner(this@ComposeHomeBar)
                setViewTreeViewModelStoreOwner(this@ComposeHomeBar)
                // The native host has no Compose window owners. An explicit session parent avoids
                // windowRecomposer's contentChild lookup without changing host root/decor tags.
                setParentCompositionContext(engine.recomposer)
                // A temporary detach during a parent handoff must not dispose navigation state.
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                clipChildren = false
                clipToPadding = false
                setContent {
                    // Material3 accessibility strings belong to the module APK. Platform APIs,
                    // windows still use the real host Activity context.
                    CompositionLocalProvider(
                        LocalResources provides moduleResources,
                        LocalLifecycleOwner provides this@ComposeHomeBar,
                    ) {
                        // Qualify the owner: ComposeView also has a Content() composable.
                        NiceTheme(theme) { this@ComposeHomeBar.HomeBarContent() }
                    }
                }
            }
            host.addView(view, FrameLayout.LayoutParams(-1, -2))
            engine.start()
        } catch (failure: Throwable) {
            // Reservations remain attached to this renderer until every actual cleanup succeeds.
            try { close() } catch (cleanup: Throwable) {
                failure.addSuppressed(cleanup)
            }
            if (!cleanupComplete()) throw HomeBarUi.CreationFailure(failure, this)
            throw failure
        }
    }

    override fun view(): View = requireNotNull(hostView ?: composeView)

    override fun mounted() {
        requireMainThread()
        check(!closing && callbacks.active())
        val view = requireNotNull(composeView)
        check(this.view().parent != null)
        // Explicit parentContext permits this before a native window has dispatched attachment.
        // If an earlier creation failed, createComposition retries rather than trusting the parent.
        view.createComposition()
        check(view.hasComposition)
    }

    private val pendingIconDisposals = ArrayList<HomeBarUi.IconBitmap>()
    private val pendingIconGroups = java.util.IdentityHashMap<Map<String, HomeBarUi.IconBitmap>, Unit>()
    private var appliedIconGroup: Map<String, HomeBarUi.IconBitmap>? = null
    private fun retireIconGroup(group: Map<String, HomeBarUi.IconBitmap>) {
        pendingIconGroups.remove(group)
        group.values.forEach { icon -> if (pendingIconDisposals.none { it === icon }) pendingIconDisposals += icon }
        drainIconDisposals()
    }
    private fun retireUnappliedIconGroups() {
        pendingIconGroups.keys.toList().forEach(::retireIconGroup)
    }
    private fun drainIconDisposals() {
        val iterator = pendingIconDisposals.iterator()
        while (iterator.hasNext()) {
            val icon = iterator.next()
            try { icon.close(); iterator.remove() }
            catch (failure: Throwable) { callbacks.failure(failure) }
        }
    }

    override fun updateIcons(icons: Map<String, HomeBarUi.IconBitmap>) {
        requireMainThread()
        if (closing || !callbacks.active()) {
            HomeBarUi.releaseIcons(icons)
            return
        }
        val previous = customIcons
        val snapshot = if (icons.isEmpty()) emptyMap() else LinkedHashMap(icons)
        if (snapshot.isNotEmpty()) pendingIconGroups[snapshot] = Unit
        if (previous.isNotEmpty() && previous !== appliedIconGroup) retireIconGroup(previous)
        customIcons = snapshot
    }

    override fun update(state: HomeBarUi.State) {
        requireMainThread()
        if (closing || !callbacks.active() || this.state == state) return
        this.state = state
        applyVisibility(state, configuration)
    }

    override fun configure(configuration: HomeBarUi.Configuration) {
        requireMainThread()
        if (closing || !callbacks.active()) return
        resources.ensureGraphics(pager, activity, tabs.size)
        theme = MonetUiTheme.snapshot()
        val sameMode = this.configuration.floating() == configuration.floating()
        if (this.configuration.iconReferences() != configuration.iconReferences()) {
            // Do not retain unrelated PNG groups while a new configuration waits for a frame.
            // Applied icons retire through their existing disposal effect; pending groups can go now.
            updateIcons(emptyMap())
        }
        this.configuration = configuration
        applyVisibility(state, configuration, animate = sameMode)
    }

    private fun applyVisibility(state: HomeBarUi.State, config: HomeBarUi.Configuration, animate: Boolean = true) {
        barVisibility?.update(config, state, animate && registry.currentState.isAtLeast(Lifecycle.State.STARTED))
    }

    override fun lifecycle(state: Int) {
        requireMainThread()
        if (closing || !callbacks.active()) return
        val started = state >= HomeBarUi.STARTED
        if (!started) barVisibility?.settle()
        compositionEngine?.started(started)
        registry.currentState = when (state) {
            HomeBarUi.RESUMED -> Lifecycle.State.RESUMED
            HomeBarUi.STARTED -> Lifecycle.State.STARTED
            else -> Lifecycle.State.CREATED
        }
    }

    override fun close() {
        requireMainThread()
        if (complete) return
        closing = true
        resources.beginClose()
        val view = composeView
        val mount = hostView ?: view
        var failure: Throwable? = null
        fun attempt(action: () -> Unit) {
            try { action() } catch (problem: Throwable) {
                if (failure == null) failure = problem else failure!!.addSuppressed(problem)
            }
        }
        // Stop the session engine, not the host window's engine. Cancellation alone is not release.
        attempt { barVisibility?.close(); barVisibility = null }
        attempt { compositionEngine?.close() }
        // Each platform observer has its own retryable handle, independent of Compose disposal.
        attempt { resources.closeObservers() }
        if (!compositionDisposed) attempt {
            view?.disposeComposition()
            compositionDisposed = true
        }
        attempt { retireUnappliedIconGroups() }
        attempt { drainIconDisposals() }
        if (!lifecycleDestroyed) attempt {
            registry.currentState = Lifecycle.State.DESTROYED
            lifecycleDestroyed = true
        }
        if (!storesCleared) attempt {
            viewModelStore.clear()
            storesCleared = true
        }
        attempt { (mount?.parent as? ViewGroup)?.removeView(mount) }
        // Failed disposal or still-running coroutine children can retain graphics; keep permits.
        val engineTerminated = compositionEngine?.cleanupComplete() != false
        if (compositionDisposed && mount?.parent == null && engineTerminated) attempt { resources.close() }
        failure?.let { throw it }
        // Normal coroutine cancellation may finish asynchronously. The completion signal retries
        // this same renderer; it must not fail/reinstall another live window in the meantime.
        if (!engineTerminated) return
        check(compositionDisposed && lifecycleDestroyed && storesCleared && mount?.parent == null
                && appliedIconGroup == null && pendingIconGroups.isEmpty() && pendingIconDisposals.isEmpty()) {
            "Home bar renderer cleanup incomplete"
        }
        // view() remains usable for the runtime's final parent/identity check after close().
        complete = true
    }

    override fun cleanupComplete(): Boolean = complete

    private fun select(index: Int, selected: Boolean = false) {
        if (closing || !callbacks.active()) return
        try {
            composeView?.performHapticFeedback(HapticFeedbackConstants.CONTEXT_CLICK)
            if (selected) callbacks.tapSelected(index) else callbacks.select(index)
        } catch (failure: Throwable) { callbacks.failure(failure) }
    }

    private fun longPress(index: Int): Boolean {
        if (closing || !callbacks.active()) return false
        return try {
            callbacks.longPress(index).also { accepted ->
                if (accepted) composeView?.performHapticFeedback(HapticFeedbackConstants.LONG_PRESS)
            }
        } catch (failure: Throwable) {
            callbacks.failure(failure)
            false
        }
    }

    @Composable
    private fun HomeBarContent() {
        if (!resources.active()) return
        val snapshot = state
        val scale = configuration.scalePercent().coerceIn(50, 150) / 100f
        val baseDensity = LocalDensity.current
        val scaledDensity = remember(baseDensity, scale) {
            Density(baseDensity.density * scale, baseDensity.fontScale)
        }
        val dark = isSystemInDarkTheme()
        val icons = remember(configuration.nativeIcons(), configuration.iconReferences(), dark, theme) {
            if (configuration.nativeIcons()) try {
                NativeIconBitmaps(resources).use { owned ->
                    val result = LinkedHashMap<Int, NativeIcons>(tabs.size)
                    tabs.forEach { tab ->
                        // A configured custom slot intentionally uses the vector fallback until its
                        // PNG is ready; omitting two native snapshots reserves room for old/new PNGs.
                        if (configuration.iconReference(tab.logicalIndex()).isEmpty()) {
                            val checkpoint = owned.checkpoint()
                            try {
                                tab.nativeIcon()?.let { result[tab.logicalIndex()] = readNativeIcons(it, owned) }
                            } catch (_: Throwable) {
                                owned.rollback(checkpoint)
                            }
                        }
                    }
                    owned.commit()
                    result
                }
            } catch (_: Throwable) {
                emptyMap()
            } else emptyMap()
        }
        DisposableEffect(icons) {
            onDispose {
                icons?.values?.forEach { item ->
                    for (image in listOf(item.outlined, item.filled)) {
                        try { resources.recycle(image.asAndroidBitmap()) }
                        catch (failure: Throwable) { callbacks.failure(failure) }
                    }
                }
            }
        }
        val iconSnapshot = customIcons
        DisposableEffect(iconSnapshot) {
            pendingIconGroups.remove(iconSnapshot)
            appliedIconGroup = iconSnapshot
            onDispose {
                if (appliedIconGroup === iconSnapshot) appliedIconGroup = null
                retireIconGroup(iconSnapshot)
            }
        }
        if (icons == null) return
        val monetColors = theme?.colorsFor(dark)
        val palette = homeBarColors(
            nativeIcons = configuration.nativeIcons(),
            surfaces = monetColors?.surfaces() == true,
            accents = monetColors?.accents() == true,
            text = monetColors?.text() == true,
            background = if (dark) 0xFF191919.toInt() else 0xFFF7F7F7.toInt(),
            nativeActive = icons[tabs.first().logicalIndex()]?.activeColor?.toArgb() ?: 0,
            nativeInactive = if (dark) 0xFF999999.toInt() else 0xFF181818.toInt(),
            primary = MaterialTheme.colorScheme.primary.toArgb(),
            surface = MaterialTheme.colorScheme.surface.toArgb(),
            onSurfaceVariant = MaterialTheme.colorScheme.onSurfaceVariant.toArgb(),
        )
        val active = Color(palette.active)
        val container = Color(palette.container)
        val inactive = Color(palette.inactive)
        if (!configuration.floating()) {
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                NavigationBar(Modifier.fillMaxWidth().height(56.dp), containerColor = container) {
                    tabs.forEachIndexed { index, tab ->
                        val selected = index == snapshot.selectedIndex()
                        val next = index == snapshot.selectedIndex() + 1
                        val offset = snapshot.scrollOffset().coerceIn(0f, 1f)
                        val tint = when {
                            selected -> lerpColor(active, inactive, offset)
                            next -> lerpColor(inactive, active, offset)
                            else -> inactive
                        }
                        val filled = if (offset < 0.5f) selected else next
                        val label = configuration.label(tab.logicalIndex(), tab.label())
                        NavigationBarItem(
                            selected = selected && offset < 0.5f,
                            onClick = { select(index, selected = true) },
                            modifier = if (tab.logicalIndex() == 2) {
                                Modifier.onHomeBarLongPress { longPress(index) }
                            } else Modifier,
                            icon = {
                                TabBadge(tab.logicalIndex(), snapshot) {
                                    Crossfade(filled, animationSpec = tween(200), label = "homeBarIcon") {
                                        TabIcon(tab, label, it, tint, icons, if (it) palette.tintNativeActive else palette.tintNativeInactive)
                                    }
                                }
                            },
                            label = if (configuration.hideLabels()) null else { { Text(label, maxLines = 1, softWrap = false) } },
                            alwaysShowLabel = !configuration.hideLabels(),
                            colors = NavigationBarItemDefaults.colors(
                                indicatorColor = active.copy(alpha = 0.15f),
                                selectedIconColor = active, unselectedIconColor = inactive,
                                selectedTextColor = active, unselectedTextColor = inactive,
                            ),
                        )
                    }
                }
            }
            return
        }

        Box(Modifier.fillMaxWidth()) {
            val bottomPadding = 12.dp + WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            CompositionLocalProvider(LocalDensity provides scaledDensity) {
                FloatingBottomBar(
                    items = tabs,
                    selectedIndex = { state.targetIndex() },
                    onSelected = { select(it) },
                    backdrop = rememberViewBackdrop(pager, this@ComposeHomeBar, resources, enabled = configuration.backdrop()),
                    modifier = Modifier.align(Alignment.BottomCenter)
                        .padding(bottom = bottomPadding),
                    mode = if (configuration.backdrop()) FloatingBottomBarMode.LiquidGlass else FloatingBottomBarMode.None,
                    colors = FloatingBottomBarDefaults.colors(container, active, inactive, active),
                    onSelectedTabTap = { index -> if (tabs[index].logicalIndex() == 0) select(index, selected = true) },
                    onTabLongPress = { index -> if (tabs[index].logicalIndex() == 2) longPress(index) else false },
                    liquidGlassBlurRadius = configuration.blurRadius().coerceIn(0, 40).dp,
                    renderResources = resources,
                    iconContent = { tab, index, previewSelected ->
                        val selected = if (configuration.nativeIcons()) previewSelected else index == snapshot.targetIndex()
                        TabBadge(tab.logicalIndex(), snapshot) {
                            Crossfade(selected, animationSpec = tween(200), label = "homeBarFloatingIcon") {
                                TabIcon(tab, configuration.label(tab.logicalIndex(), tab.label()), it, androidx.compose.material3.LocalContentColor.current, icons,
                                    if (it) palette.tintNativeActive else palette.tintNativeInactive)
                            }
                        }
                    },
                    labelContent = { tab, _ ->
                        if (!configuration.hideLabels()) Text(
                            configuration.label(tab.logicalIndex(), tab.label()), fontSize = 11.sp, lineHeight = 14.sp,
                            maxLines = 1, softWrap = false, overflow = TextOverflow.Visible,
                        )
                    },
                )
            }
        }
    }

    @Composable
    private fun TabBadge(index: Int, state: HomeBarUi.State, content: @Composable () -> Unit) {
        val count = when (index) {
            0 -> state.unread()
            1 -> state.contactUnread()
            2 -> if (configuration.finderBadge()) state.finderUnread() else 0
            else -> 0
        }
        val dot = index == 2 && configuration.finderBadge() && state.finderDot()
        BadgedBox(badge = {
            if (count > 0) Badge(containerColor = Color(0xFFFF3B30)) {
                Text(if (count <= 99) count.toString() else "99+", color = Color.White, fontSize = 10.sp)
            } else if (dot) Badge(containerColor = Color(0xFFFF3B30))
        }) { content() }
    }

    @Composable
    private fun TabIcon(tab: HomeBarUi.Tab, label: String, filled: Boolean, tint: Color,
                        icons: Map<Int, NativeIcons>, tintNative: Boolean) {
        val reference = configuration.iconReference(tab.logicalIndex())
        val custom = customIcons[reference]
        if (reference.isNotEmpty() && custom != null && !custom.bitmap().isRecycled) {
            Image(custom.bitmap().asImageBitmap(), label, Modifier.size(24.dp), contentScale = ContentScale.Fit)
        } else if (configuration.nativeIcons()) {
            val images = icons[tab.logicalIndex()]
            if (images != null) Image(
                if (filled) images.filled else images.outlined, label, Modifier.size(24.dp),
                colorFilter = if (tintNative) ColorFilter.tint(tint) else null,
            ) else Icon(symbol(tab.logicalIndex(), filled), label, tint = tint)
        } else {
            Icon(symbol(tab.logicalIndex(), filled), label, tint = tint)
        }
    }

    companion object {
        @JvmStatic
        fun create(activity: Activity, pager: View, tabs: List<HomeBarUi.Tab>,
                   configuration: HomeBarUi.Configuration, state: HomeBarUi.State,
                   callbacks: HomeBarUi.Callbacks): HomeBarUi =
            ComposeHomeBar(activity, pager, tabs.toList(), configuration, state, callbacks)
    }
}

private fun requireMainThread() {
    check(Looper.myLooper() === Looper.getMainLooper()) { "Home bar renderer requires main thread" }
}

private fun symbol(index: Int, filled: Boolean): ImageVector = when (index) {
    0 -> if (filled) MaterialSymbols.OutlinedFilled.Home else MaterialSymbols.Outlined.Home
    1 -> if (filled) MaterialSymbols.OutlinedFilled.Contacts else MaterialSymbols.Outlined.Contacts
    2 -> if (filled) MaterialSymbols.OutlinedFilled.Explore else MaterialSymbols.Outlined.Explore
    else -> if (filled) MaterialSymbols.OutlinedFilled.Person else MaterialSymbols.Outlined.Person
}

private fun lerpColor(start: Color, stop: Color, fraction: Float): Color = Color(
    start.red + (stop.red - start.red) * fraction,
    start.green + (stop.green - start.green) * fraction,
    start.blue + (stop.blue - start.blue) * fraction,
    start.alpha + (stop.alpha - start.alpha) * fraction,
)

private fun Modifier.onHomeBarLongPress(block: () -> Unit): Modifier = pointerInput(block) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        awaitLongPressOrCancellation(down.id) ?: return@awaitEachGesture
        block()
    }
}

private data class NativeIcons(val outlined: ImageBitmap, val filled: ImageBitmap, val activeColor: Color)

/** The host's own drawing and color filter provide the exact native icon snapshots. */
private fun readNativeIcons(icon: View, resources: NativeIconBitmaps): NativeIcons {
    val fields = icon.javaClass.declaredFields.onEach { it.isAccessible = true }
    val bitmaps = fields.filter { it.type == Bitmap::class.java }.map { it.get(icon) as Bitmap }
    val width = bitmaps.maxOf { it.width }
    val height = bitmaps.maxOf { it.height }
    val focusAlpha = fields.single { it.type == Int::class.javaPrimitiveType }
    val originalAlpha = focusAlpha.getInt(icon)
    val paints = fields.filter { it.type == Paint::class.java }.map { it.get(icon) as Paint }
    val paintAlphas = paints.map { it.alpha }
    val draw: Method = icon.javaClass.getDeclaredMethod("onDraw", Canvas::class.java).apply { isAccessible = true }
    fun render(alpha: Int): ImageBitmap {
        focusAlpha.setInt(icon, alpha)
        val bitmap = resources.bitmap(width, height)
        draw.invoke(icon, Canvas(bitmap))
        return bitmap.asImageBitmap()
    }
    try {
        val outlined = render(0)
        val activePaint = paints.single { it.alpha == 0 }
        val swatch = resources.bitmap(1, 1)
        val activeColor: Color
        try {
            Canvas(swatch).drawPaint(Paint().apply {
                color = android.graphics.Color.WHITE
                colorFilter = activePaint.colorFilter
            })
            activeColor = Color(swatch.getPixel(0, 0))
        } finally { resources.recycle(swatch) }
        val filled = render(255)
        return NativeIcons(outlined, filled, activeColor)
    } finally {
        focusAlpha.setInt(icon, originalAlpha)
        paints.forEachIndexed { index, paint -> paint.alpha = paintAlphas[index] }
    }
}
