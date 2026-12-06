# file_id=15 method_idx=3350 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Lb41/md;->c()J"
.method public static c()J
    .registers 5

    sget-boolean v0, Lb41/md;->a:Z
    if-eqz v0, :label_001c
    sget-object v0, Lb41/md;->d:Ljava/lang/Object;
    monitor-enter v0
    :label_0007
    invoke-static {}, Landroid/os/SystemClock;->elapsedRealtime()J
    move-result-wide v1
    sget-wide v3, Lb41/md;->c:J
    sub-long/2addr v1, v3
    const-wide/16 v3, 0x0
    invoke-static {v3, v4, v1, v2}, Ljava/lang/Math;->max(JJ)J
    move-result-wide v1
    sget-wide v3, Lb41/md;->b:J
    add-long/2addr v3, v1
    monitor-exit v0
    return-wide v3
    :label_0019
    move-exception v1
    monitor-exit v0
    :label_001b
    throw v1
    :label_001c
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v0
    return-wide v0
    .catchall {:label_0007 .. :label_001b} :label_0019
.end method
