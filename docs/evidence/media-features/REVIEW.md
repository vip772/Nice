> 后续状态：用户已确认 Nice 1.0.45（54）实机可用，但指出自动类扩展仍需进入单项子页面；Nice 1.0.46（55）已将自动缓存、自动查看原图、自动勾选原图、自动勾选合并四个开关合并到自动类扩展同一页，缓存类型和适用聊天直接显示，旧入口兼容，三组本地检查 3/3。1.0.46 同页设置实机验收待确认；见[同页设置交付](inline-controls/REVIEW.md)及[验收范围](USER_ACCEPTANCE.md)。下文保留历史版本的 0/4、3/4 和提交前记录。

> 后续状态：用户已确认 Nice 1.0.44（53）四项基本业务验收 4/4，并反馈适用聊天名单显示问题。该问题及入口/选择控件调整在 1.0.45 单独修复，新版界面验收待确认。见[验收记录](USER_ACCEPTANCE.md)及[当前修复交付](ui-reorganization/REVIEW.md)。下文 0/4、3/4 及提交前状态保留原时点。

# 四项媒体功能及 Hook 兼容审查

## 基准、范围及进度

仓库 `/root/Nice`，分支 `dev`，实施基准 `c72381cefb94954fa1cdc48222af7b00790cda44`。从已有未提交的四项媒体功能源码与回归继续，保留工作区历史修改。本轮按用户最新要求统一提交推送，交付版本递增为 Nice 1.0.44（53）。pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 只读，12 个参考文件与干净状态见[source-sha256.json](source-sha256.json)。

固定清单为①规范/原版/宿主调查、②四项实现及资源生命周期、③专项/共享组合/项目/定向编译、④文档/最终核对/统一提交推送。①至③完成 3/4；第④项以包含本记录的统一提交、origin/dev 同哈希及干净工作区闭环后计源码流程 4/4，提交证据见[DELIVERY.md](DELIVERY.md)。四项功能实机验收 0/4，Android/R8、ART 和至少 60 分钟同条件性能分别待验收。

## 定义和完整链路

功能 ID 分别为 `auto_cache`、`auto_original_image`、`auto_merge`、`auto_view_original`，对应 `features.media` 中四个 `Auto*Feature.install`。四个开关默认关闭，缓存另有类型与会话名单，总计六项配置，均声明 INCLUDE。统一定义生成 Schema/目录/搜索/数量；RuntimeFeatures 精确绑定，状态由注册器上报。聊天功能页面和返回路由接入 Nice 主题；名单组件只增加可选的显式 SettingKey，原红包/收款调用继续使用原键映射。

所有安装只在微信 8.0.78（3180）主进程进行，宿主类使用 `Application.classLoader` 解析，核心反射同时校验声明类型、参数、返回值、静态/实例及非抽象要求。缺失/签名不符/预算拒绝/冲突会失败回滚，不扩大一般 Hook 共享权限，不在高频回调重新定位。缓存依赖一个受管 HostDirectory 租约，数据库未就绪时安装失败，按平台现有恢复链重装。

功能行为、资源数字及关闭语义的用户说明见[MEDIA_FEATURES.md](../../MEDIA_FEATURES.md)。宿主静态依据保存在[host-3180-inventory.json](host-3180-inventory.json)和[host-contract.json](host-contract.json)：32 个类、27 个方法声明、35 个字段声明，包含继承的消息/附件字段、资源 ID 和关键方法体。声明清单与 DEX 分别计算哈希，不能由它们推出真实 ART 调用已经通过。

## 实际 Hook 身份

以下均为 FeatureContext 修改型管理入口；自动缓存经受审的 SharedPaymentMessages，其余为独占。正常单开四项共七个物理目标。声明所属 DEX 为 `b` 在 classes11，两个 onCreate 及 `c0$$f` 在 classes10，`q3$$k` 和 ImageGalleryUI 在 classes4；不按文件名推断加载器。

| 所有者 | 声明类与完整参数/返回 | 阶段与行为 |
| --- | --- | --- |
| `auto_cache` | `static com.tencent.mm.plugin.messenger.foundation.a2.b(com.tencent.mm.modelbase.p0,pc5.p35,tn3.e5):com.tencent.mm.modelbase.q0` | proceed 一次，成功返回后只读取标量元数据，返回原结果；不修改参数/宿主消息对象，不跳过宿主。 |
| `auto_original_image` | `com.tencent.mm.plugin.gallery.ui.AlbumPreviewUI.onCreate(android.os.Bundle):void` | 宿主创建前，仅聊天发送场景写入 `key_send_raw_image` / `send_raw_img`，随后 proceed。 |
| `auto_original_image` | `com.tencent.mm.plugin.gallery.ui.ImagePreviewUI.onCreate(android.os.Bundle):void` | 同上；不写合并状态。 |
| `auto_merge` | `l93.c0$$f.run():void` | proceed 成功后读取相册选中项并点击原生合并控件；宿主异常保持，不执行后置操作。 |
| `auto_merge` | `l93.q3$$k.run():void` | proceed 成功后，按预览已选路径过滤图片/视频，再点击原生控件；同时校验原生发送布尔值及复选框。 |
| `auto_view_original` | `com.tencent.mm.ui.chatting.gallery.ImageGalleryUI.onResume():void` | proceed 成功后附加自有可移除翻页监听及有界重试，不替换宿主监听。 |
| `auto_view_original` | `com.tencent.mm.ui.chatting.gallery.ImageGalleryUI.onDestroy():void` | 宿主销毁前尝试移除本功能监听和重试；清理错误隔离，宿主仍执行一次。 |

