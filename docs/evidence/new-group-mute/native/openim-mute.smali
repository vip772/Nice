# file_id=10 method_idx=52726 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes3.dex" descriptor="Lr81/a;->h(Ljava/lang/String;II)Lcom/tencent/mm/roomsdk/model/factory/a;"
.method public h(Ljava/lang/String;II)Lcom/tencent/mm/roomsdk/model/factory/a;
    .registers 5

    new-instance v4, Lcom/tencent/mm/roomsdk/model/factory/f;
    const/4 v0, 0x0
    invoke-direct {v4, v0}, Lcom/tencent/mm/roomsdk/model/factory/f;-><init>(Z)V
    new-instance v0, Lp81/k;
    if-nez v3, :label_000c
    const/4 v3, 0x1
    goto :label_000d
    :label_000c
    const/4 v3, 0x2
    :label_000d
    invoke-direct {v0, v2, v3}, Lp81/k;-><init>(Ljava/lang/String;I)V
    invoke-virtual {v4, v0}, Lcom/tencent/mm/roomsdk/model/factory/f;->d(Lvn3/q0;)V
    return-object v4
.end method
