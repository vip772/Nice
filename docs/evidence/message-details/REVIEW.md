# 消息详情移植与 Hook 兼容审查

## 基准和范围

Nice 从 `dev`、`a486ff109ce756158c4fdda51f8f669cba938f70` 及上轮保留的未提交移植继续，未丢弃已有源码、测试或证据。pl/dev 固定为 `678d1bf887926c077eceacdd17f0989f3bd402dc`，只读参考。当前版本 Nice 1.0.43（52），功能 ID `message_details`，安装器 `features.message.MessageDetailsFeature`，完整用户功能和运行链路见[消息详情](../../MESSAGE_DETAILS.md)。

固定清单为①仓库／规范／原版与宿主调查、②完整移植及生命周期核查、③专项与关联组合／项目／Compose检查、④文档／最终审查／统一中文提交推送。第④项以[交付核对](DELIVERY.md)的最终输入、Git与远程条件闭环；本地允许检查完成后可计源码交付4/4，实机0/1和构建／性能仍分别待验收。

本轮移植范围涵盖原版时间、类型、消息及头像布局、详情查看编辑复制搜索替换与原会话发送、艾特信息及合并转发类型。原版 HchatExtra 同文件中的群历史、红包详情和跳过网页风险并不属于消息显示时间，本轮不登记这些功能。14项有效设置、Nice二／三级页面、导航与备份一并接入；删除插件页两段指定说明。pl源码哈希保存在[source-sha256.json](source-sha256.json)。

## 实际目标

微信8.0.78（3180）`com.tencent.mm`主进程，使用实际 `Application.classLoader`（包含宿主当前加载链）解析宿主类；平台 ViewGroup 来自其实际启动类加载器。安装发生在 Nice 控制 worker。不支持版本、缺失／歧义／不满足类型签名时失败并回滚，不在滚动回调中重做DEX定位。

| 声明类与完整签名 | 阶段和修改语义 | 所有者与管理入口 |
| --- | --- | --- |
| `xl5.g.h(vv5.s0,vv5.c,int,int,boolean,java.util.List):void`，实例 | 消息详情前置捕获／宿主成功后挂载；防撤回只观察成功出口 | `message_details` modify、`anti_recall` after，经SharedChatBindings |
| `com.tencent.mm.ui.chatting.adapter.k.E0(vv5.s0,int):void`，实例 | 消息详情包住整个绑定；艾特在内部建立ThreadLocal绑定作用域 | `message_details` 与 `mention_extension` modify，经SharedChatBindings |
| `com.tencent.mm.view.recyclerview.WxRecyclerAdapter.F0(vv5.s0,int,java.util.List):void`，实例；k继承 | 仅对实际k实例做消息详情payload绑定，其他adapter直达宿主 | 仅 `message_details`，经SharedChatBindings |
| `android.view.ViewGroup.dispatchTouchEvent(android.view.MotionEvent):boolean`，实例 | 前置仅在ACTION_DOWN且为滚动容器时结束本功能尾部修正，随后proceed一次；参数与返回不变 | `message_details`，FeatureContext.modify独占 |
| `com.tencent.mm.plugin.record.ui.h0.getView(int,android.view.View,android.view.ViewGroup):android.view.View`，实例 | 先清自有复用标签、proceed一次、成功后按dataitem类型挂载；原View返回不变；仅含type模板安装 | `message_details`，FeatureContext.modify独占 |

宿主声明与哈希见[host-3180-inventory.json](host-3180-inventory.json)、[host-message-access.json](host-message-access.json)。item／full存在受管DEX锚点备用路径，但返回方法仍受精确owner、参数与共享适配器白名单约束，无法确认则失败；payload必须返回已审查的继承声明。合并转发字段 `pc5.rq0.I:int` 与普通raw type分开解释。

消息模型 `com.tencent.mm.storage.e9 → dx0.p3 → im.c8` 的原始声明证明 `getMsgId`、`getCreateTime`、`getType` 及相应字段；`j/N0/F0/A0` 分别关联内容、会话、服务端ID、lvbuffer。生产读取优先可用语义getter、否则缓存字段。JVM绑定回归采用实际 `am5.d.d → hn5.a.b → e9` 包装关系，而非依赖伪造的vv5.c消息字段。

