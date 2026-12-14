# 宿主适配源码盘点

基准：`dev2@8c2efaa876b2c37f9b08ee8707ee2030b36f274e`（短号 `8c2efaa8`），2026-12-14。开始盘点时 `git status --short` 为空。本文件先于生产迁移落盘；本文“基准现状”专指该提交，后续协作者落地接口与验证记录见 [兼容矩阵](HOST_COMPATIBILITY_MATRIX.md)。只读源码盘点不等于重新核实宿主 APK、ART、真实业务或像素表现。

## 1. 结论与实施边界

- 共有 **66 个真实 FeatureDefinition**，运行时绑定同为 66 项，已逐项集合核对无缺失、额外或重复。历史文档曾称 67，不作为当前源码总数。`mention_text`、`quick_reply`、`system_camera` 不是独立定义；`chat_voice_save.enabled` 只是保留的旧配置键，不能计为独立功能。
- 3180 门禁分散在功能定义、注册器、主/子进程入口、公共域和业务适配器中。仅把 `versions={3180}` 扩大不能带来多宿主兼容，甚至可能把旧对象合同交给新宿主执行。
- 大多数合同仍嵌在现有适配器中。第一阶段用显式 **legacy 合同组 + 真实共享域 + 一个完整试点** 表达需求；不为 66 项各造一套空 adapter，也不声称 legacy 已完成逐签名迁移。
- 本轮确定的最小试点为 **GAME_EMOJI_SEND**，仅覆盖 `game_emoji_result` 与 `mention_extension` 的共享发送边界。两功能的其余配置、菜单、消息/成员读取和提醒依赖仍归 legacy，不可因 sj 合同通过而标记两功能完整兼容。
- 档案识别应与原有 DEX 缓存身份分开：版本号不能独自授权。主代理确定采用严格匹配的 17 项 DEX inventory 加实际加载器来源证据；未知的 3180 也拒绝，而不是退回按 long 版本支持。本文不把 ZIP CRC 当作密码学签名或补丁行为证明。

## 2. 基准版本门禁与生效链

| 层 | 基准源码位置 | 已核实行为 |
| --- | --- | --- |
| 元数据 | `core/.../feature/FeatureDefinitions.java:14-346` | 66 项 `versions` 均为 `{3180L}`。除 DPI/屏蔽热更新的显式进程族外，其余限主进程。目录/配置与安装共用定义。 |
| 注册及应用 | `core/.../feature/FeatureRegistry.java:64-97` | `supportsProcess(process) && versions.contains(hostVersion)`；不支持时关闭控制器并标记 UNSUPPORTED，不应在业务内临时绕过。配置重装保留失败清理责任。 |
| 真实安装器 | `runtime/.../RuntimeFeatures.java:14-162` | `Map.entry` 绑定集合必须与定义 ID 完全一致；DPI、首页底栏先安装，其余保持定义相对顺序。 |
| 主进程 | `runtime/.../HostRuntime.java:129-143,167-239` | 设置入口只准备 3180；MonetUiTheme/调色仍有独立 3180 分支；配置失败关闭全部功能。 |
| 子进程 | `runtime/.../HostChildRuntime.java:51-82,107-134` | 仅登记 DPI/热更新相关定义；启动 `version!=3180` 直接关闭；开启热更新才初始化宿主域。不能只改主进程。 |
| 公共目录域 | `runtime/.../host/HostLocators.java:6-15` | DIRECTORY 强制 3180 主进程，DEX 在 worker 打开，缓存容量 128。 |
| 业务门禁 | `host/payment/Payment*`、`features/redpacket*`、`features/groupmute`、`features/groupleave` 等 | 多处再次检查 3180；`host/media/MediaBindings.java:31-35` 另外要求 versionName=`8.0.78`。需要逐层迁移，不能在统一门禁放行后默认业务可用。 |
| 设置入口 | `runtime/.../entry/SettingsEntry.java` | 独立宿主原生 preference/构建资源合同，不是任意版本可通用的模块页面链接。 |

