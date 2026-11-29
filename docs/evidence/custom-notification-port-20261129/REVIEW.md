# 自定义通知移植审查

> 提交阶段补记：用户在本地交付后已明确授权统一中文提交并推送 `dev`，详见[提交阶段交付](PUSH_DELIVERY.md)。下方“不提交／不推送”、旧 HEAD、空暂存区及结果 JSON 均保留为授权前的历史时点；本轮 Git 状态以实际提交与远端核验为准。

## 现场与范围

- 基准：`/root/Nice`，`dev@daac72c08f9fda7763d68054fded3ca9cbebe1ae`。本轮接续保留全部既有未提交修改；暂存区为空。
- 来源：只读 `/root/pl`，`dev@678d1bf887926c077eceacdd17f0989f3bd402dc`；本轮核实来源工作区干净。首次会话已核对并同步远端，本轮工作区有修改，不再拉取或隐式暂存。
- 用户授权：在「功能 → 聊天功能」移植自定义通知，保留来源业务和触发，仅做 Nice 生命周期、资源管理、配置及主题适配；**不暂存、不提交、不推送**。
- 源码版本：`1.0.135（144）`。版本号不是已构建或已发布的证明。
- 当前清单：①现场核实、②四路复核与修正、③最终冻结本地检查、④证据与本地交付均完成，**4/4**。最终汇总见 [results.json](results.json)；源码与本地验证已闭环，Android/R8、ART、真实界面/通知和长期性能仍待验收。

## 生效链与运行条件

统一 `FeatureDefinitions` / `CustomNotificationSettings` → `SettingsModel` / `ConfigStore` → 宿主配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → `CustomNotificationFeature` → `CustomNotificationRuntime` → 原生通知 / AddMsg 成功结果 → 有界后台处理 / 系统通知 → 动作回执与退出清理。

支持登记为微信 **8.0.78，versionCode 3180，主进程 `com.tencent.mm`**。反射目标使用实际宿主 ClassLoader，平台通知方法使用平台声明；安装前核验返回值、参数、静态性及可调用性。DEX 备用仅在工作线程使用受管理租约，重新校验签名；共享 builder 备用仍必须是已审查声明，不能用任意同形方法绕过独占。缺失或歧义时明确失败并回滚，不按版本 3200 或其他版本猜测。

账户、数据库、宿主通知设置和 Android 通知权限均是实际运行前提。配置开启数量不等于 Hook 安装成功，也不等于系统已展示通知。

## 业务、页面与配置

- 独立 ID `custom_notification`，默认关闭；分类、搜索、已开启目录与路由统一。
- 保留具体会话及私聊 / 群聊 / 公众号默认规则、免打扰、声音与振动、已读、快捷回复 / 引用回复、同会话合并、详情、跨午夜静默及群成员 / @ 过滤。
- 二三级页面采用 Nice Compose / Material3、共享下拉和头像；列表与选择器使用自己的全高滚动容器。
- 联系人目录按通知用途独立 scope / 缓存 / 版本，保留原支付联系人目录协议；群成员查询不依赖置顶分组。名单模式有账户 / 数据库 / 成员表身份和关闭校验；手动输入只修改本地草稿，不宣称已经宿主验证。
- 五项配置全部 INCLUDE。JSON、字段、规则数及名单均有原子容量拒绝；旧兼容全局忽略免打扰值只供显式迁移重载，生产入口不读取 PL 偏好文件。
- 铃声导入单附件上限 5 MiB，使用 Nice 内容寻址附件和统一备份 / 恢复；损坏、超限、附件失败与 CAS 冲突保留原配置。
- 普通及铃声保存走 `ConfigStore` 媒体锁 → 配置锁内的 compare-and-write。接续复核发现旧编辑回调可能在重组前读取新 expected、却使用旧 source；本轮修正点击时单一快照，并补保存 / 删除 / 默认规则 / 铃声的定向回归，216 条断言通过，见[最终编辑页日志](final/editor/logs/2-save-paths.log)。

## 目标与共享语义

