# 首页侧屏、首页扩展：双版核验

基线 `dev2@b43f147b`（Nice 1.0.139／148），2026-12-15。原先两项仅能进入 3180；现在在 `com.tencent.mm` 主进程分别要求 `HOME_SIDE_PANEL + DEX + DIRECTORY`、`HOME_EXTENSION + DIRECTORY`。只认已核验的 `HostProfile` 与正式能力清单，不授予 3220 `LEGACY_CONTRACTS`。保留原设置 ID、默认关闭、备份与附件策略；**本机源码、定向 SDK 与 JVM 通过，不代表新版微信实机验收**。

## 运行链与原生证据

`HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → features/home → PanelServices / HomeServices`，配置走原有 `configure`、账号变化及重装路径；主线程只触及已解析的 UI 合同。以用户提供的 8.0.78（3180）和 8.0.80（3220）APK 为准，DexSQL 方法／字段／调用点，JADX 定向伪代码，`dexsql decode` 的关键 Smali 与原包资源互证。未将单 DEX 的类型推断当作真实声明，也未将原始资料带入仓库。

- 扩展：`MainUI` 在 3220 有 `cp5.a1.X(ListView)` 与 `ip5.v` 两支。`ConversationListView` 继承 `ListView.setAdapter(ListAdapter):void`，保留原来的 **ListView Header** 业务，不能推成 RecyclerView 也有 Header。`jo5.y0 → cp5.a1` 的实例 `getView(int,View,ViewGroup):View` 在工作线程预解析；先解包 `HeaderViewListAdapter`，新版精确比对实际类，不以包前缀猜测、不接管异版或未知 adapter。原 Header 不重复插入、不用作普通复用行，宿主结果及异常身份不变。原有旧版 `conversation` 包分支保留。旧 observer 注销失败不释放该代；最多两列表、两观察器。
- 侧屏：同 Application 的 `LauncherUI.getInstance()`、生命周期和 `onWindowFocusChanged(boolean)`（新版在 `UIComponentActivity` 声明），`LauncherUI.i → HomeUI.t → MainTabUI.e:int` 确认当前标签。聊天 `ChattingUIFragment.a1/c1 → Z0/b1` 为不同、非静态、无参 void 进入／退出点；不是候选合并命中。固定标题 `hb/gp/coz` 按资源名缓存，关闭时比较后恢复宿主最后状态。侧屏与扩展冷挂载独立，不能用切换另一功能触发重装代替冷启动处理。
- 侧屏与置顶分组：`TaskBarContainer.o/p` 层级、标题与底部身份通过该列表的实际 TaskBar 校验。`HomeScrollTitleSuppression.Contract` 区分副标题 `0x7f0a1620 → 0x7f0a163a`、底层 `0x7f0a047a → 0x7f0a046e`；原单参／静态接口保持旧合同，按档案实例取得的 lease 才用于新版。弱 View、同 owner 多租约、最后一方交还、失败重试及宿主可见性历史不合并为全局开关。
- 原侧屏快捷动作保留专有提示、服务和通知语义，不用另一独立功能的实现替换。3220 的服务键 `gp3.c4`，`zp0.j1.v(Class):eq0.a`、`h2.Hj():m4`、`m4.b0(String)` 及按档案的 `MessageStorage`；`g9.mb`、`U3(String,long)` 是实际使用的分支，`O3` 按 msgSeq 并非同义。`Qd(long,f9)` 的序列化依赖 `f9.a1(String)` 置 `lm.d8.o` 脏位。核对账号、记录身份、原内容，借用期间按真实 setter 写入，`finally` 交还原内容和脏位；保留原条件更新回退。仅以合成游标、消息对象与替身服务验证，未操作真实记录、账号或通知。

## 额度及关联

