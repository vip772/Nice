.method public final v2(ZLjava/lang/Runnable;)V
    .locals 5

    const-wide/16 v0, 0xc8

    const/4 v2, 0x0

    if-eqz p1, :cond_2

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    if-nez p1, :cond_0

    invoke-virtual {p0}, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->b1()V

    :cond_0
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/ViewPropertyAnimator;->cancel()V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->getVisibility()I

    move-result p1

    const/high16 v3, 0x3f800000    # 1.0f

    if-nez p1, :cond_1

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->getAlpha()F

    move-result p1

    cmpl-float p1, p1, v3

    if-nez p1, :cond_1

    if-eqz p2, :cond_5

    invoke-interface {p2}, Ljava/lang/Runnable;->run()V

    goto/16 :goto_1

    :cond_1
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    const/4 v4, 0x0

    invoke-virtual {p1, v4}, Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;->setVisibility(I)V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1, v2}, Landroid/view/View;->setAlpha(F)V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v0, v1}, Landroid/view/ViewPropertyAnimator;->setDuration(J)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v3}, Landroid/view/ViewPropertyAnimator;->alpha(F)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, p2}, Landroid/view/ViewPropertyAnimator;->withEndAction(Ljava/lang/Runnable;)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/ViewPropertyAnimator;->start()V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    iget-object p2, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->m:Lst5/i;

    invoke-interface {p2}, Lst5/i;->getText()Landroid/text/Editable;

    move-result-object p2

    invoke-virtual {p2}, Ljava/lang/Object;->toString()Ljava/lang/String;

    move-result-object p2

    invoke-virtual {p1, p2}, Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;->setToSendText(Ljava/lang/String;)V

    goto :goto_1

    :cond_2
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    if-eqz p1, :cond_4

    invoke-virtual {p1}, Landroid/view/View;->getVisibility()I

    move-result p1

    const/4 v3, 0x4

    if-eq p1, v3, :cond_4

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->getVisibility()I

    move-result p1

    const/16 v3, 0x8

    if-eq p1, v3, :cond_4

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->getAlpha()F

    move-result p1

    cmpl-float p1, p1, v2

    if-nez p1, :cond_3

    goto :goto_0

    :cond_3
    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/ViewPropertyAnimator;->cancel()V

    iget-object p1, p0, Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;->f:Lcom/tencent/mm/pluginsdk/ui/ChatFooterPanel;

    invoke-virtual {p1}, Landroid/view/View;->animate()Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v0, v1}, Landroid/view/ViewPropertyAnimator;->setDuration(J)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1, v2}, Landroid/view/ViewPropertyAnimator;->alpha(F)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    new-instance v0, Lcom/tencent/mm/pluginsdk/ui/chat/z4;

    invoke-direct {v0, p0, p2}, Lcom/tencent/mm/pluginsdk/ui/chat/z4;-><init>(Lcom/tencent/mm/pluginsdk/ui/chat/ChatFooter;Ljava/lang/Runnable;)V

    invoke-virtual {p1, v0}, Landroid/view/ViewPropertyAnimator;->withEndAction(Ljava/lang/Runnable;)Landroid/view/ViewPropertyAnimator;

    move-result-object p1

    invoke-virtual {p1}, Landroid/view/ViewPropertyAnimator;->start()V

    goto :goto_1

    :cond_4
    :goto_0
    if-eqz p2, :cond_5

    invoke-interface {p2}, Ljava/lang/Runnable;->run()V

    :cond_5
    :goto_1
    return-void
.end method
