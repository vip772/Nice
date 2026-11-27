# Nice 1.0.127（136）首页悬浮底栏冷启动等待点修正

## 1. 范围与证据边界
- 任务：微信重启首次进入先显示原生底栏，约一两秒后切换为悬浮底栏。仅修改底栏的运行时安装顺序及已有层级恢复时机，不改微信分页、其他功能实现、配置、Hook 目标或图形预算。
- 基线：`dev` / `c759ae33403e591e7eeed9a3e6f8f922a58fb3a0`。本轮开始已有 3 处接续改动，已保留并审查；新增夹具前另行备份，不重置历史工作区。
- 用户已明确反馈 1.0.126 的“闪烁已修复”。该确认不代替本轮冷启动延迟的新版实机验收，也不补填 Android/R8、ART 或长期性能结果。
- 历史附件日志只有模块整体／功能阶段耗时与两次 `feature.lifecycle.floating_home_bar: RejectedExecutionException`，没有底栏内部阶段耗时或可归因调用栈。原日志附件本轮已不可重新读取；不声称本轮重新读到了原始日志。固定备份内仍有设备 1.0.126 APK 与 mapping。
- 本轮重新读取 mapping 的 `pg_map_id` 为 `149efe2588d1d64671295f4732611b4c7272c4ef7ab4dbc025318e5f0f2e5bea`；版本匹配与原日志范围不等于异常来源已定位。

## 2. 已核实的源码等待点与修正
### 2.1 串行安装队列
`RuntimeFeatures.register` 原先按 `FeatureDefinitions.all()` 目录顺序注册；`FeatureRegistry.apply` 顺序遍历 `LinkedHashMap` 并同步调用安装器。底栏此前位于消息气泡、首页文字颜色、消息文本颜色之后，存在等待这些安装器返回的路径。

现在仅把 `floating_home_bar` 注册到运行时首位，其余功能相对顺序及设置目录顺序完全保留。关闭底栏时仍按原统一开关跳过，不改变其他功能的开关、状态、资源或安装器实现。未测得上述三个安装器在用户设备上各自耗时，不能把一两秒全部归因于其中任何一个。

### 2.2 已创建但未附着层级的恢复
保留原生 `MainTabUI.d():void` 成功后挂载路径；新增在已有 Activity `STARTED` 回调中调用原恢复入口，并去掉 `recover()` 对 `pager.isAttachedToWindow` 的额外等待。层级缺少 MainTab、pager、adapter 或真实原生底栏时仍直接退出，不提前伪造原生层级。

提前挂载没有新增一套 Compose 初始化：沿用 `WindowSession.attach → positionBar → HomeBarUi.mounted → ComposeHomeBar.mounted`。既有 renderer 已设置本会话显式 parent Recomposer、Lifecycle/SavedState/ViewModel 所有者；既有 `mounted()` 已明确支持尚未派发窗口 attachment 时 `createComposition()`。原 `MainTabUI.d()` 成功路径本来就不要求 pager 已 attached。本轮仅让恢复路径遵循相同条件，不改 renderer 的绘制、组合或清理实现。

仍先挂上外层 host 并确认 composition，再隐藏原生底栏和移除其子控件；失败保持原生导航，保留逐项恢复、未完成清理计费和窗口隔离。重复 STARTED/RESUMED 不重复创建 renderer 或 Hook，不增加延迟任务、轮询、每帧重挂或主线程等待。

**结论限定：** 源码上的排队与恢复等待点已修正；现有设备证据尚不能唯一证明用户观察的一两秒全部来自这些路径。模块配置读取、Hook 安装与真实系统首帧仍可能早于或晚于首页显示，不能承诺零帧原生回退或量化提速。

## 3. 两次拒绝异常：仍未定位
`HomeBarRenderResources.reserve`、统一资源预算、会话句柄和 DEX 定位等路径均可能抛相同异常类。`HostRuntime` 的 `feature.lifecycle.<id>` 只是功能错误通道，不是底栏具体分配点。匹配的 mapping 不能从一个异常类型恢复不存在的调用栈。

本轮不把异常归为 136 MiB 图形预算不足，不扩大任何额度，也不声称该异常已修复。已有资源拒绝回归验证拒绝后的租约回滚、原生底栏恢复及另一窗口继续工作，但本地夹具不是两条历史设备异常的根因证明。未新增常驻诊断或要求用户反复安装诊断版。

