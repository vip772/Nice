# 消息文本颜色

## 范围与入口

- 来源：只读 `/root/pl` 的 `dev / 678d1bf`，`MessageTextColorFeature.kt`。来源版本以本轮来源哈希证据为准。
- 入口：功能区 → 聊天功能 → 文本颜色 → 消息文本颜色。
- “文本颜色”是分类，不提供分类总开关；其中的开关仅属于“消息文本颜色”，默认关闭。
- 四项颜色为左侧浅色、右侧浅色、左侧深色、右侧深色。保留来源默认值 `#FF000000 / #FF000000 / #FFFFFFFF / #FF000000`。
- 支持 6/8 位 HEX 和最多两色的水平渐变；规范化大写、重复双色折叠，使用 Nice 的 `GradientEditor` 和 Material3 主题。不新增发送、网络或聊天数据存储能力。

## 完整生效链

`MessageTextColorSettings` 五项配置（全部 INCLUDE 备份）→ `SettingsModel.update` / ConfigStore → 原有配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 的 `message_text_color` → `MessageTextColorFeature.install` → `MessageTextColorRuntime.install`。

运行条件：受支持的微信 3180 主进程、宿主 Application/ClassLoader 已就绪、配置开启、资源准入成功。安装在工作线程，资源 ID、ColorStateList 元数据及宿主深色模式方法在安装期解析；精确目标为实例 `com.tencent.mm.ui.chatting.adapter.k.E0(vv5.s0,int):void`，通过原生 API102 的共享成功观察 `context.after` 安装。宿主失败不着色，原异常保持；非主线程回调不操作视图。本轮指定的 8078 APK 仅用于验证宿主深色方法的真实分支，不扩大本功能的版本支持声明。

深浅模式优先读取微信自身 `com.tencent.mm.ui.gk.D():boolean`（静态零参方法）；该判定覆盖微信“跟随系统”与独立深色设置。仅当宿主方法缺失、签名不符或调用失败时回退到当前行根视图 `Context.resources.configuration.uiMode`。反射方法只在安装期解析，绑定时不重复查找类／方法。

正常定位使用来源的 full-bind 目标；DEX 备用定位复用 Nice 的能力租约和安装失败回滚，不独立创建定位线程。`MessageTargets.full()` 同时复用于原消息详情绑定，未改变其 full/payload 返回集合。

## 业务保留与 Nice 适配

保留左右／深浅选择、正文优先资源 ID、来源 fallback 优先级、普通文字／语音／引用／笔记接龙／VoIP／聊天记录标题、Neat 包装控件、链接／话题 span 的前景处理和横向 shader。消息模型与来源仅包名不同的核对见本轮证据。

Nice 必需适配：

1. 原配置和独立 Hook 改为统一定义、备份和共享成功观察，移除对旧项目设置与全局组件的运行时依赖。
2. 视图／根／原生消息以有界弱表登记，使用拥有者回调和逐项比较恢复；关闭不覆盖宿主后写，旧代未清完不允许绕过重装。
3. 与莫奈交接前景基线：先交还原生 text/link，再设置已有前景保护标志；关闭归还后重入莫奈原有脏队列，不新增轮询／延迟重刷。部分交接异常也重新登记受影响目标。
4. native talker 优先；字段缺失才从最多8层 ContextWrapper 的 Activity `Chat_User` 取备用会话。**不复制来源共享 chatPage.currentTalker 全局状态**；嵌入式聊天同时缺原生 talker 的场景属于未证明等价边界，不能宣称覆盖所有宿主变体。
5. 超出已审查状态／扫描容量时拒绝本次着色并保留原生状态，而不是无限扫描或驱逐恢复义务。异常通过原有脱敏错误通道报告，不记录内容。

## 生命周期与预算

单功能申报 `FeatureBudget(0,4,3,0,0,1,2097152,1,1,0)`，会话槽5。正常4槽：平台回调资源、renderer、延迟缓存包装、成功观察；备用定位租约占第5槽。两个 own 和备用租约最多3个转交，连同after最多4个通用句柄。无私有线程和业务 submit，修改型Hook为0；共享物理Hook沿既有适配器计数。

- 恢复目标256、绑定根128、弱原生消息128；反射表／集合各256；原生 getter/field 元数据最多64个类，每类7个 getter 和12个 field，包括缺失项。
- fallback 每次绑定累计512个节点、深度32；对象图最多128对象，集合最多128元素；源码原有3/4层对象图深度保留。资源 ID 的宿主 `findViewById` 内部遍历不计入自定义 fallback 额度，仍需实机评估。
- 每个原始 ColorStateList 最多32状态、64状态项，colors/states长度一致；文字／链接均检查，并在莫奈交接后再次检查。
- shader每目标最多2次补测，无轮询；更新回调跨代静态额度256，清理回调1。关闭取消更新，主线程逐项归还。失败保留恢复债务和2MiB计费，下次控制事件重试。
- `FeatureContext.cache(DeferredCleanup)` 仅在 owner 实际清理完成后释放权重，避免异步或失败清理提前计费归零。

全局防误配缓存上限由96MiB调整为98MiB；新增固定2MiB权重，不缩减任何已有功能额度。按整合前工作树，已有声明100237312字节，加入后102334464字节；98MiB为102760448，余额425984字节。正式数值以本轮 `budget-report.txt` 为准，远端整合后需重新核算。

2MiB为管理器的保守**权重准入值，不是进程RAM／深堆上界**：状态列表、元数据、回调和表结构的估算见审查。宿主原始 shader、共享 ColorStateList、ClassLoader 图只保存必要恢复引用，没有复制宿主位图；外部引用可能延长宿主资源寿命，因此长期内存／GC和实际 native shader 占用仍须同条件实机测量。

## 验证与交付边界

验证命令、输入哈希、失败修正、预算和提交状态见 [审查](evidence/message-text-color/REVIEW.md) 与 [交付](evidence/message-text-color/DELIVERY.md)。不运行 Gradle、不构建本地 APK、不操作手机、不跟踪 CI。

本地 SDK/JVM 不替代 Android/R8、ART Hook、实际像素和至少60分钟性能验收。关闭／单开／与莫奈及关联功能同开、双向启停、深浅色、搜索／浮窗路径、嵌入会话、横竖屏／大字体和备份恢复后的实际显示，均列实机待验收。
