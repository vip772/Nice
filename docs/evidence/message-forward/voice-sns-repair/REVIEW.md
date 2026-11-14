# Nice 1.0.54（63）收藏语音试听与朋友圈异步发布页审查

基准为 `dev / 01d6e1cab737df070083e58c57a57f1c57479430`（1.0.53／62）。恢复时保留全部历史未提交语音、下载器和新编辑器文件；`git diff --check` 通过。pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 仅作只读参考，未修改旧仓库。用户要求两项统一交付，补充验收目标为朋友圈多图／视频像文字一样秒显。

本轮①收藏语音试听和②朋友圈媒体异步发布页的生产接入、允许的本地检查已完成2/2；统一中文提交、推送、远端同哈希和干净工作区满足后计源码交付2/2。新版实机0/2，以下本地结果不能换算实机通过。页面先打开已由生产链路及阻塞媒体夹具验证，媒体全部出现和真实点击至首屏时间仍无设备数据。

## ① 收藏语音试听

聊天「＋ → 收藏」点选语音进入 Nice 主题确认页，接入预览／重新加载、播放／暂停、进度拖动、前后5秒、发送和取消。收件人继续只使用原生选择页当前 Intent；其他收藏和聊天类型保持各自通道。语音准备经原有 `FavoriteVoiceSend` 在工作线程读取抽象收藏存储、必要时发起一次原生下载并使用毫秒时长；试听与发送共用同一个有界操作所有者，busy期间拒绝重复动作。

`ForwardVoices.preview` 在宿主worker判断格式、必要时转码，向Nice传只读 `ParcelFileDescriptor`，不传微信私有路径。Nice播放器的设置数据源由1线程＋1排队槽的跨窗口有界执行器完成，准备使用 `prepareAsync`；仅播放且可见时每250ms更新进度，10秒准备超时。页面后台暂停，取消／退出清理播放器、FD、回调与旧revision。已打开的只读描述符可跨临时文件unlink继续持有；实际Binder复制、平台解码和源读取生命周期必须实机确认。

专项验证覆盖缓存／未缓存、下载提示、重新加载、发送、取消／关闭、旧revision／动作拒绝、描述符释放与不合作下载实际退出计费。未新增语音Hook。真实声音、拖动手感、音频格式、当前好友／群聊送达尚无本版用户确认。

## ② 朋友圈多图与视频

调查及修复依据如下。

| 旧链路问题 | 生产改动与依据 |
| --- | --- |
| `prepareSnsForward` 等所有媒体准备完才启动发布页；原生图片／视频分别最长先等60／90秒，再尝试HTTP | 仅朋友圈自身「转发到朋友圈」的图片／视频入口改为 `SnsForwardEditor.open` 同步启动原生页；`onActivityResumed` 后提交worker，媒体完成在同一页刷新；文字直接走原发布页入口 |
| `jp4` 把q当缩略图，并试图从整数n读取URL | 精确读取g完整媒体URL、i缩略图URL；保留实体解码。真实字段类型及宿主媒体使用依据已复核；n明确为int，不能用于URL |
| 视频传入时间线Id而非本地数据库Id | 以无符号时间线数字查询 `p4.Jj → f2.L1(long) → SnsInfo.getLocalid()`，本地路径及原生下载接收真实snsLocalId |
| `j7.o` 方法存在时跳过独立的 `j7.p` 缓存路径 | 两类路径均查；单个VFS候选失败不能跳过下一候选；只调用只读路径方法，不调用会改库／删记录的方法 |
| 原生图片下载Boolean返回被忽略 | 使用 `n0.d` 的真实Boolean；仅实际接受请求时等待本地文件。timeline场景来自真实r7单例 |
| 多图逐张同步准备；单连接下载器不能安全并行 | 1个跨代准备批次、最多2个worker lane，按原始索引输出最多9图；HTTP最多2个在途请求，单请求60秒截止、8秒连接／读取超时、有限重定向与字节限制 |
| 取消仅置标志，连接阻塞；断连可能阻塞主线程 | token精确取消，断连移至1线程／2任务专用清理适配器；UI线程不执行HTTP断连。请求／worker实际退出前保留预算，迟到结果不写入新页面 |
| 每个完成的小图片仍按32MiB最大值占额，九图必然超过256MiB | `ForwardDisk.Temporary.keep` 在worker取实际文件大小，在同一个预算监视器内将写入峰值预约转成真实字节计费；总256MiB、每文件最大值及所有handoff边界均保留，不扩大额度 |

