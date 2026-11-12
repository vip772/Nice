> 后续实机反馈与修复：用户确认1.0.41仅微信ID生效，其余四项不生效。本文件保留首次源码交付与八组本地检查的历史证据，不能据此认定五项实机通过。1.0.42新增修复及最终三组本地证据见[修复审查](repair/REVIEW.md)与[修复交付](repair/DELIVERY.md)。

# 资料页扩展源码与本地验证审查

版本为 **Nice 1.0.41（50）**，目标为微信8.0.78（3180）主进程。实施基准为 Nice `dev`、`b0acf344b1c0c393a21acab942c28b9787956697`，pl/dev 参考基准为 `678d1bf887926c077eceacdd17f0989f3bd402dc`。恢复任务时保留全部未提交的资料页源码、测试和宿主库存，pl 工作区保持只读。联网 fetch 后 Nice 与 origin/dev 在交付前为0/0。用户已授权自主实施及完成后统一中文提交推送，旧插件管理文档中的「不提交」属于历史时点。

本轮源码交付按①真实链路／依赖与规范核查、②统一配置／Nice页面、③生产实现／行为与资源回归、④最终检查／文档／Git交付四项登记。①至③已完成；④以最终检查全通过、输入哈希稳定、本记录所在中文提交、远端dev同哈希及干净工作区为闭环凭据。新版实机、Android/R8及长期性能单列待验收，不能由源码4/4替代。

## 运行链与原版对应

`FeatureDefinitions` 定义独立 `profile_extension`、五个默认关闭激活开关和十项 INCLUDE 备份设置，`RuntimeFeatures` 绑定真实 `ProfileExtensionFeature.install`。页面由 SettingsModel 经统一 ConfigStore 落盘，再通知宿主，HostRuntime/FeatureRegistry 仅重装改变的功能。五项任一开启只计一个功能。支持版本／进程由定义约束；真实数据库、宿主加载器、DEX定位或预算不可用时安装失败并回滚，运行日志区分配置开启和实际安装状态。

资料行共用原生头部挂载点，但 Provider、结果缓存、持久文件、请求和代际均归资料页所有。ID、添加时间、实名尾字、进群时间、邀请人的数据和判断规则分别参考 pl 的 `ProfileIdFeature`、`ProfileAddTimeFeature`、`ProfileRealNameTailProvider`、`ProfileGroupInfoFeature`，协议119、JoinTimeBindingStore、JoinTimeRecovery、roomdata及历史读取随业务移植。原 Hchat 配置入口由统一配置视图替代，原 API82式 Hook 边界重接原生API102，所有Android／宿主操作集中在host/profile。页面与四组颜色编辑器使用Nice主题。详见[功能说明](../../PROFILE_EXTENSION.md)。

原版实名掩码读取和校验保留，缓存改为 Nice no-backup 私有文件；不迁移 pl 历史缓存。原版群绑定保留账号／群、创建者、初始成员、绑定来源和退出floor；设置备份包含全部十项用户设置，运行观察文件不纳入设置备份。文件容量满时拒绝新增而不驱逐已有数据，内存／磁盘／队列限额属于Nice适配边界，不能描述为旧缓存共享或无限持久保存。

## 实际 Hook 目标

全部通过宿主 Application 的实际 ClassLoader（含Tinker后的当前加载器）解析。完整 DEX 声明、访问标志及原始文件SHA256见[host-target-inventory.json](host-target-inventory.json)；专项先核对本地3180 DEX哈希，再核对完整方法契约，宿主替身只能进入JVM行为阶段。`y0` 指 `com.tencent.mm.network.y0`，`Preference/q` 指 `com.tencent.mm.ui.base.preference` 下类型。

