# 四页沉浸第二轮：与首页悬浮底栏的成功观察冲突

日期：2026-11-29。状态：确定的源码冲突已消除，允许的本地验证完成；新版实机待验收。用户现已授权统一提交推送且不更新版本，Git结果以实际核验为准。

## 1. 现场与结论边界

- 基准为 `/root/Nice`、`dev@e1d1ad84db1c62d8932e8c83b1a3583e409e6e94`。本轮接续时保留此前未提交的两个生产文件及一个回归文件，暂存区为空；未拉取、重置、清理或更新远端。
- 用户已确认首轮安装包的**首页侧栏验收成功、四页沉浸仍失效**。已验收的首页侧栏与本轮涉及的首页悬浮底栏是两个功能，不能混同。
- 新日志 14 行均为 `feature.lifecycle.four_page_immersive` 在 `ModificationTargets.observe` 申请观察时发生 `ModificationTargetConflict`；首轮主要是在 `reserve` 申请修改时失败。本轮不是重复修复首轮问题。
- 日志没有给出具体目标、占用者或安装包提交身份；下面的确定冲突由当前生产源码、保留的3180宿主声明和同一完整夹具的旧生产负对照支撑，不能据此声称设备上所有潜在原因已排除。
- 原日志仅保存在仓库外的 `/storage/emulated/0/1-Nice备份/immersive-observation-conflict-20261129/user-log.txt`，未纳入仓库。原文件及追加测试／驱动修改前文件已备份在同一目录。

## 2. 完整生效链与确定冲突

现有统一配置 → 宿主配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → `FloatingHomeBarFeature`／`ImmersiveFeature` → 各自所有者及原生回调 → UI／清理，均沿用现有路径；未改设置、路由、备份、账户或安装资格。

微信8.0.78（3180）、主进程 `com.tencent.mm`，使用实际宿主 ClassLoader 中以下公开实例方法的反射 Executable 身份：

| 声明类 | 方法 | 类型及阶段 | 同目标消费者 |
| --- | --- | --- | --- |
| `com.tencent.mm.plugin.taskbar.ui.b0` | `m(boolean, boolean, int, int):void` | 宿主成功后观察 | 首页悬浮底栏、四页沉浸 |
| 同上 | `n(boolean):void` | 宿主成功后观察 | 首页悬浮底栏、四页沉浸 |

声明依据复用 `../immersive-install/host-3180-declarations.json` 和底栏已核对的 `HomeBarTargets.kt`；未重新扫描原始DEX，也未改变定位或备用分支。

1. 沉浸在 `BackgroundBeautyRuntime.installWechatVerifiedPaths` 中通过 `hookOnce`／`ImmersiveHooks.after` 观察这两个目标，处理其既有原生表面恢复。
2. 底栏通过名为 `after` 的私有助手接入，但助手实际调用 `context.modify`；业务仅在宿主成功后读取面板 `P` 打开状态并更新本功能窗口的 `recentHidden`，并不修改调用参数、结果或宿主执行。
3. 这两项底栏订阅因此独占修改分区，和沉浸的通用成功观察互斥。不得放开全局独占检查，也不应把两个纯观察目标加入修改共享白名单。
4. 在完整夹具、真实 `RuntimeServices` 和真实两个生产安装器中，旧生产代码编译退出0，运行退出1，得到 `floating_home_bar=ENABLED`、`four_page_immersive=FAILED` 及 `ModificationTargetConflict`。见 [negative-final.log](negative-final.log) 与 [negative-results.json](negative-results.json)。旧生产类只在仓库外覆盖测试类路径，未改写工作区。

## 3. 最小生产修改与协作语义

生产文件仅两处：

- `runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt`：仅将 `recentChanged`、`recentClose` 两个回调从私有修改型助手改用 `context.after`；保留 `active()`、主线程检查和 `safely`，以及原有 `publishRecent` 的实际上下文归属、打开状态读取和去重。
- `core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java`：将两个对应修改目标额度转换为两个成功观察订阅额度，其他资源不变。

宿主仍执行一次，原参数／结果／异常不变；只有宿主成功才分发观察，两个观察消费者通过已有 SharedHooks 共享每个目标的一份物理Hook。回调次序沿管理器既有订阅顺序，不建立新的业务顺序依赖。底栏不写沉浸状态；沉浸不持有底栏窗口。关闭只移除本代订阅，最后一个所有者才卸载；卸载失败保留物理目标和计费、由控制重试清理。

未修改侧栏、沉浸渲染源码、莫奈、共享适配器、任何白名单或通用冲突检查。未新增线程、任务、轮询、延时重刷、缓存、高频日志或运行时诊断。

## 4. 预算与资源审查

| 资源 | 底栏修复前 → 后 | 全功能声明前 → 后 | 防误配上限 |
| --- | --- | --- | --- |
| 修改目标 | 18 → 16 | 444 → 442 | 4096，不变 |
| 成功后观察订阅 | 0 → 2 | 221 → 223 | 1024，不变 |
| 通用句柄 | 23，不变 | 1125，不变 | 8192，不变 |
| 转交句柄／能力租约 | 3／2，不变 | 447／52，不变 | 8192／1024，不变 |
| 后台任务槽 | 0，不变 | 72，不变 | 2048，不变 |
| 缓存条数 | 34，不变 | 21863，不变 | 65536，不变 |
| 缓存权重 | 136 MiB，不变 | 535396352 B，不变 | 640679936 B，不变 |

