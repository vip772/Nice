# 宿主档案与能力兼容矩阵

**主进程准入：微信 8.0.78（3180）66/66，8.0.80（3220）32/66，未知档案 0/66。** 这里统计注册器允许尝试安装的功能 ID，不是已开启数、安装成功数或实机验收数。8.0.80 仍有 34 项被阻止；已有部分适配代码的项目也按实际门禁计数。

微信设置中的「Nice」是常规入口，不占功能 ID；首页「＋」菜单中的「Nice」是独立的 `quick_settings`，计入上述 66 项。两版都声明这两个入口所需的能力。入口可准入不代表每个设置页对应的业务都能运行。

本表对应 `dev2` 的双入口阶段，基于 `7999b50e6d8112aaf9c7d1087f4a90d4562fd58e` 之后的工作树。第 1–4 节是当前状态，第 4.1 节为唯一逐 ID 表；第 5–6 节只保留历史证据。早期[源码盘点](HOST_ADAPTATION_INVENTORY.md)说明迁移起点，分阶段命令和验收范围见[阶段审查](evidence/wechat-8080-20261214/REVIEW.md)。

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

第 2–4 节的结论以 **S** 为限。专项记录分别覆盖[聊天显示](evidence/wechat-8080-20261214/CHAT_DISPLAY.md)、[消息详情](evidence/wechat-8080-20261214/MESSAGE_DETAILS.md)、[输入与编辑](evidence/wechat-8080-20261214/CHAT_RECORDS.md)、[朋友圈防撤回](evidence/wechat-8080-20261214/SNS_RECALL.md)及[悬浮三项](evidence/wechat8080-independent/FLOATING.md)。这些回执只适用于各自的源码快照和场景，未在本次文档核对中重跑。临时注入能力、替换需求或合成宿主的专项不改变生产准入；旧版或旧轮次通过不转记为当前 A/D/P。

## 2. 档案识别范围

`HostEnvironment.capture` 在工作线程采集构建和加载器来源；`HostBuildProfiles.select` 依次交给两版 `HostBuildEvidence.select` 精确匹配。两版均要求包名 `com.tencent.mm`、单 APK、`loaderSourcesVerified=true`，且按顺序逐项校验 DEX 名称、大小和 CRC。任一必需条件不符，不按相近版本回退。

| 档案 | 具体构建条件 | 主进程能力数 | 主进程功能准入 / 阻止 |
| --- | --- | ---: | ---: |
| V8078_3180 | versionCode=3180；APK 280614450 B；ZIP 15937 项；17 个 DEX；选择器不另限 versionName | 41 | 66 / 0 |
| V8080_3220 | versionCode=3220 且 versionName=8.0.80；APK 286320088 B；ZIP 15664 项；18 个 DEX | 34 | 32 / 34 |
| UNKNOWN | 未登记包或构建、清单不符、多 split、加载器来源未核实，或运行时身份失效 | 0 | 0 / 66 |

ZIP 元数据用于区分构建，不是签名、证书或抗篡改证明。`requireCurrent` 复验包、进程、版本、更新时间、文件路径/大小/mtime 及加载器与元素身份；缓存复用不重读 ZIP。同大小和 mtime 的原地替换、同一 DexFile 内重定义、任意补丁组合及真实 ART 隐藏接口行为不在此证明范围。`RuntimeServices.hostEnvironment()` 在身份缺失或失效时返回 UNKNOWN 环境。

本表只算主进程 `com.tencent.mm`。`HostChildRuntime` 仅登记私有进程允许的 `disable_hot_update`，以及 `DpiSettings` 指定子进程的 `dpi_adjust`，仍须单独核验宿主和进程。不能把主进程的全部能力或设置入口推及子进程。

## 3. 档案 × 能力 × 直接消费者

以中央 [HostCapabilityManifest](../runtime/src/main/java/com/nice/mm/runtime/host/versions/HostCapabilityManifest.java) 的 `environment(profile)` 为准；`v8078` 同名入口仅转调。下面列出 [HostCapability](../core/src/main/java/com/nice/mm/core/host/HostCapability.java) 的全部枚举名，稳定字符串 ID 见该枚举的 `id()`。UNKNOWN 对每行都不提供能力。

