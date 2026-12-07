# 红包显示详情与语音菜单：接入及交付审查

## 1. 现场、范围与清单

- Nice：`/root/Nice`，`dev`，干净起点 `5b447be0280eecb00fc9e438eb5db406e81ccc84`。来源：`/root/pl` 的 `dev@678d1bf887926c077eceacdd17f0989f3bd402dc`，保持只读。
- 用户要求：只将微信多选语音菜单改成“N逐条转发语音”“N合并语音”，设置名称不改；将来源“红包显示详情”接入“红包转账”，纯移植业务与触发，仅作 Nice 主题、生命周期和资源适配；允许完成后统一中文提交推送。
- 固定源码清单：①来源／生效链核查、②实现、③验证／备份／交付。①②完成，③的本地业务检查已完成；统一提交、远端同SHA与干净工作区以固定备份 `git-close.json` 为最终凭据，闭环后源码交付3/3。实机不计入本地完成数。
- 用户已确认此前首页代码验收，本轮不改首页／SNS及其历史证据。保留全部中断时修改；未运行 Gradle、未构建 APK、未操作微信、未跟踪 CI。应用保持1.0.139（148）。
- 干净基线备份：`/storage/emulated/0/1-Nice备份/red-packet-details-20261207/baseline.tar`；最终工作树备份及字节核对、提交推送回执保存于同目录。
- 生产变更限设置／路由、统一定义／资源计划／安装器、精确h6共享及五个红包host文件，另一个语音文件仅替换菜单文字。测试调整包括新增专项、兼容helper及去除重复历史总额硬编码；没有放宽生产校验或删掉刚好到限／+1拒绝探针。

## 2. 完整生效链与原生合同

`RedPacketDetailsSettings.ENABLED → ConfigSchema/ConfigStore → ConfigProvider配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → RedPacketDetailsFeature → RedPacketDetailsRuntime → 原生回调 → 显示及清理`。

独立ID `red_packet_details`、路由 `red-packet-details`、分类 `TRANSFER`；定义／搜索／已开启目录／页面／返回分类一致。唯一Boolean默认false、INCLUDE，即时保存。Compose和Material3只在app，使用现有PaymentSwitchRow及项目主题，没有新依赖或第三级模式页。手机显示仍待实机。

仅微信3180主进程`com.tencent.mm`，安装在现有控制工作线程，使用实际宿主ClassLoader。无需新增权限、网络、账户能力或数据库。目标身份按反射Executable及加载器隔离；下列四条为修改型Hook，原生异常透传：

| 实际声明与完整签名 | 阶段与业务 | 所有权 |
| --- | --- | --- |
| `com.tencent.mm.plugin.luckymoney.model.o5.f(android.content.Context,long):java.lang.String`，public static | 原生成功返回后改为带秒格式；调用原生一次，记录当前bind内原生文本用于关闭恢复 | context.modify，独占 |
| `com.tencent.mm.plugin.luckymoney.ui.t3.h(vv5.s0,vv5.c,int,int,boolean,java.util.List):void`，实例 | 主线程原生bind成功后从record取时间，holder／资源／文本／索引／一次post回退 | context.modify，独占 |
| `com.tencent.mm.plugin.luckymoney.model.h6.onGYNetEnd(int,java.lang.String,org.json.JSONObject):void`，实例 | 原生解析前只改headTitle | 精确专用共享 |
| `com.tencent.mm.plugin.luckymoney.model.x5.onGYNetEnd(int,java.lang.String,org.json.JSONObject):void`，实例 | 同上，详情回调 | context.modify，独占 |

3180原生合同：t3的p3.d → j5.g秒字符串，乘1000调用o5.f，写资源`j6q`＝2131379870（0x7f0a469e）。h6/x5经i5.d读取headTitle。o5.f还影响bi3.d.getView、ui.ep.getView、ui.o7.h；本轮保留来源这一全局formatter范围，不假称只影响t3，也不改普通聊天时间。

