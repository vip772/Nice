# Nice 1.0.48：功能统计、页面精简与源码开销审查

## 授权、基准和清单

用户确认 Nice 1.0.47（56）、`ddbe1ddbb4bde2d86d6307fe0569bb9022605164` 的快捷引用复读实机验收成功，并说明当前全部功能可以正常使用；该反馈登记为本轮的已知可用基准。用户随后确认：功能区显示总功能与已开启数，删除快捷引用复读设置内的「复读确认／指纹模式」卡片和说明页；同时审查全仓开销、无用诊断及逻辑，所有修改保持现有业务行为。

固定三项：①两项 UI 调整；②全仓源码静态审查与有证据的优化；③集中本地验证、文档及统一中文提交推送。前两项已完成，第三项的 15 组本地检查与文档已完成；统一提交、远端同哈希和干净工作区核对后，源码交付清单计 3/3。最终结果以 [DELIVERY](DELIVERY.md)、[final/results.json](final/results.json) 和实际 Git 状态为准。

仓库 `/root/Nice`，分支 `dev`；开始时本地与远端均为上述提交、工作区干净。参考仓库 `/root/pl` 仅只读核查。正式版本递增为 1.0.48（57）。未运行 Gradle、未构建 APK、未操作手机；推送后不跟踪 CI。

## 审查覆盖及证据边界

[source-inventory.json](source-inventory.json) 按固定基准记录 465 个生产源码文件：app 42、core 69、runtime 207、script-engine 147；覆盖 Java/Kotlin/C/C++/header，并记录基准行数和 SHA256。对全部生产源码进行开销、日志、反射与调用方筛查，再沿候选的真实调用链核查。全仓文本扫描不等同于逐行形式化证明，也不能证明已清除全部潜在性能问题。

重点核查以下链路：

| 范围 | 核查点与处置 |
| --- | --- |
| 设置 UI、功能目录、配置 | 总数从不可变 FeatureCatalog.all() 读取；已开启数沿 SettingsModel 的 activation switches 统计；一个功能的多个开关只计一个功能。配置落盘、备份、名单与任务恢复保留。 |
| 共享资源与 Hook | RuntimeServices、SharedChatBindings、支付消息／数据库共享、FeatureContext、任务／缓存预算和失败清理保留。Hook 目标、回调业务语义、预算、公共共享顺序均未变。 |
| 转账 | 固定 19 个标签规则按需复用，保留大小写和 DOTALL 语义；显式金额只解析一次，描述回退及分转换规则不变。 |
| 红包 | 13 个固定标签的两种原正则按需复用，未知标签保留原逐阶段动态编译；常规日志参数构造删除，失败及任务拒绝的原有日志开关控制保留；金额识别复用 3 个固定正则，find/matches 不变。 |
| 消息详情、快捷引用复读 | 只删无调用方私有辅助方法；保留冷布局重试、手势阈值、会话／账号保护、指纹确认及文件／语音清理。 |
| 脚本引擎和插件 | 核查全部 Interpreter.debug 调用；44 个额外调用点以及 Reflect 内诊断参数／候选遍历增加调用前 DEBUG 判断。开启调试仍输出，脚本解析、重载及安全边界保留；生成 Parser 的 EOF 日志为固定字面量，不手改生成文件。 |
| 资料页、余额、媒体、联系人、防撤回 | 保留各功能运行链、Hook 与资源边界。余额 currentStack 用于识别业务调用上下文，属于功能逻辑；媒体／联系人磁盘处理、反射适配、状态恢复与延迟释放均有实际用途，未按关键词删除。 |
| JNI／编解码 | 保留 JNI 入口、原生实现和 ABI／R8 规则；无原生行为修改。本地 JVM 检查不覆盖真实 JNI、Android 或 R8。 |

[audit_hotspots.txt](audit_hotspots.txt)、[parser_callers.txt](parser_callers.txt)、[script-diagnostic-sites.txt](script-diagnostic-sites.txt) 是筛查阶段的路径和行号快照，部分行号在删除后已经移动；它们用于候选定位，不单独作为正确性证据。最终事实以生产差异、调用链核查与行为检查为准。 `source-review-rerun.log` 的第 107 行仅移除调试输出行末空格以通过差异格式检查，其余文本与返回信息保留。

## 具体修改与保持的契约

