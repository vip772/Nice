# file_id=14 method_idx=34853 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;)V"
.method public constructor <init>(Landroid/content/Context;)V
    .registers 9

    const-string v0, "context"
    invoke-static {v8, v0}, Lkotlin/jvm/internal/o;->h(Ljava/lang/Object;Ljava/lang/String;)V
    const/4 v3, 0x0
    const/4 v4, 0x0
    const/4 v5, 0x6
    const/4 v6, 0x0
    move-object v1, v7
    move-object v2, v8
    invoke-direct/range {v1 .. v6}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;IILkotlin/jvm/internal/i;)V
    return-void
.end method

# file_id=14 method_idx=34854 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V"
.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    .registers 10

    const-string v0, "context"
    invoke-static {v8, v0}, Lkotlin/jvm/internal/o;->h(Ljava/lang/Object;Ljava/lang/String;)V
    const/4 v4, 0x0
    const/4 v5, 0x4
    const/4 v6, 0x0
    move-object v1, v7
    move-object v2, v8
    move-object v3, v9
    invoke-direct/range {v1 .. v6}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;IILkotlin/jvm/internal/i;)V
    return-void
.end method

# file_id=14 method_idx=34855 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V"
.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    .registers 4

    const-string v2, "context"
    invoke-static {v1, v2}, Lkotlin/jvm/internal/o;->h(Ljava/lang/Object;Ljava/lang/String;)V
    const/4 v2, 0x0
    invoke-direct {v0, v1, v2}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    sget-object v1, Le3/d;->e:Le3/d;
    iput-object v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    sget-object v1, Lnt5/r;->e:Lnt5/r;
    iput-object v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->D:Lnt5/r;
    sget-object v1, Lnt5/q;->e:Lnt5/q;
    iput-object v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->E:Lnt5/q;
    new-instance v1, Ljava/util/WeakHashMap;
    invoke-direct {v1}, Ljava/util/WeakHashMap;-><init>()V
    iput-object v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->G:Ljava/util/WeakHashMap;
    new-instance v1, Ljava/util/WeakHashMap;
    invoke-direct {v1}, Ljava/util/WeakHashMap;-><init>()V
    iput-object v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->H:Ljava/util/WeakHashMap;
    sget-object v1, Lnt5/q;->f:Lnt5/q;
    iput-object v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->J:Lnt5/q;
    new-instance v1, Lnt5/t;
    invoke-direct {v1, v0}, Lnt5/t;-><init>(Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;)V
    invoke-static {v1}, Lc96/h;->b(Lr96/a;)Lc96/g;
    move-result-object v1
    iput-object v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->K:Lc96/g;
    return-void
.end method

# file_id=14 method_idx=34856 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;IILkotlin/jvm/internal/i;)V"
.method public synthetic constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;IILkotlin/jvm/internal/i;)V
    .registers 6

    and-int/lit8 v5, v4, 0x2
    if-eqz v5, :label_0005
    const/4 v2, 0x0
    :label_0005
    and-int/lit8 v4, v4, 0x4
    if-eqz v4, :label_000a
    const/4 v3, 0x0
    :label_000a
    invoke-direct {v0, v1, v2, v3}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;I)V
    return-void
.end method

# file_id=14 method_idx=34857 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->K(I)V"
.method public K(I)V
    .registers 5

    iget v4, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    iget v0, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->w:I
    iget v1, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->x:I
    iget-object v2, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    invoke-virtual {v3, v4, v0, v1, v2}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->V(IIILe3/d;)V
    return-void
.end method

# file_id=14 method_idx=34858 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->U(Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;)Lnt5/o4;"
.method public static final synthetic U(Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;)Lnt5/o4;
    .registers 1

    invoke-direct {v0}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getHierarchyAnalyzer()Lnt5/o4;
    move-result-object v0
    return-object v0
.end method

