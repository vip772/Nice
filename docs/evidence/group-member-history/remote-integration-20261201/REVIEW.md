# 历史发言记录：远端整合与提交交付

## 现场、备份与授权

- 本次用户最新授权：**拉取远端更新、适配后全部提交推送**，覆盖前阶段仅保留本地的约束。不清理其他工作区。
- Nice 工作区 `/root/Nice`，分支 `dev`；整合前 HEAD 为 `47136b49ca267d47e65fca206115dd1c06b3011c`，原暂存区为空。
- 已将全部 35 个本地修改／新增文件、二进制 diff、状态和 manifest 备份至 `/storage/emulated/0/1-Nice备份/group-history-remote-integration-20261201-060617/`，并逐文件比对压缩包内容。
- 本次联网 fetch 确认远端新增三个提交：`b5b502f` 消息菜单扩展、`735c56b` 验收边界与证据、`f447b4f` 菜单页内下拉和底栏窗口扩大恢复。整合远端基准为 `f447b4f499ec1db83b8cfe67d83593d37e6e89c2`。
- 采用完整 stash（含未跟踪文件）→ `merge --ff-only origin/dev` → 按已保存 stash SHA apply。保护 stash 保留；外部备份和 [backup-manifest.json](backup-manifest.json)、[integration-git.log](integration-git.log) 记录过程。
- 版本保持 1.0.135（144）。未运行 Gradle、未构建 APK、未操作微信、未轮询 CI；pl 来源仓库继续只读。

## 冲突与保留

本地／远端交集为 AGENTS、README、FeatureScreens、NiceApp、FeatureDefinitions、UiFoundationChecks、RuntimeFeatures、check_project 共八处。五处文本冲突均合并双方意图：

- 保留远端消息菜单默认关闭配置、聊天分类／路由和真实安装器，同时保留群聊历史发言入口及其独立安装器。
- 功能目录为 45 项，保留消息菜单和历史发言两项搜索断言；项目检查同时运行两项 core 专项，不删除已有检查。
- README／AGENTS 增加本次授权和整合状态，前阶段本地交付记录明确为历史。

[保留核对](preservation.log) 对本地 35 文件逐项检查存在性，并对交集以外文件进行备份字节比较；同时对远端交集以外的文件逐项与远端内容比较。消息菜单、SharedForwardTargets、底栏 HomeBarOwner／HomeBarUi 和 RenderResources 的生产代码保持远端原样。另有全局容量及精确边界测试的必要适配，见下节。

## 缓存容量适配及依据

| 项目 | 远端 f447b4f | 历史发言增量 | 合并后 |
| --- | ---: | ---: | ---: |
| 独占修改目标 | 441 | 2 | 443 |
| 通用句柄 | 1151 | 5 | 1156 |
| 转交句柄 | 453 | 1 | 454 |
| 任务槽 | 76 | 0 | 76 |
| 缓存条数 | 21870 | 1 | 21871 |
| 缓存权重 B | 553615360 | 65536 | 553680896 |
| after 订阅 | 233 | 2 | 235 |
| observe／scoped／能力租约 | 32／4／53 | 0／0／0 | 32／4／53 |

旧上限 553648128 B（528 MiB）在远端只余 32 KiB，合并本地 64 KiB 状态后超出 32 KiB。使用当前合并生产声明及真实菜单 core 检查，确实触发 `Declared runtime envelope exceeded`，证据为 [old-cache-ceiling-control.log](old-cache-ceiling-control.log)，不是凭测试假设扩容。

核查实际持有：消息菜单保留 4 个 64 KiB frame，包含布局快照、绑定对象和失败恢复债；历史发言保留单一 64 KiB 状态 owner，包含最多 32 组弱 UI 归属、解析元数据和异步清理债。两者没有可合并的业务所有权，失败未清时都须独立计费；不削减任一功能能力、槽数或权重来凑额度。

因此仅将 `FeatureResourcePlan.MAX_CACHE_BYTES` 增加 `GroupMemberHistorySettings.STATE_BYTES`，从 **553648128 → 553713664 B（528 MiB + 64 KiB）**。合并后仍保留原远端 32 KiB 余量，其他全局上限、物理共享规则及既有功能申报不变。此数为准入声明，不是微信 RAM 或性能测量。

相关 core 精确上限断言同步到新的明确值，保留真到限／超一字节拒绝测试；基础检查补充正好到全局限额的接受断言。通知资源专项目录内旧 511 MiB 快照断言也更新为当前经过审查的上限，未改生产通知逻辑或削弱资源拒绝检查。