`a2.c(pc5.k4,java.lang.Object,int,pc5.p35,tn3.e5):void` 是原生委派入口：构造 p0 后调用 b，再处理 q0.a。自动缓存不订阅 c，适配器也明确拒绝 `auto_cache` 对 c 的共享申请；其他三个既有所有者在 c 上的权限保持。

## 群聊与分表修正依据

中断源码仍有未定义 `partitions` / `partitionCache` 反射赋值。核对宿主后删除该残留，使用真实 `f9.Za(String):String` 解析会话表名；不访问或改写宿主内部解析器列表/表缓存。Za 调用 Sa(talker)，读取返回的 `vn3.k0.d`；Sa 遍历宿主注册的分区解析器 `com.tencent.mm.storage.f.f(String)`，未匹配时使用 message。O3 内部先调用 Za 再按服务端 ID 读取。对应方法体原样节选见 host-contract.json。

缓存入站方向使用 k4.e/from 与 k4.f/to 做账号判断，不能把发送者当成数据库会话。收到成功结果后，从 `q0.a` 校验 `field_msgId>0`、`field_isSend==0`、有效 `field_talker` 和服务端 ID 匹配；名单和去重以该 talker 为准。回调不查询数据库、不解析 XML，不把宿主消息引用放入重试队列。

工作线程先在 Za 返回的合法表名中按 `msgId=? AND talker=? LIMIT 1` 查询，检查本地/服务端 ID 及会话；未命中时调用 `O3(talker,msgSvrId)` 并校验同样的身份。Cursor 以 try-with-resources 关闭，模块不关闭微信数据库。查询前及接收有效结果后检查账号和数据库弱引用身份，变化时失活并请求重装，迟到结果不能触发新下载。

群聊夹具特意使用不同的 raw 发送者和存储群 talker，验证只选择群可触发、只选择群成员不能选中该群；从 c 进入的第一条事件经 b 得到存储记录，随后 30 次重复只保留一条 pending 和一个定时器。无效本地 ID、服务端 ID 不匹配、发出方向均拒绝。另以两个不同群表验证 Za 会话映射和本地未命中后的服务端回退，其他会话的记录不能满足查询。

## 共享目标与间接影响

SharedPaymentMessages 的 b 精确允许四个所有者：auto_redpacket、auto_transfer、script_plugins、auto_cache；c 仍只允许前三个。物理分区总共两个，缓存仅使用 b 的一份订阅额度，不占其他功能的独占分区。一般 observe/after/scoped/modify/exclusive 入口继续通过同一目标管理器拒绝未经审查的冲突。

共享链按订阅安装顺序嵌套；各层自行决定 proceed 前后位置，缓存仅在成功返回后观察，不依赖先后优先级。参数变更对内部层可见；每层 proceed 至多一次，短路不再执行内部层；宿主异常身份向上传播，不给失败调用伪造成功结果。模块在 proceed 前失败时恢复该层参数并继续，之后失败时保留已执行结果，不重跑宿主。共享回调失活与卸载逐所有者管理；最后原生卸载失败保留句柄/目标/额度，显式关闭重试成功才归还。

直接消费者均由实际适配器回归覆盖：b 的 24 种所有者顺序、c 的 6 种顺序，每种 20 次重开；独立关闭、参数恢复、宿主一次/异常、安装失败、预算拒绝、迟到回调、卸载失败保留及重试。c 上缓存所有者的拒绝同时经适配器和 RuntimeServices 验证。

关联组合选择依据：红包/收款/插件共享 AddMsg；防撤回、艾特、消息详情、余额与资料页共用 RuntimeServices 所有权、任务/缓存/Hook 预算，纳入既有完整安装器组合。媒体界面三个功能的目标互不重叠但共用宿主相册状态，专项同时验证原图与合并。自动缓存仅读消息数据库并调用微信原生下载，不修改支付规则/统计/去重、消息消费标记或其他功能的开关；原生下载产生的正常微信事件仍由宿主和各功能处理。任意可信脚本反射/SQL/JNI 的副作用无法由有限组合穷举，不据此承诺所有脚本独立。

既有完整图 80 加六个媒体独占目标为 86，资料页再加 10 为 96；缓存的 b 与既有 AddMsg 图共用，媒体单开是 7。组合两种开启/关闭顺序及四组各 20 次全图重开通过，关闭任一组保留另一组物理句柄；日志列出实际目标，未以候选并集替代物理计数。

## 生命周期、容量和开销

