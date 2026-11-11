> 联系人名单更新（1.0.28/37）：黑白名单与模板选择器接入按账号完整磁盘快照、连接预热及有界keyset分页，失败保留旧名单；同批17组本地检查通过，Android/R8与重启实际时延待验收。见[联系人说明](CONTACT_DIRECTORY.md)及[证据](evidence/contact-directory/REVIEW.md)。下文旧缓存和移植阶段状态为历史，不替代本项验收。

> 1.0.26 用户界面调整：已移除祝福语发送、随机祝福语和配套配置/发送器，兼容旧配置及备份；“已开启功能”改为三列等宽布局。本次代码与本地验证 2/2，证据见 [设置精简与布局记录](evidence/settings-ui-1.0.26/REVIEW.md)。新版实机和 Android/R8 待验收，原红包整体清单仍为 2/3。下文原阶段描述保留为历史。

> 最新第三项状态：第1、2项已完成，清单2/3。第3项源码复核与22组本地检查通过，补充UI/规则/SQL检查通过，统一交付记录见docs/evidence/auto-redpacket/STEP3_DELIVERY.md；实机及Android/R8待验收。下文旧编号仅作历史。
 > 用户最新执行依据：已改为[三项顺序清单与续接任务](evidence/auto-redpacket/RESUME_THREE_ITEMS.md)。严格1→2→3，每项全部完成才停止报告，局部通过不得结束；旧十项/六阶段编号及下文进度仅保留为历史。当前新第1项进行中，0/3。

> 终端续作：群重扫覆盖旧待提交insert后，同群再次insert被旧revision去重的缺陷已用生产类回归复现并修复；去重仅适用于尚未被重扫水位覆盖的revision。新增回归先失败，修复后群专项、联合SDK类型检查与独立同HEAD基准diff检查均返回0，见terminal-rejoin-results.json。compat原生SQL仍未实现：Statement.mDB为core.Database，getHandle每次创建Java包装，不能按包装对象身份模拟原生连接事务；证据见terminal-compat-native-review.json。第03项保持未核准，1/10、0/6，未进入04，未提交推送，无APK/实机验收。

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

> 最新：第三项已开始，首批账户/群/消息适配落盘，九入口本地检查通过。本项尚未核准，1/10、原六阶段0/6。详见 docs/evidence/auto-redpacket/STEP03_HOST_ADAPTATION.md。未提交推送。

## 最新事务续作（优先于后文历史描述）

第03项继续进行，固定清单核准1/10，原六阶段0/6。未进入04，未提交推送。

- 真实模板已接入共享PaymentDirectory；群昵称已补宿主、roomdata、对齐displayname、联系人回退；根UI成功与通知/回复目录查询改走worker，根及AutoReply真实联合SDK类型检查已通过。发送/头像仍有明确替身，不能算完整宿主适配。
- 数据库实际覆盖旧WCDB、独立compat和Android各三个精确写入口。新增旧WCDB/compat endTransaction前后观察，依据原生事务栈markedSuccessful/childFailed、根层成功返回延后账户/群事件；回滚丢弃，嵌套不提前派发，监听器异常无成功after派发。
- 新PaymentCommitBuffer单组件最多16事务/256事件，关闭清空；失败end残留在同线程同数据库下一事务或关闭时移除，覆盖旧WCDB事务对象池复用。容量拒绝使当前红包安装代失效。全局/跨代与正式Session额度仍待02/08核准，不能宣称资源闭环。
- 当前清单31个物理目标、33个前后订阅（14UI+9写+2事务+2消息+4scene）；29/30为历史阶段。Android仅SDK声明证据，设备实现未验。
- 最新DB真实生产类替身回归、commit缓冲容量/关闭、directory账户信号合并、groups恢复与关闭、source来源比对、联合SDK检查均实际返回0；完整记录step03-compat-commit-results.json，事务原生smali哈希见step03-transaction-smali.json。曾漏命令参数及新源文件编译集合导致的失败保留在结果中，后续补齐重跑通过。

当前剩余（本项不能核准）：Android事务路径；消息兜底仍即时处理，需不可变有界快照并核对主/兜底联合去重；原生SQL COMMIT/ROLLBACK和yield路径需审查；账户DB身份替换隔离与新账户恢复；rowid/组合where完整事件；根安装关闭并发；commit缓冲全局/跨代额度、异常立即释放及长期流畅度/内存证据。新群known配置4096字符限制仍挂第06，正式安装恢复挂第08。未运行Gradle、未构建APK、CI与实机均未验收。


> 当前10项清单：第01项静默领取源码与本地业务回归完成，1/10；可开始第02项。原六阶段仍0/6。详细证据以RESUME_RESOURCE_STATUS.md顶部及step01-results.json为准，下文为历史记录。未提交推送、未Gradle/APK、未实机验收。

## 第二步追加：接纳一致性与 Hook 失败传播

