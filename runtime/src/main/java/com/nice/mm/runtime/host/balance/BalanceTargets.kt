package com.nice.mm.runtime.host.balance

import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolves the same Ticker setters as pl; DEX fallback belongs to the shared worker-only locator. */
internal object BalanceTargets {
    private const val TICKER = "com.robinhood.ticker.TickerView"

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