| 声明类与完整签名 | 条件、阶段与接口 | 语义 |
| --- | --- | --- |
| `com.tencent.mm.plugin.profile.ui.NormalProfileHeaderPreference.B(android.view.View):void` | 任一子项开启，context.modify，成功执行宿主后 | 读取页面并挂载自有资料行；宿主执行一次，原异常传播；备用DEX锚点 `[onBindView] never attach!`，限定类、参数和返回类型 |
| `com.tencent.mm.chatroom.ui.ChatroomInfoUI.initView():void` | ID开启，context.modify，成功后 | 延迟向当前群页面插入自有Preference，不改宿主结果 |
| `com.tencent.mm.chatroom.ui.ChatroomInfoUI.onPreferenceTreeClick(q,Preference):boolean` | ID开启，context.modify | 仅自有key复制并返回true，其他key宿主执行一次 |
| `com.tencent.mm.plugin.remittance.model.i.H(int,int,int,String,y0,byte[]):void` | 实名开启，context.modify，成功后 | 只消费本功能pending中的场景与当前账号结果，宿主执行一次；类通过原URI DEX锚点定位，失败回退已核实3180类并校验场景父类／构造器／回包签名 |
| `qn.o.doScene(com.tencent.mm.network.s,com.tencent.mm.modelbase.u0):int` | 进群时间开启，context.modify，执行宿主前记自有观察快照 | 只保存账号和已选成员ID，不保留宿主请求对象；宿主执行一次 |
| `qn.o.onGYNetEnd(int,int,int,String,y0,byte[]):void` | 进群时间开启，context.modify，成功后 | 仅成功回包、协议retCode=0、普通新群、实际成功加入且当前账号一致才记录创建者／初始成员 |
| 当前数据库包装器 `kh5.z/kh5.b0/b83.l.q(String,android.content.ContentValues,String,String[]):int` | 进群时间开启，context.after | 仅当前数据库、chatroom、memberlist、返回>0；复制必要字符串／成员ID后异步处理，不修改对象或返回值 |
| 同一包装器 `l/m/w(String,String,android.content.ContentValues):long`，各一条 | 进群时间开启，context.after | 同上，返回>=0；读取chatroomname/memberlist，不保留ContentValues |
| `qn.w.onGYNetEnd(int,int,int,String,y0,byte[]):void` | 原生补查有请求时，context.exclusiveModification，动态独占 | 自建场景跳过原生处理，提取结果并onSceneEnd一次；非自建场景proceed一次；空闲卸载，失败保留占用 |

Preference操作不Hook：3180 `Preference.J(String):void` 写key、`S(CharSequence):void` 写标题、`P(CharSequence):void` 写摘要；`g0.h(String):Preference` 查找、`m(String):int` 位置、`d(Preference,int):void` 插入、`u(Preference):boolean` 删除，均使用精确签名。实际g0.d/u内部自行通知，因此本功能不追加第二次刷新；已经存在的行更新仅通知一次。删除必须返回true，否则保留清理失败。

实名请求使用 `i(String,String)`、`gp0.j1.e():r1`、`r1.h(m1,int):boolean`、`r1.d(m1):void`；发送和实名取消在主线程执行。原生群补查使用 `qn.w(String,int)`、`gp0.j1.q()` 的队列、`r1.g(m1):boolean`；请求体e=0，按本功能场景身份路由。账号 `b41.y1.u():String` 实时复核，数据库identity和账号发生替换时使旧代失效并请求控制器恢复，迟到结果不能改写新代。

五项单开常驻物理目标数为 **3／1／2／7／1**，五项全开常驻 **10**（六个修改＋四个after）；原生群补查另按需占一个修改目标。候选包装器三类只选当前后端，不将三套候选并集计成实装数。DEX租约由ProfileTargets在头部备用和实名定位两条路径共享一份，数据库租约至多一份。

## 同目标与间接依赖

核查全部修改、observe、after、scoped和支付／数据库专用管理入口后，资料页这些具体目标没有既有业务所有者；通用跨入口独占检查继续有效。可信host插件可动态申请同一目标，冲突明确拒绝并回滚，不覆盖另一所有者。未扩大原红包／防撤回数据库写入白名单，也未增加支付消息白名单或改写其他功能的去重、统计、余额、消息及事件状态。

包装器q委派的低层WCDB写入由已有防撤回／红包适配器管理：资料页只读上层成功结果，过滤chatroom.memberlist；防撤回拦截的消息表写入不满足过滤条件。l/m/w同样不改变低层执行。这里的JVM回归覆盖四个成功入口及持久退出floor，真实事务、委派重入及多功能实际业务组合仍需实机验证。

关联回归选择艾特／防撤回（页面及数据库）、红包／收款（数据库和宿主网络队列）、余额（UI与全局资源分区）、脚本（共享服务／动态独占管理）。既有完整安装器图77个物理目标＋资料页10＝**87**，验证两种开启／关闭顺序、保留既有native handle身份、80轮资料页启停、10处资料页安装失败及六个既有功能的反向必需目标安装失败。反向失败后资料页保持ENABLED且原handle不变，显式重试后正常。脚本该组合没有加载任意用户插件，不能把87当作任意脚本同开的目标总数。

