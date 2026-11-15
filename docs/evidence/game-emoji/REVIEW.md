# Nice 1.0.56（65）筛子猜拳接入与兼容审查

基准：Nice `dev / 9fc2d5d4b4b80b45c556a5f4ce1ad3361e3c1d73`；参考pl `dev / 678d1bf887926c077eceacdd17f0989f3bd402dc`。中断恢复时重新核对分支、HEAD、未提交差异、协作规范、证据和当前源码，保留全部已有修改；pl保持只读且干净。参考文件SHA256见[source-provenance.json](source-provenance.json)。用户已授权移植、Nice主题适配和完成后统一提交推送。

固定清单①完整链路／兼容调查、②移植与主题、③最终允许检查已完成3/4；④以包含本文的统一中文提交、实际远端dev同哈希、干净工作区和交付前输入核对闭环后计源码交付4/4。新版实机0/1，原生执行和性能分开验收。

## 实际目标、安装条件与字段

配置定义位于core，业务安装器 `features/gameemoji/GameEmojiFeature`，运行适配器在 `host/gameemoji`；只有app承载Compose。功能ID `game_emoji_result`，默认关闭，任一模式开启时激活。配置保存、通知、HostRuntime控制刷新、FeatureRegistry代际安装和诊断状态使用既有链路。注册范围仅微信8.0.78／versionCode3180的 `com.tencent.mm` 主进程；按Application真实ClassLoader解析，Executable身份包含实际声明类和加载器。

| 目标／操作 | 完整合同与阶段 |
| --- | --- |
| 发送修改 | 公共、非静态 `com.tencent.mm.feature.emoji.b0.sj(java.lang.String, com.tencent.mm.storage.emotion.EmojiInfo, com.tencent.mm.storage.e9, com.tencent.mm.plugin.msg.MsgIdTalker, p95.d, int):void`；在原调用前识别／改写或短路 |
| 选择模式页面观察 | 框架实例 `android.app.Activity.onResume():void`，经 `FeatureUi.observeResumes → context.after` 成功后通知，宿主异常时不通知；只接收相同Application的Activity |
| 平台生命周期 | `Application.registerActivityLifecycleCallbacks`，通过 `context.listen` 注册并拥有对应unregister句柄；记录弱Activity，pause／destroy清空 |
| 直接重发 | 反射调用同一个已校验sj方法，参数快照长度6，不保留FeatureInvocation；由有界弱身份Token跨异步艾特恢复传递 |

固定发送描述符失败才走 `HostDomains.DEX` 能力：query `game_emoji.send` 版本1，特征串 `NetSceneUploadEmoji: msgId`，仍限制声明类、六参数、public、实例void合同，缺失或歧义拒绝安装。所有定位和字段解析在工作线程；本轮真实DEX验证了固定路径，备用实际扫描未单独故障注入，不能据此声称Tinker补丁或其他宿主版本已验证。

[真实声明与哈希](host-3180-inventory.json)由 `scripts/inspect_game_emoji_host.py` 直接解析保留DEX获得；发送／包装调用者及EmojiInfo继承关系均属于 `/tmp/wechat8078_dex/classes12.dex`，SHA256为 `718d9c9bba0ed0fad76ae8bcc35e4fd283c39a5dd7de4f3b5610e4306a8e3fcb`。`EmojiInfo extends im.w2`，全部12字段声明在im.w2：

| 字段 | 类型 | 写值 |
| --- | --- | --- |
| field_md5／field_size／field_name | String／int／String | 原版九资产的MD5／大小／文件名 |
| field_content | String | `<gameext type="T" content="V" ></gameext>`，骰子T=2、V=点数+3；猜拳T=1、V=1～3 |
| field_svrid | String | 空字符串 |
| field_catalog／field_reserved3／field_reserved4 | int | 50／0／0 |
| field_groupId／field_source | String／int | 字符串50／0 |
| field_designerID／field_thumbUrl | String | null／null |

[方法体引用摘录](host-3180-body.txt)及[提取来源](host-body-provenance.json)确认正确方向是 `b72.h.Y(...) → b0.sj(...)`，不是反向。sj读取所选EmojiInfo、生成原生e9消息、调用 `f9.yb(e9):long` 插入，然后创建 `c72.y(String,String,EmojiInfo,long,int,int)` 并交给 `r1.g(m1):boolean`。摘录只列声明和引用指令，不是完整控制流反汇编或真实发送证明。

## 同目标协作与全部直接消费者

`EmojiMentions.installSender` 已修改同一个sj入口，不能再安装第二个独占物理Hook。新增 `SharedGameEmojiTargets` 只允许上述精确实例签名及 `game_emoji_result`／`mention_extension` 两个所有者；专用 `game_emoji_send_sharing` 分区仅1个物理目标，业务订阅仍分别付费。RuntimeServices的未知所有者、observe、after、scoped和script独占入口保持跨入口冲突拒绝，未放宽DB、支付或转发白名单。

