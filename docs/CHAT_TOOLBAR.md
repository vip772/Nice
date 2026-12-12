> **2026-12-12 与悬浮输入框合框（1.0.139／148）**：在已核实的 `t8` 布局内按 `bl8` 识别输入容器，不随聊天面板子项移位改变。两功能单独开关保持，详见[本轮审查](evidence/composer-chrome-20261212/REVIEW.md)。

> **2026-12-07 同版本恢复续修（1.0.139／148）**：补原生 `L0`（doResume）成功后的当前聊天子树恢复、`ChatFooter.onAttachedToWindow()`成功观察，以及同一owned root被移除后的重挂；保留原构造器／Activity恢复、16项原生动作和快捷回复链。预算仅按两新增观察增2句柄／2资源槽，缓存与任务不扩。最终编译、三条旧负例及新版各20轮、可见性／线程／暂停操作守卫和共享验证见[本轮审查](evidence/toolbar-recycle-20261206/REVIEW.md)。源码缺口已修正，用户所报延迟／消失尚无新版实机验收。

## 2026-12-07 用户验收确认
用户明确反馈“工具栏验收成功”，登记为当前工具栏基本实机成功。未随反馈提供APK身份、完整工具矩阵或量化性能数据，不扩为Android/R8、所有业务组合、长期性能或本轮公告／播放器通过；历史验证记录保留其发生时状态。本轮不改工具栏生产源码，参见[本次交付记录](evidence/notice-player-20261207/REVIEW.md)。


# 聊天工具栏

## 实现与验证状态

Nice 已接入聊天工具栏的设置、目录、运行时安装器、原生工具分发、快捷回复胶囊和两个绘制／定位 helper。入口为「黑科技 → 聊天工具栏」，功能 ID 为 `chat_toolbar`，默认关闭，限定微信主进程 `com.tencent.mm`、versionCode `3180`；提示定位另外检查 versionName `8.0.78`。

整合后项目检查、回复桥修复复验、[完整 SDK r2](<evidence/chat-toolbar/full-sdk-r2/validation.json>)和最终工作树项目检查均已真实退出 0；最终项目检查结果见[此处](<evidence/chat-toolbar/integration-validation/project-final-result.json>)。完整 SDK 使用实际 Android SDK37／API102／Compose 编译器，覆盖 app／runtime／core／script-engine 全量973个输入，changed=0；Kotlin／Java 均 exit 0，编译内容目标验证通过。SDK r1 的真实 exit 1 和回复桥 r1 在途失败原件保留，修复后的 r2 均已通过相应验证。当前证据不含 Gradle、APK/R8、ART、真实布局、业务点击、消息发送或性能验收，详见[审查与结果表](<evidence/chat-toolbar/REVIEW.md>)。

基于同一完整 SDK 的[标准 actions](<evidence/chat-toolbar/standard-actions-sdk-r2/command-result.json>)最终退出0，共3666断言；[floating install](<evidence/chat-toolbar/floating-install-sdk-r2/command-result.json>)的安装／恢复／绘制命令／阴影套件也退出0，含80轮启停、68处安装失败、207项恢复及80个recovery场景。两者的 Android／宿主／API102 方法体为显式 JVM 替身，真实像素和 ART 仍待验收。

旧后台运行 `bash-3883aa514859487c` 最终退出状态为 unknown，stdout／日志均为0B且无 receipt；整合协调方确认已无在跑进程。该次运行不计失败或通过，与有完整 receipt 的 r2 结果分开记录。

来源为只读 `/root/pl` 的 `dev`、`678d1bf887926c077eceacdd17f0989f3bd402dc`（`v11.3.8`）。Nice 从 `60d7e084e620b38127dabd8a803bac61a9be9de4` 开始移植，随后保留全部工具栏改动并快进整合至 `b2fc6f5459ba33782fd210365ef9b3f1be41c8e9`，同时保留远端模拟相机扫码及资料实名缓存修复。整合备份位于[备份目录](</storage/emulated/0/1修复中/chat-toolbar-20261205-integration>)。

