# N转发：生效链、Hook 协作与本地验证

## 基准与范围

Nice `/root/Nice`、`dev`，修改基准 `b95419330ac49d4de65fd9e2abad41dfee5cd29c`。继续中断时已核对真实工作区、分支、HEAD、规约、生产源码和证据；全部既有未提交修改保留。联网 fetch 后远端 dev 仍为该基准，无分叉。来源 `/root/pl` 的 dev 为 `678d1bf887926c077eceacdd17f0989f3bd402dc`，只读且干净。

Nice 1.0.49 / versionCode 58，新增独立 `message_forward`、四项默认关闭配置、Nice 页面与转发 Activity、朋友圈／收藏／聊天菜单、媒体与发送适配。完整配置、安装条件、正常与失败链见[功能说明](../../MESSAGE_FORWARD.md)。此处为源码和本地证据，真实宿主与性能结论单独保留。

## 真实声明与加载器

目标微信 8.0.78 / 3180、`com.tencent.mm` 主进程，使用注入 Application 的实际 ClassLoader。生产目标安装前通过精确描述符及字段类型校验；没有重新打开未受管 DEX bridge。

[精确合同](host-3180-exact-contracts.json)共 45 项已声明方法，包含 Hook 与调用依赖；[类／字段盘点](host-3180-exact-inventory.json)保留完整签名、访问标志、声明类、父类和原 DEX SHA256。审查程序 [host-3180-audit.py](host-3180-audit.py) 与[执行输出](host-3180-exact-audit.log)复核 45/45、缺失为空。程序依赖记录中的本地微信 DEX，未将原始 DEX 或 APK 入库。两份多选方法体文本仅裁去行尾空白；原始与归档 SHA256 记入 delivery-input-check.json。早期 [host-3180-contracts.json](host-3180-contracts.json) 的 20 项记录保留，不替代本轮 45 项核查。

| 精确 Hook 声明 | 阶段、行为和管理入口 |
| --- | --- |
| `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,android.view.View,android.view.ContextMenu$ContextMenuInfo):void` | 宿主成功后增加自有菜单；与 script_plugins 经专用共享适配器 |
| `com.tencent.mm.ui.chatting.viewitems.r0.onMMMenuItemSelected(android.view.MenuItem,int):void` | 自有 ID 点击消费，其余继续宿主；与 script_plugins 经专用适配器 |
| `com.tencent.mm.ui.chatting.component.m5.onCreateMMMenu(kj5.i4):void` | 宿主成功后增加多选入口；独占修改 |
| `com.tencent.mm.ui.chatting.component.n5.onMMMenuItemSelected(android.view.MenuItem,int):void` | 自有多选入口交 worker，其余宿主；独占修改 |
| `com.tencent.mm.plugin.fav.ui.gc/ea.a(kj5.i4,android.view.View,android.view.ContextMenu$ContextMenuInfo):void` | 两个真实声明，宿主成功后增加收藏菜单；独占修改 |
| `com.tencent.mm.plugin.fav.ui.v1/w4.onCreateContextMenu(android.view.ContextMenu,android.view.View,android.view.ContextMenu$ContextMenuInfo):void` | 两个真实声明，宿主成功后增加收藏菜单；独占修改 |
| `com.tencent.mm.plugin.fav.ui.hc/ia/a2/a5.onMMMenuItemSelected(android.view.MenuItem,int):void` | 四个真实声明，仅消费本功能菜单；独占修改 |
| `com.tencent.mm.plugin.sns.ui.listener.h1.onCreateContextMenu(android.view.ContextMenu,android.view.View,android.view.ContextMenu$ContextMenuInfo):void` | 宿主成功后增加朋友圈菜单；独占修改 |
| `com.tencent.mm.plugin.sns.ui.listener.c` 与 `gk4.c/d/n0` 的 `onMMMenuItemSelected(android.view.MenuItem,int):void` | 四个真实声明，仅消费本功能菜单；独占修改 |
| `fk4.u0.invokeSuspend(java.lang.Object):java.lang.Object` | 成功后捕获折叠内容监听，不改返回；FeatureContext.after |
| `dm3.g0.onGYNetEnd(int,int,int,java.lang.String,com.tencent.mm.network.y0,byte[]):void` | 成功后匹配自有发送完成场景；FeatureContext.after |
| `com.tencent.mm.ui.transmit.MsgRetransmitUI.i7(java.lang.String):void` | 自有 token 才处理静默转发完成；与 swipe_quote 精确共享 |

