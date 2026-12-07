# 胶囊阴影／轻量玻璃与图片编辑选色：审查和交付边界

## 1. 任务现场

- 用户授权：使用 Nice 和 HERO，代码标准清晰规范；完成三项后统一中文提交推送。选色位置明确为「聊天打开图片 → 长按 → 编辑」，不是 Nice 设置页。
- 仓库 `/root/Nice`，分支 `dev`，本轮基准 `b1817cf6e4cce4269305926ab5e93a8f046352ba`，版本保持1.0.139（148）。接续时11个已跟踪文件修改及1个新增选色测试均完整保留，暂存区为空；文档和证据在本轮收尾补齐。
- 本记录覆盖①现场及依赖、②胶囊增强、③选色源码修正、④允许的本地验证和归档；最终提交／推送状态必须以固定备份 `git-close.json` 的真实回执为准，不能仅凭本文件认定已推送。
- 远端最终核对 fetch 退出0，`HEAD...origin/dev` 为0/0，仍同基准SHA，无需合并或隐式暂存。本轮没有修改来源仓库、Gradle配置或版本号。
- 用户已确认基础胶囊列表实机成功；本轮三项没有新增实机验收证据。不运行Gradle、不构建APK、不操作微信、不跟踪CI。

## 2. 完整生效链及生产变更

仅四个生产文件变化：

1. `core/.../feature/HomeCapsuleSettings.java`：新增阴影／玻璃设置及有界恢复权重。
2. `app/.../ui/HomeCapsulePage.kt`：Nice主题、标准 `MonitorSwitchRow`／`PaymentChoiceRow`；总开关关闭隐藏编辑但不清空值。
3. `runtime/.../host/homecapsule/HomeCapsuleRuntime.java`：原生阴影、缓存玻璃边缘高光及比较式 elevation 恢复。
4. `runtime/.../host/monet/MonetServices.java`：编辑色块及选中环的实例级内容边界，不修改原生颜色数组或点击。

配置写入统一 `SettingsModel`／`ConfigStore` → 既有通知与 `HostRuntime.refresh` → `FeatureRegistry.apply` → `FeatureDefinitions`／`RuntimeFeatures` → `features.homecapsule.HomeCapsuleFeature` → `HomeCapsuleRuntime.install` → `FeatureContext` 受管订阅及恢复账本 → 原生行成功绑定后装饰。无新权限、账户依赖或独立存储；缺少真实目标按原机制失败回滚，不安装全局替代Hook。

### 首页原生目标与行为

- 微信8.0.78（3180）、主进程 `com.tencent.mm`、应用 ClassLoader；两个实例 `getView(int, android.view.View, android.view.ViewGroup):android.view.View`，声明类 `jo5.y0`、`com.tencent.mm.ui.conversation.o2`。只接受精确 `ConversationListView`、LauncherUI上下文及行ID `0x7f0a16a8`／`0x7f0a16a9`。Recycler会话变体不在覆盖范围。
- 共享包装仍 `call.proceed()` 一次后处理，参数／原生返回对象和异常身份不变；无新增Hook、Hook阶段或共享白名单变更。已有首页resume成功观察不变。
- 阴影档位0～4分别在原生 elevation 上增加0／2／4／6／8dp；明确设置 Outline alpha=1，使硬件阴影不依赖透明背景alpha；不改 translationZ。关闭档只停止本功能增量，不强行删除宿主本有阴影。
- 原生elevation后写未被本功能再接管时，关闭不回滚该值；后续绑定看到后写则把它当新基线。关闭仅比较恢复自己仍持有的 elevation。原行 Outline／overlay／监听和失败清理机制保持。
- 玻璃为渐变边缘高光＋柔和内缘光，不是背景透视、模糊、折射或动画。保留背景、foreground、布局、原生holder tag、文字头像和未读角标，不替换触摸监听。shader仅在主题／尺寸变化时分配，不在稳定bind或draw中创建，不截图、不轮询、不强制列表刷新。

### 图片编辑原生证据与修正范围