## 生命周期、容量与开销

| 资源 | 声明／适配器上限与释放 |
| --- | --- |
| FeatureBudget | 修改8、通用句柄48、转交句柄24、observe0、任务2、缓存385条／4MiB、宿主租约2、after4、scoped0；单代ResourceScope64 |
| 缓存细分 | 添加64、实名64、成员版本64、邀请人64、群结果32、加载群32、原生补查32、建群请求32及固定开销1条，合计385；大集合按引用内容计权，4MiB为总拒绝边界，非每缓存各4MiB |
| 固定权重 | 代际缓存预记1.5MiB以覆盖有界映射、请求及辅助状态；不表示已测到真实Java堆占用 |
| 工作任务 | 复用运行时两条Nice-work线程，不新建线程池；本功能串行通道排队16，统一任务2槽；空闲线程由既有共享池15秒回收 |
| 跨代载荷 | ProfileResources专用静态分区WORK_BYTES合计2MiB，每项最少512字节，建群／成员快照按内容计费；这2MiB在FeatureBudget的4MiB缓存之外，运行项直到finally真实退出才释放，排队取消立即释放 |
| 主线程回调 | 单代最多32，专用预算总64／所有者32／所有者数2；按key合并，关闭取消；自有清理最多4，拒绝时保留待清理并可重试 |
| 页面 | 最多8个弱引用资料root与8个群Activity、8个弱引用ID标题点击记录；只在头部绑定或有限重试查视图，单次512节点／16层；群ID最多8次×120ms，不保留周期轮询；点击补绑定只处理无既有监听器的ID标题，关闭恢复原clickable／focusable，宿主后来替换监听器时保留其新状态 |
| 网络 | 实名pending8、20秒超时按后续请求懒清理、空结果60秒重试；群补查在途最多2、结果32群、成功5分钟／失败15秒冷却、worker等待最多8秒 |
| 文件 | 群绑定与实名各128文件／32MiB，单文件1MiB，账号／群键SHA256，AtomicFile失败保留；运行观察持久文件关闭时不删除 |
| 数据 | roomdata最多1MiB／5000成员，绑定最多5000成员／5000时间／10000退出floor，消息分区最多128；仅缺失成员触发流式历史扫描，不一次物化全部消息 |

关闭先失效，逐项清理Hook、租约、Provider、内存及UI；卸载／网络取消／主线程入队失败保留所有权和相应预算，旧代未清完不安装新代。不合作任务即使收到取消仍计在途与载荷字节。普通缓存关闭不会提前释放正在执行任务的2MiB专用载荷分区。专项实际覆盖关闭后运行1MiB仍计费、排队释放、新代拒绝及退出后恢复。

主线程／高频回调不执行数据库、文件或网络等待。头部内容、颜色和模板样式未变时复用已有行，避免重复remove/add布局；群Preference插入／移除仅一次原生通知。添加时间、邀请人和群结果通过有界缓存去重与合并刷新，空闲无周期唤醒；只在资料页按需读取当前群，不启动全群扫描。历史缺失时仍可能长时间占用一条共享worker，最大持久文件／条目数也限制覆盖面；本轮没有吞吐或真实帧耗时数据，不承诺容量等于性能，也不宣称长期内存收益。

## 验证与已知失败记录

最终命令、返回码、时长和日志SHA256以[checks.json](checks.json)为准，源码／配置／脚本输入集合及SHA256见[inputs-before.json](inputs-before.json)和[inputs-after.json](inputs-after.json)。证据与Markdown不计入编译输入集合，避免日志生成本身改变输入；宿主库存另外绑定DEX哈希。最终八组全部退出0，682个非文档输入前后哈希一致，交付前再次逐项复核；源代码与Git交付核对见[DELIVERY.md](DELIVERY.md)。