以上均为实例方法。斜杠合并项的每个完整 DEX 描述符在 JSON 中逐条列出。全部四入口的本地选定路径共 20 个物理 Hook（18 修改＋2 after），不把 45 项调用合同当安装数。`b5.v0()` 是调用依赖，不另安装 Hook。

真实 DEX 显示 `MsgRetransmitUI` 继承 `MMBaseActivity.onDestroy()`，本类没有直接声明该方法。生产不安装一个不存在的直接 onDestroy Hook，沿已有受管 ActivityLifecycleCallbacks 及 isInstance 处理页面终止；专项覆盖无关、重复、迟到销毁，页面退出不算业务成功。

`n5.d:List` 为真实选中消息，`n5.g:l5 → l5.d:b5` 为退出组件，`e9.field_msgId` 校验正 ID。菜单创建只加入口，点击复制并校验至多 256 条；worker 做消息快照及媒体准备，主线程同步退出成功后才启动编辑器。[多选方法体](host-3180-multi-menu.txt)及 [b5 数据库委派](host-3180-multi-database-call.txt)说明为何排除 `b5.w0()`：它可能沿选中 ID 逐条查消息，不能放进菜单创建扫描路径。`kj5.i4` 真实为 ContextMenu 具体实现类，测试也使用具体类，不以接口替身隐藏类型问题。

## 同目标与间接影响

`SharedForwardTargets` 只允许两条聊天菜单的 message_forward / script_plugins，以及转发完成的 message_forward / swipe_quote。复用 SharedChatBindings 的受管分发逻辑，新增 `forward_menu_sharing` 三目标保留分区；原 chat_message_binding 的允许声明不扩大，数据库与支付白名单不变。

转发在外，另一个消费者在内；只有每层 proceed 才继续，普通宿主至多执行一次。已调用 proceed 后的结果只读，已发生的宿主异常按原对象传播；前置／后置模块异常分别遵守已有共享适配器的回退规则。自有菜单 ID 和静默 token 由对应消费者分别校验，关闭一方只移除自己的订阅，未获准的 owner、不同签名和跨管理入口冲突明确拒绝。

- **插件**：直接共享聊天菜单和句柄管理，使用实际 PluginMenus、PluginOwner、BeanShell 与生产转发安装器验证。覆盖两种启停顺序、原生菜单／点击一次、插件短路、普通点击及幸存者；任意可信脚本的额外全局副作用不属于本图已证明范围。
- **快捷引用复读**：直接共享原生转发完成，双方各有 token／代际，普通转发继续原生；两种启停和三目标回归覆盖参数可见性、短路、异常及清理失败重试。
- **艾特、防撤回、红包、收款、余额、消息详情**：与上述消费者共用 RuntimeServices 的资源计划／任务和宿主能力，也可能观察转发产生的新消息。本轮不写旧消息或消费支付事件；账户身份与旧代在任务执行／结果应用前复核，关闭不重置其他功能状态。实际发送引发的宿主业务和任意脚本行为仍须实机审查。
- **全局预算**：FeatureResourcePlan 按定义生成资源分区，forward_menu_sharing 为保留适配器 owner。功能 24 修改／64 通用句柄／24 转交／4 任务／16 缓存条目及 4MiB／2 能力／4 after，不借其他功能资源。跨代、失败清理、不合作任务保留占用。

九功能图包含本功能及 mention_extension、anti_recall、auto_redpacket、auto_transfer、custom_balance、script_plugins、message_details、swipe_quote。选定路径为原 87＋本功能 20－共享完成目标 1＝106；两种开启及关闭顺序、无关配置稳定、80 次整图重开、转发故障和关联旧功能反向故障、回滚重试均通过。该图没有包含资料页和四项聊天媒体业务，不能转记为全部功能实机共存。

