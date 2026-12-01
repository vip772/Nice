# Nice 1.0.136（145）本轮实现与交付

## 用户范围与执行约束

基准为 `dev@d8b8def94397cf693d521b52c7bcaff3864f949b`。本轮在干净工作树开始实施，五个子代理分别承担引用修复、好友直达运行时、设置页、宿主／资源审查及配置／备份复核。共享工作树改动统一整合，不重置、清理或覆盖其他实施者的文件。

用户授权四项工作，并要求更新版本、统一中文提交推送：

1. 删除历史发言记录设置说明，保留标题、开关和功能。
2. 减少聊天左划引用抬起时的停顿，保留原引用及关联业务。
3. 在悬浮群聊统计设置页内、原启用项下面新增独立默认关闭的“好友直达”。点击统计后居中显示当前群内好友头像、昵称，排除自己及非好友，最多可见五行并可滚动，点击进入私聊；关闭后统计继续显示但不可点击。
4. 用户随后补充一体式悬浮标题栏背景偏灰，纳入同一次修复与交付。截图仅用于识别现象，未复制用户图片、联系人或聊天内容入仓库。

使用 `nice-project`、`hero-anti-overdefense` 和 `material-design-3`。app 沿用 Nice Material3 页面与共享设置行；runtime 使用项目原生主题机制，不引入 Compose。继续沿用原生 libxposed API102。不运行 Gradle、不构建 APK、不操作手机或微信、不追踪 CI，来源 pl 保持只读。

## 实现与生效链

[历史发言设置页](../../../app/src/main/java/com/nice/mm/ui/GroupMemberHistoryPage.kt)仅移除说明 Text；原开关及群成员资料页的原生历史入口未修改。

[引用运行时](../../../runtime/src/main/java/com/nice/mm/runtime/host/swipe/SwipeQuoteRuntime.kt)原先在抬起后，为不存在的旧式 setter 展开原消息全部父类字段并读取无关消息 ID。真实 3180 footer 只有 `V1(String,long,p95.i)`，没有这两个旧 setter。现在安装 worker 在既有有界元数据缓存中记住匹配列表，包括空结果；有 setter 才使用原对象优先及同 ID 包装回退。原生引用、键盘和 UI 仍走主线程，原 6／52／32／132dp 手势规则与 96ms 复位保持。旧生产同夹具确定性失败及当前通过见[引用审查](../swipe-quote/swipe-latency-20261201/REVIEW.md)。源码证明减少了可达的多余工作，未据此报告设备毫秒或帧率改善。

[统计设置页](../../../app/src/main/java/com/nice/mm/ui/FloatingExtensionPage.kt)的原启用项下方使用 Nice `PaymentSwitchRow` 保存好友直达开关；[路由](../../../app/src/main/java/com/nice/mm/ui/FeatureScreens.kt)将独立目录路由精确导回原统计页，没有新增分类同级条目或页面。

`friend_direct` 独立定义及 `friend_direct.enabled` 默认 false、INCLUDE、唯一 activation switch，经标准配置、宿主通知、`HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → FriendDirectFeature → FriendDirectInstaller` 生效。原统计配置集合和生命周期归属不变。搜索／已开启目录共 46 项，原“悬浮扩展”搜索仍为 4 项。

[目标群查询](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectQuery.java)在工作线程内执行本地群成员与普通好友交集，明确排除自己、非好友、公众号、群及系统账号；昵称优先，空时备注／用户名。COUNT 不可用为 -1，PAGE 不可用为 null，与有效空名单分开；单页 32、最多 32,768 名单，成员串边界沿用 1 Mi 字符／4 MiB UTF-8。使用 OFFSET 支持 ListView 随机页，存在重复扫描成本，不承诺大群瞬时加载。

[好友直达运行时](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectRuntime.kt)只订阅模块统计的弱交互源，没有新增 Hook。由于 ViewOverlay 不接收普通触摸，使用独立 decor 子 View 对齐统计标签矩形；原生 listener／TouchDelegate 保持。自有 [触摸载体](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectHitTarget.kt)在超过 slop、移出矩形、多指或 CANCEL 后取消点击，矩形外不接管。

[列表](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectDialog.kt)沿 Nice 原生主题桥，显示前设置居中和尺寸；ListView 回收行，常规窗口五行可见，保留三个 32 行文本页及八张 96×96 头像。头像按可见行在同一受管理工作槽加载，下载／采样有界，取消／丢弃和真正失败分开处理；成功缓存淘汰、待请求取消和无目标结果回收允许以后重新绑定，真正失败不会触发自动重试循环。选择后关闭名单，使用现有 `ChattingUI + Chat_User + finish_direct` 进入私聊。

群／账号／数据库／Activity／源代际变化隔离旧结果。多窗口先按当前 resumed decor 筛选统计源，再取最新源。FIRST／PAGE／AVATAR 同一串行任务，等待 TaskOwner 的真实 afterExit，不以 Future.done 代替退出；重复关闭已清 UI 不再制造新清理回调。关闭和失败的原生 remove／dismiss／回收仍保留所有权与计费，旧债未完成不允许新代越过。

一体式主标题使用独立的 Nice 表面入口：仅对无 tint／filter 的原生纯色中性背景按现有莫奈表面角色映射；莫奈未开启或关闭 surfaces 时仍使用 Nice 浅色 F7 表面，并保留源 alpha。自定义非中性色、图片与普通挂件沿用原逻辑。浅色／透明／深色往返保留源色，不把透明缓存当成新基线。

