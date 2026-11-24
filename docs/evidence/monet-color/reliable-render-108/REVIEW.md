# Nice 1.0.108：莫奈缓存挂载与真实颜色所有权审查

## 范围、基准和结论边界

- 基准：`dev / e3fc6502feac43ec8ff032dae1f2a07bbb9589e7`，Nice 1.0.107（116），开始时工作区干净，联网 `origin/dev` 同提交。
- 用户仍报告：首页搜索后返回，随后各聊天气泡部分掉色；切换微信浮窗后各聊天也部分掉色。旧版多次失败保持失败，不以历史 JVM 检查替代本版实机结果。
- 本轮审计取色设置、配置重装与色板发布、全部莫奈生产类、真实资源来源与模板、窗口归属、缓存聊天挂载、预绘制/绘制收尾、Drawable 颜色失效、恢复账本和沉浸交接。没有修改聊天/支付/账号业务，没有读取聊天内容或外发设备日志。
- 基线完整 `check_monet.py` 退出 0；新增反例必须让同一旧提交的真实生产类在行为断言失败，不能只为新实现写同义测试。
- 下面是已证实的生产缺口及条件性失效机制，不宣称已经唯一定位用户手机每一次搜索/浮窗的原生触发者。本版真实 ART Hook、像素、R8 和长期性能仍待验收。

## 已证实的缺口与处理

### 1. 缓存列表换窗口没有新的 onLayout

已布局的 `ChattingRecyclerView` / `ChattingUILayout` 缓存树重新挂入 LauncherUI 或独立 ChattingUI 后，当前窗口可能没有 `layoutChatList`，或仍指向另一个旧列表。旧代码只入队缓存根，离屏入场位移使该根被裁剪；同一显示列表随后仅用 translation 显现，未再触发布局/挂载/滚动，因此首份记录保留原色。1.0.107 仅保留旧窗口的单一列表弱身份不能解决跨窗口或 wrapped 缓存根。

修复使用既有挂载成功观察留下一个每窗口合并的弱提示，在事件驱动批次中识别真实、附着且显示的聊天列表，建立各自祖先路径。探测在列表节点停止，不预扫消息行；探测与实际着色合计仍受 4096 遍历/48 层/384 候选的整批准入限制。直接、wrapped、多个显示列表、隐藏/外窗/未知树分别验证。稳定帧不探测，拒绝保留提示但不按帧轮询重试。

### 2. Drawable 身份相同不等于颜色仍被持有

旧 `Background` 对九宫格/selector 仅比较对象身份，同实例 `setTintList(null)` 后仍判断“已着色”，连 resume 再应用也直接返回；九宫格失效在旧 fast path 被过滤。修复记录并比较实际 tint、mode、filter、fill 和 selector 叶颜色，而非只比较背景对象或根 tint。原生清除临时 tint 走已有失效/绘制边界恢复；非空原生自定义 tint/filter 继续优先，不能强制抢回。

### 3. Android 真实 Paint/filter 与 selector 选择语义

[AOSP Android 16 NinePatchDrawable](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android16-release/graphics/java/android/graphics/drawable/NinePatchDrawable.java) 的显式滤镜位于 `getPaint()`，并没有覆盖基类 `getColorFilter()`；旧通用 JVM Drawable 替身却使该 getter 总能读出滤镜，掩盖初次克隆和关闭恢复抹掉原生滤镜的问题。

[AOSP DrawableContainer](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android16-release/graphics/java/android/graphics/drawable/DrawableContainer.java) 的 `mHasColorFilter` 即使在 clearColorFilter(null) 后仍为 true，进入另一个 selector 状态时优先执行 filter 分支，可能不应用根 tint。只检查根 tint 非空不是真实叶着色证据。

修复集中读取真实框架颜色字段，声明在控制 worker 一次解析；九宫格/Bitmap 用实际 Paint filter。可信 selector 最多四叶全部写入并逐叶核查，原生状态切换和色板关闭不会漏掉非当前叶。未知框架结构安全拒绝，不猜图片/颜色身份。新的测试替身只补明确的 AOSP 颜色优先级，不称为 ART 模拟器。

### 4. 比较恢复只归还本功能拥有的颜色

旧背景整体 ConstantState 替换会抹掉同实例后写 filter、tint 或实例状态；原生把本功能副本留在缓存、View 已换新背景后，也不能因副本不再是当前背景就忘记颜色责任。

