# file_id=15 method_idx=6518 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Lcom/tencent/mm/contact/s;->v2()Z"
.method public v2()Z
    .registers 2

    invoke-virtual {v1}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lcom/tencent/mm/storage/y3;->V4(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_000f
    invoke-virtual {v1}, Lcom/tencent/mm/contact/s;->A2()Z
    move-result v0
    return v0
    :label_000f
    invoke-virtual {v1}, Lcom/tencent/mm/contact/s;->B2()Z
    move-result v0
    return v0
.end method
