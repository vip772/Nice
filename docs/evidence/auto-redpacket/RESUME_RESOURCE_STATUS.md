 > 用户最新执行依据：已改为[三项顺序清单与续接任务](RESUME_THREE_ITEMS.md)。严格1→2→3，每项全部完成才停止报告，局部通过不得结束；旧十项/六阶段编号及下文进度仅保留为历史。当前新第1项进行中，0/3。

> 最新恢复续作：HostRuntime已接入HostRecoverySignals，删除重复内联监听。单运行时仅一个生命周期订阅，由8槽ResourceScope预留所有权；页面回调只检查volatile恢复门控并请求有界控制队列合并刷新，不持有Activity、不轮询。配置读取失败独立保留configurationUnavailable门控，避免FeatureRegistry.close清除失败标记后失去恢复机会。真实核心Registry和ControlScheduler联合显式Android替身回归通过：旧代失效、安装失败回滚、恢复后新代安装、成功后停止、关闭迟到无效、反注册失败显式重试、注册失败回滚、700信号合并。SDK/API102、foundation和project均返回0，见step03-recovery-results.json。该回归使用测试安装器，未执行真实HostRuntime/Binder/Android生命周期或正式红包安装器端到端；正式Installer依赖第08项，尚未注册。第03项保持partial-not-approved，清单1/10、阶段0/6。后续继续Android/compat事务边界、未支持群删除形状及根业务联合验证；未提交推送、未Gradle/APK、无CI或实机验收。

> 第03项续作：旧WCDB已迁至经3180 smali验证的Session内部结束点，覆盖API结束、SQL提交/回滚与yield强制提交；目录查询异常使旧代失效并请求刷新；数据库提交交付再次过滤身份。新增真实根组件与状态生命周期测试，验证关闭并发与清理异常隔离；再联合真实主消息解析、数据库观察与缓冲验证主/兜底去重、提交/回滚/异常结束和关闭迟到。网络、账户、配置及宿主仍为替身；主入口保留立即处理语义，后续DB回滚不撤销已分派领取。共享Hook新增失败订阅，三个endTransaction失败时立即丢弃当前线程、当前数据库的缓冲事件并释放额度，原宿主异常保持不变。物理目标32、订阅38。核心、buffer、数据库生产类替身回归、联合SDK与API102检查返回0；证据见 `step03-end-failure-results.json`。Android/compat原生事务边界、真实子组件根联合业务与账户不可用窗口仍未闭环，进度保持1/10、0/6，未提交推送。资源清单脚本已更新canonical三写与96/48声明口径；下文早期口径保留为历史，不能用作当前预算核准。

## 当前续作事实（优先于下文历史记录）

第03项进行中，尚未核准进入04；固定清单1/10、原六阶段0/6。持续授权为完成03后再告知可进入04。

- 已实现三库事务门控（旧WCDB、compat、Android），DB消息提交后以有界不可变字符串快照交付；Android内部字段仍只有显式替身验证，需实机确认。
- 目录保存wrapper及实际写库弱引用、写Hook常量时间过滤外库；worker校验账户与两类身份，安装捕获后二次校验账户/写库。同账号换库会使旧代失效。
- 本次修正FeatureController对已失效但ENABLED代的判断；同配置apply可重装。PaymentDirectory检测替换后通过FeatureContext.requestReinstallation先失效清理再请求RuntimeServices/HostRuntime控制刷新，一代最多一次，旧代迟到请求不影响新代。核心真实Registry回归通过，但正式红包Installer未注册，新账户不可用窗口后的自动恢复仍未闭环。
- 群组合AND等值where已接入；rowid-only更新在提交后由最多64个ID、一个受管worker合并查询；700重复信号单worker用例通过。rowid-only删除及不支持where仍待收口。
- PaymentCommitBuffer限制：单组件16事务/256事件/2MiB估算字节；static跨代32事务/512事件/4MiB；运行批次到finally才释放，关闭只释放排队批次。补充全局数量拒绝回滚与关闭、回调异常后继续交付其余事件、提交listener追加写不丢旧事件。专项通过；不等于实际堆测量或长期内存验收。
- 主消息路径现在先检长度再扫描解析，移除URL/聊天内容诊断和任意异常消息；新增check_payment_message_runtime.py执行生产消息Hook+payload，覆盖直接/包装、关闭/超限/迟到。主入口仍按来源before即时处理，DB回滚语义及根联合去重尚未完成验收。
- 根构造中途异常已整代abort回滚；真实根与目录/模板/AutoReply联合SDK类型通过。完整根安装关闭并发、异步成功失败事件快照/拒绝恢复仍待行为验证，发送/头像仍有替身。
- 最新Hook清单32物理目标、35订阅（14UI+9写+3事务+2消息+4scene）。订阅预算96/48，物理目标单功能32；原step02-resource-inventory.json及其脚本仍历史口径，最终02预算核准未完成，不能宣称通过。
- 已读旧WCDB yieldIfContendedHelper -> SQLiteSession.yieldTransaction，及旧库execSQL -> executeSql、compat execSQL -> SQLiteStatement.execute；未实施yield/原生SQL事务门控，也未解决失败end立即释放，保留待办。
- 本次通过：foundation/core、directory、DB、buffer、host directory、groups、payload、新message runtime、来源比对、project/guardrails、联合SDK、平台SDK/API102及RuntimeHookChecks。命令和返回码见step03-resume-checks.json；漏参数尝试保留，补参数或使用正确分离源码脚本后通过。

下一实施顺序：根真实联合安装关闭/主兜底去重行为；事务yield/原生SQL和异常立即清理；账户恢复不可用窗口及信号闭环；不支持群删除事件；最终完整预算核准与检查批次。不得把上述局部通过计作03完成。未提交推送、未运行Gradle或构建APK，CI和实机均未验收。

# 第1项续接现场

## 最新事务续作（优先于后文历史描述）

第03项继续进行，固定清单核准1/10，原六阶段0/6。未进入04，未提交推送。

- 真实模板已接入共享PaymentDirectory；群昵称已补宿主、roomdata、对齐displayname、联系人回退；根UI成功与通知/回复目录查询改走worker，根及AutoReply真实联合SDK类型检查已通过。发送/头像仍有明确替身，不能算完整宿主适配。
- 数据库实际覆盖旧WCDB、独立compat和Android各三个精确写入口。新增旧WCDB/compat endTransaction前后观察，依据原生事务栈markedSuccessful/childFailed、根层成功返回延后账户/群事件；回滚丢弃，嵌套不提前派发，监听器异常无成功after派发。
- 新PaymentCommitBuffer单组件最多16事务/256事件，关闭清空；失败end残留在同线程同数据库下一事务或关闭时移除，覆盖旧WCDB事务对象池复用。容量拒绝使当前红包安装代失效。全局/跨代与正式Session额度仍待02/08核准，不能宣称资源闭环。
- 当前清单31个物理目标、33个前后订阅（14UI+9写+2事务+2消息+4scene）；29/30为历史阶段。Android仅SDK声明证据，设备实现未验。
- 最新DB真实生产类替身回归、commit缓冲容量/关闭、directory账户信号合并、groups恢复与关闭、source来源比对、联合SDK检查均实际返回0；完整记录step03-compat-commit-results.json，事务原生smali哈希见step03-transaction-smali.json。曾漏命令参数及新源文件编译集合导致的失败保留在结果中，后续补齐重跑通过。

当前剩余（本项不能核准）：Android事务路径；消息兜底仍即时处理，需不可变有界快照并核对主/兜底联合去重；原生SQL COMMIT/ROLLBACK和yield路径需审查；账户DB身份替换隔离与新账户恢复；rowid/组合where完整事件；根安装关闭并发；commit缓冲全局/跨代额度、异常立即释放及长期流畅度/内存证据。新群known配置4096字符限制仍挂第06，正式安装恢复挂第08。未运行Gradle、未构建APK、CI与实机均未验收。


状态：进行中，六项完成 0/6。自动抢红包尚不可用，未提交推送。
目标 dev HEAD：fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1。
来源只读 HEAD：678d1bf887926c077eceacdd17f0989f3bd402dc。
保留原 Nice Git 数据；继续使用独立 git-dir。

最新续作（本节优先于下文历史记录）：
## 第03项最新续作（优先于下文历史）
第三项已开始并落盘首批账户/群/消息适配；step03-results.json九入口检查实际均0。模板昵称、账户切换恢复、事务/事件形状、当前Hook清单及根联合验证尚未闭环，详见STEP03_HOST_ADAPTATION.md。当前仍1/10、原六阶段0/6，未提交推送、未Gradle/APK，无实机验收。

