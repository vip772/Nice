# 好友直达快捷回复：整合审查（上轮历史）

> 本文保存原 12 项文字表情、Nice 独立媒体 Activity／系统选择器实现及当时验证。本轮已改为微信原生表情与原生相册、自适应回复窗口；当前实现、检查和交付边界以[原生面板整合审查](../native-panels-20261202/REVIEW.md)为准。下文旧脚本命令与 905 项 SDK／12224 断言等结果不代表新原生面板已经通过。

基准：`dev@9a6fe1998fe71b3d233f631b14337c94f79030e0`，版本保持 1.0.136（145）。本轮按用户要求由四个子代理并行完成名单与媒体入口、发送适配、生命周期／资源验证、回复 UI 与原生合同审查；主代理整合并负责最终中文提交、推送及远端核验。

## 变更范围

- 名单头像和名称靠左，名称使用好友备注 → 原昵称 → 用户名，单行省略；行最右侧独立“快捷回复”。成员区域继续进入私聊；回收行使用本次绑定的 Entry。
- 回复窗固定当前收件人，支持最多 4096 UTF-16 单位文字、12 项常用文字表情及输入法 Unicode 表情、单张图片或单个视频。没有语音或文件入口。
- 媒体经 Nice 独立透明 Activity 调用系统 `ACTION_OPEN_DOCUMENT` 单选，用户选择后回原草稿，显式点击发送；不会在选择时自动发送。
- 先提交文字再提交附件。附件失败时保留原草稿与附件；重试相同文字时不再次发送已提交的文字。成功只关闭回复窗，名单保留。

## 所有权与生命周期

功能仍为独立、默认关闭的 `friend_direct`；原开关及 INCLUDE 备份不变。名单、好友标识、草稿和媒体均不进入配置备份。无新增物理 Hook、修改／观察订阅或 DIRECTORY 租约。

复用唯一 `FeatureContext.submit` 串行槽处理 SQL、头像、媒体复制及发送。列表 ticket、回复 operation、收件人和账号／数据库物理身份共同限制每次原生提交。视频必须同时等工作线程实际退出和异步完成回调，入主队列不等于完成；取消 Future 不释放运行中工作。

系统选择器导致的暂停暂时保留名单和草稿；普通暂停、换页、换群、宿主页销毁和账号／数据库失效仍退休。页面恢复和跨进程选择结果可以先后任意到达；恢复不提前关闭仍有效的接收器，下一次显式选择／发送／移除或关闭会撤销旧请求。无主线程 SQL、媒体读取、网络或解码。

选择 Activity 的 HostSession Binder 用于宿主存活和清理，不作为调用者身份认证。Activity 只读取用户经系统选择器授权的一个 `content` URI，校验媒体类型后传递 FD，不提供宿主私有路径或消息发送入口；FD 在失败、取消、销毁、迟到及成功交接路径均有关闭责任。跨包显式启动沿用现有 exported Activity 模式。

## 资源与关联消费者

当前预算为 `FeatureBudget(0,5,5,0,1,2,17MiB,1,0,0)`，session 上限七槽。五个 owned／通用句柄分别为 DIRECTORY、Runtime、ReplySender、VideoSender 和视频主队列；缓存 wrapper 增加一槽，首次实际 submit 的 TaskOwner 再增加一槽。两个 claim 仍为 16 MiB 串行工作区和 1 MiB UI／恢复。名单仍最多三页×32行、八张96px头像和32768名成员。

全局缓存准入声明仍为 577798144 / 577830912 B，余 32768 B；未扩全局缓存上限。上述是资源准入权重，不是 RAM 或性能实测。媒体输入另存微信私有目录 `filesDir/nice-friend-direct-inputs`，单图≤32MiB、视频≤100MiB，文件总量≤64、总大小≤256MiB。未交给原生的文件可清理，失败删除保留所有权及容量债；原生仍可能异步读取的已交接输入不能依据方法返回、功能关闭或进程重启即删除。当前不做无证据的 TTL／LRU 清理，容量不足时保留原草稿并明确拒绝新附件。

直接修改公共 `PaymentImageSender`、`PaymentVideoSender`，保留旧双参入口。受影响消费者包括 N转发、群聊分析截图、自动收款反馈及红包回复；它们只复用相同的生产适配器，不借用转发的媒体目录、磁盘所有者或任务槽。统计与标题的共享几何／独立关闭继续使用原有受管理桥。

## 审查中修正