## 合并后验证

以下全部在 JDK17 环境、当前合并工作树运行，退出码均为 **0**。保存的 `.exit` 文件是各命令实际返回值，不以外层终端命令的返回值代替。

| 命令 | 证据 | 范围 |
| --- | --- | --- |
| `python3 scripts/check_project.py` | [project-check.log](project-check.log)、[exit](project-check.exit) | 当前 core／目录／配置／预算／绑定和项目守卫；含消息菜单共享及静态接入 |
| `python3 scripts/check_group_member_history.py` | [history-runtime-check.log](history-runtime-check.log)、[exit](history-runtime-check.exit) | 当前真实 SDK/API102 编译、历史记录安装器、配置恢复、40 次启停、共享／迟到回调和失败清理 |
| `python3 scripts/check_home_bar_ui.py --classes-dir <fresh-sdk> --report-dir <evidence>/sdk-compile` | [sdk-compile.log](sdk-compile.log)、[result.json](sdk-compile/result.json)、[exit](sdk-compile.exit) | 872 个真实 app/runtime/core/script-engine 输入，Android SDK37／API102／Compose／Java 编译、55 个 AAR 要求及 HomeBarContent 调用目标检查 |
| `python3 scripts/check_message_menu_grid.py --report-dir <evidence>/message-menu` | [message-menu.log](message-menu.log)、[exit](message-menu.exit) | core、几何、真实共享管理器及 4 条实际菜单拦截器；运行时 1377 项断言，原菜单点击／热配置、容量和恢复债 |
| `python3 scripts/check_home_bar_runtime.py --sdk <fresh-sdk> --work <fresh-work>` | [homebar-runtime.log](homebar-runtime.log)、[homebar-verification.log](homebar-verification.log)、[exit](homebar-runtime.exit) | 使用本次 SDK，重编当前 owner／中央预算；resources、central、owner 全组，含窗口扩大恢复、沉浸共存及清理 |
| `python3 scripts/check_custom_notification_resources.py --work <fresh-work>` | [notification-resources.log](notification-resources.log)、[exit](notification-resources.exit) | 真实共享消费者 720 轮、所有权 236 项检查、通知及全目录资源预算边界 |

Android 类、Looper／Handler、微信方法体、native Hook entry、PopupWindow 和铃声等边界使用明确 JVM 替身。历史记录共享 peer 不是完整通知业务安装器；本地结果不证明全部业务 ART 同开、真实布局或长时间性能。

### 保留的失败及处理

1. [project-first-ceiling-assertion.log](project-first-ceiling-assertion.log)：容量适配后，旧测试仍将全局值固定为 528 MiB；更新精确预期而非放宽条件，当前项目检查通过。
2. [notification-first-fixture-barrier.log](notification-first-fixture-barrier.log)：额外资源专项暴露旧铃声替身在 Future 取消时把 InterruptedException 转成 AssertionError，使所测“仍在加载”屏障提前结束。生产铃声／TaskOwner 与远端一致；仅修改测试的 RingtoneManager 屏障，在显式释放前保留有界等待并恢复中断标记，以确定性核查真实退出前的清债语义。所有权断言保留，完整资源专项重跑通过；不据此宣称实机铃声缺陷已修复。

[validation-inputs.json](validation-inputs.json) 固定初始验证输入；之后仅通知资源检查脚本的替身屏障改变，并单独重跑完整相关专项。生产输入未再变。[final-validation-inputs.json](final-validation-inputs.json) 与 [validation-input-review.json](validation-input-review.json) 记录 1555 项源码／测试输入及检查返回码；提交前逐项复核，不重复无变化的耗时编译。

## 交付与验收边界

整合代码、资源适配和六组本地验证完成。提交前再核对新文档引用、差异格式、当前输入和远端基准；按最新授权将本记录所在源码／测试／证据统一中文提交并推送 `origin/dev`。阶段④只有实际提交成功、远端 dev 同 SHA 且工作区干净后才计完成；最终 Git 回执保存在上述固定备份目录，并在会话回复中报告提交 SHA。

以下仍待验收，不转记为通过：Android/R8 构建、微信 3180 内真实 Hook／ART、群成员资料触发与原生历史 Activity、Nice／微信实际布局和点击、相关功能独立启停，以及至少 60 分钟同条件关闭／单开／多开下的内存、线程、GC、CPU 和帧耗时。没有量化内存收益或零掉帧结论。
