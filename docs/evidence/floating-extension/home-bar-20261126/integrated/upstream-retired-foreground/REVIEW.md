# 莫奈退休代前景交接窗口：独立既有边界

当前整合工作树与远端 `0d20f6b49872a2e24d86d4160b72675e6fdbddcf` 的实际生产莫奈代码，在同一个端点协议驱动上均失败；临时单行 guard 对照通过。该问题不要求开启底栏，也未执行任何底栏安装器，不能归因于本次底栏移植／变基。

结果及边界：[evidence.json](evidence.json)。逐变体退出码及输入稳定性：[results.json](run2/results.json)。

| 生产变体 | javac退出码 | driver退出码 | 日志 |
| --- | ---: | ---: | --- |
| 当前整合工作树 | 0 | 1 | [current-test.log](run2/current-test.log) |
| 远端0d20f6b实际Git归档 | 0 | 1 | [upstream-test.log](run2/upstream-test.log) |
| 当前代码的临时单行修法 | 0 | 0 | [fixed-test.log](run2/fixed-test.log) |

命令为 `python3 -B /tmp/nice-monet-retired-handoff-20261126.ftLlpZ/reproduce.py`。runner最终退出0，表示已断言取得 current=1、临时fix=0、upstream=1，并非把失败driver说成通过。命令及原始输出保存在各 compile/test log。全部编译串行，javac上限256MiB、JVM上限192MiB；当前255项、远端254项编译／驱动输入前后SHA256一致。

最小驱动复用现有 `MonetRuntimeChecks.Case` 与完全不变的平台替身：主线程原色 `ff000000 / ff576b95` 被真实莫奈改为 `ff1d1c23 / ff60499c`；工作线程调用实际 registry 关闭，主线程不先 drain。此时状态FAILED、待执行cleanup=1。随后调用真实 `releaseForeground`，按现有 `MonetTextColorHandoffChecks` 的显式owner协议执行 capture → protect → 写自定义色 → drain退休莫奈 → 显式owner恢复。当前及远端均错误捕获并最终留下莫奈色；临时fix捕获及最终均回到原色。

源码原因：`MonetServices.releaseForeground` 拒绝 `!owner.active()`；实际 `close` 先失活，再在主线程异步／分批还原。退休代仍可能持有该View的原色恢复义务。若显式owner此时写入自定义色，后续莫奈比较恢复跳过该前景并清除旧记录；显式owner最后只能恢复自己捕获到的莫奈色。

临时最小修法只将 `if (owner == null || !owner.active()) return;` 改为 `if (owner == null) return;`，仍限定主线程及该View的实际TAG owner，并保留逐属性身份比较。只在临时副本实施，仓库生产代码未改。此对照仅证明本窗口的最小修法有效，未声称完成其全部回归。

本次执行的是实际莫奈／core生命周期及真实前景端点，显式owner由最小协议driver模拟。**没有执行真正 `MessageTextColorRuntime` 与 `MonetServices` 的联合生产图，也没有执行真实微信full-bind。** 若宿主绑定先重写原色，驱动设置的“尚留临时莫奈色”前提可能消失。Android/ART、像素、设备时序和长期性能均未验证。

初版driver误用了现有TextView替身未提供的 `getCurrentTextColor`，编译退出1并保留[初次日志](current-compile.log)；之后仅将driver改用替身已有的 `getTextColors().getDefaultColor()`，平台替身和仓库均未改。所有新文件均位于本临时目录；未Gradle/APK、未操作手机或CI、未提交推送。

建议本轮保留远端莫奈生产原样，在整合交付中登记此已确认上游端点边界，后续独立任务再补真正文本renderer联合图及退休／失败恢复用例。该记录不构成底栏整合新增生产回归。
