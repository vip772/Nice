# 进退群监控：移植与资源审查

日期：2026-12-03。Nice 保持 **1.0.136（145）**，适配微信 **8.0.78（3180）主进程**。基线 `dev@8b2ce2c2a66037dfe2867063f738a371955c65ab`；来源 `pl/dev@678d1bf887926c077eceacdd17f0989f3bd402dc`，只读且工作区仍干净。本轮已获用户授权统一中文提交并推送 dev，实际 Git 回执以交付核验为准；不运行 Gradle、构建 APK、操作手机或追踪 CI。

由原有四个代理分别完成成员监测、通知与计数、回复发送、设置与附件；主代理负责整合、实际安装器、资源及当前源码验证。本文中的本地替身结果不代表 ART、真实数据库、Binder、UI 或设备性能。

## 生效链和业务

`FeatureDefinitions` 与标准 `ConfigSchema` 注册独立 `group_leave_monitor`，路由 `group-leave-monitor`，归于“群聊功能”。退群通知、邀请详情、进退群回复三开关独立激活，默认关闭；进／退回复子开关默认开启，但不能单独激活功能。`HostRuntime.refresh` 读取原子 host snapshot 后交给 `FeatureRegistry.apply`，`RuntimeFeatures` 绑定真实 `GroupLeaveMonitorFeature`，安装器核查 worker、主进程与 3180，再构造 `GroupLeaveMonitorRuntime`。

成员变化以成功提交后的完整 `chatroom.memberlist` 为准。初始预载仅建立基线，新群与异常后重新建立的基线有 15 秒保护；纯加入批次达到 10 人也进入保护。离开事件使用上一份群昵称，先退后进。空、缺失、重复、超长、超限或未就绪成员列表只使基线失效，不能合成退群事件。roomdata-only 更新只解析待决邀请，成员集合变动时重新保护，不凭它推断退群。

邀请人的身份仅来自 roomdata。每次真实成员加入及随后 inviter 补齐均先保存计数，再检查邀请通知的开关和通知范围；回复监听名单不限制计数。系统消息只补充观察昵称，不推断 inviter，不对加入事件增加去重；退群通知保留 5 秒去重。

回复保留文字／名片／两者顺序、全局起始秒延迟、七类阶段毫秒延迟、媒体顺序及重复项、群覆盖、独立禁用群、模板及绑定。模板和群设置保持继承模式；未显示的编辑项保留值。入群名字只在 worker 上按 100ms 间隔最多重试 2 秒；昵称、备注、观察名、群昵称、ID 的回退及旧群昵称按来源规则处理。名片网页地址和头像缩略图都使用 avatarUrl，本地通知的个人资料 URI 不充当网页地址。

回复变量只扫描原模板一次，不递归展开成员名称中携带的占位符。渲染先计算完整 UTF-16 输出，再为源文本、builder、最终字符串及艾特／名片中间值进行准入；单个活动回复 worker 的渲染权重为 2 MiB，属于下述 12 MiB 工作区。超额会报告并终止当前回复链，不截断内容或发送部分渲染结果。名片额外计入两份最多 256 KiB 的缩略图和 64 KiB 适配权重；这些是有界输入的权重估算，不是原生发送器的 heap 证明。

实名尾字只读取独立功能已成功保存的账号缓存；回复 worker 每次重新读取已发布文件，避免安装后的成功记录不可见。前缀和三类性别文字通过专用只读 `group-leave-real-tail-text` RPC 取五个标量，避免在宿主解码全配置。该 RPC 不新增设置，也不激活实名尾字查询。

## 原生入口与受控共享

- `chatroom` 三类 DML：WCDB compat、WCDB database、Android database 的 `insertWithOnConflict(String,String,ContentValues,int):long`、`updateWithOnConflict(String,ContentValues,String,String[],int):int`、`delete(String,String,String[]):int`。通过既有 `SharedDatabaseWrites`，保留防撤回／SNS／红包和既有观察者的相对次序。
- compat 提交：`SQLiteDatabase.beginTransactionWithListener(SQLiteTransactionListener):void`、`endTransaction():void`；非 compat 为各自 `SQLiteSession.endTransactionUnchecked(CancellationSignal,boolean):void`。原生对象及连接身份在正确提交边界核对。
- raw SQL：`Handle.preparedWithMainStatement(String|Statement):PreparedStatement` 两入口和 compat `SQLiteStatement.execute(Handle,android.os.CancellationSignal):void`。`SharedGroupTransactionTargets` 精确容纳 7 个可能目标，红包先进入、监控后进入；不放宽通用冲突检查。
- 消息：只订阅 3180 静态 AddMsg `b(...)→q0`，与支付、缓存、通知、实名尾字等共享；不订阅实例 `c(...)`。只复制接收端 type 10000 群系统消息的有界标量。
- 本地通知使用既有 `LocalSystemMessages` 的两个 scoped 目标，只为本次插入提供时间和身份，不重复调用宿主。
- 两个私有修改：精确 LuckyMoney URI span dispatcher 和平台 `TextView.setText(CharSequence,BufferType)`。通知链接使用 Nice 命名空间，颜色补丁保留原有点击、mention 和其他 span 身份。

