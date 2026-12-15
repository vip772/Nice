# 双版本语音预览、轻点播放、多选逐条转发和合并

2026-12-15，基准 `dev2@b43f147b`，Nice 1.0.139（148）。接续已有未提交改动，保留四个独立、默认关闭的设置、原路由与备份字段。3180 与 3220 已通过正式清单下的定向编译和 JVM 检查，微信进程及真机媒体链待验收。

## 生效链与声明

`HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → VoicePreviewFeature / VoiceTransferFeature`。仅主进程 `com.tencent.mm`，安装工作线程通过宿主 Application 的类加载器，按档案选择精确声明。每项分别需要 `DIRECTORY` 和自己的能力，`voiceProfile` 只接受已审查的消费者。N 转发复用媒体处理时要求自己的 `MESSAGE_FORWARD`。3220 不授予 `LEGACY_CONTRACTS`，未知版本拒绝。

依据用户提供的两个 APK 的离线 DexSQL 声明、JADX 和字节码。下表按 `3180 → 3220` 列出，`viewitems` 和 `component` 均在 `com.tencent.mm.ui.chatting` 下，`e9 → f9` 为 `com.tencent.mm.storage` 的消息对象。原始分析材料位于本机 `/tmp/nice-next-album-voice/` 的 `old.log`、`voice-declarations.log`、`menus.log`、`tag-definition.log`、`path-keys-ok.log` 与 `8080/`，不随源码提交。

| 功能 | 能力 | 宿主合同及行为 |
| --- | --- | --- |
| `voice_preview` | `VOICE_PREVIEW` | 实例 `viewitems.o0.a(kj5.i4 → ak5.h4, View, ContextMenuInfo)` 成功后追加菜单，`viewitems.r0.onMMMenuItemSelected(MenuItem,int)` 只处理本代菜单。`viewitems.ps → ws.c()` 读取消息，旧版保留其他行包装。 |
| `voice_playback_takeover` | `VOICE_PLAYBACK_TAKEOVER` | 收、发两类 `viewitems.bq/iq → gq/nq.T(View,gk5.d → wk5.d,e9 → f9)` 返回 boolean。原生两个入口均返回 true。仅匹配有效语音、标签、账户和页面且窗口成功接管时消费，其他情况透传。 |
| `multi_voice_forward` | `MULTI_VOICE_FORWARD` | `component.n5 → v5` 的构造器 `(component.l5 → t5,List,ck5.j → sk5.j,View)` 在原生成功后记选中身份。`component.m5 → u5.onCreateMMMenu(kj5.i4 → ak5.h4)` 仅给同一父对象且全为语音的列表添加菜单。`n5 → v5.onMMMenuItemSelected(MenuItem,int)` 再核对接收者、列表和退出组件 `b5 → j5`。逐条转发至少一条。 |
| `multi_voice_merge` | `MULTI_VOICE_MERGE` | 共享上述三处物理目标，独立菜单 ID 和操作，至少两条。合并按源顺序拼接，另选转发或保存。双版菜单有图标时优先使用 `c(int,int,int,CharSequence,int)` 返回 MenuItem 的重载。 |

`b41.y1 → w41.z1` 读取本代账号，未登录等待，切换账号后旧代失效。`VoiceMediaBindings` 缓存各代方法元数据，服务实例按次解析。原消息只读路径从 `ph5.n0 → fi5.n0.c(Class)` 取 `rn3.u0 → ep3.u0`，调用 `wb0.b.Dj → mc0.b.gk(消息,String,false)`。3220 同形的三个方法中按语音资源 `jv5.e0.u` 选择 `gk`。失效时按 `qv.h1 → vv.h1`、`pv.p0.ej → uv.p0.Hj(ou5.x.j → jv5.x.j,String,false)` 回退。`v61.d1 → q71.e1.k(String)` 返回 `v61.c1 → q71.d1`，其 `b()` 返回的 `VoiceLength` 按毫秒读。可选元数据失败仍可播放。仅显式确认后走既有 `h/u/b` 注册、完成或回滚和 `v61.o → q71.o` 构造，主线程只负责依赖 Looper 的构造。网络使用 `ForwardHost` 同档案的适配器。

## 独立性与预算

