# 首页首次布局：底栏图形预约（1.0.131 / 140）

基线 `dev@f148a4f`。验收目标是已开启功能时，强停或重启微信后直接进入首页，不访问 Nice 菜单也能挂载并保留悬浮底栏。不是提前隐藏原生导航，也不是用超时重试追赶首帧。

## 证据与归因边界

- 旧实机 Nice 1.0.130（139），微信 8.0.78（3180），API 36。附件是两条日志：模块加载成功（启动 4669 ms，配置 42 ms，功能 4525 ms），62 ms 后记录底栏 `RejectedExecutionException`。这些是状态上报时间，不是底栏显示耗时。没有可还原的异常栈；mapping 自身不记录哪条分支执行过。
- 设备上已安装 APK 的 R8 marker 与附件 mapping 的 `pg_map_id` 一致（`a839d5d7…8fd0fcc`）。只读核对恢复后现存首页的窗口、控件类别和尺寸：`LauncherUI` 的窗口 `1440×3120`，appBounds `(0,128)-(1440,3120)`；`CustomViewPager` 实际 `1440×3120`，`wp0`（mapping 中的 `HomeBarHostView`）已挂载，原生底栏高度为 0。**这不是首次拒绝时的现场快照**。不收集页面文本、联系人、截图或完整层级。
- 旧 `RenderResources.ensureGraphics` 在分页未布局或还为原生底栏让位时，使用分页面积与 `resources.displayMetrics` 面积的较大者，并固定下来。以实际窗口与 appBounds 之差建立旧生产代码对照：先按 1440×2992 准入，后验 1440×3120，会命中 `checkSource` 拒绝；此时并非底栏共享的 136 MiB 配额已用完。`WindowSession.failure` 退役该窗口，清理恢复原生导航；没有新的首页生命周期事件就不会立即重装。
- Nice 菜单的连接回执会要求宿主刷新配置；返回首页会重新走 `STARTED/RESUMED → recover`。这提供了新的挂载机会，不是功能显式依赖菜单。源码和旧失败对照证实了尺寸缺陷；不据此断言历史日志中的所有拒绝都是同一原因，也不将本轮解释为微信低内存退出修复。

## 修改和资源影响

`ComposeHomeBar` 把实际拥有该窗口的 Activity 传给 `RenderResources`。API 30+ 首次准入取 `currentWindowMetrics.bounds`，不是扣除系统栏的可用区或最大物理屏幕；低版本优先取已测量 decor，未测量时区分全屏和多窗口。按真实分页和窗口两者的较大面积计源图层，overlay 长边同步采用窗口几何，**先成功取得租约，再发布可采样面积**。后续配置更新不重复查询窗口或追加预约。

底栏 34 条 / 136 MiB、全局 451 MiB 声明上限不变；计费是资源准入，不是 RSS/GPU 实测。未新增 Hook、任务、监听、重试或设置项；未改微信菜单、配置授权、头像或其他功能。超限继续拒绝；保持先成功挂载再隐藏原生、关闭时恢复原生及原有双窗隔离。

## 验证（本地，不是 ART 或像素验收）

工作目录变量 `D=/tmp/nice-homebar-window-131`。

| 验证 | 结果 |
| --- | --- |
| 基线 `check_home_bar_runtime.py --suite owner` + 新首次布局断言 | 退出 1；`First full-window layout rejected after early app-bounds admission; no menu/resume`（`old.log`） |
| `check_home_bar_ui.py --report-dir $D/ui --classes-dir $D/classes` | 退出 0；808 个生产输入，SDK/API102/Compose + javac，编译期间无输入变化 |
| `check_home_bar_runtime.py --suite all --sdk $D/classes --work $D/verified` | 退出 0；未布局、仍为原生底栏让位、已铺满三种初始值，分屏带偏移和低 API；同窗不二次预约。真实 owner 与图形管理器 40 轮在首次 STARTED 后铺满、不经菜单/再次 resume，不退役；真超限、双窗、关联沉浸及释放仍通过 |
| `check_home_bar_compose_mount.py --sdk $D/classes --production-inputs $D/ui/inputs.json --deps-lock $D/ui/dependencies.json --work $D/mount` | 退出 0；实际 Compose 父组合、引擎、延迟清理和窗口隔离，平台 View 为替身 |
| `check_project.py`、`check_home_bar_draw.py`、`check_config_connection.py` | 均退出 0；项目守卫、绘制隔离、原配置授权和回退 |

中间 `fixed.log` 中的低 API 测试失败也予以保留：共享 View 替身默认是 300×80，并非「尚未布局」。用明确的 0×0 和已测量两种 decor 布局分别验证，没有放宽超限断言。

实机待验：保留原设置，安装新版后分别强停再开、正常重启，均直接停在微信首页，不进 Nice 菜单，确认悬浮底栏自行显示、四页可点且不会又退回原生。未运行 Gradle、构建 APK、操作微信或追踪 CI；未测首帧时延及长期性能。