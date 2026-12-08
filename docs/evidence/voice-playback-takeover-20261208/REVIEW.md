# 语音消息播放器／接管微信语音播放审查

基准 `dev@e8fbd30268e6904433cdfd96917013d813ad93d5`；Nice 仍为 1.0.139（148）。本轮只改变语音预览、独立轻点入口及所用 Nice 播放器。群员头衔的前次实机确认不计入本轮验收。

## 已确认的原因与原生范围

- 旧源码会把所有非 `.mp3` 音频送入 SILK 转码，文件类型、未下完和解码异常等走相同失败反馈。现按内容识别 SILK，非 SILK 走平台音轨；本地回归以无后缀 AMR、MP3 和 SILK/WAV 流程验证。用户截图中的单条原件和同次实机日志未取得，未将此缺陷写成截图唯一根因。
- 轻点接管初稿有可复现的独立错误：PAGE 后先回「正在准备…」，随后 `Resource ownership rejected` 且无音频。`FeatureContext.submit` 首次使用需要把 `TaskOwner` 纳入 `ResourceScope`；原 4 槽仅装得下 runtime、缓存和两条 Hook，第 5 个资源被拒绝。对应定向对照修正后退出 0，最终把来源 Activity 销毁监听也明确计入各自的第 6 槽，不放宽任务限额。
- 基于留存 APK（aapt2：`com.tencent.mm` 8.0.78，3180）按 DexSQL → JADX → Smali 校验：上游 `chatting.viewitems.s0.a(View, gk5.d, e9):void` 调用 `b0.T(...)`。`com.tencent.mm.ui.chatting.viewitems.bq.T(android.view.View, gk5.d, com.tencent.mm.storage.e9):boolean` 与 `iq.T` 同签名，均为实例方法，取 `ps` tag、依次调用所属静态 `g0`、最后返回 `true`。微信主进程实际 ClassLoader 精确声明检查；没有备用模糊安装、其他进程或其他版本放宽。新增两条受 `FeatureContext.modify` 管理的独占目标，不改 `g0`、下载组件、语音数据库和原生播放类。
- 已接管的点击返回与包装器一致的 `true` 且不调用 `proceed()`；未接管只按原参数调用一次，保留宿主返回及异常。`voice_to_text` 的 `bq.n` 是绑定入口，不是 `bq.T`；本轮不修改它。旧预览仍走 `o0.a`／`r0.onMMMenuItemSelected`，与 N转发、脚本、群聊分析、修改聊天记录、菜单扩展及语音保存复用旧适配器，物理分区和顺序均不变。合并、转发、保存仍用已有 `VoicePreviewSource.resolve`；播放器使用只读 `playback`，声明时长不使用转发默认值。`ForwardUi` 附加信息仅 `previewOnly` 粒度，收藏语音发送路径保持。

## 生效、预算与清理

`FeatureDefinitions` → 配置与搜索／语音扩展同页 → `ConfigStore` 原子更新并通知 → `ConfigProvider` 快照 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 按 ID 创建独立 `VoicePreviewRuntime`。无需打开其它语音功能。面板开关通过同一 `ConfigStore` 工作线程写入，不另建配置。只新增 Boolean `voice_playback_takeover.enabled`（默认 `false`、`INCLUDE`），仍写 format 3、读 1/2/3；无数据库、备份外壳或附件格式变更。当前前版同为 1.0.139（148）已支持 format 3，覆盖两方向存储／备份及关闭值；更早的 format 2 目标仍需显式离线转换。最低已发布兼容基线未建立，不能由本地存储替身证明覆盖安装。

每个入口的生效路径：选中已核实语音 → 启动一个 Nice 只读窗口 → `PAGE` 握手后 `VOICE_PREVIEW` → 受管 worker 读本地路径／媒体与元信息 → 实际退出后回送只读 FD／状态 → Nice 侧 `MediaPlayer` 异步准备、手动开始。宿主主线程不读文件、不解码，不轮询。每功能 2 订阅／4 通用句柄／2 owned（runtime 与来源 Activity 监听）／1 任务／1 权重缓存／6 会话槽（另含缓存租约与延迟任务 owner），各有 3 业务回调及 1 清理槽。长按预览相对旧码只多 1 监听和相应句柄／槽；轻点新增 2 个物理修改目标，长按共享 targets 不变。宿主沿用 2 工作线程、共享队列总声明 147→148。Nice app 沿用 1 读入 worker、1 排队请求的播放器私有读入边界；250ms 进度更新只在前台实际播放时活跃，不在空闲或滚动时更新。

每入口准入权重 24 MiB，旧长按额度不降。容量依据：WAV 回落时，先退役失败 MP3，保留最多一份 10 MiB PCM 加一份 10 MiB 最终输出，另保留原有 4 MiB 状态工作余量；标准格式不复制原件。入参及可交付输出分别限 10 MiB，WAV 另校验采样数和实际尺寸；JNI 是现有二进制，新限额不是对其瞬时分配、在途原生输出或真实 RAM 的测量。准备任务未实际退出、回调未完成、输出或 FD 清理失败时继续计费；不误删源文件，两个目录按功能 ID 区分。来源 Activity 销毁、窗关闭或账号变化使旧操作失效；FD 在 Binder 回执期间保持所有权，失败关闭留待重试。

| 全局声明 | 基准 | 本轮 |
| --- | ---: | ---: |
| 功能 | 66 | 67 |
| 声明修改目标 | 530 | 532 |
| 通用句柄 | 1339 | 1344 |
| owned | 502 | 505 |
| 任务槽 | 147 | 148 |
| 缓存条数 | 22466 | 22467 |
| 缓存权重（B） | 779862016 | 805027840 |
| 缓存权重上限（B） | 779894784 | 805060608 |

增加独立资源，而不是扩大原共享适配器或降低其他功能额度；维持 32 KiB 余量。上述数字为准入权重，非实测。

## 验证与交付边界

见[命令和结果](results.json)。SDK 检查使用真实 Android SDK／API102／Compose。语音回归使用真实生产安装器、管理器、配置和播放器代码；微信方法体、Binder、Android 窗口、MediaExtractor／MediaPlayer 及 JNI 编解码为明确替身。覆盖两种启停顺序及 20 轮、两窗互不释放、原生透传、语音重试、受管额度拒绝、部分安装回滚、在途取消／账户变化／迟到隔离、描述符关闭失败重试、无自动播放与原收藏自动播放，及全部 15 组转发桥相关用例。精确原生目标结构来自留存 APK，不等同 ART 动态验证。

本轮未运行 Gradle、未构建 APK、未操作微信、未跟踪 CI。Android/R8、实际界面／Binder／音频与同设备同操作至少 60 分钟的内存、GC、CPU、线程和帧耗时尚待验收，实机 **0/2**。先按[功能说明](../../VOICE_EXTENSION.md)测试原问题语音、正常收发语音、未下载状态和两开关分开使用。Git 提交和远端一致性以固定备份目录 `voice-playback-20261208/git-close.txt` 的实际回执为准。
