> **后续观察器所有权变更**：本页9个转交／14通用峰值是原移植快照。2026-12-07将最多2个观察器改为HomeServices原所有者内的显式子台账：7个FeatureContext转交、最多2个子记录；失败清理未完成时保留原owner，不绕过2条上限。预算与图片缓存不变，最新计算和验证见[续修审查](../toolbar-recycle-20261206/REVIEW.md)。

# Nice 1.0.60（69）首页扩展审查

本轮固定清单为①参考逻辑与完整生效链核查、②独立移植及资源管理、③最终允许检查、④统一中文提交推送。①至③完成后为3/4；④须以实际提交、远端dev同哈希、干净工作区及提交输入复核闭环。新版实机验收0/1，Android/R8与长期性能待验收。

## 基准、范围与来源

Nice在`dev`，基准`53d7ce5da28a1c163a07bbf64dbac27a8b3ae2db`；接续时保留首页移植的全部未提交修改。只读参考pl/dev为`678d1bf887926c077eceacdd17f0989f3bd402dc`，参考工作区干净。22份参考输入的SHA256及不回显凭据的匹配结果见[source-provenance.json](source-provenance.json)。参考目录中的自定义布局文件只作审查输入，没有迁入Nice。

入口统一为「功能 → 美化功能 → 首页扩展」，功能ID为`home_extension`，总开关默认关闭，仅微信3180主进程生效。设置、搜索、已开启目录及返回路径同步接入。保留会话ListView原生Header、纵向卡片、日历／快捷联系人／媒体／天气／音乐业务；移除旧项目的配置、主题和页面依赖。当天三种动态效果重新绘制为霓彩流光、双轨彗星、星芒脉冲；页面使用Nice统一设置组件。

## 完整生效链

`HomeExtensionSettings → FeatureDefinitions → ConfigSchema → SettingsModel/ConfigStore → ConfigProvider通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → HomeExtensionFeature.install → HomeServices → HomeExtensionRuntime`。独立运行状态由既有HostRuntime状态链反馈，开关已写入与安装成功分别记录。

首页总开关变化使旧代失效、清理后重装；47项持久设置全部纳入统一备份。其他首页设置由`HomeServices.configure`实时应用，避免透明度、歌曲等编辑反复装卸Hook。联系人读取验证数据库对象身份；身份改变请求仅重装首页，不能清理其他功能账户状态。

微信内图片变换、歌曲、收藏、定位等编辑先更新本代兼容配置视图，再经首页专用串行writer调用Provider的`home-update`。Provider只接受首页已定义的键和值，在统一存储锁内合并最新配置并一次通知。失败批次保留、较新编辑优先，最多两次延迟重试，之后等待后续编辑触发；没有空闲重试循环。关闭取消尚未落盘的本代编辑。

## 真实目标、加载器与语义

微信声明来自保留DEX及SHA256：[host-3180-inventory.json](host-3180-inventory.json)。生产安装以实际Application加载器查找微信类，框架方法使用其真实声明类；运行时管理器按`Executable`和实际加载器身份占用。SDK与DEX清单共同验证声明，JVM替身不能证明ART拦截。

| 实际声明／完整签名 | 类型与阶段 | 安装及作用 |
| --- | --- | --- |
| `android.app.Activity.onResume():void` | 实例，成功后观察`after` | 复用现有物理观察，只接受本Application；首页恢复时检查挂载和内容 |
| `android.widget.ListView.setAdapter(android.widget.ListAdapter):void` | 实例，成功后观察`after` | 3180 ConversationListView没有自行声明setAdapter，必须使用继承的框架身份；仅对实际会话列表安排主线程挂载 |
| `com.tencent.mm.ui.conversation.ConversationListView.onAttachedToWindow():void` | 实例，成功后观察`after` | 延后到宿主初始化Header完成，要求列表已附着且已有adapter |
| 实际会话adapter声明的`getView(int,android.view.View,android.view.ViewGroup):android.view.View` | 实例，独占修改，最多2个实际声明 | 解开HeaderViewListAdapter后验证微信会话包、返回类型和非static／非abstract；仅当convertView含本功能Header时置空，随后宿主执行一次 |

会话adapter清单包含o2及实际子类、其他候选。生产动态选择实际adapter的声明，不预装候选并集。普通会话行的参数与返回保持，宿主异常由既有管理器原样传播；after只在宿主成功时通知。未找到、声明不符、安装冲突或容量拒绝均使本代回滚并报告失败。

