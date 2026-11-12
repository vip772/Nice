> 提交阶段补记：用户最新要求将全部本地修改提交推送；以下“仅本地保存”、旧HEAD及Git状态保留为提交前历史快照，当前交付范围见[提交交付记录](evidence/plugin-management/DELIVERY.md)。JNI优化尚未实施，新版实机、Android/R8和长期性能仍待验收。

> 当前插件管理版本1.0.40（49）：开关自动运行、事件更新、排序／删除／分享已实现，独立[管理说明](PLUGIN_MANAGEMENT.md)与[证据](evidence/plugin-management/REVIEW.md)记录本轮状态。按用户要求只保留本地，不暂存、不提交、不推送，新版实机待验收。下文版本1.0.39及4/4是既有平台交付／验收历史，旧文档登记保留，不转记为新版通过。

# Nice 插件平台扩展交付索引

版本 Nice 1.0.39（versionCode 48），工作分支dev；固定①至⑤从ee280ed6开始，①d560cc3、②db2cbe4、③1da3a90/3138d61、④5b72ad3、⑤c33e288已提交推送并核对远端同哈希、干净工作区与差异检查，源码交付5/5。2026-11-12用户依次确认群聊分析、宿主Hook与Dex成功，JNI清单后反馈“出现42了，算全部成功。完成后不提交推送。”群聊业务、宿主Hook、Dex、JNI四组基本手动验收4/4；[确认范围与证据](evidence/plugin-platform/device/USER_ACCEPTANCE.md)单独记录。本轮成功登记只在本地更新9份Markdown，不暂存、不提交、不推送，HEAD保持368a15d。完整冲突/混合/并发/异常矩阵、Android/R8及长期性能仍待独立验收。

## 能力与证据

