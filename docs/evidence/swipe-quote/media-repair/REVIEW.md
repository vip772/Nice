# Nice 1.0.52（61）右划复读媒体修复审查

## 基准与用户反馈

- Nice：`/root/Nice`、`dev`，基准 `78f939807204e8d37eccc757720503ab5f23c350`。继续时已核对真实 HEAD、工作区、历史差异、项目规范、进度文档、证据及当前生产源码；保留本轮全部未提交修改和测试。
- 只读参考 pl/dev：`678d1bf887926c077eceacdd17f0989f3bd402dc`，工作区干净。微信 8.0.78 / 3180、主进程 `com.tencent.mm`；加载器仍取注入 Application 的实际 ClassLoader。
- 用户确认 Nice 1.0.51 的 N转发四项修复验收成功，见[确认范围](../../message-forward/voice-picker/USER_ACCEPTANCE.md)。随后明确右划复读“文字图片可以，视频没有反应，语音显示不支持”。本轮修复视频和语音，保留文字／图片行为；新版视频／语音实机 0/2。
- 固定源码交付清单：①定位与宿主依据；②生产修复与资源边界；③最终允许检查与证据；④统一中文提交、推送及远端核对。第④项以真实 Git 结果闭环，不能以文档提前计完成。

## 已核实的失败条件与修复

视频原来将 `message.imagePath` 经 `SwipeVideos` 解析、物化成可读视频路径，再写入 `Retr_File_Name`。微信 `MsgRetransmitUI.onCreate(Bundle)` 从该字段取值写入实例 `g`；`processVideoTransfer` 路径随后执行 `s61.d3.h(g)` 查原始视频记录，按记录 `r/n` 再查消息。记录为空会输出 `processVideoTransfer info is null,fileName:%s` 并 `finish()`。原生另有 CDN 检查失败的“check exist fail! download video before retransmit”分支，该日志本身不能当成记录查询为空的证据。

1.0.52 保留 `message.imagePath.trim()` 原始视频记录标识，类型43映射 `Retr_Msg_Type=1`、类型62映射11，保留本地消息 ID、原会话及视频长度。删除只服务这条错误路径的 `SwipeVideos`，不再为视频重复解析／复制文件。Activity 启动被拒绝时显示“复读启动失败，请重试”。图片继续解析可读路径；文字、引用和支付排除规则保留。

语音原来仅通过 `pv.p0.ej(ou5.x,String,boolean)` 按文件名取旧路径，并在 Nice worker 上构造 `v61.o(String,int)`／`v61.o(String,boolean)`。已核对原生 `wb0.b.Dj(e9,String,boolean)`：新版路径依据原始消息业务身份解析，保留旧路径兼容；`v61.o` 的 boolean 构造委派 int 构造，后者创建 `e4(d4,boolean)`，继承的 `q3()` 读取当前 Looper／微信 serial，两者均空时抛出 `looper and serial is null!`。普通 Nice worker 不具备该宿主消息循环，因此旧构造路径失败。

1.0.52 先传入消息行解析出的原生 `e9` 对象调用 `Dj(...,false)`，只接受长度1至4096且存在、可读的普通文件；解析失败或不可读时回退旧 `ej`。语音记录登记、复制、编解码、finish及 `PaymentNetwork.send` 留在 worker，仅上传请求构造进入本功能同一代 `SwipeResources` 管理的主线程回调。反射声明及缺失失败保持安装期校验；调用失败进入原有错误阶段和回滚流程。

[精确合同核对](host-3180-contracts.json)记录8条真实方法声明、访问属性、DEX SHA256、code offset及定时器父类；[核对脚本](host-3180-audit.py)只读取 DEX，不加载或执行微信代码。方法体人工核查依据及摘录另存 `native-body-review.json`。静态原生依据与替身行为回归共同约束修复，不把本地结论视为实机发送成功。

## 完整生效链及兼容

`SwipeQuoteSettings → FeatureDefinitions／统一配置 → HostRuntime → FeatureRegistry → RuntimeFeatures → SwipeQuoteFeature → SwipeQuoteInstaller` 不变。开关仍独立、默认关闭并 INCLUDE 备份；安装仍在 worker 核查包名、版本、账号、加载器、声明、预算与宿主域。

右划指纹确认后，worker 读取本地消息并结合行绑定弱引用的原生消息，过滤红包／转账，引用走原引用发送；语音优先走本轮直接上传链；其他类型组装原生 Intent。发送与结果应用前校验功能代际、账号和当前会话；双击门闩最多允许一条复读准备。未新增配置、UI 路由、Hook、共享白名单或额度。

