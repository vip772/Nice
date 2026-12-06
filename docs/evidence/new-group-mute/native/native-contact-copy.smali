# file_id=15 method_idx=29416 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Lcom/tencent/mm/storage/y3;->r3()Lcom/tencent/mm/storage/y3;"
.method public r3()Lcom/tencent/mm/storage/y3;
    .registers 5

    :label_0000
    invoke-virtual {v4}, Ljava/lang/Object;->clone()Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Lcom/tencent/mm/storage/y3;
    :label_0006
    goto :label_0028
    :label_0007
    move-exception v0
    const/4 v1, 0x0
    new-array v1, v1, [Ljava/lang/Object;
    const-string v2, "MicroMsg.Contact"
    const-string v3, ""
    invoke-static {v2, v0, v3, v1}, Lcom/tencent/mars/xlog/Log;->printErrStackTrace(Ljava/lang/String;Ljava/lang/Throwable;Ljava/lang/String;[Ljava/lang/Object;)V
    new-instance v1, Ljava/lang/StringBuilder;
    const-string v3, "clone Contact error. e: "
    invoke-direct {v1, v3}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual {v0}, Ljava/lang/Object;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-virtual {v1, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-static {v2, v0}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;)V
    const/4 v0, 0x0
    :label_0028
    return-object v0
    .catch Ljava/lang/Exception; {:label_0000 .. :label_0006} :label_0007
.end method