# file_id=14 method_idx=34859 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->V(IIILe3/d;)V"
.method public final V(IIILe3/d;)V
    .registers 15

    const-string v0, "applyStatusBarHeight targetPaddingLeft="
    iget-object v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    invoke-virtual {v10, v1}, Landroid/view/View;->getLocationInWindow([I)V
    iget-object v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    const/4 v2, 0x1
    aget v1, v1, v2
    iput v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->t:I
    invoke-static {}, Lcom/tencent/mars/xlog/Log;->getLogLevel()I
    move-result v1
    const/4 v3, 0x0
    if-gt v1, v2, :label_001d
    iget-object v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    aget v1, v1, v3
    iget-object v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    aget v1, v1, v2
    :label_001d
    iget-object v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    aget v1, v1, v2
    invoke-virtual {v10, v1}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->N(I)I
    move-result v1
    int-to-double v4, v11
    int-to-double v6, v1
    const-wide/16 v8, 0x0
    invoke-static {v6, v7, v8, v9}, Ljava/lang/Math;->max(DD)D
    move-result-wide v6
    sub-double/2addr v4, v6
    invoke-static {v8, v9, v4, v5}, Ljava/lang/Math;->max(DD)D
    move-result-wide v4
    double-to-int v11, v4
    iput v11, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    iput v12, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->w:I
    iput v13, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->x:I
    if-nez v14, :label_003e
    sget-object v11, Le3/d;->e:Le3/d;
    goto :label_003f
    :label_003e
    move-object v11, v14
    :label_003f
    iput-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    iget-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->E:Lnt5/q;
    sget-object v12, Lnt5/q;->h:Lnt5/q;
    if-ne v11, v12, :label_005a
    new-instance v11, Ljava/lang/StringBuilder;
    const-string v12, ", effectiveStrategy="
    invoke-direct {v11, v12}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual {v10}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getEffectiveStrategy()Lnt5/q;
    move-result-object v12
    invoke-virtual {v11, v12}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;
    invoke-virtual {v11}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v11
    goto :label_005c
    :label_005a
    const-string v11, ""
    :label_005c
    new-instance v12, Ljava/lang/StringBuilder;
    const-string v13, "applyStatusBarHeight mStatusBarHeight: "
    invoke-direct {v12, v13}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget v13, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    invoke-virtual {v12, v13}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v13, ", mNavigationBarHeight: "
    invoke-virtual {v12, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v13, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->w:I
    invoke-virtual {v12, v13}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v13, ", statusBarStrategy: "
    invoke-virtual {v12, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget-object v13, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->D:Lnt5/r;
    invoke-virtual {v12, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;
    const-string v13, ", navigationBarStrategy: "
    invoke-virtual {v12, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget-object v13, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->E:Lnt5/q;
    invoke-virtual {v12, v13}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;
    invoke-virtual {v12, v11}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v12}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v11
    const-string v12, "MicroMsg.EdgeToEdgeWrapperLayout"
    invoke-static {v12, v11}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    iget-boolean v11, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->o:Z
    if-eqz v11, :label_0099
    iput-boolean v2, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->q:Z
    return-void
    :label_0099
    iget-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->D:Lnt5/r;
    sget-object v13, Lnt5/r;->e:Lnt5/r;
    if-ne v11, v13, :label_00a2
    iget v11, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    goto :label_00a3
    :label_00a2
    move v11, v3
    :label_00a3
    invoke-virtual {v10}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getEffectiveStrategy()Lnt5/q;
    move-result-object v13
    if-nez v13, :label_00ab
    sget-object v13, Lnt5/q;->e:Lnt5/q;
    :label_00ab
    invoke-virtual {v13}, Ljava/lang/Enum;->ordinal()I
    move-result v1
    if-eqz v1, :label_00c9
    if-eq v1, v2, :label_00c6
    const/4 v4, 0x2
    if-eq v1, v4, :label_00c3
    const/4 v4, 0x3
    if-eq v1, v4, :label_00c9
    const/4 v4, 0x4
    if-ne v1, v4, :label_00bd
    goto :label_00c9
    :label_00bd
    new-instance v11, Lc96/j;
    invoke-direct {v11}, Lc96/j;-><init>()V
    throw v11
    :label_00c3
    iget v1, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->x:I
    goto :label_00ca
    :label_00c6
    iget v1, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->w:I
    goto :label_00ca
    :label_00c9
    move v1, v3
    :label_00ca
    iput v1, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->y:I
    invoke-virtual {v10, v13, v14, v2}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->W(Lnt5/q;Le3/d;Z)I
    move-result v1
    iput v1, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->z:I
    invoke-virtual {v10, v13, v14, v3}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->W(Lnt5/q;Le3/d;Z)I
    move-result v14
    iput v14, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->A:I
    :label_00d8
    iget v14, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->z:I
    iget v1, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->A:I
    iget v4, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->y:I
    invoke-virtual {v10, v14, v11, v1, v4}, Landroid/view/View;->setPadding(IIII)V
    new-instance v14, Ljava/lang/StringBuilder;
    invoke-direct {v14, v0}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget v0, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->z:I
    invoke-virtual {v14, v0}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v0, " targetPaddingTop="
    invoke-virtual {v14, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v14, v11}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v11, ", targetPaddingRight="
    invoke-virtual {v14, v11}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->A:I
    invoke-virtual {v14, v11}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v11, " mTargetPaddingBottom="
    invoke-virtual {v14, v11}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    iget v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->y:I
    invoke-virtual {v14, v11}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    invoke-virtual {v14}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v11
    invoke-static {v12, v11}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    :label_010e
    goto :label_0125
    :label_010f
    move-exception v11
    new-instance v14, Ljava/lang/StringBuilder;
    const-string v0, "applyStatusBarHeight setPadding e="
    invoke-direct {v14, v0}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual {v11}, Ljava/lang/Throwable;->getMessage()Ljava/lang/String;
    move-result-object v11
    invoke-virtual {v14, v11}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v14}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v11
    invoke-static {v12, v11}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;)V
    :label_0125
    invoke-virtual {v10}, Landroid/view/View;->isLayoutRequested()Z
    move-result v11
    if-eqz v11, :label_012e
    invoke-virtual {v10}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->O()V
    :label_012e
    sget-object v11, Lnt5/q;->g:Lnt5/q;
    const/4 v14, 0x0
    if-ne v13, v11, :label_0172
    iget-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->I:Ljava/lang/Runnable;
    if-eqz v11, :label_013a
    invoke-virtual {v10, v11}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    :label_013a
    new-instance v11, Lnt5/s;
    invoke-direct {v11, v10}, Lnt5/s;-><init>(Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;)V
    iput-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->I:Ljava/lang/Runnable;
    invoke-virtual {v10, v11}, Landroid/view/View;->post(Ljava/lang/Runnable;)Z
    sget v11, Landroid/os/Build$VERSION;->SDK_INT:I
    const/16 v13, 0x1d
    if-lt v11, v13, :label_01e3
    iget-object v11, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->f:Landroid/app/Activity;
    if-eqz v11, :label_0152
    invoke-virtual {v11}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
    move-result-object v14
    :label_0152
    if-nez v14, :label_0155
    goto :label_015b
    :label_0155
    iget-boolean v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->F:Z
    xor-int/2addr v11, v2
    invoke-virtual {v14, v11}, Landroid/view/Window;->setNavigationBarContrastEnforced(Z)V
    :label_015b
    new-instance v11, Ljava/lang/StringBuilder;
    const-string/jumbo v13, "setNavigationBarContrastEnforced: "
    invoke-direct {v11, v13}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget-boolean v13, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->F:Z
    xor-int/2addr v13, v2
    invoke-virtual {v11, v13}, Ljava/lang/StringBuilder;->append(Z)Ljava/lang/StringBuilder;
    invoke-virtual {v11}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v11
    invoke-static {v12, v11}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    goto/16 :label_01e3
    :label_0172
    iget-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->I:Ljava/lang/Runnable;
    if-eqz v11, :label_0179
    invoke-virtual {v10, v11}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    :label_0179
    iput-object v14, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->I:Ljava/lang/Runnable;
    iget-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->G:Ljava/util/WeakHashMap;
    if-eqz v11, :label_0187
    invoke-interface {v11}, Ljava/util/Map;->isEmpty()Z
    move-result v11
    xor-int/2addr v11, v2
    if-ne v11, v2, :label_0187
    goto :label_0188
    :label_0187
    move v2, v3
    :label_0188
    if-eqz v2, :label_01e3
    iget-object v11, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->G:Ljava/util/WeakHashMap;
    invoke-virtual {v11}, Ljava/util/WeakHashMap;->entrySet()Ljava/util/Set;
    move-result-object v12
    invoke-interface {v12}, Ljava/util/Set;->iterator()Ljava/util/Iterator;
    move-result-object v12
    :label_0194
    invoke-interface {v12}, Ljava/util/Iterator;->hasNext()Z
    move-result v13
    iget-object v14, v10, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->H:Ljava/util/WeakHashMap;
    if-eqz v13, :label_01da
    invoke-interface {v12}, Ljava/util/Iterator;->next()Ljava/lang/Object;
    move-result-object v13
    check-cast v13, Ljava/util/Map$Entry;
    invoke-interface {v13}, Ljava/util/Map$Entry;->getKey()Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Landroid/view/View;
    invoke-interface {v13}, Ljava/util/Map$Entry;->getValue()Ljava/lang/Object;
    move-result-object v13
    check-cast v13, Ljava/lang/Integer;
    invoke-virtual {v0}, Landroid/view/View;->getPaddingLeft()I
    move-result v1
    invoke-virtual {v0}, Landroid/view/View;->getPaddingTop()I
    move-result v2
    invoke-virtual {v0}, Landroid/view/View;->getPaddingRight()I
    move-result v3
    invoke-static {v13}, Lkotlin/jvm/internal/o;->e(Ljava/lang/Object;)V
    invoke-virtual {v13}, Ljava/lang/Integer;->intValue()I
    move-result v13
    invoke-virtual {v0, v1, v2, v3, v13}, Landroid/view/View;->setPadding(IIII)V
    invoke-virtual {v14, v0}, Ljava/util/WeakHashMap;->get(Ljava/lang/Object;)Ljava/lang/Object;
    move-result-object v13
    check-cast v13, Ljava/lang/Boolean;
    if-eqz v13, :label_0194
    instance-of v14, v0, Landroid/view/ViewGroup;
    if-eqz v14, :label_0194
    check-cast v0, Landroid/view/ViewGroup;
    invoke-virtual {v13}, Ljava/lang/Boolean;->booleanValue()Z
    move-result v13
    invoke-virtual {v0, v13}, Landroid/view/ViewGroup;->setClipToPadding(Z)V
    goto :label_0194
    :label_01da
    invoke-virtual {v11}, Ljava/util/WeakHashMap;->size()I
    invoke-virtual {v11}, Ljava/util/WeakHashMap;->clear()V
    invoke-virtual {v14}, Ljava/util/WeakHashMap;->clear()V
    :label_01e3
    return-void
    .catch Ljava/lang/IllegalStateException; {:label_00d8 .. :label_010e} :label_010f
.end method

# file_id=14 method_idx=34860 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->W(Lnt5/q;Le3/d;Z)I"
.method public final W(Lnt5/q;Le3/d;Z)I
    .registers 6

    invoke-virtual {v3}, Ljava/lang/Enum;->ordinal()I
    move-result v3
    const/4 v0, 0x0
    if-eqz v3, :label_0025
    const/4 v1, 0x1
    if-eq v3, v1, :label_001a
    const/4 v1, 0x2
    if-eq v3, v1, :label_001a
    const/4 v1, 0x3
    if-eq v3, v1, :label_001a
    const/4 v1, 0x4
    if-ne v3, v1, :label_0014
    goto :label_001a
    :label_0014
    new-instance v3, Lc96/j;
    invoke-direct {v3}, Lc96/j;-><init>()V
    throw v3
    :label_001a
    if-eqz v5, :label_0021
    if-eqz v4, :label_0025
    iget v0, v4, Le3/d;->a:I
    goto :label_0025
    :label_0021
    if-eqz v4, :label_0025
    iget v0, v4, Le3/d;->c:I
    :label_0025
    return v0
.end method

# file_id=14 method_idx=34861 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->X()V"
.method public final X()V
    .registers 4

    iget-object v0, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->E:Lnt5/q;
    sget-object v1, Lnt5/q;->h:Lnt5/q;
    const-string v2, "MicroMsg.EdgeToEdgeWrapperLayout"
    if-eq v0, v1, :label_000e
    const-string v0, "postHierarchyDetection not AUTO_DETECT"
    invoke-static {v2, v0}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;)V
    return-void
    :label_000e
    invoke-virtual {v3}, Landroid/view/View;->getWidth()I
    move-result v0
    if-lez v0, :label_003e
    invoke-virtual {v3}, Landroid/view/View;->getHeight()I
    move-result v0
    if-lez v0, :label_003e
    iget v0, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->w:I
    if-gtz v0, :label_001f
    goto :label_003e
    :label_001f
    iget-boolean v0, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->M:Z
    if-eqz v0, :label_0029
    const-string v0, "postHierarchyDetection hierarchyDetectionScheduled"
    invoke-static {v2, v0}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;)V
    return-void
    :label_0029
    const/4 v0, 0x1
    iput-boolean v0, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->M:Z
    iget-object v0, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->L:Ljava/lang/Runnable;
    if-eqz v0, :label_0033
    invoke-virtual {v3, v0}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    :label_0033
    new-instance v0, Lnt5/u;
    invoke-direct {v0, v3}, Lnt5/u;-><init>(Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;)V
    iput-object v0, v3, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->L:Ljava/lang/Runnable;
    invoke-virtual {v3, v0}, Landroid/view/View;->post(Ljava/lang/Runnable;)Z
    return-void
    :label_003e
    const-string v0, "postHierarchyDetection View invalid"
    invoke-static {v2, v0}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;)V
    return-void
