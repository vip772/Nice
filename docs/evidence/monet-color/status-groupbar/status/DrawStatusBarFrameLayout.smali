# file_id=14 method_idx=34768 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;-><clinit>()V"
.method static constructor <clinit>()V
    .registers 1

    sget-boolean v0, Lis5/o;->k:Z
    sput-boolean v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v:Z
    return-void
.end method

# file_id=14 method_idx=34769 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V"
.method public constructor <init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    .registers 4

    sget v0, Lis5/f;->c:I
    instance-of v0, v2, Landroid/content/MutableContextWrapper;
    if-eqz v0, :label_000e
    new-instance v0, Lis5/f;
    check-cast v2, Landroid/content/MutableContextWrapper;
    invoke-direct {v0, v2}, Lis5/f;-><init>(Landroid/content/MutableContextWrapper;)V
    move-object v2, v0
    :label_000e
    invoke-direct {v1, v2, v3}, Landroid/widget/FrameLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    new-instance v2, Lis5/b;
    invoke-direct {v2, v1}, Lis5/b;-><init>(Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;)V
    iput-object v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->d:Ljava/lang/Runnable;
    const/4 v2, 0x0
    iput v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->i:I
    iput v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->m:I
    iput-boolean v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->n:Z
    iput-boolean v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->o:Z
    iput-boolean v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->p:Z
    iput-boolean v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->q:Z
    iput-boolean v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->r:Z
    const/4 v3, 0x2
    new-array v3, v3, [I
    iput-object v3, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    iput v2, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->t:I
    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v2
    invoke-static {}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;
    move-result-object v3
    if-ne v2, v3, :label_0051
    invoke-virtual {v1}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->R()V
    invoke-virtual {v1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v2
    instance-of v2, v2, Lis5/f;
    if-eqz v2, :label_0050
    invoke-virtual {v1}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v2
    check-cast v2, Lis5/f;
    new-instance v3, Lis5/c;
    invoke-direct {v3, v1}, Lis5/c;-><init>(Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;)V
    iput-object v3, v2, Lis5/f;->b:Lis5/e;
    :label_0050
    return-void
    :label_0051
    new-instance v2, Ljava/lang/RuntimeException;
    const-string v3, "Should be called on main-thread"
    invoke-direct {v2, v3}, Ljava/lang/RuntimeException;-><init>(Ljava/lang/String;)V
    throw v2
.end method

# file_id=14 method_idx=34770 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->K(I)V"
.method public K(I)V
    .registers 5

    iget-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    invoke-virtual {v3, v0}, Landroid/view/View;->getLocationInWindow([I)V
    iget-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    const/4 v1, 0x1
    aget v0, v0, v1
    iput v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->t:I
    invoke-static {}, Lcom/tencent/mars/xlog/Log;->getLogLevel()I
    move-result v0
    const/4 v2, 0x0
    if-gt v0, v1, :label_001b
    iget-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    aget v0, v0, v2
    iget-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    aget v0, v0, v1
    :label_001b
    iget-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    aget v0, v0, v1
    invoke-virtual {v3, v0}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->N(I)I
    move-result v0
    invoke-static {v0, v2}, Ljava/lang/Math;->max(II)I
    move-result v0
    sub-int/2addr v4, v0
    invoke-static {v2, v4}, Ljava/lang/Math;->max(II)I
    move-result v4
    iput v4, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    iget-boolean v4, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->o:Z
    if-eqz v4, :label_0035
    iput-boolean v1, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->q:Z
    return-void
    :label_0035
    iget-boolean v4, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->n:Z
    if-eqz v4, :label_003b
    move v4, v2
    goto :label_003d
    :label_003b
    iget v4, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    :label_003d
    invoke-virtual {v3, v2, v4, v2, v2}, Landroid/view/View;->setPadding(IIII)V
    :label_0040
    goto :label_0051
    :label_0041
    move-exception v4
    invoke-virtual {v4}, Ljava/lang/Throwable;->getMessage()Ljava/lang/String;
    move-result-object v4
    filled-new-array {v4}, [Ljava/lang/Object;
    move-result-object v4
    const-string v0, "MicroMsg.DrawStatusBarFrameLayout"
    const-string v1, "applyStatusBarHeight setPadding e=%s"
    invoke-static {v0, v1, v4}, Lcom/tencent/mars/xlog/Log;->w(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    :label_0051
    invoke-virtual {v3}, Landroid/view/View;->isLayoutRequested()Z
    move-result v4
    if-eqz v4, :label_005a
    invoke-virtual {v3}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->O()V
    :label_005a
    return-void
    .catch Ljava/lang/IllegalStateException; {:label_0035 .. :label_0040} :label_0041
.end method

# file_id=14 method_idx=34771 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->M(Z)V"
.method public final M(Z)V
    .registers 2

    iput-boolean v1, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->n:Z
    sget-object v1, Ln3/l1;->a:Ljava/util/WeakHashMap;
    invoke-static {v0}, Ln3/x0;->b(Landroid/view/View;)Z
    move-result v1
    if-eqz v1, :label_000f
    iget v1, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    invoke-virtual {v0, v1}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->K(I)V
    :label_000f
    return-void
.end method

# file_id=14 method_idx=34772 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->N(I)I"
.method public N(I)I
    .registers 4

    if-nez v3, :label_0004
    const/4 v3, 0x0
    return v3
    :label_0004
    move-object v0, v2
    :label_0005
    if-eqz v0, :label_0021
    invoke-virtual {v0}, Landroid/view/View;->getTranslationY()F
    move-result v1
    invoke-static {v1}, Ljava/lang/Math;->round(F)I
    move-result v1
    sub-int/2addr v3, v1
    invoke-virtual {v0}, Landroid/view/View;->getParent()Landroid/view/ViewParent;
    move-result-object v1
    instance-of v1, v1, Landroid/view/View;
    if-eqz v1, :label_001f
    invoke-virtual {v0}, Landroid/view/View;->getParent()Landroid/view/ViewParent;
    move-result-object v0
    check-cast v0, Landroid/view/View;
    goto :label_0005
    :label_001f
    const/4 v0, 0x0
    goto :label_0005
    :label_0021
    return v3
.end method

# file_id=14 method_idx=34773 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->O()V"
.method public O()V
    .registers 3

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v0
    invoke-static {}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;
    move-result-object v1
    if-ne v0, v1, :label_000c
    const/4 v0, 0x1
    goto :label_000d
    :label_000c
    const/4 v0, 0x0
    :label_000d
    if-eqz v0, :label_0013
    invoke-virtual {v2}, Landroid/view/View;->invalidate()V
    goto :label_0016
    :label_0013
    invoke-virtual {v2}, Landroid/view/View;->postInvalidate()V
    :label_0016
    return-void
.end method

# file_id=14 method_idx=34774 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->P(Z)Z"
.method public P(Z)Z
    .registers 3

    iget-object v0, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->f:Landroid/app/Activity;
    if-nez v0, :label_0006
    const/4 v2, 0x0
    return v2
    :label_0006
    invoke-virtual {v0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
    move-result-object v0
    invoke-static {v0, v2}, Lcom/tencent/mm/ui/w9;->b(Landroid/view/Window;Z)Z
    move-result v2
    return v2
.end method

# file_id=14 method_idx=34775 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->Q()V"
.method public Q()V
    .registers 2

    iget-object v0, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->f:Landroid/app/Activity;
    if-nez v0, :label_0005
    return-void
    :label_0005
    invoke-virtual {v0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
    move-result-object v0
    invoke-static {v0}, Lis5/p;->d(Landroid/view/Window;)V
    return-void
.end method

# file_id=14 method_idx=34776 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->R()V"
.method public R()V
    .registers 4

    const/4 v0, 0x0
    iput-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->u:Lis5/g;
    sget-boolean v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v:Z
    if-nez v1, :label_000c
    iput-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->f:Landroid/app/Activity;
    iput-object v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    return-void
    :label_000c
    const/4 v0, 0x0
    invoke-virtual {v3, v0, v0, v0, v0}, Landroid/view/View;->setPadding(IIII)V
    iput v0, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    iget-object v1, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->e:Lis5/o;
    if-eqz v1, :label_0019
    invoke-virtual {v1, v3}, Lis5/o;->f(Lis5/l;)V
    :label_0019
    invoke-virtual {v3}, Landroid/view/View;->getContext()Landroid/content/Context;
    move-result-object v1
    invoke-static {v1}, Lvf5/a;->a(Landroid/content/Context;)Landroid/app/Activity;
    move-result-object v1
    iput-object v1, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->f:Landroid/app/Activity;
    if-eqz v1, :label_002e
    invoke-static {v1}, Lis5/o;->b(Landroid/app/Activity;)Lis5/o;
    move-result-object v1
    iput-object v1, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->e:Lis5/o;
    invoke-virtual {v1, v3}, Lis5/o;->d(Lis5/l;)V
    :label_002e
    new-instance v1, Landroid/graphics/Paint;
    invoke-direct {v1, v0}, Landroid/graphics/Paint;-><init>(I)V
    iput-object v1, v3, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    sget-object v2, Landroid/graphics/Paint$Style;->FILL:Landroid/graphics/Paint$Style;
    invoke-virtual {v1, v2}, Landroid/graphics/Paint;->setStyle(Landroid/graphics/Paint$Style;)V
    invoke-super {v3, v0}, Landroid/view/View;->setWillNotDraw(Z)V
    return-void
.end method

# file_id=14 method_idx=34777 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->S(IZ)V"
.method public S(IZ)V
    .registers 4

    const/4 v0, 0x1
    invoke-virtual {v1, v2, v3, v0}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->T(IZZ)V
    return-void
.end method

# file_id=14 method_idx=34778 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->T(IZZ)V"
.method public T(IZZ)V
    .registers 14

    iget-object v0, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->u:Lis5/g;
    if-eqz v0, :label_0011
    iget v1, v0, Lis5/g;->a:I
    if-ne v11, v1, :label_0011
    iget-boolean v1, v0, Lis5/g;->b:Z
    if-ne v12, v1, :label_0011
    iget-boolean v0, v0, Lis5/g;->c:Z
    if-ne v13, v0, :label_0011
    return-void
    :label_0011
    iget v0, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->i:I
    iget v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->m:I
    iput v11, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->i:I
    sget-boolean v2, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v:Z
    :label_0019
    if-nez v2, :label_0023
    new-instance v0, Lis5/g;
    invoke-direct {v0, v11, v12, v13}, Lis5/g;-><init>(IZZ)V
    iput-object v0, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->u:Lis5/g;
    return-void
    :label_0023
    invoke-virtual {v10}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->Q()V
    const/4 v2, 0x0
    if-eqz v13, :label_007c
    invoke-virtual {v10, v12}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->P(Z)Z
    move-result v3
    if-eqz v3, :label_0030
    goto :label_007f
    :label_0030
    if-eqz v12, :label_006c
    shr-int/lit8 v3, v11, 0x18
    const/16 v4, 0xff
    and-int/2addr v3, v4
    int-to-float v3, v3
    const v5, 0x3f47ae14
    mul-float/2addr v3, v5
    int-to-float v6, v4
    const v7, 0x3e6147b0
    mul-float/2addr v6, v7
    add-float/2addr v3, v6
    float-to-int v3, v3
    and-int/2addr v3, v4
    shr-int/lit8 v6, v11, 0x10
    and-int/2addr v6, v4
    int-to-float v6, v6
    mul-float/2addr v6, v5
    int-to-float v8, v2
    mul-float/2addr v8, v7
    add-float/2addr v6, v8
    float-to-int v6, v6
    and-int/2addr v6, v4
    shr-int/lit8 v8, v11, 0x8
    and-int/2addr v8, v4
    int-to-float v8, v8
    mul-float/2addr v8, v5
    int-to-float v9, v2
    mul-float/2addr v9, v7
    add-float/2addr v8, v9
    float-to-int v8, v8
    and-int/2addr v8, v4
    and-int/lit16 v9, v11, 0xff
    int-to-float v9, v9
    mul-float/2addr v9, v5
    int-to-float v5, v2
    mul-float/2addr v5, v7
    add-float/2addr v9, v5
    float-to-int v5, v9
    and-int/2addr v4, v5
    shl-int/lit8 v3, v3, 0x18
    shl-int/lit8 v5, v6, 0x10
    or-int/2addr v3, v5
    shl-int/lit8 v5, v8, 0x8
    or-int/2addr v3, v5
    shl-int/2addr v4, v2
    or-int/2addr v3, v4
    goto :label_006d
    :label_006c
    move v3, v11
    :label_006d
    iput v3, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->i:I
    if-eqz v12, :label_0078
    const/16 v3, 0x33
    invoke-static {v3, v2, v2, v2}, Landroid/graphics/Color;->argb(IIII)I
    move-result v3
    goto :label_0079
    :label_0078
    move v3, v2
    :label_0079
    iput v3, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->m:I
    goto :label_0083
    :label_007c
    invoke-static {}, Lzf5/d;->g()Z
    :label_007f
    iput v11, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->i:I
    iput v2, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->m:I
    :label_0083
    iget v3, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->i:I
    if-nez v3, :label_0093
    iget v4, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->m:I
    if-nez v4, :label_0093
    const/4 v0, 0x1
    invoke-super {v10, v0}, Landroid/view/View;->setWillNotDraw(Z)V
    invoke-virtual {v10}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->O()V
    goto :label_009f
    :label_0093
    if-ne v0, v3, :label_0099
    iget v0, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->m:I
    if-eq v1, v0, :label_009f
    :label_0099
    invoke-super {v10, v2}, Landroid/view/View;->setWillNotDraw(Z)V
    invoke-virtual {v10}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->O()V
    :label_009f
    new-instance v0, Lis5/g;
    invoke-direct {v0, v11, v12, v13}, Lis5/g;-><init>(IZZ)V
    iput-object v0, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->u:Lis5/g;
    return-void
    :label_00a7
    move-exception v0
    new-instance v1, Lis5/g;
    invoke-direct {v1, v11, v12, v13}, Lis5/g;-><init>(IZZ)V
    iput-object v1, v10, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->u:Lis5/g;
    throw v0
    .catchall {:label_0011 .. :label_0019} :label_00a7
    .catchall {:label_0023 .. :label_009f} :label_00a7
.end method

# file_id=14 method_idx=34779 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->dispatchDraw(Landroid/graphics/Canvas;)V"
.method public dispatchDraw(Landroid/graphics/Canvas;)V
    .registers 11

    iget v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    const-string v1, "MicroMsg.DrawStatusBarFrameLayout"
    if-lez v0, :label_0034
    sget-boolean v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v:Z
    if-eqz v0, :label_0034
    iget-boolean v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->n:Z
    if-nez v0, :label_0034
    invoke-virtual {v9}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->willNotDraw()Z
    move-result v0
    if-eqz v0, :label_0015
    goto :label_0034
    :label_0015
    iget-object v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    if-nez v0, :label_001f
    const-string v0, "drawStatusBarBackground NULL paint"
    invoke-static {v1, v0}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;)V
    goto :label_0034
    :label_001f
    iget v2, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->i:I
    invoke-virtual {v0, v2}, Landroid/graphics/Paint;->setColor(I)V
    const/4 v4, 0x0
    const/4 v5, 0x0
    invoke-virtual {v9}, Landroid/view/View;->getWidth()I
    move-result v0
    int-to-float v6, v0
    iget v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    int-to-float v7, v0
    iget-object v8, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    move-object v3, v10
    invoke-virtual/range {v3 .. v8}, Landroid/graphics/Canvas;->drawRect(FFFFLandroid/graphics/Paint;)V
    :label_0034
    invoke-super {v9, v10}, Landroid/view/View;->dispatchDraw(Landroid/graphics/Canvas;)V
    iget v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    if-lez v0, :label_0069
    sget-boolean v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v:Z
    if-eqz v0, :label_0069
    iget-boolean v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->n:Z
    if-eqz v0, :label_0069
    invoke-virtual {v9}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->willNotDraw()Z
    move-result v0
    if-eqz v0, :label_004a
    goto :label_0069
    :label_004a
    iget-object v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    if-nez v0, :label_0054
    const-string v10, "drawStatusBarForeground NULL paint"
    invoke-static {v1, v10}, Lcom/tencent/mars/xlog/Log;->e(Ljava/lang/String;Ljava/lang/String;)V
    goto :label_0069
    :label_0054
    iget v1, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->m:I
    invoke-virtual {v0, v1}, Landroid/graphics/Paint;->setColor(I)V
    const/4 v3, 0x0
    const/4 v4, 0x0
    invoke-virtual {v9}, Landroid/view/View;->getWidth()I
    move-result v0
    int-to-float v5, v0
    iget v0, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    int-to-float v6, v0
    iget-object v7, v9, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->g:Landroid/graphics/Paint;
    move-object v2, v10
    invoke-virtual/range {v2 .. v7}, Landroid/graphics/Canvas;->drawRect(FFFFLandroid/graphics/Paint;)V
    :label_0069
    return-void
.end method

# file_id=14 method_idx=34780 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->dispatchSystemUiVisibilityChanged(I)V"
.method public dispatchSystemUiVisibilityChanged(I)V
    .registers 2

    invoke-super {v0, v1}, Landroid/view/View;->dispatchSystemUiVisibilityChanged(I)V
    iget-object v1, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->e:Lis5/o;
    if-nez v1, :label_0008
    goto :label_000d
    :label_0008
    iget v1, v1, Lis5/o;->e:I
    invoke-virtual {v0, v1}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v6(I)V
    :label_000d
    return-void
.end method

# file_id=14 method_idx=34781 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->getDrawnStatusBarHeight()I"
.method public getDrawnStatusBarHeight()I
    .registers 3

    const/4 v0, 0x0
    iget v1, v2, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    invoke-static {v0, v1}, Ljava/lang/Math;->max(II)I
    move-result v0
    return v0
.end method

# file_id=14 method_idx=34782 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->onAttachedToWindow()V"
.method public onAttachedToWindow()V
    .registers 2

    invoke-super {v1}, Landroid/view/View;->onAttachedToWindow()V
    iget-object v0, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->e:Lis5/o;
    if-nez v0, :label_0008
    goto :label_000d
    :label_0008
    iget v0, v0, Lis5/o;->e:I
    invoke-virtual {v1, v0}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v6(I)V
    :label_000d
    return-void
.end method

# file_id=14 method_idx=34783 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->onLayout(ZIIII)V"
.method public onLayout(ZIIII)V
    .registers 6

    invoke-super/range {v0 .. v5}, Landroid/widget/FrameLayout;->onLayout(ZIIII)V
    iget-object v1, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->e:Lis5/o;
    if-eqz v1, :label_0020
    iget-boolean v1, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->o:Z
    if-nez v1, :label_0020
    iget-object v1, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->s:[I
    invoke-virtual {v0, v1}, Landroid/view/View;->getLocationInWindow([I)V
    iget v2, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->t:I
    const/4 v3, 0x1
    aget v4, v1, v3
    if-eq v2, v4, :label_001c
    iget-object v2, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->e:Lis5/o;
    invoke-virtual {v2}, Lis5/o;->e()V
    :label_001c
    aget v1, v1, v3
    iput v1, v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->t:I
    :label_0020
    return-void
.end method

# file_id=14 method_idx=34784 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->requestLayout()V"
.method public requestLayout()V
    .registers 2

    iget-boolean v0, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->o:Z
    if-eqz v0, :label_0008
    const/4 v0, 0x1
    iput-boolean v0, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->r:Z
    goto :label_000b
    :label_0008
    invoke-super {v1}, Landroid/view/View;->requestLayout()V
    :label_000b
    return-void
.end method

# file_id=14 method_idx=34785 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->setLayoutFrozen(Z)V"
.method public final setLayoutFrozen(Z)V
    .registers 6

    invoke-static {}, Landroid/os/Looper;->getMainLooper()Landroid/os/Looper;
    move-result-object v0
    invoke-static {}, Landroid/os/Looper;->myLooper()Landroid/os/Looper;
    move-result-object v1
    const/4 v2, 0x1
    const/4 v3, 0x0
    if-ne v0, v1, :label_000e
    move v0, v2
    goto :label_000f
    :label_000e
    move v0, v3
    :label_000f
    if-nez v0, :label_001a
    new-instance v0, Lis5/d;
    invoke-direct {v0, v4, v5}, Lis5/d;-><init>(Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;Z)V
    invoke-virtual {v4, v0}, Landroid/view/View;->post(Ljava/lang/Runnable;)Z
    return-void
    :label_001a
    iget-boolean v0, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->o:Z
    if-eq v5, v0, :label_001f
    goto :label_0020
    :label_001f
    move v2, v3
    :label_0020
    iput-boolean v5, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->o:Z
    if-eqz v2, :label_0040
    if-nez v5, :label_0040
    iget-boolean v5, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->p:Z
    if-eqz v5, :label_002f
    invoke-virtual {v4}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->R()V
    iput-boolean v3, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->p:Z
    :label_002f
    iget-boolean v5, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->r:Z
    if-nez v5, :label_0037
    iget-boolean v5, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->q:Z
    if-eqz v5, :label_0040
    :label_0037
    iget v5, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->h:I
    invoke-virtual {v4, v5}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->K(I)V
    iput-boolean v3, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->r:Z
    iput-boolean v3, v4, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->q:Z
    :label_0040
    return-void
.end method

# file_id=14 method_idx=34786 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->setStatusBarColor(I)V"
.method public setStatusBarColor(I)V
    .registers 3

    sget-boolean v0, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v:Z
    if-nez v0, :label_0005
    return-void
    :label_0005
    iget-object v0, v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->f:Landroid/app/Activity;
    if-nez v0, :label_000b
    const/4 v0, 0x0
    goto :label_0013
    :label_000b
    invoke-virtual {v0}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
    move-result-object v0
    invoke-static {v0}, Lis5/p;->g(Landroid/view/Window;)Z
    move-result v0
    :label_0013
    invoke-virtual {v1, v2, v0}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->S(IZ)V
    return-void
.end method

# file_id=14 method_idx=34787 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->setWillNotDraw(Z)V"
.method public final setWillNotDraw(Z)V
    .registers 2

    return-void
.end method

# file_id=14 method_idx=34788 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->v6(I)V"
.method public v6(I)V
    .registers 2

    invoke-virtual {v0, v1}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->K(I)V
    return-void
.end method

# file_id=14 method_idx=34789 source="/sdcard/微信/微信8078.apk" entry="classes7.dex" descriptor="Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;->willNotDraw()Z"
.method public final willNotDraw()Z
    .registers 2

    invoke-super {v1}, Landroid/view/View;->willNotDraw()Z
    move-result v0
    return v0
.end method