最新续作：第1项整体复核已开始；14入口检查通过，新增SDK生产/测试分阶段编译和运行时预算回归通过。仍有真实Hook候选/并发锁顺序、根业务联合类型检查、未知旧库结构阻塞，清单0/6，未提交推送。详细状态以[续接记录](evidence/auto-redpacket/RESUME_RESOURCE_STATUS.md)首节为准。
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

# 自动抢红包移植记录
第二步已开始，State/回复容量、新群有限重放已有代码与局部回归；旧amount_state布局缺真实结构证据，Hook总量及故障闭环待核准，第二步尚未完成。详见最新续接现场。
最新三步进度：第1项剩余范围已固定拆为统计/通知基础设施、业务状态/资源、整体复核。第一步源码与本地专项已落实，最终检查证据见续接记录；后两步待推进，总清单仍0/6。统计采用SQLite v2 epoch与10万事件上限，客户端原子读取配置/token；重复事件不再重置补试次数。下方旧实现描述仅供历史追溯。

用户最新范围调整：取消 TTS 语音播报及“开启假红包”“领取假红包”。相关组件、Hook、设置、统一 Schema 字段和领取分支已删除；活动来源范围调整为19个文件、57项原设置，排除的来源哈希保留在 source-manifest.json 的 excluded_by_user 中供追溯。正常红包领取、铃声、振动、Toast与系统通知继续保留。下文历史统计及取消项待办不代表当前范围。红包仍处于第1项，清单0/6。

最新续接状态以 [第1项现场与验证证据](evidence/auto-redpacket/RESUME_RESOURCE_STATUS.md) 为准。以下历史段落含未更新的统计接入和验证数量描述，不作为当前完成依据。当前第1项进行中、0/6，未提交推送。

状态：进行中，尚不可用。用户最新授权：全部适配与本地检查完成后统一提交推送；当前不提前提交。来源仓库仅作只读参考。

来源基准为 pl dev `678d1bf887926c077eceacdd17f0989f3bd402dc`，目标基准为 Nice dev `fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1`。原 Nice Git 对象仍不可读，差异核对使用 `/root/workspaces/nice-redpacket-baseline/.git` 配合原工作树，未修复或替换原 Git 数据。

## 已落盘

- 22 个 payment 业务文件及来源 SHA256 清单；领取、过滤、规则模板、回复、通知相关业务均保留在移植范围。
- `KeyedCallbacks`：有界同键替换回调，拒绝回滚、取消捕获释放、旧代失效；运行中回调直到实际退出才释放预算。无私有线程或轮询。
- `PaymentMainQueue`：Android 主线程专用适配，经 FeatureContext 归属；共享上限 256、单功能 128、最多 8 个所有者；旧代在途任务继续占额。
- `PaymentResources`：通过 FeatureContext 的 before/after 接入原生 API102；每组件最多 32 个 Hook、128 个释放项。Hook 的物理释放仍归属整个功能代，组件提前 close 只使业务回调失效。当前根组件和子组件合计预算尚未整体核准。
- AddMsg、数据库兜底、静默收拆响应、领取页面和伪红包回调已改为原生调用形式；自动回复与根组件构造已传递 FeatureContext。这些业务文件尚未通过完整 Java/Kotlin 联合编译。
- 61 项原设置的类型定义、presence 元数据和不可变配置快照；保留原代码区分“未设置”和“明确为空”的回退语义。尚未注册 FeatureDefinitions，未对外显示入口。
- RedPacketSettings 改为配置边界读取；新进群写入改为配置边界。`PaymentConfiguration` 已有 ManagedPaymentConfiguration 实现和提交回执，尚未接入真实安装器；新群写入业务已改为事务派生，完整宿主联合编译和行为一致性仍待核对。

## 配置事务续作
- presence 已拆为可备份的 `auto_redpacket.present` 与不备份的 `auto_redpacket.runtime_present`。本地往返保留统计和已知群的显式值，备份往返排除这些值及其 presence；错策略、未知 key、错误类型与尾随空项均拒绝。
- 新增 `PaymentConfigMutation`：以源设置的旧值（null 表示未设置）检测冲突，在当前配置上合并，保留无关新设置；空值与未设置严格区分。调用方必须基于最新结果重新计算，禁止重试旧的群绑定整表。
- 新增受原 caller 校验保护的 `payment-update` Provider 端点，仅接受六个统计、已知群和绑定字段；不允许宿主修改总开关、模板等用户设置。配置进程在同一锁中读取、比较、合并、AtomicFile 提交，并明确返回冲突。Schema 尚未注册时拒绝写入。
- 新增 `PaymentConfigClient` 工作线程客户端，区分提交、冲突、拒绝与旧代关闭；主线程拒绝 IPC，返回结果前检查生命周期。已经进入 Binder 的提交不能撤销，这个边界仍需业务正确处理。
- 新增 `PaymentTransactions` 和 `ManagedPaymentConfiguration`：每代最多 32 个排队/运行事务，共享 FeatureContext 工作线程，串行读取最新值、派生改动、比较后提交，冲突最多重算一次。61 项读取依赖也参与比较，防止保护开关/默认模板同时变化时仍提交旧决策。关闭清空未运行任务，进行中的 IPC 直到退出继续占额；不把写后刷新失败误报成写入失败。
- 新群业务将“已知群 + 自动禁抢绑定”改为同一个原子配置提交；基线只在实际提交或无需修改后确认，保留已有绑定、群名回退和默认模板选择。失败/容量拒绝只报告脱敏阶段，尚未实现失败事件可靠重放，不得认为整个新群保护已经验收。
- **尚未接通**：真实安装器调用 ManagedPaymentConfiguration、统计原子增量和金额持久去重、配置变化导致重新安装时的业务影响，以及 Binder/磁盘与宿主事件真实运行。统计类依旧保留旧存储，未宣称迁移完成。新群组件仍依赖旧宿主 API，没有通过完整业务联合编译。

