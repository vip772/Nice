# 聊天工具栏「系统拍摄」退出核查

基准：`dev@1e594640b112ce19369a72180a94d9068038fe9c`，Nice 1.0.139（148），设备微信 8.0.78（3180）、主进程。只读 `logcat` 与 `dumpsys activity exit-info`；未启动、点击或结束任何应用。

## 实机证据：进程先退出，结果后回传

| 2026-12-09 设备本地时间 | 系统记录 |
| --- | --- |
| 15:07:17.306 | 同一任务启动三星相机，动作为 `android.media.action.IMAGE_CAPTURE`；微信 `LauncherUI` 暂停。 |
| 15:07:17.814 | `LauncherUI` 停止。 |
| 15:07:22.502–.515 | 微信旧主进程 `am_proc_died`，事件记录 adj=900。`ApplicationExitInfo` 确认 `reason=3 (LOW_MEMORY)`，记录的 RSS 为 813 MB。 |
| 15:07:22.578 | 微信新主进程启动。 |
| 15:07:24.159–.620 | 三星相机退出，系统重新启动 `LauncherUI`，然后记录 `onActivityResult`。 |

这一次不是拍摄结果回调抛出 Java 异常：旧进程在相机退出前已被系统终止。本次有界的 crash buffer 未见匹配的微信 `AndroidRuntime` 崩溃栈。813 MB 是进程 RSS，不是 Nice 堆占用；这份证据不能分摊内存来源，也不能证明历次退出都是同一原因。

## 原生链路与修复范围

- `ChatToolbarRuntime.rebuild` 的 `system_camera` 复用相册 Grid 长按；点击仍按当前 Adapter／View／item ID 调用原生 listener，不另造相机 Intent。3180 DEX 以 DexSQL 定位与查调用，再用 JADX 和关键分支 Smali 核对：`AppPanel.r(AppPanel)` 安装 `b.onItemLongClick`；相册分支调用 `AppPanel.j(AppPanel, boolean)`，使用原生 `u.c(int)` 分发。聊天的 `v4.c(0)` 在相机权限分支进入 `k4.F()`；后者以请求码 `201` 调用 `ie0.x.cj`，由微信保存原生输出路径、授权输出 URI，并从原聊天 Fragment `startActivityForResult`。不碰媒体文件、权限、结果路由和发送逻辑。
- 已证实的额外工作：旧工具栏每次 `recoverFooters → initializeKnownPanels` 都主动调用 `AppPanel.r`。相同页数时，宿主也会刷新 Adapter 数据，再 `setAdapter` 并重设两个 listener；页数变化还有布局移除和重新 inflate。回到一个已有可用 Grid 的 Activity 不需要这次额外初始化。现有 Grid 有可用 Adapter 和点击监听时，只走原有有界快照；缺少可用 Grid 时保留原生初始化和原来的 watchdog。真实的宿主初始化照常执行。
- 只修改 `chat_toolbar` 的网格恢复路径。无新 Hook、任务、缓存、保活、轮询或异常屏蔽；资源申报、开关、数据/备份协议及版本号均不变。没有证据证明这一处重复工作是这次系统回收的唯一或主要内存来源，不把去掉这段工作表述为阻止系统回收。

## 定向验证

- `python3 scripts/check_chat_toolbar_runtime.py --sdk <已核对的依赖 SDK>/runtime --work <本次目录> --report-dir <报告目录> --suite all`：退出 `0`。重编当前工具栏 Kotlin、core 与共享适配器 Java；动作、所有权、快捷回复、在途结果、原生恢复五组通过。20 轮外部 Activity 交接验证：原生长按一次、已可用 Grid 返回不重置、宿主显式初始化照常、欠缺 Adapter 仍恢复。启停、缓存重挂、资源边界和失败回滚沿用同套检查。
- 同一动作检查用 `--runtime-source` 替换为基准真实源码：退出 `1`，失败在「相机返回不应重新初始化已可用的 AppGrid」。这组替身只证明额外调用被移除，不模拟相机、内存回收或发送结果。
- `python3 scripts/check_project.py` 和 `git diff --check`：均退出 `0`。完整命令、返回码及脱敏取证摘要保存在 `/storage/emulated/0/1-Nice备份/toolbar-system-camera-20261209/`。

尚待用户实机验证系统拍摄确认／取消后能否返回原聊天，以及相同使用条件下是否再次出现 `LOW_MEMORY`。未运行 Gradle、未构建 APK、未追踪 CI。
