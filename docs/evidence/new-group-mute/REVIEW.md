# 新加群免打扰：源码、本地验证与提交审查

## 1. 任务现场与交付口径

- 日期：2026-12-06；仓库 `/root/Nice`，分支 `dev`，远端 `vip772/Nice`。
- 基准及直接前版：`28f5a6cd20451b54cc1e5d90671c905c92b6ed7c`；恢复执行时全部本任务未提交代码、测试与记录保留，暂存区为空。最终 fetch 前版与远端相同，左右差异 `0 0`，见 `receipts/remote-final.txt`。
- 用户目标：在「功能 → 群聊功能」增加独立默认关闭的「新加群免打扰」。开启期间本人新入群才提交微信原生免打扰；旧群不改，后续手动取消不覆盖，关闭不恢复已静音群。
- 这是新增原生适配，不是沿用某个 pl 功能的移植；本轮只读分析授权的微信 8.0.78／3180 APK，未修改来源 APK。保持 Nice 1.0.139（148）。
- 固定清单：①现场与原生链取证、②功能与管理接入、③本地验证和审查归档、④固定备份及中文提交推送。本文归档完成前三项（3/4），最后一项以仓库外实际 Git 回执闭环，不提前声称已推送。
- 最新有效授权：「继续，中间不要停，全部完成后提交推送」。不运行 Gradle、不构建 APK、不操作微信、不追踪 CI、不下载构建产物。

## 2. 完整生效链与宿主合同

`NewGroupMuteSettings.ENABLED` → 统一 Schema／ConfigStore／备份 → 既有配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → `NewGroupMuteFeature` → `NewGroupMuteRuntime`／`NativeGroupMute` → 微信 room SDK 操作及联系人保存。

唯一 ID `new_group_mute`，配置 `new_group_mute.enabled`（Boolean、false、INCLUDE）。群聊分类、搜索、已开启目录、实际页面和返回群聊路由一致；页面使用 Nice `Page`／`PaymentSwitchRow`，分类入口52dp，无新增说明段落、子选项或其他功能联动。无新权限、数据库、附件或格式。app 留存 Compose，runtime 不引用设置 UI。

只在已核实的3180主进程 `com.tencent.mm` 安装；使用 HostEnvironment 的宿主加载器，要求账户和原生成员／联系人存储可用。安装时精确校验字段、静态属性、参数与返回类型；无猜测签名或未验证版本备用 Hook。资源不够、缺失或签名不符明确失败并回滚，不以入口存在宣称业务已运行。

| 声明类及完整签名 | 类型与阶段 | 判定与宿主语义 |
| --- | --- | --- |
| `com.tencent.mm.plugin.messenger.foundation.v.b(pc5.yt4,String,byte[],boolean,boolean,int):void`（静态） | `FeatureContext.modify` 独占；调用前捕获，成功后应用 | 参数索引4初始化直接透传，索引3 GetContact 不统一排除；旧记录含本人不处理。旧非空且不含本人为明确缺席；旧空／未知需本人 JoinTime 不早于本次开启。宿主恰好执行一次，参数、结果及宿主异常原样保留。 |
| `b41.u1.t(String,ArrayList,String):boolean`（静态） | `FeatureContext.modify` 独占；调用前捕获，返回true后应用 | 本人 owner、added 含本人、previous 不含本人。普通建群 qn.o 与 OpenIM l81.q 成功分支传本人，加别人 qn.m／l81.n 传 null。不再 Hook qn.o。 |

DexSQL 查目标与调用者 → JADX 阅读 → Smali 核对分支，选择必要片段归档到 `native/`，并附原始方法／调用者查询日志；不提交 APK、完整反编译树或用户数据。`native/contact-sync.smali`、`create-members.smali`、`created-members-callers.log` 对应两个入口；`server-clock-read.smali` 对应 `b41.md.e()` 原生服务器秒时钟，未同步时仍由宿主回退本地时钟。时间按无符号秒处理。