## 剩余迁移范围：固定10项清单（当前执行与汇报依据）

本节按用户最新要求整理，优先于下文历史待办；保留已经完成的代码和证据，不重复实施。pl 抢红包功能在 pl 内完全正常，作为业务行为基准；这里解决 Nice 的移植接入及验证。正常领取、过滤、延迟、静默/UI、去重、规则模板、群绑定、多步骤及全部媒体回复、铃声、振动、Toast、系统通知均在范围内；用户已取消的 TTS 和两项假红包功能不恢复。

当前：第01项已完成；第02项已推进资源预留与并发清理修复，保留依赖核准；用户已授权推进至可开始第三项的交接边界；本10项最终核准 **1/10**。原六阶段仍为第1阶段进行中、**0/6**；两个分母分别表示剩余工作包与原阶段，不相加，也不把0/10理解为此前代码未完成。剩余10项工作量不等，不能据此估算百分比或交付时间。第01至09项完成允许的本地验证后，第10项统一中文提交推送并交付用户实机验收；实机未确认前不得宣称整体验收完成。

| 编号 | 剩余工作项 | 内容与完成条件 | 当前状态 |
| --- | --- | --- | --- |
| 01 | 静默领取完整行为闭环 | 在已接入的真实请求类与网络适配器上，验证普通/Union收包、拆包、超时与有限重试、重复消息、队列拒绝、发送失败、迟到回调、关闭和重开。核对请求身份、次数、金额及失败状态，确保新任务被拒绝不清除既有在途请求。要求真实业务回归，不能只用适配器测试代替。 | 已完成源码与本地业务回归；step01-results.json 九项返回码均为0。宿主实机统一留第10项。 |
| 02 | 资源生命周期与Hook预算核准 | 汇总最终安装路径的全部Hook、订阅、平台句柄、任务、队列及缓存，区分单功能/全局/跨代额度；复核根组件安装关闭并发、失败回滚、清理失败额度保留和可重试责任。当前32个候选包含SDK数据库声明，需核查实际适用性，不能直接认定额度充足。完成第1阶段资源剩余范围的核准，未闭环依赖标为阻塞。 | 进行中/阻塞；13项检查通过，设备兜底32目标已取证；最终观察路径、正式Session额度、失败保留池容量及根组件联合并发尚未核准。 |
| 03 | 账户、联系人、群与消息观察适配 | 替换残留旧WeChatApis等依赖，接通当前账户、昵称、联系人、群查询、入退群事件和消息观察；处理账户切换、基线与变更顺序、订阅关闭。保留已落盘的精确消息回退入口，明确主路径与兜底去重、版本及线程要求。 | 进行中；账户/群/消息首批适配和九入口检查通过，模板昵称、切换恢复、事务事件及根联合验证未闭环。 |
| 04 | UI领取与通知展示完整接入 | 核对真实领取/详情页面、页面挂载与点击、延迟检查、成功和失败回执及页面退出释放；接通通知模板昵称和头像真实能力，移除相应编译替身，验证铃声、振动、Toast及系统通知。高频/主线程不做磁盘、解码或重复扫描。 | 待闭环；UI自动化和通知基础设施已有局部实现与检查。 |
| 05 | 多步骤及全部回复类型适配 | 接通来源功能实际支持的文本、at、XML及全部媒体发送和祝福语，保留模板选择、群绑定、多步骤顺序、延迟与去重；验证发送失败、容量拒绝、关闭及旧代回调，控制媒体读取、解码、留存和发送资源。不得通过删除某种正常回复类型完成移植。 | 待完成；祝福语已接真实网络，多步骤有局部回归，媒体宿主接口待接。 |
| 06 | Schema与持久配置注册 | 将全部保留设置正式注册到统一定义/Schema，核对类型、默认值、空值与未设置语义、校验、功能默认关闭、规则/名单容量、配置事务、统计重置与epoch、导入后的刷新。处理规则超过4096字符的真实需求，不能只注册开关或用占位字段通过。 | 待完成；设置和事务基础类已实现，正式定义尚未接入。 |
| 07 | 备份恢复、附件与旧数据边界 | 验证开关、规则、名单、绑定和多步骤完整往返；媒体附件须打包、校验并原子恢复，不能只恢复旧路径。核对统计等排除策略、已知旧库升级、损坏/未知/超限拒绝及失败保留原数据。未知amount_state缺结构证据，继续保留并拒绝；获得真实结构前不能声称兼容成功，必须明确记录阻塞或不支持边界。 | 待完成；已知SQLite v1升级与部分配置往返已有证据，附件及未知布局未闭环。 |
| 08 | Material 3设置页面与真实安装器 | 实现“功能→红包转账→自动抢红包”二三级页面、规则模板、聊天绑定、多步骤/媒体编辑与资源选择；同步分类、搜索、开启数量及返回层级。绑定FeatureDefinitions与RuntimeFeatures真实安装器，声明进程、版本、资源与关闭语义，处理配置变化重装、失败状态及不支持版本；全部就绪才展示为可用。 | 待完成；尚无正式红包入口和安装器交付。 |
| 09 | 全业务联合检查与回归收口 | 全部Java/Kotlin业务和真实适配器联合SDK定向编译，移除宿主编译替身及残留旧项目依赖；执行来源行为对照、静态守卫、备份及生命周期集成回归，核实每项日志和真实返回码。保留功能正确性并复核主线程、热路径和容量开销。遵守本机不运行Gradle、不构建APK的约束；Android/R8及真实运行未测项单独列出。 | 待完成；当前专项通过不等于全业务联合编译或集成验收。 |
| 10 | 统一提交交付与用户实机验收 | 汇总01至09完成证据和剩余平台边界，检查差异及敏感数据后统一中文提交、推送并记录提交哈希与远程证据；不轮询CI或等待构建产物。提供一次性实机验收清单，覆盖正常领取、过滤、UI/静默、规则/群绑定、全部回复、通知、备份、反复开关及至少60分钟性能/内存趋势。用户整体验收后才核准整体完成。 | 待开展；未提交推送，实机验收为0。 |

顺序与汇报：按用户本次指示，第二项的最终观察路径与安装器额度保留依赖核准，可开始第三项真实宿主接口接入；第三项完成后回核观察路径预算，第八项接入后回核Session额度。不将依赖挂起计作第二项已完成。原六阶段范围对应：01–02主要收口资源基础设施，03–05收口真实宿主能力，06–07收口Schema与备份，08收口页面安装器，09收口本地整体验证，10收口统一交付及用户验收。若某阶段依赖后续项，以实际依赖未闭环为准保留进行中。

每次进展记录包含：当前编号、状态、实际完成内容、剩余/阻塞、10项核准数与六阶段核准数、检查日志/返回码及提交证据。此清单只重组剩余范围，本次未增加任何完成项、未执行业务测试或构建、未提交推送。

## 2026-11-10 第01项交付：静默领取完整业务本地闭环

本节与顶部10项表是当前状态，后续六阶段第1项未完成等文字保留为历史；第01工作包完成不代表原第1阶段完成。当前1/10，原六阶段0/6，第02项尚未实施。所有修改保留本地，不提前提交推送。

- 真实生产 SilentHandler、Kotlin State、PaymentRequestInfo、Parser/Reflector、PaymentSceneTypes、PaymentNetwork 与 HostReflection 在同一JVM夹具执行；只替换 Android、FeatureContext执行器/Hook/设置和宿主请求/队列，未以网络适配器单测代替业务回归。场景签名另与既有3180安装DEX证据核对。
- 修复发送异常跳过有限重试、发送耗尽无失败回执、重复消息被过滤时清除原请求、入队前拒绝误清原任务、延时接纳失败状态遗留及重复失败报告。失败回调以当前open对象原子消费；成功和失败重复/并发回调均只消费一次。异常日志仍为固定阶段，不含红包或聊天内容。
- 收包共3次，退避900/1800ms；拆包共2次，退避1200ms；两段超时4500ms。普通与Union构造参数及timingIdentifier、请求对象身份、错误/零金额、正金额1.23元与仅一次统计通知均已验证。迟到旧receive对象不能推进新请求，耗尽后迟到open不能产生成功。
- 覆盖工作队列/延时队列拒绝、关闭前排队、关闭后回调、重复destroy、新代重开同sendId、静默设置关闭和过滤重复事件。destroy释放当前静默状态，保留检测/UI域；入队前拒绝不会动既有请求。根安装器/资源预算/跨代全局关闭责任留第02/08项核准。
- 九项检查：静默真实业务、State、SDK联合子集、foundation、native network、scene签名、来源哈希、项目静态/纯Java、git diff --check，均见step01-results.json与对应日志。rules脚本历史缩进语法错误已纠正，实际重跑SDK成功。首轮夹具发现耗尽无失败回执，修复后重跑成功；首次source命令缺--source-root导致2，最终以/root/pl重跑为0。未把失败/中断轮次计为通过。
- SDK子集使用真实Settings/State/网络/静默业务；该脚本其他通知域template/avatar仍为明确编译替身，与第01业务无关，后续项处理。生产资源管理器由foundation SDK编译验证，业务夹具不证明Android Handler/Hook实际执行。
- 未运行Gradle或构建APK，无CI/实机验收结论；正常宿主领取及性能、内存测量按第10项统一交付。pl只读，HEAD不变；已有未提交文件全部保留。下一项为02“资源生命周期与Hook预算核准”。

