# 公共宿主基础建设（1.0.9 / 18）

> 历史验收更新（2026-11-11记录）：用户已明确确认第4、5项实机通过，历史五项清单5/5，见[历史验收确认](HISTORICAL_ACCEPTANCE.md)。本文3/5及相关待验收描述保留为当次交付或独立专项的证据边界，不代表历史五项的当前完成数；本次未回填逐项测试、量化性能或Android/R8结果。

Nice 起点 `57419d11793111b81cd5ea530a9f5f1066591d9c`；PL 只读参考 `678d1bf887926c077eceacdd17f0989f3bd402dc`。本轮为公共基础第一批，不代表 PL 全部底层接口已经迁入。原五项实机验收仍 3/5。

## 本批固定清单与状态

1. 运行时身份：已实现包、进程、版本、更新时间、实际 Application ClassLoader、base/split 路径与文件元数据快照。最多32个来源。身份及缓存随运行时/服务关闭释放，不写磁盘，不复用跨进程缓存。
2. 公共反射：已实现 FeatureContext 代际持有、Class 身份缓存键、继承查找、异常原样解包；艾特与防撤回已实际复用。每缓存最多64条，沿用全局8MiB/单功能1MiB权重预算；权重是保守记账，不是 ART 堆精确测量。
3. 公共能力：已实现32域/128租约上限、类型键、按需创建、共享引用计数、最后使用者关闭、失败域隔离、安装中关闭回收；租约经 FeatureContext.own 接入全局512/单功能32句柄和会话预算。工厂/销毁在注册器锁外，STARTING/CLOSING立即拒绝，不等待安装完成。
4. DEX 定位：已实现真实 DexKit 2.0.1后端、工作线程限制、已验证快速路径、参数/返回/修饰符/所属类复核、唯一候选、描述符缓存、失败缓存。最多128查询、每查询8个锚点、每来源16候选、每描述符4096字符；进程内同时最多一个原生桥、原生查询线程1，bridge与Data不向业务暴露。
5. 首个公共业务域：已实现只读账号、联系人显示名、群成员；艾特功能实际消费。仅支持3180主进程，不缓存数据库/游标/账号；绑定参数查询，SQL截断后超限拒绝（账号512字符、名称4096、成员256Ki字符），游标在作用域内关闭。检测账号变化清空现有群成员缓存。
6. 事件与回归：已实现无历史/无队列的同步事件通道、最多256订阅、异常隔离、关闭释放及 FeatureContext代际接入；完成本地检查与证据归档。

本批源码/本地检查完成6/6；Android/R8构建未在本地执行，实机验收0/6。不能据此宣称微信长期内存下降或全部底层完成。

## 功能接入约定

业务安装器仍仅接收 FeatureContext。公共域通过 `context.capability(HostDomains.DIRECTORY)` 获得租约，用 `lease.get()` 取服务。不要缓存或跨功能转交服务裸引用。需要新域时在runtime/host提供专用适配器和版本检查，再在 RuntimeServices 登记工厂；不可在每功能复制线程、数据库和定位实现。

DEX 使用 `HostDomains.DEX`，查询通过 `context.submit` 在工作线程执行，异步结果安装 Hook 前检查context.isActive，并使用context.modify/observe等登记。DexQuery 的id/revision及全部匹配字段构成缓存键；改查询须递增revision。固定描述符只有在调用方已验证版本时才能作为fast path传入。候选加载不初始化宿主类；返回Method仅用作生命周期内安装元数据，不得缓存宿主receiver。

服务关闭禁止新租约；已有租约等待各功能释放。单域清理异常将该域置FAILED，保留引用隔离，拒绝重开，不能假报释放或以重开增加未知资源。失败恢复需要重建宿主运行时；不自动无限重试。租约禁止在持有服务操作时被其他线程主动关闭；功能关闭后已进入的宿主调用无法撤回，操作需合作取消。

## 开销与隐私

新增基础不创建线程池、常驻扫描、定时轮询、逐消息日志、聊天数据持久缓存或网络上传。扫描复用现有FeatureContext任务池；全关时不加载DexKit native或执行DEX查询。扫描结束即close原生桥；关闭不会并发销毁正在native查询的桥，等待当前查询返回后在原工作线程释放。native调用不能保证可中断，尚无强制超时。close失败保留进程扫描门，防止继续创建桥导致增长。

首次捕获读取文件元数据及 ZIP 目录，不遍历 DEX 正文。已识别的 3220 单层 Tinker 补丁与基础 APK 分开记录。DEX 查询按补丁、原包顺序执行，核对实际声明类的加载器，跳过仅适用于原包的冷启动候选表。身份复验不重读 ZIP，不轮询。加载器改变后须重新建立身份与服务。详见[当前支持条件](HOST_COMPATIBILITY_MATRIX.md#2-档案识别范围)。

## 明确剩余范围（下一批按顺序推进）

1. 其他运行时补丁布局、split 与补丁组合、加载阶段和加载器切换通知尚未覆盖。仅按当前矩阵准入已核实的加载来源。
2. DEX批次复用桥、跨冷启动有界持久描述符缓存、native扫描耗时/峰值内存实机测量。当前查询间立即释放桥，以降低常驻内存，但多个不同查询可能重复建立索引；查询仍可能临时分配原生结果，16候选上限是结果接收门限，不是native内存硬限制。
3. 通用消息读写/解析/事件、数据库变化及账号切换信号；当前DIRECTORY仅覆盖只读三个接口，消息发送、提示仍由现有专用适配器承担。
4. 网络scene生命周期/结果去重、Activity/聊天页信号、弱UI资源、图片/媒体/CDN、SNS/支付；按PL实际调用逐域实现，不注册虚假可用键。
5. appbrand早期阶段、多进程能力、动态插件代际与媒体转换；不复制API82兼容桥或向全部进程装入主进程服务。
6. 每个域的实机行为与多功能组合、60分钟PSS/Java堆/线程/队列/帧时间测量，按 SHARED_RUNTIME_ACCEPTANCE 固定条件执行。

PL参考链路：DexKitQueryApi.kt、DexKitBridgeManager.java、DexMethodCache.kt、DexInstallScheduler.kt、WechatApiFeature.java及hooks/api分域。完整功能族差异继续以 PL_CAPABILITY_MAP 为准。本次没有更改PL。

## 验证证据

- `python3 scripts/check_project.py`：严格javac release17/Xlint/Werror、10组行为检查、资源/架构守卫。新增测试覆盖共享/最后租约、失败隔离、安装关闭竞态、DEX快速路径/缓存/容量/签名/歧义/负缓存/线程限制/扫描关闭竞态及事件容量/取消/异常隔离；FeatureContextChecks验证真实配置关闭释放公共域租约。
- `scripts/check_runtime.py`：Android36 + official API102 + DexMaker + DexKit + Kotlin定向编译和RuntimeHookChecks通过；需新增 `--dexkit-jar`、`--kotlin-jar` 参数。
- `scripts/check_logging.py --json-jar /tmp/join-json-20240303.jar`：日志开关、64条容量、清空和备份隔离通过。
- `scripts/check_apk.py`新增四ABI的libdexkit.so包装门禁，尚未对本版APK执行。DexKit AAR包含native和consumer R8规则，最终打包由云端验证。
- 文本证据见 docs/evidence/host-foundation/。遵照用户指令提交后只推送，不跟踪CI或下载APK。
