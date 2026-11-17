# 朋友圈保留写入同步显示正文提示

版本：Nice **1.0.76（85）**。基准：`dev / fc8ac05145abe550fa8579ea4566ff550c3ea067`，本轮联网核对时与 `origin/dev` 一致。恢复后已核对工作区、差异、项目规范、生产源码及历史证据，保留全部历史未提交修改。参考仓库 `/root/pl` 仅只读，HEAD `678d1bf887926c077eceacdd17f0989f3bd402dc`，工作区干净。

## 用户场景与修复范围

用户反馈整条动态防撤回后正文没有自定义提示，评论行为已确认正常。目标场景：好友发布“测试”，本机已经查看并缓存，好友删除后，本机保留内容并显示“[自定义文案] 测试”。本次将 pl 的保留写入显示规则接入 Nice：支持类型且 `sourceType=0` 时，在同一次写入中移除来源列并同步标记正文，不再仅保留可见性、等待动作11或详情响应才补正文。

这是用户要求的缓存显示偏好，`sourceType=0` 和列表缺项仍不能证明服务器删除。正常带来源位的内容不走此规则；无缓存、未开启前已经删除或非法／超限协议不能补出原内容。本人主动整条删除的物理删除链不扩大拦截。评论生产算法、配置、页面和公共共享适配器均未修改。

## 原生与参考依据

[原生输入](native-inputs.json)记录11个方法及文件／方法SHA256，参考规则位于 pl `SnsAntiRecallFeature.kt` 第300—313行。微信3180路径为 `w5.h → SnsInfo.removeSourceFlag → f2.Y4 → im.ua.convertTo → p2.q → qf5.k0`。`Y4(long,SnsInfo):boolean` 在转换后去除rowid，按 `snsId=?` 更新，完成原生bookkeeping后以影响行数大于0返回成功。

两项先前推断已撤回：

- 真实新版WCDB路径不是绕过旧Hook。`p4` 创建 `kh5.z` 包装新版Database，但 `kh5.z.q → compat.SQLiteDatabase.update → updateWithOnConflict` 仍进入已有compat目标。测试中的Y4-only后端是人为绕过数据库Hook的额外边界替身，不代表3180该方法体。
- `im.ua` dirty字段是输出门控，构造默认相关位为true。之前一次Y4失败使用了替换Hook前的旧SDK，不能据此认定dirty字段是用户故障根因。现在验证脚本使用生产源码及依赖SHA256阻止误复用。

本轮未重新计算原APK哈希，沿用既有官方3180指纹，只读选定反编译文件。宿主二进制及用户数据不提交。

## 生产修改

`SnsMomentHints` 接收本代 `FeatureContext`，处理前后检查活动状态。支持类型的保留写入复制 `ContentValues`，移除两种来源键，同步处理 `contentDesc`、`field_contentDesc`、`content`、`field_content`；输入对象、字节数组、评论attrBuf及未知协议字段保持。未指定类型的部分后端写入只保护可见性，不在高频回调回查数据库。空媒体正文可加入前缀；非法UTF-8、重复字段、错误wire及超过256KiB／4096字段的协议不改写，已有前缀不重复。

`convertTo` 只处理已验证的SnsInfo接收者、非零snsId和支持类型，利用行上已知类型处理dirty输出缺少type列的情况，不补造未输出的content列。返回独立写入副本，不改宿主行本体。三个数据库后端沿用精确共享入口。

原 `removeSourceFlag(int):void` 修改Hook替换为 `f2.Y4(long,SnsInfo):boolean` 修改作用域，绑定具体行对象和ID。转换本身不发布；仅Y4真实返回成功、完成原生bookkeeping后提交发布ID。单个ThreadLocal用finally恢复嵌套／异常。刷新作用域合并ID，外层刷新成功后才派发，失败外层不发布；每个集合最多32ID。脱离Y4的旧后端转换写入也仅在更新行数为正后发布；Y4内部避免重复发布，宿主调用次数、返回值和异常对象保持。

`SnsDeletedPosts` 增加只读发布项，复用原64ID合并队列。它不覆盖排队的删除／可见性决策，重新读取当前正文，只有本代文案仍存在时才发布传统通知及原生Improve UPDATE，不再额外CAS。账号、SNS存储、MVVM数据库身份、旧代关闭和较新正文均保留隔离；独立传统通知失败不抑制Improve。原动作11及详情状态的正文CAS路径继续保留，遇到已经同步标记的正文只发布，不增加第二次写入。

## Hook、资源与兼容核对

宿主精确为微信8.0.78／3180主进程，使用当前宿主ClassLoader和原生API102受管理修改入口。替换目标是实例 `com.tencent.mm.plugin.sns.storage.f2.Y4(long,com.tencent.mm.plugin.sns.storage.SnsInfo):boolean`；继承转换目标声明于 `im.ua.convertTo():android.content.ContentValues`。安装前核对完整参数、返回类型、static／abstract约束和字段类型，缺类、歧义或签名错误按真实失败回滚。仅SNS拥有这两个独占修改目标，本轮搜索未发现其他生产功能占用；动态／评论仍共用 `sns_anti_recall` 注册安装器，同开时动态未就绪仍整体等待，不声称注册级独立安装。

