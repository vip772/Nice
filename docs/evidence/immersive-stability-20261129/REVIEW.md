# 设置返回闪退／四页沉浸／首页悬浮底栏关联修复

任务批次：2026-11-29，跨日接续交付。状态：源码修正及允许的本地验证完成；Git 提交推送以实际核验为准，新版实机待验收。版本保持 **1.0.135（144）**。

## 1. 基准与证据边界

- 仓库 `/root/Nice`，分支 `dev`，基准 `52d9732b57d4cf2eff63205170af7922fba4951a`。接续时保留 11 个已修改文件及 1 个新增回归文件；未重置、清理或覆盖历史工作区。
- 交付前重新 fetch，`HEAD...origin/dev` 为 `0 0`，未发生远端整合；版本配置未修改。用户授权本项完成后统一中文提交推送、不更新版本。
- 系统既有 crash buffer 证实主线程 `IllegalStateException: Status bar owner capacity`，调用链包括 `WindowStatusBarHandoff.claim`、`BackgroundBeautyRuntime.applySystemBars` 和异步页面应用。此为确定崩溃点，不等于已在设备复现第三个 owner 的完整形成过程。
- 用户日志另有 `ModificationTargetConflict`。源码可确定剩余纯读取回调仍走修改入口、两个 View tag 键重叠，以及状态构造阶段外部交接可同步重入的缺口；不能将这些本地事实直接等同于所有视觉异常的唯一实机原因。
- 原始用户日志、mapping 和安装包仅保留在仓库外固定备份目录，未提交。诊断映射 ID 为 `d071e94472c58b71aa4b3c4f4ab4956ddb825de9e886887a98b63a23f05fc588`。源码修改前备份为 `/storage/emulated/0/1-Nice备份/immersive-stability-20261129/source/baseline.tar`。

## 2. 生产修改与运行链

统一配置 → 宿主通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → 实际安装器 → 窗口／页面回调 → 渲染及关闭清理，保留现有生效链。未改设置页、开关、路由、配置格式、备份或支持版本；微信 8.0.78（3180）、主进程 `com.tencent.mm`、宿主 ClassLoader 和原生 API102 资格保持。

### 2.1 成功观察不再占用修改目标

`HomeBarOwner.kt` 私有 `after` 助手由 `context.modify + proceed` 改为 `context.after`。上一提交已单独转换 taskbar m/n 两项，本次转换助手实际承担的其余八项，不重复计算前轮修复：

| 目标 | 完整参数／返回类型 |
| --- | --- |
| `MainTabUI.d` | `():void` |
| `MainTabUI.a` | `(int):void` |
| `MainTabUI$TabsAdapter.onPageScrolled` | `(int,float,int):void` |
| `MainTabUI$TabsAdapter.onPageSelected` | `(int):void` |
| `ConversationListView.onScroll` | `(android.widget.AbsListView,int,int,int):void` |
| `ConversationListView.onScrollStateChanged` | `(android.widget.AbsListView,int):void` |
| `po5.y.onScrolled` | `(androidx.recyclerview.widget.RecyclerView,int,int):void` |
| `po5.y.onScrollStateChanged` | `(androidx.recyclerview.widget.RecyclerView,int):void` |

类名前缀除平台／AndroidX／po5 外为 `com.tencent.mm.ui`，ConversationListView 位于其 `conversation` 子包。全部为宿主成功返回后的实例方法观察；目标声明、返回值、非静态／非抽象及继承查找仍由 `HomeBarTargets` 校验，缺失／歧义时失败回滚，不放宽定位或修改共享白名单。

观察只读取宿主状态并更新本功能状态；宿主仍执行至多一次，原参数／结果／异常保持，宿主异常时不分发成功观察。保留 active、主线程及异常处理门禁；关闭只撤销本代订阅，最后一个订阅才卸载物理 Hook，失败仍由原管理器计费并重试。原生未读拦截和磨砂修改逻辑保持。

### 2.2 状态栏交接先发布所有者，再允许重入

`BackgroundBeautyRuntime.kt`：