事务监听处理 wrapper、raw SQL、savepoint、rollback、混合写入、roomdata-only、未知连接及替换；回调只在匹配成功提交后入队。未知或失效身份丢弃，不猜测群。关闭任何一方只释放自己的订阅，失败卸载保留该份计费供重试。

## 资源声明

这些数字是项目的准入权重，**不是 Java heap、native heap 或进程 RAM 上限／实测**。先去除重复快照、四轮显示名 token 列表、每个 protobuf 字段的 byte[]、全配置解码及不必要的首次实名缓存恢复，再扩大有依据的声明。

| 项目 | 字节／数量 | 持有及释放依据 |
| --- | ---: | --- |
| 成员长期状态 | 6,291,456 B | 最多 512 群，单个 detached snapshot 最多 3,145,728 B／5000 人；只淘汰本功能 LRU |
| 通知状态 | 393,216 B | 一个状态分区，最多 2048 个加权项，含观察名、旧群名、待决邀请及退群去重 |
| 回复链 | 524,288 B | 64 条，各 8192 B；超过权重整条拒绝，不截断 MemberInfo 或原群昵称 |
| 回复配置图 | 16,777,216 B | JSON 解析前先准入；结束按真实、按身份去重的图权重收费，超过预留量时补齐差额，不另加模板／绑定条数上限 |
| 收藏发送状态 | 131,072 B | 32 个身份任务，下载并发 4、VFS copy 2，运行者到实际退出才释放 |
| 协调队列 | 262,144 B | 合并最多 128 群，观察消息子队列 48 KiB |
| 事务／sender 等适配状态 | 1,048,576 B | 监控 combined journal 512 KiB；主回调／video／sender records 等 512 KiB |
| 实名缓存读取峰值 | 958,464 B | `2×397312 + 163840`；当前缓存、restore 的暂存图和序列化输入，回复关闭时不 restore |
| 解析及并发工作区 | 12,582,912 B | 组件构造前预申请并保持至实际退出；详见下一节 |
| 以上合计 | 38,969,344 B | 完整启用的保守组成，不是实际启动分配量 |
| 功能声明 | **39,845,888 B（38 MiB）** | 余 876,544 B（856 KiB） |

仅通知／邀请运行时，框架仍持有本功能原始配置，协调分区另计 4 MiB，回复配置图和实名读取分区不出现，因此低于完整启用峰值。

当前框架资源申报：2 个独占修改目标；28 通用句柄，其中 owned 15；scoped 订阅 2、能力租约 3；97 个统一任务槽；580 个 cache entry；34 个 scope 槽。compat 最坏为 8 个数据库修改订阅、1 个 AddMsg 和 2 个私有修改，总修改订阅 11；加 15 owned 与 2 scoped 得到 28 句柄。15 owned 可对应到五个主组件 owner（coordinator／provider／membership／observer／reply）、三份 directory lease、notice listen、三份 sender 主回调队列、两个 sender owner 及 PaymentDirectory owner；3 个能力租约已包含在这 15 项中，不能再重复相加。scope 另有四个 cache wrapper 和一个 TaskOwner，峰值推导为 33，声明 34。任务为 coordinator 1、reply chain 64、favorite job 32；视频沿用调用它的回复 worker，不另占统一任务。链和 favorite 都在 afterExit 后交接，取消不等于退出。cache entry 为成员 512、链 64、配置最多 2、notice 1、coordinator 1。