## 同目标共存语义

原防撤回 `RecallRendering` 已使用item after，艾特 `MentionRendering` 已使用full modify。此前一般修改与after互斥，直接增加消息Hook会触发冲突，因此新增仅覆盖三条声明的专用适配器，而非扩大一般Hook共享范围。`RuntimeServices.modify/after` 仅将允许的所有者转入它；其余 observe／after／scoped／exclusiveModification 仍通过同一个修改目标登记器拒绝冲突。支付、数据库和插件白名单没有扩展。

消息详情固定在外层，开启顺序不改变顺序。full进入：详情捕获 → 艾特绑定作用域 → 原生full（可嵌套item）→ 艾特finally恢复 → 详情一次挂载。item进入：详情捕获 → 原生item → 防撤回成功观察 → 详情挂载。payload仅在k实例处理，嵌套状态用同步栈传递真实消息，按同一root只在最外层挂一个标签。

共享调用参数在内部链中可见；after只读，不可改参数、重入宿主或读取失败结果。每层proceed仅一次，短路会跳过宿主和内层成功观察；宿主原异常身份保持，模块不能吞掉它。模块在proceed前失败时恢复本层参数并继续宿主，之后失败时保留已执行结果，不再次执行宿主。生产消息详情不主动短路、不替换参数／结果。

新增物理安装与卸载在map锁外执行。安装中的重复申请拒绝；最后一个所有者卸载失败时保留原生handle、目标和配额，回调立即失活，显式close重试后才归还。关闭一个所有者不清除另一方订阅。额度已满或未知所有者明确拒绝，失败安装不会覆盖此前已工作所有者。

## 间接依赖与实际预算

关联功能按依赖选择：防撤回和艾特是同目标直接消费者；自动红包、自动收款、自定义余额、脚本插件与资料页共用RuntimeServices预算和任务设施，所以复用完整安装器组合和资料回归。消息详情复用PaymentTextSender／PaymentXmlSender，只在用户点击发送时走原生队列，不写支付规则、收款／红包去重、数据库消费状态；用户主动发送产生的正常宿主事件仍按各功能规则处理。可信脚本任意反射／SQL／JNI的副作用未做穷举，不据此承诺任意脚本独立。

| 资源 | 本功能声明／实际路径 | 拒绝与释放 |
| --- | --- | --- |
| 修改目标／句柄 | FeatureBudget修改8、句柄32；正常3聊天＋触摸＝4，type模板加记录＝5；聊天物理分区3，共享所有者各自计订阅句柄 | 不借用其他功能分区；安装失败回滚、卸载失败保留 |
| 其他归属句柄 | 上限8，MessageResources、runtime、缓存和按需TaskOwner／DEX租约分别归属FeatureContext | session失效后逐项清理，旧代未退清不能绕过额度 |
| 任务 | 声明2槽，使用RuntimeServices共享2-worker；跨窗口同时只放行1次发送 | 队列拒绝立即回报失败；未退出任务保持在途计费 |
| 平台主线程投递 | message队列全局32／本owner16；清理全局4／本owner2；按key合并 | 拒绝不永久置pending，关闭取消，迟到回调检查active/token |
| 缓存 | 8条／6MiB；结构开销预留2MiB，详情快照按文本长度单独记账；每张弱台账与反射缓存最多256条 | 超限拒绝；最后分块、超时、替换窗口、关闭释放快照 |
| 反射／布局 | 元数据按代缓存，消息回退64节点；头像256节点／16层；几何256节点／4层＋label | 无后台重复扫描或无限轮询；缺布局等待真实事件，轮询最多8次 |
| 详情／发送 | 原文512Ki字符、展示1Mi、mentions256×512；32768字符一块；单个发送32768字符 | 新窗口令旧token失效；账号替换请求重装；不自动重发模糊结果 |

