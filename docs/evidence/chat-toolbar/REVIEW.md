# 聊天工具栏移植审查与证据

## 交付基准

来源为只读 `/root/pl`，`dev`／`678d1bf887926c077eceacdd17f0989f3bd402dc`（`v11.3.8`），审查前后工作区干净。Nice 当前基准为 `dev`／`b2fc6f5459ba33782fd210365ef9b3f1be41c8e9`：保留工具栏改动后整合远端模拟相机扫码和资料实名缓存修复。备份保留在[整合备份目录](</storage/emulated/0/1修复中/chat-toolbar-20261205-integration>)。

功能已完成源码接入：设置与统一备份、黑科技目录／搜索／已开启目录、安装器、API102 运行时、16项工具、原生回调、回复胶囊、图标和提示定位。配置字段、完整目标签名、呈现差异和生命周期见[功能说明](<../../CHAT_TOOLBAR.md>)。本记录区分源码事实、已执行回归和仍待验收的平台行为。

## 来源合同与 Nice 适配

源依据为[Feature](</root/pl/app/src/main/java/t/mma/hooks/items/chattoolbar/ChatToolbarFeature.kt>)、[Runtime](</root/pl/app/src/main/java/t/mma/hooks/items/chattoolbar/ChatToolbarRuntime.kt>)、[Settings](</root/pl/app/src/main/java/t/mma/hooks/items/chattoolbar/ChatToolbarSettings.kt>)、[设置页面](</root/pl/app/src/main/java/t/mma/ui/miuix/ChatToolbarMiuixPage.kt>)、[图标](</root/pl/app/src/main/java/t/mma/hooks/items/chattoolbar/ChatToolbarGlyph.kt>)和[提示定位](</root/pl/app/src/main/java/t/mma/hooks/items/chattoolbar/ChatToolbarNewMessagePosition.kt>)。

| 合同 | 最终源码事实／适配差异 |
| --- | --- |
| 工具与原生业务 | 16项顺序、默认项、逐项开关、三种显示模式保留；资源名优先、标题回退；按当前 Adapter／View／item ID 调用捕获的原生 listener。系统拍摄仍为相册长按。 |
| 用户配置 | 四个 `chat_toolbar.*` key 均 INCLUDE；首次重复项目胜出、缺项补齐；回复读时保留重复，保存时 trim／滤空／去重。Nice 额外限制4KiB items JSON、256回复／512KiB JSON／单条32768 UTF-16 code units，损坏 JSON 拒绝。 |
| 设置与选择 UI | 路由 `chat-toolbar` 及两个子页；Nice 主题与现有选择组件。超限回复编码捕获异常，显示错误并禁止保存；取消不发布草稿，重置仍需保存。快捷回复使用 HostSession 胶囊 Activity，索引回传。 |
| 开关与驻留 | 来源框架全局开关默认 true，用户开关默认 false；来源安装票据默认 BRIDGE。Nice 只有一个用户开关，始终安装基础 owner，配置热更新；用户关闭保留本代基础 Hook／提示定位，已装 AppPanel Hook 变为原生直通，整代销毁才完整释放。 |
| DEX／缓存 | 在 worker 复用现有 `exactMethods`／`locateAll`，每目标一个查询，再按来源谓词取唯一；复用统一 DEX 缓存。不迁移来源私有 `Hchat_chat_toolbar_method_cache` 或创建全局 miss 缓存，方法缓存不进入备份。 |
| footer 重挂 | detach 暂停定位、面板任务及按钮，保留 root／attach listener；同 Activity 缓存 Footer 可直接重挂。Activity destroy／整代退出完整退役。失败债保留原槽，重试完成前不伪报释放。 |
| 复读指纹呈现 | 保留 Nice 可见 Footer 锚点与100dp间隔；来源优先工具栏 tag。工具栏位于 Footer 内，真实布局效果待验；没有新增 Swipe Hook、依赖或预算，不宣称像素一致。 |

## 宿主目标与共享

两条精确构造目标为：

```text
com.tencent.mm.pluginsdk.ui.chat.ChatFooter.<init>(android.content.Context,android.util.AttributeSet):void
com.tencent.mm.pluginsdk.ui.chat.ChatFooter.<init>(android.content.Context,android.util.AttributeSet,int):void
```

