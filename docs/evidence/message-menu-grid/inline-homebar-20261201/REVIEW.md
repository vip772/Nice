# 消息菜单页内下拉与首页底栏窗口恢复续修

## 范围与结论

本轮保持 Nice 1.0.135（144）、`dev` 分支和消息菜单扩展既有业务范围。用户已确认此前消息菜单移植验收成功；本轮把开启后的「横向图标数量」和「竖向最多排数」改为当前功能页内直接下拉，即时保存，下一次菜单打开时使用。

同时排查新附件 `Nice-logs (1).txt`：文件仅有一行 `feature.lifecycle.floating_home_bar: RejectedExecutionException`，没有堆栈、异常消息、构建标识或设备原因。因此不能把某一条线程池、图形预算、图片解码或窗口变化路径说成该设备事件的唯一根因。源码审查发现一条可复现的生命周期缺口：底栏首次按分屏尺寸完成图形准入后，合法窗口扩大可能超过首次 `sourcePixels`；旧实现把它作为普通 `RejectedExecutionException` 退役窗口并记录错误，清理完成后也不会在同一次宿主生命周期重新按当前窗口准入，可能留下原生底栏直到下一次生命周期恢复。本轮按该已证实源码路径修复，并保留附件原因未唯一确定的边界。

## 代码变化

### 消息菜单设置

[MessageMenuGridPage](../../../../app/src/main/java/com/nice/mm/ui/MessageMenuGridPage.kt) 在功能开启时直接显示两个现有 `PaymentChoiceRow`：

- 横向图标数量：5个、6个、7个、8个，映射为 `5..8`；
- 竖向最多排数：3排、4排、5排，映射为 `3..5`。

选择沿 `SettingsModel.update` 即时写入，`model.busy` 时禁用；功能页不再从这两行导航到参数页。旧 `columns`／`rows` 路由仍保留兼容，旧路由选择后回到功能页。没有新增滚动容器、Hook、配置字段、备份字段或预算。

### 底栏窗口恢复

1. [HomeBarUi](../../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarUi.java) 增加专用 `SourceViewportChanged` 类型，继承 `RejectedExecutionException` 以保留既有异常接口边界。
2. [RenderResources](../../../../app/src/main/java/com/nice/mm/host/homebar/RenderResources.kt) 在源尺寸超过首次准入面积时只发出一次 typed 信号；不会提前释放旧预约，也不会在采样／录制前扩大预约。
3. [HomeBarOwner](../../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt) 仅为 typed 信号标记当前窗口需要重建。普通图形预算拒绝、渲染异常和清理异常继续走原有错误／原生回退路径，不复制重建标记。
4. 清理前保存局部 `Activity`，只有 `close()` 真正成功后才把它加入本次有界恢复列表。先结束 `cleanupRunning`，再隔离执行恢复；某个 peer 清理抛错不会跳过另一个已经完成清理的窗口。
5. 窗口记录最近宿主是否仍处于 STARTED／RESUMED。清理等待期间收到 STOPPED、Activity 销毁／结束或功能关闭时，只释放旧窗口，不在后台重建；后续真实 STARTED／RESUMED 由现有恢复入口接管。旧对象、标记和图形计费在异步／失败清理完成前继续保留。
6. 新一轮真实图形准入仍受原有 34 条／136 MiB 分区约束。若重新准入真实超限，仍报告 `RejectedExecutionException` 并恢复原生底栏，不自动循环重试，也不扩预算。

## 资源和共存

本轮没有调整 FeatureBudget、全局缓存上限、底栏图形上限、任务槽、Hook 数、共享白名单或配置备份格式。底栏仍为 34 条图形预约／136 MiB；全局缓存申报仍为 `553615360/553648128 B`，余 32768 B。图形和缓存数字是准入声明，不是进程 RAM 实测。

