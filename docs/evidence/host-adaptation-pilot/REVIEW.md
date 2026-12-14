# GAME_EMOJI_SEND 适配试点与静态守卫

基准：`dev2`，起始 HEAD `8c2efaa8`。在共享工作树实施，不重置、清理、暂存、提交或推送；其他协作者的身份、能力、注册器和全局门禁迁移保持其所有权。

## 本批完成范围

- 正式 `runtime/host/versions/v8078/GameEmojiAdapter` 承载完整 sender descriptor、DEX query、十二个继承字段及其类型、游戏识别与写入语义。
- 稳定 `GameEmojiHost` 先通过当前代 `FeatureContext.requireHostCapability(GAME_EMOJI_SEND)`，再按该代 `hostProfile` 选择适配器；不重新读取 PackageInfo、不建立全局 loader 映射。
- `SharedGameEmojiTargets` 保持两 owner 白名单，仅将精确方法身份判据委派给正式 metadata。未改共享执行顺序、物理分区、订阅计费、Hook 所有权或任何资源预算。
- 表情艾特仅将 sender 定位改为稳定接口，继续使用原 `HostReflection`、应用 loader 和有预算元数据缓存；scene、serializer、业务回调与下游字段未迁移。
- sender 两个直接定位入口共用精确声明验证（public、非 static、非 abstract、声明类/名称/完整参数/返回值）。DEX 备用定位的 query、能力租约和既有形状接受规则保持；备用候选不会因此自动取得精确共享目标资格。
- 无配置、备份、UI、默认值或版本号变化。

## 无 baseline 的静态守卫

`scripts/check_host_version_leaks.py` 扫描 core/runtime/app/script-engine 的生产 Java/Kotlin，允许两个正式 `host/versions/` 目录，测试与文档不参与生产扫描。拒绝宿主版本比较、业务 features 的当前宿主版本数字/名称、直接 `Payment*(3180)` 和可识别的旧 numeric registry 环境调用。评论与普通字符串不会当执行代码；格式 1/2/3、本地 revision 和 Android SDK 判断有负例保护。

守卫为有界源码规则，不代替类型检查，不宣称能识别所有自定义别名、反射、表达式构造或任意语义等价写法。没有历史 baseline、文件级豁免、行级 suppression。自测覆盖比较两侧、Java/Kotlin 字符串判断、集合判断、新生产文件拒绝和正式目录准入。

## 定向验证

- `python3 scripts/check_host_version_leaks.py --self-test-only`：退出 0。
- `python3 scripts/check_game_emoji_adapter.py`：退出 0，73 断言。真实 core Registry/FeatureContext、真实正式适配器、真实 MethodDescriptor/HostReflection 与共享目标判据；Android、DEX 边界、宿主方法体和用于错误声明的 child-first loader 为明确 JVM 替身。
- 覆盖 UNKNOWN profile、缺 GAME 能力不安装；九种结果及全部十二字段；名称/正文/MD5 检测；普通表情；game/mention 入口同一 sender；两 owner 及未知 owner/构造器/错误重载拒绝；static/private/abstract 声明在直接和 HostReflection 入口均拒绝；关闭后拒绝旧 context。
- 小回归首次因 fixture 只给 GAME 能力而漏掉真实定义的 LEGACY_CONTRACTS/DEX，被注册器正确拒绝；补齐 fixture 并增加缺能力拒绝案例后通过。未放宽生产需求。
- `git diff --check`：退出 0。
- 全树守卫在批量迁移期间曾退出 1，列出 20 条支付构造与媒体门禁；主代理随后将这些文件交由本协作者继续迁移，最终结果见下节。

## 后续支付与媒体门禁迁移

主代理追加授权后逐文件读取原 20 条违规及 owner 上下文。支付调用者均有本代 FeatureContext（直接 feature/context 或 host.context），现从 `requireHostCapability(LEGACY_CONTRACTS)` 返回的已准入 profile 取得 `versionCode()`，交给原支付适配器；不再注入固定 3180、不扩大能力集合、不改变支付 API 或发送业务。

