# 审计范围、调用链和保留决策

## 覆盖定义（不把索引覆盖率当完成率）

- `baseline/sources.tsv` 逐文件记录所有955个生产Java/Kotlin输入：app114、core124、runtime570、script-engine147；188953行。
- `baseline/features.tsv` 来自执行真实FeatureDefinitions：51入口、538设置、各开关/路由/版本/进程/资源声明；`installers.tsv` 列出51个真实注册项及安装器源文件。
- 全量文本巡检形成5780个Hook、反射、生命周期、线程队列、缓存、I/O、正则和动态调用线索，原始`review-sites.tsv`在固定备份目录；脚本可以重新生成。它包含声明/注释等候选，不是实际Hook数量，不证明每条动态分支已语义验证。
- 对真正修改的公共路径完整核对调用者、状态和异常语义，并用旧/新生产代码对照。其他域以全量静态索引、既有守卫和针对性回归评估；**未逐条运行所有原生业务分支，不能宣称全量语义审计/长期性能/产物前后核对已完成。**
- 用户本轮附件以现有功能正常为行为基准；这是用户确认范围，不补造设备数据，也不把本轮修改转记为实机通过。

## 实际公共链路

1. app SettingsModel → ConfigStore/ConfigCodec → ConfigSchema.validate：独立有序默认值、逐输入validator、不可变结果。O1只删一层临时复制，O4只复用常量正则。
2. HostRuntime.requestRefresh/refresh由控制调度器驱动 → 配置Provider快照 → ConfigCodec.decode → FeatureRegistry.apply → 每功能开关/支持范围/配置变化判断 → FeatureController/FeatureContext → RuntimeFeatures内51个真实安装器。未改变刷新、先后顺序、热配置例外或安装状态。
3. FeatureRegistry.register验证设置归属；FeatureCatalog.enabled验证目录和开关归属。O2用原TreeMap按ID定位，再调用完整SettingKey.equals；同ID但不同版本/validator等不被放行。没有增加另一个索引或配置缓存。
4. FeatureContext.observe/after → RuntimeServices.subscribeObservation → SharedHooks.subscribe → API102成功原生调用 → SharedHooks.Point.dispatch。O3只移除不可变快照迭代器；保存一次volatile读，保持当前轮集合和active检查。专用modify/scoped适配器、原生参数/返回/异常、宿主至多一次均不改。
5. 功能失效 → session guard拒绝旧代 → 逐项清理/DeferredCleanup → unhook成功后归还预算。TaskOwner取消与实际退出、清理失败保留额度与显式重试、能力最后租约释放的语义均保留。

## 按域审计清单

| 域/入口 | 核查证据、风险及本轮决定 | 状态边界 |
|---|---|---|
| core/config、feature | defaults/validate、ConfigCodec、目录和注册器；O1/O2/O4有直接重复构造/遍历/编译证据 | 已定位并修改；旧/新语料、二进制配置及项目配置/恢复检查 |
| core/lifecycle、host | SharedHooks不可变发布；HostEvents COW、TaskOwner/SharedTasks、ResourceScope、BudgetCache/ResourceBudget/HostCapabilities | O3修改；其余必要同步/失败债不删；框架本地回归不代替实机泄漏检测 |
| runtime入口/配置/状态 | NiceEntry→HostRuntime，ConfigStore→刷新；状态与日志容量、收款epoch等实际语义保留 | 未发现足以直接删掉入口/刷新/恢复的证据；不改调用时机 |
| runtime共享适配器 | RuntimeServices及Shared*专用链；observe/after与modify互斥、成功观察、独立关闭、失败回退 | SharedHooks为唯一生产遍历改点；实际RuntimeHookChecks验证公共API102后端替身链 |
| 消息/聊天/媒体/转发/回复 | mention、antirecall、message、chatrecord、chattime、textcolor、bubble、swipe、forward、media、gameemoji、quickread、editmsg、inputhint、menugrid | 全量静态索引+相应配置及共享入口检查；参数双份保存、发送至多一次、原生callback/业务类不删 |
| 支付/通知/资料 | redpacket、transfer、payment、balance、customnotification、profile；数据/账户/网络/持久化和原生I/O | 共享支付/消息异常回退回归；业务实现与权限保持，无证据删除兼容分支 |
| 首页/外观/浮窗 | home、sidepanel、immersive、homebar、homecolor、monet、floating、entryvisibility、avatar、roundavatar、groupbar | 账本快照、图片额度及所有权不改；静态/配置/UI定向编译覆盖，不冒充像素/滚动/内存验收 |
| 群聊/统计/监控 | membertitle、grouphistory、realtail、groupleave、grouprename、groupstatistics、frienddirect、conversationanalysis、chatname | 设置/协议/目录/数据库等现有项目检查；队列/去重/保护期语义保持 |
| SNS/黑科技/退出 | sns、snsfake、restrictions、terminate、quick_settings | 动态查找和原生触发保留，不把不在静态调用图内当无用；业务与版本3180不改 |
| 插件/脚本解释器 | runtime/plugin、script-engine bsh反射/动态加载/JNI入口 | 只去重9条严格被覆盖keep；不缩窄宽规则；解释器及服务体本地回归，混淆后实机仍待验收 |
| app/主题/路由/资源 | 114源码、入口资源、图标/manifest；主题、二三级页面和统一配置写入 | 无UI修改；955输入SDK/API102/Compose定向编译，非AGP/R8 |
| 构建/依赖/Native | 四模块Gradle、发布workflow、ProGuard、main资源、当前APK ZIP/DEX | 开启minify/shrinkResources，API102 compileOnly；依赖/ABI/版本不变，缺匹配mapping和新版APK不能做完整前后产物验收 |

## 构建与动态保留

- `NiceEntry`由`META-INF/xposed/java_init.list`载入；`ConfigConnectionReceiver`和`GameEmojiActivity`关联框架；不可按普通Java引用删除。
- `HomeBarUi.create`按字符串加载`com.nice.mm.host.homebar.ComposeHomeBar`及精确工厂签名；保留规则仍在。
- SilkCodec JNI与DexKit/平台path Native库、BeanShell和脚本公开API均保留。源码ABI与APK 4 ABI不削减。
- runtime全包`keepnames`承载错误栈定位，删除它可能改变日志/脚本；当前不收紧。
- 保留所有许可证；不同路径的版本标记相同不等于重复依赖；2组相同XML仍有不同资源身份，未删。
- app直接依赖core且runtime也依赖core是Gradle模块依赖去重，不等于DEX重复类。APK定义类未出现重复，API102只存在类型引用而没有框架类定义。
- 现有APK已经混淆/压缩，但缺对应mapping/构建SHA，不能由其中少量原名类证明全部动态路径安全，也不能用它作为本轮精确前产物。

## 未确认项目与后续测量

1. 动态脚本可触达范围、宽keep的实际冗余、依赖resolved图与R8使用/移除报告：待匹配构建资料，不修改。
2. 滚动/高频消息/头像重绑/浮窗场景热点、锁竞争、长期缓存和线程趋势：无同条件CPU/分配/GC/PSS/帧数据，未证明性能问题已清除。
3. 本轮无新线程、队列、Hook点、监听器、配置或后台唤醒；无缓存额度增加。仅新增一个固定Pattern元数据，Matcher仍每次独立，无宿主引用。
4. 用户实机统一验收：冷启动→功能开关/配置恢复→聊天与滚动/浮窗→关联功能双向关闭和重开→插件反射/JNI；至少60分钟同设备/版本/刷新率/温度与操作的前后比较。保留基线APK，不以主观更顺或JVM替身结果量化收益。
