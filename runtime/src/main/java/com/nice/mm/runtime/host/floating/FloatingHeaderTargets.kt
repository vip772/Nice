package com.nice.mm.runtime.host.floating

import android.content.Context
import android.graphics.Rect
import android.os.Bundle
import android.util.AttributeSet
import com.nice.mm.core.feature.FeatureContext
import com.nice.mm.core.host.DexQuery
import com.nice.mm.runtime.host.HostDomains
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType

/** Resolved once by the feature installation worker; UI callbacks only use these handles. */
internal class FloatingHeaderTargets(context: FeatureContext, private val loader: ClassLoader) {
    val contract = FloatingHostContract.forProfile(context.hostProfile())
    private fun type(name: String): Class<*> = Class.forName(name, false, loader)
    private fun inherited(owner: Class<*>, name: String, vararg parameters: Class<*>): Method {
        var current: Class<*>? = owner
        while (current != null) {
            try {
                return current.getDeclaredMethod(name, *parameters).apply {
                    check(!Modifier.isStatic(modifiers) && !Modifier.isAbstract(modifiers))
                    isAccessible = true
                }
            } catch (_: NoSuchMethodException) { current = current.superclass }
        }
        throw NoSuchMethodException("Floating header declaration missing: $name")
    }
    private fun constructor(owner: Class<*>): Constructor<*> =
        owner.getDeclaredConstructor(Context::class.java, AttributeSet::class.java).apply { isAccessible = true }

    val chattingLayoutClass = type("com.tencent.mm.pluginsdk.ui.chat.ChattingUILayout")
    val chattingUiClass = type("com.tencent.mm.ui.chatting.ChattingUI")
    val tipsGroupClass = type("com.tencent.mm.ui.tipsbar.ChatTipsBarGroup")
    val recyclerClass = type("androidx.recyclerview.widget.RecyclerView")
    val chattingLayoutConstructor = constructor(chattingLayoutClass)
    val tipsGroupConstructor = constructor(tipsGroupClass)
    val footerAttached = inherited(type("com.tencent.mm.pluginsdk.ui.chat.ChatFooter"), "onAttachedToWindow")
    val chattingLayoutOnLayout = inherited(chattingLayoutClass, "onLayout", Boolean::class.javaPrimitiveType!!,
        Integer.TYPE, Integer.TYPE, Integer.TYPE, Integer.TYPE)
    val chattingLayoutFitInsets = inherited(chattingLayoutClass, "fitSystemWindows", Rect::class.java)
    val convBoxOnCreate = inherited(type("com.tencent.mm.ui.conversation.ConvBoxServiceConversationUI"),
        "onCreate", Bundle::class.java)
    val baseConversationResume = inherited(type("com.tencent.mm.ui.conversation.BaseConversationUI"), "resumeMainFragment")
    val tipsSetPaddingTop = tipsGroupClass.declaredMethods.single {
        it.name == "setListViewPaddingTop" && it.returnType == Void.TYPE && !Modifier.isStatic(it.modifiers)
    }.apply { isAccessible = true }
    val tipsData: Field = tipsGroupClass.declaredFields.single { it.type == ArrayList::class.java }.apply { isAccessible = true }

