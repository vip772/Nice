# file_id=15 method_idx=28788 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Lcom/tencent/mm/storage/a3;->K1(Ljava/lang/String;)Ljava/util/List;"
.method public K1(Ljava/lang/String;)Ljava/util/List;
    .registers 5

    invoke-virtual {v3, v4}, Lcom/tencent/mm/storage/a3;->x1(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v4
    if-nez v4, :label_0008
    const/4 v4, 0x0
    return-object v4
    :label_0008
    new-instance v0, Ljava/util/LinkedList;
    invoke-direct {v0}, Ljava/util/LinkedList;-><init>()V
    const-string v1, ""
    invoke-virtual {v4, v1}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v1
    if-eqz v1, :label_0016
    goto :label_0028
    :label_0016
    const-string v1, ";"
    invoke-virtual {v4, v1}, Ljava/lang/String;->split(Ljava/lang/String;)[Ljava/lang/String;
    move-result-object v4
    const/4 v1, 0x0
    :label_001d
    array-length v2, v4
    if-ge v1, v2, :label_0028
    aget-object v2, v4, v1
    invoke-virtual {v0, v2}, Ljava/util/LinkedList;->add(Ljava/lang/Object;)Z
    add-int/lit8 v1, v1, 0x1
    goto :label_001d
    :label_0028
    return-object v0
.end method
