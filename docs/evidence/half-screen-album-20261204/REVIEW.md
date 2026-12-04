# 半屏相册与分类数量接入审查

## 现场与范围

- 基准：`dev@6a60ea9c8765f95f61057762187650544ec7d10d`；接续时全部功能代码、测试及夹具均为未暂存修改，完整保留。原始工作区备份位于 `/storage/emulated/0/1-Nice备份/half-album-final-20261204/`，不改动 pl 仓库。
- 目标：独立「聊天功能 → 半屏相册」，Nice 设置主题、搜索／已开启目录、备份恢复，以及六个分类的真实功能数。不改其他功能业务，不扩展为第二套选择／发送流程。
- 最新授权：全部完成后统一中文提交推送。保留 `1.0.137（146）`，不 Gradle／APK、不操作微信、不跟踪 CI。Git 闭环以固定备份目录 `git-close.json` 的实际提交、远端和工作区核验为准。
- 本轮最后接续重点：补齐现代选择器切换旧相册时的原生回调登记，并在**最新源码**上重新完成编译和回归；不复用补丁之前的通过结果冒充最新证据。

## 完整生效链与界面

`half_screen_album.enabled`（默认 false／INCLUDE）→ `SettingsModel`／统一配置与宿主通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 的真实 `HalfScreenAlbumFeature` → 工作线程安装 `HalfScreenAlbumRuntime`。仅支持主进程、versionCode 3180，并核对包名与 versionName 8.0.78；宿主使用 `Application.getClassLoader()`，无额外权限、账号数据库、网络或 DEX 扫描要求。宿主签名缺失时安装失败并回滚，不注册假成功。

- 设置页复用 `MaterialTheme`、`PaymentSwitchRow` 和现有 Page；路由由 `FeatureScreens` 执行，返回聊天分类。没有新的选择控件、第三层页面或说明段落。
- 半屏开关和目录仅一份定义，搜索／开启目录沿统一目录读取；配置本地格式、备份格式及旧配置缺项迁移均走现有 codec。
- 新增 `FeatureCategory` 显式元数据；生产定义全部归类，`FeatureCatalog` 初始化时生成不可变计数。兼容既有测试用构造器，但正式目录缺分类明确拒绝；不从关键词猜分类。
- 六按钮数量19／12／6／3／4／6；独立插件1，共51。分组页不计、多开关功能不重复计数，开关状态不改变分类总数。旧目录50项和旧二参数分类源码守卫已按新增定义调整，没有删减真实路由检查。

## 宿主证据与五个精确修改目标

分析输入为本机提供的微信 `8.0.78（3180）` APK，路径 `/storage/emulated/0/1A-Nice修复日志/微信8078.apk`。先前 DexSQL 定位、JADX 上下文和关键 Smali 核对记录留在本机 `/tmp/nice-half-album/`；本轮又通过 DexSQL 精确 decode 核对 `hm.w0(String)` 及 `v83.b.a(String)`。曾有 query 工具输出 schema 不匹配失败，不将失败查询计为证据；不提交 APK／整份反编译源码。

所有目标均由本代 `FeatureContext.modify` 独占管理，在安装工作线程解析反射声明，不在调用中查类／扫描方法：

| 声明类与完整签名 | 静态／实例 | 修改语义 |
| --- | --- | --- |
| `com.tencent.mm.ui.chatting.v4.c(int):void` | 实例 | 仅 `1` 的同步附件相册作用域，嵌套恢复，finally 移除 ThreadLocal |
| `com.tencent.mm.ui.chatting.k4.Y(boolean,int,int,int,int,String,String,android.content.Intent):void` | 实例 | 同一作用域且有 talker 才复制 Intent／加私有标记，补必要原生登记后选旧相册 |
| `hc5.l.j(android.content.Context,String,String,android.content.Intent,android.os.Bundle):void` | 静态 | 仅已标记 gallery/AlbumPreviewUI 改为原生半屏 Activity |
| `hc5.l.p(androidx.fragment.app.Fragment,String,String,android.content.Intent,int):void` | 静态 | 同上，保留原始 requestCode |
| `com.tencent.mm.ui.halfscreen.MMHalfScreenDialogFragment.C0():int` | 实例 | 仅已标记 Dialog 返回 `max(1,K0()/2-navigation)`，其他 Dialog 调原方法 |

### 现代／旧选择器回调差异（本轮已补齐）

