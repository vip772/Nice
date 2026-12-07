# 首页列表样式与 SNS 队列续修

## 现场、范围和授权
- 仓库 `/root/Nice`，分支 `dev`，任务起点 `0742c8e673a9578ba7fb6e1edad7dd025484311f`，初始工作区干净、暂存区空。版本保持 **1.0.139（148）**。
- ①更名与设置；②真实置顶分组卡片；③SNS入队拒绝源码修正及统一交付。源码与本地检查交付按这三项记录，设备验收另列，不能将3/3源码交付写成项目全面验收。
- 用户已确认旧版阴影验收成功，授权本轮全部完成后统一中文提交推送；保留全部代码、测试、历史证据。无来源项目修改，无用户聊天内容、截图或凭证提交。
- 使用 Nice 专属 Skill 与 HERO；不运行 Gradle、不构建APK、不操作微信、不跟踪／轮询CI。

## 完整运行链与原生合同
设置使用 `HomeCapsuleSettings`／`FeatureDefinitions` → Nice `HomeCapsulePage`／`SettingsModel.update` → 真实 `ConfigStore` 持久化和通知 → `HostRuntime.refresh`／`FeatureRegistry.apply` → 既有 `RuntimeFeatures` 的 `HomeCapsuleFeature` → `HomeCapsuleRuntime`。标题统一为「首页列表样式」，既有ID／路由／开启状态保留；总开关默认关闭，关闭隐藏编辑项而不清空，选择继续使用 `PaymentChoiceRow`，无新增子页或UI框架。

宿主微信8.0.78／3180，`com.tencent.mm` 主进程，使用宿主 Application ClassLoader。原有实例签名 `jo5.y0.getView(int,View,ViewGroup):View` 与 `com.tencent.mm.ui.conversation.o2.getView(int,View,ViewGroup):View` 在原生成功后处理精确 `com.tencent.mm.ui.conversation.ConversationListView`，`call.proceed` 保留原参数／返回／异常且执行一次；Launcher resume 成功观察沿既有共享生命周期入口。本轮不新增Hook或扩共享名单。

原生定位顺序为 DexSQL → JADX → Smali，结果记录在 [原生合同](NATIVE_CONTRACTS.md)，完整逆向结果仅保存在仓库外工作／固定备份。`y0.q` 的 `jo5.f.d` 列表是实际渲染序列，`jo5.z.q` 是原生置顶结果；旧 `ui.aa.getItem` 涉及Cursor，禁止绘制时探查。新 `HomeConversationGroups` 安装时缓存字段、绑定时只读当前及相邻标量，不持有会话对象，不查库、不新增排序。可见重放修正header偏移。

**明确支持边界**：卡片仅支持已核实y0内存源；o2保留胶囊支持，卡片遇o2明确失败关闭而非假装支持。`MainUI.onCreate` 依据 `jo5.x.e` 还可选择 `po5.u`；该分支本轮未接入／未验证。Recycler及其他适配器不在当前支持范围，不将y0构造调用写成唯一首页路径。

## 卡片实现与原生业务保留
两种样式互斥，共用五档阴影与独立默认关闭玻璃。卡片在现有行内拼接Outline／描边／阴影：只有真实组首／尾保留上下4dp内缩，左右8dp、圆角最大24dp，组内扩展轮廓取消上下胶囊边界；无会话不创建空组。不修改原顺序、列表容器、holder、普通tag、背景、Z、行高和点击／长按。玻璃仍是渐变边缘光学，不是实时模糊。Canvas／Outline替身验证几何与调用，不证明真实像素拼接。
关闭与失败仅清本代overlay／监听、比较恢复自身裁剪／Outline；清理失败保留恢复义务与额度，旧代未退出禁止重装。128行／2列表和有界回调机制保留，不新增线程、轮询或强制重刷。

## SNS：已定位源码缺陷与不能唯一归因的设备日志
前版把已经原生写入、只需UI重发的publication（status3）与删除／可见性决策共用64项pending。仅新决策能挤出publication，因此连续96条原生写入能在worker开始前将publication排满，随后32条报告 `RejectedExecutionException`。实际生产安装器旧码对照退出1，原日志见 `logs/sns-before.log`；不是只构造了一个自制队列模型。

