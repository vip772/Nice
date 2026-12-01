# 好友直达：独立宿主链与资源审查

审查基准：`dev@d8b8def94397cf693d521b52c7bcaff3864f949b`，2026-12-01。主代理与运行时代理同时在共享工作树实施三项需求；本记录不将其他代理的未提交修改视为本代理修改。本代理拥有目标群查询、专属 JVM/SQLite 测试与本文；不修改其他生产文件、全局额度或既有功能预算，不暂存、提交、推送。

## 范围与宿主合同

已阅读当前 AGENTS、UNIFIED_FEATURE_CHECKLIST、FEATURE_ONBOARDING、HOOK_COMPATIBILITY、HOST_FOUNDATION，以及 FeatureBudget、FeatureResourcePlan、FeatureContext、TaskOwner 和当前浮动统计、目录、头像、私聊跳转、主题实现。使用 HERO 与 MD3 原生参考；运行时复用 Nice 已有原生主题桥，不引入 Compose/Material UI 运行时依赖。

微信范围沿用 8.0.78（3180）、主进程 `com.tencent.mm` 和实际 Application ClassLoader。以下声明从当前生产适配器及原有 [群统计宿主合同审查](../floating-group-statistics/REVIEW.md) 核对，本轮未重新反编译 APK，不能表述为本轮已验证设备 ART：

| 调用/来源 | 已登记声明与用途 | 新增 Hook |
| --- | --- | --- |
| 就绪 | 静态 `gp0.j1.a():boolean` | 0 |
| 当前账号 | 静态 `b41.y1.u():String` | 0 |
| 当前数据库 | 静态 `gp0.j1.x():gp0.b0` → 实例字段 `gp0.b0.f:qf5.k0` | 0 |
| SQL | 数据库包装器实例 `B(String,String[]):android.database.Cursor`，具体反射声明在安装工作线程校验 | 0 |
| 头像地址 | 已有 `HostDirectory.avatarUrl(String):String`，读取同账号 `img_flag` 的 reserved1/reserved2 | 0 |
| 私聊 | 当前 Activity 启动明确组件 `com.tencent.mm.ui.chatting.ChattingUI`，`Chat_User=<好友ID>`、`finish_direct=true` | 0 |
| 群身份/布局 | 复用统计已绑定的 `ChattingUIFragment.a1/c1`、`getStringExtra("Chat_User")` 及现有浮窗几何桥；好友直达不另装这些 Hook | 0 |

`FriendDirectStore` 独立申请 DIRECTORY 一份租约，保留弱数据库身份与本代账号；每次 SQL/头像地址读取前后验证账号及数据库物理身份，失效后单向退役并请求统一重装，不复用旧代结果。UI 资格检查只用已解析、固定数量的原生 getter，不执行 SQL、反射查找或网络。

## 查询实现选择

不能直接使用 `HostDirectory.members()`：它截取 256 Ki 字符并 `split(";",1001)`，不能作为完整大群成员接口。`analysisFriends(maximum)` 上限 200、无群交集，也不能代替本需求。

专属 `FriendDirectQuery` 复用已存在的 `GroupStatisticsQuery.Database` 游标与身份屏障接口，未修改共享 HostDirectory。查询只使用目标 `chatroom` 单行及 `rcontact`，不读消息、lvbuff、群成员备注 blob，也不把完整成员串读回 Java。`WITH target` 内 CASE 将成员串限制到 1 Mi 字符和 4 MiB UTF-8；精确分隔符 `instr(';'||members||';',';'||username||';')` 排除前缀误匹配。

好友资格沿用普通好友条件：`verifyFlag=0`、type 包含 1 且不含 8/32、encryptUsername 非空，另排除自己、公众号、群 ID 和既有系统账号。显示名称先昵称，空时备注，再用户名；最多 256 UTF-16 单元且不切开代理对。ID 上限 512。头像 URL 不驻留名单，按可见好友在同一串行任务中即时读取。

API：

