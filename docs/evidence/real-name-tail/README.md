# 实名尾字移植审查记录

> **用户实机验收更新（2026-12-02）：** 提交 `9a6fe1998fe71b3d233f631b14337c94f79030e0` 正常推送 `dev` 后，用户明确反馈“实机验收成功”。基本功能登记为用户已验收，不扩写为量化性能、Android/R8 或本地夹具未覆盖的全部路径均通过。以下记录保留当时检查、失败与授权快照。

> **提交阶段授权更新：** 用户在源码和本地验证完成后明确要求“可以推送的话就提交推送，我实机验证”。本次据此将功能、共享适配器、回归夹具及文档统一中文提交至 `dev` 并正常推送；版本保持 `1.0.136／145`。提交前已联网确认远端 `dev` 等于基线 `8fe832c1172bde79f3cbe0c0aede49eb316925ae`，并核对最终 SDK/API102/Compose 的 900 项生产输入全部未变。本次仅补交付文档并清理一处测试夹具空行的尾空格，生产源码未变，不重复运行已通过的生产检查。实际提交 SHA、远端一致性和干净工作区以 Git 回执及本次对话最终交付为准；不追踪 CI。以下“未暂存／未提交／未推送”和基线 HEAD 均保留为移植阶段的授权前快照，新授权覆盖旧限制。

本记录描述当前工作区源码、实际运行的本地检查和剩余缺口，不是完整功能验收或设备报告。来源仓库保持只读。

## 任务现场

- 目标：独立「功能 → 群聊功能 → 实名尾字」，保留来源的消息／可见成员补查、成功实名缓存、前缀、性别／地区和分段样式，并接入 Nice 配置、备份、生命周期及资源管理。
- Nice 最终现场为 `dev@8fe832c1172bde79f3cbe0c0aede49eb316925ae`，与已记录基线一致；来源为 `pl/dev@678d1bf887926c077eceacdd17f0989f3bd402dc`。Nice 的修改和新增文件均保留在工作区，暂存区为空；来源工作区干净，未修改。未提交、推送或重新同步远端。
- 当前阶段：独立功能已接入真实 RuntimeFeatures／RuntimeServices 安装链。当前工作树已全新编译 SDK/API102 注册依赖图（486 Java + 312 Kotlin），smoke 7 项、安装矩阵 2,252 条断言通过，含独立 Pat before-Hook、缓存消息刷新、头衔／尾字 40 轮与资料页／尾字 20 轮。另有七类真实服务故障 59 项、18 项 ConfigStore／备份恢复 69 项通过；项目聚合检查退出 0（实名核心 3,929 项）。最终全量 Android SDK/API102/Compose 编译通过，900 项输入无漂移、80 个依赖、0 重复类；共享聊天昵称／转账查询适配器回归 1,975 项通过。资料页共存仅覆盖 owned query 固定 native 回退；provider／header UI、DEX 成功定位及设备行为仍未验证。
- 本轮未运行 Gradle、构建 APK、操作手机／微信或追踪 CI，未修改来源仓库。

## 完整生效链

源码链为配置 schema／持久化与宿主配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → [RuntimeFeatures](../../../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java) → [GroupRealNameTailFeature](../../../runtime/src/main/java/com/nice/mm/runtime/features/realtail/GroupRealNameTailFeature.kt) → [GroupRealNameTailServices](../../../runtime/src/main/java/com/nice/mm/runtime/host/realtail/GroupRealNameTailServices.kt) → 原生消息／昵称绑定／查询回调 → 独立 store 和共享昵称表面 → 代际失效与清理。本次安装夹具从真实 `FeatureRegistry.apply` 开始执行，未把 UI 配置通知或真实跨进程行为计为执行通过。

支持范围为微信主进程 `com.tencent.mm`、精确 native version `3180`、应用 ClassLoader。安装在控制工作线程完成；真实 HostDirectory 通过能力租约取得账户和数据库身份。性别／地区预取分支另需 DEX 能力；该分支不在本次实际安装矩阵的开启配置中。