四项 FeatureBudget、静态跨代额度、队列/重试和页面台账上限详见功能说明。自动缓存使用共享任务池，一个任务槽，128 条待处理、每批 8 条，一个合并定时器、跨代 512 KiB 状态额度；队列拒绝退避、平台定时器拒绝报告、关闭清空元数据。图片/视频/文件下载只在 worker 调用原生入口；模块不保留宿主场景，原生回调为不捕获功能代际的无状态代理。微信已接受的请求不由模块撤回。

文件解析保留原版文件 subtype/PDF/CDATA/群前缀语义；消息正文最多 1 Mi 字符，路径最多 4096；视频 XML 同样限 1 Mi 字符、32768 个解析事件。附件归属校验包括消息本地 ID 与会话；完成状态须为 199、offset 等于 totalLen 且 VFS 实际长度相等，避免把另一会话附件或截断文件当作完成。

查看原图最多四个弱引用页面，256 个最近成功位置环形记录；不因超过 256 张而停用长相册。主线程重试和独立清理分区分别 8/2，监听移除失败保留台账，重复关闭以 cleanupQueued 合并。KeyedCallbacks 新增 outstandingCount 计排队与运行中回调，回调结束才递减，供 DeferredCleanup 判断实际退出；原 pendingCount 语义保持。专门 core 回归覆盖在途计费；缓存专项覆盖不合作原生查询关闭后旧代保留、拒绝新代、迟到不发送和退出后释放。

无私有线程池、后台常驻轮询、每事件数据库查询、图片解码或逐条聊天日志；必要异常按代限报，并沿平台脱敏日志策略。合并界面遍历上限和 XML/任务容量不代表 CPU 调度完全独立；主线程回调仍需同设备实测，当前未声称性能收益。

## 最终本地证据与平台边界

最终六组全部退出 0：[checks.json](release-final/checks.json)，检查前后 777 个输入完全一致：[inputs-before.json](release-final/inputs-before.json) / [inputs-after.json](release-final/inputs-after.json)。执行器保存在[verification-runner.py](verification-runner.py)，默认创建新的时间戳目录，也可用 --output 指定尚不存在的目录；已存在目录会被拒绝，避免覆盖历史证据。

- 媒体专项：[media.log](release-final/media.log)。生产 core/runtime/script-engine SDK/API102 编译；四安装器双向顺序、20 次媒体重开、七个失败点、原图/合并、301 个浏览位置、原生下载适配逻辑、群聊/分表/回退/容量/在途关闭及共享组合。
- 项目：[project.log](release-final/project.log)。资源守卫、状态与代际、六项设置默认值/搜索/备份/持久化/旧配置迁移/损坏超限拒绝及既有 core 回归；KeyedCallbacks 运行中计费覆盖在内。
- 设置页：[compose.log](release-final/compose.log)。真实 SettingsModel、全部设置页面和路由 SDK/Compose 定向编译。
- 联合编译：[joint-sdk.log](release-final/joint-sdk.log)。348 个生产 Java、56 个 Kotlin 源文件 SDK/API102 联合编译，无生产/宿主替换参与该编译。
- 宿主状态：[host-status.log](release-final/host-status.log)。真实 HostRuntime/控制器/注册器/RuntimeDiagnostics；平台、服务、安装器为明确替身。
- 插件：[plugin.log](release-final/plugin.log)。真实 BeanShell 生命周期、20 次重开与非合作循环进程退出；JVM 进程边界不代表 Android isolated-service 已验收。

编译保留既有弃用 API、Kotlin 空安全等警告，不登记为 Android Lint 或 R8 已通过。最终媒体套件之前曾发现并修正夹具重复 Za、跨包测试辅助访问和 q0 返回值窄化问题；仓库不保留这些早期运行日志，1.0.44/53 的完整六组证据以 release-final 为准，final 仅保留版本递增前的历史快照。

提交前仅删除 `scripts/media_feature_fixtures.py` 末尾的一个空行；加回该换行即可复原 release-final 的文件哈希，Python AST 完全相同。其余 776 个非文档输入逐项一致，生产源码未变；针对当前提交输入补跑媒体专项的结果见[delivery-checks/result.json](delivery-checks/result.json)，精确关系及最终输入哈希见[local-final.json](local-final.json)。没有覆盖或改写原六组通过快照。

Android 控件/布局/Handler、数据库行、微信方法体及部分 HostDirectory 由夹具替身提供；它们只验证生产逻辑和生命周期契约。未运行 Gradle/APK、未操作手机、未跟踪 CI。实际 R8 保留、ART/libxposed 安装卸载/内联委派、Tinker 加载链、微信下载及像素交互、真实备份恢复和账号切换仍待验收。原生委派 b/c 的 ART 优化行为没有在本地模拟器中证明。

实机四项当前 0/4。按功能说明集中覆盖业务与关联组合，并同条件记录滚动、页面进出、前后台、反复开关、关闭后释放和至少 60 分钟内存/CPU/分配GC/帧耗时趋势。无测量数据，不把源码清单 3/4、本地 6/6 或逻辑预算写作整体完成、零掉帧或量化内存收益。