应用前复核代际、账户、原生成员落库已含本人；读取最新 `y3` 联系人，以 `r3()` clone。通过 `uf0.e.bj(room)` 选择普通／OpenIM后端，`pe5.f.h(room,0,push).b()` 后 `K2(0)`、`j4.p0` 保存，repairer 保留 push 0／6／7。后端为空、空操作、保存返回≤0报告；不因联系人默认通知值0跳过原生提交，不重试可能已进入 oplog 的操作。原生队列送达没有服务端确认保证。

## 3. 生命周期、独立性与间接依赖

- owner、权重条目及两Hook均归属 FeatureContext，`resourceLimit=4`。关闭先失效；所有进入回调退出前保持 owner／缓存计费，`cleanupComplete = !live() && entered == 0`。清理失败保留债，显式重试，旧代未清完不得重开。
- 同时最多8个进入的成员回调；同群一个 inFlight。初始化／非群尽早透传；成员列表最多5000，房间／本人标识最多128 UTF-16单位。超限报告并保留宿主原行为，不延迟重试。主线程不做额外成员存储读取；意外主线程调用报告后透传，不自动静音。
- 原生提交开始前再次核对代际和账户；已开始的提交＋联系人保存完成一次，关闭不撤销，不重放。无新业务线程、统一任务、常驻队列、轮询、定时扫描或逐条成功日志。安装期定位反射，事件不重复查找方法。
- 跨 observe／after／scoped／modify／专用注册器检索，两新增目标当前仅本功能独占。HostDirectory 对 u1 另行只读反射，不占同一目标；未放宽任何共享白名单。
- 资料页 `InitialGroupJoinObserver` 已在 qn.o 成功路径观察，qn.o 内部调用 u1.t，是直接嵌套关联。实际生产观察器／ProfileResources／JoinTimeRecovery 与新生产安装器一起验证80轮，两种开启和关闭顺序保留双方结果；不是完整资料页所有业务的实机验证。
- 进退群／改名／红包／防撤回与成员、数据库写入有间接依赖。成员落库由原生调用完成；新功能额外保存 rcontact 通知字段，群进退观察关注 chatroom 的 memberlist／roomdata；不消费其事件，不删除其状态。关联共享数据库适配器九DML、七事务及两 AddMsg 的全部直接消费者回归已复用并核实有效，未改变适配器实现。

## 4. 预算与真实持有

预算是准入权重，不是 RAM 实测。旧功能能力、申报和共享白名单不减少；没有为通过检查压低新增功能真实峰值。

| 类别 | 基准总额 | 本功能增量 | 当前总额／上限 | 持有与限制 |
| --- | ---: | ---: | --- | --- |
| 缓存权重B | 744194048 | 33554432（32MiB） | 777748480／777781248 | 原上限744226816同增32MiB，余32768B不变；开启时整体预留 |
| 缓存条目 | 22462 | 1 | 22463／65536 | 一个 DeferredCleanup 状态权重条目 |
| 独占修改目标 | 521 | 2 | 523／4096 | 两条精确静态成员入口 |
| 通用／owned句柄 | 1317／497 | 3／1 | 1320／498，各上限8192 | 两修改＋一个owner；实际退出才释放 |
| observe／after／scoped | 32／244／6 | 0／0／0 | 保持；上限4096／1024／1024 | 无新增共享目标 |
| 统一任务／能力租约 | 147／66 | 0／0 | 保持；上限2048／1024 | 不创建新线程和后台队列 |
| 功能数 | 62 | 1 | 63／256 | GROUP 7→8 |

声明为 `FeatureBudget(2,3,1,0,0,1,33554432,0,0,0)`，定义、`FeatureResourcePlan` 生成分区及 RuntimeServices 管理器共同检查准入。全局总额由当前定义读取，见项目日志 `RESOURCE_TOTAL`；上限数值以源码为准。

初稿32KiB只覆盖小状态对象，复核 `u1.m → a3.K1` 后否定：原生会取成员串、split为String数组并生成LinkedList，属于功能额外触发的分配，不能漏报。按正常受支持5000成员、每标识128 UTF-16单位，原字符串约1.3MiB，split字符及数组、String／链表节点与联系人浅副本等保守计每回调4MiB，8并发32MiB。捕获后不保留旧成员列表，apply只保留当前列表；不存在跨功能重复成员缓存可移除，因此上限按实际工作集等量增加。成员API返回后才可检查规模；异常超大原生数据库行先发生的分配、超出上述输入假设的内容，并不受该后置检查硬限制，不将32MiB表述为任意输入的硬内存封顶。

