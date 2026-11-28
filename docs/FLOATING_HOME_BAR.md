> `dev` 修复（版本号仍为 1.0.134／143）：下拉小程序改为读取微信面板真实打开状态，覆盖不播放头部动画的分支；列表滚动和小程序显隐都直接驱动本窗口底栏外层 Android View。冷启动挂载、滑动方向、四页导航和资源预算保持，微信实机画面仍待验收。见[本轮修复说明](evidence/homebar-visibility-143/REVIEW.md)。

> 1.0.134（143）：仅定向修复自动隐藏，在真实消费 dy 的回调直接读取 RecyclerView 当前拖动状态，移除“另一状态回调须先建立弱身份”的额外前置门禁。不改外观、拖动、玻璃、挂载和切页。3180原生合同及同一回归的旧失败／新通过见[自动隐藏审查](evidence/homebar-auto-hide-134/REVIEW.md)；未取得设备回调时序，ART／真实显隐与长期性能仍待验收。

> 1.0.133（142）：本轮按Pager／列表真实归属、触摸状态与消费方向修正自动隐藏，不改冷启动挂载及磨砂／渲染清理。当前JVM资源／双窗口／沉浸协作回归通过；旧e06df1b异常仍未定位，新版真实滚动与长期性能待验收。见[本轮审查](evidence/chat-homebar-repair-133/REVIEW.md)。

# 首页悬浮底栏
> 实机已确认 1.0.131（140）重启微信直进首页可立即看到底栏、四页可点。液态玻璃跟随修正保留版本号及冷启动路径；位置与按压统一使用同一动画，点击／按住拖动的实际画面待新提交复测。见[跟随审查](evidence/floating-extension/homebar-glass-follow/REVIEW.md)。

> 1.0.131：图形预约在首次挂载时使用当前 Activity 窗口边界，避免首次全屏布局被误判超出预约。未改菜单、授权、Hook、预算上限或原生导航回退顺序。见[旧失败对照、实机证据边界和复测步骤](evidence/floating-extension/homebar-window-admission-131/REVIEW.md)。

> 1.0.127 冷启动等待点修正：运行时优先安装，STARTED 恢复已有层级，不再额外等待 pager 附着。保留原生层级就绪与组合先成功后隐藏原生导航的条件，不增 Hook／任务或预算。8组本地检查通过；一两秒设备延迟尚未唯一归因，新版实机仍待验收，两个拒绝异常未定位。用户已确认上一版闪烁修复。见[本轮审查](evidence/floating-extension/homebar-cold-start-20261127/REVIEW.md)。

> 1.0.126 启动闪退修正：原生 pager 采样移至既有 pre-draw，Compose draw 不再调用 View.draw；外层 host 隔离绘制异常，故障窗口延后恢复原生底栏并保留失败资源计费。8 组本地检查通过，预算不变；新版真实启动与显示待验收，不能用 JVM 结果声明设备已修好。此前通讯录／发现滚动闪烁仍未定位。详见[本轮审查](evidence/floating-extension/homebar-startup-crash-20261127/REVIEW.md)。

当前源码修复版本：Nice 1.0.134（143）；初始移植版本1.0.121（130）。入口：功能 → 美化功能 → 悬浮扩展 → 首页悬浮底栏。

从用户附件 WeKit 的首页底栏实现移植。独立功能 ID 为 `floating_home_bar`，默认关闭；标题栏、输入框和底栏分别计入搜索、已开启目录及功能数量。设置页面使用 Nice Material 3 主题，共用开关、滑块、页面滚动与配置接口。原项目设置入口、主题组件及品牌文案不进入 Nice。

## 保留的行为

- 悬浮／普通底栏样式与四个固定原生分页（主页、通讯录、发现、我）；不更改原生分页集合和顺序。
- 点击切换遵循宿主原生分页行为，不再强制开启页面切换动画；双击当前主页标签调用微信原生跳转未读；长按发现打开原生朋友圈。
- 主页、通讯录、发现的数字／红点角标；发现角标可独立隐藏。
- 原生图标或原附件矢量图标、标签显隐、50%～150% 缩放。
- 会话列表滚动自动隐藏／恢复，小程序最近使用界面的隐藏与恢复。
- 原液态玻璃及模糊半径；已按用户要求删除动态重力高光和传感器监听。拖动目标有界合并至每帧至多一次，松手／取消保留回弹。

四个原生分页固定为主页、通讯录、发现、我；页面顺序和选择不提供配置。关闭功能后按当前逻辑页恢复原生四页、底栏子控件、角标和布局属性。外观参数通过现有配置事件原地更新。

