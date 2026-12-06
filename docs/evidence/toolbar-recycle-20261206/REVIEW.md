# 首页观察器与聊天工具栏恢复续修

## 状态与范围

- 基准：`dev@2bf1c9a2a6e0fa790e7fa10015886519dbcb6787`；Nice **1.0.139（148）**不变，微信8.0.78／3180主进程 `com.tencent.mm`。
- 固定清单：①实际证据与源码核查、②最小生产修正、③当前工作树允许验证已完成 **3/4**；④文档、备份及统一中文提交推送，以仓库外 `git-close.json` 的实际提交、远端同SHA、干净工作区和差异检查闭环后计源码交付4/4。本文不是推送成功回执。
- 用户已确认上一提交的**通讯录沉浸、隐藏条目基本实机成功2/2**。本轮保留这三处生产修正，不修改 `EntryVisibilityRuntime.java`、`EntryVisibilityTargets.java`、`BackgroundBeautyRuntime.kt`，也不修改 `HomeServices.kt`。
- 本轮首页观察器缺陷及工具栏恢复缺口已作源码修正；**历史报错未唯一归因、新版工具栏延迟／消失尚未实机验收**。不将本地替身通过记为用户设备已修好。
- 不运行Gradle、不构建APK、不操作微信、不读取用户截图、不追踪CI；来源 `/root/pl@678d1bf887926c077eceacdd17f0989f3bd402dc` 只读。

## 证据与归因边界

### 首页历史错误

只读诊断记录了 `feature.lifecycle.home_extension: IllegalStateException @ HomeExtensionRuntime.installRecycleGuard:237`。事件时间为 **2026-12-06 21:30:23.873+08**，已安装APK更新于 **22:12:02**；较晚session启动22:12:17.911，最后上报22:12:29.576。历史错误跨session保留。

因此，当前APK中的guard分支及行号不能唯一解释更新前的错误。先前“已确定Homepage observer capacity唯一触发分支”的结论已撤回。当前APK静态Smali保留在 `native/installed-guard-*.log`，只证明其自身包含的分支；不使用未经独立验证的 `installed_debug.py` 行号解析作为根因证据。脱敏时间与限制见[诊断范围](native/diagnostic-scope.json)。较晚的ENABLED状态也不证明工具栏已挂载或AppPanel按钮快照已准备。

旧源码确有一个独立、可复现的问题：adapter更换时只依赖弱集合及整代关闭注销，宿主持有旧adapter时观察器仍注册、旧转交句柄持续累积。有效[旧首页负例](controls/old-home-r2.log)退出1，命中 `obsolete adapters unregister even when externally retained`。这是源码缺陷证明，**不是历史设备报错已唯一归因或新版错误已经消失的证明**。

### 工具栏原生合同

定位采用本地DexSQL查询目标及调用者→JADX阅读上下文→Smali核对分支；命令及原始输出在 `native/`，未将APK／完整反编译源码放入仓库。

- ChatFooter在classes3，构造器经Z0完成布局；`onAttachedToWindow()`原生调用H0及C1(getKeyBordHeightPX())。
- ChattingUIFragment在classes11，`a1():void`是onEnterBegin，可能早于缓存内容可见；`L0():void`是doResume，使用真实getContentView。L0内部也可能正常提前返回，观察成功并不等于原生全部业务完成；模块仍核查附着／可见及已有动作资格。
- 本轮新增的是精确实例、非抽象、void、零参数的 `ChattingUIFragment.L0()` 与 `ChatFooter.onAttachedToWindow()` 成功观察。安装前在宿主Application的ClassLoader解析签名；目标缺失、歧义或资源拒绝进入既有失败／回滚链，不降级为轮询或猜测重载。
- 旧工具栏只依赖构造／Activity恢复与自有root附着监听。构造早于owner、同Activity缓存聊天返场不发生Activity resume，或宿主移除了Nice root时，存在未接管／不能自行重挂的源码缺口。

三条恢复路径的旧生产控制均退出1，新版分别20轮退出0，见 `checks/control-{old,current}-{resume,attached,remount}-r2.*`。这证明补丁弥补对应可达源码缺口，不冒充捕获了用户设备实际消失瞬间的调用链。

## 实现与完整运行链

配置定义／持久化／备份 → 原有HostRuntime配置通知 → FeatureRegistry → 实际安装器保持；无新增配置ID、存储格式、数据库、附件或UI页面。

