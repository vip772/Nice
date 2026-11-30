# 悬浮群聊统计

入口：功能 → 美化功能 → 悬浮扩展 → 悬浮群聊统计。功能 ID 为 `floating_group_statistics`，默认关闭；独立开关不依赖悬浮标题栏、悬浮输入框或首页悬浮底栏。

## 功能与来源

从只读 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 的 `GroupMemberStatisticsRuntime`、`GroupMemberStatisticsSurface` 及 `WeChatContactApi.getGroupMemberStatistics` 移植。在群名下方显示男、女、未知和好友人数；好友人数排除自己，未知包含资料缺失或性别字段不能识别的群成员，成员 ID 先去重。普通群与 `@im.chatroom` 均沿用来源判断。

进入群聊或切换群聊时读取本地数据库，同一可见页面复用结果；没有手动刷新、定时轮询或额外网络查询。初始显示破折号，读取失败显示“群员统计暂不可用”，不伪造零人数。离开群聊、私聊、关闭及失效账号时撤下统计行。性别图标优先使用宿主原生资源，资源不可用时保留可读文字。

## Nice 接入

设置页使用现有 Nice Material 3 页面及开关；分组、搜索、已开启目录和真实路由 `floating-extension/group-statistics` 统一。唯一持久字段 `floating_group_statistics.enabled` 明确 INCLUDE，进入统一配置持久化及备份恢复；旧配置补默认关闭。统计结果、成员、数据库和账号身份不写入持久配置或备份。

支持微信 8.0.78（3180）主进程，宿主应用 ClassLoader。安装在工作线程解析签名、原生资源与数据库身份；账号未就绪沿现有 WAITING／有界恢复链处理。`HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → FloatingGroupStatisticsFeature → FloatingGroupStatisticsInstaller` 负责真实安装与状态反馈。

查询使用 Nice 共享任务，主线程仅执行已解析的身份检查、轻量调度及有界视图布局处理。单代最多一个 SQL 读取，快速切群只保留最新候选；旧结果依照页面票据及账号／数据库身份丢弃。取消任务仍等待实际退出，UI 清理失败保留记录及预算，阻止旧代未释放时重装。

统计行按真实测量高度扩展标题区；悬浮标题栏开启时通过专用几何桥将高度交给标题下卡片、置顶消息、角标与列表偏移计算。标题栏退役直至异步恢复完成仍持有几何归属，随后让独立统计恢复原生标题布局。

## 资源及验证

新增两条加权预约：16 MiB 串行查询临时空间和 1 MiB 有界 UI／失败清理空间；最多 16 个弱布局／统计行记录，不缓存完整联系人或 lvbuff。全局缓存申报准入上限由 511 调整为 528 MiB；申报额度不等于进程 RAM 或实测峰值。查询边界为成员列表 1 Mi UTF-16 单元、4 MiB UTF-8、32,768 个唯一成员及每批 200 个 ID；超限明确不可用。

完整资源推导、原生签名、兼容与检查结果见[接入审查](evidence/floating-group-statistics/REVIEW.md)。本地 SDK／JVM 检查只证明其明确覆盖的源码、类型与替身行为。Android／R8、ART 原生 Hook、真实统计和布局、横竖屏／大字体、反复切群，以及至少 60 分钟同条件帧耗时、CPU、GC 与内存趋势均待用户实机验收。不运行 Gradle／本地 APK、不操作微信、不追踪 CI。