覆盖 conversationanalysis/AnalysisHostApi、customnotification/CustomNotificationMessageObserver 与 CustomNotificationReply、forward/ForwardHost/ForwardMediaPaths/ForwardSenders/ForwardVoices、grouprename/GroupRenameSender、media/AutoCacheRuntime、message/MessageContentBridge、realtail/GroupRealNameTailServices、swipe/SwipeQuoteSender 与 SwipeVoice。原资源 owner、账户检查、线程、额度和关闭语义保持。

媒体 `MediaBindings.requireHost` 改为接收 FeatureContext 并要求 LEGACY_CONTRACTS，移除独立的包名/版本名再识别。五个原调用者 AutoCacheRuntime、AutoViewOriginalRuntime、AutoOriginalImageRuntime、AutoMergeRuntime、HalfScreenAlbumRuntime 传入当前 context；额外四文件范围已先报备并获主代理明确同意。

补扫发现 ChatToolbarRuntime 与 FriendDirectReplySender 通过 `HOST_VERSION` 常量给支付 sender 传固定值。经主代理追加确认后同样改用当前能力 profile，并确认全部引用消除后删除两个常量。守卫新增本文件简单赋值的多级别名传播检测，覆盖 Java/Kotlin 及改名传递；另有能力 profile 和无关同值数值的合法例。仍不宣称跨文件/任意表达式语义分析。

最终本协作者验证：

- `python3 scripts/check_host_version_leaks.py`：退出 0，自测与完整生产树均通过，无 baseline。
- `python3 scripts/check_game_emoji_adapter.py`：退出 0，73 断言通过（本次任务 `bash-fa1cfd21c3f24834` 已收集）。
- `git diff --check`：无输出、无格式失败。
- 全树 host 范围 `HOST_VERSION` 搜索已无引用；MediaBindings 五个调用者均传 context。

生产修改完成后已向主代理报告冻结，SDK/组合验证由主代理统一执行；上述小回归不包含新支付调用者与媒体安装器的完整编译验收，不能代替该检查。

## 追加设置入口关闭迟到修正

独立 review 指出：SettingsEntry 在 unhook 失败保留期间，构造器回调仍附加旧 handler；旧 proxy 的 handler 关闭后也仍可能构造旧 location。主代理追加授权仅修改此生产文件，其余 Runtime 文件保持主代理所有权。

- 构造器原生链仍执行一次，返回值不变；proceed 返回后仅未关闭 owner 可以设置 handler。
- handler 先检查 owner.closed。具体方法交还 ProxyBuilder.callSuper，保留原参数、返回值与异常；抽象方法没有可恢复的 native 实现，只按返回类型返回 false、正确装箱的零值或 null，不沿用 Nice 标题/键/位置/点击逻辑。
- 工厂在构造返回后复查关闭状态，构造期间关闭则返回原索引，不再设置 handler 或追加条目。
- 活跃代的原方法分派未改；预算、Hook 四目标、owner、失败保留与重试策略不改。

`scripts/check_settings_entry_late.py` 编译真实 SettingsEntry、ResourceScope 和 DeferredCleanup；Android、dex 代理生成、宿主类及 API102 拦截执行器使用明确 JVM 替身。定向检查将四个 unhook 主动设为失败，确认 scope 保留并报告、旧回调仍实际可触发；将旧 location 置空验证抽象 N7 不再访问它；覆盖具体 super 与异常、全部 primitive 抽象返回、迟到 constructor/factory/import、构造期间关闭和失败重试释放。最终 `python3 scripts/check_settings_entry_late.py` 退出 0，共 44 项断言；另覆盖新 owner 激活后旧 handler 仍不恢复、再次关闭旧 owner 不影响新桥。初次 41 项检查也通过，追加三项后重跑通过；没有生产修正间失败。`git diff --check` 无输出。该测试不确认真实 dexmaker/ART 方法声明传递或原生渲染行为，SDK检查由主代理统一执行。

