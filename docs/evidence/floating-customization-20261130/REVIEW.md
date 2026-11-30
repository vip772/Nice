# 悬浮统计避让、首页底栏自定义及错误日志审查

本轮基线：`dev@f9f4b53757dd3a02d24bf7bf0970363db39edadc`。沿用 Nice 1.0.135（144），不更新版本。远端同步已在本轮此前完成，保留同步后全部既有代码。本会话已授权在审查和允许的本地验证后统一中文提交、推送 `dev`。

## 固定清单与范围

1. 源码：统计行与标题卡面相隔 2dp；四个固定原生分页分别允许 PNG 和文本自定义；历史运行日志只追加错误／异常。
2. 审查：设置与附件备份、生效通知、任务实际退出、图片所有权、容量拒绝和独立清理；保持原分页、角标、导航及相关功能共存。
3. 本地验证：当前源码的 SDK37／API102／Compose 编译、项目守卫及相关生产行为回归，保留失败与最终输入核对。
4. Git 交付：统一中文提交、正常推送 `dev`，核对远端 SHA、提交树输入和干净工作区。

源码、审查与允许的本地验证已完成（1～3）；第 4 项以提交后远端同 SHA、提交树输入一致和干净工作区的现场结果闭环。全部新行为仍未取得设备验收。

## 完整生效链

- 支持微信 8.0.78（3180）主进程，沿用真实宿主 ClassLoader、原生 libxposed API102 及既有安装条件；不增加宿主 Hook 或扩大共享白名单。
- 底栏设置由 [FloatingHomeBarSettings](../../../core/src/main/java/com/nice/mm/core/feature/FloatingHomeBarSettings.java) 统一声明。原 9 项加四槽 PNG 引用与四槽标签，共 17 项 INCLUDE，旧配置补默认图标／文本。PNG 只允许内容寻址引用；标签不是附件来源。
- [设置页面](../../../app/src/main/java/com/nice/mm/ui/FloatingHomeBarPage.kt) 沿用 Nice 主题和既有页面滚动，四槽仅增加选择、更换、文本编辑及恢复默认的实际控件。文件选择限定 `image/png`，实际文件仍在后台校验。没有新增说明段落。
- 配置写入经 [SettingsModel](../../../app/src/main/java/com/nice/mm/SettingsModel.kt) 与 [ConfigStore](../../../runtime/src/main/java/com/nice/mm/runtime/config/ConfigStore.java)，沿用配置通知 → HostRuntime.refresh → FeatureRegistry.apply／HomeBarOwner.configure → HomeBarUi → app Compose 渲染。原生分页集合和顺序保持 0～3。
- [HomeBarIconMedia](../../../runtime/src/main/java/com/nice/mm/runtime/config/HomeBarIconMedia.java) 在工作线程导入、校验 PNG、按比例缩放至最大 256px、保留透明度并限制归一化文件 1MiB。ZIP 和旧二进制配置恢复均核查真实附件，失败保留原配置。
- 统计使用既有弱几何桥；新增行的边界与标题卡面本身的背景、阴影轮廓及裁剪共同审查，不能仅用 topMargin 数值认定没有重叠。
- 日志的 loaded／state 继续更新当前健康快照，不读取日志开关、不追加历史。只有 error 在日志开关开启时追加脱敏错误，原有 64 条／64KiB 和错误速率限制保持；不记录任意异常消息。

## 预算与持有范围

申报是准入上限，磁盘／归档限额是流式文件容量，两者均不是进程 RAM 实测。

| 类别 | 原值 | 本轮目标值 | 依据 |
| --- | ---: | ---: | --- |
| 底栏共享工作任务槽 | 0 | 1 | 两窗使用同一受管理串行解码入口，每窗仅保留最新候选；不增加线程池或轮询 |
| 全部功能任务声明总数 | 74 | 75 | 底栏精确增加一个任务槽，框架 2048 总上限保持 |
| 底栏图形预约 | 34 条／136MiB | 保持 | 自定义槽跳过原生快照；解码到主线程消费全功能仅一组候选，正常条数保守推导不超过 30，仍由分配前中央预约硬拒绝 |
| 全部缓存声明／上限 | 553,222,144 B／553,648,128 B | 保持 | 当前 FeatureResourcePlan 与功能声明生成分区，约 527.59375／528MiB |
| 附件条数 | 206 | 210 | 原 64 通用、14 气泡和 128 头像槽保留，增加四个固定底栏 PNG 槽 |
| 附件归档总字节 | 1344MiB | 1348MiB | 四个新槽分别最多 1MiB，仅增加流式磁盘／备份边界 |
| 修改 Hook、成功观察、通用／所有权句柄和能力租约 | 沿用既有声明 | 保持 | 不增加宿主订阅，共用既有 owner 清理入口 |

