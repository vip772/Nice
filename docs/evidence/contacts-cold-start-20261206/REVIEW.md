> **后续用户验收确认**：用户在提出首页扩展日志与聊天工具栏问题前明确反馈“验收成功”，上一提交 `2bf1c9a2a6e0fa790e7fa10015886519dbcb6787` 的通讯录沉浸和隐藏条目基本实机按2/2登记；不扩为Android/R8、全部ART行为、关联功能或长期性能验收。下文实机0/2为交付时历史快照，本轮后续调查见[独立审查](../toolbar-recycle-20261206/REVIEW.md)。

# 通讯录沉浸与隐藏条目冷启动续修

## 状态与范围

- 基准：`dev@53979bd5588328061a9cd03bc89b7f799fc79712`，Nice **1.0.139（148）**，宿主微信8.0.78／3180，采证目标为主空间用户0。版本不变。
- 用户已确认上一提交的首页扩展基本实机成功；本轮不修改 `HomeServices.kt`、首页扩展或侧屏生产实现，不回滚已验收修复。
- 固定源码清单①真实差异与源码归因、②最小生产修正、③当前源码允许检查已完成3/4；④文档、备份及统一中文提交推送须以仓库外实际Git回执闭环，不能以本文存在代替完成。
- **新版通讯录沉浸／隐藏条目实机0/2，尚未确认彻底修好。** 两个独立源码缺口已修正；探针安装前的首次事件顺序、首次异常版本及其他所有关联冷启动隐患未全部确定。

## 1. 真实状态与可支持的结论

### 通讯录

正常对照、冷失败与同进程恢复报告均已由用户操作后保存。冷失败PID14607中，通讯录页根已prepared，列表等背景已由Nice拥有，但内部 `LinearLayout` 的背景仍为不透明 `ColorDrawable #FFF2E1D4`、owned=false。用户仅回到微信前台后，同一个容器被现有prepare链接管，owned=true，原背景对象仍在恢复账本中。不需要进入聊天或设置。

源码 `applyWhitelistedSurfaces()` 虽找到了 `imk` 的两级 `LinearLayout` 父容器，却仅允许 `#FF232323`，与现场实色不同；已安装APK Smali确认保留该比较。`MMWeUIBounceView.setBackgroundResource()` 将写入交给实际 `mContentView`；父类字段G是另建的滚动层，不是现场内容层，不能将透明G等同已接管内容层。AAPT核实 `imk=0x7f0a4330`，列表mg为 `0x7f0a0263`；现场imk为GONE但仍在容器内。

修正仅将此**CONTACTS槽、imk两级父容器、LinearLayout、ColorDrawable**条件下的固定色判断取消，继续使用原所有权、透明背景及关闭恢复路径。未全树透明化，不改图标、不主动改非实色Drawable，不增加延时重刷。

证据限制：首次原生初始化早于探针启用，不能声称捕获了首次w0/prepare或已排除所有后写覆盖。目标旧生产回归在补齐平台合同后确实失败，新实现通过；这是与现场对应的源码缺陷证明，不是完整设备时序验收。

### 隐藏条目

冷失败PID24267中配置选中7项仍在，同一个MoreTabUI adapter未登记，原生12行、所选项仍可见5；用户仅切回微信前台后，该adapter经原生生命周期被登记，原生6行、所选可见0。首次成功早于报告后面的设置访问，不能误写成设置触发恢复。

旧实现仅在MoreTabUI created/resume成功后登记adapter，安装后的合并刷新只处理已登记对象，故没有晚安装时补接管已有我页的路径。修正复用现有刷新，在主线程单次执行 `LauncherUI.getInstance() → getHomeUI() → getMainTabUI() → o.get(3)`，仅登记已经存在的MoreTabUI.s，再由原循环执行一次原生q。解析和签名校验在安装工作线程完成。

不调用会创建Fragment的h(index)，不重放原生resume，不轮询，不复制或长期持有页面映射。拒绝失效Activity或不同Application；未创建的页面仍由未来原生生命周期接管。原生q只临时加入本功能所选隐藏键，finally仅移除自己新增的键，原生异常与结果保持，关闭后恢复原生列表。

## 2. 生产改动与原生合同

