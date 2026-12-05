# 多选菜单父组件与选中列表关联

本轮接入前已保留3180原生定位结果。以下为 DexSQL 生成的 `classes8.dex` 中 `Lcom/tencent/mm/ui/chatting/component/l5;->onClick(Landroid/view/View;)V` 的 Smali；JADX上下文保存在 `/tmp/nice-voice-tools-20261205/l5.java`，完整分支保存在同目录 `l5.smali`。本次接续读取这些实际结果，没有重新运行DexSQL／JADX或采集微信进程。

```smali
    const/4 v11, 0x1
    const/4 v15, 0x0
    invoke-direct {v9, v10, v11, v15}, Lcom/tencent/mm/ui/widget/dialog/k0;-><init>(Landroid/content/Context;IZ)V
    new-instance v10, Lcom/tencent/mm/ui/chatting/component/m5;
    invoke-direct {v10, v6}, Lcom/tencent/mm/ui/chatting/component/m5;-><init>(Lcom/tencent/mm/ui/chatting/component/l5;)V
    iput-object v10, v9, Lcom/tencent/mm/ui/widget/dialog/k0;->n:Lkj5/q4;
    new-instance v10, Lcom/tencent/mm/ui/chatting/component/n5;
    invoke-direct {v10, v6, v1, v14, v7}, Lcom/tencent/mm/ui/chatting/component/n5;-><init>(Lcom/tencent/mm/ui/chatting/component/l5;Ljava/util/List;Lck5/j;Landroid/view/View;)V
    iput-object v10, v9, Lcom/tencent/mm/ui/widget/dialog/k0;->s:Lkj5/v4;
    new-instance v7, Lcom/tencent/mm/ui/chatting/component/o5;
    invoke-direct {v7, v6}, Lcom/tencent/mm/ui/chatting/component/o5;-><init>(Lcom/tencent/mm/ui/chatting/component/l5;)V
    iput-object v7, v9, Lcom/tencent/mm/ui/widget/dialog/k0;->d:Lcom/tencent/mm/ui/widget/dialog/c1;
    new-instance v7, Lcom/tencent/mm/ui/chatting/component/p5;
    invoke-direct {v7, v6, v14}, Lcom/tencent/mm/ui/chatting/component/p5;-><init>(Lcom/tencent/mm/ui/chatting/component/l5;Lck5/j;)V
```

原生同一次onClick将同一l5父组件传给m5和n5，n5另接收选中List、ck5.j及View。新的两个owner在原构造器成功后记录弱身份及语音资格，在m5菜单创建中比较父组件，在n5点击时使用原生列表解析器。创建、点击与退出方法完整签名见[功能说明](../../../VOICE_TRANSFER.md)。这是原生声明和接线依据；实际ART Hook、菜单与消息发送尚待实机验收。