来源算法保持：optInt读totalAmount/totalNum/recNum/recAmount；两个total均≤0不改。标题“金额:<recAmount/100.0>/<totalAmount/100.0>元\n数量:<recNum>/<totalNum>”，剩余为正才追加；不做额外舍入修正。系统时区／LocalDate，日期规则见功能说明。Number秒范围1262304000～4102444800，毫秒相应×1000；String trim后仅10或13位数字。

快速签名失败才用原字符串锚点经HostDomains.DEX查询；最多一个本功能租约，四查询各最多16候选。每条可选定位单独处理：一般扫描异常报告后允许剩余路径，容量拒绝与中断继续失败；中断标记恢复，实际Hook安装错误回滚。至少一目标可用才安装，缺失的可选分支不伪称已运行。备用定位只查base/split，不能视为覆盖Tinker运行时DEX。

## 3. 原生证据与工具边界

先前已依顺序做DexSQL查询、JADX上下文和Smali关键分支核对。接续阶段DexSQL open/list可用，但多个dataset query/decode返回MCP输出schema错误，不能解释为类不存在；无收益重试停止后，用只读DEX class_data成员统计与精准JADX补齐holder合同。

- s0在classes2，继承r0→RecyclerView k3（classes17）：41字段／57个DEX方法；DEX统计含构造器，反射declaredMethods不含。单类256字段／128方法边界足够。
- p3在classes13，1字段／3方法，**implements vv5.c**，不是extends；j5连protobuf父类共18字段／22方法。已修正夹具继承错误。
- 实际s0有`s(int):View`、`v(int,CharSequence):s0`。原生根字段保持“首个命名itemView，失败再首个itemView或精确View类型字段”，不扫描后续非空字段改变来源语义。
- `native-members.json`保留成员证据；精准JADX日志保留于logs及仓库外归档。完整反编译宿主代码不加入仓库；该证据不是ART执行结果。

## 4. 预算与真实持有

本功能`FeatureBudget(4,6,2,0,0,1,1048576,1,0,0)`，FeatureDefinition会话槽8。按当前生产定义编译执行的逐项核算见`budget.csv`：

| 资源 | 原声明 | 增量 | 当前声明 | 全局防误配上限 |
| --- | ---: | ---: | ---: | ---: |
| 功能数 | 64 | 1 | 65 | 256 |
| 独占修改 | 523 | 4 | 527 | 4096 |
| 通用句柄 | 1326 | 6 | 1332 | 8192 |
| owned句柄 | 499 | 2 | 501 | 8192 |
| observe | 32 | 0 | 32 | 4096 |
| taskSlots | 147 | 0 | 147 | 2048 |
| 缓存条数 | 22464 | 1 | 22465 | 65536 |
| 缓存权重B | 778280960 | 1048576 | 779329536 | 779362304，原778313728 |
| capability | 66 | 1 | 67 | 1024 |
| after／scoped | 247／6 | 0 | 247／6 | 各1024 |

独占修改申报是功能准入额度，不是实际同时安装物理Hook计数。生成分区还为`red_packet_scene_sharing`增加1个物理槽和1个物理句柄额度；所有修改分区上限求和621，不是全功能实际安装数。本功能单开4个物理目标；h6占共享分区，另三个占自己的独占分区。4订阅＋owner＝5通用句柄，备用DEX租约再+1，峰值6；owner＋租约为2 owned。会话槽峰值4订阅＋owner＋cache延迟包装＋租约＝7≤8。正常无DEX租约，备用最多1，不重复申请。

### 1 MiB状态权重依据

这是保守准入模型，不是ART对象逐字节实测或物理内存硬限制。功能私有可达持有范围：

