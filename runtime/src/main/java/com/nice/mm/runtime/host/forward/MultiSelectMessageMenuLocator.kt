package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext
import java.lang.reflect.Method
internal class MultiSelectMessageMenuLocator(private val host: ForwardHost) {
    fun menuCreateMethod(context: FeatureContext, logger: (String, Throwable?) -> Unit) = host.targets.exact(
        "Lcom/tencent/mm/ui/chatting/component/m5;->onCreateMMMenu(Lkj5/i4;)V")
    fun menuClickMethod(context: FeatureContext, logger: (String, Throwable?) -> Unit) = host.targets.exact(
        "Lcom/tencent/mm/ui/chatting/component/n5;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V")
    fun multiSelectExitMethod(context: FeatureContext, click: Method, logger: (String, Throwable?) -> Unit) = host.targets.exact(
        "Lcom/tencent/mm/ui/chatting/component/b5;->v0()V")
}