| 精确目标 | 阶段与所有权 | 本地证据边界 |
| --- | --- | --- |
| 实例 `com.tencent.mm.ui.chatting.viewitems.b0.p(h0,gk5.d,e9,String):void` | 宿主成功后绑定昵称行；仅头衔／尾字经专用共享链，固定尾字外层、头衔内层 | 两个实际 installer 同开，宿主调用一次；接收者、参数、结果及宿主异常身份验证 |
| 实例 `com.tencent.mm.ui.chatting.component.q2.w0():void` | 宿主成功后刷新原生昵称显示门禁；同一昵称共享链 | OFF 保持隐藏，ON 恢复两方贡献；不能据此认定设备实际像素已验收 |
| 静态 `com.tencent.mm.plugin.messenger.foundation.a2.b(p0,pc5.p35,tn3.e5):q0` | 经 `SharedPaymentMessages` 的独立功能订阅，先调用宿主，再读取成功结果与原始 PB 载荷 | 验证 `q0.a` 的存储正文无 sender 内容时，原始 PB 前缀和 XML `fromusername` 两种回退均发起正确成员查询；单订阅 b，c 通过原生委派到 b，不重复订阅 |
| 实例 `nv3.r.gj(pc5.cc5,String):ov3.p`（`classes11.dex`） | 独立 before-Hook，`MESSAGE_QUERY` 开启时接入；第二参数是 room，Pat 身份来自 `cc5.d/e/f/g/i`；先调度，再原样 `proceed()` 一次 | 平台／native fixture 验证精确目标、前置语义、结果及异常身份、过滤／去重、关闭与旧代回调隔离；不证明 ART 安装或实时 DEX 调用者关系 |
| 实例 `com.tencent.mm.plugin.remittance.model.i.H(int,int,int,String,com.tencent.mm.network.y0,byte[]):void` | 宿主成功后按自己持有的 scene 身份消费 `r.f`；与资料页仅在此精确目标共享 | 安装器共存 20 轮；仅验证安装器持有的 `ProfileRealNameQuery` 固定 native 回退、请求身份及响应隔离，不含 provider／header 或 DEX 成功定位 |

[消息 sender 规则](../../../core/src/main/java/com/nice/mm/core/realtail/GroupRealNameTailMessageSender.java)保留来源的群消息正文 `sender:\n` 前缀、非群 `from`、XML `fromusername` 与最后 `from` 回退顺序。原始 PB 对象只留在回调栈内，调度器仅接收经过校验的群／成员标量身份；原生 `q0.a` 仅用于核对成功入库、群聊、非自己发送和本地消息 ID。

查询适配器只读取精确响应字段 `scene.r.f`，不扫描任意字符串。前缀启用且非空时，显示“前缀 + 最后一个 UTF-16 单位”；前缀为空仍保留缓存中的有效脱敏实名。无有效实名时不单独显示性别或地区，对原生匿名占位昵称不添加身份信息。完整尾缀装饰最多 1024 字符，超限在持有样式 key／副本前拒绝。

### 来源消息触发的保留与缺口

