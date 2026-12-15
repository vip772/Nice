package com.nice.mm.runtime.host.redpacketdetails

import android.content.Context
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.CapabilityLease
import com.nice.mm.core.host.DexLocator
import com.nice.mm.core.host.DexQuery
import com.nice.mm.core.host.HostProfile
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import org.json.JSONObject

/** Fast paths verified against 3180 DEX; source string anchors are worker-only fallback. */
internal class RedPacketDetailsTargets(private val context: FeatureContext, private val loader: ClassLoader) {
    private val current = context.hostProfile() == HostProfile.V8080_3220
    private val holderPackage = if (current) "qw5" else "vv5"
    private var dex: CapabilityLease<DexLocator>? = null
    private fun type(name: String) = Class.forName(name, false, loader)
    private fun direct(owner: String, name: String, vararg args: Class<*>) =
        type(owner).getDeclaredMethod(name, *args).apply { isAccessible = true }
    private fun fast(block: () -> Method): Method? = try { block() } catch (_: ReflectiveOperationException) { null }
    private fun find(query: DexQuery): List<Method> {
        val lease = dex ?: context.capability(HostDomains.DEX).also { dex = it }
        return lease.get().findAll(query)
    }
    /** 3220 is one complete reviewed contract; no partial/fallback admission. */
    fun reviewed8080(): List<Method> {
        check(current)
        val holder = type("qw5.s0")
        require(ViewType.isAssignableFrom(holder.getMethod("p", Integer.TYPE).returnType))
        require(holder.getMethod("u", Integer.TYPE, CharSequence::class.java).returnType == holder)
        require(type("com.tencent.mm.plugin.luckymoney.ui.p3").getDeclaredField("d").type == type(MODEL + "j5"))
        require(type(MODEL + "j5").getDeclaredField("g").type == String::class.java)
        return listOf(
            direct(MODEL + "o5", "f", Context::class.java, java.lang.Long.TYPE).also { require(isFormatter(it) && Modifier.isStatic(it.modifiers)) },
            direct("com.tencent.mm.plugin.luckymoney.ui.t3", "h", holder, type("qw5.c"), Integer.TYPE, Integer.TYPE,
                java.lang.Boolean.TYPE, List::class.java).also { require(isBinder(it)) },
            direct(MODEL + "h6", "onGYNetEnd", Integer.TYPE, String::class.java, JSONObject::class.java).also { require(isScene(it)) },
            direct(MODEL + "x5", "onGYNetEnd", Integer.TYPE, String::class.java, JSONObject::class.java).also { require(isScene(it)) },
        )
    }
    fun formatter(): Method? = fast { direct(MODEL + "o5", "f", Context::class.java, java.lang.Long.TYPE) }
        ?.takeIf(::isFormatter) ?: find(DexQuery(
            "red_packet_details.time", 1, listOf("HH:mm"), "", "java.lang.String",
            listOf("android.content.Context", "long"), 0, emptyList(), emptyList(), emptyList(), -1, -1, true, false,
        )).firstOrNull(::isFormatter)
    private fun isFormatter(method: Method): Boolean = method.declaringClass.name.startsWith(MODEL) &&
        method.returnType == String::class.java && !Modifier.isAbstract(method.modifiers) &&
        method.parameterTypes.let { it.size == 2 && Context::class.java.isAssignableFrom(it[0]) && it[1] == java.lang.Long.TYPE }
    fun binder(): Method? = fast { direct("com.tencent.mm.plugin.luckymoney.ui.t3", "h", type("vv5.s0"),
        type("vv5.c"), Integer.TYPE, Integer.TYPE, java.lang.Boolean.TYPE, List::class.java) }
        ?.takeIf(::isBinder) ?: find(DexQuery.stringMethods("red_packet_details.bind", 1,
            listOf("MicroMsg.LuckyMoneyDetailUI", "try get user contact: %s"))).firstOrNull(::isBinder)
    private fun isBinder(method: Method) = method.returnType == Void.TYPE &&
        !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
        method.parameterTypes.map { it.name } == listOf("$holderPackage.s0", "$holderPackage.c", "int", "int", "boolean", "java.util.List")
    fun scene(open: Boolean): Method? {
        val name = if (open) "h6" else "x5"
        fast { direct(MODEL + name, "onGYNetEnd", Integer.TYPE, String::class.java, JSONObject::class.java) }
            ?.takeIf(::isScene)?.let { return it }
        val path = if (open) "/cgi-bin/mmpay-bin/openwxhb" else "/cgi-bin/mmpay-bin/qrydetailwxhb"
        return find(DexQuery.exactMethods("red_packet_details." + if (open) "open" else "detail",
            1, listOf(path), "java.lang.String")).firstNotNullOfOrNull { candidate ->
            fast { candidate.declaringClass.getDeclaredMethod("onGYNetEnd", Integer.TYPE, String::class.java,
                JSONObject::class.java).apply { isAccessible = true } }?.takeIf(::isScene)
        }
    }
    private fun isScene(method: Method) = method.declaringClass.name.startsWith(MODEL) &&
        !Modifier.isStatic(method.modifiers) && !Modifier.isAbstract(method.modifiers) &&
        method.returnType == Void.TYPE && method.parameterTypes.contentEquals(
            arrayOf(Integer.TYPE, String::class.java, JSONObject::class.java))
    companion object {
        private const val MODEL = "com.tencent.mm.plugin.luckymoney.model."
        private val ViewType = android.view.View::class.java
    }
}
