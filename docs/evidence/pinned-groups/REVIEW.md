# 置顶分组移植审查

基准：Nice `dev` / `12f246b` / 开始时工作区干净；参考仓库 pl `dev` / `678d1bf`，全程只读。用户授权开始实施并在完成后统一提交推送。版本递增到 Nice 1.0.67（76）。

## 固定清单

1. 核对 pl 原版完整生效链、Nice统一接入、真实宿主声明与关联目标。
2. 保留业务／触发，接入独立功能、配置／备份、API102及生命周期，构建 Nice 二／三级页面。
3. 定向编译、静态及必要行为回归，冻结生产／验证输入并记录命令、退出码与边界。
4. 统一中文提交推送，核对实际远端dev同哈希、干净工作区及提交输入。

最终命令及结果以 [validation.json](validation.json) 为准；生产和验证输入摘要在 [input-sha256.json](input-sha256.json)。Git第4项以实际提交／远端核对为完成凭据，不能用本文件的计划文字代替。

## 业务保留与必要框架适配

保留五固定＋最多五自定义、最多十组／可视六项、标准／悬浮／透明度及数字输入、成员筛选、长按横拖排序、120ms变更合并、原生S2重载、List／Recycler偏移、TaskBar状态和触摸门禁。成员候选保留最近10000会话、已选目录外成员、好友／群聊／公众号／标签、搜索、当前组范围和当前结果全选。

框架替换：旧XC_MethodHook → FeatureContext原生API102；旧独立prefs → Nice Schema／ConfigStore／Provider；旧Miuix → Nice Material3和统一下拉。没有引入pl旧“聊天分组”功能的运行互斥／原生父级恢复依赖。关闭增加明确的无筛选原生重载及可重试清理；资源有界化、查询快照嵌套恢复、缓存锁外构建、大名单后台编解码保持业务语义。

代码入口 `features/groupbar/PinnedGroupFeature.java`；平台适配 `host/groupbar/`；设置 `PinnedGroupSettings.java`；页面 `PinnedGroupPage.kt`／`PinnedGroupMembers.kt`／`PinnedGroupDirectory.kt`。目录／搜索／已开启列表由同一元数据生成，统一为聊天功能中的“置顶分组”。

## 目标身份与协作

支持微信8.0.78 / versionCode3180、主进程、当前Application实际ClassLoader。固定声明需在安装时反射校验；未知／缺失／错误返回类型按失败回滚，不扩大包名白名单。

| 声明 | 阶段和作用 |
| --- | --- |
| `jo5.e.g(jo5.m0):jo5.n0` | 修改型同步作用域；仅jo5.y或po5.l实例建立不可变筛选快照；finally恢复上层快照 |
| `jo5.e.l(jo5.z):boolean`，`jo5.z.d:k4`、k4 username/unReadCount/parentRef | 原生结果后按同一分组及父级语义判断 |
| 三标准SQLiteDatabase后端 `rawQuery` / `rawQueryWithFactory` 返回Cursor | 所选声明中首个String参数为SQL；仅首页加载同步作用域内改写；非目标查询原样 |
| 三后端 `insertWithOnConflict(String,String,ContentValues,int):long` | 横栏成功只读观察，红包修改可共存 |
| 三后端 `updateWithOnConflict(String,ContentValues,String,String[],int):int` | 防撤回→红包→横栏；短路不触发观察，原生至多一次 |
| 三后端 `delete(String,String,String[]):int` | 横栏成功只读观察，红包修改可共存 |
| `ConversationListView.g(int,int,boolean):float`、`ConversationRecyclerView.j1(int,int,boolean):float` | 仅本Session页脚可用空间扣除横栏预留 |
| List `C():void` / Recycler `y1():void`，List `setSelection(int)` / Recycler `setSelectionWithOffset(int)` | 保留原版基线重算与原生选择入口协调 |
| `TaskBarContainer.q(int):void` | 仅当前列表原生offset更新范围同步本Session预留；不改原生参数 |
| 两列表 `o():void`、`q(int,int):void`、List `onScroll(AbsListView,int,int,int):void` / Recycler `u1():void` | 本Session小程序头显隐与状态协调，无滚动查询／树扫描 |
| 两列表自身 `dispatchTouchEvent(MotionEvent):boolean` | 横栏外、沉浸内，仅两个审核功能；原事件、返回与异常保留 |
| `ViewGroup.dispatchTouchEvent(MotionEvent):boolean` | 详情外、横栏中、沉浸内；不把同名覆盖方法混成平台目标 |
| `ListView.setAdapter(ListAdapter):void` / 两列表attach / Recycler setAdapter(f2) | 成功观察，按真实继承声明共享；不修改Header索引 |
| `Activity.onResume`、LauncherUI/MainUI resume、MainUI.F0(int,int) | 成功观察，冷启动补发现与位置更新；有界启动探测40×250ms |