## 统计持久化续作（尚未接入业务）
- 核实中断时 `PaymentStatisticsChecks` 已完整落盘。移除会在 90 条后停止金额累计的字符串账本草案；不将该限制作为移植结果。
- `PaymentStatistics` 仅保留原计数增量与 sendid/sendId 优先、原 URL 回退的 SHA256 身份生成；保留未解码参数及 Java int 算术语义，不保存原 URL。
- 新增配置进程内部 `PaymentAmountStore`：SQLite 主键索引持久保存摘要，标记和累计金额在同一事务内提交；不全表读取、不在宿主缓存整个账本，页面缓存目标 256 KiB。构造、读写及关闭拒绝主线程。持久记录随使用增长，不淘汰旧标记；磁盘容量、真正 Android 内存开销与生命周期仍待核查，缓存目标不是进程硬内存上限。
- 新适配器**尚未接入** ConfigStore、Provider 或 RedPacketStats。金额权威读取、配置快照、重置/恢复的一致性、关闭与在途资源管理仍需实现；当前功能不会创建或使用该数据库。旧统计业务仍未迁移，不能认为统计完整闭环。
- 新增 `check_payment_amount_sql.py`，提取适配器实际 SQL 在本地 SQLite 执行，验证 1002 个持久标记、重开/重试去重、16 次并发重复仅一次累计、标记与金额中途故障回滚及主键索引查询；这是 SQL 验证，不是 Android SQLite/Binder 或 Java 方法执行验收。

## 本地验证

执行：

```text
python3 scripts/check_payment_foundation.py --android-jar /usr/lib/android-sdk/platforms/android-36/android.jar
python3 scripts/check_payment_source.py --source-root /root/pl
python3 scripts/check_payment_rules_compile.py --android-jar /usr/lib/android-sdk/platforms/android-36/android.jar --kotlin-libs /tmp/pl-kotlin-libs
python3 scripts/check_payment_amount_sql.py
python3 scripts/check_project.py
```

前两项通过，证据位于 `docs/evidence/auto-redpacket/`。第一项覆盖 core 全部 Java 编译、14 组 core 行为回归，以及四个 payment 平台适配器和五个配置端文件的 SDK 定向编译；包括 presence 备份隔离、旧值及读取依赖冲突、串行事务/容量拒绝/关闭在途/写后刷新失败回归，但未验证 Android Bundle/Binder 实际运行、磁盘并发或业务集成；第二项覆盖 22 个来源哈希与 13 个仅替换包名文件的一致性。

设置/规则/时间格式 Kotlin 与实际 Java parser 的 SDK 定向编译通过，见 `rules-compile.log`；这个子集不含旧宿主依赖，不代表新群组件或完整 runtime 联合编译。

全项目检查失败于移入文件尚不满足 FeatureContext 守卫；没有修改或绕过守卫。基础检查通过不能替代全项目检查、完整业务编译或实机验收。

未运行 Gradle，未构建 APK，未提交推送，无本轮 CI 或实机结果。

## 按顺序继续

1. 完成资源与基础设施适配：原子配置 IPC、统计持久化、限额状态表、铃声/通知及 UI 监听线程释放；去除旧任务与日志依赖。原生 Hook 的容量与多组件冲突需要回归。
2. 补真实宿主能力：DEX 多候选与构造定位、网络队列、消息订阅、账户联系人群、文本/at/XML 及全部媒体发送；不可以空实现或假成功代替。
3. 完成配置 Schema 注册、presence 备份策略、规则超过 4096 字符限制与媒体附件打包恢复。当前 `AutoRedPacketSettings` 仍是未接入草案，不能作为完整配置恢复交付。
4. 构建 Material 3 二三级设置、规则模板、聊天绑定与多步骤回复编辑；同步分类、搜索、已开启数量和层级返回；完整后才注册安装器与可用入口。
5. 完成原规则与静默/UI 执行链一致性检查、预算耗尽、初始化失败、关闭重开及迟到回调回归；接入 runtime Kotlin 的真实联合编译和定向检查，项目静态检查必须通过。
6. 全部适配和本地检查完成后统一中文提交推送，交付修改与验证证据。构建、实机行为、长期内存与流畅度分别标记待验收，不将基础测试视为完整移植成功。

清单最终完成 0/6；首项已有局部实现。尚不能给出可靠整体完成百分比。
