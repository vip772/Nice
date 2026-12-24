# 宿主档案与能力兼容矩阵

**精确基线的主进程准入为微信 8.0.78（3180）68/69，8.0.80（3220）69/69，未知档案 0/69。** 这里按注册器允许尝试安装的功能 ID 计数。实际开启、成功安装和实机验收分别统计。3220 从双入口阶段的 32 项，经首批 47 项增至 66 项；保留仅适用于3220的「引用问小薇」，语音面板两版保留，「安全信息」现按两版各自的入库、策略、菜单和媒体合同准入；源码和本地验证不代表实机收发已通过。

微信设置中的「Nice」是常规入口，不占功能 ID；首页「＋」菜单中的「Nice」是独立的 `quick_settings`，计入上述功能项。两版都声明这两个入口所需的能力。入口可准入不代表每个设置页对应的业务都能运行。

本表对应 `dev@7ac15b8f` 之后的[双版本家族准入](evidence/host-family-20261224/REVIEW.md)。第 1–4 节是当前状态，第 4.1 节为唯一逐 ID 表；第 5–6 节只保留历史证据。见[源码盘点](HOST_ADAPTATION_INVENTORY.md)、[双入口阶段](evidence/wechat-8080-20261214/REVIEW.md)、[前阶段证据](evidence/wechat-8080-next/REVIEW.md)和[引用问小薇证据](evidence/quote-xiaowei-20261216/REVIEW.md)。

## 1. 状态和证据等级

| 标记 | 证据范围 | 不能据此推断 |
| --- | --- | --- |
| S | 生产源码中的需求、能力声明、绑定或适配分支 | 不等于重新采集 DEX 或运行了安装器 |
| C | 对指定档案、加载器来源或具体签名、字段的定向检查 | 档案通过不等于所有业务合同通过 |
| J | 本地 JVM 回归；看对应回执中实际使用的生产组件与替身 | 不等于微信 ART、真实 Binder、网络、媒体、数据库或像素 |
| K | SDK/API 102/Compose 定向编译，范围由回执的输入和复用依赖决定 | 不等于 Android/R8/APK；局部重编不等于全量重编 |
| A | 对应轮次的 Android 编译、R8、打包及产物证据 | 不等于实机业务验收 |
| D | 指定设备、版本、配置和场景的 ART、业务或显示交互验收 | 不覆盖其他配置、组合和长期性能 |
| P | 同设备、宿主、刷新率、操作条件下至少 60 分钟的量化性能证据 | 不自动覆盖其他版本或设备 |

第 2–4 节的结论以 **S** 为限。[本轮专项索引](evidence/wechat-8080-next/REVIEW.md)分列正式清单、候选试验、JVM 与编译结果。较早的[聊天显示](evidence/wechat-8080-20261214/CHAT_DISPLAY.md)、[消息详情](evidence/wechat-8080-20261214/MESSAGE_DETAILS.md)、[输入与编辑](evidence/wechat-8080-20261214/CHAT_RECORDS.md)、[朋友圈防撤回](evidence/wechat-8080-20261214/SNS_RECALL.md)及[悬浮三项](evidence/wechat8080-independent/FLOATING.md)只适用于各自的源码快照和场景。旧轮次通过不转记为当前 A/D/P。

## 2. 档案识别范围

`HostEnvironment.capture` 在工作线程核实 `com.tencent.mm`、单一原 APK、实际装载来源和有界的 ZIP/DEX 目录。`HostFamilies.select` 按完整基础版本名选 8.0.78 或 8.0.80 适配器，支持分隔的构建后缀；不使用小版本常量或相邻版本猜测。系统 `versionCode` 必须为正，不能与另一已知家族代码矛盾。已知原包也不能被标成另一家族。`HostIdentity.version()` 报告实际系统值，`HostProfile.versionCode()` 只供 ABI 分派。

| 档案 | 证据范围 | 主进程已核实能力数 | 基线功能准入 / 阻止 |
| --- | --- | ---: | ---: |
| V8078_3180 | 无覆盖的 8.0.78 / 3180；APK 280614450 B；ZIP 15937 项；17 个 DEX | 71 | 68 / 1 |
| V8080_3220 | 无覆盖的 8.0.80 / 3220；APK 286320088 B；ZIP 15664 项；18 个 DEX | 71 | 69 / 0 |
| 同家族变体或有效补丁 | 仅选择对应适配器，不发布整套已核实能力；按需逐项解析 | 不套用基线数字 | 视安装结果而定 |
| UNKNOWN | 其他或矛盾版本、错误包名、多 split、损坏目录、未核实来源或已失效身份 | 0 | 0 / 69 |

**两版 Tinker**：额外接纳单层 `DelegateLastClassLoader`，父级 `PathClassLoader` 只加载原 APK。补丁须为微信私有目录下唯一的 `tinker/patch-xxxxxxxx/dex/tinker_classN.apk`（八位小写十六进制），并检查非空主 DEX、重复项及容量。不会仅凭文件名放行。见[既往 3220 来源证据](evidence/tinker-entry-20261222/REVIEW.md)。

**索引和换代**：`HostBuildEvidence` 继续逐项比对两份精确清单。只有无覆盖且精确匹配的主进程使用相应快速候选，其余已识别版本走实际来源查询。主进程在原有恢复或配置事件发现身份失效时，先关闭旧入口和功能，待作用域和共享服务清理完毕，再对同家族执行捕获和重新安装。不能在同一进程跨已识别家族切换。

ZIP 元数据用于区分构建，不是签名、证书或抗篡改证明。`requireCurrent` 复验包、进程、版本、更新时间、文件路径/大小/mtime 及加载器与元素身份；缓存复用不重读 ZIP。同大小和 mtime 的原地替换、同一 DexFile 内重定义、任意补丁组合及真实 ART 隐藏接口行为不在此证明范围。`RuntimeServices.hostEnvironment()` 在身份缺失或失效时返回 UNKNOWN 环境。

