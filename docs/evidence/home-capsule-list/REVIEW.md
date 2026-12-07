# 首页胶囊列表：功能与接入审查

## 任务现场与范围

- 目标：在「美化功能」新增「首页胶囊列表」，独立开关、默认关闭；开启后让微信首页联系人与群聊会话行呈现内缩圆角、上下留白及轻描边的胶囊视觉。参考图片仅作方向，不照搬布局、颜色或尺寸。
- 仓库：`/root/Nice`，`dev`；基准及本轮起始 HEAD：`9b13766743d5a8cee6d955bd00505438b255e390`。实施前已 fetch `origin/dev`，远端当时同 SHA；未修改 pl 来源仓库。
- 完成范围：定义、配置、Nice 页面、运行时安装器、真实目标绑定、生命周期／预算、专项验证及配置兼容验证均落地；本记录覆盖最终源码审查与待验收边界。
- 用户授权：完成后统一提交推送。约束：不运行 Gradle、不构建 APK、不操作微信、不跟踪 CI。实机操作与验收由用户承担。

## 完整生效链

`home_capsule_list.enabled=false`（统一 SettingKey／ConfigSchema，备份 INCLUDE）→现有配置通知与 `FeatureRegistry.apply`→`FeatureDefinitions` 唯一 APPEARANCE 定义及 `RuntimeFeatures` 绑定→`HomeCapsuleFeature`／`HomeCapsuleRuntime` 通过 `FeatureContext` 安装→共享宿主列表绑定包装器→仅符合目标条件的原生行设置 Outline 与 overlay 细描边→关闭时撤销本功能仍持有的 View 状态并释放登记资源。

- 配置：ID `home_capsule_list`；路由 `home-capsule-list`；标题「首页胶囊列表」；Boolean `home_capsule_list.enabled`，默认 `false`，`BackupPolicy.INCLUDE`。页面使用项目 `MonitorSection`／`MonitorSwitchRow` 与当前 MaterialTheme；分类、搜索、已开启目录从统一定义生成。
- 宿主范围：微信主进程 `com.tencent.mm`，仅宿主 3180。通过应用 ClassLoader 精确解析两个实例方法 `getView(int, View, ViewGroup): View`：`jo5.y0`、`com.tencent.mm.ui.conversation.o2`；仅修改返回值的成功包装，先 `call.proceed()` 恰执行一次，保留原异常和结果。只接受 `ConversationListView` 及其 LauncherUI 上下文；只装饰资源 ID `cj0`／`cj1` 的会话行。不具备所需方法／版本时安装失败并回滚，不退化到全局 Adapter、visibility 或任意列表。
- 原生证据：3180 DEX 读取确认 `jo5.y0.getView` 先以 `row.getTag()` 复用原生 holder，再绑定会话；因此实现不包裹根行、不替换普通 `tag`、不覆盖点击／长按。`cj0` 为 `0x7f0a16a8`（常规会话行），`cj1` 为 `0x7f0a16a9`（会话文件夹行）。文件夹中其他内部 `cj0` 不作为独立列表行重复处理。
- 视觉实现：保留原布局高度、背景、padding、foreground、alpha、translation、内容与触摸监听；使用原行 Outline 做上下约 4dp、左右约 8dp 内缩圆角裁剪，并在原生 overlay 绘制细描边，圆角上限 24dp，描边颜色跟随系统日夜及 Nice Monet divider。不开新的卡片底色、阴影、编辑器或头像重排。此为源码设计，实际观感与是否恰好达到每一设备所需视觉仍待用户实机验收。
- 安装／重入：安装及 Launcher resume 进行合并的一次可见列表接管；遍历上限 1024 个节点、深度 32，遇到精确目标 ListView 后只访问其可见子项，不遍历消息内容／联系人子树，不轮询、不在每帧扫描。getView 主线程路径为常量身份与 tag 检查；新行才分配状态对象，重复绑定复用并避免重复监听／重绘申请。
- 生命周期：状态按行由独有 resource-ID tag 持有；运行时弱索引只保存 Boolean，避免 Drawable callback 经 ViewOverlay 反向强持有行。布局监听只在尺寸改变时更新 overlay bounds；列表监听用于重新附接。`FeatureContext.own`、`context.cache(owner)`、`DeferredCleanup` 与两个有界 `KeyedCallbacks` lane 管理安装、更新及清理。关闭使代际失效后逐行移除 overlay／布局监听，并仅在 Outline 仍由本功能持有时恢复原 Outline 与 clip 值；比较式恢复不覆盖其他 owner 后续写入的值。失败对象保留索引与预算，等待清理重试，不虚报释放。
- 明确覆盖边界：`po5.o` 与 unreadmode 的 Recycler 绑定路径未接入；本实现不是所有首页 Recycler 变体的通用改造。本代仍需恢复的存活会话行对象若超过 128 个状态容量（包括暂时离屏的复用行），或同时需管理的目标列表超过 2 个，按设计拒绝并回滚当前功能，不驱逐仍有恢复义务的行。容量不是微信完整会话数保证。

