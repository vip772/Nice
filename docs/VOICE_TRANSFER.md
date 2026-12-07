> 本轮菜单名称调整（保持1.0.139／148）：仅微信多选菜单改为“N逐条转发语音”“N合并语音”；设置页仍为“多选语音转发”“多选语音合并”，“保存语音”保持。菜单ID与业务不变，完整语音／转发关联回归已通过，真实显示待用户验收，见[本轮证据](evidence/red-packet-details-20261207/REVIEW.md)。下方移植记录为原时点。

# 聊天语音保存、多选语音转发与多选语音合并

入口为「功能 → 聊天功能 → 语音扩展」。在原有三项之后增加「聊天语音保存」「多选语音转发」「多选语音合并」三个独立开关，默认关闭，没有额外设置子菜单。搜索、已开启目录及恢复路由均进入同一个 Nice 主题页面，返回聊天功能分类。版本保持 1.0.139（148）。

来源是只读 pl/dev@`678d1bf887926c077eceacdd17f0989f3bd402dc` 的 `voiceforward/VoiceForwardFeature.kt`。本轮接入这三个指定分支；已有 N转发、语音预览、转文字及伪造时长保留各自配置与行为。移除来源菜单特征标记，使用 Nice 的设置、联系人选择及聊天胶囊外观。

## 使用行为

- 聊天语音保存：长按语音消息，在菜单选择「保存」。读取原生消息对应的本地文件，MP3 直接复制，其余按来源 24 kHz Silk → MP3 流程处理。保存到微信外部媒体目录 `Nice/Voice`，通常是 `/storage/emulated/0/Android/media/com.tencent.mm/Nice/Voice/`；完成时提示实际路径。
- 多选语音转发：仅当多选全部是语音时显示「逐条转发语音」。读取原生选中顺序，选择好友或群聊后按目标、语音顺序逐条发送，沿用 Nice 的 500 ms 发送间隔；用户取消后不再发起后续发送。
- 多选语音合并：至少两条且全部是语音时显示「合并语音」。使用 Nice 透明胶囊选择「转发」或「保存」；按选中顺序解码为单声道 24 kHz PCM，再编码 Silk。转发发送一条合并语音，保存分支继续转成 MP3。

联系人选择保留最近会话优先、备注／昵称／别名搜索、好友与群聊、联系人标签及备用头像。Nice 已开启的自定义分组只提供只读筛选快照，不为这个功能安装分组 Hook，也不要求分组功能开启。主头像为空或加载返回空时使用备用头像，关闭窗口取消两类请求并隔离迟到结果。

三个开关分别是 `chat_voice_save.enabled`、`multi_voice_forward.enabled`、`multi_voice_merge.enabled`，均进入统一配置与备份。全部八种开关组合独立；旧备份缺字段时默认关闭。

## 生效链与原生合同

支持微信 8.0.78（3180）主进程 `com.tencent.mm`，使用宿主 Application 的 ClassLoader 和原生 libxposed API102。安装在控制工作线程执行，账户为空时 WAITING 且不保留业务资源；缺失或不兼容声明安装失败并回滚。

配置写入／通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → `VoiceTransferFeature` → `VoiceTransferRuntime` → 菜单或多选回调 → `FeatureContext.submit` → 原生文件／编解码／发送 → Nice UI 回执 → 清理。

| 原生目标（实例成员） | 阶段与用途 | 共享范围 |
| --- | --- | --- |
| `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4, View, ContextMenu.ContextMenuInfo):void` | 宿主成功返回后添加保存菜单，记录真实 MenuItem 和语音绑定 | N转发、脚本菜单、群聊分析、修改聊天记录、语音预览、菜单排版、聊天语音保存 |
| `com.tencent.mm.ui.chatting.viewitems.r0.onMMMenuItemSelected(MenuItem,int):void` | 只消费本功能 MenuItem，其余继续宿主 | 上述菜单业务所有者，菜单排版不订阅点击 |
| `com.tencent.mm.ui.chatting.component.n5.<init>(l5,List,ck5.j,View)` | 原构造器完成后记录多选资格、父组件和点击实例弱引用 | 两个多选语音功能 |
| `com.tencent.mm.ui.chatting.component.m5.onCreateMMMenu(kj5.i4):void` | 原菜单完成后按全部语音及数量条件添加菜单 | 两个多选语音功能、N转发 |
| `com.tencent.mm.ui.chatting.component.n5.onMMMenuItemSelected(MenuItem,int):void` | 精确独立菜单 ID 分流；未匹配继续宿主 | 两个多选语音功能、N转发 |