- 功能区按钮显示「总功能（13） · 已开启（N）」；13 来自当前目录而非硬编码。点击仍进入已开启功能列表。快捷引用复读左右开关同时开启只计一个功能。
- 快捷引用复读设置只显示标题、「左划引用」「右划复读」两个独立开关；卡片、说明子页及专用导航参数删除。右划后的宿主指纹图标确认逻辑保留。
- 删除七个定义存在但无源码／字符串引用的私有方法：SwipeQuoteRuntime.isRecyclerViewHolder / isNewQuoteCandidate、MessageDetailsRuntime.isLikelyViewHolderClass、RedPacketDatabaseHook.hasContentValuesArg / findTableNameArg、RedPacketHooker.getDelayValue、RedPacketAutoReply.replyModeName。证据见 [removed-private-methods.json](removed-private-methods.json)。
- 删除普通日志的唯一调用后，清除 RedPacketHooker.getNativeUrlParam 私有转发包装、无读者的 TAG 与 sFastListMode 字段／赋值。仍保留公开解析 API、安装错误、状态恢复、日志清空／导出链及必要失败上报。
- 固定 Pattern 可在线程之间共享，Matcher 每次单独创建；固定集合容量为 19、13×2 和 3，均不缓存消息正文、账号、View 或 Activity。转账与红包 XML 规则首次实际解析才初始化；UI 三条规则在自动领取组件首次使用时初始化。以有限常驻规则换取消除重复编译，不声称总内存必然降低。
- 移除红包 UI 仅供常规日志使用的私有参数和空 if 分支；所有 Hook 安装调用、点击分支、成功／失败回调、自动关闭与轮询次数保持。
- 脚本诊断仅在 DEBUG 为真时构造参数、遍历候选或调用 toString；异常传播和计算分支保持。诊断开关仍为原有线程局部配置。

## 回归设计与已处理的夹具问题

`check_source_review.py` 直接从已验收提交读取原解析器，改包名后与当前生产解析器并行运行，比较 12,240 组 XML/标签组合、1,448 组转账／回退组合、关键词／场景和并发读取。覆盖空值、标签属性、大小写、换行、CDATA、未知／非法标签、字段别名、费用优先级、负值／整型溢出和浮点边界。红包原 CDATA 正则的历史语义保留，此轮不顺手更正输入行为。

同一脚本分别编译完整已验收 BeanShell 和当前引擎，验证重载、varargs、扩展方法、Java 方法／属性、构造及静态调用；可观测候选渲染在旧版 DEBUG=false 为 1 次、当前为 0 次，DEBUG=true 两版均保留输出。

首轮结果 [initial/results.json](initial/results.json) 为 10/12，808 个输入前后哈希一致，失败记录保留：

1. 新夹具未使用生产 HostScript／PluginScript 的 `Capabilities.setAccessibility(false)`，碰到桌面 JDK 模块访问限制；修正夹具配置，并通过构造参数捕获解释器 debug 流。未修改生产访问权限来迁就测试。
2. RuntimeHookChecks 按目录位置选择艾特／防撤回，在上一版将快捷引用复读插入目录后选错。未修改的已验收基准复现同一 `sharedResumeChecks:219` 失败，见 [baseline-runtime-sdk.log](baseline-runtime-sdk.log)；改为按唯一功能 ID 选择，业务断言未放宽。

最终 15 组唯一命令均返回 0，覆盖项目／核心、SDK／Compose、完整运行时及 API102、滑动／详情／共享组合、转账业务、红包检测／领取／回复／通知／根生命周期、真实脚本及插件服务／案例、日志持久化。808 个非文档输入从完整检查开始至串行复核结束 SHA256 一致，命令、返回码与输入哈希见 [final/results.json](final/results.json)。

完整并行批次先得到 14/15：HostScriptChecks 进程触发原有 30 秒超时，见 [parallel-run/results.json](parallel-run/results.json) 及其失败日志。随后单独观察运行通过；再执行未修改的 `python3 scripts/check_plugin_services.py`，保持原有 30/45 秒限制和全部断言，21.42 秒返回 0。最终 15/15 为同一输入下的 14 项已通过结果加该原始服务命令串行复核，不冒称单次全套 15/15。超时未稳定复现，未采得阻塞堆栈，不能确认为机器负载或生产死锁；没有为消除超时修改生产代码、测试断言或放宽限制。观察复核见 [service-probe-runner.log](service-probe-runner.log)，正式复核见 [final/service-retry.json](final/service-retry.json)。

## 验收边界

上一版快捷引用复读用户验收已确认；本轮两项 UI 与优化后组合尚待用户确认。本轮只能证明列明的静态／SDK／JVM 情况，不能由扫描率、编译或 JVM 通过推导全功能实机无回归。真实 ART Hook、Android 调度、R8、JNI、收款／红包到账、宿主转发文件周期，以及至少 60 分钟同条件帧耗时、CPU、GC 和内存趋势仍未实测；不宣称零开销、零掉帧或量化内存收益。
