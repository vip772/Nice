# 第02项资源审计（本地实现已推进，最终核准阻塞）

目标分支 dev，HEAD fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1；沿用独立git-dir，保留历史全部未提交修改。第01项保持已完成，第02项不能计入完成数，当前1/10、原六阶段0/6。未提交推送、未Gradle/APK、无CI及实机验收。

## 资源与额度

所有owner额度按feature ID累计，不能以重开代次绕开。global表示同一进程/类加载域中跨代静态预算，不表示跨Android进程共享计数；RuntimeServices普通任务与缓存域属于该运行时实例。

| 域 | 单实例/单功能上限 | 全局/跨代上限 | 归属与关闭 |
| --- | --- | --- | --- |
| 原生修改Hook目标 | PaymentHookRegistry 32目标、128回调；组件32键 | RuntimeServices paymentTargets 64总/32 owner；同runtime修改目标64总 | FeatureContext Session持实际unhook句柄；失败保留目标与额度，旧代未清理禁止重开 |
| 组件Hook订阅 | 每组件32；按feature共享32 | PaymentResources 64总/32 owner | 组件ResourceScope逐项退订；成功后归还permit；失败保留句柄重试 |
| 平台归属句柄 | auto_redpacket 64 | PAYMENT_HANDLES 128总/64 owner | RuntimeServices.own；DeferredCleanup确认真实完成后释放，否则Session保留 |
| Session与组件释放清单 | Session取正式FeatureDefinition.resourceLimit（第08项未定义）；组件128 | 获取端仍受句柄/Hook预算约束 | 首次失败保持FAILED；显式close或下一enable先重试旧scope，无轮询 |
| 主线程业务回调 | 单队列128、feature合计128 | 静态256总/128 owner | KeyedCallbacks；取消清捕获，运行中至真正退出继续占额 |
| worker | feature 4个在途 | RuntimeServices 2线程/32队列，128 owner | SharedTasks/TaskOwner；关闭取消排队，运行中归属不提前释放，空闲线程15秒退出 |
| 配置事务 | 每代32，串行最新配置 | 静态64总/32 owner | PaymentTransactions；close拒绝新任务，已执行事务真实返回后归还 |
| UI | 每实例32监听、128弱点击身份；feature 2实例 | 静态8实例总/2 owner | UI主线程移除监听；线程投递或detach失败保留permit与句柄，明确完成后释放 |
| 铃声 | 每实例4；feature 4 | 静态8总/4 owner | worker读取，主线程play/stop；加载中或stop失败继续占额，完成后释放 |
| Toast | feature 4 | 静态32总/4 owner | 主线程cancel；投递失败/取消失败保留至close重试 |
| 系统通知及PendingIntent | feature16 | 静态32总/16 owner；清理池1线程/8队列/8 owner | worker发布/取消；close后在途发布自行回滚，失败保留entry与预算 |
| State | 每表512，8MiB/代；request及packet各2MiB；recent30 | 静态StateCapacity父预算16MiB | FeatureContext持有State；同步复合接纳/回滚，close全表及字节归零 |
| 回复计划 | feature32链/2MiB | 静态64链/4MiB | PaymentReplyCapacity；结束、拒绝、close释放；执行中计划真实退出前保留 |
| 统计与通知恢复 | 各64待恢复事件、每条4尝试、有限公平合并唤醒 | 各自core静态/实例预算按实现 | FeatureContext持有恢复器及队列；关闭停止唤醒，拒绝明确返回 |
| 新群revision | 512条/1MiB | 静态2MiB父预算 | FeatureContext持有revision/recovery/mainqueue；旧代回调拒绝 |
| 通用元数据缓存 | 每cache64项、feature1MiB | runtime总8MiB | FeatureContext Session持有；不新增静态宿主对象缓存 |

预算证明仅覆盖显式接纳范围，不将host-owned请求对象整个图误报为已测量字节，不把静态额度称跨进程总量。所有超过额度均明确拒绝或触发安装回滚；不使用淘汰在途请求释放容量。

## 已落实修复