透明一体式主标题抑制 native outline 的内部阴影填充，复用既有 `FloatingFooterShadow` 在卡片矩形外绘制软边，保留 elevation／translationZ／clipToOutline。非透明标题及普通挂件保留 native 阴影。标题一体／分体共用最多 32 个视觉槽，包含退役债；迁移先清原 host，分体按实际 parent 移除。活动 split 弱持有，创建及失败清理阶段强保留恢复状态，实际摘层和属性恢复完成后才归还槽位。不新增 Hook、任务或预算。截图不能唯一确定原生灰底来源，真实像素仍待设备验收。

## 资源与独立共存

好友直达使用独立 `FeatureBudget(0,2,2,0,1,2,17MiB,1,0,0)`，会话槽 4。一个 cache wrapper 包含两条 claim：16 MiB SQL／头像互斥工作区、1 MiB UI／在途结果／失败恢复。一个 DIRECTORY 租约、两个通用／转交句柄、一个串行任务槽；不新建能力域、线程、Hook、轮询或后台常驻任务。

容量审查先核对现有统计的真实成员串、Set、Cursor 与恢复责任，未削减旧功能或借用其分区。好友查询与统计可并行，两个工作区必须分别申报；SQL 与头像在好友直达内部互斥复用工作区。当前缓存总声明 571,506,688 B，上限 571,539,456 B（545 MiB + 64 KiB），比基线各增 17 MiB，继续保留 32 KiB 余量。通知及新功能的刚好到限、超 1 B 拒绝断言保留。

这些数字是资源准入权重，不是进程 RAM／native SQLite 精确峰值或性能实测。完整推导、宿主声明、备选方案取舍及独立预算检查见[资源审查](resource-review.md)与[配置复核](acceptance-review.md)。

## 当前验证与失败记录

最终生产源码已冻结；完整 SDK 只编译一次，运行时关联检查直接使用该批生产 class，保留未变化的已编译平台／驱动，避免重复生产编译。最终回执前后均核对生产及夹具输入。

| 检查 | 当前已取得的证据 |
| --- | --- |
| 全部四模块真实 SDK37／API102／Compose 与 javac | 最终冻结 880 输入、80 依赖、0 重复类，Kotlin／Java 编译均 0，输入无漂移，Compose 内容入口检查通过；[最终结果](final/sdk-final/result.json)、[日志](final/sdk-final/compile.log)。首轮快照保留 |
| 项目及配置 | 最终完整 `check_project.py` 退出 0；[最终日志](final/project-final/check.log)。49 组 core、绑定与通知容量另见[独立复核](acceptance-review.md) |
| 好友交集 SQL | [日志](final/query.log)：33 断言、22 次真实 SQLite 查询、22/22 游标关闭、44 身份屏障，编译和执行均 0 |
| 统计及悬浮关联 | 最终 SDK 生产 class：20,674 断言、240 共存轮、29 安装失败位置，退出 0；[最终运行](final/runtime-final/statistics.log)、[回执](final/runtime-final/result.json)。早期 20,669／20,685 为各自历史快照，未混算 |
| 左划引用 | 最终完整 SDK 复用，四组 suite 全 0，总退出 0；[最终日志](final/swipe-final/check.log)、[复用回执](final/swipe-final/sdk-reuse.json)。旧生产同夹具业务断言失败 1；早期格式漂移导致的 r1 总退出 1 保留在[r1记录](final/swipe-quote-r1.md) |
| 好友直达运行时 | 最终 SDK 生产 class：11,355 断言、240 共存轮，退出 0；[最终运行](final/runtime-final/friend.log)、[回执](final/runtime-final/result.json)。分页、头像取消／淘汰重访、未退出 worker、双窗口、双向启停、失败清理均覆盖；早期失败及修正见[运行时审查](runtime/REVIEW.md) |
| 一体式标题 | 最终 SDK 生产 class 直接复用；平台／驱动编译和完整标题运行检查均 0。覆盖透明／不透明阴影切换、浅色中性 #EEEEEE 的 surfaces 开关与主题重入、深浅色往返、非中性色保护、分体实际 parent 迁移和前后移除失败债、32 槽及旧 overlay 退役；[最终回执](final/header-final/result.json)、[运行日志](final/header-final/runtime.log) |

引用首次旧对照在业务执行前因保留 classes7.dex 缺失退出 1，恢复同摘要输入后重新执行，未放宽断言。好友运行时早期专项补齐 DialogInterface、Dialog 构造、heightPixels 等 Android 替身缺项；控制刷新按实际恢复信号推进，未把 fixture apply 缺失归为生产失败。具体原始日志随对应专项保留。

## 交付与实机边界

版本已按用户要求改为 1.0.136／145；Git 交付需以最终中文提交、联网 origin/dev 同 SHA 和干净工作区核验后完成，不以开始前干净状态替代当前核验。

本地 SDK／JVM／SQLite 只能证明列明的类型、生产算法及明确替身行为。Android/R8、ART、真实账号数据库／头像网络／私聊跳转、居中及五行／大字体／横竖屏、统计矩形触摸、标题实际像素，以及至少 60 分钟同条件帧耗时／CPU／GC／线程／内存趋势仍待用户实机验收。本轮不将源码通过写成所有设备卡顿或灰底已经实机验收。