本表只算主进程 `com.tencent.mm`。`HostChildRuntime` 仅登记私有进程允许的 `disable_hot_update`，以及 `DpiSettings` 指定子进程的 `dpi_adjust`，仍须单独核验宿主和进程。不能把主进程的全部能力或设置入口推及子进程。

## 3. 档案 × 能力 × 直接消费者

以中央 [HostCapabilityManifest](../runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java) 的 `environment(profile)` 为基线；生产使用 `forHost(identity)`，家族变体只向每个安装器提供本项声明范围内的候选，不授予 `LEGACY_CONTRACTS`。未尝试的候选为 `UNVERIFIED`，安装失败不会撤销其他项；`v8078` 同名入口仅转调。下面列出 [HostCapability](../core/src/main/java/com/nice/mm/core/host/HostCapability.java) 的全部枚举名，稳定字符串 ID 见该枚举的 `id()`。UNKNOWN 对每行都不提供能力。

| 能力 | 8078 | 8080 | 消费者或用途 |
| --- | --- | --- | --- |
| LEGACY_CONTRACTS | 有 | 无 | 仅保留在 3180，当前 69 项均未声明此依赖 |
| DIRECTORY | 有 | 有 | `HostLocators.directory` → `HostDirectory`；33 项声明需要目录，限主进程 |
| DEX | 有 | 有 | `DexLocator`、冷查询和备用定位；23 项声明需要，命中候选不等于业务适配 |
| HOME_BAR_RENDER | 有 | 有 | `floating_home_bar` 的图形资源域 |
| GAME_EMOJI_SEND | 有 | 有 | `game_emoji_result`、`mention_extension`，后者另需艾特专用能力 |
| AUTO_ORIGINAL_IMAGE | 有 | 有 | `auto_original_image`，不涵盖自动合并或查看原图 |
| HALF_SCREEN_ALBUM | 有 | 有 | `half_screen_album` |
| AUTO_MERGE | 有 | 有 | `auto_merge` |
| AUTO_VIEW_ORIGINAL | 有 | 有 | `auto_view_original` |
| ROUND_AVATAR | 有 | 有 | `round_avatar` |
| CUSTOM_FRIEND_AVATAR | 有 | 有 | `custom_friend_avatar` |
| HOME_EXTENSION | 有 | 有 | `home_extension` |
| HOME_SIDE_PANEL | 有 | 有 | `home_side_panel` |
| MESSAGE_MENU_GRID | 有 | 有 | `message_menu_grid` |
| QUICK_READ | 有 | 有 | `quick_read`，不控制通知已读按钮 |
| CUSTOM_NOTIFICATION | 有 | 有 | `custom_notification` 及设置请求 20 的通知范围和 24 |
| PINNED_GROUPS | 有 | 有 | `pinned_groups` 及设置请求 23 |
| CHAT_TOOLBAR | 有 | 有 | `chat_toolbar` |
| FRIEND_DIRECT | 有 | 有 | `friend_direct`，独立于群统计 |
| MEMBER_TITLE | 有 | 有 | `member_title`，独立于昵称宽度 |
| REAL_NAME_TAIL | 有 | 有 | `real_name_tail`，与资料页扩展分别持有请求 |
| CONVERSATION_ANALYSIS | 有 | 有 | `conversation_analysis` |
| MESSAGE_FORWARD | 有 | 有 | `message_forward` 四个来源共用一个 ID |
| SWIPE_QUOTE | 有 | 有 | `swipe_quote` |
| QUOTE_XIAOWEI | 无 | 有 | `quote_xiaowei`，仅 3220，引用文字或图片，Nice 展示回答、对比图片，按用户选择单次发送文字或结果图 |
| MENTION_EXTENSION | 有 | 有 | `mention_extension` |
| ANTI_RECALL | 有 | 有 | `anti_recall`，仅聊天消息 |
| SCRIPT_PLUGINS | 有 | 有 | `script_plugins` 及设置请求 22 |
| SNS_FAKE_LIKE | 有 | 有 | `sns_fake_like` |
| SNS_FAKE_COMMENT | 有 | 有 | `sns_fake_comment` |
| SNS_FAKE_FORWARD | 有 | 有 | `sns_fake_forward` |
| VOICE_PANEL | 有 | 有 | `voice_panel` |
| VOICE_PREVIEW | 有 | 有 | `voice_preview`、`voice_playback_takeover` |
| VOICE_PLAYBACK_TAKEOVER | 有 | 有 | `voice_playback_takeover` |
| MULTI_VOICE_FORWARD | 有 | 有 | `multi_voice_forward` |
| MULTI_VOICE_MERGE | 有 | 有 | `multi_voice_merge` |
| FAKE_VOICE_DURATION | 有 | 有 | `fake_voice_duration` |
| FAKE_SCAN_CAMERA | 有 | 有 | `fake_scan_camera` |
| DISABLE_HOT_UPDATE | 有 | 有 | `disable_hot_update` |
| QUICK_TERMINATE_MENU | 有 | 有 | `quick_terminate`、`quick_settings` 共用的加号菜单合同 |
| SETTINGS_ENTRY | 有 | 有 | 常规设置入口及 `quick_settings` 的设置会话 |
| REMOVE_RESTRICTIONS | 有 | 有 | `remove_restrictions` |
| GROUP_NICKNAME_WIDTH | 有 | 有 | `group_nickname_width` |
| CHAT_TIME_STYLE | 有 | 有 | `chat_time_style` |
| SNS_CARD | 有 | 有 | `sns_card` |
| SNS_ANTI_RECALL | 有 | 有 | `sns_anti_recall`，不授予聊天防撤回 |
| MESSAGE_BUBBLE | 有 | 有 | `message_bubble` |
| MESSAGE_TEXT_COLOR | 有 | 有 | `message_text_color` |
| ENTRY_VISIBILITY | 有 | 有 | `me_entry_visibility` |
| GROUP_MEMBER_HISTORY | 有 | 有 | `group_member_history` |
| PROFILE_EXTENSION | 有 | 有 | `profile_extension` |
| AUTO_CACHE | 有 | 有 | `auto_cache` |
| GROUP_LEAVE_MONITOR | 有 | 有 | `group_leave_monitor` |
| GROUP_RENAME_MONITOR | 有 | 有 | `group_rename_monitor` |
| NEW_GROUP_MUTE | 有 | 有 | `new_group_mute` |
| DPI_ADJUST | 有 | 有 | `dpi_adjust` |
| HOME_CAPSULE_LIST | 有 | 有 | `home_capsule_list` |
| HOME_TEXT_COLOR | 有 | 有 | `home_text_color` |
| FOUR_PAGE_IMMERSIVE | 有 | 有 | `four_page_immersive` |
| FLOATING_CHAT_HEADER | 有 | 有 | `floating_chat_header` |
| FLOATING_CHAT_FOOTER | 有 | 有 | `floating_chat_footer` |
| FLOATING_GROUP_STATISTICS | 有 | 有 | `floating_group_statistics`，不授予好友直达 |
| CUSTOM_BALANCE | 有 | 有 | `custom_balance` |
| RED_PACKET_DETAILS | 有 | 有 | `red_packet_details`，不授予自动红包 |
| MESSAGE_DETAILS | 有 | 有 | `message_details` |
| INPUT_HINT | 有 | 有 | `input_hint` |
| EDIT_MESSAGE | 有 | 有 | `edit_message` |
| SECURE_MESSAGE | 有 | 有 | `secure_message`；两版按各自精确合同安装，两个主开关独立，真实收发与菜单待验收 |
| VOICE_TO_TEXT | 有 | 有 | `voice_to_text` |
| PAYMENT_AUTO_REDPACKET | 有 | 有 | `auto_redpacket` |
| PAYMENT_AUTO_TRANSFER | 有 | 有 | `auto_transfer` 及设置请求 21 |
| MONET_COLORS | 有 | 有 | `monet_color`；不由首页文字颜色或沉浸授权 |

