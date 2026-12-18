package com.nice.mm.runtime.host.floating

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewTreeObserver
import android.view.WindowInsets
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FloatingChatFooterSettings as S
import com.nice.mm.core.host.DexLocator
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostDomains
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.monet.MonetSurfaceHandoff
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.InvocationTargetException
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import kotlin.math.roundToInt

/** One enable generation; the installer owns this object before calling [install]. */
@Suppress("DEPRECATION")
internal class FloatingChatFooter(private val context: FeatureContext) : DeferredCleanup {
    private val panelAbove = context.setting(S.PANEL_ABOVE)
    private val corner = context.setting(S.CORNER_RADIUS)
    private val side = context.setting(S.SIDE_MARGIN)
    private val gap = context.setting(S.BOTTOM_GAP)
    private val elevation = context.setting(S.ELEVATION)
    private val mutations = FloatingMutationLedger(context, MAX_MUTATED_VIEWS, ::finishCleanup)
    private val states = ArrayList<FooterState>(MAX_FOOTERS)
    private val fields = ArrayList<FieldChange>(MAX_FIELDS)
    private val paints = ArrayList<PaintChange>(MAX_FOOTERS)
    private val navigationLayouts = ArrayList<WeakReference<View>>(MAX_FOOTERS)
    // Structural discovery only, never from pre-draw. Clear every entry before returning.
    private val scratch = arrayOfNulls<View>(MAX_DISCOVERY)
    private val panelLocation = IntArray(2)
    private val footerLocation = IntArray(2)
    private val listLocation = IntArray(2)
    private lateinit var targets: FooterTargets
    private var installed = false
    @Volatile private var closed = false
    @Volatile private var cleaned = false
    private var cleanupQueued = false
    private val cleanupOwner = com.nice.mm.runtime.platform.HostRecoverySignals.uiCleanupToken()
    @Volatile private var recoveryReady = false
    private var cleanupNotificationPending = false
    private var uiCleanupReady = false
    private var reported = false

    fun install(application: Application) {
        HostEnvironment.requireWorker()
        check(!installed && !closed) { "Floating footer generation already installed or closed" }
        // All host class, field, method and DEX resolution happens on this worker.
        targets = FooterTargets(context, application.classLoader)
        installed = true
        for (constructor in targets.footerConstructors) {
            FloatingHooks.after(context, constructor) { call ->
                if (activeOnMain()) {
                    val footer = (call.receiver() as? View) ?: (call.result() as? View)
                    if (footer != null) safely { style(state(footer)) }
                }
            }
        }
        FloatingHooks.after(context, targets.attached) { call ->
            if (activeOnMain()) (call.receiver() as? View)?.let { footer ->
                safely { attached(state(footer)) }
            }
        }
        context.modify(targets.fitInsets) { call ->
            val bottom = (call.argument(0) as Rect).bottom
            val result = call.proceed()
            if (activeOnMain()) (call.receiver() as? View)?.let { layout ->
                safely { navigationLayout(layout, bottom) }
            }
            result
        }
        context.modify(targets.setPortHeight) { call ->
            // Natural height belongs to WeChat; our nested setPortHeighPx call must not replace it.
            val app = call.receiver() as? View
            val state = if (activeOnMain() && app != null) ownerOf(app) else null
            val internal = state?.resizing == true
            val result = call.proceed()
            if (state != null && !internal && activeOnMain()) safely {
                val natural = call.argument(0) as Int
                if (natural > 0) {
                    state.app = WeakReference(app)
                    state.naturalHeight = natural
                    // The host just wrote these fields. Rebase the restore value before our next write.
                    rebaseField(app!!, targets.portHeight)
                    rebaseField(app, targets.portDirty)
                    discoverBody(state, natural)
                }
            }
            result
        }
        context.modify(targets.refresh) { call ->
            val result = call.proceed()
            if (activeOnMain()) (call.receiver() as? View)?.let { footer -> safely {
                // A cached chat can become visible inside Launcher without an Activity
                // resume or another attach. Its existing successful native refresh is
                // the adoption event; never mutate a hidden/off-window cached tree.
                if (!footer.isAttachedToWindow || !footer.isShown ||
                    !targets.scroll.isInstance(footer.parent)) return@safely
                val state = findState(footer) ?: state(footer)
                if (!state.observing || state.scroll.get() !== footer.parent) attached(state)
                discoverLazyApp(state)
                geometry(state)
            } }
            result
        }
        context.modify(targets.determineExtent) { call ->
            // The drag implementation assumes the panel is below the input row. Zero disables it.
            if (panelAbove && activeOnMain()) call.argument(0, 0)
            call.proceed()
        }
        context.modify(targets.fullScreenHeight) { call ->
            val footer = if (panelAbove && activeOnMain()) targets.helperFooter.get(call.receiver()) as? View else null
            val state = footer?.let(::findState)
            val panel = state?.panel?.get()
            if (state == null || panel == null) call.proceed() else {
                val before = panel.translationY
                var applied = before
                var moved = false
                // Temporary synchronous anchor, including host failure/nested calls. Never crosses a frame.
                try {
                    safely {
                        panel.getLocationOnScreen(panelLocation)
                        footer.getLocationOnScreen(footerLocation)
                        applied = before + footerLocation[1] + state.inputHeight - panelLocation[1]
                        panel.translationY = applied
                        moved = true
                    }
                    call.proceed()
                } finally {
                    if (moved && panel.translationY == applied) panel.translationY = before
                }
            }
        }
        context.modify(targets.switchPanel) { call ->
            val footer = call.receiver() as? View
            val state = if (panelAbove && activeOnMain() && footer != null) findState(footer) else null
            if (state == null || footer == null) return@modify call.proceed()
            val opening = isPanel(call.argument(0) as Int)
            safely { discoverLazyApp(state) }
            // Only a switch to smileys/tools asks the scroll host to lift a bottom panel.
            // A keyboard-height notification can issue its own scroll while the panel stays open.
            val previous = state.switchingAbove
            state.switchingAbove = opening
            val result = try { call.proceed() } finally { state.switchingAbove = previous }
            if (activeOnMain()) safely {
                // The host can reject a switch without throwing or changing the active panel.
                if (!opening) state.panel.get()?.let { hideInactivePanel(footer, it) }
                geometry(state)
            }
            result
        }
        context.modify(targets.scrollContent) { call ->
            if (panelAbove && activeOnMain()) (call.receiver() as? View)?.let { scroll ->
                val state = stateForScroll(scroll)
                if (state != null) {
                    val ime = imeHeight(scroll)
                    val amount = call.argument(0) as Int
                    if (state.switchingAbove) {
                        val offset = if (ime > 0 && ime == state.keyboardInset && state.keyboardScroll > 0)
                            state.keyboardScroll else ime
                        if (offset != amount) call.argument(0, offset)
                    } else {
                        state.keyboardInset = ime
                        state.keyboardScroll = amount
                    }
                }
            }
            call.proceed()
        }
        context.modify(targets.configPanel) { call ->
            val footer = call.receiver() as? View
            val requested = call.argument(0) as Int
            if (panelAbove && activeOnMain() && footer != null && findState(footer) != null &&
                isPanel(requested) && imeHeight(footer) > 0) {
                // configPanel would hide IME and defer switchPanel until a hide callback that never arrives.
                invoke(targets.switchPanel, footer, requested, call.argument(1), call.argument(2))
                null
            } else call.proceed()
        }
        context.modify(targets.enterKeyboard) { call ->
            val footer = call.receiver() as? View
            val state = if (panelAbove && activeOnMain() && footer != null) findState(footer) else null
            if (footer != null && state?.panel?.get()?.visibility == View.VISIBLE && imeHeight(footer) == 0) {
                // Closing an above-panel must not open an otherwise closed keyboard.
                invoke(targets.configPanel, footer, PANEL_NONE, true, -1)
                null
            } else call.proceed()
        }
        context.modify(targets.yFromBottom) { call ->
            val result = call.proceed()
            val state = if (panelAbove && activeOnMain()) (call.receiver() as? View)?.let(::findState) else null
            val panel = state?.panel?.get()
            if (panel?.visibility == View.VISIBLE && result is Int) {
                val height = panel.height.takeIf { it > 0 } ?: panel.layoutParams?.height ?: 0
                if (height > 0) (result - height).coerceAtLeast(0) else result
            } else result
        }
        // Retain ownership before registration: partial platform failure must remain retryable.
        val recovery = FloatingFooterRecovery(context, application, targets.footer, targets.recycler) { footer ->
            if (activeOnMain() && footer.isAttachedToWindow) {
                val existing = findState(footer)
                // Native attach/our listener may already have adopted this exact tree before
                // bootstrap runs. Detached cached footers lose observing and are adopted again.
                if (existing?.observing != true || existing.scroll.get() !== footer.parent) {
                    attached(existing ?: state(footer))
                }
            }
        }
        context.own(recovery)
        recovery.start()
        // Failed installation rollback must not arm a self-sustaining cleanup/retry loop.
        recoveryReady = true
    }

