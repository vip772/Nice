package com.nice.mm.runtime.host.forward

/** Audited 8.0.78 declarations. A missing method aborts installation before menus are exposed. */
internal class SnsContextMenuLocator(private val host: ForwardHost) {
    fun create() = host.targets.exact("Lcom/tencent/mm/plugin/sns/ui/listener/h1;->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V")
    fun bind() = host.targets.exact("Lcom/tencent/mm/plugin/sns/ui/listener/c;->e(Landroid/view/View;Ljava/lang/String;Lcom/tencent/mm/protocal/protobuf/TimeLineObject;)V")
    fun clicks() = listOf("com/tencent/mm/plugin/sns/ui/listener/c", "gk4/c", "gk4/d", "gk4/n0").map {
        host.targets.exact("L$it;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V")
    }
    fun fold() = host.targets.exact("Lfk4/u0;->invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;")
}