## 功能与设置

工具栏位于聊天输入区上方，按当前会话微信“+”面板动态显示可识别的工具。三种显示模式为 `both`（图标和文字，默认）、`icon`（仅图标）和 `text`（仅文字）。工具顺序、逐项开关和快捷回复编辑分别在设置子页管理；保存一次发布四个配置字段，取消退出不发布，重置修改草稿后仍需保存。

默认顺序和原生识别映射如下，只有快捷回复默认关闭，其余项目默认启用：

| ID | 名称 | 原生识别／动作 |
| --- | --- | --- |
| `quick_reply` | 快捷回复 | 自有回复胶囊 → Nice 公共文本发送链。 |
| `album` | 相册 | `panel_icon_pic`，原生点击。 |
| `system_camera` | 系统拍摄 | 相册项的原生长按 listener。 |
| `camera` | 拍摄 | `panel_icon_camera`，原生点击。 |
| `video_call` | 视频通话 | `panel_icon_voip`，原生点击。 |
| `voice_call` | 语音通话 | `panel_icon_multitalk`／`panel_icon_voipvoice`，标题兼容“多人通话”。 |
| `location` | 位置 | `panel_icon_location`，原生点击。 |
| `red_packet` | 红包 | `panel_icon_luckymoney`，原生点击。 |
| `gift` | 礼物 | `icons_filled_gift_chatting`，原生点击。 |
| `transfer` | 转账 | `panel_icon_transfer`，原生点击。 |
| `voice_input` | 语音输入 | `panel_icon_voiceinput`，原生点击。 |
| `favorite` | 收藏 | `panel_icon_fav`，原生点击。 |
| `solitaire` | 接龙 | `icons_outlined_continued_form`，原生点击。 |
| `contact_card` | 个人名片 | `panel_icon_friendcard`，原生点击。 |
| `file` | 文件 | `panel_icon_file_explorer`，原生点击。 |
| `music` | 音乐 | `icon_music_filled`，原生点击。 |

资源名识别优先，宿主文字标题回退。每个 AppPanel 独立保存捕获到的原生 Grid listener；点击时重新取得当前 Adapter、项目 View 和 `adapter.getItemId(position)`，调用捕获的 click／long-click listener。Adapter 或 listener 换代本身不吞掉用户点击，也不安排业务重放。系统拍摄只在相册长按 listener 存在时显示。

来源设置库为 `Hchat_chat_toolbar_config`；Nice 通过[设置模型](<../core/src/main/java/com/nice/mm/core/feature/ChatToolbarSettings.java>)映射到统一 Schema：

| 来源字段 | Nice key | 默认值／备份 |
| --- | --- | --- |
| `enable` | `chat_toolbar.enabled` | `false`，INCLUDE。 |
| `display_mode` | `chat_toolbar.display_mode` | `both`，INCLUDE。 |
| `items` | `chat_toolbar.items` | 存储默认 `[]`，读取补齐16项；INCLUDE。 |
| `quick_replies` | `chat_toolbar.quick_replies` | `[]`，INCLUDE。 |

项目重复 ID 取首次项，未知 ID 忽略，缺项按默认顺序追加。回复读取保留历史重复项及索引；保存时 trim、滤空并按首次顺序去重。Nice 对 items JSON 限4KiB，对回复限256条／JSON 512KiB／单条32768 UTF-16 code units；损坏 JSON 被 Schema 拒绝。来源损坏配置会回落默认项／空回复，且未声明上述容量限制，这是移植时明确保留的目标约束。设置页会捕获超限编码异常并保留可编辑草稿，显示错误且禁止保存。

## Nice 接入与主题

