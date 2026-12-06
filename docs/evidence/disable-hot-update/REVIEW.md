# 屏蔽热更新：移植与资源审查

## 现场与交付状态

本轮在 `dev@f1cc2623b3c3e22e573d0099d09bf25bac7b0081` 的未提交工作树继续，来源只读 `pl/dev@678d1bf887926c077eceacdd17f0989f3bd402dc`。版本保持 **1.0.139（148）**。既有修改、新增测试及失败证据均保留；本地交付阶段按当时要求不暂存、不提交、不推送。随后用户在本地清单4/4后授权统一中文提交推送，后续联网核对、发布备份和实际Git回执见[提交记录](publish-20261206/REVIEW.md)。不追踪CI、不运行Gradle、不构建APK、不操作微信的边界保持。

固定清单：①现场确认、②源码移植与复核、③兼容实现及本地验证已完成；④文档、固定备份和Git核验以[本地收尾回执](compatibility/closeout.json)为完成依据。本轮本地交付与设备验收分别登记，不将本地4/4扩为全项目完成。

## 完整生效链与来源行为

- `disable_hot_update.enabled`：独立 Boolean，默认 false，`BackupPolicy.INCLUDE`；无数据库、附件或额外业务配置。由统一 Schema、ConfigStore、配置快照及备份编码器处理。
- 设置入口为「功能 → 黑科技 → 屏蔽热更新」，路由 `disable-hot-update`；使用 Nice Material3 主题、既有 `PaymentSwitchRow`、52dp 分类条目和16dp水平内边距。搜索及已开启目录由唯一 FeatureDefinition 生成。更改后完整重启微信；没有额外三级参数。
- 主进程沿配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply` → `RuntimeFeatures` → 真实安装器。限定微信 versionCode **3180**，Application 的 ClassLoader；不依赖账户、联系人或存储权限。
- 私有进程沿 `NiceEntry` → `HostChildRuntime` → 配置授权／快照 → 同一注册器。显式 `com.tencent.mm:*` 仅用于热更新；DPI 保持原精确进程列表和启动快照，push 不获得 DPI 安装权限。子控制器只注册热更新和适用的 DPI 定义，不发布或覆盖主进程诊断。
- 热更新启用时通过受管理租约初始化宿主 DEX 域、登记一个配置监听器；关闭后先失效并清理 Hook，确认无恢复债后释放监听器。两功能均未启用且无恢复债时退出。退出后的子控制器再次启用依赖完整重启，不添加轮询。
- 安装在工作线程，经 `FeatureContext.capability(HostDomains.DEX)` 查询并去重，再用 `FeatureContext.modify` 接入原生 API102。异常回滚；清理失败保留所有权和计费，禁止新代绕过，按恢复事件重试。可选入口缺失可继续尝试其他来源入口，真实扫描失败仍失败；所有入口均缺失时报告失败。

来源完整文件为 `/root/pl/app/src/main/java/t/mma/hooks/items/hotupdate/DisableHotUpdateFeature.kt`。保留下列业务筛选，不恢复来源未调用的早期 flags／loader 方法，不扩大到通用 `onGYNetEnd`：

| 路径 | 字符串交集及方法筛选 | 安装数量 |
| --- | --- | --- |
| 响应消费者 | `before commandNewApkMd5HardCode, response.newApkMd5 = ` 与 `, response.fileMd5 = `；参数含 `com.tencent.mm.plugin.hp.util.TinkerSyncResponse` | 多结果、去重 |
| 升级响应 | `null cannot be cast to non-null type com.tencent.mm.plugin.hp.util.TinkerSyncResponse`、`onReceiveUpgradePatch. try to start apply`、`verify patch signature failed, tinker.`；恰一个 `java.io.File` 参数 | 多结果、去重 |
| 手动应用 | `start to run patch`、`hot patch verfiy signature error`、`patch applying is blocked by TinkerEnsuranceOnFault`；`(String,TinkerSyncResponse)void` | 首个有效结果 |
| Legacy | `com.tencent.mm.hotpatch.LegacyTinkerCore$PatchService` 声明的 `(com.tencent.tinker.lib.service.PatchResult)void` | 匹配回调 |

匹配方法跳过宿主调用；返回 `int/Integer→0`、`boolean/Boolean→false`、`long/Long→0L`，其余 `null`。不卸载已应用的补丁。Nice 的资源租约、统一扫描缓存和失败回滚替代来源旧 Xposed、持久方法缓存及分路径异常日志；业务字符串、参数及返回语义保持。

本次接续未重新运行 DexSQL／JADX／Smali。先前静态定位记录仅用于来源适配边界，不能替代实机命中；尤其单 File 可选分支并未证实同时含三个来源锚点，未加硬编码兜底或放宽查询，也不将它记为已命中。ART 与真实补丁拦截仍未验收。

## 预算与真实持有

以下为当前源码准入声明，**不是微信 RAM、CPU 或性能实测**。前值由真实基准定义计算，后值由当前核心专项输出核对；全局上限未扩大。

| 类别 | 原声明 | 本功能增量 | 当前声明 | 全局上限 |
| --- | ---: | ---: | ---: | ---: |
| 功能数 | 61 | 1 | 62 | 256 |
| 修改目标 | 487 | 34 | 521 | 4096 |
| 通用句柄 | 1282 | 35 | 1317 | 8192 |
| owned 句柄 | 496 | 1 | 497 | 8192 |
| 能力租约 | 65 | 1 | 66 | 1024 |
| observe | 32 | 0 | 32 | 4096 |
| after | 244 | 0 | 244 | 1024 |
| scoped | 6 | 0 | 6 | 1024 |
| 任务槽 | 147 | 0 | 147 | 2048 |
| 缓存条目 | 22462 | 0 | 22462 | 65536 |
| 缓存权重（B） | 744194048 | 0 | 744194048 | 744226816 |

每次 DEX 查询最多16候选；两个多结果集合各16，加首个手动入口和3180静态记录中的一个 Legacy 回调，推导上界34。35通用句柄包含34个修改及一能力所有权句柄；1 owned 对应能力所有权，1 DEX 租约计入能力域。所有路径受实际准入控制，超限失败并回滚，不截断安装后报告成功。无新增业务任务、缓存、图片、轮询或额外常驻线程。

私有进程复用原 DPI 控制器的 `ControlScheduler`：普通／keyed 各2槽，空闲15秒退线程；`ResourceScope(3)` 包含 RuntimeServices 域、生命周期恢复信号及可选配置 observer。不同进程各有独立域，不与主进程共享对象或挤占主进程状态。DEX 后端扫描顺序串行并及时关闭；负缓存占用既有容量，旧唯一查询的歧义拒绝、旧多结果查询的精确锚点要求保持。

## 独立性与相关依赖

公共变更为显式私有进程族匹配、可选有界 DEX 查询、通配返回类型及 DPI 子控制器泛化。现有精确进程声明和严格 DEX 接口保持原语义；新功能未修改通用网络、显示密度、底栏、消息或支付业务状态。

DPI 为直接共存对象：真实 RuntimeServices／FeatureRegistry／两个安装器验证两种开启和关闭顺序各20轮；独立开关、DPI启动快照、清理失败债、迟到回调及 observer 关闭均有专项覆盖。项目检查覆盖核心消费者；支付、余额和插件检查用于公共 DEX／注册／资源依赖回归，不代表运行了所有功能的实机排列组合。

## 本地检查与配置兼容

当前检查以[配置兼容交付记录](compatibility/REVIEW.md)及其 [checks.json](compatibility/checks.json) 为准：1001 个生产源码完成 SDK/API102/Compose 编译，Java／Kotlin 均0，最终生产输入变化0；项目、热更新1012断言、ConfigStore89断言、Provider／设置模型诊断、DPI、宿主状态、支付／余额、插件及金额检查均0。新增6组历史显式转换、4组旧→新与未发布补丁候选、13组拒绝／原件保留，以及2组真实历史存储导入／编辑／导出／再升级，覆盖新功能开关两态及四个关闭状态图标附件。

通用 Codec 已从 format 2 改为3；未知字段以不透明且脱敏的包装保留，已有字段继续严格校验，备份排除和宿主投影生效，配置失败不再阻断独立诊断。文件名、SQLite表／版本2、ZIP外壳及Bundle方法接口保持。当前变更只新增一个Boolean功能配置，没有新增附件或数据库结构。具体读写链路、真实历史目标、转换命令、失败保留、平台替身及未来附件边界均在兼容记录中逐项说明。

历史目标 `f1cc2623` 未修改解析器仍拒绝新格式，固定前版的离线显式转换已经验证；没有追溯改变旧APK，没有将候选编译登记为已发布最低兼容基线。正式最低兼容基线仍未建立，直接降级／真实覆盖安装不得记通过。

根目录的旧 [checks.json](checks.json)、[config-compatibility.json](config-compatibility.json) 和 [git-state.json](git-state.json) 保留前协议阶段的历史快照，包括 format 2、1000 输入及当时阻塞；不代表当前源码。早期 OOM／137、旧断言及缺少平台夹具 API 的失败日志全部保留，最新通过不覆盖这些历史。

## 最终边界

源码、允许的本地检查、交付文档、固定备份与Git核验以 [compatibility/closeout.json](compatibility/closeout.json) 的实际回执收尾。预算与前述移植定义保持，配置框架改造没有增加业务Hook／任务／缓存额度。本地交付时点的HEAD／暂存区／变化文件见[历史Git核验](compatibility/git-state.json)；该快照不改写为发布结果，最新授权与实际提交推送证据见[提交记录](publish-20261206/REVIEW.md)。

未运行Gradle或Android/R8，不构建或安装APK，不操作微信或追踪CI。ART、真实微信主／私有进程、可选单File分支实际锚点命中与热更新拦截、真实媒体、Binder／AtomicFile／SQLite、保留数据覆盖安装，以及至少60分钟同条件内存、GC、CPU和帧耗时仍待用户设备验收；不能宣称全项目、性能或自动历史降级已完成。
