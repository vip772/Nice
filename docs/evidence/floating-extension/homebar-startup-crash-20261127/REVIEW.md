# 首页悬浮底栏启动闪退：Nice 1.0.126（135）

## 1. 任务现场与证据边界

- 任务：根据用户提供的 LSPosed 日志及“关闭首页悬浮底栏后能进入微信”的实机对照，修复该功能的启动绘制路径，完成后统一中文提交并推送 `dev`。
- 接续基线：`/root/Nice`，`dev`，`5f11293b3b803fa1cd29ebff3367baa988cc4832`。本次接续已有未提交的源码、脚本、版本升级和回归修改；全部保留并继续补齐，未重置或覆盖。接续修改归档在用户固定备份目录的 `startup-crash-20261127-0856/resume-0955-worktree.tar.gz`。
- 范围仅限 `floating_home_bar` 的 app 渲染与 runtime 窗口清理、相关测试及版本／文档；不修改莫奈、消息颜色、昵称头像、输入框等其他功能实现。
- 微信现场为 8.0.78（3180），主进程 `com.tencent.mm`。本轮不安装 APK、不启动或点击微信，不运行 Gradle、本地 APK／R8，也不查询或轮询 CI。

### 两类崩溃必须分开

| 版本 | 已有实机证据 | 本轮处理 |
| --- | --- | --- |
| 1.0.123（132） | `StackOverflowError`，此前匹配 APK 的 R8 mapping 已确认首次组合错误调用 `ComposeView.Content()` 自递归 | 保留此前显式 `this@ComposeHomeBar.HomeBarContent()` 修复；当前 SDK 字节码继续核对调用目标，不把它当作 1.0.125 的唯一解释 |
| 1.0.125（134） | 2026-11-27 09:00:18，PID 5301，主线程 `IllegalStateException: LayoutNode should be attached to an owner`；用户关闭该功能后启动恢复 | 消除底栏在 Compose 绘制遍历中同步调用原生 `View.draw()` 的路径，增加外层绘制隔离及延后清理；修复版启动／像素仍待用户实机复测 |

- 1.0.125 留存 APK SHA-256：`d7866b2bb3d525e1b6251f6e20681d701f27f56b9a666da473881984e3eb6726`。
- 崩溃筛选文件 SHA-256：`9815446bfa3ad1be33b9d450e8ad0f7d3f08d99b75403e07976eec2113ec07ed`。原附件、APK、mapping、设备原始日志及反编译产物均留在仓库外，不纳入提交。
- 已沿此前 DexSQL → JADX → Smali 的留存结果核对：`p21` 包含上述 owner 异常；`o21` 为绘制 scope／节点链，`j70.h0`／`hd2.h0` 出现在实机栈；实际 Miuix `LayerBackdropNode` 字节码通过 `DrawScope.record` 进入 backdrop 绘制。基线 `ViewBackdrop.drawBackdrop()` 内调用 `recordSource()`，其录制闭包同步执行微信 pager 的 `View.draw()`，存在跨 Compose／原生绘制重入和保留闭包迟到重放问题。
- **确定程度：功能归因及异常类型有实机证据，危险调用路径有生产源码／字节码依据；本轮没有在 ART 中复现并逐事件证明 owner 失效的唯一时序。不能把源代码守卫或 JVM 异常夹具称作该设备闪退复现，也不能在新版复测前宣布彻底修好。**
- LSPosed 的 `HostRuntime.refresh`／配置连接异常不是上述主线程绘制栈的直接因果证据，本轮不将其标成已定位根因或已修复。

## 2. 生效链与修正

现有配置／统一备份 → 宿主通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `FloatingHomeBarFeature` → `HomeBarOwner` → 每窗口 `HomeBarUi`／`ComposeHomeBar` → 真实四页 pager／原生底栏恢复链保持。支持版本、主进程、加载器定位和 API102 Hook 入口不变；未新增配置、权限、页面或备份字段。