`HostCapability` 声明的是兼容条件，`HostCapabilities` / `CapabilityKey<T>` 管的是资源租约。清单发布不提前创建目录、DEX 或图形服务；`FeatureContext.requireHostCapability` 也不能代替按需租约、预算和释放。表中的需求次数按 ID 计，不代表实际持有量。

### 3.1 两个设置入口如何计数

- **微信设置 → Nice**：`HostRuntime.prepareSettingsEntry` 按 `SETTINGS_ENTRY` 准备会话，`installSettingsEntry` 再装原生条目。它由主进程独立管理，不计入 `FeatureDefinition`，不要求加号菜单、强停开关或预先取得 `DIRECTORY`。原生条目安装失败时回滚已取得的 Hook，保留已准备好的直接打开通道。
- **首页「＋」 → Nice**：`quick_settings` 默认开启，显式关闭值保留。它同时要求 `QUICK_TERMINATE_MENU` 和 `SETTINGS_ENTRY`，由 `QuickSettingsFeature` 调用 `QuickTerminateMenu.installSettings`。只有设置会话就绪才添加该行，点击时调用 `SettingsEntry.openSettings()`；关闭只撤去自己的快捷项，不关闭常规入口。
- `quick_terminate` 只要求菜单能力，默认关闭。`SharedPlusMenuTargets` 在双版按精确目标接纳强停、快捷设置和插件。三方分别持有菜单行、配置和清理责任，普通菜单点击直通。

**设置请求与资源。** 根设置和刷新不要求旧合同。请求 20 的普通目录只需 `DIRECTORY`，21 另需 `PAYMENT_AUTO_TRANSFER`，23 另需 `PINNED_GROUPS`，20 的通知范围与 24 另需 `DEX + CUSTOM_NOTIFICATION`。22 独立要求 `SCRIPT_PLUGINS`。两版均按能力分派。会话所有者管理账户、成员和插件通道，普通目录和置顶分组各自占槽，另有四个原生 Hook。两版装齐均占 `settingsResources` 的 7/7，独立于 `quick_settings` 的业务预算。

### 3.2 共享目标不等于整项放行

- **游戏与艾特**。8078 保留 `GameEmojiAdapter` 的 `com.tencent.mm.feature.emoji.b0.sj(String, EmojiInfo, storage.e9, MsgIdTalker, p95.d, int):void`。8080 使用路由前入口 `i82.h.Y(String, EmojiInfo, storage.f9, MsgIdTalker, ga5.d, int):boolean`，延迟选择后按返回结果续接。`SharedGameEmojiTargets` 只接受游戏和艾特两类所有者的精确目标。
- **消息写入**。`message_insert_sharing` 在每个档案只占一个物理目标。艾特在外层修改，插件在原生调用成功后观察。短路或原生抛错均不通知插件。两者独立订阅并分别计费。
- **引用发送**。`quote_send_sharing` 仅接受引用问小薇与艾特扩展。3220 的 Q0 先捕获引用来源与完整指令，再把“小薇”与指令正文拼接后交给原引用和指定艾特逻辑。3180 的 V0 仅供艾特扩展使用。每个版本只占一个精确物理目标，独立关闭和清理。
- **聊天绑定**。详情可使用行、完整和增量绑定。聊天撤回、气泡与时间只共享行绑定。艾特、快捷引用复读只共享完整绑定。文字颜色使用完整和增量绑定。群成员历史记录走独立资料和聊天观察。
- **支付与沉浸**：两版均按专用能力放行。两项支付的离线安装与视频清理回归不代表实际交易；沉浸的独立安装和共享回调不代表全部相邻功能或实机绘制通过。

## 4. 全部功能需求映射与门禁

`FeatureDefinitions.all()` 将 `requirementsFor(id)` 绑定到每个定义；`RuntimeFeatures.register` 要求安装器键集合与定义完全一致，先注册 DPI 和首页悬浮底栏，再按其余定义顺序注册。下表按**定义顺序**排列。普通设置入口、旧备份键 `chat_voice_save.enabled` 和没有独立定义的子开关均不另计。

