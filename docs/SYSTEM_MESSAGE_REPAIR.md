# 撤回提示与艾特提醒：原生系统消息入口修订

本轮基于 Nice dev `71bcfcc9b9e3e76f07191f003a0d2a9312e5737a`。用户已确认无视撤回的消息保留成功，但撤回提示和艾特提醒未显示。最初修订按用户要求仅保留本地，现已授权随 1.0.6 统一提交推送；本地不运行 Gradle、不构建 APK。

## 已核实的调用链

只读参考 pl dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 的 `WeChatLocalMessageApi.kt` 和 `DexFinder.java`。pl 优先调用 PocketMoneyNewXMLListener 系统消息方法，利用线程局部时间覆盖后进入原生存储；对象构造插入是备用路径。Nice 原来仅自行构造 e9 并调用 yb，未移植这个首选入口。此前文档的“对齐 pl”只覆盖了部分字段和存储方法，不能代表完整链路已接通。

微信 8.0.78（3180）DEX 实际描述：

```text
classes3.dex:
  xw3.l implements tn3.w4
  xw3.l.a(String,String,String):void
    "will insert sysmsg from:"
    "MicroMsg.PocketMoneyNewXMLListener"
    "content null, cannot to insert sysmsg!"
    new e9 -> k1/u1/t1/b1 -> b41.aa.n(String,long)
    -> e1/setType/r0/f1 -> f9.yb(e9):long
    "failed to insert sysmsg" / "sysmsg inserted: "
  xw3.n.e: xw3.n                 // 原生枚举 provider
  xw3.n.get():Object -> new xw3.l // 懒初始化复用
classes11.dex:
  b41.aa.n(String,long):long     // 原生消息时间排序
  tn3.w4 extends qs.p            // 不属于 gp0.j1 的 lp0.a 服务域
```

原始 DEX 证据摘要另存 `docs/evidence/system-message-native.txt`。入口实例采用 `xw3.n.e.get()`，不使用错误的 kernel 服务域、不通过 Unsafe 创建宿主对象，也不长期持有宿主服务实例。

这些证据确认旧实现与 pl 首选链路有差异。本轮没有新版实机日志，不能断言该差异已经解释全部实机失败条件。

## 本地改动

- `LocalSystemMessages` 统一调用 `xw3.l.a(talker,content,"")`，由微信原生实现负责消息构造、标记与存储通知。
- 时间覆盖仅作用于当前线程、当前会话的一次同步调用，保持目标消息时间 + 1 毫秒；finally 恢复前一层作用域并移除线程局部引用。
- 在原生 yb 调用前，通过原生 setter 写入 reserved 去重身份；仅匹配当前会话和系统类型（原生入口可能处理提示正文）。捕获原生返回的实际 msgId，避免将 pl 的固定成功值 1 当作真实数据库 ID。
- 撤回提示和艾特提醒都在后台对实际会话表核验 talker/type/reserved/msgId；不成功走既有受限错误报告，不写聊天内容日志。
- 新增 FeatureContext.scoped 资源能力。两个功能共享两个原生物理 Hook，各自持有计费租约、独立配置与任务；关闭一个不会卸载另一个正在使用的 Hook，最后一个关闭时卸载。不引入轮询、额外线程或全 DEX 扫描。
- 1.0.6 中无视撤回请求的提示/标记适配失败会使该功能整体安装回滚，避免部分安装冒充成功；艾特提醒保留其子功能隔离策略。初始化第二个 Hook 失败时释放第一个租约。
- 已经进入宿主原生事务的在途操作无法撤销；关闭后新任务及旧代回调停止产生新的提示。

## 验证与验收边界

本地静态、九组 core Java 检查、Android SDK36 / 官方 API102 定向编译通过。RuntimeHookChecks 新增双使用者共享、嵌套作用域、跨线程隔离、异常 finally 清理、关闭后拒绝、20 次启停与安装失败回滚检查。另用显式宿主替身执行真实 LocalSystemMessages 适配器，验证 provider 取用、时间与 reserved 设置、真实 ID 回传、异常后原生调用放行和独立关闭。测试替身只存在于 src/test，不进入正式 APK。

本地结果记录：`docs/evidence/system-message-local.txt`。替身验证不代表微信实际数据库和 UI 验收。Android/R8/APK 构建由统一提交推送后的 CI 验证，最终状态以交付报告和对应提交的 Actions 结果为准。

剩余统一实机验收：私聊/群聊撤回提示、@我/@所有人提示、重复事件去重、对应消息排序、关闭重开、单开/双开、冷启动后触发，以及聊天滚动与长期内存同条件比较。本轮两种提示实机验收为 0/2；核心消息保留沿用用户已验收记录。

## 1.0.6 合并交付

本记录中“本轮未提交”指最初的本地修订轮次；当前用户已授权与撤回扩展统一提交推送。当前占位符、自己撤回与图形标记范围和最新验证见 ANTI_RECALL.md。实机未验收状态保持。

## 当前本地修订：消息服务查询键（基于 07793a5）
用户反馈两种提示仍不显示，无视撤回拦截有效。本轮未提交、未推送，不运行 Gradle、不构建 APK。

只读核查 3180 原始 DEX：原生 xw3.l.a 通过 gp0.j1.v(tn3.c4.class) 获取服务，再转为 foundation.h2 调用 lj；lp0.e.b 按 Class 查询注册表，并明确警告使用实现类取服务。Nice 两条提醒此前都使用 h2.class，在原消息查询或系统提示去重时即可因空 receiver 中断。这是源码确认的共同缺陷；设备历史异常缺少位置，不能宣称全部历史异常均由它导致。

新增 MessageStorage，固定使用已核实的 tn3.c4 接口键，安装时验证接口和实现关系，调用时验证服务与存储可用。撤回和艾特两条路径复用；只保留类和方法元数据，不持有服务、消息或数据库实例，不增加 Hook、线程、轮询和队列。保留原生系统插入、真实 ID、reserved 去重和落库核验。

用户补发截图确认圈选的是四个占位符按钮。按钮改为“姓名、消息内容、发送时间、撤回时间”，单排显示，窄屏或大字体下横向滚动。点击仍插入原有占位符。纠正此前解读，恢复时间格式输入及保存按钮。

验证：核心十组行为及架构检查、SDK36/API102/DexKit 定向编译、现有运行时 Hook 回归、日志专项通过。新增服务契约检查覆盖仅接口键可取服务、重新取存储、空服务、错误服务、空存储和拒绝实现类契约。证据位于 docs/evidence/notice-service-repair。首次合并执行因工具20秒超时中断，已单独60秒重跑运行时验证并通过。

当前完成的是源码修复和本地验证；未安装新版，提醒实机显示为0/2待验收，长期内存及滚动性能待同条件测量。未变更防撤回拦截和其他功能。

### 1.0.10（19）交付
用户最新授权完成后直接提交推送，覆盖此前仅本地保留要求。统一交付提醒服务查询修复与中文单排按钮。上述未提交描述为此前修订阶段。SDK和Hook回归沿用本次已通过记录；最终UI调整进行源码及差异检查，未执行Compose/APK构建与实机验收。
