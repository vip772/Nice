# 首页悬浮底栏移植审查

> 本文及同目录原 `summary.json`、`budget.json`、输入清单和日志保留远端整合前 `45aa820`／1.0.120（129）的历史快照。用户随后授权拉取远端适配并提交推送；1.0.121（130）整合 `0d20f6b` 后的预算、当前工作树验证及 Git 交付以[交付记录](DELIVERY.md)和 `integrated/` 证据为准，旧七组结果不转记为整合版验证。

基准：`dev` / `45aa8200357ab6a23fa3d103b9c230b64e6286ad`。版本：Nice 1.0.120（129）。本轮保留原会话未提交的移植代码并完成收尾，不暂存、不提交、不推送，不拉取远端，不操作手机，不运行 Gradle／本地 APK 构建，不追踪 CI。

功能范围和设备验收步骤见[功能说明](../../../FLOATING_HOME_BAR.md)。本轮使用 Nice 专属协作技能；固定清单为①核对现场、②生命周期／共享状态收尾、③最终本地验证、④证据及本地交付。最终状态以下表和验证汇总为准，不用旧会话的中间结果替代最终工作树结果。

## 来源与实现

只读来源为用户附件解包后的 WeKit 源码。核心 `ReplaceNavigationBar`、`FloatingBottomBar`、`ViewBackdrop`、捕获状态、拖动、高光和液态玻璃依赖均有对应实现；没有可靠的附件上游 Git 提交号，使用原文件 SHA256 清单标识读取输入。原 12 个参数加 Nice 独立启用开关共 13 项，全部 INCLUDE，保留默认值、范围、页面重排／隐藏、角标、双击主页、发现长按、自动隐藏及玻璃效果。

Nice 接入链为统一配置／备份 → 宿主通知 → HostRuntime.refresh → FeatureRegistry.apply → FloatingHomeBarFeature → HomeBarOwner → 原生导航事件 → HomeBarUi → app 的 ComposeHomeBar。二级父页、三级配置页及页面管理弹窗复用 Nice 主题、开关和滑块；runtime 保持 Android-only，不引用 Compose／设置 UI。反射工厂已添加精确保留规则。

结构设置按来源在下次启动应用到新分页适配器；外观、动画及莫奈快照通过既有配置事件更新本代。已创建的原生位置缓存不热解释。关闭时恢复当前逻辑页、原生子控件及角标；分页恢复状态机保留每个完成阶段和不确定的 detach／attach 结果，避免含原生副作用的盲目重放。

Compose 生命周期及资源分开管理：观察／传感器、组合、Lifecycle、ViewModelStore、父容器和图形预约分别尝试清理，失败保留待清理实例及计费。参数更新合并主线程回调，滚动不做全树扫描。每代最多 2 窗，每窗至多 16 原生子控件、4 磨砂 claim；图标发现 128 节点、挂载磨砂发现 4096 节点；启动、刷新、清理各一个合并回调。没有新后台任务槽、线程池或空闲轮询。

## 真实宿主目标及共享

