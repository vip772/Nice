# file_id=7 method_idx=26372 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/r0;->run()V"
.method public run()V
    .registers 4

    sget v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->P:I
    iget-object v0, v3, Lcom/tencent/mm/plugin/taskbar/ui/r0;->d:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->p()V
    invoke-static {}, Lcom/tencent/mm/ui/gk;->D()Z
    move-result v1
    if-eqz v1, :label_0020
    invoke-virtual {v0}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v1
    const v2, 0x7f060480
    invoke-virtual {v1, v2}, Landroid/content/res/Resources;->getColor(I)I
    move-result v1
    iget-object v0, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->y:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;
    if-eqz v0, :label_0032
    invoke-virtual {v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->setDrawColor(I)V
    goto :label_0032
    :label_0020
    invoke-virtual {v0}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v1
    const v2, 0x7f060914
    invoke-virtual {v1, v2}, Landroid/content/res/Resources;->getColor(I)I
    move-result v1
    iget-object v0, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->y:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;
    if-eqz v0, :label_0032
    invoke-virtual {v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->setDrawColor(I)V
    :label_0032
    return-void
.end method
