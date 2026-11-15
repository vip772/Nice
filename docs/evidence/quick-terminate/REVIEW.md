# 一键强停移植审查

基准：Nice/dev `e24bf571ddc77193c9f88695ffc7e6f4c19f08ca`，初始工作区干净、diff检查0；参考pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`只读且干净。用户授权实现、遵守长期移植规范并统一中文提交推送。Nice 1.0.57选择UI已获用户验收，旧证据原始快照保留。

## 实际生效链和目标

微信8.0.78（3180）主进程，application ClassLoader加载，无DEX运行时扫描／备用动态Hook。

| 目标 | 阶段及语义 | 归属 |
| --- | --- | --- |
| `com.tencent.mm.ui.tools.hd.d(int):boolean` | 独占modify，宿主前仅处理`wg`；主线程检查后复制并附加菜单，宿主执行一次，返回／异常不改 | quick_terminate |
| `com.tencent.mm.ui.wg.onItemClick(AdapterView,View,int,long):void` | 独占modify，菜单位置对应本代row对象身份与ID才短路；先`hd.a()`再本进程kill/exit，普通点击一次 | quick_terminate |

直接反射合同：`wg.s:SparseArray`、`wg.r:rg`、`tg.b:ug`、`ug.c:int`，`ug(int,String,String,int,int)`与`tg(ug)`构造，`hd.a():void`。6类真实声明和DEX SHA256见[host inventory](host-3180-inventory.json)，参考文件哈希与移植差异见[source provenance](source-provenance.json)。HomeUI.o重建／动态数组别名、按position取值和原生标题／图标／计数、dismiss方法体依据见[body evidence](host-body-evidence.json)。安装检查类型、继承、实例性和完整返回／参数，不做猜测回退。

原版pl Feature安装为空，真正逻辑在SettingsInjector；已经迁出为FeatureContext所有者，旧偏好和SettingsInjector全局菜单机制未带入Nice。默认关闭和kill→exit原语义保留，新增即时清理符合Nice资源规范。入口/搜索/已开启名称统一，开关使用Nice PaymentSwitchRow，未新增选择样式。

## 兼容与三条依赖

同目标搜索：现有生产安装器未占用hd.d、wg.onItemClick；跨modify/observe/after/scoped保持框架独占检查，未改任何共享白名单、基础管理器或旧功能生产文件。基类Hook仅wg生效，其余接收者直接proceed。用户动态可信插件可请求任意目标，不据此保证任意脚本无冲突；冲突明确拒绝并回滚，不能覆盖已工作的功能。

调用链：HomeUI先重建wg.s，再进入hd.d，故在精确显示入口追加可覆盖冷启动及每次重建，不需Hook全部零参数boolean或动态adapter类。rg.getCount/getView及点击都按连续位置取值，复制保留原项对象和顺序；原生资源绘制标题／电源图标，不装额外行渲染Hook；保留原Android电源资源，旧pl逐行查找和白色着色Hook不带入，真实明暗主题可读性待实机。nice vip走MainSettingsUI原生代理，菜单所有者无配置／调用依赖，已核查其源码。两入口共享主进程但无共享可变菜单状态。

资源：FeatureDefinitions新增独立2修改／3通用／1转交额度，其他额度全0；专用主线程清理队列跨代1，总菜单记录4弱引用、每菜单32行，无工作任务、IO／网络、线程或轮询。既有十消费者共享RuntimeServices总分区，新增声明不挤占旧owner；组合图115＋2＝117，按实际生产安装器计数。实际主动终止主进程会结束该进程所有功能，属于原业务行为，不用“完全互不影响”描述点击终止之后的状态。

业务状态：独立Boolean且INCLUDE、默认false，统一配置通知／备份／生成目录；无账户、数据库、消息消费、去重或共享选择状态。无关日志配置不重装；反复启停、安装失败和晚到回调隔离。关联组合选择艾特、防撤回、红包、收款、余额、插件、消息详情、快捷复读、N转发、筛子猜拳，因为共用管理器／声明分区与主页面资源，保留旧完整图作回归；未修改资料页／媒体业务，不声称任意全功能排列验收。

## 生命周期与验证证据

项目静态/配置/备份、SDK/API102生产编译、菜单行为与11消费者组合、Compose全部页面/路由、媒体导航测量及运行状态反馈检查以final目录JSON退出码为准。最终输入SHA256由测试前后快照核对；交付前再次核对，证据日志不计入其自身输入。首次失败与快速复核原样保存在attempt-1，不能以快速复核替代最终全量重新编译。最终五组检查5/5退出0，918个生产／验证和说明输入在测试前后SHA256一致；本次SDK与Compose使用新临时目录完整重编译。日志保留既有弃用／空值等编译警告，不计为零警告。最终交付复核只为两份新增验证脚本补文件末尾LF，生产源码未变；前后AST等价和语法检查见[formatting-check.json](formatting-check.json)。

行为覆盖：动态配置复制、HomeUI重建、重复显示、普通点击、行身份伪造、关闭后保留其他行、4菜单／32行拒绝、主线程post拒绝、关闭失败重试、版本不支持、稀疏位置／ID碰撞、双向管理入口冲突、两处物理安装失败回滚、安装中显示保持未就绪、卸载失败实际代际重试、迟到旧回调、至少20轮启停、声明额度耗尽与卸载失败保留重试。组合覆盖双向启停、80轮全图重开、新／旧反向安装失败，保留剩余所有者原生句柄；进程退出成功路径在独立JVM验证System.exit兜底，主JVM用kill拒绝替身。

## 当前交付边界

本地检查结果见[final/results.json](final/results.json)，输入一致性见[final/input-stability.json](final/input-stability.json)；①核查②移植③最终验证完成3/4，④以包含交付记录的统一中文提交、实际远端dev同哈希、干净工作区及提交输入核对完成为准，闭环后源码交付4/4。见[统一交付](DELIVERY.md)。新版实机0/1。Android/R8、真实ART原生拦截、菜单图标颜色／绘制／触摸、实际退出和系统后续重启行为，以及至少60分钟同条件内存／CPU／GC／帧耗时未验证，不计通过。未运行Gradle／本地APK，不操作手机，不跟踪CI。
