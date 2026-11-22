# file_id=7 method_idx=26281 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/b0;->v(FII)V"
.method public final v(FII)V
    .registers 6

    const/high16 v0, 0x437f0000
    mul-float/2addr v0, v3
    float-to-int v0, v0
    const v1, 0xffffff
    and-int/2addr v4, v1
    shl-int/lit8 v0, v0, 0x18
    or-int/2addr v4, v0
    iget-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/b0;->p:Luo4/a;
    if-eqz v0, :label_0012
    invoke-interface {v0, v3, v4, v5}, Luo4/a;->a(FII)V
    :label_0012
    iget-object v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/b0;->g:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-eqz v3, :label_001d
    iget-object v3, v3, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->y:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;
    if-eqz v3, :label_001d
    invoke-virtual {v3, v4}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->setDrawColor(I)V
    :label_001d
    return-void
.end method
