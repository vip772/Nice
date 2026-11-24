# Nice 1.0.109：聊天加号／表情面板首次显示配色修复

## 范围与基准

- 分支 `dev`，基准 `3baffd08360c6a5d85a4ff72e2677ee807749c76`，Nice 1.0.108（117）。恢复任务时已有 7 个未提交文件：生产安装器／预算、宿主合同脚本及面板回归；本轮保留并核查后续修，不覆盖其他功能。
- 用户反馈：首次进入新的聊天，加号面板和表情面板保持原色，返回重进后才着色。本轮针对这个首显缺口，不把以往搜索／浮窗的全部实机问题一并声明已通过。
- 版本递增为 **1.0.109（118）**。不操作手机、不运行 Gradle／本地 APK、不追踪 CI。

## 缺口与修复

### 隐藏面板显示没有确定的重处理事件

已布局聊天中的隐藏面板会被普通可见区域遍历跳过。原代码依赖布局／滚动／聊天行变化发现显现；面板显示本身没有独立成功观察，在没有额外布局或滚动的首份显示列表之前，可能没有颜色批次。返回重进会触发窗口重新处理，因此掩盖首次显现缺口。

本轮新增两条受 `FeatureContext.after` 管理的成功观察：

| 实际声明／完整签名 | 成功后的处理 |
| --- | --- |
| `com.tencent.mm.pluginsdk.ui.chat.ChatFooter.setAppPanelVisible(int):void` | 仅 `VISIBLE`、主线程、本代、已附着且处于聊天的真实 `AppPanel`（ID `0x7f0a0ef2`）入队。 |
| `com.tencent.mm.pluginsdk.ui.ChatFooterPanel.setVisibility(int):void` | 仅 `VISIBLE`、主线程、本代、已附着且处于聊天的该类型面板入队。 |

实际类型由微信主进程 Application 的 ClassLoader 解析，限定微信 **8.0.78／3180**。安装前检查方法返回／实例属性和 `ChatFooter.h:AppPanel` 类型，签名缺失失败关闭，不放宽未知类型白名单。新观察不改参数、结果、宿主异常或可见性业务；宿主仍执行一次。

### 原生适配器直接挂接漏过 onViewAdded

面板内部 AdapterView／缓存条目可走 `ViewGroup.attachViewToParent(View,int,LayoutParams):void`，不经过原来的新增子视图观察。复用已有该方法的修改包装，在宿主成功执行后，仅已确认面板祖先内的已附着子树入队；原聊天列表分支保持。先筛真实聊天列表／面板祖先，再查询窗口，避免所有 attach 无条件逐窗查找。

两个来源都复用既有弱窗口、合并脏根、整批准入和预绘制／OnDraw 收尾。常规调用、原生晚置可见和原生 OnDraw 中显现均在显示列表记录边界之前完成；不新增帧轮询、延时染色任务、资源加载或独立扫描线程。

## 真实宿主证据

本机现有用户 APK 解码输入只读核查，指纹沿用 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。

- `ChatFooter.setAppPanelVisible(I)V` 的确读取 `h:AppPanel` 并调用 `View.setVisibility(I)V`，随后更新原生提示。
- `ChatFooterPanel.setVisibility(I)V` 的确调用平台 `View.setVisibility` 并保留其可见性通知。
- `SmileyPanelImpl extends SmileyPanel extends ChatFooterPanel`；`SmileyPanelImpl` 自身 override 的 `setVisibility` 明确 `invoke-super ... ChatFooterPanel.setVisibility`，因此基类观察不会漏掉该真实实现。JVM 替身保留这条继承和转发链，不只假定继承。
- 布局 `t8` 中 `ChatFooterBottom` 包含 ID `bhm` 的真实 AppPanel；`hy` 为其面板内容。
- 新脚本逐方法核查关键指令，结果为 **23 个 Smali 合同、36 个资源 ID、48 项冻结输入**。本轮使用新的[最终 host-3180.json](../chat-panels-109-final/host-3180.json)；1.0.108 的旧合同记录保留为历史快照，不拿它证明本轮新 Hook。

## Hook 协作、资源与恢复