| 能力 | 8078 | 8080 | 消费者或用途 |
| --- | --- | --- | --- |
| LEGACY_CONTRACTS | 有 | 无 | 尚需旧版固定签名、资源或对象协议的 32 项；不是通用兼容开关 |
| DIRECTORY | 有 | 有 | `HostLocators.directory` → `HostDirectory`；31 项声明需要目录，限主进程 |
| DEX | 有 | 有 | `DexLocator`、冷查询和备用定位；23 项声明需要，命中候选不等于业务适配 |
| HOME_BAR_RENDER | 有 | 无 | `floating_home_bar` 的图形资源域 |
| GAME_EMOJI_SEND | 有 | 有 | `game_emoji_result`、`mention_extension`；后者另需旧合同 |
| AUTO_ORIGINAL_IMAGE | 有 | 有 | `auto_original_image`，不涵盖自动合并或查看原图 |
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
| FOUR_PAGE_IMMERSIVE | 有 | 无 | `four_page_immersive`，仍需旧合同 |
| FLOATING_CHAT_HEADER | 有 | 有 | `floating_chat_header` |
| FLOATING_CHAT_FOOTER | 有 | 有 | `floating_chat_footer` |
| FLOATING_GROUP_STATISTICS | 有 | 有 | `floating_group_statistics`，不授予好友直达 |
| CUSTOM_BALANCE | 有 | 有 | `custom_balance` |
| RED_PACKET_DETAILS | 有 | 有 | `red_packet_details`，不授予自动红包 |
| MESSAGE_DETAILS | 有 | 有 | `message_details` |
| INPUT_HINT | 有 | 有 | `input_hint` |
| EDIT_MESSAGE | 有 | 有 | `edit_message` |
| VOICE_TO_TEXT | 有 | 无 | `voice_to_text`；8080 有适配分支，未发布能力 |
| PAYMENT_AUTO_REDPACKET | 有 | 无 | `auto_redpacket`，仍需旧合同 |
| PAYMENT_AUTO_TRANSFER | 有 | 无 | `auto_transfer`，仍需旧合同 |
| MONET_COLORS | 有 | 无 | `monet_color`；不由首页文字颜色或沉浸授权 |

`HostCapability` 声明的是兼容条件，`HostCapabilities` / `CapabilityKey<T>` 管的是资源租约。清单发布不提前创建目录、DEX 或图形服务；`FeatureContext.requireHostCapability` 也不能代替按需租约、预算和释放。表中的需求次数按 ID 计，不代表实际持有量。

### 3.1 两个设置入口如何计数

- **微信设置 → Nice**：`HostRuntime.prepareSettingsEntry` 按 `SETTINGS_ENTRY` 准备会话，`installSettingsEntry` 再装原生条目。它由主进程独立管理，不是第 67 个 `FeatureDefinition`，不要求加号菜单、强停开关或预先取得 `DIRECTORY`。原生条目安装失败时回滚已取得的 Hook，保留已准备好的直接打开通道。
- **首页「＋」 → Nice**：`quick_settings` 默认开启，显式关闭值保留。它同时要求 `QUICK_TERMINATE_MENU` 和 `SETTINGS_ENTRY`，由 `QuickSettingsFeature` 调用 `QuickTerminateMenu.installSettings`。只有设置会话就绪才添加该行，点击时调用 `SettingsEntry.openSettings()`；关闭只撤去自己的快捷项，不关闭常规入口。
- `quick_terminate` 只要求菜单能力，默认关闭。`SharedPlusMenuTargets` 对 8078 保留强停、快捷设置、插件三个所有者；8080 仅放行前两者的受审菜单目标，插件仍被注册器拒绝。两项分别拥有自己的菜单行、配置和清理责任；普通菜单点击不应被接管。

**8080 设置页的操作边界：** 根设置和刷新不要求旧合同。普通联系人目录由 `DIRECTORY` 单独控制，实际查询时才打开；通知专用扩展目录、转账账户、置顶分组选择、通知群成员和插件管理请求仍拒绝。`settingsResources` 的独立上限为 7 槽：两版各有会话所有者、普通联系人通道和 4 个原生 Hook，8078 另有分组选择通道。按当前清单正常装齐分别为 8078 的 7 槽、8080 的 6 槽，不计入 `quick_settings` 的业务预算。

### 3.2 共享目标不等于整项放行

