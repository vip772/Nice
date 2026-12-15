package com.nice.mm.runtime.host.forward

/** Reviewed profile declarations. A missing method aborts before menus are exposed. */
internal class SnsContextMenuLocator(private val host: ForwardHost) {
    private val current = host.profile == com.nice.mm.core.host.HostProfile.V8080_3220
    fun create() = host.targets.exact("Lcom/tencent/mm/plugin/sns/ui/listener/h1;->onCreateContextMenu(Landroid/view/ContextMenu;Landroid/view/View;Landroid/view/ContextMenu\$ContextMenuInfo;)V")
    fun bind() = host.targets.exact("Lcom/tencent/mm/plugin/sns/ui/listener/c;->e(Landroid/view/View;Ljava/lang/String;Lcom/tencent/mm/protocal/protobuf/TimeLineObject;)V")
    fun clicks() = listOf("com/tencent/mm/plugin/sns/ui/listener/c",
        if (current) "zk4/c" else "gk4/c", if (current) "zk4/d" else "gk4/d",
        if (current) "zk4/n0" else "gk4/n0").map {
        host.targets.exact("L$it;->onMMMenuItemSelected(Landroid/view/MenuItem;I)V")
    }
    fun fold() = host.targets.exact(if (current) "Lyk4/w0;->invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;"
        else "Lfk4/u0;->invokeSuspend(Ljava/lang/Object;)Ljava/lang/Object;")
}
