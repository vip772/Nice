# 莫奈搜索入聊与浮窗往返排查

上一轮基线 `9d38440`；本轮源码基线 `4f02725`。用户确认新版首页直达聊天的分组栏闪色已修复。本轮问题是搜索入聊后的气泡、资料页及「我」页面掉色，以及浮窗往返后的聊天、资料和「我」页面掉色。用户提供的截图显示局部原生色回归，不足以独立确认具体 View 或系统窗口层。

- 录屏为约 3.34 秒的入聊/返回片段，不包含浮窗切换。缩至 108×234、按约 60fps 对齐抽帧；x=78..103、y=25..28 的通栏区域在转场前约 `#ede7eb`，约 1.45 秒变为相邻页面底色 `#faf0f6`，返回后恢复为通栏色。数值有压缩/合成误差，不用于断定单帧的具体 View 或窗口系统图层。
- 日志最后一条队列异常与最后一条并发修改异常均早于 `9d38440` 提交时间及 21:40:57 的末次模块启动，导出中没有更新的同类错误；不能用历史异常解释本轮截图，也不能把未复现写成永久消失。
- 微信 8.0.78（3180）APK SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。`TaskBarContainer.y` → `TaskBarBottomView.onDraw` 读 `d` → Paint 填充；`r0.run` 用 `a07/BW_93`（浅色 `#ededed`、夜间 `#111111`）或 `j7/u`（`#111111`），`b0.v` 会重算 alpha 再调用同一 setter。现有反编译片段见 [status-groupbar](../status-groupbar/REVIEW.md)。此前 Session 隐藏分组条就恢复原生填充；上一版的可见前色板刷新不覆盖这个方向。现在分组显示时维持原透明交接，隐藏时只在启用莫奈表面且现有 lease 有效时映射已核实的两种中性底色，保留原 alpha，特殊颜色原样。停止后比较恢复，不新增 Hook。
- DexSQL 直接查询 `/sdcard/Download/微信8078.apk`。APK 声明了 `FTSMainUI`、`ChattingUI` 和 `ContactInfoUI`。下文的设备事件确认了本次复现实际经过的 Activity。`ChattingUI` 声明自行处理 `screenSize`，`LauncherUI` 有 `onMultiWindowModeChanged`，`ContactInfoUI` 有配置回调并在 `x7()`、`t7()` 直接写入页面背景。FTS 的混淆调用图未能直接证明目标点击方法，故搜索入口差异作为场景证据，不冒称已定位到 FTS 点击回调。
- 1.0.99 在 Activity 停止时撤销绘制与尺寸监听，在既有 Activity 生命周期及宿主背景刷新信号到来时重新登记 Decor。普通 Application 配置刷新会跳过已停止窗口。生产实现未接入 Activity 的配置或多窗口回调。
- JVM 夹具直接创建 `ChattingUI` 并派发 `onActivityResumed`。配置及多窗口辅助方法也会额外派发 `onActivityStarted`。用隔离副本分别移除这次额外派发后，两项恢复回归均失败。配置回调用例的背景仍为 `#ededed`，尺寸监听数为 `0`。

## 1.0.99 实机复测（微信 8.0.78，三星设备）

- 用户确认两条路径仍掉色。搜索入聊时气泡立即掉色，资料页和「我」页也掉色。进入浮窗立即掉色，恢复全屏后仍未恢复。验收通过 0/2。
- 设备时间 `01:01:51.211` 创建 `FTSMainUI`，`01:01:59.323` 创建独立 `ChattingUI`，同进程记录该聊天页的 `onStart` 和 `onResume`。打开资料页及随后返回 `LauncherUI` 也都有 `onStart` 和 `onResume`。首页直达的对照窗口没有创建独立聊天 Activity。DexSQL 查到 `LauncherUI.startChatting` 调用 `NewChattingTabUI.t`，后者可创建 `ChattingUIFragment` 和 `ChattingUIProxy`。独立路径的 `ChattingUI.onCreate` 加载 `0x7f0e0454`（`y_`），经 `o7()` 创建 `ChattingUIFragment` 并挂到 `0x7f0a49c5`（`jmc`）。搜索点击处理方法仍待定位。
- 任务 `16048` 在 `01:02:22.755` 从全屏（1）变为自由窗口（5）。随后 `LauncherUI` 在 `01:02:22.846` 执行 `onStart`，在 `01:02:22.885` 执行 `onResume`。`01:02:34.676` 同一任务切回全屏，切换点附近未见 `LauncherUI` 新的 `onStart` 或 `onResume`。Nice 中记录的莫奈功能状态为 `ENABLED`，该状态不反映各 Decor 的登记、绘制或实际颜色写入。
- 进入浮窗及搜索入聊都记录到启动和恢复事件，单凭缺少生命周期回调无法解释这两处首次掉色。当前缺少 Nice 在上述时刻的 Decor 所有权、首次绘制结果及原生颜色覆盖顺序。
## 1.0.100 修复与验证边界

- 微信 3180 主进程通过宿主 Application ClassLoader 解析四个声明方法：`LauncherUI.onConfigurationChanged(Configuration)`、`LauncherUI.onMultiWindowModeChanged(boolean)`、`ChattingUI.onConfigurationChanged(Configuration)`、`ContactInfoUI.onConfigurationChanged(Configuration)`。仅在原生成功返回后刷新对应 Activity 的已附着、显示中的 Decor；不会把配置回调当作 `onStart`。正式方法签名与 `jmc` 容器由宿主合同检查核对。
- 独立聊天页的 `jmc` 收到子树挂载时，用弱引用记录待处理子树，在已有的 `dispatchOnDraw` 完成边界一次性复核。仍使用原有所有权、保护边界与批次准入，不追加稳定帧扫描或轮询，不扩大绘制容量。
- 新订阅使用 `FeatureContext.after`，不修改原生入参、返回、执行次数和异常。现有沉浸配置观察位于首页 Fragment 的链路，不替代本次 Activity 目标；背景交接沿用 `MonetSurfaceHandoff`。修改目标仍为 31，成功观察从 13 增至 17，相应增加四个通用句柄及功能总资源额度。全量夹具包含 24 次开关和逐目标安装失败回滚。
- 以 `18be425` 的生产代码运行新夹具，进入浮窗后不重绘的断言失败。当前 JVM 套件验证浮窗进入、无额外 resume 的全屏恢复、资料页原生重写和独立聊天晚挂载。聊天的晚写顺序是夹具模拟，不是已证实的设备执行顺序；聊天气泡、资料页、「我」及分组栏仍需新版实机验收。

## 1.0.99 交付时的本地验证

- `check_monet.py --production-revision 9d38440`：新增同色板窗口重绑定用例按预期失败（退出 1）；工作区 `check_monet.py` 全量退出 0。
- `check_pinned_groups.py`：全量退出 0，含既有安装/清理以及 25 轮分组透明交接、隐藏期原生填充、真正零透明度、未知颜色及关闭恢复。原基线的可见前夹具不能把 `View` 写入生产匿名子类字段，也未设置可见条件和 worker 线程，在断言前失败；本轮以实际 TaskBar 转场契约回归替代该无效夹具，不等同于验证分组条实际屏幕像素。
- `check_monet_host_contracts.py --host-root /sdcard/Download/wechat8078_decoded`：退出 0。`check_monet_integration.py`：SDK/API102、共享目标、沉浸协作检查退出 0，输入哈希未变。