- 独立功能 `monet_color` 和九项配置／INCLUDE 备份不变；没有修改聊天内容、发送、支付、账户、数据库或点击流程。
- 两条新 after 没有其他生产所有者；平台全局 `View.setVisibility` 没有新增 Hook。首页侧屏的既有平台可见性修改与这两条宿主包装是不同声明；调用顺序仍由原生包装驱动，不短路其内部原调用。
- 既有 `attachViewToParent` 仍归莫奈，修改数保持 **31**；after **19→21**，总目标 **50→52**。通用句柄 **53→55**，自有句柄 **3**；会话槽 **55→57**，覆盖 Hook、监听、缓存与延迟创建的单 worker。只增加新增观察确需的两个名额，不改共享管理器／冲突白名单／其他所有者分区。
- **4MiB／2048 弱视图／16 窗口／32 共用根／384 候选／48 层／4096 遍历／单任务槽**不扩大。面板和条目沿用原颜色恢复账本，关闭比较恢复；图片／表情内容、原生自定义后写保持。
- 恢复时原补丁的会话槽仍为 55，导致 `Resource ownership capacity exceeded`、安装整体回滚；本轮专项确实先失败，非把它记成配色成功。会话槽 56 也在全量 Activity resume 创建懒 worker 时失败；最终 57 随真实生产安装／恢复／关闭／失败回滚回归通过。过程失败与最终证据区分，不提高全局上限掩盖独占冲突。
- 四页沉浸与莫奈共享的背景／图片／系统栏交接是直接关联；生产管理器和安装器、沉浸与背景共享路径按现有联合入口复核，不对无关功能作无依据组合。

## 验证

最终命令、返回码、原始日志及输入 SHA256 见[最终本地验证](../chat-panels-109-final/validation-local.json)和[最终 SDK 联合验证](../chat-panels-109-final/validation-sdk.json)；同目录保留首轮成功快照，最终回归以 final 目录记录为准。

| 检查 | 结果与范围 |
| --- | --- |
| `check_monet.py --production-revision 3baffd0 --first-visible plus-panel` | 旧真实生产类成功编译后在首显颜色行为断言退出 **1**。 |
| `check_monet.py --production-revision 3baffd0 --first-visible emoji-panel` | 旧真实生产类成功编译后在首显颜色行为断言退出 **1**。 |
| `python3 scripts/check_project.py` | **退出 0**；包含完整莫奈、配置／框架／颜色策略／Drawable 和既有项目回归。 |
| 新面板回归（已纳入默认入口） | 加号／表情分别 24 次显现 × 普通／late pre-draw／OnDraw 三阶段；适配器直接挂接、前景配对、图片保留、120 稳定隐藏帧、关闭后迟到显现及比较恢复。 |
| 面板边界 | 非聊天面板、已停止窗口、预算拒绝零前缀、无事件不重试、真实可见事件重试、原生自定义后写保持。另对 1000 次无关 attach 记录父链读取不超过 3000 次（包含平台替身原生 child.getParent 校验），`getRootView`/窗口探测为 0、颜色账本不增长。 |
| 重复显现 | 每轮先连续发出三个同帧 `VISIBLE`，合并为一个待绘根并在当前显示边界完成；不会为单帧重复调用排入多份扫描。跨帧重复的真实原生事件仍允许重新处理面板，以兼容宿主更新/容量释放后的重试。 |
| 精确宿主合同 | **退出 0**；只读上述声明／资源，不修改解码输入。 |
| `check_monet_integration.py --deps … --work …` | 结果以[最终联合验证记录](../chat-panels-109-final/validation-sdk.json)为准；真实 SDK/API102 类型、既有沉浸和实际共享管理器直接消费者。 |

测试新增前景断言曾误用不存在的 `ON_BACKGROUND`，编译失败后修正为本项目实际 `ON_SURFACE`；不是旧生产失败证据。独立只读审查提出的 SmileyPanel override 链和资源槽遗漏均已核实处理。

### 性能与验收边界

稳定帧没有新扫描或任务；同帧多来源沿原队列合并。`VISIBLE→VISIBLE` 仍视为真实原生刷新事件（也允许容量释放后的显式重试），不以缓存“已显示”跳过可能的原生重绑定。不是每个重复原生调用都零工作。全局 attach 的新增祖先识别最多 48 层、无反射／I/O／资源加载，但不是设备上测得的零成本；该高频路径在本机帧耗时／CPU／分配／GC／长期内存仍待量化。

上述 JVM doubles 与 SDK 类型检查不是 ART、HWUI 像素、R8 或长期性能证明。新版 **加号／表情实机 0/2，待用户复测**：首次进一个未打开面板的新聊天→点加号→切表情→切回加号→返回另一聊天重复；对照正常／按压状态、图片／表情内容、开关关闭恢复，再与四页沉浸同开。至少20次并长期同条件比较帧时与内存；不把历史版本确认转记本版通过。

源码与允许本地检查完成后统一中文提交推送；Git 结果以实际本地 HEAD、联网远端同哈希和干净工作区核对。不等待／下载 CI 产物。