修正满队列时优先合并最旧可重复publication，保留最新窗口，不驱逐已接受的删除／可见性证据；全为决策时UI publication可以不入队，第65个决策仍明确拒绝。无队列扩容、无额外CAS、不更改评论逻辑、删除判据或账户／存储身份校验。状态retained3、删除2、不可见1、可见0，原内容列CAS与Improve原生UPDATE发布不变。

另将submitted的释放放入 `context.submit(this::drain,this::workerExited)` 的实际afterExit，TaskOwner归还槽位后才续派，关闭／迟到回调只处理本代。真实TaskOwner锁与Future.isDone形成完成尾部窗口，验证仅一个worker持有槽位且后续决策继续。

截图只有异常类型和首个模块栈位置，错误生成器不记录message，行号也可能经编译映射；因此**可达源码缺陷已定位并修正，但不能凭该截图唯一认定设备当次触发路径，实机不再报错仍待复验**。纯决策超过64仍拒绝是必要边界，不能宣称任何负载永不拒绝。

## 配置／降级兼容
- 唯一新增 `home_capsule_list.style`：Integer、0胶囊／1卡片、默认0、INCLUDE。原enabled／shadow／glass默认与含义不变，旧ID／路由保留，无新增数据库／附件类型／通信接口。format3写入、1／2／3读取，数据库版本2、文件名、ZIP外壳不变。
- 真实前版0742c8e与当前同为1.0.139／148、format3。分别编译未经改写的历史core／ConfigStore／archive／media，与当前实现做12条存储／备份路径：旧版→新版默认胶囊；新版两样式×开关两态→旧版修改enabled／shadow／glass／旧设置并保存→再升级。未知style透传保留、旧版不执行卡片；Unicode、四个关闭状态的图标附件字节相等，非法style -1／2拒绝且原存储不变。
- `HomeListStyleStoreTool` 是独立测试入口，不替换生产Codec／Store解析器；重用已有Android／AtomicFile／SQLite／PNG／IPC显式替身。见 `config-style.json`、`logs/config-final.log`。
- 固定历史format2 `f1cc2623b3c3e22e573d0099d09bf25bac7b0081`（1.0.139／148）未经改写的直接读取按预期拒绝format3。既有 `config_compat.py prepare/restore` 另12条二进制／备份ZIP往返保留两样式、开关、旧版编辑和原件；不自动改实时存储，不等于直接覆盖降级。见 `config-style-historical.json`。
- 最低已发布兼容基线仍未建立。本次未改变Codec／Store／Provider／诊断实现，现有损坏／超限／策略／未知与非法输入／故障保留和诊断隔离检查在真实实现重跑通过，记录于config-final；平台事务／保留数据覆盖安装及宿主连接仍需实机。

## 预算与真实持有（本轮所有声明和全局上限均未调整）
当前64个功能数据来自真实 `FeatureResourcePlan`，见 `logs/budget-final.log`。准入权重不等于进程RAM。

| 类别 | 全局原总额→本轮总额／上限 | 本轮增量与依据 |
| --- | --- | --- |
| 缓存字节 | 778280960→778280960／778313728B | 增量0，余32768B；首页532480B＝128×4096+8192，覆盖128行状态／shader／6层阴影及2列表弱索引和清理债，新增字段缓存与边缘标量沿原额度。SNS32768B／128项不变。 |
| 缓存条数 | 22464→22464／65536 | 增量0，首页1个额度登记，SNS128项；未增加持有会话或媒体。 |
| 修改／观察／后置／作用域 | 523／32／247／6，均不变；上限4096／4096／1024／1024 | 首页0独占修改、1after声明，既有共享home_surface物理分区5不变；SNS11modify、3after。无新Hook与共享资格。 |
| 通用／转交句柄 | 1326／499，均不变；上限各8192 | 首页4／1、resourceLimit5；SNS31／2、resourceLimit32。清理失败继续计费，未接收资源回滚。 |
| 任务／队列／线程 | taskSlots147→147／2048 | 首页0任务、不增线程；SNS2任务槽声明不变，本次生产仅单worker、pending64，不扩统一两工作线程或队列上限，afterExit沿已有接口。 |
| 能力租约 | 66→66／1024 | 首页／SNS均0新增，无第三方私有资源。 |