    private fun activeOnMain() = !closed && context.isActive && Looper.myLooper() == Looper.getMainLooper()

    /** Module failures do not change host success/exception semantics or log every frame. */
    private inline fun safely(action: () -> Unit) {
        try { action() } catch (failure: Throwable) {
            if (!reported) { reported = true; context.report(failure) }
        }
    }

    private fun state(footer: View): FooterState {
        findState(footer)?.let { return it }
        // Dead keys cannot own live listeners. Never evict a live modified footer to admit another.
        states.removeAll {
            val dead = it.footer.get() == null && it.geometryRoot.get() == null &&
                it.observer.get() == null && it.reparent?.root?.get() == null
            if (dead) for (card in it.cards) card.shadow?.close()
            dead
        }
        check(states.size < MAX_FOOTERS) { "Floating footer view budget exceeded" }
        return FooterState(footer).also { states.add(it) }
    }

    private fun findState(footer: View): FooterState? {
        for (state in states) if (state.footer.get() === footer) return state
        return null
    }

    private fun stateForScroll(scroll: View): FooterState? {
        for (state in states) if (state.scroll.get() === scroll && state.footer.get()?.parent === scroll) return state
        return null
    }

    private fun ownerOf(view: View): FooterState? {
        for (state in states) if (state.app.get() === view) return state
        var current: View? = view
        repeat(MAX_ANCESTORS) {
            val next = current ?: return null
            if (targets.footer.isInstance(next)) return findState(next)
            current = next.parent as? View
        }
        return null
    }

    private class FooterCard(val kind: Int, view: View) {
        val view = WeakReference(view)
        var native = WeakReference<Drawable>(null)
        var applied = WeakReference<Drawable>(null)
        var nativeColor = 0
        var appliedColor = 0
        var appliedAlpha = 255
        var captured = false
        // A failed retirement must finish even if native switches back to this same View.
        var retiring = false
        // Bounded by this generation's 32 footers * 3 cards; retained before overlay writes.
        var shadow: FloatingFooterShadow? = null
    }

    /** Never draws; unlike a ColorDrawable, a host setBackgroundColor replaces it. */
    private class ClearEditorFill : Drawable() {
        override fun draw(canvas: Canvas) = Unit
        override fun setAlpha(alpha: Int) = Unit
        override fun setColorFilter(colorFilter: ColorFilter?) = Unit
        @Suppress("OVERRIDE_DEPRECATION")
        override fun getOpacity(): Int = PixelFormat.TRANSPARENT
    }

    private inner class FooterState(footer: View) {
        val footer = WeakReference(footer)
        var panel = WeakReference<View>(null)
        var app = WeakReference<View>(null)
        var body = WeakReference<View>(null)
        var recycler = WeakReference<View?>(null)
        var listHost = WeakReference<View>(null)
        var bubble = WeakReference<View>(null)
        var scroll = WeakReference<View>(null)
        var layout = WeakReference<View>(null)
        var geometryRoot = WeakReference<View>(null)
        var observer = WeakReference<ViewTreeObserver>(null)
        var reparent: Reparent? = null
        var naturalHeight = 0
        var switchingAbove = false
        var keyboardInset = 0
        var keyboardScroll = 0
        var panelExtent = 0
        var inputHeight = 0
        var rootLayoutPending = false
        var listOverlap = -1
        var listPadding = -1
        var resizing = false
        var edgeApplied = false
        var watching = false
        var observing = false
        var naturalBodySearched = 0
        var bubbleBase = Int.MIN_VALUE
        var bubbleApplied = Int.MIN_VALUE
        var lastIme = Int.MIN_VALUE
        var lastNav = Int.MIN_VALUE
        var lastVisibleHeight = -1
        var lastContentBottom = Float.NaN
        var lastCardTop = Float.NaN
        var input = WeakReference<View>(null)
        var editor = WeakReference<View>(null)
        var clearEditorFill: Drawable? = null
        var emoji = WeakReference<View>(null)
        // Above: input/app/emoji. Below: Footer outline and the actual bl8 fill.
        val cards = ArrayList<FooterCard>(3)
        val sharedShadow = if (panelAbove && elevation > 0) FloatingFooterShadow.Parents() else null
        val outline = object : ViewOutlineProvider() {
            override fun getOutline(view: View, outline: Outline) {
                outline.setRoundRect(0, 0, view.width, visibleCardHeight(this@FooterState, view), corner * view.resources.displayMetrics.density)
                // Keep native clipping/Z, but never project a platform shadow into the
                // transparent rounded corners. The owned overlay draws only outside bounds.
                outline.alpha = 0f
            }
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(view: View) {
                if (activeOnMain()) safely { attached(this@FooterState) }
            }
            override fun onViewDetachedFromWindow(view: View) {
                for (card in cards) safely { card.shadow?.hide() }
                safely { unobserve(this@FooterState) }
                // Cached footer may be reattached to another conversation/window.
                safely { recycler.get()?.let { FloatingListPadding.release(this@FloatingChatFooter, it) } }
                recycler.clear(); listHost.clear(); bubble.clear(); layout.clear(); scroll.clear()
                listOverlap = -1; listPadding = -1
                keyboardInset = 0
                keyboardScroll = 0
                panelExtent = 0
            }
        }
        val layoutListener = View.OnLayoutChangeListener { view, _, _, _, _, _, _, _, _ ->
            if (activeOnMain()) safely {
                if (!panelAbove) {
                    geometry(this@FooterState)
                } else if (view !== this@FooterState.footer.get()) {
                    // The inner root lays out first. Consume a root-only pass at pre-draw.
                    rootLayoutPending = true
                } else {
                    // Keep sizing synchronous for a growing editor. Card and bubble positions
                    // are only final once the whole chat layout has completed.
                    syncApp(this@FooterState, view)
                    updatePanelSize(this@FooterState, view, layoutChanged = true)
                }
            }
        }
        val preDraw = ViewTreeObserver.OnPreDrawListener {
            if (activeOnMain()) safely { beforeDraw(this@FooterState) }
            true
        }
    }

