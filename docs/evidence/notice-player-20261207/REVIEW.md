# 群公告共享容器与视频播放器修正审查

## 任务现场与状态

- 用户要求：查证群公告卡片发灰及播放器播放按钮／进度条不清楚；WeKii 仅供结构参考，不能照抄。用户同时明确“工具栏验收成功”，按基本实机成功登记，不扩为本轮或量化性能验收。
- 仓库 `/root/Nice`，`dev`，基准 `df59d64b10eb24b35b4a3385558ee028c06022d4`；开始时工作区和暂存区干净。最后 `git fetch origin dev` 后远端仍是基准，无需合并，既有通讯录沉浸／隐藏条目及工具栏修复保留。
- 固定四项：①现场核对、②原生查证及修正、③最终允许验证已完成（3/4）；本记录为④归档与发布阶段的提交前记录，提交／推送的最终实际状态以仓库外 `git-close.json` 为准，不预写发布成功。
- 用户已授权“继续完成，中间不要停，完成后直接提交推送”。版本保持 **1.0.139／148**；不运行 Gradle、不构建 APK、不操作微信、不追踪／下载 CI 产物，来源仓库只读。
- 证据分层：已定位并修正下列**源码可达缺口**，旧生产对照均命中业务断言；截图全部像素现象尚未通过进程内采证唯一归因。本轮新版两项实机仍为 **0/2、待用户验收**，不能把 JVM 负例和通过记录称为真实显示已修好。

## 证据与原生合同

按 DexSQL 定位目标／调用者 → JADX 上下文 → Smali 分支核对，见 [native](native/) 的查询回执、编号摘录及 Smali。DexSQL MCP 连接失败后使用现有 CLI，不把工具连接失败当业务失败。首条 SQL 视图用错已保留为失败，修正 schema 后成功。

- 输入 APK `/sdcard/Download/微信8078.apk`，微信 **8.0.78／3180**，主进程 `com.tencent.mm`，宿主加载器以当前已支持安装器为准。`native-origin-result.json` 用 APK ZIP 中的大小／CRC 验证 classes2／3／4／12 与留存 DEX 同源，并用 aapt2 直接读取 APK 内 `r/p/{s3,s4,bk6,cdk}.xml`，四次退出0。CRC仅用于输入溯源，不是安全签名或 APK 完整性证明。
- aapt2 对混淆 APK 内缺失的原名 SVG 路径发出警告；XML 正文独立输出并成功，未将警告误作 XML 失败。完整 stderr 留在固定备份的原始日志中。
- 两份已解码目录的 XML 有 `fill_parent/match_parent`、`dip/dp` 和格式差异，非字节相同；四份提示条资源经这些等价项规范化后结构一致，见 `decoded-equivalence.json`。关键 ID、父子层次与背景另由 APK 原始 XML 核实。
- JADX 退出0不代表所有方法已反编译；`ImageGalleryUI.initView()` 的失败部分以 `gallery-init.smali.txt` 补证，不把反编译失败伪称完整还原。

### 提示条不是只有公告行

| 对象 | 已核实合同 | 证据 |
| --- | --- | --- |
| `ChatTipsBarGroup` | 直接继承 FrameLayout，构造 inflate **s3／0x7f0e02f4**；精确卡体 `hyi/0x7f0a3ee3`、Recycler `m98/0x7f0a5c00`，另有 dim、折叠占位和重叠阴影 | `ChatTipsBarGroup.java.excerpt.txt`、`s3-apk-xml.txt` |
| 群公告 `js5.i.e():int` | 返回 xr／0x7f0e0427；根 LinearLayout `bkd/0x7f0a0f6a`，通知图标 ln、文本 ll；旧 xq另有 b75内层 | `AnnouncementConvert.java.excerpt.txt`、`decoded/layout/{xr,xq}.xml` |
| 置顶消息 `js5.e0.e():int` | 返回 s4／0x7f0e02f5；FrameLayout、图钉及 weight=1 的 `omd/0x7f0a6d4d` 正文，仍在同一 s3 容器 | `PinnedConvert.java.excerpt.txt`、`pinned-layout.smali.txt`、`s4-apk-xml.txt` |
| 原生后写 | `ChatTipsBarGroup.c():void`／`d():void` 对精确 hyi 写入 a07／drawable afn，发生在既有 g/j 动画更新链之前 | `tips-{expand,fold}.smali.txt` |

