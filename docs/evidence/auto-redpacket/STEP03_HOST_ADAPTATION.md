 > 用户最新执行依据：已改为[三项顺序清单与续接任务](RESUME_THREE_ITEMS.md)。严格1→2→3，每项全部完成才停止报告，局部通过不得结束；旧十项/六阶段编号及下文进度仅保留为历史。当前新第1项进行中，0/3。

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

# 第03项：账户、联系人、群与消息观察（进行中）

## 最新事务续作（优先于后文历史描述）

第03项继续进行，固定清单核准1/10，原六阶段0/6。未进入04，未提交推送。

- 真实模板已接入共享PaymentDirectory；群昵称已补宿主、roomdata、对齐displayname、联系人回退；根UI成功与通知/回复目录查询改走worker，根及AutoReply真实联合SDK类型检查已通过。发送/头像仍有明确替身，不能算完整宿主适配。
- 数据库实际覆盖旧WCDB、独立compat和Android各三个精确写入口。新增旧WCDB/compat endTransaction前后观察，依据原生事务栈markedSuccessful/childFailed、根层成功返回延后账户/群事件；回滚丢弃，嵌套不提前派发，监听器异常无成功after派发。
- 新PaymentCommitBuffer单组件最多16事务/256事件，关闭清空；失败end残留在同线程同数据库下一事务或关闭时移除，覆盖旧WCDB事务对象池复用。容量拒绝使当前红包安装代失效。全局/跨代与正式Session额度仍待02/08核准，不能宣称资源闭环。
- 当前清单31个物理目标、33个前后订阅（14UI+9写+2事务+2消息+4scene）；29/30为历史阶段。Android仅SDK声明证据，设备实现未验。
- 最新DB真实生产类替身回归、commit缓冲容量/关闭、directory账户信号合并、groups恢复与关闭、source来源比对、联合SDK检查均实际返回0；完整记录step03-compat-commit-results.json，事务原生smali哈希见step03-transaction-smali.json。曾漏命令参数及新源文件编译集合导致的失败保留在结果中，后续补齐重跑通过。

当前剩余（本项不能核准）：Android事务路径；消息兜底仍即时处理，需不可变有界快照并核对主/兜底联合去重；原生SQL COMMIT/ROLLBACK和yield路径需审查；账户DB身份替换隔离与新账户恢复；rowid/组合where完整事件；根安装关闭并发；commit缓冲全局/跨代额度、异常立即释放及长期流畅度/内存证据。新群known配置4096字符限制仍挂第06，正式安装恢复挂第08。未运行Gradle、未构建APK、CI与实机均未验收。


当前核准1/10，原六阶段0/6。第02项依赖继续挂起，未进入第04项，未提交推送。目标dev及远程dev核对为fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1，使用原独立git-dir，保留全部历史修改。

已落盘：
- PaymentDirectory经FeatureContext取得公共DIRECTORY租约，工作线程读取账户/联系人/群；消息回调仅读当前代账户字符串，核心移除WeChatApis及login_info读盘回退。userinfo id=2信号合并为最多一个worker检查，相同账户不关闭，发现变化abort旧Session。自动恢复新账户尚未接入。
- HostDirectory新增最多512群/256Ki字符的枚举，SQL最多513行，超限明确拒绝；不留存数据库或游标。已从3180真实smali确认b41.u1.l(member,group)群成员昵称并提供工作线程接口。来源roomdata/displayname回退和模板消费尚未完成。
- PaymentGroups替换新群组件旧API；先订阅后baseline，沿用revision、有限恢复和known/binding原子事务。destroy主动解除订阅。根先安装DB观察再订阅和加载基线。
- 根移除旧消息observe facade，使用精确a2.b/c主入口与DB兜底，保留State.markDetected统一去重。根安装checked exception传播补齐，但根全量类型检查尚未纳入。
- DB观察改为两个数据库类各insertWithOnConflict/updateWithOnConflict/delete三个精确签名，成功返回后处理message/chatroom/userinfo。失败insert和零行update/delete不产生事件。userinfo仅id=2；chatroom删除仅明确单ID where支持；不跨线程保留ContentValues或宿主receiver。
- FeatureInvocation新增默认result边界，RuntimeServices仅成功proceed后可读结果；实际共享after框架回归验证返回3。

验证：step03-results.json九入口真实返回码均0：database、foundation、source、directory、groups、sdk、runtime-sdk、project、diff。SDK包含真实Settings/State、新群、数据库及新适配器；根Hooker/AutoReply仍未全量类型检查，通知formatter/avatar仍为明确编译替身。JVM行为回归使用明确host/Android/task替身，不能代替Android事务、Binder或Hook实机验收。首轮groups夹具构造/源码集合和checked exception失败，修正后实际重跑通过。step03-host-signatures.json保留真实smali哈希与wrapper委派证据。

剩余，继续第三项：
1. 联系人/成员昵称接入模板工作线程路径，补来源群昵称完整回退，清除该域旧WeChatApis；不能主线程查库或永久仅显示ID。
2. 账户切换目前只检测指定userinfo id=2写接口，须核对真实登录/数据库替换及漏信号、事件间竞态；新Session恢复依赖第08项安装器。
3. 核对chatroom实际where形状、同账户DB身份和外层事务回滚。方法成功返回不等于外层事务提交。新群名单4096字符限制仍须第06项处理，超限不能称保护正常。
4. 补设备Android DB wrapper委派与三个canonical声明，更新当前Hook清单。理论14UI+6DB+2消息+4scene=26仅预计数，旧32目标inventory仍是历史证据，不能用于当前路径核准。
5. 根业务联合SDK类型检查、主兜底消息重复集成、订阅失败和根安装关闭并发未完成；完整资源预算继续挂起。

未运行Gradle、未构建APK、未追踪CI、未实机验收；本项不能计入完成数。