以上 28／33／97／580 是基于当前生产构造路径和硬限制的容量推导，**不是本轮实际压满组合的采样峰值**。安装器回归虽使用真实 Registry／Context／Controller／Scope／TaskOwner／BudgetCache，但 Notice／Reply／Observer 等子适配器为显式替身；夹具捕获峰值为 handles 9、owned 9、cache 18,481,152 B／3 entries、physical modifications 4、TaskOwner 1，只证明该夹具情形，不证明生产容量峰值。独立 App 媒体 loader 回归也不证明宿主 monitor 的这些组合峰值。

全局功能 cache 声明从 **577,798,144 B** 增至 **617,644,032 B**；上限从 **577,830,912 B** 增至 **617,676,800 B**，仍有 32,768 B 余量。`FeatureResourcePlan` 从当前声明生成分区和全局校验，没有给既有功能降额。新增数据库事务共享物理分区 7，其他共享目标分区的含义不变。

红包 wrapper 与 SQL 的跨代分区各保留 512 events／4 MiB／32 transactions；各实例仍 256 events／2 MiB／16 transactions。监控独立 combined 分区为 256 events／512 KiB／16 transactions，不借用或压缩红包容量。monitor 主回调独立 128；最多 64 chain delay、32 favorite poll、16 video completion 的设计峰值 112。monitor video 独立 16 records，媒体收件箱独立 64 件／256 MiB；已交给原生异步读取的不可变文件不因功能关闭而删掉。

### 工作区与关闭责任

Provider 为成员／显示名分别取上限加一的 SQL 文本；SQLite 按代码点裁切，Java 拒绝超过 UTF-16 上限的结果，成员或显示名已超限时不再读取 roomdata。roomdata BLOB 取 1 MiB 加一；十六进制 TEXT 取 `2×1MiB+5` 加一，完整 hex 不被当成半份 blob 截断。SQL 在物化前拒绝非 BMP 的 roomdata TEXT；旧的逐 char 十六进制解析原本也不能接受这些代理对。直接两遍扫描 hex，保留原来接受的 BMP／全角 hex 字符和 ASCII 空白，不创建清洗后的多份 String。protobuf reader 共享原 byte[] 的 offset／limit；文本先按旧 `String.trim` 语义裁掉字节边缘空白，再用固定 `maxChars+1` 字符缓冲解码，避免巨大 padding 或字段先解出无界字符串；不复制每个 member 和字段的 byte[]。

成员列表最多 5000 项；显示名在一次扫描中统计四种分隔符，只为第一种匹配的分隔符创建最终值；roomdata 通过一个 member HashSet 过滤。canonical Snapshot 只构造一次、容器不可变，membership 重用已验证实例；旧缓存与新值共存时不复制字符串 payload。差分只用一个 remaining set，roomdata-only 比较同样只用一个集合。

12 MiB 是覆盖有界 SQL 输入、解析／trim 字符串、最多 5000 项容器、canonical/diff 暂存以及并发回复 worker 的工作区权重；初始化时覆盖 JSON parse 中间容器和 graphWeight 的 IdentityHashMap。RuntimeServices 只有两个 shared workers，单 coordinator lane 不允许两个 provider drain 并行。provider/coordinator 占一条 worker 时，至多另一条 worker 执行 2 MiB 回复渲染；coordinator 空闲时，至多两条渲染合计 4 MiB，不存在两条渲染加一条 provider 的三路并发。名称解析仍可能临时读取 HostDirectory 的有界群名数据，因此 12 MiB 是否覆盖所有 ART 中间对象仍是权重估计，不能由渲染输出算式推出严格 heap 上限。配置、通知、成员长期状态及发送适配器另行收费，不能把未用满的成员缓存冒充解析额度；native decoder、WCDB、JNI 和宿主本身的分配仍需设备 RAM／GC 测量。

协调运行时在任何 payload 解析前登记 deferred cache 和 owner 并预留整个工作区；倒序清理先关闭 owner 再检查 cache wrapper。只有 drain 实际退出、reply／favorite 等 deferred 子资源已完成、其他清理成功，才能释放协调工作区。失败或迟到工作不能借新代绕过分区。

容量拒绝的成员替换是 fail-closed：先移除目标旧基线，再淘汰本功能 LRU，准入失败不恢复旧缓存或已淘汰的其他群，也不发差分。后续有效观测重新建立保护期。文档不将它描述为原子回滚。

## 配置、附件和计数