- 四项同开在两版的真实管理器与替身平台上均计 7 个物理目标（2 个长按、2 个轻点、3 个多选）、6 个生命周期监听和 2 个空闲目录租约。多选各常驻一个目录租约，两个播放器仅在操作需要时租借。每次撤销一项核对该项资源归零、其余物理 Hook 对象身份保持，再恢复。撤销目录或换未知档案会让四项全部退场。
- 两个播放器各声明 2 个修改、7 个通用句柄、5 个 owned、1 个任务、1 项缓存 / 48 MiB、1 个租约。多选两项各为 0 个独占修改、9 个通用句柄、6 个 owned、1 个任务、1 项缓存 / 24 MiB、1 个租约。合计 144 MiB 是准入权重，未测进程内存。共享目标另由受审管理器计费。本组没有新增线程、轮询、公共预算或设置。
- 入口独立清理，工作线程、媒体文件、目录读取或 UI 收尾仍在执行时保留费用并阻止提前重开。目录退出、迟到结果隔离、描述符关闭失败、卸载失败、账户等待和恢复均有测试。测试页面在 JVM 内由夹具持有，生产仍使用弱引用。

## 验证回执

仓库根目录，JDK 17，`SDK=/tmp/nice-dev2-entry-stage/sdk-final`，本机日志目录 `/tmp/nice-voice-3220-QKOCrjN7/`。`flock /tmp/nice-next-jvm.lock python3 -B scripts/check_voice_8080.py --sdk "$SDK"` 使用 Compose 插件重编 core、正式清单、管理器、语音及关联转发等 209 项当前输入，其余依赖复用既有 SDK。两版各用隔离的宿主声明和 JVM。未运行全量 Android 构建。

| 记录 | 结果与修正 |
| --- | --- |
| `preflight.log`、`pre1.log` | 均退出 1。补齐缺失的双版检查类，修正 3220 夹具转换误改菜单类名字面量的问题。 |
| `compile-r1.log`、`pre2.log`、`pre3.log` | 定向编译退出 0，运行退出 1。定位到复用 SDK 与定向编译缺少同一 Compose 插件产生的 `$stable` 字段，加入插件。 |
| `compile-r2.log`、`pre4.log` 至 `pre7.log` | 编译退出 0，各轮组合测试退出 1。3180 公共夹具缺失 `lp0.a` 返回类型已在公共层补齐。`scoped-control.log` 的强制回收对照中，来源页已释放时首轮退出 1，持有页面后连续 24 次选择器动作通过并退出 0。另有保存路径为空的问题，夹具改为等待实际完成回执。 |
| `pre8.log` | 退出 0。3220 仅在临时驱动中加入四项候选，运行器末行的正式清单字样不适用于这一轮。 |
| `formal1.log` | 退出 1。正式清单重编通过，3180 多选最近会话断言失败。多选夹具同样持有来源页，按实际加载页、联系人页和关闭回执再核对原断言。 |
| `formal2.log` | **退出 0**。第 14 行为当前输入编译，第 47、77 行分别为两版正式清单结果。两版均覆盖单条菜单双序 80 轮、两个播放器共存 20 轮、24 次目录操作、多选双序 40 轮、全部安装失败位置、容量拒绝与回滚、账户与异步清理、原文件优先与只读回退、保存和确认后原语音提交、逐条与合并顺序，以及能力逐项撤销和恢复。 |
| `formal3.log`、`formal4.log` | **均退出 0**。复读与转发共享的存储、图片路径和 VFS 替身更新后，重新执行相同的正式命令。末轮第 14 行为 209 项定向编译，第 43–47、66–77 行记录两版能力独立性、路径和最终结果。 |

3180 另运行 N 转发、预览和两项多选真实安装器共存 40 轮，包含上传构造前后取消。3220 专项运行共享目标订阅、播放器选择器、上传构造期间取消和真实语音安装器，完整 N 转发安装另验。复读按自己的 `SWIPE_QUOTE` 档案复用语音方法元数据，独立回执见 [快捷引用复读](SWIPE.md)。

两版的微信、Android、网络队列及原生编解码均为替身。未操作微信、接触真实联系人或发送。资源与能力断言无法确定历史截图中单条语音异常的原因。Android/R8、微信 ART、真实菜单与音频播放、编解码、落盘和发送、覆盖安装及两版至少 60 分钟同条件帧耗时、内存、CPU 与 GC 均待验收。
