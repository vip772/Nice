# 群公告与好友直达样式独立审查

基准：`dev@8c155223580112c1f6e41b4ad9673e21436e9885`；本代理开始时工作区干净。2026-12-01。本代理仅独立阅读、核算资源与提供验证方案，没有修改生产文件、根 AGENTS、版本、其他代理夹具，没有运行 Gradle/APK、操作手机、查询远端或提交推送。

结论：当前三份生产差异未发现需要阻止整合的实质缺陷。修复限于已识别公告的背景/外部阴影与好友列表行样式，不需要新增功能、配置、Hook、线程、图片副本或增加资源申报。最终行为及 SDK 检查由主代理按冻结工作树统一执行；本审查不把源码判断记作实机通过。

## 已阅读的规则与实际链路

已阅读现行 [AGENTS](../../../AGENTS.md)、[统一清单](../../UNIFIED_FEATURE_CHECKLIST.md)、[API102 接入](../../FEATURE_ONBOARDING.md)、[Hook 协作](../../HOOK_COMPATIBILITY.md)，以及 HERO/MD3/Nice 技能全文。当前平台为 Nice runtime 原生 View，沿用既有原生主题桥，未把 Compose 带入 runtime。

- 设置页 [FloatingExtensionPage](../../../app/src/main/java/com/nice/mm/ui/FloatingExtensionPage.kt) 分别写入悬浮标题和好友直达的独立开关；[FloatingGroupStatisticsSettings](../../../core/src/main/java/com/nice/mm/core/feature/FloatingGroupStatisticsSettings.java) 的好友开关默认 false，INCLUDE 备份。两项修改不增加配置字段，原有统一配置持久化、宿主通知、HostRuntime/FeatureRegistry 重装链不变。
- [FeatureDefinitions](../../../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java) 中已有 `floating_chat_header`、`floating_group_statistics` 和 `friend_direct` 独立定义；[RuntimeFeatures](../../../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java) 按 ID 绑定真实安装器。
- 公告沿 `FloatingExtensionFeature.installHeader → FloatingHeaderInstaller → FloatingChatHeader`；[HeaderTargets](../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/HeaderTargets.kt) 先解析目标再 own(owner)，安装失败调用 close。已有 3180 Application ClassLoader 的 ChattingUILayout、ChatTipsBarGroup、ChatFooter、布局/动画/adapter 目标不变；本次没有增加修改订阅或共享白名单。
- 好友沿 `FriendDirectFeature → FriendDirectInstaller → FriendDirectRuntime → FriendDirectDialog`；[FriendDirectRuntime](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectRuntime.kt) 独立 own(owner)、DIRECTORY 租约、两个 cache claim、串行任务、精确统计命中载体及 ticket 隔离均未修改。

## 生产差异与关联性

已阅读 [FloatingChatHeader](../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingChatHeader.kt)、[HeaderVisuals](../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/HeaderVisuals.kt) 与 [FriendDirectDialog](../../../runtime/src/main/java/com/nice/mm/runtime/host/frienddirect/FriendDirectDialog.kt) 当前差异及其调用/清理上下文。

### 公告

- 仅识别 `bkd` LinearLayout + `ln` ImageView + `ll` TextView 结构。目标对应 3180 xq/xr 布局；脚本核查原生 id、notify 图标、ColorDrawable/GradientDrawable 来源。图片、文字、点击和其它 widget 不改成新业务。
- 透明公告用已有 `FloatingFooterShadow` 外部阴影，并使 native outline alpha 为零；仍保留轮廓形状、clipToOutline、elevation/translationZ 的原有属性/恢复责任。该 drawable 的 draw 使用 clipOutPath 排除卡片内部，不创建 bitmap、监听、任务或 Hook。
- 非透明已识别公告只规范可读标量的中性色背景，使用现有 Nice/Monet 语义曲面和原 alpha；颜色过滤、tint、自定义非中性色/未知 drawable 不扩展成任意主题覆盖。其它非公告挂件继续原有 applyCardStyle。
- headerVisualSlots 总上限保持 32。普通标题用 layout 身份，公告用承载 View 身份和 notice 标志。透明主标题、分体装饰、公告、Tips 公告及清理失败债共用这个总量，不另建无界公告集合。
- 一体/分体切换调用 `retireHeaderVisual(layout)` 默认不退公告；分体查找额外排除 notice。布局销毁使用 `includeNotices=true`；close 对所有槽逐项隔离释放。原生 overlay.add/remove 失败先标 retiring，清理完成前不删除槽，不能因弱引用回收或调用 dispatch 成功而宣布释放。
- 公告在写 outline/background 前先 reserve；达到第 32 槽时新公告容量拒绝先发生，避免先隐藏平台阴影再因申请失败遗漏恢复。owner.close 会逐项清理遗留槽与 mutation ledger；ledger 未完成时 cleanupComplete 仍为 false。
- 新公告观察复用同 owner 的 MonetSurfaceHandoff 背景观察；不会追加平台 Hook。沉浸透明状态取实际 handoff marker，不按开关猜测；背景用 mutation ledger 交接和比较恢复。