.end method

# file_id=14 method_idx=34862 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->Y()V"
.method public final Y()V
    .registers 5

    iget v0, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    iget v1, v4, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->w:I
    iget v2, v4, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->x:I
    iget-object v3, v4, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    invoke-virtual {v4, v0, v1, v2, v3}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->V(IIILe3/d;)V
    return-void
.end method

# file_id=14 method_idx=34863 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->dispatchDraw(Landroid/graphics/Canvas;)V"
.method public dispatchDraw(Landroid/graphics/Canvas;)V
    .registers 7

    const-string v0, "canvas"
    invoke-static {v6, v0}, Lkotlin/jvm/internal/o;->h(Ljava/lang/Object;Ljava/lang/String;)V
    invoke-super {v5, v6}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->dispatchDraw(Landroid/graphics/Canvas;)V
    iget v0, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->y:I
    const/4 v1, 0x0
    if-gtz v0, :label_000f
    iput v1, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->y:I
    :label_000f
    iget-object v0, v5, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    const-string v2, "MicroMsg.EdgeToEdgeWrapperLayout"
    if-nez v0, :label_001b
    const-string v6, "drawNavigationBarBackground NULL paint"
    invoke-static {v2, v6}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;)V
    goto :label_0083
    :label_001b
    new-instance v0, Ljava/lang/StringBuilder;
    const-string v3, "drawNavigationBarBackground navigationBarBackgroundColor="
    invoke-direct {v0, v3}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    iget v3, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->C:I
    invoke-virtual {v0, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v0
    invoke-static {v2, v0}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;)V
    iget-object v0, v5, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    iget v2, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->C:I
    invoke-virtual {v0, v2}, Landroid/graphics/Paint;->setColor(I)V
    iget-object v0, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    iget v0, v0, Le3/d;->a:I
    iget-object v2, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    iget v2, v2, Le3/d;->c:I
    if-le v0, v2, :label_004b
    new-instance v0, Landroid/graphics/Rect;
    iget v2, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->z:I
    invoke-virtual {v5}, Landroid/view/View;->getMeasuredHeight()I
    move-result v3
    invoke-direct {v0, v1, v1, v2, v3}, Landroid/graphics/Rect;-><init>(IIII)V
    goto :label_007e
    :label_004b
    iget-object v0, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    iget v0, v0, Le3/d;->c:I
    iget-object v2, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->B:Le3/d;
    iget v2, v2, Le3/d;->a:I
    if-le v0, v2, :label_006a
    new-instance v0, Landroid/graphics/Rect;
    invoke-virtual {v5}, Landroid/view/View;->getMeasuredWidth()I
    move-result v2
    iget v3, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->A:I
    sub-int/2addr v2, v3
    invoke-virtual {v5}, Landroid/view/View;->getMeasuredWidth()I
    move-result v3
    invoke-virtual {v5}, Landroid/view/View;->getMeasuredHeight()I
    move-result v4
    invoke-direct {v0, v2, v1, v3, v4}, Landroid/graphics/Rect;-><init>(IIII)V
    goto :label_007e
    :label_006a
    new-instance v0, Landroid/graphics/Rect;
    invoke-virtual {v5}, Landroid/view/View;->getMeasuredHeight()I
    move-result v2
    iget v3, v5, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->y:I
    sub-int/2addr v2, v3
    invoke-virtual {v5}, Landroid/view/View;->getMeasuredWidth()I
    move-result v3
    invoke-virtual {v5}, Landroid/view/View;->getMeasuredHeight()I
    move-result v4
    invoke-direct {v0, v1, v2, v3, v4}, Landroid/graphics/Rect;-><init>(IIII)V
    :label_007e
    iget-object v1, v5, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    invoke-virtual {v6, v0, v1}, Landroid/graphics/Canvas;->drawRect(Landroid/graphics/Rect;Landroid/graphics/Paint;)V
    :label_0083
    return-void