原生发布页 `F7(Bundle)` 的真实方法体为resetWidget，先结束旧媒体widget再调用initData／attachWidget；只调用该媒体更新入口，不重启Activity。`L7()` 根据当前widget更新发表菜单。初期草稿误将 `s7()` 视作发表入口，真实方法体是exitAndSave，最终代码没有Hook它；已改为真实 `SnsUploadUI$10.onMenuItemClick(MenuItem):boolean`，只拦截带本次事务token且未ready的原生页。`L7()` 宿主照常执行一次，随后仅对该未ready事务禁用菜单，防止文本变化重新启用。其他原生朋友圈页面不短路。媒体就绪后恢复原生提交；用户文字、可见范围、位置及@组件保留在原页，真实视觉行为仍待设备确认。

加载失败保留当前页可重试；退出销毁使任务取消，禁止迟到结果更新下一事务。功能关闭时未完成页退出，ready页继续使用其原生媒体。文件handoff在刷新widget前原子获取；原生刷新中途失败后仍保留已handoff文件到Activity销毁，防止原生组件异步读取已删除文件。临时失败文件后台清理，无主线程文件访问。

“秒显”的本地可证明范围是入口不再串行等待媒体下载／解码。未缓存媒体仍须下载并校验后才显示，本实现没有伪造完整媒体、未使用封面替代视频，不能承诺弱网／无缓存时媒体全部立即显示。首屏／首图／全部媒体的真实时延应分别记录，本轮无这些实机数值。好友、群发、标签和系统分享仍在收到完整媒体后才继续原有发送流程。

## 生效链、Hook兼容与资源

功能ID仍为 `message_forward`；四独立默认关闭开关、统一配置与INCLUDE备份均不变。本轮新增Hook仅在 `SNS_ENABLED` 生效：`FeatureRegistry → MessageForwardFeature → MessageForwardInstaller → MessageForwardHooker.install → SnsForwardEditor.install`。包名、3180版本、主进程与Application实际ClassLoader沿原安装器核对；精确目标或字段缺失时安装失败并按FeatureContext回滚。运行依赖完整的文件、原生widget、媒体路径、下载与FD链路，不能以Nice页面可见代替生效。

| 新增目标 | 语义与所有权 |
| --- | --- |
| `Lcom/tencent/mm/plugin/sns/ui/SnsUploadUI$10;->onMenuItemClick(Landroid/view/MenuItem;)Z` | `context.modify` 独占；字段e精确绑定原生页；仅本事务未ready短路true，其他调用保持参数、结果与异常、宿主一次 |
| `Lcom/tencent/mm/plugin/sns/ui/SnsUploadUI;->L7()V` | `context.modify` 独占；先proceed一次，成功后仅本事务未ready禁用发表；宿主异常保持向上传播 |

`F7`、`enableOptionMenu`、存储／媒体方法均为直接调用，不计为新增Hook。声明依据见 [18项真实合同](native-contract.json) 和 [方法体片段与来源哈希](native-bodies.txt)及[URL构造／下载字段赋值](native-url-bodies.txt)。只读DEX核对12方法＋6字段全部通过；不将签名正确当作ART行为证明。

已跨modify／after／observe／scoped和共享管理入口检索新增目标，生产中没有其他固定所有者。同目标被任意可信脚本主动修改时，仍由原有独占策略拒绝和回滚，不覆盖脚本或拓宽共享白名单。原聊天菜单与脚本插件、转发完成与右划复读继续使用既有3条精确共享语义。

间接依赖包含N转发四入口、消息详情／艾特／防撤回行绑定、右划复读的转发完成、脚本菜单，以及支付／余额的共享资源图。文件预算收缩覆盖其所有直接使用者：转发文字／图片／视频／语音、实况、编辑器、系统分享与回滚。组合回归使用真实管理器与生产安装器：四入口29个物理目标，相关九功能115目标，双向启停／独立关闭／无关配置稳定／80次全图重开、29处安装失败和反向失败回滚通过。平台和宿主方法体为明确JVM替身，真实Hook独立性与流畅度仍待实机。

FeatureBudget仍为 `(24,64,24,0,4,16,4MiB,2,4,0)`，未扩全局额度／共享白名单。最终安装实测独占修改23/24、共享3/3、转交句柄17/24、通用句柄46/64；已激活语音试听样本18/24，不能外推所有组合峰值。

专用适配器通过FeatureContext转交并声明独立上限：

