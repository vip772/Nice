# file_id=7 method_idx=31411 source="/sdcard/微信/微信8078.apk" entry="classes16.dex" descriptor="Lcom/tencent/mm/ui/MMActivity;->initSwipeBack()V"
.method public initSwipeBack()V
    .registers 5

    invoke-super {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->initSwipeBack()V
    invoke-virtual {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->getSwipeBackLayout()Lcom/tencent/mm/ui/widget/SwipeBackLayout;
    move-result-object v0
    if-eqz v0, :label_00a1
    invoke-virtual {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->getSwipeBackLayout()Lcom/tencent/mm/ui/widget/SwipeBackLayout;
    move-result-object v0
    invoke-virtual {v0}, Landroid/view/ViewGroup;->getChildCount()I
    move-result v0
    if-lez v0, :label_00a1
    invoke-virtual {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->getSwipeBackLayout()Lcom/tencent/mm/ui/widget/SwipeBackLayout;
    move-result-object v0
    const/4 v1, 0x0
    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->getChildAt(I)Landroid/view/View;
    move-result-object v0
    invoke-virtual {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->getSwipeBackLayout()Lcom/tencent/mm/ui/widget/SwipeBackLayout;
    move-result-object v2
    invoke-virtual {v2, v0}, Landroid/view/ViewGroup;->removeView(Landroid/view/View;)V
    invoke-static {v4}, Lcom/tencent/mm/ui/a4;->c(Landroid/content/Context;)Z
    move-result v2
    if-eqz v2, :label_0063
    invoke-virtual {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->enableEdgeToEdgeWrapperLayout()Z
    move-result v2
    if-eqz v2, :label_0063
    new-instance v2, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;
    invoke-direct {v2, v4}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;-><init>(Landroid/content/Context;)V
    iput-object v2, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    const v3, 0x7f0a3208
    invoke-virtual {v2, v3}, Landroid/view/View;->setId(I)V
    iget-object v2, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    check-cast v2, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;
    iget-object v3, v4, Lcom/tencent/mm/ui/MMActivity;->statusBarStrategy:Lnt5/r;
    invoke-virtual {v2, v3}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setStatusBarStrategy(Lnt5/r;)V
    iget-object v2, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    check-cast v2, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;
    iget-object v3, v4, Lcom/tencent/mm/ui/MMActivity;->navigationBarStrategy:Lnt5/q;
    invoke-virtual {v2, v3}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setNavigationBarStrategy(Lnt5/q;)V
    iget-object v2, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    check-cast v2, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;
    invoke-virtual {v4}, Ljava/lang/Object;->getClass()Ljava/lang/Class;
    move-result-object v3
    invoke-static {v3}, Lkj5/f;->e(Ljava/lang/Class;)I
    move-result v3
    and-int/lit16 v3, v3, 0x4000
    if-eqz v3, :label_005f
    const/4 v1, 0x1
    :label_005f
    invoke-virtual {v2, v1}, Lcom/tencent/mm/ui/widget/EdgeToEdgeWrapperLayout;->setDisableNavigationBarContrastEnforced(Z)V
    goto :label_0077
    :label_0063
    iget-boolean v1, v4, Lcom/tencent/mm/ui/MMActivity;->fixStatusbar:Z
    if-eqz v1, :label_0070
    new-instance v1, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;
    const/4 v2, 0x0
    invoke-direct {v1, v4, v2}, Lcom/tencent/mm/ui/statusbar/DrawStatusBarFrameLayout;-><init>(Landroid/content/Context;Landroid/util/AttributeSet;)V
    iput-object v1, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    goto :label_0077
    :label_0070
    new-instance v1, Landroid/widget/FrameLayout;
    invoke-direct {v1, v4}, Landroid/widget/FrameLayout;-><init>(Landroid/content/Context;)V
    iput-object v1, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    :label_0077
    iget-object v1, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    new-instance v2, Landroid/widget/FrameLayout$LayoutParams;
    const/4 v3, -0x1
    invoke-direct {v2, v3, v3}, Landroid/widget/FrameLayout$LayoutParams;-><init>(II)V
    invoke-virtual {v1, v0, v2}, Landroid/view/ViewGroup;->addView(Landroid/view/View;Landroid/view/ViewGroup$LayoutParams;)V
    invoke-virtual {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->getSwipeBackLayout()Lcom/tencent/mm/ui/widget/SwipeBackLayout;
    move-result-object v0
    iget-object v1, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    invoke-virtual {v0, v1}, Landroid/view/ViewGroup;->addView(Landroid/view/View;)V
    invoke-virtual {v4}, Lcom/tencent/mm/ui/MMFragmentActivity;->getSwipeBackLayout()Lcom/tencent/mm/ui/widget/SwipeBackLayout;
    move-result-object v0
    iget-object v1, v4, Lcom/tencent/mm/ui/MMActivity;->mWrappingFrame:Landroid/view/ViewGroup;
    invoke-virtual {v0, v1}, Lcom/tencent/mm/ui/widget/SwipeBackLayout;->setContentView(Landroid/view/View;)V
    invoke-static {v4}, Lcom/tencent/mm/ui/a4;->c(Landroid/content/Context;)Z
    move-result v0
    if-eqz v0, :label_00a1
    iget-object v0, v4, Lcom/tencent/mm/ui/MMActivity;->mController:Lcom/tencent/mm/ui/ha;
    iget v1, v0, Lcom/tencent/mm/ui/ha;->s0:I
    invoke-virtual {v0, v1}, Lcom/tencent/mm/ui/ha;->E0(I)V
    :label_00a1
    return-void
.end method
