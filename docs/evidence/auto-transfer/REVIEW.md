# 自动收款最终复核

> 后续故障修复：用户报告1.0.27转账不触发，1.0.28修正消息时间字段并补齐完整入口回归。本轮状态见[消息时间修复](message-time-repair/REVIEW.md)；本页其余结果保留为历史证据。

> 历史验收更新（2026-11-11记录）：用户已明确确认第4、5项实机通过，历史五项清单5/5，见[历史验收确认](../../HISTORICAL_ACCEPTANCE.md)。本文3/5及相关待验收描述保留为当次交付或独立专项的证据边界，不代表历史五项的当前完成数；本次未回填逐项测试、量化性能或Android/R8结果。

基准为 `/root/Nice`、分支 `dev`、HEAD `8a77cd99260ece035ad4de25a9b806d7388586f3`。续接时工作区存在此前自动收款的21个已跟踪文件修改及新增源码／检查／证据，全部保留。联网 `git ls-remote --heads origin dev` 核对远端同一基准；读取根 AGENTS、统一功能清单、Hook兼容规范、进度及当前源码后继续第4项。`/root/pl`仅只读对照，未修改。

## 实际目标与协作

全部目标限定微信8.0.78（3180）主进程，使用当前宿主 Application 实际 ClassLoader，通过精确声明校验定位。反射元数据在工作线程安装时解析，缺失／不支持／歧义按安装失败回滚。DEX声明证据为 [host-signatures-3180.json](host-signatures-3180.json)，包含来源DEX散列；它只证明声明，不能证明原生执行。

| 声明类／完整方法 | 阶段与行为 | 原有所有者／接入与关闭 |
| --- | --- | --- |
| `com.tencent.mm.plugin.messenger.foundation.a2.b(com.tencent.mm.modelbase.p0, pc5.p35, tn3.e5): com.tencent.mm.modelbase.q0`，static | `FeatureContext.modify`中的前置只读捕获；不改参数、返回值或异常，然后proceed | 与红包`RedPacketMessageHook`共享，经专用`SharedPaymentMessages`；仅允许这两个所有者及两条精确目标，最后订阅关闭才卸载 |
| `com.tencent.mm.plugin.messenger.foundation.a2.c(pc5.k4, Object, int, pc5.p35, tn3.e5): void`，instance | 同上；不可将包装／直接入口当互不相关 | 同上；重复消息由各功能独立状态去重 |
| `com.tencent.mm.plugin.remittance.model.h1.onGYNetEnd(int, String, JSONObject): void`，instance | `FeatureContext.after`，仅宿主正常完成后观察；只消费本代pendingQueries中按对象身份匹配的请求 | `WeChatTransferApi`，原有消费者无同目标占用；由共享after管理器和FeatureContext持有订阅 |
| `com.tencent.mm.plugin.remittance.model.h1.I(JSONObject): com.tencent.mm.plugin.remittance.model.a1`，static | 成功后只读快照账户JSON；工作线程解析并校验账户身份，受容量限制 | `TransferReceiveAccountStore`，原有消费者无同目标占用；独立关闭不影响查询观察 |

`SharedPaymentMessages`按订阅安装顺序执行。两消费者只观察并继续调用宿主，不修改参数、结果或主动短路；宿主一次业务调用最多proceed一次。模块前置失败恢复原参数并继续，模块后置失败返回已完成结果，宿主异常原样传播。现有通用修改目标独占规则保留，未审查的其他所有者或签名不能进入此适配器。最后卸载失败保留目标和预算，由同一订阅显式重试，新订阅不能绕过未完成清理。

## 三条依赖链

- Hook／调用链：红包与收款共享上述两个消息入口，但按独立内容类型过滤，回调不消费或覆写对方事件。红包／防撤回继续经原SharedDatabaseWrites共享精确数据库写入；本轮不扩大数据库修改白名单。收款不直接更改消息数据库，自动回复使用原生发送适配器，可能进入艾特扩展的消息写入路径。
- 资源链：复用RuntimeServices、目录租约、任务池、主线程定时适配器、原生发送、附件和通知清理能力。新增收款独立归属句柄额度，通知tag改为按功能区分，回复容量按功能计费，持久媒体输入目录分开；关闭任一功能不清除另一方任务、通知或输入文件。图片解码／网络／磁盘和账户查询均不放在UI或消息高频回调中。
- 状态链：配置按各自FeatureDefinition选择，设置变化只重装相应代际；收款去重／查询／回复和红包状态独立。PaymentDirectory在工作线程核验账户与数据库对象身份，变化使旧代失效再请求重装；账户元数据按账号散列隔离，页面只收到有限的key/name，不传银行绑定标识。

