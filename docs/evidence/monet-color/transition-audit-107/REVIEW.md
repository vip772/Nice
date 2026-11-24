# Nice 1.0.107：莫奈转场、资源复用与聊天底栏审查

## 基准及验收原则

- 开始基准：`dev / 1a436806df4add65592b4157e3baad3925f52533`，Nice 1.0.106（115），工作区干净，远端 origin/dev 同提交。
- 用户本次反馈四项：资料页退场闪原色；搜索退场闪原色及搜索／首页交叉入聊掉色；聊天底栏按住说话与输入框不协调；浮窗及全屏恢复后部分掉色。旧版多次失败不能因旧 JVM 检查通过改记为成功。
- 本轮检查生产安装、窗口归属、绘制／退休、资源来源及模板发布、恢复账本、Drawable／原生控件、底栏、模块主题和配置入口。没有扩大为任意微信版本、未知自绘或全部像素已覆盖。
- 未运行 Gradle、未构建本地 APK、未操作手机、未跟踪 CI。现场 ART／像素与至少 60 分钟同条件性能另行验收；本轮不凭 JVM 替身承诺四项设备现象已经全部消失。

## 已证实的旧生产缺口

| 缺口 | 真实基线生产对照 | 修复边界 |
| --- | --- | --- |
| 其他页面事件复活已停止页 | 资料页 stop 后，另一页 `ha.p0` 导致该页被重新配色并重装尺寸监听，没有新的 resume；停止 Activity 换 Decor 后也会因新 owner 默认活跃而误激活 | 非生命周期背景刷新不清除其他 owner 的 stopped 状态；换 Decor 先继承原停止态，配置恢复只属于自己的 Activity |
| 已停止但仍可见的窗口配置不恢复 | 成功 `onMultiWindowModeChanged` 之后仍为 `#ededed`，没有尺寸监听，未额外伪造 start／resume | 精确成功配置／多窗口回调可恢复该 Activity 当前 attached／shown Decor，不以一般背景写入冒充恢复 |
| 退场原色暴露 | finishing／destroyed 页面仍附着，允许主 looper 运行后却恢复原色并丢弃账本 | 本功能失去“可继续修改”权限不等于原生绘制已结束；仍附着的退场根保留已写颜色，原生移除后比较恢复，无等待轮询 |
| 返场丢失聊天首录资格 | 同一 attached 聊天列表 stop／resume，没有新的 layout／attach／scroll，离屏记录后仅 translation 显现时气泡仍原色 | 保留已有验证的弱列表身份，返场继续整批准备；不把任意离屏子树纳入着色 |
| 资料页／透明背景／preference 旧资源漏配 | 模板换为同 ID 新解码对象后，原生复用此前 ConstantState，旧双色背景、透明背景和 preference 不再匹配 | 一份有预算弱资源索引保留此前已验证的真实身份；未知图片和不符合资料页层级的透明背景仍不接管 |
| 聊天卡片旧 selector 漏配 | 同 ID 模板替换后，原生缓存返回旧 selector，各叶丢失配色；首轮即失败 | 已验证卡片叶身份跨模板保留，每叶检查滤镜与角色一致性，并保持聊天祖先／支付子层／红包封面边界 |
| 原生资源克隆丢实例态 | 已验证 NinePatch 原实例 alpha=171、level=3791，ConstantState 新实例却为 alpha=255、level=0；旧生产着色立即丢失这些值 | 创建与恢复副本迁移当前实例 alpha／level，并保留后写；ColorDrawable 的有效 alpha 不二次相乘 |