| 部分 | 上界与权重模型 |
| --- | --- |
| 弱行与文本 | 最多128行；原生文本每条≤1024字符（按UTF-16 2048B），样式短文本／序号／Row／3个WeakReference／弱映射节点按每行4KiB封套，合计512KiB；不强持有View/holder |
| 元数据 | 最多16类，聚合512字段、256个筛选后保留方法；各成员按256B权重，合计192KiB，含继承副本计数；不是VM Class全量内存 |
| 平台回调 | 128业务＋1清理，Posting／Dispatch／wrapper／key和map按64KiB额外封套；同key替换、行复用取消旧post |
| 单事件工作集 | record最多256身份对象／深度4，后备View遍历256节点／深度32、反射临时数组、时间候选与Frame，64KiB封套；正式3180绑定主线程串行 |
| 固定对象／异常保留 | owner、两个KeyedCallbacks、Handler、元数据容器和清理状态64KiB |
| 余量 | 128KiB；总计512＋192＋64＋64＋64＋128＝1024KiB |

元数据已在安装线程预热真实s0/p3/j5，避免正常滚动重复查反射；动态备用类型仍按以上边界。Frame仅绑定栈内ThreadLocal，finally恢复／remove，formatter不凭空给每条线程创建状态。缓存一个owner不复制rows；恢复失败保留原账本而非建立第二套，旧代未清完阻止重开，所以不需要两倍跨代状态。

**共享DEX不重复算进私有1MiB：** 本功能不复制或持有bridge/Data，只持一个租约和安装Method；描述符由现有HostLocators的128条缓存统一持有，单查询16候选／单描述符4096字符／单次扫描门，无新队列或线程。四查询理论最多64个描述符，占用现有共享容量，容量满则明确拒绝并回滚；未扩大共享额度。DexKit native索引／原始结果峰值不受Java候选上限硬限制，桥在工作线程finally关闭，失败保留共享扫描门；这是已记录的基础能力边界，不能把1MiB说成覆盖native峰值或已实测RAM，见`docs/HOST_FOUNDATION.md`。

原余量只有32KiB，不足支付该有界恢复状态；审查后没有发现可在不损原能力的前提下挪用自动红包、语音或首页预算的依据。通过共享h6消除重复物理Hook，私有重复扫描／持有已收敛；只增加经推导的1MiB总上限，保持32KiB余量，其他功能预算不变。没有为了测试通过降低权重或削减来源分支。

## 5. 生命周期、失败及性能

先context.own(owner)，再context.cache(owner).put保留全权重；BudgetCache.put为void，准入失败会抛出并归还已预留entry，安装器回滚owner而不是忽略返回值。延迟cache包装只有owner.cleanupComplete后才释放，防清理派发即虚报释放。

行只主线程访问，弱key/value不回持根；重绑定取消本行旧post并更新身份。关闭失效后队列不接受业务，待已进入Hook退出后清理；按当前文字等于本代样式再恢复，异常逐行隔离。清理失败继续保留账本和权重，显式控制事件重试；不能先装新代。KeyedCallbacks运行中的动作在实际exit前继续计费；移除失败的旧wrapper无业务capture且active保护，不能迟到改新代。独立清理槽确保128业务满时仍可投递清理。

高频路径不做I/O／网络／解码、DEX、完整配置复制或逐条日志。正常holder已缓存方法／资源ID，先走直接getter和setter；只有回退时做上述有界树遍历。UI内容未变不重复setText，保留来源一次性post，不加轮询或延迟刷新。o5格式化器仅同步短字符串；JSON仅4次optInt及一个headTitle写入。无新增线程、统一业务任务或周期唤醒。

性能目标：常规formatter/scene增量各以设备p95≤0.2ms、完整记录增量以p95≤0.5ms为测量目标，不是已达成承诺；异常回退单列，不能把整帧预算给本功能。需同条件关／单开／与自动红包同开／反复启停，覆盖红包长列表滚动和前后台，至少60分钟PSS／Java堆／GC／CPU／帧耗时及队列趋势。当前缺设备测量，均待验收，无“零掉帧”或内存收益证明。

## 6. 独立性与受控共享

h6原已由RedPacketSilentHandler经PaymentResources.before安装。新`SharedRedPacketSceneTargets`仅允许实例h6精确签名、`auto_redpacket`与`red_packet_details`两个owner；使用既有SharedChatBindings，不复制任意Hook组合框架，也不扩大数据库或一般支付白名单。