48 个设置包括 46 个用户项及两个本地操作字段。用户项进入统一备份；`count_epoch` 和 `count_reset_rooms` 为 `EXCLUDE_EPHEMERAL`，恢复时保留本机值。全局媒体保存为 JSON-array 字符串的 `nice-media:` 引用；嵌套 camelCase 媒体为数组。覆盖为对象、模板为数组、绑定为 `{groupId,label,templateId}`；模板／绑定 ID 最多 128 字符，没有任意记录条数上限。四类群名单与覆盖 key 的不同群并集最多 512，绑定不计入该并集。

收藏 ID 接受逗号／竖线、修剪空白、保留顺序及重复项，最多 64 个正 signed-long；超量／非法整次拒绝，不截断，送 native adapter 前用 `Long.toString` 规范前导零。媒体序列最多 64 个 token／1024 字符，保留重复类型及次序，未知类型可以忽略。全局 `delay_seconds` 是唯一起始延迟，嵌套 `delaySeconds` 拒绝；七阶段 delay 按 custom/global 继承。

导入前预检 MIME、件数、投影后的整份配置及已有引用；逐文件验证内容身份、单件大小和合计，成功后才返回完整有序结果。早先已成功导入的不可变文件可能在后续失败后暂时成为未引用文件，由既有媒体清理机制处理。最多 64 个不同附件、总 256 MiB、单件 100 MiB，备份 ZIP 纳入同一引用与边界。

邀请计数按 account／room／inviter 持久化到独立 SQLite，最多 8192 行／16 MiB、SQLite page cache 128 KiB；计数饱和到 `Integer.MAX_VALUE`。删除监听群同时清理 listen、两类禁用、覆盖、绑定及跨账号的该群计数，保留 notice_groups。

删除名单时，同一配置原子提交新的 UUID epoch 与删除群 journal；旧 journal 未成功应用前不能覆盖。count DB 把清理和 epoch acknowledgement 放在同一事务，重试不再擦掉新累计。IPC 使用 host snapshot 的同一 epoch；旧 epoch 返回 `ok=true,tracked=false`，不得生成通知或补回已删除计数。普通保存不因旧计数清理故障失败，host snapshot 返回 cleanupPending 后仍应用其他功能，仅报告专用 cleanup 诊断。已提交配置后清理失败，ZIP restore 必须保留已被提交配置引用的附件；只有 precommit 失败才撤回发布。

实际锁序为 SERIAL → Media LOCK → ConfigStore LOCK（需要媒体时）；count／snapshot 是 SERIAL → ConfigStore LOCK。没有从 ConfigStore LOCK 反向获取 SERIAL。全局 epoch 会让其他群的旧代计数回调在配置刷新窗口内也返回 untracked；该边界可能损失窗口内计数，不以本地夹具宣称零漏计。

观察名称缓存和输入均有边界：系统消息解析最多 64 个成员、状态最多 2048 项／384 KiB；队列溢出保留此前项并请求 reconciliation，reconciliation 能恢复成员及 inviter，不能恢复被拒消息独有的显示名。单名称过大只拒绝该名称，继续后续名称，单事件最多一条诊断。来源缓存只有过期清理阈值而无同样的硬上限，这是 Nice 的有界适配差异。

## 收藏设置与媒体预览

收藏选择器复用来源的类型筛选、标题／来源／标签／ID 搜索、整页选择／取消及图片视频预览，同时改用 `(updateTime,localId)` keyset 有界读取。游标为 `UUID:base36time:base36id`，绑定 account、contact DB、收藏 storage／DB、visibility、类型与搜索条件。旧页和同 token 可以回放，末页不会轮换 namespace；真正身份变化返回 `ACCOUNT_CHANGED`，无效／过期／查询不匹配的 token 返回 `FAILED`，后者不清空用户选择。选择始终保留原顺序和重复项；整页操作若超过 64 项则整次拒绝。

不调用会完整物化任意 blob/XML 的 `tc2.h5.H(long)` 或 `m3.convertFrom(Cursor)`。外层一次最多读 21 个 ID／type／time，每页扫描 20 项；每项原子 SQL `CASE length(...)` 限制 XML、favProto 和来源各 64 KiB、tagProto 8 KiB。选择性 wire reader 只解析实际类型需要的字段，搜索匹配完整解析字段后才生成 256／512 字符显示值；标签遵来源最多 8 项、每项 24 字符。超限明确失败并保留选择，不悄悄省略元数据。页面最多 20 项／64 KiB。

