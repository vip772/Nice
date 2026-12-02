# 好友直达：微信原生表情、相册与自适应窗口

日期：2026-12-02。版本保持 **1.0.136（145）**，适配微信 **8.0.78（3180）主进程**。本轮从 `dev@a5ddb2811485c5a30721d019509b88add3836af0` 继续，沿用用户已授权的四代理分工与最终统一中文提交推送；不运行 Gradle、不构建 APK、不操作手机或微信、不追踪 CI，`pl` 只读。

## 用户要求与实现范围

- 原图片、视频入口合并为一个“相册”按钮；另一个按钮为“表情”。
- 表情使用独立构造的微信 `SmileyPanelImpl`，包含其原生文字表情、自定义表情、搜索及商店入口；不借用群聊 `ChatFooter` 或其发送回调。
- 相册直接打开微信 `GalleryEntryUI → AlbumPreviewUI`，单选图片或视频，返回原快捷回复草稿；选中不自动发送。
- 回复窗高度使用 `WRAP_CONTENT`，按内容伸缩；主体内容有界滚动，发送／取消操作栏固定。原生表情槽常规目标 260dp，按当前可用内容高度收缩；短窗口不再因前序标题、编辑框高度而把表情槽压成零。
- 固定好友收件人、原群页及名单、成员区域进私聊、发送失败保留草稿与附件、已提交文字去重继续保留。

UI 的 API、测量边界和定向编译见[窗口记录](../quick-reply-20261202/UI.md)；表情精确原生合同及来源定位见[表情记录](EMOJI.md)。此前 12 项文字表情、独立 Nice 媒体 Activity 与系统文件选择器属于[上轮实现](../quick-reply-20261202/REVIEW.md)，不能充作本轮原生面板的验证。

## 原生相册与运行时代际

`query_source_type=7`、`query_media_type=3`、`selection_confirm_mode="tap"`、`max_select_count=1`、`key_can_select_video_and_pic=true` 组成只返回本地路径的混合单选入口。不设置原生聊天的 FromUser／ToUser／album session 参数，不调用其发送流程；没有静默退回系统文件选择器的分支。

使用 `MMFragmentActivity` 的 `yc` **列表订阅**接收独立请求码，不覆盖原生单回调槽或其他订阅。退出列表迭代后，才通过已有受管理主队列注销本订阅并交付结果；取消、异常与关闭仍由当前 Runtime 聚合持有，清理失败不能提前记为完成。每次请求携带独立 token；只有包名、精确 Gallery／Album 类及 token 同时匹配的 Activity 属于本次选择，其他页面不会因此被冒认为原群页。

`HostRecoverySignals` 会记录同进程相册 Activity 的 resume。Runtime 在选择期间保留原 host、名单 ticket、回复 operation、固定收件人以及账号／数据库身份，只移除原聊天窗口上的统计点击载体。回原 host 且原群统计载体重新有效后才恢复工作。原生结果与 host resume 的两种顺序均须验证；返回后发起新的工具选择、发送、移除或关闭会取消旧请求，迟到回调不得覆盖新状态。

主线程只解析路径与媒体类型；打开文件描述符、读取、复制、数据库检查和发送复用原来的唯一受管理工作线程。所选源文件不由本功能删除，工作线程复制到既有私有输入目录后才形成附件；复制失败保留先前附件和草稿。

## 表情提交与重试

独立 `ContextWrapper(activity)` 避免构造时自动附着 FragmentActivity 生命周期，显隐、搜索窗口及销毁由本功能管理。隐藏顺序先关闭 Runtime 与适配器事件门禁，再移除 View。迟到、隐藏、失效或非主线程的原生选择／文本事件不修改草稿。原生 Send 隐藏，`k0.d()` 不转发；用户仍须点击 Nice 的“发送”。

自定义表情保留完整原生 `IEmojiInfo`，显式发送时由原工作线程向固定好友调用已核实入口。只有基线之后精确匹配收件人、type 47 与 MD5 的一条新本地记录，才确认本地提交。原生 void 调用返回本身不算成功；一次原生尝试后的同一选择，重试只核验保留的检查点，不再次调用原生发送。需要再次发送时由用户重新选择。该证据与原视频本地消息 ID 检查均不等同服务器送达。

## 所有权与资源

无新增 Hook、配置键、备份字段或后台线程。FeatureBudget 仍为 `(0,5,5,0,1,2,17MiB,1,0,0)`：五份 owned 为 DIRECTORY、Runtime、ReplySender、VideoSender 和视频主队列；缓存 wrapper 与首次 submit 后的 TaskOwner 计入 session，峰值七槽。原生 Emoji 与 Album 由 Runtime 内部聚合清理，没有新增 `feature.own` 句柄。

Runtime 的受管理普通主回调容量从 1 改为 2（worker result 与 Album 延后交付各一键），加独立 cleanup 回调，局部主回调预算从 2 改为 **3**。这项实际增量不能表述为所有资源完全无变更；它不增加 FeatureContext 的后台 task slot 或全局缓存声明。关闭后等待运行中任务实际退出与原生订阅／面板清理完成，失败资源继续计费。

两份缓存准入权重仍为 16MiB 串行工作区及 1MiB UI／恢复账本；全局声明 **577798144／577830912 B**，余 **32768 B**。这些是准入权重，**不是 RAM、原生面板内存或性能实测**。微信原生图库、表情加载与服务仍可能执行自己的工作，不能称零工作或无开销。