顺序固定详情外层0→自动内层1→宿主。详情只改headTitle，sendId、scene、其他JSON字段和原请求身份不变；自动状态机消费自己的request。SharedChatBindings复用一次宿主结果，模块异常回落且不重复宿主，宿主异常原样传播。关闭一方不影响另一方；最后卸载失败保留订阅及物理配额。自动owner仍额外支付原paymentTargets额度，成功subscription.close后才归还paymentPermit；订阅失败归还未接收permit。

关联选择依据：两owner是新共享器全部直接消费者；自动收款／余额／防撤回／插件经RuntimeServices公共路由及支付基础关联；语音／所有转发桥消费者因菜单更名及共同共享回调链关联。没有为65功能做无语义依据的全排列。真实自动组件组合为28自动＋4详情−1共享＝31物理目标；余额既有组合87目标／80重开只代表该夹具图，不等于含本功能的全65功能运行。

## 7. 配置与版本降级兼容

新增仅Boolean开关，无ID复用、类型／旧默认值改变、退役字段、附件／数据库表或IPC接口变化。生产写format3读1/2/3，SQLite2／ZIP外壳／Bundle方法保持。ConfigStore、Codec、Schema、Provider／诊断和附件路径遵守已有协议；旧版未知合法字段保留不执行，编辑／备份后再升级恢复，排除敏感项。

最低已发布兼容基线仍“未建立”。参与验证：前版5b447be（1.0.139／148、format3）、当前工作树（相同显示版本／format3）及固定历史f1cc2623（相同显示版本／format2）。前两者直接8案例包含旧存储／旧备份补false默认、新功能开／关保留数据降级编辑和再升级；每案例4附件、Unicode及旧版编辑保持。format2另2案例走现有prepare/restore显式离线转换，不宣称未修改历史APK直接读format3，也不擅自提升兼容基线。

restore-1还执行原新加群4案例；非法String类型红包开关的raw／ZIP恢复均拒绝、原存储与媒体保留，现有损坏／重复／超限校验保留。ConfigStore前向兼容89断言及配置失败诊断隔离恢复回归通过。平台AtomicFile／SQLite／PNG／IPC用明确替身，真实覆盖安装、Binder与平台落盘仍待用户；不把入口存在当业务成功。

## 8. 证据、历史失败及验收边界

`results.json`登记命令、真实返回码、日志；`logs/`保留本轮成功与失败，`sdk/`保存1020生产输入、80依赖／55AAR要求及完整编译回执。红包最终1239断言、两消费者组合1000断言，所有规定基础检查及完整语音／配置往返退出0。后来仅补测试／文档，生产输入与sdk-2一致；最终身份核对见`final-input-check.json`，不将复用SDK说成新编译。

历史失败不删除：details-1的安装失败回滚断言；joint-1夹具缺DensityHooks；project-1历史总额、project-2漏测试import、project-3其他历史总额、project-4旧目录64。最终不再吞实际安装错误，补齐夹具依赖并按真实增量／目录65更新检查后才通过，不吞生产安装异常或放大额度迎合断言。DexSQL输出schema及曾误读路径、正则失败只记工具边界，不记类不存在或终端不可用。

允许的本地验证已完成；Android/R8、ART、真实JSON／显示／菜单、覆盖安装及长期性能均待验收。两项本轮基本实机0/2，不扩写历史首页验收为本轮通过。红包历史业务错误的根因不在此轮修复范围，不写“已修复”。提交结果以固定备份Git联网回执为准。

## 9. 用户集中验收建议

由用户在已支持微信3180上操作；助手未启动或点击微信。先使用现有／已结束红包或受控测试红包核对金额个数及秒数，避免为测试发起不必要支付。检查关／单开详情／与自动抢红包同开、分别关闭后的独立行为，长列表复用及返回后显示；不要改用户实际红包金额或收款规则。语音只检查两项精确菜单名称及原功能，设置名不变。随后备份／导入及覆盖安装兼容另验；长期测量按上文同条件进行。新版实机不通过时按真实失败登记，不用本地夹具制造现场根因。
