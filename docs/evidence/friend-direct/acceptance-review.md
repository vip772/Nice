# 好友直达配置、目录与容量独立复核

## 任务现场与范围

- 基准：`dev`，`d8b8def94397cf693d521b52c7bcaff3864f949b`。工作区包含其他实施者的未提交生产修改；本审查不覆盖、不暂存、不提交或推送这些修改。
- 用户本轮范围：历史发言记录设置移除说明、左划引用停顿修复、悬浮群聊统计下新增默认关闭的“好友直达”。本记录负责独立配置、目录、绑定及容量回归，不能代替整个功能的交付证明。
- 固定清单：①现行定义及绑定核对；②旧容量预期与独立分区覆盖；③轻量 JDK 验证及证据。当前 3/3 完成；运行时触摸、SQL、列表和原生导航由主实施及对应专项记录继续验收。
- 本复核修改：新增 [FriendDirectSettingChecks](../../../core/src/test/java/com/nice/mm/core/FriendDirectSettingChecks.java)，更新 [UiFoundationChecks](../../../core/src/test/java/com/nice/mm/core/UiFoundationChecks.java)、[项目检查入口](../../../scripts/check_project.py)及三处旧容量预期：[统计设置检查](../../../core/src/test/java/com/nice/mm/core/FloatingGroupStatisticsSettingChecks.java)、[通知设置检查](../../../core/src/test/java/com/nice/mm/core/CustomNotificationSettingChecks.java)、[通知容量夹具](../../../scripts/fixtures/custom-notification-resources/NotificationBudgetChecks.java)。生产实现及版本未由本复核修改。

## 生效链及配置核对

- [FloatingGroupStatisticsSettings](../../../core/src/main/java/com/nice/mm/core/feature/FloatingGroupStatisticsSettings.java) 为 `friend_direct` 声明独立 `friend_direct.enabled` Boolean、默认 `false`、`INCLUDE` 备份、单独设置集合和 `floating-extension/group-statistics/friend-direct` 路由；原统计 `ALL_SETTINGS` 仍仅含自身开关。
- [FeatureDefinitions](../../../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java) 为好友直达登记独立定义，进程 `com.tencent.mm`、版本 `3180L`，关键词为“好友直达 群内好友 群聊好友 私聊 头像 昵称”。未增加“悬浮扩展”或“悬浮群聊统计”搜索结果；目录总数为 46，“悬浮扩展”仍命中 4 项。
- [RuntimeFeatures](../../../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java) 绑定真实 [FriendDirectFeature](../../../runtime/src/main/java/com/nice/mm/runtime/features/frienddirect/FriendDirectFeature.java)，转交 [FriendDirectInstaller](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectRuntime.kt)。JDK 绑定检查执行真实表与注册器，业务安装器及 Android Application 为明确替身；验证默认关闭不执行安装器，以及缺失／多余绑定均拒绝。
- 设置页路由别名由 [FeatureScreens](../../../app/src/main/java/com/nice/mm/ui/FeatureScreens.kt) 导入原统计页；[FloatingExtensionPage](../../../app/src/main/java/com/nice/mm/ui/FloatingExtensionPage.kt) 在统计开关下方使用 Nice `PaymentSwitchRow` 单独持久化好友直达，未新增说明段落。
- [历史发言记录设置页](../../../app/src/main/java/com/nice/mm/ui/GroupMemberHistoryPage.kt) 当前只保留标题和开关。此项为源码阅读结论，未在本复核中执行 Compose 或设备布局验证。
- 新 core 检查执行统计与好友直达四种组合的本地和备份往返、旧 schema 迁移、错误类型拒绝、独立激活及已开启目录；未把统计关闭自动变为好友直达关闭。

## 预算与实际持有边界

资源数字读取当前生产定义和实际 JDK 输出，属于准入声明，不是进程 RAM、ART 对象大小或 GC 数据。

| 资源 | 原声明 | 好友直达增量 | 当前声明／上限 | 核对依据 |
| --- | ---: | ---: | ---: | --- |
| 缓存字节 | 553680896 B | 17825792 B（17 MiB） | 571506688 B／571539456 B | 独立工作区 16 MiB 与 UI 1 MiB；总上限为 545 MiB + 64 KiB，余 32768 B |
| 缓存条数 | 21871 | 2 | 21873／65536 | 两个独立加权 claim |
| 通用／转交句柄 | 1156／454 | 2／2 | 1158／456，各全局上限 8192 | 运行时 owner 与目录能力租约；缓存包装及任务 owner 另占会话槽 |
| 任务槽 | 76 | 1 | 77／2048 | 一个串行 worker；完成回调在 TaskOwner 退出计费后派发 |
| 能力租约 | 53 | 1 | 54／1024 | 独立只读目录租约 |
| 独占修改／observe／after／scoped | 443／32／235／4 | 全部 0 | 443／32／235／4 | 不新增原生 Hook，使用统计弱发布源及自己的实际 decor 子 View |