修复对最多根+四叶的弱颜色 journal 逐项比较恢复；旧缓存副本仍拥有的临时色同样撤回，不碰当前新背景、头像/照片、原生后写和未知叶。alpha、level、state、layout direction、visible、target density 属于实例状态，不作为全对象覆盖的借口。ColorDrawable 的 base/use alpha 分别保留，不把有效 alpha 写回 base；关闭后再次 setAlpha(255) 仍遵守原生基值，半透明初态也有独立反例。每背景沿用 1024 字节声明，没有复制状态/颜色规格数组。

### 5. 实际窗口脱离事件和旧窗口栏身份

[AOSP WindowManagerGlobal](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android16-release/core/java/android/view/WindowManagerGlobal.java) 的 removeView 成功可先进入 deferred die；[ViewRootImpl](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android16-release/core/java/android/view/ViewRootImpl.java) 可在 traversal 内延后 removeViewImmediate。因此成功返回不等于 dispatchDetached 已完成；普通 ActivityThread 在 traversal 外的 destroy immediate 路径不被一概描述为异步。

旧退休任务可能在 detach 前消费唯一事件，之后没有新事件清理；非 finishing 的已移除子窗还可能被提前恢复。退出时“停止继续修改”与“现在可恢复原色”分别判断。实际 detach 使用原生监听通知既有退休队列，监听本身不持有强页面；待绘/退休/等待 detach 元数据共用固定根额度，不引入等待轮询。关闭逐项移除监听，失败保留清理责任。额度拒绝有明确的后续真实控制事件回退，不承诺超预算情况下无条件全部着色。

旧 Bars 的恢复必须针对 `Bars.window` / `Bars.decor` 的确切窗口，而非 Activity 当前已替换的新窗口；相同 applied 色值不能代替窗口身份。新旧窗口各自原生栏基线独立。

补齐 token/应用 Context 子窗中 Activity 弱引用先失效的边界：实际 detach 仍唤起同一有界退休队列，退出根身份先于 Activity 存活判断，旧栏恢复不再被弱 Activity 空值跳过。正式反例主动清除原有弱引用，只证明代码边界，不冒称测得设备 GC 时序；要求退出帧保持、实际脱离后原色/监听/账本/旧栏全部释放且无下一次 resume 或轮询依赖。

## 真实宿主依据与未证实项

微信输入仍为 8.0.78（3180），已有用户 APK 指纹 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。本轮只读本机已解码输入。

- `ChattingUI.onCreate -> o7 -> jmc(0x7f0a49c5)` 与缓存树 posted 挂载/先记录再 translation 入场依据沿用已有精确 Smali 及资源合同；本轮核查确切 `ChattingUILayout` / `ChattingRecyclerView` 类型，不依赖 FTS 猜测点击 Hook。
- `kw5.g.r` 已核实际 ConstantState cache hit/miss/newDrawable，方法内没有 tint/filter 重置；不能写成该方法已经证明搜索/浮窗会 clearColorFilter。
- `MMNeat7extView` XML、X2C、程序化资源来源和一份有预算弱身份索引保留；资源冲突仍 UNKNOWN，图片、非聊天祖先、未知 selector 和自定义颜色不借用来源。
- FTS 具体点击混淆方法、设备本次每一帧的唯一清色调用者仍无新的独立运行证据。全 APK 大范围搜索的超时不能当作“不存在相关调用”的证明。
- 标题私有 `ChromeChange` 仍沿用字段值比较和原有恢复协议；未把任意标题背景外部缓存、副本特殊叶实例动画、SVG 自有工厂以及未知自绘一概改成此处的可信气泡颜色 journal。原生仅改特殊 blend mode 的行为继续保留其 mode，不承诺任意混合模式都得到与 SRC_IN 相同的像素结果。没有新的本版设备证据证明这些路径与两项反馈同因，不能据此宣称全部未知绘制/动画像素均已审计通过。

## Hook、资源和直接关联

