# Nice 1.0.91（100）：莫奈滚动与聊天首绘修复

基准为本机 `dev/b8978da9af3d75a9e968633a4af4f9f9126e545d`，开始时与 `origin/dev` 一致，工作区干净。用户确认理解后授权定位、完整审查、完善修复、优化和统一中文提交推送。

用户反馈：启用莫奈后微信上下滚动明显掉帧；每次更新并重新进入微信后，聊天气泡先显示原生状态，再于不到一秒内着色。旧版这两项按用户反馈登记失败。没有本轮设备帧时、ART堆栈或逐帧视频，以下定位是可复现的源码路径，不把它们认定为每次实机现象的唯一归因。

## 原因与实现

| 可复现原因 | 修复及保留的规则 |
| --- | --- |
| 构造和原生Hook完成后仅异步补绑Launcher；已打开窗口可能错过生命周期通知，聊天布局因窗口未登记直接返回。 | 在已附着且合法的窗口内，解包有限Activity上下文；DecorContext仅暴露Application时只接受与当前Launcher精确相同的decor。布局成功后同步补绑并执行原有预算批次，停止／销毁／外窗不准入，已补绑窗口不再由异步启动重复扫描。 |
| RecyclerView直接挂载缓存行可以绕过onViewAdded；原布局回调只有脏根时执行，因此没有收到通知的新行被漏掉。 | 每窗口弱缓存当前聊天列表的直接子项身份（最多384），只在成员变化或已有脏根时遍历；直接挂载着色，直接移除安排对应子树退休，稳定布局不再扫描整行。 |
| 每次移除行触发最多2048条全账本扫描，瞬时重新挂载仍扫描所有活跃记录。 | 绘制与退休共用32根队列，仅遍历移除子树；重新挂回合法窗口整棵跳过；48节点分批、深度／队列溢出才做有界回退。每合并批失败记录试一次，新移除目标不被吞掉。 |
| 明确不需映射的文字／纯色背景仍创建State、账本收费、克隆背景后再删除。 | 先检查有限状态颜色和已核实背景能否映射；语义色不创建恢复记录，不重复克隆不变形状。未附着控件和稳定无映射setter尽早返回。暂停交接需要的弱记录仍保留。 |
| 每个脏批次新建遍历Node、列表和身份表，并全量prune活跃记录；删除State线性查找和移动数组。 | 复用384候选／32根／48层工作区并在finally清掉强视图引用。非重叠根无需身份去重表。ReferenceQueue只回收GC通知的记录，每次最多48条；索引交换删除，不扫描所有活跃记录。 |
| 32根及离屏根溢出后扩大成整个decor；GONE分支仅因滚动也重扫。 | 合并到实际共同祖先，裁剪聚合根替代原有叶子，弱暂存数量仍不超过32；只含未显示控件的聚合仅响应布局，真正离屏可视控件仍响应滚动。稳定聚合复用，全部进入视口后移除监听。 |
| 稳定TextView int setter每次重新创建原色和映射ColorStateList。 | 复用原值、色板、角色及有效背景均相同的映射；宿主仍调用一次，语义色／背景／角色变化失效；写入后的实际对象更新比较恢复记录。沉浸Token相同所有者不重复创建WeakReference。 |
| 纯色聊天图像只比较Drawable身份，忽略宿主原地更新；关闭可覆写宿主最新颜色。 | 比较身份和实际颜色，后写另立原生基线；关闭只恢复仍属于本功能的值。 |
| 系统栏只把精确0视作透明，同色板刷新忽略宿主后写；系统栏错误可阻断其他视图着色。 | 保留所有非不透明栏的颜色／alpha及图标策略；校验实际栏色和图标掩码后才短路。栏写入异常隔离，其他已准入视图继续处理。 |
| Neat正文、背景、标题可能先写字段／Drawable，再因后续原生回调失败；旧代码成功返回后才记恢复信息。 | 保存实际部分颜色写入，背景／标题在第一处可失败写入前登记候选快照；恢复仍比较当前值，宿主异常身份／次数保持。已无标题写入的预留及时释放，账本释放失败不丢掉记录。 |

构造／资源模板和Hook尚未完成前的极早绘制仍属于启动时序边界；本轮不等待后台准备或阻塞主线程来保证它。新回归覆盖的是Hook已就绪、异步首页补绑尚未投递的窗口，以及漏掉新增通知的缓存行。实际更新后首帧还需用户复测。

## 完整审查范围

八个莫奈生产文件逐段核查：`MonetServices.java`、`MonetSurfaceHandoff.java`、`MonetColorPolicy.java`、`MonetChatSkins.java`、`MonetFeature.java`、`MonetSettings.java`、`MonetPalette.java`、`MonetPage.kt`。并核对FeatureDefinitions／RuntimeFeatures／HostRuntime配置链、FeatureContext代际、缓存／任务预算、RuntimeServices共享管理及沉浸交接。

