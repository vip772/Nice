# Dpi调节接入与资源审查

## 1. 现场、范围与交付状态

- 基准：`/root/Nice`，`dev@6c32a7c888d9c32f0b74af30376ac64ed7c263ca`。恢复时保留全部本轮未提交源码、测试及说明；固定目录已保存基线和最终审查前工作树。
- 目标：独立「功能 → 黑科技 → Dpi调节」，默认关闭，仅微信进程内逻辑密度；不修改系统/其他应用，不改变物理分辨率。不是从 pl 移植，也不改 pl 仓库。
- 版本：1.0.138 / versionCode 147。只支持用户指定微信 8.0.78 / versionCode 3180。
- 用户授权完成后统一中文提交推送 dev；不运行 Gradle、不构建 APK、不操作微信、不追踪 CI。Git 完成须以固定备份目录 `git-close.txt` 的实际提交、远端同 SHA 和干净工作区为凭。
- 源码、逆向、允许的本地验证及文档归档已完成；Git 交付单独闭环。Android/R8、ART、真实子进程/Binder/像素/触控、首帧以及长期性能均未验收，不能称所有页面已覆盖或全部实机通过。

## 2. 原生依据与安装条件

输入 APK：Android `/storage/emulated/0/1A-Nice修复日志/微信8078.apk`，Ubuntu `/sdcard/1A-Nice修复日志/微信8078.apk`，280614450 字节，targetSdk34/minSdk24。

按 **DexSQL → JADX → Smali** 执行：DexSQL 找实际定义和调用者；JADX 阅读密度管理、Resources 包装、小程序缓存和代理；Smali 核对关键配置/缓存/委派分支。`host-signatures.txt` 是最终 SQL 方法表；`display-processes.txt` 是 Manifest 的显示进程提取，`framework-targets.txt` 记录本机 SDK36 ResourcesImpl 签名。完整逆向日志和方法体只归档固定备份，不向仓库提交 APK、DEX 或 framework.jar。

注意：DexSQL file_id 按文件名字典序分配，file 5=classes14.dex、file 2=classes11.dex、file 14=classes7.dex，不能按 DEX 数字顺序推算。SQL 的 method_kind 非空才是定义。`le5.j.c():void` 属于诊断链，不是安装目标；le5.j 没有独立声明 getConfiguration，因此继承方法去重后只有七个 getter。

框架查证使用本机只读复制的 SDK36 framework.jar：Resources.updateConfiguration → ResourcesImpl.updateConfiguration → updateConfigurationImpl → AssetManager.setConfiguration；不是只改 Activity 字段。AOSP 下载失败得到的不完整片段不作为完整源码证据。不同 Android 版本和 ART 安装行为仍须实机验证。

### 全部 16 个目标

下表均为 FeatureContext.modify、每进程独占；类来自 Application ClassLoader 或其父加载器，框架类为 boot 声明。安装前解析所有目标并校验参数、返回类型、静态/实例及 getter 去重数；任何缺失或冲突均回滚，不猜兼容签名。

| 目标 | 数量 | 语义 |
| --- | ---: | --- |
| android.content.res.Resources.getDisplayMetrics():DisplayMetrics / getConfiguration():Configuration | 2 | 宿主成功后，必要时修复本 Resources 的底层配置与返回值 |
| le5.j.getDisplayMetrics():DisplayMetrics | 1 | 微信包装资源；不把继承的 Configuration 再安装一次 |
| com.tencent.mm.plugin.appbrand.widget.a.getDisplayMetrics():DisplayMetrics / getConfiguration():Configuration | 2 | 小程序委派 Resources |
| com.tencent.mm.plugin.appbrand.ui.w9.getDisplayMetrics():DisplayMetrics / getConfiguration():Configuration | 2 | 小程序独立缓存 |
| le5.f.e():DisplayMetrics；static le5.f.d():DisplayMetrics | 2 | 保留微信原始/系统 metrics 存储，返回需要转换的副本 |
| le5.f.b(Configuration):Configuration | 1 | 入参/结果按需复制转换 |
| xc1.f.a(DisplayMetrics,Configuration):DisplayMetrics | 1 | AgentCapsule 代理密度结果 |
| ResourcesImpl.updateConfiguration(Configuration,DisplayMetrics,CompatibilityInfo):void | 1 | 输入副本，沿原生资源更新链执行 |
| Resources.updateConfiguration(Configuration,DisplayMetrics):void | 1 | 同上，保留原生行为 |
| w9.c(Configuration,DisplayMetrics,boolean):void | 1 | 小程序缓存写入入口，保留 boolean |
| Display.getMetrics(DisplayMetrics):void / getRealMetrics(DisplayMetrics):void | 2 | 宿主成功后更新输出逻辑密度，保留物理像素 |