source-resize 回归覆盖了双窗口 peer 隔离、旧预约保留、实际 renderer close、延迟／一次清理失败、重复完成信号、真实预算拒绝不循环、STOPPED／destroyed／finishing／disabled 和后续 STARTED 恢复。共享目标、联系人／偏好共存、完整沉浸安装器双向启停继续通过。本轮没有扩大窗口上限或吞掉真实容量错误。

## 本地验证

所有命令均未运行 Gradle、未构建 APK，Android／3180／Compose 行为使用脚本明确声明的替身边界。

| 检查 | 结果 | 证据 |
| --- | ---: | --- |
| `python3 scripts/check_message_menu_grid.py --suite static` | 0 | 当前页下拉、选项范围、映射、busy 禁用、无主页面导航及旧路由兼容守卫 |
| `python3 scripts/check_message_menu_grid.py --suite core` | 0 | 342 assertions；配置、备份、Registry、预算、清理和 UI catalog |
| `python3 scripts/check_project.py` | 0 | [project-final-02.log](project-final-02.log)；全 core／架构边界／项目守卫及消息菜单 sharing/static |
| `python3 scripts/check_home_bar_ui.py --report-dir sdk-final-02 --classes-dir /tmp/nice-menu-inline-homebar-sdk-20261201-02` | 0 | [sdk-final-02/result.json](sdk-final-02/result.json)：866 inputs，Kotlin/javac 0，80 dependencies，55 AAR，无重复类，`content_target_verified=true` |
| `python3 scripts/check_home_bar_runtime.py --suite owner` | 0 | [runtime-owner-final-01/verification.log](runtime-owner-final-01/verification.log)：真实生产 owner、RenderResources、中央预算、AppResource 和 source-resize |
| `python3 scripts/check_home_bar_runtime.py --suite all` | 0 | [runtime-all-final-01/verification.log](runtime-all-final-01/verification.log)：另含 SharedHomeBarTargets、联系人／偏好共存及完整沉浸安装器 |
| 旧生产负对照（`735c56b`） | 1（预期） | [old-runtime-control.log](old-runtime-control.log)：编译、图形账本及中央预算检查先通过，随后在合法窗口放大应发出专用信号的断言失败；未继续执行 owner 恢复断言 |
| 已验证输入与工作树核对 | 0 | [precommit-input-verification.log](precommit-input-verification.log)：SDK 866 项、owner 140 项、完整运行时 142 项均一致；源码与夹具无未暂存差异 |
| `git diff --check` | 0 | 最终提交前差异格式检查 |

旧生产负对照只替换本轮测试驱动及 `HomeBarUi` 专用信号声明以便编译，保留旧 `RenderResources` 和 `HomeBarOwner`。它证明新测试能检出旧采样路径的行为缺口，不用于声称已还原附件设备事件。

早期 SDK 任务只完成依赖解析，保留不完整的 [sdk-final-01.log](sdk-final-01.log)，不作为通过证据；早期项目任务未留存可用结果。最终证据使用本记录列出的 `final-02`／`final-01` 目录。运行时生成的临时 class 和平台替身已清理，仅保留验证日志及输入清单。

## 实机边界

本地验证不能证明 API102／ART／R8 上真实 Xposed 注入、微信 3180 的真实 Popup／Compose 绘制、窗口尺寸变化时的真实像素与触摸、异常日志在该设备上的唯一来源，或至少 60 分钟 CPU、GC、内存和帧耗时趋势。新页面下拉的窄屏／大字体显示、底栏横竖屏／分屏切换、真实菜单滚动／点击和底栏与相关功能同开仍需用户实机验收。

## 交付状态

本记录与本轮源码、检查器和夹具按用户既有授权统一中文提交并推送 `origin/dev`。提交前输入核验见上表；最终提交 SHA、远端同 SHA、提交树输入与工作区状态以本轮最终交付回执为准，避免本记录自引用尚未生成的提交。版本号保持 1.0.135（144），`/root/workspace/pl` 保持只读。
