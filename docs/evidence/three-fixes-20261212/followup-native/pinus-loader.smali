# file_id=0 method_idx=55896 source="/tmp/wechat8078_dex/classes15.dex" entry="classes15.dex" descriptor="Ln76/l;->b()Ljava/lang/ClassLoader;"
.method public declared-synchronized b()Ljava/lang/ClassLoader;
    .registers 6

    const-string v0, "getClassLoader, classLoader:"
    monitor-enter v5
    :label_0003
    iget-object v1, v5, Ln76/l;->c:Ljava/lang/ClassLoader;
    :label_0005
    if-eqz v1, :label_0009
    monitor-exit v5
    return-object v1
    :label_0009
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v1
    invoke-static {}, Lorg/xwalk/core/XWalkEnvironment;->d()I
    move-result v3
    invoke-static {v3}, Lcom/tencent/xweb/u1;->b(I)Ljava/lang/ClassLoader;
    move-result-object v3
    iput-object v3, v5, Ln76/l;->c:Ljava/lang/ClassLoader;
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v3
    sub-long/2addr v3, v1
    iput-wide v3, v5, Ln76/l;->d:J
    const-string v1, "PinusStandAloneChannel"
    new-instance v2, Ljava/lang/StringBuilder;
    invoke-direct {v2, v0}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget-object v0, v5, Ln76/l;->c:Ljava/lang/ClassLoader;
    invoke-virtual {v2, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;
    const-string v0, ", costTime:"
    invoke-virtual {v2, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget-wide v3, v5, Ln76/l;->d:J
    invoke-virtual {v2, v3, v4}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;
    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-static {v1, v0}, Lt76/c4;->a(Ljava/lang/String;Ljava/lang/String;)V
    :label_003b
    iget-object v0, v5, Ln76/l;->c:Ljava/lang/ClassLoader;
    :label_003d
    monitor-exit v5
    return-object v0
    :label_003f
    move-exception v0
    :label_0040
    const-string v1, "PinusStandAloneChannel"
    const-string v2, "getClassLoader error"
    invoke-static {v1, v2, v0}, Lt76/c4;->d(Ljava/lang/String;Ljava/lang/String;Ljava/lang/Throwable;)V
    :label_0047
    monitor-exit v5
    const/4 v0, 0x0
    return-object v0
    :label_004a
    move-exception v0
    monitor-exit v5
    throw v0
    .catchall {:label_0003 .. :label_0005} :label_004a
    .catchall {:label_0009 .. :label_003b} :label_003f
    .catchall {:label_003b .. :label_003d} :label_004a
    .catchall {:label_0040 .. :label_0047} :label_004a
.end method
