# 改名监控移植与资源审查

## 现场与范围
- Nice 开发起点：`dev` / `8b2ce2c2a66037dfe2867063f738a371955c65ab`；保留历史未提交实现、测试及静态证据。
- 来源：pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`，只读。功能名「改名监控」，归入群聊功能。
- 最新用户授权：完成未完成工作后备份、拉取远端、保留双方修改适配，再统一提交推送；实机验收由用户完成。不运行 Gradle、不构建 APK、不操作手机/微信、不追踪 CI。
- 备份：`/storage/emulated/0/1-Nice备份/group-rename-monitor-final-20261203/`。最终远端及 Git 回执另记，不能以本文件中的起点代替最终 HEAD。

## 生效链与业务
15 个 SettingKey → FeatureDefinitions 统一 Schema/目录 → SettingsModel.update/updateAll → ConfigStore/配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures 的 GroupRenameMonitorFeature → GroupRenameMonitorServices。

仅微信 `com.tencent.mm` 主进程 / 3180，使用宿主 Application ClassLoader。需要账户存储就绪及 DIRECTORY 能力准入；主/兼容数据库均为已支持的3180包装器：`b83.l.a`（WCDB database）、`kh5.z.a`（WCDB compat）、`kh5.b0.b` → `kh5.f.a/b`（主/备用）。Hook中只按弱身份判断，不在同步观察器查询账户或扫描数据库。非本代连接的 chatroom 写入合并为一次后台账户核验，失配失效并请求重装。

六个成功观察目标是三种数据库声明类（两类WCDB及Android SQLite）的：
- `insertWithOnConflict(String,String,ContentValues,int):long`，结果 >= 0。
- `updateWithOnConflict(String,ContentValues,String,String[],int):int`，结果 > 0。

只有 chatroom 表且包含 memberlist/roomdata 才捕获；按来源优先 values.chatroomname，其次 where包含chatroomname时取首个whereArg。保持来源范围，不新增delete触发。捕获前预占容量，仅复制有界不可变标量/Blob，hex和protobuf在串行lane解码。先排入预加载，再安装全部观察器，最后启动lane，避免读取基线与Hook安装间隙；事件排在预加载之后。成员/昵称比较、预热、批量抑制、去重、两个独立开关和模板优先级保持来源语义。

系统消息调用 `xw3.n.e.get()` → `xw3.l.a(String,String,String):void`；不修改宿主时钟，不把void当插入成功回执。URI专用修改目标为 `URISpanHandlerSet$LuckyMoneyUriSpanHandler.d(View,pb5.n3,com.tencent.mm.pluginsdk.ui.span.z):boolean`，只消费Nice自己的URI，其他URI执行宿主一次。网页发送为 `com.tencent.mm.pluginsdk.model.app.k0.D(WXMediaMessage,String,String,String,int,String):int`；使用来源AppId/WeChat参数，仅将会话前缀适配为Nice；文本/@复用PaymentTextSender并增加操作代际检查，失败按来源回退普通文本。

静态依据：[URI查询](uri-dexsql.txt)、[URI声明](uri-signatures.txt)、[数据库声明与委派](database-native-signatures.txt)、[包装器上下文与Smali](database-wrapper-evidence.txt)。DexSQL新会话query/decode曾发生输出schema错误；随后单DEX JADX和系统baksmali成功补足。全APK JADX 768MiB曾OOM，不视为目标缺失或原生路径通过。

## 主题、配置和恢复
主页面、群选择、群独立编辑、模板编辑及批量套用使用Nice现有Material3主题/条目尺寸，选择复用PaymentChoiceRow；返回、分类、搜索和已开启目录统一路由。旧Nice备份缺少新键默认关闭，本地及备份编解码保留所有15项配置；损坏/超限拒绝，群目录失败保留旧ID。pl私有偏好导入不在本次能力声明内。

## 预算与真实持有
预算是管理器准入权重，不是Java/ART浅大小或微信RAM实测。原功能和全局其他分区不缩减。

| 类别 | 本功能增量/边界 | 依据 |
| --- | --- | --- |
| cacheBytes / cacheEntries | 40 MiB / 1 | 活动owner整代权重，旧代退出前不归还 |
| 修改目标 / after订阅 | 0 / 6 | URI订阅由 `group_notice_link_sharing` 分区承载；数据库最多六个观察订阅；原数据库物理9目标上限不扩大 |
| generic handles / owned | 9 / 2 | 6after+owner+目录租约；session上限16另容纳cache门闩；共享URI物理许可与订阅由共享分区分别计费 |
| capabilityLeases | 1 | DIRECTORY租约；实际已进入工作退出后释放 |
| unified taskSlots | 0 | 不占统一业务池；采用明确专用适配器SharedTasks(1,{本ID:1}) |
| 专用lane | 1 worker；队列256项/4MiB | 同步捕获、排队和运行字节不提前归还；无空闲轮询，工作线程允许15秒空闲超时 |
| 延迟回调 | 256项/4MiB | KeyedCallbacks和独立ResourceBudget，同一代关闭清除，已进入回调实际退出前仍计费 |

40 MiB推导：快照8 + 已预占工作4 + 延迟载荷4 + 去重5 + 常驻配置/解析索引4 + 单房快照/解码临时3 + 可选配置Provider解码/实名尾字恢复8 + 缩略图/输出1 + owner/回调节点及余量3（MiB）。去重最大256条，按512字符群ID、512字符成员ID和两段4096字符昵称及节点余量，每条不足20KiB；Provider总配置仍限1MiB，显式保留编码数组、解码字符串、Schema验证临时及尾字恢复峰值。文本/系统消息/@替换在追加前检查展开上限，避免先构造巨大展开结果再拒绝。

早期草稿32MiB遗漏Provider完整配置解码与部分在途临时峰值，最终补足为40MiB；不是为消除测试失败随意扩容。本功能在未整合远端的基线声明前增加41943040 B；远端另有进退群监控38 MiB。整合后的缓存声明总额659587072 B，上限659619840 B，仍保留32768 B余量。新功能独立权重无法靠共享掉业务快照、事件或延迟闭包消除；没有减少来源模式/模板/变量能力。远端整合后的实际总额以最终验证日志为准。

关闭顺序：使FeatureContext旧代无效，注销本功能Hook订阅，清除未执行工作/延迟，保留同步捕获与运行中原生请求的字节和worker占用，DeferredCleanup完成后才释放cache权重及能力租约；反复关闭可重试。静态SharedTasks的空owner错误回调只保留FeatureContext弱引用，不长持旧代。已进入网络读受1200ms连接/读取超时及256KiB总量约束；关闭不并发断开宿主调用。网络/宿主自身对象及GC时点不由准入权重证明。

## 独立与共享
- SharedDatabaseWrites的直接消费者：auto_redpacket、anti_recall、sns_anti_recall、member_title、pinned_groups、input_hint、本功能。仅新增已审查的insert/update成功只读订阅，拒绝delete，保留原消费者相对顺序；修改链短路不重复执行宿主，失败不通知成功观察器。
- 当前源码扫描未发现其他功能占用LuckyMoney URI目标。系统消息/文本发送沿现有宿主公共链，资料查询/实名尾字读取只读，不开启或改写其他功能的开关及状态。真实宿主交互仍需实机共存验收。
- 公共FeatureContext的延迟租约API新增纯Java回归：实际退出后close一次、退出前阻止重开、未接收租约回滚；既有能力租约路径不改。

## 本地检查及边界
命令、失败记录及最终返回码见[验证与整合记录](VALIDATION.md)。
最终命令、返回码、输入一致性及整合前/后日志记录于验证文件；中间通过不代替最终源码通过。
- check_project：core全部源码和测试、架构守卫、旧配置迁移、真实注册表及既有关联回归；新GroupRenameMonitorChecks已接入。
- check_group_rename：生产Directory、Resources、Text、MonitorServices和真实core/FeatureRegistry；显式Android队列/宿主目录声明/发送/资料变量替身。覆盖4种开关、成功结果门、顺序派发、账户恢复、初始化失败回滚、20轮实际安装器重开、运行中关闭/捕获预占/字节和项数拒绝/20轮timer重开。不是ART或真实发送验证。
- check_member_title_database：真实共享写适配器9目标，既有720和新增480组双向启停，全部直接数据库消费者、宿主一次、失败隔离、迟到、卸载失败保留及重试。
- check_choice_ui和check_payment_page_sdk：生产选择模型/Activity边界回归、全部core/runtime/app真实SDK/API102/Compose定向编译；没有Gradle/APK/R8。
- check_custom_notification_resources的budget/sharing：实际全局声明和未修改的发送/消息/头像共享适配器关联消费者，不以Fixture表示全宿主兼容。

## 未通过实机验收的边界
Android/R8、ART Hook、实际本地消息/资料链接/群提及/网页卡片/发送回执、备份导入后的设备端行为、窄屏大字真实UI及至少60分钟同条件内存/GC/CPU/帧耗时均待用户验收。没有这些证据，不宣称实机可用、零卡顿或整体资源改造100%完成。

## 远端整合补充
已通过独立备份→stash（含新增文件）→快进→恢复合并整合远端 `47799a7f3f414c76c0997a355c236454c4f5ff34` 的进退群监控。原始本地46文件备份逐文件字节比对通过，路径为上述备份目录的 `pre-remote/`，stash继续保留，不以覆盖一侧解决冲突。目录现49项，版本保持1.0.136（145）。

实际源码确认两个功能均修改3180 LuckyMoneyUriSpanHandler.d(View,pb5.n3,z):boolean。新增 `SharedGroupNoticeTargets` 精确合同，只有两ID、同一签名/实例/boolean/非abstract，固定进退群外层→改名内层；两套Nice URI前缀互斥，非本功能URI透传，宿主至多一次，异常保留。使用现有SharedChatBindings，不扩大通用白名单。`modify` 与 `exclusiveModification` 都路由同一适配器，其他观察/作用域入口仍由物理目标互斥保护。

两个功能的独占目标额度从改名1/进退群2转换为0/1，另加共享物理分区1；通用句柄、设置、业务Hook及发送能力不削减。缓存上限保留远端38MiB并叠加改名40MiB：总声明659587072 B，上限659619840 B，余32768 B（最终以注册检查日志复核，非RAM）。

SharedDatabaseWrites保留远端group_leave_monitor修改资格及顺序6，改名成功观察顺序7；原有消费者相对顺序不变。数据库组合专项同时包含两监控，关闭任何一方保留另一方。新 `check_group_notice_links.py` 执行两套真实URI安装与回调、生产共享适配器和原文抽出的物理分区管理器（不是完整RuntimeServices原生后端）；80轮双向启停、实际导航extras、异常透传、容量拒绝、失败安装回滚与卸载债/迟到/重试通过，Android/宿主ABI为明确替身，真实像素/ART/Activity仍待实机。
