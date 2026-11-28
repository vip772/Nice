# Nice 1.0.134（143）：本地编辑即时生效与首页自动隐藏

## 现场与完成边界

- 基准：`dev@a5311371d6d89f0fc508ecdc90711c2f7827adf2`，开始时工作区／暂存区干净。
- 上轮范围记录：仅修本地修改聊天记录和首页悬浮底栏自动隐藏。本会话已完成修复与检查，用户在 Git 收尾选择中明确选定 **“中文提交并推送 dev”**，据此执行统一中文提交、普通推送和同SHA／干净工作区核验；下文提交前状态与证据保留为历史快照。来源 `pl/dev@678d1bf887926c077eceacdd17f0989f3bd402dc` 保持只读。
- 本记录覆盖源码、本地回归和3180原生静态证据；**不将这些结果视为实机ART／实际显示验收**。不运行Gradle、不构建APK、不操作微信、不追踪CI。
- 底栏只修改自动隐藏判定，不调整外观、拖动、玻璃、冷启动挂载或分页。底栏独立证据见[自动隐藏审查](../homebar-auto-hide-134/REVIEW.md)。

## 1. 原因与原生生效链

微信8.0.78（3180）、`com.tencent.mm`主进程、宿主ClassLoader。独立默认关闭的 `edit_message` 仍由统一配置 → HostRuntime → FeatureRegistry → RuntimeFeatures → EditMessageRuntime 安装，两菜单Hook／共享所有者及回调阶段保持。

### 正文未真正写入与未通知是两个问题

旧路径直接反射修改 `e9.field_content` 后调用 `f9.Ic(long,e9):int`。真实DEX证明 `im.c8.convertTo()` 仅在内容dirty位 `o=true` 时把content放入ContentValues；原生 `e9.b1(String)`最终调用父setter设置正文和dirty。直接赋字段可能不写正文；原生storage返回非零不证明正文已写。旧WCDB备用路径虽有正文CAS，却缺少当前聊天原生更新通知。

本版只执行一次正确会话分表的content-only CAS，条件绑定msgId、talker、type、isSend、msgSvrId、createTime及旧content；CAS为0即失败，不尝试默认表的旧副本、不做第二次无CAS的Ic保存。成功后读已提交完整行，每次new e9，经 `convertFrom(Cursor)`解码（调用前检查正文512Ki字符上限），用b1标记完整独立对象的正文，再复用原生顺序：

```text
qf5.s0.doNotify()
f9.Z0(new vn3.l0(talker, "update", freshMessage, 0))
```

当前聊天原生监听按talker匹配 → ACTION_UPDATE → 原生异步载入 → f9.s4查询 → 每条new e9+convertFrom → 主线程回填 → 内容diff／绑定。转账收发两侧binder读取 `e9.N1() → dx0.r.v() → K0(feedesc)`；parser按规范化XML全文及相等校验缓存，不按msgId。因此不清空全局缓存、不强改TextView、不增加UI Hook或延时轮询。弹窗暂失焦时遵守原生队列，正常dismiss后焦点恢复重放更新，不伪造焦点。

真实逐指令合同、原APK／17DEX／工具哈希、调用签名和偏移见[storage原生证据](native/README.md)及[转账与当前聊天链](transfer-native/FINDINGS.md)。原生锁／Looper可延后分发，不能声称同一保存调用栈同步绘制；目标是在当前聊天自然事件刷新中生效，无需退出重进。实际显示和时延仍待设备验收。

### 写入与通知分别报告

正文CAS成功后，通知失败只报告“已保存，但即时刷新通知失败”，不伪报正文回滚、不重放写库。正常成功关闭表单，触发原生焦点恢复。账户／数据库代际在获取storage或writer后再次核验；实际写调用使用同一个已捕获对象，禁止旧代校验后动态取新账户库。

## 2. 编辑安全与标准化

- 表单携带首次读取的不可变消息快照，保存／恢复在仓库入口重读同一会话规范分表并校验身份、类型、时间和正文；过期草稿拒绝覆盖宿主更新。
- 群消息前缀识别仅限收到的群消息；本人正文中的冒号换行不被截断。普通文本中的XML样式正文仍按文本，不触发转账／引用编辑。
- 引用级联只修改同一会话的文本／引用；不把转账卡片XML替换成普通文字，不按裸svrid回退到其他会话。A引用B且B引用C时只改B自己的回复，保留B引用的C和C原文。
- 嵌套引用按内外两层分别转义；CDATA按字面文本解码，外层保存可规范为转义文本。局部有界区间定位跳过CDATA／注释／属性引号，按同名元素深度匹配，不用非贪婪正则穿透嵌套闭标签；保留未编辑的XML片段。它不处理DTD或外部实体，不是通用XML验证器。
- 金额字段只改本地正文中明确金额；不修改transferid、支付附言、收款状态或真实账务。不含金额字段的卡片明确拒绝，合法相同金额允许。输入／最终长度／转义放大检查先于备份写入。
- 首次原文在主写前事务准入；仅 CAS 返回 **0 行**或确定未调用 SQL 时，才撤销本次新建且仍匹配原文的恢复点，已有首次原文不删除。持久成功而通知失败保留备份；异常或非规范影响行数导致写入结果不明确时不擅自删除恢复证据。
- 表单读取、完整保存／恢复、引用级联及原文清理在同一个跨仓库实例的 worker 锁内串行，防止失败保存或成功恢复的清理与另一笔编辑交错。正常单 runtime 菜单另有 `busy`／受管理代际屏障；并发回归验证的是仓库层的防御边界，不声称已复现真实菜单同时提交。
- 会话摘要为辅助更新：同一SQL检查该消息仍为规范表最新记录及摘要旧值，避免晚写覆盖新消息；原生会话维护已更新的其他状态不做宽泛回退写。