任务取消继续计账到真实退出。可选退出通知在 TaskOwner 归还任务容量之后、锁外、恰好一次执行；未准入任务不通知，已关闭 FeatureContext 的清理通知仍能完成。PNG loader 要同时收到实际退出和主线程交付消费，才允许下一份候选组；Future 完成不视为退出，主回调未消费也不提前泵队列。切换引用时立即退役尚未应用的上一组，已应用组继续由组合 disposal 退役。回收或预约释放失败保留同一对象和计费，重试成功后才报告清理完成。

条数推导由独立只读审查完成，属于源码持有范围计数：配置 c 个自定义槽、u≤c 个不同引用时，双窗稳态不超过 `2 + 2 × (8 − 2c + u) ≤ 18 − 2c`。主线程串行执行重组／apply，不能把两窗各自的旧、新原生组都当作持续同时持有；旧 applied、各窗最新 pending、当前重组原生组与全功能单候选组的正常瞬态保守上界为 30。1×1 色样在 filled 位图创建前释放，未额外叠加一条。原有测试人为持有两窗原生旧／新组达到 34，用于检验硬边界，并不是正常时序实际峰值测量；先前 42 条估算已撤回。

PNG 单张有效解码不超过 256×256×4＝262,144 B，四张候选至多 1 MiB；同引用在组内共享一张。总字节仍由两窗实际视口／图层权重、原生图标实际宽高、存活 PNG 及失败保留资源逐项相加，在每次平台分配前向同一 136 MiB 分区预约。字节上限不承诺任意密度和双窗都能准入：已有较大视口或清理债可拒绝后续资源，测试覆盖未准入归还、原生恢复和存活窗口隔离；不以放大额度绕过。以上均非 RAM、图形驱动或 ART 峰值实测。

## 本地证据

初轮日志检查因脚本漏带编译依赖而退出 1，没有运行行为断言。补齐真实成员协议和日志专项明确拒绝附件路径的测试边界后，日志与宿主状态回归退出 0，未削弱日志断言。记录见 [初轮结果](preliminary-checks.json)、[日志检查](logging.json) 和 [宿主状态检查](host-status.json)。这些结果发生在最终源码冻结之前，最终验证另行登记。

最终成功命令与退出码如下；完整参数、起止时间和原始输出以各 JSON／同名日志为准。生产编译使用 Java 17 目标；真实 Compose JVM 行为检查使用本地已有 Java 21 运行时，以加载依赖中的 Java 21 字节码，不改变项目 Java 17 目标。