.end method

# file_id=14 method_idx=34864 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getDisableNavigationBarContrastEnforced()Z"
.method public final getDisableNavigationBarContrastEnforced()Z
    .registers 2

    iget-boolean v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->F:Z
    return v0
.end method

# file_id=14 method_idx=34865 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getEffectiveStrategy()Lnt5/q;"
.method public final getEffectiveStrategy()Lnt5/q;
    .registers 3

    iget-object v0, v2, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->E:Lnt5/q;
    sget-object v1, Lnt5/q;->h:Lnt5/q;
    if-ne v0, v1, :label_0008
    iget-object v0, v2, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->J:Lnt5/q;
    :label_0008
    return-object v0
.end method

# file_id=14 method_idx=34866 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getHierarchyAnalyzer()Lnt5/o4;"
.method private final getHierarchyAnalyzer()Lnt5/o4;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->K:Lc96/g;
    check-cast v0, Lc96/n;
    invoke-virtual {v0}, Lc96/n;->getValue()Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Lnt5/o4;
    return-object v0
.end method

# file_id=14 method_idx=34867 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getNavigationBarBackgroundColor()I"
.method public final getNavigationBarBackgroundColor()I
    .registers 2

    iget v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->C:I
    return v0
.end method

# file_id=14 method_idx=34868 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getNavigationBarStrategy()Lnt5/q;"
.method public final getNavigationBarStrategy()Lnt5/q;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->E:Lnt5/q;
    return-object v0