- **游戏与艾特**：8078 保留 `GameEmojiAdapter` 的公开实例方法 `com.tencent.mm.feature.emoji.b0.sj(String, EmojiInfo, storage.e9, MsgIdTalker, p95.d, int):void` 和游戏侧 12 个字段。8080 改用 `GameEmojiDispatch` 的路由前入口 `i82.h.Y(String, EmojiInfo, storage.f9, MsgIdTalker, ga5.d, int):boolean`，延迟选择后按原分支续接；不能只凭旧候选 `Vj` 授权。`SharedGameEmojiTargets` 只接受游戏和艾特两类所有者的精确目标；8080 艾特仍缺 `LEGACY_CONTRACTS`。
- **聊天绑定**：8080 的行、完整和增量绑定已由聊天显示与详情路径使用。`RecallRendering` 有行显示适配，不等于聊天防撤回整项准入。群成员历史记录走独立资料/聊天观察，不因该功能获准而扩大共享聊天绑定的所有者范围。
- **支付与沉浸**：`AutoRedPacketFeature`、`AutoTransferFeature` 和沉浸运行时检查的三项专用能力，已在 8078 清单及相应功能需求中列出，原 `LEGACY_CONTRACTS` 仍保留。8080 的部分网络、发送、资源或页面适配不等于这些功能的安装条件齐全。

## 4. 全部功能需求映射与门禁

`FeatureDefinitions.all()` 将 `requirementsFor(id)` 绑定到每个定义；`RuntimeFeatures.register` 要求安装器键集合与定义完全一致，先注册 DPI 和首页悬浮底栏，再按其余定义顺序注册。下表按**定义顺序**排列。普通设置入口、旧备份键 `chat_voice_save.enabled` 和没有独立定义的子开关均不另计。

生产路径为 `HostRuntime.refresh` → `FeatureRegistry.apply(config, environment)`。在主进程、已识别档案和已声明需求的前提下，**必需集合是该档案发布集合的子集**才记 `ALLOW`，否则 `BLOCK`。旧 `apply(config, long)` 仅用于历史夹具，不参与计算。`legacy(id, ...)` 除显式实参外还会补上 `LEGACY_CONTRACTS` 和按 ID 登记的 DEX、目录或底栏域，不能只读 switch 的实参。

`ALLOW` 不等于 `ENABLED`：还要看 `requiresInstallation(config)`、身份是否仍有效、安装器实际解析、账号就绪、资源与清理结果。工具栏的基础安装、朋友圈本地记录恢复也不能简单按可见开关推算。当前 66 项均为 required；框架允许的 optional 缺失降级 `PARTIAL` 不用于把本表的 `BLOCK` 改成部分准入。状态由 `featureStatuses().runtimeState()` 区分，不删除被拒绝项的配置或备份。

### 4.1 双版本主进程 66 项逐 ID 准入、适配与缺口

两版使用同一套需求，差异来自第 3 节清单。下表最后一列只解释 **8080**。`L` 指缺少 `LEGACY_CONTRACTS`；另有缺项的行一并写明。`BLOCK` 行提到的已有适配是保留的局部工作，不是可执行整项或已通过专项的声明。

