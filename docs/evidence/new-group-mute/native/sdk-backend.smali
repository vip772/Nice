# file_id=15 method_idx=59357 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Luf0/e;->bj(Ljava/lang/String;)Lpe5/f;"
.method public bj(Ljava/lang/String;)Lpe5/f;
    .registers 6

    sget-object v0, Loe5/b;->b:Loe5/b;
    const-string v0, "@"
    invoke-virtual {v5, v0}, Ljava/lang/String;->indexOf(Ljava/lang/String;)I
    move-result v0
    if-gez v0, :label_001b
    filled-new-array {v5}, [Ljava/lang/Object;
    move-result-object v5
    const-string v0, "MicroMsg.RoomServiceFactory"
    const-string v1, "get NotNullChatRoom %s"
    invoke-static {v0, v1, v5}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    new-instance v5, Lpe5/g;
    invoke-direct {v5}, Lpe5/g;-><init>()V
    goto :label_006a
    :label_001b
    invoke-virtual {v5, v0}, Ljava/lang/String;->substring(I)Ljava/lang/String;
    move-result-object v5
    sget-object v0, Loe5/b;->b:Loe5/b;
    iget-object v0, v0, Loe5/b;->a:Ljava/util/HashMap;
    invoke-virtual {v0, v5}, Ljava/util/HashMap;->containsKey(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1, :label_0030
    invoke-virtual {v0, v5}, Ljava/util/HashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Lpe5/f;
    goto :label_0031
    :label_0030
    const/4 v0, 0x0
    :label_0031
    if-nez v0, :label_0062
    const-class v1, Lpe5/e;
    invoke-static {v1}, Lqs/g;->f(Ljava/lang/Class;)Lqs/i;
    move-result-object v1
    check-cast v1, Lqs/c;
    invoke-virtual {v1}, Lqs/c;->all()Ljava/lang/Iterable;
    move-result-object v1
    check-cast v1, Lqs/e;
    invoke-virtual {v1}, Lqs/e;->iterator()Ljava/util/Iterator;
    move-result-object v1
    :label_0045
    invoke-interface {v1}, Ljava/util/Iterator;->hasNext()Z
    move-result v2
    if-eqz v2, :label_0062
    invoke-interface {v1}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Lqs/q;
    invoke-interface {v2, v5}, Lqs/q;->hasKey(Ljava/lang/Object;)Z
    move-result v3
    if-eqz v3, :label_0045
    invoke-interface {v2}, Lqs/q;->get()Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Lpe5/e;
    invoke-interface {v0}, Lpe5/e;->get()Lpe5/f;
    move-result-object v0
    goto :label_0045
    :label_0062
    move-object v5, v0
    if-nez v5, :label_006a
    new-instance v5, Lpe5/g;
    invoke-direct {v5}, Lpe5/g;-><init>()V
    :label_006a
    return-object v5
.end method
