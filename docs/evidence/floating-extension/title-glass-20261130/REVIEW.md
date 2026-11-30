# 悬浮标题栏、首页玻璃及消息避让：本地交付审查

## 1. 现场与状态

- 日期：2026-11-30。仓库 `/root/Nice`，分支 `dev`，基准 HEAD `5708be49b529bf1303e5f3d4deb13465a0286cf3`。
- 版本保持 **1.0.135（144）**。用户最新明确授权“直接提交推送，我实机验证”，覆盖此前仅本地保留限制。提交前已联网fetch确认origin/dev与基准HEAD相同，19个文件与最终验证快照一致；统一中文提交推送的最终结果记于固定备份目录的git-delivery.json，实机仍待用户验收。
- 最新续修固定本地清单：①现场与背景交接调用链；②最小源码修正及旧代码负例；③当前定向编译、生产联动与输入复核；④证据、接续和备份。本地工作 **4/4**，不是设备验收4/4。
- 保留全部历史未提交生产代码和测试。用户再次要求“继续”后新增了3个生产文件和2个测试文件的改动，不能沿用前阶段“只补测试入口、生产输入全未变”的结论；旧审查与最终备份保留为历史快照。
- 总体仍是 **源码缺口已证实并修正／本地针对性验证通过，实机待验收**。标题栏偶发闪烁尚未唯一定位到设备上的完整因果链，不能标为已实机修复。

## 2. 已证实的源码缺口及修改

| 范围 | 源码证据及修正 | 不能外推的结论 |
| --- | --- | --- |
| 首页液态玻璃 | `ViewBackdrop.recordSource()` 原来仅绘制 pager，遗漏祖先／decor 的沉浸背景。新增 `NativeBackdropSource`，在原 pre-draw 捕获中缓存最多32级祖先，只画背景 Drawable 再画 pager，保留分页 scrollX/Y 补偿、裁剪及 Canvas／Drawable bounds 恢复。 | JVM 绘制命令通过不等于真实 RenderEffect 或所有页面像素正确；SurfaceView／TextureView 仍不在 View.draw 采样能力内。 |
| 末条消息避让 | `FloatingChatFooter` 原来只为一种面板模式估算列表 padding。现在按缓存的 Footer／RecyclerView 窗口几何算真实重叠，通过 `FloatingListPadding` 的共享最大请求避让；只对原已在底部的列表做 padding 增量滚动。列表更换、脱离和关闭释放自身请求。 | 真实 RecyclerView 布局、长消息／图片、多行输入、键盘与历史阅读仍需设备复测。 |
| 搜索入聊状态区灰色 | 微信3180没有旧实现所用 `getStatusBarColor()`。已按真实 `DrawStatusBarFrameLayout` 的 `i/m/n` 字段与 `M(boolean):void` 改写，覆盖普通包装和 `EdgeToEdgeWrapperLayout`，保留后写值及比较恢复。 | 已修源码缺口不等于截图中的全部灰色来源已在设备上唯一归因。 |
| 标题栏不透明与闪烁风险 | 标题绘制读取真实沉浸交接状态；为已存在的 tracker 补齐 background observer lease，避免重复观察时漏注册。状态模式仅实际变化时写入；最后一个布局 owner 释放时清理状态包装。 | 偶发闪烁仍缺本轮 ART／像素复测，明确未唯一定位，不承诺彻底消失。 |
| 沉浸测试入口 | `ImmersiveRuntimeRegressionChecks` 调用已有 `ImmersiveWindowOwnershipChecks.run()`，但首聊脚本未将该类纳入 javac 输入。现在只加入编译输入，不当作有 main 的 driver，不改断言或生产逻辑。 | 首次失败保留，不能把测试基础设施失败改写成生产缺陷或直接忽略。 |
| **最新：标题栏背景应用穿透沉浸marker** | 原HeaderVisuals按物理背景判等并直接写View setter，触发实际沉浸成功回调重新安装marker；旧生产同夹具负例退出1。新增 `FloatingMutationLedger.setBackground(view,value)`，按logicalBackground判等，复用既有write/rebase、padding保护及比较恢复，保留有效物理marker。 | 证实不必要的setter派发与替换风险，不是设备闪烁的唯一根因证明。 |
| **最新：分体标题栏基线／释放** | FloatingChatHeader改以logicalBackground捕获基线，透明应用和释放均走上述接口，不再把物理marker当原生恢复背景。 | 真实SurfaceSnapshot的JVM联动通过，ART／硬件像素仍待验收。 |