| 功能 ID | 必需能力（两版相同） | 8078 | 8080 | 8080 适配范围或未完成原因 |
| --- | --- | --- | --- | --- |
| home_capsule_list | HOME_CAPSULE_LIST | ALLOW | ALLOW | 已区分会话列表绑定、行资源、分组数据源和置顶字段；回收与分组边缘待实机。 |
| disable_hot_update | DEX, DISABLE_HOT_UPDATE | ALLOW | ALLOW | 独立适配响应消费、更新应用、手动应用和旧服务四条路径。 |
| multi_voice_forward | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；已有多选定位工作，语音逐条转发的菜单、消息身份与发送回执仍需整链核验。 |
| multi_voice_merge | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；多选入口不能代替语音合并、编解码、保存与失败清理合同。 |
| voice_to_text | DIRECTORY, VOICE_TO_TEXT | ALLOW | BLOCK | 缺 VOICE_TO_TEXT；已有新版消息绑定、账号和原生转换分支，目录可用不等于转换功能已发布。 |
| voice_preview | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；仍需核长按菜单、语音文件、播放器及转发操作的衔接。 |
| voice_playback_takeover | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；轻点播放入口、原生播放状态与退出恢复仍需核验。 |
| fake_voice_duration | DEX, FAKE_VOICE_DURATION | ALLOW | ALLOW | 录音器独立锚点和时长 getter；不代表延长原生录音计时。 |
| fake_scan_camera | DEX, FAKE_SCAN_CAMERA | ALLOW | ALLOW | 已改为新版 QBar 精确处理方法校验；真实来源与场景效果待实机。 |
| dpi_adjust | DPI_ADJUST | ALLOW | ALLOW | 分档案选择密度、资源、小程序窗口、内核和图标目标；重启及子进程另验。 |
| half_screen_album | LEGACY_CONTRACTS | ALLOW | BLOCK | L；半屏容器、选择器跳转和窗口恢复不能借用原图合同。 |
| message_menu_grid | LEGACY_CONTRACTS | ALLOW | BLOCK | L；菜单创建共享不覆盖列行布局、滚动和复用恢复。 |
| me_entry_visibility | ENTRY_VISIBILITY | ALLOW | ALLOW | 按开关解析「我」、语音入口和电脑登录状态；新版区分输入区方法与图标。 |
| custom_notification | DEX, DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；目录已提供，消息观察和快捷回复仍有旧合同检查，通知与头像回退另需验证。 |
| input_hint | DIRECTORY, INPUT_HINT | ALLOW | ALLOW | 新版输入包装对象、提示恢复与发送统计；不依赖消息编辑开关。 |
| edit_message | DIRECTORY, EDIT_MESSAGE | ALLOW | ALLOW | 新版菜单、分表、正文条件更新、完整行解码和通知；真实数据写入效果待验。 |
| round_avatar | DEX, LEGACY_CONTRACTS | ALLOW | BLOCK | L；头像形状、通知回退目标与恢复责任仍需迁移。 |
| custom_friend_avatar | DEX, DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；头像和通知的共享目标、文件及图像恢复尚无整项合同。 |
| message_bubble | DEX, MESSAGE_BUBBLE | ALLOW | ALLOW | 已接入新版聊天行绑定、消息模型、气泡资源及复用恢复。 |
| home_text_color | HOME_TEXT_COLOR | ALLOW | ALLOW | 已区分会话绑定、列表项和页面工厂；首页各页文字及恢复待实机。 |
| message_text_color | DEX, MESSAGE_TEXT_COLOR | ALLOW | ALLOW | 已接入完整和增量绑定、消息读取及微信独立深色状态。 |
| floating_home_bar | DEX, HOME_BAR_RENDER, LEGACY_CONTRACTS | ALLOW | BLOCK | L，另缺 HOME_BAR_RENDER；导航、列表滚动、图形资源与恢复不能由聊天悬浮替代。 |
| chat_time_style | DEX, CHAT_TIME_STYLE | ALLOW | ALLOW | 新版行绑定、时间控件与消息时间字段；复用时恢复原样。 |
| monet_color | MONET_COLORS | ALLOW | BLOCK | 缺 MONET_COLORS；主题和调色仍有旧合同分支，控件角色与跨窗口恢复需另验。 |
| floating_group_statistics | DIRECTORY, FLOATING_GROUP_STATISTICS | ALLOW | ALLOW | 已区分群统计查询、账号、存储和显示归属；不连带放行好友直达。 |
| friend_direct | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；快捷回复发送仍检旧合同，成员、表情、相册回传及私聊导航需独立核验。 |
| floating_chat_header | DEX, FLOATING_CHAT_HEADER | ALLOW | ALLOW | 已按档案区分标题、公告、提示折叠和进入聊天的原生目标。 |
| floating_chat_footer | DEX, FLOATING_CHAT_FOOTER | ALLOW | ALLOW | 已按档案区分面板切换、键盘滚动、拖动和背景恢复目标。 |
| sns_anti_recall | SNS_ANTI_RECALL | ALLOW | ALLOW | 朋友圈动态与评论的回包、成功写入和列表刷新路径；真实服务器与显示待验。 |
| sns_card | SNS_CARD | ALLOW | ALLOW | Improve 列表、条目、作者、位置和行绑定已分档案；连续卡片显示待验。 |
| sns_fake_like | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；已有互动存储与账号适配，菜单、点赞记录和共享更新仍需整体验证。 |
| sns_fake_comment | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；已有互动节点及存储分支，评论保护、菜单与清理未形成整项准入。 |
| sns_fake_forward | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；已有本地动态查询、插入等分支，转发菜单、媒体与恢复仍需核验。 |
| pinned_groups | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；横栏仍检查旧合同，列表筛选、触摸和数据库读写观察需联验。 |
| home_side_panel | DEX, DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；页面可见性、图形资源、目录发送与备用定位需联验。 |
| four_page_immersive | DEX, FOUR_PAGE_IMMERSIVE, LEGACY_CONTRACTS | ALLOW | BLOCK | L，另缺 FOUR_PAGE_IMMERSIVE；已有页面、资源和聊天返场分支，整项背景与系统栏共存未放行。 |
| home_extension | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；首页列表局部适配不覆盖扩展面板、快捷联系人和媒体资源。 |
| quick_terminate | QUICK_TERMINATE_MENU | ALLOW | ALLOW | 加号菜单的独立强停行；不依赖设置入口或快捷设置开关。 |
| quick_settings | QUICK_TERMINATE_MENU, SETTINGS_ENTRY | ALLOW | ALLOW | 加号菜单的独立 Nice 行与设置会话；默认开启，关闭不影响常规入口。 |
| game_emoji_result | DEX, GAME_EMOJI_SEND | ALLOW | ALLOW | 改为路由前入口与延迟续接，已不再只依赖旧发送候选。 |
| chat_toolbar | DEX, DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；输入区共享不覆盖工具面板、点击和快捷回复，发送仍检查旧合同。 |
| message_forward | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；已有单条、多选、朋友圈菜单及媒体定位分支，安装器与部分发送路径仍要求旧合同。 |
| swipe_quote | DEX, DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；聊天绑定的准入不覆盖手势、引用、复读和转发完成，宿主与发送路径仍检旧合同。 |
| mention_extension | DEX, DIRECTORY, GAME_EMOJI_SEND, LEGACY_CONTRACTS | ALLOW | BLOCK | L；游戏发送边界已提供，艾特专用绑定、成员选择与提醒链仍需独立核验。 |
| anti_recall | LEGACY_CONTRACTS | ALLOW | BLOCK | L；已有行显示适配，收包、自撤回、内容选择、记录和通知仍需整链验证。 |
| auto_redpacket | DIRECTORY, LEGACY_CONTRACTS, PAYMENT_AUTO_REDPACKET | ALLOW | BLOCK | L，另缺 PAYMENT_AUTO_REDPACKET；共享消息、场景与回复的局部适配不授权自动红包安装器。 |
| red_packet_details | DEX, RED_PACKET_DETAILS | ALLOW | ALLOW | 已区分详情请求目标、详情对象和界面资源；仅详情合同。 |
| auto_transfer | DIRECTORY, LEGACY_CONTRACTS, PAYMENT_AUTO_TRANSFER | ALLOW | BLOCK | L，另缺 PAYMENT_AUTO_TRANSFER；收款接口、网络和回复的局部适配不能替代整项准入。 |
| custom_balance | CUSTOM_BALANCE, DEX | ALLOW | ALLOW | 已按新版钱包显示和数值控件选择目标；不代表任何真实资金变化。 |
| quick_read | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；首页触摸、未读会话数据与已读操作需单独迁移。 |
| remove_restrictions | REMOVE_RESTRICTIONS | ALLOW | ALLOW | 输入、通话媒体与转发三组入口已按档案选择；各开关实际效果待验。 |
| new_group_mute | NEW_GROUP_MUTE | ALLOW | ALLOW | 已区分入群、成员同步和原生静音路径；真实新旧群区分待验。 |
| group_member_history | GROUP_MEMBER_HISTORY | ALLOW | ALLOW | 资料条目、聊天进入观察和历史记录导航已分档案。 |
| member_title | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；昵称宽度适配不能替代头衔绑定、刷新和群数据观察。 |
| group_nickname_width | GROUP_NICKNAME_WIDTH | ALLOW | ALLOW | 新版群聊名称绑定和消息类型已分档案，控件宽度与恢复待验。 |
| group_rename_monitor | DIRECTORY, GROUP_RENAME_MONITOR | ALLOW | ALLOW | 已区分改名通知、资料链接、账号与回复发送路径。 |
| real_name_tail | DEX, DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；名称与付款前查询共享不覆盖整项，消息载荷仍要求旧合同。 |
| group_leave_monitor | DIRECTORY, GROUP_LEAVE_MONITOR | ALLOW | ALLOW | 已区分群成员变化、消息载荷、通知链接及回复路径。 |
| conversation_analysis | DIRECTORY, LEGACY_CONTRACTS | ALLOW | BLOCK | L；聊天菜单、历史消息和分析结果发送仍需联验，图片发送检查旧合同。 |
| script_plugins | LEGACY_CONTRACTS | ALLOW | BLOCK | L；插件安装器仍要求旧合同，新版加号菜单也不授予插件所有者资格。 |
| profile_extension | DEX, DIRECTORY, PROFILE_EXTENSION | ALLOW | ALLOW | 已区分资料头部、条目、入群时间及实名查询；账号与真实回包待验。 |
| message_details | DEX, MESSAGE_DETAILS | ALLOW | ALLOW | 三条聊天绑定、专用卡片正文、转发记录类型和内容桥已适配。 |
| auto_cache | AUTO_CACHE, DIRECTORY | ALLOW | ALLOW | 已区分新消息载荷、分表、图片/文件/视频下载和原生队列。 |
| auto_original_image | AUTO_ORIGINAL_IMAGE | ALLOW | ALLOW | 仅覆盖聊天发送时的相册与图片预览原图选项，不覆盖另两个媒体功能。 |
| auto_merge | LEGACY_CONTRACTS | ALLOW | BLOCK | L；相册入口可见不代表合并回调、异步完成和取消已适配。 |
| auto_view_original | LEGACY_CONTRACTS | ALLOW | BLOCK | L；聊天查看原图的按钮与下载触发需独立定位，不能复用发送原图合同。 |

