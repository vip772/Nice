# 行为保持型优化交付（2026-12-04）

## 1. 结论与完成边界

本轮完成**全量生产源码/入口的静态清单、现有APK结构盘点、5项有直接依据的局部等价修改及6组允许的本地验证**。
这不是“全项目已消除所有开销”的结论：完整动态语义审计、新版混淆产物对比、ART/真实功能与同条件性能仍未完成；不能把本轮源码交付计作附件全部验收完成。

- 固定源码基准：`313773dae2406cab668c958d5a5ff7d3dc2def91`，dev，开始时工作区干净。
- 用户授权完成后统一提交推送；提交前fetch确认远端仍为上述SHA，无需合并远端变更。最终Git以包含本报告的中文提交、实际origin/dev同SHA及干净工作区回执为准。
- 保持版本1.0.137（146）、全部功能入口/默认值/触发/配置/支持版本/异常语义；无UI和业务实现改动。
- 执行顺序：①基线备份→②全量静态/产物清单→③候选决策→④局部实施→⑤本地验证→⑥统一Git交付。源码交付步骤以实际Git闭环计6/6，**不是整体实机/性能/产物验收6/6**。

详见[候选与保留决策](CANDIDATES.md)、[审计范围/调用链/未确认项](AUDIT.md)、[验证回执](validation.json)。

## 2. 已确认、已修改的源码与运行时开销项

| 项 | 文件（均在core/src/main/java/com/nice/mm/core下） | 原因/证据 | 改动与收益边界 |
|---|---|---|---|
| O1 | config/ConfigSchema.java | validate调用defaults后再复制一棵TreeMap，ConfigCodec/目录/注册器会重复经过 | 共用私有mutableDefaults直接构造工作树，返回仍独立且只读；减少每次配置验证的一棵完整默认值树和一个包装 |
| O2 | config/ConfigSchema.java、feature/FeatureCatalog.java、feature/FeatureRegistry.java | keys().contains/containsAll在TreeMap.values上全表查找；注册及目录/多开关重复扫描 | 按已有ID索引定位后比较完整SettingKey，保留同ID异定义拒绝；不增加索引/缓存 |
| O3 | lifecycle/SharedHooks.java | 不可变List的增强for会请求Iterator，编译前后javap对照确认 | 一次volatile快照读取后下标遍历，顺序/迟到/并发/重入/active/异常隔离保持；只确认移除字节码请求，ART是否已有逃逸优化及实际收益待测 |
| O4 | config/ConfigSchema.java | 标准schema每次构造对538个ID编译相同正则 | 同一Pattern只在类初始化编译，Matcher独立；正则内容/整串匹配/拒绝结果不变；仅一个固定元数据对象 |

没有删除不确定的反射/JNI/宿主回调代码，没有改变Hook注册目标/物理Hook数或调用时机；没有延迟、轮询、重刷、扩大缓存/绘制额度。

## 3. 混淆、依赖与构建产物

O5修改`app/proguard-rules.pro`：删除9条被现有`-keep class com.nice.mm.runtime.plugin.** { *; }`严格包含的public成员keep。其余有效规则逐行集合完全不变；没有收窄反射/JNI/API102/Compose工厂/诊断名字保留范围。

这是**规则等价去重**，不是已验证的包体积优化，也不预期它本身显著减小APK或加快微信。依赖声明、Native文件、ABI、资源、Gradle、CI与mapping上传配置全部未改。宽keep、资源/依赖删除候选因缺匹配mapping、resolved依赖图和新版R8产物暂不实施。未手工修改任何APK、DEX、so作为交付。

## 4. 前后对比

| 指标 | 优化前 | 修改后/结论 |
|---|---:|---|
| 生产源码文件 | 955 | 955 |
| 生产源码行 | 188953 | 188968；不以行数下降为目标 |
| 功能/配置定义 | 51 / 538 | 51 / 538，真实定义/路由/开关/预算逐字对照一致 |
| 默认配置编码 | 21942 B | 21942 B，二进制逐字节相同 |
| 每次validate默认值树 | 2棵＋中间只读包装 | 1棵；最终只读包装仍保留 |
| K次设置归属查询（N项配置） | 最多O(K*N)比较 | O(K*logN)查找＋完整相等比较 |
| 标准schema ID Pattern编译 | 每次538次 | 全类初始化1次；仍逐ID创建Matcher |
| SharedHooks dispatch Iterator请求 | 每次1次 | 0次；非ART分配/速度实测 |
| 严格冗余keep | 9条 | 移除；有效保留集合不变 |
| 依赖/ABI/源码资源 | 原声明 | 未改，不宣称依赖缩减 |
| 现有APK文件 | 5658788 B（约5.40 MiB） | 新版APK未生成/未读取，无包体积收益数据 |
| 现有DEX | 1个，未压缩7542460 B | 新版待比对 |
| 现有类/方法 | 6211类；38953定义方法；43248 method_ids（含引用） | 新版待比对；这些量不可混同 |
| 现有资源 | res:19项/53532 B；resources.arsc:101036 B | 新版待比对 |
| 现有Native | 4 ABI、10文件、1761648 B | 源码未改，新版待比对 |
| CPU/分配/GC/PSS/帧/启动/长期增长 | 没有同条件原始测量 | 尚未验证，不给改善百分比 |

现有APK为从用户已安装`com.nice.mm`只读复制的1.0.137/146；[APK清单](baseline/apk.json)含SHA256、DEX和Native明细。版本号不能唯一对应提交；**缺精确源码SHA和对应mapping，不能将它当作313773d的可重现精确前产物**。13个必须保留的入口/脚本/JNI类名在该APK中可见，但这不证明新版动态执行。