生产改动仅三个文件：

1. `runtime/.../entryvisibility/EntryVisibilityRuntime.java`：本代Application身份、单次已有页面补登记。
2. `runtime/.../entryvisibility/EntryVisibilityTargets.java`：新增只读原生调用／字段的工作线程解析与校验。
3. `runtime/.../immersive/BackgroundBeautyRuntime.kt`：两行实色条件及说明修正。

四个测试文件：`scripts/check_home_cold_start.py`、`scripts/entry_visibility_fixtures.py`、`scripts/fixtures/coldstart/HomeColdStartChecks.java`、`scripts/fixtures/entryvisibility/EntryVisibilityChecks.java`。

新增的直接调用（不是Hook）均位于微信主进程实际Application ClassLoader：

| 合同 | 校验及行为 |
| --- | --- |
| `LauncherUI.getInstance():LauncherUI` | static，主线程调用，检查Activity有效与Application身份 |
| `LauncherUI.getHomeUI():HomeUI` | 实例、精确返回类型，已有对象只读 |
| `HomeUI.getMainTabUI():MainTabUI` | 实例、精确返回类型，已有对象只读 |
| `MainTabUI.o:HashMap` | 非static、Map类型，读取键3，不修改原生映射 |
| `MoreTabUI.s`与`g0.q():void` | 原有adapter合同、弱登记及一次原生重建保持 |

已有DexSQL声明／调用者与JADX上下文在前轮证据及仓库外本轮目录；`smali-existing-tab.txt`追加核对h(I)中键3对应MoreTabUI且会创建页面，因此生产补登记只读o。原有g()只读o[e]的Smali参见上一轮冷接管证据。bounce类／安装APK固定色分支也保留对应解码回执；未将查询错误或工具失败归因于宿主。

## 3. 资源、配置与共存

- 不新增／删除／替换Hook，不改共享白名单、调度器、线程、能力租约、配置、备份字段、存储格式或版本。
- 隐藏条目仍为6独占修改额度、11通用、1转交、0任务、1条／131072B状态声明；现有10修改订阅中共享生命周期与footer attach按原专用管理器计费。32个owner、128视图上界及DeferredCleanup失败保留计费不变。新增常量反射引用、Application引用和布尔标记归于同一已计费owner；不增队列槽或页面持有集合。
- 沉浸仍为64修改、160通用、8转交、96 after、1能力租约、8条／41943040B声明。新增接管沿既有surface账本，原1200节点有界扫描及清理策略不变；未放大容量或绘制额度。
- 当前生产FeatureDefinitions/FeatureResourcePlan重核：63功能；修改523/4096、通用1320/8192、转交498/8192、observe32/4096、after244/1024、scoped6/1024、任务147/2048、缓存条目22463/65536、租约66/1024；**缓存权重777748480／777781248B，余32768B，前后无变化。均为准入申报，不是RAM或性能收益实测。**
- 精确共享入口：MoreTabUI.onActivityCreated(Bundle)、MoreTabUI.onResume及MainUI.onResume既有 `SharedEntryLifecycleTargets`；隐藏外层包住原生及沉浸等成功观察，宿主至多一次，异常原样传播。没有扩展允许所有者或改变该顺序。脚本插件任意反射副作用不在通用共存保证内。
- 关联验证按实际首页／沉浸／浮窗／触摸／底栏及隐藏生命周期共享选择，不做全功能排列：单开、同开、两序启停、20轮以上代际与关闭、失败回滚、容量拒绝、迟到回调及清理失败重试由相应生产安装器／管理器回归覆盖，平台与3180宿主为明确替身。
- 关联冷启动源码核查：首页既有单次Launcher补接管保持；侧屏已有最多有限次的bootstrapHomepage，底栏已有HostRecoverySignals当前Activity补接管；首页文本、好友直达和聊天工具栏亦有各自已有对象catch-up入口。本轮未改这些消费者，不能仅凭入口存在宣布设备全部无缺陷。
- 配置变化不适用：本轮未修改Schema／Codec／ConfigStore／Provider／数据库／备份或附件。format3写、1/2/3读及SQLite2沿当前实现，最低已发布兼容基线仍未建立，不追溯保证旧APK可直接降级。