来源枚举全部构造器；Nice 只接受这两条3180合同。静态证据为[声明快照](<../home-side/immersive-install/host-3180-declarations.json#L1402>)和[原生合同](<../floating-extension/device-repair-20261125/native-contracts.json#L688>)，实际解析仍使用当前 ClassLoader。[SharedFloatingTargets](<../../../runtime/src/main/java/com/nice/mm/runtime/SharedFloatingTargets.java>)只允许 `floating_chat_footer`／`chat_toolbar` 共用这两条，排序1／3，原生构造一次；共享容量5由原有3方法加2构造器组成。Context-only 测试重载为拒绝用例。

AppPanel 初始化候选必须精确声明于 `com.tencent.mm.pluginsdk.ui.chat.AppPanel`、非抽象、返回 `void`，参数为实例 `()` 或静态 `(AppPanel)`；字符串锚点为 `MicroMsg.AppPanel`、`initAppGrid()`。测量候选声明类名前缀为 `com.tencent.mm.pluginsdk.ui.chat`、非抽象、返回 `void`，参数为实例 `(int,int)` 或静态 `(AppPanel,int,int)`；锚点为 `MicroMsg.AppPanel` 和 `onMeasure width: %d, heigth:%d, isMeasured:%b, gridWidth:%d, gridHeight:%d`。二者都要求过滤后唯一，确切混淆 descriptor 尚无当前 DEX 回读证据；`AppPanel.f(AppPanel):void` 静态声明不能单独认定初始化目标。

初始化为唯一独占修改 Hook：测量在原生之前，快照在成功返回之后；不改宿主参数、结果或异常。测量主动调用，不安装额外 Hook，保持高度减22dp和竖屏215dp／横屏158dp回退。只读 after 目标为 `com.tencent.mm.ui.chatting.ChattingUIFragment.a1():void`、`c1():void`，用于会话失效处理。当前目标台账为2共享构造器、1初始化修改、2只读 after。

[ChatToolbarNewMessagePosition](<../../../runtime/src/main/java/com/nice/mm/runtime/host/chattoolbar/ChatToolbarNewMessagePosition.kt>)只在 `8.0.78/3180`、`ChattingUILayout`／`ChattingContent(bki)`、`ssr`／`bm4`／`bm2` 结构验证通过后注册 pre-draw。只处理可见、有效尺寸、bottom-gravity 的 content 直接子项：`safeBottom = min(anchorTop, footerTop, contentBottom) - 8dp`。它跟踪 baseline／applied／ownership，只恢复本类仍拥有的 translation；不改变提示父节点、LayoutParams、margin、Z、触摸或点击。

helper 新增可选 `isActive: () -> Boolean = { true }`，保留 `onError` 尾随 lambda。生产 runtime 已传入 `active() && !binding.retiring`。失效代 attach／pre-draw 不写位移；close 不受 gate 阻挡，独立尝试 observer 卸载和每个 chip 恢复，保留失败资源，聚合异常供重试。

## 回复桥与在途修复

[ChatToolbarChoiceActivity](<../../../app/src/main/java/com/nice/mm/ChatToolbarChoiceActivity.kt>)接收 UTF-8 JSON，严格验证容量／编码／模型，只回传索引；重复回复的旧索引保留，完整 Unicode 和长标签交给现有胶囊显示。HostSession 处理缺失／死亡宿主、重建、触摸与按键 gate；runtime 和 Activity 互持的接收端使用弱引用及取消握手。

[ChatToolbarRuntime](<../../../runtime/src/main/java/com/nice/mm/runtime/host/chattoolbar/ChatToolbarRuntime.kt>)允许选择器导致的宿主 pause，结果可早于或晚于 resume；发送前重验当前宿主、footer、talker、revision、账号和数据库身份，走既有[PaymentTextSender](<../../../runtime/src/main/java/com/nice/mm/runtime/host/payment/PaymentTextSender.java>)。发送异常之后不重放。

首轮新增 inflight 测试捕获到：request 已摘除、发送 Work 排队尚未运行时，同 Activity／footer／talker 的迟到 `a1/c1` 错误递增 chatRevision，造成有效发送被拒。修复让唯一 Work 持有不含回复正文的 `ReplyOrigin`（弱 Activity／footer、target、ticket、session）直到 worker 实际退出，并供会话转换判定引用。修复后的[r2复验](<owner-reply-fix-r2/results.json>)已真实退出 0：replies 1661断言／40轮双序，inflight 66断言，包含 dismiss 失败保留计费重试、迟到握手、同会话迟到转换发送一次及换 target 拒绝／无重放。实际生产 owner 在显式 JVM 平台替身上执行；这不能视为微信 ART 实际回调顺序证据。

## 预算及所有权边界

[FeatureDefinitions](<../../../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java>)登记工具栏预算为：

| modifying | handles | owned | observations | taskSlots | cacheEntries | cacheBytes | leases | after | scoped |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 1 | 8 | 3 | 0 | 1 | 1 | 8388608 | 2 | 2 | 0 |

字段含义见[FeatureBudget](<../../../core/src/main/java/com/nice/mm/core/feature/FeatureBudget.java>)。两条构造器计入共享 adapter，独占修改为初始化；DEX 与目录 capability 延迟取得，一次只允许一个统一 worker Work。

有限台账的来源如下：

- binding／panel 各最多32；NativeTool 按16工具 ID 去重，每 panel 最多16，合计512。`MAX_GRID_ITEMS=256` 是一次扫描数量上限，不是持久 NativeTool 数量。
- 每 binding 最多16个按钮子树；重建过渡和失败清理债沿用同一32槽，失败退役不另外获得32套容量。512个按钮根不代表总 View 数。
- 更新 callback 最多104，按键替换；独立 cleanup 槽1；Work1，至多一个不含正文的 Origin；关闭不会叠加自己的清理队列。
- Drawable 类型缓存最多32类，每类64个 Field，合计2048个引用。
- 回复最多256条，单条32768 UTF-16 code units。单份 raw JSON 不超过512KiB UTF-8，其 raw／parsed Java UTF-16字符串 payload 合计保守约2MiB；configure 当前值与排队 next 两份约4MiB，另计 List／对象开销。一个 request 可共享旧列表引用，启动选择器可短暂并存最多512KiB ByteArray／Intent；不构成完整堆峰值计算。

8MiB 仅为 admission weight。32 binding 强持 root／row／chip，chip 可强持 footer／容器，View context 可持 Activity；NativeTool 虽弱持 Grid／Adapter，捕获的 listener 仍可间接引用宿主对象图。源码无法据此证明8MiB实际峰值或对象总内存严格封顶。真实 Android RAM 与性能测量属于后续平台验收，未作为本轮源码交付的虚构前置条件。

整合后的[项目结果](<integration-validation/project-result.json>)和[资源输出](<integration-validation/project.log#L19>)为：

| 定义 | modifying | handles | owned | tasks | cacheEntries | cacheBytes／上限 | after | leases | sessionObjects |
| --- | --- | --- | --- | --- | --- | --- | --- | --- | --- |
| 54 | 484 | 1252 | 479 | 143 | 22456 | 667844608／667877376 | 244 | 62 | 1531 |

余32768字节。该表为整合后声明和检查输出；整合前总数不用于当前验收，也不是进程 RAM 测量。

## 已执行结果

证据均来自实际运行；从临时输出复制的文件保留原内容，没有为归档而重跑。

| 检查 | 实际结果 | 证据与边界 |
| --- | --- | --- |
| 整合项目检查 | exit 0，2026-12-05 06:38:53 UTC | [结果](<integration-validation/project-result.json>)、[日志](<integration-validation/project.log>)；包含真实配置／Schema／备份／目录／资源声明与 JVM 项目检查。工具栏设置176断言。不是 Android 安装／显示验收。 |
| 最终项目检查 | exit 0，2026-12-05 07:12:46 UTC | [结果](<integration-validation/project-final-result.json>)、[日志](<integration-validation/project-final.log>)；最终工作树检查，54定义及全局资源准入账本，仍非 Android／ART 验收。 |
| 来源设置映射 core r2 | exit 0，135断言 | [结果](<core-source-r2/results.json>)、[日志](<core-source-r2/core-source-behavior.log>)；16项／别名／默认、三模式、排序／开关、回复归一化、本地／备份和旧默认；纯 Java。 |
| 精确共享构造器 | exit 0，505断言 | [结果](<sharing-final-r1/results.json>)、[日志](<sharing-final-r1/sharing-behavior.log>)；两owner、7个attached消费者、双启停顺序、20轮、原生一次／异常身份／配额／回滚／迟到直通及失败重试；JVM替身。 |
| 真实 RuntimeServices 共享管理器 | 编译与检查 exit 0，33507断言 | [结果](<entry-r1/result.json>)、[日志](<entry-r1/verification.log>)；320轮双顺序、构造器走实际modify/exclusive入口、3个entry与5个floating目标并存及物理／订阅配额隔离；API102／宿主方法体为JVM替身。 |
| Glyph SDK及绘制命令 | 三阶段 exit 0 | [结果](<glyph-r1/results.json>)、[日志](<glyph-r1/glyph-counted-behavior.log>)；实际生产Drawable对SDK36编译，16图标16000次draw不重建几何，alpha／filter／空bounds；graphics替身，不证明像素。既有输出归档，未重复执行。 |
| chip 生产 helper | 编译／行为 exit 0 | [结果](<chip-gate-20261205/results.json>)、[日志](<chip-gate-20261205/chip-geometry-lifecycle.log>)；Kotlin2.4.0／JVM17编译真实helper，显式Android容器替身；10000稳定帧，observer卸载失败／重试、单chip恢复失败／重试、失效代零写入各20轮。 |
| 胶囊 Activity 协议 | PASS | [结果](<choice-protocol-20261205/validation.json>)、[输出](<choice-protocol-20261205/results.log>)、[运行脚本](<choice-protocol-20261205/check.py>)；实际 Activity／HostSession／模型／CapsuleChoices，Android／Compose 边界替身。覆盖重复索引、Unicode、256项、512KiB边界、取消、宿主死亡及迟到回调。 |
| Activity／设置页窄 SDK | 均 PASS | [Activity结果](<choice-sdk-20261205/validation.json>)、[设置页结果](<settings-sdk-20261205/validation.json>)；SDK36／Compose新编译相关实际源码，NiceTheme／MonetUiTheme／SettingsModel／Categories等依赖复用旧输出，未覆盖完整应用及最终导航编译。 |
| owner r1 原生动作／生命周期 | 均 exit 0，1045／894断言 | [动作](<owner-integrated-r1/owner-actions.log>)、[生命周期](<owner-integrated-r1/owner-owner.log>)；原生listener与系统拍摄链、20轮缓存重挂／重复close、32/33槽、104/105回调、5处Hook安装失败及失败清理计费／重代隔离。 |
| 回复桥修复 r2 | replies／inflight 均 **exit 0**，1661／66断言 | [完整结果](<owner-reply-fix-r2/results.json>)、[replies](<owner-reply-fix-r2/owner-replies.log>)、[inflight](<owner-reply-fix-r2/owner-inflight.log>)；40轮双序、dismiss失败保留计费重试／迟到握手；排队后同会话转换发送一次，换target拒绝，旧target／重复index不重放。真实owner，平台替身。 |
| 标准 actions 最终 r2 | **exit 0，3666断言** | [命令结果](<standard-actions-sdk-r2/command-result.json>)、[分阶段结果](<standard-actions-sdk-r2/results.json>)、[编译／替身范围](<standard-actions-sdk-r2/scope.json>)；1045动作＋894生命周期＋1661回复＋66在途顺序，实际core／共享runtime／工具栏重新编译；Android／宿主／API102为JVM替身。 |
| floating install 最终 r2 | **exit 0**，四套件通过 | [命令结果](<floating-install-sdk-r2/command-result.json>)、[完整日志](<floating-install-sdk-r2/command.log>)、[源稳定性清单](<floating-install-sdk-r2/input-sha256.json>)；安装／recovery／rendering／shadow，80轮启停、68处安装失败、207项恢复、80个recovery场景；实际生产installer，显式JVM平台方法体，不证明ART／像素。 |
| owner r1 inflight 历史失败 | **exit 1**，原件保留 | [日志](<owner-integrated-r1/owner-inflight.log>)、[完整结果](<owner-integrated-r1/results.json>)；同会话迟到转换错误取消排队发送，由上行r2覆盖修复复验。 |
| 整合完整 SDK r2 | **PASS，exit 0**，2026-12-05 07:01:51 UTC | [运行记录](<full-sdk-r2/run.json>)、[validation](<full-sdk-r2/validation.json>)、[编译结果](<full-sdk-r2/report/result.json>)、[日志](<full-sdk-r2/sdk.log>)；实际SDK37／API102／Compose，app／runtime／core／script-engine全量973输入，changed=0；Kotlin=0、Java=0、code-target=true（renderer调用自身HomeBarContent）；80依赖，重复类0。未执行Gradle／APK/R8或实机验收。 |
| 整合完整 SDK r1 历史失败 | **exit 1**，2026-12-05 06:38:56 UTC | [结果](<integration-validation/sdk-result.json>)、[错误日志](<integration-validation/sdk.log#L516>)；runtime Kotlin／Java阶段完成，UI验证入口缺现代Compose／materialsymbols／backdrop及对应lifecycle依赖。原件保留，修复验证入口后的全量r2结果见上行。 |
| 旧后台 SDK 运行 | **unknown**，不计失败或通过 | `bash-3883aa514859487c`最终退出码未取得；stdout／日志0B、无receipt，整合协调方确认无在跑进程。该未知运行与r1真实exit 1、r2完整PASS receipt分别记录。 |

owner 的[r1清单](<owner-integrated-r1/results.json>)与[r2修复清单](<owner-reply-fix-r2/results.json>)均记录各自实际生产工具栏及相关源码的窄 SDK Kotlin／Java、平台替身和 driver 编译退出码；r2六阶段全部退出0。行为执行使用 Android／宿主／API102 的显式 JVM 替身；保留8MiB缓存记账不等于测量实际对象内存，更没有进行真实消息发送、Binder／任务栈／渲染或 ART Hook 验收。

窄 SDK 复用依赖路径为 `/tmp/nice-group-leave-sdk-final-20261203-r1/sdk`；每份 JSON 单独列出 fresh inputs 和复用边界。owner r1 依赖的 runtime 输出为 `/tmp/nice-chat-toolbar-integrated-sdk-20261205-r1/runtime`。不得把几个窄编译结果拼接描述为完整 APK/R8 通过。

完整 SDK r2 的[输入清单](<full-sdk-r2/report/inputs.json>)、[依赖清单](<full-sdk-r2/report/dependencies.json>)、[Android要求](<full-sdk-r2/report/android-requirements.json>)及[code-target输出](<full-sdk-r2/report/content-target.txt>)均原样归档。code-target验证的范围是renderer字节码调用自身 `HomeBarContent`，不代表AppPanel混淆目标或ART安装已验证。r2为独立的全量源码编译结果，没有把此前窄编译合并当作完整通过。

最终 actions／floating 两份命令记录均引用同一完整 SDK validation SHA256：`0ec59c6d4bb2f9e8a69618e6729c6a0d36e47b8b3f46070b10dfc71d3f60740e`，记录 `PASS` 和 `sdk_changed_inputs=[]`。floating执行前后actions输入变化均为空；这证明记录对应的源码稳定性，行为验收仍限显式JVM替身。

来源历史[资源范围脚本](</root/pl/scripts/test_feature_resource_scope.py>)按用户关闭销毁 runtime 的旧夹具假设，与当前来源语义不符，未引用为通过证据。

## 待补结果与平台验收

| 项目 | 当前状态 |
| --- | --- |
| 当前宿主 DEX 锚点／descriptor、ClassLoader 和实际安装 | 未进行微信 ART 验收。 |
| 真实业务 | 16项原生点击／相册长按、回复胶囊跨进程、账号切换、发送链和异常无重放待实机。 |
| 布局／共存 | bm4／bm2、键盘、多行输入、横竖屏、面板切换、缓存重挂；与浮窗标题／输入框／群统计、沉浸、Swipe、InputHint、Monet 双顺序同开及关闭待实机。 |
| 打包／性能 | Gradle、APK/R8、Android触摸／像素、实际对象峰值及至少60分钟滚动／进出会话／前后台趋势未验收。 |