关联回归选择红包（同消息目标、任务与回复／通知资源）、防撤回（红包数据库共享链及全局预算）、艾特扩展（原生回复的插入路径及共享目录／预算）。收款与红包使用生产业务安装器和真实管理器；完整安装预算中的防撤回／艾特只使用其已核实目标及继续proceed的回调替身。真实防撤回安装器及艾特行为另由现有RuntimeHookChecks回归覆盖，不能把该组合测试描述为四个完整业务根的端到端验收。

## 预算与生命周期

| 项目 | 上限／拒绝策略及本地结果 |
| --- | --- |
| 收款实际安装 | 单开4个物理Hook、8个通用句柄、22个归属资源句柄；归属额度全局128／每功能64，FeatureDefinition Session容量64。额度变化未用于放开冲突目标 |
| 关联同开 | 红包28个物理Hook＋收款2个独有响应目标＋艾特1个插入目标＝31；两条消息目标和防撤回数据库写入不重复安装。红包目标计费28，原每功能32目标额度保留 |
| 任务 | RuntimeServices共享2工作线程／32全局在途容量（含排队与执行）；每TaskOwner最多4在途，取消未退出任务不提前归还额度。消息观察合并drain，不为每条普通消息提交任务 |
| 收款入口 | pending最多64条，累计524288字符；单条262144字符，身份512字符；超过容量明确报告并拒绝 |
| 去重／查询 | 去重4096项、1MiB状态权重、键最多8192字符、1小时TTL；查询最多32个，响应262144字符，超时限制1至60秒。空闲无轮询 |
| 定时／回复 | 主线程任务全局256／每功能128，跨代保留执行中占用；回复链全局64／每功能32，文本权重全局4MiB／每功能2MiB，单链最多64步骤 |
| 通知／Toast／声音 | 通知全局32／每功能16，Toast全局32／每功能4，声音全局8／每功能4；清理失败保留预算，独立tag隔离关闭 |
| 账户元数据 | 8个账号身份，包含中断的AtomicFile bak/new在裁剪核对内；单文件262144字节，单账户列表128项，编码65536字符，遍历深度32／节点4096 |
| 持久媒体 | 每功能输入目录最多64文件／256MiB，单文件100MiB；为宿主异步消费保留，关闭不删；超过容量拒绝。统一备份附件最多64／合计256MiB |

所有收款资源通过FeatureContext或已有专用平台适配器登记。关闭先失效代际，再清理队列、Hook、pending query、去重表、回复及通知；延迟回调和工作任务执行前再次检查活动状态。安装失败逐项回滚；反复启停不重置尚未实际退出任务的共享预算。已经提交宿主队列的请求不承诺取消。

源码审查未新增业务私有线程池、无界队列、常驻轮询或聊天内容日志。设置页账户名称仅按需加载，10秒超时和页面退出／宿主断开使迟到结果失效。元数据文件在宿主工作线程原子读写；银行账户状态不纳入配置备份。

## 本地证据

历史[首轮](final-checks.json)、[增量](final-delta-checks.json)、[安装联合](final-installation-check.json)及[项目](final-project-check.json)共19条记录，按命令与环境去重13组。其源码绑定和同名日志限制保留在[先前核对快照](STATUS_RECONCILIATION.md)，不追认为最终证据。

按用户最新指令，本轮已对最终工作区重新执行14组检查，全部退出0。新增生产回复组件直接回归后，结果保存为独立的[最终验证索引](final-validation/results.json)，每组记录命令、环境、时间、返回码及独立日志SHA-256，并绑定[355个非文档输入的源码清单](final-validation/source-manifest.json)。[前后核对](final-validation/source-stability.json)确认检查期间输入未变化；散列证明输入身份和稳定性，不代表每个文件均执行了行为测试。环境及交付前检查见[源码交付](DELIVERY.md)。