平台监听、标签和root台账使用弱键／弱值；label自身tag持有本行绑定，清理时移除。每项UI清理异常隔离，失败台账保留用于重试；头像padding／clip逐项恢复。前置触摸只用worker预装ViewGroup目标，未知override跳过可选修正。反射缓存归本代并随关闭清空，未新增线程、持久消息缓存、文件或周期性日志。

## 本地验证及边界

最终五组检查5/5全部退出0，734个非文档输入前后SHA256一致，git diff --check退出0。命令、返回码、日志哈希与输入清单见[final/checks.json](final/checks.json)及[交付前核对](precommit.json)。五组日志分别为[共享组合](final/coexistence.log)、[资料页](final/profile.log)、[消息详情](final/message.log)、[项目](final/project.log)及[Compose](final/compose.log)。

早期失败证据保留在attempt1至attempt5目录：包括14项设置误写15、组合夹具缺少新安装器、旧支付同步投递与消息队列混图，以及Toast.shown缺失。恢复时定向资料回归又暴露夹具横排默认值与布局复制构造器缺项：[修正前](resume-profile-before.log)和[修正后](resume-profile-after.log)。资料测试现显式创建竖排页面，消息平台补齐Android复制API；未改资料生产逻辑或放宽断言。最终组合将原同步支付图与消息完整图分开，均使用生产安装器，保留安装期间禁止发送／联网守卫。

完整余额组合为既有69＋余额11＝80个物理目标：消息详情在原77图新增3个独占目标、共享2个聊天绑定。资料组合再加10为90。对应双向启停、80次完整／资料重开、11个余额安装失败、10个资料安装失败、消息5处安装失败和既有功能反向失败均在最终日志中通过。候选目标并集和订阅数不用于替代物理安装计数。

- `python3 scripts/check_message_details.py`：生产SDK/API102联合编译，真实RuntimeServices、FeatureRegistry、共享适配器和三个安装器；原版消息类型62断言；两种启停／关闭顺序、160次消息重开；五处物理安装失败、既有owner保护、未关联配置不重装；nested/full/item/payload单标签、原始时间／类型／方向／ID／内容点击、记录枚举及复用、UI移除失败重试；分块原文、旧窗口拒绝、worker文字／XML发送、防重入、账号替换、超时释放；跨管理入口／插件独占冲突拒绝、额度、安装／卸载失败重试。
- `python3 scripts/check_project.py`：统一资源守卫、core行为、14项设置全部备份往返与旧备份迁移／校验／搜索、XML、HostSession死亡及已有项目专项。
- `python3 scripts/check_balance_coexistence.py`：公共RuntimeServices全部直接消费者的既有安装器／预算／失败组合，平台与宿主边界为夹具。
- `python3 scripts/check_profile_extension.py`：资料功能与支付／撤回／艾特／余额既有组合，包含原生holder和身份修复契约；实际对象仍为替身。
- `python3 scripts/check_payment_page_sdk.py`：全部生产SettingsModel、设置页、导航及新详情Activity的SDK／Compose定向编译。

JVM替身仅提供Android控件几何、Binder／Handler和微信方法体边界；生产管理器、安装器、桥接、读取和发送器均参与运行。只读目录数据依赖沿用既有HostDirectory替身，不能将其记作真实微信数据库测试。XML类型回归使用真实kxml解析器。上述检查不覆盖Android/R8、原生ART Hook安装／卸载、真实Binder缓冲、Tinker实际生效类、微信业务和像素布局。

性能预算目标为普通缓存命中绑定p95不超过0.5ms／卡片重定位p95不超过1ms，Hook不引入同步I/O／网络、常驻轮询与新增线程；这些是待实测目标。须同设备／刷新率／微信版本／温度比较关闭、单开、关联同开与反复启停，记录帧耗时／长帧、CPU、分配／GC及至少60分钟内存趋势。当前无数据，不声明零掉帧或RSS／PSS收益。新版实机0/1，Android/R8及长期性能待验收；未运行Gradle／APK，不操作用户手机，提交后不跟踪CI。