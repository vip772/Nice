> 当前1.0.52媒体修复：用户确认文字／图片可复读，旧版视频无反应、语音不支持；已修正视频记录参数、语音原消息路径与Looper构造边界，详见[本轮审查](media-repair/REVIEW.md)及[交付核对](media-repair/DELIVERY.md)。本轮视频／语音实机0/2。下文1.0.47记录保留历史，旧语音工作线程说明由本轮限定修正覆盖。

> 后续用户确认：Nice 1.0.47（56）、提交 `ddbe1ddbb4bde2d86d6307fe0569bb9022605164` 的快捷引用复读实机验收成功。下文 0/1 与待验收为原交付时点，Android/R8 及量化性能未补填；1.0.48 页面和源码优化另见[本轮交付](../source-review-1048/DELIVERY.md)。

# 快捷引用复读：生效链、兼容与本地验证

## 基准与范围

- Nice：`dev`，基准 `9a37851e7ac5616de836b22cc4b4a06eacbc4b32`；本轮继续时已逐项核对分支、HEAD、历史工作区差异、规约和当前源码，保留全部既有未提交文件。
- 来源 pl/dev：`678d1bf887926c077eceacdd17f0989f3bd402dc`，只读且工作区干净。
- 目标：微信 8.0.78 / 3180，`com.tencent.mm`，安装时从注入 Application 取得实际 ClassLoader。真实 API102 安装入口不变。
- 新增 `swipe_quote` 的左划引用、右划指纹确认复读、Nice 二／三级页面、两个独立配置与完整备份迁移。不接入长按复读和其他确认模式。
- 版本：Nice 1.0.47（56）。源码实现与本地检查可交付；新版实机、Android/R8 和长期性能仍待验收。

## 完整运行链

页面经 SettingsModel / ConfigStore 持久化，统一宿主配置通知触发 HostRuntime.refresh，FeatureRegistry 根据 FeatureDefinitions 的两个独立激活开关管理功能代际；RuntimeFeatures 绑定真实 SwipeQuoteFeature / SwipeQuoteInstaller。安装器在工作线程核对版本、应用、账号、宿主域及反射声明，申请专用 owner 和 API102 Hook。任一必需声明或额度失败均进入失败状态并清理旧代，未把 UI 开启作为安装成功。

安装前已核查原版手势、消息查询、媒体和发送 API，Nice 的消息详情／艾特／防撤回、共享绑定、能力和预算。设置与目录从统一定义生成，运行状态沿现有 HostRuntime 状态上报；两项开关 INCLUDE 备份，旧 schema 缺少新增键时恢复默认关闭。

## Hook 目标与语义

[3180 原始声明盘点](host-3180-inventory.json)保留 DEX SHA256、类、字段、方法签名与定位锚点。盘点包含检索候选及依赖类，不能把其并集当作实际安装计数。专项执行前复核相关 DEX 的 SHA256 及下面精确声明。

| 声明类与完整方法 | 阶段、行为与所有权 |
| --- | --- |
| `com.tencent.mm.ui.chatting.adapter.k.E0(vv5.s0,int):void` | 宿主成功后捕获消息行及消息身份；经 SharedChatBindings，消息详情外／swipe 中／艾特内，宿主只执行一次 |
| `androidx.recyclerview.widget.RecyclerView.onInterceptTouchEvent(android.view.MotionEvent):boolean` | 未接管则继续宿主；横向接管后返回 true；UP/CANCEL 不在拦截阶段完成手势，交由 touch 消费 |
| `androidx.recyclerview.widget.RecyclerView.onTouchEvent(android.view.MotionEvent):boolean` | 手势接管及触发，重复事件去重；未接管则宿主继续；独占 FeatureContext.modify |
| `com.tencent.mm.pluginsdk.ui.chat.ChatFooter.onAttachedToWindow():void` | 宿主成功后弱引用当前原生输入栏；独占修改入口，保留返回和异常 |
| `com.tencent.mm.pluginsdk.ui.chat.ChatFooter.onDetachedFromWindow():void` | 宿主成功后仅清除同一输入栏的弱引用；独占修改入口 |
| `com.tencent.mm.ui.chatting.ChattingUIFragment.a1():void` | 宿主成功后读取 Chat_User 更新当前会话；独占修改入口 |
| `com.tencent.mm.ui.chatting.ChattingUIFragment.c1():void` | 宿主成功后清除本功能会话；独占修改入口 |
| `com.tencent.mm.ui.transmit.MsgRetransmitUI.i7(java.lang.String):void` | 仅右划开启时安装；携带 Nice 自有静默标记才设置原生结果并结束 Activity，普通转发执行原生方法 |

