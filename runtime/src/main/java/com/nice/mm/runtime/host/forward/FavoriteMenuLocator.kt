package com.nice.mm.runtime.host.forward
internal class FavoriteMenuLocator(private val host: ForwardHost) {
    private val modern = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    private val menu = if (modern) "ak5/h4" else "kj5/i4"
    private val detail = if (modern) "lf2" else "de2"
    fun menuCreateMethods() =
        (if (modern) listOf("cd", "ya") else listOf("gc", "ea")).map {
            host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->a(L$menu;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V") } +
        host.targets.exact("L$detail/m;->a(L$menu;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V") +
        (if (modern) listOf("c2", "d5") else listOf("v1", "w4")).map {
            host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V") }
    fun menuClickMethods() =
        (if (modern) listOf("dd", "cb", "h2", "h5") else listOf("hc", "ia", "a2", "a5")).map {
            host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V") } +
        host.targets.exact("L$detail/n;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V")
    fun selectClickMethods() = (if (modern) listOf("FavSelectUI", "ia", "q2", "w5") else listOf("FavSelectUI", "o9", "j2", "p5")).map {
        host.targets.exact("Lcom/tencent/mm/plugin/fav/ui/$it;->onItemClick(Landroid/widget/AdapterView;Landroid/view/View;IJ)V")
    }
}