| 命令（原有13项，最终运行日志以验证索引为准） | 主要范围／历史日志 |
| --- | --- |
| `python3 scripts/check_project.py` | 功能守卫、XML、模块边界、15组纯Java套件、宿主会话及撤回视图／Java语法；[日志](check_project.py.log) |
| `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 144 Java＋17 Kotlin真实生产源码SDK36/API102联合编译；RuntimeHookChecks含真实共享消息／数据库适配器、原生一次、异常／失败／迟到／重试；[日志](check_payment_joint_sdk.py.log) |
| `python3 scripts/check_payment_installation_budget.py` | 四个生产红包Hook安装器＋完整生产收款根，默认关闭、真实定时任务取消、两种开关顺序、独立关闭、20次完整启停、全部新增物理安装失败位置和红包28位置回滚；[日志](check_payment_installation_budget.py.log) |
| `python3 scripts/check_transfer_behavior.py` | 生产root/parser/rules/settings＋真实registry；状态／历史／收发过滤、白黑名单／金额／静默／关键词、账户选择回退、关闭后迟到任务、配置／模板／绑定／备份；API／队列／feedback为明确替身；[日志](check_transfer_behavior.py.log) |
| `python3 scripts/check_transfer_api.py` | 生产API／PaymentNetwork，精确参数映射、构造失败不切重载重试、宿主至多发送一次、查询身份／超时／容量／关闭；宿主与调度替身；[日志](check_transfer_api.py.log) |
| `python3 scripts/check_transfer_accounts.py` | 生产账户解析／缓存／AtomicFile存储，账号隔离、失败保留原文件、深度／大小／容量、关闭清空及中断bak/new；Android／宿主／context替身；[日志](check_transfer_accounts.py.log) |
| `python3 scripts/check_transfer_restore.py` | 真实ConfigStore与备份／媒体恢复，红包／收款共存、模板内附件、错误集合原子拒绝、独立关闭配置；平台／SQLite替身；[日志](check_transfer_restore.py.log) |
| `python3 scripts/check_payment_page_sdk.py` | 真实SettingsModel、页面和路由Compose编译；[日志](check_payment_page_sdk.py.log) |
| `python3 scripts/check_payment_message_payload.py` | 消息字符串字段、两条入口声明与空值/版本；旧测试未断言时间值，原“时间字段秒值读取”描述有误，本轮已[补测修复](message-time-repair/REVIEW.md)；[旧日志](check_payment_message_payload.py.log) |
| `python3 scripts/check_payment_notifications.py` | 生产通知资源全局32／独立16额度、tag隔离、两种关闭顺序、40次关闭竞争、失败清理重试；平台替身；[日志](check_payment_notifications.py.log) |
| `python3 scripts/check_payment_reply_runtime.py` | 现有红包生产回复生命周期及共享容量直接消费者回归；[日志](check_payment_reply_runtime.py.log) |
| `python3 scripts/check_payment_media_files.py` | 两功能独立输入目录、摘要校验、损坏拒绝、关闭后保留异步输入及64文件容量；[日志](check_payment_media_files.py.log) |
| `python3 scripts/check_payment_config_installer_joint.py` | 原有红包配置恢复至正式安装器、失败回滚与代际恢复；[日志](check_payment_config_installer_joint.py.log) |
| `python3 scripts/check_transfer_feedback.py` | 新增生产回复组件直接行为／生命周期回归：多步骤、九类发送分支、显式空群聊、容量拒绝、迟到任务、账户失效、执行中关闭及双所有者隔离；[最终日志](final-validation/transfer-feedback.log)。平台／传输／调度／模型为替身 |

SDK联合编译先编译全部真实生产源码，不用宿主／业务替身；随后行为执行才使用明确的API102代理和宿主／Android声明替身。编译器有已有弃用提示和测试中冗余非空断言warning，未屏蔽全局检查。检查不包含Gradle／APK／R8。

## 交付与验收边界

当前第4项：源码复核、最终14组本地检查及证据绑定已完成，统一中文提交推送纳入本轮。承载本记录的提交成功推送到远端dev后，本轮源码交付4/4；实际提交哈希和远端结果以Git核对为准。版本配置为1.0.27（36）。历史同名日志继续保留，最终证据使用独立目录。详见[源码交付](DELIVERY.md)。

来源实现中“receive/refund成功”表示请求被宿主网络队列接收，收款反馈未等待操作的服务端完成回执，本次保留此行为。不可将该布尔值、日志或替身测试宣称为到账成功；默认账户回退同样需要真实账户验收。

Android Lint／Debug／R8及原生Hook、服务端接受／拒绝、实际到账／退回、通知跳转及媒体消费、账号切换／重装恢复均待验收；至少60分钟同设备／宿主版本／刷新率／温度条件对照关闭／单开／同开的帧耗时、CPU、分配GC、线程及内存趋势尚无数据。提交后不轮询CI、不等待或下载产物，不提升历史实机3/5或宣称全项目完成。