| 检查命令／入口 | 退出码 | 主要结果与回执 |
| --- | ---: | --- |
| 全 core `javac --release 17 -Xlint:all -Werror`；TaskOwnerChecks／FeatureContextChecks | 0 | [核心退出通知](core-exit.json)：运行中／未领取取消、100 轮交接、锁外恰好一次、回调异常及关闭后的清理通知 |
| `scripts/check_home_bar_ui.py`，真实 SDK37/API102/Compose 完整编译 | 0 | [编译结果](compile-result.json)、[完整回执](sdk-compose-final2.json)：853 项输入、Kotlin／javac 均 0、55 个 AAR 要求、重复类 0，renderer 字节码不调用 ComposeView.Content |
| `scripts/check_project.py` | 0 | [整体守卫](project-final.json)：实际安装器绑定、全 core、预算／边界及既有相关检查；本轮后续仅调整专项夹具和文档，生产 853 项再次核对不变 |
| `scripts/check_payment_restore_runtime.py` | 0 | [恢复交接回执](restore-handoff.json)：原四组及全部 17 项底栏字段、四图四标签、旧默认、附件集合／摘要和无效恢复保留；真实编解码仍用明确替身 |
| `scripts/check_home_bar_runtime.py --suite all` | 0 | [底栏完整回归](homebar-final.json)：真实中央预算／owner／loader，单任务与交付背压、双窗最新请求、真实退出、失败回收同对象计费重试及沉浸双向独立关闭 |
| `scripts/check_home_bar_compose_mount.py`，Java 21 JVM | 0 | [真实 Compose 检查](compose-mount-final2.json)：Recomposer／真实 Composition，停止期间连续 PNG 替换与空组释放、双会话、关闭等待及原生绘制隔离 |
| `scripts/check_group_statistics_runtime.py` | 0 | [统计回执](statistics-final5.json)、[行为原始输出](statistics-runtime.log)：20,692 断言、240 轮共存；普通／窗口父级、一体／分体、位移、20 次布局重入、双向启停／关闭及 overlay 失败清理 |
| `scripts/check_floating_header.py` | 0 | [标题回归](header-final.json)：实际 3180 原生资源合同、两种标题、60 次节点替换、未读角标、沉浸交接和绘制／预绘制边界 |
| `scripts/check_logging.py` | 0 | [错误历史](logging-final.json)：loaded／state 不读开关、不追加历史；错误有界脱敏与损坏配置／历史处理 |
| `scripts/check_host_runtime_status.py` | 0 | [当前状态](host-status-final.json)：真实控制／注册器的失败、恢复、旧事件隔离、重置和关闭；状态持久化独立于历史 |
| `scripts/check_home_bar_draw.py` | 0 | [绘制隔离](draw-final.json)：20 会话、重入／退役、一次故障和对端隔离 |
| `scripts/check_home_bar_drag.py` | 0 | [拖动／配色](drag-final.json)：10,000 次目标合并、反向／取消／重启，32 个配色组合；手动帧，不是设备帧性能 |

失败记录保留，不改写为通过：首轮完整编译发现解码失败提前释放后中止（仅 [中断日志](sdk-compose-final.log)）；修复后的最终编译为上述 853 项成功。旧 SDK 路径先未满足前置，再因共享类依赖缺失而编译失败，见 [旧依赖失败](statistics-final.json)。换新 SDK 后统计夹具先缺 RelativeLayout 常量（[记录](statistics-final2.json)），随后分体路径等待失败（[记录三](statistics-final3.json)、[记录四](statistics-final4.json)）；定点诊断确认生产读取结果已正确，但夹具缺少 `Color.alpha` 和 `RectF` 几何方法，补齐平台语义后原生产实现与全部断言通过。Compose 首轮以 Java 17 JVM 加载 Java 21 依赖失败（[记录](compose-mount-final.json)），换已有 Java 21 运行时后通过。恢复早期跨全 schema 比较失败涉及无关派生字段 `auto_redpacket.present`，未确认生产缺陷；最终比较覆盖全部 17 项底栏字段，未改生产恢复语义或削弱附件拒绝断言。

最终 [1,551 项输入清单](inputs-final.json) 覆盖生产、检查器／夹具和构建配置，捕获后工作区校验通过；[853 项编译输入](compile-inputs.json) 全部仍与最终源码一致，依赖与要求分别归档为 [依赖锁](compile-dependencies.json) 和 [Android 要求](compile-android-requirements.json)。专项自己的前后输入核对均通过，最终差异格式检查通过。Git 提交后继续用同一输入清单核对 HEAD blob，不把文档补录当作重跑生产编译。

## Git 交付核验

提交前分支为 `dev`，基线仍为上述 f9f4b537；没有额外版本号、依赖、Hook、签名材料或用户数据修改。本记录与全部本轮修改统一中文提交，正常推送 `origin/dev`；实际提交 SHA、远端同 SHA、HEAD 输入及工作区状态以提交后的现场工具回执和会话最终回复为准。

## 交付边界

本轮不运行 Gradle、不构建本地 APK、不操作手机或微信、不追踪 CI。SDK／JVM 的 Android、3180 和 API102 入口替身边界须分别标注。

Android／R8、ART 原生执行、实际 2dp／阴影／PNG／文字显示、横竖屏和大字体、原导航及相关功能同开、至少 60 分钟同条件帧耗时、CPU、GC、线程／队列和长期内存趋势均待用户实机验收。现有历史成功不转记为本轮新行为的设备证据。
