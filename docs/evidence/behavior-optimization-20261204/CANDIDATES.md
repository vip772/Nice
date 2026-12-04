# 候选优化与决策（先登记，后修改）

基准：dev / 313773dae2406cab668c958d5a5ff7d3dc2def91，原工作区干净。
全量入口：51 功能、538 设置；955 个生产 Java/Kotlin 文件（188953 行）。
登记发生于生产修改前；最终实施与验证状态见 REVIEW.md。静态搜索不证明不可达。

| 编号 | 现实现、证据与额外成本 | 使用关系/决定 | 预期收益、风险与验证 |
|---|---|---|---|
| O1 | ConfigSchema.validate → defaults 新建 TreeMap/只读包装 → 再复制一棵 TreeMap；ConfigCodec.encode/decode、FeatureRegistry.apply、FeatureCatalog.enabled 都调用 | 使用明确；复用私有可变默认值构造函数，只构建一棵树，不缓存配置 | 每次验证减少一棵 538 项树及一个包装；保留排序、独立返回值、异常和校验顺序；旧/新真实源码同语料与全配置回归 |
| O2 | FeatureCatalog.enabled 在每个入口/开关上 keys().contains；FeatureRegistry.register 用 containsAll。keys 是 TreeMap.values，逐项线性扫描 | 使用明确；以键定位后仍比较完整 SettingKey，不只比较ID | 注册与目录选取由最多 O(K*N) 比较降为 O(K*logN)；必须拒绝同ID但不同元数据/validator；检查全部51入口、缺失/外来键/重复登记/启停 |
| O3 | SharedHooks.Point.dispatch 对 volatile 不可变 List 用 enhanced-for，每次取得 Iterator | 使用明确；只改为一次读取同一不可变快照后按下标遍历 | 消除源码/Java字节码层的iterator请求；是否被ART/R8早已消除待测；必须保留中途订阅、关闭、重入、异常隔离及并发快照语义 |
| O4 | ConfigSchema 构造逐键 String.matches 编译同一固定ID正则 | 使用明确；预编译为单个不可变 Pattern，Matcher 仍每次独立 | 每次标准schema 538次编译变为类初始化1次；不增加动态缓存/额度，保留同一个正则与整串匹配；边界/Unicode/并发/异常验证 |
| O5 | proguard-rules.pro 的 plugin.** { *; } 完整覆盖后续9条 PluginApi/Data/Files/Http/Ui/Messages/Code public成员规则 | 使用明确；仅删除严格被覆盖的9条，保留宽规则、ContactPage及所有动态入口 | 等价规则去重，不声称APK或运行速度收益；集合包含证明＋现有APK名字核对＋插件回归；本轮新版R8/ART仍待验证 |
| H1 | RuntimeServices.modifyExclusive 保存 original 与 arguments 两份参数 | 不改；模块失败回退原参数、宿主至多一次的必要语义，不是已确认冗余 | API102/异常保护不能为减少分配删掉 |
| H2 | SharedHooks 订阅变更复制列表；HostEvents 使用 CopyOnWriteArrayList | 不改；分发快照/线程与回调重入边界，不能直接遍历可变列表 | O3仅不可变List，不套用到COW列表或可变窗口账本 |
| H3 | FeatureRegistry.apply 创建独立功能配置快照，FeatureController/TaskOwner保留失败与未退出资源 | 不改；重装判定、旧代隔离、实际退出计费均有业务语义 | 不用关闭标志替代实际退出，不移除重试和兼容分支 |
| H4 | Monet/沉浸/浮窗/气泡/头像恢复账本、跨线程回调、有限扫描 | 静态审计线索，不做无设备证据的激进合并/缓存/删除 | 已正常功能保持；长期性能和原生交互仍需同条件实测 |
| H5 | bsh.**、runtime.plugin.** keep范围宽；runtime.** keepnames | 不收紧；BeanShell反射、脚本公开接口/实现类、诊断栈名分别依赖；没有匹配mapping与本次R8产物 | 不把grep无引用当可删，保留动态兼容与错误定位 |
| H6 | material-icons/Compose/miuix/DexKit/DexMaker 等依赖 | 不删；源码引用、平台/动态调用存在，R8已经开启；未有本次resolved依赖图 | 不能用声明重复或较大JAR推断最终冗余 |
| H7 | 四ABI、10个Native文件，silk仅两ARM ABI | 不改；删ABI会缩小兼容范围；JNI/第三方加载保留 | 不直接改APK/DEX/so；按原生兼容边界待验收 |
| H8 | APK中14组内容相同条目：版本标记、许可证、2组XML | 不删；不同资源ID、动态资源路径及依赖元数据不因内容相同而等价 | 仅登记，缺R8/resource调用证据；许可证保留 |
| H9 | 测试夹具与诊断文件数量大 | 未发现标准main源集错误包含tests/scripts/docs；正式运行时诊断/脚本API不是测试遗留 | 不删除必要诊断；名称混淆后的全面归属仍需匹配mapping |

## 验证环境记录
首次使用系统默认JDK21运行check_project在既有Handler夹具this-escape告警/Werror处失败（生产未修改）。
按CI固定JDK17重新运行，基线check_project退出0；未改夹具、未放宽告警。原始两份日志保留在固定备份目录。
现有APK来自设备只读复制：1.0.137/146，5658788字节；没有能确认源码SHA的元数据和匹配mapping，不把它冒充313773d的可重现构建。
本地不运行Gradle、不构建APK、不操作微信界面、不追踪CI。构建后对比、R8与设备性能不能算完成。
