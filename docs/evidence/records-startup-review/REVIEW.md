# Nice 1.0.29：收款记录、启动状态与源码审查

基准为 `dev` / `f62b4f2505c088d13f2877f9cf0e1bcd5b7492cf`。续作已联网 fetch，确认本地 HEAD 与 origin/dev 一致；工作区包含本轮既有修改及新增测试，均予保留。版本 **1.0.29（38）**，收尾未重复增版。用户确认 1.0.28 全部功能实机通过，该确认仅覆盖旧版。

按用户要求 1→2→3 推进，三项源码与允许的本地验证完成 **3/3**；统一提交推送以包含本文的提交及远端 dev 同哈希为 Git 凭据。新版实机专项 **0/3**。未运行 Gradle、未构建 APK、未执行 Android/R8；提交后不轮询 CI、不等待或下载产物。

| 编号 | 源码状态 | 已完成 | 剩余验收 |
| --- | --- | --- | --- |
| 1 | 已完成 | 收款配置/运行状态、今日/历史汇总、红包/收款独立清空、成功回执记账、清空代际隔离 | 实际到账、两类清空、新UI、Android SQLite/Binder |
| 2 | 已完成 | 当前健康快照、恢复后上报、会话/序号隔离、前台合并刷新、上报失败重试 | 更新重启后的首次进入现场复测、设备生命周期竞态 |
| 3 | 已完成 | 198个生产文件及依赖审查、规则解析缓存、去重限扫、弃用逻辑清理 | 同条件帧耗时、CPU/GC、至少60分钟内存与流畅度 |

## 1. 收款状态、记录与独立清空

自动收款首页在规则入口下展示当前配置、功能安装状态及今日/历史成功收款次数和金额。红包保持已有汇总口径，不伪造逐笔历史。两类汇总末行下方分别右对齐“清空记录”，有确认和取消；各自清除今日、历史及去重数据，保留功能设置。

此前请求队列返回 true 即触发反馈。本次仅本代主动创建并登记的 confirm 请求收到符合原生成功门槛的回执后，才记收款与触发成功反馈。请求只发一次，统计重试不重发支付；未登记实例、重复、错误、超时、引导/拦截、关闭后迟到回执均不计成功。“运行中”表示功能安装健康，不代表资金到账。

### Hook 身份与依赖

功能 ID `auto_transfer`，安装器 `AutoTransferFeature.install`，原路由及默认关闭开关保留。新目标为微信8.0.78/3180主进程、HostEnvironment捕获的实际加载器中的 `com.tencent.mm.plugin.remittance.model.n0.onGYNetEnd(int,java.lang.String,org.json.JSONObject):void` 实例方法。精确 getDeclaredMethod、返回/静态性及所需字段类型安装前校验；失败经真实生命周期回滚。

采用 `FeatureContext.after` 观察成功执行后的结果，不改参数/结果、不跳过宿主、不改变宿主异常传播。同目标跨 observe/after/scoped/modify 与专用注册器搜索仅本适配器拥有；查询目标是 h1，红包及撤回为其他声明类型，未扩展共享修改白名单。

原生门槛：error=0、JSON非空、无jump remind、拦截窗为空或类型0、半页内容为空、business guide为空。`RemittanceDetailUI.s7(n0)` 的 confirm/refuse 分别进入收款/拒收结果；guide_flag虽读取但未独立用作拒绝条件。静态依据与哈希见[原生回执证据](native-receipt-evidence.json)，不作为实际到账证明。

沿三条链核查：消息仍由SharedPaymentMessages分发；目录账号代际、请求、通知回复、定时队列和任务额度沿用真实管理器；新记录只写Nice独立运营库，不占微信数据库事务、不消费红包事件。两种开启/关闭顺序、20次完整启停、逐Hook失败回滚及额度拒绝由安装/联合回归覆盖；防撤回/艾特同开目标归属也覆盖，平台与宿主声明/部分关联回调为显式fixture。

### 容量与清空

转账物理Hook由4增至5，通用句柄由8增至10，实际归属资源24（上限64）。查询和操作各最多32在途、30秒超时；共享PaymentMainQueue总预算不扩大，拒绝显式失败。记录恢复最多64待处理，每项最多4次尝试；完成释放内存条目，由持久库幂等，关闭释放队列和恢复器。

`TransferRecordStore`在一个事务提交身份和今日/总计，64位计数/分金额。最多100000个43字符SHA-256身份，128KiB SQLite cache，按实际页大小限制16MiB数据库；满额拒绝新统计并报告。仅后台/工作线程IPC，不存账号、订单或聊天明文，不进入配置备份。

清空同事务更换epoch并删除统计/去重；旧在途回执不回填，新请求捕获新代际。红包沿用独立epoch；host snapshot发现其epoch变化时只失效红包拥有者，普通统计不重装。清空收款不更改红包设置或记录。

生产SQL已在真实JDBC SQLite执行，覆盖重开幂等、插入后更新失败回滚、24并发重复、跨日、独立原子清空、旧epoch拒绝、新记录与主线程拒绝。Android数据库桥为显式替身，实际SQLiteOpenHelper/Binder/磁盘条件待验收。

