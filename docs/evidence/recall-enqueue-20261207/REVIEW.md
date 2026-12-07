# 防撤回提示突发容量修复及统一交付
## 范围与证据
基准 dev@a78e3d02b829b2718558952096c658109cc1c1a5，版本保持1.0.139（148）。按用户最新授权：先完成朋友圈卡片，再处理本次报错，两项统一中文提交推送。卡片原始审查与历史失败保留在[卡片审查](../sns-card-20261207/REVIEW.md)。本记录的检查不代表实机验收。

设备两条错误为2026-12-07 21:32:28.034和21:50:09.998（+0800），`feature.lifecycle.anti_recall / RejectedExecutionException / RecallNotices.enqueue:191`，当时状态仍为ENABLED。已安装Nice1.0.139／148，19:37:22更新；新朋友圈卡片未构建、未安装。读取的只限脱敏运行状态及安装元数据，不读取聊天、联系人、配置或截图内容。

只读复制已安装APK后，DexSQL查方法→JADX选择类→baksmali核对准确DEX分支：`pending.size() >= 4`跳转至构造`RejectedExecutionException("Recall notice capacity")`，`.line 191`正对应构造指令。见[脱敏元数据](device-evidence.json)、[Smali摘录](installed-capacity.smali.txt)。不是线程池拒绝，也不是`sns_anti_recall`；不能用工作树Java当前第191行解释已安装APK。两次积压到四条的具体操作、耗时和真实峰值没有采集，不推定已观察到这些时序。

旧生产代码运行新增阻塞worker回归，在第5条明确失败（`burst-old`, exit1），证明四条排队上限会提前拒绝。完成紧凑队列后，64个跨会话回归又暴露RecallRecords的64个逐房间缓存项与通知／数组缓存共享64槽冲突，出现4条Resource budget exceeded（`records-slots-old`, exit1）；这是本地确认的关联缺陷，未声称设备这两条日志来自该分支。没有改小测试场景绕过。

## 修复与资源依据
生产仅修改`features/antirecall/RecallNotices.java`和`platform/RecallRecords.java`。
- 排队身份改为(talker,id,local)元组，pending／Notice共享同一身份；只在worker创建原协议identity，完成身份也使用元组，不重复保存talker及canonical长字符串。发送人解析先保留原先512字符窗口和中／英优先级，再只保存姓名前缀及撤回标记；`recallName`／模板展开、数据库读取、持久化identity及原生插入协议不变。
- pending最多64条、20KiB权重（包括执行中），每条`256+2*(talker.length+prefix.length)`；计数／字节任一到限明确拒绝，不驱逐已接收项，不静默丢错。相同身份合并、不增加载荷；长talker和姓名先由字节限额拒绝。单个共享池drain合并记录恢复，未增加线程、任务槽、重试或轮询。
- 通知状态仍单槽64KiB：pending20KiB + 完成身份64×(128+2×256)=40KiB + 共享容器／account／单次身份等4KiB。256单项固定权重覆盖Identity／Notice／字符串头／节点及队列引用；持有姓名最多265字符，不保留完整宿主事件文本。此为保守准入权重，非ART实际RAM测量。
- RecallRecords把64个会话digest移入同一个受计费的有界状态封套；保留64项及原满额清缓存后重算行为，不减少8192持久记录能力，不改变SHA-256算法或磁盘格式。超长会话不进缓存；关闭清空map。避免逐会话缓存项与其他状态争抢槽位，仍由FeatureContext cache／own统一归属，没有未计费私有资源。
- 补足原记录权重未覆盖的加载／持久化scratch：4主数组+2索引数组+4加载／快照数组，峰值10×8192×8；加载先清旧索引，mark重建为8数组、persist为10数组，不叠加不存在的并发I/O。加1024基础、64×640摘要、2048map封套后699392B；之前数组基数394240B、摘要按需另计。通知加记录合计764928B，仍在防撤回原1MiB内，余额283648B留给原内容Schema等；真实组合安装亦通过。不是申请更大功能／全局额度来掩盖拒绝。
- 关闭清除未开始项并逐项归还pendingBytes，执行中身份和64KiB封套保持至TaskOwner实际退出；任务拒绝回滚、插入失败释放身份及字节，迟到回调不重新提交。原永久记录和已插入系统提示保持，不因关闭清空用户数据。