- 独立 `monet_color`、主进程/3180、原生 libxposed API 102；原九项设置/INCLUDE 备份/分类/搜索/页面路由保持。色板基色/来源/模式热更新与范围选项重装保持。
- 不新增资源加载/搜索点击/Canvas Hook，不扩大共享白名单。既有 `onViewAdded`、`dispatchOnDraw`、`invalidateSelf`、WindowManager 成功观察及生命周期承担新语义。
- 31 修改、19 成功观察、53 通用句柄、3 自有句柄、55 会话槽、1 个 worker 任务保持；4MiB 共用恢复/来源预算、2048 弱视图、16 登记窗口、32 共用绘制/退休根保持。退出监听逐项受同一服务关闭管理。
- 直接关联：四页沉浸的背景/图像/系统栏交接；模块色板的首页扩展、侧屏和置顶分组；实际共享 Hook 管理器及安装器。数据库、消息消费、账号和发送路径未更改，不做无依据全功能排列组合。
- 本地组合复核使用真实管理器及生产安装器，平台执行体仍为声明明确的 JVM doubles。没有操作手机、Gradle、本地 APK 或 CI 跟踪。

## 验证与验收

验证期间没有放宽既有性能/范围断言：初版 mount 提示生命周期分别暴露 FTS 原生 OnDraw 晚写、成功 layout 后重复扫描、无挂载/布局/持有证据的冷离屏列表误准入三个回退；均收紧生产资格及 one-shot 收尾后再复跑。普通新增行只一次颜色遍历，120 稳定帧无新增扫描；只有本批挂载/layout 路径或同窗口已持有 dirty root 才能提前着色，冷列表仍按普通 clipping watcher 处理。

旧测试里 25 处 NinePatch/selector filter 读取改用独立测试侧实际 Paint/selector 读数，矩阵端点、双色几何、透明度、padding 及 patch 身份断言保持。最初把 ColorDrawable.setAlpha(73) 的参数误当 reported alpha=73 的新断言已纠正：AOSP 255*73>>8 实际为 72；测试保存原生实际值并额外严验 future base alpha，不将该测试错误冒充旧生产缺陷。

最后由主实施者直接运行完整 `check_monet.py`，退出 0（并非采用中断子代理状态作为通过证据）；随后冻结源码执行项目/SDK 联合验证。

最终命令、返回码、原始日志与冻结输入见 [validation.json](validation.json)、[本地结果](validation-local-final-b.json)、[SDK结果](validation-sdk-final-b.json)、[类型统计](sdk-types.json)及[宿主合同](host-3180.json)。两组验证与汇总时 **1242 项代码/验证输入**完全一致；SDK 联合检查另核对 **1146 项**生产/依赖/验证输入无漂移，**418 Java / 228 Kotlin** 类型通过。

| 检查 | 最终结果 |
| --- | --- |
| `python3 scripts/check_project.py` | 退出 0，包含完整莫奈/框架/配置/颜色与既有项目回归，新增缓存挂载、颜色所有权、实际 detach/弱引用专项均进入默认入口 |
| `check_monet_integration.py --deps … --work …` | 退出 0，真实 SDK/API102 类型及管理器/沉浸等直接消费者两种顺序、20/80次生命周期与失败保留/重试 |
| `check_monet_host_contracts.py --host-root … --record …` | 退出 0，已解码输入的精确 Smali/资源合同复核；不修改原 APK 或输入 |
| 实际旧 `e3fc650` + 六个背景子组、Launcher/ChattingUI缓存挂载、移除/旧栏/弱owner三子组 | **11 条**均编译后在指定行为断言退出 1，不是编译/工具缺失失败；由新默认入口运行对应新行为通过 |

final-a SDK 成功只对应其当时输入；本地验证在弱owner补齐前取消，不记最终成功。最终交付只认 final-b 两组与当前输入核对，保留原日志而不掩盖过程。编译有既有弃用/类型警告，没有宣称零警告。

源码及允许的本地检查已完成，Git 交付按中文提交、`origin/dev`/联网 `ls-remote` 同哈希及干净工作区核对。没有 Gradle、本地 APK、手机操作、CI 等待或下载。真实搜索返回/浮窗本版像素、ART/R8 与长期性能仍是独立待验收项，不写成“设备已彻底通过”。

同一版本验收顺序：首页直达多个旧/新聊天对照 → 首页点搜索、不输入也返回 → 再进入原聊天及另一个聊天 → 搜索入聊/返回后从首页进入 → 浮窗进入/全屏恢复后重复 → 左右正文、卡片的正常/按压状态、图片保持、单开/与沉浸同开 → 关闭莫奈检查原色。反复20次，并在同条件长用中核对首帧、帧耗时/CPU/GC/内存趋势。
