.method public final u2(ZLjava/lang/Runnable;I)V
    .locals 4

    const-wide/16 v0, 0xc8

    const/4 v2, 0x0

    if-eqz p1, :cond_2

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    if-nez p1, :cond_0

    invoke-virtual {p0}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->a1()V

    :cond_0
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/ViewPropertyAnimator;->cancel()V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->getVisibility()I

    move-result p1

    const/high16 v3, 0x3f800000    # 1.0f

    if-nez p1, :cond_1

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->getAlpha()F

    move-result p1

    cmpl-float p1, p1, v3

    if-nez p1, :cond_1

    if-eqz p2, :cond_5

    invoke-interface {p2}, Ljava/lang/Runnable;->run()V

    goto/16 :goto_1

    :cond_1
    const/4 p1, 0x0

    invoke-virtual {p0, p1}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->setAppPanelVisible(I)V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1, v2}, Landroid/view/View;->setAlpha(F)V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v0, v1}, Landroid/view/ViewPropertyAnimator;->setDuration(J)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v3}, Landroid/view/ViewPropertyAnimator;->alpha(F)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, p2}, Landroid/view/ViewPropertyAnimator;->withEndAction(Ljava/lang/Runnable;)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    new-instance p2, Lcom/tencent/mm/pluginsdk/ui/chat/x4;

    invoke-direct {p2, p0}, Lcom/tencent/mm/pluginsdk/ui/chat/x4;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;)V

    invoke-virtual {p1, p2}, Landroid/view/ViewPropertyAnimator;->setListener(Landroid/animation/Animator$AnimatorListener;)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/ViewPropertyAnimator;->start()V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1, p3}, Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->setUncertainEnterLocation(I)V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->B()V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Ljava/lang/Object;->getClass()Ljava/lang/Class;

    invoke-static {}, Ljava/lang/System;->currentTimeMillis()J

    move-result-wide p2

    new-instance v0, Ljava/lang/StringBuilder;

    invoke-direct {v0}, Ljava/lang/StringBuilder;-><init>()V

    invoke-static {}, Lgp0/j1;->b()Lgp0/m;

    move-result-object v1

    invoke-virtual {v1}, Lgp0/m;->l()Ljava/lang/String;

    move-result-object v1

    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    const-string v1, "_"

    invoke-virtual {v0, v1}, Ljava/lang/StringBuilder;->append(Ljava/lang/String;)Ljava/lang/StringBuilder;

    invoke-virtual {v0, p2, p3}, Ljava/lang/StringBuilder;->append(J)Ljava/lang/StringBuilder;

    invoke-virtual {v0}, Ljava/lang/StringBuilder;->toString()Ljava/lang/String;

    move-result-object p2

    iput-object p2, p1, Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;->e:Ljava/lang/String;

    new-instance p2, Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel$$a;

    invoke-direct {p2, p1}, Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel$$a;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;)V

    invoke-virtual {p1, p2}, Landroid/view/View;->post(Ljava/lang/Runnable;)Z

    goto :goto_1

    :cond_2
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/ViewPropertyAnimator;->cancel()V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->getVisibility()I

    move-result p1

    const/4 p3, 0x4

    if-eq p1, p3, :cond_4

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->getVisibility()I

    move-result p1

    const/16 p3, 0x8

    if-eq p1, p3, :cond_4

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->getAlpha()F

    move-result p1

    cmpl-float p1, p1, v2

    if-nez p1, :cond_3

    goto :goto_0

    :cond_3
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->h:Lcom/tencent/mm/pluginsdk/ui/chat/AppPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v0, v1}, Landroid/view/ViewPropertyAnimator;->setDuration(J)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v2}, Landroid/view/ViewPropertyAnimator;->alpha(F)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    new-instance p3, Lcom/tencent/mm/pluginsdk/ui/chat/y4;

    invoke-direct {p3, p0, p2}, Lcom/tencent/mm/pluginsdk/ui/chat/y4;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;Ljava/lang/Runnable;)V

    invoke-virtual {p1, p3}, Landroid/view/ViewPropertyAnimator;->withEndAction(Ljava/lang/Runnable;)Landroid/view/ViewPropertyAnimator;

    goto :goto_1

    :cond_4
    :goto_0
    if-eqz p2, :cond_5

    invoke-interface {p2}, Ljava/lang/Runnable;->run()V

    :cond_5
    :goto_1
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->m:Lst5/i;

    invoke-interface {p1}, Lst5/i;->q()V

    return-void
.end method
