# file_id=7 method_idx=26154 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;-><init>(Landroid/content/Context;)V"
.method public constructor <init>(Landroid/content/Context;)V
    .registers 4

    invoke-direct {v2, v3}, Landroid/widget/RelativeLayout;-><init>(Landroid/content/Context;)V
    new-instance v0, Landroid/graphics/Rect;
    invoke-direct {v0}, Landroid/graphics/Rect;-><init>()V
    iput-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->h:Landroid/graphics/Rect;
    invoke-virtual {v2}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v0
    invoke-static {v0}, Lcom/tencent/mm/ui/gl;->h(Landroid/content/Context;)I
    move-result v0
    iput v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->x:I
    const/4 v0, 0x0
    iput-boolean v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->B:Z
    iput-boolean v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->C:Z
    const/4 v1, 0x1
    iput-boolean v1, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->F:Z
    iput v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->G:I
    iput v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->H:I
    iput v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->I:I
    iput v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->J:I
    iput-boolean v1, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->K:Z
    invoke-static {}, Lcom/tencent/mm/sdk/platformtools/p2;->j()Z
    move-result v0
    iput-boolean v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->L:Z
    const/4 v0, 0x0
    iput-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->M:Ljava/lang/Runnable;
    new-instance v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$1;
    sget-object v1, Lcom/tencent/mm/app/v;->d:Lcom/tencent/mm/app/v;
    invoke-direct {v0, v2, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$1;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;Landroidx/lifecycle/y;)V
    iput-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->N:Lcom/tencent/mm/sdk/event/IListener;
    invoke-virtual {v2, v3}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d(Landroid/content/Context;)V
    return-void
.end method

# file_id=7 method_idx=26155 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V"
.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    .registers 4

    invoke-direct {v1, v2, v3}, Landroid/widget/RelativeLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    new-instance v3, Landroid/graphics/Rect;
    invoke-direct {v3}, Landroid/graphics/Rect;-><init>()V
    iput-object v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->h:Landroid/graphics/Rect;
    invoke-virtual {v1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v3
    invoke-static {v3}, Lcom/tencent/mm/ui/gl;->h(Landroid/content/Context;)I
    move-result v3
    iput v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->x:I
    const/4 v3, 0x0
    iput-boolean v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->B:Z
    iput-boolean v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->C:Z
    const/4 v0, 0x1
    iput-boolean v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->F:Z
    iput v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->G:I
    iput v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->H:I
    iput v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->I:I
    iput v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->J:I
    iput-boolean v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->K:Z
    invoke-static {}, Lcom/tencent/mm/sdk/platformtools/p2;->j()Z
    move-result v3
    iput-boolean v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->L:Z
    const/4 v3, 0x0
    iput-object v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->M:Ljava/lang/Runnable;
    new-instance v3, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$1;
    sget-object v0, Lcom/tencent/mm/app/v;->d:Lcom/tencent/mm/app/v;
    invoke-direct {v3, v1, v0}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$1;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;Landroidx/lifecycle/y;)V
    iput-object v3, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->N:Lcom/tencent/mm/sdk/event/IListener;
    invoke-virtual {v1, v2}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d(Landroid/content/Context;)V
    return-void
.end method

# file_id=7 method_idx=26156 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V"
.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    .registers 4

    invoke-direct {v0, v1, v2, v3}, Landroid/widget/RelativeLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    new-instance v2, Landroid/graphics/Rect;
    invoke-direct {v2}, Landroid/graphics/Rect;-><init>()V
    iput-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->h:Landroid/graphics/Rect;
    invoke-virtual {v0}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v2
    invoke-static {v2}, Lcom/tencent/mm/ui/gl;->h(Landroid/content/Context;)I
    move-result v2
    iput v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->x:I
    const/4 v2, 0x0
    iput-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->B:Z
    iput-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->C:Z
    const/4 v3, 0x1
    iput-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->F:Z
    iput v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->G:I
    iput v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->H:I
    iput v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->I:I
    iput v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->J:I
    iput-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->K:Z
    invoke-static {}, Lcom/tencent/mm/sdk/platformtools/p2;->j()Z
    move-result v2
    iput-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->L:Z
    const/4 v2, 0x0
    iput-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->M:Ljava/lang/Runnable;
    new-instance v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$1;
    sget-object v3, Lcom/tencent/mm/app/v;->d:Lcom/tencent/mm/app/v;
    invoke-direct {v2, v0, v3}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$1;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;Landroidx/lifecycle/y;)V
    iput-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->N:Lcom/tencent/mm/sdk/event/IListener;
    invoke-virtual {v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d(Landroid/content/Context;)V
    return-void
.end method

# file_id=7 method_idx=26157 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->a(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;)V"
.method public static a(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;)V
    .registers 23

    move-object/from16 v0, v21
    move-object/from16 v1, v22
    invoke-virtual/range {v21 .. v21}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    iget-object v2, v1, Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;->g:Lfm/k00;
    iget v3, v2, Lfm/k00;->a:I
    const/4 v4, 0x1
    if-ne v3, v4, :label_0015
    iget-object v1, v2, Lfm/k00;->b:Ljava/lang/String;
    invoke-direct {v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setActionBarTitle(Ljava/lang/String;)V
    goto/16 :label_00b5
    :label_0015
    const/4 v2, 0x2
    if-ne v3, v2, :label_00b5
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->v:Landroid/view/View;
    const/16 v3, 0x8
    const/4 v12, 0x0
    if-eqz v2, :label_0065
    new-instance v13, Ljava/util/ArrayList;
    invoke-direct {v13}, Ljava/util/ArrayList;-><init>()V
    sget-object v4, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v4
    invoke-virtual {v13, v4}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v13}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v13}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v5
    const-string v6, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v7, "updateActionBarIconTips"
    const-string v8, "(Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;)V"
    const-string v9, "android/view/View_EXEC_"
    const-string/jumbo v10, "setVisibility"
    const-string v11, "(I)V"
    move-object v4, v2
    invoke-static/range {v4 .. v11}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v13, v12}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v4
    check-cast v4, Ljava/lang/Integer;
    invoke-virtual {v4}, Ljava/lang/Integer;->intValue()I
    move-result v4
    invoke-virtual {v2, v4}, Landroid/view/View;->setVisibility(I)V
    const-string v5, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v6, "updateActionBarIconTips"
    const-string v7, "(Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;)V"
    const-string v8, "android/view/View_EXEC_"
    const-string/jumbo v9, "setVisibility"
    const-string v10, "(I)V"
    move-object v4, v2
    invoke-static/range {v4 .. v10}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    :label_0065
    iget-object v0, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->w:Landroid/view/View;
    if-eqz v0, :label_00b5
    iget-object v1, v1, Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;->g:Lfm/k00;
    iget-boolean v1, v1, Lfm/k00;->c:Z
    if-eqz v1, :label_0070
    move v3, v12
    :label_0070
    new-instance v1, Ljava/util/ArrayList;
    invoke-direct {v1}, Ljava/util/ArrayList;-><init>()V
    sget-object v2, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v2
    invoke-virtual {v1, v2}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v1}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v1}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v14
    const-string v15, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v16, "updateActionBarIconTips"
    const-string v17, "(Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;)V"
    const-string v18, "android/view/View_EXEC_"
    const-string/jumbo v19, "setVisibility"
    const-string v20, "(I)V"
    move-object v13, v0
    invoke-static/range {v13 .. v20}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v1, v12}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v1
    check-cast v1, Ljava/lang/Integer;
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I
    move-result v1
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    const-string v14, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v15, "updateActionBarIconTips"
    const-string v16, "(Lcom/tencent/mm/autogen/events/UpdateMainActionBarViewEvent;)V"
    const-string v17, "android/view/View_EXEC_"
    const-string/jumbo v18, "setVisibility"
    const-string v19, "(I)V"
    invoke-static/range {v13 .. v19}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    :label_00b5
    return-void
.end method

# file_id=7 method_idx=26158 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->b()V"
.method public final b()V
    .registers 21

    move-object/from16 v0, v20
    invoke-static {}, Lgp0/j1;->a()Z
    move-result v1
    if-nez v1, :label_0009
    return-void
    :label_0009
    const-class v1, Lhp4/c0;
    invoke-static {v1}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v1
    check-cast v1, Lhp4/c0;
    invoke-interface {v1}, Lhp4/c0;->isTeenMode()Z
    move-result v1
    invoke-static {}, Llb2/e;->g()Llb2/e;
    move-result-object v2
    new-instance v3, Lcom/tencent/mm/repairer/config/search/RepairerConfigWeAppSearchEntryNewStyle;
    invoke-direct {v3}, Lcom/tencent/mm/repairer/config/search/RepairerConfigWeAppSearchEntryNewStyle;-><init>()V
    invoke-virtual {v2, v3}, Llb2/e;->c(Lod5/e;)I
    move-result v2
    const/4 v3, 0x1
    const/4 v4, 0x0
    if-ne v2, v3, :label_0027
    goto :label_0028
    :label_0027
    move v3, v4
    :label_0028
    if-nez v1, :label_0073
    if-eqz v3, :label_002d
    goto :label_0073
    :label_002d
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->A:Landroid/view/View;
    new-instance v2, Ljava/util/ArrayList;
    invoke-direct {v2}, Ljava/util/ArrayList;-><init>()V
    sget-object v5, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    invoke-static {v4}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    invoke-virtual {v2, v5}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v2}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v2}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v6
    const-string v7, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string v8, "checkShowSearchView"
    const-string v9, "()V"
    const-string v10, "android/view/View_EXEC_"
    const-string/jumbo v11, "setVisibility"
    const-string v12, "(I)V"
    move-object v5, v1
    invoke-static/range {v5 .. v12}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v2, v4}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Ljava/lang/Integer;
    invoke-virtual {v2}, Ljava/lang/Integer;->intValue()I
    move-result v2
    invoke-virtual {v1, v2}, Landroid/view/View;->setVisibility(I)V
    const-string v6, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string v7, "checkShowSearchView"
    const-string v8, "()V"
    const-string v9, "android/view/View_EXEC_"
    const-string/jumbo v10, "setVisibility"
    const-string v11, "(I)V"
    invoke-static/range {v5 .. v11}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    goto :label_00ba
    :label_0073
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->A:Landroid/view/View;
    new-instance v2, Ljava/util/ArrayList;
    invoke-direct {v2}, Ljava/util/ArrayList;-><init>()V
    sget-object v5, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    const/16 v5, 0x8
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    invoke-virtual {v2, v5}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v2}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v2}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v13
    const-string v14, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string v15, "checkShowSearchView"
    const-string v16, "()V"
    const-string v17, "android/view/View_EXEC_"
    const-string/jumbo v18, "setVisibility"
    const-string v19, "(I)V"
    move-object v12, v1
    invoke-static/range {v12 .. v19}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v2, v4}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v2
    check-cast v2, Ljava/lang/Integer;
    invoke-virtual {v2}, Ljava/lang/Integer;->intValue()I
    move-result v2
    invoke-virtual {v1, v2}, Landroid/view/View;->setVisibility(I)V
    const-string v13, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string v14, "checkShowSearchView"
    const-string v15, "()V"
    const-string v16, "android/view/View_EXEC_"
    const-string/jumbo v17, "setVisibility"
    const-string v18, "(I)V"
    invoke-static/range {v12 .. v18}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    :label_00ba
    iget-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->C:Z
    if-eq v3, v1, :label_00d3
    iput-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->C:Z
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    if-eqz v1, :label_00d3
    const-string v2, "MicroMsg.TaskBarView"
    const-string v3, "forceReloadData"
    invoke-static {v2, v3}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v2, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->l3:Ljava/lang/Runnable;
    invoke-virtual {v1, v2}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->removeCallbacks(Ljava/lang/Runnable;)Z
    invoke-virtual {v1, v2}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->post(Ljava/lang/Runnable;)Z
    :label_00d3
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->A:Landroid/view/View;
    new-instance v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$$a;
    invoke-direct {v2, v0}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer$$a;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;)V
    invoke-virtual {v1, v2}, Landroid/view/View;->setOnClickListener(Landroid/view/View$OnClickListener;)V
    return-void