### 首页

1. `HomeServices`原owner持有runtime，runtime内最多2条 `AdapterObservation`，弱持adapter、强持observer；不新增线程／Hook。
2. 对当前incoming与两个现存session的真实adapter解包HeaderViewListAdapter；仅当所有当前列表都不再使用旧adapter时注销并移出台账。双列表共用同adapter不重复注册，最后一份使用结束才释放。
3. 拒绝未被接管的第三列表发生在新增adapter资源之前。原2个列表、2个动态修改目标、2个观察器上限不扩。
4. 注册前先记台账，覆盖register后抛错；注销抛错则保留该条及原owner供关闭重试。Activity销毁／runtime销毁释放观察器。清理未完成，原HomeServices仍为DeferredCleanup，不能提前开启新代或虚报释放。
5. onChanged先检查destroyed／inactive，失败关闭后的迟到回调不再排队；原600ms最近联系人合并节奏与业务保持。

### 工具栏

1. 保留两条精确构造器、Activity resume／bootstrap及a1/c1原回复失效职责；新增L0读取当前fragment内容树，Footer原生附着成功后补接管。
2. L0恢复仅在有效代、主线程、root附着且可见时遍历；隐藏／脱离、RecyclerView、AdapterView分支剪枝，Footer子树留给原定位器。既有1024节点、32binding上限不变，不逐帧扫描。
3. 既有binding若root不在当前host，拒绝外来同tag占用后，把**原owned root**挂回当前host，不创建第二套绑定。恢复detached／panel和原重建路径；失败保留原代台账。
4. 恢复事件不冒充Activity resume，不修改resumed身份；实际按钮仍要求所属Activity已resume、未销毁／结束、Footer附着及功能开启。恢复测试补齐隐藏、脱离、非主线程拒绝及暂停点击拒绝／自身resume后一次分发。
5. 16项工具、当前原生Grid／listener／adapter itemId、相册长按作为系统拍摄、Nice胶囊快捷回复／真实发送链保持。关闭仍保留来源基础owner／提示避让，停止工具栏业务；没有改成假按钮、静态快照或整代反复重装。
6. 原有有界网格watchdog保持；本轮不引入延时重刷、循环轮询、新线程、业务网络或绘制额度扩张。真实冷启动时延与长期性能仍需实测。

## 共享与间接依赖

`SharedFloatingTargets`只为chat_toolbar加入已审查的 `ChatFooter.onAttachedToWindow():void` 分支；没有开放其他方法、包或构造重载。五目标物理分区不变，两构造器的footer／toolbar原排序保持。

附着目标全部8个直接消费者：chat_toolbar、floating_chat_header、floating_chat_footer、floating_group_statistics、four_page_immersive、swipe_quote、input_hint、me_entry_visibility。真实RuntimeServices／FeatureRegistry及精确谓词检查通过37507断言，含工具栏对7个peer的两种开启与两种关闭顺序共560轮；工具栏专门共享697断言通过。平台／API102调用体为明确JVM替身，宿主一次、原异常、观察失败隔离、容量拒绝、部分安装回滚、迟到透传和卸载失败保留重试按实际管理器执行；不代表8个生产渲染器全部设备像素验收。

间接链继续核对悬浮输入框包装／底部布局、沉浸／Monet背景及主题、提示定位、原生Grid与快捷回复会话身份。悬浮四组、首页／沉浸冷启动、首页及11关联消费者121物理目标／80轮全图重开通过。没有修改共享背景、导航恢复、通讯录沉浸或隐藏条目的生产实现，也不因日志同时出现就认定首页与工具栏互相导致。

## 预算与所有权

来自本轮**重新编译的当前core**及精确基准FeatureDefinitions的[预算驱动](reproduce/BudgetDump.java.txt)，见 `checks/budget-{baseline,current}.log`。声明仅为准入边界／权重，**不是微信RAM实测或零卡顿保证**。

