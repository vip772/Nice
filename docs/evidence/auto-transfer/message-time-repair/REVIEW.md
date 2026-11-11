# 自动收款消息时间修复

基准：`/root/Nice`，`dev`，HEAD 与联网核对的 `origin/dev` 均为 `0c8f54795da68e576174a79c19a278f0a70ef43e`；开始时工作区干净，`git diff --check` 通过。已重新读取 AGENTS、统一功能清单、Hook 兼容规范、当前生产源码和既有交付证据。此次修复版本配置为 **1.0.28（37）**。

本轮清单：1 现场与宿主证据定位、2 源码修复、3 本地回归与证据整理、4 新版实机验收。前三项完成 **3/4（75%）**；当前第4项等待新版 Android/R8 构建及安装条件，真实转账验收 **0/1**。本轮按用户最新授权与联系人优化统一提交交付，Git结果以实际记录为准；该源码交付不改变本页3/4及实机0/1。此计数只覆盖本次故障处理，不改变历史五项验收或此前自动收款源码交付计数。

## 缺陷与修复依据

用户反馈 Nice 1.0.27 中自动收款开启后，小号转账不会触发。前序只读检查确认微信 8.0.78（3180）、默认收款账户、自动收款开关开启，未设置金额、名单、关键词、禁收时段拦截条件；此次不修改设备配置，也不执行真实收款或退回。

生产 `PaymentMessagePayload` 将创建时间映射到 `pc5.k4.m:I`。真实微信 AddMsg 实现把 `m` 填入 `imgstatus` 日志参数；读取 `o:I` 计算消息时间差，并把 `o * 1000` 与存储消息的 `getCreateTime()` 比较。两者都是 int，仅核对字段类型无法发现错误。

`TransferMessageObserver` 把错误时间传入 `AutoTransferFeature`。对于 `m=1/2` 等非零图片状态，业务把它当作 epoch 秒，判为超过两分钟的历史消息，收款请求在发送前被过滤。`m=0` 又会绕过历史过滤，重启后旧转账存在误提交风险。本轮将字段改为 **`o`**，保留 unsigned 秒读取与既有两分钟边界。

本地真实生产链路已复现旧代码失败、修复后通过。该证据确认源码缺陷及其阻断机制；没有采集用户失败那一条消息的字段值，不能据此断言这就是现场唯一原因或已经恢复真实到账。

宿主证据见 [payload-3180.json](payload-3180.json) 和 [host-dex.json](host-dex.json)。本轮核对 APK 中 classes8/classes11 DEX 的 SHA-256 与既有签名证据相同；前序独立 baksmali 和已有 decoded smali 的字段及关键时间指令一致。两份反汇编使用不同寄存器/标签格式，整文件并不相同，未声称整文件散列一致。

## 实际目标、消费者与开销

功能 ID 为 `auto_transfer`，安装器 `AutoTransferFeature.install`。支持微信 3180 主进程，采用当前宿主 Application ClassLoader，元数据仍在安装工作线程解析，缺失或错误类型继续失败回滚。本轮不增加 Hook，仍由 FeatureContext 接入两条精确目标：

| 声明目标 | 阶段与协作 |
| --- | --- |
| static `com.tencent.mm.plugin.messenger.foundation.a2.b(com.tencent.mm.modelbase.p0, pc5.p35, tn3.e5): com.tencent.mm.modelbase.q0` | SharedPaymentMessages 前置只读快照，然后 proceed |
| instance `com.tencent.mm.plugin.messenger.foundation.a2.c(pc5.k4, Object, int, pc5.p35, tn3.e5): void` | 同上，两个入口的同一转账由独立业务状态去重 |

同目标所有者仍只有 `auto_redpacket` 与 `auto_transfer`，共享策略、订阅顺序、宿主至多执行一次、返回及异常传播均保留。字段读取的全部直接消费者为收款 `TransferMessageObserver` 和红包 `RedPacketMessageHook`；红包不调用 `createTime()`，但安装时依赖同一个 payload 适配器，故复跑红包消息及主检测/数据库去重回归。

三条链路核查：消息快照和历史过滤的时间语义得到修正；两功能的配置、去重、账户代际及业务状态保持独立；任务池、消息队列、缓存和共享 Hook 预算保持原值。生产改动只替换安装时绑定的 Field，不增加每消息反射查找、磁盘、网络、日志、分配、线程、轮询或调度。收款单开仍为4个物理目标、8个通用句柄、22个归属句柄；关联组合仍为31个物理目标。

