# file_id=13 method_idx=27013 source="/sdcard/微信/微信8078.apk" entry="classes6.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->onDraw(Landroid/graphics/Canvas;)V"
.method public onDraw(Landroid/graphics/Canvas;)V
    .registers 13

    const-string v0, "canvas"
    invoke-static {v12, v0}, Lkotlin/jvm/internal/o;->h(Ljava/lang/Object;Ljava/lang/String;)V
    invoke-super {v11, v12}, Landroid/view/View;->onDraw(Landroid/graphics/Canvas;)V
    iget v0, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->d:I
    iget-object v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->e:Landroid/graphics/Paint;
    invoke-virtual {v1, v0}, Landroid/graphics/Paint;->setColor(I)V
    sget-object v0, Landroid/graphics/Paint$Style;->FILL:Landroid/graphics/Paint$Style;
    invoke-virtual {v1, v0}, Landroid/graphics/Paint;->setStyle(Landroid/graphics/Paint$Style;)V
    const/16 v0, 0x14
    invoke-static {v0}, Llp/h;->b(I)Z
    move-result v0
    if-eqz v0, :label_0043
    iget-object v2, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->f:Landroid/graphics/Path;
    invoke-virtual {v11}, Landroid/view/View;->getLeft()I
    move-result v0
    int-to-float v3, v0
    invoke-virtual {v11}, Landroid/view/View;->getTop()I
    move-result v0
    int-to-float v4, v0
    invoke-virtual {v11}, Landroid/view/View;->getRight()I
    move-result v0
    int-to-float v5, v0
    invoke-virtual {v11}, Landroid/view/View;->getBottom()I
    move-result v0
    int-to-float v6, v0
    iget-object v7, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->g:[F
    sget-object v8, Landroid/graphics/Path$Direction;->CCW:Landroid/graphics/Path$Direction;
    invoke-virtual/range {v2 .. v8}, Landroid/graphics/Path;->addRoundRect(FFFF[FLandroid/graphics/Path$Direction;)V
    iget-object v0, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->f:Landroid/graphics/Path;
    invoke-virtual {v12, v0, v1}, Landroid/graphics/Canvas;->drawPath(Landroid/graphics/Path;Landroid/graphics/Paint;)V
    invoke-virtual {v0}, Landroid/graphics/Path;->reset()V
    goto/16 :label_00dc
    :label_0043
    invoke-virtual {v11}, Landroid/view/View;->getLeft()I
    move-result v0
    int-to-float v0, v0
    invoke-virtual {v11}, Landroid/view/View;->getTop()I
    move-result v1
    int-to-float v1, v1
    invoke-virtual {v11}, Landroid/view/View;->getLeft()I
    move-result v2
    int-to-float v2, v2
    iget v3, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->h:F
    const/4 v4, 0x2
    int-to-float v4, v4
    mul-float/2addr v3, v4
    add-float/2addr v2, v3
    invoke-virtual {v11}, Landroid/view/View;->getTop()I
    move-result v3
    int-to-float v3, v3
    iget v5, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->h:F
    mul-float/2addr v5, v4
    add-float/2addr v3, v5
    iget-object v5, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->i:Landroid/graphics/RectF;
    invoke-virtual {v5, v0, v1, v2, v3}, Landroid/graphics/RectF;->set(FFFF)V
    invoke-virtual {v11}, Landroid/view/View;->getRight()I
    move-result v0
    int-to-float v0, v0
    iget v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->h:F
    mul-float/2addr v1, v4
    sub-float/2addr v0, v1
    invoke-virtual {v11}, Landroid/view/View;->getTop()I
    move-result v1
    int-to-float v1, v1
    invoke-virtual {v11}, Landroid/view/View;->getRight()I
    move-result v2
    int-to-float v2, v2
    invoke-virtual {v11}, Landroid/view/View;->getTop()I
    move-result v3
    int-to-float v3, v3
    iget v5, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->h:F
    mul-float/2addr v5, v4
    add-float/2addr v3, v5
    iget-object v4, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->m:Landroid/graphics/RectF;
    invoke-virtual {v4, v0, v1, v2, v3}, Landroid/graphics/RectF;->set(FFFF)V
    iget-object v6, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->i:Landroid/graphics/RectF;
    const/high16 v7, 0x43340000
    const/high16 v8, 0x42b40000
    const/4 v9, 0x1
    iget-object v10, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->e:Landroid/graphics/Paint;
    move-object v5, v12
    invoke-virtual/range {v5 .. v10}, Landroid/graphics/Canvas;->drawArc(Landroid/graphics/RectF;FFZLandroid/graphics/Paint;)V
    iget-object v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->m:Landroid/graphics/RectF;
    const/high16 v2, 0x43870000
    const/high16 v3, 0x42b40000
    const/4 v4, 0x1
    iget-object v5, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->e:Landroid/graphics/Paint;
    move-object v0, v12
    invoke-virtual/range {v0 .. v5}, Landroid/graphics/Canvas;->drawArc(Landroid/graphics/RectF;FFZLandroid/graphics/Paint;)V
    invoke-virtual {v11}, Landroid/view/View;->getLeft()I
    move-result v0
    int-to-float v0, v0
    iget v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->h:F
    add-float v3, v0, v1
    invoke-virtual {v11}, Landroid/view/View;->getTop()I
    move-result v0
    int-to-float v4, v0
    invoke-virtual {v11}, Landroid/view/View;->getRight()I
    move-result v0
    int-to-float v0, v0
    iget v6, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->h:F
    sub-float v5, v0, v6
    iget-object v7, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->e:Landroid/graphics/Paint;
    move-object v2, v12
    invoke-virtual/range {v2 .. v7}, Landroid/graphics/Canvas;->drawRect(FFFFLandroid/graphics/Paint;)V
    invoke-virtual {v11}, Landroid/view/View;->getLeft()I
    move-result v0
    int-to-float v2, v0
    invoke-virtual {v11}, Landroid/view/View;->getTop()I
    move-result v0
    int-to-float v0, v0
    iget v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->h:F
    add-float v3, v0, v1
    invoke-virtual {v11}, Landroid/view/View;->getRight()I
    move-result v0
    int-to-float v4, v0
    invoke-virtual {v11}, Landroid/view/View;->getBottom()I
    move-result v0
    int-to-float v5, v0
    iget-object v6, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;->e:Landroid/graphics/Paint;
    move-object v1, v12
    invoke-virtual/range {v1 .. v6}, Landroid/graphics/Canvas;->drawRect(FFFFLandroid/graphics/Paint;)V
    :label_00dc
    return-void
.end method
