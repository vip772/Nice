> **整合前本地交付历史快照**：以下基准、预算和不提交推送状态记录前一阶段，最新授权现已改为远端整合后全部提交推送。当前六组验证、528 MiB + 64 KiB 上限和 Git 交付条件见[远端整合审查](remote-integration-20261201/REVIEW.md)。

# 历史发言记录：审查与本地交付

## 1. 任务现场与完成范围

- 目标：将 pl/dev「历史发言记录」移植到 Nice「功能 → 群聊功能」，保留来源业务，适配 Nice 主题、配置、生命周期及资源归属。
- 固定清单：①来源／宿主合同、②移植、③当前源码本地验证、④文档／最终工作区核查。本地交付完成 **4/4**，最终核查结果见 [final-review.log](final-review.log)。这是源码与允许的本地验证清单，不是实机验收完成数。
- Nice：`/root/Nice`，分支 `dev`，基准及交付 HEAD 均为 `47136b49ca267d47e65fca206115dd1c06b3011c`。版本保持 **1.0.135（144）**。
- 只读来源：`/root/pl`，`dev@678d1bf887926c077eceacdd17f0989f3bd402dc`。未改动来源仓库。
- 最新授权：完成后仅保留本地工作树，**不暂存、不提交、不推送**；本轮未拉取远端、未运行 Gradle、未构建 APK、未操作微信、未跟踪 CI。`origin/dev` 仅为本地已存远端引用，不声称本轮重新联网核验。
- 原有未提交的生产代码、专项测试和失败／成功证据全部保留；本次收尾仅增加文档及核查记录。

## 2. 来源行为与完整生效链

来源为 `app/src/main/java/t/mma/hooks/items/hchatextra/HchatExtraFeature.kt` 中的 `installGroupMemberHistoryFromList`、`injectGroupMemberHistoryPreference`、`isGroupMemberProfile`、`currentWxId`、`openGroupMemberHistory`，以及 `WeChatChatPageApi.java` 的聊天身份维护。

当前群聊须以 `@chatroom` 或 `@im.chatroom` 结尾。按来源顺序核对 `Contact_ChatRoomId`、`Chat_User`、`Contact_User` 和群资料备用条件；成员标识按 `Contact_User` → `RoomInfo_Id` → `room_name` → `Contact_ChatRoomId` → `Chat_User` 取第一个非空值，再排除来源规定的无效身份。保留资料页 ID／业务条目锚点和原生跳转 extras；移除 pl 专有 Preference key、配置容器及兼容 Hook 桥。

生效链为：

`GroupMemberHistoryPage / SettingsModel.update` → 统一 ConfigStore 持久化及宿主配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 的 `group_member_history` 绑定 → `GroupMemberHistoryFeature` → `GroupMemberHistoryRuntime.install` → 聊天身份成功观察 → `ContactInfoUI.initView` 成功后插入 Preference → 自有条目点击 → 微信原生 `SelectedMemberChattingRecordUI` → 本代失效及有账清理。

设置、搜索和已开启目录均来自 `FeatureDefinitions`。唯一设置项为默认 `false`、`BackupPolicy.INCLUDE` 的 `group_member_history.enabled`；旧备份缺项保持关闭，导入开启值后按同一真实安装器激活。没有名单、消息、图片附件或秘密需要另行备份。

Nice 设置页复用 Material3、`PaymentSwitchRow` 和现有间距；群聊分类为现有 `OutlinedCard`／16dp 模式，返回路由归属群聊分类。微信资料条目和历史页面使用微信原生 UI，**没有在 Nice 中实现消息查询或历史记录页面**。

## 3. 宿主目标、安装及失败合同

版本：微信 8.0.78／3180；进程：`com.tencent.mm`。使用传入宿主 Application 的 ClassLoader 解析真实目标；安装在工作线程执行，要求目标签名、实例方法属性、Activity 继承关系和 Preference 字段类型成立。不新增权限、账户查询、网络或数据库依赖；签名缺失／不符安装失败并回滚，不以页面开关开启冒充运行成功。

