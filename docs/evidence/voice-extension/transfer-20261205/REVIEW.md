# 三项语音工具接入审查

本轮是 `dev@4f06ba33292b6f5fc8a46c2bdfbf42be5cf40f54` 上的三项语音工具移植，版本保持 1.0.139（148）。来源 `/root/pl` 的 dev@`678d1bf887926c077eceacdd17f0989f3bd402dc` 保持只读。用户已明确授权「继续，完成后提交推送」。源码交付清单第①至③项已完成，第④项在本记录、最终检查、统一中文提交、远端同 SHA 和干净工作区均具备后才计 4/4；实机单独为 0/3。

恢复现场时已有 25 个受跟踪修改及 9 个未跟踪文件，全部保留。此前备份为 `/storage/emulated/0/1-Nice备份/voice-tools-20261205/before.zip`，头像适配前 34 文件与差异备份位于同目录 `resume-final/worktree-before-avatar.tar.gz`、`worktree.patch`、`git-status.txt`。本轮最终快照及 Git 回执仍写入该固定备份目录，不删除历史失败或旧检查。

## 完整接入与来源保持

- 新增 `chat_voice_save`、`multi_voice_forward`、`multi_voice_merge`，各一个默认 false、备份 INCLUDE 的开关键。`FeatureDefinitions` → 统一 schema／目录 → `VoiceExtensionPage` → `RuntimeFeatures` 真实绑定 → `VoiceTransferFeature` → `VoiceTransferRuntime` 完整接入；所有路由回到同页。61 个功能、聊天分类 25 项，不将页面分组额外计数。
- 使用 Nice `PaymentSwitchRow`、现有联系人列表及 `CapsuleChoiceOverlay`；没有 runtime→Compose/UI 依赖，没有来源菜单标记。联系人保留原生语音顺序、最近会话、备注／昵称／别名、标签、群聊和备用头像，Nice 分组仅只读快照。
- 源业务为长按保存、全语音多选逐条发、至少两条合并转发／保存。保留原消息路径优先／资源路径回退及 24 kHz PCM→Silk→MP3 流程；Nice 必需适配包括分离开关／owner、500ms 发送策略、取消代际、UI 回执及有界目录／文件。输入文件沿用 Nice 10MiB 来源边界，生成输出另为 256MiB，不能把这次接入描述为无任何容量边界差异。
- 仅微信 3180 主进程、宿主 Application ClassLoader。空账户 WAITING 且零资源；版本／签名不符失败关闭。原生五个 Hook 合同、两个直接文件定位分支和退出多选方法见[功能说明](../../../VOICE_TRANSFER.md)，本轮原生父组件关联摘录见 [NATIVE.md](NATIVE.md)。不增加常驻 DEX 扫描或轮询。

## 资源前后与依据

[前](budget-before.json)与[后](budget-after.json)分别由真实 HEAD core 和最终 SDK 的 `FeatureDefinitions`／`FeatureResourcePlan` 计算，不把历史文档数字当当前值。

| 类别 | 原声明／上限 | 最终声明／上限 | 变化依据 |
| --- | --- | --- | --- |
| 功能／聊天分类 | 58／22 | 61／25 | 三项独立功能 |
| 缓存字节 | 693,338,112／693,370,880 B | 744,194,048／744,226,816 B | 512 KiB＋24 MiB＋24 MiB；增加48.5MiB，均余32KiB |
| 缓存条数 | 22,459／65,536 | 22,462／65,536 | 每功能一个延迟释放状态条目 |
| 功能独占修改声明 | 489／4096 | 487／4096 | N转发的多选创建／点击两条迁到共享，24→22 |
| 含共享分区的物理修改容量 | 579 | 580 | 功能分区−2，共享分区＋3，不等于同开实际Hook数 |
| forward_menu_sharing | 8 | 11 | 两条多选菜单合同＋n5构造器；同步修改生成分区及真实管理器 |
| 通用句柄 | 1261／8192 | 1282／8192 | 保存3，两个多选各9 |
| owned句柄 | 483／8192 | 496／8192 | 保存1，两个多选各6 |
| 任务槽／共享池 | 144／两个工作线程 | 147／两个工作线程 | 每新功能1槽，通用上限2048未变；取消须等实际退出 |
| 目录能力租约 | 63／1024 | 65／1024 | 两个多选各1，随实际业务退出释放 |
| observe／after／scoped | 32／244／6 | 32／244／6 | 未增加，原上限4096／1024／1024保持 |