上述方法均为实例方法。反射声明和候选校验在安装工作线程完成，目标身份仍含实际加载器。bind／quote／done 固定声明失败时通过 FeatureContext 的 DEX 租约和受限 DexQuery 备用定位，缺失或歧义失败关闭；备用扫描的真实 DexKit／ART 行为未由 JVM 替身验收。

`ChatFooter.V1(String,long,p95.i):void` 是引用调用声明，不另安装 Hook；先保留原版 quote-info／quote-id 路径，再用 V1 与旧版输入栏刷新回退。消息分表 `f9.Za(String):String`、`f9.O3(String,long):e9` 和语音、图片、视频 API 同样是调用依赖，不能计入新增物理 Hook。

单开左划 7 个，右划开启 8 个。full-bind 已存在时新增 7 个独占目标，chat_message_binding 分区仍最多 3 个，未扩大共享白名单到任意方法。

## 同目标及间接影响

- **消息详情、艾特扩展、防撤回**：直接共用聊天绑定及消息行。新增权限只允许 swipe 加入精确 full-bind；固定包装顺序不改参数和结果，宿主异常保持，成功后各自绑定状态。所有六种三消费者安装顺序和两种关闭方向验证一个原生 Hook、幸存者正常、宿主一次；原有成功观察／短路／失败及跨管理入口互斥检查继续执行。
- **红包、收款、余额、脚本插件**：与现有图共用 RuntimeServices 的物理 Hook、任务、句柄和宿主域分区，并可能观察本功能实际发送产生的新宿主消息。验证真实管理器及实际安装器选定路径，不改这些功能的生产实现或开关。其完整业务对本功能真实发送的反应、任意可信脚本副作用仍需实机／逐脚本审查。
- **数据库及账号**：本功能只读消息行、成员名称与账号，不更新旧消息或消费支付事件。创建的新语音记录失败时只按登记的名字和原始账号删除；切换账号不允许清理另一个账号对象，触发生产恢复信号。消息返回及原生对象都复核 msgId/talker，避免分表误取。
- **共享资源**：FeatureBudget 从统一定义生成分区；本功能不借用支付专用额度。文件、主线程回调、语音转换与失败回滚属于受审的专用适配，具体额度见[功能说明](../../SWIPE_QUOTE.md)。空闲无轮询，任务拒绝、关闭与失败清理不清除其他所有者资源。
- **界面**：设置入口／返回／搜索接入聊天分类。媒体导航夹具由 12 更新为真实 13 个独立定义，旧四项媒体同页与名单布局回归继续通过；未修改既有媒体功能生产代码。

组合选取上述直接依赖者及受共同预算影响的原安装图，未做无依据的全功能排列组合。87 目标图包含 swipe、消息详情、艾特、防撤回、红包、收款、余额、插件八项；不包含资料页和四项聊天媒体，相关图外业务不能据此标记共存通过。

最终日志中的修改分区实用量为 `swipe_quote=7`、`chat_message_binding=3`、`message_details=2`、`mention_extension=13`、`anti_recall=14`、`auto_redpacket=25`、`custom_balance=11`、`database_write_sharing=3`、`payment_message_sharing=2`、`native_system_notice=2`；收款和插件另有成功观察物理目标。修改与观察合计 87，见 `final/coexistence.log` 的 FULL_OWNER_USAGE 和 87 条 FULL_TARGET。

## 生命周期与性能审查

FeatureContext 归属 SwipeResources、SwipeHost、SwipeFiles、运行时及能力租约。关闭先代际失效，再取消主线程业务回调、隔离 UI 清理、卸载 Hook 和后台释放文件；转发交接文件随接收 Activity 销毁释放。未完成或失败清理保留 FeatureContext 的 deferred owner 和额度，控制事件显式重试，不虚报已经释放。

目录首次扫描在工作线程且共享锁外执行，以原子状态拒绝竞争安装；最多扫描 16 个自有临时文件，遇到目录异常失败安装。语音原生库首次加载也不在 monitor 内；转换全局单 permit 串行。文件删除／许可释放／listener 解注册及语音回滚逐项隔离，失败保持 owner，清理 TaskOwner 只在任务实际退出后关闭并在文件状态锁外执行。