    private fun attached(state: FooterState) {
        val footer = state.footer.get() ?: return
        if (!footer.isAttachedToWindow) return
        unobserve(state)
        state.scroll = WeakReference(footer.parent as? View)
        state.panel = WeakReference(unique(footer) { targets.panel.isInstance(it) })
        // The fill belongs to bl8 in both modes; the below-panel outline still belongs to Footer.
        state.input = WeakReference(unique(footer) {
            it.id == targets.contract.inputContainer && it is LinearLayout
        })
        val editor = state.input.get()?.findViewById<View>(targets.contract.editorFill) as? LinearLayout
        val previousEditor = state.editor.get()
        if (editor !== previousEditor) {
            previousEditor?.let(mutations::release)
            state.editor = WeakReference(editor)
            state.clearEditorFill = null
        }
        discoverLazyApp(state)
        state.layout = WeakReference(ancestor(footer) { targets.chatLayout.isInstance(it) })
        if (!state.watching) {
            state.watching = true
            footer.addOnAttachStateChangeListener(state.attachListener)
        }
        if (panelAbove) reparent(state)
        discoverListAndBubble(state)
        applyNavigation(state)
        geometry(state)
        state.geometryRoot = WeakReference(state.panel.get()?.parent as? View)
        footer.addOnLayoutChangeListener(state.layoutListener)
        state.geometryRoot.get()?.takeIf { it !== footer }?.addOnLayoutChangeListener(state.layoutListener)
        val observer = footer.viewTreeObserver
        observer.addOnPreDrawListener(state.preDraw)
        state.observer = WeakReference(observer)
        state.observing = true
    }

    private fun unobserve(state: FooterState) {
        if (!state.observing) return
        // Keep failed removals retryable; exact observer identity may differ after a reattach.
        var failure: Throwable? = null
        try {
            val observer = state.observer.get()
            if (observer?.isAlive == true) observer.removeOnPreDrawListener(state.preDraw)
            else state.footer.get()?.viewTreeObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(state.preDraw)
        } catch (next: Throwable) { failure = next }
        try { state.footer.get()?.removeOnLayoutChangeListener(state.layoutListener) } catch (next: Throwable) { failure = failure ?: next }
        try { state.geometryRoot.get()?.takeIf { it !== state.footer.get() }?.removeOnLayoutChangeListener(state.layoutListener) } catch (next: Throwable) { failure = failure ?: next }
        if (failure != null) throw failure
        state.observing = false
        state.rootLayoutPending = false
        state.observer.clear(); state.geometryRoot.clear()
    }

    private fun style(state: FooterState) {
        val footer = state.footer.get() ?: return
        // Above-panel cross-fades leave a visible Bottom shell without actual content.
        // Decorate input/app/emoji themselves, so native alpha owns their shadows too.
        // Below mode keeps its original clipped Footer and native bl8 background.
        refreshCards(state)
        val lp = footer.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val margin = (side * footer.resources.displayMetrics.density).toInt()
        if (lp.leftMargin != margin || lp.rightMargin != margin) mutations.mutate(footer) {
            lp.leftMargin = margin; lp.rightMargin = margin
            footer.requestLayout()
        }
    }

    private fun syncApp(state: FooterState, footer: View): View? {
        val app = targets.footerApp.get(footer) as? View
        if (app !== state.app.get()) {
            state.app = WeakReference(app)
            state.body.clear()
            state.naturalBodySearched = 0
            state.naturalHeight = if (app == null) 0 else targets.portHeight.getInt(app).coerceAtLeast(0)
        }
        return app
    }

    /** Two pre-resolved native field reads also discover panels created by a fade end action. */
    private fun refreshCards(state: FooterState) {
        val footer = state.footer.get() ?: return
        val input = state.input.get()
        ensureCard(state, CARD_INPUT, if (panelAbove) input else footer)
        if (!panelAbove) ensureCard(state, CARD_FILL, input)
        val app = syncApp(state, footer)
        if (panelAbove) {
            ensureCard(state, CARD_APP, app)
            val emoji = targets.footerEmoji.get(footer) as? View
            if (emoji !== state.emoji.get()) state.emoji = WeakReference(emoji)
            ensureCard(state, CARD_EMOJI, emoji)
        }
        val colors = MonetUiTheme.current(footer.context)
        val headerFill = FloatingChromeFill.color(state.layout.get())
        // d9e is an inner, native text-entry fill, not the card surface. ChatFooter.C
        // can replace it when theme/input state changes. Let bl8 supply the sole fill;
        // keep the editor, padding, voice button and native mode handling in place.
        state.editor.get()?.let { editor ->
            val current = MonetSurfaceHandoff.logicalBackground(editor)
            if (current != null && current !== state.clearEditorFill) {
                val clear = state.clearEditorFill ?: ClearEditorFill().also { state.clearEditorFill = it }
                mutations.setBackground(editor, clear)
            }
        }
        val root = if (state.sharedShadow != null) state.geometryRoot.get() else null
        val shared = if (root != null && root.parent === footer && state.panel.get()?.visibility == View.VISIBLE)
            state.sharedShadow?.takeIf { it.sample(root, footer) } else null
        for (index in state.cards.indices) {
            val card = state.cards[index]
            if (panelAbove || card.kind != CARD_INPUT || input == null) refreshCardColor(card, colors, headerFill)
            if (elevation > 0 && card.kind != CARD_FILL) refreshCardShadow(state, card, root, shared)
        }
    }

    private fun visibleCardHeight(state: FooterState, view: View): Int {
        if (panelAbove) return view.height.coerceAtLeast(1)
        // Android can retain the previous bounds of a GONE panel. It no longer
        // contributes to the parent's measured size, so do not subtract it again.
        val panel = state.panel.get()
        val offscreen = if (panel != null && panel.visibility != View.GONE)
            (panel.height + view.translationY).toInt().coerceAtLeast(0) else 0
        return (view.height - offscreen).coerceAtLeast(1)
    }

    /** Existing layout/pre-draw events update only the three known native card chains. */
    private fun refreshCardShadow(
        state: FooterState, card: FooterCard, root: View?, shared: FloatingFooterShadow.Parents?,
    ) {
        val view = card.view.get()
        val host = state.scroll.get() as? ViewGroup
        if (view == null || host == null || !targets.scroll.isInstance(host) || view.visibility != View.VISIBLE ||
            !view.isAttachedToWindow || view.alpha <= 0f) {
            card.shadow?.hide()
            return
        }
        val shadow = card.shadow ?: FloatingFooterShadow().also { card.shadow = it }
        val density = view.resources.displayMetrics.density
        shadow.update(view, host, corner * density, elevation * density, visibleCardHeight(state, view),
            if (panelAbove) state.footer.get() else null, root, shared)
    }