以下签名按[目标定位器](../../../runtime/src/main/java/com/nice/mm/runtime/host/customnotification/CustomNotificationTargets.java)、[消息观察器](../../../runtime/src/main/java/com/nice/mm/runtime/host/customnotification/CustomNotificationMessageObserver.java)及[前台状态接入](../../../runtime/src/main/java/com/nice/mm/runtime/host/customnotification/CustomNotificationRuntime.java#L393)核对；`String`、`Context`、`Intent`、`Notification`分别为 Java/Android 平台对应类型。

| 目标 / 阶段 | 用途与协作 |
| --- | --- |
| `com.tencent.mm.booter.notification.m0.a(com.tencent.mm.storage.e9,long,boolean,boolean,String,int,String,String,Intent,boolean):void` 实例包装 | 复制本条消息标量，建立清理作用域；原生至多一次，异常透传 |
| `com.tencent.mm.booter.notification.i0.b():void` 实例包装 | 仅当前已确认接管作用域保护清理 |
| `com.tencent.mm.booter.notification.x.d(com.tencent.mm.booter.notification.x,String,String,int,int,boolean):void` 静态包装 | 前台声音 / 静默规则的同步作用域 |
| `vm.o.a(String,boolean,boolean):void`、`vm.x.a(String,boolean,boolean):void` 实例包装 | 只在所属前台声音作用域内抑制 |
| `com.tencent.mm.booter.notification.NotificationItem.a(Context):void`、`com.tencent.mm.booter.notification.e0.b(tm.a):Notification` 实例包装 | 与自定义头像共享精确原生 item / builder；仅附加元数据 |
| `android.app.NotificationManager.notify(int,Notification):void`、`notify(String,int,Notification):void` 实例包装 | 通知接管外层 → 自定义头像 → 最终圆角形状；原生被消费时不再调用头像原生分支，模块发布仍经过两头像 |
| `com.tencent.mm.plugin.messenger.foundation.a2.b(com.tencent.mm.modelbase.p0,pc5.p35,tn3.e5):com.tencent.mm.modelbase.q0` 静态成功结果 | 与红包、收款、脚本及自动缓存共享；本功能仅允许 b，复制 q0.a 标量，不能取得 c 入口资格 |
| `com.tencent.mm.ui.chatting.ChattingUIFragment.a1():void`、`c1():void` 实例成功观察；`android.app.Application.ActivityLifecycleCallbacks` 受管理注册 | 维护本代前台会话状态及弱 Activity 归属，关闭独立注销与清理 |

`SharedAvatarTargets` 从五个精确目标扩展至七个，只增加通知 item / builder；`SharedPaymentMessages` 只为通知开放已审查 b 的成功结果路径，不扩大任意目标或通用白名单。头像、形状、通知及消息消费者各自拥有配置、状态、任务、订阅和关闭资源；不同入口的同目标冲突仍由真实管理器拒绝。

原生合同证据来自本地提供的 3180 APK 二进制 Manifest、三份精确 SHA256 DEX、DexSQL 声明 / 调用与方法体静态核对。它不证明 ART 实际 Hook、系统通知投递或未核实版本的兼容。

## 预算与真实持有

以下为资源准入声明，**不是进程 RAM 实测**。原有相关功能额度不削减。

| 类别 | 原申报 / 上限 | 本功能 / 适配变化 | 新申报 / 上限 |
| --- | ---: | ---: | ---: |
| 缓存权重 | 501,841,920 B / 479 MiB | +32 MiB | 535,396,352 B / 511 MiB |
| 缓存条数 | 按统一定义求和 | +65：状态 1、图片债务 64 | 按定义分区，上限 65,536 |
| 直接独占修改 | 按统一定义求和 | 5 | 上限 4,096 不变 |
| 共享修改订阅 | 原精确头像 / 消息适配器 | 通知 5 订阅：头像链 4、消息 1 | 头像物理分区 5→7；消息物理分区仍 2 |
| 通用 / 转交句柄 | 按统一定义求和 | 21 / 9 | 各全局上限 8,192 不变 |
| 后置观察 / 能力租约 | 按统一定义求和 | 2 / 2 | 各全局上限 1,024 不变 |
| 任务 | 共享工作线程 2 | 8 槽，含工作退出尾部及在途清理 | 声明任务总上限 2,048 不变，无新增线程池 |

总缓存余量仍为 **425,984 B = 416 KiB**。原有总量几乎满额，不能在不减少既有能力的情况下容纳完整通知状态和已发布图片持有，因此按实际持有增加 32 MiB；没有通过虚减原功能申报或放开冲突来通过检查。

16 MiB 状态 / 临时权重模型：规则与解析 6 MiB、pending 字符 0.5 MiB、work 字符 0.5 MiB、投递历史 2 MiB、回复与引用临时 3 MiB、图片编码 / 解码临时 1.25 MiB、元数据与有界对象 2 MiB，共 15.25 MiB，预留 0.75 MiB。另最多 64×256 KiB = 16 MiB 图片债务单独计费。峰值模型与并发适用范围以资源专项复核和最终证据为准；JVM 限堆不是 ART 对象布局或系统图像分配测量。

发布后的 Bitmap 不能被普通淘汰或关闭强制回收；弱引用债务仍计费，只有可见别名退出后才归还。任务取消也不等于退出：旧代未完成和清理失败均保留额度，阻止越过旧代重新安装；拒绝的新资源单独回收。队列、动作、计时器、历史和诊断均有容量。

## 验证、失败与边界

最终已运行命令、退出码、输入 SHA256、证据文件大小及日志索引见 [results.json](results.json)。本次接续核对归档证据与当前工作树，补齐下表和最终交付状态；未重复编译、运行行为回归或进行实机操作。

历史证据保持原样：

- validation-01 类型编译返回 0，但群成员源码当时漂移，包装结果为 FAIL；不算最终通过。
- final-02 及原 contacts-final-main 未取得完整退出记录，不能从进程消失推定成功或唯一原因。
- final-03 在本轮发现编辑回调快照缺口后主动取消，SDK / 联系人均不计通过；取消记录另存最终汇总。
- 旧 save-paths 首次因夹具编译 classpath 缺协程失败；修正后的通过不能删除旧失败。

已知运行适配边界：主线程原生通知不读库、不等待后台、不保存 / 重放宿主 Notification。若本条免打扰 / @ 判断尚未完成，以“未知”透传原生并阻止同条备用补发，因此首条可能保持微信原生样式。不能称首条总是应用自定义样式，也不能宣称所有群过滤在冷主线程路径上必定生效。非主线程且已匹配的通知仅在单并发门禁内准备本次判断。

动作验证 token、账户、功能代际以及实际原生发送 / 已读前门禁；已经进入宿主调用的操作无法靠取消倒退。实际消息送达、真实账户数据库和系统投递仍待实机。

未运行 Gradle / 本地 APK、不操作手机或微信、不追踪 CI。Android Manifest 合并完整构建 / Lint / R8、ART、真实通知合并 / 声音 / 振动 / 权限 / 按钮与回复已读、深浅色 / 大字体 / 横屏显示，以及至少 60 分钟同条件帧耗时、CPU、GC、内存趋势，全部明确待验收。

## 最终补记

接续收尾已完成，原移植清单 **4/4**、本次交付核对清单 **3/3**。本地代码与已运行结果可追溯，平台和实机项目继续保持待验收。当前有效状态见[接续状态](CURRENT_VERIFICATION.json)；原始检查和失败记录保持原样。

独立[证据审计](final/delivery-audit.json)于 2026-11-29 12:48（Asia/Shanghai）完成，状态为 `PASS_RECORDED_EVIDENCE_WITH_EXPLICIT_LIMITATIONS`，错误和缺失均为 0：

- [原验证汇总](results.json)中 69/69 份归档的字节数与 SHA256 均一致，12 组检查的回执、命令及日志可追溯。
- 项目 1506 项前后清单一致且当前哈希全匹配；SDK 843 项源码匹配；80 个编译产物及一项 BOM 的 81 条依赖锁记录均匹配。专项和保留输入共进行 25499 次哈希比较，两处历史脚本快照差异单列说明。
- 新增 90 份原始文本副本，保存在[补充归档](final/supplement/20261129T124343+0800-85daf309/)，包括 19 份 3180 原生静态输出、专项前后输入清单和必要 runner/AST/来源集合；每项 original→archive、字节数及 SHA256 均在审计内登记。原二进制、类和生成源码仍在原路径，没有复制 APK、jar、class 或用户数据；临时二进制丢失后需要重建验证环境。
- 新增[只读复核脚本](final/supplement/20261129T124343+0800-85daf309/verify_delivery_audit.py)，保留其初次 JSON 指针错误及修正记录；最终退出 0。该脚本只检查记录、归档及输入身份，不执行项目编译或回归。最终父级复核和文档/状态一致性结果见[交付检查](final/handoff-check.json)。

从仓库根目录执行的精确只读复核命令为：

```sh
python3 -B \
  docs/evidence/custom-notification-port-20261129/final/supplement/20261129T124343+0800-85daf309/verify_delivery_audit.py \
  --repo /root/Nice \
  --audit /root/Nice/docs/evidence/custom-notification-port-20261129/final/delivery-audit.json
```

最终 `HEAD` 保持 `dev@daac72c08f9fda7763d68054fded3ca9cbebe1ae`，源码版本仍为 `1.0.135（144）`；工作区保留全部修改，暂存区为空，**未提交、未推送**。本次接续只更新功能/审查/状态文档并补存文本证据，未重跑 SDK 编译或行为回归。已有生产/测试/检查脚本输入未变，预算仍为新增 32 MiB、总上限 511 MiB、余量 416 KiB，非 RAM 实测。没有执行 Gradle/APK、手机/微信操作或 CI 追踪。

已运行检查明细如下。

下表是已完成批次的原始记录，命令中的 SDK、类目录和工作目录参数以对应回执的 `command` 数组为准。本次接续不重跑这些检查，也不将不同专项的断言数相加当作独立场景数。

| 检查与已运行入口 | 退出码与证据 | 已覆盖范围 |
| --- | --- | --- |
| SDK/API102/Compose：`python3 scripts/check_home_bar_ui.py --report-dir … --classes-dir …` | 包装及 Kotlin/Java 均 0；[命令回执](final/sdk/verification-sdk.json)、[编译结果](final/sdk/result.json)、[日志](final/sdk/compiler.log) | 843 项生产源码输入，80 个编译依赖产物，类型编译无漂移；包装冻结 864 项输入 |
| 项目完整入口：`python3 -B -u scripts/check_project.py` | 0；[回执](final/project/result.json)、[日志](final/project/logs/0-project.log) | 项目守卫、框架、生命周期及核心 JVM 检查；1506 项前后输入一致 |
| 通知行为：`python3 scripts/check_custom_notification.py --sdk … --sdk-inputs … --work …` | 入口及两条子命令均 0；[命令回执](final/notification/verification-behavior-restore.json)、[专项回执](final/notification/result.json)、[行为日志](final/notification/logs/1-behavior.log) | 17 组套件、3111 条断言；原生优先、免打扰三态、动作、账户、冷门禁、80 次启停、通知/头像/形状共存、12 处安装失败、64/65 边界 |
| 配置/附件恢复及恢复后真实安装器：`python3 scripts/check_custom_notification_restore.py --sdk … --sdk-inputs … --runtime-classes … --work …` | 入口及 11 条子命令均 0；[专项回执](final/restoration/result.json)、[配置日志](final/restoration/logs/3-restore.log)、[附件日志](final/restoration/logs/4-attachment-boundaries.log)、[安装器日志](final/restoration/logs/10-restored-installer.log) | 并发 CAS、损坏/超限/5 MiB 边界、旧配置、ZIP/非 ZIP 回滚、失败保留；恢复公共快照驱动真实安装器 |
| 五个真实消息消费者：`python3 scripts/check_custom_notification_consumers.py --sdk … --sdk-inputs … --work …` | 两条子命令均 0；[回执](final/consumers/result.json)、[日志](final/consumers/logs/1-behavior.log) | 通知、红包、收款、脚本和自动缓存，24 个派发场景、两种启闭顺序、独立关闭、宿主至多一次及原异常保持；普通文本场景，无外部脚本 |
| 编辑页保存：`python3 scripts/check_custom_notification_restore.py --save-classes … --work …` | 三条子命令均 0；[最终回执](final/editor/result.json)、[日志](final/editor/logs/2-save-paths.log) | 216 条断言，四个字符串配置键、并发实例、旧回调、普通/铃声保存、删除、路由关闭/重入及成功后完成回调 |
| 联系人完整入口：`python3 scripts/check_custom_notification_contacts.py --output …` | 入口及内层入口均 0；[外层回执](final/contacts/result.json)、[内层回执](final/contacts/entry-receipt.json)、[日志](final/contacts/contacts.log) | 真实目录/协议/缓存/筛选与 SQLite 合成数据、千人群完整分页、账户/数据库变更、关闭后迟到回调、既有支付目录 |
| 资源/共享/清理：`python3 scripts/check_custom_notification_resources.py --work …` | 四条子命令均 0；[回执](final/resources/result.json)、[资源复核](final/resource-review.json) | 720 轮/11275 项共享检查、236 项所有者检查、160/161 队列及 4/5 声音、失败清理保留计费、预算精确求和；112 项输入复用核对 |
| 图片所有权：`python3 scripts/check_custom_notification_images.py --work …` | 两条子命令均 0；[回执](final/images/result.json)、[日志](final/images/logs/1-behavior.log) | 179 项检查，64/65 图片、别名债务、拒绝归还、加载中关闭/重开与 20 代；105 项输入复用核对，别名退出为明确模型 |
| 快捷已读及聊天记录：原 focused runner 的 JVM 夹具编译和两组完整 suite | 三条子命令均 0；[回执](final/quickread/result.json)、[运行说明](final/quickread/delivery.json)、[快捷已读日志](final/quickread/logs/1-ChatUtilityRuntimeChecks.log)、[聊天记录日志](final/quickread/logs/2-ChatLogRepairChecks.log) | 复用已验证生产 SDK 类，执行原 ChatUtilityRuntimeChecks/ChatLogRepairChecks；未重新编译生产源码 |
| 支付网络/群名：`python3 -B -u scripts/check_payment_network_runtime.py`、`python3 -B -u scripts/check_payment_room_names.py` | 两条命令均 0；[回执](final/network-room-names/result.json)、[网络日志](final/network-room-names/logs/0-network.log)、[群名日志](final/network-room-names/logs/1-room-names.log) | 受影响发送准备、原生队列及群成员名称边界；1506 项冻结输入无漂移 |
| 3180 原生静态合同：`python3 scripts/inspect_custom_notification_host.py --output …` | 19 条命令均 0；[回执](final/native3180/result.json)、[复核](final/host3180-audit.json) | 二进制 Manifest、三份精确 DEX、八项合同和声音调用者；并非所有反射辅助方法的穷举，也不是 ART 运行验证 |

资源及图片检查根据当前源码、冻结脚本、生成源和完整新目录编译记录复用；未记录过的历史中间 `.class` 哈希不补造。相关依据见[逐输入复核](final/resource-input-audit.json)。

SDK 依赖锁保留 80 个编译产物及一项 BOM，后者不计入编译 classpath 产物数。这份锁不覆盖脚本追加的 Android 平台包和全部工具链输入；缺少编译当时哈希基线的文件只报告本次值，不能倒推历史身份。编译退出 0、源码匹配与完整工具链冻结是不同证据范围。

[编辑页中间交付记录](final/editor/delivery.json)及其复用的旧 storage 回执包含早于当前版本的恢复检查脚本哈希，保留为历史阶段。当前编辑页以[最终编辑回执](final/editor/result.json)为准，当前完整恢复与安装器以[最终恢复回执](final/restoration/result.json)为准；不把旧脚本差异算作当前测试漂移，也不将旧记录改写为与当前脚本一致。

本轮移植阶段修正并由最终批次覆盖：

- 编辑页的保存/删除/铃声回调在点击时捕获同一个配置快照，拒绝同目标过期草稿并保留无关规则；[快照修正记录](final/editor/delivery.json)是中间时点，最终结果以上表回执为准。
- 两处免打扰可空 `Boolean` 条件式改用 `Boolean.FALSE`，避免未知状态拆箱异常，三态判别保持。
- 直聊暂停后恢复普通页面不带回旧会话；已开始原生已读后，回执再次检查动作是否仍属当前通知，迟到完成不能触碰新通知。源码冻结说明见[运行时修正](final/runtime/source-freeze.json)，其中“待父批次”是历史时点，已由最终 SDK/行为/恢复结果闭环。
- PendingIntent 夹具改为真实 Android 标志常量；头像共存断言补齐现有冷回退后下一条真实消息的严格别名检查；账户失效断言验证旧代退出而无新回执。未删除原断言或改变生产头像算法，诊断见[夹具说明](final/fixture-diagnosis.json)。

新增最终批次历史记录均保留，不能计作通过：[SDK 中断](final/history/sdk-interrupted.json)、[免打扰拆箱前](final/history/pre-boxing-notification.log)、[生命周期修正前](final/history/pre-lifecycle-notification.log)、[账户预期校准前](final/history/pre-account-expectation-notification.log)、[异步账户清理校准前](final/history/pre-async-account-cleanup-notification.log)、[消费者关闭首次失败](final/history/consumer-close-failure.log)、[恢复缺 API102 依赖](final/history/restore-missing-api-dependency.log)。
