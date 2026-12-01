# 隐藏条目移植与底栏关闭日志修复审查

基线为 Nice `dev@700a5022cb3c8d8bd446487a2f47efd1955abc8d`；来源 pl/dev 为 `678d1bf887926c077eceacdd17f0989f3bd402dc`。版本保持 **1.0.135（144）**。移植阶段按要求只保留本地；用户在最终检查通过后最新要求“全部完成后说明提交推送”，本轮据此统一中文提交并正常推送 dev，实际 Git 结果由提交后现场核验。来源仓库只读。文中预算为资源准入声明，不是进程 RAM 实测。

## 范围、来源与配置

“功能 → 美化功能 → 隐藏条目”保留来源七个独立默认关闭选项：收藏、朋友圈、作品、小店与卡包、表情、主页电脑登录状态、输入框右侧语音图标。没有总开关；左侧语音切换及平板／手表登录提示保持。

来源生效链已核对：`MeEntryVisibilityFeature.kt`（含内嵌 runtime）、`MeEntryVisibility.kt`、`ExtraEntryVisibility.kt`、`ExtraEntryVisibilityRuntime.kt`、`MeEntryVisibilitySettingsProvider.kt` 以及 `MiuixSettingsPagePart10.kt` 对应设置段。保留原生隐藏键、图标 ID/tag、触发条件和行为，移除来源 UI/品牌特性依赖，仅适配 Nice 配置、主题、受管理 Hook 和生命周期。来源仓库没有写入。

新功能 ID 为 `me_entry_visibility`，route 为 `hidden-entries`。七个 Boolean 键均采用 `BackupPolicy.INCLUDE`；本地／备份经标准 schema 验证，缺字段保持默认关闭，未知类型拒绝。任一开关可激活功能；非空切换保留同一运行代并刷新现有页面，全关释放整代，再开建立新代。配置更新顺序为 SettingsModel／ConfigStore → HostRuntime.refresh → FeatureRegistry.apply → EntryVisibilityRuntime.configure。

[设置与原生键映射](../../../core/src/main/java/com/nice/mm/core/feature/MeEntryVisibilitySettings.java)、[页面](../../../app/src/main/java/com/nice/mm/ui/MeEntryVisibilityPage.kt)、[运行时](../../../runtime/src/main/java/com/nice/mm/runtime/host/entryvisibility/EntryVisibilityRuntime.java) 分别承担定义、Nice 展示和宿主行为。页面复用 `PaymentSwitchRow` 的 48dp 行，分类入口 52dp／水平 16dp；同页三组、Nice MaterialTheme／OutlinedCard、不嵌套滚动、不增加说明卡片。

## 宿主声明与 Hook 独立性

目标为微信 8.0.78（3180）主进程 `com.tencent.mm`，通过真实 Application ClassLoader 与原生 libxposed API102 安装。反射在安装控制线程按需解析并校验具体实例声明；不猜备用版本、不添加旧桥或全局 View Hook。

| 子功能 | 原生合同 | 订阅与共享 |
| --- | --- | --- |
| 我页面 | `g0.q():void`；`MoreTabUI.s` 的实际 adapter；`g0.g:Set` | q 独占；MoreTabUI 创建／resume 精确共享 |
| 右侧语音 | `ChatFooter.Z0(Context,AttributeSet)`／attached；`SpeechInputLayout.c(int)`／window visibility | attached 沿既有浮窗共享，其他三个独占；仅真实 Footer 内 `0x7f0a64c1` |
| 电脑登录 | `banner.l0.i():boolean`／`k(int)`，图标 p、行 n/f/h；MainUI.x、helper.h() | 两个 banner 方法独占，MainUI.resume 精确共享；仅 `0x7f11028b/0x7f110289` |

共十个修改订阅：六独占、三新增生命周期共享、一个既有 Footer attached 共享。新 [生命周期适配器](../../../runtime/src/main/java/com/nice/mm/runtime/SharedEntryLifecycleTargets.java) 保留沉浸的三个成功观察及置顶分组的 MainUI 成功观察，只准许隐藏条目修改；该功能使用局部 order=-1，使最终过滤在既有消费者之后完成。Footer 只新增该精确目标的所有者准入，物理容量仍为 3。没有放宽通用观察／修改冲突、全局回调排序或既有六个浮窗消费者权限。