Header最多2份，重复观察不重复挂载；adapter observer最多2份，只移除本功能订阅。`Activity.onResume`与插件、消息、媒体及手势等已有成功观察共享，未扩展修改共享白名单。动态getView仍按独占策略，跨modify／observe／after／scoped冲突明确拒绝。

## 三条关联链与组合选择

| 链路 | 核查与结论 |
| --- | --- |
| Hook调用链 | 框架Activity恢复为公共成功观察；会话列表挂载／行复用只针对首页自有Header，不替换聊天绑定、菜单或消息发送链。音乐与会话快捷联系人使用自己的回调，不消费其他功能事件 |
| 资源与预算 | 首页独立FeatureContext分区、宿主directory租约、专用有界I/O／搜索／writer及缓存；无直接原生Hook／自建线程池。旧资源未真正退出时保持计费，不能以重新开启绕过 |
| 共享业务状态 | 首页只读联系人数据库，通过统一配置锁与其他功能原子合并；附件备份复用媒体存储和ZIP合同，引用只认首页五槽；私人天气与音乐状态在本功能内，账号变化只请求本功能重装 |

关联组合使用原八消费者（艾特、防撤回、红包、收款、余额、插件、消息详情、快捷引用复读），加入N转发、筛子猜拳和一键强停，覆盖公共恢复／发送／菜单／所有权关系。正式首页回归为首页加11个关联消费者：已有图118个物理目标，首页增加两个ListView观察，Activity恢复已共享，合计120。该组合没有真实挂载Header，动态adapter修改另由首页Header专项验证，不能把120当作真实设备任意路径的固定总数。资料页与四媒体等未进入这个组合；项目配置、完整SDK／Compose编译和共享基础检查仍覆盖其源码，不能把本组合称为全功能实机兼容。

覆盖先后开启／关闭四种组合、80轮整图重开、原生句柄身份保留、两侧安装失败／恢复与清理零残留。一键强停另跑原有关联检查，保留118目标、真实生产菜单安装器及白色图标的本地行为证据。

## 预算、专用适配器与失败清理

首页`FeatureBudget(2,24,10,0,0,64,8MiB,1,3,0)`：最多2个独占修改、24通用句柄、10转交、64项／8MiB通用内存缓存、1个directory能力租约、3个after；通用taskSlots为0。一般资源经FeatureContext登记；额外线程／平台资源由首页专用适配器管理，不能把它们误报成通用taskSlots没有任务。

| 资源 | 正常及最大边界／关闭语义 |
| --- | --- |
| 通用句柄 | 3个after＋最多2修改；HomeHandler、HomeExecutor、HomeSearchExecutor、directory租约、HomePersistence、HomeServices共6转交；生命周期listener1、adapter observer最多2，转交峰值9/10、通用峰值14/24；两个BudgetCache分别作为ResourceScope清理项，scope总上限24 |
| I/O worker | 专用`SharedTasks(3,24,1)`，3工作线程、运行加排队24、只允许1个首页owner；取消后未退出任务继续计费，等待退出前不能创建下一代owner |
| 并行音乐搜索 | 专用`SharedTasks(2,4,1)`；最多2线程／4任务，由首页拥有并关闭 |
| 串行配置writer | 专用`SharedTasks(1,2,1)`；1线程／2任务，合并待写键最多64；关闭后不再接收新批次 |
| 主线程队列 | HomeHandler每代最多64回调，底层ResourceBudget总128／每owner128／owner1；KeyedCallbacks按键去重、实际退出后释放；独立清理handler仅保留一个本代待清理动作 |
| HTTP与定位 | 在途连接最多12，天气JSON最多256KiB、超时及取消检查；定位listener最多4，按identity保留manager所有权，注销失败使旧代进入清理并重试 |
| 内存缓存 | 头像／封面各32项和4MiB，FeatureContext汇总64项／8MiB；不是所有View、GIF／视频解码及MediaPlayer总内存上限 |
| 宿主附件磁盘 | 最多16文件／512MiB，单文件100MiB，当前5槽合计256MiB，最多32 reader；摘要验证后发布，在用文件有租约保护；替换后在worker回收，退出前不虚报reader已释放 |
| 其他缓存 | 天气cacheDir最多16条／512KiB；头像最多128个JPEG文件，网络体最多512KiB且采样至128；封面／静态背景及头像分别采样限制，仍需实测平台解码开销 |
| UI与帧 | 最多2个Header、8个对话框；三种日历、头像轨迹、音乐绘制由可见性驱动，离屏／隐藏／失焦／卸载停止帧。经典音乐仅播放且可见有焦点时每500ms采样；暂停悬浮歌词停止重复采样 |

