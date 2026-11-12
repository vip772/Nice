> 1.0.31修复已纠正本文10目标和42/64容量结论：旧夹具漏掉Ticker双参数入口，撤回／艾特用直通目标也未覆盖完整安装器；本记录仅保留1.0.30交付时点。当前源码、完整安装器和验证结果见[容量修复](capacity-repair/REVIEW.md)。新版实机仍待验收。

# 自定义余额移植与独立性复核

## 基准和交付范围

Nice 工作分支 `dev`，起点 `1a232b01478051649252da51d7bcb509e660bf3b`；联网 fetch 确认起点与 `origin/dev` 一致。继续时发现本功能与三份协作文档的历史未提交修改，全部保留并在该范围继续完成。旧项目 `/root/pl` 的 `dev` / `678d1bf887926c077eceacdd17f0989f3bd402dc` 仅作只读来源，起止工作区必须保持干净。

本轮四项按顺序推进：①原实现／接口边界；②统一配置与 Nice 主题页面；③API102 Hook、所有权和独立性核查；④最终验证／证据／统一中文提交推送。实现与允许的本地检查完成后才计前三项；第④项以 Git 提交及远端同哈希为完成凭据，提交之前保持进行中。Android/R8、原生 Hook 与新版实机均单独待验收，不以四项源码交付代替整体实机成功。

功能规格、配置、关闭语义与性能边界见[功能文档](../../CUSTOM_BALANCE.md)。本次版本为 1.0.30（39），未运行本地 Gradle 或 APK 构建，推送后不跟踪 CI。

## 实际目标与定位

宿主为微信 8.0.78 / `3180`，进程 `com.tencent.mm`，按 `Application.getClassLoader()` 的宿主实际加载器反射。基准声明来自保留的原生 DEX，完整参数、访问标志、声明类／父类与 DEX 哈希见[目标清单](host-target-inventory.json)。本地测试重新核对 DEX SHA-256；静态 APK/DEX 不能证明所有 Tinker 补丁均覆盖，运行时仍按真实加载器校验。

| 声明类 | 完整方法签名 | 当前物理数 | 修改范围 |
| --- | --- | ---: | --- |
| `com.tencent.mm.plugin.wallet_core.ui.view.WcPayMoneyLoadingView` | `setMoney(String):void`、`setFirstMoney(String):void`、`setNewMoney(String):void`、`e(String,boolean):void`、`g(String,boolean):void`、`f(String,boolean,boolean,boolean):void` | 6 | 原版账户判定后修改第0金额字符串 |
| `com.robinhood.ticker.TickerView` | `setText(String):void` | 1 | 同调用链仅一次金额计算 |
| 同上 | `setTextSize(float):void` | 1 | 前置结束动画／记录挂载就绪，成功后刷新字符指标与当前金额 |
| `com.tencent.mm.plugin.mall.ui.MallWalletSectionCellView` | `c(pc5.zr6,org.json.JSONObject,boolean,String,boolean,ad1.z0,com.tencent.mm.plugin.wallet_core.utils.j2):void` | 1 | 只对 `balance_cell`／`lqt_cell` 修改第3金额字符串 |
| `com.tencent.kinda.framework.WxCrossServices` | `startLqtDetailUseCaseWithBalanceInMMProcess(android.content.Context,long):boolean` | 1 | 原版零钱通详情入口第1分值参数，Boolean结果保持 |

这些均为实例非抽象方法。保留原版按类和参数形状定位；Ticker 优先类声明，无直接方法时经 FeatureContext 的 DEX 租约在工作线程定位，候选必须唯一并满足类／参数／返回约束。版本不支持时由 FeatureRegistry 跳过；零目标、目标重复或超过24个、资源申请或任意安装失败时整代回滚。缺失可选类沿用源项目的局部覆盖能力，不能据此保证新宿主全部页面兼容。

## 同目标、调用链与状态核查

新功能仅用 `FeatureContext.modify`，最终由 RuntimeServices 的独占修改路径管理，未扩大共享白名单、取消独占或提高全局预算。核查覆盖一般 modify、after、observe、scoped 和支付专用注册器。

- 艾特文字渲染仅从 X2CTextView / NeatTextView / MMNeat7extView 向其 View/TextView 边界收集首参数为 CharSequence 的声明方法；本轮金额控件首参数为 String，声明类与继承链不同。依据 `MentionRendering.installSetters`。
- 撤回渲染观察 `xl5.g.h(vv5.s0,vv5.c,int,int,boolean,List)` 的真实聊天行出口；系统消息、撤回保护与 Emoji 发送落在消息、存储、网络或限定 scoped 方法，不是上述金额目标。依据 `RecallRendering`、`SelfRecallProtection`、`MentionExtensionFeature` 与 `EmojiMentions`。
- 红包与自动收款使用消息接收、数据库、场景回执和红包界面 Hook；支付消息／数据库共享适配器允许的目标不包含本功能四个声明类。源码核查无同目标已有所有者，无需新增共享顺序。
- WcPay 多层 setter 包装可委派 Ticker，沿用源项目 ThreadLocal 栈与原始金额状态，最外层计算后内部只记录原始／渲染映射。正常和宿主抛错路径均执行宿主至多一次；模块前置失败由 RuntimeServices 使用原始参数执行宿主，已执行宿主的后置失败不重放，宿主异常原样传播。
- 配置全属 `custom_balance`，不读写消息、支付记录、金额过滤、账户选择、通知和回复状态，不消费其他功能事件。FeatureRegistry 快照按功能设置比较；多个激活开关只影响本功能安装条件，现有功能保持单开关语义。无关全局日志设置不会重装此功能或支付功能。