| 项目 | 基准 | 当前 | 上限／说明 |
| --- | ---: | ---: | --- |
| 功能定义 | 63 | 63 | 256 |
| 独占modifying声明 | 523 | 523 | 4096 |
| handles | 1320 | 1322 | 8192 |
| ownedHandles | 498 | 498 | 8192 |
| observations | 32 | 32 | 4096 |
| afterTargets | 244 | 246 | 1024 |
| scopedTargets | 6 | 6 | 1024 |
| taskSlots | 147 | 147 | 2048 |
| cacheEntries | 22463 | 22463 | 65536 |
| cacheBytes | 777748480 | 777748480 | 777781248，余32768B |
| capabilityLeases | 66 | 66 | 1024 |
| 含专用adapter的修改分区容量总和 | 616 | 616 | 生成分区容量，不是同时已安装Hook数 |
| 含专用adapter的handle分区容量总和 | 1689 | 1693 | 增量含功能2句柄＋观察管理器2句柄 |
| floating_surface_sharing分区 | 5 | 5 | 未扩容 |

工具栏FeatureBudget由 `(1,8,3,0,1,1,8388608,2,2,0)` → `(1,10,3,0,1,1,8388608,2,4,0)`，resourceLimit由10→12。完整启用峰值：1初始化独占＋2精确构造共享订阅＋4after＋3owned（owner、DEX租约、目录租约）＝10通用；1缓存及1任务再占2个会话清理槽。未实际取得的租约／任务不提前占用。中间验证确实出现句柄及资源所有权拒绝；按两新增观察实际峰值补齐，不放大全局上限或降低其他功能能力。

工具栏32binding／32panel、每panel最多16工具、104更新callback＋cleanup1、Work1、8MiB准入权重、Drawable反射缓存上限均保持。8MiB不能严格计量View／listener间接宿主图，真实堆峰值仍待验收。

首页预算保持 `(2,24,10,0,0,64,8388608,1,3,0)`、resourceLimit24。6个原转交（Handler、worker、search、directory、persistence、HomeServices）＋lifecycle listener1＝7个转交；3after＋最多2修改＋7转交＝12通用，另2个图片BudgetCache占session清理槽，14/24。最多2个observer现由HomeServices原计费owner内的有界子台账负责，不再每次替换追加FeatureContext句柄；其数量与清理债仍可见，不把子台账说成无限免费资源。头像／封面仍各4MiB／32条，8MiB是图片缓存而非observer／所有UI总内存；不虚称观察器字节已由图片缓存精确覆盖。失败注销不释放原owner，基准最多9转交／14通用的旧移植表保留历史。

## 当前工作树验证

最终生产变动后运行的SDK及首页回归覆盖inactive gate；项目守卫也以 `project-final-r2` 复验。随后只补工具栏测试断言，重跑 `toolbar-final-r2` 五组；没有再次修改生产。交付检查发现首页验证脚本的局部deps赋值遮蔽默认编译分支，改用sdk_deps后，SDK复用home-final-r3及默认重新编译home-default-final均退出0；这是验证工具修正，不是新增业务补丁。归档时SDK1006、工具栏172及悬浮输入清单逐项一致，见[输入核对](identity/final-input-identity.json)。不将身份核对表述为新编译。

| 检查入口／证据名称 | 退出码 | 范围 |
| --- | ---: | --- |
| `NICE_SDK_OUTPUT=… python3 scripts/check_payment_page_sdk.py`／sdk-final-r2 | 0 | 全1006生产输入，真实SDK/API102/Compose，55 AAR要求、无重复类／输入漂移 |
| `NICE_HOME_SDK=… NICE_HOME_WORK=… python3 scripts/check_home_extension.py`／home-final-r3 | 0 | 25次强保留adapter替换、双列表、销毁、部分注册／注销失败重试、迟到回调、原关联80轮 |
| `python3 scripts/check_chat_toolbar_runtime.py --sdk …/runtime --work … --report-dir … --suite all`／toolbar-final-r2 | 0 | actions／owner／replies／inflight／recovery五组；回复1763、在途70、恢复2420断言，恢复三路径共60轮 |
| `python3 scripts/check_floating_install.py --sdk …/runtime --work … --suite all`／floating-final | 0 | 安装、恢复、绘制命令、阴影四组；明确平台替身 |
| `python3 scripts/check_home_cold_start.py --sdk-classes … --work … --case all`／cold-final | 0 | 首页500、沉浸140；保留既有冷启动修正 |
| `python3 scripts/check_project.py`／project-final-r2 | 0 | 当前core、配置／生命周期／预算及项目静态关联检查 |
| `python3 scripts/check_chat_toolbar.py --suite core …`／toolbar-static-final | 0 | 16工具、别名、模式、排序、备份及旧默认135断言 |
| 精确共享管理器／current-entry-sharing、current-toolbar-sharing | 0 | 37507与697断言，复用本轮当前共享源码证据，未再改共享生产文件 |
| 基准／当前BudgetDump编译与运行 | 0 | 本轮前后表，由生产FeatureResourcePlan计算 |
| 首页默认SDK/API102编译路径／home-default-final | 0 | 不依赖NICE_HOME_SDK，当前core/runtime/script重新编译及同组首页行为回归通过 |
| 三个旧工具栏恢复控制 | 各1，预期 | 缺少resume接管、附着接管、同root重挂，均命中对应业务断言 |
| 三个当前工具栏恢复控制 | 各0 | 同驱动各20轮；最终生产与测试输入一致 |

