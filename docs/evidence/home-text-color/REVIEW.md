# 首页文字颜色接入与资源审查

## 现场与完整生效链

- 固定源码清单：①核查、②实现适配、③最终验证与文档；本轮完成条件和实际结果见 DELIVERY。不是实机验收清单。
- Nice `/root/Nice`，dev，基准 HEAD `0d20f6b49872a2e24d86d4160b72675e6fdbddcf`；来源 `/root/pl` dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 只读，未拉取或修改。既有未提交内容保留，暂存为空，最新约束是不暂存、不提交、不推送。
- `HomeTextColorSettings` 三字段 → FeatureDefinitions 统一 Schema／INCLUDE备份与目录 → SettingsModel/ConfigStore 写入及宿主通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → HomeTextColorFeature → HomeTextColorRuntime.install → 原生绑定 → 比较恢复。
- 仅3180、微信主进程、宿主加载器；无新增网络、存储、位置权限或账户查询。工作线程解析真实声明，业务仅主线程写控件。不满足声明／额度时失败回滚；没有未经核实的备用跨版本定位。
- 路由 `text-color/home`；分组 `text-color` 显示“文本颜色与气泡”，页面／入口共用常量。搜索、已开启目录由定义生成，Nice Material3与共享 GradientEditor；恢复默认写空串。修改共享编辑器参数有默认值，最终 Compose 覆盖全部直接调用者。

## 目标、来源与协作

宿主声明及DEX哈希见 [host-3180-inventory.json](host-3180-inventory.json)，安装前逐个验证精确实例非抽象签名：

|声明类|完整方法|阶段|
|---|---|---|
|com.tencent.mm.ui.conversation.o2|getView(int,android.view.View,android.view.ViewGroup):android.view.View|修改包装，绑定前恢复、原生成功后着色|
|com.tencent.mm.ui.contact.e|getView(int,android.view.View,android.view.ViewGroup):android.view.View|同上|
|com.tencent.mm.ui.base.preference.g0|getView(int,android.view.View,android.view.ViewGroup):android.view.View|同上|
|jo5.i0|a(int,jo5.s,jo5.z,com.tencent.mm.storage.k4):void|修改包装，前恢复、成功后绑定|
|jo5.i0|b(jo5.s,android.view.View):void|成功观察，holder弱身份登记|
|com.tencent.mm.ui.gd|onCreateView(java.lang.String,android.content.Context,android.util.AttributeSet):android.view.View|修改包装，成功后固定通讯录项|
|com.tencent.mm.view.recyclerview.WxRecyclerAdapter|O(androidx.recyclerview.widget.k3,int):void|修改包装，前恢复、成功后识别|
|com.tencent.mm.view.recyclerview.WxRecyclerAdapter|P(androidx.recyclerview.widget.k3,int,java.util.List):void|同上|
|android.app.Activity|onResume():void|FeatureUi共享成功观察，一次性可见列表接管|

保留来源O/P桥接，不换成vv5.s0 E0/F0委派入口。33个判别／取值／宽度／设置业务方法归一化后等价，方法清单、输入哈希和必要适配差异见 [source-diff.json](source-diff.json)，不宣称逐字不改。显式容量拒绝、精确3180声明、Nice资源归属、失败恢复、一次性replay和莫奈交接均单独列为适配。

- 同目标仅会话o2 getView通过SharedHomeSurfaceTargets新增资格，相关直接所有者home_extension／four_page_immersive；其他首页目标、其他所有者和跨管理入口冲突仍拒绝。SharedChatBindings固定扩展外层（0）、首页颜色中层（1）、沉浸内层（2）；普通路径宿主至多一次，失败原样传播且不做成功回调。生产共享管理器六种安装顺序、两种关闭方向240轮通过；同行业务回调在此用明确替身，不能说三个真实renderer一起验证。
- 实际首页扩展、沉浸既有消费者另跑生产安装器回归，覆盖已有直接消费者；Activity成功观察由同一管理器独立订阅。不是全功能无条件任意同开保证。
- 消息文字使用独立状态、标签和配置；两个真实安装器80轮独立启停。莫奈经releaseForeground → protectForeground → 比较恢复 → refreshForeground交接，实际首页renderer和实际Monet生产类80轮验证，绑定边界反射驱动且Android为替身。
- 不读写消息数据库、账户、聊天内容持久化或其他功能去重状态。当前预算／FeatureContext管理器为共享依赖，不改其他功能声明与能力。

## 预算与真实持有

动态编译基准与当前core所得 [budget.json](budget.json)，生成器原文 [budget-report.txt](budget-report.txt)，本轮命令及日志在 final-checks。生成器仅基准替换HEAD的定义／上限，其他core为当前工作树；不是整棵旧仓库回归。