配色策略、系统／自定义色板、预览、九项备份、已核实的自绘开关／正文／图标／气泡／卡片规则继续沿用。图片、视频、头像、未知纹理和支付等保护区域保持原有分类；没有新增资源ID、宿主白名单、Canvas或全局资源Hook。本审查不能证明未知宿主绘制实现没有缺陷。

## Hook、独立性及预算

- 仍为微信3180主进程、应用宿主ClassLoader、本代FeatureContext。18修改／最多7个成功观察、3转交句柄、28总句柄、单任务、`FeatureBudget(18,28,3,0,1,20480,4MiB,0,7,0)`保持。
- 变化仅在既有onViewAdded／onViewRemoved、字体／颜色setter、ChattingRecyclerView.onLayout及背景／标题成功观察回调语义和内部队列。方法签名、修改独占管理、成功阶段与宿主一次／原异常规则不变。
- 同目标核查：View.setBackgroundDrawable(Drawable)、View.setBackgroundColor(int)、LauncherUIBottomTabView.setTo(int)与沉浸复用原成功观察。其他修改和聊天onLayout未发现新的生产同目标所有者；没有扩展RuntimeServices共享准入。
- 间接关联：沉浸的背景／聊天图像／系统栏交接、首页扩展／侧屏／置顶分组Root排除，以及既有触摸共享消费者。使用现有实际管理器与消费者回归，详见最终日志；任意可信插件的额外反射副作用不在这次结论内。
- 4MiB恢复账本、2048弱记录、1024字节基础记录、32共用待处理根、每窗口至多32裁剪弱根、384可见候选、48深度／退休节点、4096遍历界限不扩大。新工作区和弱直接子项缓存有固定容量；这些是资源界限，不是单帧耗时或进程总内存承诺。
- 关闭先失效，清除监听和任务并分批比较恢复；失败记录与DeferredCleanup归属继续保留，旧代未清完不重装。关闭／重开、配置变更、迟到回调、额度拒绝及卸载失败重试保留回归。

## 旧版对照与本地证据

`python3 -B scripts/check_monet.py --production-revision b8978da --performance all`归档真实旧core／莫奈生产源码，使用本轮相同JVM平台／宿主夹具。原始退出码1，11组新回归全部失败，其中部分写入组的Neat／背景／标题三个子例均失败，见[旧生产日志](old-production.log)。

确定性工作量对照：移除一行旧版读取120个无关活跃记录的父级共240次，新版相关回归要求0；80次稳定文字setter旧版构造240个ColorStateList，新版只保留80个原生构造。120个语义色行／24轮写入要求无临时State、无待处理任务；64个脏根／裁剪根仍覆盖，120次GONE-only滚动不安排绘制；缓存行直接挂载／移除24轮无新增资源加载或账本增长。这些不是实际CPU、GC暂停或掉帧测量。

最终三条验证命令全部退出0：完整莫奈[monet-final.log](monet-final.log)、项目[project-final.log](project-final.log)、SDK／关联协作[integration-final.log](integration-final.log)。真实旧生产最终仍退出1且11组均失败，见[old-production-final.log](old-production-final.log)。1172项最终非文档输入在全部检查期间无变化；SDK／消费者另外1051项输入无变化。命令、原始退出码、冻结输入及依赖指纹见[validation.json](validation.json)、[final-inputs.json](final-inputs.json)、[integration-inputs.json](integration-inputs.json)和[dependencies.json](dependencies.json)。

首轮完整莫奈回归因新的候选筛选漏保留沉浸先开暂停背景的弱归属而失败，保留[monet-initial-failure.log](monet-initial-failure.log)；补齐后原回归通过，没有删掉或放宽断言。SDK便携入口首次遗漏现有`fixtures.update(balance())`合并，编译前KeyError，保留[integration-initial.log](integration-initial.log)；补齐原合并步骤后实际SDK与原消费者断言通过，见[integration-retry.log](integration-retry.log)。最后收紧裁剪聚合弱根数量并去除重复返回后重跑完整最终检查。Kotlin控制台Jansi的Linux库在Termux缺少libc.so.6时打印警告并回退，编译退出0；该警告不属于微信／ART运行异常。

## 平台与交付边界

SDK检查编译全部408个core／runtime／script-engine Java及220个runtime Kotlin生产文件，没有生产类替身；后续原生／平台调度、Bitmap解码、API102 Chain及微信声明图为明确JVM夹具。保留的3180签名来源继续使用，当前环境没有原始DEX／反编译树，未把其字节重验证记为通过。

没有运行Gradle、构建APK、操作微信／手机或追踪CI。新版本像素、ART、Android/R8、实机帧耗时、更新后首帧、同条件多开与至少60分钟CPU／GC／内存趋势均待验收。用户本次反馈不能转记为新版通过。

源码清单：①定位②实现③最终本地验证已完成3/4；④统一中文提交／实际origin/dev同哈希／干净工作区及提交输入核对。实际满足Git交付条件后计4/4；以包含本记录的提交和最终回复提供Git凭据，避免在提交内写入自身哈希。