## 2. 首次进入时的当前状态

用户反馈更新并重启微信后首次进入偶发红状态而业务正常，此前观测三次中两次。旧核查确认启动时数据库不可用与恢复后成功上报缺口。本轮修正源码已确认的恢复缺口，尚未唯一复现全部现场根因。

`HostRuntime`在apply后读取真实FeatureRegistry状态，区分配置不可用、部分FAILED和当前已加载；历史错误保留日志，迟到错误携带当前健康值，不再由事件类型覆盖已恢复状态。报告带会话UUID、开始墙钟/单调时钟及递增sequence；RuntimeDiagnostics拒绝旧会话和乱序，新会话重建快照。

状态不变抑制重复报告；诊断失败仅待重试，不关闭可用业务。恢复使用现有宿主信号，无新增空闲轮询。状态/配置分开URI避免上报触发配置刷新循环。MainActivity前台观察、退出停止；SettingsModel以120ms合并后台reload。汇总仅本地午夜一次唤醒，无周期读库。

生产HostRuntime、ControlScheduler、FeatureRegistry、RuntimeDiagnostics回归覆盖启动/功能失败、恢复、迟到错误、重复抑制、配置丢失重连、reset隔离、报告失败重试、持久化与会话乱序，Android/API/服务/安装器为替身。跨会话排序优先使用墙钟开始时间，大幅回拨、跨系统重启及全部设备竞态仍待验证。UI平台注销抛错时停止本地回调，但未保留失败句柄重试，不能称平台注销异常已完全恢复。

## 3. 全源码审查与优化

覆盖app34、core56、runtime108，共 **198个生产Java/Kotlin文件**，以及Manifest、构建/R8配置、规范和受影响脚本/测试。逐文件哈希见[审查清单](source-review-inventory.json)，全部368个非文档输入见[最终清单](source-manifest.json)。审查覆盖不等于分支执行覆盖；第三方实现、预编译native .so内部和Android系统不在源码审计范围。

| 审查范围 | 文件数 | 结论及边界 |
| --- | --- | --- |
| app页面/设置/联系人/头像 | 34 | 实际路由、当前配置/诊断、前台观察、后台I/O、名单代际及有界头像缓存；保留已验收名单行为 |
| core配置/功能/生命周期/共享域 | 56 | schema/备份、状态机、资源归属、逆序隔离清理与失败占用；恢复器完成项释放为可选，旧默认语义保留 |
| runtime入口/管理/宿主/平台 | 22 | API102、加载器、线程队列、Hook独占/共享、关闭恢复；删重复close |
| runtime配置/诊断/存储 | 12 | 原子恢复、状态序号、运营库隔离及线程约束；配置导入不等于记录恢复 |
| 撤回与艾特 | 12 | 目标归属、共享回调、账号/迟到代际，依赖回归保留业务语义 |
| 红包 | 16 | 来源/继承/显式空、统计变化、回复所有权与重复JSON解析 |
| 收款 | 5 | 成功回执、过滤去重、账号、回复与统计独立性 |
| 公共支付域 | 39 | 精确反射、数据库/消息共享、队列拒绝、媒体/目录/在途容量 |
| AAC/Silk Java桥 | 2 | 现有解码中断、时间/大小限制及native调用边界；未重写编解码器，不承诺任意native调用可取消 |

已实施三类有依据的改动：

1. RedPacketSettings经FeatureContext.cache缓存模板/绑定/私聊步骤/群聊步骤四类解析；同源复用、源变失效，主要解析在锁外，回填复核源及代际。保持全局8MiB、每功能1MiB、每缓存64项预算，业务最多4键；拒绝缓存仍返回有效解析。外层列表和嵌套步骤不可变，关闭归还字节。
2. AutoTransferFeature去重改用单调时钟、同步限扫时刻；达到64项才清理，最多每分钟扫一次，保留1小时TTL和4096项上限。移除每事件过滤列表/全表扫描，覆盖负值、溢出、TTL及限扫边界。
3. 删除RuntimeServices重复capabilities.close、旧PREFS_NAME、无用logger字段与空日志方法；兼容构造参数仍保留。承担迁移、配置导入及WCDB兼容的legacy路径保留。

缓存测试真实占满每功能1MiB预算，验证拒绝时规则有效、释放后缓存恢复、统计变更复用、源变化失效、群聊继承/显式空、嵌套不可变与关闭预算归零。联合行为覆盖三数据库后端/两消息目标、卸载失败重试、额度拒绝、宿主只执行一次及20次启停。有效证据仅支持减少重复解析/分配/扫描，不能承诺实机帧率或长期内存收益。

UI注销失败、跨会话时钟与native媒体调用仍为已记录边界，不能将已审查等同所有风险消除。早期[生命周期审计](../../SOURCE_LIFECYCLE_AUDIT.md)基于旧HEAD及无业务前提，保留为历史，本轮以本文与输入清单为准。

