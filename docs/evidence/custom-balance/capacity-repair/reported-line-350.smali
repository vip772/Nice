    .line 340
    :try_start_153
    invoke-static {v8}, Lb/b;->w(Lo4/l;)V

    .line 341
    .line 342
    .line 343
    goto :goto_159

    .line 344
    :catchall_157
    move-exception v0

    .line 345
    goto :goto_14f

    .line 346
    :cond_159
    :goto_159
    new-instance p1, Ljava/util/concurrent/RejectedExecutionException;

    .line 347
    .line 348
    const-string p2, "Modification target busy"

    .line 349
    .line 350
    invoke-direct {p1, p2}, Ljava/util/concurrent/RejectedExecutionException;-><init>(Ljava/lang/String;)V

    .line 351
    .line 352
    .line 353
    throw p1

    .line 354
    :goto_161
    monitor-exit v4
    :try_end_162
    .catchall {:try_start_153 .. :try_end_162} :catchall_157

    .line 355
    throw p1