3180 原生表归属已独立核实：`hd2.c.invoke` 用当前账号路径 `/enFavorite.db` 和 `hd2.f.a` 创建收藏数据库；该表清单同时包含 `FavItemInfo` 与 `FavTagInfo`。标签名称应从当前收藏数据库查询，来源代码的 contact DB 查询不能作为正确归属证据。链接 `mr0.m:ks0` 的 wire4/title1、type20 `b03` 的 desc5/nickname3、type24 `zq0` 的 i6/g4，以及 tag 名称 wire2／ID wire3均按 3180 核对，未沿用旧反射猜测。

设置读取在微信设置服务中独立持有一个 worker／两个任务槽，单次运行工作区 2 MiB、跨 session 元数据 32 KiB。`openMedia` 使用同一 lane、worker 额度和身份检查；原子读取媒体所需的五个 rq0 wire 标量（T/I/d/K/M），通过精确 `tc2.s2.y(rq0)` 解析本地文件。读取前后及媒体 I/O 后重新核对账号、storage／DB、visibility 和类型；只回传只读文件描述符，私有路径不离开宿主。VFS 只用 8 KiB 缓冲复制一份最多 256 MiB 的临时文件，不下载、不增加线程；删除失败保留唯一文件及关闭代，成功清债前不能新建下一份文件或释放元数据额度。

Nice 预览使用独立一个 worker／24 个任务槽、缩略图 8 MiB、预览 16 MiB、解码工作区 1 MiB、元数据 64 KiB；这些不计入宿主监控 38 MiB。缩略图采样至 320px，图片预览最多 2048px；视频预览按 8 MiB 准入并用 MediaPlayer／SurfaceView，保留播放、暂停和进度控制。错误、重复及迟到响应关闭 FD；主线程待发布结果、忽略中断的解码和视频 pin 在实际退出／成功 release 前继续占用本代资源。旧代清理失败由静态 previous 保留，用户关闭／刷新／重开时重试，不启动轮询。编码器、图形缓冲、Binder 和平台 FD 的真实行为仍需设备验收。

## 当前验证与交付边界

本轮源码移植与下列本地检查已完成。项目入口、全新 SDK37／API102／Compose 整合编译、设置页及最终回复专项均已通过；928 项生产源码与成功编译清单核对无漂移。现有整合编译警告仍保留，未宣称无警告。

早期全源编译曾因缺失 `closed`、误用 `QUEUE_BYTES`、`BackupPolicy.EXCLUDE` 和活动改动漂移失败，这些问题已修正。设置夹具先因 helper 未声明 JSON checked exception、再因 classpath 优先加载 Android Stub JSON 而失败；补齐声明并调整 JVM JSON 优先级后，226 项全部通过。回复夹具也曾有 Java 测试结构错误；后续 4000 字符昵称和展开后 96,000 字符名片字段用例会先碰到链／sender 容量边界，无法证明预期渲染路径。最终改为可进入渲染的 3000 字符昵称，以及真实 sender 允许的标题 4096／描述 8192 字符回退用例，保留精确渲染诊断，不改变生产限制。名片用例只证明合法边界下完整文字回退，不声称覆盖不可到达的 fallback 工作区拒绝；旧 172／176 项结果不替代最终 181 项结果。

