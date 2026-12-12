# file_id=0 method_idx=26273 source="/tmp/wechat8078_dex/classes16.dex" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/b0;->onScrollStateChanged(Landroid/widget/AbsListView;I)V"
.method public onScrollStateChanged(Landroid/widget/AbsListView;I)V
    .registers 15

    const-string v0, "com/tencent/mm/plugin/taskbar/ui/TaskBarAnimController"
    const-string v1, "android/widget/AbsListView$OnScrollListener"
    const-string/jumbo v2, "onScrollStateChanged"
    const-string v3, "(Landroid/widget/AbsListView;I)V"
    new-instance v4, Ljava/util/ArrayList;
    invoke-direct {v4}, Ljava/util/ArrayList;-><init>()V
    invoke-virtual {v4, v13}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v14}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v13
    invoke-virtual {v4, v13}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-virtual {v4}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v5
    invoke-virtual {v4}, Ljava/util/ArrayList;->clear()V
    move-object v4, v12
    invoke-static/range {v0 .. v5}, Lym0/a;->b(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;[Ljava/lang/Object;)V
    invoke-static {v14}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v13
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->l()Z
    move-result v0
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v0
    filled-new-array {v13, v0}, [Ljava/lang/Object;
    move-result-object v13
    const-string/jumbo v0, "onScrollStateChanged scrollState: %d, isMoveUp: %b"
    const-string v1, "MicroMsg.TaskBarAnimController"
    invoke-static {v1, v0, v13}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    const/4 v13, 0x1
    iput-boolean v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->t:Z
    const/4 v0, 0x4
    const-string v2, "(Landroid/widget/AbsListView;I)V"
    const-string/jumbo v3, "onScrollStateChanged"
    const-string v4, "android/widget/AbsListView$OnScrollListener"
    const-string v5, "com/tencent/mm/plugin/taskbar/ui/TaskBarAnimController"
    const/4 v6, -0x1
    const/4 v7, 0x0
    if-eqz v14, :label_006c
    if-ne v14, v6, :label_004f
    goto :label_006c
    :label_004f
    const/4 v1, 0x2
    if-ne v14, v1, :label_0058
    iput-boolean v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->x1:Z
    iput-boolean v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->Q:Z
    goto/16 :label_0100
    :label_0058
    if-ne v14, v13, :label_0100
    iput-boolean v7, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->x1:Z
    iput-boolean v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->M:Z
    iput-boolean v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->Q:Z
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->l()Z
    move-result v13
    if-eqz v13, :label_0100
    iput-boolean v7, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->x1:Z
    iput v0, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->J:I
    goto/16 :label_0100
    :label_006c
    iput-boolean v7, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->Q:Z
    iget-boolean v8, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->x0:Z
    if-eqz v8, :label_009a
    if-nez v14, :label_009a
    const-string/jumbo v13, "isScrollingByAnim True!!!"
    invoke-static {v1, v13}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iput-boolean v7, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->x0:Z
    iget-boolean v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->P:Z
    if-eqz v13, :label_0096
    iget-object v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->o:Ljava/util/List;
    invoke-interface {v13}, Ljava/util/List;->iterator()Ljava/util/Iterator;
    move-result-object v13
    :label_0086
    invoke-interface {v13}, Ljava/util/Iterator;->hasNext()Z
    move-result v14
    if-eqz v14, :label_0096
    invoke-interface {v13}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v14
    check-cast v14, Lcom/tencent/mm/plugin/taskbar/ui/q;
    invoke-interface {v14}, Lcom/tencent/mm/plugin/taskbar/ui/q;->e()V
    goto :label_0086
    :label_0096
    invoke-static {v12, v5, v4, v3, v2}, Lym0/a;->h(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    return-void
    :label_009a
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->h()I
    move-result v8
    add-int/lit8 v8, v8, -0x3c
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->l()Z
    move-result v9
    invoke-static {v9}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v9
    invoke-static {v8}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v10
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->r()I
    move-result v11
    invoke-static {v11}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v11
    filled-new-array {v9, v10, v11}, [Ljava/lang/Object;
    move-result-object v9
    const-string v10, "checkOpen moveUp:%b offset:%d openLimit:%d"
    invoke-static {v1, v10, v9}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v9, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->g:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-eqz v9, :label_00c8
    invoke-virtual {v9}, Landroid/view/View;->getBottom()I
    move-result v9
    if-gtz v9, :label_00c8
    goto :label_00d6
    :label_00c8
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->l()Z
    move-result v9
    if-nez v9, :label_00d6
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->r()I
    move-result v9
    if-le v8, v9, :label_00d6
    move v8, v13
    goto :label_00d7
    :label_00d6
    move v8, v7
    :label_00d7
    if-eqz v8, :label_00e1
    const-wide/16 v13, 0x0
    const/16 v0, 0x258
    invoke-virtual {v12, v7, v13, v14, v0}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->q(ZJI)V
    goto :label_0100
    :label_00e1
    invoke-virtual {v12}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->l()Z
    move-result v8
    if-eqz v8, :label_00f3
    if-ne v14, v6, :label_00f3
    const-string/jumbo v13, "onScrollStateChanged closeHeader"
    invoke-static {v1, v13}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v12, v0}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->b(I)V
    goto :label_0100
    :label_00f3
    if-ne v14, v6, :label_0100
    const-string/jumbo v14, "onScrollStateChanged closeHeader auto"
    invoke-static {v1, v14}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v12, v7}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->b(I)V
    iput-boolean v13, v12, Lcom/tencent/mm/plugin/taskbar/ui/b0;->H:Z
    :label_0100
    invoke-static {v12, v5, v4, v3, v2}, Lym0/a;->h(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    return-void
.end method
