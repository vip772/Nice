package com.nice.mm.runtime.host.forward
internal class FavoriteMenuLocator(private val host: ForwardHost) {
    fun menuCreateMethods() =
        listOf("gc", "ea").map { host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V") } +
        listOf(host.targets.exact("Lde2/m;->a(Lkj5/i4;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V")) +
        listOf("v1", "w4").map { host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V") }
    fun menuClickMethods() =
        listOf("hc", "ia", "a2", "a5").map { host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V") } +
        listOf(host.targets.exact("Lde2/n;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V"))
    fun selectClickMethods() = listOf("FavSelectUI", "o9", "j2", "p5").map {
        host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V")
    }
}