| 能力 | 实际运行链与失败边界 | 文档和本地证据入口 |
| --- | --- | --- |
| 加载、卸载、消息、页面 | 统一配置→FeatureRegistry→ScriptPluginFeature→HostPluginRuntime；显式host/API2→PluginOwner/HostScript，其余→Broker/isolated；每代独立状态、最多4运行槽位 | [API](PLUGIN_API.md)、[旧接口](SCRIPT_PLUGINS.md)；final/services.log、isolated-script.log |
| 同步Hook/解除与反射 | 微信实际ClassLoader；FeatureContext独占修改→原生API102，before/after/replace同步作用域、宿主至多一次、忙时不等待；目标冲突拒绝 | [兼容核查](evidence/plugin-platform/step5/COMPATIBILITY.md)、[Hook示例](../examples/plugins/hook_demo/main.java)；services/coexistence |
| 数据库与当前账号 | PluginData→HostDirectory即时身份；只读SELECT和显式写分开，Cursor平台关闭、结果有界、账号/DB替换拒绝旧代，写后变化报告含糊且不重试 | API数据节、[3180库存](evidence/plugin-platform/host-3180-inventory.json)；services/examples/project |
| 好友、群聊、成员、名称 | 复用真实HostDirectory/RoomMemberNames，好友keyset分页、群上限、名称分级回退，不把当前群成员当历史快照 | API、group_analysis；services/examples/sdk |
| 文件、配置、LRU与备份 | 私有根、拒绝绝对路径/穿越/符号链，32 MiB单文件/64 MiB总量、256节点，128配置键、64项/1 MiB缓存；仅平台开关/选择进通用备份 | API文件节、下文备份边界；services/project |
| HTTP与下载 | worker-only；超时、输入/响应/下载大小上限；取消disconnect、真实退出前继续计费，无网络自动重试 | API网络节；services中本机HTTP服务回归，案例HTTP为记录替身 |
| 后台/延迟/取消/状态 | 每插件一worker、16排队/16后台/16延迟、空闲退线程，合作预算；关闭后拒绝新调用，非合作Java/JNI无法强杀 | API线程节；services中的真实解释器/20轮/取消回归 |
| 菜单、原生UI、用户操作 | 两个3180精确菜单Hook、弱Activity、4 Dialog/16 UI排队；主线程创建释放，worker数据回调；关闭派发失败保留计费并可显式重试 | API UI节、[菜单签名](evidence/plugin-platform/step3/REVIEW.md)；services/examples |
| 文本/图片/文件发送 | 3180原生队列、图片服务、文件逻辑，无新增发送Hook；调用前复核账号，失败清理副本；true仅代表受理 | [发送签名](evidence/plugin-platform/step3/send-signatures.json)；services生产适配器+宿主替身 |
| Dex/Jar/So/JNI | 私有只读代码、SHA缓存、DEX035/037-040文件头/完整性、DexClassLoader合成父加载器、ELF/ABI/JNI调用类归属；类/So可能驻留到重启 | API动态代码节、[辅助源码准备](../examples/README.md#code_demo-与-plugin-helper)、code_demo；services为loader替身，不执行ART或JNI |
| 群聊案例 | 长按分析→时段→历史SQL聚合/名称→报告→确认AI→分页PNG→确认发群，另支持文本文件/模型列表/连接测试 | [案例说明与差异](../examples/README.md)、[④记录](evidence/plugin-platform/step4/REVIEW.md)；examples真实BeanShell+SQLite |

`final/*.log` 均位于 [第⑤项最终检查目录](evidence/plugin-platform/step5/final/)。每组命令、返回码、输入哈希及有效性以 [results.json](evidence/plugin-platform/step5/final/results.json) 和 [⑤证据](evidence/plugin-platform/step5/REVIEW.md) 为准；本地替身不代表设备执行。

## 插件编写与pl脚本适配

1. 先列真实依赖、宿主版本、线程、回调、资源上限、关闭方式和外部条件。只需要原有限事件的脚本保留isolated；需要宿主Hook/DB/UI/动态代码的可信脚本显式声明`runtime=host`、`api=2`和`process=main`。
2. 以`examples/plugins`的完整目录结构起步，UTF-8顶层BeanShell，无外层class。源码host≤512 KiB，旧isolated仍≤64 KiB，不通过Binder传宿主对象。把运行状态放脚本实例，把持久配置放`nice.files().get/put`。
3. 将旧全局函数替换为[API 2](PLUGIN_API.md)，并按线程分工：`onLoad`登记菜单/Hook；普通事件、SQL、文件/HTTP/发送在worker；主线程只经`nice.ui`执行有界UI；同步Hook只做轻量处理，不扫描、不等待。API没有提供的旧功能须重新实现或明确缺口，不把旧函数名兼容当目标。
4. SQL参数化，历史数据使用LIMIT/keyset或SQL聚合；Cursor不交给脚本。写入须显式预期账号，任何身份含糊均停止且不自动重试。AI样本外发和聊天发送先展示目标与数据范围，再明确确认。
5. 资源经nice所有权接口登记。保存token以便显式解除/取消；onUnload只清脚本状态。不要自行创建线程、持有全局Activity、覆盖Dialog dismiss监听或绕过Hook管理。host并非权限沙箱，平台不能接管任意Java/JNI内部资源。
6. 对照兼容规范核对同目标和共享状态；精确Hook冲突应报告并停止对应插件，不能覆盖其他所有者。动态代码先在外部SDK/NDK环境准备DEX和匹配ABI的So，确认JNI初始化器由返回loader定义。
7. 本地运行实际交付脚本和所需专项；最后在下述同一批实机验收中核实Android条件。参考群聊脚本是有界API改写，原自绘仪表盘、词云/情绪等差异已列于examples说明，不能宣称像素或全部原业务语义等价。

## 备份、关闭和剩余限制

1.0.40统一Schema备份包含script_plugins总开关、已选ID和独立显示顺序；旧启动加载键只读迁移后丢弃；缺失脚本显示缺失且不启动。外部插件源码/DEX/So、微信私有插件properties、报告文件、API密钥不进入通用备份。密钥properties未加密，仅处于微信私有目录；迁移需另行处理，不能仅导入平台设置就认为插件数据已恢复。

关闭先拒绝新调用并取消合作任务，解除本owner的Hook/菜单、断开网络、清理UI和缓存/解释器。清理失败/未退出进程与线程继续占用原槽位，显式操作重试。Dialog释放和worker结束均确认后才计清理完成；持久配置和报告文件保留。Broker故障仅影响isolated路径，host保持状态；重连必须等待新会话自己的DRAINED。So、类静态资源及非合作JNI可能需微信重启释放。

插件页按钮精简、排序、删除、分享没有纳入1.0.39平台①至⑤；现已作为1.0.40独立管理项实现，见文首链接。

## 实机验收记录（基本手动验收4/4，其余专项待验收）

基本手动清单按群聊业务、宿主Hook、Dex、JNI四组分别计数，现均获用户确认，当前4/4；该计数只表示下表对应的基本操作范围。群聊第4步AI与发送原为按需项目，用户未单独提供是否跳过及逐项日志；Hook/Dex未另附具体计数、截图或原始日志，JNI仅明确报告看到42并整体确认清单成功，未另附重复调用次数或关闭操作的独立记录。见[用户确认记录](evidence/plugin-platform/device/USER_ACCEPTANCE.md)及[手动步骤](PLUGIN_HOST_DEVICE_TESTS.md)。后续专项需另行记录Nice版本/提交、微信3180、Android/设备/ABI/刷新率、日志及操作时间，用户数据与密钥脱敏。

| 范围 | 操作与判断依据 | 当前结果 |
| --- | --- | --- |
| Android/R8 | 外部构建的manifest合并、API102入口、BeanShell/反射保留、Debug与R8运行；本机不运行Gradle/APK，不跟踪CI | 待验收 |
| 兼容/混合加载 | 原nice_demo/nice_test、三个API2示例、host/isolated同开；四槽超额拒绝、20次启停重载、启动加载/文件缺失、Broker异常、微信重启 | 待验收 |
| 群聊实际业务 | 五步手动清单：加载、群消息长按分析/各时段报告、取消、按需AI及图片/文件发送、关闭与重开 | 通过（用户整体确认，见验收记录；未另附可选步骤逐项明细） |
| Hook基本操作 | before/after/replace计数随新群聊报告增加，昵称/报告保持正常；解除后停止，关闭仅移除Hook菜单、重开恢复 | 通过（用户对补充手动清单整体确认，未提供具体计数或原始日志） |
| Hook冲突与完整独立性 | 同目标插件冲突拒绝；与艾特、防撤回、红包、收款、余额两种开启/关闭顺序，多开不互相清理；失败回滚与迟到回调 | 待验收 |
| 账号/DB并发 | 切账号、DB替换、并发新消息与查询、查询超限、写入口仅用可恢复测试数据；旧代不得读/发到新账号，含糊写不重试 | 待验收 |
| UI/线程/关闭 | 无Activity/销毁、前后台/旋转、打开报告后关闭、队列满、HTTP取消超时、Dialog关闭失败反馈；UI不被后台强持有，关闭后回调不改新代 | 正常报告及关闭/重开按用户确认通过；本行其余专项待验收 |
| Dex基本加载 | 加载helper.dex并调用Helper.message提示Nice Dex helper ready，重复加载仍成功；关闭仅移除本插件菜单 | 通过（用户对补充手动清单整体确认，含ART基本加载；准备哈希见[证据](evidence/plugin-platform/device/dex-preparation.json)） |
| JNI基本加载 | 匹配arm64-v8a So，初始化后结果42；清单含同次运行重复调用与独立关闭 | 通过（用户明确反馈“出现42了，算全部成功。”，按清单整体确认登记；未另附重复调用次数或关闭逐项记录）。[准备证据](evidence/plugin-platform/device/jni-preparation.json)保留准备时快照，当前确认见[验收记录](evidence/plugin-platform/device/USER_ACCEPTANCE.md) |
| 动态代码异常与驻留 | 其他Dex/Jar格式、错误ABI/缺依赖/错误JNI绑定/SELinux明确失败；关闭与重启的类/原生库驻留语义 | 待验收 |
| 性能与内存 | 同设备/温度/刷新率比较无模块、全关、单开、多开、20次开关；首页/聊天滚动、页面进出/前后台、至少60分钟，记录帧耗时/长帧、CPU、分配GC、微信与Nice PSS/线程队列缓存、关闭后回落和增长趋势 | 待验收 |

没有上述数据时，不宣称零掉帧、长期无增长、内存收益或全插件无冲突。源码清单完成与外部构建、业务实机、性能验收分别记录。