共用 `SharedChatBindings` 的执行规则：

1. 安装顺序不改变执行顺序，游戏外层、艾特内层。固定模式修改原EmojiInfo后再交给艾特；选择模式短路，尚未选定时既不进入艾特也不执行宿主。
2. 选择认领后先清空Pending和回调，锁外改写／调用宿主；重发Token弱持同一个emoji身份。艾特捕获Token并在异步选择或成员查询恢复时重新进入标记，最终不二次弹游戏窗口。Token在finally恢复或remove，不把整个调用、Activity或配置放入全局。
3. 每次共享链中的 `proceed` 至多一次。模块前置异常报告并恢复参数后继续一次，模块后置异常不重复宿主，宿主异常原样传播。业务中已经发生的字段写入遵循原功能的attempt-all语义，不宣称对象内部字段可事务回滚。
4. 关闭只移除当前所有者；最后一个订阅才卸载物理Hook。原生安装／卸载和回调在目标map锁外执行；安装／关闭在途目标拒绝新申请。卸载失败使回调失活、保留目标和permit，禁止新所有者绕过，原句柄重试成功后释放。

公共排序抽为 `order(String)`，原聊天详情外层、右划中层、艾特内层及防撤回成功观察保持。直接消费者按实际依赖选择回归：

| 受影响消费者 | 依据与最终覆盖 |
| --- | --- |
| 新游戏功能＋表情艾特 | 同一个sj、共享resume、异步选择和数据库／上传场景；实际安装器双向启停、取消、一次发送和游戏关闭后的艾特续发 |
| 消息详情／右划／艾特／防撤回 | 共用SharedChatBindings与观察入口；全部六种三方安装顺序、双向关闭、160次绑定重开、异常／短路／失败重试 |
| N转发／脚本菜单／右划完成 | 共用SharedChatBindings的另一精确分区；三目标、240次重开、真实PluginMenus／PluginOwner／BeanShell协作及存活功能 |
| 支付、余额、上述消息功能和转发 | 共用RuntimeServices分区、句柄和注册器；原九消费者图加游戏为十消费者115目标，80次全图重开和原生句柄身份保持 |

选择模式单开2物理目标，与仅表情艾特同开5目标（共享sender／resume＋艾特3个下游目标）。九消费者图本已有sender和resume，因此加游戏后仍115目标。该组合不包含资料页和四项媒体的全业务，不登记为全部15功能或任意可信脚本全组合通过。动态脚本若尝试同一sj仍按冲突明确失败，不能把任意脚本副作用视为已验证隔离。

## 三条间接影响链

- Hook／调用链：游戏改写发生在消息入库和上传前，艾特必须在其后执行；没有新增数据库Hook、消息事件或网络提交。`EmojiMentions.insert` 只在自身Send作用域、type47、direction1、匹配talker时合并原source，之后按talker／消息ID绑定scene，不消费游戏Pending。游戏不触碰source、talker、消息ID或艾特名单。
- 共享资源：游戏使用独立资源声明，不能消费其他功能分区；resume复用观察Hub。新增专用共享物理分区1，原有独占分区未扩张。共享执行器、缓存、配置与诊断机制保持，游戏不申请业务任务池、文件或网络缓存。
- 业务状态：游戏不持有账户、数据库事务或支付去重状态。自动收款 `handleMessage` 先拒绝outgoing，再解析转账；红包数据库路径先要求wcpayinfo和红包marker；艾特来信提醒要求direction0。新游戏发送不会成为这些入账／来信业务。余额和资料显示无相关EmojiInfo写入。N转发、右划和PaymentEmojiSender可能通过原生emoji入口发送：保持原版的全局游戏表情识别范围，因此固定／选择策略适用于抵达sj的游戏表情；普通表情不改写，独立发送队列和所有者不转移。真实自动回复／多收件人游戏转发等原生联动仍需实机验证，不承诺被JVM安装图覆盖。

配置变化由Nice统一注册器先清理旧代再安装；与原版动态读取偏好的工程实现不同，但两模式优先级和结果规则保留。无关日志设置不重复安装。关闭一个功能不会清除另一功能的配置、资源或状态；游戏已完成选择、将发送交给艾特后，游戏关闭不取消艾特已经拥有的发送。等待游戏选择尚未交接时关闭则取消该请求。账户／加载器更换由HostRuntime既有生命周期管理，游戏本身不引入持久账户缓存；未单独以真实登录更换作验收。

## 生命周期、资源与开销

声明 `FeatureBudget(1,8,4,0,0,0,0,1,1,0)`，FeatureDefinition代际scope容量8；物理共享目标另归适配器分区。正常固定模式通用2（feature对象＋sender订阅）、转交1；选择模式通用5／转交3（UI、listener、feature、after、sender），已通过生产组合计数断言。备用DEX额外1能力／1转交／1通用句柄，最大选择路径6/8、4/4；备用预算为静态核算，未伪造实测值。after最多1，业务task／cache为0。