下表仅统计两份精确基线，变体只可尝试自己的候选合同。生产路径为 `HostRuntime.refresh` → `FeatureRegistry.apply(config, environment)`。在主进程、已识别档案和已声明需求的前提下，**必需集合是该档案发布集合的子集**才记 `ALLOW`，否则 `BLOCK`。旧 `apply(config, long)` 仅用于历史夹具，不参与计算。原来七项依赖旧合同的功能现各有专用能力，目录与 DEX 条件仍逐项保留。

`ALLOW` 不等于 `ENABLED`：还要看 `requiresInstallation(config)`、身份是否仍有效、安装器实际解析、账号就绪、资源与清理结果。工具栏的基础安装、朋友圈本地记录恢复也不能简单按可见开关推算。当前 69 项均为 required；框架允许的 optional 缺失降级 `PARTIAL` 不用于把本表的 `BLOCK` 改成部分准入。状态由 `featureStatuses().runtimeState()` 区分，不删除被拒绝项的配置或备份。

### 4.1 双版本主进程 69 项逐 ID 准入、适配与缺口

两版使用同一套需求，差异来自第 3 节清单。下表最后一列只解释 **8080** 的适配范围。设备上的实际表现仍待验收。

| 功能 ID | 必需能力（两版相同） | 8078 | 8080 | 8080 适配范围或未完成原因 |
| --- | --- | --- | --- | --- |
| home_capsule_list | HOME_CAPSULE_LIST | ALLOW | ALLOW | 已区分会话列表绑定、行资源、分组数据源和置顶字段；回收与分组边缘待实机。 |
| disable_hot_update | DEX, DISABLE_HOT_UPDATE | ALLOW | ALLOW | 两个处理器各自的下载与应用入口，按实际响应类型判定；不是整包或差分 APK 更新开关。 |
| multi_voice_forward | DIRECTORY, MULTI_VOICE_FORWARD | ALLOW | ALLOW | 按当前多选列表和菜单对象核验全语音选择，显式确认后逐条处理。 |
| multi_voice_merge | DIRECTORY, MULTI_VOICE_MERGE | ALLOW | ALLOW | 至少两条语音，保留选择顺序和独立保存、转发及关闭路径。 |
| voice_to_text | DIRECTORY, VOICE_TO_TEXT | ALLOW | ALLOW | 按档案选择消息绑定和转换入口，校验名单、账号及行回收。 |
| voice_preview | DIRECTORY, VOICE_PREVIEW | ALLOW | ALLOW | 长按按新版行标签取消息，校验账号、原文件与只读回退路径。 |
| voice_playback_takeover | DIRECTORY, VOICE_PREVIEW, VOICE_PLAYBACK_TAKEOVER | ALLOW | ALLOW | 仅在预览启用并安装成功后接管收发语音轻点。悬浮复用播放器，未接管时保留原生行为。 |
| fake_voice_duration | DEX, FAKE_VOICE_DURATION | ALLOW | ALLOW | 录音器独立锚点和时长 getter；不代表延长原生录音计时。 |
| fake_scan_camera | DEX, FAKE_SCAN_CAMERA | ALLOW | ALLOW | 已改为新版 QBar 精确处理方法校验；真实来源与场景效果待实机。 |
| dpi_adjust | DPI_ADJUST | ALLOW | ALLOW | 分档案选择密度、资源、小程序窗口、内核和图标目标；重启及子进程另验。 |
| half_screen_album | HALF_SCREEN_ALBUM | ALLOW | ALLOW | 聊天选择器、回传登记与半屏高度分档案处理。 |
| message_menu_grid | MESSAGE_MENU_GRID | ALLOW | ALLOW | 创建、布局与点击分档案解析，保留原菜单项身份。 |
| me_entry_visibility | ENTRY_VISIBILITY | ALLOW | ALLOW | 按开关解析「我」、语音入口和电脑登录状态；新版区分输入区方法与图标。 |
| custom_notification | DEX, DIRECTORY, CUSTOM_NOTIFICATION | ALLOW | ALLOW | 新消息、免打扰、名单、原生通知与头像共享按档案接入，补齐并发取消。 |
| input_hint | DIRECTORY, INPUT_HINT | ALLOW | ALLOW | 新版输入包装对象、提示恢复与发送统计；不依赖消息编辑开关。 |
| edit_message | DIRECTORY, EDIT_MESSAGE | ALLOW | ALLOW | 新版菜单、分表、正文条件更新、完整行解码和通知；真实数据写入效果待验。 |
| secure_message | SECURE_MESSAGE | ALLOW | ALLOW | 两个独立主开关、四类发送策略；两版精确入库、源构建、菜单及媒体合同分别核查。不是加密，实际收发待验。 |
| round_avatar | DEX, ROUND_AVATAR | ALLOW | ALLOW | 按档案解析半径与重绑，独立恢复通知图标。 |
| custom_friend_avatar | DEX, DIRECTORY, CUSTOM_FRIEND_AVATAR | ALLOW | ALLOW | 分离头像身份、菜单及通知回退，冷缓存保持原图。 |
| message_bubble | DEX, MESSAGE_BUBBLE | ALLOW | ALLOW | 已接入新版聊天行绑定、消息模型、气泡资源及复用恢复。 |
| home_text_color | HOME_TEXT_COLOR | ALLOW | ALLOW | 已区分会话绑定、列表项和页面工厂；首页各页文字及恢复待实机。 |
| message_text_color | DEX, MESSAGE_TEXT_COLOR | ALLOW | ALLOW | 已接入完整和增量绑定、消息读取及微信独立深色状态。 |
| floating_home_bar | DEX, HOME_BAR_RENDER | ALLOW | ALLOW | 首页导航、列表滚动与窗口资源按档案处理。 |
| chat_time_style | DEX, CHAT_TIME_STYLE | ALLOW | ALLOW | 新版行绑定、时间控件与消息时间字段；复用时恢复原样。 |
| monet_color | MONET_COLORS | ALLOW | ALLOW | 按档案映射资源；冷配置和热更新使用同一独立能力。 |
| floating_group_statistics | DIRECTORY, FLOATING_GROUP_STATISTICS | ALLOW | ALLOW | 已区分群统计查询、账号、存储和显示归属；不连带放行好友直达。 |
| friend_direct | DIRECTORY, FRIEND_DIRECT | ALLOW | ALLOW | 按账号和数据库绑定成员与聊天窗口，表情、相册及私聊回传仍需手动确认。 |
| floating_chat_header | DEX, FLOATING_CHAT_HEADER | ALLOW | ALLOW | 已按档案区分标题、公告、提示折叠和进入聊天的原生目标。 |
| floating_chat_footer | DEX, FLOATING_CHAT_FOOTER | ALLOW | ALLOW | 已按档案区分面板切换、键盘滚动、拖动和背景恢复目标。 |
| sns_anti_recall | SNS_ANTI_RECALL | ALLOW | ALLOW | 朋友圈动态与评论的回包、成功写入和列表刷新路径；真实服务器与显示待验。 |
| sns_card | SNS_CARD | ALLOW | ALLOW | Improve 列表、条目、作者、位置和行绑定已分档案；连续卡片显示待验。 |
| sns_fake_like | DIRECTORY, SNS_FAKE_LIKE | ALLOW | ALLOW | 使用当前账号的本地互动记录，隔离共享读取和条件写入。 |
| sns_fake_comment | DIRECTORY, SNS_FAKE_COMMENT | ALLOW | ALLOW | 按新版回复节点叠加评论，保留原生评论与点赞记录。 |
| sns_fake_forward | DIRECTORY, SNS_FAKE_FORWARD | ALLOW | ALLOW | 区分列表本地行号和动态 ID，核验本地插入、删除和防撤回排除。 |
| pinned_groups | DIRECTORY, PINNED_GROUPS | ALLOW | ALLOW | 分档案接入分组名单、会话筛选、触摸及数据库观察，冷启动未就绪时等待。 |
| home_side_panel | DEX, DIRECTORY, HOME_SIDE_PANEL | ALLOW | ALLOW | 适配首页可见性、标题交接、侧屏快捷动作与恢复。 |
| four_page_immersive | DEX, FOUR_PAGE_IMMERSIVE | ALLOW | ALLOW | 按档案处理四页、背景和系统栏；关联安装范围见本轮证据。 |
| home_extension | DIRECTORY, HOME_EXTENSION | ALLOW | ALLOW | 只覆盖原生 ListView Header，不把 RecyclerView 算作等价入口。 |
| voice_panel | DIRECTORY, VOICE_PANEL | ALLOW | ALLOW | 分档验证语音菜单、ChatFooter、语音来源及发送器；[边界](VOICE_PANEL.md)。 |
| quick_terminate | QUICK_TERMINATE_MENU | ALLOW | ALLOW | 加号菜单的独立强停行；不依赖设置入口或快捷设置开关。 |
| quick_settings | QUICK_TERMINATE_MENU, SETTINGS_ENTRY | ALLOW | ALLOW | 加号菜单的独立 Nice 行与设置会话；默认开启，关闭不影响常规入口。 |
| game_emoji_result | DEX, GAME_EMOJI_SEND | ALLOW | ALLOW | 改为路由前入口与延迟续接，已不再只依赖旧发送候选。 |
| chat_toolbar | DEX, DIRECTORY, CHAT_TOOLBAR | ALLOW | ALLOW | 按新版聊天进退信号、输入区及面板重入接管，关闭可见工具后保留基础提示避让。 |
| message_forward | DIRECTORY, MESSAGE_FORWARD | ALLOW | ALLOW | 聊天单条、多选、收藏、朋友圈四入口，按档案选择媒体、群发、编辑器及回执。 |
| swipe_quote | DEX, DIRECTORY, SWIPE_QUOTE | ALLOW | ALLOW | 新版行绑定、引用和复读分开校验，切号或行复用时拒绝旧动作。 |
| quote_xiaowei | DIRECTORY, QUOTE_XIAOWEI | BLOCK | ALLOW | 仅 3220。保留原图下载、后台处理和双追踪号匹配。清理单轮时保留 Q0 订阅。文字复用 3220 `q61.s0` 和 `s1.h`，不依赖收款功能。图片保留微信原生发送。[连续引用与发送待实测](evidence/quote-xiaowei-send-20261218/REVIEW.md)。 |
| mention_extension | DEX, DIRECTORY, GAME_EMOJI_SEND, MENTION_EXTENSION | ALLOW | ALLOW | 区分指定成员、文本、引用与表情，写入和游戏表情分别受控共享。 |
| anti_recall | ANTI_RECALL | ALLOW | ALLOW | 接收与本人撤回、分表、标记、提示及启动恢复独立接入。 |
| auto_redpacket | DIRECTORY, PAYMENT_AUTO_REDPACKET | ALLOW | ALLOW | 双版离线安装、共享观察及回滚通过；非实际业务验收。 |
| red_packet_details | DEX, RED_PACKET_DETAILS | ALLOW | ALLOW | 已区分详情请求目标、详情对象和界面资源；仅详情合同。 |
| auto_transfer | DIRECTORY, PAYMENT_AUTO_TRANSFER | ALLOW | ALLOW | 双版离线安装与独立开关通过，设置账户选择器按档案创建。 |
| custom_balance | CUSTOM_BALANCE, DEX | ALLOW | ALLOW | 已按新版钱包显示和数值控件选择目标；不代表任何真实资金变化。 |
| quick_read | DIRECTORY, QUICK_READ | ALLOW | ALLOW | 首页拖动、会话、消息分表与语音标记按档案处理，失败恢复。 |
| remove_restrictions | REMOVE_RESTRICTIONS | ALLOW | ALLOW | 输入、通话媒体与转发三组入口已按档案选择；各开关实际效果待验。 |
| new_group_mute | NEW_GROUP_MUTE | ALLOW | ALLOW | 已区分入群、成员同步和原生静音路径；真实新旧群区分待验。 |
| group_member_history | GROUP_MEMBER_HISTORY | ALLOW | ALLOW | 资料条目、聊天进入观察和历史记录导航已分档案。 |
| member_title | DIRECTORY, MEMBER_TITLE | ALLOW | ALLOW | 新版昵称绑定和刷新、群角色及数据库观察，和昵称宽度、尾字分别恢复。 |
| group_nickname_width | GROUP_NICKNAME_WIDTH | ALLOW | ALLOW | 新版群聊名称绑定和消息类型已分档案，控件宽度与恢复待验。 |
| group_rename_monitor | DIRECTORY, GROUP_RENAME_MONITOR | ALLOW | ALLOW | 已区分改名通知、资料链接、账号与回复发送路径。 |
| real_name_tail | DEX, DIRECTORY, REAL_NAME_TAIL | ALLOW | ALLOW | 消息、拍一拍、资料选项及昵称显示分档案处理，与资料页独立核对回包身份。 |
| group_leave_monitor | DIRECTORY, GROUP_LEAVE_MONITOR | ALLOW | ALLOW | 已区分群成员变化、消息载荷、通知链接及回复路径。 |
| conversation_analysis | DIRECTORY, CONVERSATION_ANALYSIS | ALLOW | ALLOW | 按新版菜单项和行对象识别群聊，读取会话分表并核对结果归属。 |
| script_plugins | SCRIPT_PLUGINS | ALLOW | ALLOW | 管理、加号与消息菜单、已写入消息观察按档案选择，保留原权限与执行范围。 |
| profile_extension | DEX, DIRECTORY, PROFILE_EXTENSION | ALLOW | ALLOW | 已区分资料头部、条目、入群时间及实名查询；账号与真实回包待验。 |
| message_details | DEX, MESSAGE_DETAILS | ALLOW | ALLOW | 三条聊天绑定、专用卡片正文、转发记录类型和内容桥已适配。 |
| auto_cache | AUTO_CACHE, DIRECTORY | ALLOW | ALLOW | 已区分新消息载荷、分表、图片/文件/视频下载和原生队列。 |
| auto_original_image | AUTO_ORIGINAL_IMAGE | ALLOW | ALLOW | 仅覆盖聊天发送时的相册与图片预览原图选项，不覆盖另两个媒体功能。 |
| auto_merge | AUTO_MERGE | ALLOW | ALLOW | 相册与预览页分别核对选中项、异步代次与可合并条件。 |
| auto_view_original | AUTO_VIEW_ORIGINAL | ALLOW | ALLOW | 识别当前图片或视频查看页，移除监听失败保留清理责任。 |

