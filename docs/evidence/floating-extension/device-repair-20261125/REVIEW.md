# Nice 1.0.117 悬浮扩展实机反馈修复

本轮按用户要求参考原附件中的 Hook 逻辑定位修复，完成允许的本地验证后提交推送。基准为 `dev`、`460b859`，开始时工作区干净；已刷新 `origin/dev`，当时无新增远端提交。

## 实机证据与参考

用户反馈 1.0.116 标题栏不是三段式、输入框无效。原实机日志记录了 9 次 `feature.lifecycle.floating_chat_footer: NoSuchFieldException`，位置均为 `FloatingChatFooter$FooterTargets.field`；没有记录缺失字段名或标题栏布局设置值。该失败反馈保留为旧版失败，不能由旧六组本地通过替代。

已找回用户附件 `w.zip`，仅参考其中悬浮标题栏、悬浮输入框和卡片视觉三份源码，不修改参考工程。SHA256：

- 标题栏：`ed15de09d9981c767f005e277a64aeb07e2a9a1b1269f14b035bc1946995cb20`
- 输入框：`03235d869bd87af9a4921af9e5f485b24aeb37ef78c2ff912ae818d20027087b`
- 卡片视觉：`805e01553b3af72d64ac725bfe6f0a79c33c541b0ee292fb14d63f930a2adec5`

完整微信 8.0.78（3180）APK 的 SHA256 为 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。

## 输入框字段修复

`EdgeToEdgeWrapperLayout` 实际位于 `classes7.dex`；`getNavigationBarBackgroundColor():int` 和 `setNavigationBarBackgroundColor(int):void` 的字节码分别直接读取、写入 `C:int`。旧代码错误地通过属性名 `navigationBarBackgroundColor` 查找反射字段，使整个输入框安装器在安装前失败。改为已核实的 `C`，继续使用原 getter/setter 写入及弱所有权账本比较恢复，不改变输入框面板 Hook 目标或扩大预算。

原有 DEX 检查只覆盖 15 个保留文件，缺少 `classes7.dex`，安装器夹具也完全没有该包装类。旧说明“包装类不存在”只成立于不完整验证输入，不能代表宿主 APK。现在默认读取完整 APK，明确验证 26 个方法、3 个实例字段、两个颜色 accessor 方法体和 `AppPanel.setPortHeighPx` 对 `p0/W` 的写入。使用不完整 `--dex` 输入时会明确失败。

加入真实包装类的 JVM 声明后，旧生产安装器先复现 `NoSuchFieldException: navigationBarBackgroundColor`：[原始失败日志](installer-before.log)、[命令与返回码](installer-before.result.json)。新增 80 次实际输入框包装布局回归，覆盖上置／下置、透明导航色、顶部及左右 inset 保留、关闭还原、宿主后写保护及原生 Paint 恢复；Android／宿主方法体为明确 JVM 替身。

## 标题栏分体状态修复

真实3180资源链 `ss.xml → bb.xml` 使用 `ActionBarContainer → Toolbar`，`ba.xml/bl.xml` 都是包含居中标题和靠右菜单的 `RelativeLayout`，与现有结构识别相符。参考源码与 Nice 均默认一体式；三段式对应设置中的“分体式”。设备日志未记录该设置，不能将默认值或某一结构变动认定为现场唯一原因，也不擅自改写已有用户选择。

已确认并补修分体状态失效缺口：复用缓存前，原来只检查根布局仍属于 Toolbar，未检查左侧、标题、右侧三个原生子视图是否仍属于该根。原生替换其中任一子视图后，旧引用仍被复用，卡片位置与菜单观察可能继续跟随已脱离的视图。现在三段归属都须成立才复用，否则回收旧装饰和监听并按当前原生结构重建。

接续只读审查又确认，单有上述检查仍不能覆盖原生事件路径：排队的分体更新直接读取缓存，且左／中两段原本没有附着变化观察，根与聊天布局尺寸不变时不保证进入常规重应用。最终实现把三段加入既有附着监听集合，沿用单个合并更新回调；回调先经过同一归属检查再重建。每个已有分体状态最多增加三个附着观察，沿原状态一起释放，继续受32个状态上限约束；不新增Hook、线程、轮询或每帧扫描。

早期直接重应用的通过仅覆盖当时入口；最终替换回归改为实际注册监听器驱动：同一UI轮次完成移除／补入，不改变根或ChattingUILayout几何，不额外调用重应用，仅派发原生子树已注册的detach并执行主线程队列。临时缺段的安全回退及后续常规重应用仍单独覆盖；跨UI轮次才补入子段时，恢复依赖现有常规reconciliation，没有把手工apply的回归说成仅补入事件即可自动恢复。JVM事件派发不等于设备ART／真实显示验收。

新事件回归已在两份真实旧源码上复现失败：原提交`460b859`的标题栏先通过默认／一体／分体切换，再在首个左段替换的注册detach重建断言退出1，见[原版日志](header-before.log)、[提交来源、命令与SHA256](header-before.result.json)；仅补parent检查、尚未修事件入口的中间源码也在同一断言退出1，见[中间版日志](event-path-before.log)和[命令、耗时及源码／测试SHA256](event-path-before.result.json)。前者可由[对照脚本](check-header-before.py)从原提交提取复跑。失败证明原来测试入口覆盖不足，不将它描述成设备现场已确认的唯一根因。

## Hook 与资源协作

运行范围继续限定微信3180主进程及宿主加载器。输入框不新增 Hook：两个构造器及 `onAttachedToWindow` 成功后观察、既有 Insets／面板／键盘修改链保持原目标与阶段，仍经 `FeatureContext` 和专用共享适配器管理。与标题栏共享 attach 和 fitInsets，宿主至多执行一次。

