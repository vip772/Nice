# 悬浮群聊统计

入口：功能 → 美化功能 → 悬浮扩展 → 悬浮群聊统计。功能 ID 为 `floating_group_statistics`，默认关闭；独立开关不依赖悬浮标题栏、悬浮输入框或首页悬浮底栏。

## 功能与来源

从只读 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 的 `GroupMemberStatisticsRuntime`、`GroupMemberStatisticsSurface` 及 `WeChatContactApi.getGroupMemberStatistics` 移植。在群名下方显示男、女、未知和好友人数；好友人数排除自己，未知包含资料缺失或性别字段不能识别的群成员，成员 ID 先去重。普通群与 `@im.chatroom` 均沿用来源判断。

进入群聊或切换群聊时读取本地数据库，同一可见页面复用结果；没有手动刷新、定时轮询或额外网络查询。初始显示破折号，读取失败显示“群员统计暂不可用”，不伪造零人数。离开群聊、私聊、关闭及失效账号时撤下统计行。性别图标优先使用宿主原生资源，资源不可用时保留可读文字。

## Nice 接入

设置页使用现有 Nice Material 3 页面及开关；分组、搜索、已开启目录和真实路由 `floating-extension/group-statistics` 统一。唯一持久字段 `floating_group_statistics.enabled` 明确 INCLUDE，进入统一配置持久化及备份恢复；旧配置补默认关闭。统计结果、成员、数据库和账号身份不写入持久配置或备份。

支持微信 8.0.78（3180）主进程，宿主应用 ClassLoader。安装在工作线程解析签名、原生资源与数据库身份；账号未就绪沿现有 WAITING／有界恢复链处理。`HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → FloatingGroupStatisticsFeature → FloatingGroupStatisticsInstaller` 负责真实安装与状态反馈。

查询使用 Nice 共享任务，主线程仅执行已解析的身份检查、轻量调度及有界视图布局处理。单代最多一个 SQL 读取，快速切群只保留最新候选；旧结果依照页面票据及账号／数据库身份丢弃。取消任务仍等待实际退出，UI 清理失败保留记录及预算，阻止旧代未释放时重装。

统计单独开启时保留原有内嵌标题区与 3dp 间距。与悬浮标题栏共存时，统计行放入标题当前父容器的 `ViewGroupOverlay`，不扩高原生标题或标题根，因此一体式背景／outline 不会被统计高度撑大，统计也不受标题自身圆角裁剪。统计顶边相对当前可见标题卡面底边留 2dp：一体式采用标题实际高度，分体式采用缓存卡面根到标题的实际位置及 translation；阴影外扩不计入布局。overlay 坐标使用标题与父容器的窗口位置差，覆盖普通聊天重挂与独立 `ChattingUI` 窗口级标题路径，父层变化先撤旧行。请求的总高度仍通过现有弱引用桥交给标题下卡片、置顶消息、角标与列表偏移；任一功能关闭后只撤回自身状态，标题退役恢复完成前继续保留原有交接责任。

## 好友直达（1.0.136／145）

原统计启用项下方新增默认关闭的“好友直达”。开启后点击当前群统计行，使用 Nice 主题居中显示本群内已添加好友的头像和昵称，排除自己及非好友；常规窗口最多显示五行，可上下滚动，点击进入私聊。关闭好友直达只撤自己的点击载体及名单，统计继续显示。两开关分别保存，好友直达未增加悬浮扩展分类同级条目。

其独立 ID 为 `friend_direct`、配置 `friend_direct.enabled` 为 INCLUDE，搜索路由映射回本设置页。统计原配置、Hook 与 17 MiB 声明保留；好友直达另有独立的 16 MiB 工作区及 1 MiB UI 封套，不能借用或削减统计资源。入口、查询、触摸与验证边界见[好友直达说明](FRIEND_DIRECT.md)和[本轮记录](evidence/friend-direct/REVIEW.md)。下方原接入数字与回归结果保留为历史快照。

## 资源及验证

新增两条加权预约：16 MiB 串行查询临时空间和 1 MiB 有界 UI／失败清理空间；普通内嵌行与悬浮 overlay 清理记录合计最多 16 个；overlay 另保留同一 State 的有界清理账本，标题弱引用退役后仍能撤下存活父层持有的行。remove 或恢复失败保留记录、预约及重装门禁，显式清理重试成功后才归还；不新增 Hook、监听、轮询或任务槽，不缓存完整联系人或 lvbuff。全局缓存申报准入上限由 511 调整为 528 MiB；申报额度不等于进程 RAM 或实测峰值。查询边界为成员列表 1 Mi UTF-16 单元、4 MiB UTF-8、32,768 个唯一成员及每批 200 个 ID；超限明确不可用。

完整资源推导、原生签名、兼容与历史检查结果见[接入审查](evidence/floating-group-statistics/REVIEW.md)。本次 overlay 修复通过 853 项真实 SDK/API102/Compose 编译，当前专项退出 0：20,692 条断言、240 轮标题／输入框共存，普通／窗口级、一体／分体、位移、双向启停及关闭、20 次布局重入，以及 remove 失败／弱标题退役保留计费重试；标题专项亦通过。首次 SDK 路径／依赖不足，以及夹具缺少 RelativeLayout 常量、Color.alpha 和 RectF 几何方法的失败均保留，详见[本轮审查与回执](evidence/floating-customization-20261130/REVIEW.md)。本地 SDK／JVM 检查只证明其明确覆盖的源码、类型与替身行为。Android／R8、ART 原生 Hook、真实统计和布局、横竖屏／大字体、反复切群，以及至少 60 分钟同条件帧耗时、CPU、GC 与内存趋势均待用户实机验收。不运行 Gradle／本地 APK、不操作微信、不追踪 CI。