**安全信息发送更新**：两版均只选文字、图片、视频、表情包。旧链接键保留但不再控制标记；媒体在打包前按精确请求合并，实际收发待验。见[媒体发送核查](evidence/secure-message-media-20261225/REVIEW.md)。

**历史准入**：`secure_message` 新增 3220 的 SECURE_MESSAGE 合同；完成接收入库、sfn 判断、菜单作用域恢复与五类发送路径的分档适配，保留 3180 合同。见[双版本适配核查](evidence/secure-message-8080-full-20261224/REVIEW.md)。早期[发送侧候选](evidence/secure-message-8080-outbound-20261223/REVIEW.md)保留为历史快照，不再表示当前准入。`voice_panel` 两版保留，`quote_xiaowei` 仍仅在 3220 准入。未知档案全部拒绝。见[功能说明](SECURE_MESSAGE.md)。

**复核方法：** 在仓库根目录用 JDK 17 运行 `python3 -B scripts/check_host_admission.py --rows`。该[校验脚本](../scripts/check_host_admission.py)编译当前定义、中央清单、真实注册器及绑定表，使用应用与安装器替身，在三种档案下请求每个功能，逐行对比第 3 节发布清单、第 4.1 节必需能力集合及两版判定。`--rows` 同时打印分类、中文名称和 8080 缺失能力；顺序不同不算差异，重复、缺漏、状态不符会失败。此项核对不证明真实安装器同开。接续顺序和实机检查见[进度页](WECHAT_8080_PROGRESS.md)。