本地组合验证选择共享运行时预算的红包、完整自动收款安装器，并加入防撤回数据库和艾特消息插入的已有目标所有者。后二者的业务回调为明确的 pass-through 替身，不等于完整艾特／防撤回功能实机互验。源码目标及间接状态核查与组合管理器回归共同支持本地隔离结论；仍不承诺未经实测的全功能实机零冲突。

## 资源预算和生命周期

| 范围 | 用量／界限 | 拒绝及清理 |
| --- | --- | --- |
| 本功能物理Hook | 3180 当前10个，安装候选至多24个 | 独占、失败回滚，卸载失败保持计费并重试 |
| 功能资源槽 | 当前状态缓存1＋状态清理1＋Hook10＝12，DEX fallback额外租约1；容量32 | 在接收前登记，失败逐项清理 |
| 一般句柄 | 本功能正常11（Hook10＋状态清理1）；全局512、每所有者32 | 不清理其他所有者，不扩限 |
| 一般修改目标 | 本轮组合42/64；余额10＋红包28＋收款独有3＋艾特插入1，撤回目标共享 | 独占争用拒绝，保留已工作所有者 |
| 视图缓存 | 64个弱引用，预留128 KiB；全局8 MiB，每功能1 MiB | 无活跃条目驱逐；第65个保留宿主值并报告容量 |
| 线程／任务／唤醒 | 新增0线程、0任务、0定时器、0监听 | 空闲与关闭无业务轮询 |
| 同步状态 | 输入256字符、配置金额128字符、嵌套32层 | 超限保留宿主调用，finally清线程帧 |

状态表不保存宿主强引用。固定反射元数据只活在本功能安装器，卸载释放后不由全局缓存持有。关闭先代际失效，旧回调立即直通；已开始的同步调用可完成。状态表同步清空，不等待宿主主线程或执行磁盘／网络。配置重装释放本代资源；实际宿主已显示文字何时恢复仍以其下一次原生更新／重新进入页面为边界。

## 最终本地验证与证据

最终五组命令全部退出0，379个非文档／非证据输入检查前后一致。精确返回码、耗时与输入稳定性见[结果](results.json)，非文档／非证据输入的逐文件哈希见[输入快照](inputs.json)。所有命令均未运行 Gradle、未构建 APK，测试宿主/API102链与Android组件为明确替身；余额配置、安装器、FeatureRegistry、FeatureContext、RuntimeServices、预算和清理使用生产代码。组合支付回归复用现有 HostDirectory 数据替身，未伪称真实数据库／支付网络。

| 命令 | 日志及范围 |
| --- | --- |
| `python3 scripts/check_project.py` | [project.log](project.log)：全部纯Java框架／配置／备份与新余额设置检查，资源守卫，XML及源码边界 |
| `python3 scripts/check_custom_balance.py` | [balance.log](balance.log)：实际余额安装器、真实管理器和预算；全部7个活跃开关组合、3金额模式、嵌套／重复数值、零钱通分值、卡片类型、宿主执行一次及异常、20次启停、10处安装失败、缓存拒绝、两种同开／关闭顺序、其他功能开启时10处失败回滚、卸载失败重试、并发关闭、64视图容量 |
| `python3 scripts/check_payment_page_sdk.py` | [page.log](page.log)：实际 SettingsModel、全部设置UI和路由 SDK/Compose 定向编译 |
| `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | [joint.log](joint.log)：真实core/runtime Java与Kotlin联合SDK/API102编译，现有运行时行为回归 |
| `python3 scripts/check_payment_installation_budget.py` | [payment-install.log](payment-install.log)：既有红包／完整收款安装预算和生产消息到请求链回归，平台及网络替身 |

初轮检查发现并修正 Nice 能力租约接口从 value() 到 get() 的适配错误，及新入口返回分类缺失。旧目录检查的真实生产入口数量由4更新为5；没有删除失败条件或放宽生产资源检查。

## 中断后交付复核

继续时重新读取真实工作区、协作规范、当前功能源码、配置、页面及专项检查脚本；本地 `dev` HEAD 与联网读取的远端 `dev` 均为起点 `1a232b01478051649252da51d7bcb509e660bf3b`。保留全部历史未提交修改，重新计算379个输入哈希并核对文件集合，与[输入快照](inputs.json)完全一致；五份独立结果与汇总记录一致，日志均存在。只读来源 `/root/pl` HEAD 及四个来源文件哈希与[来源记录](source-origin.json)一致，工作区干净。

上次总体文档更新因Python字符串语法错误未生效，本次补齐AGENTS、README、ROADMAP和Hook兼容实例，并保留既有历史验收记录。本次收尾只更新文档和交付证据，未重跑输入未变更的五组检查；本次静态复核与既有检查的运行结果分别记录。最终文档链接、输入稳定性及暂存差异核对见[交付检查](delivery-checks.json)。第④项仍以提交推送后的实际Git凭据为准，不将文档状态先写成实机成功。

## 未验证项和交付凭据

- Android Lint、Android/R8 与安装包行为：未执行本地构建；CI结果待验收，推送后不轮询。
- 微信真实页面的零钱／零钱通／经营账户、浅深主题、冷启动／挂载／字号动画、关闭后重进、配置恢复：新版实机0/1。
- 全功能实机组合、至少60分钟同条件内存／帧耗时／CPU／GC：待验收，无零卡顿或内存收益结论。保留原版必要附近文字查找并设置上限，不据源码预算推算实机时延。
- Git：统一中文提交包含本文件、源码和最终证据；以该提交及 `origin/dev` 同哈希、工作区干净、`git diff --check` 通过作为第④项源码交付凭据。