- `Entry(String id,String name)`；`Page(List<Entry> entries,boolean more)`。
- `count(Database,group,self,current)`：有效空结果为 0，不可用/取消/超过 32,768 为 -1。
- `page(Database,group,self,offset,current)`：每页最多 32，额外一行判断 more；不可用/取消为 null，有效空结果为空列表。
- offset 限制 0..32,768。运行时按 ListView 任意位置请求，采用 OFFSET，避免为 1,024 页长期保留游标锚点。其代价是在工作线程重复扫描较早匹配行；不宣称分页等价于索引 seek，也不宣称大群查询零延迟。无定时重查，只在开窗/需要页面时请求。
- 页查询尾部 NULL sentinel 使群缺失/成员串超限与有效空列表保持区别，避免显示伪造的零好友。每个游标前后 identity barrier，逐行检查取消，所有退出都关闭 Cursor。

## 峰值、分区与现有预算审查

这是资源准入申报，不是实测 RAM、native SQLite 分配精确上限或性能结论。

建议独立预算 `FeatureBudget(0,2,2,0,1,2,17MiB,1,0,0)`；session resourceLimit=4。计算如下：

| 资源 | 峰值/依据 |
| --- | --- |
| 新物理 Hook/修改/观察/after/scoped | 全部 0；只向模块统计桥注册独立弱 observer |
| 通用句柄/转交句柄 | 各 2：DIRECTORY 租约和一个运行时 DeferredCleanup owner；桥、Activity 回调、点击载体和弹窗由 owner 聚合清理 |
| session 槽 | 4：capability 内部 own、runtime own、一个 cache(owner) 的 wrapper、首次 submit 的 TaskOwner。cache 内两条 claim 不是两个 wrapper |
| taskSlots | 1：FIRST/PAGE/AVATAR 互斥串行；新任务须等 TaskOwner afterExit，不能以 Future.cancel/isDone 代替正在运行任务退出。KeyedCallbacks 独立主队列与清理队列各 1，计入 UI 封套，不另占 worker taskSlots |
| WORK | 16 MiB。SQL 的原成员字段、BLOB 长度检查/CASE、拼接或 target 物化及 CursorWindow/临时编码使用同一串行 scratch；Java 不再创建整群 Set。头像 1 MiB 响应、1 MiB ByteArrayOutputStream、toByteArray 副本及采样解码等低于该封套，且与 SQL 不并发，不应另开同量头像 scratch |
| UI | 1 MiB。三页×32×(ID512+名称256)×2 = 147,456 B 文字有效载荷；8 张 96×96×4 = 294,912 B 像素；最多一个待消费头像 36,864 B。加小型对象、5 行可见 UI/回收项、8 个弱图片目标、最多3个待页/8个待头像 ID、已解析句柄与回调封套仍保留余量。多处引用同一 bitmap 不重复计算像素，但淘汰必须先清 ImageView 再 recycle |
| 能力租约 | DIRECTORY 1；没有新能力域/DEX/媒体租约 |

旧统计 16 MiB 查询 scratch 与 1 MiB UI 是另一独立功能的真实成员字符串、最多32,768去重成员集合、200项批量和弱布局/恢复责任，不能减去以凑余额。统计查询与好友读取可能并行，因此不能借统计的 claim；二者不同生命周期、跨代清理和消费者。没有找到不减原能力即可消除的双份持有。好友 SQL/头像同槽已共享 scratch，目录复用同能力工厂，页面与像素数也已受限。

主代理修改额度前的当前声明为 553,680,896 B，上限 553,713,664 B，只有 32 KiB 余量；新增 17 MiB 无法准入。若主代理采纳上述预算，应把总声明变为 571,506,688 B，上限精确增加 17 MiB 到 571,539,456 B，继续保留 32 KiB 余量。本代理未修改额度；最终当前生产计算与项目总检查由主代理统一交付。

## 生命周期、手势与关联消费者

