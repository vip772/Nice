# 首次注入日志与两个设置页调整

## 现场与交付口径

- 仓库 `/root/Nice`，分支 `dev`；本轮基准 `0bf32adc8b474055ffe84711e9ca53df2328574e`，保留版本 **1.0.137（146）**。
- 用户确认上一轮半屏相册及分类数量验收成功后，提出本轮三项需求：私有空间首次注入日志排查、移除拦截三开关同页、改名监控链接颜色复用进退群色盘。上一轮验收不转记为本轮验收，也不补填 Android/R8 或量化性能。
- 接续时 29 个在途文件完整保留，暂存区为空；已在固定备份目录保存 `pre-delivery-worktree.tar.gz` 与 `pre-delivery.diff`。未重置、清理或修改其他仓库。
- 用户最新授权为“继续完成，完全后直接提交推送”。固定源码清单①日志与依赖核查、②实现、③允许的本地验证已完成 **3/4**；④以统一中文提交、实际远端同 SHA、工作区干净闭环后计 **4/4（源码交付）**。这不代表红包业务根治或本轮实机通过。
- 提交推送后的实际 SHA 与工作区结果记在 `/storage/emulated/0/1-Nice备份/first-inject-ui-20261204/git-close.json`，不在待创建的提交内预造提交号。

## 故障结论与修改范围

原日志共 13 条：插件管理访问拒绝 3 条、插件运行访问拒绝 2 条、消息详情空指针 3 条、红包汇总异常 5 条。原始用户附件、图片与聊天数据不进入仓库。

### 1. 插件目录：已定位硬编码跨空间缺陷并修正，私有空间实机待验收

原运行扫描和管理链都固定访问用户 0 的 `/storage/emulated/0/Android/media/com.tencent.mm/Nice/脚本插件/`，与用户明确的私有空间微信环境不匹配。现在由微信 `Application.getExternalMediaDirs()[0]` 解析当前用户的主媒体目录，再追加 `Nice/脚本插件`：

- `HostPluginRuntime.directory(Application)` 作为运行扫描、管理 LIST、DELETE、ZIP 的同一根目录来源；返回页面的 `directory` 是实际使用路径。
- `PluginManagement` 构造器不访问存储，默认路径在现有工作线程解析；测试注入路径仅用于夹具。
- 未提供主媒体目录、数组为空或第 0 项为空时明确失败，不回退用户 0、其他卷或其他空间，不做跨空间迁移。
- 未增加权限、Hook、轮询、锁缓存或线程，管理页总开关关闭时仍沿原管理工作线程执行。

公开运行入口的当前空间加载、主/私有空间独立 LIST 与删除、首次建目录、无主卷拒绝已运行生产类 JVM 回归。该结果不能代替 Android UID、SELinux、存储权限或真实私有空间验证；真实访问拒绝仍可能有平台条件，不能承诺消除所有权限错误。

### 2. 消息详情：已定位清理时子节点索引失效并修正，设备路径待复测

`removeTaggedMessageDetailsViews` 倒序遍历时，删除标签会经 `removeMessageDetailsLabel` 调用 `MessageDetailsFinderColumn.restore(parent)`。后者把原卡片移回宿主并清空旧 column，尚未消费的旧索引因此可能取到 null，原非空递归在该位置触发 NPE。

本轮仅将读取改为 `root.getChildAt(index--) ?: continue`，非标签分支只对仍有子项的 ViewGroup 递归。Finder 包装/恢复、消息时间和其他功能逻辑不改；没有生产测试接口或新 runtime。平台替身同步遵循 Android 的越界 `getChildAt` 返回 null 合同。

新测试从真实已安装代际的资源所有权链找到生产 `MessageDetailsRuntime`，直接执行原清理方法；20 轮覆盖保留标签、删除标签、原卡身份/槽位/布局参数、旧 column 脱离和重复清理。最新完整消息套件返回 0，未跳过冻结 DEX 或 KXML 解析器检查。脚本最后的通用 `SKIPPED ... above` 提示并不表示本次传入了 skip 参数。

### 3. 红包：诊断丢失已修正，五条历史业务错误根因仍未定位