| 检查 | 当前结果及实测范围 |
| --- | --- |
| 项目入口 | `python3 scripts/check_project.py` exit 0；48 个目录项，当前总资源与真实注册绑定检查通过；[日志](project.log) |
| 成员 provider／membership | 53 项 JVM 断言及实际 SQLite 投影用例通过；含 canonical 重用、5000 人、BLOB／hex、padding／emoji、保护期／批量／顺序及丢失基线重新建立；平台／directory 为替身 |
| 收藏页及元数据 | 11,042 项断言 exit 0；真实 HostPage／Protocol／Metadata、SharedTasks／TaskOwner／ResourceBudget 和 SQLite，覆盖可回放 cursor、真实类型 wire、搜索先于裁片、大小边界、媒体 dispatch／身份复核／实际退出、旧代清理及收藏 DB 标签路由；媒体 helper 是显式替身；[日志](favorites.log)、[结果](favorites-result.json) |
| Nice 收藏预览 | 248 项断言 exit 0；整份真实 Kotlin 用 SDK37／Compose 定向编译，实际生命周期类，Android／transport／codec／player 为显式替身，覆盖分区上限、FD、取消、实际退出、视频 pin 与失败重试；[日志](media-ui.log) |
| 配置与附件归档 | 当前真实 archive／schema roundtrip、旧备份默认值、媒体及重复序列／ID、完整传输上限、路径拒绝和 rollback 通过；[日志](archive.log) |
| 全新 SDK37／API102／Compose | exit 0：928 个当前生产输入、80 个依赖，`changed_inputs=[]`、无重复类；55 个 AAR 元数据校验通过，Kotlin／javac 与 HomeBarContent 字节码目标检查通过；[结果](sdk-result.json)、[源码输入](sdk-inputs.json)、[依赖回执](sdk-dependencies.json)、[AAR 要求](sdk-android-requirements.json)、[日志](sdk.log) |
| 收藏本地媒体 helper | 34 项断言 exit 0；真实 helper／DeferredCleanup，显式 Android／WeChat 双边界，覆盖五标量、只读 FD、unlink 后可读、256 MiB／8 KiB 边界、删除失败债及 close-during-open；[日志](favorite-media.log)、[3180 原生合同](media-native.json) |
| 计数、通知与本地实名尾字文本 RPC | 使用最终 928-input SDK 输出重新执行，exit 0；真实 `ConfigStore`／`ConfigProvider`／`GroupLeaveInviteCountStore`／`GroupLeaveNoticeRuntime`，SQLite 与平台边界为显式替身。覆盖旧 epoch／重置 journal、重试幂等、并发写入、计数与开关／范围隔离、ZIP postcommit 附件保留及过大名称单项拒绝；[日志](count-lifecycle.log) |
| 收藏设置页当前源码与整页操作 | 226 项断言 exit 0：31 项导入、28 项当前收藏 decoder、73 项配置、24 项真实输入函数、70 项实际 Edits／整页选择。直接使用本轮 fresh SDK Kotlin classes，不重编生产 UI；覆盖本页添加／取消、原顺序／重复项、65 项整体拒绝、标签／大小／时间、稳定 ID 与最新配置合并。Bundle／MediaStore 为显式替身，不证明 ART／布局；[日志](ui.log)、[结果](ui-result.json) |
| 回复渲染 | 最终 181 项断言 exit 0：变量不递归展开、完整长名称、合法 32768 字符模板及重复艾特在渲染工作区超额时精确报告且不调用 native send；标题 4096／描述 8192 的真实 sender 名片失败后完整文字回退。另覆盖 64 条链、afterExit、关闭清理、收藏发送与独立分区边界，以及 10,978 模板／2,758 绑定的合法稠密配置图；实际 ReplyRuntime／CardSender 配合显式 Android／原生发送入口替身执行；[日志](reply.log)、[行为及图权重](reply-result.json) |
| 真实框架主件安装器 | 145 项断言 exit 0；八种激活组合、进程／版本门禁、部分安装回滚、24 轮启停、双向共享、独立关闭、容量拒绝、迟到回调和 actual-exit 计费。子适配器为显式替身；[日志](installer.log) |
| 数据库／消息共享及红包回归 | sharing 13,323 项断言 exit 0；覆盖九 DML／七事务目标、两类 AddMsg、20 代双向启停、独立关闭、卸载债及容量；另 SQL、commit-buffer、favorite-sender 当前回归均 exit 0。它们不直接验证真实 `GroupLeaveDatabaseObserver` 的提交处理；[共享](sharing.log)、[SQL](sql-transactions.log)、[commit buffer](commit-buffer.log)、[收藏发送](favorite-sender.log) |

本地保留阶段的交付前只读核验已通过：Nice HEAD 为 `8b2ce2c2a66037dfe2867063f738a371955c65ab`，暂存区为空，`git diff --check` exit 0，全部改动保留在本地工作区；pl HEAD 为 `678d1bf887926c077eceacdd17f0989f3bd402dc` 且工作区干净。928 项生产输入无漂移，本文与功能说明的 23 个本地链接有效，8 份 JSON 证据均可解析，证据目录未夹带临时 Java 源或 class 文件。当时尚未暂存、提交或推送；后续用户明确授权统一中文提交推送，进入 Git 交付阶段，生产源码保持不变。

Android/R8、微信 ART／真实连接池与提交、实际显示／发送／触摸、Binder 传输和至少 60 分钟同条件关闭／单开／多开／反复启停的 RAM／GC／线程／CPU／帧耗时仍需实机验收。本轮没有运行 Gradle、构建 APK、操作手机或追踪 CI。