每代至多一个Pending（receiver＋6参数快照）、一个UI Request、一个posted open、一份弱Activity和一个选择Activity；没有自建线程、轮询、重试定时器、图片缓存或磁盘／网络IO。识别路径最多读取3字段和比较9个静态MD5，字段与方法只在安装时解析；普通表情不复制参数、不调度主线程。匹配游戏固定结果时构造12项写值，选择模式只在认领时复制6参数。共享Hook框架的必要快照仍存在，不据此声称零分配或零开销。

UI及生命周期监听分别通过context.own／listen计费，选择模式才创建。远程Reply改为静态内部类，只有显式弱UI引用和Request；没有隐式外部实例强引用。所有请求终态清空selected／cancelled／fallback／dismiss；Pending认领、取消或关闭清空宿主引用。关闭清理Handler、弱Activity、当前请求与窗口dismiss；监听反注册、Hook卸载失败各自保留清理责任供注册器重试。关闭后的迟到握手仍向旧窗口发dismiss，旧代结果不能消费新请求。

无窗口直接透传；投递拒绝或执行open前窗口失效原样重发一次；启动Activity异常报告并取消。用户取消不发；选择字段写入失败停止重发；固定写入失败报告后执行原调用。宿主失败不自动补发。真实Window／Binder／ResultReceiver异步顺序仍待平台验证，功能不增加高频日志或任意异常消息输出。

## 最终验证与中间失败

[最终结果](final/results.json)5/5退出0；[输入稳定性](final/input-stability.json)905个生产／验证输入前后SHA256相同。完整命令、返回码、耗时和日志保存于final；[runner](final/runner.py)限制并发2，不运行Gradle、APK或手机操作。

| 命令 | 返回码 | 覆盖／日志 |
| --- | ---: | --- |
| `python3 scripts/check_project.py` | 0 | [project.log](final/project.log)：核心框架、资源、配置72组合、备份／旧schema、搜索总数、XML、边界与HostSession |
| `python3 scripts/check_payment_page_sdk.py` | 0 | [compose.log](final/compose.log)：真实SettingsModel、全部app／runtime及设置页／路由的SDK／Compose编译 |
| `python3 scripts/check_game_emoji.py` | 0 | [game.log](final/game.log)：当前core／runtime／script SDK／API102编译，真实DEX哈希、方法／字段合同及六套游戏／共享夹具 |
| `python3 scripts/check_balance_coexistence.py` | 0 | [balance.log](final/balance.log)：完整支付／余额／消息直接消费者、独立启停、87目标图、故障回滚与资源计费 |
| `python3 scripts/check_host_runtime_status.py` | 0 | [status.log](final/status.log)：HostRuntime／注册器／诊断启动、失败恢复、重连／乱序／关闭与持久状态 |

游戏覆盖全部9种固定结果及选择、12字段、名称／协议／MD5识别、普通表情、默认关闭、无UI固定模式、并发抑制、无效／取消／重复回包、停用dismiss、跨代结果、投递拒绝、窗口失效、Activity启动失败、20次排队中关闭、宿主异常不重复、两处物理安装失败与重试。共享覆盖双向启停、80次局部和80次整图重开、非审核入口／重复／限额拒绝、卸载失败保留预算和重试。实际安装器／管理器／所有权／ReceiverTransport为生产实现，Android调度／Binder、API102原生入口和微信方法体为显式JVM替身。

中间失败已保留于本地 `/tmp/nice-game-checks`：Activity原属性visible与setVisible冲突后改为dialogVisible；夹具缺DIRECTORY能力后补全注册；只开表情艾特组合物理数误写6后按实际图修正为5。原FeatureUi.choices基线已有一次入队，额外重复行已撤回，最终该文件无diff，不登记为修复成果。早期behavior-third复用了旧SDK产物，只是中间快照；最终game检查从当前生产源码重新编译，包含静态Reply及savedInstanceState修改。编译日志保留既有警告，没有将其删除或当作零警告结果。

## 实机与性能边界

新版实机0/1；统一验收入口、二／三级页面返回与即时保存、六点／三拳实际送达、两模式切换、取消／并发发送／普通表情、艾特同开及分别关闭、备份导入和微信重启。自动emoji回复／转发及原生登录／加载器变化按实际环境补充联动验收。

没有运行Gradle、构建本地APK或操作用户手机，推送后不跟踪CI。Android/R8、ART原生Hook、Binder死亡／进程切换、实际窗口消失时序和送达待验收。没有帧耗时、CPU、分配／GC或至少60分钟同条件内存数据，不承诺零掉帧或量化内存收益。设备验收需比较关闭、单开、相关多开和反复启停，覆盖首页滚动、聊天进出、前后台、关闭释放与长期增长；缺数据保持待验收。