按用户指定顺序先 DexSQL 查询目标及调用者，再 JADX 阅读上下文，最后 Smali核对关键分支，输入 `/sdcard/Download/微信8078.apk`（3180）。初查 `MMNewPhotoEditUI`／Canvas `SelectColorBar` 不能直接解释反馈，继续核查 `ImageGalleryUI.x8(String)` 到 recordvideo 图片编辑链、`ImproveBaseEditPhotoLayout` 及 `dcq`／`dcm` 的颜色RecyclerView，最终为 `n14.c` adapter／`n14.a` holder 和 `dco` item。

- 原生adapter的11色：`{-1,-16777216,-707825,-352965,-17592,-7220480,-16535286,-15683841,-15172610,-7054596,-8421505}`。`onBindViewHolder` 对原有 `GradientDrawable.setColor(int)` 原地写入，颜色是编辑业务数据，不是普通chrome。
- `pu9 = 0x7f0a0b2b`，精确 `android.view.View.class`；`pu_ = 0x7f0a0b2c`，精确 `android.widget.FrameLayout.class`，为白色选中环。`MonetServices.foreignNode` 在类缓存前检查实例ID和类型，祖先边界保护其后代，避免把整类普通View／FrameLayout排除。
- 相同ID错误类型、区域外普通背景和文字继续莫奈。没有全局关闭莫奈、排除整个Activity、加入刷新轮询、改原生调色或新增资源预算。
- 旧生产源码在相同本地选色用例失败，当前完整莫奈回归中的2930断言通过。这证实源码可达误着色路径及修正，不是设备进程内复现，不能宣称用户实机同色现象已全部唯一归因或消除。
- 原始DexSQL查询、JADX、Smali、XML保留本机 `/tmp/nice-capsule-glass-20261207/`，并归档到固定备份；不把第三方反编译文件、APK、图片或用户内容提交仓库。

## 3. 配置与版本降级兼容

| 字段 | 类型／默认值 | 校验／备份 |
| --- | --- | --- |
| `home_capsule_list.enabled` | Boolean／false，原有 | 保持／INCLUDE |
| `home_capsule_list.shadow` | Integer／2，新增 | 0～4／INCLUDE |
| `home_capsule_list.glass` | Boolean／false，新增 | 布尔／INCLUDE |

- 无新增数据库、附件类型或IPC结构；ConfigStore、ConfigCodec、ConfigProvider及现有诊断隔离代码不变。Schema由定义生成，已知投影按原流程送入宿主，新字段参与配置代际重装。关闭功能仍保留字段和原值，非法阴影-1／5拒绝。
- 验证前版 `b1817cf6e4cce4269305926ab5e93a8f046352ba` 和当前工作树，均1.0.139（148）、format3、SQLite数据库版本2；配置文件／备份内层format3，ZIP外壳和Bundle方法不变。前版对合法未知字段保留但不执行，普通旧设置编辑写回后新字段仍恢复。
- 阴影2／4两组报告各8案例，共16案例，其中旧版补默认值案例在两组中重复，不把它们视为16种独立版本；覆盖总开关／玻璃同为false及同为true两组合、真实旧ConfigStore存储→新版读取默认值、旧备份→新版默认值、新版同安装存储→旧版编辑→新版、备份→旧版导入编辑导出→新版。每例保留4个既有附件。没有模拟自制解析器替代生产读写。
- 同次完整存储套件包含89项既有ConfigStore校验及失败保留、已有附件恢复、固定format2历史显式离线转换2例、群免打扰4例；报告见同目录JSON。测试工具仅增加可选Integer／父开关参数和旧版create／升级验证，不修改生产协议，不放松旧非法输入或失败保留检查。
- **最低已发布兼容基线未建立**；未经修改的format2历史APK仍不能直接读format3，离线转换不是覆盖安装成功。AtomicFile、SQLite、PNG、IPC均有明确平台替身；本地不能证明真实Android数据库事务、保留数据覆盖安装、Binder诊断或微信执行状态。诊断生产隔离不变，不重新宣称所有历史版本兼容。