旧 `PaymentResources.reportStage()` 总是在汇总位置重建相同 `IllegalStateException`，原类型、cause 与失败位置丢失。现在该方法接收原 `Throwable`，六个直接调用类的 catch 路径传原异常；没有异常对象的明确拒绝/构造/派发失败在调用点创建固定异常。

- 保留 `hb_log_enable` 门控；`HostRuntime.reportErrorAccepted` 仍只输出异常类、直接 cause 类与首个模块栈位置，不输出任意异常消息或完整宿主栈。既有错误速率和日志容量不变。
- `RedPacketHooker.logx` 及重要字符串筛选保留；这些路径仍是固定汇总异常，不能宣称每个上游诊断现在都保留原 Throwable。
- 六个业务检查、完整安装预算与转账共存通过；安装回归断言收到同一个带 cause 的原异常对象。业务发送、重试、去重、Hook、预算和队列未改变。
- 旧附件缺少真实业务阶段/原异常，不能从汇总行逆推出五条业务错误的唯一来源。本轮是诊断链修复，**不是五条红包业务错误已根治**；如再次发生，需要新的脱敏类型/模块位置才能继续定位，不新增常驻或扩大采集。

## 设置页与完整生效链

### 移除拦截

`ChatUtilityPages.kt` 删除三个中间入口，复用现有 52dp `MonitorSwitchRow`，直接显示独立开关、原说明和忙碌禁用。`FeatureScreens.kt` 继续识别根路由与旧子路由，但全部显示同页。

三个原键 `remove_restrictions.typing`、`.call_media`、`.forward` 均保持默认 false、独立持久化及 `BackupPolicy.INCLUDE`。没有新增总开关、配置键或迁移格式。对应生产安装器和输入/通话/转发业务不变；8 种开关组合、20 种转发源组合、80 轮启停及 15 处安装回滚由聊天工具专项覆盖。新增源码守卫已纳入项目检查；源码守卫不等于 Compose 真实渲染验收。

### 改名监控颜色

`GroupRenameMonitorPage.kt` 在原颜色编辑处复用进退群监控的 `GradientEditor`，`colorStops=1`，使用 Nice 当前主题；配置仍写入 `group_rename_monitor.wxid_color`。保留原手动草稿、6/8 位十六进制校验与“应用链接颜色”按钮。原默认 `#576B95`、备份、模板、监听、发送和链接着色逻辑不改，没有另建色盘实现。

共同链路保持：设置页 → `SettingsModel.update` 串行持久化 → 统一 ConfigStore/ConfigProvider 与宿主通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 真实安装器 → 原生回调/管理结果 → 原代际资源关闭。宿主范围仍为微信 8.0.78 / 3180 主进程，加载器与原精确目标合同未变；不支持版本、未启用及失败路径维持原拒绝/回滚机制。

## 资源预算及独立性审查

已直接编译执行当前 core 的 `FeatureDefinitions` 和 `FeatureResourcePlan`，结果见 [budget.json](budget.json) 与可复跑的 [BudgetSnapshot.java](BudgetSnapshot.java)。定义、运行时管理器及共享适配器与基准无差异，本轮全部增量为 0，不调整额度或功能能力。

| 类别 | 修改前/后总声明 | 全局声明上限 | 增量 |
| --- | ---: | ---: | ---: |
| 功能数 | 51 | 256 | 0 |
| 独占修改 | 453 | 4096 | 0 |
| 通用/owned 句柄 | 1211 / 475 | 各 8192 | 0 |
| observe / after / scoped | 32 / 242 / 6 | 4096 / 1024 / 1024 | 0 |
| 任务槽 | 142 | 2048 | 0 |
| 缓存条数 | 22455 | 65536 | 0 |
| 缓存权重字节 | 659456000 B | 659488768 B | 0 |
| 能力租约 | 59 | 1024 | 0 |

缓存余量 **32768 B（32 KiB）**，不是设备 RAM。含受审适配器后的生成修改分区容量为 541、通用句柄分区容量为 1573；这是分区容量，不是本轮实际安装 Hook 数或实时占用。`RuntimeServices` 从同一 plan 创建独占目标、句柄、缓存、租约和观察预算，任务仍为原两个共享工作线程及 142 个声明槽。红包专用 `PaymentResources` / `PaymentMainQueue`、插件专用 owner/Broker 和消息 UI 清理账本的生命周期与容量均未放宽。