| 真实声明与完整签名 | 类型／阶段 | 行为及所有权 |
| --- | --- | --- |
| `com.tencent.mm.plugin.profile.ui.ContactInfoUI.initView():void` | 实例修改包装，宿主成功之后 | `FeatureContext.modify`；宿主一次，抛错时不注入；只插入本功能条目 |
| `com.tencent.mm.plugin.profile.ui.ContactInfoUI.onPreferenceTreeClick(com.tencent.mm.ui.base.preference.q, com.tencent.mm.ui.base.preference.Preference):boolean` | 实例修改包装，宿主之前 | 仅本 Activity 本代拥有的 Preference 被消费并返回 true；其他点击透传一次 |
| `com.tencent.mm.ui.chatting.ChattingUIFragment.a1():void` | 实例成功 after | 从宿主 `getStringExtra(String):String` 读取 `Chat_User` 更新本功能身份；不改宿主参数／结果 |
| `com.tencent.mm.ui.chatting.ChattingUIFragment.c1():void` | 实例成功 after | 清空本功能当前聊天身份，不改其他所有者状态 |

直接调用而非新增 Hook：`SelectedMemberChattingRecordUI` 的显式 Activity Intent；Preference 的 `J(String):void`、`S(CharSequence):void`、`P(CharSequence):void`、`Preference(Context)`；`g0.h(String):Preference`、`d(Preference,int):void`、`u(Preference):boolean`、`getCount():int`、`getItem(int):Object` 和 `notifyDataSetChanged():void`，以及宿主 `getPreferenceScreen():q`。Preference 的 `q:String`／`h:CharSequence` 仅用于已解析条目身份和锚点读取。

静态声明证据见 [host-contract.txt](host-contract.txt)。专项脚本还复用既有资料页 DEX 合同与真实 core/runtime SDK/API102 编译。这些证据不等于微信实际 ClassLoader、VAS、ART 或点击路径已实机通过。

正常先从资料页 ListView adapter 取得 `g0`，否则使用 `getPreferenceScreen`。3180 中来源的可选 layout/click-listener 接口不成立，使用经核对的原生 Preference 和 `onPreferenceTreeClick`。资料页初始化失败不注入；模块注入／跳转异常只通过现有脱敏错误接口报告，不替换宿主异常或添加聊天内容日志。

## 4. 预算与真实持有

当前数字来自本工作树的 `FeatureDefinitions`、`FeatureResourcePlan` 和成功的 [bindings-check.log](bindings-check.log)／[project-check.log](project-check.log)。申报为准入边界，不是启动分配或进程 RAM。

| 类别 | 原功能申报总额 | 本功能增量 | 新总额 | 全局上限变化 |
| --- | ---: | ---: | ---: | --- |
| 功能数 | 43 | 1 | 44 | 256，不变 |
| 独占修改目标 | 438 | 2 | 440 | 4096，不变 |
| 通用句柄 | 1146 | 5 | 1151 | 8192，不变 |
| 转交句柄 | 452 | 1 | 453 | 8192，不变 |
| observe 订阅 | 32 | 0 | 32 | 4096，不变 |
| after 订阅 | 233 | 2 | 235 | 1024，不变 |
| scoped 订阅 | 4 | 0 | 4 | 1024，不变 |
| 任务槽 | 75 | 0 | 75 | 2048，不变 |
| 缓存条数 | 21866 | 1 | 21867 | 65536，不变 |
| 缓存权重 B | 553353216 | 65536 | 553418752 | 553648128（528 MiB），不变 |
| 能力租约 | 53 | 0 | 53 | 1024，不变 |