1. 视频同步失败双通知、关闭移除排队回调后无完成通知，以及锁内通知外部 Consumer。
2. 系统选择结果晚于宿主 resume 时被提前关闭接收器而丢弃。
3. 未交接附件删除后容量未归还，以及临时文件删除失败后提前归还容量与清理所有权。
4. 项目设置检查仍断言旧双句柄预算，按实际新增发送所有权更新为五句柄、七 session 槽；不放宽资源上限。
5. 原生视频入口已执行后的核验失败，不能按生成名称删除可能属于其他发送者的本地记录。此时失败回调只释放本组件 permit；预检命中旧记录也不删除该记录。
6. 迟到 SELECTED 携带新 FD 时立即恢复选择中状态，在后台复制真正结束前禁用编辑和发送，避免把旧附件当作本次选择发送。

## 本地验证与边界

完整生产 SDK37／API102／Compose 检查已通过，905 项生产源码输入、80 个依赖、零重复类，Kotlin／Java／内容入口核验全部退出 0，编译期间 `changed_inputs=[]`。命令：`NICE_ANDROID37_JAR=/tmp/nice-android37-sdk/android.jar python3 scripts/check_home_bar_ui.py --report-dir /tmp/nice-friend-direct-quick-reply-final-20261202 --classes-dir /tmp/nice-friend-direct-quick-reply-final-20261202/sdk`；见[结果](</tmp/nice-friend-direct-quick-reply-final-20261202/result.json>)与[编译日志](</tmp/nice-friend-direct-quick-reply-final-20261202/compile.log>)。随后仅 `PaymentVideoSender.java` 修正原生入口后的记录保留，已比对这 905 项输入确认只变更该文件，并以同一 SDK37 和真实生产 SDK 依赖进行 `javac --release 17` 定向覆编，退出 0 且编译期间源码未漂移，见[定向编译回执](</tmp/nice-friend-direct-quick-reply-final-20261202/payment-video-final-javac.json>)。没有运行 Gradle 或 APK 构建。

`python3 scripts/check_project.py` 在更新旧预算断言后退出 0，包含默认关闭／独立开关／备份迁移、资源上限、TaskOwner 实际退出、共享回归与本功能真实 SQLite 查询（34 断言、22/22 游标关闭、44 身份屏障）。首次旧预算断言失败不作为通过记录。`python3 scripts/check_transfer_feedback.py` 退出 0，覆盖原有九种回复分支、关闭／账号隔离及预算；该专项使用显式发送替身，真实新视频适配器由发送专项核验。

`python3 scripts/check_payment_video_runtime.py` 在最终生产版本上退出 0：覆盖旧双参异步返回、四参调用保留原 worker 等待、本地记录核验、一次完成回调、错收件人／无效消息 ID／无记录拒绝、旧名称碰撞保护、守卫／关闭／中断取消、prepare／入队／原生失败及 rollback 失败计费和重试。错收件人及无效 ID 的原生记录保留，回调 false；队列准入 true 与最终提交结果分开断言。中间夹具的序列未重置、把队列准入误断为提交成功、误要求删除异收件人记录等错误均已修正，不以旧脚本结果替代最终专项。

`python3 scripts/check_friend_direct_media_activity.py --work /tmp/nice-friend-direct-media-final-20261202-1` 扩展场景退出 0：单选图片／视频、取消、provider 抛错／空 FD、选择页启动失败、MIME 拒绝关闭 FD、SELECTED 交接后本地关闭／finish、接收方抛错及销毁期间迟到 FD 清理。platform／Activity／driver 编译和 runtime 均退出 0，见[回执](</tmp/nice-friend-direct-media-final-20261202-1/result.json>)与[原始输出](</tmp/nice-friend-direct-media-final-20261202-1/runtime.log>)。测试使用显式 Android 替身，不验证真实 Binder parcel／provider／设备显示；之前临时目录已自动删除的通过记录保留为历史，不伪造其持久日志。

