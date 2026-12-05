# 语音扩展移植与资源审查

## 现场与范围

Nice 基准为 `dev`／`c15152c`，来源为只读 pl/dev／`678d1bf887926c077eceacdd17f0989f3bd402dc`。本次保留中断前全部未提交修改和测试，继续完成「聊天功能 → 语音扩展 → 语音转文字／语音消息预览」。来源仓库未修改。恢复前快照为 `/storage/emulated/0/1-Nice备份/voice-extension-20261205/resumed-worktree.zip`，基线备份同目录；最终 Git 回执及归档仍放该固定备份目录。

用户已明确授权“继续，中间不要停，只报阶段进度，完成后提交推送”。固定清单为①现场与来源核查、②实现／资源适配、③最终工作树验证、④统一中文提交推送。①至③已完成；④以包含本记录的提交、远端 dev 同 SHA 和干净工作区的实际回执闭环。实机验收仍为 0/2，不计为本地源码交付。

## 完整生效链与保留逻辑

`VoiceToTextSettings`／`VoicePreviewSettings` → `ConfigSchema.standard` → `SettingsModel.update`／统一备份 → 宿主配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 中两个真实安装器 → 各自运行时。版本限定微信 8.0.78／3180、主进程 `com.tencent.mm`，反射采用 `Application.classLoader`；使用既有原生 API102 管理器，不引入旧 Xposed 桥。

来源为 pl 的 `items/voicetotext/VoiceToTextFeature.kt`、`VoiceToTextGate.kt`、`items/voicepreview/VoicePreviewFeature.kt` 及 `SelectedMessageSnapshot`、`AudioTransformBridge`、语音对话框和时长解析依赖。保留接收语音可见行触发、下载／联网／原生排队检查、350／500ms节奏、原生转换参数；预览保留菜单绑定、原消息文件优先、资源路径回退、时长解析、MP3复制／Silk转MP3 24,000Hz及手动播放。

必要适配和用户新增要求：

- 两个独立默认关闭开关；转文字增加指定联系人和群聊范围，空名单不转换，关闭保留配置。三项持久配置均 INCLUDE；旧备份缺字段默认关闭，完整配置／备份往返、损坏名单和容量拒绝由真实 Schema 检查。
- 菜单文字改为「预览语音」，不含 H；预览使用 Nice 已有独立 Activity、主题播放器及 FD 协议，不迁移旧项目存储、MIUIX 页面或目录特征。预览专用 `previewOnly` 屏蔽发送，原 N转发默认自动播放和发送逻辑保持。
- Nice 仅采用已核实的3180签名，不迁移来源多版本 DEX 后备定位；其他版本明确不支持，声明缺失进入安装失败。创建菜单在宿主成功后追加；点击在调用宿主前捕获本功能绑定，在成功返回后投递预览，不短路宿主，宿主抛错时不打开新窗。
- 持有、任务、主线程回调、旧代清理改由 FeatureContext／DeferredCleanup 管理，有限队列与失败保留不使用旧全局资源。账户空值进入 WAITING，现有控制线程按生命周期有限重试；账户替换使旧代先失效，不向旧窗口发布。

页面、路由与使用方式见[功能说明](../../VOICE_EXTENSION.md)。设置复用 `MonitorSection`、52dp `MonitorSwitchRow` 和标准 `MonitorAction`，名单复用 `PaymentContactSelection`；无新选择样式、网络识别服务或后台轮询。

## 宿主目标签名与依赖

