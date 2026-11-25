# 分体悬浮标题栏返场着色与左侧未读角标修复

> 本文及其 `final/`、`delivery-check.json` 是远端整合前的本地修复快照，下面“未提交推送”、31 功能预算和旧 HEAD 均保留原时点。用户后续已明确授权拉取远端适配并提交推送；1.0.119 的最新整合、32 功能预算及 Git 交付见[整合交付](DELIVERY.md)。

- 用户要求：仔细定位并修复“首次入聊着色、以后不着色”和左上未读标识；完成后不提交、不推送。
- 基准：`dev` / `aec157c5477cfc36166399b3dfad5eb7657f1274`，Nice 1.0.117（126）。接续时已有三处未提交生产修改，已保留并补全；未改版本号、设置或备份格式。
- 固定清单：①源码与原生合同定位、②最小修复和失败回归、③冻结输入验证、④交付记录和 Git 核对均完成，本地源码交付 4／4；新版实机两项仍为待验收。

## 证据与定位

### 返场掉色

旧版[标题栏实现](../../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingChatHeader.kt)在 `createSeparatedHeaderState` 创建时先调用 `sampleHeaderSurfaceColor`，然后才通过 `FloatingMutationLedger.background` → `MonetSurfaceHandoff.claimBackground` 交接原生背景。莫奈在交接回调中恢复原色，浮窗持有 claim 时莫奈暂停改写这层原生背景。

因此首次创建时若莫奈已先应用，卡片保存的是莫奈像素；退出恢复／重建后，仍然对已经还原的原生标题层采样，卡片便保存原色。自绘 `SeparatedHeaderDecorationView` 只读取这个固定值，不能靠莫奈继续改写原生背景补救。两种所有者执行先后可以产生不同结果。

本轮将原生背景交接移到采样前，保存真正的原生基线。绘制刷新时，使用现有只读 `MonetUiTheme` 快照的 `nativeBackgroundColor`，按原有 `MonetColorPolicy` 相同分类与开关取色；背景、强调色、文字与气泡的独立门控、原色 alpha、透明／低 alpha 遮罩以及未知语义色保护保持原有规则。`MonetColorPolicy.map` 提取分类为 `role`，原生调用者的映射规则不变。关闭莫奈或关闭背景着色时，卡片回到已保存原生色，不依赖另一功能保持开启。

这是静态所有权链及原生产类回归可证的源码缺口。接续没有携带原截图，也没有本版本可区分“从未着色／后续覆盖”的进程内采样；不把此处本地复现记为该设备全部时序的唯一根因。

### 未读标识

微信 8.0.78（3180）实际 `ba.xml` 中，返回容器 `actionbar_up_indicator`（`0x7f0a0158`）可点击；其内部包含返回箭头 `a4p`（`0x7f0a05f7`）、未读 `osp` TextView（`0x7f0a6ec8`）和其他操作文字 `fv`。同一 `osp` ID 在别的菜单布局还有用途，不能全局隐藏。

旧版只按返回图标中心绘制圆卡，完整保留左侧原生子树，未处理旁边的 `osp`，因此未读控件仍可画在圆卡外。原生 `com.tencent.mm.ui.j.e` 绑定该控件；`j.h(int)` 及多选退出 `component.a1.c0()` 都能延后写入 `VISIBLE` 与文字，多选进入 `a1.Z(...)` 则隐藏并修改原生状态。直接一次写 `GONE` 不能承受这些原生后写；恢复时也不能根据旧缓存计数强行设为可见。

仅在已识别的聊天分体左段内匹配精确 ID 且类型为 TextView 的控件，通过现有 mutation ledger 把 alpha 设为 0。原生 visibility、文字、计数缓存、编辑状态及返回／取消回调继续由微信维护；没有拦截未读业务。切回一体式、结构重建或关闭时比较恢复原 alpha，保留不同值的后写。原生字段为 final，仅构造时绑定；核查到的 `j.h`、`fg`、`a1.Z/c0` 链没有 alpha 写入或单独替换角标的证据，因此未增加全局 setter Hook、轮询或监听器。

DexSQL 查询／调用者、JADX 上下文、Smali 关键分支及资源哈希见 [native 证据](native/provenance.json)。该证据只涉及静态控制流，不包含聊天内容、联系人或设备截图。

## 生效链、兼容与资源

现有 `floating_chat_header` 的配置 → 宿主通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `FloatingExtensionFeature.installHeader` → `FloatingHeaderInstaller` → `FloatingChatHeader` 链保持。目标仍为微信 3180 主进程、实际宿主 ClassLoader；原生 API102 的目标签名、前后阶段、成功／失败和宿主至多一次执行均未改变。默认关闭、默认一体式、八项标题设置、六项输入框设置及 INCLUDE 备份保持。

直接关联：莫奈（原生背景交接和只读色板）、输入框及四页沉浸（共享布局／背景／系统栏恢复）、既有分体左右中原生重绑事件。莫奈 `map` 的所有原生调用者由项目中的实际生产策略、绘制、生命周期和模块主题检查覆盖；通用管理器、共享目标白名单及预算没有修改。

资源申报前后相同，详见 [budget.json](budget.json)：