.end method

# file_id=14 method_idx=34869 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->getStatusBarStrategy()Lnt5/r;"
.method public final getStatusBarStrategy()Lnt5/r;
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->D:Lnt5/r;
    return-object v0
.end method

# file_id=14 method_idx=34870 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->onDetachedFromWindow()V"
.method public onDetachedFromWindow()V
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->L:Ljava/lang/Runnable;
    if-eqz v0, :label_0007
    invoke-virtual {v1, v0}, Landroid/view/View;->removeCallbacks(Ljava/lang/Runnable;)Z
    :label_0007
    const/4 v0, 0x0
    iput-object v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->L:Ljava/lang/Runnable;
    const/4 v0, 0x0
    iput-boolean v0, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->M:Z
    invoke-super {v1}, Landroid/view/View;->onDetachedFromWindow()V
    return-void
.end method

# file_id=14 method_idx=34871 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->onLayout(ZIIII)V"
.method public onLayout(ZIIII)V
    .registers 6

    invoke-super/range {v0 .. v5}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->onLayout(ZIIII)V
    invoke-virtual {v0}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->X()V
    return-void
.end method

# file_id=14 method_idx=34872 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->r4(IIILe3/d;Landroid/view/WindowInsets;)V"
.method public r4(IIILe3/d;Landroid/view/WindowInsets;)V
    .registers 7

    new-instance v6, Ljava/lang/StringBuilder;
    const-string v0, "onSystemBarHeightChange top: "
    invoke-direct {v6, v0}, Ljava/lang/StringBuilder;-><init>(Ljava/lang/String;)V
    invoke-virtual {v6, v2}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v0, ", bottom: "
    invoke-virtual {v6, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v6, v3}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v0, ", tpBottom: "
    invoke-virtual {v6, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v6, v4}, Ljava/lang/StringBuilder;->append(I)Ljava/lang/StringBuilder;
    const-string v0, " systemInsets="
    invoke-virtual {v6, v0}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;
    invoke-virtual {v6, v5}, Ljava/lang/StringBuilder;->append(Ljava/lang/Object;)Ljava/lang/StringBuilder;
    invoke-virtual {v6}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;
    move-result-object v6
    const-string v0, "MicroMsg.EdgeToEdgeWrapperLayout"
    invoke-static {v0, v6}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;)V
    invoke-virtual {v1, v2, v3, v4, v5}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->V(IIILe3/d;)V
    return-void