- 默认关闭的独立 ID、开关及 INCLUDE 备份；关闭好友直达只撤自己的点击命中 View、observer、Activity 回调、弹窗和任务，不关闭群统计或悬浮标题。
- 统计浮动行在 ViewOverlay，只设置其 ClickListener 不会接收触摸。运行时方案在 Decor 加独立透明 View，矩形严格对齐模块统计可见边界；不替换原生 listener、TouchDelegate 或全局触摸 Hook。矩形外保持原生分发。
- 要求超过 touch slop、CANCEL、多指后取消本次点击，防止宽统计条内横移被误判为打开。该边界和左右滑引用/原生滚动需定向测试及实机检查，不能把“无相同 Hook”当作没有手势影响。
- 群/页面切换、Activity pause/destroy、账号变更、统计 withdraw 和关开失效 ticket；后台结果和导航前都再次验证。失败/关闭不把主线程 dispatch 成功当 remove/dismiss 成功。等待 native 查询实际退出和主线程载体/弹窗移除成功后才释放两个 cache claim。
- 已向运行时代理经主代理反馈：count<0/page=null 必须作为不可用；成功头像 LRU 淘汰应允许日后重新载入，失败头像仍抑制重绑自动重试。否则在三页窗口内滚过8人再回滚，会永久只显示占位图。
- 与原统计/悬浮标题：共享几何来源，原标题父容器重挂、统计撤下及关闭顺序需保留双方所有权；不扩大标题背景或命中矩形。
- 与左滑引用/输入框提示/沉浸：不增加它们的共享修改订阅；实际关联是聊天页面、统计矩形与任务池竞争。矩形外不得截获消息行手势，不重复执行宿主，不为新功能改变原引用配置或资源。
- 与自定义/圆形头像：新列表使用模块自己持有的 ImageView 与有界取图，不接管微信头像 binder 或桌面通知修改入口，没有新增 avatar-shape 订阅；不改旧头像状态或预算。不能据此承诺新列表已显示所有自定义头像变换或原生动态头像。
- 主题使用当前 `ConversationAnalysisReportDialog`/MonetUiTheme：前景/曲面角色、原生 Ripple，显示前固定 Gravity.CENTER/尺寸/windowAnimations=0；64dp行、40dp头像、16sp昵称，常规高度显示5行。小屏/大字体/转屏、亮暗色和实际像素仍待设备验收。

## 源码复核补记：多窗口与头像取消

2026-12-01 16:06（Asia/Shanghai）按主代理要求只读复核。当前单一 `FriendDirectHitTarget` 已显式处理 slop、移出、多指与 CANCEL；首次不可用和成功头像 LRU 淘汰路径亦已看到修正。以下为本次读取时尚存在的具体缺口，已经主代理转运行时负责人；修复后仍需生产定向回归，不能把本段的源码判断记作行为测试成功：