| 路径 | 物理目标与归属 | 容量与语义 |
| --- | --- | --- |
| 动态，含旧主页 | JVM夹具同时提供三后端时22：3共享写、10共享查询、6独占修改、3成功观察 | 不含旧主页为21；Y4替换removeSourceFlag，总数不增加 |
| 仅评论 | 4个独占修改 | 不安装动态正文转换、数据库或Y4 Hook |
| 动态＋评论，含旧主页 | 26：10独占修改、13共享、3成功观察 | 不含旧主页为25，注册session上限32 |
| 真实后端差异 | 按实际加载且声明目标的后端安装；缺失后端跳过 | 三候选同时存在是夹具计数，不能说真实设备必装22／26个 |

声明保持 `FeatureBudget(10,30,2,0,2,128,32768,0,3,0)`，即修改10、句柄30、转交2、任务2、缓存128条／32768字节、成功观察3；不扩大全局／跨代分区。动态旧主页同时开启时独占修改6，评论4，同开10。原工作队列64ID、刷新两个集合各32ID；详情2并发／32待办／每分钟32ID／60秒冷却／15秒超时，近期阅读64ID。只复用原有共享工作线程，不新增私有线程、常驻轮询、业务缓存、页面引用或磁盘索引。

共享写只允许三后端精确 `updateWithOnConflict(String,ContentValues,String,String[],int):int`，固定聊天防撤回→SNS→红包→置顶分组成功观察，宿主至多一次，异常原样传播。查询仍为审核过的十条签名，SNS与置顶分组按SnsInfo／rconversation分表；未改共享白名单或管理器。间接依赖包括原生刷新嵌套写、SNS与N转发的原生存储／事件消费、共享任务池和账号生命周期。N转发无本轮两个独占目标，未更改其协议或参数；真实UI同开仍待验收。

本地关联验证选择SNS共享两种启停顺序各20轮、宿主一次与异常、额度拒绝、安装回滚及卸载失败重试，另复跑置顶分组完整消费者及SQL、宿主启动恢复和状态。高频同步回调仅执行必要的有界协议解析／副本处理，不作额外SQL、网络、磁盘、页面扫描或逐条日志。最大256KiB／4096字段的分配和处理延迟、CPU／帧耗时不能用上限代替实测，长期性能仍待设备测量。

## 最终验证及失败留档

最终六组检查全部退出0、输入一致，结果见 [validation.json](validation.json)。冻结1076项非docs、非Markdown输入，记录六组命令的独立返回码和检查期间输入一致性；完整生产SDK/API102编译必须不启用skip。检查命令：

| 检查 | 命令 |
| --- | --- |
| 完整生产SDK/API102＋七组SNS回归 | `python3 -u scripts/check_sns_recall.py` |
| 宿主启动等待、恢复与回滚 | `python3 -u scripts/check_host_database_startup.py` |
| 运行状态与重试 | `python3 -u scripts/check_host_runtime_status.py` |
| 项目规范、core及配置备份 | `python3 -u scripts/check_project.py` |
| 置顶分组及直接共享消费者 | `python3 -u scripts/check_pinned_groups.py` |
| 置顶SQL | `python3 -u scripts/check_pinned_group_sql.py` |

七组SNS为Install、Sharing、Refresh、Replacement、Improve、Startup、Write。新增Write覆盖三个后端同步正文、继承convertTo、20轮原生刷新→写入→独立Improve模型、Y4成功／零行／异常、嵌套和失败作用域、dirty缺列、转换不发布、账号／存储／MVVM身份／关闭／较新正文竞争、发布失败恢复、队列两种顺序、安装失败回滚及关闭后旧回调。真实安装器、Registry、RuntimeServices及共享适配器参与；Android、微信方法体／协议传输／数据库及MVVM消费是显式JVM替身，不能替代ART或真实删除回包。

[旧生产类失败对照](baseline-recheck.json)从基准重新编译真实旧安装器和worker，其余生产依赖来自当前完整SDK。backend、conversion、page三项新断言分别复现漏正文、转换漏标和独立页面不刷新；不是完整旧项目或实机重建。

历史记录保留：`sns-current-full.log`为前一轮完整编译及七suite通过，`sns-edge-check.log`为输入戳匹配后的夹具迭代；它们不是最终交付替代。`first-release/`完整保留首次冻结批次5/6通过：新增helper缺少FeatureContext，被项目守卫拒绝。之后补入真实代际检查，重新从空SDK编译并冻结输入验证，未放宽守卫。`sns-initial.log`、`sns-second.log`及`sns-fixes.log`、`sns-iteration2.log`、`sns-iteration3.log`、`sns-final-candidate.log`保留早期迭代输出，其中后续Y4断言曾错误复用旧SDK；这些输出既不代表最新实现失败，也不纳入本轮成功证据。编译既有警告原样保留。

## 交付与验收边界

固定清单①原生及参考核查、②修复与回归、③最终本地验证、④版本文档和统一中文提交推送。只有最终六组退出0且输入一致后计前三项3/4；包含本记录的统一中文提交、本地HEAD与联网origin/dev同哈希、工作区干净及提交树输入一致后计源码交付4/4。交付前输入见 [delivery-input-sha256.json](delivery-input-sha256.json)。

本版整条动态实机 **0/1**，历史评论成功不转记为新版动态验收。需由用户实机确认“好友发布→本机缓存→好友删除→刷新显示自定义文案＋原正文”，并观察评论正常、冷启动、两开关组合及关联功能同开。真实服务器回包、Android/R8、ART／UI及至少60分钟同条件帧耗时／CPU／GC／内存待验收，不宣布本次实机故障已彻底解决或性能收益。

本轮不运行Gradle、不构建本地APK、不操作用户手机、不追踪CI或下载产物；pl保持只读。