来源 [RealNameTailFeature](</root/pl/app/src/main/java/t/mma/hooks/items/realtail/RealNameTailFeature.kt#L64>) 订阅统一消息观察器并调用 `scheduler.onMessage`。其独立 Pat 路径为 [事件 API](</root/pl/app/src/main/java/t/mma/hooks/api/message/WeChatMessageEventApi.java#L163>) Hook 显示模板入口、生成 `PatDetected`，再由 [消息观察器](</root/pl/app/src/main/java/t/mma/hooks/api/message/WeChatMessageObserveApi.java#L521>) 派发 `pat_pb`／PAT。来源 [DexFinder](</root/pl/app/src/main/java/t/mma/dexkit/DexFinder.java#L2583>) 以两条字符串定位，并在 [签名检查](</root/pl/app/src/main/java/t/mma/dexkit/DexFinder.java#L4998>) 要求非 void 返回、两参数且第二参数为 String。

**独立来源 Pat before-Hook 已接入，且与 AddMsg 成功结果订阅相互独立。** Nice 在原生模板方法执行前读取第二参数 room，并从 `cc5.d/e/f/g/i` 取得身份、模板和时间；先按群聊／成员／当前账号条件调度，再调用原生一次，保持其返回值及异常。正时间戳大于 `100000000000` 时按毫秒、否则按秒转毫秒，时间差 ±300,000 ms 内接收；非正时间戳保留来源的允许行为。去重身份由 sender／target／svrId／createTime／template 组成，不含 room，重复事件刷新去重时间。仅保留模板的 UTF-16 SHA-256／Base64 摘要，使模板文本不越过同步回调；状态最多 128 项／128 KiB。`MESSAGE_QUERY=false` 不安装该 Hook。真实安装器夹具验证了 before 语义、缓存命中／原生失败、重复／过滤、关闭与重开后的旧回调隔离。

3180 静态输入和解码证据保留在 `/tmp/nice-realtail-pat-3180-20261202`：[DEX 一致性](</tmp/nice-realtail-pat-3180-20261202/dex-input.json>)确认 `classes11.dex` SHA-256 为 `25e427d13ba8917bf1a523f1289fbc9f6f0ecf77b470306eace2c36926ebd7e8`；[模板方法 Smali](</tmp/nice-realtail-pat-3180-20261202/pat-template.smali>)与[解码回执](</tmp/nice-realtail-pat-3180-20261202/decode-receipts.json>)提供精确签名与调用片段。秒值转换来自 [JADX 的 nv3.l](</tmp/nice-realtail-pat-3180-20261202/jadx/nv3/l.java>)，未留存该转换分支的 Smali 交叉验证。Pat 调用者与同一 `q0` 入库事件的对应关系仍未核实，不能推断真实消息覆盖率。

### 设置、主题与备份

入口、搜索和已开启目录使用独立 ID `real_name_tail`、route `group-real-name-tail`；不复用资料页的 `profile_extension.real_name`。设置页使用 Nice Material3 主题、共享 Page 的单一滚动、现有开关／选择和颜色编辑器。详细默认值见[功能说明](../../GROUP_REAL_NAME_TAIL.md)。

[统一设置定义](../../../core/src/main/java/com/nice/mm/core/feature/GroupRealNameTailSettings.java)包含 18 项：6 个 Boolean、4 个文案 String、4 个颜色 String、4 个 Int 字重，均进入标准配置／备份 schema。6 个开关即时保存，另外 12 项经“保存设置”批量提交。空颜色的主题色仅用于预览，保存和恢复默认仍为空串。本次安装矩阵未执行“导出、清除、导入后真实宿主行为一致”的端到端验收。

## 预算与真实持有

预算和权重是准入声明，不是 Java／ART／进程 RAM 实测。[FeatureDefinitions](../../../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java)当前尾字声明为 `FeatureBudget(5, 9, 4, 0, 0, 1, 6 MiB, 2, 0, 0)`。

| 资源类别 | 当前声明／持有边界 | 核算和验证范围 |
| --- | --- | --- |
| 缓存 | 本功能 1 个账本、6,291,456 B（6 MiB） | 准入权重拆分：UI 3 MiB、profile 512 KiB、store／scheduler 768 KiB、worker parse／I/O 1 MiB、maps／callbacks 256 KiB、Pat 去重 128 KiB，合计 5.625 MiB；另保留 384 KiB 功能内准入余量，共 6 MiB。Pat 表最多 128 项，包含在同一账本内。以上均为 admission weights，不是 Java heap／进程 RAM 实测；功能内余量也不是全局剩余容量 |
| 全局缓存准入 | 原总声明 571,506,688 B → 577,798,144 B；原上限 571,539,456 B → 577,830,912 B | 增量均为独立 6 MiB；当前剩余 32,768 B（32 KiB），由实际 aggregate 预算回归核对，仍保留总声明不超上限断言 |
| Hook／订阅（Pat 集成后） | 尾字单开 5 个物理目标：昵称 2、before-transfer 1、AddMsg 1 经受审 adapter 管理，另有独立 Pat before-Hook 1；4 条 adapter 订阅加 1 条独占修改 | 通用句柄另按功能订阅计数；AddMsg 不是绕过共享链的独占 Hook，Pat 目标只在 `MESSAGE_QUERY` 启用时安装 |
| 通用／owned／能力 | 声明 9 通用、4 owned、2 能力租约 | 当前默认安装矩阵未开启 DEX 预取分支，不能将默认路径用量当作所有分支峰值 |
| 统一任务 | `RuntimeServices taskSlots = 0` | 专用 lane 未提交统一任务池，不再为此申报一个闲置统一任务槽 |
| 专用任务／回调 | 1 个串行 worker 槽、最多 32 个按键合并工作项；132 个普通主回调、4 个清理主回调 | [专用资源适配器](../../../runtime/src/main/java/com/nice/mm/runtime/host/realtail/RealNameTailResources.kt)使用独立共享任务池／预算；实际任务退出前继续计费，与统一 taskSlots 分开观测 |
| 行／查询／成功缓存 | 每功能 128 弱行，共享表面最多 256 行、每行最多两 owner；成功缓存最多 512；单在途查询 | 消息／可见 FIFO 门槛分别为 12／80，调度状态最多 256；不存在无界私有线程或每请求线程 |

服务通过 FeatureContext 注册 owner、能力租约、Hook／订阅和带 DeferredCleanup 的账本。关闭先失效旧代、撤销普通回调，再在专用 lane 完成最终持久化／取消和主线程行恢复；未完成清理继续持有账本与 owner。成功关闭路径已观测统一资源、专用 MAIN／CLEANUP_MAIN、专用 worker、活动 owner 和原生 Hook／生命周期订阅归零。七场景故障检查另验证取消、卸载、投递、恢复、持久化和运行中 worker 的失败债继续计费、阻止旧代未清理时重开，以及恢复后的最终释放；该场景集合不声称穷尽所有部分安装失败点。清理错误经 `reportCleanup` 上报，普通回调的 `report` 仍受代际有效性门禁约束。

## 独立性与共存

头衔／尾字的独立行 token 和贡献由[共享昵称表面](../../../runtime/src/main/java/com/nice/mm/runtime/host/chatname/ChatNameSurface.kt)统一合成并比较恢复。实际两 installer 同开为 14 个物理目标；关闭尾字保留头衔的 11 个，关闭头衔保留尾字的 5 个。两条昵称目标的功能订阅顺序均明确为尾字、头衔；关闭一侧只移除自己的订阅。

尾字内容变化时，共享表面会重新创建头衔 badge／click 绘制 span，这是既有合成行为。安装矩阵核验幸存头衔文字、badge 范围、点击范围与 LinkMovementMethod；不要求跨重排保留同一个绘制 span 对象。关闭头衔时，尾字独立 suffix 的 span 身份保留。原生 marker 身份、宿主返回值／异常身份及宿主调用一次分别断言；真实编辑弹窗触摸仍未验收。

资料页使用 before-transfer 同一响应目标但不同请求身份，是另一直接消费者。最新真实注册链矩阵中两种开启顺序各 10 轮，共 20 轮；资料页单开 2、尾字单开 5、同开 6 个物理目标，`i.H` 的功能订阅固定为 `[real_name_tail, profile_extension]`。矩阵直接取得安装器已登记的 `ProfileRealNameQuery` 发起资料页请求，按独立 scene 回包；尾字请求另选未缓存成员，核验资料页回调结果与尾字 store 各自更新，双向关闭／重装及最终释放均通过。

上述是 **owned query 的固定 native 回退路径共存**。资料页 provider 仅随安装器创建，没有执行 provider 缓存命中／保存或 header 绑定／显示；DEX 定位成功也不在该矩阵内。共存矩阵本身仍注入一处尾字 AddMsg 安装失败，核验资料页保持启用、失败尾字保留 DeferredCleanup 债，再经后续 apply 恢复。另有分开的七场景服务故障运行，覆盖其他安装／卸载、投递／恢复／持久化、账户与数据库故障，详见验证表；这不会补成 provider／header 或 DEX 成功定位证据。

## 验证证据

| 场景 | 实际命令／执行输入 | 返回码、证据与结果 |
| --- | --- | --- |
| 行／样式／弱引用／恢复失败重试 | `python3 scripts/check_real_name_tail.py --tail-rows` | `bash-de370b60fd814b16`，退出 0；真实 rows/span、20 次循环、双 wrapper 顺序、128 行、迟到绑定、原生门禁及恢复重试；新增完整装饰超限拒绝、空尾字不钉住地区和恢复测试通过 |
| 历史服务 SDK/API102 定向编译 | `python3 scripts/check_real_name_tail.py --service-sdk` | `bash-811ead99b08f444e`，退出 0；当时 122 Java + 12 Kotlin，无生产替身。该记录早于最终 Pat／关闭修正，当前源码由下述 final3 注册图与最终全量 Compose 编译覆盖，不代表 Android／ART 执行 |
| 安装图与平台／native 夹具编译 | `NICE_REALTAIL_SDK_CLASSES=/tmp/nice-realtail-installation-owned-1/sdk NICE_REALTAIL_WORK=/tmp/nice-realtail-installation-owned-6 python3 scripts/check_real_name_tail.py --installation` | `bash-8b1a3c9806774bb8`：编译和 7 项安装 smoke 通过，后因错误的绘制 span 身份断言退出 1；保留输出目录 |
| 历史 owned-7：复用 SDK 的安装器矩阵 | `bash-b59b1a2ebbf0455b` 中记录的 current-check-only 编译／执行命令；[安装矩阵](../../../scripts/fixtures/real_name_tail/installation/InstallationMatrixChecks.kt)与 smoke 重新编译至 `/tmp/nice-realtail-installation-owned-7`，复用 owned-6 的生产 overlay／平台边界及 owned-1 SDK | 退出 0，1,577 个断言；头衔／尾字每开启顺序 20 轮、单边关闭／重装、成功入库 PB／XML sender、昵称门禁、Activity 销毁、旧 Hook／主回调、宿主结果／异常及成功关闭归零。仅为当时的夹具迭代结果，不计为全新 SDK 编译；由下行 r2f 补充新的编译证据 |
| 历史阶段：r2f 全新注册依赖图与两组安装器矩阵 | `NICE_REALTAIL_WORK=/tmp/nice-realtail-profile-coexist-r2f python3 scripts/check_real_name_tail.py --installation` | `bash-4f7f05659dfe4e9a`，退出 0；全新 SDK/API102 编译 486 Java + 311 Kotlin，smoke 7 项、矩阵 2,042 条断言；标题／尾字 40 轮、资料页／尾字 20 轮。仅含 query 固定 native 回退路径；不是当前最新验证 |
| 当前全新注册依赖图与完整安装矩阵 | `NICE_REALTAIL_WORK=/tmp/nice-realtail-pat-final3-20261202 python3 scripts/check_real_name_tail.py --installation` | `bash-e241001b22084e4c`，退出 0；全新 SDK/API102 编译 486 Java + 312 Kotlin（无 SDK 复用、不含 app／Compose），smoke 7 项；安装矩阵 2,252 断言，含 Pat before-Hook、缓存消息重应用、资料页／尾字两序各 10 轮、标题／尾字两序各 20 轮；native／平台替身边界，不是 ART／设备验收 |
| 公共资源／相关直接消费者回归 | `python3 scripts/check_custom_notification_resources.py --work /tmp/nice-custom-notification-owned-1` | `bash-f9f009e4b6b041a1`，退出 0；共享、owner 与预算套件通过，包含 12,875 项 sharing 检查和 aggregate cap 断言 |
| 设置页 source-only | `python3 scripts/check_real_name_tail_page.py` 与 Compose 编译检查 | `bash-71e3721bc841434a` 退出 0：6 个即时开关、12 个草稿、Nice 空色 fallback、单一滚动与群聊路由；全量 Android SDK/API102/Compose 结果另见最终验证行。source-only 不作为触摸执行证据 |
| 容量拒绝／资源回收 | `/tmp/nice-realtail-faults-final-20261202` 的 `capacity` 场景 | 完整 6 MiB cache partition 被占用时真实 installer 拒绝，预占资源不被错误释放／覆盖；其他接受的句柄与 lane 在 retry 中释放，归还后新一代正常安装。未覆盖所有可能 byte-by-byte 临界值 |
| 真实服务七场景故障与清理债 | `python3 scripts/fixtures/real_name_tail/installation/run_faults.py --compiled /tmp/nice-realtail-pat-final3-20261202 --work /tmp/nice-realtail-faults-final-20261202` | `bash-65a07f050a7f46f9` 退出 0，59 项：cancel、unhook、restoration（含 UI 投递／持久化／TextView 恢复）、running worker、account、database、capacity 七场景；复用全新注册图，但重编当前 core／平台边界／9 个 service Kotlin overlay，不声称这是第二次全 SDK 编译。各步骤结果见[故障结果](</tmp/nice-realtail-faults-final-20261202/result.json>) |
| 账户／数据库替换与旧请求隔离 | 上述故障运行 `account` 与 `database` 场景 | 两类身份替换均令旧代失败并请求受管理重装；旧 scene／旧 Hook 不污染新 store，新账户／数据库只接受当前 scene；关闭后资源归零 |
| 独立资料页 installer 生命周期回归 | `python3 scripts/check_profile_extension.py` | 历史独立资料页检查已通过，但未将 `real_name_tail` 同开；不作为本次共存证据 |
| 实际资料页与尾字同开 | 当前安装矩阵 `/tmp/nice-realtail-pat-final3-20261202` 的 20 轮 | profile alone 2、tail alone 5、同开 6 个物理目标；固定 native 回退 query 与响应身份通过。provider 缓存／保存、header UI 和 DEX 成功定位未执行 |
| 端到端配置备份恢复 | `NICE_REALTAIL_INSTALLATION_OUT=/tmp/nice-realtail-pat-final3-20261202 python3 scripts/fixtures/real_name_tail/restore_backup_checks.py` | `bash-5dfc0bcb2f38409b` 退出 0，69 项；当前 ConfigStore／PaymentBackupArchive 导出、清除、导入 18 项并由真实 RuntimeFeatures 安装查询渲染；损坏 ZIP 与超限输入均拒绝且保留内存及落盘配置。Android 文件／API／native 是替身，性别地区关闭 |
| 项目聚合检查 | `python3 scripts/check_project.py` | `bash-a7ef1a2443ae4b8b` 退出 0；实名核心 3,929 断言，feature/resource aggregate `cacheBytes=577798144/577830912`，余 32 KiB；core suites、资源守卫、实际 feature binding 与相关本地子检查通过。该聚合不包含完整 Compose 编译、设备／ART 验收 |
| 独立 payment-page SDK 检查 | `python3 scripts/check_payment_page_sdk.py` | 历史运行退出 1：runtime 阶段通过，app 阶段使用的依赖集合与当前构建基线不匹配（缓存 Compose 1.8.0，而当前 Gradle 声明 BOM 2026.09.00，且缺 Miuix／material-symbol AAR 和较新的 API），在既有 HomeBar 源码处出现大量 unresolved。该结果不作为本功能新页面代码通过或失败的证据；本轮未修改此检查脚本 |
| 历史完整 SDK／Compose 编译 | `NICE_ANDROID37_JAR=/tmp/nice-android37-sdk/android.jar python3 scripts/check_home_bar_ui.py --report-dir /tmp/nice-real-name-tail-compose-20261202` | 旧阶段退出 0，899 项输入／80 依赖、0 重复类、无输入漂移；早于最终清理修正，最终结果见下一行 |
| 最终全量 SDK／Compose 编译 | `NICE_ANDROID37_JAR=/tmp/nice-android37-sdk/android.jar python3 scripts/check_home_bar_ui.py --report-dir /tmp/nice-real-name-tail-compose-final-20261202` | `bash-cd596a614a894692` 退出 0；[编译结果](</tmp/nice-real-name-tail-compose-final-20261202/result.json>)记录 Java／Kotlin 返回 0、900 项输入无漂移、80 依赖、0 重复类及内容调用目标通过。覆盖 app／runtime／core／script-engine 的真实 Android SDK/API102/Compose 输入，无 Gradle／APK；编译警告保留 |
| 共享聊天昵称／转账查询适配器回归 | `python3 scripts/check_chat_name_sharing.py` | `bash-fb0f4808e2b54f09` 退出 0，1,975 项；两 owner 固定顺序、宿主一次、安装回滚、短路、宿主／模块异常隔离与卸载失败保留／重试通过；不作为 ART／设备执行证据 |
| 文档链接／Git 最终检查 | 当前三份文档链接与表格、`git diff --check`、暂存区及两仓库状态 | 均通过；Nice 为 `dev@8fe832c1172bde79f3cbe0c0aede49eb316925ae`，暂存区为空，修改／新增文件保留在工作区；pl 为 `dev@678d1bf887926c077eceacdd17f0989f3bd402dc` 且工作区干净。本轮不暂存、提交、推送或同步远端 |

早期失败保留：安装矩阵曾因 ClickableSpan 识别／缺失导入或 helper、函数边界与重复调用而失败；最终修正上述夹具问题。首次 tail-rows 因夹具函数边界／导入失败，修复后退出 0；首次自定义通知 runner 因遗漏必需 `--work` 参数退出 2，使用上表完整命令后退出 0。这些失败不转记为生产设备故障，也不从记录中抹去。

### 五次 profile/tail 夹具失败与后续 r2f

主代理已收集以下五次运行的退出结果；每次都全新编译了 486 Java + 311 Kotlin 注册依赖图，且 smoke 7 项通过，随后行为检查退出 1。目录名称中没有 r2a。已知证据为本会话运行记录和保留输出目录；没有独立磁盘日志或结果 JSON 路径，不声称已生成归档。这些均为夹具断言问题，未据此修改生产共享行为。

| 保留输出目录 | 运行 ID | 原失败与修正原因 |
| --- | --- | --- |
| `/tmp/nice-realtail-profile-coexist-r2` | `bash-5e24fadd82d845c6` | `Independent callback subscription order`：错误地按启用先后预期回调顺序，改为专用适配器规定的固定 `[real_name_tail, profile_extension]` |
| `/tmp/nice-realtail-profile-coexist-r2b` | `bash-c461467bcd73481e` | 部分安装失败后立即要求尾字归零，忽略尚未完成的 DeferredCleanup；当时 owned 1／句柄 1／账本 6,291,456 B 仍正确计费。改为先断言保留债，再经后续 apply 清理与恢复 |
| `/tmp/nice-realtail-profile-coexist-r2c` | `bash-0925c642c2374ec2` | `Shared Hook independently delivers tail response`：`populate` 已完成该 scene 回包，测试却重复消费同一 scene。改为发起独立请求后验证独立响应 |
| `/tmp/nice-realtail-profile-coexist-r2d` | `bash-4e0e9d0f68864c75` | `Tail scheduler accepts an independent message request`：新请求仍使用已有成功缓存的成员，被调度器按 eligible 正确拒绝。用于独立请求的成员改为未缓存成员 |
| `/tmp/nice-realtail-profile-coexist-r2e` | `bash-d70241d800644a19` | 资料页单独关闭后错误调用 `assertTailReleased`，将仍启用的尾字资源当作泄漏。改为核验尾字资源和共享目标仍被其持有 |

r2f 在上述夹具修正后退出 0，完整命令、编译范围及 2,042 个断言见验证表。其通过范围不扩展到 provider／header、DEX 成功定位或完整故障矩阵。

### 缓存成员消息重应用：独立的生产缺陷对照

来源 [RealNameTailFeature](</root/pl/app/src/main/java/t/mma/hooks/items/realtail/RealNameTailFeature.kt#L72>) 在消息成员已有成功缓存时仍应用到其已绑定行。此前 Nice 的消息入口只调用 `scheduler.onMessage`；缓存成员会被 eligible 拒绝新查询，已被原生重写的昵称行也就没有重应用。这是新增回归实际复现的生产行为缺陷，不能与上面五次夹具失败混为一类。

旧生产对照命令：`NICE_REALTAIL_WORK=/tmp/nice-realtail-cached-refresh-old NICE_REALTAIL_SDK_CLASSES=/tmp/nice-realtail-profile-coexist-r2f/sdk python3 scripts/check_real_name_tail.py --installation`。主代理已收集退出 1：复用 SDK 的生产 overlay／夹具编译及 smoke 7 项通过，在 `Cached incoming sender reapplies its tail to an existing row` 断言失败；这不是全新 SDK 编译。

[当前生产消息入口](../../../runtime/src/main/java/com/nice/mm/runtime/host/realtail/GroupRealNameTailServices.kt)已在 `scheduler.onMessage` 后检查 `store.hasTail(member)`，复用既有 `refresh` 主回调键合并 `refreshRows`，不新增 Hook／线程或调整预算。[专门回归](../../../scripts/fixtures/real_name_tail/installation/MessageRefreshChecks.kt)已接入安装矩阵入口，核验缓存成员重应用及不重复查询。修正后命令仅将上述工作目录改为 `/tmp/nice-realtail-cached-refresh-fixed`，仍显式复用 r2f SDK；`bash-e431c76e81bf425e` 已由主代理收集退出 0，当前生产 overlay 重编通过，smoke 7 项、新增缓存刷新与 profile／title 矩阵共 2,056 个断言通过。此结果为 SDK 复用迭代；其后的全新 final3 注册图、七场景故障、真实配置备份恢复、项目聚合及最终全量 Compose 检查也已通过，分别见上表，不合并计数。

### 关闭清理的生产问题与 Pat 夹具迭代

全新 `/tmp/nice-realtail-pat-final2-20261202` 注册图编译通过，随后 smoke 报 `Real-name UI cleanup unavailable`。这是重复关闭可能在 cleanup lane 完成后再次投递 query-close 的生产清理问题；当前 `cleanupComplete()` 及 query-close guard 已修正，final3、七场景故障和最终 Compose 均通过。随后复用 SDK 的 debug、debug2、debug3 分别发现测试时钟不一致及两处重复 DIRECTORY 注册，属于夹具错误，已修正；debug4 通过 2,252 项，再由 final3 补上全新编译证据。各历史输出目录保留，详情见[安装夹具说明](../../../scripts/fixtures/real_name_tail/installation/README.md)。

## 交付边界

上述证据证明真实注册链可安装，并在明确的 Android／API102／3180 边界替身上执行所列场景。生产 RuntimeServices、FeatureRegistry、RuntimeFeatures、服务、调度器、存储、专用资源池和共享适配器均使用真实实现；替身提供平台投递／文字绘制与精确 native 边界。当前源码和本地验证已完成，包含独立 Pat before-Hook、缓存成员重应用、账户／数据库替换、配置导入后的查询渲染以及七场景故障债。资料页／尾字的 owned query 回退共存已验证；provider 缓存／保存、header UI、DEX 成功定位及性别／地区预取分支仍缺执行证据。Pat 调用者与 AddMsg 的实际对应关系也未确认，不据此推断设备消息覆盖率。

Android/R8、真实 ART Hook、微信数据库／网络、像素／触摸、同条件关闭／单开／多开及至少 60 分钟的线程／队列、内存、GC、CPU 和帧耗时均待验收。本轮未运行 Gradle／APK、操作手机或追踪 CI；修改保留在工作区，不暂存、不提交、不推送。最终 Git 与文档检查见上表。