| 职责 | 实现 |
| --- | --- |
| 目录、搜索、版本和预算 | [FeatureDefinitions](<../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java>)，分类 `ADVANCED`。 |
| 安装与热配置 | [RuntimeFeatures](<../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java>) → [ChatToolbarFeature](<../runtime/src/main/java/com/nice/mm/runtime/features/chattoolbar/ChatToolbarFeature.kt>) → [ChatToolbarRuntime](<../runtime/src/main/java/com/nice/mm/runtime/host/chattoolbar/ChatToolbarRuntime.kt>)；[HostRuntime](<../runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java>)转发配置。 |
| 设置与导航 | [ChatToolbarPage](<../app/src/main/java/com/nice/mm/ui/ChatToolbarPage.kt>)，路由 `chat-toolbar`、`chat-toolbar/items`、`chat-toolbar/quick-replies`。 |
| 回复胶囊 | [ChatToolbarChoiceActivity](<../app/src/main/java/com/nice/mm/ChatToolbarChoiceActivity.kt>)复用[CapsuleChoices](<../app/src/main/java/com/nice/mm/ui/choice/CapsuleChoices.kt>)、[CapsuleChoiceOverlay](<../app/src/main/java/com/nice/mm/ui/choice/CapsuleChoiceOverlay.kt>)与[HostSession](<../app/src/main/java/com/nice/mm/HostSession.java>)。 |
| 图标与提示定位 | [ChatToolbarGlyph](<../runtime/src/main/java/com/nice/mm/runtime/host/chattoolbar/ChatToolbarGlyph.kt>)、[ChatToolbarNewMessagePosition](<../runtime/src/main/java/com/nice/mm/runtime/host/chattoolbar/ChatToolbarNewMessagePosition.kt>)。 |

设置使用 Nice 现有 Material 主题和选择组件。宿主按钮使用 Nice Monet 色彩，回退到来源明暗颜色；图标保留16项24单位 Path、1.7单位圆头／圆角描边，放入22dp容器。Paint／Path 在构造时建立，`draw()` 不重建路径；纯文字模式不构造图标。源码和 JVM 绘制命令不能证明真实像素一致。

## 宿主目标签名与 DEX

3180 只接入两条已审查的 ChatFooter 构造器，通过 FeatureContext／API102 在原生构造成功后附着自有 root：

```text
com.tencent.mm.pluginsdk.ui.chat.ChatFooter.<init>(android.content.Context,android.util.AttributeSet):void
com.tencent.mm.pluginsdk.ui.chat.ChatFooter.<init>(android.content.Context,android.util.AttributeSet,int):void
```