公告与置顶是不同原生类型，不能用 s4 夹具冒充 xr 公告。此次修正的是两者共享的 s3 容器在**没有 bkd公告行时**仍可触发的透明／阴影及后写恢复缺口；既有 xr／xq 继续独立回归。不凭截图擅自认定用户看到的一定是置顶消息。

### 播放器是整体媒体合成区

- `ImageGalleryUI.getLayoutId():int` 返回 bk6／0x7f0e1265，精确根是 **RelativeLayout cn9／0x7f0a17af**，含黑色 ght底幕、cnf 控制层及原生遮罩。
- `RedesignVideoPlayerSeekBar.getLayoutId():int` 返回 cdk／0x7f0e1879。播放键 kwj、时间 kwl／kxa、轨道 kxi／kxj／kxk 和拖动点 kxm 共同显示；Smali `setIsPlay(boolean):void` 以 `-1`（白色）创建播放／暂停图标。b8z 是 `#4dffffff`，b90引用白色 an；底部 ah9 是透明到 `#80000000` 的渐变。
- 旧 Monet 把黑色底幕／轨道当普通 SURFACE 独立映射，可破坏这组原生对比关系；旧生产对照命中 “Native gallery black backdrop is content-owned, not a Monet SURFACE”。修正是保护精确媒体合成子树，**不是把所有播放器控件强制改白或提高绘制额度**。白／黑21:1只针对资源定义的不透明色，不保证任意视频画面像素的对比度。

### WeKii 参考范围

只读参考 `https://github.com/vip772/WeKii` 的远端 dev 精确提交 `ec3c0d98f149085a72e8cd63af542c33cb1c713f`：`FloatingChatHeader.kt`、`FloatingChatCardVisuals.kt`。本地来源仓库保持干净；下载的两份参考保留在固定备份，不把整个来源文件复制进 Nice。

借鉴的是共享提示条卡体、实际裁剪高度及展开／折叠轮廓的结构关系；Nice 已有的 MutationLedger、背景所有权交接、有界外部阴影和关闭恢复继续使用。未照搬参考项目的静态视觉写入／生命周期实现，也未引入其品牌或设置 UI。

## 修改与完整生效链

只有两个生产文件变化：

1. `FloatingChatHeader.kt`
   - `announcementTransparent` 在精确 Tips group 且 Recycler 有行时，读取 group／精确 hyi／Recycler 的实际 `transparentChrome` claim；保留旧公告行路径，不以配置开关或采样颜色冒充真实所有权。
   - 无公告时也登记 group、精确卡体及既有 Recycler tracker 的背景观察租约。bind／unbind 通过现有合并的一次性 pre-draw协调，不新增 Hook、轮询、延时循环或线程。
   - `onTipsAnimationFrame` 仅用缓存身份与 claim 恢复 hyi 后写，包括只有 s4的组；不新增逐帧行扫描、不改变原生动画／点击／正文。
   - `TipsBarCardOutline` 双向写入 alpha：外部阴影模式为0，退出后为1。原实现只写0，复用 Outline 时 `setRoundRect` 不会自行重置 alpha；中间真实失败已保留，AOSP Android16 `Outline` 的 `setEmpty/setRoundRect` 合同见源码摘录。
2. `MonetServices.java`
   - 在 `foreignNode` 的类型缓存**之前**按 `cn9` ID与精确 `RelativeLayout.class` 判断媒体所有权；正常遍历与后续子节点着色沿既有 foreign祖先边界处理。
   - 不能把实例判断放入 class cache：区域外相同类型、相同ID错误类型和独立弹窗仍正常主题化；不跳过整个 Activity，不改播放／seek业务、不增加 Hook。

原有链：统一配置持久化 → 配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → `FloatingExtensionFeature.installHeader`／`MonetFeature.install` → 当前 owner → 原生回调／着色 → FeatureContext拥有的恢复与清理。仍按3180主进程和原启用条件准入，不新增权限、账号条件、备用安装路径或路由。

此次涉及的既有动画入口是实例方法：

```text
com.tencent.mm.ui.tipsbar.g.onAnimationUpdate(android.animation.ValueAnimator):void
com.tencent.mm.ui.tipsbar.j.onAnimationUpdate(android.animation.ValueAnimator):void
com.tencent.mm.ui.tipsbar.ChatTipsBarGroup.<init>(android.content.Context,android.util.AttributeSet)
```