最新续修生产文件为 `FloatingMutationLedger.kt`、`HeaderVisuals.kt`、`FloatingChatHeader.kt`；测试文件为 `FloatingImmersiveBackgroundHandoffChecks.java`、`FloatingHeaderSeparatedChecks.java`。前述旧修正全部保留，完整当前文件清单以新版备份核验JSON为准。

## 3. 生效链与兼容边界

- 宿主：微信 `com.tencent.mm` 8.0.78／3180，宿主实际加载器；原生 libxposed API102。沿用配置通知 → HostRuntime／FeatureRegistry → 原有 Header／Footer／沉浸／底栏真实安装器 → 既有布局及 pre-draw → 绘制和关闭恢复。
- 不新增配置、页面、路由、权限或迁移；默认开关、统一备份、Nice 主题与现有安装条件不变。
- 不新增或替换物理 Hook，不改共享注册器、参数、结果、宿主调用次数及异常传播合同。最新调用链为标题栏样式／分体透明应用 → setBackground → 原background claim／账本 → write → 有沉浸时逻辑rebase、无沉浸时原setter及padding保护。旧 `background(view,action)` 合同不变，Footer和其他消费者不被强制改写；失败保留和关闭重试继续沿原账本。
- 直接关联消费者：标题栏、输入框、四页沉浸、首页玻璃及莫奈背景交接。复用现有 FeatureContext 所有者、弱 View 记录、单 observer lease 和有界 reconcile；关闭只释放本方份额。
- 真实原生静态证据保留于工作目录 `status-native-contracts.txt`、`status-callers.txt`、`DrawStatusBarFrameLayout.java`、`EdgeToEdgeWrapperLayout.java`；此前 DexSQL → JADX → Smali 核查不等于本轮进程内采证。

## 4. 资源与开销复核

本轮 **所有声明预算、共享分区和全局上限前后不变**，未通过扩额、轮询、延时重刷或逐帧消息树扫描掩盖问题。资源定义和注册表相对 HEAD 无差异。以下来自当前真实 RuntimeFeatures 绑定检查；声明不是进程 RAM 实测。

| 类别 | 原申报总额 → 当前总额 | 当前准入上限 | 本轮增量 |
| --- | --- | --- | --- |
| 缓存字节／条数 | 535396352 B／21863 → 相同 | 511 MiB／65536 | 0 |
| 独占修改／通用句柄／转交句柄 | 432／1125／447 → 相同 | 4096／8192／8192 | 0 |
| observe／after／scoped订阅 | 32／231／4 → 相同 | 4096／1024／1024 | 0 |
| 任务槽／能力租约 | 72／52 → 相同 | 2048／1024 | 0 |

- 新增32个祖先记录属于已有 renderer 生存期，View／Drawable 为弱引用；不采样祖先 View 树，第33级明确拒绝。该上限的容量拒绝、重挂和异常恢复已用 JVM doubles 验证。
- Footer 只增加复用的坐标数组和每状态两个整数；稳定几何／padding 不变时返回，不扫描消息子树、不派发任务、不重复滚动。最多32个既有 Footer 状态边界不变。
- Header 每个已跟踪 chrome View 至多一个弱 observer；随已有 tracker 关闭。状态色记录仍最多32个，不增加线程、轮询或后台常驻任务。
- 最新接口只复用既有claim、账本和rebase，不新增Hook、线程、任务、缓存、轮询或延时重刷；稳定样式避免无效setter。上述是源码和容量合同，不是性能收益证据。CPU、分配、GC、帧耗时及至少60分钟内存趋势均未测量，不承诺零掉帧。

## 5. 验证与失败记录

工作目录：`/tmp/nice-title-glass-20261130/`。完整日志已保存到固定备份目录：
`/storage/emulated/0/1-Nice备份/title-glass-20261130/continuation/evidence/`。
命令、结果和证据索引另见 `checks.json`。