.end method

# file_id=14 method_idx=34873 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setDisableNavigationBarContrastEnforced(Z)V"
.method public final setDisableNavigationBarContrastEnforced(Z)V
    .registers 2

    iput-boolean v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->F:Z
    return-void
.end method

# file_id=14 method_idx=34874 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setNavigationBarBackgroundColor(I)V"
.method public final setNavigationBarBackgroundColor(I)V
    .registers 2

    iput v1, v0, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->C:I
    return-void
.end method

# file_id=14 method_idx=34875 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setNavigationBarStrategy(Lnt5/q;)V"
.method public final setNavigationBarStrategy(Lnt5/q;)V
    .registers 3

    const-string v0, "<set-?>"
    invoke-static {v2, v0}, Lkotlin/jvm/internal/o;->h(Ljava/lang/Object;Ljava/lang/String;)V
    iput-object v2, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->E:Lnt5/q;
    return-void
.end method

# file_id=14 method_idx=34876 source="/sdcard/Download/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setStatusBarStrategy(Lnt5/r;)V"
.method public final setStatusBarStrategy(Lnt5/r;)V
    .registers 3

    const-string v0, "<set-?>"
    invoke-static {v2, v0}, Lkotlin/jvm/internal/o;->h(Ljava/lang/Object;Ljava/lang/String;)V
    iput-object v2, v1, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->D:Lnt5/r;
    return-void
.end method