- `v4.c(1)` 的无 activity-result 路径生成 `album_query_session_id`；仅旧选择器分支调用 `hm.w0(session)`。`k4.Y(false, …)` 直接走 `l7.g`，不会自动补登记；现代分支则使用另一套 `gw3.z` 回调。
- `hm.w0` 将 `WeakReference(this)` 登记到 `v83.b.b:HashMap`；`v83.b.a(String)` 是原生移除方法。模块不建立第二张 session 表，不保留会话／发送组件／Activity，不接管原生发送与解绑。
- 新补丁仅在原现代选择器且 request 为 `-1` 时，通过 `k4.j:gk5.d` → `gk5.d.c:chatting.manager.c` → `a(ak5.x1.class):eo.e` 获取原发送组件，调用 `hm.w0` 登记**原 session**。旧选择器和 `startActivityForResult` 不重复登记；空会话或登记异常保留原路径，错误每代最多一次；登记后再次检查本代有效性。
- 该缺口由实际 DEX／JADX／Smali证实，并非实机故障唯一根因报告。当前尚无本功能真实发送验收。

### 半屏包装与结果边界

复制原 extras 到 `tp5.a.d`，设置 `t(AlbumPreviewUI)`、`z(requestCode)`、`w(1)`，经 `rp5.e.a(Bundle,tp5.a)` 打包至 `INTENT_KEY_HALFSCREEN_BUNDLE`；外壳使用 `HalfScreenTransparentActivity`，`KEY_VAS_START_MODE=0`。原 session、媒体参数、收发方和引用扩展不丢失。包装准备失败保留未包装旧相册；真正启动抛错原样传播且不重试，避免重复启动。

静态结果链核查到 `rp5.n0.invoke()` → `VASActivity.applyActivityResult()`／`it5.a` → 透明 Activity.finish 的 `setResult`，及 VAS Fragment 的结果转交。**本地只验证参数和模块分发，不模拟或宣称真实 Activity-result、取消、预览转场及发送成功**；原生弱回调表在真实取消／退出路径上的最终解绑同样待实机核验。

## 资源预算（准入声明，非 RAM 实测）

以当前生产 `FeatureDefinitions`／`FeatureResourcePlan` 实际加载计算；原申报为移除本次新定义后的相同集合。未修改全局上限、共享分区或通用冲突白名单。

| 类别 | 原申报 | 本功能增量 | 当前申报 | 全局上限 |
| --- | ---: | ---: | ---: | ---: |
| 独占修改目标 | 448 | 5 | 453 | 4096 |
| 通用句柄 | 1206 | 5 | 1211 | 8192 |
| 转交 owned 句柄 | 475 | 0 | 475 | 8192 |
| observe | 32 | 0 | 32 | 4096 |
| 任务槽 | 142 | 0 | 142 | 2048 |
| 缓存条数 | 22455 | 0 | 22455 | 65536 |
| 缓存权重 B | 659456000 | 0 | 659456000 | 659488768 |
| 能力租约 | 59 | 0 | 59 | 1024 |
| after | 242 | 0 | 242 | 1024 |
| scoped | 6 | 0 | 6 | 1024 |

- 单功能 `FeatureBudget(5,5,0,0,0,0,0,0,0,0)`，会话资源上限5。五目标恰好安装；额外第六目标占用时拒绝并回滚本次安装。缓存余32768 B（32 KiB），无需扩容，不缩减现有功能能力。
- 以上修改／句柄为功能声明之和，不冒充所有共享适配器物理 Hook 的进程实测总数。新增实际五个独占物理 Hook；与自动原图／自动合并任一同开为七个。
- 五个回调持有本代元数据、一个 AtomicBoolean 和同步 ThreadLocal；不保留 View／Activity／Intent。每次成功包装分配一份原 Intent 副本、一个外壳 Intent、两份显式 Bundle 及一个原生 tp5.a（宿主打包内部开销另按原生实现）；无消息正文处理、界面树扫描、解码、文件／网络 I/O、后台线程、任务、定时器或轮询。
- 通用启动 Hook 非目标只做类型／标记判断，非相册入口立即透传；Dialog 仅原生布局询问时计算高度，无自行请求布局。滚动帧与60分钟数据未采集，不宣称零卡顿或内存收益。
- 关闭先失效旧代并逐项解绑；解绑失败保留目标／句柄计费和重开门控，后续控制事件重试。ThreadLocal 在当前同步调用 finally 清理；在途的微信原生相册／发送仍由微信负责，不因开关关闭清除他人业务状态。

