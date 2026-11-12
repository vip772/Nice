# Nice 1.0.34：基础脚本插件交付复核

本轮继续用户已授权的 Nice 插件系统接入，完成默认关闭的基础脚本功能、运行链、Nice 页面、开发文档及关联回归，统一中文提交推送。旧仓库 `/root/pl` 只读参考。版本为 `1.0.34`、versionCode `43`；本地未运行 Gradle、未构建 APK，提交后不追踪 CI。

## 1. 基线与进度

Nice 分支 `dev`，起始提交 `46bc3d11ee2b4ffdf9841ca98c8e242536cd97d2`，恢复时已有插件源码、测试、文档及检查脚本未提交修改，本轮完整保留。pl 参考提交 `678d1bf887926c077eceacdd17f0989f3bd402dc`，工作区保持干净。解释器来源、逐文件来源哈希、两个行为适配文件及33个仅行尾/末尾空白规范化文件见 [interpreter-origin.json](interpreter-origin.json)。保留来源自带 ASM 许可文本，没有额外为 Nice 添加开源许可证。

五项源码交付清单：①仓库现场和规范核验；②实现、依赖及生命周期审查；③生产消息安装专项与完整组合回归；④锁定输入的最终检查、开发文档与证据；⑤统一中文提交推送。前四项完成 **4/5**；第⑤项以包含本记录的中文提交、实际联网核实的远端 `dev` 同哈希、工作区干净及 `git diff --check` 通过为完成凭据，具备后源码交付 **5/5**。新版实机验收 **0/1（待验收）**，源码交付完成不代表整个插件系统的设备验收完成。

## 2. 完整生效链与范围

统一 FeatureDefinition/ScriptPluginSettings → ConfigSchema/ConfigStore → 宿主配置通知与刷新 → FeatureRegistry/RuntimeFeatures → ScriptPluginFeature → HostPluginRuntime → PluginBrokerService → 四个独立 isolated service 槽位 → BeanShell。Nice 页面沿现有宿主 ResultReceiver 会话命令22请求；先刷新配置，再在后台插件邮箱操作，收到有界状态快照后更新页面。总开关、启动加载、选择均默认关闭/空；设置备份包含三项配置，不包含脚本文件。

运行条件为微信 8.0.78（3180）主进程、宿主会话存活、脚本目录及格式有效、所选插件和进程容量可用。插件目录固定为 `/storage/emulated/0/Android/media/com.tencent.mm/Nice/脚本插件/`。没有选择且启动加载关闭时不扫描目录、不绑定 Broker、不创建解释器；显式刷新读取目录。文件缺失时已选条目仍显示，允许取消选择且不绑定解释器。全部脚本文件读取、扫描和事件 Binder 发送在后台执行；微信高频 Hook 只有运行门控、已解析字段读取和有限快照，不等待脚本结果。

已实现 `onLoad`、`onUnload`、`onHandleMsg`、`onHostResume`、`pluginId` 和有限 toast。消息仅含脱离宿主对象的字符串数据，不开放修改微信消息。只在两个固定 AddMsg 入口成功返回后派发，包装入口同步委派到直接入口时抑制重复。完整 API、目录示例及限制见 [SCRIPT_PLUGINS.md](../../SCRIPT_PLUGINS.md)。旧 pl 的任意 Hook、宿主反射/对象、消息发送、文件、网络和动态 Class/Dex/Jar/Aar/So API 不接入；不提供在线市场或 Agent，旧插件不能直接视为兼容。

解释器 Guard 收缩可调用 Java 能力；真实解释器回归覆盖进程、反射、文件、网络、线程和内部入口拒绝。Guard 未经形式化安全验证，不能把它当作完备安全沙箱；Android isolated UID/权限和进程退出是系统边界，仍须 Android 实测。

## 3. 资源归属、容量和失败

