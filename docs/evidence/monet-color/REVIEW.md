# 莫奈取色本轮审查

## 基准与交付指令

- 基准：`dev`，HEAD `2cff990eb24505eb5644412652f53f3199782847`，开始时工作区干净，已联网核对远端 dev 同哈希。
- 用户先授权实现并提交推送，实施期间改为“完成后不提交推送”；该阶段完成后用户又明确要求“提交推送”。本次执行最新提交授权；下方 `git-local.json` 与 `validation.json` 保留实现完成、尚未提交时的真实快照，当前交付范围见 [提交记录](DELIVERY.md)。
- 版本：Nice 1.0.85（94）；功能 ID／路由 `monet_color`，名称「莫奈取色」，入口「功能 → 美化功能」，微信 3180 主进程。

## 完整链路与资源

统一 Schema／九项 INCLUDE 设置、功能目录与开启计数、ConfigStore 宿主通知、FeatureRegistry、FeatureDefinitions、RuntimeFeatures、MonetFeature 和实际服务均已接通。设置页面复用 Nice 主题、PaymentChoiceRow／PaymentSwitchRow、现有 SpectrumPalette 和 updateAll。

独立预算：14 修改目标、18 通用句柄、3 转交句柄、1 共享任务、缓存账本 20480 项／4MiB；session 容量 32。记录、队列、原始颜色状态表、UI 分帧和停止条件见 [功能说明](../../MONET_COLOR.md)。缓存在 session 关闭时结束入场计费，异步恢复仍由服务 DeferredCleanup 句柄保留并阻止新代，不能把缓存 close 说成已经完成 UI 恢复。

## 实际 Hook 与调用链

所有目标为当前进程的 Android 平台类，使用平台定义加载器身份；安装由微信主进程 3180 的 FeatureContext 发起。微信 `LauncherUI.getInstance():LauncherUI` 仅用于已开启页面的首次引导调用，不 Hook；沿用项目已有版本依据，未重新读取微信原始 DEX。

| 声明类 | 完整实例方法 | 修改阶段 |
| --- | --- | --- |
| android.view.ViewGroup | onViewAdded(android.view.View):void | 宿主成功后，仅已绑定父控件的新增子树排队 |
| android.widget.TextView | setTextColor(int):void；setTextColor(android.content.res.ColorStateList):void | 本代已绑定对象的已知原色映射，宿主一次 |
| android.widget.TextView | setHintTextColor(int):void；setHintTextColor(android.content.res.ColorStateList):void | 同上，保留状态表、alpha 与对比门控 |
| android.widget.ImageView | setImageTintList(android.content.res.ColorStateList):void | 已有 tint 控件的已知颜色 |
| android.widget.CompoundButton | setButtonTintList(android.content.res.ColorStateList):void | 状态 tint |
| android.widget.ProgressBar | setProgressTintList(android.content.res.ColorStateList):void；setProgressBackgroundTintList(android.content.res.ColorStateList):void | 状态 tint |
| android.widget.AbsSeekBar | setThumbTintList(android.content.res.ColorStateList):void | 通过 SeekBar.getMethod 解析实际继承声明 |
| android.widget.Switch | setThumbTintList(android.content.res.ColorStateList):void；setTrackTintList(android.content.res.ColorStateList):void | 状态 tint |
| android.view.View | setBackground(android.graphics.drawable.Drawable):void；setBackgroundResource(int):void | 原生成功后仅本代持有、未交接给沉浸的安全形状背景 |

14 个目标均经 `FeatureContext.modify` 管理；没有直连 XposedInterface、第二套 API82 或取消独占检查。真实 Android SDK/API102 类型检查与明确平台替身行为检查分开执行。ColorStateList 的平台字段只在安装 worker 查找一次；未知／不可访问布局按安装失败关闭，不在颜色 setter 里反复反射定位。

### 同目标和间接影响

- 莫奈没有占用四页沉浸的 `View.setBackgroundDrawable(Drawable)`、`View.setBackgroundColor(int)` 或 PhoneWindow 的系统栏 setter，也没有修改既有共享白名单与框架总上限。
- 这些背景包装方法存在嵌套调用关系，不能因方法不同就认定兼容。因此新增明确 per-view 交接协议：沉浸 `surfaceSnapshot` 在读取原背景前 suspend，先撤销莫奈临时填充；捕获／持有期间莫奈透传；沉浸恢复原背景后 resume，莫奈按本代重新排队。surfaceSnapshot 每次使用幂等 acquire，不仅构造时调用；当前同一 View 只有一个生产沉浸 snapshot 所有者，非任意多所有者计数协议。
- 系统栏在 HostState 首次捕获前交接，在每次应用沉浸系统栏时续持；restore 完成才释放。透明栏与背景图片归沉浸，莫奈仅恢复自己持有且未被后写覆盖的值。
- 首页扩展／首页侧屏／置顶分组以各自 Root 及祖先边界排除。Bitmap、网页、支付／媒体类页面和自绘内容不改。没有数据库、账户业务事件、发送或支付共享状态。
- 色板变化不新增 Hook：共享任务只解析系统颜色，主线程仅按队列增量换色。非开关配置由现有 registry 关闭并重装本功能；账户和宿主 runtime 关闭沿现有 generation 结束。

## 生命周期、拒绝与故障