## 3. 修改范围与资源

生产仅编辑以下七个编辑／存储文件，以及两个底栏文件和版本字段：

- [ChatRecordStore.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/chatrecord/ChatRecordStore.kt)
- [EditMessageWriter.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageWriter.kt)
- [EditMessageRepository.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageRepository.kt)
- [EditMessageXml.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageXml.kt)
- [EditMessageRuntime.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageRuntime.kt)
- [EditMessageDialog.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/EditMessageDialog.kt)
- [MessageOriginals.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/editmsg/MessageOriginals.kt)
- [HomeBarOwner.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt)、[HomeBarTargets.kt](../../../runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarTargets.kt)
- [版本字段](../../../app/build.gradle.kts)：1.0.134／143。

不改变功能ID、配置／备份格式、共享白名单、公共预算或工作线程。当前生产定义实算：40功能；修改439、通用句柄1104、转交438、observe32、after219、scoped4、任务槽64、能力租约50、缓存21798条／501841920B（478.59375MiB），缓存全局上限502267904B（479MiB），前后均不变。

| 功能 | 修改／通用／转交 | 任务／能力 | 缓存准入 |
| --- | --- | --- | --- |
| 本地编辑 | 2／4／2 | 2／1 | 1条／8MiB |
| 首页底栏 | 18／23／3 | 0／2 | 34条／136MiB |
| 关联输入统计 | 0／14／3，after11 | 2／1 | 1条／20MiB |

编辑快照复用已有正文字符串；单次worker使用ContentValues、完整独立消息、游标和通知对象，不建立常驻正文缓存／线程／轮询。XML区间扫描为worker局部、线性有界，无DOM全树。新增对象随当前owner／任务释放；关闭先失效，旧代在途／主队列清理完成前保持原计费。原文库8192条／64MiB正文、68MiB文件准入目标保持，**磁盘界限与声明权重均非设备实测RAM**。真实完整行解码、宿主队列、GC及长期内存仍需设备测量。

## 4. 验证与有效失败

最终六组命令全部退出0，1442项生产／构建／脚本／夹具输入在整轮前后无漂移；完整SDK/API102/Compose及javac覆盖824项生产源码、80项依赖，无重复类。命令／退出码／日志、7个SQLite摘要条件用例及输入冻结见[交付结果](results.json)，跨实例锁的同一回归旧失败见[负对照结果](journal-negative-control/result.json)，本次独立审查边界见[接续审查](CONTINUATION_REVIEW.md)。中间编译通过不替代最终源码，局部旧对照失败及夹具纠正均保留，不放宽生产容量或删除断言。

- 聊天专项重新编译实际core／runtime／编辑安装器和共享适配器；Android、WCDB、原文事务、原生通知和当前列表载入体为明确JVM替身。数据库记录与可见消息对象独立，按账户／分表／完整CAS条件模拟，不再因同一个对象被改就冒充持久化成功。
- 保留既有80轮配对启停、13个安装失败位置、容量准入／超限、卸载清债及输入统计联动；新增保存／恢复20轮、过期快照、分表冲突、获取对象时切号、通知失败不重复写、原文事务失败与CAS恢复点、伪XML、转账字段保留及嵌套引用独立XML解析。19组修复边界中的并发组使用两个仓库／原文库对象，分别停在失败保存的CAS前、成功恢复的CAS后／删备份前，核对后继保存保留可实际恢复的唯一原文；异常SQL影响行数与写入异常均保留证据、不重试。
- 最后一次完整编译失败（Writer `Any!` 返回类型）、账户拒绝后错误恢复点、嵌套XML尾部错误、检查期间输入漂移及早期夹具诊断均保留在 `attempts/`。容量诊断曾误要求仅一次错误上报；实际主写后fresh解码与辅助摘要分别拒绝超大正文、两者均有界上报，最终断言分别检查“解码／通知均未执行”和“上报类型／数量有界”，没有放宽正文上限。
- 会话摘要SQL从当前生产语句提取，Python内存SQLite验证竞态条件；它不是WCDB／ART验收。
- 底栏同一新增回归对a531137旧生产断言失败，新owner／all通过；已有共享目标、中央预算、双窗口及沉浸场景保留。
- 实际SDK/API102/Compose编译、项目规则、宿主状态和关联悬浮安装／恢复另行验证。未运行APK／R8或设备测试。

## 5. 用户设备待验收

请只用非重要测试记录，编辑仅本机保存且关闭不撤销：

1. 在当前聊天编辑并保存转账金额，弹窗关闭后直接观察原消息卡片，无需退出聊天；接着“恢复”并观察原位恢复，核对附言、状态及真实账务未变。分别测收／发、群／私聊及与输入统计同开。
2. 验证文本冒号换行、引用嵌套／特殊字符、并发收到更新时旧草稿拒绝；账户切换、关闭重开及历史原文恢复。
3. 开启首页悬浮模式及自动隐藏，以消费方向验收：`dy>0` 隐藏（普通竖向手指上拖）、`dy<0` 显示（手指下拖）；停止／惯性保持最后显隐，跨页返回、前后台与双窗口无串扰；复核原来正常的外观和点击。
4. Android/R8、API102 ART安装卸载、真实WCDB与原文磁盘、焦点恢复后的像素／时延及同条件至少60分钟帧耗时／CPU／GC／内存：均待验收，不宣称零掉帧。

源码及必要本地验证已完成；用户其后明确选择统一中文提交推送dev，按该选择执行Git闭环。提交前状态与最终格式、链接及输入复核见[本地交付](DELIVERY.md)，实际提交／推送结果以最终Git回执为准，不用本文预先宣称成功。