三项预算详见 `FeatureDefinitions`。保存三个通用句柄覆盖两条共享菜单订阅和一个运行时 owner；多选九句柄覆盖三个共享订阅、六个 owned（runtime、host、ForwardHandler、ForwardDisk、生命周期监听及目录租约）。缓存包装与任务各走独立会话槽。没有通过删业务能力减少申报。

N转发原24独占申报仅扣除迁入共享的两条，剩余22完整保留；没有按单路测得16进一步压缩。全四入口实际安装器测得 direct=16/22、shared=10/11、owned=17/24、handles=46/64，29物理目标及29处安装失败回滚、相关九功能115目标／80轮重开和其余直接消费者均在 [voice.log](voice.log) 复验。该计数对应夹具选定的3180路径，不宣称每种设备后端都已实测。

24MiB状态权重依据是每功能独立目录、查询与UI在途快照：基础文本2Mi字符、主头像512Ki字符、别名2Mi字符、备用头像512Ki字符、JSON元数据2Mi字符，以UTF-16估算字符载荷合计最多14MiB，余量用于20,000行对象／索引／列表、排序、页和临时编码。元数据查询复用基础联系人ID对象，避免 recent／alias／backup 再持有整套ID字符串。单行40Ki字符、每页128KiB；客户端不扩大原分页边界。保存512KiB是小型状态／回调／I/O缓冲的准入权重；这些均不是JVM／ART实际内存上限，借用宿主消息、平台内部及native转码的瞬时分配必须实机测量。

专用资源同时审查：

- `VoiceMainQueue` 为三个新owner各加4回调槽（业务3、清理1），每代有界并随运行时归属，不加线程。
- `ForwardHandler` 原128总量／单owner模型改明确分区：N转发128、三个既有SNS消费者各32、两个多选各32，共288；每个实际队列仍限32。保证既有消费者和新owner独立，不借用N转发额度；SNS共享及全部转发桥直接消费者已复验。
- `ForwardDisk` 原N转发256MiB／2 listener／专用清理一线程的资源保留；新增多选转发10MiB、合并64MiB、各2 listener和各2清理任务槽。清理线程仍共用一个，所有者退出前保留计费，支持旧代重试。
- `ForwardVoices` 原单owner转换许可改N转发及两个多选各1许可，库初始化单独同步；每功能串行发送且最多一个在途业务任务。原N转发默认10MiB发送边界及调用方式保持，新合并调用单独允许256MiB输出。转换／上传回调、登记回滚和取消前后检查共用生产适配器。
- `VoiceTransferFiles` 保存工作许可512MiB、合并2GiB；最大256条一分钟24kHz单声道PCM为737,280,000 B，配合逐段删除、Silk／MP3和未确认导出覆盖声明磁盘范围。codec返回后才检查输出，不能把许可当作native写入硬拦截或RAM上限。成功UI回执提交永久输出，其余可重试清理。
- 头像继续使用现有两线程／32队列／每窗2MiB缓存。备用加载不增加线程池，主／备请求随同一Compose实例销毁，迟到回调不写旧状态。

## 独立性与共享语义

共享仅限 `SharedForwardTargets` 审核的真实类、完整签名及所有者。多选构造器只允许两个新owner，菜单创建／点击允许二者与N转发；原有普通／SNS／转发完成合同保持。其它所有者及其它管理入口继续拒绝冲突。

沿 `SharedChatBindings.order` 保持既有排序，菜单排版最外层在所有贡献者完成后捕获。普通回调先proceed再添加各自条目，点击只消费自己精确菜单ID／对象绑定；原生至多一次，宿主异常保持，关闭仅删除本owner份额。两个多选的状态、文件目录、operation、取消门和目录能力各自归属。`ForwardHost.coordinator` 改惰性且生命周期回调先检查已初始化，防止纯语音owner因其它原生转发页销毁创建N转发协调器。