完整链：ConfigStore/Provider 快照 → HostRuntime.refresh → FeatureRegistry.apply → FeatureController 代际 → RuntimeFeatures 安装器 → FeatureContext 资源登记 → 真实宿主方法/对象回调 → 行为与清理。能力拒绝须在申请业务资源/安装 Hook 前发生，并保持已有功能失败回滚/清理保留语义。

## 3. 固定依赖按能力族分类

下面按已阅读的实际合同分族；示例不是每族全部方法清单。尚未搬出旧适配器的签名明确归 legacy，后续迁移须继续读完整调用链。

| 能力族 | 固定签名 / 资源 / 对象依赖 | 真实消费边界与风险 |
| --- | --- | --- |
| 身份与 DEX | HostIdentity 的 package/process/version/updateTime/loader/sources；ColdStartDexIndex 的 17 个 DEX entry size+CRC；DexQuery 的全部字段与 revision | 只扫描 base/split；loader 中能反射到类不证明扫描包含 Tinker；五个冷查询只覆盖热更新三类、录音、扫码。 |
| GAME_EMOJI_SEND（试点） | 非静态 `com.tencent.mm.feature.emoji.b0.sj(String,EmojiInfo,e9,MsgIdTalker,p95.d,int):void` | `SharedGameEmojiTargets` 两 owner；`GameEmojiHost` / 艾特 `EmojiMentions` 的发送路径。须保持参数可见性、固定游戏外层→艾特内层、短路及宿主至多一次。 |
| 消息绑定 | `xl5.g.h(vv5.s0,vv5.c,int,int,boolean,List):void`；chatting.adapter.k.E0(vv5.s0,int):void；WxRecyclerAdapter.F0(vv5.s0,int,List):void | SharedChatBindings 按目标限具体 owner；full bind、payload、item 不能互换；行模型/holder 字段与 UI 身份另有合同。 |
| 消息入库与载荷 | foundation.a2.b(modelbase.p0,pc5.p35,tn3.e5):q0 static；a2.c(pc5.k4,Object,int,pc5.p35,tn3.e5):void instance；p0.a→k4.e/f/h→q16.d，k4.o 为秒 | `PaymentMessagePayload` 安装期解析；c 委托 b，不能按“两方法”推定两次消息。反撤回/通知/媒体/脚本/群监控间接相关。 |
| 数据库与事务 | 三后端 platform/WCDB/WCDB compat 的 insertWithOnConflict、updateWithOnConflict、delete；rawQuery/Factory 10 种实用签名；事务 session/statement/handle 边界 | SharedDatabaseWrites/Queries/GroupTransactionTargets；只有固定表语义/已审 owner，可用 SQL 语法形状不等于字段语义相容。候选后端并集不是同装物理数量。 |
| 账号/通讯录/群 | gp0.j1.x() 返回存储→f→B(String,String[]):Cursor；b41.u1.l(String,String):String static；wrapper kh5.z/b83.l.a 与 kh5.b0.b.(a/b) | HostDirectory worker-only、即取当前 DB，不持有账号；rcontact/chatroom/img_flag/userinfo/ContactLabel 列语义；资料、回复、名单、统计、群变化都依赖。 |
| 支付 scene/发送 | luckymoney n6/o6/h6/i6 构造器及 onGYNetEnd(int,String,JSONObject):void；remittance.i.H(int,int,int,String,network.y0,byte[]):void；各 Payment*Sender 固定队列/请求字段 | 红包、转账、详情、实名/资料及通用回复；来源表明 scene 仅元数据，执行仍有账号就绪、回包/去重、所有权清理。不可当最小无副作用探测。 |
| 聊天菜单/转发 | o0.a(kj5.i4,View,ContextMenuInfo):void；r0.onMMMenuItemSelected(MenuItem,int):void；MsgRetransmitUI.i7(String):void；多选 m5/n5、SNS h1/c/gk4.* | SharedForwardTargets 固定分支 owner；菜单项/消息身份、异步页面/文件/确认事务并未由共享签名自动覆盖。 |
| 首页/导航/可见性 | MainTabUI.a(int)、TabsAdapter.onPageSelected(int)、ConversationListView.onScroll、FrostedContentView get/set；jo5.y0/o2.getView；contact.e/preference.g0.getView | HomeBar/HomeSurface/EntryLifecycle；首页卡片额外依赖 jo5.y0.q→jo5.f.d List、jo5.z.q boolean 的真实分组语义，o2 不能据同名 getView 宣称卡片支持。 |
| 聊天窗口/布局 | ChatFooter 两构造器与 onAttachedToWindow；ChattingUILayout.fitSystemWindows(Rect):boolean；KeyboardLinearLayout.onLayout(ZIIII):void | FloatingTargets 与 UI/背景/系统栏 claim 所有权；同名继承入口须按真实声明类和 loader 识别，不能重复包裹。 |
| 资源/着色/原生对象 | EntryVisibility RIGHT_VOICE_ID=0x7f0a64c1，computer tag=0x7f11028b/0x7f110289；Monet 图片展示0x7f0a17af、绘图颜色0x7f0a0b2b/0x7f0a0b2c，Drawable/Paint/Outline/层级字段 | 资源 ID 存在不足以证明用途；需固定 type/name/布局角色、祖先及对象归属。MonetServices 的 footer/status/navigation drawable、原生配色字段仍是 legacy 合同。 |
| 头像/通知 | pluginsdk.ui.u.b(ImageView,String,float,boolean) static；ds1.e 构造器/静态 c；NotificationItem.a(Context)、notification.e0.b(tm.a):Notification、NotificationManager.notify 两重载 | SharedAvatarTargets 顺序为通知所有权→替换副本→最终形状；自定义通知的 DEX fallback 仍强制 builder 固定声明，不允许重命名候选偷走共享点。 |
| SNS | SnsInfo/im.t6 模型、protobuf 字段、storage.f2/w5 等响应/持久化；Improve y0/h2/lk4.b/vv5.s0 行对象 | SNS 卡片精确字段 main=e、itemView/m/i/data、lk4.b.d、field_userName 与 adapter/header/position 合同，读取内存序列，不查询 DB；防撤回/伪交互的语义更复杂，legacy 待分批拆解。 |
| 媒体/语音 | MediaBindings versionName，Gallery/AlbumPreview 原生 Intent/回调、记录/文件；录音 dual-anchor→唯一 instance zero-arg long getter；SILK JNI 模块 loader | FakeVoiceDuration 查询锚点方法本身是 stop():boolean，真正修改的是其声明类唯一 long getter。不可把 anchors target 当最终 hook。播放/保存/合并还依赖文件/编解码及异步完成。 |
| DPI/私进程/内核 | Resources/ResourcesImpl getter/update、le5.f/le5.j、AppBrand w9/r0/halfscreen、af.g、n76.l.b():ClassLoader 与 n76.k.a/n76.l.c；Pinus PhysicalDisplayAndroid.getForcedDIPScale():float static | 除宿主 loader 外还有独立 XWeb loader；运行中替换要求重启。不能把 Android 平台签名可用当全部微信 DPI 合同成立；此族不作为首个试点。 |

