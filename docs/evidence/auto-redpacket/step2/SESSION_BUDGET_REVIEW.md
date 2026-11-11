# 第2项正式路径资源预算核查（源码核查，非实机安装计数）

正式路径：RuntimeFeatures → AutoRedPacketFeature → ManagedPaymentConfiguration → RedPacketHooker。
默认关闭，仅 com.tencent.mm 主进程，versionCode 3180。FeatureDefinition Session上限96。

按当前固定构造路径逐项计数：

| Session资源 | 数量上界 | 所有者 |
|---|---:|---|
| 配置事务、Hook注册表、状态、统计恢复 | 4 | ManagedPaymentConfiguration、RedPacketSettings、RedPacketState、RedPacketStats |
| 主目录与通知头像目录的能力租约、目录封装 | 4 | 两个PaymentDirectory |
| 六个PaymentResources与各自主队列 | 12 | root/message/database/UI/reply/silent |
| 通知、Toast、声音及notifier关闭入口 | 4 | RedPacketNotifier |
| 通知投递 | 1 | RedPacketNotificationCenter |
| 新群重放队列、恢复与revision状态 | 3 | RedPacketNewGroupBlocker |
| UI监听清理 | 1 | PaymentUiResources |
| 收藏主队列及关闭入口 | 2 | PaymentFavoriteSender |
| 视频主队列与发送器 | 2 | PaymentVideoSender |
| 根关闭入口 | 1 | RedPacketHooker |
| 首次业务submit懒创建TaskOwner | 1 | FeatureContext |
| 选定后端物理Hook | ≤32 | PaymentHookRegistry → FeatureContext.modify |
| 合计 | ≤67 | 小于Session 96 |

Session中的通用own资源上界34，小于PAYMENT_HANDLES单功能64。Hook占用独立的paymentTargets单功能32和通用handles单功能32，未与PAYMENT_HANDLES混算。实际compat候选28物理目标/39回调订阅；其他后端见step03-hook-inventory-3180.json，候选并集不能同时计算为安装路径。

主线程回调共用PaymentMainQueue静态预算，单功能128、总256；组件拥有独立facade但共享计额。工作队列共用RuntimeServices SharedTasks(2,32,128)，TaskOwner单功能在途4。事务排队32；回复链32，每条步骤≤64，延迟执行资源另受PaymentReplyCapacity约束。通知、视频、UI、铃声各自保留既有组件容量和跨代计额。关闭失败须保留占额并阻止静默替换。

媒体：Nice附件64件/单件100MiB/总256MiB；宿主输入目录64件/单件100MiB/总256MiB。宿主成功发布输入保留给异步原生读取，不在功能关闭时删除。当前没有宿主完成回调可据以安全回收全部输入，因此该持久目录容量耗尽后会拒绝新附件；最终采用有界持久输入语义，不将其称为临时文件：内容寻址复用，复用前流式校验摘要，功能关闭拒绝新读取，已发布输入不提前删除；容量满拒绝新增。设置页明确说明容量与关闭语义。无可证明安全的宿主完成信号时不采用定时删除或盲目LRU。此项没有内存缓存、持久流、线程和轮询；磁盘持久数据由宿主应用数据清理释放。

内存、CPU、帧耗时及Android Hook实际安装数量留第3项实机验证。本表不构成内存改善证明。本地补充证据：archive-session-boundaries.log验证真实Session在67资源每个获取位置失败回滚与重新开启；installer-runtime.log验证生产AutoRedPacketFeature与真实定义/Registry/Context/Session，外部宿主、配置适配器和业务根明确为测试替身；joint-runtime-final.log执行真实RuntimeServices/API102代理回归，涵盖跨实例64资源预算、拒绝清理、失败释放保留占额和重试。分层证据不等于原生宿主完整安装计数，后者留第3项。
