# 悬浮输入框参数恢复、切换空框与首绘配色修复

本轮用户报告三项实机故障：修改输入框参数后返回聊天失去悬浮样式；上置表情／工具面板切换时先出现空白灰框和阴影；微信重启后首次入聊输入框闪原色。用户授权精准修复后提交推送，明确**不更新版本号**。

## 现场与范围

- 基准：`dev` / `f24d2791738c30014ac36538f7479c5803cd3941`，Nice 1.0.119（128），开始时工作区、暂存区干净。
- 固定清单：①录屏与原生／源码定位、②实现与旧版失败回归已完成；③冻结输入及关联验证、④保持版本号并统一提交推送，以[接续最终汇总](final/continued/summary.json)、[交付记录](DELIVERY.md)及本轮 Git 实际结果为准。原[中断批次](final/summary.json)保留数据库夹具编译失败时的真实状态。
- 不修改用户附件或参考工程，不操作手机，不运行 Gradle／本地 APK，不追踪 CI。

## 录屏证据与边界

用户提供录屏 SHA256：`f1d2a76ffe842bf84f7000d7bff776bd22e467d0bea23acfa24a73d0e8d87bce`，大小 1884277 B，视频 H.264／1080×2340，时长 2.870711 s。只读原文件，抽帧仅保存在私有临时目录，不将录屏、聊天内容或截图提交仓库。

已阅读第一帧及每秒8帧的带时间输入区序列。约 1.375 s 和 2.125 s 的两次表情／工具切换中，可见内容淡出后留下宽灰色空框，随后正常内容淡入；输入行维持在底部。该短录屏只覆盖面板切换，未覆盖参数修改过程或微信冷启动；第1、3项仍以用户故障报告为实机失败，不能从这段录屏推导它们的全部进程时序。

## 已定位的源码与原生链

1. **参数返回后丢失**：`FeatureRegistry` 对输入框六字段采用完整快照比较，任意参数变化会关闭旧代并安装新代。旧代关闭恢复原布局并移除监听；新 `FloatingChatFooter` 原先只在构造／附着事件创建状态，未接管已有附着聊天树。后续 `C1` 刷新遇到未知状态也直接返回。已存在的缓存聊天没有新的构造／附着，故重启前无法恢复本代样式。修复需覆盖安装发生在 Activity 恢复之前和之后，不能仅赌一次新的附着或刷新。
2. **面板切换空框**：真实3180层级为 ChatFooter → bfp(RelativeLayout) → bl8(input LinearLayout) → bkc(ChatFooterBottom，真实为 FrameLayout)。原上置实现将 Bottom 移到 bfp，仍在 ChatFooter 内；却对整个 ChatFooter 的全高施加 outline／clip／elevation。原生 s2 先使 Bottom 可见，再通过 u2/v2 的200ms旧面板淡出结束回调打开新内容，内容显示从 alpha=0 淡入。内容透明期间，外层已经按整面板高度投影；录屏中的空框与此状态一致。修复保留原生动画／业务，将装饰归到输入根和实际随原生 alpha 显隐的内容视图，避免先可见的空外壳独自绘制卡片。
3. **首次闪原色**：原实现的深色卡片固定写 #242424，未从已经发布的莫奈色板同步映射。原生语音／输入 p4/v1 填充另由精确莫奈适配器管理；其首录遍历的越裁剪资格覆盖消息列表、表情／工具面板和支付键盘，但遗漏已验证 ChatFooter 输入子树。模块卡片初色和原生输入填充首录须分别补齐，继续保护原生描边、阴影、alpha、图片与未知 Drawable。该源码缺口与旧生产失败对照可独立验证；本轮没有能区分所有设备着色后写的冷启动进程内证据，不宣称这是第3项设备时序的唯一原因。

原生查询／必要 JADX 和 Smali 摘录由本轮 [native 目录](native/)记录，不保留无关全量反编译输出。

## 实现闭环