完整命令、执行时长及输出见[汇总](results.json)、`checks/*-result.json` 与工具栏[子命令回执](checks/toolbar-commands.json)。共享记录的stdout、scope保留在checks；不要把未写入旧回执的精确CLI参数补造为已记录。

### 失败记录保留

- old-home首次缺少4类平台声明，只是编译夹具失败，不算业务负例；补精确合同后的old-home-r2才命中旧观察器泄漏断言。
- home-final因夹具无Application.destroy失败；改用已注册生命周期回调后home-final-r2通过，未削弱生产注销断言。
- 工具栏中间handle／session准入失败保留在 `failures/`，修正精确申报；中间r3在最终L0方案前，仅放history，不作为最终通过证据。
- 旧生产恢复退出1是预期负例，不列入新版测试失败；`old-toolbar-final-r2`及三个单路径保存。
- 首页验证脚本默认分支的依赖名遮蔽在交付静态复核中发现，未伪造旧运行失败；两个实际可用入口修正后分别复验通过，相关脚本改动仍为8个文件。
- 失败输出保留；原生Smali／JADX摘录仅规范化末尾空行以通过Git格式检查，规范化前字节另存固定备份raw-native-logs，业务内容不变；没有吞错、放宽共享白名单、放大节点／缓存或仅为过测保留无原生语义的策略。

## 配置与版本兼容

本轮只调整内存owner／恢复事件及资源声明，配置键、类型、默认值、编解码、ConfigStore、数据库、备份／附件和宿主协议均未变，故不新增版本配置往返矩阵；既有工具栏core／完整项目配置回归通过。最低已发布兼容基线仍按 `docs/CONFIG_COMPATIBILITY.md` 记为未建立，不因本次同版本修复追溯宣称历史APK支持format3。

## 修改文件与交付

生产仅4处：FeatureDefinitions.java、SharedFloatingTargets.java、ChatToolbarRuntime.kt、HomeExtensionRuntime.kt。脚本／夹具8处：check_chat_toolbar_runtime.py、check_home_extension.py、ChatToolbarSharingChecks.java、NativeActionChecks.java、action_fixtures.py、EntryLifecycleSharingChecks.java、HomeExtensionChecks.java、home_extension_fixtures.py。另更新7份说明及本证据目录，未改版本、Gradle或依赖。

原始before备份保留；固定目录 `/storage/emulated/0/1-Nice备份/toolbar-recycle-20261206/` 的baseline-complete补齐19个基准文件，最终白名单备份／patch与Git回执由④阶段落盘。跨会话接续写入 `/storage/emulated/0/1修复中/Nice-聊天工具栏与首页观察器.md`，不另起临时接续目录。

### 实机待验收（由用户操作）

1. 保留配置覆盖安装、完整重启微信后首次进入聊天；确认无需重复进入／额外操作，工具栏及原生按钮实际可用。
2. 同Activity缓存聊天反复进退、前后台、输入框面板切换与设置返回，确认工具栏不再偶发消失，禁用不复活；原16工具及快捷回复的显示／发送另验。
3. 首页正常更换列表／进入退出后不再出现**新的**观察器错误；不要以历史日志仍存在判断新错误复发，也不能因无新日志就证明旧事件唯一根因。
4. 同开悬浮标题／输入框、沉浸、Monet、提示／隐藏条目等已关联功能，分别关闭仍保持对方效果；保持上一轮已通过的通讯录沉浸和隐藏条目。
5. Android/R8、ART实际回调／窗口及至少60分钟同设备同条件的内存、GC、帧耗时与冷启动首显延迟仍无本轮证据，均待验收。不保证零掉帧、不报虚构内存收益、不把源码交付4/4称为全部实机修复完成。