- 编辑器最多1个事务／跨代1个预约，最多1个交付及1个清理Runnable，页面与遮罩仅弱引用；关闭派发失败保留清理所有权供控制事件重试。
- SNS准备最多1个跨代批次，2线程／2队列的SharedTasks、每个owner最多2任务；取消运行中任务实际退出前继续计费。无业务时线程15秒空闲退出，原生回退轮询只在活动准备期间存在。
- HTTP跨代最多2请求，1线程／2队列的SharedTasks执行断连，每owner最多2断连任务；有限关闭重试及DeferredCleanup，空闲15秒退出。
- ForwardDisk沿用1线程清理、每代32文件／每kind18、总256MiB，32交接引用和64retain引用；完成文件按真实字节计费，写入仍按最大值预约。单图32MiB、视频100MiB，超限明确失败。
- Nice语音源1线程／1队列、10秒空闲退出，单个窗口1播放器；只读FD与下载操作关闭边界独立。

无新增持久配置；反射新增目标是宿主类，不是需按Nice混淆名查找的本地类，未引入额外R8反射入口。当前保留规则继续覆盖运行时诊断名及原生音频codec；真正Android/R8执行未进行。

## 最终检查及证据

[最终五组结果](final/results.json)全部退出0：

| 命令 | 本地覆盖 |
| --- | --- |
| `python3 scripts/check_forward.py` | 生产SDK36／API102编译、13套JVM专项：语音、SNS菜单／编辑器、真实loopback HTTP、共享菜单、文件／关闭、关联安装图与故障回滚 |
| `python3 scripts/check_payment_page_sdk.py` | 全部设置／转发页面及运行时的SDK／Compose定向编译 |
| `python3 scripts/check_project.py` | 核心框架／配置／生命周期／目录边界及XML静态检查 |
| `python3 scripts/check_forward_provider.py` | Provider SDK及权限／发布／撤销JVM回归 |
| `python3 scripts/check_forward_avatar.py` | 头像缓存／有界任务／取消与迟到结果回归 |

885个生产／验证输入在 [前快照](final/inputs-before.json) 与 [后快照](final/inputs-after.json) SHA256完全一致，见 [稳定性](final/input-stability.json)。真实loopback服务器测试HttpURLConnection并行2请求／第三请求拒绝、精确取消不影响其他请求、重定向、字节上限、已取消／关闭拒绝和额度恢复；不代表Android网络或微信CDN已经测通。

开发中的 `initial-voice-forward.log`、`voice-forward.log`、`sns-initial/second/third.log` 等失败日志保留，只作为历史定位，不计最终成功。`sns-fourth.log` 是中间通过快照，最终追加HTTP异步清理、所有权及独立候选隔离后以 `final/` 为准。`final-before-constructor-order/` 保留前一轮五组通过记录；最后审查将准备worker的创建移到所有可能抛错的精确宿主声明和受管Handler之后，防止构造失败遗留未转交owner，重新固定输入完整验证后以 `final/` 为准。`final-before-deferred-wait/` 保留第二轮固定输入结果：Compose／project／Provider／avatar退出0，forward业务专项和HTTP通过后，关联全图重开在旧图swipe_quote状态断言失败。旧组合夹具只在通用任务池空闲后固定做3次2ms控制事件，SwipeFiles另有清理executor、SwipeQuoteRuntime有主线程DeferredCleanup，通用池空闲不代表全部关闭完成。修正仅限ForwardCombinationChecks：按真实registry声明状态、空错误集合与8秒截止等待／重试控制事件，不清错、不放宽状态或修改swipe生产逻辑。修正后定向组合80次重开／反向失败通过，日志见[有界等待复核](deferred-combination.log)；新输入再次完整五组验证以final为准。早期草稿或中间日志不能证明新版已实机成功。

## 实机验收边界

本轮未运行Gradle、构建APK、操作手机或跟踪CI。Android/R8、ART、Binder真实FD复制、MediaPlayer／codec、微信CDN下载、原生刷新／取消／真实发送／发表／视频播放均待验收。至少60分钟同条件内存趋势、线程／队列／FD、关闭后的释放、首页及聊天滚动帧耗时／长帧／CPU／GC仍无设备数据，不给出量化速度／内存收益或零卡顿承诺。

新版实机清单保持0/2：①缓存及未缓存收藏语音试听／暂停拖动／±5秒／重载／取消与好友群聊发送；②朋友圈文字、1图、9图与视频在有缓存／无缓存／弱网下首屏、媒体出现、编辑保留、加载中退出、失败重试、关闭／重开和原生发表。所有内容准备完成后再统一由用户实机验收。
