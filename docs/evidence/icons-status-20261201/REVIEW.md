# 功能状态过滤与底栏图标设置审查

基线为 `dev@7f25dc35230ae6791cd1585bcfdf3f7ad01b7bb9`，起始工作区和暂存区干净。沿用 Nice **1.0.135（144）**。用户已明确确认上一轮实机验收成功，并要求本轮完成后直接统一中文提交推送；本轮新布局和开关行为仍需新版实机验收。

## 范围与生效链

1. 运行日志的“功能运行状态”仅显示配置已关闭，或微信最近反馈 `DISABLED`／`FAILED`／`UNSUPPORTED` 的功能。配置开启且反馈正常、过渡、缺失或未知时不占行；过滤结果为空时不创建该卡片。
2. 首页悬浮底栏增加“自定义图标”独立外观开关和子页，将四槽 PNG、标签及恢复默认集中在子页。卡片采用 Nice Material 组件和 FlowRow；横向／纵向内边距从原 16dp 收紧至 8dp／4dp，卡片间距 8dp，按钮可按可用宽度换行。没有新增说明段落，实际微信底栏 PNG 显示尺寸不变。
3. 关闭自定义图标使用默认图标和标签，保留保存的四槽内容，关闭时仍可编辑。全部配置由原统一接口保存，附件继续参与备份。
4. 完成当前源码的必要本地编译和回归，统一中文提交并正常推送 `dev`，核对远端 SHA 和干净工作区。

[FeatureStatusDisplay](../../../app/src/main/java/com/nice/mm/ui/FeatureStatusDisplay.java) 只负责展示过滤；[LogPage](../../../app/src/main/java/com/nice/mm/ui/LogPage.kt) 使用过滤后的非空列表。运行时上报、完整诊断快照、历史错误记录及日志开关实现未改。配置关闭和微信异常可同时显示，仍明确最近反馈的来源。

[配置定义](../../../core/src/main/java/com/nice/mm/core/feature/FloatingHomeBarSettings.java) 增加默认关闭的 `custom_icons`，总计 18 项 INCLUDE；[ConfigCodec](../../../core/src/main/java/com/nice/mm/core/config/ConfigCodec.java) 在完整 schema 校验后，仅对注册新键且原始数据缺键的配置迁移。任一原有 PNG 或标签非默认时补 true，全默认保持 false；显式 false 始终保留。旧 schema 不注册新键时不进行该迁移。本地和备份格式共用同一规则，格式版本与容量不变。

[入口和子页](../../../app/src/main/java/com/nice/mm/ui/FloatingHomeBarPage.kt) 复用现有 52dp 开关入口，路由为 `floating-extension/home-bar/custom-icons`；[分发](../../../app/src/main/java/com/nice/mm/ui/FloatingExtensionPage.kt) 沿现有 Page 和 Nice 主题显示内容，通用返回逻辑依次回到底栏页、悬浮扩展和美化分类。PNG 文档选择、标签确认／取消、导入及恢复默认沿原 SettingsModel 入口，不增加其他选项选择组件。

完整路径为 SettingsModel → ConfigStore／配置通知 → HostRuntime.refresh → FeatureRegistry.apply／HomeBarOwner.configure → 各存活窗口 applyConfiguration → HomeBarUi／Compose 渲染。微信版本仍为 8.0.78（3180）主进程，使用原宿主 ClassLoader 和原生 API102；安装条件、定位及原生签名不变。`custom_icons` 只是现有功能的外观配置，功能激活仍只由 `ENABLED` 控制，不增加 Feature ID、已开启功能数量或安装订阅。

[HomeBarOwner](../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt) 在开关关闭时向 UI 传空标签／引用列表。现有 HomeBarUi 回退原生页默认标签，Compose 配置刷新退役旧自定义组；引用变更向原 loader 提交空请求，提升代际并取消旧任务。迟到 PNG 不能恢复已关闭的外观。已应用图片仍通过原组合 disposal 释放，未应用组及在途结果沿原所有权边界回收；失败保留计费。

## 资源与独立共存

本轮没有新增 Hook、共享适配器、线程、任务槽或图形资源类别；外观开关沿已有配置事件原地刷新，不重装底栏。主线程不增加文件读取、解码、轮询或等待。

| 类别 | 原值及本轮值 | 增量与依据 |
| --- | --- | --- |
| 底栏图形预约 | 34 条／136 MiB | 0；引用被关闭后仅减少实际自定义持有，仍按实际分配预约 |
| 全局缓存声明／准入上限 | 553,222,144 B／553,648,128 B（528 MiB） | 0；分区及拒绝规则保持，非 RAM 实测 |
| 底栏／全部任务声明 | 1／75，框架上限 2048 | 0；双窗继续共用一个受管理解码槽 |
| 底栏直接修改／after／通用／转交／能力租约 | 8／10／23／3／2 | 0；不增加原生订阅或放宽共享规则 |
| 备份附件／归档容量 | 210 个／1348 MiB | 0；开关关闭仍按已保存引用完整收集四个 PNG |

项目检查核对的全局申报仍为：432 个修改目标、1,135 个通用句柄、451 个转交句柄、32 个 observe、233 个 after、4 个 scoped、53 个能力租约、75 个任务槽，以及 21,865 个缓存条目／553,222,144 B。相应框架上限、共享工作线程和各功能分区保持，本轮增量均为零。