| 检查 | 结果 | 范围／适用边界 |
| --- | --- | --- |
| 旧生产HeaderVisuals联动负例 | before.exit=1，预期失败 | 真实HeaderVisuals／沉浸SurfaceSnapshot／成功回调；marker被穿透，连带清理错误保留，不冒充设备复现。 |
| 当前背景交接联动 run_handoff.py --output .../after --overlay .../header/current | after.exit=0 | 两种开启及关闭顺序、80次稳定样式零setter穿透；1440轮系统栏、160轮状态原生回调及背景／失败清理重试。Android setter为明确JVM double。 |
| 当前 check_floating_header.py --sdk .../sdk-final/classes --work .../header-background-ownership/header-final | 0 | 当前floating生产源码按真实SDK签名重新编译；135项输入与5份原生布局未漂移；新增真实SurfaceSnapshot两种开启顺序各20次分体基线／marker／dispose检查。 |
| 当前 check_floating_install.py --sdk .../sdk-final/classes --work .../header-background-ownership/floating | 0 | 当前Header/Footer真实安装器及资源恢复、失败重试、消息避让和阴影合同；137项输入未漂移。 |
| 当前 feature_guardrails.check(Path.cwd()) | 0 | 功能资源静态守卫和禁止模式夹具，不替代ART／性能。 |
| 当前 verify_latest_inputs.py | 0 | 旧SDK844项中841项、沉浸SDK763项中760项未变；变化的3个生产文件已由最新floating定向编译覆盖。两份最新定向清单全匹配。 |
| 前阶段完整SDK/API102/Compose check_home_bar_ui.py | 历史0，未重新全量执行 | 844项输入、55个AAR metadata、无重复类；仅复用未变依赖，不再声称844项当前全未变。 |
| 前阶段完整首聊 check_immersive_first_chat.py | 历史0，未重新整套执行 | 首聊、四页恢复、80轮关联启停、系统栏和underlay；SDK输入有上述3项变化，最新背景联动不是整套首聊新跑。 |
| 前阶段check_home_bar_draw.py／check_home_bar_backdrop.py | 均0，保留结果 | 本次未改这部分生产／夹具，原生捕获、祖先顺序、32／33容量与恢复证据仍适用。 |
| check_project.py／check_feature_bindings.py | 先前完整项目0；后次项目180秒工具超时；绑定独立续跑0 | 保留KeyboardInterrupt，不能将中断的项目总命令记为0；最新仅补受影响定向检查和守卫，未重跑整个项目命令。 |
| git diff --check | 0 | 最终差异格式；版本、预算、注册和暂存区未改变。 |

**原始失败不删除：** `immersive-final.log` 的 javac `cannot find symbol: ImmersiveWindowOwnershipChecks`；前阶段 `project-continuation.log` 的 KeyboardInterrupt／工具超时也保留。前者已补真实已有类并完整重跑0；后者已独立补完最后一组0，不伪造总命令返回码。

所有行为回归使用明确的 Android／微信／API102 JVM替身，不是 Android/R8、ART、硬件渲染或真实截图像素验收。旧“全未变／仅脚本变化”结论已由最新retained-input-verification.json取代；旧快照不删除。背景联动的收尾哈希是审计时记录，不伪称测试开始前生成。复用证据只针对未变依赖，不把旧版设备验收转记给本轮。

## 6. 交付及实机待验收

- 最新本地源码与收尾清单4/4；按用户最新授权将全部本轮源码、测试及证据统一提交推送dev。基准为5708be4，最终提交SHA／远端一致性／干净工作区以仓库外 `header-background-ownership/git-delivery.json` 为准，避免自引用提交哈希；不等同设备验收。没有生成APK或下载链接。
- 最新完整工作树、patch及final-verification.json位于 `/storage/emulated/0/1-Nice备份/title-glass-20261130/continuation/header-background-ownership/final/`；原continuation/final-*为旧快照，不含本次全部改动。最新日志和清单位于原evidence根下的header-background-ownership子目录。
- 未运行 Gradle／本地APK，未操作手机或微信，未追踪CI；Android/R8结果未知。
- 用户后续使用包含本轮工作树的新包复测：两种输入面板模式，最后一条长文字／图片／多行消息，键盘及加号／表情切换、阅读历史不跳动、关闭恢复。
- 搜索栏入聊 → 返回 → 再入聊及多次切换，核对状态区灰色、标题栏透明度及偶发闪烁；后者仍标未唯一定位／待实机确认。
- 四页底栏玻璃、壁纸更换、滚动和设置返回；相关功能单开、同开、双向关闭不影响对方。
- 同条件至少60分钟性能／内存和真实像素仍待验收。没有这些证据不得宣布整体已修好。