## 5. 历史验收与阶段回执（不作为当前准入）

### 5.1 8.0.80 首批四项阶段（历史）

当时的 1090 输入 SDK、双 APK 身份与冷索引、运行状态和专项回执见[阶段审查](evidence/wechat-8080-20261214/REVIEW.md)。当时由主代理以该轮 SDK 真实定义与清单导出逐行核对（`/tmp/nice-wechat8080-matrix-current.tsv`），退出 0：66 ID，**4 ALLOW / 62 BLOCK**。当时 8080 只发布 DEX 和下列四个功能合同，61 项缺旧合同，另 1 项扫码缺专用能力；需求计数为旧合同 61、目录 30、DEX 23、底栏图形 1、游戏 2。这些数字、断言和拒绝路径只描述当时的清单。

| 当时的对象 | 当时记录的证据及边界 |
| --- | --- |
| auto_original_image | `AlbumPreviewUI` / `ImagePreviewUI` 创建时处理聊天发送的原图选项。8080 专项 135 断言及旧媒体、半屏和组合 J 退出 0。 |
| fake_voice_duration | `bm.y0.c():long`，以 `stop():boolean` 为锚；语音专项 294 断言，JVM 替身，不是实机录音计时结果。 |
| disable_hot_update | [双版本修复](evidence/disable-hot-update/repair-20261224/REVIEW.md)：两份原包各 4 个方法和 2 个字段；JVM 覆盖类型分流、逐路径缺失、20 轮启停、失败回滚、DPI 共存、迟到及重绑。真实补丁下发与 ART 待验收。 |
| quick_terminate | 当时新版 `kd/zg` 仅允许强停；23 断言检查菜单、显示、点击、绘制和所有者负例，旧版相关组合 J 退出 0。当时快捷设置桥未接入。 |
| fake_scan_camera | 当时来源/场景尚未核清，检查覆盖 8080 安装前拒绝及 8078 恢复，旧 2996 断言；不证明后续 8080 扫码效果。 |
| 后续拆分的候选 | 当时首页适配器、聊天行/完整/增量绑定、昵称宽度与朋友圈卡片仍是候选；游戏 `Vj` 不能覆盖 `SendEmojiTask`，移除拦截仅静态映射。当前处理分别见第 3–4 节。 |

