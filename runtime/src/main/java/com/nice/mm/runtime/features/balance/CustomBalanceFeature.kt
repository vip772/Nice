package com.nice.mm.runtime.features.balance

import android.animation.ValueAnimator
import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import com.nice.mm.core.feature.CustomBalanceSettings
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.feature.FeatureInvocation
import com.nice.mm.runtime.host.HostEnvironment
import com.nice.mm.runtime.host.balance.BalanceReflection
import com.nice.mm.runtime.host.balance.BalanceTargets
import com.nice.mm.runtime.platform.BalanceViewStates
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.math.RoundingMode
import java.util.ArrayDeque
import java.util.Locale

/** Port of pl FakeWalletBalanceFeature; only configuration, ownership and API102 boundaries differ. */
object CustomBalanceFeature {
    @JvmStatic
    fun install(context: FeatureContext, application: Application) {
        HostEnvironment.requireWorker()
        context.requireHostCapability(com.nice.mm.core.host.HostCapability.CUSTOM_BALANCE)
        CustomBalanceHooker(context, application.classLoader).install()
    }
}

private class CustomBalanceHooker(private val context: FeatureContext, private val loader: ClassLoader) {
    private val viewStates = BalanceViewStates(context)
    // One override across nested setters: dynamic arithmetic must run only once per native call chain.
    private enum class AmountFrame { PLAIN, OVERRIDE, PASSTHROUGH }
    private val amountHookFrames = ThreadLocal<ArrayDeque<AmountFrame>>()
    private val activeAmountOverride = ThreadLocal<AmountOverride>()
    private class BalanceViewCapacity : java.util.concurrent.RejectedExecutionException()

    private var animatorField: Field? = null
    private var cellKindField: Field? = null
    private var tickerGetText: Method? = null
    private var tickerSetText: Method? = null