关闭先失效，逐项隔离释放：断开连接、丢弃待配置、移除Header／订阅、停止播放器与悬浮歌词、移除主线程回调、注销定位、清空本代内存资源。Header移除、平台listener注销及定位注销失败均保留原所有权和失败状态，再次控制事件继续清理；旧代未清完不装新代。工作任务和读取租约须实际退出后`cleanupComplete`才完成。

## 附件备份与私人天气配置

47项持久键全部`BackupPolicy.INCLUDE`；联系人选择器的临时校验键不进入schema。五个附件槽（日历背景、首页照片视频、两音乐头像、律动播放器背景）采用`nice-media:<SHA256>.<extension>`，经现有PaymentMediaStore和PaymentBackupArchive真实ZIP导出／清除后恢复，含总开关、联系人和效果选项。旧schema迁移保持首页默认关闭。损坏、摘要不符、路径、容量、槽数量等拒绝和失败保留由附件及备份专项验证。

用户授权的天气HOST／API_KEY与参考匹配，仅记录布尔结果。源码中不保留凭据值：私密配置存入仓库Secret `NICE_WEATHER_CONFIGURATION`，可信dev/main构建时恢复为Git忽略的Java资源`runtime/src/main/resources/nice-weather.properties`；工作流结束清理。本地仅保留权限0600的私密输入，不暂存。代码在天气worker首次私有请求时有界读取一次；缺失／非法配置使用原公开备用数据源。PR构建不注入Secret。JVM以合成凭据验证隔离JAR资源加载、缺失与超限路径；Android打包、ART资源读取与真实服务账户／连通仍待验收。客户端包内配置不等于无法被提取，不能把Git中不含凭据解释为APK保密保证。

## 验证与边界

正式最终命令、返回码、日志和输入稳定性见[交付记录](DELIVERY.md)及[final/results.json](final/results.json)。使用完整生产core/runtime/script进行SDK/API102编译，再在明确Android／微信／原生Hook替身上运行生产安装器和管理器；SettingsModel及全部页面用真实Compose编译器检查。

首页专项还覆盖真实临时文件系统80次附件替换、播放租约／回收、摘要／取消／路径／容量／reader拒绝、关闭后的实际退出，天气数据／七日／备用规范化、歌词时间边界与歌曲循环随机、失败持久批次保留、20轮首页重开、三处观察安装失败、Header与定位／生命周期清理失败重试、播放器暂停与不可见不轮询。测试夹具扩展曾有受检异常编译错误和故障断言晚于恢复的时序错误，诊断记录保留在attempts，最终完整命令已复核；不把复用旧SDK的诊断当正式证据。

未运行Gradle、未构建本地APK、未操作手机，不跟踪CI。新版实机0/1；Android/R8、ART真实Hook、Header布局裁剪／触摸与adapter行为、真实数据库／权限／媒体解码、天气和音乐服务、前后台和至少60分钟同条件帧耗时／长帧／CPU／GC／内存／线程队列趋势均待验收。当前无实机量化数据，不承诺零掉帧或长期内存收益。

## 首页音乐：收藏与恢复播放重新取址（基线 `dev@63d554d0`）

**复现。** 收藏和上次播放既保存 `source` 和歌曲 ID，也保存播放地址。旧版 `HomeMusic.play` 只在地址为空时解析，非空旧地址会直接传给 `MediaPlayer.setDataSource`。使用合成的聚合网易云 ID `42`、已失效地址和同 ID 新地址，旧版实际生产类在 `next()` 路径失败（退出 1，`red.log`：`resolutions=0, released after error=true`）。新版同一用例取址 1 次，播放器收到新地址，成功开始后更新上次播放，收藏 JSON 原样保留。该对照证明客户端会复用旧地址，不能确定用户设备那次请求的状态码、链接寿命或网络状况。

**改动。** `HomeMusic.kt` 在收藏、上一首／下一首和恢复记录新建播放时，交给 `HomeMusicSources.kt` 按原音源与 ID 解析；普通 QQ 复用 `QQMusicClient.resolve` 按 MID 查询。保留原音质和身份校验，不用同名首项替换，不在解析失败时回退到旧链接。即时搜索已有地址、同播放器暂停／继续不重复取址。无 ID 的旧记录仍可使用原链接；有可解析 ID 的空地址记录可恢复。收藏格式、数量、备份、共享 QQ 客户端、设置和 Hook 均未变。

