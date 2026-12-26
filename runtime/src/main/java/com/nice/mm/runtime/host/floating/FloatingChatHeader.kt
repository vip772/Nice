package com.nice.mm.runtime.host.floating

import android.animation.StateListAnimator
import android.annotation.SuppressLint
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.ColorDrawable
import android.graphics.drawable.Drawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.AttributeSet
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.ViewOutlineProvider
import android.view.ViewStub
import android.view.ViewTreeObserver
import android.view.Window
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.RelativeLayout
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.FloatingChatHeaderSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.monet.MonetUiTheme
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.util.ArrayList
import java.util.WeakHashMap
import kotlin.math.roundToInt

@Suppress("DEPRECATION")
internal class FloatingChatHeader(
    private val context: FeatureContext,
    private val application: Application,
    private val targets: FloatingHeaderTargets,
) : DeferredCleanup, FloatingGroupStatisticsBridge.HeaderPeer {
    private var statisticsGeometry: FloatingGroupStatisticsBridge.HeaderLease? = null
    private val mutations = FloatingMutationLedger(context, 512)
    private val visuals = FloatingChatCardVisuals(mutations)
    private val fillOwner = Any()
    private val main = Handler(Looper.getMainLooper())
    private var cleanupQueued = false
    private val ANNOUNCEMENT_CARD_ID = targets.contract.announcementCard
    private val ANNOUNCEMENT_ICON_ID = targets.contract.announcementIcon
    private val ANNOUNCEMENT_TEXT_ID = targets.contract.announcementText
    private val ANNOUNCEMENT_ARROW_ID = targets.contract.announcementArrow
    private val TIPS_CARD_BODY_ID = targets.contract.tipsBody
    private val BACK_UNREAD_COUNT_ID = targets.contract.backUnread
    private var reported = false
    private var installed = false
    @Volatile private var closed = false
    @Volatile private var cleanupFinished = false


    companion object {
        private const val TAG = "FloatingChatHeader"

        private const val DEFAULT_CORNER_RADIUS = 24
        private const val DEFAULT_SIDE_MARGIN = 12
        private const val DEFAULT_TOP_GAP = 4
        private const val DEFAULT_EXTRA_GAP = 8
        private const val DEFAULT_ELEVATION = 4
        private const val DEFAULT_COMPONENT_GAP = 8

        private const val MIN_CORNER_RADIUS = 0
        private const val MAX_CORNER_RADIUS = 32
        private const val MIN_SIDE_MARGIN = 0
        private const val MAX_SIDE_MARGIN = 32
        private const val MIN_TOP_GAP = 0
        private const val MAX_TOP_GAP = 24
        private const val MIN_EXTRA_GAP = 0
        private const val MAX_EXTRA_GAP = 24
        private const val MIN_ELEVATION = 0
        private const val MAX_ELEVATION = 16
        private const val MIN_COMPONENT_GAP = 0
        private const val MAX_COMPONENT_GAP = 24

        private const val RECONCILE_LAYOUT = 1
        private const val RECONCILE_TIPS = 1 shl 1
        private const val RECONCILE_QUICK_SELECT = 1 shl 2

        private const val ACTION_BAR_CONTAINER_CLASS = "androidx.appcompat.widget.ActionBarContainer"
        private const val CHATTING_UI_ACTIVITY_CLASS = "com.tencent.mm.ui.chatting.ChattingUI"
        private const val CONV_BOX_ACTIVITY_CLASS = "com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI"
        private const val BASE_CONVERSATION_ACTIVITY_CLASS = "com.tencent.mm.ui.conversation.BaseConversationUI"
        private const val CHATTING_SCROLL_LAYOUT_CLASS = "com.tencent.mm.pluginsdk.ui.chat.ChattingScrollLayout"
        private const val CHATTING_CONTENT_CLASS = "com.tencent.mm.pluginsdk.ui.chat.ChattingContent"
        private const val TOOLBAR_CLASS = "androidx.appcompat.widget.Toolbar"
        private const val ACTION_MENU_VIEW_CLASS = "com.tencent.mm.ui.widget.WXActionMenuView"
        private const val ME_HOLDER_VIEW_CLASS = "com.tencent.mm.magicbrush.plugin.emoji.ui.MEHolderView"
        private const val TALK_ROOM_POPUP_NAV_CLASS = "com.tencent.mm.ui.base.TalkRoomPopupNav"
        private const val TIPS_BAR_GROUP_CLASS = "com.tencent.mm.ui.tipsbar.ChatTipsBarGroup"
        private const val MAX_DYNAMIC_ADAPTER_TARGETS = 32
    }

    private var cornerRadiusDp: Int = context.setting(S.CORNER_RADIUS)
    private var sideMarginDp: Int = context.setting(S.SIDE_MARGIN)
    private var topGapDp: Int = context.setting(S.TOP_GAP)
    private var extraGapDp: Int = context.setting(S.CARD_GAP)
    private var elevationDp: Int = context.setting(S.ELEVATION)
    private var componentGapDp: Int = context.setting(S.COMPONENT_GAP)
    private var headerLayoutStyleName: String = context.setting(S.LAYOUT_STYLE)

    private var headerLayoutStyle: HeaderLayoutStyle
        get() = runCatching { HeaderLayoutStyle.valueOf(headerLayoutStyleName) }
            .getOrDefault(HeaderLayoutStyle.INTEGRATED)
        set(value) {
            headerLayoutStyleName = value.name
        }

    private enum class HeaderLayoutStyle {
        INTEGRATED,
        SEPARATED,
    }

    /** 每个窗口是否已由本特性启用状态栏 edge-to-edge。 */
    private val edgeToEdgeApplied = FloatingHeaderWeakState<Window, Boolean>(limit = 32)

    /** 每个会话页布局当前生效的状态栏偏移。 */
    private val statusBarOffsets = FloatingHeaderWeakState<View, Int>()

    /** 每个会话页布局的状态栏偏移刷新监听。 */
    private val statusBarPreDraws = FloatingHeaderWeakState<View, ViewTreeObserver.OnPreDrawListener>(weakValues = true, limit = 32)


    /** 每个会话页布局 (View) 对应的标题栏容器。 */
    private val headerViews = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 标题栏重挂前在根布局里的原始顶部偏移 (含状态栏 inset), 重挂后当 topMargin 的基准。 */
    private val headerTopOffsets = FloatingHeaderWeakState<View, Int>()

    /** 每个会话页布局对应的消息列表 RecyclerView, 避免每次高度刷新都做整树 DFS。 */
    private val chatListRecyclers = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 动画帧直接验证消息列表归属, 普通 reconciliation 负责维护。 */
    private val chatListRecyclerLayouts = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 消息列表相对 View 的顶部偏移, 避免动画帧沿父链计算。 */
    private val chatListTopOffsets = FloatingHeaderWeakState<View, Int>()

    /** 每个会话页布局对应的聊天内容区 (ChattingContent), 多选快捷按钮的宿主。 */
    private val chatContents = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 每个会话页布局对应的顶部"选择到这里"按钮, inflate 后缓存, 失效则重找。 */
    private val quickSelectUpViews = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 每个会话页布局对应的"N条新消息"角标, 缓存后每次使用前重新验证特征。 */
    private val newMsgChipViews = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 每个会话页布局对应的内容区宿主 (包含 ChattingScrollLayout 的那个直接子 View)。 */
    private val contentHosts = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 内容宿主里的悬浮覆盖卡当前最下沿 (View 坐标系), 列表 padding 用它对齐。 */
    private val overlayCardBottoms = FloatingHeaderWeakState<View, Int>()

    /** 每个会话页布局对应的 ChatTipsBarGroup, 构造时登记, 不依赖它在树里的具体位置。 */
    private val tipsBarGroups = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** ChatTipsBarGroup 到所属布局的直接映射, 动画回调只读这份缓存。 */
    private val tipsBarGroupLayouts = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 半屏路径下使用窗口级 ActionBarContainer 时, 已把它所在 ActionBarOverlayLayout 切成 overlay。 */
    private val windowBarOverlays = FloatingHeaderWeakState<View, Boolean>()

    /** 标题栏来自窗口级 ActionBarContainer 的布局, 边距按 overlay 坐标算, 不再叠加 layout.paddingTop。 */
    private val windowBarHeaders = FloatingHeaderWeakState<View, Boolean>()

    /** 已报过"组内找不到 dim"的 ChatTipsBarGroup。 */
    private val dimWarned = FloatingHeaderWeakState<View, Boolean>()

    /** 每个 ChatTipsBarGroup 对应的 dim 子 View 列表 (递归找到后缓存, 避免每帧扫整树)。 */
    private val tipsBarDims = FloatingHeaderWeakState<View, List<WeakReference<View>>>()

    /** 每个 ChatTipsBarGroup 内容列表 (MaxHeightWxRecyclerView), 过渡动画期间用它算高度。 */
    private val tipsBarRecyclers = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 每个 ChatTipsBarGroup 上次生效的样式 (圆角/阴影值), 变化才重建 outline。 */
    private val tipsBarStyles = FloatingHeaderWeakState<View, HeaderStyle>()

    /** 置顶消息挂件的卡片体 (s3.xml 的 hyi, RelativeLayout), 重排用。 */
    private val tipsBarCardBodies = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 已报过"找不到置顶消息卡片体"的组, 避免每帧刷日志。 */
    private val tipsBarBodyWarned = FloatingHeaderWeakState<View, Boolean>()

    /** 置顶消息"多条"样式的重叠圆角矩形 (s3.xml 的 ovt), 找到后永久压掉。 */
    private val tipsBarOverlapRects = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 置顶消息挂件的原生分割线 (s3.xml 的 ovu), 颜色借给每行底部的自定义分割线。 */
    private val tipsBarDividers = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 置顶消息挂件的折叠 handle (s3.xml 的 b1n), 只读可见性判断展开态。 */
    private val tipsBarHandles = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 每个提示条组取到的分割线颜色 (原生 ovu 的 ColorDrawable)。 */
    private val tipsBarDividerColors = FloatingHeaderWeakState<View, Int>()

    /** 已装过 adapter 数量 Hook 的提示条列表。 */
    private val tipsBarRowHooks = FloatingHeaderWeakState<View, Boolean>()

    /** 每个提示条组折叠态首行右侧的“其余 +N 条”角标。 */
    private val tipsBarBadges = FloatingHeaderWeakState<View, TextView>(weakValues = true)

    /** 每个提示条组的角标当前挂在哪个首行 overlay。 */
    private val tipsBarBadgeRows = FloatingHeaderWeakState<View, ViewGroup>(weakValues = true)

    /** 每个提示条组当前为角标让位的主要文本。 */
    private val tipsBarBadgeTexts = FloatingHeaderWeakState<View, TextView>(weakValues = true)

    /** 主要文本为角标让位前的原始相对 padding。 */
    private val tipsBarBadgeTextPaddings = FloatingHeaderWeakState<View, IntArray>()

    /** 每个注入行装饰所属的提示条 RecyclerView, 用于精确回收旧列表。 */
    private val tipsBarRowRecyclers = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 每个置顶消息行内横向布局被本特性调整前的原始上下边距。 */
    private val tipsBarRowOriginalLineMargins = FloatingHeaderWeakState<View, IntArray>()

    /** 每个提示条行底部的横向分割线，通过 overlay 绘制以兼容不同根布局。 */
    private val tipsBarRowDividers = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 每个提示条组的折叠动画占位层 (s3.xml 的 ovv)。 */
    private val tipsBarPlaceholders = FloatingHeaderWeakState<View, View>(weakValues = true)

    /** 已摘掉微信 item offset 装饰的置顶消息列表。 */
    private val tipsBarOffsetsRemoved = FloatingHeaderWeakState<View, Boolean>()

    /** adapter 类 → 指向 ChatTipsBarGroup 的字段, getItemCount hook 里反查组用。 */
    private val tipsBarAdapterGroupFields = HashMap<Class<*>, Field>()

    /** 已 hook 过 getItemCount 的 adapter 类, 避免重复 hook。 */
    private val tipsBarAdapterHooked = HashSet<Class<*>>()

    /** 动画监听器类 → 唯一的 ChatTipsBarGroup 字段, 每类只解析一次。 */
    private val animationGroupFields = HashMap<Class<*>, Field>()

    /** 完整叠放计算中使用的提示条有效高度, 动画帧只按差量更新。 */
    private val tipsBarEffectiveHeights = FloatingHeaderWeakState<View, Int>()

    /** 折叠时 hyi (内容卡) 上次套用的裁剪轮廓高度。 */
    private val tipsBarBodyOutlineHeights = FloatingHeaderWeakState<View, Int>()

    /** 每个提示条组上次套用的卡片轮廓高度。 */
    private val tipsBarCardOutlineHeights = FloatingHeaderWeakState<View, Int>()

    /** 主线程轮廓读取复用的 scratch, 动画帧不分配临时 Outline/Rect。 */
    private val outlineScratch = Outline()
    private val outlineRectScratch = Rect()

    /** 折叠稳态的卡片高, 展开动画的起点/折叠动画的终点。 */
    private val tipsBarFoldHeights = FloatingHeaderWeakState<View, Int>()

    /** 提示条组的动画轮廓: 高度跟随展开/折叠进度, 阴影和行裁剪共用。 */
    private inner class TipsBarCardOutline : ViewOutlineProvider() {
        var height: Int = 0
        var exteriorShadow = false
        var announcementRow: WeakReference<View>? = null

        override fun getOutline(view: View, outline: Outline) {
            val r = view.resources.displayMetrics.density * cornerRadiusDp
            outline.setRoundRect(0, 0, view.width, height.coerceAtLeast(1), r)
            outline.alpha = if (exteriorShadow) 0f else 1f
        }
    }

    /** hyi 的裁剪轮廓: 折叠时由我们驱动, 把行从底部逐行裁掉。 */
    private class TipsBarBodyOutline : ViewOutlineProvider() {
        var height: Int = 0

        override fun getOutline(view: View, outline: Outline) {
            outline.setRoundRect(0, 0, view.width, height.coerceAtLeast(1), 0f)
        }
    }

    /** 消息列表 RecyclerView 由微信自己设的原始 top padding。 */
    private val chatListBasePaddings = FloatingHeaderWeakState<View, Int>()
    private val chatListAppliedPaddings = FloatingHeaderWeakState<View, Int>()

    private class TrackedViewListeners(
        val attachListener: View.OnAttachStateChangeListener,
        val layoutListener: View.OnLayoutChangeListener,
        val backgroundObserver: Runnable,
        var backgroundLease: AutoCloseable? = null,
    )

    private class LayoutTracker(val layout: View) {
        var active = true
        var pendingFlags = 0
        var observer: ViewTreeObserver? = null
        var oneShotPreDraw: ViewTreeObserver.OnPreDrawListener? = null
        var reparentRunnable: Runnable? = null
        val observedViews = FloatingHeaderWeakState<View, TrackedViewListeners>()
    }

    private val layoutTrackers = FloatingHeaderWeakState<View, LayoutTracker>(weakValues = true, limit = 32)
    private class ReparentChange(header: View, parent: ViewGroup, root: ViewGroup) {
        val header = WeakReference(header)
        val parent = WeakReference(parent)
        val root = WeakReference(root)
        val index = parent.indexOfChild(header)
        val original = header.layoutParams
        var applied: ViewGroup.LayoutParams? = null
        var removed = false
        var added = false
    }
    private val reparents = ArrayList<ReparentChange>(32)
    private class FieldChange(view: View, val field: Field, var original: Any?, var applied: Any?, val setter: Method?) {
        val view = WeakReference(view)
    }
    private val fields = ArrayList<FieldChange>(96)
    private class DecorationChange(recycler: View, val field: Field, val removed: List<Any>) {
        val recycler = WeakReference(recycler)
        lateinit var anchor: View.OnAttachStateChangeListener
    }
    private val decorations = FloatingHeaderWeakState<View, DecorationChange>(weakValues = true, limit = 32)
    private val convBoxPreDraws = FloatingHeaderWeakState<View, ViewTreeObserver.OnPreDrawListener>(weakValues = true, limit = 32)
    private val convBoxObservers = FloatingHeaderWeakState<View, WeakReference<ViewTreeObserver>>(limit = 32)
    private val statusBarObservers = FloatingHeaderWeakState<View, WeakReference<ViewTreeObserver>>(limit = 32)
    private val statusBarWrappers = FloatingHeaderWeakState<View, View>(weakValues = true, limit = 32)
    private val standaloneBodies = FloatingHeaderWeakState<View, View>(weakValues = true, limit = 32)
    private val layoutWindows = FloatingHeaderWeakState<View, Window>(weakValues = true, limit = 32)
    private class StatusColorChange(view: View, background: Int, foreground: Int, overlay: Boolean) {
        val view = WeakReference(view)
        var originalBackground = background
        var appliedBackground = background
        var originalForeground = foreground
        var appliedForeground = foreground
        var originalOverlay = overlay
        var appliedOverlay = overlay
    }
    private val statusColors = ArrayList<StatusColorChange>(32)
    private val layoutAttachListeners = FloatingHeaderWeakState<View, View.OnAttachStateChangeListener>(weakValues = true, limit = 32)
    private val tipsGroupAttachListeners = FloatingHeaderWeakState<View, View.OnAttachStateChangeListener>(weakValues = true, limit = 32)

    /** 根布局不是 RelativeLayout 而放弃重挂的布局, 不再每帧重试。 */
    private val reparentBlocked = FloatingHeaderWeakState<View, Boolean>()

    /** 已报过"找不到标题栏/消息列表"的布局, 避免每帧刷日志。 */
    private val lookupWarned = FloatingHeaderWeakState<View, Boolean>()

    /** 上次实际套用的样式, 配置变化后下一帧自动重刷。 */
    private val headerStyles = FloatingHeaderWeakState<View, HeaderStyle>()
    private val cardOutlines = FloatingHeaderWeakState<View, ViewOutlineProvider>(weakValues = true)

    /** 每个会话布局当前使用的分体式装饰层。 */
    private val separatedHeaderStates = FloatingHeaderWeakState<View, SeparatedHeaderState>(weakValues = true, limit = 32)

    /** 已报过“找不到标题栏三段结构”的会话布局。 */
    private val separatedHeaderWarned = FloatingHeaderWeakState<View, Boolean>()

    private data class HeaderStyle(val cornerRadiusDp: Int, val elevationDp: Int, val exteriorShadow: Boolean = false)

    /** Header and transparent announcement visuals share 32 slots, including retirement debt. */
    private class HeaderVisualSlot(layout: View, header: View, val shadow: FloatingFooterShadow?, val notice: Boolean) {
        val layout = WeakReference(layout)
        val header = WeakReference(header)
        var host = WeakReference<ViewGroup>(null)
        var split = WeakReference<SeparatedHeaderState>(null)
        var retiringSplit: SeparatedHeaderState? = null
        var layer = WeakReference<View>(null)
        var retiring = false
    }
    private val headerVisualSlots = ArrayList<HeaderVisualSlot>(32)

    private fun retireHeaderVisual(slot: HeaderVisualSlot, restoreVisuals: Boolean = true) {
        slot.retiring = true
        val shadow = slot.shadow
        if (shadow != null) {
            try { shadow.hide() } finally { shadow.close() }
            check(shadow.cleanupComplete()) { "Floating header shadow retirement incomplete" }
        } else {
            val state = slot.retiringSplit ?: slot.split.get()
            slot.layer.get()?.visibility = View.INVISIBLE
            if (state != null) disposeSeparatedHeader(state, restoreVisuals)
            val layer = slot.layer.get()
            val parent = layer?.parent
            if (parent != null) {
                val container = parent as? ViewGroup
                    ?: error("Floating header decoration has a non-container parent")
                container.removeView(layer)
            }
            check(layer?.parent == null) { "Floating header decoration removal incomplete" }
        }
        if (slot.notice && restoreVisuals && activeOnMain()) slot.header.get()?.let { card ->
            val provider = card.outlineProvider
            if (provider is TipsBarCardOutline) {
                provider.exteriorShadow = false
                tipsBarStyles.remove(card)
                card.invalidateOutline()
            } else if (provider === cardOutlines[card]) applyCardOutline(card, false)
        }
        headerVisualSlots.remove(slot)
    }

    private fun retireHeaderVisual(layout: View, includeNotices: Boolean = false) {
        headerVisualSlots.filter { it.layout.get() === layout && (includeNotices || !it.notice) }
            .forEach { retireHeaderVisual(it) }
    }

    private fun reserveHeaderVisual(layout: View, header: View, host: ViewGroup?, integrated: Boolean,
                                    notice: Boolean = false): HeaderVisualSlot {
        headerVisualSlots.toList().forEach { slot ->
            if (slot.retiring || slot.layout.get() == null || slot.header.get() == null ||
                slot.layout.get()?.isAttachedToWindow == false || slot.header.get()?.isAttachedToWindow == false) {
                retireHeaderVisual(slot)
            }
        }
        headerVisualSlots.firstOrNull { it.notice == notice &&
            (if (notice) it.header.get() === header else it.layout.get() === layout) }?.let { slot ->
            if (slot.header.get() === header && slot.layout.get() === layout && (slot.shadow != null) == integrated &&
                (!integrated || slot.host.get() === host)) return slot
            retireHeaderVisual(slot)
        }
        check(headerVisualSlots.size < 32) { "Floating header visual capacity exceeded" }
        return HeaderVisualSlot(layout, header, if (integrated) FloatingFooterShadow() else null, notice).also {
            it.host = WeakReference(host)
            headerVisualSlots.add(it) // Account before any native overlay/add can partially apply.
        }
    }

    private data class HeaderVisualState(
        val view: View,
        val background: Drawable?,
        val outlineProvider: ViewOutlineProvider?,
        val clipToOutline: Boolean,
        val elevation: Float,
        val translationZ: Float,
        val stateListAnimator: StateListAnimator?,
        var appliedBackground: Drawable? = null,
    )

    private data class HeaderClipState(
        val view: ViewGroup,
        val clipChildren: Boolean,
        val clipToPadding: Boolean,
    )

    private class SeparatedHeaderState(
        val layout: View,
        val header: View,
        val toolbar: ViewGroup,
        val root: RelativeLayout,
        val left: View,
        val title: View,
        val right: View,
        var menuHost: ViewGroup?,
        val decorationLayer: FrameLayout,
        val decoration: SeparatedHeaderDecorationView,
        val surfaceColor: Int,
        val visualStates: List<HeaderVisualState>,
        val clipStates: List<HeaderClipState>,
        val unreadCount: TextView?,
        val unreadCountAlpha: Float,
    ) {
        val layoutListeners = HashMap<View, View.OnLayoutChangeListener>()
        val attachedPartViews = HashSet<View>()
        lateinit var attachListener: View.OnAttachStateChangeListener
        lateinit var menuAttachListener: View.OnAttachStateChangeListener
        lateinit var partAttachListener: View.OnAttachStateChangeListener
        var menuRetryObserver: ViewTreeObserver? = null
        var menuRetryListener: ViewTreeObserver.OnGlobalLayoutListener? = null
        var updatePosted = false
        var updateRunnable: Runnable? = null
    }

    private class SeparatedHeaderDecorationView(context: Context) : View(context) {
        private val leftRect = RectF()
        private val titleRect = RectF()
        private val rightRect = RectF()
        // Same exterior-only eight-layer soft edge as the accepted input card.
        // All workspace is retained by this existing decoration; draw allocates nothing.
        private val cardRects = arrayOf(leftRect, titleRect, rightRect)
        private val cardShapes = Array(3) { Path() }
        private val shadowLayers = Array(24) { RectF() }
        private val shadowRadii = FloatArray(24)
        private val shadowPaints = Array(8) { index ->
            Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.BLACK; alpha = index + 2 }
        }
        private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
        private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
        }
        private var titleRadius = 0f
        private var buttonRadius = 0f
        private var surfaceColor = Color.TRANSPARENT
        private var shadowRadius = 0f
        private var shadowOffsetY = 0f
        private var strokeWidth = 0f
        private var strokeColor = Color.TRANSPARENT

        init {
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            isFocusable = false
        }

        fun shadowPadding(elevationPx: Float): Int {
            val radius = elevationPx * 1.5f
            val offset = elevationPx * 0.5f
            return (radius + offset + 2f).roundToInt().coerceAtLeast(1)
        }

        fun update(
            left: RectF,
            title: RectF,
            right: RectF,
            offset: Float,
            titleRadius: Float,
            elevationPx: Float,
            surfaceColor: Int,
            darkMode: Boolean,
            density: Float,
        ) {
            val leftLeft = left.left + offset
            val leftTop = left.top + offset
            val leftRight = left.right + offset
            val leftBottom = left.bottom + offset
            val titleLeft = title.left + offset
            val titleTop = title.top + offset
            val titleRight = title.right + offset
            val titleBottom = title.bottom + offset
            val rightLeft = right.left + offset
            val rightTop = right.top + offset
            val rightRight = right.right + offset
            val rightBottom = right.bottom + offset
            val nextShadowRadius = elevationPx
            val nextShadowOffsetY = elevationPx * 0.35f
            val nextStrokeWidth = if (darkMode) density.coerceAtLeast(1f) else 0f
            if (leftRect.left == leftLeft && leftRect.top == leftTop &&
                leftRect.right == leftRight && leftRect.bottom == leftBottom &&
                titleRect.left == titleLeft && titleRect.top == titleTop &&
                titleRect.right == titleRight && titleRect.bottom == titleBottom &&
                rightRect.left == rightLeft && rightRect.top == rightTop &&
                rightRect.right == rightRight && rightRect.bottom == rightBottom &&
                this.titleRadius == titleRadius && this.surfaceColor == surfaceColor &&
                shadowRadius == nextShadowRadius && shadowOffsetY == nextShadowOffsetY &&
                strokeWidth == nextStrokeWidth
            ) {
                return
            }
            leftRect.set(left)
            titleRect.set(title)
            rightRect.set(right)
            leftRect.offset(offset, offset)
            titleRect.offset(offset, offset)
            rightRect.offset(offset, offset)
            this.titleRadius = titleRadius
            buttonRadius = left.height() / 2f
            this.surfaceColor = surfaceColor
            shadowRadius = nextShadowRadius
            shadowOffsetY = nextShadowOffsetY
            strokeWidth = nextStrokeWidth
            strokeColor = 0x24FFFFFF
            for (card in cardRects.indices) {
                val rect = cardRects[card]
                val requested = if (card == 1) titleRadius else buttonRadius
                val radius = minOf(requested, minOf(rect.width(), rect.height()) * 0.5f).coerceAtLeast(0f)
                cardShapes[card].rewind()
                if (!rect.isEmpty) cardShapes[card].addRoundRect(rect, radius, radius, Path.Direction.CW)
                for (layer in shadowPaints.indices) {
                    val index = card * shadowPaints.size + layer
                    val spread = elevationPx * (shadowPaints.size - layer).toFloat() / shadowPaints.size
                    shadowLayers[index].set(rect.left - spread, rect.top - spread + shadowOffsetY,
                        rect.right + spread, rect.bottom + spread + shadowOffsetY)
                    shadowRadii[index] = radius + spread
                }
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            if (shadowRadius > 0f) {
                val saved = canvas.save()
                try {
                    var visible = true
                    for (card in cardRects.indices) if (!cardRects[card].isEmpty) {
                        if (!canvas.clipOutPath(cardShapes[card])) { visible = false; break }
                    }
                    if (visible) for (card in cardRects.indices) if (!cardRects[card].isEmpty) {
                        for (layer in shadowPaints.indices) {
                            val index = card * shadowPaints.size + layer
                            val radius = shadowRadii[index]
                            canvas.drawRoundRect(shadowLayers[index], radius, radius, shadowPaints[layer])
                        }
                    }
                } finally {
                    canvas.restoreToCount(saved)
                }
            }
            fillPaint.color = surfaceColor
            drawCards(canvas, fillPaint)
            if (strokeWidth > 0f) {
                strokePaint.strokeWidth = strokeWidth
                strokePaint.color = strokeColor
                drawCards(canvas, strokePaint)
            }
        }

        private fun drawCards(canvas: Canvas, paint: Paint) {
            if (!leftRect.isEmpty) canvas.drawRoundRect(leftRect, buttonRadius, buttonRadius, paint)
            if (!titleRect.isEmpty) canvas.drawRoundRect(titleRect, titleRadius, titleRadius, paint)
            if (!rightRect.isEmpty) {
                val radius = rightRect.height() / 2f
                canvas.drawRoundRect(rightRect, radius, radius, paint)
            }
        }
    }

    /** Installs one generation; all reflective discovery has already run on the worker. */
    fun install() {
        HostEnvironment.requireWorker()
        check(!installed && !closed) { "Floating header generation already installed or closed" }
        installed = true
        statisticsGeometry = FloatingGroupStatisticsBridge.registerHeader(this)
        cacheAnimationGroupFields()
        after(targets.tipsExpandAnimationUpdate) { call ->
            (call.receiver() as? Any)?.let(::animationGroup)?.let(::onTipsAnimationFrame)
        }
        after(targets.tipsFoldAnimationUpdate) { call ->
            (call.receiver() as? Any)?.let(::animationGroup)?.let(::onTipsAnimationFrame)
        }
        after(targets.chattingLayoutConstructor) { call ->
            ((call.receiver() as? View) ?: (call.result() as? View))?.let(::ensureLayoutAttachListener)
        }
        after(targets.footerAttached) { call ->
            (call.receiver() as? View)?.findAncestorChatLayout()?.let { layout ->
                ensureLayoutAttachListener(layout)
                trackLayout(layout)
            }
        }
        after(targets.chattingLayoutOnLayout) { call ->
            (call.receiver() as? View)?.takeIf { targets.chattingLayoutClass.isInstance(it) }?.let { layout ->
                ensureLayoutAttachListener(layout)
                trackLayout(layout)
                scheduleReconcile(layout, RECONCILE_LAYOUT)
            }
        }
        after(targets.chattingLayoutFitInsets) { call ->
            (call.receiver() as? View)?.takeIf { targets.chattingLayoutClass.isInstance(it) }
                ?.let(::zeroChatLayoutTopPadding)
        }
        after(targets.convBoxOnCreate) { call ->
            (call.receiver() as? Activity)?.let { activity ->
                post(activity.window.decorView) { applyConvBoxEdgeToEdge(activity) }
            }
        }
        after(targets.baseConversationResume) { call ->
            (call.receiver() as? Activity)?.takeIf { it.javaClass.name == CONV_BOX_ACTIVITY_CLASS }?.let { activity ->
                post(activity.window.decorView) { applyConvBoxEdgeToEdge(activity) }
            }
        }
        context.modify(targets.tipsSetPaddingTop) { call ->
            val group = call.receiver() as? View
            val layout = if (activeOnMain() && group != null) ownerLayoutForTipsGroup(group) else null
            if (layout != null && layoutTrackers[layout]?.active == true) {
                safely { scheduleReconcile(layout, RECONCILE_TIPS) }
                null
            } else call.proceed()
        }
        after(targets.tipsGroupConstructor) { call ->
            ((call.receiver() as? View) ?: (call.result() as? View))?.let(::ensureTipsGroupAttachListener)
        }
        context.modify(targets.tipsAdapterCount) { call ->
            val group = if (activeOnMain()) targets.tipsAdapterGroup.get(call.receiver()) as? View else null
            val layout = group?.let { tipsBarGroupLayouts[it] }
            val placeholder = group?.let { tipsBarPlaceholders[it] }
            if (group != null && layout != null && layoutTrackers[layout]?.active == true &&
                tipsBarGroups[layout] === group && group.isAttachedToWindow && (placeholder?.height ?: 0) > 0) {
                val count = tipsCount(group)
                if (count > 1) count else call.proceed()
            } else call.proceed()
        }
    }

    override fun active(): Boolean = !closed && context.isActive

    override fun request(layout: View) {
        if (!activeOnMain()) return
        ensureLayoutAttachListener(layout)
        trackLayout(layout)
        scheduleReconcile(layout, RECONCILE_LAYOUT)
    }

    private val statisticsCardPosition = IntArray(2)
    private val statisticsHeaderPosition = IntArray(2)

    override fun visibleBottomPx(layout: View, header: View): Int? {
        if (!activeOnMain()) return null
        val root = separatedHeaderStates[layout]?.takeIf { it.header === header }?.root ?: return null
        if (!root.isAttachedToWindow || root.height <= 0) return null
        var current: View? = root
        repeat(48) {
            val view = current ?: return null
            if (view === header) {
                root.getLocationInWindow(statisticsCardPosition)
                header.getLocationInWindow(statisticsHeaderPosition)
                return statisticsCardPosition[1] - statisticsHeaderPosition[1] + root.height
            }
            current = view.parent as? View
        }
        return null
    }

    private fun activeOnMain(): Boolean = active() && Looper.myLooper() == Looper.getMainLooper()

    private inline fun safely(action: () -> Unit) {
        try { action() } catch (failure: Throwable) {
            if (!reported) { reported = true; context.report(failure) }
        }
    }

    private fun after(target: java.lang.reflect.Executable, action: (FeatureInvocation) -> Unit) {
        context.modify(target) { call ->
            val result = call.proceed()
            if (activeOnMain()) safely { action(call) }
            result
        }
    }

    private fun post(view: View, action: () -> Unit) {
        val weak = WeakReference(view)
        main.post { if (activeOnMain() && weak.get()?.isAttachedToWindow == true) safely(action) }
    }

    private fun cacheAnimationGroupFields() {
        animationGroupFields.putAll(targets.animationGroupFields)
    }

    private fun animationGroup(listener: Any): View? {
        return animationGroupFields[listener.javaClass]?.get(listener) as? View
    }

    private fun ensureLayoutAttachListener(layout: View) {
        if (!activeOnMain()) return
        if (layoutAttachListeners[layout] != null) return
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                if (activeOnMain()) safely { trackLayout(v) }
            }

            override fun onViewDetachedFromWindow(v: View) {
                safely { disposeTracker(v) }
            }
        }
        layoutAttachListeners[layout] = listener
        layout.addOnAttachStateChangeListener(listener)
        if (layout.isAttachedToWindow) trackLayout(layout)
    }

    private fun ensureTipsGroupAttachListener(group: View) {
        if (!activeOnMain()) return
        if (tipsGroupAttachListeners[group] != null) return
        val listener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                val layout = v.findAncestorChatLayout() ?: return
                trackLayout(layout)
                registerTipsGroupOwnership(layout, v)
                scheduleReconcile(layout, RECONCILE_LAYOUT)
            }

            override fun onViewDetachedFromWindow(v: View) {
                val layout = ownerLayoutForTipsGroup(v) ?: return
                val tracker = layoutTrackers[layout]
                val recycler = tipsBarRecyclers[v]
                if (tipsBarGroups[layout] === v) tipsBarGroups.remove(layout)
                if (tracker != null) {
                    unobserveTrackedView(tracker, v)
                }
                clearTipsGroupCaches(v, recycler)
                tipsBarGroupLayouts.remove(v)
                scheduleReconcile(layout, RECONCILE_LAYOUT)
            }
        }
        tipsGroupAttachListeners[group] = listener
        group.addOnAttachStateChangeListener(listener)
        if (group.isAttachedToWindow) listener.onViewAttachedToWindow(group)
    }

    private fun ownerLayoutForTipsGroup(group: View): View? {
        return tipsBarGroupLayouts[group]
            ?: tipsBarGroups.entries.firstOrNull { it.value === group }?.key
            ?: group.findAncestorChatLayout()
    }

    private fun trackLayout(layout: View) {
        if (!activeOnMain() || !layout.isAttachedToWindow || !targets.chattingLayoutClass.isInstance(layout)) return
        if (layoutTrackers[layout]?.active == true) return
        val tracker = LayoutTracker(layout)
        layoutTrackers[layout] = tracker
        observeTrackedView(tracker, layout, RECONCILE_LAYOUT)
        applyStatusBarEdgeToEdge(layout)
        trackStatusBarOffset(layout)
        scheduleReconcile(layout, RECONCILE_LAYOUT)
    }

    private fun registerTipsGroupOwnership(layout: View, group: View) {
        if (!activeOnMain()) return
        ensureTipsGroupAttachListener(group)
        val tracker = layoutTrackers[layout] ?: return
        tipsBarGroups[layout]?.takeIf { it !== group }?.let { previous ->
            val recycler = tipsBarRecyclers[previous]
            unobserveTrackedView(tracker, previous)
            clearTipsGroupCaches(previous, recycler)
            tipsBarGroupLayouts.remove(previous)
        }
        tipsBarGroups[layout] = group
        tipsBarGroupLayouts[group] = layout
        observeTrackedView(tracker, group, RECONCILE_TIPS)
        tipsBarRecycler(group)?.let { observeTrackedView(tracker, it, RECONCILE_TIPS, background = true) }
    }

    private fun observeTrackedView(tracker: LayoutTracker, view: View, flags: Int, background: Boolean = false) {
        tracker.observedViews[view]?.let { listeners ->
            if (background && listeners.backgroundLease == null) {
                listeners.backgroundLease = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.observeBackground(view, listeners.backgroundObserver)
            }
            return
        }
        val attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                scheduleReconcile(tracker.layout, flags)
            }

            override fun onViewDetachedFromWindow(v: View) {
                headerVisualSlots.filter { it.layout.get() === tracker.layout &&
                    (it.header.get() === v || it.host.get() === v) }.forEach { retireHeaderVisual(it) }
                unobserveTrackedView(tracker, v)
                if (v === tracker.layout) {
                    disposeTracker(tracker.layout)
                } else {
                    scheduleReconcile(tracker.layout, flags)
                }
            }
        }
        val layoutListener = View.OnLayoutChangeListener { _, left, top, right, bottom,
                                                           oldLeft, oldTop, oldRight, oldBottom ->
            if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) {
                scheduleReconcile(tracker.layout, flags)
            }
        }
        val backgroundObserver = Runnable { safely { scheduleReconcile(tracker.layout, flags) } }
        val listeners = TrackedViewListeners(attachListener, layoutListener, backgroundObserver)
        tracker.observedViews[view] = listeners
        if (background) listeners.backgroundLease = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.observeBackground(view, backgroundObserver)
        view.addOnAttachStateChangeListener(attachListener)
        view.addOnLayoutChangeListener(layoutListener)
    }

    private fun unobserveTrackedView(tracker: LayoutTracker, view: View) {
        val listeners = tracker.observedViews[view] ?: return
        view.removeOnAttachStateChangeListener(listeners.attachListener)
        view.removeOnLayoutChangeListener(listeners.layoutListener)
        listeners.backgroundLease?.close()
        listeners.backgroundLease = null
        tracker.observedViews.remove(view)
    }

    private fun scheduleReconcile(layout: View, flags: Int = RECONCILE_LAYOUT) {
        if (!activeOnMain()) return
        val tracker = layoutTrackers[layout] ?: return
        if (!tracker.active || !layout.isAttachedToWindow) return
        tracker.pendingFlags = tracker.pendingFlags or flags
        if (tracker.oneShotPreDraw != null) return

        val observer = layout.viewTreeObserver
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (observer.isAlive) observer.removeOnPreDrawListener(this)
                if (tracker.oneShotPreDraw === this) {
                    tracker.oneShotPreDraw = null
                    tracker.observer = null
                }
                val pending = tracker.pendingFlags
                tracker.pendingFlags = 0
                if (activeOnMain() && tracker.active && layout.isAttachedToWindow) {
                    safely { runReconciliation(layout, pending) }
                    // This callback runs after measure/layout. Do not submit a native/interim
                    // frame while our queued reparent or new decoration still needs layout.
                    // Returning false asks ViewRootImpl for its normal next traversal; this
                    // one-shot listener is already removed, with no timer or redraw loop.
                    val split = separatedHeaderStates[layout]
                    return tracker.reparentRunnable == null &&
                        split?.decorationLayer?.isLayoutRequested != true &&
                        split?.decoration?.isLayoutRequested != true
                }
                return true
            }
        }
        tracker.observer = observer
        tracker.oneShotPreDraw = listener
        observer.addOnPreDrawListener(listener)
    }

    private fun runReconciliation(layout: View, flags: Int) {
        // Existing layout/Tips events also retire a hidden or replaced announcement.
        headerVisualSlots.filter { slot ->
            if (!slot.notice || slot.layout.get() !== layout) false else {
                val card = slot.header.get()
                slot.retiring || card == null || !card.isAttachedToWindow || !card.isShown ||
                    card.parent !== slot.host.get() || !announcementTransparent(card)
            }
        }.forEach { retireHeaderVisual(it) }
        val covered = if (flags and RECONCILE_LAYOUT != 0) applyIfReady(layout) else 0
        if (flags and RECONCILE_TIPS != 0 && covered and RECONCILE_TIPS == 0) reconcileTips(layout)
        if (flags and RECONCILE_QUICK_SELECT != 0 && covered and RECONCILE_QUICK_SELECT == 0) {
            reconcileQuickSelect(layout)
        }
    }

    private fun applyIfReady(layout: View): Int {
        val header = currentHeader(layout) ?: return 0
        layoutTrackers[layout]?.let { observeTrackedView(it, header, RECONCILE_LAYOUT, background = true) }
        reparentIfNeeded(layout, header)
        applyHeaderStyle(layout, header)
        applyMargins(layout, header)
        if (header is ViewGroup) FloatingGroupStatisticsBridge.apply(layout, header, null)
        applyHeaderZoneCards(layout, header)
        val tipsCovered = applyHeaderZoneOverlays(layout, header)
        suppressTipsBarDimFor(layout)
        applyChatListPadding(layout, header)
        val quickSelectCovered = applyQuickSelectOffset(layout, header)
        applyNewMsgChipOffset(layout, header)
        val covered = (if (quickSelectCovered) RECONCILE_QUICK_SELECT else 0) or
            if (tipsCovered) RECONCILE_TIPS else 0
        val tracker = layoutTrackers[layout] ?: return covered
        tipsBarGroups[layout]?.takeIf { it.isAttachedToWindow }?.let { group ->
            registerTipsGroupOwnership(layout, group)
        }
        trackQuickSelectInputs(tracker, layout)
        return covered
    }

    private fun isCachedHeaderValid(layout: View, header: View): Boolean {
        return header.isAttachedToWindow && header.rootView === layout.rootView
    }

    private fun currentHeader(layout: View): View? {
        headerViews[layout]?.let { header ->
            if (isCachedHeaderValid(layout, header)) return header
            headerViews.remove(layout)
        }
        return findHeader(layout)
    }

    private fun reconcileTips(layout: View) {
        val header = currentHeader(layout) ?: return
        val group = tipsBarGroups[layout]?.takeIf { it.isAttachedToWindow } ?: return
        registerTipsGroupOwnership(layout, group)
        suppressTipsBarDim(group)
        applyTipsBarCardStyle(group)
        applyPinnedTipsBarLayout(group)
        applyHeaderZoneOverlays(layout, header)
        applyChatListPadding(layout, header)
        val tracker = layoutTrackers[layout] ?: return
        tipsBarRecycler(group)?.let { observeTrackedView(tracker, it, RECONCILE_TIPS) }
    }

    private fun reconcileQuickSelect(layout: View) {
        val header = currentHeader(layout) ?: return
        applyQuickSelectOffset(layout, header)
    }

    private fun findHeader(layout: View): View? {
        layout.allViews.firstOrNull { it.javaClass.name == ACTION_BAR_CONTAINER_CLASS }?.let {
            headerViews[layout] = it
            return it
        }
        // 独立 ChattingUI 路径中 ChattingUIFragment(true) 的 isCurrentActivity=true,
        // 所以布局内的 bkr ViewStub 不会 inflate; 无论是通知半屏还是全屏
        // ChattingMainUI, 标题栏都来自窗口级 ActionBarContainer。LauncherUI 中的
        // 聊天 Fragment 仍走上面的布局内标题栏, 避免误选主窗口标题栏。
        if (layout.isInStandaloneChattingUi()) {
            layout.rootView?.allViews?.firstOrNull {
                it.javaClass.name == ACTION_BAR_CONTAINER_CLASS
            }?.let {
                headerViews[layout] = it
                windowBarHeaders[layout] = true
                return it
            }
        }
        if (lookupWarned.put(layout, true) == null) {
        }
        return null
    }

    /**
     * 把标题栏从 View 摘出来, 重挂到会话页根 RelativeLayout (layout ss 的根)。
     * 标题栏因此脱离消息流的测量, 成为铺在整页之上的覆盖物; 微信对它的 findViewById /
     * setLayoutParams(height) 仍照常工作。pre-draw 里改层级不安全, 延迟到 post 里做。
     */
    private fun reparentIfNeeded(layout: View, header: View) {
        if (reparentBlocked[layout] != null) return
        val parent = header.parent as? ViewGroup ?: return
        if (parent !== layout) {
            // Window-level ActionBarContainer cannot be reparented. Register it as a floating card
            // even before insets arrive; API 27–29 expose legacy top insets separately below.
            if (windowBarHeaders[layout] == true) {
                headerTopOffsets[layout] = layout.top + layout.paddingTop
                ensureWindowBarOverlay(header)
            }
            return
        }
        val tracker = layoutTrackers[layout] ?: return
        if (tracker.reparentRunnable != null) return
        val runnable = object : Runnable {
            override fun run() {
                if (!activeOnMain() || !tracker.active) {
                    if (tracker.reparentRunnable === this) tracker.reparentRunnable = null
                    return
                }
                try {
                    safely { performReparent(layout, header) }
                } finally {
                    if (tracker.reparentRunnable === this) tracker.reparentRunnable = null
                }
                scheduleReconcile(layout, RECONCILE_LAYOUT)
            }
        }
        tracker.reparentRunnable = runnable
        if (!layout.post(runnable)) tracker.reparentRunnable = null
    }

    /** 把窗口级标题栏所在的 ActionBarOverlayLayout 切成 overlay, 让消息内容延伸到标题卡背后。 */
    private fun ensureWindowBarOverlay(header: View) {
        if (windowBarOverlays[header] != null) return
        var parent = header.parent
        repeat(48) {
            val current = parent ?: return
            if (targets.setOverlayMode.declaringClass.isInstance(current) && current is View) {
                writeField(current, targets.overlayMode, true, targets.setOverlayMode)
                windowBarOverlays[header] = true
                return
            }
            parent = current.parent
        }
    }

    private fun writeField(view: View, field: Field, target: Any?, setter: Method? = null) {
        fields.removeAll { it.view.get() == null }
        val before = field.get(view)
        var change = fields.firstOrNull { it.view.get() === view && it.field == field }
        if (change == null) {
            check(fields.size < 96) { "Floating header field capacity exceeded" }
            change = FieldChange(view, field, before, before, setter)
            fields.add(change)
        } else if (before != change.applied) change.original = before
        try {
            if (before != target) {
                if (setter != null) setter.invoke(view, target) else field.set(view, target)
            }
        } finally { change.applied = field.get(view) }
        check(change.applied == target) { "Floating header field write failed" }
    }

    private fun performReparent(layout: View, header: View) {
        if (!activeOnMain() || !layout.isAttachedToWindow) return
        val parent = header.parent as? ViewGroup
        if (parent !== layout) return
        val root = layout.parent as? RelativeLayout
        if (root == null) {
            reparentBlocked[layout] = true
            return
        }
        FloatingGroupStatisticsBridge.beforeHeaderChange(layout)
        reparents.removeAll { it.header.get() == null }
        check(reparents.size < 32) { "Floating header reparent capacity exceeded" }
        val change = ReparentChange(header, parent, root)
        val height = header.layoutParams?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT
        val lp = RelativeLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, height).apply {
            addRule(RelativeLayout.ALIGN_PARENT_TOP)
        }
        change.applied = lp
        reparents.add(change) // Account before remove/add, including a partially failed add.
        headerTopOffsets[layout] = layout.top + layout.paddingTop
        mutations.mutate(header) {
            parent.removeView(header)
            change.removed = true
            root.addView(header, lp)
            change.added = true
        }
    }

    private fun restoreReparent(change: ReparentChange) {
        val header = change.header.get() ?: return
        val parent = change.parent.get() ?: return
        val root = change.root.get() ?: return
        FloatingGroupStatisticsBridge.beforeHeaderChange(parent)
        val current = header.parent
        if (current != null && (current !== root || header.layoutParams !== change.applied)) return
        val shouldRestore = FloatingReparentPolicy.shouldRestore(
            parentIsFloatingRoot = current === root,
            parentIsNull = current == null,
            removedFromOriginal = change.removed,
            successfullyAddedToFloatingRoot = change.added,
        )
        if (!shouldRestore) return
        if (current === root) {
            root.removeView(header)
            // A failed add to the original parent must remain an incomplete move on retry.
            change.added = false
        }
        if (header.parent == null) {
            parent.addView(header, change.index.coerceIn(0, parent.childCount), change.original)
        }
    }

    /** 圆角 / 裁剪 / 阴影 / 暗色浮层, 与悬浮输入框同一套绘制属性; 标题栏和标题区挂件共用。 */
    private fun applyCardStyle(view: View, exteriorShadow: Boolean = false, headerSurface: Boolean = false) {
        if (headerSurface) visuals.applyIntegratedHeaderSurface(view, cornerRadiusDp,
            com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(view))
        else visuals.applyIntegratedSurface(view, cornerRadiusDp,
            com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(view))
        applyCardOutline(view, exteriorShadow)
    }

    private fun applyCardOutline(view: View, exteriorShadow: Boolean) {
        val style = HeaderStyle(cornerRadiusDp, elevationDp, exteriorShadow)
        val expectedElevation = elevationDp * view.resources.displayMetrics.density
        var provider = cardOutlines[view]
        if (provider == null || headerStyles[view] != style) {
            val radius = cornerRadiusDp
            provider = object : ViewOutlineProvider() {
                override fun getOutline(view: View, outline: Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height.coerceAtLeast(1),
                        view.resources.displayMetrics.density * radius)
                    if (exteriorShadow) outline.alpha = 0f
                }
            }
            cardOutlines[view] = provider
            headerStyles[view] = style
        }
        if (view.outlineProvider !== provider || !view.clipToOutline || view.elevation != expectedElevation) {
            mutations.mutate(view) {
                view.outlineProvider = provider
                view.clipToOutline = true
                view.elevation = expectedElevation
            }
        }
    }

    private fun applyHeaderStyle(layout: View, header: View) {
        if (headerLayoutStyle == HeaderLayoutStyle.INTEGRATED) {
            removeSeparatedHeader(layout)
            val exterior = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(header)
            val host = header.parent as? ViewGroup
            val slot = if (exterior && host != null) reserveHeaderVisual(layout, header, host, true)
                else { retireHeaderVisual(layout); null }
            applyCardStyle(header, exterior, headerSurface = true)
            if (slot != null && host != null) try {
                val density = header.resources.displayMetrics.density
                slot.shadow!!.update(header, host, cornerRadiusDp * density, elevationDp * density)
            } catch (failure: Throwable) {
                slot.retiring = true
                slot.shadow!!.hide()
                throw failure
            }
            FloatingChromeFill.publish(fillOwner, layout, visuals.displayedFill(header))
        } else {
            headerVisualSlots.firstOrNull { !it.notice && it.layout.get() === layout && it.shadow != null }
                ?.let { retireHeaderVisual(it) }
            applySeparatedHeaderStyle(layout, header)
        }
    }

    private fun applySeparatedHeaderStyle(layout: View, header: View) {
        if (header.parent === layout && windowBarHeaders[layout] != true) {
            removeSeparatedHeader(layout)
            return
        }
        val current = separatedHeaderStates[layout]
        // 微信可保留标题根并替换其中一段；不能继续沿已脱离的旧菜单/标题计算卡片。
        val state = if (current != null &&
            current.header === header &&
            current.root.isAttachedToWindow &&
            current.root.parent === current.toolbar &&
            current.left.parent === current.root &&
            current.title.parent === current.root &&
            current.right.parent === current.root &&
            current.root.rootView === header.rootView
        ) {
            current
        } else {
            if (current != null) disposeSeparatedHeader(current, restoreVisuals = true)
            val slot = reserveHeaderVisual(layout, header, null, false)
            try {
                createSeparatedHeaderState(layout, header, slot)?.also {
                    separatedHeaderStates[layout] = it
                    separatedHeaderWarned.remove(layout)
                } ?: run { retireHeaderVisual(slot); null }
            } catch (failure: Throwable) {
                slot.retiring = true
                slot.layer.get()?.visibility = View.INVISIBLE
                throw failure
            }
        }
        if (state == null) {
            if (separatedHeaderWarned.put(layout, true) == null) {
            }
            applyCardStyle(header)
            FloatingChromeFill.publish(fillOwner, layout, visuals.displayedFill(header))
            return
        }
        neutralizeSeparatedHeader(state)
        refreshSeparatedHeader(state)
    }

    private fun createSeparatedHeaderState(layout: View, header: View, slot: HeaderVisualSlot): SeparatedHeaderState? {
        val toolbar = header.allViews.firstOrNull { it.javaClass.name == TOOLBAR_CLASS } as? ViewGroup
            ?: return null
        val parts = (0 until toolbar.childCount)
            .map(toolbar::getChildAt)
            .filterIsInstance<RelativeLayout>()
            .firstNotNullOfOrNull(::findSeparatedParts)
            ?: return null
        val menuHost = findMenuHost(parts.right)
        val visualStates = listOf(header, toolbar, parts.root).distinct().map { view ->
            mutations.background(view) { } // hand back Monet's background before capturing native state
            HeaderVisualState(
                view = view,
                background = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.logicalBackground(view),
                outlineProvider = view.outlineProvider,
                clipToOutline = view.clipToOutline,
                elevation = view.elevation,
                translationZ = view.translationZ,
                stateListAnimator = view.stateListAnimator,
            )
        }
        // Handoff restores native chrome first. Never save a timing-dependent Monet pixel
        // as the card's baseline; module-owned cards resolve their color from its snapshot.
        layoutTrackers[layout]?.let { tracker ->
            visualStates.forEach { observeTrackedView(tracker, it.view, RECONCILE_LAYOUT, background = true) }
        }
        val surfaceColor = nativeHeaderSurfaceColor(header)
        val clipStates = captureHeaderClipStates(parts.root, header)
        val decorationLayer = FrameLayout(header.context).apply {
            clipChildren = false
            clipToPadding = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            isClickable = false
            isFocusable = false
        }
        slot.layer = WeakReference(decorationLayer)
        val decoration = SeparatedHeaderDecorationView(header.context)
        decorationLayer.addView(
            decoration,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            ),
        )
        val unreadCount = parts.left.allViews.firstOrNull {
            it.id == BACK_UNREAD_COUNT_ID && it is TextView
        } as? TextView
        val state = SeparatedHeaderState(
            layout = layout,
            header = header,
            toolbar = toolbar,
            root = parts.root,
            left = parts.left,
            title = parts.title,
            right = parts.right,
            menuHost = menuHost,
            decorationLayer = decorationLayer,
            decoration = decoration,
            surfaceColor = surfaceColor,
            visualStates = visualStates,
            clipStates = clipStates,
            unreadCount = unreadCount,
            unreadCountAlpha = unreadCount?.alpha ?: 1f,
        )
        state.attachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                postSeparatedHeaderUpdate(state)
            }

            override fun onViewDetachedFromWindow(v: View) {
                if (separatedHeaderStates[layout] === state) {
                    disposeSeparatedHeader(state, restoreVisuals = true)
                    scheduleReconcile(layout, RECONCILE_LAYOUT)
                }
            }
        }
        state.root.addOnAttachStateChangeListener(state.attachListener)
        state.menuAttachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                postSeparatedHeaderUpdate(state)
            }

            override fun onViewDetachedFromWindow(v: View) {
                v.removeOnAttachStateChangeListener(this)
                if (state.menuHost === v) state.menuHost = null
                startMenuHostRetry(state)
                postSeparatedHeaderUpdate(state)
            }
        }
        state.partAttachListener = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) {
                postSeparatedHeaderUpdate(state)
            }

            override fun onViewDetachedFromWindow(v: View) {
                postSeparatedHeaderUpdate(state)
            }
        }
        slot.retiringSplit = state
        slot.split = WeakReference(state)
        parts.root.addView(decorationLayer, 0, RelativeLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        if (menuHost != null) {
            menuHost.addOnAttachStateChangeListener(state.menuAttachListener)
        } else {
            startMenuHostRetry(state)
        }
        neutralizeSeparatedHeader(state)
        syncSeparatedHeaderObservers(state)
        headerStyles.remove(header)
        slot.retiringSplit = null
        return state
    }

    private data class SeparatedParts(
        val root: RelativeLayout,
        val left: View,
        val title: View,
        val right: View,
    )

    private fun findSeparatedParts(root: RelativeLayout): SeparatedParts? {
        val children = (0 until root.childCount).map(root::getChildAt)
        val title = children.firstOrNull { child ->
            val lp = child.layoutParams as? RelativeLayout.LayoutParams ?: return@firstOrNull false
            lp.getRule(RelativeLayout.CENTER_IN_PARENT) != 0
        } ?: return null
        val right = children.firstOrNull { child ->
            val lp = child.layoutParams as? RelativeLayout.LayoutParams ?: return@firstOrNull false
            lp.getRule(RelativeLayout.ALIGN_PARENT_RIGHT) != 0 ||
                lp.getRule(RelativeLayout.ALIGN_PARENT_END) != 0
        } ?: return null
        val left = children.firstOrNull { it !== title && it !== right } ?: return null
        return SeparatedParts(root, left, title, right)
    }

    private fun findMenuHost(right: View): ViewGroup? {
        val group = right as? ViewGroup ?: return null
        return (0 until group.childCount)
            .map(group::getChildAt)
            .filterIsInstance<ViewGroup>()
            .firstOrNull()
    }

    private fun isVisibleMenuAction(view: View): Boolean {
        if (!view.isVisible || view.width <= 0 || view.height <= 0) return false
        if (view.javaClass.name != ACTION_MENU_VIEW_CLASS) return true
        // 半屏切全屏时微信会保留一个外层可见、但内部图标和文字均为空的 action 槽位。
        return view.allViews.drop(1).any { content ->
            content.isShown && when (content) {
                is ImageView -> content.drawable != null
                is TextView -> content.text.isNotEmpty()
                else -> false
            }
        }
    }

    private fun syncMenuHost(state: SeparatedHeaderState) {
        val current = findMenuHost(state.right)?.takeIf { it.isAttachedToWindow }
        if (state.menuHost === current) {
            if (current == null) startMenuHostRetry(state)
            return
        }
        state.menuHost?.removeOnAttachStateChangeListener(state.menuAttachListener)
        state.menuHost = current
        if (current != null) {
            current.addOnAttachStateChangeListener(state.menuAttachListener)
            stopMenuHostRetry(state)
        } else {
            startMenuHostRetry(state)
        }
    }

    private fun startMenuHostRetry(state: SeparatedHeaderState) {
        if (state.menuRetryListener != null || !state.root.isAttachedToWindow) return
        val observer = state.root.viewTreeObserver
        val listener = ViewTreeObserver.OnGlobalLayoutListener {
            if (separatedHeaderStates[state.layout] !== state || !state.root.isAttachedToWindow) {
                stopMenuHostRetry(state)
                return@OnGlobalLayoutListener
            }
            val replacement = findMenuHost(state.right)?.takeIf { it.isAttachedToWindow }
                ?: return@OnGlobalLayoutListener
            state.menuHost = replacement
            replacement.addOnAttachStateChangeListener(state.menuAttachListener)
            stopMenuHostRetry(state)
            postSeparatedHeaderUpdate(state)
        }
        state.menuRetryObserver = observer
        state.menuRetryListener = listener
        observer.addOnGlobalLayoutListener(listener)
    }

    private fun stopMenuHostRetry(state: SeparatedHeaderState) {
        val listener = state.menuRetryListener ?: return
        state.menuRetryObserver?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(listener)
        state.menuRetryObserver = null
        state.menuRetryListener = null
    }

    private fun captureHeaderClipStates(root: ViewGroup, header: View): List<HeaderClipState> {
        val states = ArrayList<HeaderClipState>()
        var current: ViewGroup? = root
        while (current != null) {
            states += HeaderClipState(current, current.clipChildren, current.clipToPadding)
            if (current !== root && current.height > header.height * 2) break
            current = current.parent as? ViewGroup
        }
        return states
    }

    private fun neutralizeSeparatedHeader(state: SeparatedHeaderState) {
        // The split back card contains only the arrow. Native count updates can turn this
        // badge VISIBLE later; suppress drawing without altering its visibility or text.
        state.unreadCount?.let { count ->
            if (count.alpha != 0f) mutations.mutate(count) { count.alpha = 0f }
        }
        state.visualStates.forEach { original ->
            val view = original.view
            val transparent = original.appliedBackground ?: ColorDrawable(Color.TRANSPARENT).also {
                original.appliedBackground = it
            }
            mutations.setBackground(view, transparent)
            if (view.outlineProvider != null || view.clipToOutline || view.elevation != 0f ||
                view.translationZ != 0f || view.stateListAnimator != null) mutations.mutate(view) {
                view.outlineProvider = null
                view.clipToOutline = false
                view.elevation = 0f
                view.translationZ = 0f
                view.stateListAnimator = null
            }
        }
        state.clipStates.forEach { clip ->
            if (clip.view.clipChildren || clip.view.clipToPadding) mutations.mutate(clip.view) {
                clip.view.clipChildren = false
                clip.view.clipToPadding = false
            }
        }
    }

    private fun refreshSeparatedHeader(state: SeparatedHeaderState) {
        if (!state.root.isAttachedToWindow || state.root.width <= 0 || state.root.height <= 0) return
        syncMenuHost(state)
        syncSeparatedHeaderObservers(state)
        val density = state.root.resources.displayMetrics.density
        val elevationPx = elevationDp * density
        val shadowPadding = state.decoration.shadowPadding(elevationPx)
        val targetWidth = state.root.width + shadowPadding * 2
        val targetHeight = state.root.height + shadowPadding * 2
        val params = state.decoration.layoutParams as FrameLayout.LayoutParams
        if (params.width != targetWidth || params.height != targetHeight ||
            params.leftMargin != -shadowPadding || params.topMargin != -shadowPadding
        ) {
            params.width = targetWidth
            params.height = targetHeight
            params.leftMargin = -shadowPadding
            params.topMargin = -shadowPadding
            state.decoration.layoutParams = params
        }

        val rootHeight = state.root.height.toFloat()
        val buttonDiameter = rootHeight
        val backIcon = state.left.allViews.firstOrNull { it is ImageView && it.isVisible }
        val backBounds = RectF()
        val leftBounds = RectF()
        boundsInHeaderRoot(state.left, state.root, leftBounds)
        val leftCenterX = if (backIcon != null) {
            boundsInHeaderRoot(backIcon, state.root, backBounds)
            backBounds.left + backIcon.paddingLeft +
                (backIcon.width - backIcon.paddingLeft - backIcon.paddingRight) / 2f
        } else {
            leftBounds.centerX()
        }
        val leftCard = RectF(
            leftCenterX - buttonDiameter / 2f,
            0f,
            leftCenterX + buttonDiameter / 2f,
            rootHeight,
        )

        val rightCard = RectF()
        state.menuHost?.let { menuHost ->
            for (index in 0 until menuHost.childCount) {
                val child = menuHost.getChildAt(index)
                if (!isVisibleMenuAction(child)) continue
                val bounds = RectF()
                boundsInHeaderRoot(child, state.root, bounds)
                val actionCard = RectF(
                    bounds.centerX() - buttonDiameter / 2f,
                    0f,
                    bounds.centerX() + buttonDiameter / 2f,
                    rootHeight,
                )
                if (rightCard.isEmpty) rightCard.set(actionCard) else rightCard.union(actionCard)
            }
        }

        val gapPx = componentGapDp * density
        val leftReserve = leftCard.right + gapPx
        val rightReserve = if (rightCard.isEmpty) {
            leftReserve
        } else {
            state.root.width - rightCard.left + gapPx
        }
        // 多 action 半屏右区比左侧宽；名称卡仍须以屏幕为中心，因此配置值是两侧
        // 可见间距的下限，较宽一侧严格命中，另一侧可能留出更多空间。
        val sideReserve = maxOf(leftReserve, rightReserve)
        val titleCard = RectF(
            sideReserve,
            0f,
            state.root.width - sideReserve,
            rootHeight,
        )
        if (titleCard.right <= titleCard.left) titleCard.setEmpty()

        val surface = separatedSurfaceColor(state)
        state.decoration.update(
            left = leftCard,
            title = titleCard,
            right = rightCard,
            offset = shadowPadding.toFloat(),
            titleRadius = cornerRadiusDp * density,
            elevationPx = elevationPx,
            surfaceColor = surface,
            darkMode = state.root.context.isDarkMode,
            density = density,
        )
        FloatingChromeFill.publish(fillOwner, state.layout, surface)
    }

    private fun separatedSurfaceColor(state: SeparatedHeaderState): Int =
        if (state.visualStates.any {
                com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(it.view)
            }) Color.TRANSPARENT
        else floatingChromeColor(state.surfaceColor, MonetUiTheme.current(state.header.context))

    private fun syncSeparatedHeaderObservers(state: SeparatedHeaderState) {
        val observed = LinkedHashSet<View>()
        val attachedParts = linkedSetOf(state.left, state.title, state.right)
        observed += state.root
        observed += state.left
        observed += state.title
        observed += state.right
        state.menuHost?.let(observed::add)
        state.left.allViews.firstOrNull { it is ImageView && it.isVisible }?.let(observed::add)
        state.menuHost?.let { menuHost ->
            for (index in 0 until menuHost.childCount) {
                val action = menuHost.getChildAt(index)
                attachedParts += action
                observed += action
                action.allViews.drop(1).forEach(observed::add)
            }
        }
        state.attachedPartViews.filterNot(attachedParts::contains).forEach { action ->
            action.removeOnAttachStateChangeListener(state.partAttachListener)
            state.attachedPartViews.remove(action)
        }
        for (action in attachedParts) {
            if (action in state.attachedPartViews) continue
            action.addOnAttachStateChangeListener(state.partAttachListener)
            state.attachedPartViews += action
        }
        state.layoutListeners.keys.filterNot(observed::contains).forEach { view ->
            view.removeOnLayoutChangeListener(state.layoutListeners.remove(view))
        }
        for (view in observed) {
            if (view in state.layoutListeners) continue
            val listener = View.OnLayoutChangeListener {
                    _, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom ->
                if (left != oldLeft || top != oldTop || right != oldRight || bottom != oldBottom) {
                    postSeparatedHeaderUpdate(state)
                }
            }
            state.layoutListeners[view] = listener
            view.addOnLayoutChangeListener(listener)
        }
    }

    private fun postSeparatedHeaderUpdate(state: SeparatedHeaderState) {
        if (!activeOnMain() || state.updatePosted) return
        state.updatePosted = true
        val update = Runnable {
            state.updatePosted = false
            state.updateRunnable = null
            if (activeOnMain() && separatedHeaderStates[state.layout] === state) safely {
                if (state.root.isAttachedToWindow) {
                    // Attachment changes can replace a native part without resizing this root.
                    // Re-enter ownership validation before reading cached part geometry.
                    applyHeaderStyle(state.layout, state.header)
                    (state.header as? ViewGroup)?.let {
                        FloatingGroupStatisticsBridge.apply(state.layout, it, null)
                    }
                } else scheduleReconcile(state.layout, RECONCILE_LAYOUT)
            }
        }
        state.updateRunnable = update
        if (!state.root.post(update)) {
            state.updatePosted = false
            state.updateRunnable = null
        }
    }

    private fun boundsInHeaderRoot(view: View, root: View, out: RectF) {
        val rootLocation = IntArray(2)
        val viewLocation = IntArray(2)
        root.getLocationInWindow(rootLocation)
        view.getLocationInWindow(viewLocation)
        val left = (viewLocation[0] - rootLocation[0]).toFloat()
        val top = (viewLocation[1] - rootLocation[1]).toFloat()
        out.set(left, top, left + view.width, top + view.height)
    }

    private fun nativeHeaderSurfaceColor(header: View): Int {
        val fallback = if (header.context.isDarkMode) FLOATING_CHROME_DARK else FLOATING_CHROME_LIGHT
        // Match the input card's logical scalar-fill contract. Never draw a live native
        // header during reconciliation or cache a transition marker/child pixel as its fill.
        val background = com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.logicalBackground(header)
        if (header.backgroundTintList != null || background?.colorFilter != null ||
            background?.javaClass != ColorDrawable::class.java) return fallback
        val color = (background as ColorDrawable).color
        return if (Color.alpha(color) >= 0x80) color else fallback
    }

    private fun removeSeparatedHeader(layout: View) {
        separatedHeaderStates[layout]?.let { disposeSeparatedHeader(it, restoreVisuals = true) }
    }

    private fun disposeSeparatedHeader(state: SeparatedHeaderState, restoreVisuals: Boolean) {
        val slot = headerVisualSlots.firstOrNull {
            it.retiringSplit === state || it.split.get() === state
        }
        slot?.retiring = true
        if (slot != null) slot.retiringSplit = state
        state.decorationLayer.visibility = View.INVISIBLE
        FloatingChromeFill.remove(fillOwner, state.layout)
        state.layoutListeners.forEach { (view, listener) ->
            view.removeOnLayoutChangeListener(listener)
        }
        state.layoutListeners.clear()
        state.attachedPartViews.forEach { action ->
            action.removeOnAttachStateChangeListener(state.partAttachListener)
        }
        state.attachedPartViews.clear()
        state.menuHost?.removeOnAttachStateChangeListener(state.menuAttachListener)
        stopMenuHostRetry(state)
        val layerParent = state.decorationLayer.parent
        if (layerParent != null) {
            val parent = layerParent as? ViewGroup
                ?: error("Floating header decoration has a non-container parent")
            parent.removeView(state.decorationLayer)
        }
        check(state.decorationLayer.parent == null) { "Floating header decoration removal incomplete" }
        state.updateRunnable?.let(state.root::removeCallbacks)
        state.updateRunnable = null
        state.updatePosted = false
        if (restoreVisuals && activeOnMain()) {
            state.unreadCount?.let { count ->
                if (count.alpha == 0f && state.unreadCountAlpha != 0f) mutations.mutate(count) {
                    count.alpha = state.unreadCountAlpha
                }
            }
            state.visualStates.forEach { original ->
                val view = original.view
                if (com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.logicalBackground(view) === original.appliedBackground) {
                    mutations.setBackground(view, original.background)
                }
                mutations.mutate(view) {
                    if (view.outlineProvider == null) view.outlineProvider = original.outlineProvider
                    if (!view.clipToOutline) view.clipToOutline = original.clipToOutline
                    if (view.stateListAnimator == null) view.stateListAnimator = original.stateListAnimator
                    if (view.elevation == 0f) view.elevation = original.elevation
                    if (view.translationZ == 0f) view.translationZ = original.translationZ
                }
            }
            state.clipStates.forEach { original ->
                mutations.mutate(original.view) {
                    if (!original.view.clipChildren) original.view.clipChildren = original.clipChildren
                    if (!original.view.clipToPadding) original.view.clipToPadding = original.clipToPadding
                }
            }
        }
        state.root.removeOnAttachStateChangeListener(state.attachListener)
        if (separatedHeaderStates[state.layout] === state) separatedHeaderStates.remove(state.layout)
        if (slot != null) {
            slot.split.clear()
            slot.retiringSplit = null
            headerVisualSlots.remove(slot)
        }
    }

    /**
     * 提示条卡自己的样式: 投影/裁剪的轮廓只覆盖卡片区域, 而不是整组。
     *
     * 轮廓由一个可变高度的 TipsBarCardOutline 驱动: 展开/折叠动画期间高度跟着动画走,
     * 展开时镜像 hyi 的 outline、折叠时由动画驱动, 阴影实时跟随卡片而不是框住整张
     * 全高卡; 稳态时高度 = 组高 (真实卡片高)。elevation 用用户设置的固定值。
     */
    private fun View.isGroupAnnouncement(): Boolean = id == ANNOUNCEMENT_CARD_ID && this is LinearLayout &&
        findViewById<View>(ANNOUNCEMENT_ICON_ID) is ImageView &&
        findViewById<View>(ANNOUNCEMENT_TEXT_ID) is TextView

    /** Verified xq/xr shell, either a direct widget or one native Tips recycler row. */
    private fun announcementBody(card: View): View? {
        if (card.isGroupAnnouncement()) return card
        val children = if (card.javaClass.name == TIPS_BAR_GROUP_CLASS) tipsBarRecycler(card) as? ViewGroup
            else card as? LinearLayout
        if (children != null) for (index in 0 until children.childCount) {
            val row = children.getChildAt(index)
            if (row.isGroupAnnouncement()) return row
        }
        return null
    }

    private fun announcementTransparent(card: View): Boolean {
        if (card.javaClass.name == TIPS_BAR_GROUP_CLASS) {
            val rows = tipsBarRecycler(card) as? ViewGroup ?: return false
            // s3 is the shared shell for s4 pinned messages as well as xr announcements.
            // Its own immersive claim does not depend on an announcement being present.
            if (rows.childCount == 0) return false
            val body = tipsBarCardBody(card)
            if (com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(card) ||
                com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(rows) ||
                body?.takeIf { it.id == TIPS_CARD_BODY_ID }?.let {
                    com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(it)
                } == true) return true
        }
        return announcementBody(card)?.let { body ->
            com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(card) ||
                com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(body)
        } == true
    }

    private fun reserveAnnouncementVisual(layout: View, card: View): HeaderVisualSlot? {
        val host = card.parent as? ViewGroup ?: return null
        if (!card.isAttachedToWindow || !card.isShown) return null
        return reserveHeaderVisual(layout, card, host, true, notice = true)
    }

    /** xq/xr have one fixed horizontal line; do not traverse unrelated widget descendants. */
    private fun applyAnnouncementContent(body: View, transparent: Boolean) {
        visuals.applyAnnouncementSurface(body, cornerRadiusDp, transparent)
        val root = body as? LinearLayout ?: return
        val line = root.getChildAt(0) as? LinearLayout ?: return
        if (line.orientation != LinearLayout.HORIZONTAL || line.childCount != 2) return
        val content = line.getChildAt(0) as? LinearLayout ?: return
        val arrow = line.getChildAt(1) as? ImageView ?: return
        if (content.orientation != LinearLayout.HORIZONTAL || content.childCount != 2 ||
            arrow.id != ANNOUNCEMENT_ARROW_ID ||
            content.getChildAt(0)?.id != ANNOUNCEMENT_ICON_ID || content.getChildAt(0) !is ImageView ||
            content.getChildAt(1)?.id != ANNOUNCEMENT_TEXT_ID || content.getChildAt(1) !is TextView) return
        // xr has no line fill. xq carries b75 here, independently of bkd's a07 fill.
        visuals.applyAnnouncementSurface(line, cornerRadiusDp, transparent, neutralOnly = true)
        if (root.childCount == 2) {
            val divider = root.getChildAt(1)
            val params = divider.layoutParams
            if (divider.javaClass == View::class.java &&
                params?.width == ViewGroup.LayoutParams.MATCH_PARENT && params.height == 1)
                visuals.applyAnnouncementDivider(divider, transparent)
        }
    }

    private fun applyAnnouncementCardStyle(layout: View, card: View): Boolean {
        val body = announcementBody(card)
        if (body == null) { applyCardStyle(card); return false }
        val transparent = announcementTransparent(card)
        if (transparent) reserveAnnouncementVisual(layout, card)
        if (body !== card && !transparent) applyCardStyle(card)
        else {
            if (body !== card) visuals.applyAnnouncementSurface(card, cornerRadiusDp, true)
            applyCardOutline(card, transparent)
        }
        applyAnnouncementContent(body, transparent)
        layoutTrackers[layout]?.let { tracker ->
            observeTrackedView(tracker, card, RECONCILE_LAYOUT, background = true)
            if (body !== card) observeTrackedView(tracker, body, RECONCILE_LAYOUT, background = true)
        }
        return transparent
    }

    private fun updateAnnouncementShadow(layout: View, card: View, transparent: Boolean, height: Int) {
        val previous = headerVisualSlots.firstOrNull { it.notice && it.header.get() === card }
        val host = card.parent as? ViewGroup
        if (!transparent || host == null || !card.isAttachedToWindow || !card.isShown) {
            if (previous != null) retireHeaderVisual(previous)
            return
        }
        val slot = previous?.takeIf { !it.retiring && it.layout.get() === layout && it.host.get() === host }
            ?: reserveHeaderVisual(layout, card, host, true, notice = true)
        try {
            val density = card.resources.displayMetrics.density
            slot.shadow!!.update(card, host, cornerRadiusDp * density, elevationDp * density, height)
        } catch (failure: Throwable) {
            slot.retiring = true
            slot.shadow!!.hide()
            throw failure
        }
    }

    private fun applyTipsBarCardStyle(group: View) {
        val transparent = announcementTransparent(group)
        val style = HeaderStyle(cornerRadiusDp, elevationDp, transparent)
        val body = announcementBody(group)
        val layout = ownerLayoutForTipsGroup(group)
        if (transparent && layout != null) reserveAnnouncementVisual(layout, group)
        if (body != null) applyAnnouncementContent(body, transparent)
        layout?.let { layoutTrackers[it]?.let { tracker ->
            observeTrackedView(tracker, group, RECONCILE_TIPS, background = true)
            if (body != null) observeTrackedView(tracker, body, RECONCILE_TIPS, background = true)
        } }
        if (transparent) visuals.applyAnnouncementSurface(group, cornerRadiusDp, true)
        else visuals.applyDarkSurface(group, cornerRadiusDp)
        val provider = group.outlineProvider as? TipsBarCardOutline
        val elevation = elevationDp * group.resources.displayMetrics.density
        if (tipsBarStyles[group] != style || provider == null || !group.clipToOutline || group.elevation != elevation) {
            mutations.mutate(group) {
                val outline = provider ?: TipsBarCardOutline().also {
                    it.height = tipsBarCardOutlineHeights[group] ?: group.height
                    group.outlineProvider = it
                }
                outline.exteriorShadow = transparent
                group.clipToOutline = true
                group.elevation = elevation
                group.invalidateOutline()
            }
            tipsBarStyles[group] = style
        }
        val outline = group.outlineProvider as? TipsBarCardOutline
        if (outline != null && outline.announcementRow?.get() !== body)
            outline.announcementRow = body?.let(::WeakReference)
    }

    private fun setMargins(view: View, left: Int? = null, top: Int? = null, right: Int? = null, bottom: Int? = null) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if ((left == null || lp.leftMargin == left) && (top == null || lp.topMargin == top) &&
            (right == null || lp.rightMargin == right) && (bottom == null || lp.bottomMargin == bottom)) return
        mutations.mutate(view) {
            if (left != null) lp.leftMargin = left
            if (top != null) lp.topMargin = top
            if (right != null) lp.rightMargin = right
            if (bottom != null) lp.bottomMargin = bottom
            view.layoutParams = lp
        }
    }

    private fun setTopPadding(view: View, target: Int) {
        if (view.paddingTop != target) mutations.mutate(view) {
            view.setPadding(view.paddingLeft, target, view.paddingRight, view.paddingBottom)
        }
    }

    private fun clearBackground(view: View) = mutations.background(view) {
        if (view.background != null) view.background = null
    }

    private fun hide(view: View) {
        if (view.visibility != View.GONE) mutations.mutate(view) { view.visibility = View.GONE }
    }

    private fun clearPlaceholderHeight(view: View) {
        val lp = view.layoutParams ?: return
        if (lp.height != 0) mutations.mutate(view) { lp.height = 0; view.layoutParams = lp }
    }

    /** 左右留白 + 顶部间距; topMargin 以微信原本的位置为基准, 自动适配状态栏。 */
    private fun applyMargins(layout: View, header: View) {
        val lp = header.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val density = header.resources.displayMetrics.density
        val sidePx = (sideMarginDp * density).toInt()
        // 实时算而不是用重挂时的快照: 聊天页 edge-to-edge 后 paddingTop 会被清零,
        // 标题卡需要落在 状态栏 inset + 顶部间距 的位置。
        val topPx = if (windowBarHeaders[layout] == true) {
            // 窗口级 ActionBarContainer 的坐标原点已经包含系统栏偏移, 直接加状态栏 inset 即可
            statusBarOffset(layout) + (topGapDp * density).toInt()
        } else {
            layout.top + layout.paddingTop +
                statusBarOffset(layout) + (topGapDp * density).toInt()
        }
        setMargins(header, sidePx, topPx, sidePx)
    }

    /**
     * 标题栏下方还会挂其他东西 (置顶消息卡、服务通知条等): 微信把它们塞进 View
     * 里、内容区宿主之前的直接子 View (典型是 ViewStub p2p 展开后的 g7j 容器)。这些挂件
     * 保持留在流内, 只给它们同样的侧边距 / 圆角 / 阴影, 并整体下移到悬浮标题卡下方。
     *
     * 边距算法 (LinearLayout 纵向流): 第一个可见挂件的 topMargin = 标题卡高 + 顶部间距 +
     * 卡片间距, 之后的每个可见挂件只需 topMargin = 卡片间距 —— 因为流式布局会把前面挂件的
     * 高度和边距都计入后续位置, 高度项互相抵消。
     */
    private fun applyHeaderZoneCards(layout: View, header: View) {
        // 标题栏还没重挂出去时它也是直接子 View, 此时不算挂件
        if (headerTopOffsets[layout] == null) return
        val host = contentHost(layout) ?: return
        val group = layout as? ViewGroup ?: return
        val density = layout.resources.displayMetrics.density
        val sidePx = (sideMarginDp * density).toInt()
        val gapPx = (extraGapDp * density).toInt()
        val baseOffsetPx = statusBarOffset(layout) +
            FloatingGroupStatisticsBridge.effectiveHeight(header) + (topGapDp * density).toInt() + gapPx
        var firstVisible = true
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child === host || child.isGone) continue
            if (child is ViewStub) continue
            val transparent = applyAnnouncementCardStyle(layout, child)
            val lp = child.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            val topPx = if (firstVisible) baseOffsetPx else gapPx
            firstVisible = false
            setMargins(child, sidePx, topPx, sidePx)
            updateAnnouncementShadow(layout, child, transparent, child.height)
        }
    }

    /** 定位内容区宿主: 直接子 View 里包含 ChattingScrollLayout 的那个 (layout ss 的 bqh)。 */
    private fun contentHost(layout: View): View? {
        contentHosts[layout]?.takeIf { it.isAttachedToWindow }?.let { return it }
        val group = layout as? ViewGroup ?: return null
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child.javaClass.name == "android.view.ViewStub") continue
            val found = child.allViews.any { it.javaClass.name == CHATTING_SCROLL_LAYOUT_CLASS }
            if (found) {
                contentHosts[layout] = child
                return child
            }
        }
        return null
    }

    /**
     * 置顶消息卡等提示条并不在 View 的流里: 微信把它们作为内容宿主 (bqh,
     * FrameLayout) 的直接子 View 盖在列表上方, 典型是 ViewStub p2f 展开的
     * ChatTipsBarGroup (com.tencent.mm.ui.tipsbar.ChatTipsBarGroup) 和 s7o 系列提示卡,
     * 并自行通过 setListViewPaddingTop 给消息列表补它们的高度。
     *
     * 这里把内容宿主里"可见、非滚动区、非全屏/特殊覆盖层"的子 View 都当悬浮卡处理:
     * 同样的侧边距/圆角/阴影, 并用 topMargin 把它们整体推到标题卡下方, 多张卡按顺序堆叠,
     * 互相之间间隔 extraGap。它们自己的入场动画走 translationY, 与 topMargin 互不干扰。
     */
    private fun applyHeaderZoneOverlays(layout: View, header: View): Boolean {
        if (headerTopOffsets[layout] == null) return false
        val host = contentHost(layout) ?: return false
        val hostGroup = host as? ViewGroup ?: return false
        val density = layout.resources.displayMetrics.density
        val sidePx = (sideMarginDp * density).toInt()
        val gapPx = (extraGapDp * density).toInt()
        val titleBottomPx = FloatingGroupStatisticsBridge.effectiveHeight(header) + (topGapDp * density).toInt()
        // 下一张卡的期望顶部 (View 坐标系)
        val hostTopPx = hostGroup.offsetTopIn(layout)
        // 流内挂件已把内容宿主推下去时, 期望位置不会高于宿主顶部
        var nextTopPx = (statusBarOffset(layout) + layout.paddingTop +
            titleBottomPx + gapPx).coerceAtLeast(hostTopPx)
        var bottomPx: Int? = null
        var pinnedTipsApplied = false
        for (i in 0 until hostGroup.childCount) {
            val child = hostGroup.getChildAt(i)
            if (child.visibility != View.VISIBLE) continue
            val isTipsGroup = child.javaClass.name == TIPS_BAR_GROUP_CLASS
            if (isTipsGroup) {
                registerTipsGroupOwnership(layout, child)
                // 展开态的 ChatTipsBarGroup 会被 dim 撑满整个内容区, 必须先摘掉 dim,
                // 否则后面的高度兜底检查会把它当成全屏覆盖层跳过。
                suppressTipsBarDim(child)
                applyTipsBarCardStyle(child)
                pinnedTipsApplied = applyPinnedTipsBarLayout(child) || pinnedTipsApplied
            }
            if (!isHeaderZoneOverlay(child, hostGroup)) continue
            val transparent = if (isTipsGroup) announcementTransparent(child)
                else applyAnnouncementCardStyle(layout, child)
            val lp = child.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            val topPx = (nextTopPx - hostTopPx).coerceAtLeast(0)
            setMargins(child, sidePx, topPx, sidePx)
            val cardHeight = if (isTipsGroup) effectiveTipsBarHeight(child) else child.height
            updateAnnouncementShadow(layout, child, transparent, cardHeight)
            if (isTipsGroup) tipsBarEffectiveHeights[child] = cardHeight
            nextTopPx += cardHeight + gapPx
            bottomPx = nextTopPx - gapPx
        }
        // 构造登记的 ChatTipsBarGroup 不在内容宿主下时 (版本差异), 单独悬浮它
        val tracked = tipsBarGroups[layout]?.takeIf {
            it.isAttachedToWindow && it.isVisible && it.parent !== hostGroup
        }
        if (tracked != null) {
            suppressTipsBarDim(tracked)
            applyTipsBarCardStyle(tracked)
            pinnedTipsApplied = applyPinnedTipsBarLayout(tracked) || pinnedTipsApplied
            val parentTopPx = (tracked.parent as? View)?.offsetTopIn(layout) ?: hostTopPx
            val topPx = (nextTopPx - parentTopPx).coerceAtLeast(0)
            setMargins(tracked, sidePx, topPx, sidePx)
            val cardHeight = effectiveTipsBarHeight(tracked)
            updateAnnouncementShadow(layout, tracked, announcementTransparent(tracked), cardHeight)
            tipsBarEffectiveHeights[tracked] = cardHeight
            nextTopPx += cardHeight + gapPx
            bottomPx = nextTopPx - gapPx
        }
        if (bottomPx != null) {
            overlayCardBottoms[layout] = bottomPx
        } else {
            overlayCardBottoms.remove(layout)
        }
        return pinnedTipsApplied
    }

    /** 用构造登记的实例压制 dim, 组在哪个父容器下都能生效。 */
    private fun suppressTipsBarDimFor(layout: View) {
        val group = tipsBarGroups[layout]?.takeIf {
            it.isAttachedToWindow && it.isVisible
        } ?: return
        suppressTipsBarDim(group)
    }

    /**
     * ChatTipsBarGroup 展开置顶消息列表时, 会在组内放一张全尺寸深色 View (s3.xml 的 ow1,
     * match_parent × match_parent, 背景 #80000000) 当 dim: 盖住列表背景, 点击它 (冒泡到
     * 组件的点击监听) 会折叠回卡片。改成悬浮后这张 dim 不可能再盖满整屏, 语义上应当整个
     * 去掉 —— 每帧把它压成 GONE: 视觉消失, 且 GONE 不参与命中测试, 点击原 dim 区域会落到
     * 消息列表而不是触发折叠。
     */
    private fun suppressTipsBarDim(group: View) {
        // 不同微信版本里组的内部结构不一样 (有的 s3.xml 直接挂 ow1, 有的套一层 FrameLayout),
        // 所以按特征递归找: 纯 View + 全尺寸参数。
        val cached = tipsBarDims[group]
        val dims = cached?.mapNotNull { it.get() }?.takeIf { list ->
            list.isNotEmpty() && list.size == cached.size && list.all { it.isDescendantOf(group) }
        } ?: group.findViewsWhich { it.isTipsBarDim() }.toList()
        if (dims.isEmpty()) return
        tipsBarDims[group] = dims.map(::WeakReference)
        for (dim in dims) {
            clearBackground(dim)
            if (dim.visibility != View.GONE || dim.alpha != 0f) mutations.mutate(dim) {
                dim.visibility = View.GONE
                dim.alpha = 0f
            }
        }
    }

    private fun View.isTipsBarDim(): Boolean {
        if (javaClass.name != "android.view.View") return false
        val lp = layoutParams ?: return false
        // 只按结构特征匹配, 不查资源表、不依赖混淆 id: 全尺寸的纯 View 就是 dim 层
        return lp.width == ViewGroup.LayoutParams.MATCH_PARENT &&
            lp.height == ViewGroup.LayoutParams.MATCH_PARENT
    }

    /** 提示条组内容列表 (MaxHeightWxRecyclerView), 找不到时返回 null。 */
    private fun tipsBarRecycler(group: View): View? {
        val cached = tipsBarRecyclers[group]
        cached?.takeIf { it.isAttachedToWindow && it.isDescendantOf(group) }?.let { return it }
        val found = group.findViewWhich {
            it.javaClass.name == "com.tencent.mm.view.recyclerview.MaxHeightWxRecyclerView"
        }
        if (cached !== found) {
            cached?.let { retireTipsRecycler(group, it) }
            if (found != null) tipsBarRecyclers[group] = found
        }
        return found
    }

    /**
     * 返回"实际卡片"高度: 折叠动画期间轮廓随动画逐帧收缩、展开时镜像 hyi 的 reveal,
     * 列表 padding 跟着它平滑变化。之前按占位层撑起的组高算, 折叠结束瞬间 padding 会
     * 一次性掉几千像素, RecyclerView 锚定失效, 表现为列表跳到一条旧消息。
     */
    private fun effectiveTipsBarHeight(group: View): Int {
        return tipsBarCardOutlineHeights[group] ?: group.height
    }

    /** 折叠过渡占位层 (s3.xml 的 ovv): 纯 View, 宽 match_parent, 高 0 或动画期被微信
     * 撑到卡片全高; 和 dim (ow1, 全尺寸) 靠高度参数区分。 */
    private fun tipsBarPlaceholder(group: View): View? {
        tipsBarPlaceholders[group]?.takeIf { it.parent != null }?.let { return it }
        val found = group.findViewWhich { view ->
            view.javaClass.name == "android.view.View" &&
                view.layoutParams?.width == ViewGroup.LayoutParams.MATCH_PARENT &&
                view.layoutParams?.height != ViewGroup.LayoutParams.MATCH_PARENT
        }
        if (found != null) tipsBarPlaceholders[group] = found
        return found
    }

    /**
     * 摘掉微信给置顶消息列表加的 item offset 装饰 (每行底部 8dp): 折叠态这 8dp 造成
     * 内容偏上、展开态造成第二条起每行上空隙, 统一改成行内上下 4dp, 让行结构一致。
     * 微信的 androidx 方法名被混淆 (构造器里 addItemDecoration 实际叫 N), 不能按名字
     * 找; 装饰列表是 RecyclerView 上唯一的"元素声明了 getItemOffsets"的 public
     * ArrayList 字段, 直接清空, 不依赖任何混淆名。
     */
    private fun removePinnedItemOffsets(recycler: View) {
        if (tipsBarOffsetsRemoved[recycler] != null) return
        for (field in targets.decorationLists) {
            @Suppress("UNCHECKED_CAST")
            val list = field.get(recycler) as? ArrayList<Any> ?: continue
            if (list.isEmpty()) continue
            val change = DecorationChange(recycler, field, list.toList())
            change.anchor = object : View.OnAttachStateChangeListener {
                override fun onViewAttachedToWindow(v: View) { change.recycler.get() }
                override fun onViewDetachedFromWindow(v: View) = Unit
            }
            decorations[recycler] = change
            recycler.addOnAttachStateChangeListener(change.anchor)
            tipsBarOffsetsRemoved[recycler] = true
            list.clear()
            recycler.requestLayout()
            return
        }
    }

    private fun restoreDecoration(change: DecorationChange) {
        val recycler = change.recycler.get() ?: return
        @Suppress("UNCHECKED_CAST")
        val current = change.field.get(recycler) as? ArrayList<Any>
        // A native replacement wins; only the list emptied by this generation is restored.
        if (current != null && current.isEmpty()) {
            current.addAll(change.removed)
            recycler.requestLayout()
        }
        recycler.removeOnAttachStateChangeListener(change.anchor)
    }

    /**
     * ChatTipsBarGroup 的完整重排:
     *
     * - 所有 Tips 统一使用展开态分割线；非置顶 Tips 保留微信自己的语义背景和内部行距，
     *   只有置顶消息行去掉 bce 背景并补内部行距，直接融入悬浮卡片；
     * - 微信的 item offset 装饰摘掉，列表边距归零，行铺满整卡；
     * - 折叠态在当前首行右侧显示 +(总 Tips 数 - 1)，展开态隐藏；
     * - 各类 Tips 原有的图标、按钮和点击行为均不修改。
     */
    private fun applyPinnedTipsBarLayout(group: View): Boolean {
        // 早退 1: 找不到卡片体 (s3.xml 的 hyi)。注意 s3 的根 FrameLayout 才是组的直接子
        // View, hyi 在根 FrameLayout 下面, 必须递归找, 不能用 parent === group。
        val body = tipsBarCardBody(group)
        if (body == null) {
            if (tipsBarBodyWarned.put(group, true) == null) {
                val tree = group.allViews.take(24).joinToString(", ") { v ->
                    "${v.javaClass.simpleName}[p=${v.parent?.javaClass?.simpleName}]"
                }
            }
            return false
        }
        val announcement = announcementBody(group)
        val transparent = announcementTransparent(group)
        if (announcement != null && body.id == TIPS_CARD_BODY_ID) {
            // 3180 c()/d() write a07/afn to this exact hyi, independently of xr's row fill.
            visuals.applyAnnouncementSurface(body, cornerRadiusDp, transparent, neutralOnly = true)
        } else if (transparent) visuals.applyAnnouncementSurface(body, cornerRadiusDp, true)
        else visuals.applyDarkSurface(body, cornerRadiusDp)
        if (body.id == TIPS_CARD_BODY_ID) ownerLayoutForTipsGroup(group)?.let { layout ->
            layoutTrackers[layout]?.let { observeTrackedView(it, body, RECONCILE_TIPS, background = true) }
        }
        // 早退 2: 找不到内容列表 (MaxHeightWxRecyclerView), 保留原生布局。
        val recycler = tipsBarRecycler(group) ?: return false
        val expanded = tipsBarHandle(group)?.isVisible == true
        // 折叠动画中: handle 已藏、微信的 ovv 占位层还撑着全高
        val collapsing = !expanded && tipsBarPlaceholder(group)?.height ?: 0 > 0
        // 行 2+ 是否被 getItemCount hook 保住; 没保住就不做轮廓动画, 阴影直接贴内容卡
        val rowsKept = (recycler as ViewGroup).childCount > 1
        // 灰色占位层只是微信用来撑折叠动画的, 会连同阴影呈现成全屏灰色边框, 背景清掉
        tipsBarPlaceholder(group)?.let(::clearBackground)
        if (collapsing && !rowsKept) tipsBarPlaceholder(group)?.let(::clearPlaceholderHeight)
        // 摘掉微信每行底部 8dp 的 item offset；置顶消息行距继续由内部布局边距承担
        removePinnedItemOffsets(recycler)
        installPinnedAdapterHook(recycler)
        refreshPinnedRows(recycler, group, expanded || collapsing)
        updateSteadyTipsBarOutline(group, expanded, collapsing, rowsKept)
        // 行铺满整卡: 去掉 s3.xml 里列表的 8dp 左右边距, 折叠单条时点击不会落在行外
        setMargins(recycler, 0, 0, 0, 0)
        tipsBarOverlapRect(group)?.let(::hide)
        tipsBarDivider(group)?.let(::hide)
        if (expanded) tipsBarPlaceholder(group)?.let(::clearPlaceholderHeight)
        return true
    }

    /**
     * 卡片轮廓: 阴影和行裁剪共用一个可变高轮廓。
     *
     * - 折叠: getItemCount hook 保住行 2+, 轮廓从全高收缩到折叠稳态高, 行被升起的
     *   卡片下沿逐行盖住; 灰色占位层背景已清空, 不会出现全屏灰色边框; 行没保住时不做
     *   动画, 轮廓直接贴内容卡;
     * - 展开: 不跑自己的动画, 直接读 hyi 当前 outline 的实际高度 (微信自己的 reveal
     *   动画在驱动它), 阴影和内容来自同一个数值, 比例严格 1:1。
     * elevation 是用户设置的固定值; 全屏灰色边框来自微信 dim, 已由 suppressTipsBarDim
     * 清空背景处理。
     */
    private fun updateSteadyTipsBarOutline(
        group: View,
        expanded: Boolean,
        collapsing: Boolean,
        rowsKept: Boolean
    ) {
        val body = tipsBarCardBody(group) ?: return
        if (collapsing) {
            // 保留行时由微信折叠动画回调逐帧拥有轮廓; 行没保住则立即贴内容卡兜底。
            if (rowsKept) return
            setTipsBarBodyOutline(body, body.height)
            setTipsBarCardOutline(group, body.height)
            return
        }
        if (expanded) {
            setTipsBarCardOutline(group, outlineHeight(body) ?: body.height.takeIf { it > 0 } ?: group.height)
            return
        } else {
            // 行 2+ 还在时组高是展开高; 只有列表真正只剩 1 行 (行已被摘掉) 才记录折叠
            // 稳态高, 否则下一次展开动画会从全高起跳, 轮廓一帧就占满全屏
            val recycler = tipsBarRecycler(group) as? ViewGroup
            if (recycler == null || recycler.childCount <= 1) {
                tipsBarFoldHeights[group] = group.height
            }
            setTipsBarBodyOutline(body, body.height)
            setTipsBarCardOutline(group, group.height)
            return
        }
    }

    /** 读取 View 当前 outline 的实际高度。 */
    private fun outlineHeight(view: View): Int? {
        val provider = view.outlineProvider ?: return null
        outlineScratch.setEmpty()
        outlineRectScratch.setEmpty()
        provider.getOutline(view, outlineScratch)
        if (!outlineScratch.canClip()) return null
        outlineScratch.getRect(outlineRectScratch)
        return if (outlineRectScratch.height() > 0) outlineRectScratch.height() else null
    }

    private fun onTipsAnimationFrame(group: View) {
        val layout = tipsBarGroupLayouts[group] ?: return
        val tracker = layoutTrackers[layout] ?: return
        if (!tracker.active || tipsBarGroups[layout] !== group || !group.isAttachedToWindow) return
        val body = tipsBarCardBodies[group]?.takeIf { it.parent != null } ?: return
        val outline = group.outlineProvider as? TipsBarCardOutline
        val announcement = outline?.announcementRow?.get()
        val transparent = outline?.exteriorShadow == true &&
            (com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(group) ||
                com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(body) ||
                tipsBarRecyclers[group]?.let {
                    com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(it)
                } == true || announcement?.let {
                    com.nice.mm.runtime.host.monet.MonetSurfaceHandoff.transparentChrome(it)
                } == true)
        if (body.id == TIPS_CARD_BODY_ID && (transparent ||
                announcement?.id == ANNOUNCEMENT_CARD_ID && announcement.parent === tipsBarRecyclers[group])) {
            // c/d write the shared hyi before g/j animate, including s4-only pinned groups.
            // Only cached identities/claims are read here; no row traversal or new scheduling.
            visuals.refreshAnnouncementSurface(body, cornerRadiusDp, transparent)
        }
        val handle = tipsBarHandles[group]?.takeIf { it.parent != null } ?: return
        val placeholder = tipsBarPlaceholders[group]?.takeIf { it.parent != null } ?: return
        val header = headerViews[layout]?.takeIf { it.isAttachedToWindow } ?: return
        val recycler = chatListRecyclers[layout]?.takeIf {
            it.isAttachedToWindow && chatListRecyclerLayouts[it] === layout
        } ?: return
        val source = if (handle.isVisible) body else placeholder
        val height = outlineHeight(source) ?: return
        setTipsBarBodyOutline(body, height)
        setTipsBarCardOutline(group, height)
        updateAnimatedTipsGeometry(layout, group, header, recycler, height)
    }

    private fun updateAnimatedTipsGeometry(
        layout: View,
        group: View,
        header: View,
        recycler: View,
        height: Int,
    ) {
        val previous = tipsBarEffectiveHeights.put(group, height)
        if (previous == null) {
            scheduleReconcile(layout, RECONCILE_TIPS)
            return
        }
        overlayCardBottoms[layout]?.let { bottom ->
            overlayCardBottoms[layout] = bottom + height - previous
        }
        applyAnimatedChatListPadding(layout, recycler)
    }

    /** 折叠时驱动 hyi 的裁剪轮廓, 把行从底部逐行裁掉。 */
    private fun setTipsBarBodyOutline(body: View, height: Int) {
        val existing = body.outlineProvider as? TipsBarBodyOutline
        if (tipsBarBodyOutlineHeights[body] == height && existing?.height == height && body.clipToOutline) return
        tipsBarBodyOutlineHeights[body] = height
        val provider = existing ?: TipsBarBodyOutline()
        if (existing == null || !body.clipToOutline) mutations.mutate(body) {
            body.outlineProvider = provider
            body.clipToOutline = true
        }
        provider.height = height
        body.invalidateOutline()
    }

    private fun setTipsBarCardOutline(group: View, height: Int) {
        val existing = group.outlineProvider as? TipsBarCardOutline
        if (tipsBarCardOutlineHeights[group] == height && existing?.height == height && group.clipToOutline) return
        tipsBarCardOutlineHeights[group] = height
        val provider = existing ?: TipsBarCardOutline()
        if (existing == null || !group.clipToOutline) mutations.mutate(group) {
            group.outlineProvider = provider
            group.clipToOutline = true
        }
        provider.height = height
        group.invalidateOutline()
        headerVisualSlots.firstOrNull { it.notice && it.header.get() === group }?.let { slot ->
            val layout = slot.layout.get() ?: return@let
            updateAnnouncementShadow(layout, group, provider.exteriorShadow, height)
        }
    }

    private fun installPinnedAdapterHook(recycler: View) {
        // The exact count target is installed once on the worker, before any UI mutation.
        tipsBarRowHooks[recycler] = true
    }

    /** 每帧把已挂载的 Tips 行刷成统一布局。
     * [showExpandedStyle] 在折叠动画期间也保持 true, 行距/分割线不提前切换。 */
    @SuppressLint("SetTextI18n")
    private fun refreshPinnedRows(recycler: View, group: View, showExpandedStyle: Boolean) {
        val dividerColor = tipsBarDividerColor(group)
        val remainingCount = if (showExpandedStyle) 0 else tipsCount(group) - 1
        val list = recycler as ViewGroup
        for (i in 0 until list.childCount) {
            val row = list.getChildAt(i)
            tipsBarRowRecyclers[row] = recycler
            // 置顶消息的 bce 背景清掉后融入整卡；警告等其它 Tips 保留微信自己的语义背景。
            if (row.isPinnedTipsRow()) clearBackground(row)
            val rowDivider = tipsBarRowDividers[row] ?: ensureTipsRowDivider(row)
            rowDivider.setBackgroundColor(dividerColor)
            rowDivider.visibility = if (showExpandedStyle) View.VISIBLE else View.GONE
            if (row.width > 0 && row.height > 0) {
                rowDivider.layout(0, row.height - 1, row.width, row.height)
            }
            // 置顶消息继续用原先验证过的内部行距；其它 Tips 保留微信自己的内部 spacing，
            // 不能给 item 根补 padding，否则警告的内层红色背景周围会露出卡片底色。
            if (row.isPinnedTipsRow()) {
                val line = (row as FrameLayout).getChildAt(0) as LinearLayout
                val lineLp = line.layoutParams as ViewGroup.MarginLayoutParams
                val original = tipsBarRowOriginalLineMargins.getOrPut(row) {
                    intArrayOf(lineLp.topMargin, lineLp.bottomMargin)
                }
                val halfGapPx =
                    if (showExpandedStyle) (4 * row.resources.displayMetrics.density).toInt() else 0
                val top = original[0] + halfGapPx
                val bottom = original[1] + halfGapPx
                setMargins(line, top = top, bottom = bottom)
            }
        }
        updateTipsBarBadge(group, recycler, remainingCount)
    }

    /** ChatTipsBarGroup 唯一的 ArrayList 字段就是包含全部类型 Tips 的 dataList。 */
    private fun tipsCount(group: View): Int {
        return (targets.tipsData.get(group) as? List<*>)?.size ?: 0
    }

    /** 折叠态把 +(总数 - 1) 画在当前首行 overlay，背景仍由该 Tips 自己完整铺满。 */
    private fun updateTipsBarBadge(group: View, recycler: View, remainingCount: Int) {
        val badge = tipsBarBadges[group] ?: TextView(group.context).apply {
            visibility = View.GONE
            isClickable = false
            isFocusable = false
            id = View.generateViewId()
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
        }.also { tipsBarBadges[group] = it }
        val show = remainingCount > 0
        if (!show) {
            hideTipsBarBadge(group, badge)
            return
        }
        val firstRow = (recycler as ViewGroup).getChildAt(0)
        if (firstRow == null) {
            // 退出聊天时微信会先 setAdapter(null)，此前排队的 pre-draw 仍可能到这里；
            // dataList 尚未清空但 RecyclerView 已无 child，是合法的生命周期瞬时状态。
            hideTipsBarBadge(group, badge)
            return
        }
        val row = firstRow as? ViewGroup ?: run { hideTipsBarBadge(group, badge); return }
        val previousRow = tipsBarBadgeRows[group]
        if (previousRow !== row) {
            previousRow?.overlay?.remove(badge)
            row.overlay.add(badge)
            tipsBarBadgeRows[group] = row
        }
        val text = row.allViews
            .filterIsInstance<TextView>()
            .maxByOrNull { it.width } ?: run { hideTipsBarBadge(group, badge); return }
        tipsBarBadgeTexts[group]?.takeIf { it !== text }?.let(::restoreTipsBadgeTextPadding)
        tipsBarBadgeTexts[group] = text
        val original = tipsBarBadgeTextPaddings.getOrPut(text) {
            intArrayOf(text.paddingStart, text.paddingTop, text.paddingEnd, text.paddingBottom)
        }
        val reservedEnd = original[2] + (56 * group.resources.displayMetrics.density).toInt()
        if (text.paddingStart != original[0] || text.paddingTop != original[1] ||
            text.paddingEnd != reservedEnd || text.paddingBottom != original[3]
        ) {
            mutations.mutate(text) { text.setPaddingRelative(original[0], original[1], reservedEnd, original[3]) }
        }
        badge.text = "+$remainingCount"
        val color = text.currentTextColor
        badge.setTextColor(color and 0x00FFFFFF or (0x99 shl 24))
        badge.visibility = View.VISIBLE
        badge.measure(
            View.MeasureSpec.makeMeasureSpec(row.width, View.MeasureSpec.AT_MOST),
            View.MeasureSpec.makeMeasureSpec(row.height, View.MeasureSpec.AT_MOST),
        )
        val marginEnd = (16 * group.resources.displayMetrics.density).toInt()
        val left = row.width - marginEnd - badge.measuredWidth
        val top = (row.height - badge.measuredHeight) / 2
        badge.layout(left, top, left + badge.measuredWidth, top + badge.measuredHeight)
    }

    private fun hideTipsBarBadge(group: View, badge: TextView) {
        badge.visibility = View.GONE
        tipsBarBadgeRows.remove(group)?.overlay?.remove(badge)
        tipsBarBadgeTexts.remove(group)?.let(::restoreTipsBadgeTextPadding)
    }

    private fun restoreTipsBadgeTextPadding(text: TextView) {
        tipsBarBadgeTextPaddings.remove(text)?.let { padding ->
            val reserved = padding[2] + (56 * text.resources.displayMetrics.density).toInt()
            if (activeOnMain() && text.paddingStart == padding[0] && text.paddingTop == padding[1] &&
                text.paddingEnd == reserved && text.paddingBottom == padding[3]) mutations.mutate(text) {
                text.setPaddingRelative(padding[0], padding[1], padding[2], padding[3])
            }
        }
    }

    /** 用 ViewOverlay 给任意根布局的 Tips 行补一条底部分割线。 */
    private fun ensureTipsRowDivider(row: View): View {
        val rowGroup = row as ViewGroup
        val divider = View(row.context).apply {
            visibility = View.GONE
        }
        rowGroup.overlay.add(divider)
        tipsBarRowDividers[row] = divider
        return divider
    }

    /** 置顶消息行的结构特征: s4.xml 的根 FrameLayout + 横向 LinearLayout + 带 weight 的
     * TextView。其他提示条 (直播等) 的行根是 RelativeLayout 之类, 不会被误伤。 */
    private fun View.isPinnedTipsRow(): Boolean {
        if (javaClass.name != "android.widget.FrameLayout") return false
        val line = (this as FrameLayout).getChildAt(0) as? LinearLayout ?: return false
        if (line.orientation != LinearLayout.HORIZONTAL) return false
        return line.allViews.any { view ->
            view is TextView &&
                (view.layoutParams as? LinearLayout.LayoutParams)?.weight?.let { it > 0f } == true
        }
    }

    /** 提示条组的卡片体: 组内唯一的 RelativeLayout (s3.xml 的 hyi, 挂在 s3 根 FrameLayout
     * 下, 不是组的直接子 View, 必须整树找)。 */
    private fun tipsBarCardBody(group: View): View? {
        tipsBarCardBodies[group]?.takeIf { it.parent != null }?.let { return it }
        val found = group.findViewWhich { it is RelativeLayout }
        if (found != null) tipsBarCardBodies[group] = found
        return found
    }

    /** 多条样式的重叠矩形: 卡片体里带负 topMargin 的子 View (s3.xml 的 ovt)。 */
    private fun tipsBarOverlapRect(group: View): View? {
        tipsBarOverlapRects[group]?.takeIf { it.parent != null }?.let { return it }
        val body = tipsBarCardBody(group) ?: return null
        val found = body.allViews.firstOrNull { view ->
            view.parent === body &&
                (view.layoutParams as? ViewGroup.MarginLayoutParams)
                    ?.topMargin?.let { it < 0 } == true
        }
        if (found != null) tipsBarOverlapRects[group] = found
        return found
    }

    /** 原生分割线: 卡片体里 1px 高的子 View (s3.xml 的 ovu)。 */
    private fun tipsBarDivider(group: View): View? {
        tipsBarDividers[group]?.takeIf { it.parent != null }?.let { return it }
        val body = tipsBarCardBody(group) ?: return null
        val found = body.allViews.firstOrNull { view ->
            view.parent === body && view.layoutParams?.height == 1
        }
        if (found != null) tipsBarDividers[group] = found
        return found
    }

    /** 折叠 handle: 卡片体里唯一的 FrameLayout 子 View (s3.xml 的 b1n), 可见即展开态。 */
    private fun tipsBarHandle(group: View): View? {
        tipsBarHandles[group]?.takeIf { it.parent != null }?.let { return it }
        val body = tipsBarCardBody(group) ?: return null
        val found = body.allViews.firstOrNull { view ->
            view.parent === body && view is FrameLayout
        }
        if (found != null) tipsBarHandles[group] = found
        return found
    }

    /** 分割线颜色取原生 ovu 的背景, 深浅色主题自动跟随。 */
    private fun tipsBarDividerColor(group: View): Int {
        tipsBarDividerColors[group]?.let { return it }
        val color = tipsBarDivider(group)?.background
            ?.let { (it as? ColorDrawable)?.color } ?: 0
        if (color != 0) {
            tipsBarDividerColors[group] = color
            return color
        }
        // 兜底: 用任一行内文本的前景色压 10% 透明度, 深浅色都能用
        val text = group.allViews.firstOrNull { it is TextView && it.isAttachedToWindow }
            as? TextView ?: return 0
        return text.currentTextColor and 0x00FFFFFF or (0x1A shl 24)
    }

    /** 内容宿主里值得做成悬浮卡的子 View: 排除滚动区、ViewStub、裸 View 和已知全屏/特殊覆盖层。 */
    private fun isHeaderZoneOverlay(child: View, host: ViewGroup): Boolean {
        val name = child.javaClass.name
        if (name == CHATTING_SCROLL_LAYOUT_CLASS) return false
        if (name == "android.view.ViewStub") return false
        if (name == "android.view.View") return false
        if (name == ME_HOLDER_VIEW_CLASS) return false
        if (name == TALK_ROOM_POPUP_NAV_CLASS) return false
        // 提示条组本身就是要悬浮的卡 (展开态高度可能很大), 不走高度兜底
        if (name == TIPS_BAR_GROUP_CLASS) return true
        // 兜底: 全屏覆盖层不可能是标题下挂件
        if (host.height > 0 && child.height > host.height * 0.9) return false
        return true
    }

    /** this 相对 [layout] 的顶部偏移 (沿父链累加 top)。 */
    private fun View.offsetTopIn(layout: View): Int {
        var offset = 0
        var current: View? = this
        while (current != null && current !== layout) {
            offset += current.top
            current = current.parent as? View
        }
        return offset
    }

    private fun View.findAncestorChatLayout(): View? {
        var parent = parent
        while (parent != null) {
            if (parent is View && targets.chattingLayoutClass.isInstance(parent)) return parent
            parent = parent.parent
        }
        return null
    }

    private fun View.isDescendantOf(ancestor: View): Boolean {
        var parent = parent
        while (parent != null) {
            if (parent === ancestor) return true
            parent = parent.parent
        }
        return false
    }

    /** 独立 ChattingUI 的 Fragment 不使用布局内标题栏, 必须走窗口级 ActionBarContainer。 */
    private fun View.isInStandaloneChattingUi(): Boolean {
        val activity = context.activityOrNull() ?: return false
        return targets.chattingUiClass.isInstance(activity)
    }

    private fun Context.activityOrNull(): Activity? {
        var current = this
        repeat(48) {
            if (current is Activity) return current
            val next = (current as? ContextWrapper)?.baseContext ?: return null
            if (next === current) return null
            current = next
        }
        return null
    }

    private fun applyConvBoxEdgeToEdge(activity: Activity) {
        if (!activeOnMain() || activity.isDestroyed) return
        val contentParent = activity.findViewById<ViewGroup>(android.R.id.content) ?: return
        val contentRoot = contentParent.getChildAt(0) ?: return
        val window = activity.window
        mutations.edgeToEdge(window)
        mutations.transparentStatusBar(window)
        edgeToEdgeApplied[window] = true
        zeroChatLayoutTopPadding(contentRoot)
        settleConvBoxLayout(activity, contentRoot)
        window.decorView.requestApplyInsets()
    }

    /** A bounded one-shot settle, coalesced across onCreate/resume for the same root. */
    private fun settleConvBoxLayout(activity: Activity, contentRoot: View) {
        if (convBoxPreDraws[contentRoot] != null) return
        val decor = activity.window.decorView
        val conversationHost = (contentRoot as? ViewGroup)?.getChildAt(0) ?: return
        if (conversationHost.layoutParams !is FrameLayout.LayoutParams) return
        val titleBar = decor.findViewWhich { it.javaClass.name == ACTION_BAR_CONTAINER_CLASS } ?: return
        val observer = decor.viewTreeObserver
        var attempts = 0
        val listener = object : ViewTreeObserver.OnPreDrawListener {
            override fun onPreDraw(): Boolean {
                if (!activeOnMain() || !contentRoot.isAttachedToWindow || ++attempts > 4) {
                    removeConvBoxPreDraw(contentRoot)
                    return true
                }
                safely {
                    if (titleBar.height > 0 && contentRoot.height > 0) {
                        val titleLocation = IntArray(2)
                        val rootLocation = IntArray(2)
                        titleBar.getLocationOnScreen(titleLocation)
                        contentRoot.getLocationOnScreen(rootLocation)
                        val target = (titleLocation[1] + titleBar.height - rootLocation[1]).coerceAtLeast(0)
                        setMargins(conversationHost, top = target)
                        removeConvBoxPreDraw(contentRoot)
                    }
                }
                return true
            }
        }
        convBoxPreDraws[contentRoot] = listener
        convBoxObservers[contentRoot] = WeakReference(observer)
        observer.addOnPreDrawListener(listener)
    }

    private fun removeConvBoxPreDraw(root: View) {
        val listener = convBoxPreDraws[root] ?: return
        convBoxObservers[root]?.get()?.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
        convBoxPreDraws.remove(root)
        convBoxObservers.remove(root)
    }

    private fun statusBarOffset(layout: View): Int = statusBarOffsets[layout] ?: 0

    private fun applyStatusBarEdgeToEdge(layout: View) {
        val activity = layout.context.activityOrNull() ?: return
        val window = activity.window
        layoutWindows[layout] = window
        if (edgeToEdgeApplied[window] != true) {
            mutations.edgeToEdge(window)
            edgeToEdgeApplied[window] = true
        }
        mutations.transparentStatusBar(window)
        zeroChatLayoutTopPadding(layout)
        if (targets.chattingUiClass.isInstance(activity)) {
            (layout.parent as? RelativeLayout)?.let { standaloneBodies[layout] = it }
        }
        zeroStandaloneChatBodyTopPadding(layout)
        layout.findEdgeToEdgeWrapper()?.let { wrapper ->
            statusBarWrappers[layout] = wrapper
            neutralizeWrapper(wrapper)
        }
    }

    private fun currentStatusBarOffset(layout: View): Int = FloatingStatusBarInsets.top(layout)

    private fun zeroChatLayoutTopPadding(layout: View) = setTopPadding(layout, 0)

    /** Steady frames read only cached identities and scalar state. */
    private fun trackStatusBarOffset(layout: View) {
        if (statusBarPreDraws[layout] != null) return
        val observer = layout.viewTreeObserver
        val listener = ViewTreeObserver.OnPreDrawListener {
            if (activeOnMain() && layout.isAttachedToWindow) safely {
                val offset = currentStatusBarOffset(layout)
                val previous = statusBarOffsets[layout]
                if (previous != offset) statusBarOffsets[layout] = offset
                layoutWindows[layout]?.let { window ->
                    if (window.statusBarColor != Color.TRANSPARENT) mutations.transparentStatusBar(window)
                }
                zeroStandaloneChatBodyTopPadding(layout)
                statusBarWrappers[layout]?.let(::neutralizeWrapper)
                if (previous != offset) scheduleReconcile(layout, RECONCILE_LAYOUT)
            }
            true
        }
        statusBarPreDraws[layout] = listener
        statusBarObservers[layout] = WeakReference(observer)
        observer.addOnPreDrawListener(listener)
    }

    private fun zeroStandaloneChatBodyTopPadding(layout: View) {
        standaloneBodies[layout]?.let { setTopPadding(it, 0) }
    }

    private fun neutralizeWrapper(wrapper: View) {
        val field = targets.statusStrategyField
        val setter = targets.setStatusStrategy
        val hidden = targets.hiddenStatusStrategy
        val policyChanged = field != null && setter != null && hidden != null &&
            field.declaringClass.isInstance(wrapper) && field.get(wrapper) !== hidden
        if (policyChanged) writeField(wrapper, field!!, hidden, setter)
        val background = targets.statusBackground.getInt(wrapper)
        val foreground = targets.statusForeground.getInt(wrapper)
        val overlay = targets.statusOverlay.getBoolean(wrapper)
        statusColors.removeAll { it.view.get() == null }
        val change = statusColors.firstOrNull { it.view.get() === wrapper } ?: run {
            check(statusColors.size < 32) { "Floating header status color capacity exceeded" }
            StatusColorChange(wrapper, background, foreground, overlay).also(statusColors::add)
        }
        if (background != change.appliedBackground) change.originalBackground = background
        if (foreground != change.appliedForeground) change.originalForeground = foreground
        if (overlay != change.appliedOverlay) change.originalOverlay = overlay
        // A stable wrapper needs no setter or reflection readback. Always track late host writes above.
        if (overlay && background == Color.TRANSPARENT && foreground == Color.TRANSPARENT) {
            change.appliedBackground = background
            change.appliedForeground = foreground
            change.appliedOverlay = overlay
        } else {
            try {
                // Native K(height) then keeps zero top padding instead of fighting a per-frame reset.
                if (!overlay) targets.setStatusOverlay.invoke(wrapper, true)
                // T(IZZ) derives a foreground contrast scrim even for a transparent background.
                if (targets.statusBackground.getInt(wrapper) != Color.TRANSPARENT)
                    targets.statusBackground.setInt(wrapper, Color.TRANSPARENT)
                if (targets.statusForeground.getInt(wrapper) != Color.TRANSPARENT)
                    targets.statusForeground.setInt(wrapper, Color.TRANSPARENT)
            } finally {
                change.appliedBackground = targets.statusBackground.getInt(wrapper)
                change.appliedForeground = targets.statusForeground.getInt(wrapper)
                change.appliedOverlay = targets.statusOverlay.getBoolean(wrapper)
            }
        }
        if (policyChanged) wrapper.requestApplyInsets()
        setTopPadding(wrapper, 0)
    }
    private fun restoreStatusChrome(change: StatusColorChange) {
        val view = change.view.get() ?: return
        if (targets.statusBackground.getInt(view) == change.appliedBackground)
            targets.statusBackground.setInt(view, change.originalBackground)
        if (targets.statusForeground.getInt(view) == change.appliedForeground)
            targets.statusForeground.setInt(view, change.originalForeground)
        if (targets.statusOverlay.getBoolean(view) == change.appliedOverlay)
            targets.setStatusOverlay.invoke(view, change.originalOverlay)
    }
    private fun releaseStatusWrapper(wrapper: View) {
        for (index in fields.indices.reversed()) {
            val change = fields[index]
            if (change.view.get() !== wrapper || change.field !== targets.statusStrategyField) continue
            if (change.field.get(wrapper) == change.applied) {
                if (change.setter != null) change.setter.invoke(wrapper, change.original)
                else change.field.set(wrapper, change.original)
            }
            fields.removeAt(index)
        }
        for (index in statusColors.indices.reversed()) {
            val change = statusColors[index]
            if (change.view.get() !== wrapper) continue
            restoreStatusChrome(change)
            statusColors.removeAt(index)
        }
    }
    private fun View.findEdgeToEdgeWrapper(): View? {
        var current: View? = this
        repeat(48) {
            val view = current ?: return null
            if (view.javaClass.name == "com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout" ||
                view.javaClass.name == "com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout") return view
            current = view.parent as? View
        }
        return null
    }
    /**
     * 标题栏盖在整页之上后, 给消息列表补 [header.height + 顶部间距] 的 top padding,
     * 让第一条消息停在卡片下沿而不是藏在卡片后面。RecyclerView 本身 clipToPadding=false,
     * 滚动时消息会正常从卡片背后穿过; 顶部 padding 在 scrollY=0 时自动把首条消息放到
     * padding 之下, 不需要额外调整滚动位置 (与底部 padding 的语义不同)。
     *
     * 标题区挂件可见时, 它们在流内把消息列表整体推到卡片下方, 列表不会与任何悬浮卡重叠,
     * 此时不再补 padding; 挂件全部收起时才需要补标题卡那部分。
     */
    private fun applyChatListPadding(layout: View, header: View) {
        if (headerTopOffsets[layout] == null) return
        if (header.height <= 0) return
        val recycler = layout.chatRecycler() ?: return
        val previous = chatListAppliedPaddings[recycler]
        if (previous != null && recycler.paddingTop != previous) chatListBasePaddings[recycler] = recycler.paddingTop
        val base = chatListBasePaddings.getOrPut(recycler) { recycler.paddingTop }
        val density = layout.resources.displayMetrics.density
        val overlayBottom = overlayCardBottoms[layout]
        val extra = when {
            // 内容宿主里的覆盖卡: 微信只补它自身高度, 我们补它相对列表顶部的下移量
            overlayBottom != null -> (overlayBottom - recycler.offsetTopIn(layout)).coerceAtLeast(0)
            // 流内挂件已把列表整体推到卡片下方
            hasVisibleHeaderExtras(layout, header) -> 0
            else -> statusBarOffset(layout) + FloatingGroupStatisticsBridge.effectiveHeight(header) + (topGapDp * density).toInt()
        }
        val target = Math.addExact(base, extra)
        setTopPadding(recycler, target)
        chatListAppliedPaddings[recycler] = target
    }

    private fun applyAnimatedChatListPadding(layout: View, recycler: View) {
        val overlayBottom = overlayCardBottoms[layout] ?: return
        val base = chatListBasePaddings[recycler] ?: return
        if (recycler.paddingTop != chatListAppliedPaddings[recycler]) {
            chatListBasePaddings[recycler] = recycler.paddingTop
            scheduleReconcile(layout, RECONCILE_TIPS)
            return
        }
        val recyclerTop = chatListTopOffsets[recycler] ?: return
        val extra = (overlayBottom - recyclerTop).coerceAtLeast(0)
        val target = Math.addExact(base, extra)
        setTopPadding(recycler, target)
        chatListAppliedPaddings[recycler] = target
    }

    private fun hasVisibleHeaderExtras(layout: View, header: View): Boolean {
        val host = contentHost(layout) ?: return false
        val group = layout as? ViewGroup ?: return false
        for (i in 0 until group.childCount) {
            val child = group.getChildAt(i)
            if (child === host || child === header) continue
            if (child.isGone) continue
            if (child.javaClass.name == "android.view.ViewStub") continue
            return true
        }
        return false
    }

    /**
     * 多选模式顶部"选择到这里"按钮 (ChattingContent 里 top|left 的 wrap_content 小浮层)
     * 原生位于标题栏下方; 标题栏重挂成悬浮卡后内容区顶到屏幕上方, 按钮会被标题卡盖住。
     * 这里把它下推到标题卡下沿 + 卡片间距, 几何与列表 top padding 同一套。
     */
    private fun applyQuickSelectOffset(layout: View, header: View): Boolean {
        if (headerTopOffsets[layout] == null) return false
        val content = chatContent(layout) as? ViewGroup ?: return false
        val quickSelect = quickSelectUpView(content, layout) ?: return false
        val density = layout.resources.displayMetrics.density
        val gapPx = (extraGapDp * density).toInt()
        // 标题卡下沿 (View 坐标系): statusBarOffset + 卡高 + 顶部间距
        val titleBottomPx = statusBarOffset(layout) +
            FloatingGroupStatisticsBridge.effectiveHeight(header) + (topGapDp * density).toInt()
        // ChattingScrollLayout 滚动时用 translationY 移动内容区, 要一起算进按钮的屏幕位置
        val contentTopPx = content.offsetTopIn(layout) + content.translationY.roundToInt()
        val marginTop = (titleBottomPx + gapPx - contentTopPx).coerceAtLeast(0)
        val lp = quickSelect.layoutParams as? ViewGroup.MarginLayoutParams ?: return false
        setMargins(quickSelect, top = marginTop)
        return true
    }

    /**
     * 右上角"N条新消息"角标 (HistoryMsgTongue, ss.xml 的 bm4): ChattingContent 直接子 View 里
     * top|end 的 wrap_content 小浮层, 与"选择到这里"按钮同理, 标题栏悬浮后内容区顶到屏幕
     * 上方, 角标会落在标题卡背后。这里把处于 top|end 态的角标推到标题卡 (或已悬浮的
     * 置顶消息卡) 下沿 + 卡片间距。微信的 HistoryMsgTongueComponent 会按状态重设它的
     * gravity/topMargin, 每帧重算即可覆盖; 角标切到底部态后不再命中特征, 边距交还给微信。
     */
    private fun applyNewMsgChipOffset(layout: View, header: View) {
        if (headerTopOffsets[layout] == null) return
        val content = chatContent(layout) as? ViewGroup ?: return
        val chip = newMsgChipView(content, layout) ?: return
        val density = layout.resources.displayMetrics.density
        val gapPx = (extraGapDp * density).toInt()
        val titleBottomPx = statusBarOffset(layout) +
            FloatingGroupStatisticsBridge.effectiveHeight(header) + (topGapDp * density).toInt()
        // 置顶消息卡等悬浮覆盖卡存在时角标排到它们下方, 不与卡片重叠
        val targetPx = (overlayCardBottoms[layout] ?: titleBottomPx) + gapPx
        // ChattingScrollLayout 滚动时用 translationY 移动内容区, 要一起算进角标的屏幕位置
        val contentTopPx = content.offsetTopIn(layout) + content.translationY.roundToInt()
        val marginTop = (targetPx - contentTopPx).coerceAtLeast(0)
        val lp = chip.layoutParams as? FrameLayout.LayoutParams ?: return
        setMargins(chip, top = marginTop)
    }

    private fun newMsgChipView(content: ViewGroup, layout: View): View? {
        // 角标会随状态切换 gravity (top|end ↔ bottom|end), 缓存命中也要重新验证特征
        newMsgChipViews[layout]?.takeIf { it.parent === content && it.isNewMsgChip() }
            ?.let { return it }
        newMsgChipViews.remove(layout)
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child.isNewMsgChip()) {
                newMsgChipViews[layout] = child
                return child
            }
        }
        return null
    }

    private fun chatContent(layout: View): View? {
        chatContents[layout]?.takeIf { it.isAttachedToWindow }?.let { return it }
        val found = layout.allViews.firstOrNull {
            it.javaClass.name == CHATTING_CONTENT_CLASS
        }
        if (found != null) chatContents[layout] = found
        return found
    }

    private fun quickSelectUpView(content: ViewGroup, layout: View): View? {
        quickSelectUpViews[layout]?.takeIf { it.parent === content }?.let { return it }
        for (i in 0 until content.childCount) {
            val child = content.getChildAt(i)
            if (child.isQuickSelectUp()) {
                quickSelectUpViews[layout] = child
                return child
            }
        }
        return null
    }

    private fun trackQuickSelectInputs(tracker: LayoutTracker, layout: View) {
        val oldContent = chatContents[layout]
        val content = chatContent(layout)
        if (oldContent !== content) {
            oldContent?.let { unobserveTrackedView(tracker, it) }
            if (content == null) chatContents.remove(layout)
        }
        if (content == null) {
            quickSelectUpViews.remove(layout)?.let { unobserveTrackedView(tracker, it) }
            return
        }
        observeTrackedView(tracker, content, RECONCILE_QUICK_SELECT)

        val oldQuickSelect = quickSelectUpViews[layout]
        val quickSelect = (content as? ViewGroup)?.let { quickSelectUpView(it, layout) }
        if (oldQuickSelect !== quickSelect) {
            oldQuickSelect?.let { unobserveTrackedView(tracker, it) }
            if (quickSelect == null) quickSelectUpViews.remove(layout)
        }
        if (quickSelect != null) {
            observeTrackedView(tracker, quickSelect, RECONCILE_QUICK_SELECT)
        }
    }

    /** 结构特征: 内容区直接子 View 里 top|left 的 wrap_content 小浮层 (含未展开的 ViewStub)。 */
    @SuppressLint("RtlHardcoded")
    private fun View.isQuickSelectUp(): Boolean {
        val lp = layoutParams as? FrameLayout.LayoutParams ?: return false
        val topLeft = Gravity.TOP or Gravity.LEFT
        val topStart = Gravity.TOP or Gravity.START
        if (lp.gravity != topLeft && lp.gravity != topStart) return false
        if (lp.width != ViewGroup.LayoutParams.WRAP_CONTENT ||
            lp.height != ViewGroup.LayoutParams.WRAP_CONTENT
        ) return false
        return lp.topMargin > 0
    }

    /**
     * 结构特征: 内容区直接子 View 里 top|end 的 wrap_content LinearLayout (ss.xml 的 bm4),
     * 内含 TextView。8.0.65–8.0.77 的聊天布局里它是该位置唯一的这类子 View
     * (bk8 是 match_parent 宽, bm2 是 bottom|right)。
     */
    @SuppressLint("RtlHardcoded")
    private fun View.isNewMsgChip(): Boolean {
        val lp = layoutParams as? FrameLayout.LayoutParams ?: return false
        val topRight = Gravity.TOP or Gravity.RIGHT
        val topEnd = Gravity.TOP or Gravity.END
        if (lp.gravity != topRight && lp.gravity != topEnd) return false
        if (lp.width != ViewGroup.LayoutParams.WRAP_CONTENT ||
            lp.height != ViewGroup.LayoutParams.WRAP_CONTENT
        ) return false
        if (this !is LinearLayout) return false
        return allViews.any { it is TextView }
    }

    private fun View.chatRecycler(): View? {
        val cached = chatListRecyclers[this]
        cached?.takeIf {
            it.isAttachedToWindow && it.findAncestorChatLayout() === this
        }?.let {
            chatListRecyclerLayouts[it] = this
            chatListTopOffsets[it] = it.offsetTopIn(this)
            return it
        }
        val listHost = allViews.firstOrNull {
            it.javaClass.name == "com.tencent.mm.ui.chatting.view.MMChattingListView"
        }
        val found = listHost?.allViews?.firstOrNull { it.isChatRecycler() }
        if (found != null) {
            if (cached !== found) cached?.let(::retireChatListRecycler)
            chatListRecyclers[this] = found
            chatListRecyclerLayouts[found] = this
            chatListTopOffsets[found] = found.offsetTopIn(this)
        } else {
            cached?.let(::retireChatListRecycler)
            chatListRecyclers.remove(this)
            if (lookupWarned.put(this, true) == null) {
            }
        }
        return found
    }

    private fun retireChatListRecycler(recycler: View) {
        val base = chatListBasePaddings[recycler]
        if (activeOnMain() && base != null && recycler.paddingTop == chatListAppliedPaddings[recycler]) {
            setTopPadding(recycler, base)
        }
        chatListRecyclerLayouts.remove(recycler)
        chatListTopOffsets.remove(recycler)
        chatListBasePaddings.remove(recycler)
        chatListAppliedPaddings.remove(recycler)
    }

    private fun View.isChatRecycler(): Boolean {
        val name = javaClass.name
        if (name == "com.tencent.mm.pluginsdk.ui.tools.ScrollControlRecyclerView" ||
            name == "com.tencent.mm.pluginsdk.ui.tools.ChattingRecyclerView"
        ) {
            return true
        }
        return targets.recyclerClass.isInstance(this)
    }

    private fun scheduleAllLayouts(flags: Int) {
        layoutTrackers.keys.toList().forEach { layout ->
            if (layoutTrackers[layout]?.active == true) scheduleReconcile(layout, flags)
        }
    }

    private fun disposeTracker(layout: View) {
        FloatingGroupStatisticsBridge.beforeHeaderChange(layout)
        FloatingChromeFill.remove(fillOwner, layout)
        retireHeaderVisual(layout, includeNotices = true)
        removeSeparatedHeader(layout)
        statusBarPreDraws[layout]?.let { listener ->
            val observer = statusBarObservers[layout]?.get()
            if (observer?.isAlive == true) observer.removeOnPreDrawListener(listener)
            else layout.viewTreeObserver.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
            statusBarPreDraws.remove(layout)
            statusBarObservers.remove(layout)
        }
        statusBarOffsets.remove(layout)
        val tracker = layoutTrackers[layout] ?: return
        tracker.active = false
        tracker.oneShotPreDraw?.let { listener ->
            tracker.observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(listener)
        }
        tracker.reparentRunnable?.let(layout::removeCallbacks)
        tracker.observedViews.keys.toList().forEach { unobserveTrackedView(tracker, it) }
        tracker.pendingFlags = 0
        tracker.observer = null
        tracker.oneShotPreDraw = null
        tracker.reparentRunnable = null
        layoutTrackers.remove(layout)
        for (index in reparents.indices.reversed()) {
            val change = reparents[index]
            if (change.parent.get() === layout) {
                restoreReparent(change)
                reparents.removeAt(index)
            }
        }
        statusBarWrappers.remove(layout)?.let { wrapper ->
            if (statusBarWrappers.values.none { it === wrapper }) releaseStatusWrapper(wrapper)
        }
        standaloneBodies.remove(layout)
        layoutWindows.remove(layout)
        newMsgChipViews.remove(layout)

        val header = headerViews.remove(layout)
        val recycler = chatListRecyclers.remove(layout)
        val group = tipsBarGroups.remove(layout)
        group?.let { tipsBarGroupLayouts.remove(it) }
        headerTopOffsets.remove(layout)
        chatContents.remove(layout)
        quickSelectUpViews.remove(layout)
        contentHosts.remove(layout)
        overlayCardBottoms.remove(layout)
        windowBarHeaders.remove(layout)
        reparentBlocked.remove(layout)
        lookupWarned.remove(layout)
        header?.let {
            windowBarOverlays.remove(it)
            headerStyles.remove(it)
        }
        recycler?.let(::retireChatListRecycler)
        group?.let { clearTipsGroupCaches(it, tipsBarRecyclers[it]) }
    }

    private fun clearTipsGroupCaches(group: View, recycler: View?) {
        recycler?.let { retireTipsRecycler(group, it) }
        val body = tipsBarCardBodies.remove(group)
        tipsBarBadges.remove(group)?.let { hideTipsBarBadge(group, it) }
        dimWarned.remove(group)
        tipsBarDims.remove(group)
        tipsBarStyles.remove(group)
        tipsBarBodyWarned.remove(group)
        tipsBarOverlapRects.remove(group)
        tipsBarDividers.remove(group)
        tipsBarHandles.remove(group)
        tipsBarDividerColors.remove(group)
        tipsBarPlaceholders.remove(group)
        tipsBarEffectiveHeights.remove(group)
        body?.let { tipsBarBodyOutlineHeights.remove(it) }
        tipsBarCardOutlineHeights.remove(group)
        tipsBarFoldHeights.remove(group)
    }

    private fun retireTipsRecycler(group: View, recycler: View) {
        if (tipsBarRecyclers[group] === recycler) tipsBarRecyclers.remove(group)
        tipsBarBadges[group]?.let { hideTipsBarBadge(group, it) }
        tipsBarGroupLayouts[group]?.let { layout ->
            layoutTrackers[layout]?.let { unobserveTrackedView(it, recycler) }
        }
        tipsBarRowHooks.remove(recycler)
        decorations[recycler]?.let { restoreDecoration(it); decorations.remove(recycler) }
        tipsBarOffsetsRemoved.remove(recycler)
        val rows = HashSet<View>()
        tipsBarRowRecyclers.entries
            .filter { it.value === recycler }
            .forEach { rows.add(it.key) }
        rows.forEach { row ->
            tipsBarRowDividers.remove(row)?.let((row as ViewGroup).overlay::remove)
            tipsBarRowOriginalLineMargins.remove(row)?.let { margins ->
                if (activeOnMain() && row.isPinnedTipsRow()) {
                    val line = (row as FrameLayout).getChildAt(0) as LinearLayout
                    val lp = line.layoutParams as ViewGroup.MarginLayoutParams
                    val gap = (4 * row.resources.displayMetrics.density).toInt()
                    if (lp.topMargin == margins[0] + gap && lp.bottomMargin == margins[1] + gap) {
                        setMargins(line, top = margins[0], bottom = margins[1])
                    }
                }
            }
            tipsBarRowRecyclers.remove(row)
        }
    }

    override fun close() {
        closed = true // Invalidate hook/listener/runnable work before scheduling any UI release.
        statisticsGeometry?.retiring()
        if (cleanupComplete()) return
        if (Looper.myLooper() == Looper.getMainLooper()) cleanup() else synchronized(this) {
            if (!cleanupQueued) {
                cleanupQueued = true
                if (!main.post {
                    synchronized(this) { cleanupQueued = false }
                    cleanup()
                }) cleanupQueued = false
            }
        }
    }

    /** Failure in one release never discards other records or marks cleanup complete. */
    private fun cleanup() {
        FloatingChromeFill.remove(fillOwner)
        var failed = false
        fun release(action: () -> Unit) { try { action() } catch (_: Throwable) { failed = true } }
        if (!cleanupFinished) {
            main.removeCallbacksAndMessages(null)
            headerVisualSlots.toList().forEach { slot -> release { retireHeaderVisual(slot, false) } }
            layoutTrackers.keys.toList().forEach { layout -> release { disposeTracker(layout) } }
            separatedHeaderStates.values.toList().forEach { state -> release { disposeSeparatedHeader(state, false) } }
            convBoxPreDraws.keys.toList().forEach { root -> release { removeConvBoxPreDraw(root) } }
            statusBarPreDraws.keys.toList().forEach { layout -> release {
                val listener = statusBarPreDraws[layout]
                val observer = statusBarObservers[layout]?.get()
                if (listener != null && observer?.isAlive == true) observer.removeOnPreDrawListener(listener)
                statusBarPreDraws.remove(layout); statusBarObservers.remove(layout)
            } }
            layoutAttachListeners.entries.toList().forEach { (layout, listener) -> release {
                layout.removeOnAttachStateChangeListener(listener)
                layoutAttachListeners.remove(layout)
            } }
            tipsGroupAttachListeners.entries.toList().forEach { (group, listener) -> release {
                group.removeOnAttachStateChangeListener(listener)
                tipsGroupAttachListeners.remove(group)
            } }
            tipsBarBadges.entries.toList().forEach { (group, badge) -> release {
                hideTipsBarBadge(group, badge)
                tipsBarBadges.remove(group)
            } }
            tipsBarRowDividers.entries.toList().forEach { (row, divider) -> release {
                (row as? ViewGroup)?.overlay?.remove(divider)
                tipsBarRowDividers.remove(row)
            } }
            decorations.entries.toList().forEach { (recycler, change) -> release {
                restoreDecoration(change)
                decorations.remove(recycler)
            } }
            for (index in reparents.indices.reversed()) release {
                restoreReparent(reparents[index])
                reparents.removeAt(index)
            }
            for (index in fields.indices.reversed()) release {
                val change = fields[index]
                val view = change.view.get()
                if (view != null && change.field.get(view) == change.applied) {
                    if (change.setter != null) change.setter.invoke(view, change.original)
                    else change.field.set(view, change.original)
                }
                fields.removeAt(index)
            }
            for (index in statusColors.indices.reversed()) release {
                val change = statusColors[index]
                restoreStatusChrome(change)
                statusColors.removeAt(index)
            }
            if (!failed) {
                layoutTrackers.clear(); headerViews.clear(); headerTopOffsets.clear()
                chatListRecyclers.clear(); chatListRecyclerLayouts.clear(); chatListTopOffsets.clear()
                chatContents.clear(); quickSelectUpViews.clear(); newMsgChipViews.clear(); contentHosts.clear(); overlayCardBottoms.clear()
                tipsBarGroups.clear(); tipsBarGroupLayouts.clear(); windowBarOverlays.clear(); windowBarHeaders.clear()
                dimWarned.clear(); tipsBarDims.clear(); tipsBarRecyclers.clear(); tipsBarStyles.clear(); tipsBarCardBodies.clear()
                tipsBarBodyWarned.clear(); tipsBarOverlapRects.clear(); tipsBarDividers.clear(); tipsBarHandles.clear()
                tipsBarDividerColors.clear(); tipsBarRowHooks.clear(); tipsBarBadgeRows.clear(); tipsBarBadgeTexts.clear()
                tipsBarBadgeTextPaddings.clear(); tipsBarRowRecyclers.clear(); tipsBarRowOriginalLineMargins.clear()
                tipsBarPlaceholders.clear(); tipsBarOffsetsRemoved.clear(); tipsBarAdapterHooked.clear()
                tipsBarAdapterGroupFields.clear(); animationGroupFields.clear(); tipsBarEffectiveHeights.clear()
                tipsBarBodyOutlineHeights.clear(); tipsBarCardOutlineHeights.clear(); tipsBarFoldHeights.clear()
                chatListBasePaddings.clear(); chatListAppliedPaddings.clear(); reparentBlocked.clear(); lookupWarned.clear()
                headerStyles.clear(); cardOutlines.clear(); separatedHeaderWarned.clear(); statusBarOffsets.clear()
                edgeToEdgeApplied.clear(); statusBarWrappers.clear()
                standaloneBodies.clear(); layoutWindows.clear(); visuals.close()
                cleanupFinished = true
            }
        }
        // The ledger batches its own releases. Its completion remains part of this owner's contract.
        release { mutations.close() }
    }

    override fun cleanupComplete(): Boolean {
        if (!cleanupFinished || headerVisualSlots.isNotEmpty() || !mutations.cleanupComplete()) return false
        // Keep geometry retired until the last asynchronous property restore actually exits.
        statisticsGeometry?.close()
        statisticsGeometry = null
        return true
    }

}
