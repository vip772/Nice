# file_id=0 method_idx=26260 source="/tmp/wechat8078_dex/classes16.dex" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/b0;->b(I)V"
.method public b(I)V
    .registers 7

    invoke-virtual {v5}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->k()Z
    move-result v0
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v0
    invoke-static {v6}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v1
    filled-new-array {v0, v1}, [Ljava/lang/Object;
    move-result-object v0
    const-string v1, "MicroMsg.TaskBarAnimController"
    const-string v2, "closeHeader isVisibleHeader: %b, reason: %d"
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->B:Ljava/lang/Runnable;
    iget-object v1, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->f:Lcom/tencent/mm/plugin/taskbar/ui/t;
    if-eqz v0, :label_0026
    invoke-interface {v1}, Lcom/tencent/mm/plugin/taskbar/ui/t;->a()Landroid/view/View;
    move-result-object v0
    iget-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->B:Ljava/lang/Runnable;
    invoke-virtual {v0, v2}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    :label_0026
    const/16 v0, 0xb
    const/4 v2, 0x1
    const/4 v3, 0x0
    iget-object v4, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->g:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-ne v6, v0, :label_003d
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->z:Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;->b()Z
    move-result v0
    if-eqz v0, :label_0040
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->z:Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;->a()V
    move v0, v2
    goto :label_0041
    :label_003d
    invoke-virtual {v4}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    :label_0040
    move v0, v3
    :label_0041
    if-eqz v0, :label_0044
    return-void
    :label_0044
    iput-boolean v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->I:Z
    iput-boolean v3, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->K1:Z
    invoke-virtual {v5, v3}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->t(I)V
    invoke-virtual {v5}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->k()Z
    move-result v0
    if-nez v0, :label_0055
    invoke-virtual {v5, v3}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->n(Z)V
    return-void
    :label_0055
    iput-boolean v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->x0:Z
    invoke-interface {v1}, Lcom/tencent/mm/plugin/taskbar/ui/t;->a()Landroid/view/View;
    move-result-object v0
    iget-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->l1:Ljava/lang/Runnable;
    invoke-virtual {v0, v2}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    invoke-interface {v1}, Lcom/tencent/mm/plugin/taskbar/ui/t;->a()Landroid/view/View;
    move-result-object v0
    new-instance v1, Lcom/tencent/mm/plugin/taskbar/ui/i0;
    invoke-direct {v1, v5, v6}, Lcom/tencent/mm/plugin/taskbar/ui/i0;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/b0;I)V
    iput-object v1, v5, Lcom/tencent/mm/plugin/taskbar/ui/b0;->l1:Ljava/lang/Runnable;
    invoke-virtual {v0, v1}, Landroid/view/View;->post(Ljava/lang/Runnable;)Z
    return-void
.end method