## 完整游戏套件接管与 fallback 复核

主代理完成 fresh SDK 后交由本协作者复用 `/tmp/nice-host-adaptation-sdk-final` 运行完整十套检查；本协作者不重新编译 SDK。脚本 `sdk_validation.load_sdk` 在执行前核验全生产集合与内容，首轮确认 1084 个当前生产文件一致，复用编译而非 fresh build。

首轮命令 `NICE_GAME_SDK_CLASSES=/tmp/nice-host-adaptation-sdk-final python3 scripts/check_game_emoji.py` 退出 1（任务 `bash-5a9ec6d8cc374152`）：已通过 DEX 哈希、十二字段、九结果、选择生命周期与 game/mention 双序选择行为，随后停在 `GameEmojiChecks.loadPicker` 的“只许 LABELS/ALIASES”旧断言，尚未完成十套。当前生产 `FeatureUi.deliverRoster` 已发送 AVATARS，`WeChatMentionApi.emojiRoster` 调用 `specifiedMemberAvatars`，原 `text_mention_fixtures` 已提供对应头像投影，故按主代理确认仅同步旧 fixture：严格 keySet 改为 LABELS/ALIASES/AVATARS，同时要求头像 validAvatars、数量及逐行原 roster 顺序一致；未去掉未知字段拒绝或削弱发送语义，未改生产。

第二轮（任务 `bash-59f03c30f1dc4831`）仍退出 1：前三套 GameEmojiChecks、GameEmojiSharingChecks、GameEmojiCombinationChecks 均通过，含 80 次共享重开、115 物理目标的十消费者图与双序启停；第 4 套 BalanceCoexistenceChecks 在关闭循环检查发现 swipe_quote=FAILED，错误列表为空。核查发现旧 fixture.awaitTasks 只等 RuntimeServices 通用任务池，遗漏 SwipeFiles 的独立 CLEANUP/TaskOwner；固定三次 apply 与 2ms 间隔不保证 DeferredCleanup 已真实退出。仅同步 fixture 的等待对象，按原 3 秒上限同时等待两任务池真实 TaskOwner.size()==0，再由下一次 apply 重试完成清理；未改变生产、未接受 FAILED、未删零残留断言或扩生产预算。

fallback 声明核查：`GameEmojiAdapter.QUERY` 明确要求 Modifier.PUBLIC；`MethodDescriptor.matches` 的修饰符包含校验要求 PUBLIC，且明确拒绝 abstract；`resolve` 另拒 static。因此 fallback 的 public/非 abstract/非 static 校验完整，无需生产修改。原 fallback 可接受同形异名方法的语义仍保持，精确共享目标判据不因此扩权。

最终第三轮同命令退出 0（任务 `bash-46bc88c242e8468b`，输出已收集），完整十套均执行通过：GameEmojiChecks、GameEmojiSharingChecks、GameEmojiCombinationChecks、BalanceCoexistenceChecks、ForwardCombinationChecks、ModificationBudgetChecks、ChatBindingChecks、ForwardSharedChecks、SnsFakeSharedChecks、SpecifiedMentionInstallationChecks。再次核验 1084 生产输入与保留 SDK 一致，没有重新 SDK 编译或生产修改。

覆盖 game/mention 精确共享与异步选择双序启停、单次发送、80 次共享重开；十消费者图 115 物理目标/80 次全图重开、game 通用句柄 5/8 与 owned 3/4；关联余额/转发/聊天绑定/菜单/SNS/指定艾特的启停、失败回滚、清理失败持续计费与显式重试全部通过。末尾现场预算回执为 features=66、modify=541、handles=1367、owned=511、leases=69、cache=931538056/931570824；此为完整工作树现场声明，不是本批预算增量或 RAM 实测。

此处全部 JVM 回归仍不证明真实 WeChat ClassLoader 身份、ART、Android/R8、界面像素或长期性能。未执行 Gradle、APK 构建或实机操作。
