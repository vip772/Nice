# file_id=15 method_idx=6441 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Lcom/tencent/mm/contact/s;->K2(I)V"
.method public K2(I)V
    .registers 4

    iget v0, v2, Lim/f2;->T:I
    sget-boolean v1, Lcom/tencent/mm/sdk/platformtools/y8;->a:Z
    const/4 v1, 0x1
    if-ne v0, v3, :label_0009
    move v0, v1
    goto :label_000a
    :label_0009
    const/4 v0, 0x0
    :label_000a
    if-nez v0, :label_0013
    iput v3, v2, Lim/f2;->T:I
    iput-boolean v1, v2, Lim/f2;->u:Z
    invoke-virtual {v2}, Lcom/tencent/mm/contact/s;->j2()I
    :label_0013
    return-void
.end method