## 关联功能与独立性

源码目标搜索未发现其他现行功能直接登记上述五目标；同时核查 modify／after／observe／scoped 管理入口及媒体调用链，不扩大通用共享规则。静态检索不能排除未知 Tinker／动态环境差异，原生 ART 同开仍待验收。

- `auto_original_image` 与 `auto_merge`：半屏继续使用旧 AlbumPreviewUI，两者的创建／选择 Hook 因而仍应触发。使用真实安装器验证业务 extras、原图和合并点击、双向开启／关闭及每组合20轮共160轮重开。
- 好友直达、查看原图、相机与其他预览：无私有标记或不在附件相册作用域时透传，验证不包装未标记入口。未用夹具冒充真实好友直达完整操作。
- 既有媒体联合回归继续覆盖支付、资料页、共享 AddMsg 等原有组合；这些旧组合自身的86／96目标结果不称为半屏与全部功能同时安装结果。
- 配置变化沿注册器代际管理，开关恢复、默认关闭、旧配置迁移和不相关日志设置不重装均有本地检查；半屏没有账号快照或数据库资源。

## 验证与失败记录

最终命令、返回码、输入数量及原始日志位置见本目录 `validation.json`；`media.log` 为最终专项输出，`project.log` 为最终项目检查输出，`resource-review.txt` 为实际预算计算。原始完整 SDK 警告日志及历史失败记录保存在固定备份目录，未删失败证据。

- 最新源码完整 SDK/API102/Compose 类型检查；随后媒体夹具明确复用该次新编译 runtime，而非旧输出。
- 半屏真实 `FeatureRegistry`／`RuntimeServices`／API102分发／安装器，Android及微信方法体为替身。覆盖四种旧／新与 request -1／217、session／引用／媒体字段、原 Intent 不改、五处部分安装失败、六目标拒绝、准备失败回退、每代一次错误、关闭竞态、迟到回调、解绑失败保留和重试。
- 新增回调测试覆盖现代/-1同 session 精确一次、旧／result不重复、空 session／登记异常保持现代路径、失败恢复、登记期间关闭和旧代不再登记。它不运行原生回调表或发送器。
- 分类／备份使用真实定义、目录及 codec；原目录50项断言先失败后更新到真实51项；旧分类构造精确字符串守卫同步适配。
- 初次媒体全量脚本在生产 SDK 阶段通过后，因媒体夹具覆盖现行支付构造器／records合同及缺少 RecyclerView 而失败；仅修正夹具合同，未修改原支付业务或放宽额度。
- 中间总检查在默认 javac21 的既有 Handler 夹具 `[this-escape]`＋`-Werror` 下失败；保留原检查强度，最终按项目 Java17目标使用已安装 JDK17运行，不将JDK21结果标为通过。
- 归档的补回调前生产实现从原始工作区备份只读提取，并单独编译至反例覆盖目录；在相同最新夹具中因 `Same native session registered exactly once` 断言退出1（预期），当前实现相同用例通过。没有为反例改写生产工作树。
- 补回调前的 SDK／项目／专项通过均为历史，不能证明本轮最后补丁已验证。最终交付必须以本目录记录和当前输入一致性核验为准。

## 待实机验收与完成边界

源码与允许的本地验证完成后可按授权提交交付；**Android／R8未运行，ART Hook、真实显示／触摸、选择／预览／取消／返回／图片及视频发送全部待验收**。本轮没有操作微信、发送消息、采集聊天内容或联系人与截图。

建议用户在方便时统一验证：开关关闭基线 → 单开从聊天＋相册进入 → 预览及取消／返回 → 向自选测试会话发送图片／视频 → 原图／合并单开与同开和分别关闭 → Nice返回／前后台／重新启动；风险是媒体可能发送给当前会话，请只使用自行选择的测试会话。助手不操作界面。半屏外观、导航区和小窗真实像素必须由设备确认。

同设备、微信版本、刷新率及操作条件，对关闭／单开／多开／反复启停进行帧耗时、长帧、CPU、分配／GC、线程／队列与至少60分钟内存趋势对照；无数据不计性能通过。Git提交推送成功也不代表上述实机项目通过。
