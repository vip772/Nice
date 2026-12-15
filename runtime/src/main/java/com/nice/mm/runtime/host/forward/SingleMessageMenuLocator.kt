package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext
internal class SingleMessageMenuLocator(private val host: ForwardHost) {
    val HCHAT_REPEAT_MENU_ITEM_ID = 0x48435250
    val HCHAT_FORWARD_MENU_ITEM_ID = 0x48434657
    fun menuCreateMethods(context: FeatureContext, logger: (String, Throwable?) -> Unit) = listOf(host.targets.exact(
        if (host.profile == com.nice.mm.core.host.HostProfile.V8080_3220)
            "Lcom/tencent/mm/ui/chatting/viewitems/o0;->a(Lak5/h4;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V"
        else "Lcom/tencent/mm/ui/chatting/viewitems/o0;->a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V"))
    fun menuClickMethods(context: FeatureContext, logger: (String, Throwable?) -> Unit) = listOf(host.targets.exact(
        "Lcom/tencent/mm/ui/chatting/viewitems/r0;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V"))
}