- 5 个通用句柄由 2 个修改、2 个 after 订阅和 1 个转交的 `DeferredCleanup` owner 构成；缓存包装独立占用一个会话资源槽，`resourceLimit=6`，不是又一个通用句柄。
- 共享管理器按物理目标另行登记两个聊天观察 Hook，通用物理分区随原声明合计生成；多个功能订阅相同目标不会重复安装物理 Hook。没有修改公共共享规则、冲突白名单或既有消费者预算。
- 单一状态缓存按 64 KiB 计费，实际持有包括解析元数据、主线程清理回调、当前聊天字符串和最多 32 组弱 Activity／screen／Preference 记录。64 KiB 是对有界状态的保守工程权重，不是精确堆大小测量或宿主 Activity 的 RAM 限额。
- UI 发现最多 2048 个节点；Preference 列表最多 256 项；资料条目最多 32 个。拒绝第 33 个不会驱逐已接受条目。只在资料页初始化执行有界发现，无滚动／绘制 Hook、轮询、私有线程池或每消息任务。
- 一个 main Handler 清理 runnable 合并重复入队；不占新增后台任务槽。关闭先置旧代无效，逐项移除自己的条目。队列拒绝、原生移除失败或尚未到主线程时保留 owner／缓存计费，已有恢复控制信号负责后续重试，不以派发成功虚报释放。
- 反射成员在工作线程一次解析，高频聊天成功回调不做反射查找、I/O、全量配置复制或逐条日志。反射调用和 UI 扫描的真实耗时未实测。
- 不需要放大总上限或缩减原功能能力；新增后缓存声明余额为 229376 B（224 KiB）。这个余额不是可用系统内存；后续功能必须重新审查。

## 5. 独立性、共享及间接影响

- 资料页扩展的群资料 `ProfileIdRows` 修改 `ChatroomInfoUI.initView/onPreferenceTreeClick`，新功能修改 `ContactInfoUI`；资料页头部及微信 ID 的生产安装器仍保持原有所有权。专项使用真实 `ProfileExtensionFeature` 与新安装器两种开启顺序、分别关闭及 40 次关闭重开，验证双方条目／Hook 保留。
- 聊天 `a1/c1` 已有自定义通知、侧屏、沉浸、悬浮群聊统计等成功订阅。新功能直接使用现有 after 管理器，不修改共享适配器；宿主一次执行、原异常透传、只在成功后通知，关闭一方仅删除自己的订阅。
- 同目标组合专项使用真实 `FeatureRegistry`／`RuntimeServices`，以两个窄 peer after 回调验证共用物理 Hook、两种启停顺序及旧代回调隔离。**peer 不是完整自定义通知安装器**，不能将结果写成所有相关功能真实业务已集成通过。
- Monet 对资料页窗口／背景的观察不是这两个 `ContactInfoUI` 修改方法；本功能不改 Window、背景色、消息数据或其他功能配置。现有资料页 UI 和聊天生命周期是关联范围，实际着色／沉浸／VAS 页面交互仍待设备验收。
- 共享资源仅为既有 Hook 管理、配置控制及主线程清理机制；聊天身份、条目 key 和弱恢复清单由本代私有持有。不消费数据库事务、不清除其他功能的页面状态，不依赖任何其他业务开关。
- 没有公共适配器或全局上限变更，未扩展成无依据的全功能排列组合。上述关联扫描与本地夹具不证明全项目实机互不影响。

## 6. 当前工作树验证与历史失败

| 命令／检查 | 退出码 | 证据与实际范围 |
| --- | ---: | --- |
| `python3 scripts/check_group_member_history.py` | 0 | [runtime-check.log](runtime-check.log)、[runtime-check.exit](runtime-check.exit)：当前 core/runtime SDK/API102 编译，配置／身份和真实安装器回归 |
| `python3 scripts/check_payment_page_sdk.py` | 0 | [ui-sdk-check.log](ui-sdk-check.log)、[ui-sdk-check.exit](ui-sdk-check.exit)：按依赖顺序编译真实 core/runtime、app 设置 UI／路由和 Java 源码，UI 阶段使用 Compose 编译器 |
| `python3 scripts/check_feature_bindings.py` | 0 | [bindings-check.log](bindings-check.log)、[bindings-check.exit](bindings-check.exit)：真实定义／安装器集合、默认关闭和缺项／多项拒绝 |
| `JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64 PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py` | 0 | [project-check.log](project-check.log)、[project-check.exit](project-check.exit)：仓库 CI 要求的 JDK17 项目检查，含新增 core 专项、功能目录及既有守卫 |
| 最终文档路径、证据和 Git 状态核查 | 0 | [final-review.log](final-review.log)：本地 HEAD、暂存为空、改动保留、相对引用及差异格式 |

