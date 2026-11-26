# 首页底栏首次组合递归与设置项修复

基线：`dev` / `e4a3504b7043e61e09866227302656d56c9cab72`。本轮版本：Nice **1.0.124（133）**。用户授权三项全部完成后统一提交推送；本地不运行 Gradle、不构建 APK、不操作微信、不跟踪 CI。

## 三项范围

1. `TextColorPage` 移除分支前重复的消息文本颜色开关。分组中气泡、消息文本颜色和首页文字颜色各一个开关及各自设置入口，消息详情页保留自己的开关，配置与备份语义不变。
2. `FloatingExtensionPage` 三个条目共用全宽、52dp 最小高度与16dp水平内边距，移除16dp上下内边距，保留导航和独立开关。52dp依据项目紧凑设置行；截图实际像素、设备密度、大字体及触摸布局尚未实测，不表述为实机精确匹配。
3. `ComposeHomeBar` 修复首次组合的错误接收者调用。私有内容函数改名 `HomeBarContent`，在 `setContent` 中以 `this@ComposeHomeBar.HomeBarContent()` 明确调用所属对象。挂载重入保护、父容器、原生底栏交接、导航、角标、液态玻璃、自动隐藏与生命周期逻辑保留。

## 已安装包与 mapping 的闭环证据

用户日志为 `StackOverflowError @ HomeBarOwner$WindowSession.positionBar:179`。复制的已安装包为1.0.123（132），SHA-256：`dd57bbd87922c1e321c3aaf71e234abbd18114bec5c71e84153aadb95bf2bd16`。用户补充的 `Nice-release-mapping.zip` 解出 mapping 后，其 `pg_map_id` 与 APK DEX 中的 R8 marker **完全一致**：

`c8eca73d5442334bf706bafe837898ab229da522aba2d8ef02613724ec26a522`

原始 mapping、APK和用户日志不提交，仅提交必要结构及指令片段、哈希和工具边界：[来源收据](native/provenance.json)、[mapping片段](native/mapping-excerpts.txt)。

DexSQL 定位真实方法／调用类 → JADX 阅读已安装 Owner／renderer／lambda 上下文 → Smali核对关键分支。JADX的完整反编译有40项错误，单类 `q.invoke` 有2项错误；partial Java仅辅助阅读，结论以 matching mapping、DEX指令和当前源码编译产物共同支持，不声称无错误反编译。

关键链路如下：

- mapping把 `positionBar:179` 还原至 `HomeBarOwner.kt:358`，即 `parent.addView(...)`，不是当前源码第179行。安装包中 `positioning` 守卫已存在。
- `addView` 同步触发 ComposeView 附着与初始组合。`ComposeHomeBar.kt:153` 原为 `NiceTheme(theme) { Content() }`，位于 `ComposeView.apply` 的隐式接收者作用域。
- matching mapping确认 `androidx.compose.ui.platform.ComposeView -> ds`、`Content(Composer,int) -> b`。最内层源码lambda仅捕获ComposeView；安装包 `q.invoke` 的对应分支调用 `ds.b(...)`，而 `ds.b` 读取并执行同一个 `setContent` lambda。
- 因此真实调用链为 `ComposeView.Content → setContent lambda → NiceTheme → ComposeView.Content`，私有底栏 `Content` 并没有被调用。递归发生在同一 `addView` 内，不会再次进入 `positionBar`，上一轮窗口级重入保护不能打断它。
- 当前工作树修改前，真实SDK37/API102/Kotlin2.4.20/Compose编译通过，但编译字节码检查明确发现 `invokevirtual androidx/compose/ui/platform/ComposeView.Content` 并退出1：[旧失败](content-before.log)、[旧编译收据](before-compile-result.json)。这不是人为构造的替身递归。

安装包指令证据见[内容调用链](native/content-call-chain.smali.txt)及[positionBar](native/positionBar.smali.txt)。修复后的同项检查要求调用本对象 `HomeBarContent`，且不存在 `ComposeView.Content` 调用；它已接入 `check_home_bar_ui.py` 的真实编译末尾。

## 对原生底栏和卡顿的解释边界

`attach()` 先挂载并建立组合，之后才移除原生底栏子项；首次组合栈溢出使流程失败并清理，因而原生底栏保留。`failed()` 随后请求重新安装，新一代再次执行同一错误组合，存在反复异常、组合创建和清理开销。此次已定位确定的递归故障；用户日志仅每次保留一个模块栈帧，且受错误限流影响，不能从约5秒日志间隔推断异常真实频率，也没有CPU或帧耗时数据证明全部卡顿的量化贡献。修复后显示、实际ART调用和性能仍须新版验收。

## 预算、完整生效链与兼容

现有链路仍为配置持久化／备份 → 宿主通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures／FloatingHomeBarFeature → HomeBarOwner → HomeBarUi.create → ComposeHomeBar → 原生分页回调。微信8.0.78（3180）主进程，使用宿主ClassLoader和API102。改变仅位于app渲染器的私有内容入口。

当前工作树 `FeatureDefinitions` 为18修改目标额度、23通用句柄、3转交句柄、2能力租约、0任务槽、34条／136MiB图形权重。修复前后完全相同，不新增Hook、线程、监听、持久配置或资源申请，不调整全局上限。额度是准入和持有边界，不是进程RAM实测。实际渲染内容恢复可达后，其分配继续先由 `RenderResources` 预约，容量拒绝和部分创建失败仍由原有清理流程处理。

共享目标及所有者仍按原合同：四页沉浸的分页／磨砂、置顶分组的列表滚动；未改任何共享回调和所有者分区。生产Owner、恢复账本、中央共享目标及资源分配器回归在本轮重新编译执行。无理由排列全部无关联功能；莫奈、首页文字与消息文本颜色的宿主共存显示仍须实机覆盖。

## 本地验证

本轮依赖使用既有已审查的80个Android/JVM归档及BOM锁，81项逐一SHA-256匹配。依赖声明与生成该锁的 `118c796069d89df191f820cac4f8c79a04aefbe5` 相比仅版本号变化。缺失缓存从本地及官方仓库恢复，不运行Gradle。真实SDK37.0、API102及Compose插件重新编译全部786项生产源码；Kotlin和javac均0，输入无漂移，重复类0。编译通过不能代替完整AGP、R8或真实ART。

检查结果和最终冻结输入在同目录收据中归档；Git提交与推送以[交付记录](DELIVERY.md)和实际Git回读为准。

## 待验收

- 完整Android／Lint／R8构建及签名，未在本地执行，不轮询CI。
- 原生底栏消失、悬浮／普通底栏可见、四页切换、角标、原生图标、双击主页、长按发现、自动隐藏、小程序、前后台及关闭恢复。
- 液态玻璃、重力高光、横竖屏和大字体实际显示、触摸及设置条目尺寸。
- 与四页沉浸、置顶分组、标题栏、输入框、莫奈、首页文字及消息文本颜色的实际共存与双向启停。
- 同设备、宿主版本、刷新率和操作路径对比关闭／单开／同开／反复启停，记录帧耗时、长帧、CPU、GC和至少60分钟内存趋势。新版实机0/1，不以本地回归或已定位递归承诺零掉帧。
