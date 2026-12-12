# file_id=0 method_idx=26267 source="/tmp/wechat8078_dex/classes16.dex" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/b0;->k()Z"
.method public k()Z
    .registers 4

    iget-object v0, v3, Lcom/tencent/mm/plugin/taskbar/ui/b0;->g:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    invoke-virtual {v0}, Landroid/view/View;->getBottom()I
    iget-object v1, v3, Lcom/tencent/mm/plugin/taskbar/ui/b0;->f:Lcom/tencent/mm/plugin/taskbar/ui/t;
    invoke-interface {v1}, Lcom/tencent/mm/plugin/taskbar/ui/t;->getFirstVisiblePosition()I
    invoke-virtual {v0}, Landroid/view/View;->getBottom()I
    move-result v0
    iget v2, v3, Lcom/tencent/mm/plugin/taskbar/ui/b0;->n:I
    add-int/lit8 v2, v2, 0xa
    if-lt v0, v2, :label_001c
    invoke-interface {v1}, Lcom/tencent/mm/plugin/taskbar/ui/t;->getFirstVisiblePosition()I
    move-result v0
    if-nez v0, :label_001c
    const/4 v0, 0x1
    goto :label_001d
    :label_001c
    const/4 v0, 0x0
    :label_001d
    return v0
.end method
