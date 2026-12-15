package com.nice.mm.runtime.host.menugrid

import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.PopupWindow
import com.nice.mm.core.host.HostProfile
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** Resolve one exact menu family on the control worker; no cross-profile fallback. */
internal class MessageMenuGridTargets(loader: ClassLoader, profile: HostProfile) {
    val modern = when (profile) {
        HostProfile.V8078_3180 -> false
        HostProfile.V8080_3220 -> true
        else -> error("Unsupported native menu profile")
    }
    private val owner = Class.forName(if (modern) "zu5.s0" else "eu5.s0", false, loader)
    val binding: Field = field("t")
    val model: Field = field("x")
    val popup: Field = field("m")
    val anchor: Field = field("f")
    val heightFlag: Field = field("F")
    val bind: Method
    val create: Method
    val setContent: Method
    val showAt: Method
    val show: Method

    init {
        check(binding.type.isInterface && heightFlag.type == java.lang.Boolean.TYPE)
        check(Menu::class.java.isAssignableFrom(model.type))
        check(View::class.java.isAssignableFrom(anchor.type))
        check(PopupWindow::class.java.isAssignableFrom(popup.type))
        bind = binding.type.declaredMethods.single {
            it.returnType == Void.TYPE && !Modifier.isStatic(it.modifiers) &&
                it.parameterTypes.contentEquals(arrayOf(View::class.java, Integer.TYPE, MenuItem::class.java))
        }.apply { isAccessible = true }
        // The native popup wraps the content before delegating to PopupWindow.
        setContent = instance(popup.type, "setContentView", Void.TYPE, View::class.java)
        check(setContent.declaringClass.name == if (modern) "ak5.e5" else "kj5.f5")
        show = instance(owner, "p", java.lang.Boolean.TYPE, Integer.TYPE, Integer.TYPE)
        showAt = instance(PopupWindow::class.java, "showAtLocation", Void.TYPE,
            View::class.java, Integer.TYPE, Integer.TYPE, Integer.TYPE)
        val menuOwner = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader)
        val menuType = Class.forName(if (modern) "ak5.h4" else "kj5.i4", false, loader)
        check(model.type == menuType)
        if (modern) check(binding.type.name == "ak5.s4" && bind.name == "a")
        create = instance(menuOwner, "a", Void.TYPE, menuType, View::class.java,
            android.view.ContextMenu.ContextMenuInfo::class.java)
    }

    private fun field(name: String): Field = owner.getDeclaredField(name).apply {
        check(!Modifier.isStatic(modifiers))
        isAccessible = true
    }

    private fun instance(type: Class<*>, name: String, result: Class<*>, vararg parameters: Class<*>): Method =
        type.getDeclaredMethod(name, *parameters).apply {
            check(returnType == result && !Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
            isAccessible = true
        }
}