## 4. 资源、兼容与开销
- 底栏保持 18 修改目标、23 通用句柄、3 转交句柄、2 能力租约、0 任务、34 缓存条目／136 MiB；全局缓存权重声明上限 366 MiB 保持。该值是准入边界，不是进程 RAM 实测。
- `FeatureDefinitions`、`FeatureBudget`、`FeatureResourcePlan` 与基线字节一致，公共适配器、共享白名单、原生 Hook 签名／前后阶段均不变。
- 顺序变化只越过三个聊天／颜色功能；底栏与莫奈、四页沉浸及后续功能之间的原相对顺序不变。新增顺序回归使用真实 RuntimeFeatures/FeatureRegistry，安装器换成明确的事件记录替身；实际底栏安装／生命周期、共享目标及沉浸磨砂组件仍由既有生产类回归覆盖。不能把事件记录替身当作三功能真实渲染同开实机结果。
- 完整 runtime suite 覆盖两种启停顺序、80 轮底栏／沉浸组件共存、窗口失败隔离、容量拒绝、关闭释放、失败计费重试和迟到回调。原 Compose 引擎、真实依赖 parent resolver 与绘制守卫保持专项验证。

## 5. 验证结果与方法
最终 8/8 组本地检查退出 0；1366 项输入前后哈希一致。完整 SDK/API102/Compose 编译覆盖 790 项生产输入；其后仅修正平台夹具初始化，生产输入逐项复核一致后复用该已成功编译结果，挂载及其余检查全部重跑。三个负向对照均编译退出 0、定向测试按预期退出 1。
最终命令、退出码、输入冻结与失败记录见 `validation.json`、`validation-summary.log`、`inputs-before.json`、`inputs-after.json`。实际生产定义求值见 `budget.json`，旧生产来源与结果见 `baseline-source.json`。

新增回归：真实运行时注册／apply 顺序 20 轮；已附着与未附着各 20 轮 STARTED 恢复，覆盖 pre-RESUMED、重复回调、关闭恢复、零残留及关闭后迟到回调；真实 Compose 1.12.1 parent resolver 补未 attached 分支。Android View 方法体、宿主 MainTab 与 renderer 仍有明确 JVM 替身，不是完整 Android 组合挂载、像素或 ART 验收。

初轮运行时检查退出 1：新增测试误用了另一套平台夹具的 `Window.detachDecor()`，编译时即失败。已改为本套夹具原有 `View.attached` 状态字段，不改变生产判断、不削弱断言；原失败日志保留于固定备份目录。

首次挂载回归也曾退出 1：Unsafe 分配绕过新增平台字段的默认初始化，导致原本 attached 对照被误标为 detached。仅在平台对照工厂显式设置初始 attached 状态，保留后续 detached 分支与原始 Compose 抛错断言；该失败及 SDK 成功记录均保留。

旧源码负向对照在临时目录单独编译，不回写工作树；分别检查真实基线注册顺序、真实基线 owner 的 STARTED 行为，以及只恢复 attached 门槛的当前 owner。对照验证的是源码等待路径，不是用户设备延迟时长。

## 6. Git 与待验收边界
按用户既有授权统一中文提交推送 `dev`；以真实 Git 回执和联网远端哈希为交付凭据，不预填尚未产生的哈希。备份、完整本地日志及 Git 回执目录：`/storage/emulated/0/1-Nice备份/homebar-cold-start-20261127/`。

新版实机待用户验收：重启首次进入时原生底栏是否仍出现及切换时延；四页点击／滑动、玻璃与滚动、前后台恢复、关闭恢复。测试目的为确认首显和生命周期没有回退；开启底栏后的重启测试仍可能遇到启动／绘制异常，若复现先关闭该功能并保留新版日志，不清空微信聊天数据。

未运行 Gradle、未本地构建 APK、未操作微信、不跟踪或轮询 CI。Android/R8、ART／实际显示与同条件至少 60 分钟内存／GC／帧耗时仍待验收；两次拒绝异常保持“未定位”，整体冷启动现象未获新版实机确认，不宣布完全修好。