## 4. 验证与失败记录

所有成功检查针对当前工作树；JDK17、真实Android SDK/API102/Compose类型检查和显式JVM平台／宿主替身分开。权威命令及每项返回码见 `current-results.json`，SDK见 `sdk/validation.json`、`sdk/report/result.json`；`changed-inputs.json`用于绑定七个已验证改动文件，最终交付再次核对。

| 检查 | 实际结果 |
| --- | --- |
| 完整1006生产输入SDK/API102/Compose | sdk-final.rc=0，输入漂移0、重复类0；非Gradle/APK/R8 |
| 原隐藏生产旧负例 | JDK17 rc1，命中“已有冷页无需新resume接管”断言 |
| 当前隐藏安装器／生命周期 | rc0，716断言；冷接管20轮、原生一次、原隐藏集、配置、关闭、缺页／失效／外Application、排队关闭及既有失败／容量边界 |
| 原通讯录生产旧负例 | contacts-old-r3.rc=1，命中“实色内容容器不依赖主题色”断言 |
| 当前首页／沉浸冷接管 | rc0：首页500、沉浸140断言；三种内容色、同色无关布局保留、关闭恢复 |
| 首页、沉浸窗口／配置／生命周期、后台恢复、首聊、浮窗背景交接、浮窗padding、共享触摸 | 全部rc0，详见逐项日志 |
| 当前RuntimeServices／FeatureRegistry精确共享 | rc0，33507管理器断言；两序启停、宿主一次／异常、拒绝回滚、卸载失败重试及同伴保留 |
| 底栏、宿主状态、侧屏静态、JDK17项目检查 | 全部rc0 |
| 当前预算编译／读取 | rc0，申报与上限未变 |

驱动共17项命令全部rc0（其中包含关联夹具编译和预算编译，不将其包装为17个独立实机业务验收）。SDK是另一次完整编译。

保留的无效／历史尝试：

- JDK21旧隐藏测试在既有Handler的this-escape警告被-Werror阻断；未触及业务断言。切回项目JDK17后才取得有效旧负例，没有放宽警告或断言。
- 首个sdk-before执行被短时terminal_wait取消，日志KeyboardInterrupt；无成功回执。sdk-before-r2重新完整编译rc0，最终两项生产修正后又完成sdk-final rc0。
- 通讯录contacts-old／old-r2虽rc1，实因通用ColorDrawable替身缺少Android getColor()，不是业务旧负例。补充真实getter与imk资源映射后，old-r3才命中目标断言；未修改生产以迁就夹具。
- 交付暂存检查首次因四份Smali导出片段末尾多余空行返回2，未提交；仅规范仓库片段结尾换行，原始输出另存固定备份raw-smali-excerpts，生产和测试输入未改。
- Git分页器和工具外层超时不代替内层退出码；后续禁用pager、分别读实际结果，不重放已完成写入。

## 5. 设备、隐私与交付边界

原始设备报告、对象关联和启动／ready仅保存在用户固定备份目录 `/storage/emulated/0/1-Nice备份/contacts-cold-20261206/diagnostic/`；仓库只保留必要结构结论和本地验证，不提交聊天、联系人、截图、私有配置、APK、DEX、密钥或签名材料。用户禁止用文件工具读取截图，本轮未读取截图。

采证已完成，不需要继续复现或增加泛化探针。助手已建议关闭 `cold_start_probe139`，但尚无用户关闭确认和真实卸载／资源清理证据；不擅自改开关。探针自身回调计时不等于整帧或60分钟性能。

新版待用户统一验收：强停重启后首次直达通讯录沉浸；另一次新进程首次直达我页隐藏；仅切前后台不应成为功能生效前提；配置切换和关闭恢复；首页已验收效果、底栏、聊天／浮窗及同时启停。真实ART、Android/R8、像素／触摸和至少60分钟同条件内存／GC／帧耗时均未计通过。

按既有授权统一中文提交推送dev。提交前远端核验与基准同SHA；最终SHA、远端同SHA、干净工作区、差异及备份一致性以固定备份 `final-delivery/git-close.json` 实际结果为准。不运行Gradle、不构建本地APK、不操作微信、不追踪CI。