实际底栏订阅仍为17（15修改＋2成功观察），连同owner和两能力租约共20个通用句柄，保留23上限；修改额度保留原有1个余量，after恰好2。未用扩容或削减能力绕过检查。SharedHooks物理目标容量按 observe＋after 的实际声明生成；这两个目标与沉浸共享，不额外重复安装。

缓存、图形、线程与跨代清理对象均未改变；额度是准入边界，不是设备RAM实测。当前既有资源、失败恢复与长期性能边界仍适用。

## 5. 回归驱动补齐

- `HomeBarRuntimeChecks.fullImmersiveInstallation()` 使用两个真实生产安装器、真实开关键和合法的测试媒体引用，覆盖两种开启顺序×两种关闭顺序×20轮，共80轮；校验两个物理Hook身份不因关闭一方而变化、底栏2个after独立计费、宿主单次执行及最终零残留。
- 测试使用未进入的通讯录背景配置触发完整沉浸安装，不假造已恢复Activity或启动真实图片I/O；这验证安装和所有权，不验证屏幕像素。
- `check_home_bar_runtime.py` 保留完整安装所需宿主声明、复用现有声明生成器，底栏专用Android／pager夹具优先；不再复用临时旧目录中的宿主字节码。额外的 `HostDirectory` 生产替身不被导入；原有 app 渲染器替身仍是显式UI边界。补齐冷态 `LauncherUI.getInstance()` 声明，返回null并非跳过安装。
- 默认owner／all回归会执行新用例，也可用同次产物运行 `HomeBarRuntimeChecks immersive-install`。`FloatingHomeBarSettingChecks` 继续精确断言预算，改为16修改＋2after，未放宽23句柄、34条／136MiB或其余断言。

## 6. 当前工作树验证结果

以下五组均退出0；源码／依赖指纹见 [sdk-input-sha256.json](sdk-input-sha256.json)、[homebar-input-sha256.json](homebar-input-sha256.json) 和 [changed-source-sha256.json](changed-source-sha256.json)。中途失败与纠正记录见 [attempts.json](attempts.json)，不把失败尝试计为通过。

| 命令／检查 | 结果与边界 |
| --- | --- |
| `NICE_CHAT_WORK=/tmp/nice-immersive-observation-20261129/verified-full python3 scripts/check_immersive_first_chat.py` | 0；747个当前core/runtime/script生产源码SDK/API102编译，763项源码／依赖输入；沉浸实际安装、四页／后台恢复、冷首聊及悬浮背景交接通过，见 [sdk-immersive.log](sdk-immersive.log)。未完整重编app／Compose。 |
| `python3 scripts/check_home_bar_runtime.py --sdk /tmp/nice-immersive-observation-20261129/verified-full/sdk --work /tmp/nice-immersive-observation-20261129/verified-homebar2 --suite all` | 0；新完整安装80轮、原生页导航、双窗口显隐、实际渲染预算到限／拒绝／回滚、关闭失败保留与重试、冷启动及磨砂共存通过，见 [homebar-full.log](homebar-full.log)。该脚本另编译既有app图形预算依赖，不构建Compose界面。 |
| `HomeExtensionChecks`，同次完整SDK／平台产物，命令在日志首行 | 0；侧栏实际安装／20轮、三方可见性240轮、所有直接共享消费者、失败卸载与计费重试、121目标关联图和80轮启停通过，见 [home-regression.log](home-regression.log)。 |
| `python3 scripts/check_monet_tab_sharing.py --work /tmp/nice-immersive-observation-20261129/verified-full` | 0；通用成功观察的宿主异常不通知／原异常传播、两方向启停、安装失败回滚、独立额度计费及最后卸载保留与重试通过，见 [monet-sharing.log](monet-sharing.log)。 |
| `python3 scripts/check_project.py` | 0；当前资源总额、配置／备份／生命周期、莫奈JVM、业务守卫和绑定图检查通过，见 [project.log](project.log)。 |

新目标安装的直接证据与管理器通用失败证据分开：未宣称在真实微信进程针对m/n注入安装或卸载故障。所有Android、宿主、API102 Chain及渲染器行为体仍是明确的JVM替身；原始DEX、ART、真实渲染及性能未由这些测试验收。

## 7. 交付与剩余边界

本轮固定四项：①现场与日志、②精确补丁和可重复回归、③允许的当前源码验证、④证据与最终本地核对。源码／本地交付4/4；不是实机完成4/4。

- 本地确定的安装冲突已消除；不把首轮提交的通过记录转记为第二轮已上远端或实机已通过。
- 授权前本地验证基准为 `e1d1ad84db1c62d8932e8c83b1a3583e409e6e94`，版本仍为 `1.0.135（144）`。当时没有暂存、提交、推送或查询远端，该状态是授权前历史快照；用户现已明确授权本轮统一提交推送，不更新版本。提交阶段见 [PUSH_DELIVERY.md](PUSH_DELIVERY.md)。最终本地核对见 [results.json](results.json)。
- 用户实机复测需要**含本轮补丁的新安装包**，旧包不会因本地源码变化而更新；不能只凭相同版本号识别包。
- 由用户操作：沉浸单开；与悬浮底栏及莫奈同开；两种启闭顺序；四页切换、下拉小程序打开／关闭、后台返回；已通过侧栏保持不回退。此次不要求重传已读取日志。
- 未运行Gradle、不构建本地APK、不操作手机或微信、不跟踪CI。Android/R8、实际ART／像素／触摸、同条件至少60分钟的内存／GC／CPU／帧耗时仍待验收，不承诺零掉帧或量化内存收益。