定位继续走 `FloatingHeaderTargets` 的精确签名／既有 DEX 查询和安装前校验，成功后由已有受管理分发调用；本轮没有新增物理目标、改变宿主调用次数、参数／结果、短路或异常传播方式。

## 独立性、所有权与性能范围

直接关联：悬浮标题／群提示条、沉浸背景 `BackgroundBeautyRuntime`、Monet及标题／统计叠层。沉浸负责 bind／unbind透明背景claim；标题只观察并管理自己的视觉资源；Monet通过既有 handoff避免抢背景。公共 `MonetSurfaceHandoff` 与 `SharedFloatingTargets` 未改，不新增其他直接消费者或放宽共享白名单。

- 两种启用／关闭顺序：标题先关不清沉浸claim；沉浸先关恢复平台projection并归还自己的外部阴影。24轮／三层claim、原生后写、同窗重挂、迁移／销毁与32槽失败债均在最终生产回归中覆盖。
- group／hyi／Recycler观察随既有 tracker退役／关闭注销；租约是 View tag上的弱观察，非物理Hook或额外全局索引。每个已跟踪View复用一个监听记录，`backgroundLease` 防重复申请；关闭旧代不安装新代直至清理完成，未完成债按既有机制保留。
- 媒体边界只归还／保留原生合成，不读写消息数据库、不改变通知、联系人、播放状态、seek或用户数据；媒体之外弹窗与普通控件继续Monet。播放器24组浅／深／AUTO × 宿主模式回归包含重绑、重挂及关闭重开。
- 既有观察／动画复用，没有新定时、逐帧树扫描、反射查找、日志、磁盘、网络、图片解码、线程或绘制额度增量。动画只做缓存身份／claim判断，框架原有有界工作不被描述成零开销。
- 本地平台替身无法证明真实 ART拦截／合成像素、触摸或长期流畅度；同设备同条件至少60分钟内存、GC、帧耗时与关闭／单开／同开数据仍待验收。

## 预算与真实持有

当前完整生产 SDK类的 `FeatureResourcePlan/FeatureDefinitions` 由 `BudgetDump` 读取，并用 Git确认预算定义与基准无差异，见 [预算输出](checks/budget.log) 和 [回执](checks/budget-result.json)。所有前后值相同；**准入权重不是实测 RAM**。

| 类别 | 原→现总声明 | 全局声明上限 | 本轮增量 |
| --- | ---: | ---: | ---: |
| 功能定义 | 63→63 | 256 | 0 |
| 独占修改目标 | 523→523 | 4096 | 0 |
| 通用／转交句柄 | 1322／498→1322／498 | 各8192 | 0 |
| observe／after／scoped | 32／246／6→32／246／6 | 4096／1024／1024 | 0 |
| 任务槽／能力租约 | 147／66→147／66 | 2048／1024 | 0 |
| 缓存条数 | 22463→22463 | 65536 | 0 |
| 缓存权重字节 | 777748480→777748480 B | 777781248 B | 0，余32768 B |

生成物理分区为修改616、句柄1693；不是所有功能实机同时安装／分配数量。Monet维持 `(31,60,3,0,1,20480,4194304,0,26,0)`、resourceLimit62；标题维持 `(8,13,2,0,0,0,0,1,0,0)`、resourceLimit13。没有新增缓存／任务／能力／Hook申报。

局部平台资源仍须计入实际持有：新增的是**既有记录上的背景观察租约**，group／精确卡体／Recycler各最多一个；不是额外 ownedHandle或物理Hook，也不能说完全没有listener持有。标题、一体／分体、提示条与失败清理仍共用32视觉槽，mutation账本及各弱状态表默认512边界不变；512是每个既有表的上限，不是全部View／堆对象的统一总数。容量拒绝、失败恢复及跨代清理沿原owner处理，无私有线程池或无界重试，未为了过检放大额度或削减业务能力。

## 验证与失败边界

具体命令／退出码见 [results.json](results.json)、[复验说明](REPRODUCE.md)；所有最终检查针对最新工作树，采样1880项代码／测试输入前后无漂移。

