# 联系人名单缓存与分页交付核查

基准 `/root/Nice`，分支 `dev`，HEAD / 联网核对的 `origin/dev` 为 `0c8f54795da68e576174a79c19a278f0a70ef43e`。续作前核对工作区、diff、项目规则及真实源码；保留此前自动收款消息时间修复、测试和全部证据。参考 `/root/pl` 只读。版本沿用同批准备的 **1.0.28（37）**。

本轮源码交付清单：1 读取链路与参考核查、2 实现与名单专项、3 关联回归/完整差异/文档、4 统一提交推送。源码交付4/4（100%），第4项以包含本文的统一提交及origin/dev同哈希核对作为Git凭据。此清单不包含或替代实机验收。新版联系人实机验收0/1，缺少Android/R8和安装条件；同批自动收款真实到账验收仍为0/1。

## 问题与最终行为

旧实现打开时清空当前可见列表，每20条跨进程请求一次，按 OFFSET 递增查询；内存缓存只在当前设置模型和5分钟内有效，应用进程重建后失效。用户反馈等待较长及偶发失败。上述代码足以确认空白等待、重复跨进程往返和重启丢失缓存的机制；缺少旧版具体失败日志，不能把所有现场失败归为同一原因。

新链路为 `MainActivity/SettingsModel → ContactDirectory → ReceiverContactDirectoryTransport → HostContactPage → HostDirectory`。连接时校验账号并预读磁盘；进入名单保留已校验账号最近完整快照，后台更新。首次无缓存按批呈现，全部成功才原子保存；同账号失败保留旧名单，合法空结果与错误区分。账号变化隔离可见名单、头像、文件与旧代回调；账号重新校验期间暂禁保存。原有wxid、`|`编码、配置Schema、已选名单备份及模板草稿语义保留。

缓存使用 `noBackupFilesDir`，账号SHA-256文件名，含版本、账号、数量、字段容量及SHA-256尾部校验；仅完整快照原子替换。读缓存失败按无缓存走实时查询，写失败保留成功实时结果并提示，失败或取消不覆盖上次完整文件。首批及中间进度有限发布；已有快照只在完整刷新后替换，状态和Compose记忆键避免全名单结构比较。

## 目标、所有权与间接影响

本次联系人部分不新增/删除/替换Hook，不修改已有消息回调语义。仍限3180主进程实际宿主ClassLoader，后台解析并校验：

| 目标 | 用途与证据 |
| --- | --- |
| static `gp0.j1.x(): <存储对象>`，其字段 `f` | 获取本次当前库；不将数据库、Cursor或账号存为全局引用 |
| instance `f`实际声明类型上的 `B(String, String[]): android.database.Cursor` | 只读SQL；`try-with-resources`关闭Cursor；查询前后校验账号与数据库对象身份 |
| static `b41.u1.l(String, String): String` | 原HostDirectory共享反射签名；成员先、群后；联系人分页不调用，已有显示名消费者继续回归 |

设置入口 `SettingsEntry` 的同一 `ResourceScope` 已归属HostContactPage；关闭先置closed，关闭目录并取消TaskOwner/SharedTasks，重复关闭安全。反射元数据仅在该所有者中复用，不保留数据库/名单。Nice侧控制器、缓存worker和头像worker归属SettingsModel，断连清内存、销毁关闭；图片回调按账号代际和行取消隔离。

宿主原所有者只允许1个在途任务，回复发出但任务尚未返回时，下一页可能已到达并被拒绝。现明确允许**1个运行+1个等待**，线程仍1个，等待队列从2缩到1；第三请求明确拒绝，不扩大为无界在途。生产收发代码的同步回调替身刻意复现该重入窗口，300条/3页通过。

三条链路复核：

- Hook/业务：联系人分页只读，不消费红包/转账事件、不修改返回和异常、不拦截宿主；没有新增同目标Hook所有者或顺序。时间字段修复仍沿用已核查的SharedPaymentMessages共存语义，详见[独立修复证据](../auto-transfer/message-time-repair/REVIEW.md)。
- 资源：设置目录使用独立专用有界worker，不占FeatureContext业务Hook/查询任务配额，不增加业务全局缓存。查询共用宿主本地数据库的只读入口，SQL范围保持好友/群及排除规则；keyset避免递增OFFSET扫描，不包长事务。线程、队列、载荷、快照和文件具体预算见[功能说明](../../CONTACT_DIRECTORY.md)。
- 状态：设置选择器的直接消费者为红包/收款黑白名单、两者模板名单和收款聊天绑定。HostDirectory共享目录消费者包括PaymentDirectory、HostTransferAccounts和WeChatMentionApi，涉及账号、群成员、成员显示名及通知头像；这些方法未改。复跑真实目录adapter、目录租约和完整安装/检测回归，项目守卫覆盖艾特/防撤回纯Java框架，SDK检查覆盖所有生产消费者。相关宿主/平台替身边界分别写入日志，不宣称所有消费者的实机组合已验收。