## 4. 66 项真实定义 → 直接安装消费者与能力需求

安装器路径均相对 `runtime/src/main/java/com/nice/mm/runtime/features/`；“族”是盘点标签，不是假定已实现的 CapabilityKey。`L` 表示未拆解的本功能 legacy 合同，所有行均保留 L，直至实际生产迁移及证据将其缩小。

| # | 真实 ID | RuntimeFeatures 直接安装消费者 | 除 L 外的已识别依赖族 |
| ---: | --- | --- | --- |
| 1 | home_capsule_list | homecapsule.HomeCapsuleFeature.install | 首页绑定/内存分组、布局 |
| 2 | disable_hot_update | hotupdate.DisableHotUpdateFeature.install | 身份/DEX、私进程、补丁调用 |
| 3 | multi_voice_forward | voice.VoiceTransferFeature.install | 多选菜单、目录、语音/发送 |
| 4 | multi_voice_merge | voice.VoiceTransferFeature.install | 多选菜单、目录、语音/编解码 |
| 5 | voice_to_text | voice.VoiceToTextFeature.install | 消息、语音原生转换 |
| 6 | voice_preview | voice.VoicePreviewFeature.install | 聊天菜单、消息/语音文件/播放器 |
| 7 | voice_playback_takeover | voice.VoicePreviewFeature.install | 语音点击/播放/发送 |
| 8 | fake_voice_duration | voice.FakeVoiceDurationFeature.install | 身份/DEX、唯一录音时长 getter |
| 9 | fake_scan_camera | scan.FakeScanCameraFeature.install | 身份/DEX、QBar载荷 |
| 10 | dpi_adjust | dpi.DpiFeature.install | 平台资源、私进程、AppBrand/XWeb loader |
| 11 | half_screen_album | media.HalfScreenAlbumFeature.install | 相册/半屏窗口/回调 |
| 12 | message_menu_grid | menugrid.MessageMenuGridFeature.install | 聊天菜单、原生布局/恢复 |
| 13 | me_entry_visibility | entryvisibility.MeEntryVisibilityFeature.install | lifecycle、ChatFooter、resource/tag |
| 14 | custom_notification | customnotification.CustomNotificationFeature.install | AddMsg、目录、头像/通知、DEX备用 |
| 15 | input_hint | inputhint.InputHintFeature.install | Footer、数据库成功观察、目录 |
| 16 | edit_message | editmsg.EditMessageFeature.install | 聊天菜单、存储消息、DB/账号 |
| 17 | round_avatar | roundavatar.RoundAvatarFeature.install | 头像/通知、DEX备用 |
| 18 | custom_friend_avatar | avatar.CustomAvatarFeature.install | 头像/通知、目录、文件/图形 |
| 19 | message_bubble | bubble.MessageBubbleFeature.install | item绑定、资源/绘制 |
| 20 | home_text_color | homecolor.HomeTextColorFeature.install | 首页/通讯录/Preference绑定、资源 |
| 21 | message_text_color | textcolor.MessageTextColorFeature.install | full/payload绑定、文本资源 |
| 22 | floating_home_bar | floating.FloatingHomeBarFeature.install | 首页导航/滚动/磨砂、图形 |
| 23 | chat_time_style | chattime.ChatTimeStyleFeature.install | item绑定/消息时间 |
| 24 | monet_color | monet.MonetFeature.install | 首页可见性、聊天/全局绘制、资源对象合同 |
| 25 | floating_group_statistics | floating.FloatingGroupStatisticsFeature.install | Footer/layout、目录/群数据 |
| 26 | friend_direct | frienddirect.FriendDirectFeature.install | 目录/群数据、原生表情/相册、发送 |
| 27 | floating_chat_header | floating.FloatingExtensionFeature.installHeader | Footer/layout、原生header/notice对象 |
| 28 | floating_chat_footer | floating.FloatingExtensionFeature.installFooter | Footer构造/layout、背景claim |
| 29 | sns_anti_recall | sns.SnsAntiRecallFeature.install | SNS响应/持久化、DB查询/写 |
| 30 | sns_card | snscard.SnsCardFeature.install | Improve模型/绑定/列表位置 |
| 31 | sns_fake_like | snsfake.SnsFakeFeature.install | SNS转换/存储、SNS菜单、目录 |
| 32 | sns_fake_comment | snsfake.SnsFakeFeature.install | SNS转换/存储、SNS菜单、目录 |
| 33 | sns_fake_forward | snsfake.SnsFakeFeature.install | SNS转换/存储、SNS菜单、媒体 |
| 34 | pinned_groups | groupbar.PinnedGroupFeature.install | 首页导航/touch/lifecycle、DB读/写观察 |
| 35 | home_side_panel | home.HomeSidePanelFeature.install | 首页可见性、目录/发送/图形 |
| 36 | four_page_immersive | home.ImmersiveFeature.install | 首页导航/绑定、Footer/layout/touch、资源claim |
| 37 | home_extension | home.HomeExtensionFeature.install | 首页绑定、目录、媒体/图形 |
| 38 | quick_terminate | terminate.QuickTerminateFeature.install | 加号菜单、原生退出 |
| 39 | quick_settings | terminate.QuickSettingsFeature.install | 加号菜单、设置连接 |
| 40 | game_emoji_result | gameemoji.GameEmojiFeature.install | GAME_EMOJI_SEND、目录/选择UI |
| 41 | chat_toolbar | chattoolbar.ChatToolbarFeature.install | Footer构造/attach、AppPanel对象/原生点击 |
| 42 | message_forward | forward.MessageForwardFeature.install | 聊天/多选/SNS菜单、转发、目录/媒体/发送 |
| 43 | swipe_quote | swipe.SwipeQuoteFeature.install | full绑定、Footer、转发完成、发送 |
| 44 | mention_extension | mention.MentionExtensionFeature.install | GAME_EMOJI_SEND、full绑定、消息/目录/提醒 |
| 45 | anti_recall | antirecall.AntiRecallFeature.install | item绑定、DB update、IEvent self-recall |
| 46 | auto_redpacket | redpacket.core.AutoRedPacketFeature.install | AddMsg、DB/事务、红包scene、目录/回复 |
| 47 | red_packet_details | redpacketdetails.RedPacketDetailsFeature.install | h6 scene、详情对象/资源 |
| 48 | auto_transfer | transfer.AutoTransferFeature.install | AddMsg、汇款scene/账号/回复 |
| 49 | custom_balance | balance.CustomBalanceFeature.install | 钱包余额字段/UI、DEX备用 |
| 50 | quick_read | quickread.QuickReadFeature.install | Launcher触摸/会话未读/目录 |
| 51 | remove_restrictions | restrictions.RemoveRestrictionsFeature.install | 输入/通话/转发、IEvent |
| 52 | new_group_mute | groupmute.NewGroupMuteFeature.install | 联系人同步/群创建、群成员/原生静音 |
| 53 | group_member_history | grouphistory.GroupMemberHistoryFeature.install | 资料Preference、聊天成功观察/导航 |
| 54 | member_title | membertitle.MemberTitleFeature.install | 聊天名称绑定/刷新、DB观察、群目录 |
| 55 | group_nickname_width | nicknamewidth.GroupNicknameWidthFeature.install | 聊天名称 binder、TextView恢复 |
| 56 | group_rename_monitor | grouprename.GroupRenameMonitorFeature.install | DB成功观察、notice URI、目录/发送 |
| 57 | real_name_tail | realtail.GroupRealNameTailFeature.install | 名称绑定、beforetransfer、AddMsg、Pat |
| 58 | group_leave_monitor | groupleave.GroupLeaveMonitorFeature.install | DB/事务、notice URI、AddMsg、目录/发送 |
| 59 | conversation_analysis | conversationanalysis.ConversationAnalysisFeature.install | 聊天菜单、历史消息/目录、统计 |
| 60 | script_plugins | plugin.ScriptPluginFeature.install | AddMsg、菜单、DB/事务 roster、媒体/发送 |
| 61 | profile_extension | profile.ProfileExtensionFeature.install | 资料holder/Preference、beforetransfer、目录 |
| 62 | message_details | message.MessageDetailsFeature.install | 三聊天绑定、touch、消息对象/菜单 |
| 63 | auto_cache | media.AutoCacheFeature.install | AddMsg、媒体原生下载/记录 |
| 64 | auto_original_image | media.AutoOriginalImageFeature.install | 原生相册/原图选项 |
| 65 | auto_merge | media.AutoMergeFeature.install | 原生相册/合并选项 |
| 66 | auto_view_original | media.AutoViewOriginalFeature.install | 媒体查看/下载/图像身份 |

