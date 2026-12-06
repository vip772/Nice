# file_id=15 method_idx=61592 source="/storage/emulated/0/1A-Nice修复日志/微信8078.apk" entry="classes8.dex" descriptor="Lvu1/e;->R0(Lcom/tencent/mm/storage/y3;Lcom/tencent/mm/storage/y3;Lpc5/yt4;[BZ)V"
.method public R0(Lcom/tencent/mm/storage/y3;Lcom/tencent/mm/storage/y3;Lpc5/yt4;[BZ)V
    .registers 43

    move-object/from16 v1, v38
    move-object/from16 v2, v39
    move-object/from16 v3, v40
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v15
    invoke-virtual/range {v38 .. v38}, Lim/f2;->G0()Ljava/lang/String;
    move-result-object v14
    invoke-virtual/range {v39 .. v39}, Lim/f2;->G0()Ljava/lang/String;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->G0()Ljava/lang/String;
    move-result-object v4
    iget-object v5, v3, Lpc5/yt4;->Z:Ljava/lang/String;
    filled-new-array {v0, v4, v5}, [Ljava/lang/Object;
    move-result-object v0
    const-string v4, "oldEncryptUser:%s, newEncryptUser:%s, cmd:%s"
    const-string v13, "MicroMsg.BigBallContactAssemblerImpl"
    invoke-static {v13, v4, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    invoke-static {v15}, Lcom/tencent/mm/storage/y3;->V4(Ljava/lang/String;)Z
    move-result v0
    const/4 v12, 0x6
    const/4 v11, 0x4
    const-string v9, ""
    const/4 v10, 0x3
    const/4 v7, 0x2
    const/16 v17, -0x1
    const/16 v18, 0x8
    const/4 v8, 0x0
    const/4 v6, 0x1
    if-eqz v0, :label_03ce
    iget v0, v3, Lpc5/yt4;->i2:I
    if-ne v0, v6, :label_003e
    iget v0, v3, Lpc5/yt4;->h2:I
    if-ne v0, v6, :label_006c
    goto :label_006e
    :label_003e
    iget-object v0, v3, Lpc5/yt4;->L1:Lpc5/zz;
    if-eqz v0, :label_006e
    iget-object v0, v0, Lpc5/zz;->e:Ljava/util/LinkedList;
    if-eqz v0, :label_006e
    invoke-virtual {v0}, Ljava/util/AbstractCollection;->iterator()Ljava/util/Iterator;
    move-result-object v0
    :label_004a
    invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z
    move-result v4
    if-eqz v4, :label_006c
    invoke-interface {v0}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v4
    check-cast v4, Lpc5/a00;
    iget-object v5, v4, Lpc5/a00;->d:Ljava/lang/String;
    invoke-static {v5}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v5
    if-eqz v5, :label_005f
    goto :label_004a
    :label_005f
    iget-object v4, v4, Lpc5/a00;->d:Ljava/lang/String;
    invoke-static {}, Lb41/y1;->u()Ljava/lang/String;
    move-result-object v5
    invoke-virtual {v4, v5}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v4
    if-eqz v4, :label_004a
    goto :label_006e
    :label_006c
    move v0, v8
    goto :label_006f
    :label_006e
    move v0, v6
    :label_006f
    iget-object v4, v3, Lpc5/yt4;->L1:Lpc5/zz;
    if-eqz v4, :label_01b4
    invoke-static {}, Lp61/d;->b()Lp61/b;
    move-result-object v4
    if-nez v4, :label_007a
    goto :label_0098
    :label_007a
    invoke-static {}, Lp61/d;->b()Lp61/b;
    move-result-object v4
    check-cast v4, Lhh3/w0;
    iget-object v4, v4, Lhh3/w0;->v:Ljava/lang/String;
    invoke-static {v4}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v5
    if-nez v5, :label_0134
    invoke-virtual {v4, v15}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v4
    if-eqz v4, :label_0134
    invoke-static {v15}, Lcom/tencent/mm/storage/y3;->V4(Ljava/lang/String;)Z
    move-result v4
    if-nez v4, :label_0096
    goto/16 :label_0134
    :label_0096
    if-eqz v0, :label_009d
    :label_0098
    move-object/from16 v27, v9
    move-object v1, v13
    goto/16 :label_0138
    :label_009d
    invoke-static {}, Lp61/d;->a()Lp61/a;
    move-result-object v4
    if-eqz v4, :label_00ee
    invoke-static {}, Lp61/d;->a()Lp61/a;
    move-result-object v4
    invoke-static {}, Lb41/y1;->u()Ljava/lang/String;
    move-result-object v5
    check-cast v4, Lhh3/a1;
    invoke-virtual {v4, v15}, Lhh3/a1;->c(Ljava/lang/String;)Ljava/util/LinkedList;
    move-result-object v4
    invoke-virtual {v4, v5}, Ljava/util/LinkedList;->contains(Ljava/lang/Object;)Z
    move-result v4
    if-eqz v4, :label_00c8
    const-string v4, "kicked self shareing"
    invoke-static {v13, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    new-instance v4, Lcom/tencent/mm/autogen/events/TrackRemoveTipEvent;
    invoke-direct {v4}, Lcom/tencent/mm/autogen/events/TrackRemoveTipEvent;-><init>()V
    iget-object v5, v4, Lcom/tencent/mm/autogen/events/TrackRemoveTipEvent;->g:Lfm/qz;
    iput-object v15, v5, Lfm/qz;->a:Ljava/lang/String;
    invoke-virtual {v4}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    :label_00c8
    invoke-static {}, Lp61/d;->a()Lp61/a;
    move-result-object v4
    const/16 v16, 0x0
    const-wide/16 v19, 0x0
    const-wide/16 v21, 0x0
    const-string v23, ""
    const-string v24, ""
    const-string v25, ""
    check-cast v4, Lhh3/a1;
    move-object v5, v15
    move-object/from16 v6, v16
    move-wide/from16 v7, v19
    move-object/from16 v27, v9
    move-wide/from16 v9, v21
    move-object/from16 v11, v23
    move-object/from16 v12, v24
    move-object v1, v13
    move-object/from16 v13, v25
    invoke-virtual/range {v4 .. v13}, Lhh3/a1;->h(Ljava/lang/String;Ljava/util/LinkedList;DDLjava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    goto :label_00f1
    :label_00ee
    move-object/from16 v27, v9
    move-object v1, v13
    :label_00f1
    invoke-static {}, Lp61/d;->b()Lp61/b;
    move-result-object v4
    if-eqz v4, :label_0132
    invoke-static {}, Lp61/d;->a()Lp61/a;
    move-result-object v4
    check-cast v4, Lhh3/a1;
    iget-object v4, v4, Lhh3/a1;->b:Lgh3/b;
    if-eqz v4, :label_0104
    iget-object v9, v4, Lgh3/b;->e:Ljava/lang/String;
    goto :label_0106
    :label_0104
    move-object/from16 v9, v27
    :label_0106
    invoke-static {v9}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v4
    if-nez v4, :label_0132
    invoke-static {}, Lp61/d;->b()Lp61/b;
    move-result-object v4
    check-cast v4, Lhh3/w0;
    iget-object v4, v4, Lhh3/w0;->v:Ljava/lang/String;
    filled-new-array {v4}, [Ljava/lang/Object;
    move-result-object v4
    const-string/jumbo v5, "sync remove chatroom end track %s"
    invoke-static {v1, v5, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    new-instance v4, Lcom/tencent/mm/autogen/events/ExitTrackRoomEvent;
    invoke-direct {v4}, Lcom/tencent/mm/autogen/events/ExitTrackRoomEvent;-><init>()V
    invoke-static {}, Lp61/d;->b()Lp61/b;
    move-result-object v5
    check-cast v5, Lhh3/w0;
    iget-object v5, v5, Lhh3/w0;->v:Ljava/lang/String;
    iget-object v6, v4, Lcom/tencent/mm/autogen/events/ExitTrackRoomEvent;->g:Lfm/z7;
    iput-object v5, v6, Lfm/z7;->a:Ljava/lang/String;
    invoke-virtual {v4}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    :label_0132
    const/4 v8, 0x1
    goto :label_0138
    :label_0134
    move-object/from16 v27, v9
    move-object v1, v13
    const/4 v8, 0x0
    :label_0138
    if-nez v8, :label_0198
    new-instance v4, Lcom/tencent/mm/autogen/events/TalkRoomServerEvent;
    invoke-direct {v4}, Lcom/tencent/mm/autogen/events/TalkRoomServerEvent;-><init>()V
    iget-object v5, v4, Lcom/tencent/mm/autogen/events/TalkRoomServerEvent;->g:Lfm/zy;
    const/4 v13, 0x1
    iput-boolean v13, v5, Lfm/zy;->a:Z
    invoke-virtual {v4}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    invoke-static {v15}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v5
    if-nez v5, :label_0199
    invoke-static {v15}, Lcom/tencent/mm/storage/y3;->V4(Ljava/lang/String;)Z
    move-result v5
    if-eqz v5, :label_0199
    iget-object v4, v4, Lcom/tencent/mm/autogen/events/TalkRoomServerEvent;->h:Lfm/az;
    iget-object v5, v4, Lfm/az;->a:Ljava/lang/String;
    invoke-static {v5}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v5
    if-nez v5, :label_0199
    iget-object v4, v4, Lfm/az;->a:Ljava/lang/String;
    invoke-virtual {v15, v4}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v4
    if-nez v4, :label_0166
    goto :label_0199
    :label_0166
    if-eqz v0, :label_0169
    goto :label_0199
    :label_0169
    invoke-static {}, Lo61/h;->a()Lo61/b;
    move-result-object v4
    if-eqz v4, :label_017f
    invoke-static {}, Lo61/h;->a()Lo61/b;
    move-result-object v4
    const/4 v6, 0x0
    const-string v7, ""
    const-string v8, ""
    const/4 v9, 0x0
    check-cast v4, Lqo4/t;
    move-object v5, v15
    invoke-virtual/range {v4 .. v9}, Lqo4/t;->g(Ljava/lang/String;Ljava/util/LinkedList;Ljava/lang/String;Ljava/lang/String;I)V
    :label_017f
    new-instance v4, Lcom/tencent/mm/autogen/events/TalkRoomServerEvent;
    invoke-direct {v4}, Lcom/tencent/mm/autogen/events/TalkRoomServerEvent;-><init>()V
    iget-object v5, v4, Lcom/tencent/mm/autogen/events/TalkRoomServerEvent;->g:Lfm/zy;
    iput-boolean v13, v5, Lfm/zy;->b:Z
    invoke-virtual {v4}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    new-instance v4, Lcom/tencent/mm/autogen/events/TalkRoomReportMgrEvent;
    invoke-direct {v4}, Lcom/tencent/mm/autogen/events/TalkRoomReportMgrEvent;-><init>()V
    iget-object v5, v4, Lcom/tencent/mm/autogen/events/TalkRoomReportMgrEvent;->g:Lfm/yy;
    iput-boolean v13, v5, Lfm/yy;->a:Z
    invoke-virtual {v4}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    goto :label_0199
    :label_0198
    const/4 v13, 0x1
    :label_0199
    if-nez v0, :label_01b8
    const-class v4, Ldy5/n;
    invoke-static {v4}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v4
    check-cast v4, Ldy5/n;
    check-cast v4, Lcx5/j;
    invoke-virtual {v4, v15}, Lcx5/j;->nj(Ljava/lang/String;)V
    const-class v4, Lib0/i;
    invoke-static {v4}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v4
    check-cast v4, Lib0/i;
    invoke-virtual {v4}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    goto :label_01b8
    :label_01b4
    move-object/from16 v27, v9
    move-object v1, v13
    move v13, v6
    :label_01b8
    const/16 v4, 0xb
    new-array v4, v4, [Ljava/lang/Object;
    const/4 v12, 0x0
    aput-object v15, v4, v12
    iget-object v5, v3, Lpc5/yt4;->L1:Lpc5/zz;
    if-nez v5, :label_01c5
    move v8, v12
    goto :label_01c7
    :label_01c5
    iget v8, v5, Lpc5/zz;->d:I
    :label_01c7
    invoke-static {v8}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    aput-object v5, v4, v13
    iget-object v5, v3, Lpc5/yt4;->X:Ljava/lang/String;
    const/4 v11, 0x2
    aput-object v5, v4, v11
    iget-object v5, v3, Lpc5/yt4;->K:Ljava/lang/String;
    const/4 v10, 0x3
    aput-object v5, v4, v10
    iget v5, v3, Lpc5/yt4;->K1:I
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    const/4 v9, 0x4
    aput-object v5, v4, v9
    iget v5, v3, Lpc5/yt4;->J1:I
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    const/4 v6, 0x5
    aput-object v5, v4, v6
    iget-object v5, v3, Lpc5/yt4;->y1:Ljava/lang/String;
    const/4 v8, 0x6
    aput-object v5, v4, v8
    iget v5, v3, Lpc5/yt4;->x1:I
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    const/4 v6, 0x7
    aput-object v5, v4, v6
    iget v5, v3, Lpc5/yt4;->S1:I
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    aput-object v5, v4, v18
    iget-object v5, v3, Lpc5/yt4;->L1:Lpc5/zz;
    if-nez v5, :label_0206
    move/from16 v5, v17
    goto :label_0208
    :label_0206
    iget v5, v5, Lpc5/zz;->f:I
    :label_0208
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    const/16 v6, 0x9
    aput-object v5, v4, v6
    iget v5, v3, Lpc5/yt4;->i2:I
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    const/16 v6, 0xa
    aput-object v5, v4, v6
    const-string/jumbo v5, "processModContact chatroom:%s count:%d ChatRoomData:%s owner:%s type:%d max:%d upgrader:%s chatroomVersion:%d chatroomInfoVersion:%s infomask:%d EraseChatRoomMemberData:%d"
    invoke-static {v1, v5, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    sget-object v4, Lb41/u1;->a:Ljava/util/Map;
    const-class v16, Lq02/f;
    invoke-static/range {v16 .. v16}, Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;
    move-result-object v4
    check-cast v4, Lq02/f;
    check-cast v4, Lp02/a;
    invoke-virtual {v4}, Lp02/a;->a()Lcom/tencent/mm/storage/a3;
    move-result-object v4
    invoke-virtual {v4, v15}, Lcom/tencent/mm/storage/a3;->t1(Ljava/lang/String;)Lcom/tencent/mm/storage/z2;
    move-result-object v4
    if-eqz v4, :label_0276
    iget v5, v4, Lim/y1;->field_chatroomStatus:I
    iget v6, v3, Lpc5/yt4;->U1:I
    if-eq v5, v6, :label_0276
    iget-object v5, v3, Lpc5/yt4;->d:Lpc5/q16;
    invoke-static {v5}, Lx91/j1;->g(Lpc5/q16;)Ljava/lang/String;
    move-result-object v5
    invoke-virtual {v15, v5}, Ljava/lang/String;->equals(Ljava/lang/Object;)Z
    move-result v5
    if-eqz v5, :label_0276
    iget v5, v3, Lpc5/yt4;->U1:I
    int-to-long v5, v5
    const-wide/16 v19, 0x2
    and-long v5, v5, v19
    cmp-long v5, v5, v19
    if-nez v5, :label_0276
    new-instance v5, Ljava/lang/StringBuilder;
    const-string/jumbo v6, "updateChatroomStatus, cmdMC.ChatroomStatus = "
    invoke-direct {v5, v6}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget v6, v3, Lpc5/yt4;->U1:I
    invoke-virtual {v5, v6}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v6, ", member.getChatroomStatus() = "
    invoke-virtual {v5, v6}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v4, v4, Lim/y1;->field_chatroomStatus:I
    invoke-virtual {v5, v4}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    invoke-virtual {v5}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v4
    const-string v5, "MicroMsg.ChatroomMembersLogic"
    invoke-static {v5, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    move/from16 v19, v13
    goto :label_0278
    :label_0276
    move/from16 v19, v12
    :label_0278
    iget-object v4, v3, Lpc5/yt4;->L1:Lpc5/zz;
    const-string/jumbo v7, "processModContact chatroom:%s, exception:%s %s"
    const-class v20, Ltn3/c4;
    if-nez v4, :label_0291
    iget v4, v3, Lpc5/yt4;->i2:I
    if-ne v4, v13, :label_0286
    goto :label_0291
    :label_0286
    move-object v2, v7
    move-object/from16 v41, v14
    move v14, v10
    move/from16 v36, v13
    move v13, v12
    move/from16 v12, v36
    goto/16 :label_0393
    :label_0291
    new-instance v6, Lso/a;
    invoke-direct {v6}, Lso/a;-><init>()V
    iget v4, v3, Lpc5/yt4;->K1:I
    iput v4, v6, Lso/a;->f:I
    invoke-static {v4}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v4
    iget v5, v3, Lpc5/yt4;->k2:I
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    filled-new-array {v4, v5}, [Ljava/lang/Object;
    move-result-object v4
    const-string v5, "ChatroomManagerIndependentQR afterContactUpdate ChatroomAccessType=%s ChatRoomQRCodeAccessType=%s"
    invoke-static {v1, v5, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget v4, v3, Lpc5/yt4;->J1:I
    iput v4, v6, Lso/a;->h:I
    iget-object v4, v3, Lpc5/yt4;->y1:Ljava/lang/String;
    iput-object v4, v6, Lso/a;->i:Ljava/lang/String;
    iget v4, v3, Lpc5/yt4;->x1:I
    iput v4, v6, Lso/a;->n:I
    iget-object v5, v3, Lpc5/yt4;->L1:Lpc5/zz;
    if-eqz v5, :label_02c7
    iget v8, v5, Lpc5/zz;->f:I
    if-nez v8, :label_02c7
    iget v8, v3, Lpc5/yt4;->i2:I
    if-eq v8, v13, :label_02c7
    iput v4, v6, Lso/a;->m:I
    :label_02c7
    iget-object v8, v3, Lpc5/yt4;->K:Ljava/lang/String;
    iget v4, v3, Lpc5/yt4;->U1:I
    const/16 v21, -0x1
    iget v9, v3, Lpc5/yt4;->S1:I
    invoke-static {}, Lb41/y1;->u()Ljava/lang/String;
    move-result-object v22
    iget v10, v3, Lpc5/yt4;->i2:I
    if-ne v10, v13, :label_02da
    move/from16 v23, v13
    goto :label_02dc
    :label_02da
    move/from16 v23, v12
    :label_02dc
    iget v10, v3, Lpc5/yt4;->k2:I
    move/from16 v24, v4
    move-object v4, v15
    move-object/from16 v25, v5
    move-object v5, v8
    move-object/from16 v26, v6
    move-object/from16 v6, v25
    move-object v8, v7
    move/from16 v7, v24
    move-object v2, v8
    move/from16 v8, v21
    move/from16 v21, v10
    move-object/from16 v10, v22
    move-object/from16 v11, v26
    move/from16 v12, v23
    move v13, v0
    move-object/from16 v41, v14
    move/from16 v14, v21
    invoke-static/range {v4 .. v14}, Lb41/u1;->N(Ljava/lang/String;Ljava/lang/String;Lpc5/zz;IIILjava/lang/String;Lso/a;ZZI)Z
    :label_02fe
    invoke-static/range {v20 .. v20}, Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;
    move-result-object v0
    check-cast v0, Ltn3/c4;
    check-cast v0, Lcom/tencent/mm/plugin/messenger/foundation/h2;
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/messenger/foundation/h2;->ej()Lcom/tencent/mm/storage/l4;
    move-result-object v0
    invoke-virtual {v0, v15}, Lcom/tencent/mm/storage/l4;->p(Ljava/lang/String;)Lcom/tencent/mm/storage/k4;
    move-result-object v0
    if-eqz v0, :label_0312
    const/4 v8, 0x1
    goto :label_0313
    :label_0312
    const/4 v8, 0x0
    :label_0313
    invoke-static {v15}, Lb41/u1;->A(Ljava/lang/String;)Z
    move-result v0
    const-string/jumbo v4, "processModContact chatroom:%s isExistConversation:%s isNeedUpdateChatRoomInfo:%s"
    :label_031a
    const/4 v14, 0x3
    :label_031b
    new-array v5, v14, [Ljava/lang/Object;
    :label_031d
    const/4 v13, 0x0
    :label_031e
    aput-object v15, v5, v13
    invoke-static {v8}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v6
    :label_0324
    const/4 v12, 0x1
    :label_0325
    aput-object v6, v5, v12
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v6
    :label_032b
    const/4 v11, 0x2
    :label_032c
    aput-object v6, v5, v11
    invoke-static {v1, v4, v5}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    if-eqz v8, :label_0393
    if-eqz v0, :label_0393
    new-instance v0, Lcom/tencent/mm/autogen/events/GetChatRoomInfoDetailEvent;
    invoke-direct {v0}, Lcom/tencent/mm/autogen/events/GetChatRoomInfoDetailEvent;-><init>()V
    iget-object v4, v0, Lcom/tencent/mm/autogen/events/GetChatRoomInfoDetailEvent;->g:Lfm/rf;
    iput-object v15, v4, Lfm/rf;->a:Ljava/lang/String;
    invoke-virtual {v0}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    iget v0, v3, Lpc5/yt4;->K1:I
    invoke-static/range {v16 .. v16}, Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;
    move-result-object v4
    check-cast v4, Lq02/f;
    check-cast v4, Lp02/a;
    invoke-virtual {v4}, Lp02/a;->a()Lcom/tencent/mm/storage/a3;
    move-result-object v4
    invoke-virtual {v4, v15}, Lcom/tencent/mm/storage/a3;->t1(Ljava/lang/String;)Lcom/tencent/mm/storage/z2;
    move-result-object v5
    if-nez v5, :label_0356
    goto :label_0393
    :label_0356
    iget-object v6, v5, Lcom/tencent/mm/storage/z2;->l2:Lso/a;
    invoke-virtual {v5, v6}, Lcom/tencent/mm/storage/z2;->F0(Lso/a;)Z
    move-result v6
    if-eqz v6, :label_0364
    invoke-virtual {v5}, Lcom/tencent/mm/storage/z2;->l0()V
    goto :label_0364
    :label_0362
    move-exception v0
    goto :label_0380
    :label_0364
    iget-object v6, v5, Lcom/tencent/mm/storage/z2;->l2:Lso/a;
    iput v0, v6, Lso/a;->f:I
    invoke-virtual {v5, v15, v6, v13}, Lcom/tencent/mm/storage/z2;->X0(Ljava/lang/String;Lso/a;Z)Lcom/tencent/mm/storage/z2;
    invoke-virtual {v4, v5}, Lcom/tencent/mm/storage/a3;->replace(Lqf5/f0;)Z
    :label_036e
    goto :label_0393
    :label_036f
    move-exception v0
    const/4 v11, 0x2
    goto :label_0380
    :label_0372
    move-exception v0
    const/4 v11, 0x2
    const/4 v12, 0x1
    goto :label_0380
    :label_0376
    move-exception v0
    const/4 v11, 0x2
    const/4 v12, 0x1
    const/4 v13, 0x0
    goto :label_0380
    :label_037b
    move-exception v0
    const/4 v11, 0x2
    const/4 v12, 0x1
    const/4 v13, 0x0
    const/4 v14, 0x3
    :label_0380
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    move-result-object v4
    invoke-virtual {v4}, Ljava/lang/Class;->getSimpleName()Ljava/lang/String;
    move-result-object v4
    invoke-virtual {v0}, Ljava/lang/Throwable;->getMessage()Ljava/lang/String;
    move-result-object v0
    filled-new-array {v15, v4, v0}, [Ljava/lang/Object;
    move-result-object v0
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_0393
    if-eqz v19, :label_03d7
    :label_0395
    invoke-static/range {v20 .. v20}, Lgp0/j1;->v(Ljava/lang/Class;)Llp0/a;
    move-result-object v0
    check-cast v0, Ltn3/c4;
    check-cast v0, Lcom/tencent/mm/plugin/messenger/foundation/h2;
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/messenger/foundation/h2;->ej()Lcom/tencent/mm/storage/l4;
    move-result-object v0
    invoke-virtual {v0, v15}, Lcom/tencent/mm/storage/l4;->p(Ljava/lang/String;)Lcom/tencent/mm/storage/k4;
    move-result-object v0
    if-eqz v0, :label_03a9
    move v8, v12
    goto :label_03aa
    :label_03a9
    move v8, v13
    :label_03aa
    if-eqz v8, :label_03d7
    new-instance v0, Lcom/tencent/mm/autogen/events/NotifyChatRoomStatusChangeEvent;
    invoke-direct {v0}, Lcom/tencent/mm/autogen/events/NotifyChatRoomStatusChangeEvent;-><init>()V
    iget-object v4, v0, Lcom/tencent/mm/autogen/events/NotifyChatRoomStatusChangeEvent;->g:Lfm/ql;
    iput-object v15, v4, Lfm/ql;->a:Ljava/lang/String;
    invoke-virtual {v0}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    :label_03b8
    goto :label_03d7
    :label_03b9
    move-exception v0
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    move-result-object v4
    invoke-virtual {v4}, Ljava/lang/Class;->getSimpleName()Ljava/lang/String;
    move-result-object v4
    invoke-virtual {v0}, Ljava/lang/Throwable;->getMessage()Ljava/lang/String;
    move-result-object v0
    filled-new-array {v15, v4, v0}, [Ljava/lang/Object;
    move-result-object v0
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    goto :label_03d7
    :label_03ce
    move v12, v6
    move v11, v7
    move-object/from16 v27, v9
    move-object v1, v13
    move-object/from16 v41, v14
    move v13, v8
    move v14, v10
    :label_03d7
    invoke-virtual/range {v38 .. v38}, Lim/f2;->getType()I
    move-result v0
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    invoke-virtual/range {v38 .. v38}, Lim/f2;->Z0()J
    move-result-wide v6
    invoke-static {v6, v7}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v6
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->A2()Z
    move-result v0
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v7
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->B2()Z
    move-result v0
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v8
    invoke-static/range {v38 .. v38}, Lb41/d2;->S(Lcom/tencent/mm/storage/y3;)Z
    move-result v0
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v9
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->w2()Z
    move-result v0
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v10
    invoke-virtual/range {v39 .. v39}, Lim/f2;->getType()I
    move-result v0
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v0
    invoke-virtual/range {v39 .. v39}, Lim/f2;->Z0()J
    move-result-wide v19
    invoke-static/range {v19 .. v20}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v2
    invoke-virtual/range {v39 .. v39}, Lcom/tencent/mm/contact/s;->A2()Z
    move-result v4
    invoke-static {v4}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v16
    invoke-virtual/range {v39 .. v39}, Lcom/tencent/mm/contact/s;->B2()Z
    move-result v4
    invoke-static {v4}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v19
    invoke-static/range {v39 .. v39}, Lb41/d2;->S(Lcom/tencent/mm/storage/y3;)Z
    move-result v4
    invoke-static {v4}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v20
    invoke-virtual/range {v39 .. v39}, Lcom/tencent/mm/contact/s;->w2()Z
    move-result v4
    invoke-static {v4}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v21
    move-object v4, v15
    move-object v11, v0
    move-object v12, v2
    move v2, v13
    move-object/from16 v13, v16
    move-object/from16 v14, v19
    move-object v2, v15
    move-object/from16 v15, v20
    move-object/from16 v16, v21
    filled-new-array/range {v4 .. v16}, [Ljava/lang/Object;
    move-result-object v0
    const-string v4, "BigAfterContactUpdate user:%s newContact type:%s type2:%s type1InConv:%s type2InConv:%s mute:%s top:%s - oldContact type:%s type2:%s type1InConv:%s type2InConv:%s mute:%s top:%s"
    invoke-static {v1, v4, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    const-class v0, Lm00/j;
    invoke-static {v0}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v0
    check-cast v0, Lm00/j;
    check-cast v0, Lio5/c;
    move-object/from16 v4, v39
    invoke-virtual {v0, v2, v4}, Lio5/c;->lj(Ljava/lang/String;Lcom/tencent/mm/storage/y3;)V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->getType()I
    move-result v0
    and-int/lit16 v0, v0, 0x800
    const-string v5, "officialaccounts"
    const-class v6, Lgw/a3;
    if-eqz v0, :label_052d
    invoke-virtual/range {v39 .. v39}, Lim/f2;->getType()I
    move-result v0
    and-int/lit16 v0, v0, 0x800
    invoke-virtual/range {v38 .. v38}, Lim/f2;->getType()I
    move-result v7
    and-int/lit16 v7, v7, 0x800
    if-eq v0, v7, :label_055d
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lq41/z;->h(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_049a
    invoke-static {v6}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v0
    check-cast v0, Lgw/a3;
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    check-cast v0, Lfw/o;
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    invoke-static {v7}, Lq41/z;->g(Ljava/lang/String;)Z
    move-result v0
    if-nez v0, :label_049a
    invoke-static/range {v38 .. v38}, Lvu1/e;->c(Lcom/tencent/mm/storage/y3;)V
    goto/16 :label_055d
    :label_049a
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->k2()Z
    move-result v0
    if-eqz v0, :label_055d
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lq41/z;->o(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_055d
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->k2()Z
    move-result v0
    if-eqz v0, :label_055d
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lq41/z;->o(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_055d
    new-instance v0, Ljava/lang/StringBuilder;
    const-string v7, "dealPlaceSubscribeBizToTop uct : "
    invoke-direct {v0, v7}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    invoke-virtual {v0, v7}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-static {v1, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v7}, Lcom/tencent/mm/storage/l4;->p(Ljava/lang/String;)Lcom/tencent/mm/storage/k4;
    move-result-object v0
    invoke-static {}, Lq41/q3;->mj()Lq41/x;
    move-result-object v7
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v8
    invoke-virtual {v7, v8}, Lq41/x;->N1(Ljava/lang/String;)Lvk/o;
    if-nez v0, :label_055d
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v5}, Lcom/tencent/mm/storage/l4;->p(Ljava/lang/String;)Lcom/tencent/mm/storage/k4;
    move-result-object v0
    if-nez v0, :label_0513
    new-instance v0, Lcom/tencent/mm/storage/k4;
    invoke-direct {v0, v5}, Lcom/tencent/mm/storage/k4;-><init>(Ljava/lang/String;)V
    invoke-virtual {v0}, Lcom/tencent/mm/storage/k4;->f2()V
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v7
    invoke-virtual {v7}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v7
    check-cast v7, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v7, v0}, Lcom/tencent/mm/storage/l4;->G(Lcom/tencent/mm/storage/k4;)J
    :label_0513
    new-instance v0, Lcom/tencent/mm/storage/k4;
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    invoke-direct {v0, v7}, Lcom/tencent/mm/storage/k4;-><init>(Ljava/lang/String;)V
    invoke-virtual {v0, v5}, Lim/j2;->L1(Ljava/lang/String;)V
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v7
    invoke-virtual {v7}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v7
    check-cast v7, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v7, v0}, Lcom/tencent/mm/storage/l4;->G(Lcom/tencent/mm/storage/k4;)J
    goto :label_055d
    :label_052d
    invoke-virtual/range {v39 .. v39}, Lim/f2;->getType()I
    move-result v0
    and-int/lit16 v0, v0, 0x800
    invoke-virtual/range {v38 .. v38}, Lim/f2;->getType()I
    move-result v7
    and-int/lit16 v7, v7, 0x800
    if-eq v0, v7, :label_055d
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lq41/z;->h(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_055d
    invoke-static {v6}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v0
    check-cast v0, Lgw/a3;
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    check-cast v0, Lfw/o;
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    invoke-static {v7}, Lq41/z;->g(Ljava/lang/String;)Z
    move-result v0
    if-nez v0, :label_055d
    invoke-static/range {v38 .. v38}, Lvu1/e;->c(Lcom/tencent/mm/storage/y3;)V
    :label_055d
    invoke-virtual/range {v39 .. v39}, Lcom/tencent/mm/contact/s;->r2()Z
    move-result v0
    if-nez v0, :label_056b
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->r2()Z
    move-result v0
    if-eqz v0, :label_056b
    const/4 v8, 0x1
    goto :label_056c
    :label_056b
    const/4 v8, 0x0
    :label_056c
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->r2()Z
    move-result v0
    if-eqz v0, :label_05b9
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->C()Lvn3/v0;
    move-result-object v0
    check-cast v0, Lcom/tencent/mm/storage/za;
    invoke-virtual {v0, v2}, Lcom/tencent/mm/storage/za;->t1(Ljava/lang/String;)Lcom/tencent/mm/storage/xa;
    move-result-object v0
    if-eqz v0, :label_058a
    iget-object v2, v0, Lim/fb;->field_encryptUsername:Ljava/lang/String;
    invoke-static {v2}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v2
    if-eqz v2, :label_05a0
    :label_058a
    invoke-static/range {v41 .. v41}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v2
    if-nez v2, :label_05a0
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->C()Lvn3/v0;
    move-result-object v0
    check-cast v0, Lcom/tencent/mm/storage/za;
    move-object/from16 v2, v41
    invoke-virtual {v0, v2}, Lcom/tencent/mm/storage/za;->t1(Ljava/lang/String;)Lcom/tencent/mm/storage/xa;
    move-result-object v0
    :label_05a0
    if-eqz v0, :label_05b9
    iget-object v2, v0, Lim/fb;->field_encryptUsername:Ljava/lang/String;
    invoke-static {v2}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v2
    if-nez v2, :label_05b9
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v2
    invoke-virtual {v2}, Lb41/e;->C()Lvn3/v0;
    move-result-object v2
    iget-object v0, v0, Lim/fb;->field_encryptUsername:Ljava/lang/String;
    check-cast v2, Lcom/tencent/mm/storage/za;
    invoke-virtual {v2, v0}, Lcom/tencent/mm/storage/za;->n1(Ljava/lang/String;)I
    :label_05b9
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->r2()Z
    move-result v0
    if-eqz v0, :label_061a
    iget-object v0, v3, Lpc5/yt4;->Z1:Ljava/lang/String;
    invoke-static {v0}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v0
    if-nez v0, :label_061a
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->u()Lvn3/b0;
    move-result-object v0
    iget-object v2, v3, Lpc5/yt4;->d:Lpc5/q16;
    iget-object v2, v2, Lpc5/q16;->d:Ljava/lang/String;
    check-cast v0, Lcom/tencent/mm/storage/v7;
    invoke-virtual {v0, v2}, Lcom/tencent/mm/storage/v7;->n1(Ljava/lang/String;)Lcom/tencent/mm/storage/t7;
    move-result-object v0
    if-eqz v0, :label_061a
    iget-object v2, v0, Lim/h5;->field_encryptUsername:Ljava/lang/String;
    invoke-static {v2}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v2
    if-nez v2, :label_061a
    iget-object v2, v3, Lpc5/yt4;->Z1:Ljava/lang/String;
    iput-object v2, v0, Lim/h5;->field_username:Ljava/lang/String;
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v9
    iput-wide v9, v0, Lim/h5;->field_modifyTime:J
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v2
    invoke-virtual {v2}, Lb41/e;->u()Lvn3/b0;
    move-result-object v2
    check-cast v2, Lcom/tencent/mm/storage/v7;
    invoke-virtual {v2, v0}, Lcom/tencent/mm/storage/v7;->replace(Lqf5/f0;)Z
    move-result v2
    if-nez v2, :label_060c
    iget-object v0, v0, Lim/h5;->field_encryptUsername:Ljava/lang/String;
    iget-object v2, v3, Lpc5/yt4;->Z1:Ljava/lang/String;
    filled-new-array {v0, v2}, [Ljava/lang/Object;
    move-result-object v0
    const-string/jumbo v2, "update stranger fail, encryptUsername:%s, friendUsernname:%s"
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    goto :label_061a
    :label_060c
    iget-object v0, v0, Lim/h5;->field_encryptUsername:Ljava/lang/String;
    iget-object v2, v3, Lpc5/yt4;->Z1:Ljava/lang/String;
    filled-new-array {v0, v2}, [Ljava/lang/Object;
    move-result-object v0
    const-string/jumbo v2, "update stranger ok, encryptUsername:%s, friendUsernname:%s"
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_061a
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lq41/z;->k(Ljava/lang/String;)Z
    move-result v0
    const/4 v2, 0x0
    if-eqz v0, :label_06cd
    invoke-static {}, Lq41/q3;->lj()Lq41/q;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    invoke-virtual {v0, v7, v2}, Lq41/q;->N1(Ljava/lang/String;Lcom/tencent/mm/modelbase/u0;)Z
    if-eqz v8, :label_06cd
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lq41/z;->h(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_06cd
    invoke-static {v6}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v0
    check-cast v0, Lgw/a3;
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v6
    check-cast v0, Lfw/o;
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    invoke-static {v6}, Lq41/z;->g(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_065d
    invoke-static {}, Lq41/q3;->fj()Lr41/y;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v6
    invoke-virtual {v0, v6, v2}, Lr41/y;->h(Ljava/lang/String;Lq41/w2;)V
    goto :label_06cd
    :label_065d
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {v0}, Lq41/z;->i(Ljava/lang/String;)Z
    move-result v0
    if-eqz v0, :label_06cd
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v6
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v6}, Lcom/tencent/mm/storage/l4;->p(Ljava/lang/String;)Lcom/tencent/mm/storage/k4;
    move-result-object v0
    if-eqz v0, :label_067c
    goto :label_06cd
    :label_067c
    invoke-static {}, Lq41/q3;->mj()Lq41/x;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v6
    invoke-virtual {v0, v6}, Lq41/x;->N1(Ljava/lang/String;)Lvk/o;
    move-result-object v0
    invoke-virtual {v0}, Lvk/o;->s0()Ljava/lang/String;
    move-result-object v6
    invoke-static {v6}, Lcom/tencent/mm/sdk/platformtools/y8;->J0(Ljava/lang/String;)Z
    move-result v6
    if-eqz v6, :label_0698
    const-string v0, "dealCreateEnterpriseNewChildConv bizInfo.getEnterpriseFather() is null"
    invoke-static {v1, v0}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;)V
    goto :label_06cd
    :label_0698
    invoke-virtual {v0}, Lvk/o;->s0()Ljava/lang/String;
    move-result-object v6
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    filled-new-array {v6, v7}, [Ljava/lang/Object;
    move-result-object v6
    const-string v7, "Enterprise belong %s, userName: %s"
    invoke-static {v1, v7, v6}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    new-instance v6, Lcom/tencent/mm/storage/k4;
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v7
    invoke-direct {v6, v7}, Lcom/tencent/mm/storage/k4;-><init>(Ljava/lang/String;)V
    invoke-virtual {v0}, Lvk/o;->s0()Ljava/lang/String;
    move-result-object v9
    if-nez v9, :label_06ba
    move-object/from16 v9, v27
    :label_06ba
    invoke-virtual {v6, v9}, Lim/j2;->L1(Ljava/lang/String;)V
    invoke-virtual {v6}, Lcom/tencent/mm/storage/k4;->f2()V
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v6}, Lcom/tencent/mm/storage/l4;->G(Lcom/tencent/mm/storage/k4;)J
    :label_06cd
    invoke-virtual/range {v38 .. v38}, Lim/f2;->getType()I
    move-result v0
    and-int/lit8 v0, v0, 0x8
    if-eqz v0, :label_06fb
    invoke-virtual/range {v39 .. v39}, Lim/f2;->getType()I
    move-result v0
    and-int/lit8 v0, v0, 0x8
    invoke-virtual/range {v38 .. v38}, Lim/f2;->getType()I
    move-result v6
    and-int/lit8 v6, v6, 0x8
    if-eq v0, v6, :label_0720
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v6
    filled-new-array {v6}, [Ljava/lang/String;
    move-result-object v6
    const-string v7, "@blacklist"
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v6, v7}, Lcom/tencent/mm/storage/l4;->P([Ljava/lang/String;Ljava/lang/String;)V
    goto :label_0720
    :label_06fb
    invoke-virtual/range {v39 .. v39}, Lim/f2;->getType()I
    move-result v0
    and-int/lit8 v0, v0, 0x8
    invoke-virtual/range {v38 .. v38}, Lim/f2;->getType()I
    move-result v6
    and-int/lit8 v6, v6, 0x8
    if-eq v0, v6, :label_0720
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v6
    filled-new-array {v6}, [Ljava/lang/String;
    move-result-object v6
    check-cast v0, Lcom/tencent/mm/storage/l4;
    move-object/from16 v7, v27
    invoke-virtual {v0, v6, v7}, Lcom/tencent/mm/storage/l4;->P([Ljava/lang/String;Ljava/lang/String;)V
    :label_0720
    const-wide/16 v6, 0x0
    if-nez v42, :label_0888
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->k2()Z
    move-result v0
    if-eqz v0, :label_0782
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->r2()Z
    move-result v0
    if-eqz v0, :label_0782
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v9
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v11
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v11}, Lcom/tencent/mm/storage/l4;->p(Ljava/lang/String;)Lcom/tencent/mm/storage/k4;
    move-result-object v0
    if-nez v0, :label_0749
    goto :label_0782
    :label_0749
    const/high16 v11, 0x400000
    invoke-virtual {v0, v11}, Lvp/a;->d2(I)Z
    move-result v12
    if-eqz v12, :label_0782
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v12
    invoke-virtual {v12}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v12
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v13
    invoke-virtual {v0}, Lim/j2;->p0()I
    move-result v0
    check-cast v12, Lcom/tencent/mm/storage/l4;
    const/4 v14, 0x0
    invoke-virtual {v12, v13, v11, v14, v0}, Lcom/tencent/mm/storage/l4;->Z(Ljava/lang/String;IZI)Z
    move-result v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v11
    invoke-static {v0}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v0
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v12
    sub-long/2addr v12, v9
    invoke-static {v12, v13}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v9
    filled-new-array {v11, v0, v9}, [Ljava/lang/Object;
    move-result-object v0
    const-string v9, "Reset temp session attr flag.(talker %s, updateSucc %s, cost %s)"
    invoke-static {v1, v9, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_0782
    iget-wide v9, v4, Lcom/tencent/mm/contact/s;->O2:J
    long-to-int v0, v9
    if-lez v0, :label_0888
    iget v0, v4, Lim/f2;->p1:I
    if-eqz v0, :label_0888
    iget v0, v4, Lim/f2;->x1:I
    if-nez v0, :label_0888
    move-object v4, v1
    move-object/from16 v1, v38
    iget v0, v1, Lim/f2;->x1:I
    const/4 v9, 0x1
    if-ne v0, v9, :label_0886
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v10
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v10}, Lcom/tencent/mm/storage/l4;->M(Ljava/lang/String;)V
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v0
    invoke-virtual {v0}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v0
    check-cast v0, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v0, v5}, Lcom/tencent/mm/storage/l4;->p(Ljava/lang/String;)Lcom/tencent/mm/storage/k4;
    move-result-object v0
    if-eqz v0, :label_0886
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v10
    invoke-virtual {v10}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v10
    check-cast v10, Lcom/tencent/mm/storage/l4;
    iget-object v10, v10, Lcom/tencent/mm/storage/l4;->d:Lqf5/k0;
    const-string v11, "SELECT SUM(rconversation.unReadCount) FROM rconversation WHERE parentRef = 'officialaccounts'"
    const/4 v12, 0x2
    invoke-interface {v10, v11, v2, v12}, Lqf5/k0;->f(Ljava/lang/String;[Ljava/lang/String;I)Landroid/database/Cursor;
    move-result-object v10
    if-eqz v10, :label_07de
    invoke-interface {v10}, Landroid/database/Cursor;->moveToFirst()Z
    move-result v11
    if-eqz v11, :label_07d9
    const/4 v11, 0x0
    invoke-interface {v10, v11}, Landroid/database/Cursor;->getInt(I)I
    move-result v13
    goto :label_07da
    :label_07d9
    const/4 v13, 0x0
    :label_07da
    invoke-interface {v10}, Landroid/database/Cursor;->close()V
    goto :label_07df
    :label_07de
    const/4 v13, 0x0
    :label_07df
    invoke-virtual {v0, v13}, Lim/j2;->V1(I)V
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v10
    invoke-virtual {v10}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v10
    check-cast v10, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v10, v5}, Lcom/tencent/mm/storage/l4;->y(Ljava/lang/String;)Ljava/lang/String;
    move-result-object v10
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v11
    invoke-virtual {v11}, Lb41/e;->v()Lvn3/m0;
    move-result-object v11
    check-cast v11, Lcom/tencent/mm/storage/f9;
    invoke-virtual {v11, v10}, Lcom/tencent/mm/storage/f9;->G7(Ljava/lang/String;)Lcom/tencent/mm/storage/e9;
    move-result-object v10
    if-eqz v10, :label_0871
    invoke-virtual {v10}, Lim/c8;->getMsgId()J
    move-result-wide v13
    cmp-long v11, v13, v6
    if-lez v11, :label_0871
    invoke-virtual {v0, v10}, Lcom/tencent/mm/storage/k4;->h2(Lcom/tencent/mm/storage/e9;)V
    new-instance v11, Ljava/lang/StringBuilder;
    invoke-direct {v11}, Ljava/lang/StringBuilder;-><init>()V
    invoke-virtual {v10}, Lim/c8;->N0()Ljava/lang/String;
    move-result-object v13
    invoke-virtual {v11, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v13, ":"
    invoke-virtual {v11, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v10}, Lcom/tencent/mm/storage/e9;->j()Ljava/lang/String;
    move-result-object v13
    invoke-virtual {v11, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v11}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v11
    invoke-virtual {v0, v11}, Lim/j2;->m1(Ljava/lang/String;)V
    invoke-virtual {v10}, Lcom/tencent/mm/storage/e9;->getType()I
    move-result v11
    invoke-static {v11}, Ljava/lang/Integer;->toString(I)Ljava/lang/String;
    move-result-object v11
    invoke-virtual {v0, v11}, Lim/j2;->K1(Ljava/lang/String;)V
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v11
    invoke-virtual {v11}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v11
    check-cast v11, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v11}, Lcom/tencent/mm/storage/l4;->w()Lcom/tencent/mm/storage/f8;
    move-result-object v11
    if-eqz v11, :label_0874
    new-instance v11, Lcom/tencent/mm/pointers/PString;
    invoke-direct {v11}, Lcom/tencent/mm/pointers/PString;-><init>()V
    new-instance v13, Lcom/tencent/mm/pointers/PString;
    invoke-direct {v13}, Lcom/tencent/mm/pointers/PString;-><init>()V
    new-instance v14, Lcom/tencent/mm/pointers/PInt;
    invoke-direct {v14}, Lcom/tencent/mm/pointers/PInt;-><init>()V
    invoke-virtual {v10, v5}, Lim/c8;->u1(Ljava/lang/String;)V
    invoke-virtual {v0}, Lim/j2;->j()Ljava/lang/String;
    move-result-object v5
    invoke-virtual {v10, v5}, Lcom/tencent/mm/storage/e9;->b1(Ljava/lang/String;)V
    invoke-static {v10, v11, v13, v14, v9}, Lvm/a0;->d(Lcom/tencent/mm/storage/e9;Lcom/tencent/mm/pointers/PString;Lcom/tencent/mm/pointers/PString;Lcom/tencent/mm/pointers/PInt;Z)Ljava/lang/String;
    iget-object v5, v11, Lcom/tencent/mm/pointers/PString;->value:Ljava/lang/String;
    invoke-virtual {v0, v5}, Lim/j2;->q1(Ljava/lang/String;)V
    iget-object v5, v13, Lcom/tencent/mm/pointers/PString;->value:Ljava/lang/String;
    invoke-virtual {v0, v5}, Lim/j2;->r1(Ljava/lang/String;)V
    iget v5, v14, Lcom/tencent/mm/pointers/PInt;->value:I
    invoke-virtual {v0, v5}, Lim/j2;->y1(I)V
    goto :label_0874
    :label_0871
    invoke-virtual {v0}, Lcom/tencent/mm/storage/k4;->f2()V
    :label_0874
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v5
    invoke-virtual {v5}, Lb41/e;->s()Lcom/tencent/mm/storage/k8;
    move-result-object v5
    invoke-virtual {v0}, Lim/j2;->i1()Ljava/lang/String;
    move-result-object v10
    check-cast v5, Lcom/tencent/mm/storage/l4;
    invoke-virtual {v5, v0, v10}, Lcom/tencent/mm/storage/l4;->W(Lcom/tencent/mm/storage/k4;Ljava/lang/String;)I
    goto :label_088d
    :label_0886
    const/4 v12, 0x2
    goto :label_088d
    :label_0888
    move-object v4, v1
    const/4 v9, 0x1
    const/4 v12, 0x2
    move-object/from16 v1, v38
    :label_088d
    if-eqz v8, :label_089f
    new-instance v0, Lcom/tencent/mm/autogen/events/ModNewContactEvent;
    invoke-direct {v0}, Lcom/tencent/mm/autogen/events/ModNewContactEvent;-><init>()V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v5
    iget-object v10, v0, Lcom/tencent/mm/autogen/events/ModNewContactEvent;->g:Lfm/bk;
    iput-object v5, v10, Lfm/bk;->a:Ljava/lang/String;
    invoke-virtual {v0}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    :label_089f
    const/16 v0, 0x12
    if-eqz v8, :label_08c2
    iget v5, v3, Lpc5/yt4;->G:I
    if-ne v5, v0, :label_08c2
    new-instance v5, Lcom/tencent/mm/autogen/events/LbsSayHiEvent;
    invoke-direct {v5}, Lcom/tencent/mm/autogen/events/LbsSayHiEvent;-><init>()V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->G0()Ljava/lang/String;
    move-result-object v10
    iget-object v11, v5, Lcom/tencent/mm/autogen/events/LbsSayHiEvent;->g:Lfm/ui;
    iput-object v10, v11, Lfm/ui;->a:Ljava/lang/String;
    iput v12, v11, Lfm/ui;->b:I
    invoke-static {}, Lq61/w;->dj()Lcom/tencent/mm/storage/t8;
    move-result-object v10
    iget-object v11, v11, Lfm/ui;->a:Ljava/lang/String;
    invoke-virtual {v10, v11}, Lcom/tencent/mm/storage/t8;->t1(Ljava/lang/String;)V
    invoke-virtual {v5}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    :label_08c2
    if-eqz v8, :label_0b1e
    iget v3, v3, Lpc5/yt4;->G:I
    new-instance v5, Ljava/lang/StringBuilder;
    const-string/jumbo v10, "tryToAddSayHiMsg called usr:"
    invoke-direct {v5, v10}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v10
    invoke-virtual {v5, v10}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v10, " source = "
    invoke-virtual {v5, v10}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v5, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    invoke-virtual {v5}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v5
    invoke-static {v4, v5}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    new-instance v5, Ljava/lang/StringBuilder;
    const-string/jumbo v10, "tryToAddSayHiMsg launch called usr:"
    invoke-direct {v5, v10}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v10
    invoke-virtual {v5, v10}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v5}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v5
    invoke-static {v4, v5}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v5
    if-eq v3, v0, :label_0959
    packed-switch v3, :payload_0b84_0900
    const/4 v3, 0x3
    invoke-virtual/range {v38 .. v38}, Lim/f2;->G0()Ljava/lang/String;
    move-result-object v0
    invoke-static {}, Lq61/w;->cj()Lcom/tencent/mm/storage/p7;
    move-result-object v10
    invoke-virtual {v10, v5, v0, v3}, Lcom/tencent/mm/storage/p7;->K1(Ljava/lang/String;Ljava/lang/String;I)[Lcom/tencent/mm/storage/o7;
    move-result-object v10
    if-eqz v10, :label_0935
    array-length v11, v10
    invoke-static {v11}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v11
    filled-new-array {v0, v11}, [Ljava/lang/Object;
    move-result-object v0
    const-string v11, "filterSendRequestFileterMessage , encryptUsername = %s, fmsgList.length = %s."
    invoke-static {v4, v11, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    goto :label_0935
    :label_0921
    invoke-static {}, Lq61/w;->ej()Lcom/tencent/mm/storage/pa;
    move-result-object v0
    const/4 v3, 0x3
    invoke-virtual {v0, v5, v3}, Lcom/tencent/mm/storage/pa;->y1(Ljava/lang/String;I)[Lcom/tencent/mm/storage/oa;
    move-result-object v0
    sget-object v10, Lcom/tencent/mm/sdk/platformtools/a3;->a:Landroid/content/Context;
    invoke-static {v10, v0}, Lwb5/r;->i(Landroid/content/Context;[Lcom/tencent/mm/storage/oa;)[Lwb5/r;
    move-result-object v10
    move-object v13, v2
    move-object v11, v10
    move-object v10, v0
    move-object v0, v13
    goto :label_096b
    :label_0935
    invoke-static {}, Lq61/w;->cj()Lcom/tencent/mm/storage/p7;
    move-result-object v0
    invoke-virtual {v0, v1}, Lcom/tencent/mm/storage/p7;->X1(Lcom/tencent/mm/storage/y3;)Lcom/tencent/mm/storage/o7;
    move-result-object v0
    if-eqz v0, :label_0945
    iget v0, v0, Lim/g3;->field_isContactDeleted:I
    if-ne v0, v9, :label_0945
    move v0, v9
    goto :label_0946
    :label_0945
    const/4 v0, 0x0
    :label_0946
    if-eqz v0, :label_094e
    const-string v0, "filterSendRequestFileterMessage contact has delete.no need add msg"
    invoke-static {v4, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    move-object v10, v2
    :label_094e
    sget-object v0, Lcom/tencent/mm/sdk/platformtools/a3;->a:Landroid/content/Context;
    invoke-static {v0, v10}, Lwb5/r;->h(Landroid/content/Context;[Lcom/tencent/mm/storage/o7;)[Lwb5/r;
    move-result-object v0
    move-object v11, v0
    move-object v0, v2
    move-object v13, v10
    move-object v10, v0
    goto :label_096b
    :label_0959
    const/4 v3, 0x3
    invoke-static {}, Lq61/w;->dj()Lcom/tencent/mm/storage/t8;
    move-result-object v0
    invoke-virtual {v0, v5, v3}, Lcom/tencent/mm/storage/t8;->y1(Ljava/lang/String;I)[Lcom/tencent/mm/storage/s8;
    move-result-object v0
    sget-object v10, Lcom/tencent/mm/sdk/platformtools/a3;->a:Landroid/content/Context;
    invoke-static {v10, v0}, Lwb5/r;->j(Landroid/content/Context;[Lim/g7;)[Lwb5/r;
    move-result-object v10
    move-object v13, v2
    move-object v11, v10
    move-object v10, v13
    :label_096b
    new-array v14, v9, [Ljava/lang/Object;
    if-eqz v11, :label_0975
    array-length v15, v11
    invoke-static {v15}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v15
    goto :label_0976
    :label_0975
    move-object v15, v2
    :label_0976
    const/16 v16, 0x0
    aput-object v15, v14, v16
    const-string v15, "onTransfer2MessageStg providerList.size = %s"
    invoke-static {v4, v15, v14}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    if-nez v11, :label_0983
    goto/16 :label_0b1e
    :label_0983
    new-instance v14, Ljava/util/ArrayList;
    invoke-direct {v14}, Ljava/util/ArrayList;-><init>()V
    invoke-static {v11}, Lkotlin/jvm/internal/c;->a([Ljava/lang/Object;)Ljava/util/Iterator;
    move-result-object v11
    const/16 v18, 0x0
    const-wide/16 v19, -0x1
    :label_0990
    move-object/from16 v21, v11
    check-cast v21, Lkotlin/jvm/internal/b;
    invoke-virtual/range {v21 .. v21}, Lkotlin/jvm/internal/b;->hasNext()Z
    move-result v22
    if-eqz v22, :label_0acd
    invoke-virtual/range {v21 .. v21}, Lkotlin/jvm/internal/b;->next()Ljava/lang/Object;
    move-result-object v19
    move-object/from16 v2, v19
    check-cast v2, Lwb5/r;
    new-instance v15, Lcom/tencent/mm/storage/e9;
    invoke-direct {v15}, Lcom/tencent/mm/storage/e9;-><init>()V
    iget-object v3, v2, Lwb5/r;->b:Ljava/lang/String;
    invoke-virtual {v15, v3}, Lcom/tencent/mm/storage/e9;->b1(Ljava/lang/String;)V
    invoke-virtual {v2}, Lwb5/r;->k()Lpc5/f80;
    move-result-object v19
    const/4 v3, 0x4
    new-array v12, v3, [Ljava/lang/Object;
    iget-object v3, v2, Lwb5/r;->b:Ljava/lang/String;
    const/16 v16, 0x0
    aput-object v3, v12, v16
    iget-object v3, v2, Lwb5/r;->a:Ljava/lang/String;
    aput-object v3, v12, v9
    const/4 v3, 0x2
    aput-object v5, v12, v3
    if-nez v19, :label_09c5
    const-string v3, "null"
    goto :label_09c9
    :label_09c5
    invoke-virtual/range {v19 .. v19}, Lpc5/f80;->toJSON()Lorg/json/JSONObject;
    move-result-object v3
    :label_09c9
    const/16 v16, 0x3
    aput-object v3, v12, v16
    const-string/jumbo v3, "provider.digest = %s, provider.username = %s, username = %s imgInfo:%s"
    invoke-static {v4, v3, v12}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v3, v2, Lwb5/r;->a:Ljava/lang/String;
    invoke-static {v3}, Lb41/d2;->C(Ljava/lang/String;)I
    move-result v3
    const-wide/16 v20, 0x1
    if-eqz v13, :label_0a08
    array-length v12, v13
    sub-int v12, v12, v18
    add-int/lit8 v12, v12, -0x1
    aget-object v12, v13, v12
    move-object/from16 v25, v10
    iget-wide v9, v12, Lim/g3;->field_createTime:J
    cmp-long v12, v9, v6
    if-lez v12, :label_09ee
    move-wide v6, v9
    goto :label_09f0
    :label_09ee
    add-long v6, v6, v20
    :label_09f0
    invoke-static {v6, v7}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v9
    invoke-static/range {v18 .. v18}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v10
    filled-new-array {v9, v10}, [Ljava/lang/Object;
    move-result-object v9
    const-string/jumbo v10, "provider.time = %s i=%s"
    invoke-static {v4, v10, v9}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    invoke-virtual {v15, v6, v7}, Lim/c8;->e1(J)V
    move-object/from16 v27, v0
    goto :label_0a31
    :label_0a08
    move-object/from16 v25, v10
    const-wide/16 v9, 0x3e8
    if-eqz v0, :label_0a1e
    array-length v12, v0
    sub-int v12, v12, v18
    add-int/lit8 v12, v12, -0x1
    aget-object v12, v0, v12
    move-object/from16 v27, v0
    iget-wide v0, v12, Lim/g7;->field_createtime:J
    mul-long/2addr v0, v9
    invoke-virtual {v15, v0, v1}, Lim/c8;->e1(J)V
    goto :label_0a31
    :label_0a1e
    move-object/from16 v27, v0
    if-eqz v25, :label_0a31
    move-object/from16 v0, v25
    array-length v1, v0
    sub-int v1, v1, v18
    add-int/lit8 v1, v1, -0x1
    aget-object v1, v0, v1
    iget-wide v0, v1, Lim/ea;->field_createtime:J
    mul-long/2addr v0, v9
    invoke-virtual {v15, v0, v1}, Lim/c8;->e1(J)V
    :label_0a31
    add-int/lit8 v0, v18, 0x1
    if-eqz v13, :label_0a39
    invoke-virtual {v15, v5}, Lim/c8;->u1(Ljava/lang/String;)V
    goto :label_0a3e
    :label_0a39
    iget-object v1, v2, Lwb5/r;->a:Ljava/lang/String;
    invoke-virtual {v15, v1}, Lim/c8;->u1(Ljava/lang/String;)V
    :label_0a3e
    invoke-virtual {v15, v3}, Lim/c8;->setType(I)V
    iget-boolean v1, v2, Lwb5/r;->f:Z
    if-eqz v1, :label_0a4f
    const/4 v1, 0x2
    invoke-virtual {v15, v1}, Lcom/tencent/mm/storage/e9;->t1(I)V
    const/4 v3, 0x1
    invoke-virtual {v15, v3}, Lim/c8;->k1(I)V
    const/4 v3, 0x6
    goto :label_0a58
    :label_0a4f
    const/4 v1, 0x2
    const/4 v3, 0x6
    invoke-virtual {v15, v3}, Lcom/tencent/mm/storage/e9;->t1(I)V
    const/4 v9, 0x0
    invoke-virtual {v15, v9}, Lim/c8;->k1(I)V
    :label_0a58
    invoke-static {}, Lb41/h9;->b()Lb41/e;
    move-result-object v9
    invoke-virtual {v9}, Lb41/e;->v()Lvn3/m0;
    move-result-object v9
    check-cast v9, Lcom/tencent/mm/storage/f9;
    invoke-virtual {v9, v15}, Lcom/tencent/mm/storage/f9;->yb(Lcom/tencent/mm/storage/e9;)J
    move-result-wide v9
    invoke-static {v9, v10}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v12
    invoke-virtual {v14, v12}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    const-wide/16 v28, -0x1
    cmp-long v12, v9, v28
    if-eqz v12, :label_0a75
    const/4 v12, 0x1
    goto :label_0a76
    :label_0a75
    const/4 v12, 0x0
    :label_0a76
    const/4 v15, 0x0
    invoke-static {v15, v12}, Lb96/a;->f(Ljava/lang/String;Z)V
    new-instance v12, Ljava/lang/StringBuilder;
    const-string/jumbo v1, "tryToAddSayHiMsg new txt inserted to db , local id = "
    invoke-direct {v12, v1}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual {v12, v9, v10}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;
    invoke-virtual {v12}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v4, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    if-eqz v19, :label_0abc
    add-long v6, v6, v20
    invoke-static {}, Lgp0/j1;->b()Lgp0/m;
    move-result-object v1
    iget-object v1, v1, Lgp0/m;->h:Lgp0/b;
    iget-object v1, v1, Lgp0/b;->e:Lcom/tencent/mm/sdk/coroutines/LifecycleScope;
    if-eqz v1, :label_0ab6
    sget-object v31, Lkotlinx/coroutines/q1;->a:Lkotlinx/coroutines/p0;
    const/16 v32, 0x0
    new-instance v33, Lvu1/g;
    const/16 v24, 0x0
    move-object/from16 v18, v33
    move-object/from16 v20, v5
    move-object/from16 v21, v2
    move-wide/from16 v22, v6
    invoke-direct/range {v18 .. v24}, Lvu1/g;-><init>(Lpc5/f80;Ljava/lang/String;Lwb5/r;JLkotlin/coroutines/Continuation;)V
    const/16 v34, 0x2
    const/16 v35, 0x0
    move-object/from16 v30, v1
    invoke-static/range {v30 .. v35}, Lkotlinx/coroutines/l;->d(Lkotlinx/coroutines/y0;Lh96/l;Lkotlinx/coroutines/a1;Lr96/p;ILjava/lang/Object;)Lkotlinx/coroutines/r2;
    :label_0ab6
    const-string/jumbo v1, "tryToAddSayHiMsg img inserted to db"
    invoke-static {v4, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    :label_0abc
    move-object/from16 v1, v38
    move/from16 v18, v0
    move-wide/from16 v19, v9
    move-object v2, v15
    move/from16 v3, v16
    move-object/from16 v10, v25
    move-object/from16 v0, v27
    const/4 v9, 0x1
    const/4 v12, 0x2
    goto/16 :label_0990
    :label_0acd
    if-eqz v13, :label_0b04
    array-length v0, v13
    if-nez v0, :label_0ad4
    const/4 v0, 0x1
    goto :label_0ad5
    :label_0ad4
    const/4 v0, 0x0
    :label_0ad5
    if-nez v0, :label_0afe
    const/4 v1, 0x0
    aget-object v0, v13, v1
    iget-wide v0, v0, Lim/g3;->field_createTime:J
    new-instance v2, Lx96/k;
    array-length v3, v13
    add-int/lit8 v3, v3, -0x1
    const/4 v6, 0x1
    invoke-direct {v2, v6, v3}, Lx96/k;-><init>(II)V
    invoke-virtual {v2}, Lx96/i;->l()Ld96/x0;
    move-result-object v2
    :label_0ae9
    move-object v3, v2
    check-cast v3, Lx96/j;
    iget-boolean v3, v3, Lx96/j;->f:Z
    if-eqz v3, :label_0b08
    invoke-virtual {v2}, Ld96/x0;->b()I
    move-result v3
    aget-object v3, v13, v3
    iget-wide v6, v3, Lim/g3;->field_createTime:J
    cmp-long v3, v0, v6
    if-lez v3, :label_0ae9
    move-wide v0, v6
    goto :label_0ae9
    :label_0afe
    new-instance v0, Ljava/util/NoSuchElementException;
    invoke-direct {v0}, Ljava/util/NoSuchElementException;-><init>()V
    throw v0
    :label_0b04
    invoke-static {}, Lb41/md;->c()J
    move-result-wide v0
    :label_0b08
    sget-object v2, Lue0/f0;->a:Lue0/f0;
    invoke-static {v5}, Lkotlin/jvm/internal/o;->e(Ljava/lang/Object;)V
    invoke-virtual {v2, v5, v0, v1, v14}, Lue0/f0;->e(Ljava/lang/String;JLjava/util/List;)V
    invoke-static/range {v19 .. v20}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v0
    filled-new-array {v0}, [Ljava/lang/Object;
    move-result-object v0
    const-string/jumbo v1, "tryToAddSayHiMsg launch end add say hi text happen frist msgId:%s"
    invoke-static {v4, v1, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_0b1e
    invoke-static {v8}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v0
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->y2()Z
    move-result v1
    invoke-static {v1}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v1
    invoke-static/range {v42 .. v42}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v2
    filled-new-array {v0, v1, v2}, [Ljava/lang/Object;
    move-result-object v0
    const-string v1, "isNewContact:%b, isSnsNoInteresting:%b, isInit:%b"
    invoke-static {v4, v1, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    if-nez v42, :label_0b72
    if-eqz v8, :label_0b72
    invoke-virtual/range {v38 .. v38}, Lcom/tencent/mm/contact/s;->y2()Z
    move-result v0
    if-eqz v0, :label_0b72
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v0
    invoke-static {}, Lzg4/w0;->f()Lzg4/q0;
    move-result-object v1
    check-cast v1, Lcom/tencent/mm/plugin/sns/storage/r2;
    const-wide/16 v2, 0x5
    invoke-virtual {v1, v0, v2, v3}, Lcom/tencent/mm/plugin/sns/storage/r2;->K1(Ljava/lang/String;J)Z
    move-result v0
    if-nez v0, :label_0b72
    new-instance v0, Ljava/util/LinkedList;
    invoke-direct {v0}, Ljava/util/LinkedList;-><init>()V
    invoke-virtual/range {v38 .. v38}, Lim/f2;->b1()Ljava/lang/String;
    move-result-object v1
    invoke-virtual {v0, v1}, Ljava/util/LinkedList;->add(Ljava/lang/Object;)Z
    new-instance v1, Lcom/tencent/mm/autogen/events/PostSnsTagMemberOptionEvent;
    invoke-direct {v1}, Lcom/tencent/mm/autogen/events/PostSnsTagMemberOptionEvent;-><init>()V
    iget-object v4, v1, Lcom/tencent/mm/autogen/events/PostSnsTagMemberOptionEvent;->g:Lfm/vo;
    iput-object v0, v4, Lfm/vo;->e:Ljava/util/List;
    const/4 v5, 0x1
    iput v5, v4, Lfm/vo;->a:I
    iput-wide v2, v4, Lfm/vo;->b:J
    iput-boolean v5, v4, Lfm/vo;->d:Z
    invoke-virtual {v1}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    :label_0b72
    invoke-static {}, Lkf3/a;->a()Lkf3/b;
    move-result-object v0
    check-cast v0, Ljf3/b;
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    invoke-static {}, Ljf3/z;->bj()Lcom/tencent/mm/storage/g4;
    move-result-object v0
    invoke-virtual {v0}, Lcom/tencent/mm/storage/g4;->x1()V
    return-void
    nop
    :payload_0b84_0900
    .packed-switch 0x1a
        :label_0921
        :label_0921
        :label_0921
        :label_0921
    .end packed-switch
    .catch Ljava/lang/Exception; {:label_02fe .. :label_031a} :label_037b
    .catch Ljava/lang/Exception; {:label_031b .. :label_031d} :label_0376
    .catch Ljava/lang/Exception; {:label_031e .. :label_0324} :label_0372
    .catch Ljava/lang/Exception; {:label_0325 .. :label_032b} :label_036f
    .catch Ljava/lang/Exception; {:label_032c .. :label_036e} :label_0362
    .catch Ljava/lang/Exception; {:label_0395 .. :label_03b8} :label_03b9
.end method