## 5. 验证结果与范围

全部验证针对当前未提交工作树；没有用已提交旧代码代替新代码。基线分支只用于显式旧/新对照。

| 验证 | 返回码/证据 | 实际范围 |
|---|---|---|
| `check_behavior_optimization.py` | 0，[结果](equivalence.json) | 相同测试分别编译313773d和当前真实core；640断言；配置二进制/输出一致；51个真实定义ID作为公共订阅owner，20轮正反顺序；中途增删/嵌套/并发/容量/迟到/卸载失败重试；字节码及keep包含证明 |
| `check_project.py` | 0，[回执](validation.json) | 当前配置/备份/生命周期/框架/资源、源集、入口绑定、UI源守卫及已接入专项检查；新增BehaviorOptimizationChecks进入既有入口 |
| `check_payment_page_sdk.py` | 0，[955输入](sdk-validation.json) | 实际全部生产Java/Kotlin及设置页SDK/API102/Compose定向编译；编译期间输入变化0 |
| `RuntimeHookChecks` | 0，[回执](validation.json) | 复用本轮新编译SDK类，再编译当前runtime测试；实际RuntimeServices、observe/after共享、两种关闭顺序/20轮、原生至多一次/异常、安装/卸载失败和相关支付/消息组合（后端为替身） |
| `check_plugin_script.py` | 0 | 真实BeanShell及隔离解释器语义；非合作循环进程退出边界为JVM |
| `check_plugin_services.py` | 0 | 插件API/反射/资源归属/容量/关闭/隔离服务体及20轮；Android平台为替身 |

新测试的“51 owner”不等于51个真实业务安装器均完成设备验证；公共行为与具体宿主分支分别看待。SDK本地使用Android36/API102/Kotlin+Compose2.4.0缓存，发布配置是AGP9.1.1、app compileSdk37、Kotlin2.4.20；定向编译不替代发布链。

首次基线用系统默认JDK21在既有Handler夹具this-escape告警/Werror处失败；改用CI同主版本JDK17后，基线及最终项目检查都0。未改夹具/未放宽告警；编译日志内既有警告保留，不声称R8零warning。

## 6. 尚未验证、暂不修改与未发现问题

- **已定位/已修改/本地已验证**：O1至O4的冗余路径及保持语义的本地范围。
- **已修改/静态等价已验证/发布产物待验证**：O5严格被覆盖keep去重。
- **暂不修改**：宽keep、ABI、依赖、相同内容资源、恢复账本、原参数副本、动态/脚本可触达代码，理由见候选H1至H9。
- **未发现问题（仅限本次检查）**：51入口/预算一致性、当前APK重复定义类、普通main源集混入tests/scripts/docs；不扩展成全项目无泄漏/无死代码。
- **待验证/条件不足**：本轮完整R8及mapping/warning、精确前后APK/DEX/资源/Native、JNI/反射/Hook原生执行、所有动态业务路径和同条件CPU/内存/帧/启动数据。未跟踪CI、未生成本地APK、未操作微信。

## 7. 资源与独立性

缓存准入声明`659456000 / 659488768 B`、余32768 B不变；任务声明142、直接修改声明453不变。它们是准入额度，**不是微信RAM或同时安装的物理Hook实测数**。无新增配置/Hook/线程/任务/后台唤醒。观察Hook仅改不可变快照的遍历方式，不改物理安装、订阅计费、错误隔离和关闭时序。配置归属仍比较完整定义，其他功能不能以同ID伪装进入。

## 8. 交付文件、备份与复现

- 生产文件：上文4个core文件及`app/proguard-rules.pro`。测试/工具：`BehaviorOptimizationChecks.java`、`check_project.py`接入、`check_behavior_optimization.py`、`audit_behavior_optimization.py`。
- 全量文件/资源/功能与构建输入清单在`baseline/`，真实注册入口在`installers.tsv`；本地SDK955输入清单可回溯编译范围。
- 固定备份：`/storage/emulated/0/1-Nice备份/behavior-optimization-20261204/`，含原请求、源码tar、原APK、全部原始日志、5780线索、APK类名、旧/新二进制配置与javap。未提交密钥/签名材料/用户数据。
- `audit_behavior_optimization.py --out <新目录> --apk <只读APK>`可复现源码及ZIP/DEX盘点；`check_behavior_optimization.py --out <新目录>`复现旧/新源码对照。两者均不构建/修改APK。
- 本地检查使用`JAVA_HOME=/usr/lib/jvm/java-17-openjdk-arm64`及其bin优先的PATH。SDK脚本的`NICE_SDK_OUTPUT`必须指向全新目录，避免把旧编译输出误认成本轮。
- 回滚以本次统一提交为单位进行revert，保留后续提交；不要reset覆盖用户后续工作。源码基线tar和已安装APK另行保留。

## 9. 用户统一实机验收

由用户操作：更新后重启微信，覆盖冷启动/配置开关与恢复、聊天消息/滚动/浮窗/四页、相关功能两种启停顺序、脚本插件反射/JNI及退出重开；观察功能未回退。量化收益需相同设备/微信版本/刷新率/温度/操作下前后数据，至少60分钟趋势。

在拿到新版混淆产物及实机结果前，只交付“安全局部优化＋本地验证＋待验收清单”，不宣布附件所述全量优化验收完成。
