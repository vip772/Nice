# file_id=15 method_idx=3413 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Lb41/u1;->t(Ljava/lang/String;Ljava/util/ArrayList;Ljava/lang/String;)Z"
.method public static t(Ljava/lang/String;Ljava/util/ArrayList;Ljava/lang/String;)Z
    .registers 10

    const-class v0, Lq02/f;
    invoke-static {v0}, Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;
    move-result-object v0
    check-cast v0, Lq02/f;
    check-cast v0, Lp02/a;
    invoke-virtual {v0}, Lp02/a;->a()Lcom/tencent/mm/storage/a3;
    move-result-object v0
    invoke-virtual {v0, v7}, Lcom/tencent/mm/storage/a3;->N1(Ljava/lang/String;)Lcom/tencent/mm/storage/z2;
    move-result-object v1
    const-string v2, "@chatroom"
    invoke-virtual {v7, v2}, Ljava/lang/String;->endsWith(Ljava/lang/String;)Z
    move-result v2
    if-nez v2, :label_0029
    const-string v2, "@im.chatroom"
    invoke-virtual {v7, v2}, Ljava/lang/String;->endsWith(Ljava/lang/String;)Z
    move-result v2
    if-eqz v2, :label_0023
    goto :label_0029
    :label_0023
    new-instance v2, Ljava/util/LinkedList;
    invoke-direct {v2}, Ljava/util/LinkedList;-><init>()V
    goto :label_002d
    :label_0029
    invoke-static {v7}, Lb41/u1;->m(Ljava/lang/String;)Ljava/util/List;
    move-result-object v2
    :label_002d
    new-instance v3, Ljava/util/LinkedList;
    invoke-direct {v3}, Ljava/util/LinkedList;-><init>()V
    const/4 v4, 0x0
    if-eqz v2, :label_0080
    move v5, v4
    :label_0036
    invoke-interface {v2}, Ljava/util/List;->size()I
    move-result v6
    if-ge v5, v6, :label_0048
    invoke-interface {v2, v5}, Ljava/util/List;->get(I)Ljava/lang/Object;
    move-result-object v6
    check-cast v6, Ljava/lang/String;
    invoke-virtual {v3, v6}, Ljava/util/LinkedList;->add(Ljava/lang/Object;)Z
    add-int/lit8 v5, v5, 0x1
    goto :label_0036
    :label_0048
    invoke-virtual {v8}, Ljava/util/ArrayList;->size()I
    move-result v5
    if-ge v4, v5, :label_0064
    invoke-virtual {v8, v4}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v5
    invoke-interface {v2, v5}, Ljava/util/List;->contains(Ljava/lang/Object;)Z
    move-result v5
    if-nez v5, :label_0061
    invoke-virtual {v8, v4}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v5
    check-cast v5, Ljava/lang/String;
    invoke-virtual {v3, v5}, Ljava/util/LinkedList;->add(Ljava/lang/Object;)Z
    :label_0061
    add-int/lit8 v4, v4, 0x1
    goto :label_0048
    :label_0064
    invoke-static {v9}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v8
    if-nez v8, :label_006c
    iput-object v9, v1, Lim/y1;->field_roomowner:Ljava/lang/String;
    :label_006c
    invoke-virtual {v1, v3}, Lcom/tencent/mm/storage/z2;->T0(Ljava/util/List;)Lcom/tencent/mm/storage/z2;
    invoke-static {v3, v7}, Lb41/u1;->j(Ljava/util/List;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v7
    iput-object v7, v1, Lim/y1;->field_displayname:Ljava/lang/String;
    invoke-virtual {v3}, Ljava/util/LinkedList;->size()I
    move-result v7
    iput v7, v1, Lim/y1;->field_memberCount:I
    invoke-virtual {v0, v1}, Lcom/tencent/mm/storage/a3;->replace(Lqf5/f0;)Z
    move-result v7
    return v7
    :label_0080
    invoke-virtual {v8}, Ljava/util/ArrayList;->size()I
    move-result v2
    if-ge v4, v2, :label_0092
    invoke-virtual {v8, v4}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Ljava/lang/String;
    invoke-virtual {v3, v2}, Ljava/util/LinkedList;->add(Ljava/lang/Object;)Z
    add-int/lit8 v4, v4, 0x1
    goto :label_0080
    :label_0092
    invoke-static {v9}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v8
    if-nez v8, :label_009a
    iput-object v9, v1, Lim/y1;->field_roomowner:Ljava/lang/String;
    :label_009a
    invoke-virtual {v1, v3}, Lcom/tencent/mm/storage/z2;->T0(Ljava/util/List;)Lcom/tencent/mm/storage/z2;
    invoke-static {v3, v7}, Lb41/u1;->j(Ljava/util/List;Ljava/lang/String;)Ljava/lang/String;
    move-result-object v7
    iput-object v7, v1, Lim/y1;->field_displayname:Ljava/lang/String;
    invoke-virtual {v3}, Ljava/util/LinkedList;->size()I
    move-result v7
    iput v7, v1, Lim/y1;->field_memberCount:I
    iput-object v9, v1, Lim/y1;->field_roomowner:Ljava/lang/String;
    invoke-virtual {v0, v1}, Lcom/tencent/mm/storage/a3;->replace(Lqf5/f0;)Z
    move-result v7
    return v7
.end method