## 4. 资源预算与真实持有

当前编译生产 `FeatureDefinitions`／`FeatureResourcePlan` 的实际计算见[预算回执](budget-final.json)。本轮只改变胶囊状态权重，声明不是RAM实测：

| 项目 | 原值 | 当前值／增量 | 依据 |
| --- | ---: | ---: | --- |
| 胶囊缓存准入 | 270336B（264KiB） | 532480B（520KiB），+262144B | 128行 × 4096B + 固定8192B；原为128×2048+8192 |
| 全局缓存声明 | 778018816B | 778280960B | 只增加胶囊256KiB，不削减旧功能 |
| 全局缓存上限 | 778051584B | 778313728B | 已引用 `HomeCapsuleSettings.STATE_BYTES`，常量随之调整；余量保持32768B |
| 缓存条目 | 22464 | 不变 | 胶囊1条有权重恢复账本 |
| 独占修改／通用／owned | 523／1326／499 | 不变 | 两首页绑定物理由既有共享分区承担 |
| observe／after／scoped | 32／247／6 | 不变 | 没有新增订阅或观察阶段 |
| taskSlots／能力租约 | 147／66 | 不变 | 无新线程、统一任务或能力租约 |

单胶囊 `FeatureBudget(0,4,1,0,0,1,532480,0,1,0)`、资源槽5不变；两个列表、最多128个仍有恢复义务的行、更新／清理各1个callback lane。莫奈4MiB恢复账本及原有所有资源额度不变。

新增真实持有为每行第二个RectF、缓存LinearGradient及原生shader状态、玻璃参数及elevation恢复字段。4096B/行是有界保守准入权重，不是用Java字段大小伪装设备native实测。已有弱标量索引避免双持有RowState，shader按行复用，不持有位图或Activity；未发现可安全借用的重复相关媒体申报。原余量32KiB不足覆盖256KiB增量；相关首页／沉浸媒体额度承担独立图片／在途解码峰值，不能挪用后仍宣称保留原能力。只增加必要状态权重，不放大Hook、绘制额度或通用冲突白名单。

关闭先失效旧代再在主线程移除overlay／监听，比较恢复自己的视觉值；非主线程通过既有有界清理lane派发，不等待UI。`DeferredCleanup` 未完成前保持计费和旧代阻挡；失败行仍索引，显式控制事件重试，迟到旧回调不写新代。128/129行、2/3列表、安装回滚、关闭清理失败及重开均在胶囊专项覆盖；通用缓存超限拒绝由本轮项目框架回归覆盖，未将它伪称为胶囊安装器单独注入测试，不将派发成功当释放完成。

## 5. 独立性、共享与性能

- 同目标 `home_surface_sharing` 仍保持首页扩展→首页文字颜色→四页沉浸→胶囊顺序，只有原精确两绑定接入；共享管理器、订阅白名单及物理分区未修改。原生调用至多一次、原异常身份和每owner独立关闭保持。
- 胶囊专项实际运行 Registry／RuntimeServices／胶囊安装器，覆盖所有直接准入首页绑定消费者的两种开启／关闭顺序；其他消费者以订阅驱动边界验证，不能当其全部生产渲染器同开像素实测。
- 同时复用当前输入的首页扩展关联回归：11个相关消费者、121物理目标、两种顺序及80次全图重开、正反安装失败和清理重试；冷启动首页500、沉浸140断言通过。莫奈完整回归覆盖原图库216断言和其他原有主题／交接／生命周期；两改动没有共享私有配置或色块状态。
- 高频绑定仅检查目标、tag、主题快照／尺寸及elevation；稳定行复用，不做磁盘、网络、图片解码、反射定位、日志或派发新任务。绘制仅边缘至多三次roundRect，无shader创建或持续唤醒；行按真实draw执行，不能声称完全没有GPU成本。
- 没有设备测量，尚不能证明真实玻璃观感、阴影裁剪、长期内存收益或零掉帧。Hook耗时分布、native shader占用、GC及帧时需同设备实测，不能用权重和JVM断言替代。