|资源|原申报|增量|当前申报|全局上限变化|
|---|---:|---:|---:|---|
|功能数|33|1|34|256不变|
|缓存字节|102334464 B|4194304 B|106528768 B|102760448 → 106954752 B（98→102 MiB）|
|缓存条目|21756|1|21757|65536不变|
|修改|393|7|400|4096不变|
|通用／转交|1011／412|11／2|1022／414|各8192不变|
|observe／after／scoped|32／205／4|0／2／0|32／207／4|4096／1024／1024不变|
|任务／能力租约|58／42|0／0|58／42|2048／1024不变|

本功能会话资源槽12：七修改＋二after＋二转交＋一个deferred cache。申报是准入权重，**不是实际RAM／Java或native堆测量**。

原剩余425984 B不足以承载新增状态；审查消息文字2MiB、莫奈4MiB、首页扩展及沉浸既有独立所有者，不能合并仍需各自恢复的不同前景／背景基线，也不能侵占清理失败旧代占用，故保留既有额度，只为新增有界状态增加4MiB，上限余量仍425984 B，不通过砍原功能通过检查。

4MiB封套：元数据2097152 B（15×256表、合计1024字段、资源名长度≤256）、恢复所有者1048576 B（≤512，ColorStateList≤32状态／64条件，捕获具体Paint/TextView）、键回调262144 B（更新≤512／清理≤1）、有界遍历524288 B（≤2048节点／深度32／累计65536字符）、弱索引与LRU262144 B（行256、holder256、固定项128、gradient64／单色16等）。这是按对象容量和payload保守加权的代码边界，VM对象头和native shader成本需实测，不能据此声称绝对堆字节上限。

HomeTextColorResources专用平台适配器：Handler主线程一次性post，弱视图参数、合并键；静态512更新／1清理跨代预算防旧债逃逸，无私有工作线程、定时循环、网络或磁盘。FeatureContext.own登记resources和runtime，DeferredCleanup cache确认清理完成才归还4MiB。恢复失败不移除义务，新代拒绝；控制事件重试。弱键值不反向持有页面；状态标签留在宿主所有者上，关闭清除。遍历和反射有上限，但不代表高频耗时已测量；真实帧耗时、GC和内存风险仍待实机。

## 本轮验证与历史失败

最终检查命令、返回码、用时与日志见 [final-checks.json](final-checks.json)，1344个源码／验证／资源输入见 [final-inputs.json](final-inputs.json)，最终无漂移见 [final-input-check.json](final-input-check.json)。本地脚本只调用javac、Kotlin/Compose编译器、静态与JVM；读取已有Gradle依赖缓存不等于运行Gradle。

- 项目：定义、备份往返、格式拒绝、目录／路由、资源与生命周期、守卫通过。
- 首页：九安装点回滚，部分写入、恢复失败4MiB保留／重试，20轮迟到回调；行256/257、所有者／回调512/513、节点2048/2049、深度32/33、字符65536/65537、状态32与条件64边界；不驱逐活跃恢复义务。
- 现有列表（普通／包装ListView／Recycler）、配置重装、无关配置不重装和一次resume；六／八位色、同色两端、原生空值、Neat内部控件替换身份、时间／角标排除均通过。
- 实际莫奈前景交接、消息／首页独立安装、首页扩展与其11关联消费者、沉浸／悬浮恢复、共享管理器与API102 Chain回归通过。Chain、Android控件和宿主方法体为明确替身，不是ART结果。
- 完整427个core/runtime/script-engine Java与254个runtime Kotlin SDK/API102联合编译、全部app/runtime Kotlin与Compose通过，保留既有编译警告，未降低断言。

旧失败不删除，归档于 `historical/`：home-boundaries及-2是把abort触发清理队列误判未释放、以及错误猜测enabled键；修正测试计数与从FeatureDefinitions取真实键后-3通过，没有削弱生产断言。home-monet至-4为平台替身缺View API、TextPaint返回签名等，补与SDK一致的替身后-5通过。后续六位颜色夹具及UI改动已在本轮冻结验证重跑，旧成功不冒充本轮结果。

## 待验收而非完成

Android/R8、真实ART Hook／ColorStateList私有字段访问、实际像素和用户操作均未测；本地完成不能宣布实机成功。用户统一实机验证时按 DELIVERY 步骤，至少60分钟关闭／单开／关联同开／反复启停同条件对比内存、CPU、GC、线程／队列和帧耗时。没有长期内存收益或零掉帧承诺。