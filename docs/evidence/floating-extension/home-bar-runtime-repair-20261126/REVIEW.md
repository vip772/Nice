# 首页底栏运行故障与设置布局修复

- 基线：`d2159e7a04fad35b46aa8cca574fdd49c3edce2d`，分支 `dev`，基线工作区干净。
- 当前源码版本：Nice 1.0.123（132）。
- 本项 ②（底栏异常）与 ①（设置列表）按顺序实施；本记录仅报告源码和本地定向检查，不代表实机验收。

## 用户证据与源码定位

用户提供的 Nice 日志显示：`HomeBarOwner$WindowSession.positionBar:167` 多次 `StackOverflowError`，约每 0.5 秒重复；首页文字颜色 `MessageConcurrentMap.putIfAbsent:24` 和消息文本颜色 `TextColorWeakMap.put:18` 另有容量拒绝。

检查 `HomeBarOwner.WindowSession.positionBar()`、`attach()`、`applyConfiguration()` 与 `ComposeHomeBar.mounted()`：原路径在每次 `positionBar()`（包括已挂载后的重复位置刷新）都调用 `ui.mounted()`；`ComposeHomeBar.mounted()` 无条件调用同一 `ComposeView.createComposition()`。原位置同步过程无重入保护。用户日志的栈溢出位置与这一真实递归风险相符；本地通过生产 Owner 夹具注入同步重入，证实旧机制可能再次进入挂载，而新守卫可在同一窗口会话中短路。具体设备上首次触发该回调的 Android/WeChat 路径仍须实机复核，未把夹具结果冒充 ART 堆栈。

`positionBar` 失败后，Owner 会 `context.requestReinstallation()`；因此重复位置异常会反复进入失败／重装路径，足以解释严重卡顿风险，但日志未提供帧耗时或 CPU 数据，不能量化实际卡顿贡献。

## 修复范围

1. `positionBar()` 新增窗口会话级 `positioning` 重入保护，并以 `finally` 复位；重入时无额外排队或重试。
2. 只有 renderer 真实切换到目标父容器时才调用 `ui.mounted()`，同父容器重复定位不再重复创建 Compose composition。切换后仍在主线程挂载并保持原有浮动／普通底栏父容器、隐藏原生底栏、失败清理与恢复顺序。页面切换、自动隐藏、点击、滑动、角标、磨砂／液态玻璃和手势逻辑未改。
3. `MessageConcurrentMap` 的既有通用 `put`／`putIfAbsent` 超限拒绝语义不变。仅新增可选反射缓存 `putIfAbsentIfAvailable`：达到 256 项时不缓存新值，但调用方继续使用已查出的反射结果。只替换首页文字颜色及消息文本颜色中可重算的反射/资源 memoization；miss 集合、业务状态和 Hook 注册不改变。
4. 消息文本颜色 native-message 弱 memoization 达 128 条时停止添加新弱条目，不阻断本次已解析结果；受管理的着色／恢复状态容量和安装预算不变。
5. 设置列表调整为气泡开关→气泡设置、消息文本颜色开关→消息文本颜色设置、首页文字颜色开关→首页文字颜色设置；并新增列表顺序源守卫。
6. 版本提升到 1.0.123（132）。资源申报、全局容量及液态玻璃库依赖均未调整。

## 液态玻璃依赖核对

当前 app 已声明 `top.yukonga.miuix.kmp:miuix-blur-android:0.9.4-rc01`、两种 Material Symbols 图标库；`FloatingBottomBar` 实际使用 Miuix `Backdrop`、`layerBackdrop`、`drawBackdrop`，玻璃模式由 `FloatingHomeBarSettings.BACKDROP` 配置控制；`HomeBarBackdrop` 将 shader 路径隔离在 API 33+，低版本沿既有回退。本项没有证据支持“缺少玻璃 API”是当前故障根因，所以不引入第三方新库或改变液态玻璃实现。此前远端合并后的全页面 SDK 编译因网络无法解析底栏依赖受阻，本轮仍不能声称全量 app 编译通过。

## 本地验证

| 检查 | 当前工作树命令 | 结果 |
|---|---|---|
| 首页底栏生产 Owner、Mount 重入注入、生命周期／共享／资源完整套件 | `python3 scripts/check_home_bar_runtime.py --suite all --sdk /tmp/nice-message-bubble/remote-integration-20261126/sdk --work /tmp/nice-homebar-regression-20261126` | 退出 0；测试包含同步 mount 回调再次进入 `positionBar()`，composition 仅挂载一次。Android View／宿主仍为明示替身，不是 ART |
| 首页文字颜色与当前布局顺序 | `python3 scripts/check_home_text_color.py --reuse-message-work /tmp/nice-message-bubble/remote-integration-20261126` | 退出 0；含两条交换顺序的首页共享消费者回归及新列表顺序断言 |
| 消息文字颜色容量、生命周期与安装器 | `NICE_MESSAGE_WORK=/tmp/nice-message-bubble/remote-integration-20261126 python3 scripts/check_message_details.py --skip-unavailable-host-dex --skip-kxml-parser-smoke` | 退出 0；缺少的冻结宿主 DEX/KXML 明确跳过 |
| 消息文字颜色 renderer | `python3 scripts/check_message_text_color.py --reuse-message-work /tmp/nice-message-bubble/remote-integration-20261126` | 退出 0；加 256 项可选反射缓存到限、不抛错且不越界断言 |
| 消息气泡与消息文字颜色共存 | `python3 scripts/check_message_bubble.py --reuse-message-work /tmp/nice-message-bubble/remote-integration-20261126` | 退出 0；编译受影响文本色生产源码，80 轮共存／开关顺序回归 |
| 全项目守卫 | `python3 scripts/check_project.py` | 退出 0 |
| 格式 | `git diff --check` | 退出 0（最终状态再次核对） |

## 未完成／待验收

- Android/R8、全 app SDK/Compose、本地 APK 构建均未通过本项证明；全量设置页 SDK/Compose 检查当前因 Maven/TLS 依赖获取阻塞。未运行 Gradle 或本地 APK。
- 微信真实运行仍需用户验收：确认开启后原生底栏隐藏、悬浮栏可见且触摸正确；切换两种底栏模式、液态玻璃开关、首页滚动与转场时观察异常日志是否停止，再与首页文字颜色和消息文本颜色同时开启检查。
- 用户日志中该次历史 `StackOverflowError` 及设备上的卡顿原因不能被本地测试抹去或追记为实机已修复；新版尚无 ART 栈、真实像素、帧耗时、CPU、GC 或长时内存数据。至少 60 分钟性能同条件数据仍待验收。
- 本轮按用户最新授权统一提交推送；没有构建新版 APK，实机待验收。