| 检查 | 返回码／结果 | 证据 |
| --- | --- | --- |
| 完整 SDK/API102/Compose | 0；1006生产输入不变，55 AAR要求、无重复类 | `checks/sdk-release-final*`、`identity/sdk-validation.json` |
| 提示条／标题完整回归 | 0；26条PASS；24轮三claim／480次原生后写；xr／xq、32槽拒绝、部分add/remove失败、迁移及关闭重试 | `checks/header-release-final*`、`identity/header-inputs.json` |
| JDK17项目检查 | 0；含框架、资源、配置、备份、目录守卫与Monet全套 | `checks/project-release-final*` |
| 播放器专项（含在最终项目中） | 216断言、24组mode/host循环，区域外对照、重挂及双向重开 | 同上gallery PASS行 |
| 三项旧码负例 | 各退出1，均业务AssertionError，不是依赖／编译失败 | `controls/{header-old-control,gallery-old-control,header-claim-control}*` |
| 预算读取及定义不变核对 | 0，未扩容 | `checks/budget*` |

历史失败不改写：

- 旧公告组负例：没有bkd时不抑制透明容器内部平台阴影；旧播放器负例：黑底被作为普通表面改写。
- 中间 header-current 实际暴露退出透明后 Outline.alpha仍0；显式双向恢复后最终完整回归通过。
- 最后补充Recycler背景观察前的精确源码保存在 `controls/header-before-claim-watch.kt.txt`，它可编译但新断言失败；最终源码通过。
- JDK21下隐藏条目的未改Handler替身触发 `this-escape`／`-Werror`，不把它当生产Bug，也没有删除／减弱断言；改用项目现有JDK17后两次项目检查通过，最终以release-final为准。
- 手工精简classpath重放时缺API102或AttributeSet等执行失败保留在failures中，不当作业务负例；最终使用完整classpath。header脚本现在优先读取所传SDK回执内的真实Kotlin compiler／stdlib版本，避免混入旧编译器，不放宽业务断言。

全量app/runtime编译用真实Android37／API102／Compose；header定向编译使用既有Android36签名与SDK依赖，Android View绘制、宿主声明及API102入口体是明确JVM替身。未运行Android/R8、原生ART、设备像素或长期性能验证。

## 配置与版本兼容

本轮无设置、ID、类型、默认值、读写、存储、数据库、备份／附件或宿主协议变化，故版本数据往返新增矩阵不适用；完整项目的现有配置／备份回归仍通过。最低已发布兼容基线仍为未建立，按 `docs/CONFIG_COMPATIBILITY.md` 保留边界；同版本修复不追溯赋予旧APK format3兼容能力。

## 修改文件与发布边界

- 生产2处如上；验证4处：`check_floating_header.py`、`check_monet.py`、`FloatingHeaderSeparatedChecks.java`、新增 `MonetGalleryChecks.java`。其余仅本证据与相关说明文档；无版本、Gradle、依赖、UI或其他功能源码变更。
- 固定备份 `/storage/emulated/0/1-Nice备份/notice-player-20261207/` 保留原before和baseline，补齐基准快照、最终白名单文件／patch、原始日志与Git回执；不覆盖历史原件。
- 接续文件 `/storage/emulated/0/1修复中/Nice-群公告与视频播放器.md`；提交后将实际SHA、远端核对及工作区状态写到该文件和固定备份，不在提交内写不可自证的最终SHA。

### 实机待验收（由用户操作）

1. 保留配置更新、完整重启微信后首入群聊：分别查看真正群公告和只有置顶消息的共享提示条，展开／收起及缓存返回，核查灰底、内部阴影、裁剪高度与点击。
2. 沉浸／Monet／悬浮标题分别单开、同开及先后关闭，确认透明／平台阴影恢复、不清掉对方背景；保留已验收工具栏、通讯录沉浸与隐藏条目的行为。
3. 聊天视频全屏播放：浅／深／AUTO，播放／暂停、拖动、横竖屏及缓存重进；核查控制键／轨道、时间与底幕关系，以及播放器外弹窗仍按主题显示。
4. Android/R8、ART与同设备至少60分钟关闭／单开／多开性能仍待验收；不宣称零掉帧、内存改善或任意视频像素必达对比度。若新版仍失败，须获取能区分原生后写／未接管的精准进程内证据，不能继续凭夹具通过当作设备根因闭环。