同目标身份依据来自pl当前源码与已保留的3180声明记录（包括Nice `home-side/immersive-install/host-3180-declarations.json`，其中两个会话列表均声明自己的触摸覆盖）。本轮环境缺少原始宿主DEX文件，**没有重新解码／重算原始DEX哈希**，保留旧证据而不伪造本轮重核；实际加载声明、原生ART及双路径触摸留实机验收。

`SharedDatabaseWrites`只扩精确三后端三签名及横栏只读after；横栏经modify／exclusiveModification尝试取得数据库修改权会拒绝。原防撤回／红包顺序和许可保持，宿主异常不改写。`SharedViewGroupTouchTargets`只允许已列三个精确声明；未知所有者、其他重载／覆盖及observe/scoped入口继续冲突拒绝。

## 三条间接影响链

- **Hook与调用链**：数据库包装／后端可能嵌套，SQL marker幂等且快照限首页同步范围；会话写观察120ms合并，列表原生MVVM仍持有版本和分页。防撤回短路不通知；消息、转发、资料页查询不在作用域，不改写。首页扩展的Header和getView不被横栏复用或移除。
- **共享资源**：数据库物理分区由3改9（精确三后端×三写方法），触摸由1改3（平台＋两原生会话列表）；业务订阅各付自己的额度。原有直接消费者在真实管理器/API102代理上回归；独立关闭、额度拒绝与失败清理保留均验证。缓存总预算仍受FeatureResourcePlan；没有借其他功能开关或额度安装横栏。
- **共享业务状态**：不写rconversation.parentRef／flag，不消费红包／转发去重状态；只读当前账户数据库。返回宿主时合并后台核验账户／包装器身份，变化失效本代请求重装。配置热更新仅本功能字段；Theme保护仅本功能视图。成员选择服务有独立页面会话／令牌／分页，未改变其他联系人目录。

## 资源、生命周期与开销

FeatureBudget见功能说明；声明按正常及备用后端并集保留上限，不把候选并集当成实际安装计数。实际安装器回归以显式JVM宿主声明选择路径，记录默认关闭、25轮启停、配置原代热更新和安装失败回滚；实际平台/当前后端目标数仍以实机为准。

主线程回调64上限；Session最多2；SQL LRU64项，联系人快照1项，两者合计65项／4MiB。共享短任务4在途；独立writer1线程／2在途，最多两次延迟重试；候选服务1线程／2在途、128项／128KiB页、20000项／2Mi字符，分页完成释放宿主大名单。关闭先失效，异步UI清理失败保留所有权；旧任务退出前不提前释放任务额度。原生列表恢复失败会重试，不把失效的普通reload当成恢复成功。

热路径无磁盘／网络／解码、逐条日志或逐帧树扫描；SQL tokenization在缓存锁外，选择切换不等待重写。后台与主线程仍有实际CPU／分配成本，未测量不承诺零掉帧。

## 验证范围与边界

最终九组命令：项目核心／静态、完整运行时SDK/API102＋模型／共享／真实安装器、完整Compose、SQL、显式公众号／父级、原生偏移、手势、完整备份archive、HostRuntime状态回归。命令、返回码、日志和输入稳定性见validation.json。

本地已覆盖：五配置完整往返和旧Nice迁移、10组边界与损坏/重复/未知字段拒绝、SQL/增量分类一致和分页、原生偏移不累加及关闭恢复、手势/open/dispose取消、九写目标三方共存720轮、平台三方触摸80轮及双列表80轮、quota拒绝/安装失败/卸载失败重试、既有直接消费者及25轮真实安装器启停。

Android SDK、API102和Compose均用于真实生产源码定向编译；行为层使用明确的Android／宿主／原生Hook JVM替身，联系人域数据边界也为替身。没有执行Gradle／APK／R8、没有操作手机或跟踪CI。真实ART、候选数据库／Binder、像素／触摸、冷启动与后台时间、全部多功能同开及60分钟性能仍待用户验收；不以pl旧实机确认替代。