除了 le5.f.d，其余均为实例方法。所有路径宿主至多执行一次，不短路宿主、不吞宿主异常；同一包装链可能经过不同目标，但每个方法调用仍只 proceed 一次。只在全部安装成功后 armed，运行中和写入前检查功能代际；线程局部重入标记在 finally 移除。

## 3. 完整生效链与重启语义

`DpiSettings`（enabled=false，dpi=400，120～960，两个字段 INCLUDE）→ ConfigSchema/ConfigStore/备份与旧配置迁移 → 配置连接/通知 → 主 HostRuntime.refresh → DpiProcessConfiguration 首份有效配置锁存 → FeatureRegistry → RuntimeFeatures → DpiFeature → DpiRuntime。

主进程先安装 DPI，再安装首页底栏，其余旧功能相对顺序不变，避免本轮新建的模块 UI 先缓存旧密度。设置入口、搜索、已开启目录、黑科技分类数量及返回路由一致；总目录 51→52，黑科技 6→7，其他分类不变。

普通显示子进程：NiceEntry 精确过滤 → Application.attach 成功 → DpiChildRuntime → 有界控制 worker → 复用已有 URI 读授权或固定包显式握手 → 同一 Provider snapshot 和 schema 校验 → DPI-only FeatureRegistry。支持主进程及 tools、appbrand0～4、pay、support、switch、sandbox，共 11 个；子进程不安装主业务表、Nice 入口或主状态发布器。没有有效配置时不猜默认值锁存，后续 Activity resume 可触发事件恢复，无轮询；首次配置关闭时读完后注销控制器。

**开启、修改、关闭、导入均完整重启微信及所有子进程后生效。** 锁存配置后，当前进程不热改密度；安装失败重试也使用同一锁存值。只重启部分进程可能暂时不一致。卸载 Hook 可归还句柄，但不等于枚举并恢复所有已采用密度的 Resources，因此不承诺当前进程热恢复；配置连接故障后的原生效果恢复同样需要完整重启。主状态不证明十个子进程均安装成功。

DpiValues 保留 widthPixels/heightPixels、xdpi/ydpi、fontScale、uiMode/方向；density=dpi/160f，scaledDensity 保留原 scaledDensity/density 比例，有原 densityDpi 的 Configuration 按旧/新比例转换三个 screen*Dp 字段。已匹配时快速返回，不反复复制或更新。现代非线性字体缩放、densityDpi=0 的 delta 配置及厂商框架具体效果未实机验收，不把 JVM 线性换算当这些平台行为已通过。

## 4. 预算与实际持有

以最终 SDK 编译出的 FeatureDefinitions/FeatureResourcePlan 执行核算，原始输出见 `budget-final.txt`。以下不是 RAM 实测。

| 类别 | 上限 | 原声明 | DPI 增量 | 当前总声明 |
| --- | ---: | ---: | ---: | ---: |
| 功能 | 256 | 51 | 1 | 52 |
| 独占修改 | 4096 | 453 | 16 | 469 |
| 通用句柄 | 8192 | 1211 | 16 | 1227 |
| owned 句柄 | 8192 | 475 | 0 | 475 |
| observe | 4096 | 32 | 0 | 32 |
| taskSlots | 2048 | 142 | 0 | 142 |
| cacheEntries | 65536 | 22455 | 0 | 22455 |
| cacheBytes（B） | 659488768 | 659456000 | 0 | 659456000 |
| capability / after / scoped | 各1024 | 59 / 242 / 6 | 0 | 59 / 242 / 6 |

缓存余量仍 32768 B，所有旧功能预算、框架上限、共享白名单和 owner 容量均未放大。每进程 DPI 选定路径恰好 16 Hook/16 句柄，不是候选并集；安装失败、迟到回调和跨代未清理份额由原管理器保留，旧代未清完拒绝新代。

子进程另有真实控制成本：ControlScheduler 两普通待办/两 keyed 槽、最多一个按需控制线程（空闲 15 秒退出）、底层 drain 队列 1；ResourceScope 两槽归属 DPI 服务域和一个 HostRecoverySignals 生命周期登记。RuntimeServices 内部任务/Hook 管理器与适配器对象仍有成本，但无 DPI 业务任务、缓存、额外业务线程或定时器。不能把业务预算 0 写成零资源或零线程。控制器启用时随进程存活，默认关闭首读后释放；终止进程归还原生对象，关闭语义不假装热回退。

高频资源 getter 在已匹配时常数时间返回；无磁盘、网络、反射查找、页面树扫描、每事件任务或逐条日志。首次/配置更新会分配 Configuration/DisplayMetrics 副本并更新资源，成本尚无设备测量。子进程错误仅日志开启时按五秒门控记录异常类型，不写内容或异常消息。

## 5. 独立性及关联审查