防撤回FeatureBudget仍四任务／64缓存项／1MiB；通知实际仅一个任务。原共享2worker、总147任务、Hook／句柄／白名单无变化。朋友圈新增520KiB仍按[卡片预算](../sns-card-20261207/REVIEW.md)登记：全局779862016／上限779894784B，余32KiB；本次日志修复不增加总申报或上限。所有数字均是准入权重，不是进程内存收益。

## 完整依赖与独立性
`AntiRecallFeature`他人撤回拦截、`SelfRecallProtection`成功回调→enqueue→受管drain→原insert／RecallRecords.mark→原生系统提示及标记刷新。可选提示失败仍报告，但不能逃逸触发适配器回退成原生撤回；他人撤回仍拦截，自己服务端完成／媒体保护原语义保留。数据库写入、系统消息、聊天行绑定与页面resume共享目标和阶段未改。

关联理由：聊天防撤回与红包／收款共用受审数据库和系统消息适配器，与艾特／详情／复读等共用聊天绑定；SNS通过既有数据库适配器间接相关。已复验真实RuntimeServices支付／防撤回共享、系统消息、20轮启停、87目标余额组合80轮和SNS全套。卡片新增目标属于SNS Improve，不与本次chat队列共享状态；真实SNS安装器组合179断言及首页公共绘制59600断言保留。HostRuntime／插件／公共TaskOwner及共享Hook管理器未改，复用卡片阶段对应有效证据，不做无依据的全功能排列组合。

## 配置、持久化及失败历史
本次日志修复无新配置、数据库表／磁盘格式／附件或宿主通信变化。记录二进制magic、8192上限、磁盘摘要及原reserved identity保持，旧持久去重／账户切换／新代恢复全部复验。朋友圈唯一Boolean默认false／INCLUDE；真实前版a78e3d0与工作树均format3，直接存储／备份8案例，format2历史另2案例显式转换，4附件保持，非法输入／失败原件保留及诊断隔离通过。最低已发布兼容基线仍未建立，不声称任意历史APK直接降级。

`recall-payment-final`首次发现跨会话槽位冲突；`recall-payment-final2`通过后，复核补齐scratch权重并产生新SDK3。`recall-payment-final3`发现旧恢复夹具在同一活跃context手动close后又创建第二份完整记录，旧cache预留未随manual close释放。改用真实关闭的独立seed generation写入后，再在当前generation恢复；不扩大测试／生产额度、不删除恢复断言。`recall-payment-final4`全部通过。全部失败日志保留，未将定位尝试当成最终通过。

## 当前验证与交付
实际命令、返回码和筛选摘要见[results.json](results.json)，完整原始日志位于固定备份`/storage/emulated/0/1-Nice备份/recall-enqueue-20261207/raw-checks/`。最新完整SDK/API102/Compose为`/tmp/nice-recall-enqueue-20261207/sdk-final3/validation.json`，1026生产输入、55库元数据通过且无漂移，不能拿之前SDK3或SDK2替代当前源码证据。

通过：64条FIFO／重复／第65拒绝、20KiB长载荷先拒绝、原发送人中英解析、64个最大完成身份与pending共存、64会话digest与全部64共享槽同开及rollover、外部任务饱和回滚、失败重试、20轮取消、运行关闭实际退出计费、持久去重／账户／新代恢复、原生防撤回安装器；朋友圈1572+179断言、首页59600、SNS、支付、余额及配置往返。项目检查及最终输入一致性以results最新条目为准。

没有运行Gradle、构建APK、操作或重启微信、清空日志、跟踪CI。只读安装APK反编译不是构建。DexSQL最后核验datasets为空，无遗留worker。Android/R8、ART、朋友圈实际显示／触摸、突发提示与错误消失、覆盖安装及至少60分钟同条件RAM／GC／CPU／帧耗时仍待用户实机验收，两项新版实机0/2。早前独立`config.connect SecurityException`仍未定位，本修复不算其闭环。

本地交付清单①原生合同②实现③卡片验证④日志修复已完成；⑤最终验证、备份、统一提交推送以固定备份`git-close.json`实际联网回执为准，不能将本文预写说明当作已推送。
