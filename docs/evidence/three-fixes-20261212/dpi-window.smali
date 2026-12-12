# file_id=0 method_idx=25586 source="/tmp/wechat8078_dex/classes7.dex" entry="classes7.dex" descriptor="Lcom/tencent/mm/plugin/appbrand/platform/window/activity/r0;->D(Landroid/app/Activity;Z)Landroid/util/DisplayMetrics;"
.method public static D(Landroid/app/Activity;Z)Landroid/util/DisplayMetrics;
    .registers 6

    if-eqz v4, :label_0007
    invoke-static {v4}, Lcom/tencent/mm/plugin/appbrand/platform/window/activity/a;->a(Landroid/app/Activity;)Landroid/view/Display;
    move-result-object v0
    goto :label_0016
    :label_0007
    sget-object v0, Lcom/tencent/mm/sdk/platformtools/a3;->a:Landroid/content/Context;
    const-string/jumbo v1, "window"
    invoke-virtual {v0, v1}, Landroid/content/Context;->getSystemService(Ljava/lang/String;)Ljava/lang/Object;
    move-result-object v0
    check-cast v0, Landroid/view/WindowManager;
    invoke-interface {v0}, Landroid/view/WindowManager;->getDefaultDisplay()Landroid/view/Display;
    move-result-object v0
    :label_0016
    new-instance v1, Landroid/util/DisplayMetrics;
    invoke-direct {v1}, Landroid/util/DisplayMetrics;-><init>()V
    if-eqz v4, :label_003f
    invoke-virtual {v4}, Landroid/app/Activity;->getWindow()Landroid/view/Window;
    move-result-object v2
    invoke-virtual {v2}, Landroid/view/Window;->getDecorView()Landroid/view/View;
    move-result-object v2
    sget-object v3, Ln3/l1;->a:Ljava/util/WeakHashMap;
    invoke-static {v2}, Ln3/b1;->a(Landroid/view/View;)Ln3/g3;
    move-result-object v2
    if-eqz v2, :label_003f
    invoke-virtual {v0, v1}, Landroid/view/Display;->getRealMetrics(Landroid/util/DisplayMetrics;)V
    if-eqz v5, :label_0074
    const/4 v4, 0x2
    invoke-virtual {v2, v4}, Ln3/g3;->a(I)Le3/d;
    move-result-object v4
    iget v4, v4, Le3/d;->d:I
    iget v5, v1, Landroid/util/DisplayMetrics;->heightPixels:I
    sub-int/2addr v5, v4
    iput v5, v1, Landroid/util/DisplayMetrics;->heightPixels:I
    goto :label_0074
    :label_003f
    sget v2, Landroid/os/Build$VERSION;->SDK_INT:I
    const/16 v3, 0x1e
    if-lt v2, v3, :label_0071
    invoke-virtual {v0, v1}, Landroid/view/Display;->getRealMetrics(Landroid/util/DisplayMetrics;)V
    if-eqz v5, :label_0074
    if-eqz v4, :label_004d
    goto :label_004f
    :label_004d
    sget-object v4, Lcom/tencent/mm/sdk/platformtools/a3;->a:Landroid/content/Context;
    :label_004f
    const-class v5, Landroid/view/WindowManager;
    invoke-static {v4, v5}, Lb3/l;->getSystemService(Landroid/content/Context;Ljava/lang/Class;)Ljava/lang/Object;
    move-result-object v4
    check-cast v4, Landroid/view/WindowManager;
    if-eqz v4, :label_0074
    invoke-interface {v4}, Landroid/view/WindowManager;->getCurrentWindowMetrics()Landroid/view/WindowMetrics;
    move-result-object v4
    invoke-virtual {v4}, Landroid/view/WindowMetrics;->getWindowInsets()Landroid/view/WindowInsets;
    move-result-object v4
    invoke-static {}, Landroid/view/WindowInsets$Type;->navigationBars()I
    move-result v5
    invoke-virtual {v4, v5}, Landroid/view/WindowInsets;->getInsets(I)Landroid/graphics/Insets;
    move-result-object v4
    iget v4, v4, Landroid/graphics/Insets;->bottom:I
    iget v5, v1, Landroid/util/DisplayMetrics;->heightPixels:I
    sub-int/2addr v5, v4
    iput v5, v1, Landroid/util/DisplayMetrics;->heightPixels:I
    goto :label_0074
    :label_0071
    invoke-virtual {v0, v1}, Landroid/view/Display;->getMetrics(Landroid/util/DisplayMetrics;)V
    :label_0074
    return-object v1
.end method
