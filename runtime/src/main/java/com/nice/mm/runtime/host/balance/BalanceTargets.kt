package com.nice.mm.runtime.host.balance

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolves the same Ticker setters as pl; DEX fallback belongs to the shared worker-only locator. */
internal object BalanceTargets {
    private const val TICKER = "com.robinhood.ticker.TickerView"

    /** 3220 native setters and wallet cell parameters reviewed together, before any hook is installed. */
    fun reviewed8080(loader: ClassLoader): List<Method> {
        fun type(name: String) = Class.forName(name, false, loader)
        fun method(owner: String, name: String, result: Class<*>, vararg args: Class<*>) =
            type(owner).getDeclaredMethod(name, *args).also {
                require(it.returnType == result && !Modifier.isStatic(it.modifiers) &&
                    !Modifier.isAbstract(it.modifiers)) { "Balance 3220 method contract" }
            }
        val money = "com.tencent.mm.plugin.wallet_core.ui.view.WcPayMoneyLoadingView"
        val string = String::class.java
        val bool = java.lang.Boolean.TYPE
        val void = java.lang.Void.TYPE
        val cell = method("com.tencent.mm.plugin.mall.ui.MallWalletSectionCellView", "c", void,
            type("gd5.ss6"), type("org.json.JSONObject"), bool, string, bool,
            type("vd1.z0"), type("com.tencent.mm.plugin.wallet_core.utils.n2"))
        val kind = cell.parameterTypes[0].getDeclaredField("i")
        require(kind.type == string && !Modifier.isStatic(kind.modifiers)) { "Balance 3220 cell identity" }
        method(TICKER, "getText", string)
        val animator = type(TICKER).getDeclaredFields().filter {
            android.animation.ValueAnimator::class.java.isAssignableFrom(it.type) && !Modifier.isStatic(it.modifiers)
        }
        require(animator.size == 1) { "Balance 3220 animator contract" }
        return listOf(
            method(money, "setMoney", void, string), method(money, "setFirstMoney", void, string),
            method(money, "setNewMoney", void, string), method(money, "e", void, string, bool),
            method(money, "f", void, string, bool, bool, bool), method(money, "g", void, string, bool),
            method(TICKER, "setText", void, string), method(TICKER, "d", void, string, bool),
            method(TICKER, "setTextSize", void, java.lang.Float.TYPE), cell,
            method("com.tencent.kinda.framework.WxCrossServices", "startLqtDetailUseCaseWithBalanceInMMProcess",
                bool, android.content.Context::class.java, java.lang.Long.TYPE),
        )
    }

    fun tickerMethods(context: FeatureContext, loader: ClassLoader): List<Method> {
        val direct = BalanceReflection.declaredMethods(BalanceReflection.loadClass(TICKER, loader))
            .filter { isTickerTextMethod(it) }
        if (direct.isNotEmpty()) return direct
        val locator = context.capability(HostDomains.DEX).get()
        return listOf(listOf("java.lang.String"), listOf("java.lang.String", "boolean")).mapNotNull { parameters ->
            try {
                locator.locate(DexQuery("custom_balance.ticker" + parameters.size, 1,
                    listOf("Need to call #setCharacterLists first."), TICKER, "void", parameters,
                    Modifier.PUBLIC), null).takeIf(::isTickerTextMethod)
            } catch (_: NoSuchMethodException) { null }
        }
    }
    private fun isTickerTextMethod(method: Method): Boolean {
        val types = method.parameterTypes
        return method.returnType == Void.TYPE && !Modifier.isStatic(method.modifiers) &&
            types.isNotEmpty() && types[0] == String::class.java &&
            (types.size == 1 || (types.size == 2 && types[1] == java.lang.Boolean.TYPE))
    }
    fun currentStack(): Array<StackTraceElement> = Thread.currentThread().stackTrace
}