关联回归范围为标题一体/分体、Tips/公告动画、Monet/沉浸背景交接、群统计/好友点击几何与关闭。普通微信挂件外观不变应保留断言。不需要全功能排列组合，也没有理由扩全局缓存或 owner 上限。

### 好友列表

- 每行采用 Theme.cardColor + Role.OUTLINE 的独立圆角描边与原生 Ripple，分隔高度 6dp。每行内容 58dp，加行间距维持既有 64dp 步长；可视窗口仍五行。
- 头像保持 40dp CENTER_CROP，以半径 20dp 的背景 outline 执行圆形 clipToOutline。没有重新解码/复制 bitmap，不依赖其它圆形头像功能开关。
- 行为 horizontal + Gravity.CENTER，昵称改为无 weight 的 WRAP_CONTENT，头像/昵称作为一组居中。昵称按父列表宽度减左右 padding、头像和间距设置 maxWidth；仍单行 END 省略，避免长名字把组推离边界。
- ListView 回收、原 isEnabled/getItem、整行 setOnItemClickListener 和 canUse 校验未变；点击仍调用原 selected(id) → navigate，关闭/dismiss、paging 和 bitmap 回收不变。
- 上限仍三页×32 条文字、八张 96×96 头像、单个 incoming bitmap；真正失败不自动反复请求，排队取消/离屏结果的旧代隔离保持。新增 drawable 和属性属于原有回收行 UI 封套，不增加图片持有或后台并发。

## 当前资源核算

读取 [FeatureBudget](../../../core/src/main/java/com/nice/mm/core/feature/FeatureBudget.java)、[FeatureDefinitions](../../../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java)、[FeatureResourcePlan](../../../core/src/main/java/com/nice/mm/core/feature/FeatureResourcePlan.java) 并通过与当前源码同源的最终 136 生产 classes 调用真实定义核算。

本代理执行：`java -cp /tmp/nice-friend-direct-136-final-sdk /tmp/nice-notice-friend-independent/ReadBudget.java`，退出 0。该命令仅创建 FeatureResourcePlan/读取声明，不安装业务资源。

| 项目 | 当前申报 | 上限/说明 |
| --- | ---: | --- |
| 功能 | 46 | 256 |
| 独占修改 | 443 | 4096；共享物理适配器另有现行分区 |
| 通用句柄 | 1158 | 8192 |
| 转交句柄 | 456 | 8192 |
| observe | 32 | 4096 |
| 任务槽 | 77 | 2048 |
| 缓存条数 | 21873 | 65536 |
| 缓存权重字节 | 571506688 | 571539456 |
| 缓存余量字节 | 32768 | 保持 32KiB |
| 宿主能力租约 | 54 | 1024 |
| after | 235 | 1024 |
| scoped | 4 | 1024 |

`friend_direct` 仍为 `(0,2,2,0,1,2,17825792,1,0,0)`：16MiB SQL/头像互斥工作区 + 1MiB UI/失败恢复。`floating_group_statistics` 仍为 `(0,10,4,0,2,2,17825792,1,2,0)`，不能借其额度支付好友开销。标题仍为 `(8,13,2,0,0,0,0,1,0,0)`，输入框仍为 `(11,16,3,0,0,0,0,1,0,0)`；Monet 仍为 `(31,60,3,0,1,20480,4194304,0,26,0)`。本次前后申报相同。

这些是代码准入权重，不能表述为设备 RAM 测量。标题公告 drawable 共享既有 32 个视觉槽，FriendDirect 描边/裁剪使用原有有界回收行；本次没有新资源种类或扩大真实持有峰值到既有封套之外的证据，故不调整预算。

## SDK 复用核对与适度验证