审查另发现，若输入框直接把莫奈已映射的 `C` 保存为原值，再写透明色，莫奈的非opaque分支会丢弃其原色账本，关闭顺序可能留下旧配色。新增有界弱导航背景 claim，仅交还、暂停原生包装类的 `NAVIGATION_BACKGROUND`，不接管莫奈顶部状态栏或 Window 颜色；真实莫奈成功 setter 观察及原生后写比较恢复继续保留。输入框在捕获 Paint/C 前取得此 claim，Insets 先于 Activity 可解析的路径允许后续 attach 仅重试颜色，不重复扣 inset。

失败 claim 先留清理债，本代禁止再次捕获可能已部分交还的颜色，关闭清理后新代才重试；恢复 C/Paint 仍失败时不提前释放 claim。新增83个真实输入框／账本／交接器场景使用明确的莫奈 owner-contract 替身，覆盖80个双开启／关闭顺序、交接写前／部分恢复后失败及新代重试、C反射恢复失败后的再次关闭。该替身不等于真实 `MonetServices` 或设备验收；真实消费者另由莫奈专项回归核验。所有状态仍归属独立功能，Hook 与资源额度不扩。新导航claim每窗口最多2个弱持有者、每代最多32个弱Activity；复用原账本每次24项清理额度，无新增线程、轮询或Hook。

真实 `MonetServices` 消费者另补8个组合：两种启用顺序 × 两种关闭顺序 × 有／无原生后写，核对claim仅交还C、顶部状态栏与Window颜色／顶部图标标志保留、持有期setter与刷新不改写C、最后恢复及重新配色后仍能回到实际原色。底部导航图标继续按原有策略计算。这套回归使用真实莫奈及交接器，Android和原生字段／setter方法体仍为明确JVM替身，已进入既有莫奈native覆盖套件。

## 验证与交付边界

首个最终批次的后台任务记录丢失，经核查无剩余编译进程、无各组结果和汇总，仅保存了输入快照与空的SDK日志，按中断而非通过登记：[中断记录](final/interrupted.json)。之后在独立`final-rerun`目录重新编译，SDK、运行时和安装器三组结果退出0；本会话接续时标题栏日志为空，仍无进程／结果／汇总。核对1,243项冻结输入与保留SDK的源码、依赖指纹后，先保留前三组并在`final-continuation`补缺，见[恢复记录](final-continuation/recovery.json)。

该接续批次的直接重应用标题栏专项曾通过，但只读审查发现注册事件路径缺口，故在Compose阶段取消并补修，[取消记录](final-continuation/interrupted.json)保留；没有把它计为最终验证。事件修复与新回归冻结后，在全新`final-event`目录重新执行全部七组，重新编译完整SDK，不复用上述中断批次的编译输出。

莫奈专项的首轮夹具编译失败及后续成功结果另保留为工具回话逐字导出：[来源与命令](coverage-tool-runs.json)、[夹具失败](coverage-fixture-compile-failure.tool-output.log)、[成功](coverage-pass.tool-output.log)。它们不是当时命令直接写入的日志，也不虚构运行耗时。失败仅由新测试引用了JVM View替身未声明的无关layout位常量引起，改用等值 `0x100` 后原断言通过；生产与平台夹具未因此放宽。

2026-11-25最终七组 **7／7全部退出0**，**1,243项生产／验证源码及配置输入前后SHA256一致**；[最终汇总](final-event/summary.json)为`all_passed=true`、`inputs_unchanged=true`。以下均对应包含事件入口补修的最终源码，之前中断批次只保留历史。

| 检查 | 退出码 | 覆盖与日志 |
| --- | ---: | --- |
| SDK/API102与沉浸联动 | 0 | [完整生产编译与五套联动](final-event/sdk-immersive.log) |
| 分体标题栏 | 0 | [60次注册detach驱动的三段替换](final-event/floating-header.log)，含新几何、旧监听释放、旧代及关闭后迟到回调；另覆盖默认／切换／缺段安全回退与后续常规重应用／原生后写 |
| 浮窗运行时 | 0 | [共享Hook、账本、间距与系统栏](final-event/floating-runtime.log) |
| 实际安装器 | 0 | [80组合启停、68安装失败位置、207恢复场景](final-event/floating-install.log)，含80包装布局与83导航交接场景 |
| Compose | 0 | [全部设置UI与真实路由编译](final-event/compose.log) |
| 完整APK合同 | 0 | [26个精确方法、3个字段、颜色accessor与AppPanel写入](final-event/native.log)，[宿主指纹与声明](final-event/native-contracts.json) |
| 完整项目 | 0 | [36套core、源码边界、宿主／群员头衔、完整莫奈等回归](final-event/project-final.log)，含8种真实莫奈导航交接组合 |

[最终执行脚本](final-event/verify.py)、各组命令／时间／返回码、输入前后指纹及SDK输入指纹一并保留；[提交前核对](precommit-check.json)记录冻结输入、暂存区与证据检查。提交前复核全部冻结输入与工作区／暂存区一致，确认没有冲突、非预期二进制或凭证；按授权统一中文提交并普通推送`origin/dev`，不强制覆盖远端。交付闭环还核对提交树输入、实际远端引用与本地HEAD同哈希、工作区干净；最终提交哈希与实际推送结果在交付回复报告，以Git结果为准。

未运行Gradle、不构建本地APK、不操作手机、不跟踪CI。新版ART Hook、真实显示和触摸、键盘／表情／加号交互、横竖屏／大字体、Android/R8与长期性能仍需用户实机复测；本地7／7不替代这些验收。三段式仍需选择“布局 → 分体式”，不改写原有用户选择。
