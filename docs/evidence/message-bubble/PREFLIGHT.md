# 消息气泡前置核查（实现前）

## 来源和原能力

只读pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`，来源目录 `app/src/main/java/t/mma/hooks/items/messagebubble/` 五文件1606行已读完；页面 MiuixSettingsPagePart10.kt 的 MessageBubbleMiuixPage／AssetRow同步核查。来源文件哈希见source-inventory.json。

- 独立功能message_bubble，启用／独立深色均默认false；14槽：普通左右浅深4、红包左右浅深4、转账左右浅深4、系统浅深2。删除图片恢复原生；仅同类深色回退同类浅色，没有“红包没图回退普通”等额外规则。
- 支持文字、语音、VoIP、引用正文、群接龙、红包、转账、系统／拍一拍／折叠系统消息；聊天记录不作为普通引用气泡。保留原消息分类、原生holder／clickArea／资源优先级和正文匹配，不扩成任意卡片换图。
- 普通图片拉伸；编译NinePatch和带透明一像素黑标边的原始九宫格解析，padding、alpha、ColorFilter、按压0.82系数均保留。32MiB／图、最长边2048、像素≤2000000，不擅自降低原上限。
- 原文字对比度4.5阈值，按图片采样亮度0.58推荐黑白；普通消息在消息文字功能接管时不自动对比度，红包／转账／系统保留原规则。关闭比较恢复不能覆盖显式文字功能和微信后写。

## 实际宿主与共享链

先DexSQL，再JADX上下文，再Smali：本轮查询记录host-item-dexsql.txt与host-dispatch-dexsql.txt，精确smali为host-item.smali.txt。源字符串锚点MicroMsg.MvvmChattingItem／[onBindView]对应3180实例非抽象public：

`xl5.g.h(vv5.s0,vv5.c,int,int,boolean,java.util.List):void`。

类位于classes11.dex，JADX正常模式未能重建此长方法；另用--show-bad-code／debug阅读指令上下文，Smali核对holder.itemView.getTag()→h0、message参数am5.d和绑定设置。**不把JADX失败生成的throw当原生真实行为**。调用者以虚方法vv5.r.h分发，classes10.dex的WxRecyclerAdapter C0/D0/E0/F0都有该调用；不同声明不能误认成不存在调用者。不改到full E0替代原item触发。

Nice已有MessageTargets.item精确签名＋受限DEX备用；备用需要一个DEX能力租约，必须在最终声明保留，不能只看正常签名记0。SharedChatBindings仅精确item需准入新所有者；同目标已有message_details修改包装、anti_recall／chat_time_style成功观察。full E0上的消息文字、艾特、引用及full→item嵌套是间接关联。宿主一次、失败原异常、成功观察阶段和独立卸载额度保留均不可破坏。

拟完整链：16字段统一定义／INCLUDE备份 → app选图在既有有界worker验证并导入不可变nice-media引用 → ConfigStore／ConfigProvider通知 → HostRuntime.refresh／FeatureRegistry.apply → RuntimeFeatures真实安装器 → worker准备图片和定位 → FeatureContext修改包装item → 前恢复旧绑定、原生一次、成功后按来源选择并挂载 → 主线程比较恢复／失败保留／旧代失效。

只微信3180主进程／宿主ClassLoader；无额外网络、位置、联系人或系统权限；选图使用app ActivityResult，不能搬来源全局onActivityResult Hook／强Activity表／每次新Thread。

## 必须消除的源架构问题

1. 源Store全局14槽缓存、绑定时2秒磁盘探测／解码；Nice改为worker准备不可变图片、绑定只读内存，不在主线程读盘或解码。准备与配置变更须明确失败，不用轮询补图。
2. 源restoreOriginal无比较背景／padding且无完整关闭；Nice需预写入登记、逐项恢复、原生后写保留，失败清理继续计费和阻止新代。
3. 背景使用既有MonetSurfaceHandoff.claimBackground／releaseBackground独立claim，不用suspend布尔覆盖其他所有者；必须在捕获前归还莫奈。消息文字前景优先和自动对比度之间需要显式协作，不能捕获其他功能临时色当原生或在关闭时清掉他人标记。此部分尚未实现／验证。
4. 源反射缓存／递归／ThreadLocal栈未有限额，Nice需按256类、holder字段、有限节点／深度／文字／嵌套次数建立额度和失败回滚，不静默减少匹配范围。

## 资源预算前置推导（非已应用）

当前首页完成后34功能申报106528768 B，缓存上限106954752 B（102MiB），余量425984 B。原14槽均允许2000000像素ARGB8888，不能用2～4MiB图片预算声称保留原能力。

候选图片／状态封套128MiB：14×8MiB稳态上界112MiB（每图实际像素payload≤8000000B），一个解码／原九宫格裁剪在途8MiB，加8MiB容纳恢复义务、ColorStateList、元数据／弱索引和drawable状态。实际bitmap allocationByteCount、分配前后准入、原始图与裁剪图短暂共存、异常图释放和外部Drawable别名退出都必须进一步实施／测试；该推导不是RAM实测，不是已调整额度。

允许按实际引用去重相同图片，但不能假定14槽相同来缩小必要峰值。不能把旧代仍有恢复义务或仍被宿主持有的位图回收／预算提前归还。缺图维持来源原生／同类浅色回退；超额拒绝，不降低分辨率换过检。

附件：14×32MiB=448MiB源能力；当前PaymentBackupArchive64项／256MiB总量不足，单图100MiB已足够。候选兼容上限为原64项／256MiB预算加新增14项／448MiB，即78项／704MiB；仅磁盘／流式归档上限，不在堆一次分配704MiB。改动前须覆盖PaymentMediaStore引用收集、所有旧备份直接消费者、损坏／超额拒绝和失败保留；不能只恢复路径。此调整尚未应用，最终应以真实实现峰值／分区验证定数。

不压缩消息文字／莫奈等现有资源，他们各自保存不同恢复义务；共享物理Hook仍通过适配器，不重复装原生Hook。最终运行句柄、任务、缓存、租约、清理队列数量在资源适配器实现后逐项核定，不能以本初算代替最终审查。

## 当前边界

前置源码核查完成，可开始实现；尚无气泡生产链安装、UI、备份或共存通过证据。原功能图片算法可先作为未注册叶节点移植及编译，不展示未实现功能。最后统一冻结并测试整个工作树，首页冻结为前阶段历史，不冒充整合后已验证。