## 5. 真实共享管理器位置与 owner 域

下列文件均位于 `runtime/src/main/java/com/nice/mm/runtime/`。`RuntimeServices.java:166-220` 构建分区与注册器，后续 modify/after 分发选择实际 adapter；通用独占仍跨接口互查。这里列的是受审准入域，不代表所有 owner 在所有配置下都会同时申请所有目标。

| 管理器 | 真实直接 owner 与目标分支 |
| --- | --- |
| SharedChatBindings | message_details(item/full/payload)、message_text_color(full/payload)、message_bubble/chat_time_style/anti_recall(item)、mention_extension/swipe_quote(full)；其通用 chain 被下列专用域复用，不能据 order 中所有名字扩准入。 |
| SharedChatNameBindings | member_title、real_name_tail：b0.p binder/q2.w0；group_nickname_width 仅 binder；后置原生→title→tail→width。 |
| SharedGameEmojiTargets | game_emoji_result、mention_extension；仅 b0.sj 精确完整签名，physical capacity 1。 |
| SharedPaymentMessages | auto_redpacket、auto_transfer、script_plugins、real_name_tail：a2.b/c；auto_cache/custom_notification/group_leave_monitor 仅 b。 |
| SharedDatabaseWrites | auto_redpacket/group_leave_monitor：三写；anti_recall/sns_anti_recall：update；script_plugins roster insert/update；group_rename_monitor insert/update 成功观察；pinned_groups/member_title/input_hint 三写成功观察。 |
| SharedDatabaseQueries | pinned_groups、sns_anti_recall；固定三后端 rawQuery/Factory。 |
| SharedGroupTransactionTargets | auto_redpacket、group_leave_monitor、script_plugins；固定七事务边界，专有日志/状态不共享。 |
| SharedBeforeTransferQueries | profile_extension、real_name_tail；remittance.model.i.H 完成合同。 |
| SharedRedPacketSceneTargets | auto_redpacket、red_packet_details；仅 h6.onGYNetEnd，详情只改 headTitle。 |
| SharedGroupNoticeTargets | group_leave_monitor、group_rename_monitor；LuckyMoneyUriSpanHandler.d(View,pb5.n3,span.z):boolean。 |
| SharedForwardTargets | message_forward、script_plugins、conversation_analysis、edit_message、voice_preview、mention_extension 的聊天菜单；message_menu_grid 仅 create；message_forward/multi_voice_forward/multi_voice_merge 多选；message_forward/三 SNS fake 的 SNS 菜单；message_forward/swipe_quote 完成。 |
| SharedAvatarTargets | round_avatar、custom_friend_avatar、custom_notification；通知 owner 仅 item/builder/notify，不能进入 avatar setter/ctor。 |
| SharedSnsTargets | sns_fake_like、sns_fake_comment、sns_fake_forward；模型转换/序列化、h6回复、f2.x4成功观察。现有若干 accepts 形状检查偏宽，迁移需保留业务完整校验，不据名字自扩签名。 |
| SharedPlusMenuTargets | quick_terminate、quick_settings、script_plugins；hd.d(int):boolean、wg.onItemClick(AdapterView,View,int,long):void。 |
| SharedHomeSurfaceTargets | home_side_panel/four_page_immersive 可见性；monet_color 仅 visibility after；home_capsule_list/home_extension/four_page_immersive 会话 getView；home_text_color o2/contact/preference；immersive 后置 color bindings。 |
| SharedViewGroupTouchTargets | message_details、pinned_groups、four_page_immersive；平台 ViewGroup.dispatchTouchEvent，后两者额外两种会话列表声明。 |
| SharedFloatingTargets | floating_chat_footer/chat_toolbar 两 Footer ctor；header/footer/statistics/immersive/swipe/input_hint/me_entry_visibility/chat_toolbar attach；header/statistics/immersive KeyboardLinearLayout layout；header/footer fitSystemWindows。 |
| SharedEntryLifecycleTargets | me_entry_visibility 修改/后置；four_page_immersive 后置 MoreTabUI created/resume、MainUI resume；pinned_groups 仅 MainUI resume。 |
| SharedHomeBarTargets | floating_home_bar/four_page_immersive 页切换/磨砂；floating_home_bar/pinned_groups 会话滚动。 |
| SharedEventDispatch | anti_recall 修改，remove_restrictions 成功观察；final instance IEvent.e():boolean。 |