[共享专项审查](SHARING_REVIEW.md) 记录实际生产管理器 33,410 断言／320 轮，以及浮窗全部直接消费者、安装／卸载失败与独立关闭。原生八类／十 Hook 方法及 helper 声明来自保留 DEX，见 [宿主证据](host-3180.json)。其中保留五份 DEX 的来源和哈希；本次没有重新独立核验原 APK 包版本和完整指纹，不能把声明证据扩写成当前设备 APK 全量复验。

## 所有权、线程与关闭恢复

“我”页只在原生重建期间临时叠加本功能隐藏键，finally 撤销本功能新增部分，保持原生隐藏键、返回／异常及一次原生调用。右侧语音与电脑行记录原可见性，原生更新前归还，成功后重新应用；关闭只覆盖仍为本功能写入的 GONE，保护其他后写。电脑关闭同时请求原生 BannerHelper 重建共享头部。

每类 owner 弱登记上限 32，语音／电脑恢复账本合计最多 128 View；超过容量不接管额外目标。语音首次开启对当前页面最多查找 4096 节点，仅一次 bootstrap。配置和清理切主线程合并，无周期轮询、逐帧重扫、延时重刷、后台解码或磁盘操作。关闭先失效旧代，再释放各自订阅／恢复 UI；失败项保留对象和状态缓存计费，清理未完成拒绝新代，迟到回调不重新写 UI。配置在七项非空组合之间变化时保留已登记 adapter/helper，避免重装后尚未触发生命周期而漏刷新。

## 资源申报

功能会话容量为 12：十订阅、一个 deferred owner、一个状态预约。预算是 `FeatureBudget(6,11,1,0,0,1,131072,0,0,0)`：11 通用句柄含 owner、1 所有权句柄、1 条／128 KiB 状态缓存，无任务和能力租约。128 KiB 覆盖有界弱 owner、恢复元数据及单次查找工作区，不含图片或宿主视图本体；未声称实测内存收益。

| 类别 | 基线 → 本轮 | 框架上限 |
| --- | --- | --- |
| Feature 数 | 42 → 43 | 256 |
| 功能独占修改申报 | 432 → 438 | 4096 |
| 功能通用句柄 | 1135 → 1146 | 8192 |
| 所有权句柄 | 451 → 452 | 8192 |
| observe／after／scoped | 32／233／4，均不变 | 4096／1024／1024 |
| 任务／能力租约 | 75／53，均不变 | 2048／1024 |
| 缓存条目 | 21865 → 21866 | 65536 |
| 缓存字节 | 553222144 → 553353216 B | 553648128 B（528 MiB） |

本轮消耗现有余量 128 KiB，剩余 **294912 B（288 KiB）**，不扩大上限。另给精确生命周期适配器增加 3 物理目标／3 句柄分区；Footer 既有物理分区仍为 3。全部修改物理分区容量合计 511、生成句柄分区合计 1484，均为容量而非已安装 Hook 数；见 [当前预算导出](budget.json)。补充底栏关闭修复不增加任何预算，图形仍为 34 条／136 MiB。

## 补充日志：正常异步清理被误报

用户附件只有一条：`feature.lifecycle.floating_home_bar: IllegalStateException @ com.nice.mm.runtime.host.homebar.HomeBarRenderResources.close:15`，时间戳对应 2026-12-01 08:11:07.042 +08:00；附件 SHA-256 为 `1303630e76b828b96334f479faf64d8c94064f0120a2493735cb63636a72397a`。缺少 message、展开栈、线程与匹配 mapping，不能唯一还原所有设备条件或认定实际图形泄漏。

源码与旧代码负控确认可复现缺陷：worker 关闭 HomeBarOwner 后正常把 renderer 清理排到主线程，同轮 ResourceScope 继续同步关闭最终能力租约，此时图形 outstanding 仍非零；旧 HomeBarRenderResources.close 将正常等待抛成 IllegalStateException。PNG 解码实际退出、主线程回执与 Compose effect 实际结束的等待本身均为正确的资源保留。

只修三个边界：

1. [HomeBarRenderResources](../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarRenderResources.java) 实现 DeferredCleanup，close 关闭新预约，只有 closed 且 outstanding 为零才完成；不提前归零真实预约。
2. [HostCapabilities](../../../core/src/main/java/com/nice/mm/core/host/HostCapabilities.java) 的最后租约透传 deferred；pending 保留 value/users/leases 与 CLOSING，拒绝 get／新 acquire；真实 close 或 completion 异常仍 FAILED 并原样上抛。运行时关闭与 factory open 交错产生的未交付资源也保留计费，后续 close 重试 CLOSING／FAILED，同一 entry 的实际释放互斥。
3. [RuntimeServices](../../../runtime/src/main/java/com/nice/mm/runtime/RuntimeServices.java) 的预算包装保留 feature permit，直到底层 lease 真正 released。cleanupComplete 仅观察，不隐式释放。