目标为微信 8.0.78（3180）主进程，实际宿主 ClassLoader，原生 libxposed API102。安装器在工作线程固定签名校验，DEX 备用仅针对已有名称／签名／锚点，缺失或歧义时回滚。原始 APK SHA256 为 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`；52 项成员合同及分页／磨砂方法体检查通过，所需 6 个保留 DEX 与 APK 的 17 个根 DEX 条目匹配。

| 真实声明类／签名 | 类型及阶段 | 归属／共存 |
| --- | --- | --- |
| `MainTabUI.d():void` | 修改包装；创建前冻结页集，成功后挂载 | 底栏独占 |
| `MainTabUI.a(int):void` | 逻辑页转换，宿主至多一次 | 底栏外层、沉浸内层 |
| `MainTabUI$TabsAdapter.getCount():int`／`getItem(int):Fragment` | 页数／逻辑页映射 | 底栏独占 |
| `TabsAdapter.onPageScrolled(int,float,int):void` | 映射后调用，成功更新滚动状态 | 底栏独占 |
| `TabsAdapter.onPageSelected(int):void` | 位置转逻辑索引，成功更新目标 | 底栏外层、沉浸成功观察内层 |
| `TabsAdapter.onTabClick(int):void` | 点击／动画作用域 | 底栏独占 |
| `WxViewPager.setCurrentItem(int,boolean):void`／`setCurrentItemNotify(int,boolean):void` | 逻辑页转实际位置 | 以实际继承声明为目标，底栏独占 |
| `LauncherUIBottomTabView.k(int)`／`i(int)`／`j(int)`／`f(boolean):void` | 本代渲染时接管数字／红点，关闭回交 | 底栏独占；莫奈图标着色是间接依赖 |
| `taskbar.ui.l0.onAnimationStart(Animator):void`／`b0.n(boolean):void` | 宿主成功后更新最近使用显隐 | 底栏独占 |
| `ConversationListView.onScroll(AbsListView,int,int,int):void` | 原生成功后读滚动方向 | 底栏外层、分组内层；原分组入口为 exclusiveModification，经同一共享管理器适配 |
| `ConversationListView.onScrollStateChanged(AbsListView,int):void` | 记录手势状态 | 底栏独占 |
| `po5.y.onScrolled(RecyclerView,int,int):void`／`onScrollStateChanged(RecyclerView,int):void` | 原生成功后更新滚动状态 | 底栏独占；与分组为列表状态间接依赖 |
| `FrostedContentView.getFrostedEnabled():boolean`／`setFrostedEnabled(boolean):void` | 保留逻辑请求，临时抑制绘制字段 | 两功能分别持有 claim，共用 getter／setter 物理目标 |
| `FrostedContentView.a(boolean,int,float):void` | 仅替换抑制 Boolean，其余几何／颜色参数原样执行 | 底栏独占，setter 重入受 nativeDepth 保护 |

22 个 Hook 订阅均经 FeatureContext.modify；私有 helper 名称虽为 after，其实际资源类别仍是 modify。5 个物理目标经精确 SharedHomeBarTargets 管理，仅准入底栏／沉浸／分组的相应目标；真实当前单开为 17 个独占加 5 个共享。修改、独占修改、after、observe 和 scoped 的冲突检查保持，不扩大任意所有者／重载资格。共享分发底栏先于分组／沉浸，宿主异常原样传播，失败不发成功观察，宿主至多一次。

NativeFrostHandoff 对共享视图只存弱键、方法、请求值和 owner token；最多 32 个弱视图、每个最多 2 owner。底栏最多 8 claim、沉浸最多 16，正常并集不超过 24。关闭其中一项保留另一项抑制；最后一个关闭时比较恢复。恢复失败保留原 owner claim，后续控制事件显式重试。宿主 getter→布局配置→setter 不把临时 false 写成新意图；宿主操作成功后才发布请求，写前或写后抛错不提前污染恢复值。

## 预算核算

下列为声明／准入容量，不是已安装 Hook 数量，也不是设备 RAM/GPU/CPU 实测。完整算术见[预算清单](budget.json)。

| 类别 | HEAD 原声明 | 本轮增量 | 当前声明／上限 |
| --- | ---: | ---: | ---: |
| 功能 | 32 | 1 | 33／256 |
| 独占修改额度 | 393 | 20 | 413／4096 |
| 通用句柄 | 1007 | 25 | 1032／8192 |
| 转交句柄 | 409 | 3 | 412／8192 |
| observe／after／scoped | 32／204／4 | 0 | 原上限不变 |
| 后台任务槽 | 58 | 0 | 58／2048 |
| 缓存／图形条数 | 21755 | 34 | 21789／65536 |
| 缓存／图形权重 | 95.59375 MiB | 136 MiB | 231.59375 MiB／232 MiB |
| 能力租约 | 41 | 2 | 43／1024 |

新功能通用句柄：22 订阅 + 2 租约 + 1 主所有者 = 25；转交句柄为上述两租约与所有者，共 3；能力为 DEX 与 HOME_BAR_RENDER。共享适配器额外独立持有 5 个物理槽；生成修改分区总容量 449→474、handle 分区 1299→1329。两窗共享一个代际的 Hook，不按窗口重复申请。

原全局字节防误配上限 96 MiB 只余 0.40625 MiB，无法容纳新的捕获／折射／blur／布局图层。先检查了 app 和第三方实际持有：关闭未启用的 noise／progressive 层不计权重；同窗变化复用 graphics 预约；临时 swatch 在 filled 建立前回收；没有挪用莫奈或沉浸分区。增加独立 136 MiB 后，全局上限精确变为 232 MiB，声明余量仍为 425984 B。没有扩大任务、队列或线程上限。

条目原中间稿 32→最终 34，依据为双窗 graphics2 + 图标旧16 + 新16 = 34。真实 app RenderResources 与中央 ResourceBudget 的回归手动安排该交叠，验证第35条拒绝及归还；不把这个调度替身说成真实 Compose 重组复现。Compose 放弃／失败产生的未应用分配仍由本代 allocations 保持计费至清理，不能反复绕过预算。

136 MiB 为按视口计算的准入边界，不是无条件覆盖任意两个窗口。四页图层在 1080×2400、density3 的生产计算中单窗约 42.83 MiB；高密度／大视口可能拒绝第二窗。拒绝发生在图形建立前，并经过所有者失败清理恢复原生界面；不靠无限扩容承诺任何设备均成功。图形驱动真实占用仍待测。

## 本地执行与失败记录

最终命令／返回码／日志／输入哈希由[验证汇总](summary.json)登记。七组检查全部退出 0。1293 项最终生产／验证／配置输入在 R9 夹具修正后的冻结核对中无漂移；SDK 的 762 项生产输入保持一致，81 项依赖有 SHA256 收据。此前各组保留自己的输入 stamp；R9 前仅新增底栏驱动的组件就绪条件，已定向重编并重跑，不把旧夹具失败抹去。

| 检查范围 | 命令 | 当前凭据 |
| --- | --- | --- |
| 项目／配置／备份／框架及 JDK 图形守卫 | `python3 scripts/check_project.py` | 退出0 |
| 全部 app/runtime/core/script SDK37/API102/Compose 类型检查 | `python3 scripts/check_home_bar_ui.py --classes-dir /tmp/nice-homebar-delivery-20261126/sdk --report-dir /tmp/nice-homebar-delivery-20261126/ui-report` | 退出0 |
| 真实 app/中央预算、底栏生产安装器及沉浸组件 | `python3 scripts/check_home_bar_runtime.py --sdk /tmp/nice-homebar-firstchat-final-20261126/sdk --work /tmp/nice-homebar-runtime-delivery-r9 --suite all` | 退出0，见[最终日志](homebar-runtime.log) |
| 完整沉浸及全部直接关联消费者 | `NICE_CHAT_WORK=/tmp/nice-homebar-firstchat-final-20261126 python3 scripts/check_immersive_first_chat.py` | 退出0 |
| 中央莫奈／沉浸 after 共存 | `python3 scripts/check_monet_tab_sharing.py --work /tmp/nice-homebar-firstchat-final-20261126` | 退出0 |
| 原分组真实安装器／共享／模型回归 | `python3 docs/evidence/floating-extension/home-bar-20261126/pinned-existing-sdk-runner.py --sdk-work /tmp/nice-homebar-firstchat-final-20261126 --work /tmp/nice-homebar-pinned-final-20261126-r1` | 退出0 |
| 原始 APK/DEX/smali 合同 | `python3 scripts/check_home_bar_native.py --output /tmp/nice-homebar-delivery-native-20261126.json` | 退出0，52成员合同 |

分组复用脚本仅移除原检查中精确的 K2 与 javac 两个 SDK 编译调用，校验完整 source/dependency/compiler stamp、AST 调用形状及前后 SDK class 哈希，原全部 javac/JVM driver 和断言保留。完整回归仍基于本轮工作树 SDK；不把省略重复 SDK 编译描述成重新编译成功。

保留的失败：旧会话项目检查因目录数量断言未更新而退出1；收尾新增磨砂夹具首轮误用 four_page_immersive.enabled（真实键为 enable）被 ConfigSchema 拒绝，已修夹具，未放宽生产校验；第 r8 轮新增真实沉浸 tab 回调时，组件夹具未提供完整 start/updateBackgroundHooks 会建立的渲染就绪条件，导致逻辑页账本为空，R9 补齐该前置状态后所有原断言通过；旧32条图形额度在同一真实 app 分配驱动下按预期以 RejectedExecutionException 退出1，最终34条通过。原始失败日志与旧额度结果均保留，不改写为成功。

源码与本地交付固定清单①②③④完成4/4；实机及 Android/R8 状态保持待验收。最终 HEAD 仍为上述基准，暂存区为空，全部改动保留工作区；没有提交或推送。

## 验证及平台边界

生产预算管理器、FeatureRegistry、FeatureContext、底栏所有者、沉浸 native-chrome/tab 组件及相关完整安装器是真实工作树代码。JVM 平台／宿主／API102 Chain／位图与 UI 边界使用明确替身。app 分配器检查实际调用 ensureGraphics／bitmap／recycle；256 B 的 ComposeHomeBar 替身仅用于导航／生命周期，不用来证明真实图层权重或像素。

手工 Maven 依赖解析及 SDK/Compose 编译验证源码类型和所选 classpath，不验证真实 Gradle 仲裁、AGP 插件执行、资源合并、R8 或 APK。BOM 2026.09.00 的 Compose1.12.1 AAR 要求 compileSdk37／AGP9.1；相应同步 app SDK37、AGP9.1.1、Kotlin/Compose2.4.20、Gradle9.3.1（含校验值）及 CI SDK37安装，runtime SDK36保持。原依赖包装排除和 BOM 选择有来源依据，最终 Gradle 图留构建验收。

Android27～32 的 RuntimeShader 玻璃路径受来源库能力限制；SurfaceView／TextureView 等硬件内容不能由 View.draw 完整采样，均为原附件既有边界。真实 Android/R8、ART Hook、玻璃像素／触摸、前后台／跨ViewRoot重挂／横竖屏／大字体和原生图标反射，以及至少60分钟同条件内存、GC、CPU、帧耗时尚待验收。没有手机操作、CI跟踪或产物下载证据，不填为通过。
