# Nice 1.0.126（135）首页底栏闪退修复交付

## 本轮结果

- ①实机日志／版本与功能归因、②生产路径修正及回归补齐、③当前工作树最终允许验证已完成；④按用户既有授权统一中文提交推送 `dev`，以真实 Git 回执为完成条件，不以预写文档代替推送。
- 8/8 组最终本地检查退出 0；1,366 项生产／检查输入前后哈希一致；SDK37／API102／Compose 790 项生产输入通过。
- 原始 Compose 引擎与外层 host／Canvas／关闭合同、20 轮双窗口绘制失败隔离、80 轮关联启停及容量／失败保留检查通过。Android 方法体及宿主 UI 有明确替身，不是 ART／像素验收。
- 修正采样阶段、迟到图层闭包、原生外层 dispatchDraw 隔离、故障窗口延后清理与原生底栏恢复。其他功能实现、Hook 和配置不改。
- 资源申报与全局额度不变：底栏 18 修改／23 通用／3 转交／2 能力租约／0 任务／34 条／136 MiB；全局权重上限仍 366 MiB，不是设备 RAM 测量。

## 文件范围

- `app/build.gradle.kts`
- `app/src/main/java/com/nice/mm/host/homebar/ComposeHomeBar.kt`
- `app/src/main/java/com/nice/mm/host/homebar/HomeBarDrawGuard.kt`
- `app/src/main/java/com/nice/mm/host/homebar/HomeBarHostView.kt`
- `app/src/main/java/com/nice/mm/host/homebar/ViewBackdrop.kt`
- `runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt`
- `runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarUi.java`
- `scripts/check_home_bar_compose_mount.py`
- `scripts/check_home_bar_draw.py`
- `scripts/check_project.py`
- `scripts/fixtures/home_bar/HomeBarDrawChecks.kt`
- `scripts/fixtures/home_bar/HomeBarRuntimeChecks.java`
- `scripts/fixtures/home_bar_compose_mount/NativeHostDrawChecks.kt`
- `scripts/fixtures/home_bar_compose_mount/RendererCleanupChecks.java`
- `scripts/fixtures/home_bar_compose_mount/platform.py`

以及 README、AGENTS、功能说明和本证据目录。未提交 APK、mapping、设备原日志、反编译产物或密钥。

## 依据与复核

- [审查](REVIEW.md)：两类崩溃的证据、源码机制、预算计算、独立性与尚无 ART 因果时序的边界。
- [命令和返回码](validation.json)、[PASS 摘录](validation-summary.log)、[预算求值](budget.json)、[旧源码负向对照](baseline-source.json)。完整原始本地输出另保留在固定备份目录。
- 最终生产／脚本／配置哈希见 `inputs-before.json` 和 `inputs-after.json`；实际提交树及远端哈希核对回执写入 `/storage/emulated/0/1-Nice备份/startup-crash-20261127-0856/git-delivery.json`，同目录保存最终 diff、验证原始日志与接续修改归档。文档不预填尚未产生的提交哈希。

## 待验收／未闭环

- 新版微信真实冷启动、底栏开启后重启、四页切换和实时玻璃显示、前后台与关闭恢复，均待用户实机验收；本轮不宣称设备已经不闪退。
- Android／R8、ART 与同条件至少 60 分钟内存、GC、帧耗时待验收；未运行 Gradle／本地 APK，不操作微信，不追踪 CI。
- 通讯录／发现滚动闪烁仍未定位／未闭环；LSP 配置连接异常不作为本次 owner 绘制异常的已证根因。
- 测试前保留底栏关闭的可启动状态；开启后可能再闪退。若复现，先关闭该功能并保留新版本日志，不清空微信聊天数据。
