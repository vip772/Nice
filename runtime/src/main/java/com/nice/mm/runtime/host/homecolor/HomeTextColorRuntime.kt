package com.nice.mm.runtime.host.homecolor
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.res.ColorStateList
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.os.Looper
import android.text.Layout
import android.util.LruCache
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.CompoundButton
import android.widget.EditText
import android.widget.TextView
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.core.feature.HomeTextColorSettings as S
import com.nice.mm.core.lifecycle.DeferredCleanup
import com.nice.mm.core.host.HostCapability
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.message.KavaReflector
import com.nice.mm.runtime.host.message.MessageConcurrentMap
import com.nice.mm.runtime.host.message.messageConcurrentSet
import com.nice.mm.runtime.host.monet.MonetServices
import com.nice.mm.runtime.host.monet.MonetUiTheme
import com.nice.mm.runtime.platform.HostRecoverySignals
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Collections

/** Homepage renderer; native selection rules stay separate from Nice ownership and installation. */
class HomeTextColorRuntime private constructor(
    private val context: FeatureContext,
    private val application: Application,
    private val resources: HomeTextColorResources
) : DeferredCleanup {
    @Volatile private var destroyed = false
    @Volatile private var cleaned = false
    private fun active() = !destroyed && context.isActive()
    private val config = ColorConfig(context.setting(S.ENABLED),
        HomeColorSpec.parse(context.setting(S.TITLE_COLOR)), HomeColorSpec.parse(context.setting(S.SUBTITLE_COLOR)))
    private val trackedRows = Collections.synchronizedMap(HomeColorWeakMap<View, RowKind>(256))
    private val deferredConversationRows = Collections.synchronizedMap(HomeColorWeakMap<View, Boolean>(256))
    private val modernConversationRows = Collections.synchronizedMap(HomeColorWeakMap<Any, WeakReference<View>>(256))
    private val trackedFixedViews = Collections.synchronizedMap(HomeColorWeakMap<View, Boolean>(128))
    // Weak keys and scalar values; no value points back to its key or Activity.
    private val appliedOwners = Collections.synchronizedMap(HomeColorWeakMap<View, Boolean>(512))
    private var modernFieldCount = 0
    private val modernHolderViewFields = MessageConcurrentMap<Class<*>, List<Field>>()
    private val neatClassCache = MessageConcurrentMap<Class<*>, Boolean>()
    private val noMeasuredClassCache = MessageConcurrentMap<Class<*>, Boolean>()
    private val noMeasuredAccessCache = MessageConcurrentMap<Class<*>, NoMeasuredTextAccess>()
    private val noMeasuredAccessMisses = messageConcurrentSet<Class<*>>()
    private val wrappedTextMethodCache = MessageConcurrentMap<Class<*>, Method>()
    private val wrappedTextMethodMisses = messageConcurrentSet<Class<*>>()
    private val holderRootFieldCache = MessageConcurrentMap<Class<*>, Field>()
    private val holderRootFieldMisses = messageConcurrentSet<Class<*>>()
    private val viewResourceNameCache = MessageConcurrentMap<Int, String>()
    private val viewResourceNameMisses = messageConcurrentSet<Int>()
    private val neatTextMethodCache = MessageConcurrentMap<Class<*>, Method>()
    private val neatTextMethodMisses = messageConcurrentSet<Class<*>>()
    private val neatColorMethodCache = MessageConcurrentMap<Class<*>, Method>()
    private val neatColorMethodMisses = messageConcurrentSet<Class<*>>()
    private val gradientCache = LruCache<GradientKey, LinearGradient>(GRADIENT_CACHE_SIZE)
    private val colorStateCache = LruCache<Int, ColorStateList>(COLOR_STATE_CACHE_SIZE)
    private fun safe(action: () -> Unit) {
        try { if (active()) action() } catch (error: Throwable) {
            context.report(error)
            context.abortInstallation()
        }
    }
    private fun wrapping(method: Method, before: (FeatureInvocation) -> Unit = {},
                         after: (FeatureInvocation, Any?) -> Unit) {
        context.modify(method) { call ->
            if (Looper.myLooper() != Looper.getMainLooper()) return@modify call.proceed()
            safe { before(call) }
            val result = call.proceed() // native exceptions propagate unchanged; no success callback on failure.
            safe { after(call, result) }
            result
        }
    }
    private fun adapter(method: Method, kind: RowKind) = wrapping(method,
        before = { call -> (call.argument(1) as? View)?.let { deferredConversationRows.remove(it); restoreRow(it) } },
        after = { call, result -> (result as? View)?.let { row ->
            if (row !== call.argument(1)) restoreRow(row)
            applyBoundRow(row, kind)
        } })
    private var catchUpPending = true
    private var replayAdapters: List<Pair<Class<*>, RowKind>> = emptyList()
    private fun start() {
        val targets = HomeTextColorTargets(application.classLoader, context.hostProfile())
        replayAdapters = listOf(targets.conversation.declaringClass to RowKind.CONVERSATION,
            targets.contacts.declaringClass to RowKind.CONTACTS, targets.preference.declaringClass to RowKind.PREFERENCE)
        adapter(targets.conversation, RowKind.CONVERSATION)
        adapter(targets.contacts, RowKind.CONTACTS)
        adapter(targets.preference, RowKind.PREFERENCE)
        context.after(targets.holder) { call -> safe {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                val holder = call.argument(0)
                val row = call.argument(1) as? View
                if (holder != null && row != null) modernConversationRows[holder] = WeakReference(row)
            }
        } }
        wrapping(targets.modernBind,
            before = { call -> call.argument(1)?.let(::modernConversationRow)?.let {
                deferredConversationRows.remove(it); restoreRow(it)
            } },
            after = { call, _ -> call.argument(1)?.let(::modernConversationRow)?.let {
                applyBoundRow(it, RowKind.CONVERSATION)
            } })
        wrapping(targets.factory) { call, result ->
            val view = result as? View
            if (view != null && viewAnchor(view) in FIXED_CONTACT_ENTRY_ANCHORS) {
                val creationContext = call.argument(1) as? Context
                if (isContactsPage(view.context) || isContactsPage(creationContext) ||
                    isLauncherPage(view.context) || isLauncherPage(creationContext)) applyFixedContactEntry(view)
            }
        }
        for (method in targets.recycler) wrapping(method,
            before = { call -> findRootView(call.argument(0))?.let {
                deferredConversationRows.remove(it); restoreRow(it)
            } },
            after = { call, _ -> findRootView(call.argument(0))?.let { root ->
                val kind = resolveRecyclerRowKind(root)
                if (kind == null) trackedRows.remove(root) else applyBoundRow(root, kind)
            } })
        // Nice reinstalls a generation after configuration changes. Replay existing native rows once,
        // including contacts/preferences whose source runtime kept in its preference listener.
        com.nice.mm.runtime.platform.FeatureUi.observeResumes(context) { call -> safe {
            catchUp(call.receiver() as? Activity)
        } }
        resources.post("visible-conversations") { catchUp(HostRecoverySignals.resumedActivity()) }
    }
    private fun catchUp(activity: Activity?) {
        if (!catchUpPending || !active() || activity == null || activity.isFinishing || activity.isDestroyed ||
            (!isLauncherPage(activity) && !isContactsPage(activity))) return
        val root = activity.window?.decorView ?: return
        catchUpPending = false
        replayVisibleTree(root, Traversal(), 0)
    }
    /** One bounded lifecycle replay, using the same native adapter/row classifiers as normal binding. */
    private fun replayVisibleTree(view: View, budget: Traversal, depth: Int) {
        budget.enter(depth)
        if (view.visibility != View.VISIBLE) return
        if (view is android.widget.ListView) {
            var adapter = view.adapter
            while (adapter is android.widget.HeaderViewListAdapter) adapter = adapter.wrappedAdapter
            val kind = replayAdapters.firstOrNull { it.first.isInstance(adapter) }?.second
            if (kind != null) {
                for (index in 0 until view.childCount) {
                    budget.enter(depth + 1)
                    val position = view.firstVisiblePosition + index
                    if (position >= view.headerViewsCount && position < view.count - view.footerViewsCount) {
                        val row = view.getChildAt(index)
                        restoreRow(row)
                        applyBoundRow(row, kind)
                    }
                }
                return
            }
        }
        if (view.parent is android.widget.AdapterView<*> ||
            view.parent?.javaClass?.name?.startsWith("androidx.recyclerview.widget.") == true) {
            resolveRecyclerRowKind(view)?.let { kind ->
                restoreRow(view)
                applyBoundRow(view, kind)
                return
            }
        }
        if (viewAnchor(view) in FIXED_CONTACT_ENTRY_ANCHORS) applyFixedContactEntry(view)
        if (view is ViewGroup) for (index in 0 until view.childCount)
            replayVisibleTree(view.getChildAt(index), budget, depth + 1)
    }
    private fun modernConversationRow(holder: Any): View? {
        modernConversationRows[holder]?.get()?.takeIf { it.tag === holder }?.let { return it }
        val fields = modernHolderViewFields.getOrPut(holder.javaClass) {
            val result = ArrayList<Field>()
            var type: Class<*>? = holder.javaClass
            while (type != null && type != Any::class.java) {
                result += KavaReflector.declaredFields(type).filter {
                    !Modifier.isStatic(it.modifiers) && View::class.java.isAssignableFrom(it.type)
                }
                type = type.superclass
            }
            check(result.size <= 64 && modernFieldCount + result.size <= 1024) { "Homepage holder field capacity" }
            modernFieldCount += result.size
            result
        }
        for (field in fields) {
            var view = KavaReflector.readField(field, holder) as? View ?: continue
            var depth = 0
            while (depth++ < 12) {
                if (view.tag === holder) {
                    modernConversationRows[holder] = WeakReference(view)
                    return view
                }
                view = view.parent as? View ?: break
            }
        }
        return null
    }
    private fun applyFixedContactEntry(view: View) {
        val anchor = viewAnchor(view)
        if (anchor !in FIXED_CONTACT_ENTRY_ANCHORS) return
        if (!isNeatTextView(view) && !isNoMeasuredTextView(view) && view !is TextView) return
        if (anchor in AMBIGUOUS_FIXED_CONTACT_ENTRY_ANCHORS) {
            resources.post(view, "contact-owner") { view ->
                if (destroyed || !hasContactOwner(view)) return@post
                trackAndApplyFixedContactEntry(view)
            }
            return
        }
        trackAndApplyFixedContactEntry(view)
    }
    private fun trackAndApplyFixedContactEntry(view: View) {
        trackedFixedViews[view] = true
        applyFixedContactEntryColor(view)
        resources.post(view, "contact-header") { view ->
            if (destroyed || !trackedFixedViews.containsKey(view)) return@post
            applyFixedContactHeader(findFixedContactHeaderRoot(view))
        }
    }
    private fun hasContactOwner(view: View): Boolean {
        var current: View? = view
        repeat(MAX_FIXED_HEADER_ANCESTORS) {
            if (current?.javaClass?.name?.startsWith(OWNER_CONTACTS) == true) return true
            current = current?.parent as? View ?: return false
        }
        return false
    }
    private fun findFixedContactHeaderRoot(anchor: View): View {
        var root = anchor
        repeat(MAX_FIXED_HEADER_ANCESTORS) {
            val parent = root.parent as? View ?: return root
            if (parent.javaClass.name.contains("RecyclerView")) return root
            root = parent
        }
        return root
    }
    private fun applyFixedContactHeader(root: View) = applyFixedContactHeader(root, root, Traversal(), 0)
    private fun applyFixedContactHeader(view: View, headerRoot: View, budget: Traversal, depth: Int) {
        budget.enter(depth)
        if (isFixedContactTitle(view, headerRoot)) {
            trackedFixedViews[view] = true
            applyFixedContactEntryColor(view)
        }
        if (view is ViewGroup) for (index in 0 until view.childCount)
            applyFixedContactHeader(view.getChildAt(index), headerRoot, budget, depth + 1)
    }
    private fun isFixedContactTitle(view: View, headerRoot: View): Boolean {
        if (!isNeatTextView(view) && !isNoMeasuredTextView(view) && view !is TextView) return false
        val anchor = viewAnchor(view)
        if (anchor in AMBIGUOUS_FIXED_CONTACT_ENTRY_ANCHORS) return hasContactOwner(view)
        if (anchor in FIXED_CONTACT_ENTRY_ANCHORS) return true
        var current = view.parent as? View
        while (current != null) {
            if (viewAnchor(current) in OFFICIAL_CONTACT_ENTRY_CONTAINERS) return true
            if (current === headerRoot) break
            current = current.parent as? View
        }
        return false
    }
    private fun applyFixedContactEntryColor(view: View) {
        val spec = config.takeIf { it.enabled }?.title
        if (spec == null) {
            restoreOwner(view)
            return
        }
        val candidate = createCandidate(view, view, allowBlank = true) ?: return
        applyColor(candidate, spec)
    }
    private fun findRootView(holder: Any?): View? {
        if (holder == null) return null
        if (holderRootFieldMisses.contains(holder.javaClass)) return null
        val field = holderRootFieldCache[holder.javaClass] ?: run {
            // Same named-first lookup as the source, cached once per holder class.
            val named = KavaReflector.findFieldRecursive(holder.javaClass, "itemView")
            if (named != null) {
                holderRootFieldCache.putIfAbsentIfAvailable(holder.javaClass, named)
                return@run named
            }
            var current: Class<*>? = holder.javaClass
            var found: Field? = null
            while (current != null && current != Any::class.java) {
                found = KavaReflector.declaredFields(current).firstOrNull {
                    it.name == "itemView" || it.type == View::class.java
                }
                if (found != null) break
                current = current.superclass
            }
            if (found == null) holderRootFieldMisses.add(holder.javaClass)
            found?.also { holderRootFieldCache.putIfAbsentIfAvailable(holder.javaClass, it) }
        }
        return field?.let { KavaReflector.readField(it, holder) as? View }
    }
    private fun resolveRecyclerRowKind(row: View): RowKind? {
        val anchors = recyclerAnchorMask(row)
        if (anchors and ANCHOR_MASK_CONVERSATION == ANCHOR_MASK_CONVERSATION) {
            return RowKind.CONVERSATION
        }
        if (isContactsPage(row.context)) return RowKind.CONTACTS
        if (isLauncherPage(row.context) &&
            anchors and ANCHOR_MASK_CONTACTS == ANCHOR_MASK_CONTACTS
        ) {
            return RowKind.CONTACTS
        }
        return null
    }
    private fun recyclerAnchorMask(view: View): Int = recyclerAnchorMask(view, Traversal(), 0)
    private fun recyclerAnchorMask(view: View, budget: Traversal, depth: Int): Int {
        budget.enter(depth)
        val anchor = viewAnchor(view)
        var result = 0
        if (anchor in TITLE_ANCHORS) result = result or ANCHOR_MASK_CONVERSATION_TITLE
        if (anchor in SUBTITLE_ANCHORS) result = result or ANCHOR_MASK_CONVERSATION_SUBTITLE
        if (anchor in TIME_ANCHORS) result = result or ANCHOR_MASK_CONVERSATION_TIME
        if (anchor in CONTACT_TITLE_ANCHORS) result = result or ANCHOR_MASK_CONTACT_TITLE
        if (anchor in CONTACT_SUBTITLE_ANCHORS) result = result or ANCHOR_MASK_CONTACT_SUBTITLE
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                result = result or recyclerAnchorMask(view.getChildAt(index), budget, depth + 1)
                if (result and ANCHOR_MASK_CONVERSATION == ANCHOR_MASK_CONVERSATION ||
                    result and ANCHOR_MASK_CONTACTS == ANCHOR_MASK_CONTACTS
                ) return result
            }
        }
        return result
    }
    private fun isLauncherPage(context: Context?): Boolean {
        var current: Context? = context
        while (current != null) {
            val name = current.javaClass.name
            if (name == "com.tencent.mm.ui.LauncherUI" || name == "com.tencent.mm.ui.HomeUI") {
                return true
            }
            val base = (current as? ContextWrapper)?.baseContext ?: break
            if (base === current) break
            current = base
        }
        return false
    }
    private fun isContactsPage(context: Context?): Boolean {
        var current: Context? = context
        while (current != null) {
            val name = current.javaClass.name
            if (name.startsWith("com.tencent.mm.ui.contact.") ||
                name.contains("AddressUI") ||
                name.contains("ContactListUI")
            ) return true
            val base = (current as? ContextWrapper)?.baseContext ?: break
            if (base === current) break
            current = base
        }
        return context is Activity && context.javaClass.name.contains("contact", ignoreCase = true)
    }
    private fun applyBoundRow(
        row: View,
        kind: RowKind,
        scheduleDeferredConversationRefresh: Boolean = true
    ) {
        if (kind == RowKind.PREFERENCE &&
            (!isLauncherPage(row.context) || isExcludedPreferencePage(row))
        ) {
            restoreRow(row)
            trackedRows.remove(row)
            return
        }
        trackedRows[row] = kind
        val snapshot = config
        if (!snapshot.enabled || (snapshot.title == null && snapshot.subtitle == null)) return

        val candidates = collectCandidates(row)
        if (candidates.isEmpty()) {
            if (kind == RowKind.CONVERSATION && scheduleDeferredConversationRefresh) {
                scheduleConversationRefresh(row, kind)
            }
            return
        }
        val targets = resolveTargets(row, kind, candidates)
        if (targets.isEmpty()) {
            if (kind == RowKind.CONVERSATION && scheduleDeferredConversationRefresh) {
                scheduleConversationRefresh(row, kind)
            }
            return
        }

        val appliedOwners = ArrayList<View>(targets.size)
        targets.forEach { target ->
            val spec = when (target.role) {
                TextRole.TITLE -> snapshot.title
                TextRole.SUBTITLE -> snapshot.subtitle
            } ?: return@forEach
            if (applyColor(target.candidate, spec)) {
                appliedOwners += target.candidate.owner
            }
        }
        if (appliedOwners.isNotEmpty()) {
            row.setTag(
                TAG_ROW,
                RowState(appliedOwners)
            )
        }
        if (kind == RowKind.CONVERSATION && scheduleDeferredConversationRefresh) {
            scheduleConversationRefresh(row, kind)
        }
    }
    private fun scheduleConversationRefresh(row: View, kind: RowKind) {
        synchronized(deferredConversationRows) {
            if (deferredConversationRows.containsKey(row)) return
            deferredConversationRows[row] = true
        }
        resources.post(row, "conversation") { row ->
            deferredConversationRows.remove(row)
            if (destroyed || trackedRows[row] != kind) return@post
            if (conversationColorsIntact(row)) return@post
            restoreRow(row)
            applyBoundRow(row, kind, scheduleDeferredConversationRefresh = false)
        }
    }
    // A row may acquire new targets after binding. Recheck selection even when all old
    // views still look current. Wrapper setters have extra state, so replay those in full.
    private fun conversationColorsIntact(row: View): Boolean {
        val owners = (row.getTag(TAG_ROW) as? RowState)?.owners ?: return false
        for (owner in owners) {
            if (owner !is TextView || isNeatTextView(owner) || isNoMeasuredTextView(owner)) return false
        }
        val targets = resolveTargets(row, RowKind.CONVERSATION, collectCandidates(row))
        var index = 0
        for (target in targets) {
            val spec = (if (target.role == TextRole.TITLE) config.title else config.subtitle) ?: continue
            val candidate = target.candidate
            val view = candidate.textView ?: return false
            if (candidate.owner !== view || owners.getOrNull(index++) !== view) return false
            val state = view.getTag(TAG_STATE) as? AppliedState ?: return false
            if (state.textView !== view || state.paint !== view.paint ||
                !MonetUiTheme.isForegroundProtected(view) ||
                state.appliedColors !== colorStateCache.get(spec.startColor) ||
                view.textColors !== state.appliedColors || view.currentTextColor != spec.startColor ||
                view.paint.shader !== state.appliedShader) return false
            if (spec.isGradient || state.originalShader != null) {
                val shader = state.appliedShader ?: return false
                val width = textWidth(view, view, candidate.text, state.paint)
                if (gradientCache.get(GradientKey(spec.startColor, spec.endColor, width.toBits())) !== shader)
                    return false
            } else if (state.appliedShader != null) return false
        }
        return index == owners.size
    }

    private fun restoreRow(row: View) {
        val state = row.getTag(TAG_ROW) as? RowState ?: return
        var failure: Throwable? = null
        state.owners.forEach { owner ->
            try { restoreOwner(owner) } catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
        row.setTag(TAG_ROW, null)
    }
    private fun collectCandidates(row: View): List<TextCandidate> {
        val result = ArrayList<TextCandidate>(6)
        collectCandidates(row, row, result, Traversal(), 0)
        return result
    }
    private fun collectCandidates(view: View, row: View, result: MutableList<TextCandidate>, budget: Traversal, depth: Int) {
        budget.enter(depth)
        if (view.visibility != View.VISIBLE) return
        if (isNeatTextView(view) || isNoMeasuredTextView(view)) {
            createCandidate(view, row)?.let { budget.text(it.text.length); result.add(it) }
            return
        }
        if (view is TextView) {
            createCandidate(view, row)?.let { budget.text(it.text.length); result.add(it) }
            return
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                collectCandidates(view.getChildAt(index), row, result, budget, depth + 1)
            }
        }
    }
    private fun createCandidate(
        owner: View,
        row: View,
        allowBlank: Boolean = false
    ): TextCandidate? {
        val textView = targetTextView(owner)
        if (textView == null && !isNoMeasuredTextView(owner)) return null
        if (textView is EditText || textView is Button || textView is CompoundButton) return null
        val rendered = renderedText(owner, textView)
        if (rendered.isBlank() && !allowBlank) return null
        val textSize = textSize(owner, textView) ?: return null
        check(rendered.length <= MAX_TEXT_CHARS) { "Homepage text capacity" }
        val text = rendered.toString()
        val position = relativePosition(owner, row)
        return TextCandidate(
            owner = owner,
            textView = textView,
            text = text,
            textSize = textSize,
            left = (position shr 32).toInt(),
            top = position.toInt(),
            hasBackground = owner.background != null || (textView !== owner && textView?.background != null),
            isNoMeasured = isNoMeasuredTextView(owner)
        )
    }
    private fun resolveTargets(
        row: View,
        kind: RowKind,
        candidates: List<TextCandidate>
    ): List<Target> {
        val usable = candidates.filterNot { isBadge(it) }
        if (usable.isEmpty()) return emptyList()
        val title = when (kind) {
            RowKind.CONVERSATION -> resolveConversationTitle(row, usable)
            RowKind.CONTACTS -> resolveContactTitle(usable)
            RowKind.PREFERENCE -> resolvePreferenceTitle(usable)
        } ?: return emptyList()

        val targets = ArrayList<Target>(3)
        targets += Target(title, TextRole.TITLE)
        when (kind) {
            RowKind.CONVERSATION -> resolveConversationSubtitles(row, title, usable)
                .forEach { targets += Target(it, TextRole.SUBTITLE) }
            RowKind.CONTACTS -> {
                resolveContactSubtitle(title, usable)
                    ?.let { targets += Target(it, TextRole.SUBTITLE) }
                findAnchoredCandidate(usable, CONTACT_SECTION_ANCHORS)
                    ?.takeIf { section -> targets.none { it.candidate.owner === section.owner } }
                    ?.let { targets += Target(it, TextRole.TITLE) }
            }
            RowKind.PREFERENCE -> resolvePreferenceSubtitles(row, title, usable)
                .forEach { targets += Target(it, TextRole.SUBTITLE) }
        }
        return targets
    }
    private fun resolveConversationTitle(row: View, candidates: List<TextCandidate>): TextCandidate? {
        findAnchoredCandidate(candidates, TITLE_ANCHORS)?.let { return it }
        val maxSize = candidates.maxOfOrNull { it.textSize } ?: return null
        return candidates.asSequence()
            .filterNot { isLikelyTime(row, it, maxSize) }
            .maxWithOrNull(
                compareBy<TextCandidate> { if (it.isNoMeasured) 1 else 0 }
                    .thenBy { it.textSize }
                    .thenBy { -it.left }
                    .thenBy { -it.top }
            )
    }
    private fun resolveConversationSubtitles(
        row: View,
        title: TextCandidate,
        candidates: List<TextCandidate>
    ): List<TextCandidate> {
        val summary = findAnchoredCandidate(candidates, SUBTITLE_ANCHORS)?.takeUnless { it.owner === title.owner }
        val clock = findAnchoredCandidate(candidates, TIME_ANCHORS)?.takeUnless { it.owner === title.owner }
        if (summary != null || clock != null) return distinctSubtitles(summary, clock)

        val possible = candidates.asSequence()
            .filter { it.owner !== title.owner }
            .filter {
                it.textSize < title.textSize - SIZE_EPSILON ||
                    it.top > title.top ||
                    isLikelyTime(row, it, title.textSize)
            }
            .toList()
        val subtitle = possible.asSequence()
            .filterNot { isLikelyTime(row, it, title.textSize) }
            .maxWithOrNull(
                compareBy<TextCandidate> { if (it.top > title.top) 1 else 0 }
                    .thenBy { if (kotlin.math.abs(it.left - title.left) <= title.textSize * 2f) 1 else 0 }
                .thenBy { if (it.isNoMeasured) 1 else 0 }
                .thenBy { it.textSize }
            )
        val time = possible.asSequence()
            .filter { isLikelyTime(row, it, title.textSize) }
            .maxWithOrNull(
                compareBy<TextCandidate> { if (it.left > title.left) 1 else 0 }
                    .thenBy { it.textSize }
            )
        return distinctSubtitles(subtitle, time)
    }
    private fun distinctSubtitles(summary: TextCandidate?, clock: TextCandidate?): List<TextCandidate> {
        if (summary == null) return listOfNotNull(clock)
        return if (clock == null || clock.owner == summary.owner) listOf(summary) else listOf(summary, clock)
    }
    private fun resolveContactTitle(candidates: List<TextCandidate>): TextCandidate? {
        findAnchoredCandidate(candidates, CONTACT_TITLE_ANCHORS)?.let { return it }
        val withoutHeaders = candidates.filterNot(::isContactSectionHeader)
            .ifEmpty { candidates }
        return withoutHeaders.maxWithOrNull(
            compareBy<TextCandidate> { if (it.isNoMeasured) 1 else 0 }
                .thenBy { it.textSize }
                .thenBy { -it.left }
                .thenBy { -it.top }
        )
    }
    private fun resolveContactSubtitle(
        title: TextCandidate,
        candidates: List<TextCandidate>
    ): TextCandidate? {
        findAnchoredCandidate(candidates, CONTACT_SUBTITLE_ANCHORS)
            ?.takeIf { it.owner !== title.owner }
            ?.let { return it }
        return candidates.asSequence()
            .filter { it.owner !== title.owner }
            .filterNot(::isContactSectionHeader)
            .filter { it.textSize < title.textSize - SIZE_EPSILON && it.top >= title.top }
            .maxWithOrNull(
                compareBy<TextCandidate> { if (it.top > title.top) 1 else 0 }
                    .thenBy { it.textSize }
                    .thenBy { -kotlin.math.abs(it.left - title.left) }
            )
    }
    private fun resolvePreferenceTitle(candidates: List<TextCandidate>): TextCandidate? {
        return candidates.maxWithOrNull(
            compareBy<TextCandidate> { it.textSize }
                .thenBy { -it.left }
                .thenBy { -it.top }
        )
    }
    private fun resolvePreferenceSubtitles(
        row: View,
        title: TextCandidate,
        candidates: List<TextCandidate>
    ): List<TextCandidate> {
        val rowWidth = row.width.coerceAtLeast(row.measuredWidth)
        return candidates.asSequence()
            .filter { it.owner !== title.owner }
            .filter {
                it.textSize < title.textSize - SIZE_EPSILON ||
                    it.top > title.top ||
                    (rowWidth > 0 && it.left > rowWidth / 2)
            }
            .sortedWith(
                compareByDescending<TextCandidate> { it.top > title.top }
                    .thenByDescending { it.textSize }
                    .thenBy { it.left }
            )
            .take(MAX_PREFERENCE_SUBTITLES)
            .toList()
    }
    private fun isBadge(candidate: TextCandidate): Boolean {
        if (!candidate.hasBackground || candidate.text.length > 4) return false
        return candidate.text.all { it.isDigit() || it == '+' || it == '·' || it == '•' }
    }
    private fun isContactSectionHeader(candidate: TextCandidate): Boolean {
        val text = candidate.text
        return text.length == 1 && (text[0] in 'A'..'Z' || text[0] == '#') && !candidate.isNoMeasured
    }
    private fun findAnchoredCandidate(
        candidates: List<TextCandidate>,
        anchors: Set<String>
    ): TextCandidate? {
        return candidates.firstOrNull { candidateAnchor(it.owner) in anchors }
    }
    private fun candidateAnchor(view: View): String? {
        return viewAnchor(view)
    }
    private fun viewAnchor(view: View): String? {
        (view.tag as? String)?.let { return it }
        if (view.id == View.NO_ID) return null
        viewResourceNameCache[view.id]?.let { return it }
        if (viewResourceNameMisses.contains(view.id)) return null
        val name = runCatching { view.resources.getResourceEntryName(view.id) }.getOrNull()
        if (name == null) {
            viewResourceNameMisses.add(view.id)
            return null
        }
        check(name.length <= 256) { "Homepage resource-name capacity" }
        viewResourceNameCache.putIfAbsentIfAvailable(view.id, name)
        return viewResourceNameCache[view.id] ?: name
    }
    private fun isLikelyTime(row: View, candidate: TextCandidate, primarySize: Float): Boolean {
        if (candidate.textSize >= primarySize - SIZE_EPSILON) return false
        val rowWidth = row.width.coerceAtLeast(row.measuredWidth)
        if (rowWidth > 0 && candidate.left >= rowWidth / 2) return true
        val text = candidate.text
        if (text == "刚刚" || text == "昨天" || text == "前天") return true
        if (text.startsWith("星期") || text.startsWith("周") ||
            text.startsWith("上午") || text.startsWith("下午")
        ) {
            return true
        }
        val colon = text.indexOf(':')
        return colon in 1 until text.lastIndex &&
            text.substring(0, colon).all(Char::isDigit) &&
            text.substring(colon + 1).all(Char::isDigit)
    }
    private fun relativePosition(view: View, row: View): Long {
        var left = 0
        var top = 0
        var current: View? = view
        while (current != null && current !== row) {
            left += current.left
            top += current.top
            current = current.parent as? View
        }
        return (left.toLong() shl 32) or (top.toLong() and 0xffffffffL)
    }
    private fun textWidth(owner: View, textView: TextView?, text: String, paint: Paint): Float {
        val layout = textLayout(owner, textView)
        if (layout != null && layout.lineCount > 0 && layout.text.toString() == text) {
            var width = 0f
            for (line in 0 until layout.lineCount) {
                width = width.coerceAtLeast(layout.getLineWidth(line))
            }
            if (width > 0f) return width
        }
        return paint.measureText(text)
    }
    private fun targetTextView(view: View): TextView? {
        if (!isNeatTextView(view)) return view as? TextView
        val clazz = view.javaClass
        val method = wrappedTextMethodCache[clazz] ?: run {
            if (wrappedTextMethodMisses.contains(clazz)) return view as? TextView
            KavaReflector.findCompatibleMethod(clazz, "getWrappedTextView")?.also {
                wrappedTextMethodCache.putIfAbsentIfAvailable(clazz, it)
            } ?: run {
                wrappedTextMethodMisses.add(clazz)
                return view as? TextView
            }
        }
        return KavaReflector.invoke(method, view) as? TextView ?: view as? TextView
    }
    private fun renderedText(owner: View, textView: TextView?): CharSequence {
        if (isNoMeasuredTextView(owner)) {
            val access = noMeasuredTextAccess(owner) ?: return ""
            return KavaReflector.invoke(access.getText, owner) as? CharSequence ?: ""
        }
        if (textView == null) return ""
        if (!isNeatTextView(owner)) return textView.text ?: ""
        val clazz = owner.javaClass
        val method = neatTextMethodCache[clazz] ?: run {
            if (neatTextMethodMisses.contains(clazz)) return textView.text ?: ""
            KavaReflector.findCompatibleMethod(clazz, "a")?.also {
                neatTextMethodCache.putIfAbsentIfAvailable(clazz, it)
            } ?: run {
                neatTextMethodMisses.add(clazz)
                return textView.text ?: ""
            }
        }
        return (KavaReflector.invoke(method, owner) as? CharSequence)
            ?.takeIf { it.isNotEmpty() }
            ?: textView.text
            ?: ""
    }
    private fun textColors(owner: View, textView: TextView?): ColorStateList? {
        if (isNoMeasuredTextView(owner)) {
            val access = noMeasuredTextAccess(owner) ?: return null
            return KavaReflector.invoke(access.getTextColors, owner) as? ColorStateList
        }
        return textView?.textColors
    }
    private fun textSize(owner: View, textView: TextView?): Float? {
        if (isNoMeasuredTextView(owner)) {
            val access = noMeasuredTextAccess(owner) ?: return null
            return (KavaReflector.invoke(access.getTextSize, owner) as? Number)?.toFloat()
        }
        return textView?.textSize
    }
    private fun textPaint(owner: View, textView: TextView?): Paint? {
        if (isNoMeasuredTextView(owner)) {
            val access = noMeasuredTextAccess(owner) ?: return null
            return KavaReflector.invoke(access.getPaint, owner) as? Paint
        }
        return textView?.paint
    }
    private fun textLayout(owner: View, textView: TextView?): Layout? {
        if (isNoMeasuredTextView(owner)) {
            val access = noMeasuredTextAccess(owner) ?: return null
            return KavaReflector.invoke(access.getLayout ?: return null, owner) as? Layout
        }
        return textView?.layout
    }
    private fun setTextColors(owner: View, textView: TextView?, colors: ColorStateList): Boolean {
        if (isNoMeasuredTextView(owner)) {
            val access = noMeasuredTextAccess(owner) ?: return false
            val expected = colors.getColorForState(owner.drawableState, colors.defaultColor)
            val listApplied = access.setTextColorList?.let {
                KavaReflector.invokeSuccessfully(it, owner, colors)
            } == true
            if (listApplied && noMeasuredColorMatches(owner, access, colors, expected)) {
                return true
            }
            val intApplied = access.setTextColorInt?.let {
                KavaReflector.invokeSuccessfully(it, owner, expected)
            } == true
            return intApplied && noMeasuredColorMatches(owner, access, null, expected)
        }
        if (isNeatTextView(owner)) invokeNeatTextColor(owner, colors.defaultColor)
        textView?.setTextColor(colors) ?: return false
        return true
    }
    private fun noMeasuredColorMatches(
        owner: View,
        access: NoMeasuredTextAccess,
        expectedList: ColorStateList?,
        expectedColor: Int
    ): Boolean {
        val actualList = KavaReflector.invoke(access.getTextColors, owner) as? ColorStateList
        if (expectedList != null && actualList === expectedList) return true
        if (actualList?.getColorForState(owner.drawableState, actualList.defaultColor) == expectedColor) {
            return true
        }
        val current = access.getCurrentTextColor?.let {
            KavaReflector.invoke(it, owner) as? Number
        }?.toInt()
        return current == expectedColor
    }
    private fun isNeatTextView(view: View): Boolean {
        val clazz = view.javaClass
        neatClassCache[clazz]?.let { return it }
        var current: Class<*>? = clazz
        var result = false
        while (current != null && current != Any::class.java) {
            val name = current.name
            if (name == "com.tencent.mm.ui.widget.MMNeat7extView" ||
                name == "com.tencent.neattextview.textview.view.NeatTextView" ||
                name.contains("NeatTextView")
            ) {
                result = true
                break
            }
            current = current.superclass
        }
        neatClassCache.putIfAbsentIfAvailable(clazz, result)
        return result
    }
    private fun isNoMeasuredTextView(view: View): Boolean {
        val clazz = view.javaClass
        noMeasuredClassCache[clazz]?.let { return it }
        var current: Class<*>? = clazz
        var result = false
        while (current != null && current != Any::class.java) {
            if (current.name == NO_MEASURED_TEXT_VIEW) {
                result = true
                break
            }
            current = current.superclass
        }
        noMeasuredClassCache.putIfAbsentIfAvailable(clazz, result)
        return result
    }
    private fun noMeasuredTextAccess(view: View): NoMeasuredTextAccess? {
        val clazz = view.javaClass
        noMeasuredAccessCache[clazz]?.let { return it }
        if (noMeasuredAccessMisses.contains(clazz)) return null
        val access = runCatching {
            val setTextColorList = KavaReflector.findMethodRecursive(
                clazz,
                "setTextColor",
                ColorStateList::class.java
            )
            val setTextColorInt = KavaReflector.findMethodRecursive(
                clazz,
                "setTextColor",
                Int::class.javaPrimitiveType!!
            )
            if (setTextColorList == null && setTextColorInt == null) return@runCatching null
            NoMeasuredTextAccess(
                getText = KavaReflector.findMethodRecursive(clazz, "getText") ?: return@runCatching null,
                getTextColors = KavaReflector.findMethodRecursive(clazz, "getTextColors") ?: return@runCatching null,
                getTextSize = KavaReflector.findMethodRecursive(clazz, "getTextSize") ?: return@runCatching null,
                getPaint = KavaReflector.findMethodRecursive(clazz, "getPaint") ?: return@runCatching null,
                getLayout = KavaReflector.findMethodRecursive(clazz, "getLayout"),
                getCurrentTextColor = KavaReflector.findMethodRecursive(clazz, "getCurrentTextColor"),
                setTextColorList = setTextColorList,
                setTextColorInt = setTextColorInt
            )
        }.getOrNull()
        if (access == null) {
            if (noMeasuredAccessMisses.add(clazz)) {
                context.report(IllegalStateException("Homepage native text access unavailable"))
            }
            return null
        }
        noMeasuredAccessCache.putIfAbsentIfAvailable(clazz, access)
        return noMeasuredAccessCache[clazz] ?: access
    }
    private fun isExcludedPreferencePage(row: View): Boolean {
        var current: Context? = row.context
        while (current != null) {
            val name = current.javaClass.name
            if (name in WECHAT_SETTINGS_ACTIVITIES ||
                (name.startsWith(WECHAT_SETTINGS_ACTIVITY_PREFIX) && name.endsWith(WECHAT_SETTINGS_ACTIVITY_SUFFIX))
            ) return true
            val base = (current as? ContextWrapper)?.baseContext ?: break
            if (base === current) break
            current = base
        }
        return false
    }
    private fun invokeNeatTextColor(view: View, color: Int) {
        val clazz = view.javaClass
        val method = neatColorMethodCache[clazz] ?: run {
            if (neatColorMethodMisses.contains(clazz)) return
            KavaReflector.findCompatibleMethod(clazz, "setTextColor", color)?.also {
                neatColorMethodCache.putIfAbsentIfAvailable(clazz, it)
            } ?: run {
                neatColorMethodMisses.add(clazz)
                return
            }
        }
        KavaReflector.invoke(method, view, color)
    }

    private fun applyColor(candidate: TextCandidate, spec: HomeColorSpec): Boolean {
        val owner = candidate.owner
        restoreOwner(owner)
        val textView = candidate.textView
        val paint = textPaint(owner, textView) ?: return false
        // Admission precedes all writes. Restore state lives on its native owner, never a strong global map.
        appliedOwners[owner] = true
        val ownerProtection = MonetUiTheme.isForegroundProtected(owner)
        val textProtection = if (textView === owner) ownerProtection
            else textView?.let(MonetUiTheme::isForegroundProtected) ?: false
        try {
            MonetServices.releaseForeground(owner)
            if (textView != null && textView !== owner) MonetServices.releaseForeground(textView)
            val originalColors = textColors(owner, textView) ?: run { appliedOwners.remove(owner); return false }
            check(resources.accepts(originalColors)) { "Homepage color-state capacity" }
            val state = AppliedState(textView, paint, originalColors, paint.shader, originalColors,
                originalOwnerProtection = ownerProtection, originalTextProtection = textProtection)
            owner.setTag(TAG_STATE, state)
            MonetUiTheme.protectForeground(owner, true)
            if (textView != null && textView !== owner) MonetUiTheme.protectForeground(textView, true)
            val appliedColors = colorStateCache.get(spec.startColor) ?: ColorStateList(
                arrayOf(IntArray(0)), intArrayOf(spec.startColor)
            ).also { colorStateCache.put(spec.startColor, it) }
            // Record partial native setters too, so an exception cannot discard a restore debt.
            val written: Boolean
            try { written = setTextColors(owner, textView, appliedColors) }
            finally { state.appliedColors = textColors(owner, textView) ?: appliedColors }
            check(written) { "Homepage native text-color write failed" }
            if (spec.isGradient || state.originalShader != null) {
                val width = textWidth(owner, textView, candidate.text, paint)
                if (width > 0f) {
                    val key = GradientKey(spec.startColor, spec.endColor, width.toBits())
                    val shader = gradientCache.get(key) ?: LinearGradient(0f, 0f, width, 0f,
                        spec.startColor, spec.endColor, Shader.TileMode.CLAMP).also { gradientCache.put(key, it) }
                    state.appliedShader = shader
                    paint.shader = shader
                }
            }
            owner.invalidate()
            return true
        } catch (error: Throwable) {
            if (owner.getTag(TAG_STATE) == null) {
                appliedOwners.remove(owner)
                MonetServices.refreshForeground(owner)
                if (textView != null && textView !== owner) MonetServices.refreshForeground(textView)
            }
            throw error
        }
    }
    private fun restoreOwner(owner: View) {
        val state = owner.getTag(TAG_STATE) as? AppliedState ?: run { appliedOwners.remove(owner); return }
        val paint = state.paint
        if (state.appliedShader != null && paint.shader === state.appliedShader)
            paint.shader = state.originalShader
        if (textColors(owner, state.textView) === state.appliedColors) {
            // A wrapper may now own another native TextView. Restore only the captured node.
            if (isNeatTextView(owner) && targetTextView(owner) !== state.textView) {
                state.textView?.setTextColor(state.originalColors)
            } else check(setTextColors(owner, state.textView, state.originalColors)) { "Homepage color restore incomplete" }
        }
        // Only relinquish ownership after successful restoration. Native later writes are never overwritten.
        MonetUiTheme.protectForeground(owner, state.originalOwnerProtection)
        state.textView?.takeIf { it !== owner }?.let {
            MonetUiTheme.protectForeground(it, state.originalTextProtection)
        }
        owner.setTag(TAG_STATE, null)
        appliedOwners.remove(owner)
        owner.invalidate()
        MonetServices.refreshForeground(owner)
        state.textView?.takeIf { it !== owner }?.let(MonetServices::refreshForeground)
    }

    private data class ColorConfig(
        val enabled: Boolean,
        val title: HomeColorSpec?,
        val subtitle: HomeColorSpec?
    )

    private data class GradientKey(
        val startColor: Int,
        val endColor: Int,
        val widthBits: Int
    )

    private data class RowState(
        val owners: List<View>
    )

    private data class AppliedState(
        val textView: TextView?,
        val paint: Paint,
        val originalColors: ColorStateList,
        val originalShader: Shader?,
        var appliedColors: ColorStateList,
        val originalOwnerProtection: Boolean,
        val originalTextProtection: Boolean,
        var appliedShader: Shader? = null
    )

    private data class TextCandidate(
        val owner: View,
        val textView: TextView?,
        val text: String,
        val textSize: Float,
        val left: Int,
        val top: Int,
        val hasBackground: Boolean,
        val isNoMeasured: Boolean
    )

    private data class Target(
        val candidate: TextCandidate,
        val role: TextRole
    )

    private data class NoMeasuredTextAccess(
        val getText: Method,
        val getTextColors: Method,
        val getTextSize: Method,
        val getPaint: Method,
        val getLayout: Method?,
        val getCurrentTextColor: Method?,
        val setTextColorList: Method?,
        val setTextColorInt: Method?
    )


    /** Capacity refusal aborts this generation and restores prior writes; it never truncates a row. */
    private class Traversal {
        private var nodes = 0
        private var characters = 0
        fun enter(depth: Int) {
            check(++nodes <= MAX_TREE_NODES && depth <= MAX_TREE_DEPTH) { "Homepage tree capacity" }
        }
        fun text(count: Int) {
            characters += count
            check(characters <= MAX_TEXT_CHARS) { "Homepage row text capacity" }
        }
    }
    private enum class RowKind { CONVERSATION, CONTACTS, PREFERENCE }
    private enum class TextRole { TITLE, SUBTITLE }

    override fun close() {
        destroyed = true
        resources.stopUpdates()
        if (!cleaned) resources.cleanup(::cleanOnMain)
    }
    private fun cleanOnMain() {
        var failure: Throwable? = null
        val owners = synchronized(appliedOwners) { appliedOwners.keys.toList() }
        owners.forEach { owner ->
            try { restoreOwner(owner) } catch (error: Throwable) { if (failure == null) failure = error }
        }
        failure?.let { throw it }
        synchronized(trackedRows) { trackedRows.keys.toList() }.forEach { it.setTag(TAG_ROW, null) }
        trackedRows.clear(); trackedFixedViews.clear(); deferredConversationRows.clear(); modernConversationRows.clear()
        replayAdapters = emptyList()
        modernHolderViewFields.clear(); modernFieldCount = 0; neatClassCache.clear(); noMeasuredClassCache.clear()
        noMeasuredAccessCache.clear(); noMeasuredAccessMisses.clear(); wrappedTextMethodCache.clear()
        wrappedTextMethodMisses.clear(); holderRootFieldCache.clear(); holderRootFieldMisses.clear(); viewResourceNameCache.clear()
        viewResourceNameMisses.clear(); neatTextMethodCache.clear(); neatTextMethodMisses.clear()
        neatColorMethodCache.clear(); neatColorMethodMisses.clear(); gradientCache.evictAll(); colorStateCache.evictAll()
        cleaned = true
    }
    override fun cleanupComplete() = cleaned && resources.drained()
    companion object {
        @JvmStatic fun install(context: FeatureContext, application: Application) {
            HostEnvironment.requireWorker()
            context.requireHostCapability(HostCapability.HOME_TEXT_COLOR)
            val resources = HomeTextColorResources(context)
            context.own(resources)
            val owner = HomeTextColorRuntime(context, application, resources)
            context.own(owner)
            resources.cleanupReady = { owner.cleanupComplete() }
            context.cache<String, Any>(owner).put("home-text-color-state", owner, S.STATE_BYTES.toLong())
            owner.start()
        }
        const val MAX_TREE_NODES = 2048
        const val MAX_TREE_DEPTH = 32
        const val MAX_TEXT_CHARS = 65536
        const val TAG_STATE = 0x7e4e1701
        const val TAG_ROW = 0x7e4e1702
        const val OWNER_CONTACTS = "com.tencent.mm.ui.contact."
        const val NO_MEASURED_TEXT_VIEW = "com.tencent.mm.ui.base.NoMeasuredTextView"
        val TITLE_ANCHORS = setOf("nickname_tv", "kbq")
        val SUBTITLE_ANCHORS = setOf("last_msg_tv", "ht5")
        val TIME_ANCHORS = setOf("update_time_tv", "otg")
        val CONTACT_TITLE_ANCHORS = setOf("kbq")
        val CONTACT_SUBTITLE_ANCHORS = setOf("kjp")
        val CONTACT_SECTION_ANCHORS = setOf("cfx")
        val FIXED_CONTACT_ENTRY_ANCHORS = setOf("obc", "n9", "dgz")
        val AMBIGUOUS_FIXED_CONTACT_ENTRY_ANCHORS = setOf("obc")
        val OFFICIAL_CONTACT_ENTRY_CONTAINERS = setOf("as2")
        const val ANCHOR_MASK_CONVERSATION_TITLE = 1
        const val ANCHOR_MASK_CONVERSATION_SUBTITLE = 1 shl 1
        const val ANCHOR_MASK_CONVERSATION_TIME = 1 shl 2
        const val ANCHOR_MASK_CONVERSATION = ANCHOR_MASK_CONVERSATION_TITLE or
            ANCHOR_MASK_CONVERSATION_SUBTITLE or ANCHOR_MASK_CONVERSATION_TIME
        const val ANCHOR_MASK_CONTACT_TITLE = 1 shl 3
        const val ANCHOR_MASK_CONTACT_SUBTITLE = 1 shl 4
        const val ANCHOR_MASK_CONTACTS = ANCHOR_MASK_CONTACT_TITLE or ANCHOR_MASK_CONTACT_SUBTITLE
        val WECHAT_SETTINGS_ACTIVITIES = setOf("com.tencent.mm.plugin.setting.ui.setting.SettingsUI",
            "com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI")
        const val WECHAT_SETTINGS_ACTIVITY_PREFIX = "com.tencent.mm.plugin.setting.ui.setting_new."
        const val WECHAT_SETTINGS_ACTIVITY_SUFFIX = "SettingsUI"
        const val SIZE_EPSILON = 0.5f
        const val MAX_PREFERENCE_SUBTITLES = 3
        const val GRADIENT_CACHE_SIZE = 64
        const val COLOR_STATE_CACHE_SIZE = 16
        const val MAX_FIXED_HEADER_ANCESTORS = 10
    }
}