## 最新续作：真实消息与网络适配已落盘，完整移植未完成
- 用户再次明确pl红包在pl内完全正常，按正常来源行为移植；本轮处理的是Nice框架/宿主接入，不把适配差异当作pl业务缺陷。
- 六项仍0/6，第1项尚未核准。pl只读，未Gradle/APK，未CI/实机验收，未提交推送。
- 补核payload-resume-results.json共8项实际0，foundation初次中断日志不作为通过依据；后续后台重跑完成。
- PaymentMessagePayload解析3180 a2.b(p0,p35,e5)及a2.c(k4,Object,int,p35,e5)，预解析p0.a/k4.e,f,h/q16.d。RedPacketMessageHook已接入两个精确入口与直接/包装解析，移除其DexFinder依赖。字段形状实际会接受p0，问题为未解包装读取；不能沿用之前“入口漏挂”的口头初判。单独JVM替身与真实SDK编译通过。
- SilentHandler改用PaymentSceneTypes精确构造/回调，3180普通/Union请求保留原参数与金额规则；元数据精确版本策略仅支持3180，其他版本应拒绝。构造不再在宿主抛错后尝试另一构造。
- SilentHandler和WishSender接入真实PaymentNetwork；构造/发送/超时重试业务通过FeatureContext.submit工作任务，主线程延时回调只派发。保留来源重试时间和次数，适配器不暗中重发。初始请求任务尚未接纳业务状态，队列拒绝不得cleanup同sendId既有请求，已按该区别处理；完整业务并发/拒绝回归尚待。
- 根Hooker移除旧DexFinder/WeChatNetworkDispatcher及网络队列Hook，仅真实网络入口发送；仍依赖旧WeChatApis联系人、消息观察、媒体及新群接口，根类尚未全量类型编译。
- rules编译现包含真实MessageHook、SilentHandler、WishSender及网络/消息适配器，不再使用网络发送编译替身；通知template/avatar仍为明确替身。native-network-results.json七项实际0，新增队列拒绝处理后已再次重跑七项且实际0；这些检查不包含完整SilentHandler并发行为或设备验收。
- Hook当前fallback清单：UI14/WCDB6/Android SDK数据库6/消息2/scene4=32。Framework数字来自SDK而非设备实际声明；共享观察路径尚待迁移和核算。inspect_payment_host_dex.py已正式支持--include-message-anchors，候选扫描仍非完整DEX指令解码。
- 下一位置：静默业务完整拒绝/迟到/关闭/重试回归，消除旧宿主API并联合类型编译；第1项资源/Hook预算复核。随后Schema备份附件恢复、M3页面安装器、整体验证和统一中文提交交付。未知amount_state无真实布局，保持拒绝及原文件保留，不能伪造兼容完成。
## 2026-11-10 最新断点：用户要求整个迁移完成后统一实机验收

- 授权继续六项全部迁移，整体本地检查完成后统一中文提交推送；当前仍第1项核查，0/6，未提交。按顺序推进，不因新增宿主证据跳过第1项核准。
- Hook registry失败回滚改为退出registry monitor后执行；PaymentResources先短锁预占组件键，再锁外订阅和整代回滚。FeatureContextChecks真实Session回归新增cleanup启动另一线程close registry并2秒内join，避免旧代码锁内回滚等待对向锁；foundation-lock-order与runtime-sdk-lock-order均实际0。
- 根Hooker destroy改为短锁标记且幂等，锁外逐项释放。hookAll改为短锁installing/installed状态，外部订阅/回滚不再持聚合锁；关闭竞态在返回前再次检查。根业务只有解析，完整类型/并发行为仍待验证。ownSubscription因新反射API抛checked Exception，已显式包装cleanup异常，避免Runnable签名编译错误。
- 新增无全局缓存的PaymentReflection，红包所有Java的KavaReflector调用已替换；RedPacketReflector加入生产官方SDK编译。来源检查明确仅允许对应反射符号替换，解析/金额决策正文保持。PaymentReflectionChecks运行覆盖继承/私有/primitive分发、null歧义拒绝、构造/宿主抛错仅执行一次；runtime-sdk-reflection、source-reflection、foundation-reflection、project-reflection实际0。
- rules定向编译新增真实RedPacketUiAutomator与RedPacketDatabaseHook，依赖真实Settings/State、PaymentResources、PaymentUiResources、PaymentReflection/RedPacketReflector，rules-ui-sdk实际0。通知template/avatar依然明确编译替身，其余旧宿主业务尚未完整类型检查。
- 设备只读确认微信8.0.78/3180。安装APK复制至/sdcard/Download/Operit/nice-host-analysis/wechat-3180.apk，仅分析，不提交APK。SHA256 41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba。用户提供/storage/emulated/0/Download/wechat8078_decoded，apktool.yml同3180，已交叉核对选定签名，不认为整个解包与安装APK字节完全相同。
- inspect_payment_host_dex.py读取DEX元数据/锚点；锚点初筛不等同反编译指令边界验证，选定5请求类已另与真实smali方法表交叉。host-3180-candidates.json与host-3180-smali-evidence.json保留类型/签名/文件哈希。UI声明候选14、WCDB匹配6，还需Android SQLite及消息候选合计，预算充分性尚未核准。
- 新发现Union拆包3180类i6使用/cgi-bin/mmpay-bin/unionhb/openunionhb，来源旧锚点openluckyunion会漏；PaymentSceneTypes解析n6/o6/h6/i6/g6的精确构造和completion元数据，未接入business。check_payment_scene_types.py核对安装DEX签名并用明确signature-only双替身执行解析/版本拒绝，scene-types-3180.log实际0，不是宿主执行验收。
- smali确认gp0.j1.e()获取当前r1队列，r1.h(m1,int)返回boolean，g(m1)以0延迟委派一次。新增PaymentNetwork工作线程限定、每次查询当前队列、不缓存账户对象、不安装额外Hook、不自动重发；目前未接入business，线程派发/异常后状态仍待适配。network-3180-smali.json/log保留描述符和文件哈希。原foundation-network因HostEnvironment弃用警告失败，runtime-sdk-network当时未执行；续作隔离兼容字段警告后已分别重跑通过，见network-resume-results.json及initial-failure日志。
- 最新project-lock-scenes/source-lock-scenes及diff --check通过。/tmp/nice_scene_business.py仅草稿未执行，不应误认已把SilentHandler/WishSender切到新SceneTypes；需先处理业务与线程联动再应用。/tmp/nice_root_install_lock.py首轮assert失败未写源码，修正空行匹配后已执行成功并过project/source。
- 当前剩余：真实Hook合计/预算和完整关闭并发；未知amount_state结构；business全部宿主接口/媒体发送及工作线程联动；Schema/备份、M3入口/安装器、完整行为生命周期验证。无Gradle/APK、无CI或实机结果。

## 2026-11-10 最新续作：整体复核已开始，尚未核准完成

本节优先于后续历史记录。第1项仍进行中并存在证据阻塞，三步核准1/3，六项0/6；第二步尚未完整核准，第三步已开始实际复核但未完成。未提交推送。