原有 RuntimeServices 共享消息回归复核两条目标、两种开关顺序、20次启停、容量拒绝、安装回滚、卸载失败保留与重试及迟到回调。完整生产安装回归复核收款独立关闭、红包存活、失败位置回滚和实际资源归零。防撤回和艾特按既有共享数据库/回复插入链选择关联检查；组合中的防撤回/艾特回调仍是目标所有者替身，不宣称四个功能的完整实机联合验收。

## 回归及证据

旧 payload 测试只检查内容、身份、入口、空值及版本，没有断言 `createTime`；旧文档中“时间字段秒值读取”的覆盖描述不成立。本轮补上真实字段语义校验和 unsigned/零值读取，并保留历史日志。新结果写入本目录，不覆盖旧红包证据。

新增完整生产链路回归复用实际安装套件，执行 `RuntimeServices → SharedPaymentMessages → PaymentMessagePayload → TransferMessageObserver → AutoTransferFeature/parser/rules → WeChatTransferApi → PaymentNetwork`。Android、宿主类/请求/网络队列及 API102 原生边界使用显式 JVM 替身，Nice 上述生产组件没有替换。安装阶段仍禁止构造或发送支付请求，只有显式消息回归阶段允许写入替身队列。

- 修复前 [payload 回归](before-fix-payload.log) 退出1，失败于创建时间来自 o 的断言；[完整消息链路](before-fix-message-flow.log) 退出1，失败于新转账到达宿主队列的断言。
- 修复后两条入口 × 四种图片状态均可生成收款请求，共8条私聊和1条群聊；校验转账标识、金额、确认动作、付款人、默认账户、群聊参数及附加信息。
- 同一消息经另一入口重放不重复发送；超过三分钟的旧消息在 m=0/1 时都不发送；自己发送和已完成消息不发送；关闭后调用已卸载的原生回调也不发送。
- 完整安装及共享资源场景保留20次启停、两种开启/关闭顺序及失败回滚校验，资源归零。

最终8组检查全部退出0，命令、环境、时间及日志散列见 [results.json](results.json)：

| 命令 | 范围 |
| --- | --- |
| `python3 scripts/check_payment_message_payload.py` | 原始 smali 字段语义、生产 payload 读取、两入口包装及 unsigned/零值 |
| `python3 scripts/check_payment_installation_budget.py` | 完整消息到宿主队列回归、完整安装预算、关联共存与生命周期 |
| `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 全部144 Java、17 Kotlin生产源码 SDK36/API102 联合编译；RuntimeHookChecks |
| `python3 scripts/check_transfer_behavior.py` | 生产规则/过滤/设置、账户回退、延时与关闭；观察器/API等为显式替身 |
| `python3 scripts/check_transfer_api.py` | 生产 API/网络参数、至多发送一次、查询超时/容量与关闭 |
| `python3 scripts/check_payment_message_runtime.py` | 另一个直接消费者：红包两入口识别和关闭 |
| `python3 scripts/check_payment_detection_joint.py` | 红包主入口/数据库提交、回滚、去重与旧代隔离 |
| `python3 scripts/check_project.py` | 功能守卫、纯Java套件、边界、XML及既有会话/视图检查 |

[输入清单](source-manifest.json) 绑定本轮非文档源码/测试/脚本/资源；[前后核对](source-stability.json) 确认测试期间输入未变化。散列用于输入身份，不代表每个文件都被行为执行。编译保留已有弃用提示，未禁用检查。

## 剩余边界

本地未运行 Gradle、未构建 APK，也未安装或重启微信。Android Lint/Debug/R8、原生 Hook、服务端接受/拒绝、实际到账/退回和至少60分钟同条件性能/内存仍待验收，不能算作完成。新版实机应先安装1.0.28后重启微信，用新发起的小号转账验证；旧转账继续受历史过滤限制。

两个已知行为保持如实披露：成功提示/自动回复仍以宿主队列接收请求为触发点，未等待服务端收款回执；指定非默认账户不可用时仍会回退默认账户。这些行为未经本轮实机确认，替身队列的9条请求不能作为资金到账证据。

## 同批交付增量

联系人名单优化完成后，复跑包括本页八组在内的17组本地检查，全部退出0；最终名单小幅收尾另复跑受影响的控制器/协议/Compose三组，其余14组输入未变沿用，详见该目录delta-review.json；全部145 Java/17 Kotlin core/runtime源码及完整设置页编译通过，355个非文档输入前后一致。新结果和与账号/目录/配置的关联核查见[名单交付证据](../../contact-directory/REVIEW.md)；本目录原回归前后失败/成功与smali证据完整保留。两个回归批次分别绑定各自源码清单，不能将旧清单散列视为最终工作树。