## 配置与备份

9 个字段全部声明 `BackupPolicy.INCLUDE`，经统一 ConfigSchema 持久化、校验及备份恢复，无额外图片附件或密钥。旧备份缺字段时补入默认值；旧版本的页面顺序、显示集合、页面动画和动态重力高光字段校验后丢弃。

| 设置 | 默认值 | 范围／说明 |
| --- | --- | --- |
| 启用首页悬浮底栏 | 关闭 | 独立开关 |
| 使用悬浮底栏 | 开启 | 关闭后使用普通底栏样式 |
| 自动隐藏底栏 | 关闭 | 悬浮模式生效 |
| 液态玻璃 | 开启 | 悬浮模式生效 |
| 发现角标 | 开启 | 数字和红点 |
| 微信原生图标 | 关闭 | 可切换原生图标 |
| 隐藏标签文本 | 关闭 | 悬浮模式生效 |
| 模糊半径 | 8 | 0～40，保留来源参数与密度换算 |
| 底栏缩放 | 100% | 50%～150%，步长 5% |

普通参数即时保存。旧备份中的页面顺序和显示集合仅用于兼容读取，不会重新启用页面管理。

## 安装及生命周期

当前核对宿主为微信 8.0.78（3180）主进程，使用实际宿主 ClassLoader 与原生 libxposed API102。不支持的版本和进程不安装。固定签名先校验；必要的 DEX 备用定位仅在安装工作线程运行，缺失／歧义时失败关闭。

完整链路：统一配置 → 宿主配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures 的 FloatingHomeBarFeature → HomeBarOwner → 原生分页／底栏事件 → app 中 ComposeHomeBar 渲染。runtime 不依赖 Compose 或设置 UI；通过 Android-only 的 HomeBarUi 接口反射创建 app 渲染器，工厂有 R8 保留规则。

每代最多两个首页窗口；每窗保留至多 16 个原生子控件、4 个磨砂 claim。只在挂载时有限发现图标（128 节点）与磨砂（4096 节点）；滚动回调不重复扫描整树。外观刷新、启动接管和清理各有一个可取消／合并的主线程回调，不新增线程池、后台任务槽或空闲轮询。

ComposeView 使用独立 LifecycleOwner、SavedStateRegistryOwner 和 ViewModelStoreOwner。重挂父容器不会销毁组合；停止时暂停捕获，关闭时分别清理监听、组合、生命周期、ViewModelStore、父容器和图形预约。清理失败保留对象及计费，旧代未清完时拒绝新代；迟到回调检查代际状态。

功能不修改微信原生分页 adapter，也不清理或重建 MainTabUI 的逻辑 Fragment 表。关闭时恢复原生底栏子控件、角标和布局属性；窗口清理失败保留对象及计费并按恢复信号重试，不影响其他存活窗口。同步关闭过程合并其间的恢复回调；控制重试仅在 renderer、账本、预约及注册状态实际全部清理后通知，避免提前释放或重复排队。

## 共存及资源边界

删除动画强制 Hook 后，不再拦截 TabsAdapter.onTabClick(int) 或两个 pager setCurrentItem 重载，并删除两条已无消费者的反射定位。与四页沉浸继续共享 MainTabUI.a(int)、TabsAdapter.onPageSelected(int) 及 FrostedContentView 的 enabled getter／setter；与置顶分组共享 ConversationListView.onScroll。底栏外层、分组中层、沉浸内层，成功观察在宿主成功后执行；原生调用至多一次，异常继续传播。其他所有者及 observe／after／独占等入口不能绕过冲突检查。

磨砂使用共享的弱视图账本：两功能各持有自己的抑制权，getter 保留宿主逻辑请求，绘制字段暂时关闭。原生布局 getter→配置→setter 回写不丢失请求；只有宿主调用成功才发布新请求，最后一个持有者恢复。恢复失败保留 claim 和父所有者清理债务。

本功能申报：18 个直接修改目标额度、23 个通用句柄、3 个转交句柄、2 个能力租约、0 个后台任务槽、34 条图形预约条数和 136 MiB 图形权重上限。本轮实际运行时订阅数为17；连同owner和两个能力租约计20个通用句柄，原申报上限不扩大。专用共享适配器继续负责物理Hook注册与冲突隔离，订阅数不等于物理Hook数。34 条覆盖双窗口各一份图形预约和各 8 个图标的新旧组共存；临时色样在填充图标建立前归还，不额外同时计入。