- 从 `HostState` 构造器移除会触发原生 setter 的 `suspendBars`；`ensureState` 先将唯一状态锚定到 decor 和索引，再在 `applySystemBars` 交接。
- `applyingSystemBars` 阻止同步重入重复交接；`barsCaptured` 保证交接后原生导航栏基线只捕获一次，避免把模块透明色当作原值。
- 部分写入前保留清理债务；恢复和 Monet 重新接管成功后才重置状态。其他浮动状态栏 owner 不会随沉浸关闭被释放。
- **不扩大** `WindowStatusBarHandoff` 两个 owner 的容量限制。新增回归证明源码重入缺口和修正后的身份稳定；不声称 JVM 回调已证明设备完整崩溃时序。

### 2.3 异步异常回到生命周期，不逃逸宿主事件循环

`BackgroundBeautyRuntime.kt` 将原生帧、布局、配置和图片结果应用等非 Hook 回调接入局部 `uiCallback`：错误先报告原异常，再使本代失效并请求安装回滚；不是吞掉异常后继续宣称正常运行。关闭和迟到回调继续检查代际。

`ImmersiveServices.kt` 使用单个 `cleanupTask` 合并跨线程关闭；主线程清理失败不再从 Handler 向宿主抛出，保留 `cleanupFailure`、状态锚点和清理占用。后续显式关闭向资源所有者报告原失败并重试；`cleanupComplete` 必须同时满足清理完成、无待处理清理回调、worker 实际退出。主线程不等待后台任务。

### 2.4 共享 View tag 键隔离

| 用途 | 原键 → 当前键 |
| --- | --- |
| Monet adapter-parent 索引 | `0x7e0f4e42` → `0x7e0f4e47` |
| Monet 前景保护 | `0x7e0f4e43` → `0x7e0f4e48` |
| 背景 surface／Window layout／status handoff | `0x7e0f4e42`／`0x7e0f4e43`／`0x7e0f4e46`，均保持 |

分别修改 `MonetServices.java`、`MonetUiTheme.java` 的私有常量，不改其着色算法。回归确认前景 opt-out 不覆盖布局 owner，布局恢复不清除 adapter-parent 索引。直接消费者包括首页文字色、消息文字色、消息气泡和资料页头部；已按依赖验证，而非对全项目做无依据排列组合。

## 3. 预算与性能边界

| 资源 | 底栏基准 → 本轮 | 全功能声明基准 → 本轮 |
| --- | --- | --- |
| 修改目标 | 16 → 8，实际 7，保留原 1 余量 | 442 → 434 |
| after 订阅 | 2 → 10，实际 10 | 223 → 231 |
| 通用句柄／转交／能力租约 | 23／3／2，不变 | 1125／447／52，不变 |
| observe／任务槽 | 0／0，不变 | 32／72，不变 |
| 缓存条数／权重 | 34／136 MiB，不变 | 21863／535396352 B，不变 |
| scoped | 0，不变 | 4，不变 |

实际底栏仍为 17 个业务订阅，加 owner 和两项能力租约共 20 个通用句柄，原 23 上限不变。全局上限、状态栏 owner 上限、图形缓存、线程和既有绘制额度均未扩；缓存权重是准入声明，不是设备 RAM 实测。

本次无新轮询、延时重刷策略、逐条诊断或全窗逐帧扫描；局部布尔状态、错误边界及单个合并清理回调服务实际所有权需求。液态玻璃仍使用 native pre-draw 采样，Compose draw 只读取快照；检查不证明真实硬件表面颜色或像素正确。

## 4. 修改文件与测试补齐

生产 6 文件：`FeatureDefinitions.java`、`HomeBarOwner.kt`、`BackgroundBeautyRuntime.kt`、`ImmersiveServices.kt`、`MonetServices.java`、`MonetUiTheme.java`。

测试／驱动 6 文件：
- `FloatingHomeBarSettingChecks.java`：精确预算断言同步为 8／10，其他额度不放宽。
- `scripts/check_immersive_install.py`、`ImmersiveRuntimeRegressionChecks.java`：接入新增所有权回归。
- `ImmersiveWindowOwnershipChecks.java`：tag 唯一性、真实 posted-frame 容量拒绝的报告／失效／回滚、跨线程清理失败保留与显式重试、交接重入、40 次重复应用及其他浮动 owner 独立恢复。
- `HomeBarRuntimeChecks.java`：完整沉浸／底栏安装器共存时精确计入 10 个 after。
- `scripts/fixtures/home_bar/platform.py`：补齐冷态 LauncherUI 的原生 `getCurrentTabIndex()` 声明，未改变生产逻辑或绕过安装。