本代理读过 [check_floating_header](../../../scripts/check_floating_header.py)、[check_friend_direct_runtime](../../../scripts/check_friend_direct_runtime.py)、[check_friend_direct](../../../scripts/check_friend_direct.py)、[check_payment_page_sdk](../../../scripts/check_payment_page_sdk.py) 及其依赖前缀。最终推荐：一轮公告/header `--case all`，一轮好友 runtime（含当前 floating、好友实现及关联共存），主代理项目检查，以及当前三份 Kotlin 的真实 SDK 定向编译。专项已有各自负责人，避免本代理再开 K2/全量 Compose。

- SDK37 实际 jar 为 `/tmp/nice-android37-sdk/android.jar`；默认脚本路径只有 android-36，不能声称默认脚本直接使用 API37。
- 可复用生产依赖为 `/tmp/nice-friend-direct-136-final-sdk`。历史 [result](../friend-direct/final/sdk-final/result.json) 记载 Kotlin/Java returncode=0、880 生产输入、80 依赖、无输入漂移、无重复 class；范围为所有 app/runtime/core/script-engine Java 符号和 Kotlin，含 API102/Compose。
- 本代理对历史 [inputs](../friend-direct/final/sdk-final/inputs.json) 的 880 条逐项核对当前内容，缺失 0；只有本次三份 Kotlin 不同，877 份未改依赖源码相同。因此可以用 final SDK 加 -Xfriend-paths，仅重新编译三个改动 Kotlin，不需重编 app Compose。
- 历史 [dependencies](../friend-direct/final/sdk-final/dependencies.json) 实有 81 个 manifest 条目：80 个依赖文件 + 1 个 Compose BOM pom。本代理对 `/tmp/nice-homebar-sdk-deps/<path>` 全部文件核对 SHA256 和字节数：81/81 一致，缺失 0、变化 0。详见[独立依赖核对](independent/dependencies-verification.json)。历史编译器在该 Maven 缓存中为 Kotlin 2.4.20，不应把 `/tmp/pl-kotlin-libs` 的 2.4.0 推断成同版本。
- classes 目录来源是历史最终编译产物和 source manifest 记录；本代理未重新全量构建，也未逐个反编译证明 class 与源码的语义等价。源码/依赖同源核对只支持复用未改依赖，不能代替重新编译本次三个 Kotlin 或证明 Android/R8/ART。
- 本代理提供 `/tmp/nice-notice-friend-independent/notice_friend_targeted_sdk.py` 作为最窄三文件 runner。首次主代理执行在 compiler 启动时因混合 `/tmp/pl-kotlin-libs/*.jar` 把旧 stdlib 排在前面，出现 `NoSuchMethodError(FunctionReferenceImpl)`；尚未进入生产编译。失败目录 `/tmp/nice-notice-friend-targeted-final` 保留。主代理接管 runner 并改用明确同源 Kotlin2.4.20 依赖，另用 fresh 输出目录执行；本代理不并发改写或运行该 runner。此环境失败不能记作生产编译错误，也不能删除或抹成首轮成功。

主代理已回报项目检查退出 0；最终 SDK/header/runtime 成功、旧版失败对照及命令/返回码由主代理交付记录汇总。本代理没有重复执行这些昂贵专项，报告未将它们计为本代理实测。

## 待验收与交付边界

真实 Android/R8、ART、公告是否仍有灰底/覆盖、主题切换首帧、好友描边/圆形/居中像素、大字体/窄屏/横竖屏、长名省略和滚动点击、真实头像网络及私聊跳转、长期内存/GC/帧耗时仍待设备验收。用户截图只证明旧外观异常，不能唯一证明全部灰色来自某一 drawable 或底层渲染路径。

本代理源码审查无实质阻塞，预算不变；不把局部 JVM/SDK 结果写成全项目或实机完全修复。主代理统一负责最终证据归档与 Git 交付。

2026-12-01 收尾复核：已只读核对公告最后增量，透明 group/hyi/已识别 wrapper 沿原 mutation ledger 交接；当前未发现实质整合阻塞。
隐藏、公告行移除、承载迁移由既有 reconciliation 退役 notice 并恢复本代 projection，清理失败仍保留槽；动画命中既有槽直接更新，32 槽及原生点击/裁剪/Z 不扩改。
此次仅补源码结论，没有重新核预算/依赖、添加测试或启动编译；最终公告专项、SDK 和设备像素边界仍由主代理汇总。