- 已读取真实现场和AGENTS规范，目标dev/HEAD仍fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1，来源HEAD仍678d1bf887926c077eceacdd17f0989f3bd402dc；历史未提交文件全部保留。Git继续使用独立元数据目录。
- 新群基线宿主枚举移入配置事务derive，在事务工作线程执行；revision表计入单实例1MiB、共享2MiB估算预算。生产PaymentTransactions参与的新群夹具验证derive后、commit期间注入退群的最终已知群名单和串行顺序；不证明Binder原子性或已创建绑定的退群删除。订阅外部调用移出install长锁，空订阅拒绝。
- PaymentTransactions新增共享在途额度64、同owner32；旧代关闭时运行中的事务直到退出仍占额。操作、derive、回执和报告Error隔离，工作线程拒绝或抛Error时回收待处理额度，防止队列停摆。专项覆盖跨代接纳32边界及错误后继续执行。
- PaymentHookRegistry真实context安装失败会abort整个Session；Session先使代失效再回滚。FeatureController检查被组件吞掉的安装异常并进入FAILED。根Hooker归属context并在hookAll失败时回滚。真实框架测试覆盖第二目标安装拒绝、组件吞异常、旧物理Hook卸载和句柄回收；根业务仍只有语法级检查，尚未完整宿主联合类型检查。
- RuntimeServices红包平台句柄使用独立静态128总/64同owner预算；物理修改仍计入原handles512总/32同owner，并增加静态paymentTargets64总/32同owner。平台句柄不再包含在原handles512中，资源总量语义为两个独立预算域，不能称全资源512总上限。组件订阅另有GLOBAL_HOOKS64总/32同owner；这是订阅数，不是物理目标数。
- RuntimeServices.own只有实际close成功才设置closed并归还permit；失败可由持有者显式重试。生产RuntimeServices回归覆盖两个实例共享64额度、拒绝清理、释放再接纳、清理Error显式重试，以及物理unhook失败保留目标、成功重试后释放再安装。ResourceScope本身不自动重试失败清理，失败预算保留，不能宣称失败资源已释放。
- ResourceScope逐项隔离Throwable及报告失败；FeatureController安装Error也回滚并设置FAILED；FeatureContext.report隔离报告器错误。PaymentResources关闭队列使用finally保证继续清理订阅。真实core测试覆盖资源/报告LinkageError、安装AssertionError、FAILED状态及重新启用。
- SDK脚本首跑失败原因：JVM Android数据库替身与生产配置适配器同次编译。现分为官方Android36/API102生产类型编译、测试替身独立编译、JVM回归三阶段；成功不包含旧宿主依赖红包business/RedPacketReflector。首跑失败日志保留runtime-sdk-stage1-initial-failure.log。
- 已核实前次14检查全部返回0，见stage1-final-check-results.json。新增修改后重跑foundation、runtime-sdk、groups、project，实际链式执行均返回0；foundation含19个core入口及平台/配置SDK编译，runtime-sdk包含已有防撤回/艾特等RuntimeHookChecks回归。其余10项为前次批次结果，不能理解为新增框架变更后全部重跑。后续静态差异检查证据另见stage1-continuation-results.json。

仍未闭环，禁止核准第1项或提前提交：

1. Hook真实候选和预算充分性：UI最多列出3领取页各5目标+3详情页各2目标=21候选；另有两个静默回调、两种数据库类的所有匹配写方法、DexFinder多个消息类全部匹配方法。真实类方法及候选合计尚无证据，32目标/32跨组件订阅额度不能认定正常功能足够。后续需真实候选清单、接纳策略与对应验证；不能单纯扩大额度或删候选宣称完成。
2. 根业务仍依赖旧t.mma宿主API，未完整Java/Kotlin联合类型编译；hookAll/PaymentResources/registry同步锁内触发Session同步清理的并发锁顺序仍需专门核查。当前吞异常回归不能代替并发死锁验证。
3. 未知amount_state缺真实旧库或字段定义。继续拒绝未知布局并保留文件，不清库、不猜字段；SQL仅证明已知configuration+amount_markers v1升级与未知布局拒绝，兼容迁移仍阻塞。
4. Android/Binder、CI、微信功能/长期内存与帧耗时仍待验收；禁止把本地专项通过表述为整项、完整移植或实机完成。未运行Gradle、未构建APK、未追踪CI。

## 2026-11-10 续作：State 共享锁与近期内容容量
- 实际核对目标 dev、本地 HEAD 与远程 dev 均为 fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1；历史未提交修改和新增文件全部保留，使用原独立 git-dir。已读取 AGENTS.md、统一规范清单及移植记录。
- BoundedStateMap 新增可选所有者锁，RedPacketState 各表使用 State 自身监视器。直接公开表写入与 State 的跨表登记、失败回滚及关闭互斥，避免直接写入消耗回滚所需容量或覆盖半成品。
- recentContentQueue 的文字留存估算纳入原有单代 8MiB、跨代 16MiB StateCapacity；最多30条不变。新内容先预留净增长，旧内容额度在成功后归还，失败恢复旧额度。检测回滚按反向次序恢复，恢复旧值不增加容量。关闭归还近期内容额度。
- 新增生产 State 回归：公开 senderMap 写入遵守 State 所有者锁；40次登记并清空业务表后，近期30条仍准确占额；关闭归零；已有空内容填充后另一表拒绝时，原内容/发送人及容量均恢复。
- state-shared-lock.log、foundation-shared-lock.log、project-shared-lock.log、source-shared-lock.log 均实际执行 exitCode=0。foundation 包含 core 行为及 SDK 定向编译；State 执行真实 Kotlin State，Android/FeatureContext/rule 为明确替身。git diff --check 通过。一次10秒终端超时导致首跑中断，随后60秒窗口重跑完成，未用中断结果作为通过证据。
- 当前仍是第1项第二步，三步最终核准1/3，六项总清单0/6。未进入第三步，未提交推送，未Gradle/APK，无实机或内存收益结论。剩余：新群 derive 至异步持久提交窗口、跨代总预算，真实 Hook 候选总数及上层 Session 故障回滚；未知 amount_state 布局缺真实样本/结构证据，维持拒绝并保留原库。


## 第二步追加：接纳一致性与 Hook 失败传播
状态：第二步进行中；三步最终核准1/3，迁移总清单0/6。尚未进入第三步，未提交推送。

- PaymentStatRecovery 拆出 enqueue（只接纳、不执行回调）和 dispatch；原 offer 保留接纳后派发语义。新群事件在短锁内完成 revision 更新与恢复条目接纳，拒绝时恢复旧 revision；读取 revision 使用同一短锁，避免其他线程观察未接纳的临时 revision。外部配置提交在解锁后派发。
- 连续相同群/操作/标签的变更直接合并，不再为重复事件新增恢复身份；不同标签和操作保留新 revision。关闭先在相同锁内标记失效，随后释放恢复队列与表。
- 群枚举放入有限恢复操作，宿主枚举抛 RuntimeException 或返回空 API 可有限补试；不保存宿主群对象。事务推导不再调用宿主查询群名，使用事件已提供名称或群 ID。install 本身仍持有同步锁，初始化线程/完整订阅链须后续整体复核。
- 新群扩展回归实际执行生产业务类，验证64个未回执事件占满后拒绝退群仍保留已接纳入群、700次重复事件合并后另一个群仍可接纳、首次群枚举异常后恢复。同步/延迟提交为明确替身，不代表真实异步IPC提交与revision检查之间已原子化。群变更发生在derive之后、持久提交之前的窗口仍需核查。
- 第一版扩展夹具用连续REFUSED制造饱和，触发每条四次尝试耗尽，旧入群无法恢复导致断言失败；日志先于终端返回码确认失败后，改为保留64个未回执操作制造真实饱和。修正后groups-admission.log与groups-step2.log均PASS。不能把先前终端表面exitCode=0作为该次通过证据。
- Hook 注册表在目标/回调预算耗尽、底层安装Exception/Error时标记失败并清空业务分发；PaymentResources组件级32键及清理接纳拒绝同样使注册表失效。总安装器在UI/领取/拆包安装阶段后requireHealthy，失败destroy组件并向上抛出，避免局部catch吞掉预算失败后报告安装成功。
- 业务回调停止不等于物理Hook立即卸载。物理Hook由FeatureContext持有，仍需真实上层安装失败关闭整个Session；unhook失败仍必须保留框架预算。真实候选合计/版本覆盖/上层Session回滚未闭环，不宣称完整Hook链完成。
- PaymentHookChecks 分开覆盖目标上限与回调上限耗尽、底层安装失败、失败后requireHealthy拒绝以及已安装拦截器只放行宿主、不执行部分业务。
- 完整批次等待曾超时导致KeyboardInterrupt，已完成前六项；补跑foundation、SQL、source、project后最终step2-check-results.json九项均0，日志逐项确认。foundation含SDK定向编译，project对21个红包Java仅做解析；新Hooker方法未做完整宿主类型编译。
- 本轮剩余：State公开表并发写入/跨表回滚及recent计额；新群derive到持久提交窗口和跨代总预算；真实Hook候选总数与上层Session回滚；未知amount_state字段/样本仍缺证据。保持未知库拒绝并保留原文件。
- 未运行Gradle，未构建APK，未提交推送，无CI、Android/Binder或微信实机验收及长期内存收益结论。