| 用途 | 完整签名／字段 | 阶段与所有权 |
| --- | --- | --- |
| 语音行绑定 | `com.tencent.mm.ui.chatting.viewitems.bq.n(com.tencent.mm.ui.chatting.viewitems.h0,gk5.d,am5.d,java.lang.String):void`，实例 | 一条独占 modify；宿主执行成功后读取，不改参数／结果。 |
| 预览菜单创建 | `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,android.view.View,android.view.ContextMenu.ContextMenuInfo):void`，实例 | 已审查 forward_menu_sharing 两订阅之一。 |
| 预览菜单点击 | `com.tencent.mm.ui.chatting.viewitems.r0.onMMMenuItemSelected(android.view.MenuItem,int):void`，实例 | 已审查 forward_menu_sharing 另一订阅；宿主至多一次。 |
| 原生转换前提 | 静态 `nq.o(com.tencent.mm.storage.e9):boolean`；实例 `e9.Z1():boolean`、`im.c8.getMsgId():long`、`im.c8.z0():int` | 直接调用，无新增 Hook；仅选中会话检查。 |
| 转换组件 | `com.tencent.mm.ui.chatting.manager.c.a(java.lang.Class):eo.e`，返回对象按运行时合同调用 `vo.y0(long):boolean`、`vo.b(com.tencent.mm.storage.e9,boolean,int,int,int):void` | 直接调用，转换参数为 `true,0,0,0`。精确返回声明见下述快照，代码不替换组件。 |
| 账户 | 静态 `b41.y1.u():java.lang.String` | 安装快照及事件内轻量校验；空账户 WAITING，变化触发重装。 |
| 消息解包 | `h0.convertView`、`am5.d.d`、`hn5.a.b`、`gk5.d.c`、`e9.field_talker` | 安装期缓存 Field／Method，绑定回调不重复查找。 |
| 原消息语音文件 | `ph5.n0.c(java.lang.Class):ph5.m` 取得 `rn3.u0`；`wb0.b.Dj(com.tencent.mm.storage.e9,java.lang.String,boolean):java.lang.String` | 工作线程只读，最后参数 false；优先原消息路径。 |
| 备用文件及时长 | `qv.h1`／`pv.p0.ej(ou5.x,java.lang.String,boolean):java.lang.String`；`v61.d1.k(java.lang.String):v61.c1`／`v61.c1.b():android.content.ContentValues` | 既有来源读路径，无新增数据库写／媒体发送 Hook；每次预览清空专属时长缓存。 |

新增绑定及依赖声明见[本轮3180快照](host-3180-declarations.json)和[直接调用声明](voice-direct-methods.json)；菜单和既有语音文件合同复用[原生精确合同](../message-forward/voice-picker/host-3180-exact-contracts.json)及[声明清单](../message-forward/voice-picker/host-3180-exact-inventory.json)。这些是静态声明证据，不能证明 ART 调用时序或服务器行为。

## 预算及真实持有

[真实生产定义输出](budget.txt)按本轮完整 SDK 类读取；未削减已有功能额度。全局原缓存声明 667,844,608 B，上限 667,877,376 B，仅余32 KiB，不能容纳新增语音所有权。审查后新增256 KiB及24 MiB；上限按相同增量调整，余量仍32 KiB。声明是准入权重，不是实际进程 RAM。

| 资源 | 原声明总额 | 本轮增量 | 当前声明／全局防误配上限 |
| --- | ---: | ---: | --- |
| 功能数 | 54 | 2 | 56／256 |
| 修改目标 | 484 | 3 | 487／4096 |
| 通用句柄 | 1252 | 5 | 1257／8192 |
| owned句柄 | 479 | 2 | 481／8192 |
| observe | 32 | 0 | 32／4096 |
| 统一任务 | 143 | 1 | 144／2048 |
| 缓存条目 | 22456 | 2 | 22458／65536 |
| 缓存权重 B | 667844608 | 25427968 | 693272576／693305344 |
| 能力租约 | 62 | 0 | 62／1024 |
| after／scoped | 244／6 | 0／0 | 244／1024、6／1024 |

单功能声明按 `FeatureBudget` 构造顺序：转文字 `1,2,1,0,0,1,262144,0,0,0`，预览 `2,3,1,0,1,1,25165824,0,0,0`。共享物理菜单目标仍由8目标 adapter 分区承担，调用者支付各自订阅额度；未扩大共享上限或通用冲突白名单。

真实持有与计算依据：

- 转文字：配置名单总64Ki UTF-16字符，解析后名单仅一份；最多512 ID去重，16候选／弱根追踪。按128KiB字符 payload、集合／16请求元数据预留256KiB权重。候选强持宿主消息和组件，可能间接持页面对象图；256KiB并非该对象图的严格 RAM 上限。
- 预览：当前菜单强持一条消息／弱Activity，单窗口操作与一个统一worker。原文件只读，不复制进内存；播放FD和替换准备输出各按最多10MiB计所有权，加4MiB元数据／转换适配余量，共24MiB。清空每次时长缓存，避免累计2048长文件名；旧输出通过FD交接，不保留第二份byte array。复用现有播放器及其1运行＋1排队的有界source worker，不新建线程池或第二套UI。
- 原始与完成输出限10MiB，超限拒绝。native Silk codec没有可中断的分块接口，输出在完成后校验；内部工作区、运行中临时输出峰值、借用宿主对象图与MediaPlayer内部RAM仍待实测，24MiB不构成上述峰值已证明的结论。动态库首次按ABI加载，进程内库映射不会随功能关闭卸载；实例、任务、FD和窗口仍随owner退役。
- 失败FD关闭保留引用和权重，下一控制事件重试；临时文件失败保留 `temporary`，不伪报释放。关闭仅发取消时仍计worker实际退出，旧代清理未完成阻止重开；每功能3业务callback＋1清理槽，正常重复close不重复投递已完成清理。主线程不执行文件转换或磁盘删除。