1. **采样阶段**：复用既有 `ViewTreeObserver.OnPreDrawListener`，在布局完成、Compose 绘制前执行 `captureBeforeDraw()`；稳定 key 复用，实际内容变脏才推进代际。Compose `drawBackdrop()` 只消费已捕获 layer，不再调用 `recordSource()` 或原生 `View.draw()`。
2. **保留闭包**：原生采样限定于 `captureInProgress`，并核对资源有效性、生命周期、source 身份、attached 与 window token。无效或迟到重放只使缓存失效并返回，不在 Compose 绘制内补采、不延时重刷、不轮询。
3. **原生外层边界**：`HomeBarHostView : FrameLayout` 包含 `ComposeView`，在生产 `dispatchDraw` 外层执行 `HomeBarDrawGuard`，覆盖内部 Compose modifier 之外的子视图绘制。Canvas save／restore 在 `finally` 配对；同实例递归和退役后绘制直接返回。
4. **故障退役**：普通 `RuntimeException` 按窗口仅报告一次并停止重复绘制，包装为 `HomeBarUi.RenderingFailure`。`HomeBarOwner` 立即使该窗口失效，复用已有合并主线程 cleanup 槽，在当前遍历退出后退役并恢复该窗口的原生底栏；不在 draw 中同步 dispose／移除，也不触发逐帧重装。`Error`／linkage 错误不伪装成可恢复绘制异常。
5. **清理完整性**：runtime 挂载身份为外层 host；`mounted()` 核对外层真实父容器，内层仍使用独立 Recomposer 和已有生命周期。关闭保留外层身份、移除外层父子关系、处置 Composition、销毁 Lifecycle／ViewModelStore，等待引擎实际退出后再归还图形额度；移除或处置失败保留占用并重试。

## 3. 资源预算与峰值

| 资源类别 | 全局上限 | 全部 36 功能原／新声明总额 | 本功能原／新声明 | 本轮增量 |
| --- | ---: | ---: | ---: | ---: |
| 声明修改目标 | 4096 | 419 | 18 | 0 |
| 通用句柄 | 8192 | 1051 | 23 | 0 |
| 转交句柄 | 8192 | 422 | 3 | 0 |
| observe 订阅 | 4096 | 32 | 0 | 0 |
| 任务槽 | 2048 | 58 | 0 | 0 |
| 缓存条数 | 65536 | 21793 | 34 | 0 |
| 缓存权重 B | 383778816 | 383352832 | 142606336 | 0 |
| 能力租约 | 1024 | 45 | 2 | 0 |
| after 订阅 | 1024 | 207 | 0 | 0 |
| scoped 订阅 | 1024 | 4 | 0 | 0 |

缓存权重：全局声明 383,352,832 B（365.59375 MiB），全局上限 383,778,816 B（366 MiB）；本功能 142,606,336 B（136 MiB）。

- 原申报与管理上限未调整：SDK 编译后的 `FeatureDefinitions`／`FeatureResourcePlan` 实际求值，并逐字节核对预算定义文件与基线一致，见 `budget.json`。预算是管理额度，不是微信 RAM、GPU 实测或性能收益。
- 仍最多两个窗口；每窗口新增一个 host 容器和实例内小状态／guard，归属现有 renderer，不新增 Bitmap、GraphicsLayer、录制副本、Hook、任务、线程或队列。原有源图层与 overlay 图形估算及 34 条／136 MiB 声明保持；未扩大任何全局额度或兼容白名单。
- 原有 listener 复用并由 `RenderResources` 保留直到实际反注册；失败窗口和未退出引擎的资源继续计费。cleanup 仍使用既有合并槽，不产生异常后的每帧任务／日志循环。
- 稳定帧 key 复用、窗口／source 校验继续有效；改变采样阶段的真实帧耗时、首帧显示、GPU 行为和至少 60 分钟内存／GC 趋势尚无同条件实测，不承诺零掉帧或量化内存改善。

## 4. 独立性与共存

- 不新增、替换或移除宿主 Hook，不修改 `SharedHomeBarTargets`／共享适配器语义、精确声明、参数／返回值或宿主至多一次执行合同。只改变该功能私有渲染与故障窗口的清理分支。
- 关联范围：四页沉浸与首页底栏共享原生磨砂／背景交还；既有首页目标共享及生命周期／通用资源管理。直接受影响者按 `check_home_bar_runtime.py --suite all` 回归，包含真实生产 owner、共享管理器和沉浸原生 chrome 组件，平台／宿主／UI 体有明确替身边界。
- 新增 20 轮双窗口绘制失败：故障窗立即失效、延后恢复原生底栏、原始 cause 保留、不重复报告／重装；存活 peer 继续导航、Hook 与计费不被撤销；关闭后零残留。
- 原有两个启闭顺序／80 轮共存、第二窗口挂载失败、图形预算拒绝、第三窗口容量拒绝、卸载失败保留与重试、迟到回调、配置迁移等回归继续执行。SDK／JVM 通过不等于 ART／真实微信多功能共存通过。

## 5. 验证、失败记录与输入一致性