共享图之外还存在 Background/Window/Navigation/Subtitle/Avatar/图形所有权与平台专用任务，详见现有对应 host 实现和 Hook 规范；Hook 方法不同并不证明间接互不影响。准入新档案或替换目标后，应覆盖全部直接消费者、A→B/B→A、分别关闭、配置重装、失败回滚与失败清理保留，不能重置 shared tree 来通过。

## 6. 基准身份与缓存缺口

1. `HostEnvironment.capture` 读取 package/versionCode/lastUpdateTime、实际 Application loader、base/split path/size/mtime，最多 32 来源；不含 versionName、来源角色、签名证书、来源 DEX inventory/实际类定义来源证据。记录 loader 对象可避免不同 loader 对象串用，但不是运行中 Tinker 切换通知。
2. `RuntimeServices.initializeHost` 闭包捕获一次 identity，DIRECTORY/DEX 域按需创建，最后租约关闭释放；没有按更新事件重建身份。不要把 immutable snapshot 描述成热补丁监测。
3. `DexLocator` 的正/负缓存基于整份 DexQuery，容量按 descriptorCount+failure entries；单扫描、无等待队列。固定 fast path 先 resolve+shape match，基准未做档案级授权；缓存命中重新 resolve，但不能证明仍是预期代码来源。
4. `ColdStartDexIndex` 只对精确 query 返回五组已核验候选，单base且APK 280614450 字节、15937 ZIP entries、17项DEX size/CRC 全匹配；不相符走 DexKit。对冷索引适用性足够，不等价通用宿主准入；基准未将此 inventory 提升为全功能识别门禁。
5. DexKit 扫描 base/split；不枚举运行中补丁 DEX。反射剔除 base候选在当前loader不存在的旧类，仍无法发现只存在补丁里的新候选。未执行 DEX 完整扫描/真实宿主采证，本轮不能确认补丁行为支持。
6. 既有 HostReflection 按真实 Class 对象缓存、功能代际计费；大量业务独立字段/方法/数值资源常量仍在 host/feature 实现内，未统一绑定 profile/capability/evidence。迁移应保持这些对象只在当前代使用，不将全局字符串 descriptor 缓存替代 Class/loader 身份。