- 全部目标经现有 RuntimeServices 跨 modify/after/observe/scoped 独占仲裁；没有新增共享合同。源码检索未发现既有受管理安装器对这 16 个精确声明进行 Hook。可信插件若另行 Hook 同目标，仍明确拒绝和回滚，不冒充任意脚本共存。
- 密度是其他样式的输入：Java/Kotlin 消费者扫描涵盖莫奈 uiMode/资源图、底栏/标题栏/输入框/沉浸布局、侧屏/天气/音乐的缓存 dp、头像尺寸、消息字体/撤回徽标和各种弹窗。保留 uiMode、fontScale 与物理尺寸；不写它们的配置、消息、数据库、账户、去重或背景所有权。安装前置和完整重启是缓存一致性策略，不宣称已排除所有平台首帧差异。
- DPI 专项使用真实生产安装器、RuntimeServices/注册器和显式 Android/微信/API 分发替身，覆盖 80 次双 owner/两种关闭顺序；peer 是 monet_color 名下的独立通用目标，不是完整莫奈业务同装或像素证明。
- 相关支付/余额/插件/宿主状态、完整莫奈和完整底栏检查复用本轮已通过证据；底栏含真实底栏+沉浸安装器 80 次共存，但不是 DPI 与所有这些完整功能同装实机证明。没有单独执行 check_immersive_first_chat.py 的本轮通过记录。
- 没有更改共享适配器或任何旧业务生产实现。余额/底栏测试夹具修正仅补足真实平台边界和新增目录顺序，不删断言、不放宽生产容量。

## 6. 验证、失败记录与归档

完整命令、RC、日志和边界见 `VALIDATION.json`，成功日志在 `logs/`；固定备份保留本轮全部失败日志及逆向原件。

最终 1.0.138/147 完整 SDK/API102/Compose 定向编译 RC=0，962 个生产输入编译期间无变化；最终项目检查 RC=0（DPI schema/备份/迁移/锁存 301 断言，52 真实 owner×20 行为对照 644 断言）。DPI 最终专项 RC=0：真实生产安装器/管理器 1220 断言，含 16 安装位置失败、15 容量拒绝第16目标、失败清理保留计费/重试、迟到回调、20 代启停、11 进程注册域、80 双 owner 顺序；真实 DpiChildRuntime/连接/生命周期替身 246 断言，新增全部 16 安装失败后的生命周期恢复与锁存保持。

支付联合 SDK、宿主状态、余额共存、插件脚本、插件服务、莫奈、完整底栏七组关联命令均已取得本轮 RC=0。余额为显式替身中 87 个生产安装器目标与 80 轮，不是本轮全部52功能真实同装。SDK/Compose 不是 Android/R8 构建，JVM dispatch 不是 ART、Binder 或真实像素。

保留并解释中间失败：
1. UiFoundationChecks 的旧目录51硬编码失败，更新真实52及DPI搜索断言；一次 sed 的 && 展开导致测试源码语法错误，随后从 HEAD 精确恢复该单文件并重新修改，最终项目通过。
2. DPI 脚本旧 SDK 路径断言指向根目录，实际产物在 runtime/；修正后通过，没有伪造产物。
3. 余额初跑超时中断；全 owner 容量测试 JDK 方法样本不够，增加 BigInteger/BigDecimal 目标而不改生产预算；插件替身缺 Context.getExternalMediaDirs，复用既有插件平台边界后完整通过。
4. 底栏旧“第一安装”守卫与新增 DPI 资源前置冲突，更新精确 DPI→底栏顺序和五个追踪安装器断言，其余相对顺序保持，完整回归通过。
5. widget.a 全 APK JADX 超时，改读已经提取的 classes14.dex 成功，再核对 Smali；le5.f 构造器 JADX 失败不当成已反编译成功，以 Smali 证据为准。网络下载到的不完整 AOSP 片段不作为完整依据。

固定归档：`/storage/emulated/0/1-Nice备份/dpi-adjust-20261205/`。包含基线、审查前工作树、原始逆向/失败与成功日志、最终工作树和 Git 闭环回执；源码证据仓库不包含完整第三方二进制或用户内容。

## 7. 实机待验收与风险

使用说明和集中验收步骤见 `../../DPI_ADJUST.md`。须由用户操作微信，助手未启动/点击/强停微信。

待验收：11 个真实进程的注入/授权/首屏；首页/聊天/弹窗/浮窗、网页和小程序宿主显示与触控；不同字体/方向/分屏/深浅色；同开并分别关闭莫奈/底栏/沉浸/悬浮/头像/消息样式；关闭后完整重启恢复、备份导入和其他应用不受影响；同条件关闭/单开/多开/反复重启以及至少60分钟帧耗时、CPU、分配/GC、线程/队列和内存趋势。

不保证网页 CSS/viewport、固定 px、自绘/native 引擎、xweb 隔离渲染进程同比缩放；未注入 JS 或网页字体缩放。恢复/杀进程辅助路径不安装 DPI，异步配置连接不保证首帧前全部资源已改写。以上边界均未包装成实机通过；源码与 Git 交付可完成，设备验收保持待确认。