    private fun ensureCard(state: FooterState, kind: Int, view: View?) {
        var index = -1
        for (i in state.cards.indices) if (state.cards[i].kind == kind) {
            index = i
            break
        }
        val existing = if (index >= 0) state.cards[index] else null
        if (existing != null && (existing.retiring || existing.view.get() !== view)) {
            // Native can replace or clear a lazy panel while retaining its former View.
            // Keep the retirement intent through every failure, including a return to A.
            existing.retiring = true
            // Finish that exact card's ownership before dropping its native-write sampler.
            preserveNativeCardWrite(existing)
            existing.shadow?.close()
            // A later ledger restore may fail while native switches back to this card.
            // Never reuse a successfully closed shadow on that A -> B -> A retry.
            existing.shadow = null
            existing.view.get()?.let(mutations::release)
            state.cards.removeAt(index)
        }
        if (view == null) return
        if (existing == null || existing.retiring) {
            check(state.cards.size < 3) { "Floating footer card budget exceeded" }
            state.cards.add(FooterCard(kind, view))
        }
        if (kind == CARD_FILL) return
        val shadow = elevation * view.resources.displayMetrics.density
        if (view.outlineProvider !== state.outline || !view.clipToOutline || view.elevation != shadow) {
            mutations.mutate(view) {
                view.outlineProvider = state.outline
                view.clipToOutline = true
                view.elevation = shadow
            }
        }
    }

    // Exact scalar ColorDrawable only. Stateful fills, native p4/v1, NinePatch,
    // artwork and arbitrary Drawable subclasses keep their original renderer.
    private fun scalarFill(background: Drawable?): Long =
        if (background?.javaClass == ColorDrawable::class.java) (background as ColorDrawable).color.toLong() else NO_FILL

    /** Keep native in-place writes even when Android reused our current ColorDrawable. */
    private fun preserveNativeCardWrite(card: FooterCard) {
        if (!card.captured) return
        val view = card.view.get() ?: return
        sampleCardFill(card, view, MonetSurfaceHandoff.logicalBackground(view))
    }

    /** Sample once per refresh. Only a background handoff below requires a new read. */
    private fun sampleCardFill(card: FooterCard, view: View, current: Drawable?): Long {
        if (current == null) return NO_FILL
        val fill = if (view.backgroundTintList != null || current.colorFilter != null) NO_FILL else scalarFill(current)
        if (!card.captured || current !== card.applied.get()) return fill
        if (fill == NO_FILL || (fill.toInt() and 0x00ffffff) != (card.appliedColor and 0x00ffffff)) {
            mutations.rebaseNativeBackground(view, current)
            card.captured = false
        } else if (current.alpha != card.appliedAlpha) {
            // Alpha belongs to native animation; carry it back to the RGB baseline too.
            (card.native.get() as? ColorDrawable)?.let { native ->
                native.color = (card.nativeColor and 0x00ffffff) or (current.alpha shl 24)
                card.nativeColor = native.color
            }
            card.appliedColor = fill.toInt()
            card.appliedAlpha = current.alpha
        }
        return fill
    }

    private fun refreshCardColor(card: FooterCard, colors: MonetUiTheme.Colors?, headerFill: Int?) {
        val view = card.view.get() ?: return
        // Only the composer uses header/default color normalization. Once a panel is
        // back on its original drawable, a missing palette leaves all native writes alone.
        // Palette publication and retirement each sample the live drawable again.
        if (colors == null && (card.kind == CARD_EMOJI || card.kind == CARD_APP) &&
            card.captured && card.applied.get() === card.native.get()) return
        var current = MonetSurfaceHandoff.logicalBackground(view)
        var fill = sampleCardFill(card, view, current)
        if (fill == NO_FILL) return
        if (!card.captured || current !== card.applied.get() || fill.toInt() != card.appliedColor) {
            // Hand back an already-applied Monet color BEFORE retaining a native baseline.
            mutations.background(view) { }
            current = MonetSurfaceHandoff.logicalBackground(view)
            fill = scalarFill(current)
            if (fill == NO_FILL) return
            card.native = WeakReference(current)
            card.applied = WeakReference(current)
            card.nativeColor = fill.toInt()
            card.appliedColor = fill.toInt()
            card.appliedAlpha = current?.alpha ?: 255
            card.captured = true
        }
        val mapped = if (card.kind == CARD_INPUT || card.kind == CARD_FILL) {
            if (headerFill != null && card.nativeColor ushr 24 != 0)
                (card.nativeColor and 0xff000000.toInt()) or (headerFill and 0x00ffffff)
            else floatingChromeColor(card.nativeColor, colors)
        } else colors?.nativeBackgroundColor(card.nativeColor) ?: card.nativeColor
        if (mapped == card.appliedColor && current === card.applied.get()) return
        val original = card.native.get() ?: return
        val next = if (mapped == card.nativeColor) original else {
            val copy = original.constantState?.newDrawable(view.resources)?.mutate() ?: return
            if (copy === original) return
            if (copy.javaClass != ColorDrawable::class.java) return
            // mapped already carries the effective native alpha. Reapplying setAlpha
            // would multiply a translucent ColorDrawable's alpha for a second time.
            (copy as ColorDrawable).color = mapped
            copy.level = original.level
            copy.state = original.state
            copy.layoutDirection = original.layoutDirection
            copy.setVisible(original.isVisible, false)
            copy
        }
        try { mutations.background(view) { view.background = next } }
        finally {
            // A setter may write and then throw. Its own partial write is never a new
            // native baseline on the next pre-draw/explicit cleanup attempt.
            if (MonetSurfaceHandoff.logicalBackground(view) === next) {
                card.applied = WeakReference(next)
                card.appliedColor = mapped
                card.appliedAlpha = next.alpha
            }
        }
    }

    private fun beforeDraw(state: FooterState) {
        val footer = state.footer.get() ?: return
        if (!footer.isAttachedToWindow) return
        // No discovery, reflection lookup, posts or logging. Cached native fields
        // recognize native fade-end lazy panels before this frame records their contents.
        refreshCards(state)
        updatePanelSize(state, footer, layoutChanged = state.rootLayoutPending)
        if (!panelAbove) {
            val visibleHeight = visibleCardHeight(state, footer)
            if (state.lastVisibleHeight != visibleHeight) {
                state.lastVisibleHeight = visibleHeight
                footer.invalidateOutline()
            }
        }
        // Footer and list can still have different layout epochs inside a child layout callback.
        reserveListSpace(state)
        if (panelAbove) liftBubble(state)
    }

    private fun updatePanelSize(state: FooterState, footer: View, layoutChanged: Boolean) {
        if (layoutChanged) measureInput(state, footer)
        val insets = if (Build.VERSION.SDK_INT >= 30) footer.rootWindowInsets else null
        val nav = insets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0
        val ime = insets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0
        val insetsChanged = state.lastNav != nav || state.lastIme != ime
        if (panelAbove && (layoutChanged || insetsChanged)) panelHeight(state, ime)
        // The margin and panel must use the same height, even before the next native measure.
        if (panelAbove || insetsChanged) margins(state, footer, nav)
        state.lastNav = nav
        state.lastIme = ime
        state.rootLayoutPending = false
    }

    private fun geometry(state: FooterState) {
        val footer = state.footer.get() ?: return
        style(state)
        measureInput(state, footer)
        if (panelAbove) panelHeight(state)
        margins(state, footer)
        liftBubble(state)
    }

