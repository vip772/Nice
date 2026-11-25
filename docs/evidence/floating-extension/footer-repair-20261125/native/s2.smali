.method public final s2(IZI)V
    .locals 20

    move-object/from16 v0, p0

    move/from16 v1, p1

    invoke-static/range {p1 .. p1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v2

    invoke-static/range {p2 .. p2}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;

    move-result-object v3

    filled-new-array {v2, v3}, [Ljava/lang/Object;

    move-result-object v2

    const-string v3, "MicroMsg.ChatFooter"

    const-string v4, "switchPanel: %s, %s"

    invoke-static {v3, v4, v2}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V

    iget-boolean v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G3:Z

    if-eqz v2, :cond_0

    return-void

    :cond_0
    iget v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    const/4 v3, 0x2

    if-ne v2, v3, :cond_1

    if-eq v1, v3, :cond_1

    invoke-virtual/range {p0 .. p0}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->R1()V

    :cond_1
    if-eqz v1, :cond_2

    invoke-static {}, Lb41/y1;->J()Ljava/lang/Boolean;

    move-result-object v2

    invoke-virtual {v2}, Ljava/lang/Boolean;->booleanValue()Z

    move-result v2

    if-eqz v2, :cond_2

    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->U3:Lcom/tencent/mm/pluginsdk/ui/chat/o5;

    if-eqz v2, :cond_2

    sget-object v4, Ljava/lang/Boolean;->TRUE:Ljava/lang/Boolean;

    sget-object v5, Ljava/lang/Boolean;->FALSE:Ljava/lang/Boolean;

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/do;

    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/do;->a:Lcom/tencent/mm/ui/chatting/component/eo;

    invoke-virtual {v2, v5, v4}, Lcom/tencent/mm/ui/chatting/component/eo;->t0(Ljava/lang/Boolean;Ljava/lang/Boolean;)V

    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->U3:Lcom/tencent/mm/pluginsdk/ui/chat/o5;

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/do;

    invoke-virtual {v2}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/do;->a:Lcom/tencent/mm/ui/chatting/component/eo;

    invoke-virtual {v2, v5, v5}, Lcom/tencent/mm/ui/chatting/component/eo;->t0(Ljava/lang/Boolean;Ljava/lang/Boolean;)V

    :cond_2
    iget v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    const/4 v4, 0x3

    if-ne v1, v2, :cond_3

    goto :goto_0

    :cond_3
    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->n:Landroid/widget/Button;

    invoke-virtual {v2}, Landroid/view/View;->getVisibility()I

    move-result v2

    const/16 v5, 0x8

    if-ne v2, v5, :cond_4

    invoke-virtual/range {p0 .. p0}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->R0()V

    :cond_4
    if-nez v1, :cond_5

    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->D:Lcom/tencent/mm/view/MaxHeightScrollView;

    invoke-virtual {v2}, Landroid/view/View;->getVisibility()I

    move-result v2

    if-ne v2, v5, :cond_5

    invoke-virtual/range {p0 .. p0}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->R0()V

    goto :goto_0

    :cond_5
    if-eq v1, v4, :cond_6

    if-nez v1, :cond_7

    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->D:Lcom/tencent/mm/view/MaxHeightScrollView;

    invoke-virtual {v2}, Landroid/view/View;->getVisibility()I

    move-result v2

    if-ne v2, v5, :cond_7

    :cond_6
    invoke-virtual/range {p0 .. p0}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->R0()V

    :cond_7
    :goto_0
    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->s:Landroid/view/View;

    const/4 v5, 0x0

    if-eqz v2, :cond_8

    new-instance v14, Ljava/util/ArrayList;

    invoke-direct {v14}, Ljava/util/ArrayList;-><init>()V

    sget-object v6, Lzm0/c;->a:Ljava/lang/ThreadLocal;

    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v6

    invoke-virtual {v14, v6}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z

    invoke-static {v14}, Ljava/util/Collections;->reverse(Ljava/util/List;)V

    invoke-virtual {v14}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;

    move-result-object v7

    const-string v8, "com/tencent/mm/pluginsdk/ui/chat/ChatFooter"

    const-string v9, "switchPanel"

    const-string v10, "(IZI)V"

    const-string v11, "android/view/View_EXEC_"

    const-string v12, "setVisibility"

    const-string v13, "(I)V"

    move-object v6, v2

    invoke-static/range {v6 .. v13}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V

    invoke-virtual {v14, v5}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;

    move-result-object v6

    check-cast v6, Ljava/lang/Integer;

    invoke-virtual {v6}, Ljava/lang/Integer;->intValue()I

    move-result v6

    invoke-virtual {v2, v6}, Landroid/view/View;->setVisibility(I)V

    const-string v7, "com/tencent/mm/pluginsdk/ui/chat/ChatFooter"

    const-string v8, "switchPanel"

    const-string v9, "(IZI)V"

    const-string v10, "android/view/View_EXEC_"

    const-string v11, "setVisibility"

    const-string v12, "(I)V"

    move-object v6, v2

    invoke-static/range {v6 .. v12}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V

    :cond_8
    const/4 v2, 0x0

    const/4 v6, 0x1

    const/4 v7, 0x4

    const/4 v8, -0x1

    if-eqz v1, :cond_11

    if-eq v1, v6, :cond_e

    if-eq v1, v3, :cond_d

    if-eq v1, v4, :cond_b

    if-eq v1, v7, :cond_9

    goto/16 :goto_4

    :cond_9
    iget-object v15, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->s:Landroid/view/View;

    if-eqz v15, :cond_a

    new-instance v14, Ljava/util/ArrayList;

    invoke-direct {v14}, Ljava/util/ArrayList;-><init>()V

    sget-object v9, Lzm0/c;->a:Ljava/lang/ThreadLocal;

    invoke-static {v7}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v9

    invoke-virtual {v14, v9}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z

    invoke-static {v14}, Ljava/util/Collections;->reverse(Ljava/util/List;)V

    invoke-virtual {v14}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;

    move-result-object v10

    const-string v11, "com/tencent/mm/pluginsdk/ui/chat/ChatFooter"

    const-string v12, "switchPanel"

    const-string v13, "(IZI)V"

    const-string v16, "android/view/View_EXEC_"

    const-string v17, "setVisibility"

    const-string v18, "(I)V"

    move-object v9, v15

    move-object v7, v14

    move-object/from16 v14, v16

    move-object v4, v15

    move-object/from16 v15, v17

    move-object/from16 v16, v18

    invoke-static/range {v9 .. v16}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V

    invoke-virtual {v7, v5}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;

    move-result-object v7

    check-cast v7, Ljava/lang/Integer;

    invoke-virtual {v7}, Ljava/lang/Integer;->intValue()I

    move-result v7

    invoke-virtual {v4, v7}, Landroid/view/View;->setVisibility(I)V

    const-string v10, "com/tencent/mm/pluginsdk/ui/chat/ChatFooter"

    const-string v11, "switchPanel"

    const-string v12, "(IZI)V"

    const-string v13, "android/view/View_EXEC_"

    const-string v14, "setVisibility"

    const-string v15, "(I)V"

    move-object v9, v4

    invoke-static/range {v9 .. v15}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V

    :cond_a
    iget v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->D3:I

    iput v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    invoke-virtual {v0, v5, v2}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->v2(ZLjava/lang/Runnable;)V

    invoke-virtual {v0, v5, v2, v8}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->u2(ZLjava/lang/Runnable;I)V

    goto/16 :goto_4

    :cond_b
    iget v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->B3:I

    iput v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    iget-object v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->x:Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooterBottom;

    invoke-virtual {v4, v5}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooterBottom;->setVisibility(I)V

    new-instance v4, Lcom/tencent/mm/pluginsdk/ui/chat/vi;

    move/from16 v7, p3

    invoke-direct {v4, v0, v7}, Lcom/tencent/mm/pluginsdk/ui/chat/vi;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;I)V

    invoke-virtual {v0, v5, v4}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->v2(ZLjava/lang/Runnable;)V

    iget-object v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->K1:Lcom/tencent/mm/pluginsdk/ui/chat/zf;

    iget-object v7, v4, Lcom/tencent/mm/pluginsdk/ui/chat/zf;->l:Lcom/tencent/mm/pluginsdk/ui/chat/k9;

    check-cast v7, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;

    invoke-virtual {v7}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->o1()Z

    move-result v7

    if-nez v7, :cond_c

    const-string v4, "MicroMsg.RecentImageBubble"

    const-string v7, "[checkIfShow] is not support."

    invoke-static {v4, v7}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;)V

    goto :goto_1

    :cond_c
    new-instance v7, Lcom/tencent/mm/pluginsdk/ui/chat/vf;

    iget-object v9, v4, Lcom/tencent/mm/pluginsdk/ui/chat/zf;->a:Landroid/content/Context;

    invoke-virtual {v9}, Landroid/content/Context;->getMainLooper()Landroid/os/Looper;

    move-result-object v9

    invoke-direct {v7, v4, v9}, Lcom/tencent/mm/pluginsdk/ui/chat/vf;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/zf;Landroid/os/Looper;)V

    invoke-static {}, Lgp0/j1;->f()Lcom/tencent/mm/sdk/platformtools/x3;

    move-result-object v9

    new-instance v10, Lcom/tencent/mm/pluginsdk/ui/chat/wf;

    invoke-direct {v10, v4, v7}, Lcom/tencent/mm/pluginsdk/ui/chat/wf;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/zf;Lcom/tencent/mm/sdk/platformtools/q3;)V

    invoke-virtual {v9, v10}, Lcom/tencent/mm/sdk/platformtools/x3;->j(Ljava/lang/Runnable;)I

    :goto_1
    invoke-virtual {v0, v5}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->y1(Z)V

    iget v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->r2:I

    if-ne v4, v3, :cond_12

    invoke-virtual {v0, v6, v5}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->u0(IZ)V

    goto :goto_4

    :cond_d
    iget v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->C3:I

    iput v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    iget-object v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->x:Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooterBottom;

    invoke-virtual {v4, v5}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooterBottom;->setVisibility(I)V

    new-instance v4, Lcom/tencent/mm/pluginsdk/ui/chat/ui;

    invoke-direct {v4, v0}, Lcom/tencent/mm/pluginsdk/ui/chat/ui;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;)V

    invoke-virtual {v0, v5, v4, v8}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->u2(ZLjava/lang/Runnable;I)V

    goto :goto_4

    :cond_e
    iget-boolean v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->y2:Z

    if-eqz v4, :cond_10

    iget-boolean v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->t3:Z

    if-eqz v4, :cond_f

    goto :goto_2

    :cond_f
    iget v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->z3:I

    iput v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    goto :goto_3

    :cond_10
    :goto_2
    iput v5, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    :goto_3
    invoke-virtual {v0, v5, v2}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->v2(ZLjava/lang/Runnable;)V

    invoke-virtual {v0, v5, v2, v8}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->u2(ZLjava/lang/Runnable;I)V

    goto :goto_4

    :cond_11
    iput v5, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    invoke-virtual {v0, v5, v2}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->v2(ZLjava/lang/Runnable;)V

    invoke-virtual {v0, v5, v2, v8}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->u2(ZLjava/lang/Runnable;I)V

    invoke-virtual/range {p0 .. p0}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->U0()V

    iget-object v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->L1:Lcom/tencent/mm/pluginsdk/ui/chat/i9;

    if-eqz v4, :cond_12

    check-cast v4, Lcom/tencent/mm/pluginsdk/ui/chat/dh;

    iput-boolean v5, v4, Lcom/tencent/mm/pluginsdk/ui/chat/dh;->j:Z

    invoke-virtual {v4}, Lcom/tencent/mm/pluginsdk/ui/chat/dh;->d()V

    :cond_12
    :goto_4
    iget v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    if-nez v4, :cond_13

    if-eq v1, v6, :cond_14

    :cond_13
    if-ne v4, v6, :cond_15

    if-nez v1, :cond_15

    :cond_14
    move v7, v6

    goto :goto_5

    :cond_15
    move v7, v5

    :goto_5
    if-ne v6, v7, :cond_16

    move v9, v6

    goto :goto_6

    :cond_16
    move v9, v5

    :goto_6
    const-wide/16 v10, 0xc8

    const-wide/16 v12, 0x64

    const-string v14, "alpha"

    const-class v15, Lak5/w0;

    if-eq v4, v6, :cond_17

    if-eq v4, v3, :cond_17

    const/4 v2, 0x3

    if-eq v4, v2, :cond_17

    const/4 v2, 0x4

    if-ne v4, v2, :cond_20

    :cond_17
    if-nez v1, :cond_20

    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->N3:Lcom/tencent/mm/ui/chatting/component/se;

    if-eqz v2, :cond_28

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/od;

    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/od;->a:Lcom/tencent/mm/ui/chatting/component/xc;

    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/a;->d:Lgk5/d;

    iget-object v2, v2, Lgk5/d;->c:Lcom/tencent/mm/ui/chatting/manager/c;

    invoke-virtual {v2, v15}, Lcom/tencent/mm/ui/chatting/manager/c;->a(Ljava/lang/Class;)Leo/e;

    move-result-object v2

    check-cast v2, Lak5/w0;

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/ee;

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/a;->d:Lgk5/d;

    invoke-virtual {v4}, Lgk5/d;->x()Ljava/lang/String;

    move-result-object v4

    invoke-static {v4}, Lcom/tencent/mm/storage/y3;->Q4(Ljava/lang/String;)Z

    move-result v4

    if-nez v4, :cond_19

    invoke-virtual {v2}, Lcom/tencent/mm/ui/chatting/component/ee;->c()Z

    move-result v4

    if-eqz v4, :cond_18

    goto :goto_7

    :cond_18
    move v4, v5

    goto :goto_8

    :cond_19
    :goto_7
    move v4, v6

    :goto_8
    if-eqz v4, :cond_28

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->e:Landroid/view/View;

    if-nez v4, :cond_1a

    goto/16 :goto_e

    :cond_1a
    iput-boolean v6, v2, Lcom/tencent/mm/ui/chatting/component/ee;->r:Z

    invoke-virtual {v4}, Landroid/view/View;->getVisibility()I

    move-result v4

    if-nez v4, :cond_1b

    goto/16 :goto_e

    :cond_1b
    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->m:Lcom/tencent/mm/ui/chatting/component/ze;

    if-eqz v4, :cond_1c

    invoke-virtual {v4}, Lcom/tencent/mm/ui/chatting/component/ze;->getItemCount()I

    move-result v4

    if-lez v4, :cond_1c

    move v4, v6

    goto :goto_9

    :cond_1c
    move v4, v5

    :goto_9
    if-nez v4, :cond_1d

    goto/16 :goto_e

    :cond_1d
    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->u:Landroid/animation/ObjectAnimator;

    if-nez v4, :cond_1e

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->e:Landroid/view/View;

    new-array v15, v3, [F

    fill-array-data v15, :array_0

    invoke-static {v4, v14, v15}, Landroid/animation/ObjectAnimator;->ofFloat(Ljava/lang/Object;Ljava/lang/String;[F)Landroid/animation/ObjectAnimator;

    move-result-object v4

    iput-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->u:Landroid/animation/ObjectAnimator;

    new-instance v14, Lcom/tencent/mm/ui/chatting/component/ie;

    invoke-direct {v14, v2}, Lcom/tencent/mm/ui/chatting/component/ie;-><init>(Lcom/tencent/mm/ui/chatting/component/ee;)V

    invoke-virtual {v4, v14}, Landroid/animation/Animator;->addListener(Landroid/animation/Animator$AnimatorListener;)V

    :cond_1e
    if-eqz v9, :cond_1f

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->u:Landroid/animation/ObjectAnimator;

    invoke-virtual {v4, v12, v13}, Landroid/animation/ObjectAnimator;->setDuration(J)Landroid/animation/ObjectAnimator;

    goto :goto_a

    :cond_1f
    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->u:Landroid/animation/ObjectAnimator;

    invoke-virtual {v4, v10, v11}, Landroid/animation/ObjectAnimator;->setDuration(J)Landroid/animation/ObjectAnimator;

    :goto_a
    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/ee;->u:Landroid/animation/ObjectAnimator;

    invoke-virtual {v2}, Landroid/animation/ObjectAnimator;->start()V

    goto/16 :goto_e

    :cond_20
    if-nez v4, :cond_28

    if-eq v1, v6, :cond_21

    if-eq v1, v3, :cond_21

    const/4 v2, 0x3

    if-eq v1, v2, :cond_21

    const/4 v2, 0x4

    if-ne v1, v2, :cond_28

    :cond_21
    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->N3:Lcom/tencent/mm/ui/chatting/component/se;

    if-eqz v2, :cond_28

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/od;

    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/od;->a:Lcom/tencent/mm/ui/chatting/component/xc;

    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/a;->d:Lgk5/d;

    iget-object v2, v2, Lgk5/d;->c:Lcom/tencent/mm/ui/chatting/manager/c;

    invoke-virtual {v2, v15}, Lcom/tencent/mm/ui/chatting/manager/c;->a(Ljava/lang/Class;)Leo/e;

    move-result-object v2

    check-cast v2, Lak5/w0;

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/ee;

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/a;->d:Lgk5/d;

    invoke-virtual {v4}, Lgk5/d;->x()Ljava/lang/String;

    move-result-object v4

    invoke-static {v4}, Lcom/tencent/mm/storage/y3;->Q4(Ljava/lang/String;)Z

    move-result v4

    if-nez v4, :cond_23

    invoke-virtual {v2}, Lcom/tencent/mm/ui/chatting/component/ee;->c()Z

    move-result v4

    if-eqz v4, :cond_22

    goto :goto_b

    :cond_22
    move v4, v5

    goto :goto_c

    :cond_23
    :goto_b
    move v4, v6

    :goto_c
    if-eqz v4, :cond_28

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->e:Landroid/view/View;

    if-nez v4, :cond_24

    goto :goto_e

    :cond_24
    iput-boolean v5, v2, Lcom/tencent/mm/ui/chatting/component/ee;->r:Z

    invoke-virtual {v4}, Landroid/view/View;->getVisibility()I

    move-result v4

    if-eqz v4, :cond_25

    goto :goto_e

    :cond_25
    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->t:Landroid/animation/ObjectAnimator;

    if-nez v4, :cond_26

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->e:Landroid/view/View;

    new-array v15, v3, [F

    fill-array-data v15, :array_1

    invoke-static {v4, v14, v15}, Landroid/animation/ObjectAnimator;->ofFloat(Ljava/lang/Object;Ljava/lang/String;[F)Landroid/animation/ObjectAnimator;

    move-result-object v4

    iput-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->t:Landroid/animation/ObjectAnimator;

    new-instance v14, Lcom/tencent/mm/ui/chatting/component/he;

    invoke-direct {v14, v2}, Lcom/tencent/mm/ui/chatting/component/he;-><init>(Lcom/tencent/mm/ui/chatting/component/ee;)V

    invoke-virtual {v4, v14}, Landroid/animation/Animator;->addListener(Landroid/animation/Animator$AnimatorListener;)V

    :cond_26
    if-eqz v9, :cond_27

    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->t:Landroid/animation/ObjectAnimator;

    invoke-virtual {v4, v12, v13}, Landroid/animation/ObjectAnimator;->setDuration(J)Landroid/animation/ObjectAnimator;

    goto :goto_d

    :cond_27
    iget-object v4, v2, Lcom/tencent/mm/ui/chatting/component/ee;->t:Landroid/animation/ObjectAnimator;

    invoke-virtual {v4, v10, v11}, Landroid/animation/ObjectAnimator;->setDuration(J)Landroid/animation/ObjectAnimator;

    :goto_d
    iget-object v2, v2, Lcom/tencent/mm/ui/chatting/component/ee;->t:Landroid/animation/ObjectAnimator;

    invoke-virtual {v2}, Landroid/animation/ObjectAnimator;->start()V

    :cond_28
    :goto_e
    iget v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    iget-object v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->e4:Lcom/tencent/mm/pluginsdk/ui/chat/n5;

    if-nez v4, :cond_29

    const/4 v4, 0x0

    goto :goto_f

    :cond_29
    invoke-interface {v4}, Lcom/tencent/mm/pluginsdk/ui/chat/n5;->a()Lgk5/d;

    move-result-object v4

    :goto_f
    if-nez v4, :cond_2a

    goto :goto_10

    :cond_2a
    iget-object v4, v4, Lgk5/d;->c:Lcom/tencent/mm/ui/chatting/manager/c;

    const-class v9, Lak5/w;

    if-eq v2, v6, :cond_2b

    if-eq v2, v3, :cond_2b

    const/4 v12, 0x3

    if-eq v2, v12, :cond_2b

    const/4 v12, 0x4

    if-ne v2, v12, :cond_2c

    :cond_2b
    if-nez v1, :cond_2c

    invoke-virtual {v4, v9}, Lcom/tencent/mm/ui/chatting/manager/c;->a(Ljava/lang/Class;)Leo/e;

    move-result-object v2

    check-cast v2, Lak5/w;

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/x3;

    invoke-virtual {v2, v5}, Lcom/tencent/mm/ui/chatting/component/x3;->w0(Z)V

    goto :goto_10

    :cond_2c
    if-nez v2, :cond_2e

    if-eq v1, v6, :cond_2d

    if-eq v1, v3, :cond_2d

    const/4 v2, 0x3

    if-eq v1, v2, :cond_2d

    const/4 v2, 0x4

    if-ne v1, v2, :cond_2e

    :cond_2d
    iget-object v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->N3:Lcom/tencent/mm/ui/chatting/component/se;

    if-eqz v2, :cond_2e

    invoke-virtual {v4, v9}, Lcom/tencent/mm/ui/chatting/manager/c;->a(Ljava/lang/Class;)Leo/e;

    move-result-object v2

    check-cast v2, Lak5/w;

    check-cast v2, Lcom/tencent/mm/ui/chatting/component/x3;

    invoke-virtual {v2, v5}, Lcom/tencent/mm/ui/chatting/component/x3;->v0(Z)V

    :cond_2e
    :goto_10
    iget v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    if-eq v2, v1, :cond_2f

    move v2, v6

    goto :goto_11

    :cond_2f
    move v2, v5

    :goto_11
    iput v1, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    if-ne v1, v3, :cond_32

    invoke-virtual {v0, v6}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->p2(Z)V

    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J

    move-result-wide v12

    sput-wide v12, Lxr/b;->b:J

    new-instance v1, Ljava/lang/StringBuilder;

    const-string v4, "recordOpen: "

    invoke-direct {v1, v4}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V

    sget-wide v12, Lxr/b;->b:J

    invoke-virtual {v1, v12, v13}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;

    const-string v4, ", "

    invoke-virtual {v1, v4}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    sget-boolean v4, Lxr/b;->d:Z

    invoke-virtual {v1, v4}, Ljava/lang/StringBuilder;->append(Z)Ljava/lang/StringBuilder;

    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object v1

    const-string v4, "MicroMsg.ChatEmojiBtnClickReport"

    invoke-static {v4, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V

    sget-boolean v1, Lxr/b;->d:Z

    if-nez v1, :cond_31

    sget-object v1, Lcom/tencent/mm/plugin/report/service/g0;->r:Lcom/tencent/mm/plugin/report/service/g0;

    const/4 v4, 0x3

    new-array v9, v4, [Ljava/lang/Object;

    sget-boolean v4, Lxr/b;->c:Z

    if-eqz v4, :cond_30

    move v4, v6

    goto :goto_12

    :cond_30
    const/4 v4, 0x3

    :goto_12
    invoke-static {v4}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v4

    aput-object v4, v9, v5

    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;

    move-result-object v4

    aput-object v4, v9, v6

    sget-wide v12, Lxr/b;->b:J

    invoke-static {v12, v13}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;

    move-result-object v4

    aput-object v4, v9, v3

    const/16 v4, 0x4396

    invoke-virtual {v1, v4, v9}, Lcom/tencent/mm/plugin/report/service/g0;->c(I[Ljava/lang/Object;)V

    :cond_31
    sput-boolean v6, Lxr/b;->d:Z

    sput-boolean v5, Lxr/b;->c:Z

    goto :goto_13

    :cond_32
    invoke-virtual {v0, v5}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->p2(Z)V

    sget-object v1, Lxr/b;->a:Lxr/b;

    invoke-virtual {v1}, Lxr/b;->a()V

    :goto_13
    iget v1, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    iget-object v4, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->N3:Lcom/tencent/mm/ui/chatting/component/se;

    if-nez v4, :cond_33

    move/from16 v9, p2

    move v4, v5

    goto :goto_14

    :cond_33
    check-cast v4, Lcom/tencent/mm/ui/chatting/component/od;

    invoke-virtual {v4}, Lcom/tencent/mm/ui/chatting/component/od;->a()I

    move-result v4

    move/from16 v9, p2

    :goto_14
    invoke-virtual {v0, v1, v9, v7, v4}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->U1(IZII)V

    const-wide/16 v12, 0x12c

    if-eqz v2, :cond_34

    sget-object v1, Le36/t0;->d:Le36/u0;

    new-instance v2, Lcom/tencent/mm/pluginsdk/ui/chat/c5;

    invoke-direct {v2, v0}, Lcom/tencent/mm/pluginsdk/ui/chat/c5;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;)V

    check-cast v1, Le36/t0;

    invoke-virtual {v1, v2, v12, v13}, Le36/t0;->k(Ljava/lang/Runnable;J)Lq36/c;

    :cond_34
    iget-object v1, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->R1:Lcom/tencent/mm/pluginsdk/ui/chat/s5;

    if-eqz v1, :cond_3f

    iget v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    iget v15, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->G2:I

    check-cast v1, Lcom/tencent/mm/ui/chatting/component/wc;

    iget-object v4, v1, Lcom/tencent/mm/ui/chatting/component/wc;->f:Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;

    if-eqz v4, :cond_35

    invoke-virtual {v4}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->getBarGroupHeight()I

    move-result v4

    goto :goto_15

    :cond_35
    iget-object v4, v1, Lcom/tencent/mm/ui/chatting/component/a;->d:Lgk5/d;

    if-eqz v4, :cond_36

    invoke-virtual {v4}, Lgk5/d;->g()Landroid/app/Activity;

    move-result-object v4

    if-eqz v4, :cond_36

    invoke-virtual {v4}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;

    move-result-object v4

    if-eqz v4, :cond_36

    const v7, 0x7f070154

    invoke-virtual {v4, v7}, Landroid/content/res/Resources;->getDimensionPixelSize(I)I

    move-result v4

    :goto_15
    move/from16 v16, v4

    goto :goto_16

    :cond_36
    move/from16 v16, v5

    :goto_16
    if-ne v2, v6, :cond_37

    move/from16 v17, v6

    goto :goto_17

    :cond_37
    move/from16 v17, v5

    :goto_17
    if-nez v2, :cond_39

    iget v4, v1, Lcom/tencent/mm/ui/chatting/component/wc;->g:I

    if-eqz v4, :cond_39

    if-eq v4, v8, :cond_39

    iget-object v4, v1, Lcom/tencent/mm/ui/chatting/component/wc;->h:Lbu1/v;

    if-eqz v4, :cond_38

    invoke-interface {v4}, Lbu1/v;->r0()Z

    move-result v4

    goto :goto_18

    :cond_38
    move v4, v5

    :goto_18
    if-eqz v4, :cond_39

    move v5, v6

    :cond_39
    if-nez v5, :cond_3a

    goto :goto_1a

    :cond_3a
    if-nez v2, :cond_3d

    iget v4, v1, Lcom/tencent/mm/ui/chatting/component/wc;->g:I

    if-ne v4, v6, :cond_3b

    goto :goto_19

    :cond_3b
    const/4 v5, 0x3

    if-ne v4, v5, :cond_3c

    move-wide v10, v12

    goto :goto_19

    :cond_3c
    if-ne v4, v3, :cond_3d

    const-wide/16 v10, 0x15e

    :goto_19
    move-wide/from16 v18, v10

    goto :goto_1b

    :cond_3d
    :goto_1a
    const-wide/16 v3, 0x0

    move-wide/from16 v18, v3

    :goto_1b
    iget-object v14, v1, Lcom/tencent/mm/ui/chatting/component/wc;->h:Lbu1/v;

    if-eqz v14, :cond_3e

    invoke-interface/range {v14 .. v19}, Lbu1/v;->l(IIZJ)V

    :cond_3e
    iput v2, v1, Lcom/tencent/mm/ui/chatting/component/wc;->g:I

    :cond_3f
    iget-object v1, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->e4:Lcom/tencent/mm/pluginsdk/ui/chat/n5;

    if-eqz v1, :cond_40

    invoke-interface {v1}, Lcom/tencent/mm/pluginsdk/ui/chat/n5;->a()Lgk5/d;

    move-result-object v1

    if-eqz v1, :cond_40

    iget-object v1, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->e4:Lcom/tencent/mm/pluginsdk/ui/chat/n5;

    invoke-interface {v1}, Lcom/tencent/mm/pluginsdk/ui/chat/n5;->a()Lgk5/d;

    move-result-object v1

    iget-object v1, v1, Lgk5/d;->c:Lcom/tencent/mm/ui/chatting/manager/c;

    const-class v2, Leo/i;

    invoke-virtual {v1, v2}, Lcom/tencent/mm/ui/chatting/manager/c;->a(Ljava/lang/Class;)Leo/e;

    move-result-object v1

    if-eqz v1, :cond_40

    iget-object v1, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->e4:Lcom/tencent/mm/pluginsdk/ui/chat/n5;

    invoke-interface {v1}, Lcom/tencent/mm/pluginsdk/ui/chat/n5;->a()Lgk5/d;

    move-result-object v1

    iget-object v1, v1, Lgk5/d;->c:Lcom/tencent/mm/ui/chatting/manager/c;

    invoke-virtual {v1, v2}, Lcom/tencent/mm/ui/chatting/manager/c;->a(Ljava/lang/Class;)Leo/e;

    move-result-object v1

    check-cast v1, Leo/i;

    iget v2, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->A2:I

    iget-boolean v3, v0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->w2:Z

    check-cast v1, Lcom/tencent/mm/ui/chatting/component/w3;

    iget-object v1, v1, Lcom/tencent/mm/ui/chatting/component/w3;->d:Ljava/util/HashSet;

    invoke-virtual {v1}, Ljava/util/HashSet;->iterator()Ljava/util/Iterator;

    move-result-object v1

    :goto_1c
    invoke-interface {v1}, Ljava/util/Iterator;->hasNext()Z

    move-result v4

    if-eqz v4, :cond_40

    invoke-interface {v1}, Ljava/util/Iterator;->next()Ljava/lang/Object;

    move-result-object v4

    check-cast v4, Leo/h;

    invoke-interface {v4, v2, v3}, Leo/h;->i(IZ)V

    goto :goto_1c

    :cond_40
    return-void

    :array_0
    .array-data 4
        0x0
        0x3f800000    # 1.0f
    .end array-data

    :array_1
    .array-data 4
        0x3f800000    # 1.0f
        0x0
    .end array-data
.end method