## 验证与交付证据

[交付检查索引](delivery-results.json)汇总 **18组唯一命令全部退出0**，记录命令、rc和日志SHA-256。复用输入未变的有效检查，不补造执行时间。[输入稳定性](source-stability.json)确认368项与联合/UI等增量检查快照完全一致，包含满预算/不可变新增测试。文档更新后的diff、链接、哈希与暂存核查见[提交前检查](precommit-validation.json)。

| 证据/日志 | 命令 | 检查范围 |
| --- | --- | --- |
| [joint-behavior-final](joint-behavior-final.log) | `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | SDK36/API102 联合编译及共享/规则/代际行为 |
| [install-final](install-final.log) | `python3 scripts/check_payment_installation_budget.py` | 真实安装器、组合、20次启停、逐位置回滚与预算 |
| [project-final](project-final.log) | `python3 scripts/check_project.py` | XML/架构、core严格编译与行为、入口和语法守卫 |
| [status-final](status-final.log) | `python3 scripts/check_host_runtime_status.py` | 生产HostRuntime/Registry/Diagnostics当前状态恢复 |
| [api-final](api-final.log) | `python3 scripts/check_transfer_api.py` | 精确接口、回执成功门槛、身份/超时/容量/迟到 |
| [recovery-final](recovery-final.log) | `python3 scripts/check_host_recovery_signals.py` | 故障代际恢复、空闲门控、卸载重试与信号合并 |
| [redpacket-stats-final](redpacket-stats-final.log) | `python3 scripts/check_payment_stats_runtime.py --kotlin-libs /tmp/pl-kotlin-libs` | 红包Stats/State、丢回执与关闭隔离 |
| [transfer-accounts-final](transfer-accounts-final.log) | `python3 scripts/check_transfer_accounts.py` | 账号解析、有界缓存、文件失败与切号 |
| [transfer-feedback-final](transfer-feedback-final.log) | `python3 scripts/check_transfer_feedback.py` | 回复/通知顺序、容量、拒绝与关闭 |
| [transfer-restore-final](transfer-restore-final.log) | `python3 scripts/check_transfer_restore.py` | 红包/收款配置与附件联合恢复和失败原子性 |
| [contacts-final](contacts-final.log) | `python3 scripts/check_contact_directory.py` | 联系人缓存、刷新和账号代际相关回归 |
| [contact-transport-final](contact-transport-final.log) | `python3 scripts/check_contact_transport.py` | 宿主分页、传输、并发拒绝与载荷校验 |
| [root-final](root-final.log) | `python3 scripts/check_transfer_behavior.py` | 收款规则/根入口、回执反馈及去重限扫边界 |
| [logging-final](logging-final.log) | `python3 scripts/check_logging.py --json-jar /tmp/join-json-20240303.jar` | 脱敏日志开关、64条上限、持久化/通知与恢复 |
| [ui-final](ui-final.log) | `python3 scripts/check_payment_page_sdk.py` | 真实SettingsModel及全部设置UI/路由的SDK/Compose编译 |
| [restore-base-final](restore-base-final.log) | `python3 scripts/check_payment_restore_runtime.py` | 基础配置/附件恢复，禁止访问运营记录库 |
| [records-final](records-final.log) | `python3 scripts/check_transfer_records.py --sqlite-jar /tmp/nice-sqlite-jdbc.jar --slf4j-jar /tmp/nice-slf4j-api.jar` | 生产SQL/JDBC SQLite事务、并发、幂等和清空 |
| [source-guard-final](source-guard-final.log) | `python3 scripts/check_payment_source.py --source-root <原pl提交临时导出目录>` | 原pl提交18个源码哈希与已明确保持的规则来源 |

联合SDK编译全部真实core/runtime生产源码，无宿主生产类替身；行为回归仍有平台/API/宿主替身。需要专属fixture的两项安装测试由install-final独立执行。UI结果仅Kotlin/Compose SDK定向编译，不代表完整Java/资源链接/Android/R8。

初次失败日志保留：joint因安装fixture混入SDK图；transfer-restore遗漏新存储符号；redpacket-stats缺kotlin-libs参数；records缺sqlite-jar参数。修正依赖/参数后重跑全部0，见*.initial.*与records-final.missing-argument.*。final-results.json/delta-results.json保留为当时批次，其中delta的records rc=2是已纠正旧命令；本交付以delivery-results.json及对应成功日志为准。

## 待验收范围

1. 业务/UI：实际到账和拒绝、红包/收款独立清空、清空中在途结果、新请求、跨日、切号、重装导入及媒体消费。
2. 冷启动：更新并重启微信首次进入、数据库暂不可用后的恢复、前后台往返，核对页面状态与真实业务。
3. 平台/性能：Android Lint/Debug/R8与真实Hook；同设备/宿主/刷新率/温度对比关闭/单开/同开/反复启停，覆盖滚动及至少60分钟帧耗时、长帧、CPU、GC和微信/Nice内存趋势。

本轮上述实机专项0/3，旧版验收与本地通过不代替新版结果。