    private fun measureInput(state: FooterState, footer: View) {
        val panel = state.panel.get()
        val root = panel?.parent as? ViewGroup
        var input = 0
        if (root != null) {
            check(root.childCount <= MAX_PEERS) { "Floating footer peer budget exceeded" }
            for (index in 0 until root.childCount) {
                val peer = root.getChildAt(index)
                if (peer !== panel && peer.visibility != View.GONE) input += peer.height
            }
        } else input = footer.height
        state.inputHeight = input
    }

    private fun margins(state: FooterState, footer: View, nav: Int = navigationInset(footer)) {
        val lp = footer.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val bottomGap = (gap * footer.resources.displayMetrics.density).toInt() + nav
        if (panelAbove) {
            // ss.xml gives the list the remaining height. Float the visible panel with
            // its row so rewrapping text cannot resize that list. Without a managed
            // list (e.g. mass send) keep native space for the panel.
            val panel = if (state.recycler.get() != null && state.panel.get()?.visibility == View.VISIBLE)
                state.panelExtent else 0
            applyAboveMargins(footer, lp, (side * footer.resources.displayMetrics.density).toInt(),
                bottomGap, state.inputHeight + panel)
        } else {
            val panelHeight = state.panel.get()?.layoutParams?.height ?: return
            if (panelHeight <= 0) return
            val target = -panelHeight + bottomGap
            if (lp.topMargin != 0 || lp.bottomMargin != target) mutations.mutate(footer) {
                lp.topMargin = 0; lp.bottomMargin = target; footer.requestLayout()
            }
        }
    }

    /** Sample once at pre-draw, after native layout has placed both sides. */
    private fun reserveListSpace(state: FooterState) {
        val footer = state.footer.get() ?: return
        val recycler = state.recycler.get() ?: return
        val wrapper = state.listHost.get() ?: return
        val scroll = state.scroll.get() ?: return
        if (!footer.isAttachedToWindow || !recycler.isAttachedToWindow || recycler.height <= 0) return
        val overlap = if (footer.isShown) listOverlap(footer, recycler, wrapper, scroll) else 0
        if (state.listOverlap == overlap && state.listPadding == recycler.paddingBottom) return
        val previous = recycler.paddingBottom
        val atBottom = !recycler.canScrollVertically(1)
        val target = FloatingListPadding.set(this, recycler, overlap)
        state.listOverlap = overlap
        state.listPadding = target
        // Only keep an already bottom-anchored conversation at its end. Reading history stays put.
        if (atBottom && target > previous) recycler.scrollBy(0, target - previous)
    }

    private fun listOverlap(footer: View, recycler: View, wrapper: View, scroll: View): Int {
        // In the standard chat tree both branches share the scroll layout. Its own
        // position and scroll cancel, and the wrapper's native Y must never feed back.
        val content = wrapper.parent as? View
        val layoutOverlap = if (panelAbove && footer.parent === scroll && recycler.parent === wrapper &&
            content != null && content.parent === scroll && footer.hasOnlyTranslation() && wrapper.hasOnlyTranslation() &&
            content.hasOnlyTranslation() && recycler.hasOnlyTranslation()) {
            val listTop = content.top - content.scrollY + wrapper.top - wrapper.scrollY + recycler.top
            listTop + (content.translationY + recycler.translationY).roundToInt() + recycler.height -
                footer.top - footer.translationY.roundToInt()
        } else {
            recycler.getLocationInWindow(listLocation)
            footer.getLocationInWindow(footerLocation)
            listLocation[1] - wrapper.translationY.roundToInt() + recycler.height - footerLocation[1]
        }
        // 3180 ChattingScrollLayout.c() sets the wrapper's Y from footer Y + inter-offset
        // + unused list space. That space already subtracts this RecyclerView's padding.
        // Reserve against the full-list viewport (no unused space), not that feedback.
        if (layoutOverlap <= 0) return 0
        val inter = if (targets.listOffsetTarget.getInt(scroll) == 0) 0
            else invoke(targets.listInterTranslation, scroll) as Int
        val fullListTranslation = (footer.translationY + inter).coerceAtMost(0f)
        return (layoutOverlap + fullListTranslation.roundToInt()).coerceAtLeast(0)
    }

    private fun applyAboveMargins(footer: View, lp: ViewGroup.MarginLayoutParams?, sidePx: Int, bottom: Int, overlap: Int) {
        if (lp == null) return
        val top = -(overlap + bottom)
        if (lp.leftMargin == sidePx && lp.rightMargin == sidePx && lp.bottomMargin == bottom && lp.topMargin == top) return
        mutations.mutate(footer) {
            lp.leftMargin = sidePx; lp.rightMargin = sidePx
            lp.topMargin = top; lp.bottomMargin = bottom
            footer.requestLayout()
        }
    }

    private fun panelHeight(state: FooterState, ime: Int = state.footer.get()?.let { imeHeight(it) } ?: 0) {
        val footer = state.footer.get() ?: return
        val panel = state.panel.get() ?: return
        val lp = panel.layoutParams ?: return
        val app = state.app.get()
        val natural = state.naturalHeight.takeIf { it > 0 }
            ?: (invoke(targets.keyboardHeight, footer) as Int).takeIf { it > 0 }
            ?: lp.height
        if (natural <= 0) return
        val hostHeight = state.scroll.get()?.height ?: 0
        val density = footer.resources.displayMetrics.density
        val cap = if (hostHeight <= 0 || state.inputHeight <= 0) Int.MAX_VALUE else
            (hostHeight - ime - state.inputHeight - (120 * density).toInt()).coerceAtLeast((160 * density).toInt())
        val target = minOf(natural, cap)
        if (lp.height != target) mutations.mutate(panel) { lp.height = target; panel.layoutParams = lp }
        state.panelExtent = target
        if (app != null) {
            if (targets.portHeight.getInt(app) != target) {
                state.resizing = true
                try {
                    writeField(app, targets.portHeight, target) {
                        // setPortHeighPx also marks its size dirty; retain and compare-restore both fields.
                        writeField(app, targets.portDirty, true) { invoke(targets.setPortHeight, app, target) }
                    }
                } finally { state.resizing = false }
            }
            val body = state.body.get()
            val bodyParams = body?.layoutParams
            if (body != null && bodyParams != null && bodyParams.height != target) {
                val found = body
                mutations.mutate(found) { bodyParams.height = target; found.layoutParams = bodyParams }
            }
        }
    }

    private fun discoverLazyApp(state: FooterState) {
        val footer = state.footer.get() ?: return
        if (state.app.get() != null) return
        val app = targets.footerApp.get(footer) as? View ?: return
        state.app = WeakReference(app)
        state.naturalHeight = targets.portHeight.getInt(app).coerceAtLeast(0)
        val natural = state.naturalHeight.takeIf { it > 0 } ?: (invoke(targets.keyboardHeight, footer) as Int)
        discoverBody(state, natural)
    }

    /** Lazy body discovery is confined to attach/native size events, never pre-draw. */
    private fun discoverBody(state: FooterState, natural: Int) {
        val app = state.app.get() ?: return
        if (natural <= 0 || state.body.get() != null || state.naturalBodySearched == natural) return
        state.naturalBodySearched = natural
        state.body = WeakReference(unique(app) { it !== app && it.layoutParams?.height == natural })
    }

    private class Reparent(panel: View, parent: ViewGroup, root: RelativeLayout) {
        val panel = WeakReference(panel)
        val parent = WeakReference(parent)
        val root = WeakReference(root)
        val index = parent.indexOfChild(panel)
        val params = panel.layoutParams
        val id = panel.id
        var assignedId = panel.id
        var appliedParams: ViewGroup.LayoutParams? = null
        var removed = false
        var added = false
    }