- `FeatureResourcePlan` 在本组正式编译快照：66 项，独占 541/4096、通用 1367/8192、owned 511/8192、observe 32/4096、任务 147/2048、缓存 22982/65536、931538056/931570824 B（余 32768 B）、租约 69/1024、after 252/1024、scoped 6/1024。下述两项预算前后相同，增量 0。并行整合以最终总表为准；权重非实测 RAM。
- 侧屏：修改／通用／owned 1/32/12，7 after、3 租约（此链实际两域）、64 条／8 MiB，资源槽 32；最多两个首页会话；独立 worker 2 线程／16 任务、writer 1/2、64 主线程回调，不是共享任务扩容。
- 扩展：2/24/10，3 after、1 租约，64 条／8 MiB（头像、封面分别 32 条／4 MiB），资源槽 24；worker 3/24、搜索 2/4、writer 1/2，64 主线程回调。`home_surface_sharing` 仍 5 物理槽，绑定仅增加经审查的 3220 声明，`View.setVisibility` 的修改和只读成功阶段按原 owner 分摊，未放宽通用冲突规则。其他外观 owner 的目标共用检查不等于已验全套 UI 并开。

## 已执行验证

日志根 `W=/tmp/nice-next-home-work`，历史依赖 `SDK=/tmp/nice-dev2-entry-stage/sdk-final`，JDK 17，重型 JVM 使用 `flock /tmp/nice-next-jvm.lock`；临时文件不作为仓库依赖交付。工作目录参数重跑需换空目录。

1. `python3 -B scripts/check_home_profiles.py --sdk "$SDK" --work "$W/profiles4"` 退出 0。重编当前 core、正式清单、RuntimeServices、共享目标、首页安装器与本组生产改动，其他依赖复用保留的 SDK/API102。真实注册器、安装器、资源与会话逻辑；Android、宿主、目录、抽屉媒体／渲染、拦截和原生调用为 JVM 替身。初次 `profiles1` 因缺少 `DynamicBgContainer` 替身退出 1，补齐该类型及 `TextPaint` 后重新执行；`profiles3` 曾使用候选侧屏，不计终验。最终无候选注入，保留 `HomeExtensionRuntime` 两处既有 Kotlin 编译警告。
2. 正式清单两版合计 4874 条首页断言，每版 80 轮双功能启闭、冷挂载、标题、聊天、热配置、账号变化、11 个固定及 1 个动态故障点、错误档案、卸载失败继续计费和重试；两项 64 槽拒绝与恢复、保留旧 adapter 的 25 轮轮换、observer 半注册／注销失败、原生绑定单次与原异常、串行保存失败重试。共享可见性 240 轮、绑定与共享合同 40 轮。侧屏动作另测服务失败、两种脏位、保存返回失败／异常、setter 写后异常、条件更新及账号变化、4096+1 边界。
3. `python3 -B scripts/check_home_scroll_title.py` 退出 0：旧版跨 owner 两种顺序等 80 轮、双列表、容量、部分隐藏／恢复失败与重试；新版 20 轮异版布局拒绝、最后请求恢复。`python3 -B scripts/check_side_panel_unread_lifecycle.py --work "$W/unread-life"` 退出 0：真实 `SharedTasks/TaskOwner` 配合提取的执行器和门控，16 槽拒绝重试、取消与在途旧代、8 并发和 20 代、两条旧生产负例。`python3 -B scripts/check_home_side.py` 退出 0，仅旧版 DEX／静态接线。
4. 使用 `javac --release 17` 与 `java -ea` 对上述当前 core 执行 `HomeSideSettingChecks`、`HomeExtensionSettingChecks`，退出 0；旧 schema、本地／备份往返、八联系人及附件限制、两项天气独立。按 `FeatureResourcePlan.total` 重算上述预算退出 0。

尚待 Android/R8、微信 ART、真实页面挂载／像素触控、天气和媒体、实际账号切换与原生服务、至少 60 分钟同条件内存／GC／帧耗时复测。未运行 Gradle、未构建或安装 APK、未操作微信、未跟踪 CI。
