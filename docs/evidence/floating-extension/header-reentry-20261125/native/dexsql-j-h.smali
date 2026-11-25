# file_id=2 method_idx=28947 source="/sdcard/Download/微信8078.apk" entry="classes11.dex" descriptor="Lcom/tencent/mm/ui/j;->h(I)V"
.method public h(I)V
    .registers 4

    iget-object v0, v2, Lcom/tencent/mm/ui/j;->e:Landroid/widget/TextView;
    if-eqz v0, :label_001d
    if-lez v3, :label_0018
    iput v3, v2, Lcom/tencent/mm/ui/j;->s:I
    iget-boolean v1, v2, Lcom/tencent/mm/ui/j;->u:Z
    if-eqz v1, :label_001d
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    invoke-static {v3}, Ljava/lang/Integer;->toString(I)Ljava/lang/String;
    move-result-object v3
    invoke-virtual {v0, v3}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    goto :label_001d
    :label_0018
    const/16 v3, 0x8
    invoke-virtual {v0, v3}, Landroid/view/View;->setVisibility(I)V
    :label_001d
    return-void
.end method
