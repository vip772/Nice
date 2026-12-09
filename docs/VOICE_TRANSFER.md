# 多选语音转发与多选语音合并

入口为「功能 → 聊天功能 → 语音扩展」的两个独立默认关闭开关。微信菜单显示「N逐条转发语音」或「N合并语音」。搜索、已开启目录均进入同一 Nice 设置页面，返回聊天功能分类。版本保持 1.0.139（148）。

这两条流程来自只读 pl/dev@`678d1bf887926c077eceacdd17f0989f3bd402dc` 的 `voiceforward/VoiceForwardFeature.kt`。原独立「聊天语音保存」及长按菜单已退役。单条 MP3 由[语音播放器](VOICE_EXTENSION.md)保存；已保存的文件不删除，合并后的保存保留。

## 使用行为

- 多选语音转发：仅当多选全部是语音时显示「N逐条转发语音」。读取原生选中顺序，选择好友或群聊后按目标、语音顺序逐条发送，沿用 Nice 的 500 ms 发送间隔；用户取消后不再发起后续发送。
- 多选语音合并：至少两条且全部是语音时显示「N合并语音」。使用 Nice 透明胶囊选择「转发」或「保存」；按选中顺序解码为单声道 24 kHz PCM，再编码 Silk。转发发送一条合并语音，保存分支继续转成 MP3。

联系人选择保留最近会话优先、备注／昵称／别名搜索、好友与群聊、联系人标签及备用头像。Nice 已开启的自定义分组只提供只读筛选快照，不为这个功能安装分组 Hook，也不要求分组功能开启。主头像为空或加载返回空时使用备用头像，关闭窗口取消两类请求并隔离迟到结果。

两个开关 `multi_voice_forward.enabled`、`multi_voice_merge.enabled` 均由统一配置与备份管理，旧备份缺字段时默认关闭。`chat_voice_save.enabled` 仅作为兼容字段读取和保存，不注册功能。

## 生效链与原生合同

支持微信 8.0.78（3180）主进程 `com.tencent.mm`，使用宿主 Application 的 ClassLoader 和原生 libxposed API102。安装在控制工作线程执行，账户为空时 WAITING 且不保留业务资源；缺失或不兼容声明安装失败并回滚。

配置写入／通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → `VoiceTransferFeature` → `VoiceTransferRuntime` → 菜单或多选回调 → `FeatureContext.submit` → 原生文件／编解码／发送 → Nice UI 回执 → 清理。

| 原生目标（实例成员） | 阶段与用途 | 共享范围 |
| --- | --- | --- |
| `com.tencent.mm.ui.chatting.component.n5.<init>(l5,List,ck5.j,View)` | 原构造器完成后记录多选资格、父组件和点击实例弱引用 | 两个多选语音功能 |
| `com.tencent.mm.ui.chatting.component.m5.onCreateMMMenu(kj5.i4):void` | 原菜单完成后按全部语音及数量条件添加菜单 | 两个多选语音功能、N转发 |
| `com.tencent.mm.ui.chatting.component.n5.onMMMenuItemSelected(MenuItem,int):void` | 精确独立菜单 ID 分流；未匹配继续宿主 | 两个多选语音功能、N转发 |

`b5.v0():void` 是完成或接受操作后调用的原生退出多选方法，不新增 Hook。`l5.onClick` 的 Smali 明确先构造 m5，再以 `(l5,List,ck5.j,View)` 构造 n5；这为原生列表和菜单父组件关联提供依据，摘录见本轮审查。

本地文件首先通过原消息 `wb0.b.Dj(e9,String,boolean):String` 查找，再回退至 `pv.p0.ej(ou5.x,String,boolean):String`。发送复用既有 `ForwardVoices`：原生语音登记、路径复制、登记完成、上传请求和 `PaymentNetwork`；普通／CDN 两个请求构造分支保留。每次排队构造和进入网络前检查本操作及账户代际，取消不会重复提交原生发送。已被微信接受的请求不承诺可撤销。

## 资源与关闭

| 功能 | 独占修改 | 通用句柄／owned | 任务槽 | 缓存条数／权重 | 目录能力 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 多选语音转发 | 0 | 9／6 | 1 | 1／24 MiB | 1 |
| 多选语音合并 | 0 | 9／6 | 1 | 1／24 MiB | 1 |

修改订阅通过精确 `forward_menu_sharing` 合同持有，不归为功能独占目标。多选每功能三个订阅及六个 owned（业务运行时、ForwardHost、主线程队列、文件 owner、生命周期监听、目录租约）。任务按实际退出计费，缓存及目录租约等待 DeferredCleanup，旧代未退出不能重开。

退役只移除独立保存的 512 KiB 缓存申报、单个任务、专用磁盘分区及两个长按菜单订阅；仍需要这些目标的 N 转发、语音预览等不受影响。两个多选功能的预算、共享上限及真实行为不变。历史引入的资源推导见[原移植审查](evidence/voice-extension/transfer-20261205/REVIEW.md)，本轮见[退役审查](evidence/voice-playback-stable-retire-save-20261209/REVIEW.md)。

每操作最多 256 条语音和 256 个目标；输入复用原有 10 MiB 本地语音源限制，生成输出最大 256 MiB。合并工作磁盘许可 2 GiB；原生 codec 调用结束后校验输出，不能据此声称 native 中间写入或峰值 RAM 被硬截断。永久输出只有在对应 UI 成功回执后保留，取消或关闭删除未确认输出。

目录最多 20,000 行，基础联系人文本及新增 JSON 元数据分别受 2 Mi UTF-16 字符边界约束；别名另受 2 Mi 字符边界，主／备头像 URL 各不超过 512 Ki 字符。每行新增元数据上限 40 Ki 字符，跨进程每页仍不超过 128 KiB。头像继续复用进程级两工作线程、32 槽队列、窗口级 2 MiB Bitmap 缓存，未新建头像线程池。

关闭先使操作及代际失效，取消业务队列，主线程清理窗口与弱绑定；工作线程结束后清除来源、临时文件和未确认输出。专用文件清理仍在途或卸载失败时保持 listener／句柄和旧代计费，在后续控制事件重试，禁止提前释放或并行安装新代。空闲不新增轮询。

## 验证与实机范围

本轮核查两个多选安装器的双向启停、组合菜单、失败回滚、在途取消、重开、逐条原生发送、合并转发及 MP3 回执；验证旧保存开关仍为 true 时也不会安装或出现菜单。见[本轮审查](evidence/voice-playback-stable-retire-save-20261209/REVIEW.md)。原三功能移植时的结果保留在[历史记录](evidence/voice-extension/transfer-20261205/results.json)。

设备复测仍由用户完成：多选真实格式、原顺序、合并保存、联系人选择以及与播放器、N 转发共存。JVM 替身不等同真实 UI、Binder、ART、编解码或长期性能。未运行 Gradle、未构建 APK、未操作微信或跟踪 CI。