原生资源实例态依据：[AOSP Android 16 NinePatchDrawable](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android16-release/graphics/java/android/graphics/drawable/NinePatchDrawable.java) 的 alpha 来自实例 `mPaint`，`NinePatchState` 不保存该 Paint；[AOSP Drawable](https://raw.githubusercontent.com/aosp-mirror/platform_frameworks_base/android16-release/graphics/java/android/graphics/drawable/Drawable.java) 的 `mLevel` 也是实例字段。没有据此假设本轮三星某一帧唯一因 alpha／level 失效。

`MonetTransitionLifecycleChecks` 与 `MonetResourceReuseChecks` 使用真实生产 owner 和当前核心管理器，窗口、资源解码、原生 Hook 执行体明确为 JVM doubles。旧生产不是抄写到测试中的替代算法：由 `check_monet.py --production-revision 1a43680` 导出提交树的真实 core/runtime 编译后运行。原始失败日志及最终命令、退出码将在本目录验证记录保存。

## 原生目标与证据

- 微信输入：8.0.78（3180），用户提供 APK SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。按 DexSQL 方法／调用者定位，JADX 阅读上下文，再与同 APK Smali 和精确 XML／public ID 核对。仅使用确定的类、字段、参数、资源与层级；FTS 点击处理的混淆方法尚未唯一定位，本修复不猜其方法，也不依赖新增 FTS 点击 Hook。
- 已有独立入聊证据：`ChattingUI.onCreate -> o7`，`jmc=0x7f0a49c5`；正文 XML 经 `go.H / zn.H -> jh.<init> -> inflate`，并非只能走 X2C。已核对普通正文 `bkl`、收发 `mh/o_` 和叶资源，历史来源证据见 [气泡来源审查](../bubble-source/REVIEW.md)。
- 资料页：`ContactInfoUI.x7 -> el.d -> obtainStyledAttributes / TypedArray.getDrawable`，具体 `dpx` 层级、`hg/hf` 双色与透明九宫格已经核对，历史范围见 [资料页审查](../visible-profile/REVIEW.md)。资料／我页仍按精确层级区分透明与不透明，不把任意 NinePatch 当页面背景。
- 卡片：原有已核实普通／支付／AA／红包外壳及子项条件沿用，见 [卡片审查](../chat-presentation/REVIEW.md)。本轮只延长实际验证过的叶身份，不新增未知资源 ID，不改金额、收款／领取／发送状态或用户图片。
- 底栏已查明 `ChatFooter.E(Z)` 的参数并不是 pressed：pressed 来自 `t2`，`h1()` 是 VoiceInput repairer 配置，`Q7` 是形状模式。`p6x=0x7f0a7199` 为按住说话 Button；输入容器 `d9e=0x7f0a1c39` 为 LinearLayout，包含 `MMFlexEditText bkk`。`nt5.p4` 按 `a/b` 选择渐变／填充，`q` 为 shadow；`e0.v1` 的 `c` 为 fill Paint、`d` 为 stroke Paint。四条 DexSQL 查询、JADX 上下文和完整 Smali／XML／资源哈希见 [静态证据](host-evidence-footer.json)，19 个 Smali 合同／35 个 ID／43 份输入见 [宿主合同](host-3180-footer.json)。
- 常态按钮与输入填充使用 SURFACE，正常渐变端保留 4% ON_SURFACE 变化，opaque 按压用 10% ON_SURFACE 叠色；已证实夜间原生 `#1affffff` 按压层保留 alpha、只将白 RGB 配对为 ON_SURFACE。只接受实际证明的灰白颜色、准确 ID／控件类型／自绘类型，未知中性色也拒绝。保持 native stroke、shadow、路径与 bounds；重建 `p4` 先保存当前 Paint alpha，再按真实 ARGB 语义恢复它，不把 `Paint.setColor` 当成不影响 alpha。
- `v1/p4` 同一 View 改 ID／模式前先恢复另一类旧快照。新输入填充沿现有每视图 NativeColor 128 字节声明及同一 4MiB 账本计费，拒绝则零写入；失败恢复保留 owner／快照责任，下一次控制事件才重试。独立专项包含浅深色×24次启停×四种按钮分支、未知色／tint／filter／ID／类型、24次同View模式切换、alpha、额度及失败清理；最终以冻结项目全量结果为准。
- 精确 FTS 点击方法、VAS 退场的传递背景写入以及卡片唯一混淆加载调用者本轮仍未唯一定位。这些边界不采用类名猜测或额外资源加载 Hook；保留原生行为，不写成已获得设备根因或全范围覆盖。

## 单份资源索引、预算与失败关闭

- 沿用现有 `BUBBLE_SOURCE_BYTES=2048*256` 的一份固定 512KiB 预算，只扩展为已验证气泡、普通背景、双色背景及卡片角色，不按页面再建一份缓存。所有类别合计 2048 个弱身份，不是每类 2048。
- 与恢复账本共用原 BudgetCache 4MiB。只有真实支持的来源才惰性预留；拒绝不导致整功能安装失败，不登记未拥有额度的来源。后续真实输入才再尝试，无延时资源轮询。
- 同身份的冲突角色标记 UNKNOWN，不按最后写入覆盖。当前背景／双色／卡片模板先统一检查，再与已验证旧来源比对；不能以另一类别的旧命中绕过冲突。selector 中任意冲突叶优先拒绝，缺失或不同的前序叶不能把 UNKNOWN 掩盖成普通未命中；创建副本与已有背景复用前也复核并比较撤回本功能的旧写入。`--resource-reuse conflicts` 覆盖首次 SURFACE→Story／card、已持有背景回退、两种叶顺序和缺失首叶；这是设计安全反例，不冒称用户设备发生了资源别名。
- 每个 selector 叶均需可证明，未知、原生滤镜、外窗、非聊天祖先及用户图片继续保留。
- 不将未知实例的资源名、hash、颜色相近或布局相似视作可替代的身份证据。弱索引不持有 View、Activity、Drawable 或 Bitmap；关闭失效后清空，原有分批比较恢复完成才释放索引预算；失败保留原有清理责任和跨代门禁。

## Hook、配置与关联协作

- 独立 `monet_color`，默认关闭、主进程、3180、宿主 Application ClassLoader；九个既有设置及 INCLUDE 备份保持，没有私有配置、网络、消息或账户业务状态变更。
- 本轮不新增／移除 Hook，不改变管理器白名单。仍为 31 修改／19 成功观察／53 通用句柄／3 自有句柄、55 功能会话槽、1 个任务槽；恢复账本与来源索引共用 4MiB、2048 弱视图、16 弱窗口、32 共用绘制／退休根、384 可见候选／48 层／4096 遍历上限保持。
- 改变的是已有精确 Activity 成功配置观察、背景与原生控件恢复语义。一般背景刷新不能推翻 stopped；仍显示的退场窗口停止继续修改，但不能在原生移除之前先恢复原色。
- 四页沉浸是背景／图像／系统栏交接和成功观察的直接关联；首页、侧屏、首页扩展与置顶分组读取共享色板。原 `MonetSurfaceHandoff` 捕获前归还、持有时透传、恢复后刷新协议保持，专用数据库、发送、触摸和模块业务未改变。
- 实际管理器／安装器的两种顺序、反复启停、安装失败、额度拒绝、卸载失败保留计费／重试及直接消费者由现有 SDK/API102 联合入口复核。普通源码隔离及本地类型检查不冒称真实 ART 同开与流畅度验收。

## 最终验证与交付

最终结果见 [validation.json](validation.json)，冻结源与验证输入见 [verified-inputs.json](verified-inputs.json)，SDK 类型统计见 [sdk-type-result.json](sdk-type-result.json)。两组独立验证期间及证据汇总前的 **1278 项**源／验证输入无变化；SDK 联合入口另核对 **1139 项**输入无漂移，**417 Java／228 Kotlin** 生产输入类型检查通过。

| 最终命令／场景 | 退出码 | 说明 |
| --- | --- | --- |
| `check_monet.py --production-revision 1a43680 --transition-lifecycle` | 1，预期 | 真实旧生产四个行为组失败，含停止页误复活、自身配置、附着退场及重返首录；不是环境／编译失败 |
| 同一旧生产 `--resource-reuse backgrounds/cards/presentation` | 各 1，预期 | 分别在旧背景身份、旧卡片叶和实例 alpha／level 保留断言失败 |
| 同一旧生产 `--footer-palette pair/alpha` | 各 1，预期 | 输入自绘填色缺失和 p4 原生重建改变 alpha 两个行为断言失败 |
| `python3 scripts/check_project.py` | 0 | 包含完整莫奈、颜色策略、真实 SDK Drawable、框架／配置／生命周期及既有关联项目检查；新资源、转场和底栏专项均进入默认入口 |
| `check_monet_host_contracts.py --host-root … --record …/host-3180-footer.json` | 0 | 19 份 Smali 合同／35 资源 ID／43 文件；不修改用户 APK 或解码输入 |
| `check_monet_integration.py --deps … --work …` | 0 | SDK/API102 联合类型、真实管理器和沉浸直接消费者／精确目标共享验证；原生执行体为 JVM doubles |

六条旧对照均在指定行为断言失败；新的三个聚合检查均退出 0。完整原始输出随本目录 `*-final-a.log` 保存，[本地结果](validation-local-final-a.json)和[SDK结果](validation-sdk-final-a.json)保留准确命令、退出码、时长与无漂移记录。新增回归同时覆盖 24 次交错／重返、120 个稳定帧、源总量／共享预算拒绝、两种启停／关闭、原生异色后写、未知色／控件／过滤器和失败恢复。中间并发编辑期缺少 e0.v1 替身或 copyPresentation 定义的编译／初始化失败没有计为生产缺陷或最终成功，原临时日志保留在 `/tmp/nice-monet-lifecycle-audit.FNAQAN` 与各自 probe 目录。

代码与允许的本地验证完成；Git 交付按包含本目录的中文提交、`origin/dev` 及联网 `ls-remote` 同哈希、工作区干净为最后条件。没有提交用户内容、截图或原 APK，没有本地 Gradle／APK、手机操作和 CI 轮询。

### 实机验收仍未完成

本轮新版四项视觉行为仍为 **0/4（待确认，不代表已证明失败）**：资料页退场、搜索退场／交叉入聊、底栏连续文字／语音切换、浮窗／全屏恢复。原始失败反馈保持失败，不把旧版或本地检查转记为实机通过。FTS 精确点击、VAS 转场的传递写入、宿主 Hook 的 ART／R8 行为、真实显示列表／像素和至少 60 分钟同设备多功能性能仍有独立证据边界。

同版本集中复核顺序：首页直达聊天正常对照 → 资料页进入／返回 → 首页搜索进入／返回 → 搜索入聊返回后再从首页进入同一聊天 → 连续切换文字输入／按住说话和按压 → 浮窗进入／返回全屏后重复上述页面。取证与宿主依赖核查由实施者负责；不能让用户自行判断混淆类、权限或哪个模板失效。