回归包含新功能两种启停顺序各20轮、全部语音／混合菜单资格、独立存活、部分安装失败、共享合同未知owner拒绝；与N转发／预览实际安装器共存两种顺序共40轮。全量15套旧桥消费者另外覆盖脚本、群聊分析、编辑菜单、菜单排版、SNS、右划复读、头像／联系人、媒体／文件交接和消息绑定。

## 本次中断的失败与修正

1. 备用头像补丁首次编译访问了 `ForwardContacts` 的私有companion常量，SDK退出1，见 [sdk-initial-failure.log](sdk-initial-failure.log)。修正为 `VoiceTransferContacts` 自己的512Ki字符常量；未扩大旧类可见性。随后完整SDK退出0。
2. [voice-initial-failure.log](voice-initial-failure.log) 在反复启停时得到 `multi_voice_forward=FAILED` 且错误集合空。`Session.pump` 只等待通用RuntimeServices.tasks，遗漏ForwardDisk自己的CLEANUP池；控制器对尚有DeferredCleanup句柄的旧scope拒绝重开，本来就不要求产生新异常。
3. 对同一生产SDK做专用清理lane闩锁实验：阻塞时FAILED／cleanupTasks=2／listeners=1／handles=1／errors=0，实际退出后ENABLED／errors=0，见 [cleanup-lane-proof.log](cleanup-lane-proof.log)。正式夹具加入两个多选owner的确定性阻塞验证，并让正常settle同时检查业务池、文件清理池和主线程队列。未修改生产清理逻辑、未加延迟重刷、未放宽资源或删除拒绝断言。
4. 最终 [voice.log](voice.log) 通过了上述新负例与全部旧检查。脚本的总体PASS只在全部套件成功后输出。失败原件、局部探针及旧编译目录保留，不用旧成功替代最终结果。

## 允许本地验证

具体命令／返回码见 [results.json](results.json)，所有最终必要检查退出0：

- SDK/API102/Compose：997输入、80依赖、零重复类，Java／Kotlin均0；[结果](sdk-result.json)、[输入](sdk-inputs.json)及[依赖](sdk-dependencies.json)。最终提交前再核对当前生产输入一致。
- JDK17 `scripts/check_project.py`：配置八组合、默认／旧备份迁移、功能目录／绑定、容量／生命周期与项目静态守卫及其关联检查，[project.log](project.log)。
- `scripts/check_voice_extension.py`：复用本轮新SDK，执行15套转发桥、语音转文字／预览、伪造时长286断言、新三项真实安装器／worker／取消／清理及上述组合，[voice.log](voice.log)。平台、微信方法和native codec方法体是明确替身，codec为文件复制。
- `scripts/check_choice_ui.py`：既有胶囊模型／取消协议及两个旧消费者，[choice.log](choice.log)。新ForwardActivity胶囊接线由本轮完整Compose编译和语音UI桥协议回归覆盖，不宣称设备布局通过。
- HEAD与当前定义预算计算：[budget.log](budget.log)。最终差异格式、文档链接及验证输入一致性另写入 `final-consistency.json`。

## 交付及待验收

源码范围：三个设置类、元数据及文件适配器、真实运行时与入口、共享Hook／专用资源分区、设置与选择UI，以及对应配置／行为／预算回归。全部历史未提交修改随同本大项统一交付。

Android/R8、本地APK、ART均未运行，未操作微信、未跟踪CI。三个新功能实机为0/3：真实MP3／Silk编解码、合并声音与时长、实际发送／保存、目录大名单与主备头像HTTP、Compose像素／Binder、开关／账户／恢复、同条件至少60分钟内存／GC／线程队列／CPU／帧耗时与上下滚动流畅度全部待用户验收。没有把本地复现夹具解释成设备业务根因证据。

完成提交推送后，用 `/storage/emulated/0/1-Nice备份/voice-tools-20261205/resume-final/git-close.json` 记录实际HEAD、origin/dev、远端SHA、工作区及diff检查返回码。该回执产生前不宣布Git交付完成；回执不追写自引用提交SHA到仓库，不额外拆分文档提交。