该轮预算回执：66 项；缓存准入权重 **931538056 / 931570824 B**，余 **32768 B**（非进程 RAM）。独占修改 541、通用句柄 1367、owned 511、能力租约 69、task 147、缓存条目 22982、after 252、session 1666。常规入口另有独立 7 槽 scope。以上为当时快照，非本次文档核算或性能测量。

### 5.2 8.0.78 原架构历史验收

以下为原主代理转交的历史回执，非本次重跑。1084 输入与第 5.1 节的 1090 输入属于不同轮次。

- `python3 scripts/check_host_build.py --host-apk <8078 APK>`：退出 0；读取实际 APK ZIP inventory，Android/dalvik 为明确替身；包含 HostBuildChecks、HostFoundationChecks、DexExactMethodsChecks 三套核心检查。来源变化、额外补丁、缺失 DexFile、自定义加载器、未知版本与 UNKNOWN 等拒绝用例不代表穷尽所有组合。
- SDK37 身份源码定向 `javac`：退出 0，仅类型/SDK 合同编译证据；不是 Android Gradle、R8、APK 或 ART 结果。
- FeatureCapabilityChecks、FeatureFoundationChecks、FrameworkChecks、FeatureContextChecks 四套：退出 0；其中能力准入使用生产 Registry/Controller、资源及安装回调夹具，不是 66 个真实业务安装器/微信行为同开。最终追加依赖后的能力定向套件由当时主代理确认退出 0。
- `check_payment_page_sdk.py`：退出 0，输出 `/tmp/nice-host-adaptation-sdk-final`；1084 个生产输入前后无变化、无重复；有既有 Kotlin warnings，不记零警告。属于 SDK/API102/Compose 源码编译，不是 Gradle/R8/APK。
- `check_host_runtime_status.py`：退出 0；健康 hostCheck 20 次合并到 1 个普通 slot、settingsResources 关闭。`check_logging.py --json-jar /tmp/join-json-20240303.jar` 全套退出 0，含 26 项 UI 及 PARTIAL 状态矩阵。
- `check_settings_entry_late.py`：44 断言退出 0，含四条 unhook 失败重试、旧 proxy 调用及 constructor 中途 close；Android/API102 为夹具，非微信 ART。
- 完整 `check_project.py` 在接入版本泄漏 guard 后再次完整重跑退出 0，日志 `/tmp/nice-host-adaptation-project-ci-final.log`。首轮退出 1 在 MessageMenuGrid 旧静态 `apply(...version)` 守卫，按生产 environment 接入更新守卫后通过；后续 guard 接入无生产变更。
- `check_host_recovery_signals.py` 与 `check_host_version_leaks.py` 退出 0；恢复信号覆盖 700 paired events、合并与清理等夹具场景。
- `python3 scripts/check_cold_start_dex_index.py --sdk /tmp/nice-host-adaptation-sdk-final --host-apk <8078 APK>` 退出 0；覆盖 5 个 query 冷扫 5→热扫 0、optional miss、loader 隔离及 fallback。
- `python3 scripts/check_dpi.py --sdk-classes /tmp/nice-host-adaptation-sdk-final` 退出 0；五组断言数 558/1188/1605/490/5226。首轮夹具错误要求 close 恢复 480 而失败，依 restart-bound 合同改为卸钩后 native600 更新验证；不记为设备 DPI 验收。
- 支付 joint 使用当时最终 SDK 目录并设置 `NICE_PAYMENT_RUNTIME_CHECKS=1` 退出 0；network_runtime 与 message_payload 亦退出 0。
- `NICE_GAME_SDK_CLASSES=/tmp/nice-host-adaptation-sdk-final python3 scripts/check_game_emoji.py` 十套全 PASS、退出 0。旧 roster 头像与 cleanup 实际 owner 退出等待的夹具均已修正，无生产变更；不把夹具通过扩大为真实发送/ART。
- `NICE_MEDIA_SDK_CLASSES=/tmp/nice-host-adaptation-sdk-final python3 scripts/check_media_features.py` 五 suite 全 PASS、退出 0，日志 `/tmp/nice-media-combination-final.log`。旧 82/88/98 组合计数过期，因 specified mention 已退役 `qh0.p.C`、`x51.q.i`；当时独立旧 80、媒体 7 共享 AddMsg b1 合并 86、profile 10 合并 96。新增精确单 owner 集合、分区 map、关闭句柄身份与 80 次 reopen 检查。
- `python3 scripts/check_plugin_services.py` 全套退出 0：PL stored Bb projection 20 generations/8KiB、room history、生产 host/registry/catalog 生命周期、host/isolated brokers/watchdog、真实 AacCodec container transcode、397 text 断言。仅脚本及 plugin/host/HostEnvironment 使用显式 reviewed-profile double，worker 限制保留，真实 HostLocators/HostDirectory 参与；APK/loader 识别由独立 host_build 检查覆盖。

| 历史对象 | 源码/文档 | 合同/身份 C | 真实管理器本地替身 J | Android/R8 A | ART/业务 D | 长期性能 P |
| --- | --- | --- | --- | --- | --- | --- |
| 基准 66 定义→66 绑定→盘点 66 行 | 当时无缺失、额外、重复；文档检查退出 0 | 不适用 | 不适用 | 不适用 | 不适用 | 不适用 |
| 构建档案/加载器来源/缓存隔离 | S；SDK37 身份定向 javac 退出 0 | 实际 APK inventory + Android/dalvik 替身及三套核心检查退出 0 | 缓存/加载器更换夹具通过 | 未执行 | 未执行 | 未执行 |
| 全功能需求/状态原因/旧 long 入口收紧 | S；当时旧合同 66、目录 30、DEX 23、底栏图形 1、游戏 2 | 四套核心及追加需求后能力专项退出 0 | 生产 Registry/Controller + 安装回调/资源夹具 | 未执行 | 未执行 | 未执行 |
| GAME_EMOJI_SEND 两消费者及共享分区 | S；实际适配器及两个消费者已读 | 十套游戏检查退出 0 | 真实生产适配器/管理器配宿主与 Android/API102 夹具 | 未执行 | 未执行 | 未执行 |
| 其余旧资源、签名和对象合同拆分 | 当时已盘点，未逐项迁移 | 分批待实施 | 旧证据按各功能文档保留 | 未执行 | 未执行 | 未执行 |