## 6. 本地验证证据

具体命令、返回码和边界见[results.json](results.json)，原始有效日志在 `logs/`。最后SDK编译后未再修改生产代码；1010生产输入的身份由现有 `sdk_validation.load_sdk` 复核，SHA快照为[production-inputs.json](production-inputs.json)。仅文档／证据变更不冒充重新编译。

| 检查 | 结果 | 范围和边界 |
| --- | --- | --- |
| SDK/API102/Compose | exit0 | 1010输入、55个AAR要求、80依赖、无重复类；非Gradle/APK/R8 |
| JDK17项目完整检查 | exit0 | 项目／预算／配置／guardrails及既有回归，非Android构建 |
| 胶囊安装器及共享管理器 | 32732断言，exit0 | 原48轮／3888绑定＋五档×玻璃两态240轮；shader复用、几何变化、后写Z、重装和容量／失败恢复 |
| 莫奈完整回归 | exit0 | 含编辑2930断言／11色／48轮、错误类型反对照、原地重绑／重挂／外围主题和原图库216断言；非真实像素 |
| 配置存储／备份 | exit0 | 外观2组各8例＋历史转换2例／群免打扰4例；生产新旧代码，平台替身 |
| 首页扩展关联图 | exit0 | 11消费者／121物理目标／80次全图重开，故障回滚；非实机全功能同开 |
| 首页／沉浸冷启动 | exit0 | 500／140断言；不唯一解释历史设备现象 |
| 统一选择UI | exit0 | 生产Activity／模型与静态布局规则；Compose绘制、触摸和Binder仍未实测 |
| 预算与最终输入身份 | exit0 | 真实生产定义计算，权重不是RAM；最终文档引用与差异另做静态检查 |

### 失败历史不抹除

- 旧生产选色负例exit1，初修2882断言、补错误类型反对照后最终2930断言，均保留实际日志；不能拿旧2882报告当最终版本。
- 早期胶囊JVM夹具曾重复elevation定义、漏Drawable.onBoundsChange及布局监听派发；其他失败为断言关闭后active、外部值恰好等于应用值等测试条件。修正夹具／触发，不放宽生产检查，最终生产与专项全部通过。
- `project-final.log` 曾被120秒工具超时取消，末尾KeyboardInterrupt，没有有效通过回执；`project-complete.log` 是300秒期限内完整成功重跑。
- 收尾读取曾因过宽find／du超时取消，临时预算Java输出脚本曾因字符串转义编译失败；不涉及生产代码，修正脚本后真实生产预算计算通过。历史诊断及失败日志保留固定备份，不能当成功或生产故障根因。

## 7. 交付与实机待验收

- 本轮源码及允许的本地编译／静态／JVM／新旧存储检查完成，不等于整项目全部验收。本轮新增阴影／玻璃与编辑选色尚无用户验收记录。
- 用户验证胶囊五档与玻璃独立开关、总关隐藏／保值、明暗／快速上下滚动、原生头像未读／点击／长按、重启／前后台、与首页文字／沉浸／扩展／悬浮及头像双向同开和各自关闭。
- 用户在莫奈开启时从聊天打开图片、长按编辑，核对全部原生颜色、选中环和实际笔迹，反复返回／再进入、切换日夜及关闭莫奈后原生编辑保持。无需助手操作手机或采集聊天内容。
- Android/R8、ART实际Hook、真实绘制／触摸、设备保留数据覆盖安装、同设备同宿主同刷新率关闭／单开／多开／启停及至少60分钟内存／线程队列／GC／CPU／帧耗时全部仍待验收；本轮不主动跟踪CI。
- 本地备份根 `/storage/emulated/0/1-Nice备份/capsule-glass-editor-20261207/` 保留原 `before/`、`resume-before/`，最终文件／基准／diff及本地逆向与完整验证归档另存。提交与远端同SHA／工作区回执存该目录；本记录自身不伪造最终提交SHA。