## 预算与性能审查

`HomeCapsuleSettings.STATE_BYTES = 128 × 2048 + 8192 = 270336 B = 264 KiB`。这是缓存准入权重而非进程 RAM 实测：最多 128 行的行状态、Outline／Paint／RectF／Drawable 与布局监听估算，加固定列表／管理器开销；不持有 bitmap、Activity、会话内容。`FeatureBudget(0,4,1,0,0,1,270336,0,1,0)`：不新增独占修改目标；两个已审查共享绑定由共享适配器计物理目标；4 个通用句柄覆盖订阅／观察与相关注册，1 个 owned 清理对象、1 条缓存、1 个 after 目标，0 任务、0 能力租约。更新与清理队列各 1 个有界槽。资源限额 5，不放宽通用冲突检查。

- 功能数 63→64；美化定义 12→13。
- 声明缓存权重 777748480→778018816 B；上限 777781248→778051584 B；保持余量 32768 B。缓存权重只增加本功能 270336 B，没有削减其他功能能力，也没有把申报量描述为实测内存。原总余量仅 32 KiB，不足容纳 264 KiB：已有首页扩展与沉浸的媒体额度承担独立图片／解码持有，不能转借后仍宣称保留其峰值；本功能也已用弱标量索引消除行状态双持有，不为既有多媒体缓存重复计费。因此只给总上限增加本功能所需权重，保留原余量，不放大绘制或目标额度。
- 最终项目统计：修改目标 523、通用句柄 1326、owned 499、能力租约 66、任务 147、缓存条目 22464，实际预算限制由项目计划生成。共享物理目标仍按既有 `home_surface_sharing` 管理，允许列表只精确加入本 owner 的会话绑定。
- 稳定主线程绑定仅做目标身份、ID、tag、资源密度／主题快照和现有状态检查；没有磁盘／网络、反射查找、图片处理、线程池或后台唤醒。后台／启动接管有明确节点和深度上限。没有设备测量，不能宣称无掉帧、内存收益或60分钟稳定性。

## Hook／共享与独立性

- 调用链审查不止按方法名判断：共享适配器调用顺序保持 `home_extension`=0、`home_text_color`=1、`four_page_immersive`=2、本功能默认=3；两个合法 binding 目标经 owner 精确授权，物理目标仍由共享管理器去重。无关 adapter、visibility 及陌生 owner 继续拒绝。
- 本轮胶囊专项使用真实 Registry／RuntimeServices／共享管理器及胶囊真实安装器，并以其他直接 owner 订阅检查两种启用／关闭顺序和独立释放。既有首页扩展关联回归还验证 11 个相关消费者、121 个物理目标及 80 次全图重开；冷启动首页 500 项、沉浸 140 项回归通过。它们是管理器／JVM 的局部证据，不证明其他生产渲染器在真机上的完整同开外观。

## 配置与版本降级兼容

- 本功能只增加一个兼容协议支持的 Boolean 字段；没有新数据库、附件或 format 迁移。生产配置格式保持 format 3；备份纳入新字段。
- 使用固定前版真实 ConfigStore 与当前工作树真实 ConfigStore，通过既有存储专项完整 AtomicFile／SQLite／PNG／备份替身，对开／关状态分别验证：保留存储→前版编辑保存→升级；备份→前版导入／编辑／导出→升级。四案例全部通过，每例 4 个既有附件保持；89 项既有 ConfigStore 断言和失败回滚等既有专项通过。详细报告及命令输出见验证归档。
- 兼容测试证明已验证的本地前版／当前工作树往返，不建立最低已发布兼容基线。仍未修改的 format 2 APK 不能直接读 format 3；不能追溯宣称所有更旧版本可覆盖降级。Android 实际 SQLite／AtomicFile 与设备导入未由这些替身验证。