最终命令及实际返回码见 `validation.json`，PASS 摘录见 `validation-summary.log`。参数中的本地工作目录为 `/tmp/nice-startup-crash-20261127/verified-outer-host`。

| 检查 | 命令入口 | 返回码 |
| --- | --- | ---: |
| 真实 SDK37／API102／Compose 全生产源码编译及内容调用目标 | `python3 scripts/check_home_bar_ui.py`（完整参数见 receipt） | 0 |
| 原始 Recomposer、外层 host 绘制及 renderer 关闭合同 | `python3 scripts/check_home_bar_compose_mount.py`（完整参数见 receipt） | 0 |
| 生产 gate／capture 状态及源码阶段约束 | `python3 scripts/check_home_bar_draw.py`（完整参数见 receipt） | 0 |
| 生产 owner／中央预算／共享与沉浸关联 | `python3 scripts/check_home_bar_runtime.py`（完整参数见 receipt） | 0 |
| API27～33 JVM 边界 | `python3 scripts/check_home_bar_api_compat.py`（完整参数见 receipt） | 0 |
| 既有拖动合并行为 | `python3 scripts/check_home_bar_drag.py`（完整参数见 receipt） | 0 |
| 项目正式本地检查入口 | `python3 scripts/check_project.py`（完整参数见 receipt） | 0 |
| 差异空白／格式 | `git --no-pager`（完整参数见 receipt） | 0 |

共 8/8 组退出 0；1366 项生产／检查／配置输入的前后 SHA-256 完全一致。SDK 生产输入 790 项不变；55 个 AAR 要求通过，无重复类，renderer 无 ComposeView.Content 调用。独立预算求值与旧源码负向对照另列，不混入 8 组计数。

- `baseline-source.json`／`baseline-source.log`：从固定基线直接读取旧生产 `ViewBackdrop.kt`，当前源码集成守卫按预期退出 1，原因是原生绘制仍位于 Compose draw 内；**只证明旧源码违反阶段约束，不证明实机异常被夹具复现**。
- `check_home_bar_draw.py` 已接入 `check_project.py` 的 source-only 入口。修正 source-only 路径的快照变量初始化，未削弱断言；完整模式执行生产 gate／capture key 状态测试。
- 外层 ViewGroup 回归直接执行 SDK 编译的生产 `HomeBarHostView.dispatchDraw`，Canvas／View 仅为显式 Android 方法体替身；不模拟 Compose 节点状态来证明根因。覆盖 20 轮 Canvas 恢复、同实例重入、inactive、仅一次异常、peer 隔离、延后移除、上报异常和 Error 传播。
- mount 继续使用原始 Compose／Lifecycle／Recomposer 类；renderer 清理夹具补齐真实外层 host 身份、父关系移除、失败保留、实际 effect 退出后再释放，不再只检查内层 ComposeView。`Unsafe` 仅用于绕过 Android 原生构造以执行关闭合同；这不是 Android View 初始化或真实像素测试。
- 接续期间一次辅助修改脚本在格式修正断言处停止；已读取部分写入结果后仅完成剩余部分，没有盲目重放。终端曾停留在 Git pager，退出后使用 `--no-pager`／定向输出恢复；未重置工作树。
- 编译器的既有弃用警告及 fixture 的 Unsafe 警告不隐瞒；命令实际返回码、完整原始本地日志和依赖哈希保留。仓库只存命令／结果、输入哈希、依赖 receipt 及 PASS 摘录，不存设备原日志或 APK。

## 6. 交付边界与用户验收

- 本轮源码与允许本地验证完成后统一中文提交推送；实际 Git 回执保存在用户固定备份目录并在交付说明报告。源码四项清单的最后一项以真实推送与远端同哈希核对完成，不以预写文档代替。
- Android AGP／Manifest 全流程、Lint／R8、ART、真实微信冷启动、玻璃实时采样／四页切换／触摸与前后台转场：本版待验收。本轮只检查真实 AAR 元数据，不将它等同完整 Android 构建。
- 同设备关闭／单开／关联同开／反复启停与至少 60 分钟 CPU、GC、内存和帧耗时：待验收。
- 此前通讯录／发现滚动闪烁仍按**未定位／未闭环**记录；本轮不是该项验收，也没有扩大到配置连接异常。
- 用户自行安装更新后，先在底栏关闭状态确认可启动，再开启首页悬浮底栏并重启微信，检查四页切换、前后台、关闭后恢复原生底栏。开启测试存在再次闪退风险；若仍复现，可暂时关闭该功能并保留本版 LSPosed 崩溃日志，不需清空聊天数据。助手未擅自操作手机或替用户完成此测试。