| 项目 | 修改型订阅 | 通用句柄 | 转交句柄 | 成功观察 | 任务 | 缓存权重 |
| --- | ---: | ---: | ---: | ---: | ---: | ---: |
| 标题栏 | 8 | 13 | 2 | 0 | 0 | 0 |
| 输入框 | 11 | 15 | 2 | 0 | 0 | 0 |
| 莫奈 | 31 | 60 | 3 | 26 | 1 | 4 MiB |

31 个功能申报总和：393 修改、1003 通用句柄、406 转交句柄、32 observe、203 after、4 scoped、58 任务、40 能力租约、21754 缓存条目／99188736 B；全局缓存申报上限仍为 96 MiB（100663296 B），未扩容。上述是资源准入额度，不是设备实测 RAM。

每个既有分体状态增加一个现有 TextView 引用及原 alpha，受原 32 个根／512 视图 mutation 边界管理；alpha 使用现有属性槽。背景颜色读取当前快照为常量时间，无新增线程、Hook、任务、延迟刷新、全窗遍历或常驻缓存。关闭与旧代隔离继续由原 FeatureContext 所有权及 ledger 负责。

## 验证

[预检查记录](precheck-attempts.json)保留两次夹具问题：第一次错误读取安装器 Session 的 `application` 字段（真实名称为 `app`），退出 1；修正后发现通用平台替身每次创建新的 Resources/Configuration，导致深色 uiMode 不保留，退出 1。本轮仅在标题专项内修正资源替身为每 Context 稳定配置，生产代码未因这两次失败放宽断言。随后 SDK 签名编译及标题所有行为预检退出 0。

- 原版失败对照：[独立复现脚本](check-before.py)检查旧 SDK 的源指纹与 HEAD 一致，使用旧生产 Header 类和新平台／宿主替身分别验证首入／返场与迟到未读；结果见 [before-results.json](before-results.json)。不用修复版 Header 覆盖旧版。
- 新标题专项：40 次浅／深退出重入，实际 `onDraw` 三卡／阴影提交色、莫奈背景关闭与整个关闭后原色；20 次分体／一体／重入／关闭，迟到 visibility/text、原生返回容器和其他文字隔离、alpha 恢复与直接关闭时不同值后写保护；既有 60 次左／中／右替换、旧监听释放与迟到回调隔离。着色专项由夹具调用实际 `applyHeaderStyle` 进入，退出分发已注册 detach 回调；使用生产 handoff/ledger 和色板／绘制实现，仅原生恢复背景回调由 Proxy 替身提供，不等同完整真实莫奈所有者或 Android 首帧挂载链。
- 新模块配色回归：2 seed × AUTO/LIGHT/DARK × 两 uiMode × 16 门控 × 56 RGB × 9 alpha，共 96768 例，直接比较生产策略并独立断言语义角色、未知色、低 alpha、透明色、模式强制和 Intent 快照复制。
- 最终五组 **5／5 全部退出 0**，**1243 项输入前后 SHA256 一致**：[验证汇总](final/summary.json)。

| 命令 | 返回码 | 证据与覆盖 |
| --- | ---: | --- |
| `python3 -u scripts/check_immersive_first_chat.py` | 0 | [SDK／沉浸日志](final/sdk-immersive.log)，全量当前生产 SDK/API102 类型、原生绑定替身、80 次关联启停及背景恢复 |
| `python3 -u scripts/check_floating_header.py --sdk <SDK> --work <HEADER>` | 0 | [标题日志](final/floating-header.log)，40 返场／20 未读／60 三段替换 |
| `python3 -u scripts/check_floating_runtime.py --sdk <SDK>` | 0 | [共享恢复日志](final/floating-runtime.log)，额度、原生一次执行、关闭和清理失败重试 |
| `python3 -u scripts/check_floating_install.py --sdk <SDK> --work <INSTALL>` | 0 | [安装器日志](final/floating-install.log)，80 启停／68 失败位置／207 恢复场景 |
| `python3 -u scripts/check_project.py` | 0 | [项目日志](final/project.log)，core 生命周期／配置备份、策略／绘制、96768 色板组合及真实莫奈消费者的 8 种导航交接 |

`<SDK>`、`<HEADER>`、`<INSTALL>` 的实际路径与每条完整命令、时间和返回码见 [验证汇总](final/summary.json)；运行入口为 [verify.py](final/verify.py)。最终 [输入清单](final/inputs-after.json) 与 [SDK 输入指纹](final/sdk-input-sha256.json) 绑定生产源码。最终差异格式、当前输入复核及 Git 状态见 [delivery-check.json](delivery-check.json)。

## 交付边界

本轮只进行本地源码修复、定向 SDK/API102 编译与 JVM／静态检查。平台、微信方法体和采样／绘制边界为明确替身；并未运行 Gradle、构建 APK、操作手机或跟踪 CI。

Android/R8、真实 ART Hook、首入与连续返场的像素／触摸、多选进入退出、未读为 0／正数／99+、浅深切换、莫奈开关、分体／一体切换、输入框／沉浸共存及至少 60 分钟帧耗时／GC／内存趋势均待实机验收。由用户操作手机，现有本地通过不转记为实机成功。

最终 HEAD 仍为 `aec157c5477cfc36166399b3dfad5eb7657f1274`，分支 `dev`；暂存区为空，三处生产源码、四处验证文件及功能说明／新证据保留在工作区。未暂存、未提交、未推送，未联网核对或改动远端。最终记录见 [delivery-check.json](delivery-check.json)。