- 非活动代回调快速透传；关闭取消队列和 Handler 回调，分批恢复自己的属性。当前值必须仍等于本功能 applied 值，才恢复 original；外部后写不覆盖。
- 属性、View、系统栏颜色与图标掩码分别隔离异常；失败项保留，健康项继续。失败清理不会逐帧无限重试，下一控制事件重试，旧代未完成不可新装。
- 整对前景／背景先做容量准入；字节、记录、队列拒绝均保持原生颜色，并只报告有限容量错误。没有扩容掩盖失败或自动放宽权限。
- 颜色高频回调只处理本代已绑定对象，最多有界祖先检查；不解析消息文本，不读磁盘／网络，不扫描全部页面，不创建逐事件任务，不逐条记录日志。

## 本地验证

最终四项冻结检查全部退出 0，1735 个生产／验证／保留声明输入 SHA256 前后一致，见 [validation.json](validation.json) 与 [输入清单](final-inputs.json)。最终范围没有运行时源码替身替代真实编译；JVM 行为所用 Android／宿主替身单独明确。

| 检查 | 结果／日志 |
| --- | --- |
| 项目静态／全部 core 生命周期、配置、备份与目录回归 | 退出0，[project-final.log](project-final.log) |
| 莫奈配置／色板／实际安装器与交接协议 JVM 行为 | 退出0，[monet-final.log](monet-final.log) |
| 冻结后的四个莫奈运行时 Java 文件真实 Android SDK 定向编译 | 退出0，[monet-sdk-final.log](monet-sdk-final.log)；依赖为本轮完整 SDK/API102 生产编译输出 |
| 全部真实 runtime／core／script-engine Java、Kotlin 联合编译 | 退出0，[sdk-joint-initial.log](sdk-joint-initial.log)；后续完整关联脚本再次编译全部生产输入通过 |
| SettingsModel／全部 app 页面、路由与真实 Compose 编译 | 退出0，[compose.log](compose.log)；此后 app 页面源码保持一致，版本元数据递增为1.0.85（94） |
| 生产沉浸首次聊天／恢复／既有相关消费者 | 退出0，[immersive-final.log](immersive-final.log)：40次换图、80轮已有相关启停、40轮后台恢复、20个冷首聊与迟到隔离；不代表莫奈和沉浸在真实微信的联合像素验收 |
| Git 差异格式检查 | 退出0，[diff-final.log](diff-final.log) |

原始初轮关联失败日志和依赖准备结果保留；最终检查之后仅整理 Markdown／验证结果记录，生产与验证源码哈希再核对。

已完成的专项检查包括：九项完整备份／迁移／非法输入／重置／搜索目录；1050 套色板及 13 种对应前景背景对比；实际生产安装器的 14 处安装失败回滚、24 轮启停、任务拒绝、队列 32 上限与合并、弱记录上限、4MiB 真实 BudgetCache 计费拒绝、状态色／alpha、系统色变化、浅深切换、配置重装、迟到回调、比较恢复、清理失败隔离和旧代保留、系统栏部分失败及图标掩码恢复。

`check_monet.py` 使用真实 core Registry／Context／ResourceBudget／TaskOwner 和实际 MonetFeature／MonetServices／MonetSurfaceHandoff／MonetColorPolicy，Android 方法通过明确 fake dispatcher 进入生产拦截回调。交接“双序”由生产交接协议与另一方显式模拟持有／恢复验证，不等于完整微信／ART 的主题兼容。

### 失败记录

- 初次项目检查因目录数量断言仍是 27 而失败，更新为实际 28 并新增莫奈搜索断言后通过。
- 专项新增断言复现 TEXT 关闭／强制浅色时原白字搭配新浅底，以及单视图恢复抛错阻塞后续健康视图；修复后保留原断言通过。另补背景 tint 未知时不猜底色、系统栏部分写入失败及逐字段恢复检查。
- 当前全新手机环境起初缺 JDK／SDK／Kotlin／Compose。JDK 首次 dpkg 因精简环境缺手册目录失败，补目录后配置成功；依赖准备遇空 AAR 与无版本占位依赖，修正下载解析后成功。构建检查只调用官方编译器与 SDK，不运行 Gradle／APK。
- 首次关联首聊脚本误把不属于该用例的 `SnsFakeSharedChecks` 一并编译，缺其单独 SNS im.t6 声明而失败；排除这个未执行的独立 SNS driver，保留原三组沉浸测试和全部断言。

## 验收边界

本次没有微信原始 APK／DEX，不伪造原生资源名或新增私有方法验证；旧声明清单仅用于构造明确的 JVM 替身。纯色／标准控件适配与 NinePatch／自绘保留范围见功能说明。颜色相同无法可靠区分所有业务语义，覆盖仍需实机逐页确认。

待验收：Android/R8、ART 原生 Hook 与隐藏 API 可用性、真实微信四主页面／聊天／菜单显示、九宫格和自绘遗漏、微信独立明暗策略、图片背景／其他功能同开像素与启停观感，以及同条件至少 60 分钟帧耗时／CPU／分配GC／内存。无零掉帧、全项目兼容或量化性能收益结论。

未操作手机，未运行 Gradle，未构建 APK，未跟踪 CI。[实现阶段 Git 快照](git-local.json)记录当时 `dev` 的 HEAD 为 `2cff990eb24505eb5644412652f53f3199782847`、暂存区为空、1735 项输入哈希一致及尚未提交推送的状态。此后用户授权提交推送，当前交付范围与核对要求见 [提交记录](DELIVERY.md)。