1. [统计桥的 current()](../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingStatisticsInteraction.kt#L37) 先在全部可见 source 中取最大 serial，[运行时](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectRuntime.kt#L94) 才检验其 root 是否属于 resumed Activity。两个窗口 A/B 的统计均 attached、shown，A 先 publish、B 后 publish；焦点/生命周期回 A 而 B 仍 shown，则仍选 B，随后 root 不符导致 A 的命中载体被撤下。A 同一 label/layout/host/room 再 publish 不增加 serial，不能自行纠正。应先按当前 resumed decor/root 筛选，再在该窗口内选最新 source；不通过增大窗口上限解决。
2. [列表绑定](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectDialog.kt#L76) 在调用 requestAvatar 前即写入 attempted，[运行时](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectRuntime.kt#L188) 在入队和 pump 时直接剔除已无 target 的 pending ID。可达顺序：A 在途、B 排队；B 行回收绑定成 Q；请求 Q 时剔除 B；回滚同一文字页的 B，因无 bitmap 且 attempted[B] 仍存在，不再请求。此缺口不需要文字页淘汰或请求失败。
3. [已解码头像无目标](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectDialog.kt#L157) 时直接 recycle，同样未清 attempted；在途 B 滚出、结果被丢弃、再回滚 B，也会永久占位。只在“排队取消/成功结果因离屏丢弃”时撤销 attempted，真实 null 失败仍应抑制重绑自动重试。成功缓存淘汰的 attempted.remove 已补，不能覆盖这两条取消路径。

## 运行时专项复核（生产冻结后）

主代理标记生产文件稳定后，复用 `/tmp/nice-friend-direct-136-sdk` 及已编译的 `current/platform/tests`，未重新运行 K2、Gradle 或 APK 构建。独立重放输出目录：`/tmp/nice-friend-direct-review-136-lyssmcp3`。

- 已编译基线 `/tmp/nice-friend-direct-runtime-136-after-cleanup/result.json`：`returncode=0`；`compile-kotlin`、`compile-java`、`compile-platform`、`compile-tests`、`runtime` 五阶段均为 0；158 项生产/夹具输入，`changed_inputs=[]`；`production_substitutions=false`；边界明确为当前 SDK 编译生产 + Android/3180 JVM 替身，不是 ART/R8/像素/真实解码/设备性能。
- 独立重放：未调用编译器，先按上述 158 个输入指纹核对当前工作树，`changed_since_compiled=[]`，再运行已编译的 `com.nice.mm.runtime.FriendDirectRuntimeChecks`，退出 0；11355 项断言、240 次实际共存循环。
- `runtime.log` 覆盖：默认关闭与独立启停、20 轮手势 slop/越界/CANCEL/多指、80 轮统计与好友双顺序关闭、在途 worker 退出债/阻止旧代超车/迟到结果与账号变更、不可用 count/null page、Dialog dismiss 失败保债并重试、部分 Activity 回调注册回滚、三页/八头像上限、排队头像取消和离屏结果回滚重试、多窗口 resumed decor 选择，以及 160 轮好友+统计+一体/分体标题共存。
- 关闭实际退出边界由 driver 的阻塞读门（`lateAndAccount`）证明：关闭后预算仍被占用且旧 owner 未完成；数据库释放后才由 after-exit 信号允许新代，旧结果不能开窗。`unavailableAndCleanupFailure` 证明 Dialog 原生 dismiss 失败不归还缓存、不破坏统计，清理重试后归还；部分生命周期注册失败也回滚。专项不会把 Future.cancel 返回当作 worker 已退出。
- 头像三条修复路径已有对应实现和断言：按当前 resumed root 过滤 source；pending 被滚出时调用 `avatarCancelled` 清除 attempted；在途结果无 target 时回收 bitmap 并清除 attempted；真正 null 结果不因 rebinding 自动重试。成功 LRU 淘汰同样清除 attempted。

此专项仍不证明 Android ART、真实窗口绘制、五行像素、网络头像或至少 60 分钟性能；这些边界继续留给实机验收。

## 本代理验证与边界

`python3 scripts/check_friend_direct.py`：定向生产 FriendDirectQuery + GroupStatisticsQuery 接口依赖以 `javac --release 17 -Xlint:all -Werror` 编译，真实本机 Python SQLite 原样执行生产 SQL，JVM Android Cursor 为显式替身。最终 33 个断言、22 次 SQL、22/22 Cursor 关闭、44 个身份屏障；编译/执行全部退出 0。

覆盖：好友资格/系统号/自己排除、昵称与回退、精确群交集与重复成员、前缀不误命中、32/32/11连续分页、随机回退页、257好友群超过旧200上限仍完整、空群与群缺失、NULL/超限成员串、企业群、UTF-16安全裁剪、offset上下界、查询前及逐行取消、账号失效与 Cursor 失败。未用真实联系人或聊天内容，未修改测试目标断言来放宽生产。

未在本代理重复运行全项目、Compose 或 Gradle/APK 编译；当前运行时 SDK 与关联安装器/启停检查由主代理统一协调。未操作手机、微信或CI。此记录证明查询源码及上述 JVM/SQLite 路径，不证明 ART、原生窗口触摸、网络实际头像、私聊跳转、R8或至少60分钟同条件性能已验收。