## 本地验证证据及边界

实际验证输入为当前工作树的生产源码；SDK validation 校验 1010 个生产输入，使用 55 个 AAR 要求，无重复类。输出根 `/tmp/nice-home-capsule-20261207/`，本地证据副本由固定 Nice 备份归档：

| 验证 | 结果 | 证据／边界 |
| --- | --- | --- |
| SDK/API102/Compose 定向全量编译 | 退出 0 | `sdk-final.log`；1010 输入、55 AAR，无重复类；不是 Gradle／APK／R8 |
| 胶囊真实 owner／共享管理器专项 | 18,871 assertions，退出 0 | `runtime-review.log`；两个绑定、48 次启停、3,888 次绑定、状态幂等、原 tag／背景与 compare-restore、迟到回调、128 行和 2 列表到限／超限拒绝、文件夹行／非首页列表隔离、原生异常同对象传播、失败回滚、清理债重开、直接共享 owner 启停；JVM 平台及宿主方法体替身 |
| 项目全量检查 | 退出 0 | `project-delivery.log`（本次重跑；原 `project-ready.log` 保留），JDK 17 `scripts/check_project.py`；预算／定义／项目 guardrails |
| 首页扩展关联与共享图回归 | 退出 0 | `home.log`；11 个相关消费者、121 物理目标、80 次全图重开；不证明真机像素 |
| 首页冷启动与沉浸关联回归 | 退出 0 | `cold.log`；首页 500、沉浸 140 断言；不证明 ART 或显示 |
| 配置／备份跨版本往返 | 退出 0 | `restore-final.log`、`compatibility-final.json`；4 个胶囊配置路径，前版与当前 format 均为3，各例4附件；平台替身边界如上 |
| 差异格式 | 通过 | `git diff --check` |

过程中已证实并修正一次生产生命周期缺陷：关闭后重复 `close()` 曾反复排入 restore，导致重开受旧代约束；现已验证重复 close 幂等与旧代清理。另有 SDK 参数／测试平台替身缺接口及固定预算期望未同步等验证环境／检查维护问题；已通过相应有效检查，不将其描述为生产业务缺陷，也不删除历史失败记录。

## 交付与实机验收边界

- 源码、本地编译／静态及 JVM 行为、配置往返完成；本轮不运行 Gradle、不构建 APK、不操作微信。
- 尚无 Android/R8 构建、微信 ART 实际 Hook、真实联系人与群聊行显示／点击／长按／滚动复用、与头像／沉浸／首页扩展／悬浮窗标题和底栏双向同开实机证据。胶囊效果、不同系统主题与资源行的视觉结果、功能关闭后设备恢复都须用户实机确认。
- 至少 60 分钟的同设备、同宿主版本、同刷新率关闭／单开／多开／启停测量（内存、GC、CPU、帧时与卡顿）尚未进行；不得以编译或专项通过替代。
- Git 交付以包含本记录的提交和固定备份目录 `git-close.json` 的联网远端同 SHA／干净工作区回执为凭；本文件自身不是提交或实机验收证明。

## 最终证据归档

- 可复核的命令／返回码／结果见 [results.json](results.json)，通过日志保存在 `logs/`；跨版本报告见 [compatibility-final.json](compatibility-final.json)，SDK 输入与编译范围摘要见 [sdk-summary.json](sdk-summary.json)。
- 交付复核实际补跑胶囊专项（18871断言）及JDK17项目检查（退出0）；其余有效结果复用同生产输入的已有证据，不冒充重新执行。补充容量、上下文与异常测试仅改JVM驱动，生产SDK的1010项输入未变。
- 固定备份 `/storage/emulated/0/1-Nice备份/home-capsule-20261207/` 中保留早期 `before/`，另从Git精确重建 `baseline-git/`，归档最终修改、全部新增文件、差异、通过及历史失败日志。原始微信反编译／Smali只保存在本机临时工作目录，不提交第三方代码或用户截图。
- 原配置验证曾因不合适的平台替身缺接口阻塞，已复用存储专项完整替身解决；本次根文档更新亦出现一次脚本断言中止，随后只修正文档更新顺序，没有改动生产实现或放宽检查。