**8080 的 34 个阻止项如何计算：** 28 项只缺 `LEGACY_CONTRACTS`；4 项在缺旧合同之外各缺一项专用能力（首页悬浮底栏、四页沉浸、自动红包、自动收款）；另 2 项不要求旧合同，但分别缺 `VOICE_TO_TEXT`、`MONET_COLORS`。按 ID 去重合计 28 + 4 + 2，不把多种缺失重复计数。目录、DEX 或菜单共享已适配都不能抵消其余必需条件。

**复核方法：** 在仓库根目录用 JDK 17 运行 `python3 -B scripts/check_host_admission.py --rows`。该[校验脚本](../scripts/check_host_admission.py)编译当前定义、中央清单、真实注册器及绑定表，使用应用与安装器替身，在三种档案下请求每个功能，逐行对比第 3 节发布清单、第 4.1 节必需能力集合及两版判定。`--rows` 同时打印分类、中文名称和 8080 缺失能力；顺序不同不算差异，重复、缺漏、状态不符会失败。本阶段核对 41 条能力、66 条定义与绑定均一致，不证明 66 个真实安装器同开。接续顺序和实机检查见[进度页](WECHAT_8080_PROGRESS.md)。

## 5. 历史验收与阶段回执（不作为当前准入）

### 5.1 8.0.80 首批四项阶段（历史）

