.method public setText(Ljava/lang/String;)V
    .registers 3

    iget-object v0, p0, Lcom/robinhood/ticker/TickerView;->i:Ljava/lang/String;

    invoke-static {v0}, Landroid/text/TextUtils;->isEmpty(Ljava/lang/CharSequence;)Z

    move-result v0

    xor-int/lit8 v0, v0, 0x1

    invoke-virtual {p0, p1, v0}, Lcom/robinhood/ticker/TickerView;->d(Ljava/lang/String;Z)V

    return-void
.end method