- 本复核仅修正测试中已过期的精确上限公式，没有修改全局或单功能生产预算。
- [新测试](../../../core/src/test/java/com/nice/mm/core/FriendDirectSettingChecks.java) 使用真实 `ResourceBudget` 及生成分区：统计与好友直达各占满自己的分区；好友直达超 1 B 拒绝且原 claim 不变；释放好友直达后统计份额完整；最后全部归零。
- [通知检查](../../../core/src/test/java/com/nice/mm/core/CustomNotificationSettingChecks.java) 原先的全局“恰好到限准入／超 1 B 拒绝”及每类别分区边界逻辑保持并执行通过，未削弱为仅检查小于等于上限。
- 工作区 16 MiB 与 UI 1 MiB 是否覆盖所有运行时正常、备用、失败及跨代持有，需结合运行时专项的 SQL、头像、关闭、迟到回调与拒绝证据；本 JDK 配置检查本身不证明真实对象峰值。

## 触摸与生命周期源码复核

- [统计表面](../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingGroupStatisticsSurface.kt) 创建的文字始终 `isClickable=false`、`isFocusable=false`；恢复时撤销 [弱交互源](../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingStatisticsInteraction.kt)。
- [好友直达运行时](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectRuntime.kt) 当前使用实际 decor 子 View 接收标签矩形内的点击，弥补 `ViewOverlay` 不能常规接收触摸的风险；仅在该独立 owner 激活时挂载，关闭、暂停或源失效时移除，不替换原生点击／触摸监听器。
- [列表](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectDialog.kt) 使用五行视口、可回收 ListView、头像和昵称，最多保留 3 个 32 行文本页与 8 个头像；使用已有 Nice 运行时主题窗口。实际居中位置、五行可视效果、命中坐标和滚动触感仍待设备验收。
- 真实 feature 配置通知、账号切换、失败清理、迟到结果、两种开关顺序及至少 20 轮运行时启停，不由本次 JDK core 通过替代。未重新验证既有 HostRuntime 配置广播链；其工作树实现由主实施统一检查。

## 本地验证

[机器结果](core-jdk-20261201/result.json)记录命令、返回码和输入一致性；[命令清单](core-jdk-20261201/commands.json)包含完整 javac 参数与逐组执行记录。

| 验证 | 返回码 | 证据与边界 |
| --- | ---: | --- |
| 当前全部 160 个 core Java 源码，`javac -J-Xmx256m --release 17 -Xlint:all -Werror` | 0 | [编译日志](core-jdk-20261201/core-compile.log)；全部生产 core 与测试编译 |
| 现行项目入口列出的全部 49 组 core suite | 均 0 | [结果及逐组命令](core-jdk-20261201/result.json)；包含框架、TaskOwner、FeatureContext、配置、目录、通知和新增好友直达 |
| 新好友直达独立配置与预算 | 0 | [专测日志](core-jdk-20261201/FriendDirectSettingChecks.log) |
| 通知全局及各类别到限／超限 | 0 | [通知 core 日志](core-jdk-20261201/CustomNotificationSettingChecks.log) |
| `python3 scripts/feature_guardrails.py` | 0 | [日志](core-jdk-20261201/feature-guardrails.log)；初步源码守卫，不是完整语义审查 |
| `python3 scripts/check_feature_bindings.py` | 0 | [日志](core-jdk-20261201/feature-bindings.log)；真实注册表与 core，安装器／平台替身 |
| `python3 scripts/check_custom_notification_resources.py --work <本目录>/core-jdk-20261201/notification --suite budget` | 0 | [日志](core-jdk-20261201/notification-budget.log)、[专用结果](core-jdk-20261201/notification/resources-a3b1cf5738/result.json)；当前生产共享适配器及明确 ABI 替身 |

本次验证的全部 core 输入及项目 suite 清单前后无漂移。[格式与链接检查](core-jdk-20261201/format-and-links.json)确认 `git diff --check` 返回 0、新增测试与文档无尾随空白、文档本地链接均存在、暂存区为空。未执行完整 `check_project.py` 后续串行夹具、完整 SDK／Compose、Gradle、APK、CI 或任何手机操作；这些项目不得记为本复核已通过。

通知资源夹具生成的 25 个 Java 替身和 226 个 class 文件已移到仓库外临时目录 `/tmp/nice-friend-direct-notification-resources-a3b1cf5738/`，临时编译产物不进入 Git，也不参与后续项目源码扫描。移动前核实源／目标绝对路径及目标不存在；原证据目录仅保留两份 `.log` 和两份 `.json`，内容逐字节不变。历史命令保留当时的原始编译路径；实际移动位置及数量见[移动回执](core-jdk-20261201/generated-artifacts-relocation.json)。

## 交付边界

- 本范围源码、容量回归及证据完成；完整生产运行时和项目验证由主代理统筹，避免手机并行大型编译。
- Android／R8、ART、原生数据库结果、真实头像／导航、居中与五行／大字体／横竖屏、实际点击及滚动均待验收。
- 左划停顿修复的首帧、同设备同条件关闭／单开／多开、至少 60 分钟内存、GC、CPU 和帧耗时不在本配置复核中给出通过结论。
- 本复核不涉及 Git 交付；HEAD 未由本复核改变，不暂存、不提交、不推送。