.end method

# file_id=7 method_idx=26159 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d(Landroid/content/Context;)V"
.method public final d(Landroid/content/Context;)V
    .registers 7

    const-string v0, "MicroMsg.AppBrandDesktopContainer"
    const-string v1, "HeaderContainer init"
    invoke-static {v0, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    const/4 v0, 0x2
    invoke-virtual {v5, v0}, Landroid/view/View;->setImportantForAccessibility(I)V
    const v0, 0x7f07049a
    invoke-static {v6, v0}, Lke5/a;->f(Landroid/content/Context;I)I
    move-result v0
    iput v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->J:I
    invoke-virtual {v5}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v0
    invoke-virtual {v0}, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;
    move-result-object v0
    iget v0, v0, Landroid/content/res/Configuration;->orientation:I
    const/4 v0, 0x0
    invoke-virtual {v5, v0}, Landroid/view/View;->setBackground(Landroid/graphics/drawable/Drawable;)V
    sget-object v1, Lwo4/c;->a:Lwo4/c;
    invoke-virtual {v1}, Lwo4/c;->a()V
    sget-object v1, Lcom/tencent/mm/ui/ud;->c:Lcom/tencent/mm/ui/nd;
    const-string v2, "LayoutsForLauncherUI"
    invoke-virtual {v1, v2}, Lcom/tencent/mm/ui/nd;->a(Ljava/lang/Object;)Lcom/tencent/mm/ui/ud;
    move-result-object v1
    invoke-static {v6}, Landroid/view/LayoutInflater;->from(Landroid/content/Context;)Landroid/view/LayoutInflater;
    move-result-object v2
    const v3, 0x7f0e1ca4
    const/4 v4, 0x0
    invoke-virtual {v1, v2, v3, v0, v4}, Lcom/tencent/mm/ui/ud;->a(Landroid/view/LayoutInflater;ILandroid/view/ViewGroup;Z)Landroid/view/View;
    move-result-object v1
    const v2, 0x7f0a047d
    invoke-virtual {v1, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Landroid/widget/LinearLayout;
    iput-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    invoke-virtual {v2}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;
    move-result-object v2
    check-cast v2, Landroid/widget/FrameLayout$LayoutParams;
    iget v3, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->x:I
    iput v3, v2, Landroid/widget/FrameLayout$LayoutParams;->topMargin:I
    const v2, 0x7f0a3729
    invoke-virtual {v1, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Lcom/tencent/mm/plugin/taskbar/api/GyroView;
    const v2, 0x7f0a0528
    invoke-virtual {v1, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Landroid/view/ViewGroup;
    iput-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->m:Landroid/view/ViewGroup;
    const v2, 0x7f0a5cfd
    invoke-virtual {v1, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    iput-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->A:Landroid/view/View;
    const v2, 0x7f0a047f
    invoke-virtual {v1, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Landroid/widget/TextView;
    iput-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->D:Landroid/widget/TextView;
    invoke-virtual {v5}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->b()V
    const v2, 0x7f0a1947
    invoke-virtual {v1, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;
    iput-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->z:Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;
    const v2, 0x7f0a047a
    invoke-virtual {v1, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v2
    check-cast v2, Landroid/widget/FrameLayout;
    invoke-static {v6}, Landroid/view/LayoutInflater;->from(Landroid/content/Context;)Landroid/view/LayoutInflater;
    move-result-object v6
    const v3, 0x7f0e1ca5
    invoke-virtual {v6, v3, v0}, Landroid/view/LayoutInflater;->inflate(ILandroid/view/ViewGroup;)Landroid/view/View;
    move-result-object v6
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v3, 0x7f0a1620
    invoke-virtual {v6, v3}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->p:Landroid/view/View;
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const/4 v3, -0x1
    invoke-virtual {v2, v6, v3, v3}, Landroid/view/ViewGroup;->addView(Landroid/view/View;II)V
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x1020014
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    check-cast v6, Landroid/widget/TextView;
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-virtual {v6, v4}, Landroid/view/View;->setVisibility(I)V
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x7f0a5d37
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    check-cast v6, Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->r:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x7f0a52d7
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    check-cast v6, Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->s:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x7f0a3839
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    check-cast v6, Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->u:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x7f0a5d3a
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->v:Landroid/view/View;
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x7f0a52d8
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->w:Landroid/view/View;
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x7f0a0478
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    check-cast v6, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->y:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarBottomView;
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    const v2, 0x7f0a0159
    invoke-virtual {v6, v2}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v6
    check-cast v6, Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    iput-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->t:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    invoke-static {}, Lcom/tencent/mm/plugin/multitask/o1;->e()Z
    move-result v6
    if-eqz v6, :label_0126
    iget-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->t:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    invoke-virtual {v2, v4}, Lcom/tencent/mm/ui/widget/imageview/WeImageView;->setEnableColorFilter(Z)V
    iget-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->t:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    const v4, 0x7f110c99
    invoke-virtual {v2, v4}, Lcom/tencent/mm/ui/widget/imageview/WeImageView;->setImageResource(I)V
    goto :label_015c
    :label_0126
    iget-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->t:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    const/4 v4, 0x1
    invoke-virtual {v2, v4}, Lcom/tencent/mm/ui/widget/imageview/WeImageView;->setEnableColorFilter(Z)V
    iget-object v2, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->t:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    invoke-static {}, Lcom/tencent/mm/plugin/multitask/o1;->e()Z
    move-result v4
    if-eqz v4, :label_0142
    invoke-static {}, Lcom/tencent/mm/ui/gk;->D()Z
    move-result v4
    if-eqz v4, :label_013e
    const v4, 0x7f110c98
    goto :label_0159
    :label_013e
    const v4, 0x7f110c9e
    goto :label_0159
    :label_0142
    const-class v4, Lcom/tencent/mm/plugin/multitask/g1;
    invoke-static {v4}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v4
    check-cast v4, Lcom/tencent/mm/plugin/multitask/g1;
    check-cast v4, Lcom/tencent/mm/plugin/multitask/n2;
    invoke-virtual {v4}, Lcom/tencent/mm/plugin/multitask/n2;->hj()Z
    move-result v4
    if-eqz v4, :label_0156
    const v4, 0x7f1106a6
    goto :label_0159
    :label_0156
    const v4, 0x7f110777
    :label_0159
    invoke-virtual {v2, v4}, Lcom/tencent/mm/ui/widget/imageview/WeImageView;->setImageResource(I)V
    :label_015c
    if-eqz v6, :label_017a
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    sget-object v2, Lcom/tencent/mm/plugin/multitask/v;->a:Lcom/tencent/mm/plugin/multitask/v;
    instance-of v2, v6, Landroid/view/ViewGroup;
    if-eqz v2, :label_0169
    move-object v0, v6
    check-cast v0, Landroid/view/ViewGroup;
    :label_0169
    if-nez v0, :label_016c
    goto :label_017a
    :label_016c
    sget-object v6, Lcom/tencent/mm/plugin/multitask/v;->a:Lcom/tencent/mm/plugin/multitask/v;
    invoke-virtual {v6, v0}, Lcom/tencent/mm/plugin/multitask/v;->g(Landroid/view/ViewGroup;)V
    invoke-virtual {v6}, Lcom/tencent/mm/plugin/multitask/v;->c()V
    invoke-virtual {v6, v0}, Lcom/tencent/mm/plugin/multitask/v;->b(Landroid/view/ViewGroup;)V
    invoke-virtual {v6}, Lcom/tencent/mm/plugin/multitask/v;->f()V
    :label_017a
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->r:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    new-instance v0, Lcom/tencent/mm/plugin/taskbar/ui/p0;
    invoke-direct {v0, v5}, Lcom/tencent/mm/plugin/taskbar/ui/p0;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;)V
    invoke-virtual {v6, v0}, Landroid/view/View;->setOnClickListener(Landroid/view/View$OnClickListener;)V
    iget-object v6, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->s:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    new-instance v0, Lcom/tencent/mm/plugin/taskbar/ui/q0;
    invoke-direct {v0, v5}, Lcom/tencent/mm/plugin/taskbar/ui/q0;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;)V
    invoke-virtual {v6, v0}, Landroid/view/View;->setOnClickListener(Landroid/view/View$OnClickListener;)V
    invoke-virtual {v5}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e()V
    const v6, 0x7f0a0480
    invoke-virtual {v1, v6}, Landroid/view/View;->findViewById(I)Landroid/view/View;
    move-result-object v0
    check-cast v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    iput-object v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    invoke-virtual {v0, v5}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->setHeaderContainer(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;)V
    iget-object v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    invoke-virtual {v0, v6}, Landroid/view/View;->setId(I)V
    new-instance v6, Landroid/widget/RelativeLayout$LayoutParams;
    invoke-direct {v6, v3, v3}, Landroid/widget/RelativeLayout$LayoutParams;-><init>(II)V
    invoke-virtual {v5, v1, v6}, Landroid/view/ViewGroup;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V
    return-void
.end method

# file_id=7 method_idx=26160 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e()V"
.method public final e()V
    .registers 4

    invoke-virtual {v3}, Landroid/view/View;->getMeasuredWidth()I
    move-result v0
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v0
    filled-new-array {v0}, [Ljava/lang/Object;
    move-result-object v0
    const-string v1, "MicroMsg.AppBrandDesktopContainer"
    const-string/jumbo v2, "initViewScale measuredWidth: %d"
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-boolean v0, v3, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->K:Z
    if-nez v0, :label_0019
    return-void
    :label_0019
    iget-object v0, v3, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    if-eqz v0, :label_0028
    const v1, 0x3f19999a
    invoke-virtual {v0, v1}, Landroid/view/View;->setScaleX(F)V
    iget-object v0, v3, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    invoke-virtual {v0, v1}, Landroid/view/View;->setScaleY(F)V
    :label_0028
    return-void
.end method

# file_id=7 method_idx=26161 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->f(Z)V"
.method public f(Z)V
    .registers 6

    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    if-eqz v0, :label_0020
    invoke-static {v5}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v1
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Z2:Z
    invoke-static {v2}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v2
    filled-new-array {v1, v2}, [Ljava/lang/Object;
    move-result-object v1
    const-string v2, "MicroMsg.TaskBarView"
    const-string/jumbo v3, "notifyMultiWindowModeChanged: %b, old: %b"
    invoke-static {v2, v3, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Z2:Z
    if-eq v1, v5, :label_0020
    iput-boolean v5, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Z2:Z
    :label_0020
    invoke-static {v5}, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->setIsInMultiWindowMode(Z)V
    return-void
.end method

# file_id=7 method_idx=26162 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->g(Z)V"
.method public g(Z)V
    .registers 30

    move-object/from16 v1, v28
    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    const-string v2, "MicroMsg.TaskBarView"
    const-string/jumbo v3, "onStartPull isStart:%b"
    invoke-static/range {v29 .. v29}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v4
    filled-new-array {v4}, [Ljava/lang/Object;
    move-result-object v4
    invoke-static {v2, v3, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    if-eqz v29, :label_035d
    const/4 v3, 0x1
    iput-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->F2:Z
    iget-object v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->m2:Lcom/tencent/mm/plugin/taskbar/ui/r2;
    invoke-virtual {v4}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    const-string v0, "MicroMsg.TaskBarViewPresenter"
    const-string/jumbo v5, "onStartToPull"
    invoke-static {v0, v5}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v5
    sget-object v0, Le36/t0;->d:Le36/u0;
    new-instance v7, Lcom/tencent/mm/plugin/taskbar/ui/k2;
    invoke-direct {v7, v4}, Lcom/tencent/mm/plugin/taskbar/ui/k2;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/r2;)V
    check-cast v0, Le36/t0;
    invoke-virtual {v0, v7}, Le36/t0;->q(Ljava/lang/Runnable;)Lq36/c;
    monitor-enter v4
    const/4 v0, 0x4
    :label_003b
    invoke-virtual {v4, v0}, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a(I)Lyo4/n;
    move-result-object v7
    const/16 v8, 0x3e8
    if-eqz v7, :label_0113
    iget-object v7, v7, Lyo4/n;->c:Ljava/util/List;
    if-eqz v7, :label_0113
    invoke-interface {v7}, Ljava/util/List;->size()I
    move-result v9
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v10
    const-class v12, Lh92/e0;
    invoke-static {v12}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v12
    check-cast v12, Lh92/e0;
    sget-object v13, Lh92/d0;->JD:Lh92/d0;
    check-cast v12, Ljb2/d;
    const-wide/16 v14, 0xe10
    invoke-virtual {v12, v13, v14, v15}, Ljb2/d;->hj(Lh92/b0;J)J
    move-result-wide v12
    int-to-long v14, v8
    mul-long/2addr v12, v14
    invoke-interface {v7}, Ljava/util/List;->iterator()Ljava/util/Iterator;
    move-result-object v14
    new-instance v15, Ljava/util/LinkedList;
    invoke-direct {v15}, Ljava/util/LinkedList;-><init>()V
    :label_006c
    invoke-interface {v14}, Ljava/util/Iterator;->hasNext()Z
    move-result v16
    if-eqz v16, :label_00d7
    invoke-interface {v14}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v16
    move-object/from16 v2, v16
    check-cast v2, Lcom/tencent/mm/plugin/multitask/model/MultiTaskInfo;
    const-string v8, "MicroMsg.TaskBarViewPresenter"
    new-instance v0, Ljava/lang/StringBuilder;
    invoke-direct {v0}, Ljava/lang/StringBuilder;-><init>()V
    const-string/jumbo v3, "item["
    invoke-virtual {v0, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v2}, Lcom/tencent/mm/plugin/multitask/model/MultiTaskInfo;->q0()Lpc5/vx4;
    move-result-object v3
    const/4 v1, 0x1
    invoke-virtual {v3, v1}, Lcom/tencent/mm/protobuf/e;->getString(I)Ljava/lang/String;
    move-result-object v3
    invoke-virtual {v0, v3}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v1, ", "
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget-object v1, v2, Lim/g8;->field_id:Ljava/lang/String;
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v1, "] time:"
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    move-wide/from16 v17, v5
    iget-wide v5, v2, Lim/g8;->field_updateTime:J
    invoke-virtual {v0, v5, v6}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;
    const-string v1, " now:"
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v0, v10, v11}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;
    const-string v1, " limit:"
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v0, v12, v13}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;
    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-static {v8, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-wide v0, v2, Lim/g8;->field_updateTime:J
    sub-long v0, v10, v0
    cmp-long v0, v0, v12
    if-lez v0, :label_00ce
    invoke-virtual {v15, v2}, Ljava/util/LinkedList;->add(Ljava/lang/Object;)Z
    invoke-interface {v14}, Ljava/util/Iterator;->remove()V
    :label_00ce
    move-object/from16 v1, v28
    move-wide/from16 v5, v17
    const/4 v0, 0x4
    const/4 v3, 0x1
    const/16 v8, 0x3e8
    goto :label_006c
    :label_00d7
    move-wide/from16 v17, v5
    sget-object v0, Le36/t0;->d:Le36/u0;
    new-instance v1, Lcom/tencent/mm/plugin/taskbar/ui/o2;
    invoke-direct {v1, v15, v4}, Lcom/tencent/mm/plugin/taskbar/ui/o2;-><init>(Ljava/util/LinkedList;Lcom/tencent/mm/plugin/taskbar/ui/r2;)V
    check-cast v0, Le36/t0;
    invoke-virtual {v0, v1}, Le36/t0;->q(Ljava/lang/Runnable;)Lq36/c;
    const-string v0, "MicroMsg.TaskBarViewPresenter"
    new-instance v1, Ljava/lang/StringBuilder;
    invoke-direct {v1}, Ljava/lang/StringBuilder;-><init>()V
    const-string/jumbo v2, "remove Timeout Data done "
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v1, v9}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const/16 v2, 0x20
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(C)Ljava/lang/StringBuilder;
    invoke-interface {v7}, Ljava/util/List;->size()I
    move-result v2
    invoke-virtual {v1, v2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v0, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-interface {v7}, Ljava/util/List;->size()I
    move-result v0
    :label_010c
    if-eq v9, v0, :label_0110
    const/4 v1, 0x1
    goto :label_0111
    :label_0110
    const/4 v1, 0x0
    :label_0111
    monitor-exit v4
    goto :label_0117
    :label_0113
    move-wide/from16 v17, v5
    monitor-exit v4
    const/4 v1, 0x0
    :label_0117
    const-wide/16 v2, 0x0
    if-eqz v1, :label_0163
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a:Lcom/tencent/mm/plugin/taskbar/ui/d2;
    if-eqz v0, :label_0163
    check-cast v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->o2:Ljava/util/ArrayList;
    const/4 v5, 0x4
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v6
    invoke-virtual {v1, v6}, Ljava/util/ArrayList;->indexOf(Ljava/lang/Object;)I
    move-result v1
    const/4 v5, -0x1
    if-eq v1, v5, :label_0163
    const-string v5, "MicroMsg.TaskBarView"
    const-string v6, "do reloadOtherData"
    invoke-static {v5, v6}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v0}, Landroidx/recyclerview/widget/RecyclerView;->G0()Z
    move-result v5
    if-eqz v5, :label_013f
    const-wide/16 v5, 0xc8
    goto :label_0140
    :label_013f
    move-wide v5, v2
    :label_0140
    iget-object v7, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->m2:Lcom/tencent/mm/plugin/taskbar/ui/r2;
    const/4 v8, 0x4
    invoke-virtual {v7, v8}, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a(I)Lyo4/n;
    move-result-object v7
    iget-object v7, v7, Lyo4/n;->c:Ljava/util/List;
    invoke-interface {v7}, Ljava/util/List;->isEmpty()Z
    move-result v7
    if-eqz v7, :label_015b
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->A1()V
    new-instance v7, Lcom/tencent/mm/plugin/taskbar/ui/x1;
    invoke-direct {v7, v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/x1;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;I)V
    invoke-virtual {v0, v7, v5, v6}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->postDelayed(Ljava/lang/Runnable;J)Z
    goto :label_0163
    :label_015b
    new-instance v7, Lcom/tencent/mm/plugin/taskbar/ui/g1;
    invoke-direct {v7, v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/g1;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;I)V
    invoke-virtual {v0, v7, v5, v6}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->postDelayed(Ljava/lang/Runnable;J)Z
    :label_0163
    new-instance v0, Ljava/util/HashMap;
    invoke-direct {v0}, Ljava/util/HashMap;-><init>()V
    new-instance v1, Ljava/util/HashMap;
    invoke-direct {v1}, Ljava/util/HashMap;-><init>()V
    const/4 v5, 0x4
    invoke-virtual {v4, v5}, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a(I)Lyo4/n;
    move-result-object v5
    const/4 v6, 0x0
    if-eqz v5, :label_019a
    iget-object v5, v5, Lyo4/n;->c:Ljava/util/List;
    if-eqz v5, :label_019a
    invoke-interface {v5}, Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;
    move-result-object v5
    :label_017d
    invoke-interface {v5}, Ljava/util/Iterator;->hasNext()Z
    move-result v7
    if-eqz v7, :label_0196
    invoke-interface {v5}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v7
    move-object v8, v7
    check-cast v8, Lcom/tencent/mm/plugin/multitask/model/MultiTaskInfo;
    iget v8, v8, Lim/g8;->field_type:I
    const/16 v9, 0x15
    if-ne v8, v9, :label_0192
    const/4 v8, 0x1
    goto :label_0193
    :label_0192
    const/4 v8, 0x0
    :label_0193
    if-eqz v8, :label_017d
    goto :label_0197
    :label_0196
    move-object v7, v6
    :label_0197
    check-cast v7, Lcom/tencent/mm/plugin/multitask/model/MultiTaskInfo;
    goto :label_019b
    :label_019a
    move-object v7, v6
    :label_019b
    const-string v5, "MicroMsg.TaskBarViewPresenter"
    const/4 v8, 0x7
    if-eqz v7, :label_01f8
    new-instance v9, Lpc5/m52;
    invoke-direct {v9}, Lpc5/m52;-><init>()V
    :label_01a5
    iget-object v10, v7, Lim/g8;->field_data:[B
    invoke-virtual {v9, v10}, Lcom/tencent/mm/protobuf/e;->parseFrom([B)Lcom/tencent/mm/protobuf/f;
    :label_01aa
    invoke-virtual {v9, v8}, Lcom/tencent/mm/protobuf/e;->getCustom(I)Lcom/tencent/mm/protobuf/f;
    move-result-object v10
    check-cast v10, Lcom/tencent/mm/protocal/protobuf/FinderObject;
    if-nez v10, :label_01b3
    goto :label_01f8
    :label_01b3
    invoke-virtual {v9, v8}, Lcom/tencent/mm/protobuf/e;->getCustom(I)Lcom/tencent/mm/protobuf/f;
    move-result-object v10
    check-cast v10, Lcom/tencent/mm/protocal/protobuf/FinderObject;
    invoke-static {v10}, Lkotlin/jvm/internal/o;->e(Ljava/lang/Object;)V
    invoke-virtual {v10}, Lcom/tencent/mm/protocal/protobuf/FinderObject;->getId()J
    move-result-wide v10
    invoke-static {v10, v11}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v10
    invoke-virtual {v0, v10, v7}, Ljava/util/HashMap;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
    invoke-virtual {v9, v8}, Lcom/tencent/mm/protobuf/e;->getCustom(I)Lcom/tencent/mm/protobuf/f;
    move-result-object v7
    check-cast v7, Lcom/tencent/mm/protocal/protobuf/FinderObject;
    const/4 v10, 0x2
    if-eqz v7, :label_01db
    invoke-virtual {v7}, Lcom/tencent/mm/protocal/protobuf/FinderObject;->getLiveInfo()Lpc5/pz1;
    move-result-object v7
    if-eqz v7, :label_01db
    invoke-virtual {v7, v10}, Lcom/tencent/mm/protobuf/e;->getInteger(I)I
    move-result v7
    goto :label_01dc
    :label_01db
    move v7, v10
    :label_01dc
    if-eq v7, v10, :label_01f8
    invoke-virtual {v9, v8}, Lcom/tencent/mm/protobuf/e;->getCustom(I)Lcom/tencent/mm/protobuf/f;
    move-result-object v7
    check-cast v7, Lcom/tencent/mm/protocal/protobuf/FinderObject;
    invoke-static {v7}, Lkotlin/jvm/internal/o;->e(Ljava/lang/Object;)V
    invoke-virtual {v7}, Lcom/tencent/mm/protocal/protobuf/FinderObject;->getId()J
    move-result-wide v10
    invoke-static {v10, v11}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v7
    invoke-virtual {v1, v7, v9}, Ljava/util/HashMap;->put(Ljava/lang/Object;Ljava/lang/Object;)Ljava/lang/Object;
    goto :label_01f8
    :label_01f3
    const-string v7, "FinderLiveMultiTaskData parse failed"
    invoke-static {v5, v7}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;)V
    :label_01f8
    invoke-virtual {v1}, Ljava/util/HashMap;->isEmpty()Z
    move-result v7
    if-eqz v7, :label_0200
    goto/16 :label_0319
    :label_0200
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v9
    const/16 v7, 0x3e8
    int-to-long v11, v7
    div-long/2addr v9, v11
    iget-wide v11, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->q:J
    sub-long v11, v9, v11
    iget v7, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->r:I
    int-to-long v13, v7
    cmp-long v7, v11, v13
    if-gtz v7, :label_0233
    new-instance v0, Ljava/lang/StringBuilder;
    const-string/jumbo v1, "not check because of interval: "
    invoke-direct {v0, v1}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget v1, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->r:I
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v1, " last:"
    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget-wide v6, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->q:J
    invoke-virtual {v0, v6, v7}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;
    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-static {v5, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    goto/16 :label_0319
    :label_0233
    iput-wide v9, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->q:J
    const-string/jumbo v7, "start check live status"
    invoke-static {v5, v7}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    const-class v5, Lg70/b1;
    invoke-static {v5}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v5
    const-string v7, "getService(...)"
    invoke-static {v5, v7}, Lkotlin/jvm/internal/o;->g(Ljava/lang/Object;Ljava/lang/String;)V
    check-cast v5, Lg70/b1;
    invoke-virtual {v1}, Ljava/util/HashMap;->values()Ljava/util/Collection;
    move-result-object v5
    const-string v7, "<get-values>(...)"
    invoke-static {v5, v7}, Lkotlin/jvm/internal/o;->g(Ljava/lang/Object;Ljava/lang/String;)V
    check-cast v5, Ljava/lang/Iterable;
    new-instance v7, Ljava/util/ArrayList;
    const/16 v9, 0xa
    invoke-static {v5, v9}, Ld96/d0;->p(Ljava/lang/Iterable;I)I
    move-result v10
    invoke-direct {v7, v10}, Ljava/util/ArrayList;-><init>(I)V
    invoke-interface {v5}, Ljava/lang/Iterable;->iterator()Ljava/util/Iterator;
    move-result-object v5
    :label_0262
    invoke-interface {v5}, Ljava/util/Iterator;->hasNext()Z
    move-result v10
    if-eqz v10, :label_0299
    invoke-interface {v5}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v10
    check-cast v10, Lpc5/m52;
    new-instance v11, Landroid/util/Pair;
    invoke-virtual {v10, v8}, Lcom/tencent/mm/protobuf/e;->getCustom(I)Lcom/tencent/mm/protobuf/f;
    move-result-object v12
    check-cast v12, Lcom/tencent/mm/protocal/protobuf/FinderObject;
    if-eqz v12, :label_027d
    invoke-virtual {v12}, Lcom/tencent/mm/protocal/protobuf/FinderObject;->getId()J
    move-result-wide v12
    goto :label_027e
    :label_027d
    move-wide v12, v2
    :label_027e
    invoke-static {v12, v13}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v12
    invoke-virtual {v10, v8}, Lcom/tencent/mm/protobuf/e;->getCustom(I)Lcom/tencent/mm/protobuf/f;
    move-result-object v10
    check-cast v10, Lcom/tencent/mm/protocal/protobuf/FinderObject;
    if-eqz v10, :label_0290
    invoke-virtual {v10}, Lcom/tencent/mm/protocal/protobuf/FinderObject;->getObjectNonceId()Ljava/lang/String;
    move-result-object v10
    if-nez v10, :label_0292
    :label_0290
    const-string v10, ""
    :label_0292
    invoke-direct {v11, v12, v10}, Landroid/util/Pair;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V
    invoke-virtual {v7, v11}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    goto :label_0262
    :label_0299
    invoke-static {v7}, Ld96/n0;->X0(Ljava/util/Collection;)Ljava/util/List;
    move-result-object v5
    new-instance v7, Lcom/tencent/mm/plugin/taskbar/ui/h2;
    invoke-direct {v7, v4, v1, v0}, Lcom/tencent/mm/plugin/taskbar/ui/h2;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/r2;Ljava/util/HashMap;Ljava/util/HashMap;)V
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a:Lcom/tencent/mm/plugin/taskbar/ui/d2;
    instance-of v1, v0, Landroid/content/Context;
    if-eqz v1, :label_02ab
    check-cast v0, Landroid/content/Context;
    goto :label_02ac
    :label_02ab
    move-object v0, v6
    :label_02ac
    if-eqz v0, :label_02bc
    const-class v1, La53/mb;
    invoke-static {v1}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v1
    check-cast v1, La53/mb;
    check-cast v1, Lca1/h9;
    invoke-virtual {v1, v0}, Lca1/h9;->cj(Landroid/content/Context;)Lpc5/by2;
    move-result-object v6
    :label_02bc
    move-object/from16 v25, v6
    move-object v0, v5
    check-cast v0, Ljava/util/ArrayList;
    invoke-virtual {v0}, Ljava/util/ArrayList;->isEmpty()Z
    move-result v1
    if-eqz v1, :label_02cf
    const-string v0, "MicroMsg.FinderLiveFeatureService"
    const-string v1, "batchGetLiveInfo: finderObject list is null!"
    invoke-static {v0, v1}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;)V
    goto :label_0319
    :label_02cf
    new-instance v1, Ljava/util/ArrayList;
    invoke-static {v5, v9}, Ld96/d0;->p(Ljava/lang/Iterable;I)I
    move-result v5
    invoke-direct {v1, v5}, Ljava/util/ArrayList;-><init>(I)V
    invoke-virtual {v0}, Ljava/util/ArrayList;->iterator()Ljava/util/Iterator;
    move-result-object v0
    :label_02dc
    invoke-interface {v0}, Ljava/util/Iterator;->hasNext()Z
    move-result v5
    if-eqz v5, :label_02f5
    invoke-interface {v0}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v5
    check-cast v5, Landroid/util/Pair;
    new-instance v6, Lc96/l;
    iget-object v8, v5, Landroid/util/Pair;->first:Ljava/lang/Object;
    iget-object v5, v5, Landroid/util/Pair;->second:Ljava/lang/Object;
    invoke-direct {v6, v8, v5}, Lc96/l;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V
    invoke-virtual {v1, v6}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    goto :label_02dc
    :label_02f5
    const/16 v21, 0x1
    const/16 v22, 0x0
    const/16 v23, 0x0
    const/16 v24, 0x0
    const/16 v26, 0x1c
    const/16 v27, 0x0
    new-instance v0, Lmg2/t;
    move-object/from16 v19, v0
    move-object/from16 v20, v1
    invoke-direct/range {v19 .. v27}, Lmg2/t;-><init>(Ljava/util/List;IILjava/lang/String;Ljava/lang/String;Lpc5/by2;ILkotlin/jvm/internal/i;)V
    const/4 v1, 0x0
    iput-boolean v1, v0, Lb53/j;->p:Z
    invoke-virtual {v0}, Lb53/j;->q()Ljz5/g;
    move-result-object v0
    new-instance v1, Lcom/tencent/mm/feature/finder/live/o2;
    invoke-direct {v1, v7}, Lcom/tencent/mm/feature/finder/live/o2;-><init>(Lg70/w0;)V
    invoke-static {v0, v1}, Lpp0/u;->T(Lxu5/d;Lr96/l;)Lxu5/d;
    :label_0319
    iget-boolean v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->s:Z
    if-nez v0, :label_033f
    sget-object v0, Le36/t0;->d:Le36/u0;
    const-string v1, "TaskBarReloadData"
    check-cast v0, Le36/t0;
    invoke-virtual {v0, v1}, Le36/t0;->A(Ljava/lang/String;)Z
    const/4 v0, 0x1
    invoke-virtual {v4, v0, v2, v3}, Lcom/tencent/mm/plugin/taskbar/ui/r2;->b(ZJ)V
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a:Lcom/tencent/mm/plugin/taskbar/ui/d2;
    if-eqz v0, :label_033f
    check-cast v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    const-string v1, "MicroMsg.TaskBarView"
    const-string v2, "forceReloadData"
    invoke-static {v1, v2}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->l3:Ljava/lang/Runnable;
    invoke-virtual {v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->removeCallbacks(Ljava/lang/Runnable;)Z
    invoke-virtual {v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->post(Ljava/lang/Runnable;)Z
    :label_033f
    const-string v0, "MicroMsg.TaskBarViewPresenter"
    new-instance v1, Ljava/lang/StringBuilder;
    const-string/jumbo v2, "onStartToPull done "
    invoke-direct {v1, v2}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v2
    sub-long v2, v2, v17
    invoke-virtual {v1, v2, v3}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;
    invoke-virtual {v1}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    invoke-static {v0, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    goto :label_0360
    :label_035a
    move-exception v0
    monitor-exit v4
    throw v0
    :label_035d
    const/4 v1, 0x0
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->F2:Z
    :label_0360
    return-void
    .catchall {:label_003b .. :label_010c} :label_035a
    .catchall {:label_01a5 .. :label_01aa} :label_01f3
.end method

# file_id=7 method_idx=26163 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getAnimationScrollOffset()I"
.method public getAnimationScrollOffset()I
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    iget v0, v0, Lcom/tencent/mm/plugin/taskbar/ui/b0;->R:I
    return v0
.end method

# file_id=7 method_idx=26164 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getBackUpFooterRect()Landroid/graphics/Rect;"
.method public getBackUpFooterRect()Landroid/graphics/Rect;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->h:Landroid/graphics/Rect;
    return-object v0
.end method

# file_id=7 method_idx=26165 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getBackgroundGLSurfaceContainer()Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;"
.method public getBackgroundGLSurfaceContainer()Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->f:Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    return-object v0
.end method

# file_id=7 method_idx=26166 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getBackgroundGLSurfaceView()Landroid/view/View;"
.method public getBackgroundGLSurfaceView()Landroid/view/View;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->f:Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->getDynamicBgSurfaceView()Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;
    move-result-object v0
    return-object v0
.end method

# file_id=7 method_idx=26167 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getBackgroundGradientView()Landroid/view/View;"
.method public getBackgroundGradientView()Landroid/view/View;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->g:Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;
    return-object v0
.end method

# file_id=7 method_idx=26168 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getDesktopContainerView()Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;"
.method public getDesktopContainerView()Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->z:Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;
    return-object v0
.end method

# file_id=7 method_idx=26169 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getExtraBottomHeight()I"
.method public getExtraBottomHeight()I
    .registers 2

    iget v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->I:I
    return v0
.end method

# file_id=7 method_idx=26170 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getRootLayout()Landroid/widget/LinearLayout;"
.method public getRootLayout()Landroid/widget/LinearLayout;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    return-object v0
.end method

# file_id=7 method_idx=26171 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getTaskBarView()Lcom/tencent/mm/plugin/taskbar/ui/u;"
.method public getTaskBarView()Lcom/tencent/mm/plugin/taskbar/ui/u;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    return-object v0
.end method

# file_id=7 method_idx=26172 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getViewHeight()I"
.method public getViewHeight()I
    .registers 2

    iget v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->H:I
    return v0
.end method

# file_id=7 method_idx=26173 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->h(Landroid/content/res/Configuration;)V"
.method public h(Landroid/content/res/Configuration;)V
    .registers 12

    iget v0, v11, Landroid/content/res/Configuration;->orientation:I
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v0
    filled-new-array {v0}, [Ljava/lang/Object;
    move-result-object v0
    const-string v1, "MicroMsg.AppBrandDesktopContainer"
    const-string v2, "AppBrandDesktopContainer onCustomConfigurationChanged newConfig orientation: %d"
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v0, v10, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->M:Ljava/lang/Runnable;
    if-eqz v0, :label_0018
    invoke-virtual {v10, v0}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    :label_0018
    iget-object v0, v10, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    new-instance v9, Ljava/util/ArrayList;
    invoke-direct {v9}, Ljava/util/ArrayList;-><init>()V
    sget-object v1, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    const/4 v1, 0x4
    invoke-static {v1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v1
    invoke-virtual {v9, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v9}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v9}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v2
    const-string v3, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v4, "onCustomConfigurationChanged"
    const-string v5, "(Landroid/content/res/Configuration;)V"
    const-string v6, "android/view/View_EXEC_"
    const-string/jumbo v7, "setVisibility"
    const-string v8, "(I)V"
    move-object v1, v0
    invoke-static/range {v1 .. v8}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    const/4 v8, 0x0
    invoke-virtual {v9, v8}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v1
    check-cast v1, Ljava/lang/Integer;
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I
    move-result v1
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    const-string v2, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v3, "onCustomConfigurationChanged"
    const-string v4, "(Landroid/content/res/Configuration;)V"
    const-string v5, "android/view/View_EXEC_"
    const-string/jumbo v6, "setVisibility"
    const-string v7, "(I)V"
    move-object v1, v0
    invoke-static/range {v1 .. v7}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    new-instance v0, Lcom/tencent/mm/plugin/taskbar/ui/r0;
    invoke-direct {v0, v10}, Lcom/tencent/mm/plugin/taskbar/ui/r0;-><init>(Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;)V
    iput-object v0, v10, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->M:Ljava/lang/Runnable;
    const-wide/16 v1, 0x190
    invoke-virtual {v10, v0, v1, v2}, Landroid/view/View;->postDelayed(Ljava/lang/Runnable;J)Z
    iget-object v0, v10, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    if-eqz v0, :label_00d3
    iget v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->E2:I
    invoke-static {v1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v1
    iget v2, v11, Landroid/content/res/Configuration;->orientation:I
    invoke-static {v2}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v2
    filled-new-array {v1, v2}, [Ljava/lang/Object;
    move-result-object v1
    const-string v2, "MicroMsg.TaskBarView"
    const-string v3, "TaskBarView onCustomConfigurationChanged lastOrientation: %d, orientation: %d"
    invoke-static {v2, v3, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-eqz v1, :label_00a0
    invoke-virtual {v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getViewHeight()I
    move-result v1
    iput v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->B2:I
    invoke-static {v1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v1
    filled-new-array {v1}, [Ljava/lang/Object;
    move-result-object v1
    const-string v3, "TaskBarView onCustomConfigurationChanged fixedViewHeight: %d"
    invoke-static {v2, v3, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_00a0
    iget v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->E2:I
    iget v11, v11, Landroid/content/res/Configuration;->orientation:I
    if-eq v1, v11, :label_00d3
    iput v11, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->E2:I
    iget-object v11, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-eqz v11, :label_00cb
    iget-object v11, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v11, :label_00b5
    invoke-virtual {v11}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->k()Z
    move-result v11
    goto :label_00b6
    :label_00b5
    move v11, v8
    :label_00b6
    if-eqz v11, :label_00cb
    const-string/jumbo v11, "onCustomConfigurationChanged closeHeader"
    invoke-static {v2, v11}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v11, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    iget-object v11, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v11, :label_00d3
    const/4 v0, 0x1
    const-wide/16 v1, 0x0
    invoke-virtual {v11, v1, v2, v8, v0}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->d(JIZ)V
    goto :label_00d3
    :label_00cb
    iget-object v11, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->l3:Ljava/lang/Runnable;
    invoke-virtual {v0, v11}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->removeCallbacks(Ljava/lang/Runnable;)Z
    invoke-virtual {v0, v11}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->post(Ljava/lang/Runnable;)Z
    :label_00d3
    return-void
.end method

# file_id=7 method_idx=26174 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i()V"
.method public i()V
    .registers 6

    const-string v0, "MicroMsg.AppBrandDesktopContainer"
    const-string/jumbo v1, "onDestroy"
    invoke-static {v0, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    const/4 v1, 0x0
    if-eqz v0, :label_0044
    const-string v2, "MicroMsg.TaskBarView"
    const-string v3, "TaskBarView onDestroy %d"
    invoke-virtual {v0}, Ljava/lang/Object;->hashCode()I
    move-result v4
    invoke-static {v4}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v4
    filled-new-array {v4}, [Ljava/lang/Object;
    move-result-object v4
    invoke-static {v2, v3, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->m2:Lcom/tencent/mm/plugin/taskbar/ui/r2;
    iput-object v1, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a:Lcom/tencent/mm/plugin/taskbar/ui/d2;
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->a3:Lcom/tencent/mm/sdk/event/IListener;
    invoke-virtual {v2}, Lcom/tencent/mm/sdk/event/IListener;->dead()V
    :label_0029
    monitor-enter v0
    :label_002a
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->n2:Lcom/tencent/mm/sdk/platformtools/q3;
    if-eqz v2, :label_0031
    invoke-virtual {v2, v1}, Lcom/tencent/mm/sdk/platformtools/q3;->removeCallbacksAndMessages(Ljava/lang/Object;)V
    :label_0031
    iput-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->n2:Lcom/tencent/mm/sdk/platformtools/q3;
    monitor-exit v0
    goto :label_0044
    :label_0035
    move-exception v2
    monitor-exit v0
    :label_0037
    throw v2
    :label_0038
    move-exception v0
    const-string v2, "MicroMsg.TaskBarView"
    const-string/jumbo v3, "onDestroy exception"
    const/4 v4, 0x0
    new-array v4, v4, [Ljava/lang/Object;
    invoke-static {v2, v0, v3, v4}, Lcom/tencent/mars/xlog/Log;->printErrStackTrace(Ljava/lang/String;Ljava/lang/Throwable;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_0044
    iget-object v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->N:Lcom/tencent/mm/sdk/event/IListener;
    if-eqz v0, :label_004b
    invoke-virtual {v0}, Lcom/tencent/mm/sdk/event/IListener;->dead()V
    :label_004b
    iget-object v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->M:Ljava/lang/Runnable;
    if-eqz v0, :label_0054
    invoke-virtual {v5, v0}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    iput-object v1, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->M:Ljava/lang/Runnable;
    :label_0054
    iget-object v0, v5, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->f:Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    if-eqz v0, :label_0074
    const-string/jumbo v2, "release"
    const-string v3, "MicroMsg.DynamicBgContainer."
    invoke-static {v3, v2}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    const/4 v2, 0x1
    iput-boolean v2, v0, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->d:Z
    iget-object v2, v0, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->e:Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;
    if-eqz v2, :label_0074
    const-string/jumbo v2, "removed"
    invoke-static {v3, v2}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v2, v0, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->e:Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;
    invoke-virtual {v0, v2}, Landroid/view/ViewGroup;->removeView(Landroid/view/View;)V
    iput-object v1, v0, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->e:Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;
    :label_0074
    return-void
    .catch Ljava/lang/Exception; {:label_0029 .. :label_002a} :label_0038
    .catchall {:label_002a .. :label_0037} :label_0035
    .catch Ljava/lang/Exception; {:label_0037 .. :label_0038} :label_0038
.end method

# file_id=7 method_idx=26175 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->k()V"
.method public k()V
    .registers 10

    iget-object v0, v9, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    if-eqz v0, :label_008e
    const/4 v1, 0x1
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->M2:Z
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->G2:Z
    invoke-static {v2}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v2
    iget-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->O2:Z
    invoke-static {v3}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v3
    filled-new-array {v2, v3}, [Ljava/lang/Object;
    move-result-object v2
    const-string v3, "MicroMsg.TaskBarView"
    const-string/jumbo v4, "onPause isHeaderOpen: %b, needProcess: %b"
    invoke-static {v3, v4, v2}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->G2:Z
    if-eqz v2, :label_002c
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->O2:Z
    if-eqz v2, :label_002c
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->P2:Z
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->z1()V
    :label_002c
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->R2:Z
    const/4 v3, 0x0
    if-eqz v2, :label_0044
    iput-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->R2:Z
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-eqz v2, :label_0044
    iget v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->T2:I
    iget-object v2, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v2, :label_0042
    const-wide/16 v5, 0x3e8
    invoke-virtual {v2, v5, v6, v4, v3}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->d(JIZ)V
    :label_0042
    iput v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->T2:I
    :label_0044
    iget-object v0, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->m2:Lcom/tencent/mm/plugin/taskbar/ui/r2;
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a:Lcom/tencent/mm/plugin/taskbar/ui/d2;
    if-eqz v2, :label_0051
    check-cast v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    iget-boolean v2, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->G2:Z
    if-ne v2, v1, :label_0051
    goto :label_0052
    :label_0051
    move v1, v3
    :label_0052
    if-eqz v1, :label_007f
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v1
    iget-wide v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/r2;->u:J
    cmp-long v5, v1, v3
    if-ltz v5, :label_0065
    iget-wide v5, v0, Lcom/tencent/mm/plugin/taskbar/ui/r2;->v:J
    sub-long v7, v1, v3
    add-long/2addr v5, v7
    iput-wide v5, v0, Lcom/tencent/mm/plugin/taskbar/ui/r2;->v:J
    :label_0065
    invoke-static {v3, v4}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v3
    iget-wide v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/r2;->v:J
    invoke-static {v4, v5}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v0
    invoke-static {v1, v2}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v1
    filled-new-array {v3, v0, v1}, [Ljava/lang/Object;
    move-result-object v0
    const-string v1, "MicroMsg.TaskBarViewPresenter"
    const-string/jumbo v2, "onPause lastStartTime:%d,duration:%d,currentTime:%d"
    invoke-static {v1, v2, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_007f
    const-class v0, Lew/z;
    invoke-static {v0}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v0
    check-cast v0, Lew/z;
    check-cast v0, Ldw/b;
    invoke-virtual {v0}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    sget-object v0, Ldu1/q;->a:Ldu1/q;
    :label_008e
    return-void
.end method

# file_id=7 method_idx=26176 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->l()V"
.method public l()V
    .registers 10

    invoke-virtual {v9}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o()V
    iget-object v0, v9, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    if-eqz v0, :label_0148
    const/4 v1, 0x0
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->M2:Z
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->N2:Z
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->L2:Z
    iget-boolean v2, v0, Landroidx/recyclerview/widget/RecyclerView;->C:Z
    if-eqz v2, :label_0015
    invoke-virtual {v0, v1}, Landroidx/recyclerview/widget/RecyclerView;->setLayoutFrozen(Z)V
    :label_0015
    const-string v2, "MicroMsg.TaskBarView"
    const-string/jumbo v3, "onResume isHeaderOpen: %b, needProcessSurfaceWhenResumed: %b, needCloseWhenPaused: %b"
    iget-boolean v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->G2:Z
    invoke-static {v4}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v4
    iget-boolean v5, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->P2:Z
    invoke-static {v5}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v5
    iget-boolean v6, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Q2:Z
    invoke-static {v6}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v6
    filled-new-array {v4, v5, v6}, [Ljava/lang/Object;
    move-result-object v4
    invoke-static {v2, v3, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->G2:Z
    const/4 v3, 0x1
    if-eqz v2, :label_00b9
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->P2:Z
    if-eqz v2, :label_00b9
    invoke-static {}, Lto4/j0;->b()Z
    move-result v2
    if-eqz v2, :label_00b5
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-eqz v2, :label_00b5
    iget-object v2, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v2, :label_004f
    invoke-virtual {v2}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->k()Z
    move-result v2
    goto :label_0050
    :label_004f
    move v2, v1
    :label_0050
    if-eqz v2, :label_00b5
    const-string v2, "MicroMsg.TaskBarView"
    const-string/jumbo v4, "switchToDynamicBackgroundView"
    invoke-static {v2, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    invoke-virtual {v2}, Landroid/view/View;->getParent()Landroid/view/ViewParent;
    move-result-object v2
    check-cast v2, Landroid/view/View;
    iget-object v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->q2:Landroid/content/Context;
    invoke-virtual {v4}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
    move-result-object v4
    const v5, 0x7f060b5d
    invoke-virtual {v4, v5}, Landroid/content/res/Resources;->getColor(I)I
    move-result v4
    invoke-virtual {v2, v4}, Landroid/view/View;->setBackgroundColor(I)V
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    invoke-virtual {v2}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->getBackgroundGLSurfaceContainer()Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    move-result-object v2
    if-eqz v2, :label_00b5
    iget-boolean v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Y2:Z
    if-eqz v4, :label_00b5
    monitor-enter v2
    :label_007f
    const-string v4, "MicroMsg.DynamicBgContainer."
    const-string/jumbo v5, "resume"
    invoke-static {v4, v5}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v2}, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->getGradientBgView()Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;
    move-result-object v4
    if-nez v4, :label_008e
    goto :label_0091
    :label_008e
    invoke-virtual {v4, v1}, Landroid/view/View;->setVisibility(I)V
    :label_0091
    invoke-virtual {v2}, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->getGradientBgView()Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;
    move-result-object v4
    if-nez v4, :label_0098
    goto :label_009d
    :label_0098
    const/high16 v5, 0x3f800000
    invoke-virtual {v4, v5}, Landroid/view/View;->setAlpha(F)V
    :label_009d
    iget-object v4, v2, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->e:Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;
    if-eqz v4, :label_00a4
    invoke-virtual {v4}, Lcom/tencent/mm/dynamicbackground/view/DynamicBackgroundGLSurfaceView;->c()V
    :label_00a4
    new-instance v4, Ltq3/a;
    invoke-direct {v4, v2}, Ltq3/a;-><init>(Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;)V
    const-wide/16 v5, 0x64
    invoke-virtual {v2, v4, v5, v6}, Landroid/view/View;->postDelayed(Ljava/lang/Runnable;J)Z
    :label_00ae
    monitor-exit v2
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Y2:Z
    goto :label_00b5
    :label_00b2
    move-exception v0
    monitor-exit v2
    throw v0
    :label_00b5
    iput-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->O2:Z
    iput-boolean v3, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->P2:Z
    :label_00b9
    iget-boolean v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Q2:Z
    if-eqz v2, :label_00d4
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->p2:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;
    if-eqz v2, :label_00d4
    iget-boolean v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->G2:Z
    if-eqz v4, :label_00d0
    iget v4, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->T2:I
    iget-object v2, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v2, :label_00d0
    const-wide/16 v5, 0x0
    invoke-virtual {v2, v5, v6, v4, v3}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->d(JIZ)V
    :label_00d0
    iput v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->T2:I
    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->Q2:Z
    :label_00d4
    iget-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->m2:Lcom/tencent/mm/plugin/taskbar/ui/r2;
    if-eqz v2, :label_0140
    invoke-virtual {v2}, Lcom/tencent/mm/plugin/taskbar/ui/r2;->n()V
    iget-object v4, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->a:Lcom/tencent/mm/plugin/taskbar/ui/d2;
    if-eqz v4, :label_00e7
    check-cast v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    iget-boolean v4, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->G2:Z
    if-ne v4, v3, :label_00e7
    move v4, v3
    goto :label_00e8
    :label_00e7
    move v4, v1
    :label_00e8
    if-eqz v4, :label_0112
    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J
    move-result-wide v4
    iget-wide v6, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->u:J
    cmp-long v6, v4, v6
    if-ltz v6, :label_00f6
    iput-wide v4, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->u:J
    :label_00f6
    iget-wide v6, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->u:J
    invoke-static {v6, v7}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v6
    iget-wide v7, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->v:J
    invoke-static {v7, v8}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v7
    invoke-static {v4, v5}, Ljava/lang/Long;->valueOf(J)Ljava/lang/Long;
    move-result-object v4
    filled-new-array {v6, v7, v4}, [Ljava/lang/Object;
    move-result-object v4
    const-string v5, "MicroMsg.TaskBarViewPresenter"
    const-string/jumbo v6, "onResume lastStartTime:%d,duration:%d,currentTime:%d"
    invoke-static {v5, v6, v4}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_0112
    const-class v4, Lew/z;
    invoke-static {v4}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v4
    check-cast v4, Lew/z;
    check-cast v4, Ldw/b;
    invoke-virtual {v4}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    sget-boolean v4, Ldu1/q;->c:Z
    if-eqz v4, :label_012a
    sget-object v4, Ldu1/q;->b:Lfu1/l1;
    if-eqz v4, :label_012a
    invoke-interface {v4}, Lfu1/l1;->onResume()V
    :label_012a
    iget v4, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->p:I
    if-nez v4, :label_012f
    move v1, v3
    :label_012f
    if-eqz v1, :label_0140
    iget v1, v2, Lcom/tencent/mm/plugin/taskbar/ui/r2;->k:I
    if-ne v1, v3, :label_0140
    sget-object v1, Le36/t0;->d:Le36/u0;
    sget-object v2, Lcom/tencent/mm/plugin/taskbar/ui/j2;->d:Lcom/tencent/mm/plugin/taskbar/ui/j2;
    const-wide/16 v3, 0x3e8
    check-cast v1, Le36/t0;
    invoke-virtual {v1, v2, v3, v4}, Le36/t0;->k(Ljava/lang/Runnable;J)Lq36/c;
    :label_0140
    iget-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->k3:Ljava/lang/Runnable;
    invoke-virtual {v0, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->post(Ljava/lang/Runnable;)Z
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;->o1()V
    :label_0148
    invoke-virtual {v9}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->b()V
    return-void
    .catchall {:label_007f .. :label_00ae} :label_00b2
.end method

# file_id=7 method_idx=26177 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->m(FII)V"
.method public m(FII)V
    .registers 6

    iget-boolean v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->K:Z
    const/16 v0, 0xa
    if-nez v3, :label_000c
    if-gt v4, v0, :label_000b
    const/4 v3, 0x1
    iput-boolean v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->K:Z
    :label_000b
    return-void
    :label_000c
    iget-object v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    if-eqz v3, :label_004c
    if-gt v4, v0, :label_0013
    return-void
    :label_0013
    invoke-virtual {v2}, Landroid/view/View;->getMeasuredHeight()I
    move-result v0
    invoke-virtual {v2}, Landroid/view/View;->getBottom()I
    move-result v1
    sub-int/2addr v0, v1
    int-to-float v0, v0
    invoke-virtual {v3, v0}, Landroid/view/View;->setTranslationY(F)V
    int-to-float v3, v4
    const/high16 v0, 0x3f800000
    mul-float/2addr v3, v0
    int-to-float v1, v5
    div-float/2addr v3, v1
    const v1, 0x3ecccccc
    mul-float/2addr v3, v1
    const v1, 0x3f19999a
    add-float/2addr v3, v1
    invoke-static {v3, v0}, Ljava/lang/Math;->min(FF)F
    move-result v3
    invoke-static {v3, v1}, Ljava/lang/Math;->max(FF)F
    move-result v3
    iget-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    invoke-virtual {v0, v3}, Landroid/view/View;->setScaleX(F)V
    iget-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    invoke-virtual {v0, v3}, Landroid/view/View;->setScaleY(F)V
    iget-object v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    if-eqz v3, :label_0047
    invoke-virtual {v3}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    :label_0047
    if-lt v4, v5, :label_004c
    const/4 v3, 0x0
    iput-boolean v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->K:Z
    :label_004c
    return-void
.end method

# file_id=7 method_idx=26178 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->n()V"
.method public n()V
    .registers 12

    iget-object v0, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->r:Lcom/tencent/mm/ui/widget/imageview/WeImageView;
    const/16 v1, 0x8
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    iget-object v0, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->v:Landroid/view/View;
    new-instance v10, Ljava/util/ArrayList;
    invoke-direct {v10}, Ljava/util/ArrayList;-><init>()V
    sget-object v2, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    invoke-static {v1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v1
    invoke-virtual {v10, v1}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v10}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v10}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v3
    const-string v4, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v5, "setHideSearchIcon"
    const-string v6, "()V"
    const-string v7, "android/view/View_EXEC_"
    const-string/jumbo v8, "setVisibility"
    const-string v9, "(I)V"
    move-object v2, v0
    invoke-static/range {v2 .. v9}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    const/4 v1, 0x0
    invoke-virtual {v10, v1}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v1
    check-cast v1, Ljava/lang/Integer;
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I
    move-result v1
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    const-string v3, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v4, "setHideSearchIcon"
    const-string v5, "()V"
    const-string v6, "android/view/View_EXEC_"
    const-string/jumbo v7, "setVisibility"
    const-string v8, "(I)V"
    invoke-static/range {v2 .. v8}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    return-void
.end method

# file_id=7 method_idx=26179 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o()V"
.method public o()V
    .registers 13

    iget-object v0, v12, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->E:Lcom/tencent/mm/ui/MMFragmentActivity;
    if-nez v0, :label_0005
    return-void
    :label_0005
    const-string v1, "MicroMsg.TaskBarUIUtils"
    new-instance v2, Landroid/util/Pair;
    const/4 v3, 0x0
    invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v4
    invoke-direct {v2, v4, v4}, Landroid/util/Pair;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V
    if-eqz v0, :label_00b7
    invoke-static {}, Lcom/tencent/mm/sdk/platformtools/x3;->e()Z
    move-result v5
    if-nez v5, :label_001b
    goto/16 :label_00b7
    :label_001b
    invoke-virtual {v0}, Lcom/tencent/mm/ui/MMFragmentActivity;->getWindowManager()Landroid/view/WindowManager;
    move-result-object v5
    invoke-interface {v5}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;
    move-result-object v5
    invoke-virtual {v5}, Landroid/view/Display;->getRotation()I
    move-result v5
    if-eqz v5, :label_00b7
    const/4 v6, 0x2
    if-ne v5, v6, :label_002e
    goto/16 :label_00b7
    :label_002e
    sget v7, Landroid/os/Build$VERSION;->SDK_INT:I
    const/16 v8, 0x1c
    const/4 v9, 0x1
    if-lt v7, v8, :label_007f
    invoke-virtual {v0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
    move-result-object v7
    invoke-virtual {v7}, Landroid/view/Window;->getDecorView()Landroid/view/View;
    move-result-object v7
    invoke-virtual {v7}, Landroid/view/View;->getRootWindowInsets()Landroid/view/WindowInsets;
    move-result-object v7
    if-eqz v7, :label_007f
    invoke-virtual {v7}, Landroid/view/WindowInsets;->getDisplayCutout()Landroid/view/DisplayCutout;
    move-result-object v8
    if-eqz v8, :label_007f
    invoke-virtual {v7}, Landroid/view/WindowInsets;->getDisplayCutout()Landroid/view/DisplayCutout;
    move-result-object v0
    const-string v4, "getLeftRightSafeInsets from insets %d %d"
    new-array v5, v6, [Ljava/lang/Object;
    invoke-virtual {v0}, Landroid/view/DisplayCutout;->getSafeInsetLeft()I
    move-result v6
    invoke-static {v6}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v6
    aput-object v6, v5, v3
    invoke-virtual {v0}, Landroid/view/DisplayCutout;->getSafeInsetRight()I
    move-result v6
    invoke-static {v6}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v6
    aput-object v6, v5, v9
    invoke-static {v1, v4, v5}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    new-instance v4, Landroid/util/Pair;
    invoke-virtual {v0}, Landroid/view/DisplayCutout;->getSafeInsetLeft()I
    move-result v5
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v5
    invoke-virtual {v0}, Landroid/view/DisplayCutout;->getSafeInsetRight()I
    move-result v0
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v0
    invoke-direct {v4, v5, v0}, Landroid/util/Pair;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V
    move-object v2, v4
    goto :label_00b7
    :label_007f
    invoke-static {v0}, Lcom/tencent/mm/ui/gk;->q(Landroid/content/Context;)I
    move-result v0
    const-string v7, "getLeftRightSafeInsets from statusbar %d %d"
    new-array v6, v6, [Ljava/lang/Object;
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v8
    aput-object v8, v6, v3
    invoke-static {v5}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v8
    aput-object v8, v6, v9
    invoke-static {v1, v7, v6}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    if-ne v5, v9, :label_00a2
    new-instance v5, Landroid/util/Pair;
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v0
    invoke-direct {v5, v0, v4}, Landroid/util/Pair;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V
    goto :label_00ab
    :label_00a2
    new-instance v5, Landroid/util/Pair;
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v0
    invoke-direct {v5, v4, v0}, Landroid/util/Pair;-><init>(Ljava/lang/Object;Ljava/lang/Object;)V
    :label_00ab
    move-object v2, v5
    goto :label_00b7
    :label_00ad
    move-exception v0
    const-string v4, "getSafeInsetsFailed"
    filled-new-array {v0}, [Ljava/lang/Object;
    move-result-object v0
    invoke-static {v1, v4, v0}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_00b7
    iget-object v0, v12, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->p:Landroid/view/View;
    invoke-virtual {v0}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;
    move-result-object v0
    check-cast v0, Landroid/widget/FrameLayout$LayoutParams;
    iget-object v1, v2, Landroid/util/Pair;->first:Ljava/lang/Object;
    check-cast v1, Ljava/lang/Integer;
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I
    move-result v1
    iget-object v2, v2, Landroid/util/Pair;->second:Ljava/lang/Object;
    check-cast v2, Ljava/lang/Integer;
    invoke-virtual {v2}, Ljava/lang/Integer;->intValue()I
    move-result v2
    invoke-virtual {v0, v1, v3, v2, v3}, Landroid/view/ViewGroup$MarginLayoutParams;->setMargins(IIII)V
    iget-object v0, v12, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    invoke-virtual {v0}, Landroid/view/View;->requestLayout()V
    iget-object v0, v12, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    new-instance v1, Ljava/util/ArrayList;
    invoke-direct {v1}, Ljava/util/ArrayList;-><init>()V
    sget-object v2, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v2
    invoke-virtual {v1, v2}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v1}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v1}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v5
    const-string v6, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v7, "updateActionBarSafeArea"
    const-string v8, "()V"
    const-string v9, "android/view/View_EXEC_"
    const-string/jumbo v10, "setVisibility"
    const-string v11, "(I)V"
    move-object v4, v0
    invoke-static/range {v4 .. v11}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v1, v3}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v1
    check-cast v1, Ljava/lang/Integer;
    invoke-virtual {v1}, Ljava/lang/Integer;->intValue()I
    move-result v1
    invoke-virtual {v0, v1}, Landroid/view/View;->setVisibility(I)V
    const-string v5, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v6, "updateActionBarSafeArea"
    const-string v7, "()V"
    const-string v8, "android/view/View_EXEC_"
    const-string/jumbo v9, "setVisibility"
    const-string v10, "(I)V"
    move-object v4, v0
    invoke-static/range {v4 .. v10}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    return-void
    .catch Ljava/lang/Exception; {:label_001b .. :label_00ab} :label_00ad
.end method

# file_id=7 method_idx=26180 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->onAttachedToWindow()V"
.method public onAttachedToWindow()V
    .registers 5

    invoke-super {v4}, Landroid/view/View;->onAttachedToWindow()V
    const-string v0, "desktopContainer onAttachedToWindow"
    const-string v1, "MicroMsg.AppBrandDesktopContainer"
    invoke-static {v1, v0}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->N:Lcom/tencent/mm/sdk/event/IListener;
    if-eqz v0, :label_0011
    invoke-virtual {v0}, Lcom/tencent/mm/sdk/event/IListener;->alive()V
    :label_0011
    new-instance v0, Lcom/tencent/mm/autogen/events/GetMainTabUnReadCountEvent;
    invoke-direct {v0}, Lcom/tencent/mm/autogen/events/GetMainTabUnReadCountEvent;-><init>()V
    invoke-virtual {v0}, Lcom/tencent/mm/sdk/event/IEvent;->e()Z
    iget-object v0, v0, Lcom/tencent/mm/autogen/events/GetMainTabUnReadCountEvent;->g:Lfm/mg;
    iget v2, v0, Lfm/mg;->a:I
    invoke-static {v2}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v2
    filled-new-array {v2}, [Ljava/lang/Object;
    move-result-object v2
    const-string/jumbo v3, "updateUnReadCount unReadCount: %d"
    invoke-static {v1, v3, v2}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    invoke-virtual {v4}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v1
    invoke-virtual {v1}, Landroid/content/Context;->getResources()Landroid/content/res/Resources;
    move-result-object v1
    const v2, 0x7f1004a8
    invoke-virtual {v1, v2}, Landroid/content/res/Resources;->getString(I)Ljava/lang/String;
    move-result-object v1
    iget v2, v0, Lfm/mg;->a:I
    if-lez v2, :label_006e
    iget-boolean v2, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->L:Z
    if-nez v2, :label_0053
    new-instance v2, Ljava/lang/StringBuilder;
    invoke-direct {v2}, Ljava/lang/StringBuilder;-><init>()V
    invoke-virtual {v2, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v1, " "
    invoke-virtual {v2, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    :label_0053
    new-instance v2, Ljava/lang/StringBuilder;
    invoke-direct {v2}, Ljava/lang/StringBuilder;-><init>()V
    invoke-virtual {v2, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    const-string v1, "("
    invoke-virtual {v2, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v0, v0, Lfm/mg;->a:I
    invoke-virtual {v2, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v0, ")"
    invoke-virtual {v2, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v2}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v1
    :label_006e
    invoke-direct {v4, v1}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setActionBarTitle(Ljava/lang/String;)V
    return-void
.end method

# file_id=7 method_idx=26181 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->onDetachedFromWindow()V"
.method public onDetachedFromWindow()V
    .registers 3

    invoke-super {v2}, Landroid/view/View;->onDetachedFromWindow()V
    const-string v0, "MicroMsg.AppBrandDesktopContainer"
    const-string v1, "desktopContainer onDetachedFromWindow"
    invoke-static {v0, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->N:Lcom/tencent/mm/sdk/event/IListener;
    if-eqz v0, :label_0011
    invoke-virtual {v0}, Lcom/tencent/mm/sdk/event/IListener;->dead()V
    :label_0011
    return-void
.end method

# file_id=7 method_idx=26182 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->onMeasure(II)V"
.method public onMeasure(II)V
    .registers 5

    invoke-virtual {v2}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v4
    invoke-virtual {v4}, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;
    move-result-object v4
    iget v4, v4, Landroid/content/res/Configuration;->orientation:I
    invoke-virtual {v2}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v4
    invoke-virtual {v4}, Landroid/content/res/Resources;->getConfiguration()Landroid/content/res/Configuration;
    move-result-object v4
    iget v4, v4, Landroid/content/res/Configuration;->orientation:I
    iget-boolean v4, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->F:Z
    const/4 v0, 0x0
    const/high16 v1, 0x40000000
    if-eqz v4, :label_0033
    invoke-virtual {v2}, Landroid/view/View;->getParent()Landroid/view/ViewParent;
    move-result-object v4
    check-cast v4, Landroid/view/ViewGroup;
    invoke-virtual {v4}, Landroid/view/View;->getMeasuredHeight()I
    move-result v4
    sub-int/2addr v4, v0
    iget v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->I:I
    sub-int/2addr v4, v0
    iget v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->J:I
    sub-int/2addr v4, v0
    invoke-static {v4, v1}, Landroid/view/View$MeasureSpec;->makeMeasureSpec(II)I
    move-result v0
    iput v4, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->H:I
    goto :label_0037
    :label_0033
    invoke-static {v0, v1}, Landroid/view/View$MeasureSpec;->makeMeasureSpec(II)I
    move-result v0
    :label_0037
    invoke-super {v2, v3, v0}, Landroid/widget/RelativeLayout;->onMeasure(II)V
    invoke-virtual {v2}, Landroid/view/View;->getMeasuredWidth()I
    move-result v3
    iget v4, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->G:I
    if-eq v3, v4, :label_0092
    invoke-virtual {v2}, Landroid/view/View;->getMeasuredWidth()I
    move-result v3
    invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v3
    iget v4, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->G:I
    invoke-static {v4}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v4
    filled-new-array {v3, v4}, [Ljava/lang/Object;
    move-result-object v3
    const-string/jumbo v4, "onMeasure width new: %d, old: %d"
    const-string v0, "MicroMsg.AppBrandDesktopContainer"
    invoke-static {v0, v4, v3}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    invoke-virtual {v2}, Landroid/view/View;->getMeasuredWidth()I
    move-result v3
    iput v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->G:I
    invoke-virtual {v2}, Landroid/view/View;->getMeasuredWidth()I
    move-result v3
    invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v3
    filled-new-array {v3}, [Ljava/lang/Object;
    move-result-object v3
    const-string/jumbo v4, "initViewPivot getMeasuredWidth: %d"
    invoke-static {v0, v4, v3}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    invoke-virtual {v2}, Landroid/view/View;->getMeasuredWidth()I
    move-result v4
    int-to-float v4, v4
    const/high16 v0, 0x40000000
    div-float/2addr v4, v0
    invoke-virtual {v3, v4}, Landroid/view/View;->setPivotX(F)V
    iget-object v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    invoke-virtual {v2}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v4
    invoke-static {v4}, Lcom/tencent/mm/ui/gl;->a(Landroid/content/Context;)I
    move-result v4
    int-to-float v4, v4
    invoke-virtual {v3, v4}, Landroid/view/View;->setPivotY(F)V
    invoke-virtual {v2}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e()V
    :label_0092
    return-void
.end method

# file_id=7 method_idx=26183 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->onTouch(Landroid/view/View;Landroid/view/MotionEvent;)Z"
.method public onTouch(Landroid/view/View;Landroid/view/MotionEvent;)Z
    .registers 10

    const-string v0, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string v1, "android/view/View$OnTouchListener"
    const-string/jumbo v2, "onTouch"
    const-string v3, "(Landroid/view/View;Landroid/view/MotionEvent;)Z"
    new-instance v4, Ljava/util/ArrayList;
    invoke-direct {v4}, Ljava/util/ArrayList;-><init>()V
    invoke-virtual {v4, v8}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-virtual {v4, v9}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-virtual {v4}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v5
    invoke-virtual {v4}, Ljava/util/ArrayList;->clear()V
    move-object v4, v7
    invoke-static/range {v0 .. v5}, Lym0/a;->b(Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/Object;[Ljava/lang/Object;)V
    iget-object v0, v7, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v0, :label_003c
    invoke-virtual {v9}, Landroid/view/MotionEvent;->getAction()I
    move-result v0
    if-eqz v0, :label_0037
    invoke-virtual {v9}, Landroid/view/MotionEvent;->getAction()I
    move-result v0
    const/4 v1, 0x1
    if-eq v0, v1, :label_0037
    invoke-virtual {v9}, Landroid/view/MotionEvent;->getAction()I
    move-result v0
    const/4 v1, 0x3
    if-ne v0, v1, :label_003c
    :label_0037
    iget-object v0, v7, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    invoke-virtual {v0, v8, v9}, Lcom/tencent/mm/plugin/taskbar/ui/b0;->onTouch(Landroid/view/View;Landroid/view/MotionEvent;)Z
    :label_003c
    const-string v3, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string v4, "android/view/View$OnTouchListener"
    const-string/jumbo v5, "onTouch"
    const-string v6, "(Landroid/view/View;Landroid/view/MotionEvent;)Z"
    const/4 v1, 0x0
    move-object v2, v7
    invoke-static/range {v1 .. v6}, Lym0/a;->i(ZLjava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    const/4 v8, 0x0
    return v8
.end method

# file_id=7 method_idx=26184 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->p()V"
.method public final p()V
    .registers 12

    iget-object v0, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    if-eqz v0, :label_00ac
    iget-object v0, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->n:Landroid/view/View;
    if-eqz v0, :label_00ac
    const/4 v1, 0x2
    new-array v1, v1, [I
    invoke-virtual {v0, v1}, Landroid/view/View;->getLocationOnScreen([I)V
    const/4 v0, 0x0
    aget v2, v1, v0
    invoke-static {v2}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v2
    const/4 v3, 0x1
    aget v1, v1, v3
    invoke-static {v1}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v1
    filled-new-array {v2, v1}, [Ljava/lang/Object;
    move-result-object v1
    const-string v2, "MicroMsg.AppBrandDesktopContainer"
    const-string/jumbo v3, "updateFakeActionBarLeftMargin location x: %d, y: %d"
    invoke-static {v2, v3, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->E:Lcom/tencent/mm/ui/MMFragmentActivity;
    invoke-virtual {v1}, Landroid/app/Activity;->isInMultiWindowMode()Z
    move-result v1
    if-eqz v1, :label_00ac
    iget-object v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-virtual {v1}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;
    move-result-object v1
    check-cast v1, Landroid/widget/LinearLayout$LayoutParams;
    invoke-virtual {v11}, Landroid/view/View;->getResources()Landroid/content/res/Resources;
    move-result-object v3
    const v4, 0x7f070050
    invoke-virtual {v3, v4}, Landroid/content/res/Resources;->getDimensionPixelSize(I)I
    move-result v3
    iput v3, v1, Landroid/widget/LinearLayout$LayoutParams;->leftMargin:I
    invoke-static {v3}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v1
    filled-new-array {v1}, [Ljava/lang/Object;
    move-result-object v1
    const-string/jumbo v3, "updateFakeActionBarLeftMargin leftMargin: %d"
    invoke-static {v2, v3, v1}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-object v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-virtual {v1}, Landroid/view/View;->getParent()Landroid/view/ViewParent;
    move-result-object v1
    if-eqz v1, :label_0064
    iget-object v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-virtual {v1}, Landroid/view/View;->getParent()Landroid/view/ViewParent;
    move-result-object v1
    invoke-interface {v1}, Landroid/view/ViewParent;->requestLayout()V
    :label_0064
    iget-object v1, v11, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->o:Landroid/view/View;
    new-instance v10, Ljava/util/ArrayList;
    invoke-direct {v10}, Ljava/util/ArrayList;-><init>()V
    sget-object v2, Lzm0/c;->a:Ljava/lang/ThreadLocal;
    invoke-static {v0}, Ljava/lang/Integer;->valueOf(I)Ljava/lang/Integer;
    move-result-object v2
    invoke-virtual {v10, v2}, Ljava/util/ArrayList;->add(Ljava/lang/Object;)Z
    invoke-static {v10}, Ljava/util/Collections;->reverse(Ljava/util/List;)V
    invoke-virtual {v10}, Ljava/util/ArrayList;->toArray()[Ljava/lang/Object;
    move-result-object v3
    const-string v4, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v5, "updateFakeActionBarLeftMargin"
    const-string v6, "()V"
    const-string v7, "android/view/View_EXEC_"
    const-string/jumbo v8, "setVisibility"
    const-string v9, "(I)V"
    move-object v2, v1
    invoke-static/range {v2 .. v9}, Lym0/a;->d(Ljava/lang/Object;[Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v10, v0}, Ljava/util/ArrayList;->get(I)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Ljava/lang/Integer;
    invoke-virtual {v0}, Ljava/lang/Integer;->intValue()I
    move-result v0
    invoke-virtual {v1, v0}, Landroid/view/View;->setVisibility(I)V
    const-string v3, "com/tencent/mm/plugin/taskbar/ui/TaskBarContainer"
    const-string/jumbo v4, "updateFakeActionBarLeftMargin"
    const-string v5, "()V"
    const-string v6, "android/view/View_EXEC_"
    const-string/jumbo v7, "setVisibility"
    const-string v8, "(I)V"
    move-object v2, v1
    invoke-static/range {v2 .. v8}, Lym0/a;->f(Ljava/lang/Object;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;Ljava/lang/String;)V
    :label_00ac
    return-void
.end method

# file_id=7 method_idx=26185 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q(I)V"
.method public q(I)V
    .registers 4

    iget v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->x:I
    if-eq v0, v3, :label_0022
    iput v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->x:I
    iget-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->i:Landroid/widget/LinearLayout;
    invoke-virtual {v0}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;
    move-result-object v0
    check-cast v0, Landroid/widget/FrameLayout$LayoutParams;
    iput v3, v0, Landroid/widget/FrameLayout$LayoutParams;->topMargin:I
    iget-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->z:Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;
    iget-object v0, v0, Lcom/tencent/mm/plugin/appbrand/widget/desktop/AppBrandDesktopContainerView;->d:Landroid/view/ViewGroup;
    invoke-virtual {v0}, Landroid/view/View;->getLayoutParams()Landroid/view/ViewGroup$LayoutParams;
    move-result-object v0
    const-string/jumbo v1, "null cannot be cast to non-null type android.widget.FrameLayout.LayoutParams"
    invoke-static {v0, v1}, Lkotlin/jvm/internal/o;->f(Ljava/lang/Object;Ljava/lang/String;)V
    check-cast v0, Landroid/widget/FrameLayout$LayoutParams;
    iput v3, v0, Landroid/widget/FrameLayout$LayoutParams;->topMargin:I
    :label_0022
    return-void
.end method

# file_id=7 method_idx=26186 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setActionBar(Landroid/view/View;)V"
.method public setActionBar(Landroid/view/View;)V
    .registers 2

    iput-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->n:Landroid/view/View;
    invoke-virtual {v0}, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->p()V
    return-void
.end method

# file_id=7 method_idx=26187 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setActionBarTitle(Ljava/lang/String;)V"
.method private setActionBarTitle(Ljava/lang/String;)V
    .registers 6

    invoke-static {}, Lgp0/j1;->a()Z
    move-result v0
    if-nez v0, :label_0007
    return-void
    :label_0007
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    if-eqz v0, :label_0075
    const-class v0, Ldh0/x;
    invoke-static {v0}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v0
    check-cast v0, Ldh0/x;
    invoke-virtual {v4}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v1
    invoke-virtual {v4}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v2
    const v3, 0x7f07004a
    invoke-static {v2, v3}, Lke5/a;->h(Landroid/content/Context;I)I
    move-result v2
    check-cast v0, Lch0/e;
    invoke-virtual {v0, v1, v5, v2}, Lch0/e;->lj(Landroid/content/Context;Ljava/lang/CharSequence;I)Landroid/text/SpannableString;
    move-result-object v5
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-virtual {v0, v5}, Landroid/widget/TextView;->setText(Ljava/lang/CharSequence;)V
    invoke-virtual {v4}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v5
    const v0, 0x7f070025
    invoke-static {v5, v0}, Lke5/a;->f(Landroid/content/Context;I)I
    move-result v5
    int-to-float v5, v5
    invoke-virtual {v4}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v0
    invoke-static {v0}, Lke5/a;->m(Landroid/content/Context;)F
    move-result v0
    mul-float/2addr v5, v0
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-virtual {v0}, Landroid/widget/TextView;->getTextSize()F
    move-result v0
    cmpl-float v0, v0, v5
    if-eqz v0, :label_0052
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    const/4 v1, 0x0
    invoke-virtual {v0, v1, v5}, Landroid/widget/TextView;->setTextSize(IF)V
    :label_0052
    iget-object v5, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-virtual {v5}, Landroid/widget/TextView;->getPaint()Landroid/text/TextPaint;
    move-result-object v5
    const v0, 0x3f4ccccd
    invoke-static {v5, v0}, Lcom/tencent/mm/ui/gk;->w0(Landroid/graphics/Paint;F)V
    const-class v5, Lsh0/l0;
    invoke-static {v5}, Lph5/n0;->c(Ljava/lang/Class;)Lph5/m;
    move-result-object v5
    check-cast v5, Lsh0/l0;
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->q:Landroid/widget/TextView;
    invoke-static {}, Lzr1/a;->a()Ljava/lang/String;
    move-result-object v1
    sget-object v2, Lop4/c;->n:Lop4/c;
    sget-object v3, Lop4/d;->e:Lop4/d;
    check-cast v5, Lrh0/k1;
    invoke-virtual {v5, v0, v1, v2, v3}, Lrh0/k1;->wj(Landroid/widget/TextView;Ljava/lang/String;Lop4/c;Lop4/d;)V
    :label_0075
    return-void
.end method

# file_id=7 method_idx=26188 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setActivity(Lcom/tencent/mm/ui/MMFragmentActivity;)V"
.method public setActivity(Lcom/tencent/mm/ui/MMFragmentActivity;)V
    .registers 2

    iput-object v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->E:Lcom/tencent/mm/ui/MMFragmentActivity;
    return-void
.end method

# file_id=7 method_idx=26189 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setAnimController(Lcom/tencent/mm/plugin/taskbar/ui/r;)V"
.method public setAnimController(Lcom/tencent/mm/plugin/taskbar/ui/r;)V
    .registers 4

    check-cast v3, Lcom/tencent/mm/plugin/taskbar/ui/b0;
    iput-object v3, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    iget-object v0, v2, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->e:Lcom/tencent/mm/plugin/taskbar/ui/TaskBarView;
    if-eqz v0, :label_0017
    if-eqz v3, :label_0017
    iget-object v3, v3, Lcom/tencent/mm/plugin/taskbar/ui/b0;->o:Ljava/util/List;
    check-cast v3, Ljava/util/LinkedList;
    invoke-virtual {v3, v0}, Ljava/util/LinkedList;->contains(Ljava/lang/Object;)Z
    move-result v1
    if-nez v1, :label_0017
    invoke-interface {v3, v0}, Ljava/util/List;->add(Ljava/lang/Object;)Z
    :label_0017
    return-void
.end method

# file_id=7 method_idx=26190 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setDynamicBackgroundView(Landroid/view/View;)V"
.method public setDynamicBackgroundView(Landroid/view/View;)V
    .registers 6

    check-cast v5, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    iget-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->g:Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;
    iput-object v5, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->f:Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    iput-object v0, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->g:Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;
    iget-object v1, v4, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v1, :label_001b
    const-string v2, "MicroMsg.TaskBarAnimController"
    const-string/jumbo v3, "setBackgroundView"
    invoke-static {v2, v3}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iput-object v5, v1, Lcom/tencent/mm/plugin/taskbar/ui/b0;->q:Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;
    iput-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/b0;->u:Landroid/view/View;
    invoke-virtual {v5, v0}, Lcom/tencent/mm/plugin/multitask/ui/bg/DynamicBgContainer;->setGradientBgView(Lcom/tencent/mm/dynamicbackground/view/GradientColorBackgroundView;)V
    :label_001b
    return-void
.end method

# file_id=7 method_idx=26191 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setExtraBottomHeight(I)V"
.method public setExtraBottomHeight(I)V
    .registers 2

    iput v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->I:I
    return-void
.end method

# file_id=7 method_idx=26192 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setFixedHeight(Z)V"
.method public setFixedHeight(Z)V
    .registers 2

    iput-boolean v1, v0, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->F:Z
    return-void
.end method

# file_id=7 method_idx=26193 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->setFoldBanner(Landroid/view/View;)V"
.method public setFoldBanner(Landroid/view/View;)V
    .registers 3

    iget-object v0, v1, Lcom/tencent/mm/plugin/taskbar/ui/TaskBarContainer;->d:Lcom/tencent/mm/plugin/taskbar/ui/b0;
    if-eqz v0, :label_0006
    iput-object v2, v0, Lcom/tencent/mm/plugin/taskbar/ui/b0;->v:Landroid/view/View;
    :label_0006
    return-void
.end method