| 资源 | 真实上限与释放 |
| --- | --- |
| 声明额度 | 修改2、通用句柄8、转交句柄4、任务2、after2；通用缓存/observe/宿主租约/scoped为0；全部走 FeatureContext |
| 插件目录 | 全目录最多128项；每插件源码64 KiB、元数据8 KiB；UTF-8校验、路径/软链接约束；总源码524288字符 |
| 微信邮箱 | 最多32个待处理操作，单排空任务，共享任务池；拒绝明确返回忙或报告受限错误，不在Hook中同步跨进程 |
| 解释器 | 最多4个服务槽位，每插件独立进程、UID及1个串行工作线程、16个排队任务；超额拒绝/积压终止 |
| 超时 | 绑定/握手5秒，顶层及单回调2秒、卸载1秒；主循环watchdog请求终止当前脚本进程 |
| toast | 每条最多200字符，每回调最多4条，Broker按插件每秒最多1条；不向日志写正文或源码 |
| UI | 同时1个状态请求、5秒超时；退出停止自动刷新，断开清除快照；没有定时状态轮询 |

Broker验证微信 UID及会话 reply Binder；隔离服务绑定 Intent显式传入 Broker UID，输入用 Messenger填写的 `sendingUid` 核验，不能用隔离服务的应用包UID推断调用方。启动按 `WORKER → host linkToDeath → READY → LOAD` 握手，先登记死亡追踪再执行脚本。每次加载有独立token，迟到回执不改写新加载状态。

关闭先失效当前代际并停止事件，逐项清理本功能订阅。微信端等待 Broker `DRAINED` 和已追踪 worker Binder全部死亡后才完成 DeferredCleanup；Broker异常退出也不能释放仍存活脚本的占用。重载等待旧worker死亡和终态，绑定资源清理异常保留占用供显式/后续控制重试，不常驻轮询。死循环的 thread interrupt 不视为退出证明。JVM回归检查真实非合作BeanShell循环的进程终止，并分别检查生产watchdog请求kill；Android实际kill/死亡通知仍待验收。

## 4. Hook兼容与依赖审查

固定消息目标使用微信实际加载器解析的反射Executable，安装前校验版本3180、声明类、静态/实例及完整返回/参数签名：

- `static com.tencent.mm.modelbase.q0 com.tencent.mm.plugin.messenger.foundation.a2.b(com.tencent.mm.modelbase.p0, pc5.p35, tn3.e5)`。
- `void com.tencent.mm.plugin.messenger.foundation.a2.c(pc5.k4, java.lang.Object, int, pc5.p35, tn3.e5)`。
- `void android.app.Activity.onResume()` 为只读成功后观察，输出Activity类名。

消息目标直接关联 `auto_redpacket`、`auto_transfer`；页面恢复关联 `mention_extension`、`anti_recall`。共享消息适配器仅允许上述两个精确签名新增 `script_plugins`，脚本不能选择Hook目标。按注册顺序嵌套，保留红包/收款前置语义，插件复制快照、在宿主成功后通知；宿主至多执行一次、宿主异常原样传播、模块异常隔离。三所有者关闭改为按真实数组移除，最后订阅负责物理卸载，失败保留计费并重试。

`PaymentMessageCoexistenceChecks` 覆盖三方全部六种安装顺序、每顺序20轮、插件独立关闭、参数/结果、宿主至多一次及卸载失败重试。生产插件安装专项覆盖包装→直接入口单事件、群sender/content/无符号秒字段、宿主异常不发事件、超限拒绝、20轮启停和三处原生安装失败/重试。通用observe/after管理器继续共享Activity方法，按订阅计费。

自定义余额无同目标，但六功能完整生产安装器组合检查覆盖全图预算、两种开启/关闭顺序、其他功能物理句柄身份保持、80轮完整重开、11处余额安装失败及五个其他安装器失败的反向隔离。结果仍为既有66＋余额11＝77个物理目标，插件复用已有两个消息目标与Activity目标；插件单开为3个物理目标。物理目标选择见 [physical-targets.json](final/physical-targets.json)，并非未来任意功能组合的兼容证明。数据库/交易/账号状态未由插件持有或改写，插件状态、配置、token及隔离槽独立。

## 5. 中断失败点的已证实原因