## 5. 验证与证据

[checks.json](checks.json) 登记命令、结果来源及日志。交付前重跑 `NICE_HOME_WORK=/tmp/nice-immersive-20261129/release-check python3 scripts/check_immersive_install.py` **退出 0**，见 [release-immersive.log](release-immersive.log)，包含新增所有权回归、完整当前 SDK/API102、80 轮关联启停及 40 轮后台返回。其余同次有效结果复用，不为交付重复运行全部回归。

- `check_home_bar_runtime.py --suite all`：0，底栏／沉浸两种启停和关闭顺序、80 轮共存、原生导航、容量拒绝／清理重试，见 [homebar-final2.log](homebar-final2.log)。
- `check_monet.py`、`check_floating_runtime.py`、`check_floating_install.py --suite all`：0，实际共享恢复链和浮动头／底栏安装、失败与关闭回归。
- `check_home_bar_draw.py`、`check_home_bar_compose_mount.py`：0；真实 Recomposer／生产挂载和关闭、点击／拖动及两会话隔离通过。Android View／Canvas 行为体仍为替身。
- 消息详情、消息文字色、首页文字色、其与 Monet 共存、消息气泡与 Monet、资料页及浮动头部定向回归：本轮各检查命令成功；消息详情日志保留 DEX／XML parser 跳过边界，不将该部分计作覆盖。
- `check_home_bar_ui.py`：真实 Android SDK／API102／Kotlin／Compose／Java 全量源码编译退出 0，843 个源码输入无变化、80 个依赖、重复类 0，见 [result.json](result.json) 和 [inputs.json](inputs.json)。包括 app/runtime/core/script-engine 符号，不是 Gradle／AGP／R8 构建。
- `check_project.py`：最终工作树复核结果见 [final-project-result.json](final-project-result.json)；配置、备份、生命周期、绑定图、资源申报及项目守卫按原断言运行。
- 交付前已比对 SDK 843、底栏 133、浮动 137 个保留输入清单，变化均为 0；本轮最终清单及差异检查另记入 [final-verification.json](final-verification.json)。
- [negative-reentry.log](negative-reentry.log) 保留早期旧生产负对照，原实测在“外部恢复必须看到已发布的同一 HostState”断言失败；当时回归行号不同，不冒充最终夹具全部场景的旧版结果。

汇总中的 PASS 是本地生产逻辑／明确平台替身的边界，不等同原生 ART、设备像素、真实数据库／XML 或长期性能验收。历史失败和尝试保留于仓库外 `/tmp/nice-immersive-20261129/`，未将失败重记为成功。

## 6. 交付及实机待验收

固定四项：①现场／证据、②源码修正及回归、③允许的本地验证已完成 3/4；④记录／最终核对／统一中文提交推送，以包含本文的实际提交、远端同 SHA 和干净工作区为闭环条件，满足后源码交付 4/4。无需通过再次改写提交内文档声称其包含自身哈希；Git 证据及最新接续记录保存在仓库外固定目录。

仍待用户使用**含本次提交的新包**验收，不能仅凭未变的版本号识别包：
1. 从 Nice 设置反复返回微信，不再发生该主线程异常；冷启动和配置重装均覆盖。
2. 沉浸单开及与悬浮底栏、Monet、浮动聊天头／底栏同开，两种启闭顺序下四页、聊天进入退出、下拉小程序和前后台均稳定显示。
3. 液态玻璃实际配色、高亮点击／拖动与页面切换；本次只消除已证实源码冲突和共享状态缺口，设备颜色异常的完整因果链仍未唯一确认，不能宣称视觉问题已实机修好。
4. 同设备条件至少 60 分钟的帧耗时、GC、CPU、内存增长、反复启停及关闭释放。

未运行 Gradle、未构建本地 APK、未安装包、未操作手机／微信、不主动追踪 CI。Android／R8、原生 ART、真实视觉与长期性能均待验收；源码提交推送完成不等于上述问题已实机通过。