    fun install() {
        val reviewed = if (context.hostProfile() == com.nice.mm.core.host.HostProfile.V8080_3220)
            BalanceTargets.reviewed8080(loader) else null
        fun methods(name: String) = reviewed?.filter { it.declaringClass.name == name }
            ?: BalanceReflection.declaredMethods(BalanceReflection.loadClass(name, loader))
        val money = methods(WC_PAY_MONEY_LOADING_VIEW)
            .filter { isMoneyLoadingMethod(it) }
        val ticker = reviewed?.filter { it.declaringClass.name == TICKER_VIEW && it.name != "setTextSize" }
            ?: BalanceTargets.tickerMethods(context, loader)
        val tickerSize = BalanceReflection.findDeclaredMethod(BalanceReflection.loadClass(TICKER_VIEW, loader),
            "setTextSize", java.lang.Float.TYPE)
        val cell = methods(MALL_WALLET_SECTION_CELL_VIEW)
            .filter { isMallWalletSectionCellMethod(it) }
        val lqt = methods(WX_CROSS_SERVICES)
            .filter { isLqtDetailEntryMethod(it) }
        val tickerClass = BalanceReflection.loadClass(TICKER_VIEW, loader)
        animatorField = BalanceReflection.declaredFields(tickerClass)
            .firstOrNull { ValueAnimator::class.java.isAssignableFrom(it.type) }
        tickerGetText = BalanceReflection.findDeclaredMethod(tickerClass, "getText")
        tickerSetText = BalanceReflection.findDeclaredMethod(tickerClass, "setText", String::class.java)
        cellKindField = cell.firstOrNull()?.parameterTypes?.firstOrNull()?.let {
            runCatching { com.nice.mm.core.host.HostReflection.findField(it, "i") }.getOrNull()
        }
        val targets = money + ticker + listOfNotNull(tickerSize) + cell + lqt
        require(targets.isNotEmpty() && targets.size <= 24 && targets.distinct().size == targets.size) {
            "Balance target capacity or identity"
        }
        targets.forEach { method ->
            require(!Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers)) { "Balance instance method required" }
            method.isAccessible = true
        }
        money.forEach { method ->
            amountHook(method) { call ->
                val raw = call.argument(0) as? String
                val view = call.receiver() as? View
                if (enterAmountHook(view, raw)) return@amountHook
                view ?: return@amountHook
                val target = targetForMoneyView(view) ?: AmountTarget.BALANCE
                if (requiresFinalTextSize(target) && !moneyTickerReady(view)) return@amountHook
                if (!isEnabled(target)) return@amountHook
                val original = originalAmountText(view, target, raw ?: return@amountHook)
                val rendered = formatAmountLike(original, currentAmountText(target, original))
                rememberRenderedAmount(view, target, rendered)
                if (!context.isActive) return@amountHook
                markAmountOverride(target, original)
                call.argument(0, rendered)
            }
        }
        ticker.forEach { method ->
            val hasAnimationArgument = method.parameterTypes.size == 2
            amountHook(method) { call ->
                val raw = call.argument(0) as? String
                val view = call.receiver() as? View
                if (enterAmountHook(view, raw)) return@amountHook
                val source = raw ?: return@amountHook
                if (source.none { it.isDigit() }) return@amountHook
                view ?: return@amountHook
                val target = targetForMoneyView(view) ?: AmountTarget.BALANCE
                if (requiresFinalTextSize(target) && viewStates.find(view)?.textSizeReady != true) return@amountHook
                if (!isEnabled(target)) return@amountHook
                val original = originalAmountText(view, target, source)
                finishTickerAnimation(view)
                val rendered = formatAmountLike(original, currentAmountText(target, original))
                rememberRenderedAmount(view, target, rendered)
                if (!context.isActive) return@amountHook
                markAmountOverride(target, original)
                call.argument(0, rendered)
                if (hasAnimationArgument) call.argument(1, false)
            }
        }
        if (tickerSize != null) context.modify(tickerSize) { call ->
            val view = call.receiver() as? View
            val target = view?.let { targetForMoneyView(it) } ?: AmountTarget.BALANCE
            if (view != null && isEnabled(target)) {
                finishTickerAnimation(view)
                if (view.parent != null && requiresFinalTextSize(target)) viewStates.state(view)?.textSizeReady = true
            }
            val result = call.proceed()
            if (view != null && isEnabled(target)) {
                refreshTickerCharacterMetrics(view)
                if (requiresFinalTextSize(target) && viewStates.find(view)?.textSizeReady == true) applyCurrentAmountToTicker(view)
            }
            result
        }
        cell.forEach { method ->
            amountHook(method) { call ->
                val view = call.receiver() as? View
                val raw = call.argument(3) as? String
                if (enterAmountHook(view, raw)) return@amountHook
                val target = when (BalanceReflection.readField(cellKindField, call.argument(0)) as? String) {
                    "balance_cell" -> AmountTarget.BALANCE
                    "lqt_cell" -> AmountTarget.LQT
                    else -> return@amountHook
                }
                if (!isEnabled(target)) return@amountHook
                val original = originalAmountText(view, target, raw.orEmpty())
                val rendered = formatAmountLike(original, currentAmountText(target, original))
                rememberRenderedAmount(view, target, rendered)
                if (!context.isActive) return@amountHook
                markAmountOverride(target, original)
                call.argument(3, rendered)
            }
        }
        lqt.forEach { method ->
            amountHook(method) { call ->
                if (enterAmountHook(null, null)) return@amountHook
                if (!isEnabled(AmountTarget.LQT)) return@amountHook
                val actualCents = call.argument(1) as? Long ?: return@amountHook
                val actual = java.math.BigDecimal.valueOf(actualCents, 2).toPlainString()
                val cents = amountTextToCents(currentAmountText(AmountTarget.LQT, actual)) ?: return@amountHook
                if (!context.isActive) return@amountHook
                markAmountOverride(AmountTarget.LQT, actual)
                call.argument(1, cents)
            }
        }
    }

    private fun amountHook(method: Method, before: (FeatureInvocation) -> Unit) {
        val textArgument = if (method.declaringClass.name == MALL_WALLET_SECTION_CELL_VIEW) 3 else 0
        context.modify(method) { call ->
            val frames = amountHookFrames.get()
            if (frames?.peekLast() == AmountFrame.PASSTHROUGH) return@modify call.proceed()
            val raw = call.argument(textArgument)
            if (raw is String && raw.length > BalanceViewStates.MAX_TEXT_LENGTH) return@modify call.proceed()
            val depth = frames?.size ?: 0
            try {
                try { before(call) }
                catch (failure: BalanceViewCapacity) {
                    // The native setter may delegate to another intercepted setter on this view.
                    amountHookFrames.get()?.let { current ->
                        current.removeLast()
                        current.addLast(AmountFrame.PASSTHROUGH)
                    }
                    context.report(failure)
                    return@modify call.proceed()
                }
                call.proceed()
            } finally {
                if ((amountHookFrames.get()?.size ?: 0) > depth) exitAmountHook()
            }
        }
    }

    private fun requiresFinalTextSize(target: AmountTarget?): Boolean {
        return target == AmountTarget.LQT || target == AmountTarget.BUSINESS
    }

    private fun moneyTickerReady(view: View): Boolean {
        val ticker = findTickerView(view) ?: return false
        return viewStates.find(ticker)?.textSizeReady == true
    }

    private fun findTickerView(view: View, depth: Int = 0, remaining: IntArray = intArrayOf(256)): View? {
        if (depth > 16 || remaining[0]-- <= 0) return null
        if (view.javaClass.name == TICKER_VIEW) return view
        if (view !is ViewGroup) return null
        for (index in 0 until view.childCount) {
            if (remaining[0] <= 0) break
            findTickerView(view.getChildAt(index), depth + 1, remaining)?.let { return it }
        }
        return null
    }

    private fun applyCurrentAmountToTicker(view: View) {
        val raw = synchronized(viewStates) {
            viewStates.find(view)?.original
        } ?: (BalanceReflection.invoke(tickerGetText, view) as? String ?: return)
        if (raw.none { it.isDigit() }) return
        if (context.isActive) BalanceReflection.invoke(tickerSetText, view, raw)
    }

    private fun finishTickerAnimation(tickerView: Any?) {
        val animator = tickerAnimator(tickerView) ?: return
        if (animator.isStarted) {
            animator.end()
        }
    }

    private fun refreshTickerCharacterMetrics(tickerView: Any?) {
        tickerAnimator(tickerView)?.setCurrentFraction(1.0f)
    }

    private fun tickerAnimator(tickerView: Any?): ValueAnimator? {
        if (tickerView == null) return null
        return BalanceReflection.readField(animatorField, tickerView) as? ValueAnimator
    }

    private fun isMoneyLoadingMethod(method: Method): Boolean {
        val types = method.parameterTypes
        if (types.isEmpty() || types[0] != String::class.java) return false
        if (method.name in moneyLoadingNamedMethods && types.size == 1) return true
        return (types.size == 2 || types.size == 4) &&
            types.drop(1).all { it == java.lang.Boolean.TYPE }
    }

    private fun isMallWalletSectionCellMethod(method: Method): Boolean {
        val types = method.parameterTypes
        return method.returnType == java.lang.Void.TYPE &&
            types.size == 7 &&
            types[1].name == "org.json.JSONObject" &&
            types[2] == java.lang.Boolean.TYPE &&
            types[3] == String::class.java &&
            types[4] == java.lang.Boolean.TYPE
    }

    private fun isLqtDetailEntryMethod(method: Method): Boolean {
        val types = method.parameterTypes
        return method.name == "startLqtDetailUseCaseWithBalanceInMMProcess" &&
            method.returnType == java.lang.Boolean.TYPE &&
            types.size == 2 &&
            Context::class.java.isAssignableFrom(types[0]) &&
            types[1] == java.lang.Long.TYPE
    }

    private fun targetForMoneyView(view: View?): AmountTarget? {
        return targetForLocalViewTree(view)
            ?: targetForContext(view?.context)
            ?: targetForCallStack()
    }

    private fun targetForLocalViewTree(view: View?): AmountTarget? {
        var current = view
        var depth = 0
        while (current != null && depth < 8) {
            targetForText(current.contentDescription?.toString())?.let { return it }
            if (current is TextView) {
                targetForText(current.text?.toString())?.let { return it }
            }
            val parent = current.parent as? View
            if (parent is ViewGroup) {
                targetForSiblingText(parent, current)?.let { return it }
            }
            current = parent
            depth++
        }
        return null
    }

    private fun targetForSiblingText(group: ViewGroup, source: View): AmountTarget? {
        var balance = false
        var lqt = false
        var business = false
        collectNearbyText(group, source, depth = 0, remaining = intArrayOf(256)) { text ->
            when (targetForText(text)) {
                AmountTarget.BUSINESS -> business = true
                AmountTarget.LQT -> lqt = true
                AmountTarget.BALANCE -> balance = true
                null -> Unit
            }
        }
        return when {
            business -> AmountTarget.BUSINESS
            lqt -> AmountTarget.LQT
            balance -> AmountTarget.BALANCE
            else -> null
        }
    }

    private fun collectNearbyText(view: View, source: View, depth: Int, remaining: IntArray, block: (String) -> Unit) {
        if (depth > 3 || remaining[0]-- <= 0) return
        if (view !== source) {
            view.contentDescription?.toString()?.takeIf { it.isNotBlank() }?.let(block)
            if (view is TextView) {
                view.text?.toString()?.takeIf { it.isNotBlank() }?.let(block)
            }
        }
        if (view is ViewGroup) {
            for (index in 0 until view.childCount) {
                if (remaining[0] <= 0) break
                collectNearbyText(view.getChildAt(index), source, depth + 1, remaining, block)
            }
        }
    }

    private fun targetForText(text: String?): AmountTarget? {
        val normalized = text.orEmpty().replace(WHITESPACE, "")
        if (normalized.isEmpty()) return null
        if (BUSINESS_ACCOUNT_LABELS.any { it in normalized }) return AmountTarget.BUSINESS
        if ("零钱通" in normalized || "理财通" in normalized) return AmountTarget.LQT
        if ("零钱" in normalized || "钱包余额" in normalized) return AmountTarget.BALANCE
        return null
    }

    private fun currentAmountText(target: AmountTarget, actual: String): String {
        val amountKey = when (target) {
            AmountTarget.BALANCE -> CustomBalanceSettings.BALANCE_AMOUNT
            AmountTarget.LQT -> CustomBalanceSettings.LQT_AMOUNT
            AmountTarget.BUSINESS -> CustomBalanceSettings.BUSINESS_AMOUNT
        }
        val modeKey = when (target) {
            AmountTarget.BALANCE -> CustomBalanceSettings.BALANCE_MODE
            AmountTarget.LQT -> CustomBalanceSettings.LQT_MODE
            AmountTarget.BUSINESS -> CustomBalanceSettings.BUSINESS_MODE
        }
        return CustomBalanceSettings.resolveAmount(context.setting(amountKey), actual, context.setting(modeKey))
    }

    private fun originalAmountText(view: View?, target: AmountTarget, raw: String): String {
        if (view == null) return raw
        synchronized(viewStates) {
            val state = viewStates.state(view) ?: throw BalanceViewCapacity()
            if (state.target == target.name && state.rendered?.let { sameAmount(raw, it) } == true) {
                return formatAmountLike(raw, CustomBalanceSettings.amountDecimal(state.original).toPlainString())
            }
            state.target = target.name
            state.original = raw
            state.rendered = raw
        }
        return raw
    }

    private fun rememberRenderedAmount(view: View?, target: AmountTarget, rendered: String) {
        if (view == null) return
        synchronized(viewStates) {
            val state = viewStates.state(view) ?: return
            if (state.target != target.name || state.original == null) state.original = rendered
            state.target = target.name
            state.rendered = rendered
        }
    }

    private fun enterAmountHook(view: View?, raw: String?): Boolean {
        val frames = amountHookFrames.get() ?: ArrayDeque<AmountFrame>().also(amountHookFrames::set)
        check(frames.size < 32) { "Balance hook nesting capacity" }
        frames.addLast(AmountFrame.PLAIN)
        val active = activeAmountOverride.get() ?: return false
        if (view != null && raw != null && raw.any { it.isDigit() }) {
            val original = formatAmountLike(raw, CustomBalanceSettings.amountDecimal(active.original).toPlainString())
            synchronized(viewStates) {
                val state = viewStates.state(view) ?: throw BalanceViewCapacity()
                state.target = active.target.name
                state.original = original
                state.rendered = raw
            }
        }
        return true
    }

    private fun markAmountOverride(target: AmountTarget, original: String) {
        val frames = amountHookFrames.get() ?: return
        if (frames.isEmpty()) return
        frames.removeLast()
        frames.addLast(AmountFrame.OVERRIDE)
        activeAmountOverride.set(AmountOverride(target, original))
    }

    private fun exitAmountHook() {
        val frames = amountHookFrames.get() ?: return
        if (frames.isEmpty()) {
            amountHookFrames.remove()
            activeAmountOverride.remove()
            return
        }
        if (frames.removeLast() == AmountFrame.OVERRIDE) activeAmountOverride.remove()
        if (frames.isEmpty()) amountHookFrames.remove()
    }

    private fun sameAmount(first: String, second: String): Boolean {
        if (first.none { it.isDigit() } || second.none { it.isDigit() }) return false
        return CustomBalanceSettings.amountDecimal(first)
            .compareTo(CustomBalanceSettings.amountDecimal(second)) == 0
    }

    private fun isEnabled(target: AmountTarget): Boolean {
        if (!context.isActive) return false
        val key = when (target) {
            AmountTarget.BALANCE -> CustomBalanceSettings.BALANCE_ENABLED
            AmountTarget.LQT -> CustomBalanceSettings.LQT_ENABLED
            AmountTarget.BUSINESS -> CustomBalanceSettings.BUSINESS_ENABLED
        }
        return context.setting(key)
    }

    private fun targetForCallStack(): AmountTarget? {
        for (frame in BalanceTargets.currentStack()) {
            val lower = frame.className.lowercase(Locale.US)
            when {
                "lqt" in lower -> return AmountTarget.LQT
                "walletbalancemanagerui" in lower -> return AmountTarget.BALANCE
                "mallindexui" in lower -> return AmountTarget.BALANCE
                "mallwallet" in lower -> return AmountTarget.BALANCE
            }
        }
        return null
    }

    private fun targetForContext(context: Context?): AmountTarget? {
        val activity = activityFrom(context) ?: return null
        targetForText(activity.title?.toString())?.let { return it }
        var current: Class<*>? = activity.javaClass
        while (current != null && current != Activity::class.java) {
            val lower = current.name.lowercase(Locale.US)
            when {
                "lqt" in lower -> return AmountTarget.LQT
                "moneyfund" in lower -> return AmountTarget.LQT
                "walletbalancemanagerui" in lower -> return AmountTarget.BALANCE
                "mallindexui" in lower -> return AmountTarget.BALANCE
                "mallwallet" in lower -> return AmountTarget.BALANCE
                ".wallet.balance.ui." in lower -> return AmountTarget.BALANCE
                ".plugin.mall.ui." in lower -> return AmountTarget.BALANCE
            }
            current = current.superclass
        }
        return null
    }

    private fun activityFrom(context: Context?): Activity? {
        var current = context
        var depth = 0
        while (current is ContextWrapper && depth++ < 32) {
            if (current is Activity) return current
            current = current.baseContext
        }
        return current as? Activity
    }

    private fun formatAmountLike(existing: String, amount: String): String {
        val trimmed = existing.trim()
        if (trimmed.isEmpty()) return amount
        val firstDigit = trimmed.indexOfFirst { it.isDigit() }
        if (firstDigit < 0) {
            return if (trimmed.any { it == '¥' || it == '￥' }) trimmed + amount else amount
        }
        var end = firstDigit
        while (end < trimmed.length) {
            val ch = trimmed[end]
            if (!ch.isDigit() && ch != ',' && ch != '.') break
            end++
        }
        return trimmed.substring(0, firstDigit) + amount + trimmed.substring(end)
    }

    private fun amountTextToCents(amount: String): Long? {
        return runCatching {
            CustomBalanceSettings.amountDecimal(amount)
                .movePointRight(2)
                .setScale(0, RoundingMode.HALF_UP)
                .toLong()
        }.getOrNull()
    }

    companion object {
        private const val MALL_WALLET_SECTION_CELL_VIEW =
            "com.tencent.mm.plugin.mall.ui.MallWalletSectionCellView"
        private const val WX_CROSS_SERVICES =
            "com.tencent.kinda.framework.WxCrossServices"
        private const val TICKER_VIEW = "com.robinhood.ticker.TickerView"
        private const val WC_PAY_MONEY_LOADING_VIEW =
            "com.tencent.mm.plugin.wallet_core.ui.view.WcPayMoneyLoadingView"
        private val WHITESPACE = Regex("\\s+")
        private val moneyLoadingNamedMethods = setOf("setMoney", "setFirstMoney", "setNewMoney")
        private val BUSINESS_ACCOUNT_LABELS = listOf(
            "经营账户",
            "经营账号",
            "商户账户",
            "商户余额",
            "商家账户"
        )
    }

    private enum class AmountTarget {
        BALANCE,
        LQT,
        BUSINESS
    }

    private data class AmountOverride(
        val target: AmountTarget,
        val original: String
    )

}