移除pending.stream临时分配，队列仅扫描有界64项，报告与提交移至锁外；高频首页只做已缓存反射的三个位置读取，不做磁盘／网络／解码／反射查找／日志。没有为了通过检查减能力、放宽白名单或扩大预算；长期CPU／GC／流畅度未实测。

## 独立性与关联验证
既有home_surface／resume共享管理器未改。首页样式专项覆盖胶囊和卡片对所有直接准入绑定消费者双向启停、原生一次／异常、独立关闭；240次样式重装、128／129行、2／3列表、失败回滚、overlay移除失败保留与重试、代际隔离均通过。更大首页图覆盖首页扩展及11关联消费者、121物理目标、80次整体重开，冷启动覆盖首页500／沉浸140断言；并未将本轮未单独重跑的完整 `check_immersive_first_chat.py` 宣称为通过。
SNS套件覆盖真实安装器、共享查询／写入、Improve、startup／replacement／refresh／write、账户代际与关闭。新96publication爆发、TaskOwner退出尾部、64／65决策边界通过；真实ResourceScope32／32及33拒绝，失败清理与独立关闭通过。所有原生body／平台边界是显式JVM替身，不是ART或像素验收。

## 命令、退出码、失败历史与输入身份
有效命令／退出码和日志路径见 [results.json](results.json)。SDK最终1011项生产输入不变，API102、真实Android SDK和Compose编译器、Java／Kotlin均0、无重复类；`production-inputs.json` 保存验证输入，`sdk-validation.json`／`sdk-result.json` 是回执。本轮测试入口与文档后续更新不改变生产输入，交付前再用现成 `sdk_validation.load_sdk` 核实身份。

保留失败记录，不用最后tail命令返回0冒充检查成功：
1. `sns-before` 退出1，为旧生产缺陷对照；当前sns-final退出0。
2. 初次 `runtime-first` 退出1，夹具误用真实Outline不可公开访问字段；已改真实getRect合同，runtime-second和最终53085断言均0，不改生产API迎合夹具。
3. 初次 `project-final` 在180秒工具超时后KeyboardInterrupt，没有成功exit记录；保留日志，300秒的project-close真实退出0。最终新增测试入口与文档后project-delivery也真实退出0，另存日志，不覆盖失败历史。
4. 早期编辑器脚本语法／替换未命中的未交付尝试仅保留仓库外，不写入生产最终内容。

## 验收边界与交付
- 源码：更名／互斥两样式／阴影玻璃共用、有限源卡片、SNS可达队列缺陷与实际退出调度已修正；不包含po5.u或o2卡片适配。
- 本地：SDK／API102／Compose、JVM／静态／配置往返通过，仅证明已登记范围；旧阴影用户验收确认不迁移为本轮卡片或SNS通过。
- 待用户实机：已支持路径卡片分组与接缝、滚动／置顶变更／空或单组、两样式和阴影玻璃启停、主题、原生触摸／头像角标、关联功能同开与各自单独关闭；朋友圈正常刷新与密集写入时提示及报错是否恢复。请在可接受装新版风险时由用户操作，不自动进入微信。
- Android／R8、ART、真实像素／触摸、保留数据覆盖安装、至少60分钟关闭／单开／多开／反复启停内存／GC／CPU／帧耗时均待验收，不记通过。
- 无本地执行环境阻塞；不等待CI。固定备份 `/storage/emulated/0/1-Nice备份/home-list-style-20261207/`。统一中文提交及实际push、远端同SHA、工作区／暂存区清洁与备份字节核对的最终回执放该备份的 `git-close.json`，不在提交前伪写成功。