- 插件管理只改变同一功能的存储根，目录隔离不依赖红包/收款或其他功能开关；关闭、分享、Broker 与 isolated 生命周期沿旧所有权处理。
- 消息清理仍只删除自身标签、恢复自身包装，消息绑定共享适配器不改。关联详情/艾特/防撤回/快捷引用/文本颜色/系统时间样式的实际管理器与已安装业务回归保留两种启停顺序、安装失败及清理重试。
- 红包只改变错误对象传递，不改变正常宿主调用、返回/异常和共享订阅。转账/防撤回/艾特安装共存及失败回滚通过。旧测试把五个事务目标错误重复计入 legacy payment ledger，本轮修正为精确共享事务 5 + legacy 23，总物理红包仍 28、相关组合仍 32；未修改生产账本或管理器。
- 页面继续复用原配置通知，不增加后台工作。没有新增高频 Hook、主线程 I/O、图片缓存、轮询、延时重刷或常驻采集。原存储操作仍在安装/管理工作线程；日志失败分配仅限原错误路径。这是源码开销审查，不是同条件性能实测。

## 本地验证与证据

14 组主要检查、额外同页源码守卫及预算核算均返回 **0**。完整命令、退出码和关键输出见 [validation.json](validation.json)；原日志/回执归档于固定备份目录 `validation-logs/`。工具环境为 ARM64 Ubuntu/JDK17，可先设置 `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH`。仅运行编译器与脚本，没有运行 Gradle 或构建 APK。

- 最新消息套件：`message-delivery-current`，含最新 keep-label 回归和真实 KXML 62 断言；完整安装器、绑定与 ephemeral bridge 套件执行。
- 插件：`plugin-final`，生产目录/管理、真实解释器、Broker/isolated 服务和资源清理；Android Binder/UID/SELinux/进程退出为明确替身。
- 支付六组：database、detection、reply、root、silent（必须传 `--kotlin-libs /tmp/pl-kotlin-libs`）、UI。
- 支付安装：`payment-installation`，28 目标/39 订阅、32/48 原限额、28 处失败回滚、20 轮重开、诊断对象身份和转账共存。
- 聊天工具：`chat-final`；项目总检查：`project-final`，含新增同页守卫。
- SDK/API102/Compose：`sdk-final-delivery`，955 项输入，`changed_inputs=[]`；当前输入均存在且无晚于编译清单的改动。定向编译不替代 Android/R8。
- UI helper：进退群 49 项 `group-leave-final`、改名 51 项 `group-rename-delivery`；保留旧 `PaymentChoiceRow` 守卫，新增单色色盘及原手动应用合同。
- 复跑预算：`javac --release 17 -d <临时目录> $(find core/src/main/java -name '*.java') docs/evidence/first-inject-ui-20261204/BudgetSnapshot.java`，随后 `java -cp <临时目录> BudgetSnapshot`。

中间失败记录继续保留，未改写为通过：早期消息测试 helper/标签/夹具问题、silent 缺参数、安装检查误删 logx 的编译失败和旧 payment ledger 断言失败。最终回执与这些历史失败分开归档；测试替身修正没有削弱生产预算。早先成功的 `message-final` 不用于代替本次最新测试结果。

## 验收边界与待办

1. **已定位并修正源码**：跨空间硬编码目录、消息清理失效索引、红包原异常丢失；**已实现**：三独立开关同页与色盘复用。
2. **未定位**：五条历史红包业务错误的唯一根因，不能标成已修好。
3. **本轮实机待用户统一验收**：私有空间首次注入/插件列表和开关、消息详情原故障路径、红包真实行为/新脱敏日志、三项开关独立保存与旧路由、色盘拖动/透明度/确定取消/手动应用及微信链接显示；窄屏/大字体亦待验收。
4. **未执行/待验收**：Android/R8、原生 ART/JNI/Binder/UID/SELinux、真实发送/支付及至少 60 分钟同条件内存/GC/线程队列/帧耗时。不存在本轮量化性能收益证明。
5. 不操作微信、不追踪/轮询 CI、不下载产物；实机由用户操作。源码交付完成后不将“4/4”解释为设备问题全部闭环。