- 已有树接管：安装器拥有一个 `FloatingFooterRecovery`，仅在安装 bootstrap 和真实 Activity resume 上有界发现已附着 ChatFooter，跳过 RecyclerView 消息行；先收齐批次再回调。32／33目标和1024／1025节点覆盖恰好到限及超限整批拒绝。固定工作数组在 finally 清空，Activity 与回调代际由弱身份和 context.isActive 隔离，不轮询或在稳定绘制帧扫描窗口。
- 异步换代：完整安装成功的旧输入框在 worker 发起异步关闭时保留一次通知资格。主线程非账本债务及账本所有分批恢复完成后，发布 cleaned，再经捕获的弱 runtime token 请求原有 ControlScheduler 合并刷新；即使用户 resume 已先发生，或主线程先于 worker 发布 FAILED 完成，也有一个后继 apply。失败安装的空实例不通知，持续安装失败不自循环；旧运行时关闭／替换后 token 失效，最新配置关闭不复活功能。清理失败继续占有句柄，由真实事件或显式重试清债。
- 账本尾批：`FloatingMutationLedger` 增加默认可选的一次性完成回调，最后一个成功分批才取出清空再通知；现有标题栏／其他调用者不传回调，Java两参数调用通过构造重载保留。80额外capture的尾批及尾批失败后重试覆盖完成语义，未扩大每批清理或容量上限。
- 面板装饰：上置将 outline／clip／elevation 分别归给精确 bl8 输入根与 AppPanel／主 ChatFooterPanel 内容，外层 Footer／Bottom空壳不单独投影；下置仍使用既有 Footer 裁剪。保留原生 alpha、visibility、200ms动画和宿主一次执行。u2/v2在自身淡入前同步构造面板；测试还刻意延后字段赋值，作为更晚创建／替换边界，不将此合成时序冒认为原生方法体。
- 卡片换主：h／f字段替换或清空时，先识别旧卡片的原地native后写、比较恢复其属性并释放背景claim，成功后才撤销slot；失败保留同一记录供重试。A→B→A重用不捕获旧mapped像素，已退役卡片后写不再受输入框关闭影响。每个Footer最多3张弱卡片，所有实际变化仍计入512视图mutation边界。
- 首色与关闭：已发布莫奈色板同步映射精确 ColorDrawable，未知／渐变／原生p4-v1 renderer保持。保留原地RGB、alpha、tint/filter后写及原生背景身份；原生p4/v1输入区首录复用现有挂载提示、48身份路径和4096总遍历，包含直接背景后写与裁剪祖先刷新两种入队顺序合并。隐藏、错误归属、图片和不相关离屏节点排除，4MiB容量拒绝不写半批。

## 资源与独立性

仍为微信8.0.78／3180主进程、实际宿主 ClassLoader 和原生 API102。14项悬浮设置、独立标题栏／输入框开关、统一备份和1.0.119（128）版本均保持。

[预算入口](final/budget.py)从当前 `FeatureDefinitions` 与 `FeatureResourcePlan` 实际生成[预算结果](final/budget.json)：32功能；393修改、1007通用句柄（1006→1007）、409转交句柄（408→409）、32observe、204after、4scoped、58任务、41能力租约、21755缓存条目／100237312 B。缓存申报上限保持100663296 B（96 MiB），余425984 B；其他全局上限均未调整。

输入框为11修改／16通用／3转交／1备用能力租约，清理槽15→16；增量仅归属新增恢复注册及其可取消bootstrap的一个adapter句柄。bootstrap由此adapter持有，pending、取消、注册失败／注销失败和在途扫描都进入DeferredCleanup，不另开线程池或定时器。固定1024 View工作数组与32目标数组、最多3×32弱卡片及最多512视图恢复仍按实际所有者持有；资源申报不是设备实测RAM。标题栏8修改／13通用／2转交、莫奈31修改／60通用／26after／1任务／4MiB不变，没有新增物理Hook、轮询、任务槽、队列或全局容量。

Hook声明类、签名、参数／结果／异常、共享名单与既有成功阶段均不变。关联消费者为标题栏、输入框、莫奈、四页沉浸；账本背景交接以真实沉浸SurfaceSnapshot和setter成功回调验证两种开启／关闭顺序，未修改沉浸生产代码。HostRecoverySignals公共变更还覆盖原有数据库冷启动、SNS启动恢复、N转发冷等待与聊天工具消费者；对应当前入口见最终命令。独立只读审查提出的“沉浸先启用时写穿marker”疑虑，经真实setter after更新原始背景并同步重装marker路径及现有双顺序用例核对后撤回，不保留为已证实故障。