**生命周期与预算。** `home_extension` 仍由微信主进程原生 ListView Header 进入，3180、3220 的 `DIRECTORY`／`HOME_EXTENSION` 准入未变。修复前后均为 `FeatureBudget(2,24,10,0,0,64,8 MiB,1,3,0)`。新增取址发生在选择歌曲时，不在绘制、滚动或轮询时执行。只保留一个最新请求标识，相同在途选择合并；过时结果不提交，已发出的 I/O 在实际退出前仍占用原资源。复用首页 3 线程／24 在途及排队任务、最多 12 个受管 HTTP 连接、每代 64 个主线程回调；聚合搜索仍为 2 线程／4 任务。无新增线程、缓存、定时轮询或额度扩张。

**验证。** JDK 17.0.19，以下各项最终退出码均为 0。`d` 为本次本地临时目录 `/tmp/nice-music-jOgakB`，复跑使用新临时目录；`annotations` 为本机依赖缓存的 `annotations-13.0.jar`。日志名用于本地定位，未提交临时编译产物。

| 命令 | 结果与本地记录 |
| --- | --- |
| `NICE_SDK_OUTPUT=$d/sdk-new python3 scripts/check_payment_page_sdk.py` | SDK 37、API 102、Kotlin、Compose 全量生产编译，1,141 个输入，`sdk-new.log`；随后 `load_sdk` 对照当前生产输入一致。 |
| `NICE_HOME_SDK=$d/sdk-new NICE_HOME_WORK=$d/extended2 python3 scripts/check_home_extension.py` | `new.log` 为原始复现用例转绿，`extended2.log` 为扩展回归；首页与 11 个关联消费者、121 个物理目标双向启停，80 轮整图重开，含安装回滚和清理重试。 |
| `JAVA_TOOL_OPTIONS="-Xbootclasspath/a:$annotations" python3 scripts/check_home_profiles.py --sdk $d/sdk-new --work $d/profiles2` | `profiles2.log`：3180／3220 各 80 轮双所有者启停，合计 4,874 断言，含账户／配置变化、失败恢复。 |
| `python3 scripts/check_project.py`、`python3 scripts/check_home_foreground.py`、`python3 scripts/check_payment_restore_runtime.py` | `project.log`、`foreground.log`、`restore.log`：项目守卫、首页前景 140 项及配置存储／备份回归。 |
| `NICE_SWIPE_SDK=$d/sdk-new/runtime NICE_SWIPE_INPUTS=$d/sdk-new/report/inputs.json NICE_SWIPE_WORK=$d/swipe python3 scripts/check_swipe_quote.py` | `swipe2.log`：共享测试夹具及 3180 滑动引用关联回归。 |

`check_home_extension.py` 在独立 JVM 中运行 `scripts/fixtures/home-music/`，仅替换平台音频和网络等外部环境，使用实际播放器业务、原解析器和任务管理器。覆盖普通 QQ、聚合 QQ、网易云、聚合网易云、酷我、咪咕，空地址与无 ID 兼容，错误后重试、单曲循环、音质换流保留进度、MID 不符与准备失败、A→B→A 乱序、旧播放器回调、定时停止、音乐关闭重开、24 任务和 64 回调到限拒绝后重试；20 个测试播放器全部释放。

首次检查阻塞与处理：`base.log` 为共享夹具重复声明 `PackageInfo.versionName`，改为缺失时补充；`extended.log` 的开关测试漏发宿主配置通知，按 `HostRuntime` 补 `HomeServices.configure` 并断言开关落地；`swipe.log` 为 3180 测试误编入依赖 3220 声明的 `ChatBinding8080Checks`，按既有分档方式隔离，原执行套件未删；`profiles.log` 缺少注解依赖，复跑仅向该命令提供本机 13.0 包。以上均非音乐故障的生产根因。

**待验收。** 未跑 Gradle、未构建本地 APK、未操作微信或访问真实收藏。Android/R8、ART、实际音源和解码、长时间播放与至少 60 分钟同条件帧耗时／CPU／GC／内存仍待验证。实机重点：保留原收藏，隔时及重启微信后直接播放，快速切歌并在取址时关闭音乐；歌曲下架、服务不可用或无 ID 的旧链接失效仍可能无法播放。
