package com.nice.mm.runtime.host.forward
import com.nice.mm.core.feature.FeatureContext
internal class FavoriteMenuLocator(private val host: ForwardHost) {
    val HCHAT_GENERIC_FAVORITE_FORWARD_MENU_ITEM_ID = 0x48434641
    val HCHAT_VOICE_FAVORITE_FORWARD_MENU_ITEM_ID = 0x48435646
    fun menuCreateMethods(context: FeatureContext, includeDetails: Boolean, logger: (String, Throwable?) -> Unit) =
        listOf("gc", "ea").map { host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V") } +
        listOf("v1", "w4").map { host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V") }
    fun menuClickMethods(context: FeatureContext, includeDetails: Boolean, logger: (String, Throwable?) -> Unit) =
        listOf("hc", "ia", "a2", "a5").map { host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V") }
}