## 第二步当前现场（优先于下文第一步与历史记录）
状态：已开始并落盘部分改造，尚未完成，三步最终完成1/3、六项总清单0/6；禁止进入第三步或提前提交。
- State：BoundedStateMap新增可选共享StateCapacity权重管理，替换/删除/清空归还额度；登记时保存权重，删除无需重算或全表扫描。单State所有表共享8MiB留存估算，所有State代共享16MiB；字符串最多32768字符，真实规则包括所有文本及回复步骤，步骤每组最多64。公开recentContents改为内部30条队列与同步只读快照，防止外部无限添加；Hooker改为一次读取快照。近期内容额外最多约2MiB文字引用估算，未纳入共享权重。Opaque request对象只估算引用，不代表宿主对象图/JVM堆硬限制。跨表回滚在并发公开表修改下仍需复核。
- 回复：修复RedPacketAutoReply构造器resources未初始化；回复身份512条/1MiB估算，回复链跨代同功能32、全局64及文字同功能2MiB/全局4MiB预算。每链最多64步、单内容32768字符、合计262144字符；关闭/拒绝/完成释放，执行中关闭保留计划额度直至回调退出。移除回复内容、会话与异常消息日志拼接。宿主发送仍依赖旧API，属于后续宿主适配范围，不能称完整运行可用。
- 新群：基线和变更接入PaymentStatRecovery有限补试，64待处理/512历史身份、4次/条，FeatureContext归属关闭。保存有界group revision，旧入群重放遇后续退群不再应用；基线重放跳过已有变更revision的群，避免把已退群重新加回。基线最多512群、持久字符串4096字符（现有Schema边界），超限明确拒绝；不是自动截断或完整大群列表支持。需要进一步核查并发接纳拒绝后revision回滚、重复事件合并、前置宿主枚举异常恢复及同一群更新语义，不能当新群可靠恢复全部闭环。
- Hook：同settings内共享PaymentHookRegistry；已核实RuntimeServices.modify全局64目标、handles全局512/同功能32，失败unhook保留预算。红包registry默认目标64收紧32、总callbacks128；组件每个32 targets/128释放项继续保留。实际各宿主候选合计、饱和时安装失败传播/整体回滚仍待验证，不能只凭注册表测试算总预算闭环。
- 旧数据库阻塞：只找到保留/tmp/PaymentAmountStore.java的configuration+amount_markers已知v1源码（已由第一步升级v2）；目标Git历史无PaymentAmountStore提交，无真实旧DB样本，来源仓库及保留草稿未找到amount_state字段证据。不能猜测旧字段或重建库；未知布局继续拒绝并保留。sql-step2回归只验证已知v1升级和未知布局拒绝，不算amount_state兼容迁移完成。
- 已新增check_payment_reply_runtime.py、check_payment_groups_runtime.py，执行真实业务类但settings/宿主/队列明确替身。局部PASS覆盖回复顺序/去重、32链容量、完成/关闭/队列拒绝释放、发送重入关闭仍占额；新群基线/变更拒绝恢复、丢回执去重、旧入群被退群覆盖和关闭。新群首轮夹具非hb_键被生产PaymentSettingSnapshot拒绝，已修正夹具并执行PASS，不是生产根因。
- state-step2含真实Kotlin State的长文本拒绝、共享字节满额、清空再接纳及原领取状态回归；最新完整重跑已通过9组检查入口（19组core及平台SDK、State、回复、新群、rules SDK、Stats、SQL、来源、项目静态），step2-check-results.json全部exitCode=0，diff --check通过。未知旧布局和Hook总数、上述新群并发边界未闭环，第二步不计完成。
- 历史未提交文件均保留，未Gradle/APK、未提交推送、无CI/实机结果与内存收益结论。


## 第1项剩余范围固定三步（最新状态）
1. 统计与通知基础设施：本轮代码与允许的本地验证完成；Android/Binder、CI及实机待验收。
2. 业务状态与资源：进行中，尚未核准。范围为State/回复总容量、新群重放、未知旧数据库布局兼容和Hook总预算。
3. 第1项整体复核：待推进。核查真实接入、关闭与故障链路，统一静态与SDK定向编译，整理交付证据。
六项总清单仍0/6，第1项仍进行中；三步中的本地代码检查完成1/3，不代表整个迁移完成。当前未提交推送，第二步继续进行中，不进入第三步。

第一步实现与边界：
- 成功/失败计数和金额均有持久哈希身份，标记与配置同事务提交，丢回执可安全有限补试。SQLite版本2保留原文件名和两表，新增payment_epoch，已知v1布局在升级事务中增加元数据；未知旧布局拒绝并保留，兼容实现留第二步。
- 每代存储10万事件，容量满拒绝新事件，已有身份仍可确认；重置/导入同事务替换配置、清标记并换UUID。页面缓存目标256KiB、max_page_count=16384；页数PRAGMA用rawQuery消费返回值，避免Android execSQL对返回行语句报错。页限制不等同数据库/WAL/进程总硬字节上限，已有超大数据库与磁盘实测尚待验收。
- payment-snapshot在ConfigStore同一锁内读取配置与epoch，删除独立payment-epoch初始化端点，消除两次IPC之间重置的混配。客户端首次读取绑定epoch，后续读取遇新epoch拒绝，不把旧恢复操作重新绑定新存储；旧写入由存储拒绝，Provider返回ok=false。新客户端可重新绑定新epoch。真实安装器/配置变更重装仍随整体接入复核，尚不可对外宣称自动恢复。
- 通知与统计每条最多4次尝试，一轮最多4条，轮转公平，最多64轮合并定时唤醒（1秒、2秒、之后4秒）。重复offer不重置次数/轮数，耗尽后不因重复事件无限重启；新身份可重新激活剩余预算。双方64条积压公平重试回归通过。旧文档的仅三轮重放已过时。
- 持久标记只保存已提交身份；未提交统计与通知outbox仍为有界代内存，关闭/进程退出清空。64待处理/512总身份及通知2MiB/单条32768字符限制保留，满额明确拒绝；达到次数后保留待处理直至关闭，不承诺不丢或跨进程可靠投递。旧无counter标记历史无法重建身份，首次新事件保留旧统计值后累加；已显示提示和已进入平台调用仍有无法原子撤销窗口。
- Stats测试首次失败为夹具Kotlin Function命名解析及空集合类型，已修复为显式java.util.function.Function与泛型，实际执行PASS。生产Stats/State配真实Recovery执行拒绝、同sendid、计数/金额丢回执、失败工作任务拒绝、成功抑制与关闭；平台/配置为替身。新增client-step1.log执行生产PaymentConfigClient重置前后读取、旧写拒绝、新实例重开及关闭，Android/Binder为替身。
- foundation-step1.log：19组core回归与真实FeatureContext/平台/配置SDK定向编译；rules-step1.log：生产Stats/State/Settings/通知协调层SDK类型检查，模板/头像域仍为编译替身；sql-step1.log：生产SQL、本地SQLite代表JSON逻辑验证事务回滚、16并发重复、epoch、容量及已知v1升级。不是Android生产SQLite适配器执行验收。
- notifications-step1.log、toast-step1.log、sound-step1.log通过资源故障/并发/预算专项及相应定向编译；source-step1.log通过19来源哈希及4仅包迁移文件核对。project-step1.log已单独重跑完整通过（exitCode=0）；一次终端等待超时中断不作为通过证据。rules-step1与client-step1完成状态已确认，汇总见step1-check-results.json；git diff --check通过。
- 未执行Gradle/APK，未提交推送，未追踪CI，实机验收0。尚无同条件长期内存/帧耗时数据。下一实际位置是第二步，但本轮仅交付第一步。