来源枚举全部 declared constructors；Nice 限定上述两条，并以当前宿主 ClassLoader 解析。静态依据为[3180声明快照](<evidence/home-side/immersive-install/host-3180-declarations.json#L1402>)和[原生合同](<evidence/floating-extension/device-repair-20261125/native-contracts.json#L688>)；快照不构成当前进程 ART 安装证明。测试中的 Context-only 构造器是拒绝未审查重载的用例。

AppPanel 两个目标准备在 worker 上，通过现有 DEX capability 各执行一次 `DexQuery.exactMethods`／`locateAll`，再用来源谓词过滤并要求唯一。复用统一 DEX 缓存，不新增全局 miss 缓存或私有方法缓存。

| 目标 | 字符串锚点 | 完整候选形状／用途 |
| --- | --- | --- |
| 初始化 | `MicroMsg.AppPanel`、`initAppGrid()` | 声明类精确为 `com.tencent.mm.pluginsdk.ui.chat.AppPanel`；非抽象、返回 `void`；实例 `()V` 或静态 `(AppPanel)V`。一个修改 Hook，原生调用一次；之前准备测量，成功返回后安排快照。 |
| 测量 | `MicroMsg.AppPanel`、`onMeasure width: %d, heigth:%d, isMeasured:%b, gridWidth:%d, gridHeight:%d` | 声明类名前缀 `com.tencent.mm.pluginsdk.ui.chat`；非抽象、返回 `void`；实例 `(int,int)V` 或静态 `(AppPanel,int,int)V`。主动调用，不另装 Hook。 |

确切混淆 descriptor 尚无当前 DEX 锚点关联回读；已有 `AppPanel.f(AppPanel):void` 声明不足以认定初始化目标。`init_app_grid` 是来源缓存槽名，不能当作锚点。测量保留来源容器高度减22dp规则，取不到高度时以竖屏215dp／横屏158dp回退。

另外以只读 after 观察 `com.tencent.mm.ui.chatting.ChattingUIFragment.a1():void`、`c1():void`，用于使已离开的会话结果失效；不会修改宿主参数、结果或异常。

## 快捷回复链

工具栏先验证 footer 附着、当前 Activity 和非空 talker，再在统一 worker 取得账号及数据库身份。Nice Activity 只接收最多512KiB的 UTF-8 JSON，通过 HostSession 绑定宿主，展示现有胶囊，回传一个索引；回复文本不随结果回传，读取保留历史重复项的索引。取消、宿主死亡和迟到 dismiss handshake 均走显式取消路径。

选择器会暂停微信。runtime 保留结果，等原宿主恢复后重新验证代际、配置 revision、聊天会话、footer、talker、账号与数据库，随后通过已有[PaymentTextSender](<../runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentTextSender.java>)公共文本发送链分发。唯一在途 Work 保留不含回复正文的弱 UI／会话来源到 worker 实际退出，使同一会话的迟到 `a1/c1` 不误取消排队发送；真实换会话仍失效。原生发送已可能提交后发生异常时，不自动重放。该修复的[r2实际复验](<evidence/chat-toolbar/owner-reply-fix-r2/results.json>)已退出 0：replies 为1661断言／40轮 result-resume 双序，inflight 为66断言，覆盖同会话迟到转换发送一次、换 target 拒绝、旧 target／重复索引不重放及 dismiss 失败保留计费重试；执行使用显式 JVM 平台替身。

## 生命周期、定位和共存

来源存在框架全局开关（默认 true）和用户 `enable`（默认 false）。Nice 保留一个用户开关，由[FeatureDefinition](<../core/src/main/java/com/nice/mm/core/feature/FeatureDefinition.java>)始终安装基础 owner，[FeatureRegistry](<../core/src/main/java/com/nice/mm/core/feature/FeatureRegistry.java>)将四项配置作为热更新，不因用户开关切换销毁整代。关闭时隐藏 root、清空按钮及面板快照，停止业务采集；基础构造 Hook、已装初始化 Hook 和提示定位保留至 Feature 销毁。未曾启用时不查询 AppPanel DEX；已装初始化 Hook 关闭后直接走原生。

footer detach 暂停对应 binding：关闭定位、取消面板任务并清空按钮，保留原生父节点中的 root 与 attach listener，供同 Activity 缓存页面直接重挂。Activity destroy 或整代关闭才完整退役。失败退役占用原来的32槽上限，保留清理债并允许重试。整代关闭先失效 gate、取消工作，再逐项释放；主线程清理只有一个 keyed 槽，重复 close 不叠加排队。取消 Future 不等于 worker 已退出。

定位 helper 的签名为：

```kotlin
ChatToolbarNewMessagePosition(
    footer: ViewGroup,
    toolbar: View,
    isActive: () -> Boolean = { true },
    onError: (Throwable) -> Unit,
)
```

`onError` 仍支持尾随 lambda。runtime 传入 `active() && !binding.retiring`；失效代 attach／pre-draw 不写位移，失效后 close 仍可恢复。仅接受 `ChattingUILayout` 中同级 `ChattingContent`（`bki`），输入行 `ssr`，提示 `bm4`／`bm2`，祖先最多24层。只处理可见、有效尺寸、bottom-gravity 的直接子项；工具栏显示时锚定其顶部，隐藏时锚定输入行：

```text
safeBottom = min(anchorTop, footerTop, contentBottom) - 8dp
```

只修改并恢复仍由本 helper 拥有的 `translationY`，尊重宿主后写；不重挂提示，不改 LayoutParams、margin、Z 或触摸回调。observer 卸载失败与单个 chip 恢复失败互不阻断，失败资源保留并聚合抛错，后续 close 重试。

[SharedFloatingTargets](<../runtime/src/main/java/com/nice/mm/runtime/SharedFloatingTargets.java>)将两条精确构造器交给 `floating_chat_footer`／`chat_toolbar` 共享，排序为1／3，保留 footer 外层、toolbar 内层及原生构造一次。共享容量为5（原有3方法和2构造器）；其他 owner 和重载不扩大。Monet、输入区 underlay、浮窗标题／输入框等继续持有各自目标和资源。

[SwipeRepeatPresentation](<../runtime/src/main/java/com/nice/mm/runtime/host/swipe/SwipeRepeatPresentation.kt>)保留 Nice 的可见 ChatFooter 锚点和100dp间距。来源优先查 `Hchat:ChatToolbar` tag；Nice root 为 Footer 子视图，Footer 顶部在其上方，但真实布局仍需验证。此为呈现锚点差异，没有新增 Swipe Hook、依赖或预算，也未宣称像素一致。

## 当前恢复事件

新增两条均通过FeatureContext在原生成功后观察：

```text
com.tencent.mm.ui.chatting.ChattingUIFragment.L0():void
com.tencent.mm.pluginsdk.ui.chat.ChatFooter.onAttachedToWindow():void
```

3180的a1是onEnterBegin，可能早于缓存内容可见；仅保留其原回复失效职责，不用其代替恢复。L0中通过预解析getContentView()读取当前root；仅主线程、有效代、附着可见子树进入既有1024节点／32binding边界，隐藏、脱离、列表分支剪枝。恢复不会写resumed身份；点击仍要求本Activity已resume。关闭仍保留基础owner但停止工具栏业务，无新轮询、定时循环、网络、线程或配置。原有有界网格watchdog保持而非新增延时重刷。

## 资源声明

工具栏的[FeatureBudget](<../core/src/main/java/com/nice/mm/core/feature/FeatureBudget.java>)为 `(1,10,3,0,1,1,8388608,2,4,0)`，依次对应 modifyingTargets、handles、ownedHandles、observations、taskSlots、cacheEntries、cacheBytes、capabilityLeases、afterTargets、scopedTargets。独占修改目标为 AppPanel 初始化；两条构造器记入共享 adapter。DEX 与账号目录 capability 延迟获取，一个共享 worker 任务槽，无专用线程池或业务网络实现。

8MiB 是一个缓存条目的准入权重，对配置／解析回复、有限 View／listener 台账、任务元数据和清理债统一记账；它不是实测 RAM，也不能精确约束 native listener 间接引用的宿主对象图。主要逻辑上限为：32 binding、32 panel，每 panel 最多16个去重 NativeTool（合计512，256是一次扫描项目数）；每 binding 最多16个按钮子树，重建及失败清理沿用同一32槽，不能把512个按钮根当作总 View 数；104个可替换更新 callback、独立 cleanup 1槽、Work 1个；32种 Drawable 类型×64个 Field 引用。

可算字符串部分：单份原始 JSON 不超过512KiB UTF-8，raw 与 parsed 的 Java UTF-16 payload 合计保守约2MiB；configure 当前值与排队 next 两份约4MiB字符串 payload，另计 List／对象开销。一个 request 可引用旧列表（共享引用，不深拷贝），选择器启动还可短暂并存最多512KiB的 ByteArray／Intent。这些公式没有计量 Android View、Drawable、listener 间接宿主图或真实堆峰值，不能据此宣称8MiB已证明容量充分。

整合后的[项目输出](<evidence/chat-toolbar/integration-validation/project.log#L19>)记录54定义，缓存声明 `667844608 / 667877376` 字节，余32768字节；其余全局计数见审查表。这些是资源准入声明与 JVM 检查结果，真实 Android 资源峰值及长期性能仍待验收。

当前63定义的预算与生成分区以[本轮前后表](evidence/toolbar-recycle-20261206/REVIEW.md#预算与所有权)为准；上述54定义的整合总额保留历史。当前resourceLimit为12，完整启用含1初始化独占＋2构造共享订阅＋4after＋3owned共10通用，另计1缓存与1任务资源槽。
