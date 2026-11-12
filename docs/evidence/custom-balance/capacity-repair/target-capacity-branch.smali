    iget-object v4, p0, Lcom/nice/mm/runtime/RuntimeServices;->modifying:Ljava/util/Set;

    .line 38
    .line 39
    monitor-enter v4

    .line 40
    :try_start_27
    iget-object v0, p0, Lcom/nice/mm/runtime/RuntimeServices;->modifying:Ljava/util/Set;

    .line 41
    .line 42
    invoke-interface {v0}, Ljava/util/Set;->size()I

    .line 43
    .line 44
    .line 45
    move-result v0

    .line 46
    const/16 v1, 0x40

    .line 47
    .line 48
    if-ge v0, v1, :cond_39

    .line 49
    .line 50
    iget-object v0, p0, Lcom/nice/mm/runtime/RuntimeServices;->modifying:Ljava/util/Set;

    .line 51
    .line 52
    invoke-interface {v0, p1}, Ljava/util/Set;->add(Ljava/lang/Object;)Z

    .line 53
    .line 54
    .line 55
    move-result v0

    .line 56
    if-nez v0, :cond_3c

    .line 57
    .line 58
    :cond_39
    move-object v5, p0

    .line 59
    goto/16 :goto_151

    .line 60
    .line 61
    :cond_3c
    monitor-exit v4
    :try_end_3d
    .catchall {:try_start_27 .. :try_end_3d} :catchall_14d

    .line 62
    const/4 v1, 0x1

    .line 63
    const/4 v10, 0x0

    .line 64
    :try_start_3f
    iget-object v0, p0, Lcom/nice/mm/runtime/RuntimeServices;->handles:Lo4/m;

    .line 65
    .line 66
    invoke-virtual {v0, p2, v2, v3}, Lo4/m;->a(Ljava/lang/String;J)Lo4/l;
