# file_id=0 method_idx=195 source="/tmp/wechat8078_dex/classes7.dex" entry="classes7.dex" descriptor="Laf/g;->getVDisplayMetrics(Z)Landroid/util/DisplayMetrics;"
.method public getVDisplayMetrics(Z)Landroid/util/DisplayMetrics;
    .registers 16

    invoke-direct {v14}, Laf/g;->getBackgroundView()Landroid/view/View;
    move-result-object v15
    new-instance v0, Landroid/util/DisplayMetrics;
    invoke-direct {v0}, Landroid/util/DisplayMetrics;-><init>()V
    iget-object v1, v14, Laf/g;->displayMetrics:Landroid/util/DisplayMetrics;
    invoke-virtual {v0, v1}, Landroid/util/DisplayMetrics;->setTo(Landroid/util/DisplayMetrics;)V
    iget-boolean v1, v14, Laf/g;->isFold:Z
    const/4 v2, 0x0
    const/4 v3, 0x1
    const-wide/high16 v4, 0x3ff0000000000000L
    if-eqz v1, :label_0023
    iget-wide v6, v14, Laf/g;->systemRatio:D
    const-wide/high16 v8, -0x4010000000000000L
    cmpg-double v1, v6, v8
    if-nez v1, :label_0020
    move v1, v3
    goto :label_0021
    :label_0020
    move v1, v2
    :label_0021
    if-eqz v1, :label_002e
    :label_0023
    iget v1, v14, Laf/g;->maxEdge:I
    int-to-double v6, v1
    mul-double/2addr v6, v4
    iget v1, v14, Laf/g;->minEdge:I
    int-to-double v8, v1
    mul-double/2addr v8, v4
    div-double/2addr v6, v8
    iput-wide v6, v14, Laf/g;->systemRatio:D
    :label_002e
    iget v1, v14, Laf/g;->maxEdge:I
    iget v6, v14, Laf/g;->minEdge:I
    if-eqz v15, :label_0039
    invoke-virtual {v15}, Landroid/view/View;->isLaidOut()Z
    move-result v7
    goto :label_003a
    :label_0039
    move v7, v2
    :label_003a
    if-eqz v7, :label_005c
    invoke-static {v15}, Lkotlin/jvm/internal/o;->e(Ljava/lang/Object;)V
    invoke-virtual {v15}, Landroid/view/View;->getMeasuredWidth()I
    move-result v1
    invoke-virtual {v15}, Landroid/view/View;->getMeasuredHeight()I
    move-result v6
    if-ge v1, v6, :label_004a
    move v1, v6
    :label_004a
    invoke-virtual {v15}, Landroid/view/View;->getMeasuredWidth()I
    move-result v6
    invoke-virtual {v15}, Landroid/view/View;->getMeasuredHeight()I
    move-result v15
    if-le v6, v15, :label_0055
    move v6, v15
    :label_0055
    int-to-double v8, v1
    mul-double/2addr v8, v4
    int-to-double v10, v6
    mul-double/2addr v10, v4
    div-double/2addr v8, v10
    iput-wide v8, v14, Laf/g;->systemRatio:D
    :label_005c
    iget-wide v4, v14, Laf/g;->systemRatio:D
    const-wide v8, 0x3ff5555555555555L
    cmpl-double v15, v4, v8
    if-lez v15, :label_0071
    const-wide v10, 0x4011c71c71c71c72L
    cmpg-double v15, v4, v10
    if-gez v15, :label_0071
    goto :label_0076
    :label_0071
    const-wide v4, 0x3ffc71c71c71c71cL
    :label_0076
    iget-object v15, v14, Laf/g;->displayMetrics:Landroid/util/DisplayMetrics;
    invoke-virtual {v0, v15}, Landroid/util/DisplayMetrics;->setTo(Landroid/util/DisplayMetrics;)V
    iget-object v15, v14, Laf/g;->windowOrientation:Laf/b;
    sget-object v10, Laf/b;->e:Laf/b;
    if-eq v15, v10, :label_0084
    int-to-double v11, v3
    div-double v4, v11, v4
    :label_0084
    iget-wide v11, v14, Laf/g;->systemRatio:D
    cmpl-double v15, v11, v8
    if-ltz v15, :label_0091
    iget-boolean v15, v14, Laf/g;->isFold:Z
    if-nez v15, :label_0091
    const/high16 v15, 0x3f400000
    goto :label_0093
    :label_0091
    const/high16 v15, 0x3f800000
    :label_0093
    iget-object v8, v14, Laf/g;->rt:Lcom/tencent/mm/plugin/appbrand/AppBrandRuntime;
    iget-object v8, v8, Lcom/tencent/mm/plugin/appbrand/AppBrandRuntime;->n:Ljava/lang/String;
    invoke-static {v4, v5}, Ljava/lang/Double;->valueOf(D)Ljava/lang/Double;
    move-result-object v9
    iget-wide v11, v14, Laf/g;->systemRatio:D
    invoke-static {v11, v12}, Ljava/lang/Double;->valueOf(D)Ljava/lang/Double;
    move-result-object v11
    iget-boolean v12, v14, Laf/g;->isFold:Z
    invoke-static {v12}, Ljava/lang/Boolean;->valueOf(Z)Ljava/lang/Boolean;
    move-result-object v12
    invoke-static {v15}, Ljava/lang/Float;->valueOf(F)Ljava/lang/Float;
    move-result-object v13
    filled-new-array {v8, v9, v11, v12, v13}, [Ljava/lang/Object;
    move-result-object v8
    const-string v9, "Luggage.AppBrandWindowLayoutManager"
    const-string v11, "getVDisplayMetrics(%s): contentRatio = [%f], systemRatio = [%f], isFold = [%b], ratio = [%f]"
    invoke-static {v9, v11, v8}, Lcom/tencent/mars/xlog/Log;->i(Ljava/lang/String;Ljava/lang/String;[Ljava/lang/Object;)V
    iget-boolean v8, v14, Laf/g;->isFold:Z
    if-eqz v8, :label_00d8
    iget-object v8, v14, Laf/g;->windowOrientation:Laf/b;
    if-ne v8, v10, :label_00cb
    iget v8, v14, Laf/g;->lastPortraitVHeight:I
    if-eqz v8, :label_00d8
    iget v9, v14, Laf/g;->lastPortraitVWidth:I
    if-eqz v9, :label_00d8
    iput v8, v0, Landroid/util/DisplayMetrics;->heightPixels:I
    iput v9, v0, Landroid/util/DisplayMetrics;->widthPixels:I
    goto :label_00d7
    :label_00cb
    iget v8, v14, Laf/g;->lastLandscapeVHeight:I
    if-eqz v8, :label_00d8
    iget v9, v14, Laf/g;->lastLandscapeVWidth:I
    if-eqz v9, :label_00d8
    iput v8, v0, Landroid/util/DisplayMetrics;->heightPixels:I
    iput v9, v0, Landroid/util/DisplayMetrics;->widthPixels:I
    :label_00d7
    move v2, v3
    :label_00d8
    if-nez v2, :label_00f3
    iget-object v2, v14, Laf/g;->windowOrientation:Laf/b;
    if-ne v2, v10, :label_00e9
    int-to-float v1, v1
    mul-float/2addr v1, v15
    float-to-int v15, v1
    iput v15, v0, Landroid/util/DisplayMetrics;->heightPixels:I
    int-to-double v1, v15
    div-double/2addr v1, v4
    double-to-int v15, v1
    iput v15, v0, Landroid/util/DisplayMetrics;->widthPixels:I
    goto :label_00f3
    :label_00e9
    int-to-float v1, v6
    mul-float/2addr v1, v15
    float-to-int v15, v1
    iput v15, v0, Landroid/util/DisplayMetrics;->heightPixels:I
    int-to-double v1, v15
    div-double/2addr v1, v4
    double-to-int v15, v1
    iput v15, v0, Landroid/util/DisplayMetrics;->widthPixels:I
    :label_00f3
    if-eqz v7, :label_010a
    iget-object v15, v14, Laf/g;->windowOrientation:Laf/b;
    if-ne v15, v10, :label_0102
    iget v15, v0, Landroid/util/DisplayMetrics;->heightPixels:I
    iput v15, v14, Laf/g;->lastPortraitVHeight:I
    iget v15, v0, Landroid/util/DisplayMetrics;->widthPixels:I
    iput v15, v14, Laf/g;->lastPortraitVWidth:I
    goto :label_010a
    :label_0102
    iget v15, v0, Landroid/util/DisplayMetrics;->heightPixels:I
    iput v15, v14, Laf/g;->lastLandscapeVHeight:I
    iget v15, v0, Landroid/util/DisplayMetrics;->widthPixels:I
    iput v15, v14, Laf/g;->lastLandscapeVWidth:I
    :label_010a
    return-object v0
.end method