    // The native shell can be visible even while inactive. On adoption or a rejected
    // close, leave a live smiley/tools panel and its input handling alone.
    private fun hideInactivePanel(footer: View, panel: View) {
        if (panel.visibility != View.GONE && !isPanel(invoke(targets.panelType, footer) as Int)) {
            mutations.mutate(panel) { panel.visibility = View.GONE }
        }
    }
    private fun reparent(state: FooterState) {
        val panel = state.panel.get() ?: return
        state.reparent?.let { if (it.panel.get() === panel && it.added) return }
        val input = panel.parent as? ViewGroup ?: return
        val footer = state.footer.get() ?: return
        if (input.parent === footer) return
        val root = input.parent as? RelativeLayout
            ?: error("Floating footer expected RelativeLayout panel root")
        check(root.childCount <= MAX_PEERS) { "Floating footer root budget exceeded" }
        val change = Reparent(panel, input, root)
        state.reparent = change // Own before the first mutation, including partially failed addView.
        if (panel.id == View.NO_ID) { panel.id = View.generateViewId(); change.assignedId = panel.id }
        val params = RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, panel.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT)
        change.appliedParams = params
        input.removeView(panel); change.removed = true
        hideInactivePanel(footer, panel)
        root.addView(panel, 0, params); change.added = true
        for (index in 0 until root.childCount) {
            val peer = root.getChildAt(index)
            if (peer === panel) continue
            val lp = peer.layoutParams as? RelativeLayout.LayoutParams ?: continue
            if (lp.getRule(RelativeLayout.BELOW) == 0) mutations.mutate(peer) {
                lp.addRule(RelativeLayout.BELOW, panel.id); peer.layoutParams = lp
            }
        }
    }

    private fun restoreReparent(state: FooterState) {
        val change = state.reparent ?: return
        val panel = change.panel.get()
        val parent = change.parent.get()
        val root = change.root.get()
        if (panel == null || parent == null || root == null) { state.reparent = null; return }
        val current = panel.parent
        // Respect a host move/removal or LP replacement; retry only our own incomplete move.
        if (current != null && (current !== root || panel.layoutParams !== change.appliedParams) ||
            !FloatingReparentPolicy.shouldRestore(current === root, current == null, change.removed, change.added)) {
            state.reparent = null; return
        }
        if (current === root) {
            root.removeView(panel)
            change.added = false // A failed add to the original parent remains ours to retry.
        }
        if (panel.parent == null && change.removed) {
            parent.addView(panel, change.index.coerceIn(0, parent.childCount), change.params)
        }
        if (panel.id == change.assignedId && panel.id != change.id) panel.id = change.id
        state.reparent = null
    }

    private fun discoverListAndBubble(state: FooterState) {
        val scroll = state.scroll.get() as? ViewGroup ?: return
        if (!targets.scroll.isInstance(scroll)) return
        check(scroll.childCount <= MAX_PEERS) { "Floating footer scroll peer budget exceeded" }
        // The message list is reached only once per attach; never traverse its message children.
        val host = unique(scroll, stopAtRecycler = true) { it.javaClass.name == LIST_HOST }
        val recycler = host?.let { unique(it, stopAtRecycler = true) { candidate -> targets.recycler.isInstance(candidate) } }
        state.recycler.get()?.takeIf { it !== recycler }?.let { FloatingListPadding.release(this, it) }
        state.recycler = WeakReference(recycler)
        state.listHost = WeakReference(host)
        state.listOverlap = -1; state.listPadding = -1
        var bubble: View? = null
        for (index in 0 until scroll.childCount) {
            val sibling = scroll.getChildAt(index) as? ViewGroup ?: continue
            if (sibling === state.footer.get()) continue
            check(sibling.childCount <= MAX_DISCOVERY) { "Floating footer bubble budget exceeded" }
            for (childIndex in 0 until sibling.childCount) {
                val candidate = sibling.getChildAt(childIndex)
                if (newMessageBubble(candidate)) {
                    check(bubble == null) { "Floating footer ambiguous new-message bubble" }
                    bubble = candidate
                }
            }
        }
        state.bubble = WeakReference(bubble)
        state.bubbleBase = (bubble?.layoutParams as? FrameLayout.LayoutParams)?.bottomMargin ?: Int.MIN_VALUE
        state.bubbleApplied = Int.MIN_VALUE
        state.lastContentBottom = Float.NaN; state.lastCardTop = Float.NaN
    }

    private fun newMessageBubble(view: View): Boolean {
        if (view !is LinearLayout || view.gravity and Gravity.VERTICAL_GRAVITY_MASK != Gravity.CENTER_VERTICAL ||
            view.gravity and Gravity.HORIZONTAL_GRAVITY_MASK != Gravity.CENTER_HORIZONTAL) return false
        if (view.childCount > MAX_PEERS) return false
        var icon = false
        var text = false
        for (index in 0 until view.childCount) {
            val child = view.getChildAt(index)
            if (child.javaClass.name == ICON_VIEW) icon = true
            if (child is TextView) text = true
        }
        return icon && text
    }

    private fun liftBubble(state: FooterState) {
        if (!panelAbove) return
        val footer = state.footer.get() ?: return
        val bubble = state.bubble.get() ?: return
        val content = bubble.parent as? View ?: return
        val lp = bubble.layoutParams as? FrameLayout.LayoutParams ?: return
        if (lp.gravity and Gravity.VERTICAL_GRAVITY_MASK != Gravity.BOTTOM) return
        val bottom = content.bottom + content.translationY
        val top = footer.top + footer.translationY
        if (state.lastContentBottom == bottom && state.lastCardTop == top && lp.bottomMargin == state.bubbleApplied) return
        state.lastContentBottom = bottom; state.lastCardTop = top
        if (lp.bottomMargin != state.bubbleApplied && state.bubbleApplied != Int.MIN_VALUE) state.bubbleBase = lp.bottomMargin
        val overlap = (bottom - top).toInt().coerceAtLeast(0)
        val target = maxOf(state.bubbleBase, overlap + (44 * footer.resources.displayMetrics.density).toInt())
        if (lp.bottomMargin != target) mutations.mutate(bubble) { lp.bottomMargin = target; bubble.layoutParams = lp }
        state.bubbleApplied = target
    }

    private fun applyNavigation(state: FooterState) {
        val footer = state.footer.get() ?: return
        val layout = state.layout.get() ?: return
        val window = activity(footer.context)?.window ?: return
        mutations.edgeToEdge(window)
        navigationLayouts.removeAll { it.get() == null }
        if (navigationLayouts.none { it.get() === layout }) navigationLayout(layout, navigationInset(layout))
        else navigationColors(layout) // Insets may have arrived before an Activity could be resolved.
    }

    private fun navigationLayout(layout: View, originalBottom: Int) {
        if (navigationLayouts.none { it.get() === layout }) {
            navigationLayouts.removeAll { it.get() == null }
            check(navigationLayouts.size < MAX_FOOTERS) { "Floating footer navigation layout budget exceeded" }
            navigationLayouts.add(WeakReference(layout))
        }
        // Only the bottom edge is owned here; FloatingChatHeader owns the top edge.
        val keep = (layout.paddingBottom - originalBottom).coerceAtLeast(0)
        if (layout.paddingBottom != keep) mutations.mutate(layout) {
            layout.setPadding(layout.paddingLeft, layout.paddingTop, layout.paddingRight, keep)
        }
        navigationColors(layout)
    }

    private fun navigationColors(layout: View) {
        val owner = activity(layout.context) ?: states.firstNotNullOfOrNull { state ->
            if (state.layout.get() === layout) state.footer.get()?.context?.let(::activity) else null
        } ?: return
        // Color fields must be captured only after Monet has returned their native values.
        // An unavailable owner or failed handoff leaves these native fields untouched.
        mutations.navigationBackground(owner)
        val paint = targets.layoutPaint.get(layout) as? Paint
        if (paint != null && paint.alpha != 0) {
            paints.removeAll { it.paint.get() == null }
            var change = paints.firstOrNull { it.paint.get() === paint }
            if (change == null) {
                check(paints.size < MAX_FOOTERS) { "Floating footer navigation paint budget exceeded" }
                change = PaintChange(paint, paint.alpha); paints.add(change)
            } else if (paint.alpha != change.applied) change.original = paint.alpha
            paint.alpha = 0; change.applied = 0
            layout.invalidate()
        }
        val wrapperType = targets.wrapper ?: return
        val wrapper = ancestor(layout, includeSelf = true) { wrapperType.isInstance(it) } ?: return
        if (wrapper.paddingBottom != 0) mutations.mutate(wrapper) {
            wrapper.setPadding(wrapper.paddingLeft, wrapper.paddingTop, wrapper.paddingRight, 0)
        }
        val getter = targets.wrapperColorGetter!!
        if (invoke(getter, wrapper) != Color.TRANSPARENT) {
            writeField(wrapper, targets.wrapperColorField!!, Color.TRANSPARENT) {
                invoke(targets.wrapperColorSetter!!, wrapper, Color.TRANSPARENT)
            }
        }
    }

    private class FieldChange(owner: Any, val field: Field, var original: Any?, var applied: Any?) {
        val owner = WeakReference(owner)
    }
    private class PaintChange(paint: Paint, var original: Int) {
        val paint = WeakReference(paint)
        var applied = original
    }

    private fun rebaseField(owner: Any, field: Field) {
        fields.firstOrNull { it.owner.get() === owner && it.field == field }?.let {
            it.original = field.get(owner); it.applied = it.original
        }
    }

    private inline fun writeField(owner: Any, field: Field, target: Any?, write: () -> Unit) {
        fields.removeAll { it.owner.get() == null }
        var change = fields.firstOrNull { it.owner.get() === owner && it.field == field }
        val before = field.get(owner)
        if (change == null) {
            check(fields.size < MAX_FIELDS) { "Floating footer reflective field budget exceeded" }
            change = FieldChange(owner, field, before, before); fields.add(change)
        } else if (before != change.applied) change.original = before
        try { write() } finally { change.applied = field.get(owner) }
        check(change.applied == target) { "Floating footer reflective write failed" }
    }

    private fun navigationInset(view: View): Int = if (Build.VERSION.SDK_INT >= 30)
        view.rootWindowInsets?.getInsets(WindowInsets.Type.navigationBars())?.bottom ?: 0 else 0
    private fun imeHeight(view: View): Int = if (Build.VERSION.SDK_INT >= 30)
        view.rootWindowInsets?.getInsets(WindowInsets.Type.ime())?.bottom ?: 0 else 0

    private fun activity(context: Context): Activity? {
        var current = context
        repeat(MAX_ANCESTORS) {
            if (current is Activity) return current as Activity
            val wrapper = current as? ContextWrapper ?: return null
            val next = wrapper.baseContext
            if (next === current) return null
            current = next
        }
        return null
    }

    private inline fun ancestor(view: View, includeSelf: Boolean = false, predicate: (View) -> Boolean): View? {
        var current = if (includeSelf) view else view.parent as? View
        repeat(MAX_ANCESTORS) {
            val next = current ?: return null
            if (predicate(next)) return next
            current = next.parent as? View
        }
        return null
    }

    private inline fun unique(root: View, stopAtRecycler: Boolean = false, predicate: (View) -> Boolean): View? {
        var size = 1
        var visited = 0
        var found: View? = null
        scratch[0] = root
        try {
            while (size > 0) {
                val view = scratch[--size]!!; scratch[size] = null
                check(++visited <= MAX_DISCOVERY) { "Floating footer discovery node budget exceeded" }
                if (predicate(view)) {
                    check(found == null) { "Floating footer ambiguous view target" }
                    found = view
                    continue
                }
                if (stopAtRecycler && targets.recycler.isInstance(view)) continue
                if (view is ViewGroup) {
                    check(size + view.childCount <= MAX_DISCOVERY) { "Floating footer discovery stack budget exceeded" }
                    for (index in view.childCount - 1 downTo 0) scratch[size++] = view.getChildAt(index)
                }
            }
            return found
        } finally { while (size > 0) scratch[--size] = null }
    }

    override fun close() {
        closed = true
        if (cleaned) return
        if (Looper.myLooper() == Looper.getMainLooper()) cleanup() else synchronized(this) {
            if (!cleanupQueued && !cleaned) {
                cleanupQueued = true
                // Registry cannot release this deferred UI owner until main really exits.
                // Keep one notification through a failed cleanup; explicit close retries it.
                if (recoveryReady) cleanupNotificationPending = true
                if (!CLEANUP.post {
                    synchronized(this) { cleanupQueued = false }
                    cleanup()
                }) cleanupQueued = false
            }
        }
    }

    /** Isolate every release; failed records remain charged and retry on the next close. */
    private fun cleanup() {
        if (cleaned) return
        uiCleanupReady = false
        var failed = false
        fun release(action: () -> Unit) {
            try { action() } catch (_: Throwable) { failed = true }
        }
        for (state in states) {
            release { unobserve(state) }
            if (state.watching) release {
                state.footer.get()?.removeOnAttachStateChangeListener(state.attachListener)
                state.watching = false
            }
            for (card in state.cards) release { card.shadow?.close() }
            release { restoreReparent(state) }
            for (card in state.cards) release { preserveNativeCardWrite(card) }
        }
        release { FloatingListPadding.release(this) }
        for (index in fields.indices.reversed()) release {
            val change = fields[index]
            val owner = change.owner.get()
            if (owner != null && change.field.get(owner) == change.applied) change.field.set(owner, change.original)
            fields.removeAt(index)
        }
        for (index in paints.indices.reversed()) release {
            val change = paints[index]
            val paint = change.paint.get()
            if (paint != null && paint.alpha == change.applied) paint.alpha = change.original
            paints.removeAt(index)
        }
        // Do not resume Monet while a reflective native-color restore is still pending.
        uiCleanupReady = !failed
        if (fields.isEmpty() && paints.isEmpty()) release { mutations.close() }
        if (!failed) finishCleanup()
    }

    /** Ledger completion may arrive in its later bounded main-thread batch. */
    private fun finishCleanup() {
        if (!closed || cleaned || !uiCleanupReady || !mutations.cleanupComplete()) return
        val notify = synchronized(this) {
            states.clear(); cleaned = true
            cleanupNotificationPending.also { cleanupNotificationPending = false }
        }
        // Exactly once, after every UI debt is gone. A queued refresh also works if
        // main wins the race with the worker's final FAILED/needsRecovery publication.
        if (notify) com.nice.mm.runtime.platform.HostRecoverySignals.uiCleanupCompleted(cleanupOwner)
    }

    override fun cleanupComplete() = cleaned

    private companion object {
        const val PANEL_NONE = 0
        const val PANEL_SMILEY = 2
        const val PANEL_APP = 3
        const val CARD_INPUT = 0
        const val CARD_APP = 1
        const val CARD_EMOJI = 2
        const val CARD_FILL = 3
        const val NO_FILL = Long.MIN_VALUE
        const val MAX_FOOTERS = 32
        const val MAX_MUTATED_VIEWS = 512
        const val MAX_FIELDS = 96
        const val MAX_DISCOVERY = 1024
        const val MAX_PEERS = 64
        const val MAX_ANCESTORS = 48
        const val FOOTER = "com.tencent.mm.pluginsdk.ui.chat.ChatFooter"
        const val LIST_HOST = "com.tencent.mm.ui.chatting.view.MMChattingListView"
        const val ICON_VIEW = "com.tencent.mm.ui.widget.imageview.WeImageView"
        val CLEANUP = Handler(Looper.getMainLooper())
        fun isPanel(state: Int) = state == PANEL_SMILEY || state == PANEL_APP
        fun invoke(method: Method, receiver: Any, vararg arguments: Any?): Any? = try {
            method.invoke(receiver, *arguments)
        } catch (failure: InvocationTargetException) { throw failure.targetException }
    }

    private class FooterTargets(context: FeatureContext, private val loader: ClassLoader) {
        val contract = FloatingHostContract.forProfile(context.hostProfile())
        private val verifiedFastPaths = contract.footerFastPaths
        private val dex: DexLocator = context.capability(HostDomains.DEX).get()
        fun type(name: String): Class<*> = Class.forName(name, false, loader)
        val footer = type(FOOTER)
        val panel = type("com.tencent.mm.pluginsdk.ui.chat.ChatFooterBottom")
        val app = type("com.tencent.mm.pluginsdk.ui.chat.AppPanel")
        val emoji = type("com.tencent.mm.pluginsdk.ui.ChatFooterPanel")
        val scroll = type("com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout")
        val chatLayout = type("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
        val recycler = type("androidx.recyclerview.widget.RecyclerView")
        val footerConstructors = listOf(
            footer.getDeclaredConstructor(Context::class.java, AttributeSet::class.java),
            footer.getDeclaredConstructor(Context::class.java, AttributeSet::class.java, Integer.TYPE),
        ).onEach { it.isAccessible = true }
        val attached = named(footer, "onAttachedToWindow", Void.TYPE)
        val fitInsets = named(chatLayout, "fitSystemWindows", java.lang.Boolean.TYPE, Rect::class.java)
        val setPortHeight = named(app, "setPortHeighPx", Void.TYPE, Integer.TYPE)
        val keyboardHeight = named(footer, "getKeyBordHeightPX", Integer.TYPE)
        val yFromBottom = named(footer, "getYFromBottom", Integer.TYPE)
        val panelType = named(footer, "getPanelType", Integer.TYPE)
        // Pure read of the independent native offset. A zero interpolation target is the common path.
        val listInterTranslation = named(scroll, "getInterTranslationY", Integer.TYPE)
        val listOffsetTarget = field(scroll, "m", Integer.TYPE)
        // The intentional typo "keyborPx" is WeChat's own, copied faithfully.
        val refresh = locate("refresh", FOOTER, listOf("MicroMsg.ChatFooter", "[refreshBottomHeight] keyborPx:%d"), listOf("int"))
        val switchPanel = locate("switch", FOOTER, listOf("MicroMsg.ChatFooter", "switchPanel: %s, %s"), listOf("int", "boolean", "int"))
        val configPanel = locate("config", FOOTER, listOf("MicroMsg.ChatFooter", "configPanel: %s, %s, %s, %s, %s"), listOf("int", "boolean", "int"))
        val enterKeyboard = locate("keyboard", FOOTER, listOf("MicroMsg.ChatFooter", "isScrolling!! pass this event!"), emptyList())
        val scrollContent = locate("scroll", scroll.name, listOf("MicroMsg.ChattingScrollLayout", "scrollContentTo: y:%s, targetScroll:%s, alwaysScroll:%s"), listOf("int", "boolean", "int", "int"))
        // Exact no-arg signature excludes tt5.d1.h(int), which uses the same log string.
        val fullScreenHeight = locate("fullscreen", "", listOf("updateFullScreenEdtLayoutHeight:"), emptyList())
        val determineExtent = locate("drag", "", listOf("MicroMsg.EmojiPanelDragIndicator", "determineExtent: parentHeight="), listOf("int", "int", "int"))
        val helperFooter = fullScreenHeight.declaringClass.declaredFields.filter {
            !Modifier.isStatic(it.modifiers) && it.type == footer
        }.singleOrNull()?.apply { isAccessible = true }
            ?: error("Floating footer missing or ambiguous fullscreen owner")
        val footerApp = footer.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == app }
            .singleOrNull()?.apply { isAccessible = true } ?: error("Floating footer missing or ambiguous AppPanel field")
        // 3180 f is the main lazily created smiley. y5 belongs to another mode.
        val footerEmoji = field(footer, "f", emoji)
        val layoutPaint = chatLayout.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == Paint::class.java }
            .singleOrNull()?.apply { isAccessible = true } ?: error("Floating footer missing or ambiguous navigation Paint")
        // Verified 3180 setPortHeighPx writes p0(int) and W(boolean); preserve both on close.
        val portHeight = field(app, "p0", Integer.TYPE)
        val portDirty = field(app, "W", java.lang.Boolean.TYPE)
        // Full 3180 APK classes7.dex contains this wrapper. Its public property accessors
        // both use the obfuscated C:int field, also used by the native navigation renderer.
        val wrapper = try { type("com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout") } catch (_: ClassNotFoundException) { null }
        val wrapperColorGetter = wrapper?.let { named(it, "getNavigationBarBackgroundColor", Integer.TYPE) }
        val wrapperColorSetter = wrapper?.let { named(it, "setNavigationBarBackgroundColor", Void.TYPE, Integer.TYPE) }
        val wrapperColorField = wrapper?.let { field(it, "C", Integer.TYPE) }

        private fun named(owner: Class<*>, name: String, returns: Class<*>, vararg args: Class<*>): Method {
            val method = owner.getDeclaredMethod(name, *args)
            check(method.returnType == returns && !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers)) {
                "Floating footer invalid native method: $name"
            }
            return method.apply { isAccessible = true }
        }
        private fun field(owner: Class<*>, name: String, type: Class<*>): Field = owner.getDeclaredField(name).apply {
            check(this.type == type && !Modifier.isStatic(modifiers)) { "Floating footer invalid native field: $name" }
            isAccessible = true
        }
        private fun locate(id: String, owner: String, anchors: List<String>, args: List<String>): Method {
            val query = DexQuery("floating_footer.$id", 1, anchors, owner, "void", args, 0)
            val method = dex.locate(query, verifiedFastPaths[id])
            check(method.returnType == Void.TYPE && !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
                (owner.isEmpty() || method.declaringClass.name == owner) && method.parameterTypes.map { it.name } == args) {
                "Floating footer invalid DEX target: $id"
            }
            return method.apply { isAccessible = true }
        }
    }
}