## 5. 配置与版本降级兼容

最低已发布兼容基线：**未建立**。本轮直接前版28f5a6c和当前工作树均1.0.139（148）、写format3／读1/2/3，SQLite2、ZIP外壳、Bundle接口和附件格式不变。旧版不执行未知新功能，format3保留合法未知字段及false默认值，编辑／保存／导出后再升级仍恢复。新字段 INCLUDE；敏感排除项与宿主已知投影不变。

使用真实前版core及ConfigStore／PaymentBackupArchive／PaymentMediaStore，对false和true各验证同一保留存储目录旧版编辑再升级、以及新版备份→旧版导入编辑导出→新版导入，共4例、每例4附件，无需转换，见 `receipts/compatibility-final.json`。恢复套件另覆盖损坏、非法类型／策略、超限、原子提交失败和附件回滚；配置失败时真实 ConfigProvider 独立读取诊断与恢复。Android／AtomicFile／SQLite／PNG／IPC是明确替身，未证明真实覆盖安装或旧APK平台行为。

更早 `f1cc2623` format2 APK仍不能直接读format3；既有显式离线转换及两组真实历史存储往返证据保留在 `receipts/historical-compatibility-final.json` 和恢复日志，不把本轮直前版通过扩大为所有历史APK可直接降级。参见 [兼容规范](../../CONFIG_COMPATIBILITY.md)。

## 6. 当前工作树验证

所有下表有效返回码为0，原始 `.log`／`.rc` 在 `checks/`。SDK最终输出为 `sdk-final-ui`；较早 sdk-release 缺少最终返回路由，未用作最终交付依据。`load_sdk` 再核对1006份当前生产输入一致；未重新编译的调用明确标为复用产物。

| 检查入口／命令 | 有效证据名 | 结果及边界 |
| --- | --- | --- |
| `NICE_SDK_OUTPUT=/tmp/nice-new-group-mute-20261206/sdk-final-ui python3 scripts/check_payment_page_sdk.py` | sdk-final-ui；`receipts/sdk-validation.json`、sdk-report/ | 1006生产输入、Android SDK／API102／Compose全源码类型编译，重复类0；无Gradle／APK／R8 |
| `python3 scripts/check_new_group_mute.py --sdk-classes /tmp/nice-new-group-mute-20261206/sdk-final-ui` | runtime-complete | 新功能262断言；普通／OpenIM、GetContact、初始化与旧群、手动取消、账户、20启停、宿主异常一次传播、保存失败、安装回滚／卸载债与重试、5000/+1及128/+1、实际退出；资料页观察器共存80轮768断言，8/+1并发、提交中关闭 |
| `export JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64; PATH="$JAVA_HOME/bin:$PATH" python3 scripts/check_project.py` | project-jdk17 | 完整项目静态／核心回归、资源总额、XML／身份与目录守卫；不涉及Android/R8 |
| `NICE_NEW_GROUP_MUTE_COMPAT_REPORT=/tmp/nice-new-group-mute-20261206/compatibility-final.json NICE_CONFIG_STORE_COMPAT_REPORT=/tmp/nice-new-group-mute-20261206/historical-compatibility-final.json python3 scripts/check_payment_restore_runtime.py` | restore-release | 真实Store89断言、损坏与回滚、独立诊断、历史转换及本功能直前版4例／4附件；平台存储及IPC为替身 |
| `python3 scripts/check_group_leave_sharing.py` | group-sharing | 14763断言，九DML所有直接owner、七事务、两AddMsg、20代双向及失败重试；JVM宿主ABI |
| `python3 scripts/check_group_leave_installer.py` | group-installer | 145断言、24启停、8开关组合；部分依赖为替身，非完整原生RuntimeServices图 |
| `python3 scripts/check_group_leave_membership.py` | group-membership | 53断言及生产SQLite投影；非设备数据库 |
| `python3 scripts/check_group_rename.py` | rename | 真实安装器、专属lane／timer边界、20重开；原生发送为替身 |
| `python3 scripts/check_disable_hot_update.py --sdk-classes /tmp/nice-new-group-mute-20261206/sdk-final-ui` | hot-update-final | 1012断言及DPI双序关联；DEX／宿主替身 |
| `sys.path.insert(0,"scripts"); from sdk_validation import load_sdk; load_sdk(Path("/tmp/nice-new-group-mute-20261206/sdk-final-ui"))`（Python，导入sys及Path后） | final-source-identity | 1006当前生产输入一致，复用最终SDK编译，不是再次构建 |