触摸 DOWN 去重后才定位一次消息行，MOVE／UP 使用已冻结目标；子项与树扫描有上限，避免每次 MOVE 分配扫描。弱键／弱消息引用、元数据表及磁盘有固定边界，主线程不做数据库、磁盘复制或图片解码。语音和普通复读有单在途门闩，拒绝清理未交接文件；关闭的代际不得启动新的转发。

这些是源码开销边界，不是帧耗时或内存收益测量。原版 `sendPrepared` 在主线程，本版把复制、编解码及宿主上传请求准备放到 Nice worker，避免文件 I/O 占主线程；仍需真实微信验证下游线程要求。不能凭方法内未直接检查 Looper 就宣称整条链线程安全。

## 原版保留与主动适配

保留左右划阈值、引用调用顺序、触感与视觉复位、消息类型映射、快速分享 Intent 标志、引用 XML 转义和时间规则、语音显示时长/CDN 阈值；不移植长按菜单和其他确认方式。

账号与联系人读取从原版全局 Account/Contact/MessageStore API 换为 Nice DIRECTORY 和功能局部消息存储；Nice 安装要求账号可用，发送再校验原账号，因此不把原版空账号／空 talker 后备视作正常生效路径。媒体路径保留原生/direct/VFS 顺序，但新增文件预算、交接租约和失败处理；消息对象改弱引用，过期时回查存储，无法恢复则拒绝。新增背压、活动会话检查、失败回滚和工作线程是明确实现适配，不能描述为零差异复制。

原生转发文件生命周期只在本地证明“功能关闭保留已交接文件，接收 Activity 销毁触发后台释放”；真实微信图片预处理和视频上传可能有异步读取，接收 Activity 生命周期是否完全覆盖仍是实机验收边界。JNI 编解码、宿主网络队列真正消费和服务端接收未由本地测试覆盖。

## 最终检查与证据

六条命令真实嵌套退出码全部为 0，运行前后 806 个非文档／非证据输入 SHA256 相同，见 `final/results.json`、`inputs-before.json`、`inputs-after.json` 和各日志：

| 命令 | 返回码 | 验证范围 |
| --- | ---: | --- |
| `NICE_SWIPE_WORK=/tmp/nice-swipe-check python3 scripts/check_swipe_quote.py` | 0 | 生产 SDK/API102 编译；消息／共享绑定；左右划终结顺序、指纹、转发/引用、语音、文件及失败路径 |
| `python3 scripts/check_project.py` | 0 | 静态边界、资源框架、配置备份、旧 schema、独立激活与目录 |
| `python3 scripts/check_payment_page_sdk.py` | 0 | 实际 SettingsModel、所有设置 UI 和路由 SDK/Compose 编译 |
| `python3 scripts/check_host_runtime_status.py` | 0 | 宿主运行状态与恢复边界 |
| `python3 scripts/check_balance_coexistence.py` | 0 | 87 目标生产组合、双向启停、80 次全图重开、额度、11 处余额故障及七功能反向故障、独立清理 |
| `python3 scripts/check_media_ui.py` | 0 | 旧媒体导航和真实 Compose Column 测量，不代替 Android 像素验收 |

专项还覆盖 swipe 8 个逐位置安装失败、关联 owner 保留及重试，双开与两种关闭顺序、20 次 swipe 重开、MOVE/终结事件去重、低阈值/纵向逃逸、会话切换确认无效、双击一次、语音 60,000ms 与 460,000-byte 边界、finish/上传队列失败回滚、宿主删除拒绝保留与原账号恢复重试、文件种类/全局额度拒绝、主线程队列拒绝、指纹 View detach 与平台解注册失败重试。声音编码和 ART、宿主/平台方法体均为明确夹具。

本轮修正过两类测试环境问题：Android Application 必须与 Activity 保持真实 ContextWrapper 共同类型；新增共享夹具不得删除收款 VFS 已有声明，并须设置 HostRuntime 生产已有的恢复回调。最终日志只对应修正后的稳定输入，不使用更早的失败或输入变动快照作为通过证据。

未执行 Gradle、APK、Android/R8、手机操作、ART Hook、真实消息发送、JNI 编解码或 60 分钟性能测量；未跟踪 CI。当前源码清单前三项完成 3/4，第④项按统一中文提交、实际远端 dev 同哈希及干净工作区闭环后计源码交付 4/4；本版实机 0/1。交付依据和待验收项见[DELIVERY](DELIVERY.md)。