15 组原有转发／共享直接消费者均取得通过输出：首轮前七组（分析菜单、SNS 共享、聊天绑定、主转发、联系人、选择窗、语音）完成，第八组收藏预览等待 8 秒超时，首轮整体退出 1；未将该次运行写为整体通过。SDK 冻结后使用新 work 续跑第八至十五组（收藏、SNS 菜单／编辑、下载、共享、所有权、组合、分享文件）退出 0，前七组没有重复执行。首次超时具体原因未唯一定位，不归因为定向覆编。见[首轮结果](</tmp/nice-friend-direct-forward-final-20261202-6uzc731n/result.json>)、[首轮日志](</tmp/nice-friend-direct-forward-final-20261202-6uzc731n/forward.log>)及[续跑结果](</tmp/nice-friend-direct-forward-favorite-final-20261202-rnfa195e/result.json>)。续跑的 Java 子进程 stdout 没有被 Python 的重定向捕获，已从已完成任务 `bash-2d5e226efbf84323` 的实际返回输出归档[通过行](</tmp/nice-friend-direct-forward-favorite-final-20261202-rnfa195e/executed-suites-output.txt>)，没有为补日志重跑。

原有 `AnalysisLayoutChecks` 退出 0，覆盖 AI 设置字段白名单、弹窗／取消、排行布局及截图收件人列表；见[日志](</tmp/nice-friend-direct-analysis-final-20261202-l3ztfb5u/analysis-layout.log>)。这些消费者测试执行真实 Nice 生产类，Android、原生微信和网络端点按各检查的显式替身边界解释。

`PaymentInstallationBudgetChecks`（内部调用 `TransferInstallationBudgetChecks`）使用冻结 SDK 和新 work 退出 0：真实转账链 9 次发送、20 轮完整重启、5 个物理目标／10 通用／24 owned；红包与转账双向安装关闭共 32 个物理目标，独立存活及失败回滚通过。红包安装阶段为 8/19 → 10/21 → 24/35 → 26/37 → 28/39 目标／订阅，保持 32 目标／48 订阅预算，28 个安装失败位置逐一回滚；见[结果](</tmp/nice-friend-direct-payment-final-20261202-t25knk7s/result.json>)与[原始输出](</tmp/nice-friend-direct-payment-final-20261202-t25knk7s/payment.log>)。初次控制脚本因缺少 `scripts` 导入路径在测试前失败，不计为通过；补齐路径后才执行本次消费者。

完整 Runtime 最终退出 0：12,224 项断言、240 轮真实 Nice 安装器／统计／一体与分体标题共存启停。覆盖名单回收行与收件人、20 轮回复 UI、SELECTED 在 resume 前后两种次序、真实后台复制期间禁用编辑发送、文字失败保留草稿附件、文字已提交后的图片重试去重、视频无记录／错收件人拒绝且不删原生行、匹配文件名／收件人／有效本地消息 ID 的成功重试、成功只关回复窗并保留名单。70 次真实 prepare／discard 后容量全部归还，64 件准入／第 65 件拒绝与清理后恢复通过；实际 worker 未退出、迟到回调、切群／换账号／暂停、失败 dismiss、分页／八头像及多窗口隔离均通过。见[最终回执](</tmp/nice-friend-reply-parent-runtime-final-20261202-2/result.json>)和[原始输出](</tmp/nice-friend-reply-parent-runtime-final-20261202-2/runtime.log>)。

该次运行复用 `...-7/current` 已编译生产 overlay，并逐项确认其 163 项生产输入未变；仅重新编译修正后的平台替身和测试入口，完整 172 项输入在最终运行期间 `changed_inputs=[]`，没有 Nice 生产替身。中间失败包括测试线程／Handler 模拟修正、PREPARE 描述符已移交 Work 的断言、`AutoCloseInputStream` 漏拦 `read(byte[])` 导致测试门闩未触发，以及收尾测试中重复局部变量的编译错误；均保留原失败回执，不把这些运行记为通过。最后的读取重载以本机 `FileInputStream` 字节码核实，修正测试而未改动生产代码。限定 UI 验证及 API 范围见[窗口实施记录](UI.md)。

本轮不运行 Gradle、不构建 APK、不操作手机或微信、不追踪 CI。JVM／SQLite／SDK 和原生 Smali 合同核查不能代替 Android/R8、ART、真实文件 provider、媒体解码、发送接受／服务器送达、页面像素／触摸、横竖屏／大字体及至少60分钟性能验收。上轮群聊实名尾字已按用户明确反馈补记实机验收成功，该反馈不扩大为本轮媒体或量化性能通过。

## Git 交付

按用户现有授权统一中文提交并推送 `dev`，提交说明为“完善好友直达快捷回复及图片视频私发”。交付需实际核对本地提交、远端 `refs/heads/dev` 同 SHA 及干净工作区；确切 SHA 与推送回执随本次交付答复提供。版本仍为 1.0.136（145），来源 `/root/pl` 保持原 HEAD 与干净工作区；不追踪 CI。
