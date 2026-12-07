# 朋友圈卡片接入与资源审查

## 现场与授权
基准 `/root/Nice`、dev、`a78e3d02b829b2718558952096c658109cc1c1a5`。开工工作树干净，固定备份 `sns-card-20261207/baseline.tar` 和 `baseline-head.txt`。用户要求连续同作者合并、Nice/HERO、代码清晰规范，完成后提交推送；最新补充要求先完成卡片，再核查防撤回拒绝执行异常，两项统一提交。此记录仅完成卡片本地范围，不将其他日志故障计作已修复。版本保持 1.0.139／148。

## 生效链与原生合同
`SnsCardSettings` → `FeatureDefinitions`／统一 schema、ConfigStore、备份 → 既有配置通知／ConfigProvider → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` 的真实 `SnsCardFeature` → `SnsCardRuntime` → 下列目标。进程仅 com.tencent.mm，宿主3180、Application 的实际 ClassLoader；元数据在安装线程解析，字段／返回类型及非静态具体方法校验失败则回滚，不启用猜测备用路径。无新增权限或账户读取，作者只读取当前已渲染内存模型。

| 声明／签名 | 阶段与所有权 |
| --- | --- |
| `com.tencent.mm.plugin.sns.ui.improve.component.y0.h(vv5.s0,vv5.c,int,int,boolean,java.util.List):void` | 独占 modify，proceed 一次成功后改自身视觉，宿主异常原样传播 |
| 同类 `l(vv5.s0):void` | 独占 modify，宿主成功后恢复该行 |
| `component.h2.q(zs3.s1):void` | 共享成功 after，仅合并投递本功能的可见重放，不修改宿主或 notify |
| `android.app.Activity.onResume():void` | 复用 FeatureUi 共享成功 after，仅精确 SNS 时间线事件申请一次有界发现 |

原生 APK `/storage/emulated/0/Download/微信8078.apk`，先 DexSQL 查声明和调用者，再阅读选择 DEX 的 JADX，Smali 核对 header／holder／标量字段。工作证据位于固定备份中的 native-contract 文件；首次整 APK JADX OOM 后仅提取 classes6/classes10，选择类反编译成功，不把失败当成功。

`y0.e:ImproveMainUIC`，`L7():h2`；h2 继承 zs3.z1／WxRecyclerAdapter，私有 `data:ArrayList` 是渲染序列。`lk4.b.d:jk4.p` 继承 `im.t6.field_userName:String`，仅比较当前及左右相邻位置的标量作者，不调用 SQL、protobuf、getItem 或昵称。converter 参数2是数据零基 index；内部 w0.h 的 index+1 不用于本功能。重放由 RecyclerView.x0(View):k3 → vv5.s0，itemView、i:Object、m:RecyclerView、getAdapterPosition():int；减 `m0():int` header 数后再校验 item 对象身份。越界／身份变化恢复旧视觉，未知条目断组。作者长度先限256再检查blank；不持有作者或模型。

## 生命周期、性能与独立性
最多128行／2列表，行tag保留恢复责任，runtime弱索引不强持有View；六层外缘shadow和border抽为 `ListCardVisuals`，直接消费者仅首页与本功能，两者开关、状态、tag和清理隔离。保留首页透明outline alpha0、原生Z、组间距及玻璃渐变语义；未改首页业务分组。SNS固定圆角24dp／横8dp／组首尾4dp／阴影2，无额外玻璃或编辑设置。

稳定bind只读三个位置和已解析元数据，不做整树扫描、磁盘、网络或逐条日志。安装／resume发现最多1024节点、深32，跳过其他列表；列表提交只重放已知可见行。更新／清理各一个有界 KeyedCallbacks lane；稳定几何复用对象，无新线程或业务task，不主动请求额外绘制帧。所有UI修改在主线程，关闭先失效、再异步恢复；派发／overlay／unhook失败保留责任与相应计费，控制事件重试，旧代未清完不新装。

同目标：q 与真实 SnsAntiRecallFeature 的 SnsDetailChecks 成功观察共享。卡片外层 converter 不改 anti-recall 内层 m2.p 的判断或重绑；proceed一次保留其结果。h2观察不改变列表、数据库或防撤回待处理状态；Activity观察经同一管理器。未放宽冲突白名单。首页所有直接共享消费者由首页专项覆盖；真实 SNS 全套和卡片＋真实SNS安装器组合分别验证，不把最小观察探针冒充完整安装器。任意第三方脚本对相同outline的写入不作普遍兼容承诺。

## 资源核算（准入权重，不是RAM实测）
原65项→66项。新增 `FeatureBudget(2,5,1,0,0,1,532480,0,2,0)`、会话槽6：1 owned runtime、1 deferred cache封套、2修改、2after。通用5=2修改+2after+1own；缓存封套占会话槽、不重复own。

| 资源 | 原总额 | 增量 | 新总额／上限 |
| --- | ---: | ---: | ---: |
| 缓存B | 779329536 | 532480 | 779862016／779894784 |
| 缓存条数 | 22465 | 1 | 22466／65536 |
| 修改目标 | 527 | 2 | 529／4096 |
| 通用句柄 | 1332 | 5 | 1337／8192 |
| 转交句柄 | 501 | 1 | 502／8192 |
| after订阅 | 247 | 2 | 249／1024 |
| observe／scoped | 32／6 | 0 | 32／4096、6／1024 |
| 任务／能力租约 | 147／67 | 0 | 147／2048、67／1024 |

权重 `128×4096+8192=532480B`（520KiB）。每行4096包含RowState／outline、Border两RectF／Paint、Shadow的Paint／Path／card／6个RectF／radii、弱引用、监听／tag及overlay登记的保守管理权重；8192覆盖两ListState／弱adapter和索引、反射元数据、Handler与两个callback lane及在途封套。无图片、缓存文字、网络或作者副本。失败清理仍在同一行／索引责任内，不能借新代绕过128行或再申请第二份全额预算。Android Paint／Path原生内存、GPU和View本身不以此估计声称已量化。

审查首页／SNS：绘制代码共用但实例独立；不能把首页既有行额度当SNS行额度，缩小旧申报将侵占原128行能力。抽出公共绘制后没有合并两个页面对象的合法复用机会；保留既有申报，不削减旧功能。原全局仅余32768B不足以容纳新owner权重，故总上限由779362304等量增532480至779894784，仍余32768B，不放大Hook／线程／队列上限。边界、拒绝与资源归还有实际owner测试，而非只增数字。

## 配置兼容
唯一新字段Boolean false／INCLUDE；无数据库、附件、传输接口或格式变更。当前与前版a78e3d0均写format3，读1/2/3，数据库版本2、ZIP壳及Bundle接口不变。旧版将合法未知字段保留但不执行；新旧真实Core／ConfigStore／Archive在独立类路径编译，8案例覆盖旧存储／备份升级、新开关关闭与开启、同一存储降级编辑、旧版导出再升级；4附件字节保持。format2固定历史f1cc2623另2案例使用显式prepare/restore，不等于旧APK直接降级。最低已发布兼容基线仍未建立，不以同版本号或本地替身代替覆盖安装。

ConfigProvider配置失败／诊断隔离、非法类型／策略／重复／损坏／超限拒绝、导入回滚和恢复沿真实生产路径回归；平台AtomicFile、SQLite、PNG与IPC是明确替身。无新增用户数据采集。

## 验证与交付边界
命令／返回码／摘要见 results.json，摘要日志在同目录logs，原始完整日志在固定备份raw-checks，配置JSON在本证据目录。当前SDK3含1026个生产输入，exit0且输入无漂移。卡片1572断言；真实防撤回20轮双向启停、4处安装失败、预算拒绝、卸载失败／回调拒绝／清理债／迟到回调／2列表到限及第3拒绝共179断言；首页共享绘制59600断言；项目、SNS、支付、余额、宿主和插件检查exit0。

保留早期失败记录：旧目录65和MOMENTS4断言更新为66和5；关闭后旧context不应healthy；抽出Shadow私有row访问修为rowGone；整合夹具补齐接口／继承声明及移除无关探针，未放宽生产检查。相应最终重跑通过。

卡片源码与允许本地验证已完成，实机0/1。Android/R8、ART、真实显示／触摸、覆盖安装和同条件关闭／单开／多开／反复启停、至少60分钟内存／GC／CPU／帧耗时待验收。没有运行Gradle、构建APK、操作微信或跟踪CI。因用户新增日志修复要求，本轮先保留工作区，待该项闭环统一中文提交推送；最终Git状态以固定备份git-close.json实际回执为准。

## 两项统一交付补充
防撤回日志修复的设备分支、资源审查、历史失败和最新完整SDK／卡片／首页／SNS／支付及配置复验见[统一交付审查](../recall-enqueue-20261207/REVIEW.md)与[结果](../recall-enqueue-20261207/results.json)。上文SDK3与阶段保留状态为历史快照；最终生产编译为recall-enqueue目录sdk-final3，1026输入。提交推送以固定备份实际Git回执为准，两项新版实机0/2。