| 检查 | 实际命令 | 范围 |
| --- | --- | --- |
| project | `python3 scripts/check_project.py` | 全部core检查、功能资源守卫、配置／备份／旧版迁移、五项计数／Unicode／颜色／搜索 |
| sdk | `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 全部生产core/runtime/script-engine SDK/API102联编及Hook语义JVM回归 |
| compose | `python3 scripts/check_payment_page_sdk.py` | SettingsModel、全部设置页／导航和Compose编译，包含资料页、三级颜色及余额的原GradientEditor默认三色调用 |
| status | `python3 scripts/check_host_runtime_status.py` | HostRuntime／配置控制器／运行状态报告，安装器与Android边界替身 |
| coexistence | `python3 scripts/check_balance_coexistence.py` | 原77图、生产容量管理器、既有消费者组合、单开与双向关闭、故障／并发／卸载保留重试 |
| script | `python3 scripts/check_plugin_script.py` | 真实BeanShell规则、20轮重开及非合作循环的进程隔离边界 |
| services | `python3 scripts/check_plugin_services.py` | 生产host/isolated管理器、文件／网络／菜单／Hook／任务／清理失败等，Android/IPC替身 |
| profile | `python3 scripts/check_profile_extension.py` | 原始DEX完整签名、真实SDK生产编译后另装明确JVM替身；五项显示、实名／群数据／绑定、87图、故障及资源边界 |

首次最终组合检查中，coexistence退出1，原因是原ModificationBudgetChecks仅从JDK String取独立方法，新增功能使声明容量超过可用夹具方法数。原始失败日志见[initial-coexistence.log](initial-coexistence.log)，第一轮结果和输入记录见initial-checks.json及initial-inputs-*.json；它们是失败时点，不计最终通过。initial-checks.json保留原始日志名与SHA256，其中除initial-coexistence.log外的旧日志没有归档，同名根目录日志已由最终批次替换，不能用它们匹配初轮哈希。已将测试目标池改为String／Arrays／Collections的不同真实Method，不改生产限额、独占或拒绝条件，最终完整重跑后才按最新checks.json计数。

专项另覆盖原生有／非自有回包路由、秒时间与冷却、账号切换丢弃、动态Hook空闲释放、真实四入口成员写入返回值不变、成功建群持久creator、creator初始成员绑定、退出拒旧历史与重进接受新时间、仅历史数据显示。实名覆盖请求、规范化、持久重开、迟到结果、取消失败所有权和账号恢复；UI替身断言行无重复、未变内容保留View、单次Preference通知、ID复制与提示、父容器／相邻条目不改写、关闭恢复标题原状态及宿主后来替换的监听器不被清除。容量检查覆盖主队列第33项、串行等待第17项、缓存／Hook拒绝及独立回滚。

## 提交前点击归属复核

在此前完整八组通过后，逐行审查发现移植的原版群ID渲染补绑定会修改标题向上五层父视图的点击与焦点状态，关闭只移除Preference而不恢复这些状态。原版代码中的这一范围也存在；为了满足Nice独立性与关闭语义，本轮保留原Preference点击Hook与八次重试，将补绑定限定到ID标题本身，仅在其原本没有点击监听器时接管，最多记录八个弱引用。关闭恢复原始点击／自动焦点状态，只恢复仍由本功能持有的监听器；宿主随后接管时保留其新状态。页面复用且文字改变时旧回调拒绝复制旧ID，不更改父容器、相邻设置或列表。

修订前八组全通过的独立日志和输入快照保留在[pre-click-review/checks.json](pre-click-review/checks.json)及同目录，属于本次提交前审查的历史时点，不能替代修订后的根目录最终检查。新增回归实际构造可渲染ID标题／父容器／相邻条目，检查复制、重复绑定、原状态恢复及新监听器保留，填补旧fixture的getWindow()始终为空、没有执行渲染分支的缺口。

新增点击回归的首轮在关闭通知断言失败：用例新增一次重复bind，原断言仍写死总通知2次。改为记录关闭前次数、断言关闭仅增加1次，生产通知逻辑未改变；失败日志保留[click-review-initial-profile.log](click-review-initial-profile.log)，修正后以最终批次为准。

## 仍待验收

未运行Gradle或本地APK构建，不跟踪CI。Android Lint／manifest合并／R8、原生API102在ART上的安装卸载、真实微信Preference布局／点击／渐变、真实beforetransfer及群协议返回、Tinker当前类、数据库真实事务与多功能组合，以及至少60分钟同条件内存／CPU／GC／帧耗时均待用户集中实机验收。本轮实机通过数0，不把旧版的历史确认转记为1.0.41。验收步骤见[功能说明](../../PROFILE_EXTENSION.md#集中实机验收)。