    private val dex = context.capability(HostDomains.DEX).get()
    private fun animation(id: String, fieldCount: Int, verified: String): Method = dex.locate(
        DexQuery("floating_header.$id", 1, emptyList(), "", "void",
            listOf("android.animation.ValueAnimator"), 0,
            listOf("Landroid/animation/ValueAnimator;->getAnimatedFraction()F",
                "Landroid/view/View;->setOutlineProvider(Landroid/view/ViewOutlineProvider;)V",
                "Landroid/view/View;->invalidate()V"),
            listOf("android.animation.ValueAnimator\$AnimatorUpdateListener"),
            List(fieldCount - 1) { "int" } + tipsGroupClass.name, fieldCount, -1), verified,
    ).apply {
        check(name == "onAnimationUpdate" && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    val tipsExpandAnimationUpdate = animation("tips_expand", 2,
        "Lcom/tencent/mm/ui/tipsbar/g;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V")
    val tipsFoldAnimationUpdate = animation("tips_fold", 3,
        "Lcom/tencent/mm/ui/tipsbar/j;->onAnimationUpdate(Landroid/animation/ValueAnimator;)V")
    val animationGroupFields: Map<Class<*>, Field> = listOf(tipsExpandAnimationUpdate, tipsFoldAnimationUpdate)
        .associate { method -> method.declaringClass to method.declaringClass.declaredFields.single {
            it.type == tipsGroupClass
        }.apply { isAccessible = true } }

    // Resolve the count method before any UI exists. The host adapter is the unique no-argument
    // int method on a class retaining its ChatTipsBarGroup, exactly the source adapter contract.
    val tipsAdapterCount: Method = dex.locate(DexQuery("floating_header.tips_count", 1, emptyList(), "", "int",
        emptyList(), 0, emptyList(), emptyList(), listOf(tipsGroupClass.name), -1, -1),
        contract.tipsCount).apply {
        check(!isSynthetic && !Modifier.isStatic(modifiers))
        isAccessible = true
    }
    val tipsAdapterGroup: Field = tipsAdapterCount.declaringClass.declaredFields.single {
        it.type == tipsGroupClass
    }.apply { isAccessible = true }

    private val overlayClass = type("androidx.appcompat.widget.ActionBarOverlayLayout")
    val setOverlayMode: Method = inherited(overlayClass, "setOverlayMode", Boolean::class.javaPrimitiveType!!)
    // 3180 setOverlayMode writes n (and recomputes legacy m); exact declaration checked above.
    val overlayMode: Field = overlayClass.getDeclaredField("n").apply {
        check(type == Boolean::class.javaPrimitiveType); isAccessible = true
    }
    private val wrapperClass = runCatching { type("com.tencent.mm.ui.widget.EdgeToEdgeWrapperLayout") }.getOrNull()
    val setStatusStrategy: Method? = wrapperClass?.declaredMethods?.singleOrNull {
        it.name == "setStatusBarStrategy" && it.parameterCount == 1 && it.parameterTypes[0].isEnum
    }?.apply { isAccessible = true }
    val statusStrategyField: Field? = wrapperClass?.declaredFields?.singleOrNull {
        it.type == setStatusStrategy?.parameterTypes?.single()
    }?.apply { isAccessible = true }
    val hiddenStatusStrategy: Any? = setStatusStrategy?.parameterTypes?.single()?.enumConstants?.singleOrNull {
        (it as Enum<*>).name == "ALWAYS_HIDE"
    }
    // 3180 has no getStatusBarColor(). Both wrappers render i/m in the shared base class.
    private val statusClass = type("com.tencent.mm.ui.statusbar.DrawStatusBarFrameLayout")
    val statusBackground: Field = statusClass.getDeclaredField("i").apply {
        check(type == Integer.TYPE); isAccessible = true
    }
    val statusForeground: Field = statusClass.getDeclaredField("m").apply {
        check(type == Integer.TYPE); isAccessible = true
    }
    val statusOverlay: Field = statusClass.getDeclaredField("n").apply {
        check(type == Boolean::class.javaPrimitiveType); isAccessible = true
    }
    val setStatusOverlay: Method = inherited(statusClass, "M", Boolean::class.javaPrimitiveType!!)
    // Only inspect declared field metadata on the worker, never call arbitrary host getters.
    val decorationLists: List<Field> = generateSequence(recyclerClass) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }
        .filter { field ->
            if (field.type != ArrayList::class.java) false else {
                val generic = field.genericType as? ParameterizedType
                val element = generic?.actualTypeArguments?.singleOrNull() as? Class<*>
                element?.declaredMethods?.any { it.name == "getItemOffsets" } == true
            }
        }.onEach { it.isAccessible = true }.toList()
}