没有改 Compose／图标加载器实际退出定义、通用控制器的 FAILED 状态语义、现有 completion 通知或真实错误上报，也没有增加轮询。新增 worker→main 窗口回归证明：主线程未 drain 时 errors 为空，但 owner、256 B／1 图形条目／1 能力租约继续计费且重开被拒；主线程实际清理和既有 worker 重试后归零。独立只读审查未发现本次三个生命周期 hunk 的阻断缺陷；此结论不是新增测试或实机通过。

## 本地验证与保留的失败记录

| 检查 | 返回码 | 证据／含义 |
| --- | --- | --- |
| 最终 `check_project.py` | 0 | [日志](project-final.log)：全 core Java 严格编译、全部项目守卫、七开关 128 状态／备份和新 HostFoundationChecks；末尾移植安装器 482 断言 |
| 最终 `check_home_bar_ui.py` | 0 | [结果](sdk-final/result.json)、[日志](sdk-final.log)：修复三文件后全量 860 生产输入 SDK37／API102／Compose 与 Java17 编译、80 依赖、55 AAR、无重复类，输入无漂移、字节码目标通过 |
| 新资源回归对旧生产 | 1（预期） | [旧失败](homebar-old-negative.log)：javac 成功，正常 pending 不应报错的断言真实失败 |
| 修复后 resources | 0 | [日志](homebar-resources-final.log)：真实预算边界、pending 保留／拒新及 20 代归零；[输入](homebar-resources-inputs.json) |
| 修复后完整底栏 `--suite all` | 0 | [日志](homebar-all-final.log)、[输入](homebar-all-inputs.json)：当前 core／三处修复及 owner 重编，中央预算／34条136MiB、worker→main pending、图标实际退出／回收失败、双窗、共享与完整沉浸安装双向关闭 |
| 隐藏条目专项（最终项目内） | 0 | [同一最终日志](project-final.log)：482 断言，10 首装及 7 动态安装失败点、7 持续卸载失败／重开、20 代、精确预算、原生一次／异常、恢复备份驱动三组实际行为 |
| 生命周期共享／浮窗关联 | 0 | [共享审查](SHARING_REVIEW.md)及其原始回执：管理器 33410／320，真实浮窗安装 80 轮／68 失败点／207 恢复 case；另有 2880 布局和状态栏／账本回归 |
| 统一配置／媒体恢复 | 0 | [日志](restore.log)：真实 ConfigStore／归档与各媒体恢复；Android PNG／SQLite 等明确替身，非设备验收 |

共享／浮窗及统一恢复证据早于补充 capability 修复；其目标代码未变，不能单独当作后续关闭修复的验证。修复后三文件另有最终完整 SDK、全项目 HostFoundationChecks 和完整底栏重编回归。底栏 JVM suite 使用 SDK36／明确平台与 renderer 替身及先前本轮 SDK 的未变依赖；最终 SDK37 编译独立完成，不将 JVM 运行写成 ART 运行。

保留两项夹具／检查失败：首次项目检查旧期望为 42 个功能，改为 43 后完整重跑成功，见 [首次日志](project-first-failure.log)；共享夹具曾误把既有浮窗消费者当作 after-only，纠正夹具后保留原生产权限并通过，详见共享审查。另一次旧 FeatureRegistry 对 FAVORITE→MOMENTS 的非空配置切换真实失败于 owner generation mask2，依据当时工具输出，无可核实的落盘日志，不伪造该证据文件；最终 127 个非空切换已覆盖保留 owner。

## 交付与实机边界

本轮源码／配置／共享／关闭恢复及允许的本地验证完成。最终输入与 Git 核验办法见 [交付记录](DELIVERY.md)。采用用户本轮最新的提交推送要求，不依赖历史授权，不改变版本。

未运行 Gradle、未构建 APK、未操作手机／微信、未追踪 CI。原生 Hook／ART、Android/R8、真实“我”页与电脑／语音显示、Nice 窄屏／大字体触摸，以及至少 60 分钟同条件帧耗时、CPU、GC、线程／队列和内存曲线仍待用户验收。没有无泄漏、零掉帧或设备全部共存成功的结论。