以下为历史记录，遇到数据库v1/无版本迁移/独立epoch IPC/重复事件重置重试/三轮总重放等描述，以本段为准。
- 最新持久幂等计数：PaymentConfiguration新增recordCounter，经ManagedPaymentConfiguration串行operation、PaymentConfigClient与受限ConfigProvider payment-counter到ConfigStore/PaymentAmountStore。成功/失败计数与43字符事件哈希标记同一SQLite事务提交；重复标记返回已确认，不重复加一。沿现有configuration/amount_markers布局，无新增表或版本迁移，金额原路径保留。配置通知仍在ConfigStore锁外。
- PaymentStatistics.eventIdentity显式区分success/failure/amount域，内部保留sendid优先身份；同sendid不同URL共享计数事件，成功与失败互不串标记。Stats普通计数已改走该幂等接口并允许FAILED补试，覆盖提交后丢回包。原generic事务UNKNOWN分类继续保留，非幂等业务不会因此盲重发。
- foundation-counter-atomic.log通过19组core及真实平台/配置SDK。新增事件域/同sendid回归；PaymentStatRecoveryChecks使用生产Recovery+Transactions并以持久Set替身模拟提交后抛错，重试仍只计一次，非真实SQLite执行。sql-counter-atomic.log用生产SQL和本地SQLite代表JSON验证计数标记/配置回滚、回包丢失后重新打开去重及16次并发重复仅提交一次；Python载荷逻辑不是生产Android适配器行为验收。
- rules-counter-atomic.log生产Stats/State/Settings/FeatureContext和协调层SDK类型检查通过，仅模板/头像域编译替身。project-counter-atomic.log项目静态/纯Java和21个红包Java解析完整通过；check_logging明确SQLite拒绝替身仅补接口未伪造数据库通过。source-counter-atomic.log通过19来源核对，diff --check通过。未Gradle/APK、未提交推送、CI与实机未验收；仍第1项0/6。
- 下一实际位置：统计事件标记共用amount_markers的磁盘容量边界、import/reset清标记后在途旧事件语义、旧版本无counter标记的计数兼容、真实Stats故障行为回归及成功状态接纳与持久标记一致性。已提交事件可跨进程安全确认，但尚未提交事件没有持久outbox，进程退出/满额拒绝仍可能漏计。旧数据库amount_state布局尚未迁移；随后State/回复总容量、新群重放与Hook总预算未闭环。不得把本次幂等提交局部通过称统计全部恢复或第1项完成。
- 最新统计有限恢复：新增生产core PaymentStatRecovery并由Stats接入，FeatureContext归属关闭；普通成功/失败计数明确REFUSED/CONFLICT允许补试，金额沿原有SQLite身份幂等路径允许FAILED补试。COMMITTED/UNCHANGED释放操作引用且保留固定43字符哈希去重身份；重复/旧回执只确认一次。每代最多512身份、64待处理，原始key最大8192字符，金额/失败查询捕获有界字符串；不是跨代进程硬内存上限。
- 补试复用归属PaymentMainQueue同key合并，1/2/4秒三轮，每轮最多4操作，结束无轮询；新事件重新激活。成功/失败业务去重仍由State保持，统计重试不重新触发回复。失败统计含关闭通知时的专用事件，已改成先登记恢复操作再投递成功查询；查询任务拒绝不再因旧stat标记直接失去重试机会。失败状态查询/事务异常保守归类FAILED；查询发生于写入前的可安全重试细分仍待做。
- 跨进程计数结果不明不可盲重试：PaymentConfigClient空reply改UNKNOWN，ManagedPaymentConfiguration映射FAILED；非幂等计数FAILED释放操作但保留uncertain身份、停止自动重发。当前缺少持久化计数事件身份与提交结果对账，因此仍可能漏计，不宣称统计完整可靠恢复。关闭/进程退出仍丢失本代待处理与uncertain记录；容量拒绝没有持久备份。
- foundation-stat-recovery.log通过19组core及真实平台/配置SDK编译；新增PaymentStatRecoveryChecks实际登记并执行，覆盖拒绝/冲突、三轮间隔与停止、计数不明不重加、金额幂等重试、迟到/重复回执、关闭和64/512容量。最初脚本替换未命中导致新测试仅编译未执行，已核对并修正登记，最终日志含新增独立PASS。rules-stat-recovery.log生产Stats/State/Settings/FeatureContext及通知协调层SDK类型检查通过，仅模板/头像域编译替身；非完整宿主联合验证。
- source-stat-recovery.log通过19来源核对；project-stat-recovery.log前台批量命令30秒超时后已后台完整重跑，exitCode=0，项目静态/纯Java与21个红包Java语法解析通过。diff --check通过。未Gradle/APK、未提交推送、CI及实机未验收；仍第1项进行中0/6。
- 下一实际位置：统计持久幂等身份/不明结果对账及写入前失败细分，审查Stats对同sendid不同URL/业务标记拒绝时的计数接纳语义与真实Stats故障行为回归；随后State/回复总容量、新群重放、数据库旧布局及Hook总预算。通知在途失败显示顺序与积压重放仍未整体核准，不计完成。
- 最新通知补发/抑制续作：失败通知的原始模板、会话与URL先进入有界outbox，再由工作任务查询成功记录、格式化联系人和提交提示。前置任务拒绝或查询异常会返回失败回执并保留原条目；模板联系人查询留在工作线程。成功通知入口先suppress对应failed:URL，释放待发正文、保留小型去重标记，旧回执按Entry身份拒绝；轮转时重新核对身份，防止并发suppression被旧Entry覆盖。
- Completion新增有效性检查，失败查询任务、Toast显示前及系统通知构建/发布前核对。覆盖尚未开始/排队中的抑制；已进入平台调用仍有不可原子撤销窗口，当前没有撤回已显示失败提示，不宣称强一致显示顺序。
- outbox新增可选Wakeup，生产复用FeatureContext归属PaymentMainQueue同key合并，一轮最多4条，1/2/4秒最多3轮一次性自动补发；新通知事件可重新激活额度。无无限重试或常驻轮询，关闭时归属队列取消。调度拒绝/自动次数耗尽后仍保留记录等后续事件，非持久可靠投递保证。三轮最多尝试12条，64条积压可能仍需后续事件。
- foundation-suppression-resume.log通过18组core及真实平台SDK；增加抑制后迟到回执、先抑制后重复事件、待发容量释放、定时三轮/间隔/停止/关闭与调度拒绝回归。toast-suppression-resume.log覆盖真实Toast所有者与明确平台/队列替身，含排队提示抑制；rules-suppression-resume.log真实协调层/Notifier/Settings/State/Stats/FeatureContext SDK类型检查通过，仅模板/头像域为编译替身。project-suppression-resume.log和source-suppression-resume.log分别通过项目检查及19来源核对。一次前台合并编译因30秒工具超时中断，已改后台重跑并读取exitCode=0，不能把中断日志作为PASS。
- 仍第1项进行中0/6，未提交推送、未Gradle/APK、无CI/实机结果。空URL失败通知保留原talker+reason去重key并纳入文本预算；下一处需核查统计专用事件任务拒绝恢复、在途失败显示顺序及重放总量；随后State/回复总容量、统计恢复、新群、数据库兼容与Hook预算仍未闭环。
- 通知投递回执续作：新增生产core PaymentNoticeDelivery并接入NotificationCenter；领取成功/失败通知不再提前写state已通知标记。系统notify实际返回和Toast.show实际返回分别确认，部分成功只补发未成功渠道；旧尝试重复回执不能确认新尝试。Notifier拒绝、权限/频道关闭、预算拒绝、头像异常等返回失败后保留已接纳条目。
- 待投递64条、全部去重记录512条、文本估算2MiB、单通知32768字符、key8192字符；满额明确拒绝且不淘汰既有记录。成功后释放正文仅保留去重key，FeatureContext登记关闭清空。每次事件最多4条补发，轮转公平，无定时器或轮询。范围仅当前代内存，不是持久投递保证或进程硬内存上限。
- 当前重放局限明确保留：仅后续通知事件或显式replay触发，无后续事件不会自动恢复；失败通知在前置统计查询任务被拒绝/查询异常时还没有进入此outbox；新事件在outbox满额拒绝后未持久保留。完整可靠重放尚未完成，不能把本次代码描述为全部通知不丢或第1项闭环。
- foundation-delivery-resume.log通过18组core及真实FeatureContext平台SDK编译；PaymentNoticeChecks覆盖部分成功/失败渠道重放、重复与迟到回执、关闭、64/512/字节容量、轮转和40轮8线程同key接纳。toast-delivery-resume.log另覆盖实际Toast所有者成功/关闭/显示与取消同时故障下的一次回执，平台/队列是测试替身。
- rules-delivery-resume.log增加生产NotificationCenter/Notifier与真实Settings/State/Stats/FeatureContext的SDK类型检查；仅TemplateFormatter及头像域用明确编译替身，不是完整宿主联合验证。sound-delivery-resume.log原声音回归与Notifier SDK编译通过；project-delivery-resume.log、source-delivery-resume.log项目检查及19来源核对通过。diff --check通过；未Gradle/APK、未提交推送，CI与实机待验收。
- 下一实际位置仍第1项：补足上述重放缺口与失败转成功抑制，再审查State/回复总容量、统计失败恢复、新群重放、旧数据库兼容和Hook总预算。清单仍0/6，历史修改全部保留。
- 通知最新续作：PaymentNotificationResources已接入Notifier。通知与点击PendingIntent共同计额（全局32、同功能跨代16），使用专属通知tag与不重复请求码，避免点击extras串到其他会话；新通知接纳时核对已清除通知并释放点击句柄。达到容量明确拒绝，不淘汰仍显示的通知。
- 发布条目先登记所有权，平台notify已提交后抛错也尝试取消；Notifier在finally统一finish，覆盖头像读取异常、旧代中途返回及正常发布。发布中close由原工作任务收尾；通知/PendingIntent取消逐项隔离，失败保持预算，显式再次close可重试。
- 关闭只调度后台清理：专用有界SharedTasks域1线程/8队列/8所有者，单适配器最多1清理任务，15秒空闲退线程。不会在主线程调用NotificationManager取消或等待任务。失败清理与被拒绝任务不释放平台资源预算；不轮询。清理域独立于已失效的FeatureContext业务任务，但适配器本身已登记FeatureContext所有权。
- 修复系统通知快照竞态：先占用本次候选条目再查询Android活跃通知，查询期间刚完成的新发布不会被旧快照误取消。已关闭适配器直接拒绝接纳，不再查询平台。
- notifications-resume.log执行真实所有者、ResourceBudget、SharedTasks和TaskOwner，Android与FeatureContext为明确测试替身；通过40轮发布/关闭并发、平台发布后抛错、两类取消故障、旧快照竞态、用户清除复用、跨代容量、主线程拒绝、清理域满后拒绝与再次关闭恢复。不是Android通知栏/点击或Binder实机验收。
- sound-notification-resume.log真实Notifier及全部相关队列/适配器SDK编译通过（FeatureContext与未迁移头像域是编译替身）；foundation-notification-resume.log另通过17组core及真实FeatureContext平台SDK定向编译，project-notification-resume.log项目静态/纯Java和21个红包Java语法解析通过，source-notification-resume.log核对19来源通过。未运行Gradle/APK、未提交推送，CI与实机未验收。
- 下一步仍在第1项：通知接纳失败/预算拒绝后的业务去重及可靠重放、State与回复总容量、统计失败恢复、新群重放、数据库兼容及Hook总预算。上述平台句柄专项完成源码/本地回归不等于第1项完成，迁移清单仍0/6。
- 用户取消TTS语音播报及“开启假红包”“领取假红包”。前者的组件、调用、设置及规则字段已删除；后两项的FakePacket Hook/Compat、Settings与统一Schema键、数据库群ID修正、静默领取的群名候选和URL改写分支，以及仅供其使用的PaymentGroupCorrections实现与测试已删除。正常普通红包与Union领取、铃声、振动、Toast和系统通知保留。
- 迁移活动范围19个来源文件、57项原设置；三项取消范围的来源和哈希均在source-manifest.json/excluded_by_user留痕。取消项不计作已实现；迁移清单仍0/6。
- source-no-fake.log、rules-no-fake.log、foundation-no-fake.log、project-no-fake.log均已完成并通过：来源范围核对、规则与Parser SDK定向编译、17组基础回归和项目规定静态/纯Java检查。生产源码已检索无假红包实现或设置引用；diff --check通过。未运行Gradle、未构建APK、未提交推送，无实机验收。
- 当前继续第1项铃声/通知资源适配、状态与回复容量、统计失败恢复、新群失败重放、数据库兼容及Hook总预算；下方TTS/假红包实现描述和待办均为历史记录，不代表当前范围或现状。
- 最新铃声改造覆盖此前锁内play方案：新增PaymentSoundResources，加载交给共享工作任务，play/stop在主线程串行，业务锁内无平台调用。跨代静态预算全局8/单功能4；1200ms单调时钟防抖、3500ms停止。未退出的加载/停止失败保留预算；清理投递拒绝可再次close重试，无轮询。Notifier已改为调用适配器。
- sound-resume.log：执行真实适配器和ResourceBudget，覆盖40轮加载中关闭并发、关闭前/播放重入关闭、加载/播放/停止异常、业务/清理队列拒绝、释放重试、容量和跨代占额。Android平台、FeatureContext与业务队列为明确测试替身；另真实Notifier/队列SDK编译通过（头像域和FeatureContext为编译替身）。foundation-sound-resume.log另通过17组core及使用真实FeatureContext的平台/配置SDK编译。不是Android/R8构建或实机验收。
- Notifier系统通知构建与头像读取移到FeatureContext共享工作线程；捕获字符串总量32768字符上限，超限拒绝不截断，发送前检查代有效性。共享线程2、排队32、单功能任务4的现有预算继续适用；通知/PendingIntent/Toast的最终所有权、关闭竞态与投递拒绝后重放仍待闭环。
- project-sound-resume.log、source-sound-resume.log分别通过项目静态/纯Java检查与19来源核对；不等于全部宿主业务联合编译。
- PaymentToastResources已接入Notifier：全局32/单功能4个待显示或活动句柄，单条8192字符上限；主线程显示与取消，3500ms一次性清理，关闭取消排队与显示内容；取消/清理投递失败保留预算并允许显式关闭重试，无轮询。toast-resume.log真实适配器JVM回归通过（平台/主队列为测试替身），覆盖排队/显示/重入关闭、异常、两类队列拒绝、重试释放及跨代容量。平台SDK定向编译通过。
- 清理历史SilentHandler中残缺的Logger接口及已无用途的构造参数，并同步Hooker调用。新增check_payment_java_syntax.py，用javac解析全部20个红包相关Java文件，已通过并纳入check_project.py。语法解析不进行类型解析，不等于宿主业务联合编译。
- 最新项目和基础检查已读取最终PASS；最终sound-resume.log与toast-resume.log均通过。新增适配器仍无Android实机结果。通知/PendingIntent句柄关闭及容量、通知提交与销毁竞态、失败通知/统计可靠恢复尚未完成；仍第1项进行中、0/6，保留全部历史修改，未提交推送。
- 本次续作核实 dev/基准和远程仍为 fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1；独立git-dir diff --check通过，保留全部历史未提交文件。
- PaymentRequestInfo 使用固定11字段不可变对象，单字段8192字符、content32768字符、总49152字符；不截断业务文本，超限明确拒绝。State包信息和收包关联各有2MiB文本估算预算及512条上限；这是本代文本保留估算，不包含宿主请求内部对象、非静默状态和平台内存，尚非跨代进程硬内存上限。
- State封闭收包请求表和拆包对象表、包信息对外只读；按对象身份而非equals匹配响应。收包转拆包同锁接纳，清理兄弟请求；重试清理旧关联并保留处理中占位，仅允许已登记次数的重试；拆包重试次数原子领取。成功释放请求、重试状态但保留回复模板所需检测内容。其他公开状态表尚未封闭。
- SilentHandler移除HashMap及其副本，使用真实State接口；任务拒绝/业务异常清理四类超时重试，失败通知隔离异常，统计回调失败不阻断成功通知。移除本组件常规日志及内容/URL/异常消息拼接。宿主业务尚未完整联合编译，发包/回调与关闭竞态仍需核查，不能称链路全部完成。
- state-request-resume.log通过：真实State/BoundedStateMap/PaymentRequestInfo JVM执行及Java调用Kotlin接口编译；覆盖同equals请求独立关联、兄弟/旧响应拒绝、完成释放与保留检测内容、字段及两类字节容量拒绝/释放复用、40轮8线程只接纳一个收包重试、40轮关闭竞态及失效代拒绝。Android/FeatureContext/EffectiveRule仍为明确测试替身，Java接口编译不是SilentHandler整体编译。
- rules-request-resume.log通过实际规则/State/Filter等6个Kotlin文件SDK定向编译；不含模板宿主依赖和完整领取业务。foundation-request-resume.log通过18组core及平台/配置SDK编译（此前记录，后续State改动由上述State/规则检查覆盖）。
- TemplateFormatter和WishSender接入真实settings.featureContext，失效代返回前拒绝；错误不再输出任意异常消息或祝福内容。source-request-resume.log核对22来源哈希、4个未改文件，模板精确允许生命周期/脱敏变化，祝福模板选择及响应读取函数逐字核对。二者仍依赖旧宿主，未完成真实宿主联合编译。
- guard-request-resume.log已通过全部业务资源守卫；project-request-resume.log已读取完整结束，项目规定静态及纯Java检查通过（含内容视图/宿主Session替身回归）。全项目检查未编译所有宿主依赖红包业务，也不等于第1项闭环。
- 当前实际下一步：继续铃声/通知专用适配、状态/回复总容量、统计失败恢复和新群重放、数据库兼容及真实Hook总预算。保持第1项进行中、0/6，未提交推送，未运行Gradle/APK、未追踪CI、无新版实机结果。

