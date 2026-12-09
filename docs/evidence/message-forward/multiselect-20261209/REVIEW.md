# 多选 N转发与聊天实况视频 VFS 回退

基准 `dev@70e21f06e5575731a7e5a0fcf294b12191e0b723`，版本保持 1.0.139（148）。用户已明确验收上轮语音播放器变更；本轮另行验收。

## 多选入口与发送

- 菜单「N转发」仍使用 `0x48434d50`，复用 `MessageForwardHooker.showActions → ForwardUi.showChoices → ForwardActivity`，不新建面板、Activity 或 IPC 操作。朋友圈仍可在面板中主动选择，沿原生编辑器与媒体限制；不直接发朋友圈。好友／群聊、群发助手和标签沿原有收件人确认和 sender；系统分享仍只能单条，不用一条冒充整批。
- 微信 8.0.78／3180 主进程、宿主 Application 的 ClassLoader、API102 实例修改合同保持：`com.tencent.mm.ui.chatting.component.m5.onCreateMMMenu(kj5.i4):void` 原返回后加按钮；`com.tencent.mm.ui.chatting.component.n5.onMMMenuItemSelected(android.view.MenuItem,int):void` 仅短路本 ID，其余继续宿主。`n5.d` 为现成列表，`n5.g → l5.d → b5.v0():void` 原生退出，不调用额外查库的 `b5.w0()`。同目标与独立的多选语音转发和合并共用；两套语音的选择、按钮和所有权不改。旧朋友圈媒体准备移到现有面板动作，原共享分发顺序、宿主至多一次和异常边界保持。
- 点击捕获最多 256 项原生引用及消息 ID，不读取内容、文件或联系人。面板和子页持有同批引用；选择终端动作、确认收件人后才在既有 worker 解析整批，按时间／ID 排序；ID、会话、账号、代际不一致或任一项不支持新通道时拒绝整批，不偷偷跳过。进入发送后仍按原通道报告实际部分失败。取消／关闭仍走现有连接、发送回调和进度取消；平台已经接受的发送不能撤销。
- `message_forward.multi_moments_enabled` 的 ID、Boolean 类型、默认 false、备份 INCLUDE、目录 `message-forward` 的现有路由均保持，Java 常量更名仅为源码命名；开关仍独立，不要求开「聊天消息转发」或「朋友圈转发」。没有迁移、删除、重置或额外 DB/Binder 格式变化。format 3 往返使用固定前版真实读写实现，不建立最低已发布兼容基线。

## 聊天实况视频

- 用户日志: `message_forward` 的 `ChatLivePhotoResolver.materializeVideo` 处 `FileNotFoundException ← ErrnoException`。截图无具体 errno、路径或候选次序，不认定真实设备必为 ENOENT，也不认定原视频永久缺失。
- 确认的源码缺口：`resolveVideo` 逐一尝试原生候选；微信 VFS `z6.E(String)` 打开第一个已不存在的候选时，原代码将异常抛到整个 `resolve` 的 catch，误报并跳过后续可用视频。本轮只把 VFS **打开**时底层明确为 ENOENT／ENOTDIR 视作当前候选未命中，继续下一个；全无可用视频仍沿原静态图片路径。不新增下载、重试、日志或额外探测。权限、普通 I/O、反射及流已打开后的读写异常保留原日志/原因。

## 资源及验证边界

- 不扩原 `FeatureBudget(22,64,24,0,4,16,4 MiB,2,4,0)`、共享物理目标分区 11、候选数或磁盘额度。当前全局缓存申报 854,835,200 B／准入上限 854,867,968 B，余 32 KiB，定义与上限未改。这不是设备 RAM。
- 点击只复制最多 256 项原生引用及 `LongArray`。新多条发送准备阶段逐项计权，单次准备的快照权重限 4 MiB；模块与原生群发共用既有 `SelectedSendBudget` 的 16 批／256 项／4096 目标／65536 次交付，另加总计 4 MiB 的在途多条快照权重准入，由相同发送租约在实际完成或安全退出时归还。单条不计新增权重；不计已经存在的宿主对象、磁盘文件或原联系人资源。朋友圈保留原编辑和媒体额度；不加线程、Hook 或每帧操作。
- 本地五组检查退出 0：1030 份生产输入的 SDK/API102/Compose 编译，JDK17 项目检查，语音＋15 套合用的转发回归，左划引用／复读及共享消费者回归，以及前版／新版 format 3 存储和备份往返的 8 个场景。覆盖多选只开面板、确认后批量进入原 sender、取消、过期、超限、队列拒绝，兼测两种语音多选的双向启停。旧实况实现对照退出 1，失败于「缺失的视频候选不应阻止后续可用候选」。群发夹具曾缺回调签名中的 String，补齐后还需多推进一次主线程到 worker 的交接，均未修改生产群发回调或发送节奏。
- 命令、实际回执及失败对照见 [results.json](results.json)。JVM 使用明确的微信原生、Android/VFS/媒体替身；未运行 Gradle、未构建 APK、未操作微信或跟踪 CI。新版实机重点：多选打开正确面板、取消无发送、确认后整批送达、原两种多选语音不受影响，以及原日志场景的实况与静态回退。Android/R8、ART、现场 errno 与长期性能仍未验证。