媒体输入目录沿用 **64 个文件／256MiB**，单图 ≤32MiB、视频 ≤100MiB 且 ≤10 分钟。仅未交给原生的本功能副本可以在移除、退役时删除；原生可能继续读取的交接文件保留，不因 UI 关闭、功能停止或进程重启按猜测 TTL 删除。

## 本地验证状态与证据边界

- 本轮原生表情专项退出 0：当前适配器与实际 Nice Store、HostDirectory、HostEnvironment、MessageStorage 在 3180／Android 明确替身和生产 FeatureContext 生命周期上执行 **170 项断言／16 个场景**。Kotlin／Java／平台依赖结果复用前核对对应生产输入和 177 份共享 platform fixture 未变化，修正后仅重编 driver。首次 driver 因 Theme 替身不稳定而失败，初次结果保留，不计为通过；具体覆盖及日志见[表情记录](EMOJI.md)。
- 本轮 UI 定向回归 `/tmp/nice-friend-direct-ui-final2-20261202` 的 Kotlin、Java、平台替身、测试编译及 runtime 五阶段退出 0，输出 `PASS current roster/reply UI only; JVM boundaries only`。短窗测量最终断言由本轮 Runtime 脚本继续补齐。原 UI 替身缺口与“取消选择恢复”断言失败保留为中间失败，没有覆盖原日志。
- 项目检查 `python3 scripts/check_project.py` 已退出 0，记录于 `/tmp/nice-friend-direct-native-project-20261202-sb_ndtd1/result.json`；它先于最终 Runtime fixture 迁移完成，不替代新 Runtime 组合回归。
- 最终全量工作树 SDK 检查退出 **0**：`python3 scripts/check_home_bar_ui.py --report-dir /tmp/nice-friend-direct-native-panels-sdk-final-r3-20261202 --classes-dir /tmp/nice-friend-direct-native-panels-sdk-final-r3-20261202/sdk`。Kotlin／Java 均为 0，内容目标核对通过，80 个 Android／Compose/JVM 依赖、无重复类；覆盖当前 app/runtime/core/script-engine 的 **904 个生产源码输入**，编译过程 `changed_inputs=[]`。使用 Android SDK37、libxposed API102 与真实 Compose 编译器；不运行 Gradle／APK。
- 完整 Runtime 组合最终使用新目录 `/tmp/nice-friend-direct-native-runtime-20261202-4`：`python3 scripts/check_friend_direct_runtime.py --sdk /tmp/nice-friend-direct-native-panels-sdk-final-r2-20261202/sdk --work /tmp/nice-friend-direct-native-runtime-20261202-4`。Kotlin、Java、Android／3180 平台夹具、测试入口和行为执行五阶段全退出 **0**，共 **12,380 项断言／240 次共存循环**，175 个验证输入 `changed_inputs=[]`，没有替换 Nice 生产类。完整 `result.json`、输入快照与阶段日志留在该目录；运行的 Runtime SHA-256 为 `3c49e18c6fa8bff5dc3fb16077896834fbe07f7b32a89301c69a598962ec277a`，driver SHA-256 为 `ecd5788a6870f454947db298fd8a784aacd6647f32f4b12d5d8bfde2b572d948`。此运行的 base SDK 为 r2；脚本将当前友聊／回复／浮窗生产源码重新编入 overlay，因此包括最后的 operation 守卫。r3 则单独完成了最新 904 个生产输入的全量 SDK 编译。
- Runtime 覆盖包含：真实 `onMeasure` 的常规 260dp、短窗正高度、前序内容过高不压零及槽位 GONE 回缩；相册 `yc` 列表真实迭代、原生单回调槽和第三方监听身份保留、延后注销避免并发修改、逐请求 code／nonce、重复和格式不合法结果、队列拒绝重试与关闭态 cleanup-only；host-first 及 result-first 返回、账号身份变化、固定收件人和不自动发送；取消注销失败后先令旧 Reply operation 失效，迟到 A 结果经重试注销后不交付／不改草稿，再开表情及新请求仍隔离；图片／视频准备失败时保留草稿与原附件、Sender 70 次 copy/delete、64 件准入／第 65 件拒绝及 FD 关闭；文字已提交后重试不重复；同时保留原好友名单、触摸、分页、回收、worker debt 和双向启停回归。work2 的初始失败源于 Android `WindowManager` fixture 类型不一致，失败日志保留；修正为 system interface 与真实 Insets 返回类型后行为通过，修复前通过的 12,379／240 中间回执不替代最终 work4。

实现层在“选择新表情”前先递增 `Reply.operation` 再尝试撤销旧相册监听，因此即使解绑失败并保留清理债，旧回调也无法命中新操作。资源审查确认表情／相册各自只持有一个面板／请求和有界当前选择／结果；没有新 Hook、FeatureContext owned、worker 或独立线程；好友直达五份 owned、单一 worker slot、17MiB 缓存声明保持，普通主回调 2 加 cleanup 1，局部上限 2→3 已在上文说明。17MiB／全局 **577798144／577830912 B** 是准入权重，余 32768 B；不包含可实测的原生面板图片峰值估算，也不是 RAM、GC 或流畅度实测。长期内存、GC 和流畅度仍需实机计量。
用户提供的历史反编译资料用于静态核对方法体；本轮没有证明解包与当前手机安装 APK 完整字节一致。Android/R8、ART、真实图库与表情内容、搜索和商店窗口、真实发送／服务器送达、像素与触摸、键盘避让、横竖屏／大字体及至少 60 分钟同条件性能，均需后续设备验收。不得将 JVM／SDK 替身通过写成实机成功。