历史文档检查退出 0：定义构造、RuntimeFeatures 绑定、requirementsFor 穷举、盘点及原矩阵各 66 项，五方 ID 集合一致；当时矩阵能力集合与 switch 一致，两文档相对链接及差异格式通过。该检查不替代当前矩阵核对。

## 6. 8.0.78 原架构历史独立集成复核

当时修正了两处主体缺口：

1. **健康代 resume 加入 worker 身份检查。** HostRecoverySignals 在 needed=false 时调用独立 resumed 回调；主/子进程用普通控制槽和 AtomicBoolean 合并入队。主进程 hostCurrent=true 直接结束，不读取 ConfigProvider、不重装业务；失效才退役设置入口并刷新为 UNKNOWN。
2. **设置入口隔离为独立 7 槽 retry scope。** HostRuntime.prepareSettingsEntry 将 owner、联系人传输、分组 picker 和四个 Hook 放入 settingsResources；安装前复验身份。失效先关闭入口使传输失效，再关闭 scope，禁止后续安装。普通刷新能重试留存的失败清理。

当时追加修正的三项失败路径：

- 子进程 checkHost 直接提交普通控制槽，在 RejectedExecutionException 时复位 hostCheckPending；后续 resume 可再次尝试检查。
- 设置 proxy handler 在 owner.closed 时，非抽象方法调用 super、抽象方法返回对应停用值；构造器 Hook 检查 closed 才挂 handler，factory 在实例构造后再次检查，阻断关闭后的旧入口行为。
- settingsResources 通过 resources.acquire 登记 DeferredCleanup 包装，cleanupComplete 要求子 scope 已关闭且 size 为 0。父 scope 获得 Slot，子 scope 失败清理仍保留父账本责任，不增加 7 槽或虚报释放。

历史 host_runtime_status 与 settings_entry_late 定向回执退出 0，覆盖健康 resume 合并、设置 scope 关闭、四条 unhook 失败重试、旧 proxy 及 constructor 中途关闭。子进程队列拒绝复位当时为源码证据。以上不证明本阶段双入口的原生安装、显示、点击或重启恢复已验收。

## 7. 可复核源码入口

- [HostProfile](../core/src/main/java/com/nice/mm/core/host/HostProfile.java)、[HostBuildInfo](../core/src/main/java/com/nice/mm/core/host/HostBuildInfo.java)、[HostIdentity](../core/src/main/java/com/nice/mm/core/host/HostIdentity.java)：档案及来源模型。
- [HostEnvironment](../runtime/src/main/java/com/nice/mm/runtime/host/HostEnvironment.java)、[HostBuildProfiles](../runtime/src/main/java/com/nice/mm/runtime/host/versions/HostBuildProfiles.java)、[8078 构建条件](../runtime/src/main/java/com/nice/mm/runtime/host/versions/v8078/HostBuildEvidence.java)、[8080 构建条件](../runtime/src/main/java/com/nice/mm/runtime/host/versions/v8080/HostBuildEvidence.java)、[中央能力清单](../runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java)：构建识别与环境生成。
- [FeatureEnvironment](../core/src/main/java/com/nice/mm/core/feature/FeatureEnvironment.java)、[FeatureRequirements](../core/src/main/java/com/nice/mm/core/feature/FeatureRequirements.java)、[FeatureDefinitions](../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java)、[RuntimeFeatures](../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java)：声明、隐式补充的旧域依赖与真实安装绑定。
- [FeatureRegistry](../core/src/main/java/com/nice/mm/core/feature/FeatureRegistry.java)、[FeatureStatus](../core/src/main/java/com/nice/mm/core/feature/FeatureStatus.java)、[FeatureContext](../core/src/main/java/com/nice/mm/core/feature/FeatureContext.java)：准入、生命周期与诊断。
- [RuntimeServices](../runtime/src/main/java/com/nice/mm/runtime/RuntimeServices.java)、[HostRuntime](../runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java)、[HostChildRuntime](../runtime/src/main/java/com/nice/mm/runtime/HostChildRuntime.java)：主进程与私有进程接入。
- [SettingsEntry](../runtime/src/main/java/com/nice/mm/runtime/entry/SettingsEntry.java)、[QuickSettingsFeature](../runtime/src/main/java/com/nice/mm/runtime/features/terminate/QuickSettingsFeature.java)、[QuickTerminateMenu](../runtime/src/main/java/com/nice/mm/runtime/host/terminate/QuickTerminateMenu.java)、[SharedPlusMenuTargets](../runtime/src/main/java/com/nice/mm/runtime/SharedPlusMenuTargets.java)：设置会话、菜单动作与所有者限制。
- [GameEmojiAdapter](../runtime/src/main/java/com/nice/mm/runtime/host/versions/v8078/GameEmojiAdapter.java)、[GameEmojiDispatch](../runtime/src/main/java/com/nice/mm/runtime/host/versions/v8080/GameEmojiDispatch.java)、[GameEmojiHost](../runtime/src/main/java/com/nice/mm/runtime/host/gameemoji/GameEmojiHost.java)、[EmojiMentions](../runtime/src/main/java/com/nice/mm/runtime/features/mention/EmojiMentions.java)、[SharedGameEmojiTargets](../runtime/src/main/java/com/nice/mm/runtime/SharedGameEmojiTargets.java)：两版游戏目标与共享范围。