## 7. 首个试点与验证建议

GAME_EMOJI_SEND 应把“精确已识别档案→完整 sj 合同→合法 owner→真实共享分区”连成一条可回归路径：未知3180、字段型伪匹配、静态/返回/参数/声明类/loader不符、缺失及歧义均在 Hook 安装前拒绝。两个 owner 不得只改一边 locator，SharedGameEmojiTargets 的准入也应使用同一个合同来源，避免定位与共享契约漂移。

保持现有 FeatureBudget 与 physical capacity=1；绑定元数据不是新线程/队列/业务缓存。若实现增加了持有或租约，应由实施者给出真实计费依据，盘点不预先放大预算。以真实共享管理器验证游戏外层→艾特内层、宿主至多一次/异常、双向启停、部分失败/卸载失败计费及迟到回调；所用宿主/平台替身和源码合同需明示。

其他 64 项及这两个功能的剩余行为先列为 legacy 待分批迁移。不得因为档案识别成功就把它们标为新版本已验证；“已识别档案”“能力合同已解析”“真实安装器本地回归”“Android/R8”“ART/业务/像素”“长期性能”分别记录。

## 8. 本轮证据和待补项

已读三份必需规范、FeatureDefinitions 全文、RuntimeFeatures 全文、FeatureDefinition/Registry、HostIdentity/Environment/Locators、DexLocator/ColdStartDexIndex、RuntimeServices 注册与20个共享适配器准入，以及上表代表对象合同。没有执行 Gradle/APK、微信操作、提交推送、重置清理；不改生产源码或其他协作者文件。

本轮集合校验：`new FeatureDefinition(...)` 构造 66、`RuntimeFeatures.Map.entry` 键 66 且唯一、文档真实 ID 行 66；missing/extra/duplicate 均为空，检查退出 0。这项检查只验证覆盖与绑定，不证明表中全部宿主依赖已逐签名迁移。

后续矩阵按实际落地接口/档案ID/能力ID更新，并核查文档链接及 `git diff --check`。这些检查不替代 Android/ART/实机验收。