- PaymentHookRegistry将外部原生安装移出registry monitor；在安装前预占target，安装完成后检查关闭/活跃状态，关闭交错不发布回调；失败统一封闭并在锁外回滚。新增另线程关闭registry并join的回归，原锁内安装会超时。
- PaymentResources退订成功才释放订阅permit，不在finally提前释放；重复close继续清失败资源。
- ResourceScope增加仅红包路径启用的失败保留模式；普通scope保留既有行为。保留Throwable失败或DeferredCleanup未完成的句柄，FeatureController保留旧scope并拒绝跨失败资源开启新代；明确close或下一次enable可重试。
- RuntimeServices.own和UI/铃声/Toast/通知/组件实现DeferredCleanup：异步线程清理仅排队不算完成。Session保存负责重试的wrapper，实际完成后才归还通用handle预算。
- 根destroy不再第一次关闭后永远跳过全部后续清理尝试；每个组件仍单独隔离异常。

## 实际Hook声明证据与未闭环依赖

使用安装APK的既有DEX/smali证据与本机/system/framework/framework.jar只读副本核查：UI14 + WCDB6 + 设备Android SQLite6 + 消息fallback2 + scene4 = 32；详见step02-resource-inventory.json。设备framework SHA256和方法签名已记录，原先仅SDK声明数量的证据缺口已补。DEX原始方法表用于声明核对，候选锚点扫描不作为业务指令执行证明。

当前32正好占满现有32目标和32组件订阅额度。允许新签名只会显式拒绝并回滚，不能声称额外接口仍有容量。当前根类仍调用旧WeChatApis.message().observe及chatroomChanges，实际共享原生Hook数未知；第03项替换这些宿主接口后才可对实际安装分支重新计总数。第08项的FeatureDefinitions/RuntimeFeatures正式红包安装器尚不存在，Session resourceLimit未定义，因此“最终安装路径全部资源与预算充分性”仍不能核准。

不能将这些依赖标为已完成，也不能通过删除正常订阅、盲目增加Hook容量或编译替身掩盖。需要先在后续对应项完成真实接口/安装器，再回到本项复核；顶部固定清单禁止未核准即跳项，当前保留第02项阻塞，不将其计入完成数；后续需结合真实接入消除依赖后复核。

## 验证边界

step02-results.json记录本次13个实际检查返回码；另step02-inventory.log记录设备声明/预算清单校验。初轮foundation/ui因DeferredCleanup继承AutoCloseable的try警告在-Werror下失败，已用明确接口警告标注并完整重跑，失败日志保留为step02-initial-*。API102/SDK、core、真实业务JVM回归使用明确平台替身，不表示Android/R8构建或实机执行验收，更无长期内存收益证明。


## 本次续接复核

已实际读取最终step02-results.json，原13项返回码全部为0，审计文件完整存在。
补充修复ResourceScope清理快照与拒绝句柄清理中的在途计数：size在真实清理返回前保持计额，避免并发close误判为空；新增阻塞清理线程回归。

仍未核准的本项问题：retry模式在被拒绝句柄清理失败时继续保存句柄，保留队列本身未设独立硬上限。生产获取端虽有平台/Hook预算，尚未形成根安装路径的总量证明；不能称ResourceScope自身具有严格容量保证。应在获得最终安装调用链后，核实是否全部先预留额度再创建平台资源，或提供有界的失败句柄归属方案。根聚合组件全类型、安装/关闭锁序也仍需真实接口接入后的联合验证。上述均保留未完成。

当前核准1/10、原六阶段0/6；未提交、未推送、未Gradle/APK、无实机结论。

## 本次资源获取预留修复
新增ResourceScope.acquire，先占清理slot再调用外部获取，容量满或关闭时拒绝创建。Slot在获取中关闭时继续占额，迟到句柄回滚失败保留重试；外部close在slot锁外执行。FeatureContext的modify/observe/after/scoped/listen和PaymentResources Hook订阅接入预留。清理快照加入inFlight计数，避免并发size误判空。回归涵盖100次拒绝均未调用获取器、失败close重试、获取途中close与迟到释放、阻塞清理计数。
旧own后置转移尚存在（平台构造及旧订阅），不将acquire路径容量证明推广到全部旧路径。最终根组件联合验证及03/08依赖保留。按用户授权可开始第三项，第二项仍不计入完成数。未提交/推送。