## 本地回归结果

最终17组命令均退出0，命令、时间、日志散列见[results.json](results.json)。初始17组完整批次通过后，最终将仅供本地宿主替身的协议夹具移出Android测试源码集，并补齐账号校验等待期间的进度状态；受影响的控制器/协议/Compose三组已复跑通过，其余14组相关输入未变沿用，差异与复跑选择见[delta-review.json](delta-review.json)。最终输入清单绑定355个非文档文件，[source-stability.json](source-stability.json)确认增量检查前后未变化；散列只标识输入身份，不表示逐文件执行或全项目验收。

| 命令 | 实际验证范围 |
| --- | --- |
| `python3 scripts/check_contact_directory.py` | 真实磁盘存储/控制器；新实例重读、账号隔离、哈希路径、校验损坏/截断/尾随、取消/超限/重复拒绝、3账号淘汰、20,000条、完整刷新原子替换、首批显示、身份失败/切换、页失败/超时/迟到、20次进退、队列拒绝、缓存写返回false及抛错、预热期间退出 |
| `python3 scripts/check_contact_transport.py` | 真实UI收发、HostContactPage和HostDirectory；立即下一页重入、300条/3页、字节及名称预算、空结果/失败、null Cursor、查询中切账号/换库、队列拒绝、版本和数组校验、Cursor关闭、重复close |
| `python3 scripts/check_payment_contact_sql.py` | 提取真实SQL并用SQLite执行，好友/群/企业联系人、备注/头像/排除项、2004条/16页；在游标前插入不重复也不遗漏原后续记录 |
| `python3 scripts/check_payment_host_directory.py` | 真实目录反射签名、成员参数顺序/回退、Cursor关闭、主线程/关闭拒绝 |
| `python3 scripts/check_payment_page_sdk.py` | 真实SettingsModel、全部app Kotlin页面/路由和runtime Kotlin的SDK/Compose编译；修正检查classpath优先使用Activity 1.10.1，未改生产依赖以绕过检查 |
| `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 全部core/runtime Java/Kotlin SDK36/API102联合编译及RuntimeHookChecks |
| `python3 scripts/check_payment_message_payload.py` | 同批消息字段修复及unsigned/零值，真实smali语义 |
| `python3 scripts/check_payment_installation_budget.py` | 同批真实收款消息至宿主队列、完整安装、共享Hook/预算/生命周期、关联共存 |
| `python3 scripts/check_transfer_behavior.py` | 真实收款规则/过滤/设置及延迟/关闭，平台API为显式替身 |
| `python3 scripts/check_transfer_api.py` | 真实API/网络参数、请求至多一次、查询超时/容量/关闭 |
| `python3 scripts/check_payment_message_runtime.py` | 红包直接消费者消息入口与生命周期 |
| `python3 scripts/check_payment_detection_joint.py` | 红包主消息/数据库提交、回滚、去重、旧代隔离 |
| `python3 scripts/check_project.py` | 功能资源守卫、纯Java框架/设置/备份策略、XML、会话与视图检查、Java语法 |
| `python3 scripts/check_payment_backup_archive.py` | 真实附件/配置备份往返及损坏/超限拒绝，联系人运行缓存不进入导出路径 |
| `python3 scripts/check_payment_directory_runtime.py` | 目录租约、账户与数据库身份变化、单代失效及迟到隔离 |
| `python3 scripts/check_payment_ui_business.py` | 真实红包页面相关业务规则语义及资源边界 |
| `python3 scripts/check_payment_config_installer_joint.py` | 真实配置/注册/安装器联合回归与默认值/配置恢复 |

Android Bundle/ResultReceiver/Cursor、宿主数据库/反射类、计时及调度使用显式测试替身；磁盘测试使用JVM真实文件系统和SHA-256/原子移动。SDK生产编译使用SDK/API102类型，不能替代Android运行与R8。编译仍有原有EmojiChoiceActivity参数命名提示及已有弃用提示，未禁用检查。

## 剩余验收与交付

本地未运行Gradle、未构建APK、未安装或重启微信，提交后不轮询CI。Android Lint/Debug/R8、真实Binder/Parcel、微信启动数据库可用性、账号切换、模板草稿取消保存、旧名单保留后的手动刷新、新版重启首屏时延、头像/滚动及至少60分钟同条件内存/流畅度均待验收。首次安装/清数据/新账号没有可用快照，必须先完成首次同步；未测量不得承诺点击或重启后固定毫秒/秒数。

同批自动收款修复实机转账0/1、服务端接受/实际到账及退回仍待验收；宿主替身队列收到请求不作为资金到账证据。独立网络 `(1,104)` 与“加载或功能异常”问题保持原核查状态，不计入本次修复完成范围。

本轮全部修改统一提交至dev并推送origin/dev；实际提交ID可由包含本文的Git提交和远端同哈希记录核对。用户授权为完成后全部提交推送，本批不拆分提前交付，提交后不追踪CI。