## 文件、监听与性能边界

临时文件在 worker 准入、复制／下载与清理；预算、retain／handoff、Provider 和回调容量见功能说明。朋友圈编辑器启动前将图片、视频、缩略图和实况视频作为一组原子 handoff；功能关闭保留已交接文件，Activity 销毁释放，启动失败或容量拒绝回滚。`ForwardOwnershipChecks` 调用真实启动路径验证，不只测试一个孤立文件容器。实际宿主可能在 Activity 退出后异步读取，租约覆盖的真实充分性仍待验收。

折叠监听关闭立即释放强模型引用；恢复必须在主线程且仍是当前 owner。setter 异常或 Handler 拒绝时保留弱引用、permit 与 DeferredCleanup 状态，下一次控制清理可重试；已被其他 owner 替换时不覆盖。关闭后残留监听只委派原监听，不再启动转发任务。

菜单路径不查库、不复制媒体；固定反射声明安装时解析，必要的小集合读取有 256 上限。目录、媒体、网络等耗时任务放受管 worker；网络有协议、重定向、10s 连接／15s 读取、大小／取消和读取期限约束。空闲无业务轮询。未测量真实帧耗时、CPU、GC 与长期内存，不能据此承诺没有掉帧或有量化内存收益。

## 最终验证

[final/results.json](final/results.json)绑定四条仓库命令、实际返回码与时间；[inputs-before.json](final/inputs-before.json)与[inputs-after.json](final/inputs-after.json)共 870 个非文档输入逐项 SHA256 一致。使用新临时目录直接执行仓库脚本，没有以旧编译产物代替最终验证。

| 命令 | 返回码 | 范围 |
| --- | ---: | --- |
| `python3 -u scripts/check_forward.py` | 0 | 全生产 core/runtime/script SDK/API102 编译；配置16状态、20次重开及20处安装故障、多选真实worker/UI链、共享目标、插件消费者、所有权、九功能组合、磁盘分享 |
| `python3 -u scripts/check_project.py` | 0 | 静态边界、资源框架、配置持久／备份／迁移、功能定义及生命周期 |
| `python3 -u scripts/check_payment_page_sdk.py` | 0 | 真实 SettingsModel、全部设置页面、ForwardActivity 与路由的 SDK/Compose 编译 |
| `python3 -u scripts/check_forward_provider.py` | 0 | 真实 Provider／文件生产源码 SDK 编译，未授权／共享UID／未发布／写读query拒绝、授权与撤回、无效URI和幂等abort |

ForwardChecks 还覆盖队列拒绝、关闭、257 条超限、原生退出失败不启动编辑器且 pending 标志清空，发送前／中取消、重复迟到回执以及结果不明不二次派发。共享目标 240 次重开，原有三消费者聊天绑定六种安装顺序及失败／清理重试也执行。磁盘存储覆盖不完整写入、发布、重启、24h过期、32文件／256MiB、路径穿越／符号链接和幂等回滚。

SDK 编译使用真实 Android SDK 和 API102 定义；JVM 平台、View／Dialog、Handler／Looper、UID／Binder授权、原生Hook安装与宿主方法体为明确替身。BeanShell、生产管理器／安装器和磁盘存储是真实代码，不能把它们扩展解释为 ART、Chooser、真实微信编辑器或发送验收。早期夹具的 View 构造、Dialog 父类、菜单具体类、isLongClickable、异步菜单等待及同名协议冲突已修正；prior-final-fast.log 只保留前次专项历史，以本 final 四命令为交付依据。

当前编号④交付，①调查、②实现、③本地验证完成 3/4。第④项按统一中文提交、实际远端 dev 同哈希、干净工作区与交付前输入核对闭环后计源码4/4。四入口实机0/4，Android/R8、ART/JNI、真实Binder／Chooser权限、真实原生编辑器与发送及至少60分钟性能待验收。未运行Gradle／APK、未操作手机、未跟踪CI。
