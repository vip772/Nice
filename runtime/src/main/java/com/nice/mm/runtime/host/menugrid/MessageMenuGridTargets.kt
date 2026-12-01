package com.nice.mm.runtime.host.menugrid

import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.PopupWindow
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier

/** The source's verified 8.0.78/3180 declarations, resolved once on Nice's control worker. */
internal class MessageMenuGridTargets(loader: ClassLoader) {
    private val owner = Class.forName("eu5.s0", false, loader)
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
        // f5 wraps the concrete native content before delegating to PopupWindow.
        setContent = instance(popup.type, "setContentView", Void.TYPE, View::class.java)
        check(setContent.declaringClass.name == "kj5.f5")
        show = instance(owner, "p", java.lang.Boolean.TYPE, Integer.TYPE, Integer.TYPE)
        showAt = instance(PopupWindow::class.java, "showAtLocation", Void.TYPE,
            View::class.java, Integer.TYPE, Integer.TYPE, Integer.TYPE)
        val menuOwner = Class.forName("com.tencent.mm.ui.chatting.viewitems.o0", false, loader)
        val menuType = Class.forName("kj5.i4", false, loader)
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