## 修改文件

生产文件：`core/.../FeatureDefinitions.java`（恢复adapter句柄与清理槽）；`runtime/.../host/floating/FloatingFooterRecovery.kt`（已存在聊天树接管）、`FloatingChatFooter.kt`（卡片归属／首色／关闭通知）、`FloatingMutationLedger.kt`（原地后写rebase、单卡退役、尾批完成回调）；`runtime/.../platform/HostRecoverySignals.java`（弱resume身份和弱运行时通知）；`runtime/.../host/monet/MonetServices.java`（精确输入填充首录与合并路径）。

测试文件：`check_floating_install.py`、`check_floating_header.py`、`floating_install_fixtures.py`（编译入口／真实层级／SDK平台替身）；`FloatingInstallerChecks.java`、新增 `FloatingFooterRecoveryChecks.java` 和 `FloatingFooterRenderingChecks.java`；`check_host_recovery_signals.py`；`check_monet.py` 与 `MonetFooterPaletteChecks.java`；`check_floating_native_contracts.py`。说明／证据为本文、功能说明、README／AGENTS摘要、本目录原生摘录及最终脚本／日志／哈希。未更改app UI、构建或版本配置。

## 验证与交付

旧生产面板装饰失败见[原版f24d279日志](rendering-original-f24d279.log)；原生p4/v1首录旧生产失败、160次首录及后写合并回归见[首录记录](native-first-review.md)、[原版失败](native-first-before.log)及[合并祖先失败](monet-merged-ancestor-before.log)。旧失败不重复运行或改写。

历史 `rendering-attempt5.log` 虽输出行为断言通过，随后因输入漂移退出1，不能记为最终通过。恢复首轮precheck新增场景已通过，旧注册失败用例却未等待异步回滚就要求下次apply成功，退出1保留在[precheck日志](recovery-completion-precheck.log)；只补夹具等清理的时序、未放宽生产或原断言，同产物driver复跑0见[debug复验](recovery-driver-recheck.log)。它也不替代最终完整源码编译。

[原始验证入口](final/verify.py)在新临时目录完整编译工作树，冻结core／runtime／script-engine／app／scripts及该批Python入口的SHA256，顺序执行SDK/API102＋沉浸、实际浮窗安装器／恢复／绘制、标题栏、共享恢复、HostRecoverySignals、数据库启动、其他恢复直接消费者、完整APK合同及项目检查（包含完整莫奈）。[原始汇总](final/summary.json)保留前五组退出0、第六组因夹具缺接口退出1的状态；1256项输入在该批次前后未变，[工作目录](final/work.json)标明此次完整编译所得SDK。

接续时仅补[数据库专用平台夹具](../../../../scripts/fixtures/database-startup/platform.py)的Bundle嵌套值、Cursor接口及HostRuntime当前配置依赖替身；未改生产实现、安装器替身或行为断言。数字／命名列查询超出启动测试范围时明确抛错，不伪造统计数据。[接续入口](final/resume.py)重新核对原始前后快照，确认原1256项输入仅此夹具有变化，新增自身后冻结1257项；713项SDK生产／编译依赖也逐项核对一致，故只保留该批次前五组未受影响的通过结果，续跑后四组。[复用证明](final/continued/reuse-proof.json)及[接续汇总](final/continued/summary.json)记录命令、返回码与输入一致性，原失败日志不改写。交付前须九组齐全、暂存树输入一致、统一中文提交／推送并核对远端；真实结果见[交付记录](DELIVERY.md)。

Android/R8、真实 ART、修改全部参数后立即返回、独立／缓存聊天切换、表情与工具200ms过渡、冷启动首次像素、浅深／莫奈开关／自定义背景、键盘与面板上下布局和至少60分钟帧耗时／GC／内存趋势均待新版实机验收。