以下为此前续作记录：
- 本轮核实 dev / fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1，保留全部历史工作区；读取最新来源核对日志确认通过。
- RedPacketState 的 markDetected 对 content/sender/talker 写入失败恢复旧值；markProcessed 在URL表拒绝时撤销本次sendid，先检查已有URL避免额外标记；close与这些方法同步，closed及失效代拒绝迟到标记。公开表仍可直接变更，不能视为所有调用已具备原子性。
- 新增 beginSilentReceive 将请求信息、重试次数、receiving标记同锁接纳，失败回滚并恢复之前重试记录；SilentHandler在完整准备请求信息后调用该入口。sendReceiveRequest使用finally移除发送失败/抛错的请求关联。后续异常清理、重试代隔离、宿主请求残留及完成释放仍未闭环。
- 新增 scripts/check_payment_state.py，实际编译执行生产State和BoundedStateMap，Android TextUtils / FeatureContext / EffectiveRule为明确测试替身；覆盖检测及处理标记拒绝回滚、静默三表接纳拒绝回滚、身份去重、重复关闭、40轮写入/关闭竞态、失效代拒绝。state-resume.log已读取通过；不是生产FeatureContext或宿主联合验证。
- rules-state-resume.log：当前State等6个Kotlin文件及Parser/FakePacketCompat SDK定向编译通过；一次工具等待超时造成中断后已重新完成并读PASS。source-state-resume.log来源核对通过。project-state-resume.log仍失败于SilentHandler unbounded cache，未放宽守卫。
- ConfigStore 分离 readLocked/writeLocked，全部提交通知移至磁盘锁外；重复金额返回已提交而不重复通知；持久化入口拒绝主线程。现有 SettingsModel 调用已核对在工作线程。
- check_logging.py 更新为可执行真实 ConfigStore AtomicFile 路径的 JVM 行为回归，覆盖工作线程限制、观察者跨线程重入、一次提交一次通知、失败写入无通知及原日志/备份恢复。金额 SQLite 分支在该套件使用明确拒绝访问的测试替身，不能算 Android/SQLite 行为验证。
- PaymentAmountStore 增加 onOpen 只读结构探测；未知同名v1格式拒绝操作并保留原文件，不做猜测迁移。旧 amount_state 字段证据仍缺失，兼容迁移未完成。SQL回归增加三种不兼容布局及文件字节不变检查。
- PaymentUiResources 在平台注册前登记归属；回滚失败保留记录，布局/attach清理逐项隔离；失败关闭可再次显式重试，重复清理投递合并，注册重入关闭延后至注册退出。监听回调检查代有效性，阻止关闭到实际detach之间的迟到调用。
- 新增 check_payment_ui.py，执行真实适配器和真实 ResourceBudget，平台/FeatureContext使用明确测试替身。覆盖注册/替换、View脱离、observer替换、32/128容量、线程拒绝、平台调用中途失败、关闭注册竞态、同线程重入、跨代占额、清理拒绝和再次关闭恢复；不是Android实机验证。
- 审查四个组件入口后统一命名 install；底层仍使用 PaymentResources/FeatureContext，没有修改守卫放行原始Hook。新群两字段原子补丁改为不可变Map，失败可靠重放仍未完成。
- RuleResolver 和 Filter 增加真实失效代拒绝；来源核对精确允许这两处守卫变化，其他规则保持比对。规则SDK定向编译加入实际Filter。