双窗只保留最新请求；下一任务必须等待前一任务实际退出和主线程消费，取消 future 不提前归还运行中任务计费。图形回收或预约释放失败保留同一对象及计费。原生图标选择、固定四页身份、角标、导航及恢复责任保持。

关联范围仍为底栏与四页沉浸的磨砂／首页观察、置顶分组滚动，以及莫奈的既有外观着色。共享合同、所有者上限和其他功能代码未改；保留上一轮已验证实现。本轮底栏完整回归继续覆盖真实 owner、中央预算、双窗失败隔离、清理重试、磨砂交接和完整沉浸安装器双向启停／独立关闭，不能由本地替身推定设备像素或长期性能结果。

## 本地验证

| 入口 | 返回码 | 证据与边界 |
| --- | --- | --- |
| 全 core Java 17 严格编译及 FloatingHomeBarSettingChecks | 0 | 配置代理执行一次；152 份 core 生产／测试 Java，18 项 INCLUDE、旧 17 项本地／备份迁移、显式 false 保留与独立激活。完整项目检查另行覆盖 |
| `scripts/check_logging.py` | 0 | [原始输出](logging.log)：22 组配置／宿主展示组合、完整状态在日志开关两种状态保留及非空卡片接线；未为补证据重跑。该检查早于其他配置子任务交接，之后日志相关源码未改 |
| `scripts/check_home_bar_ui.py` | 0 | [回执](sdk.json)、[编译结果](sdk/result.json)、[日志](sdk.log)；854 项生产输入不漂移，真实 SDK37／API102／Compose 编译器，Java 17 目标，55 个 AAR、无重复类，字节码目标检查通过 |
| `scripts/check_project.py` 首次 | 1 | [失败回执](project.json)、[原始日志](project.log)；旧静态检查器硬编码 `private fun FloatingFeatureRow`，组件为跨页复用改为 internal 后定位失败，尚未执行后续检查 |
| `scripts/check_project.py` 修正后 | 0 | [最终回执](project-final.json)、[日志](project-final.log)；定位改为与可见性无关的函数声明，保留原行高、内边距、开关和导航全部断言；完整 core、框架／配置／预算及项目守卫全部通过 |
| `scripts/check_payment_restore_runtime.py` | 0 | [回执](restore.json)、[日志](restore.log)；真实统一配置、媒体、归档，18 项及关闭保留四图四标签／附件；Android 文件／编解码为明确替身 |
| `scripts/check_home_bar_runtime.py --suite all` 首次 | 1 | [失败回执](runtime.json)、[日志](runtime.log)；新增开关与 loader 用例通过，随后冷启动用例因前一新增用例未清空 renderer 夹具历史列表而失败；不涉及生产资源泄漏 |
| `scripts/check_home_bar_runtime.py --suite all` 隔离修正后 | 0 | [最终回执](runtime-final.json)、[日志](runtime-final.log)；新增用例在资源归零断言后调用夹具 reset，保留冷启动的原空历史断言；全部 owner／loader／中央预算、双窗、完整沉浸双向安装及独立清理通过，Android／3180／renderer 显式替身 |

新增 owner 回归检查禁用时不读取 PNG、四槽保留、20 次实时开关循环、原生图标选择及四页身份不变、owner／renderer／物理 Hook 身份稳定、最终资源归零。新增 loader 回归在非合作解码期间提交空请求，验证取消仍计费至实际退出，随后只有最新空结果交付，迟到 PNG 不再出现。

只读交叉复核没有发现本轮范围内的实际缺陷；复核覆盖缺字段迁移／显式 false、路由与返回、关闭后的编辑／附件保留、运行时回退和状态过滤。该结论属于源码审查，不额外计作编译、行为或实机通过。

实现阶段有两次工具参数校验拒绝，均未写入文件，后续在现有会话权限内完成操作；它们不是编译或行为断言失败。项目首次定位失败和 runtime 首次夹具历史失败保留在上述原始日志中，最终修正后均退出 0，没有修改生产实现以迎合夹具。

最终核对 [854 项生产编译输入](sdk/inputs.json) 和 [138 项 runtime 输入](runtime-inputs.json) 无漂移；合并本轮修改的源码／检查文件后保留 [873 项交付输入](input-sha256.json)，[核验回执](input-verification.json) 确认版本仍为 1.0.135（144）及四项最终检查返回 0。编译后只修正检查器定位、夹具历史清理和文档，没有再次修改生产代码；不为这些变更重复运行生产编译或已通过的恢复／日志检查。

## 交付与验收边界

本轮不运行 Gradle、不构建 APK、不操作手机或微信、不追踪 CI。原生宿主 Hook／ART、Android／R8、新子页在窄屏和大字体下的真实显示触摸，以及至少 60 分钟同条件帧耗时、CPU、GC、线程／队列和内存趋势仍待验收。用户对上一轮的成功确认保留，不转记为本轮新布局的验收。

本记录和本轮修改统一中文提交、正常推送 `origin/dev`。实际最终 SHA、远端同 SHA、提交输入和工作区状态由提交后的现场工具回执及会话最终回复核验；不预填 Git 成功。