未变化的公共适配器不重复开展无依据的全功能排列；本地关联回归不能证明任意可信脚本、所有功能同开的设备行为。最后文档／证据归档后的路径、格式、文件范围和输入一致性检查由 `receipts/prepublish-check.json` 记录，随后 Git 提交推送以固定备份回执为准。

### 失败与纠正记录

有效结果之外的历史 `.log`／`.rc` 归档在 `history/`，不覆盖或伪称全部首轮通过：

- 夹具 HostIdentity.sources 为空、测试构造无效FeatureBudget：修正夹具与输入，不放宽生产校验。
- 关闭逆序导致状态权重未释放：修正生产 `cleanupComplete` 的失效且实际退出条件，并回归正常释放、在途计费、关闭／重开和失败债。
- 初版只看联系人默认通知值导致漏提交、GetContact统一排除、时钟和建群入口覆盖不足：按原生证据更正，不保留猜测备用路径。
- 32KiB未覆盖原生成员分配：按本审查32MiB依据重新申报，更新总上限及严格容量断言。
- 群员头衔卡位置守卫和新增返回路由：保持旧入口相对顺序，补真实返回与源码合同。
- 共存Handler夹具 `postDelayed` 返回true却不执行清理，造成profile FAILED：使用有界排队／drain；未放松生产资料页清理标准。
- 默认JDK21触发既有entryvisibility Handler的 `this-escape`／`-Werror`：有效项目检查使用项目JDK17；不修改无关生产或压制告警。文件名 project-final-pass 不代表其返回码成功。
- 前台终端超时与一次非法内联JSON不是仓库成功证据；恢复后后台执行并读落盘回执。无效工具调用不计通过。

## 7. 交付边界与实机验收

源码、SDK类型编译及上表允许本地验证已完成。归档、备份和Git闭环不等于实机通过：本功能实机 **0/1**。不存在本轮Android/R8、ART、服务端送达或60分钟测量证据；没有操作手机或查询CI。

待用户统一验收：

1. 已有群不改；邀请／扫码／本人建群／OpenIM新群在原生群设置显示免打扰，实际通知符合微信原生行为。
2. 手动取消后同步、重进和重启不重复静音；退群再入群重新处理；关闭不处理新群、不恢复已静音群。
3. 登录初始化、历史迁移、离线重连、账户变化，入群与开启／进程重启同秒，以及原生服务器时钟未同步／跳变。未知历史和同秒只能按现有证据判定，仍可能漏处理或误接纳，不以本地夹具消除这些限制。
4. 自动静音与手动改联系人同时发生的原生竞态、异常主线程入口、原生后端失败和oplog送达；不承诺原生事务之外的原子性。
5. 资料页进群时间、进退群、改名及红包／防撤回关联功能同开与双向关闭；真实保留数据升降级、备份及附件恢复。
6. 同设备／版本／刷新率与操作条件的关闭、单开、多开、反复启停，至少60分钟内存、GC、CPU、线程／队列及帧耗时。无数据不宣称零掉帧、RAM上限或内存收益。

最终提交、推送、远端同SHA和干净工作区回执放在用户固定目录 `/storage/emulated/0/1-Nice备份/new-group-mute-20261206/final-delivery/`，不为回填本提交SHA制造第二个自引用提交。后续摘要应引用实际回执，不能只引用本文的待执行授权。