当时的 1090 输入 SDK、双 APK 身份与冷索引、运行状态和专项回执见[阶段审查](evidence/wechat-8080-20261214/REVIEW.md)。当时由主代理以该轮 SDK 真实定义与清单导出逐行核对（`/tmp/nice-wechat8080-matrix-current.tsv`），退出 0：66 ID，**4 ALLOW / 62 BLOCK**。当时 8080 只发布 DEX 和下列四个功能合同，61 项缺旧合同，另 1 项扫码缺专用能力；需求计数为旧合同 61、目录 30、DEX 23、底栏图形 1、游戏 2。这些数字、断言和拒绝路径只描述当时的清单。

| 当时的对象 | 当时记录的证据及边界 |
| --- | --- |
| auto_original_image | `AlbumPreviewUI` / `ImagePreviewUI` 创建时处理聊天发送的原图选项。8080 专项 135 断言及旧媒体、半屏和组合 J 退出 0。 |
| fake_voice_duration | `bm.y0.c():long`，以 `stop():boolean` 为锚；语音专项 294 断言，JVM 替身，不是实机录音计时结果。 |
| disable_hot_update | 四路径；8078 的 1023 断言、8080 的 409 断言含 20 轮、逐路径缺失、回滚、迟到和清理失败重试，J 退出 0。 |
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