专项真实执行生产安装器、注册器、所有权预算及 Hook 管理器，覆盖默认关闭、两种 Preference 路径、重复初始化／重建、准确 Intent extras、其他点击透传、宿主初始化异常、4 处安装失败回滚、原生插入后抛错、清理队列拒绝、失败债务计费与重试、旧代未清时重开拒绝、32／33 条目容量、缓存容量拒绝、两种共享启停顺序、无关配置不重装、当前聊天更新、不支持版本及恢复配置后的真实安装。配置测试含本地／备份往返、旧配置缺项以及损坏、超限和错误类型拒绝。

Android Looper／Handler、Activity、Preference、微信方法体和 native Hook entry 使用显式 JVM fixture。它们验证控制与所有权逻辑，不证明真实 Android 主线程、ART、微信原生 Intent 消费、VAS、窗口或视觉布局。项目检查也不是全功能实机回归。

保留的失败记录及处理：

- [ui-sdk-initial-dependency-failure.txt](ui-sdk-initial-dependency-failure.txt)：本机 UI 检查 classpath 缺少 Compose 依赖，补齐后继续。
- [ui-sdk-interrupted.log](ui-sdk-interrupted.log)、[ui-sdk-heap-failure.txt](ui-sdk-heap-failure.txt)：单体编译中断／堆不足，改为按真实模块依赖顺序分段编译，未删生产输入，最终 UI 检查退出 0。
- [project-initial-catalog-failure.log](project-initial-catalog-failure.log)：旧目录断言仍固定 43，增加真实功能后更新到 44 并增加历史发言搜索断言。
- [project-jdk21-fixture-warning.log](project-jdk21-fixture-warning.log)：既有 Handler fixture 在 JDK21 的 `this-escape` 警告触发 `-Werror`；未放宽断言或 Werror，按仓库 CI 的 JDK17 重跑成功。

收尾前已经逐项阅读生产新增文件、已跟踪差异、专项测试及成功退出码；校验输入修改时间早于最终日志，收尾期间未改生产代码、测试或检查脚本。不将时间核对写成全输入历史哈希证明；没有为文档收尾重复运行耗时编译。

## 7. 修改文件与交付边界

生产变更：

- `core/.../feature/GroupMemberHistorySettings.java`、`FeatureDefinitions.java`：唯一配置／目录／资源申报。
- `core/.../grouphistory/GroupMemberHistoryTarget.java`：来源身份顺序及条目锚点规则。
- `runtime/.../RuntimeFeatures.java`、`features/grouphistory/GroupMemberHistoryFeature.java`、`host/grouphistory/GroupMemberHistoryTargets.java`、`GroupMemberHistoryRuntime.java`：真实安装器、版本合同、共享观察、原生资料条目、跳转和有账清理。
- `app/.../ui/GroupMemberHistoryPage.kt`、`FeatureScreens.kt`、`NiceApp.kt`：Nice 设置、群聊入口与导航。

验证变更：`GroupMemberHistoryChecks.java`、`UiFoundationChecks.java`、`scripts/check_group_member_history.py`、`scripts/fixtures/group-history/GroupMemberHistoryRuntimeChecks.java`、`scripts/check_project.py` 和 `scripts/check_payment_page_sdk.py`。后者仅调整本地编译依赖与分阶段处理，不是 Gradle 构建配置变更。功能说明见 [GROUP_MEMBER_HISTORY.md](../../GROUP_MEMBER_HISTORY.md)，README 与 AGENTS 增加当前本地交付链接。

**源码、本地检查及文档交付完成；实机验收未进行。** Android/R8、真实 3180 Hook／ART、原生历史 Activity 与 Intent、首次／重复进入资料页、Nice 主题和原生条目尺寸、相关功能同开及独立关闭，以及至少 60 分钟同条件内存／GC／CPU／帧耗时均待验收。没有量化性能或内存收益结论，也不宣称全项目兼容或零掉帧。

Git 交付状态以 [final-review.log](final-review.log) 为准：HEAD 保持上述基准，暂存区为空，所有修改保留在本地工作树；**本轮未创建提交、未推送**。这符合用户最新指令，不是尚欠一次提交。