## 独立性与共享语义

创建菜单直接消费者为 message_forward、script_plugins、conversation_analysis、edit_message、message_menu_grid、voice_preview；点击消费者为前述集合去掉grid。创建grid为外层order -1，转发／群聊分析order0，其余沿既有order3，同序保持注册稳定排序。新增预览不消费其他MenuItem、ID、配置或去重状态；原菜单、点击、宿主返回／异常保留。共享物理Hook和每owner订阅分别计费，关闭任一功能只删除自己的订阅。

间接依赖为既有 ForwardUi 协议、语音时长解析及 app 播放器；本轮全量执行 check_forward 的15套直接关联回归，再执行语音真实安装器套件。六消费者共同检查使用真实共享管理器配合明确回调替身；已有插件／编辑／转发用例执行其真实生产安装器。它不等同六功能全部真实业务在微信同时通过；实际菜单、播放器和跨进程FD仍待验收。

## 已执行验证

环境显式使用 `/usr/lib/jvm/java-17-openjdk-arm64`，没有禁用告警、放宽断言或运行 Gradle。实际命令、返回码和耗时见[results.json](results.json)。

| 检查 | 命令 | 结果与证据 |
| --- | --- | --- |
| 完整生产 SDK/API102/Compose | `NICE_SDK_OUTPUT=/tmp/nice-voice-extension-20261205/sdk-release python3 scripts/check_payment_page_sdk.py` | exit0；983生产输入，Kotlin／Java均0，80依赖、重复类0、changed0。[编译回执](sdk-validation.json)、[日志](sdk.log)。 |
| 语音与转发桥关联 | `python3 scripts/check_voice_extension.py --sdk /tmp/nice-voice-extension-20261205/sdk-release/runtime --work /tmp/nice-voice-extension-20261205/voice-release` | exit0；15套既有关联及语音五组检查全部通过，[日志](voice-runtime.log)。 |
| 项目与真实配置 | `python3 scripts/check_project.py` | exit0；新旧配置、备份迁移、目录数、资源公式、生命周期及业务guardrails，[日志](project.log)。 |
| 最终生产输入一致性 | SDK回执983文件逐项与当前工作树比较 | PASS／changed0；[回执](input-consistency.json)，未把早期中间编译当作最终证据。 |

语音专项覆盖：默认关闭／空范围／联系人及群／收发已转过滤／原生参数／重复和复用行／离线及未下载重试，16待处理与512去重边界；每功能20轮启停；菜单和MP3准备／FD交接／禁止发送／旧窗口迟到；FD清理失败计费重试；六消费者双顺序共80共享代际、宿主一次和全部安装失败点；独立份额只剩1字节时拒绝且不归还他人份额；不合作worker取消／重开不双计费、迟到结果隔离、10MiB+1原文件拒绝；空／空白／null账户WAITING且不持资源、账户切换取消两功能旧代、重开后的同ID转换和新预览恢复。

历史失败保留且不与最终结果混用：

- [旧预算断言失败](history-budget-failure.log)：新增额度后旧通知全局公式漏项，已同步公式，未删除断言。
- [默认JDK21告警失败](history-jdk21-failure.log)：入口可见性Handler替身触发 `this-escape`／`-Werror`；按项目JDK17运行成功，未放宽编译告警。
- [旧关联等待超时](history-forward-timeout.log)：ForwardFavoriteChecks 8秒worker等待失败；[相同输出的单独重跑](history-favorite-standalone.log)通过，最终新鲜完整15套关联也通过；没有以单独重跑代替整体收口，也未改超时。
- [旧语音重装失败](history-text-cleanup-failure.log)：重复close每次再投清理，使 `main.idle()`无法稳定为true；生产close增加已完成保护，最终名单重装、20轮启停及账户重装回归通过。早期[单独语音通过](history-voice-standalone.log)仅保留历史，不替代最终全套。

## 交付边界

本轮源码接入及允许的本地验证完成。未执行 Gradle、APK、Android/R8、ART、真实Silk／MP3解码、实际像素触控或设备性能测量；没有操作用户微信或跟踪CI。不存在已确认的本轮实机通过记录，两个功能仍待用户实机验收。

用户实机步骤见[功能说明](../../VOICE_EXTENSION.md)。需同时关注新版菜单／转换／手动播放与原N转发、相关菜单消费者独立关闭，以及至少60分钟同条件内存、GC、CPU、线程／队列和帧耗时；不以本地通过宣称零掉帧、长期内存收益或ART兼容。Git完成状态以固定备份目录 `git-close.json` 的真实提交、远端同SHA及干净工作区为准。