初始移植时整合远端 `0d20f6b` 的消息文本颜色后，声明总图形／缓存字节防误配上限从 98 MiB 调整到 234 MiB，当时所有功能声明总和从 97.59375 MiB 增至 233.59375 MiB，保留消息文本颜色独立的 2 MiB 分区。这是准入与保守权重，既不预分配全部内存，也不是设备 RAM 实测。实际渲染前预约视口捕获、blur 过渡／级联、折射、阴影、布局与变换层及 overlay 的面积权重，原生图标位图另逐项计费。

字节预约随实际视口和密度计算，136 MiB 不承诺任意两窗口均准入。更大／高密度视口或未释放的旧资源可使第二窗口拒绝；在平台图形建立前拒绝并按失败清理恢复原生界面。来源库在 Android 13 以下会跳过不支持的液态玻璃着色器路径，普通底栏与其他来源回退行为保持。实际图形驱动、ART、像素和性能需单独验收。

## 验证与验收

1.0.125源码与本地检查范围：退役两个选项，修正拖动目标只首次入队及按下后取消消费者的问题，两条底栏路径共用Monet颜色策略并为原生位图增加类别开关控制的tint，整组原生图标构建失败时回滚先前图标与临时swatch。未扩大预算、未削弱清理断言。**通讯录／发现滚动闪烁根因尚未确认，第6项仍未闭环**；无依据的24px阈值与行高换算已撤回。当前源码只允许会话页滚动事件驱动自动隐藏，不能把会话列表fixture通过当作通讯录／发现闪烁已修复。详见[本轮审查](evidence/floating-extension/homebar-six-20261127/REVIEW.md)。

1.0.124通过与故障APK完全匹配的mapping和DEX指令确认：ComposeView.apply内未限定的Content调用误指ComposeView.Content，首次组合递归发生于addView同步附着中；现改为显式this@ComposeHomeBar.HomeBarContent入口，并把实际编译字节码调用目标检查接入SDK工具。上一轮positioning守卫无法打断此内部组合递归。详情及新版待验收范围见[本轮审查](evidence/floating-extension/homebar-stack-settings-20261126/REVIEW.md)。

当前本地证据、命令、失败记录、依赖锁及输入哈希见[移植审查](evidence/floating-extension/home-bar-20261126/REVIEW.md)和[整合交付](evidence/floating-extension/home-bar-20261126/DELIVERY.md)；最后 Compose 关闭／owner 清理续检日志及保留失败对照见[续检汇总](evidence/floating-extension/home-bar-20261126/integrated/finalization/summary.json)。本地检查包括真实 SDK/API102/Compose 定向编译、完整项目守卫、原始 APK/DEX/smali 合同、真实资源分配器、底栏生产安装器、磨砂双消费者组件及完整沉浸关联回归。Android／宿主行为体在 JVM 回归中明确使用替身，不据此认定实机通过。

后续 CI 在 SDK 安装阶段因裸 `platforms;android-37` 包名失败；已改用官方 `platforms;android-37.0` 并固定 Command-line Tools22.0。项目检查退出0、YAML和参数验证通过；完整 Android 构建仍待CI验收，详见[SDK 安装修复](evidence/floating-extension/home-bar-sdk-install-20261126/REVIEW.md)。

后续 Manifest 合并因玻璃库声明 minSdk33 与 Nice 的 minSdk27 冲突；已增加单库明确豁免，并在四处绘制和原生高光创建前隔离 API33 调用。真实合并器旧失败／当前成功、768项生产源码完整SDK编译、55个AAR要求审查及最终项目检查通过；解析器同步补齐 BOM／module 约束，最低系统和版本号保持，完整 Android／Lint／R8 仍待 CI。详见[Manifest 兼容修复](evidence/floating-extension/home-bar-minsdk-build-20261126/REVIEW.md)。

用户实机需核验固定四页及重启、角标、双击主页、长按发现、两种底栏模式、滚动和小程序隐藏、返回首页、前后台与横竖屏；分别与标题栏、输入框、莫奈、四页沉浸及置顶分组同开、按两种顺序关闭。Android/R8 构建、真实 ART Hook、绘制／触摸、至少 60 分钟帧耗时、CPU、分配／GC 与长期内存趋势均待验收。

按用户最新授权，拉取远端更新并完成适配后统一中文提交推送，整合检查及交付凭据见[交付记录](evidence/floating-extension/home-bar-20261126/DELIVERY.md)。不运行 Gradle／本地 APK 构建，不操作手机，不追踪 CI。