- `swipe_quote` 的既有8个右划物理目标及成功后行为保持。`SharedChatBindings` full-bind 仍是详情外层／swipe中层／艾特内层；`SharedForwardTargets` 的转发完成精确目标继续由 `message_forward`／`swipe_quote` 按既定顺序共享，宿主至多一次，普通转发及宿主异常保持原语义。
- 直接调用 `Dj` 与上传构造未安装 Hook。N转发使用自己的生产 `ForwardVoices`、文件所有者、主线程 owner和任务，不借用本轮 `SwipeResources`；本次只把其已有语音声明与 Looper 约束放到上游共用测试夹具，删除下游重复注入，必须复跑 N转发全部现有专项。
- 共享预算仍由 `FeatureContext` 隔离分区；无数据库观察、支付消费或其他功能状态写入。新语音记录仅按本次登记名字回滚，并要求原始账号，旧原消息和视频文件不删除。
- 关联验证选择消息详情、艾特、防撤回的行绑定消费者，以及共用转发完成目标的 N转发及其现有九功能安装图；理由分别为同目标、同资源／宿主域和消息生成依赖。没有对图外任意脚本副作用或全项目业务作兼容承诺；app侧独立头像加载器、联系人SQL／Provider专项本轮未改且未重跑，沿用1.0.51原证据。

## 所有权、线程及拒绝边界

`SwipeHost` 持有且安装器／运行时共用同一个 `SwipeResources`，构造即登记 `FeatureContext`；避免语音另起回调所有者。主线程callback预留总16、同功能8，预算最多2种owner；UI cleanup总4、同功能2、最多2种owner，同功能跨代共用预算而非各代重新取得上限。新增固定 key `swipe-voice-upload`，仍受 `KeyedCallbacks` 预算与关闭门控。`cleanupComplete()` 同时检查主线程待执行／运行中回调与 UI cleanup，而非只看 cleanup 队列。

worker 使用 `FutureTask.get(3,SECONDS)` 有界等待；主线程无等待、复制、编解码或网络。队列拒绝、超时、中断、关闭使任务返回失败并取消未运行构造；迟到 callback 不发送。已经运行的构造只有定时器与字段初始化，不访问临时文件、不提交网络；执行期间仍占 callback预算，实际退出后归还。随后 worker 再检验代际／会话／账号才提交网络。

语音转换全局及同功能最多1个；业务任务仍走 Nice 两线程共享池，本功能最多2个执行／排队，复读准备门闩最多1个。文件每代最多8个、每类最多4个，预留总128MiB，语音转换10MiB、图片32MiB。文件所有者原视频100MiB合同保持，但本版视频路径不申请复制文件。最多4条语音回滚 owner，清理单线程／队列4／每代2在途；无新增线程、轮询或无限重试。

新记录在创建前登记回滚，上传队列接受才提交；finish、上传、请求构造或账号／会话失效则后台删除。宿主删除或平台解注册失败继续保留 owner、额度和显式重试能力；账号变化拒绝跨账号清理，原账号恢复后重试。关闭先使代际失效，逐项隔离清理；旧代在途工作未退出时不虚报资源归还。

## 验证证据与实机边界

基线生产代码来自 `78f9398`，新增回归在修复前分别复现：视频token被换成可读路径、语音构造缺少Looper、原消息新版路径未被使用。见 `baseline-video.log`、`baseline-voice-looper.log`、`baseline-voice-path.log` 与 `baseline-results.json`。`fixture-compile-attempt/` 单独保留最初缺少 `e9.field_imgPath` 的测试编译失败；该轮未运行行为用例，不能作为生产缺陷或修复通过证据。基线编译日志包含先前套件失败，必须与三个针对性用例区分。

开发回归 `development-swipe.json` 退出0。最终以[四组结果](final/results.json)、[前快照](final/inputs-before.json)、[后快照](final/inputs-after.json)为准；四组分别是：

1. `scripts/check_swipe_quote.py`：生产 Kotlin／Java SDK/API102 编译及真实安装器、共享绑定、左右划、指纹、文字／引用、图片、两种视频类型完整复读至Intent、语音原消息路径至请求构造／网络、60,000ms／460,000byte阈值、旧路径回退、队列拒绝／超时／中断／关闭迟到回调、账号隔离、失败回滚及重试。
2. `scripts/check_forward.py`：共享夹具的全部直接消费者；N转发语音、弹窗／联系人及头像字节分页相关已有路径、21物理目标、九功能107目标、双向启停、80次整图重开及失败回滚。
3. `scripts/check_project.py`：项目／架构守卫、资源／配置／备份／目录与相关原有纯Java／定向检查。
4. `host-3180-audit.py`：本轮媒体链8条精确宿主声明、静态／实例标志及Looper定时器父类；不执行宿主方法体。

Android调度／窗口／触摸几何、宿主数据库／语音请求及网络方法体、JNI编解码均为明确JVM替身；原生签名来自真实3180 DEX。此轮无Compose页面变更。未运行Gradle、构建APK/R8、操作手机或追踪CI。

源码交付与本地验证完成后仍需用户统一复测1.0.52：视频复读可实际发送和播放；语音复读可实际发送、播放且时长正确；同时抽查文字／图片。新版视频／语音实机0/2；Android/R8、ART／宿主异步文件读取、长期内存、线程队列和同条件滚动性能均未测，不宣称全项目兼容或内存收益。Git交付见[交付核对](DELIVERY.md)。