原消息专项的宿主结果正确、宿主调用数为1、插件运行门控为true，但事件数为0。补充保留异常原因后确认两处平台替身与真实SDK的二进制签名不一致：

1. 替身Bundle没有继承BaseBundle，SDK编译出的 `data::putString` 链接失败，异常为 `LambdaConversionException: Invalid receiver type ... Bundle; not a subtype ... BaseBundle`。
2. 修正继承后，替身 `Message.obtain(Object,int)` 与SDK真实 `Message.obtain(Handler,int)` 不一致，出现 `NoSuchMethodError`。

两处均修正测试平台边界，生产消息行为未为迁就断言而改写或跳过。修复前日志分别为 [BaseBundle失败](message-before-basebundle.log)、[obtain签名失败](message-before-obtain-signature.log)，修复后完整检查退出0见 [修复后日志](message-after-fixture-repair.log)。这些是SDK编译后运行JVM替身的失败原因，不能转述为真实微信已出现/已解决同类设备故障。

## 6. 锁定输入的最终验证

最终七组检查使用Java/Kotlin/Compose编译器、真实SDK/API102、真实解释器和明确的平台/宿主替身，未运行Gradle或生成APK。结果及退出码以 [results.json](final/results.json) 和各组日志为准；574个非文档/非证据输入检查前后逐项哈希一致，见 [检查前](final/inputs-before.json) 与 [检查后](final/inputs-after.json)。提交前再次核对相同输入和新增/删除文件，证据本身不混入源码输入。

| 检查 | 命令 | 退出码 | 覆盖 |
| --- | --- | ---: | --- |
| 项目/配置 | `python3 scripts/check_project.py` | 0 | 核心所有权、配置备份、插件目录/容量/编码/路径、资源声明及静态守卫 |
| 真实脚本 | `python3 scripts/check_plugin_script.py` | 0 | 回调/局部状态/20轮重开、能力拒绝和非合作循环进程终止 |
| 服务生命周期 | `python3 scripts/check_plugin_services.py` | 0 | 生产Host/Broker/worker、UID/会话、四槽、握手/迟到回执、死亡清理、重载、缺失文件和watchdog；平台/IPC/UI替身 |
| API102联合 | `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 0 | 309个真实core/runtime/解释器Java及21个Kotlin联合编译；关联Hook/支付行为回归采用明确替身 |
| 设置页 | `python3 scripts/check_payment_page_sdk.py` | 0 | 真实SettingsModel、Compose页面及路由SDK定向编译 |
| 宿主状态 | `python3 scripts/check_host_runtime_status.py` | 0 | 真实HostRuntime/注册器/状态存储与六功能字段，平台/安装器替身 |
| 完整组合 | `python3 scripts/check_balance_coexistence.py` | 0 | 六功能77目标、80轮组合、失败回滚/额度/独立关闭与新增生产插件消息专项 |

SDK联合编译有弃用API提示，Compose保留既有参数名称警告；这些日志不构成Android Lint或R8结果。提交暂存检查发现来源自带空白问题后，仅规范33个解释器文件的行尾/末尾空行，逐文件验证除空白外内容完全相同；保留初次通过记录于 `before-whitespace/`，再对规范后的574个输入重跑全部七组。最终检查后仅整理文档及证据；任何代码/检查输入变化都须重验对应范围。

## 7. 交付与待验收

统一中文提交推送至dev，真实Git结果以提交、远端相同哈希和干净工作区为证据；推送后不轮询Actions、不等待/下载构建产物。当前基础插件源码与开发文档交付范围如上，没有实现旧插件全部能力。

Android manifest合并、Binder/UID/SELinux、真实isolated服务启动/死亡、R8、微信冷启动/消息/页面/备份恢复行为，及至少60分钟同条件帧耗时/掉帧、CPU、分配/GC、线程队列和微信/Nice内存趋势均待验收。缺少这些条件不能证明零掉帧、内存收益或全项目全部功能互不影响。历史Nice版本的用户验收不转记为1.0.34插件系统的验收结果。
