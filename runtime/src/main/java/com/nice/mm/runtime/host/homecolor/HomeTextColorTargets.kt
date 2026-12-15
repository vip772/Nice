package com.nice.mm.runtime.host.homecolor
import android.content.Context
import android.util.AttributeSet
import android.view.View
import android.view.ViewGroup
import com.nice.mm.core.host.HostProfile
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Exact declarations resolved on the worker before installing any native hook. */
internal class HomeTextColorTargets(private val loader: ClassLoader, profile: HostProfile) {
    private val contract = HomeTextColorContract.forProfile(profile)
    private fun type(name: String) = Class.forName(name, false, loader)
    private fun method(owner: String, name: String, returns: Class<*>, vararg args: Class<*>): Method =
        type(owner).getDeclaredMethod(name, *args).apply {
            check(returnType == returns && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers)) {
                "Unsupported homepage native declaration"
            }
            isAccessible = true
        }
    private fun adapter(owner: String) = method(owner, "getView", View::class.java,
        Integer.TYPE, View::class.java, ViewGroup::class.java)
    val conversation = adapter(contract.conversation)
    val contacts = adapter("com.tencent.mm.ui.contact.e")
    val preference = adapter("com.tencent.mm.ui.base.preference.g0")
    val holder = method(contract.binder, "b", Void.TYPE, type(contract.holder), View::class.java)
    val modernBind = method(contract.binder, "a", Void.TYPE, Integer.TYPE, type(contract.holder),
        type(contract.item), type(contract.message))
    val factory = method(contract.factory, "onCreateView", View::class.java,
        String::class.java, Context::class.java, AttributeSet::class.java)
    // Preserve the source's RecyclerView bridge signatures, not the different vv5.s0 E0/F0 delegates.
    val recycler = listOf(
        method(RECYCLER, "O", Void.TYPE, type("androidx.recyclerview.widget.k3"), Integer.TYPE),
        method(RECYCLER, "P", Void.TYPE, type("androidx.recyclerview.widget.k3"), Integer.TYPE, List::class.java)
    )
    private companion object {
        const val RECYCLER = "com.tencent.mm.view.recyclerview.WxRecyclerAdapter"
    }
}