最新证据文件：
- foundation-config-resume.log：18组core与平台/配置SDK定向编译；以日志完整结束行为准。
- config-behavior-resume.log：配置与日志JVM行为回归通过。
- ui-resume.log：UI适配器JVM故障回归通过。
- sql-config-resume.log：本地SQLite事务与不兼容布局保留通过。
- rules-config-resume.log：实际配置/规则/过滤器SDK定向编译通过。
- source-config-resume.log：22来源哈希、5个仅包迁移文件通过，另精确校验RuleConfig/Filter失效代守卫。
- project-config-resume.log：Parser/Reflector静态工具已移至host/payment，并同步所有引用、来源清单及定向编译；未引入虚假FeatureContext。全项目仍失败，目前停在RedPacketSilentHandler的HashMap（请求信息与副本），下一步须审查字段/字节预算及多表原子接纳。Reflector仍依赖旧KavaReflector，不纳入不依赖宿主的SDK编译，真实替换留在第2项。
- 最新foundation定向编译覆盖新增迁移后的Parser；rules定向编译覆盖6个Kotlin文件（增加Filter）。UI最新回归包含迟到监听、失败重试、清理合并及同线程重入关闭。

仍为第1项进行中、0/6，未提交推送。下一实际工作点：SilentHandler固定请求字段及字节预算、请求残留和重试状态清理，封闭State公开多表直接写入，继续TTS/通知专用适配、状态与回复容量、统计和新群失败恢复及Hook总预算。数据库迁移、Android平台执行、完整业务联合编译和实机性能仍未闭环。

此前落盘：
- PaymentHookRegistry：同一代同一目标一个 modifying Hook，按注册顺序调度 before/after；组件关闭移除订阅，不提前释放物理 Hook。64目标/128订阅是适配器上限，实际仍受 RuntimeServices 单功能32句柄等更低预算约束，尚未最终核准总量。
- PaymentResources 使用 (方法,模式) 去重，全部现有组件共用 Settings 的 registry，避免 before/after互相跳过以及多个组件争抢同一修改目标。外部功能修改冲突仍由 RuntimeServices 显式拒绝。
- FakePacketCompat 改为 Settings 内共享代实例；核心 PaymentGroupCorrections 将两种编码作为一个20槽修正记录，共同更新/退出，关闭清空。纯函数继续静态。来源本来采用近期淘汰窗口，本次仍不是持久去重，未宣称长期修正保真已经验收。
- FakePacketHook 最近防重改用 RecentEventWindow，单调时钟、原子窗口，满时不停止新事件处理，组件关闭清空。窗口饱和时不保留新key，因此极端突发防重复能力仍需行为核准。
- PaymentUiResources 接管布局监听和弱点击记录，主线程注册/移除、View脱离移除、业务代失效后独立投递清理，清理未实际成功不退还跨代预算。UI组件移除三张WeakHashMap和工作线程inline清理。尚无Android行为回归，点击/监听容量拒绝策略仍待保真核准。
- 纯 PaymentTemplateTimeFormatter 从业务包移到 host/payment；未增加虚假 FeatureContext 字符串或放宽守卫，来源清单跟随真实路径。
- 补专用 operation 与普通事务串行、容量拒绝、关闭在途和提交后刷新失败回归。

本地证据：
- foundation-resume.log：18组 core 回归及6个平台Java适配器、5个配置文件SDK定向编译通过。含共享Hook、近期窗口、成对修正、新operation回归。未编译所有红包业务。
- rules-resume.log：实际 Parser、FakePacketCompat Java 与5个Kotlin文件SDK定向编译通过。
- source-resume.log：22个来源哈希、7个只作包迁移文件一致性通过。
- project-resume.log：失败于 RedPacketHooker 的 raw hooks/runtime 守卫。时间格式工具原守卫问题已移至纯工具目录解决；全项目仍未通过。
- git diff --check 通过。未运行Gradle/APK构建、未追踪CI、无实机结果。

下次仍只推进第1项：
1. UI适配器关闭/注册竞态、异常预算和容量保真行为回归；当前业务UI文件未完整联合编译。
2. TTS引擎内部QUEUE_ADD无界、初始化/关闭竞态、锁内调用、异步shutdown专用适配。
3. 铃声获取主线程、play/destroy竞态、通知/PendingIntent/Toast容量和关闭。
4. State表和回复512容量后停止、多表半写、旧宿主对象释放、字节/步骤预算。
5. 成功统计失败永久漏计、新群失败可靠重放；SQLite同名v1旧amount_state兼容、ConfigStore锁内notify及迁移失败保留。
6. 旧日志字符串和任务依赖清理、全项目守卫、实际Hook总预算；最新通知/回复/UI等仍依赖t.mma宿主，未完整联合编译。真实宿主实现为第2项，不能用stub伪造通过。

没有完成第1项，也没有开始第2项。不按局部通过宣称整体百分比。

## 本次资源预留与交接
Hook创建改为Session.acquire先预留清理名额；组件订阅同样先预留，满额不调用安装器。新增容量拒绝100次、创建途中close、清理在途计数回归。foundation/runtime-sdk/ui已确认实际0；其余以step02-reservation-results.json最终返回码为准。旧own后置接管仍保留，不声称所有平台资源已完成预留迁移。第二项保留最终核准，当前1/10、原0/6，可开始第三项；未提交推送，未Gradle/APK，无实机验收。