`b5.v0():void` 是完成或接受操作后调用的原生退出多选方法，不新增 Hook。`l5.onClick` 的 Smali 明确先构造 m5，再以 `(l5,List,ck5.j,View)` 构造 n5；这为原生列表和菜单父组件关联提供依据，摘录见本轮审查。

本地文件首先通过原消息 `wb0.b.Dj(e9,String,boolean):String` 查找，再回退至 `pv.p0.ej(ou5.x,String,boolean):String`。发送复用既有 `ForwardVoices`：原生语音登记、路径复制、登记完成、上传请求和 `PaymentNetwork`；普通／CDN 两个请求构造分支保留。每次排队构造和进入网络前检查本操作及账户代际，取消不会重复提交原生发送。已被微信接受的请求不承诺可撤销。

## 资源与关闭

| 功能 | 独占修改 | 通用句柄／owned | 任务槽 | 缓存条数／权重 | 目录能力 |
| --- | ---: | ---: | ---: | ---: | ---: |
| 聊天语音保存 | 0 | 3／1 | 1 | 1／512 KiB | 0 |
| 多选语音转发 | 0 | 9／6 | 1 | 1／24 MiB | 1 |
| 多选语音合并 | 0 | 9／6 | 1 | 1／24 MiB | 1 |

修改订阅通过精确 `forward_menu_sharing` 合同持有，不归为功能独占目标。多选每功能三个订阅及六个 owned（业务运行时、ForwardHost、主线程队列、文件 owner、生命周期监听、目录租约）；保存是两个菜单订阅与一个运行时 owner。任务按实际退出计费，缓存及目录租约等待 DeferredCleanup，旧代未退出不能重开。

全局缓存声明从 693,338,112 B 增至 744,194,048 B，上限从 693,370,880 B 增至 744,226,816 B，增加 48.5 MiB、仍余 32 KiB。功能数 58 → 61，聊天分类 22 → 25。额度是准入权重，不是设备 RAM。完整持有推导、共享目标迁移和专用适配器变化见[资源审查](evidence/voice-extension/transfer-20261205/REVIEW.md)。

每操作最多 256 条语音和 256 个目标；输入复用原有 10 MiB 本地语音源限制，生成输出最大 256 MiB。保存工作磁盘许可 512 MiB，合并工作许可 2 GiB；原生 codec 调用结束后校验输出，不能据此声称 native 中间写入或峰值 RAM 被硬截断。永久输出只有在对应 UI 成功回执后保留，取消或关闭删除未确认输出。

目录最多 20,000 行，基础联系人文本及新增 JSON 元数据分别受 2 Mi UTF-16 字符边界约束；别名另受 2 Mi 字符边界，主／备头像 URL 各不超过 512 Ki 字符。每行新增元数据上限 40 Ki 字符，跨进程每页仍不超过 128 KiB。头像继续复用进程级两工作线程、32 槽队列、窗口级 2 MiB Bitmap 缓存，未新建头像线程池。

关闭先使操作及代际失效，取消业务队列，主线程清理窗口与弱绑定；工作线程结束后清除来源、临时文件和未确认输出。专用文件清理仍在途或卸载失败时保持 listener／句柄和旧代计费，在后续控制事件重试，禁止提前释放或并行安装新代。空闲不新增轮询。

## 验证与实机范围

当前完整 SDK/API102/Compose 997 个输入、JDK17 项目检查、语音及全部 15 套转发桥关联、既有胶囊选择检查均通过；编译后的生产输入变化为 0。本轮保留了备用头像常量可见性编译失败及专用清理等待遗漏的测试失败，原因、修正和最终证据见[审查](evidence/voice-extension/transfer-20261205/REVIEW.md)与[结果](evidence/voice-extension/transfer-20261205/results.json)。

用户后续统一实机验收：三个新功能各自单开及同时开启；不同语音格式、原始次序、转发多目标、合并转发／保存和真实声音／时长；主头像失败的备用加载、搜索／标签／分组和大名单分页；与原有语音及 N转发菜单同开后分别关闭；准备／发送中取消或停用、账户切换、重开及备份恢复。实机新功能为 0/3，不能将 JVM 替身 codec 的复制结果算作真实编解码通过。

本轮不运行 Gradle、不构建 APK、不操作微信、不跟踪 CI。Android/R8、ART、真实 UI／Binder／HTTP／音频以及同设备、同微信版本、同刷新率至少 60 分钟的内存、线程队列、GC、CPU、帧耗时与滚动流畅度仍待验收。
