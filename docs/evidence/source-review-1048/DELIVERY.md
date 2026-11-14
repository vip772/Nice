# Nice 1.0.48 源码交付核对

## 本轮固定清单与交付条件

1. 两项界面调整：完成。功能区统计按钮显示目录内总功能数与已开启数；快捷引用复读设置移除「复读确认／指纹模式」卡片及说明子页，保留左划引用、右划复读两个独立开关及实际指纹图标确认逻辑。
2. 全仓源码静态审查与有证据的优化：完成本轮范围。固定基准盘点 465 个生产源文件，核查候选调用链；实施固定正则复用、转账重复金额解析合并、关闭调试时参数与候选遍历门控，以及无调用方私有方法、字段和日志专用包装清理。范围与保留理由见 [REVIEW](REVIEW.md)，全仓筛查不代表所有潜在开销已消除。
3. 最终本地验证、文档与统一中文提交推送：15 组本地命令已有成功结果，文档及证据已整理。本记录进入统一提交后，以实际远端 `refs/heads/dev` 与该提交同哈希、工作区干净、差异检查通过、交付前输入核对一致作为闭环条件；满足后源码交付 3/3。提交前状态为 2/3，不预写 Git 成功。

## 仓库、基准和版本

- 仓库 `https://github.com/vip772/Nice.git`，分支 `dev`。
- 已验收修改基准 `ddbe1ddbb4bde2d86d6307fe0569bb9022605164`，Nice 1.0.47（56）；本轮开始时本地、远端一致且工作区干净。
- 本轮版本 Nice 1.0.48，versionCode 57。
- 上一版快捷引用复读已获用户实机确认；本轮页面调整和优化后组合尚无新版实机结果，旧验收不转记为新版通过。
- 未运行 Gradle、不构建本地 APK、不操作手机；参考仓库 pl 只读，推送后不跟踪 CI。

## 本地验证

[最终汇总](final/results.json)的 15 项唯一命令均有返回码 0，绑定 [开始输入](final/inputs-before.json)与[结束输入](final/inputs-after.json)的 808 个非文档输入，SHA256 全部一致。交付前再次核对见 [delivery-input-check.json](delivery-input-check.json)。

这是同一输入下的结果汇总：完整并行批次为 14/15，插件服务 HostScriptChecks 触发 30 秒超时；独立观察复核通过后，再执行原始服务命令，保持原有限时和业务断言，21.42 秒返回 0。历史失败保留于 [parallel-run](parallel-run/results.json)，正式复核见 [service-retry](final/service-retry.json)。未证明该次超时的根因，不以重试成功删除失败记录，也未为此修改生产代码或放宽断言。

首轮 10/12 的脚本访问配置和 RuntimeHookChecks 固定下标问题见 [初轮结果](initial/results.json)、[基准复现](baseline-check.json)及 [REVIEW](REVIEW.md)。当前完整 SDK/API102 检查实际返回 0；基准失败没有被当作当前通过证据。

| 命令 | 返回码 | 日志 |
| --- | --- | --- |
| `python3 scripts/check_logging.py --json-jar /tmp/join-json-20240303.jar` | 0 | [check_logging.log](final/check_logging.log) |
| `python3 scripts/check_payment_detection_joint.py` | 0 | [check_payment_detection_joint.log](final/check_payment_detection_joint.log) |
| `python3 scripts/check_payment_notifications.py` | 0 | [check_payment_notifications.log](final/check_payment_notifications.log) |
| `python3 scripts/check_payment_page_sdk.py` | 0 | [check_payment_page_sdk.log](final/check_payment_page_sdk.log) |
| `python3 scripts/check_payment_reply_runtime.py` | 0 | [check_payment_reply_runtime.log](final/check_payment_reply_runtime.log) |
| `python3 scripts/check_payment_root_lifecycle.py` | 0 | [check_payment_root_lifecycle.log](final/check_payment_root_lifecycle.log) |
| `python3 scripts/check_payment_runtime_sdk.py` | 0 | [check_payment_runtime_sdk.log](final/check_payment_runtime_sdk.log) |
| `python3 scripts/check_payment_ui_business.py` | 0 | [check_payment_ui_business.log](final/check_payment_ui_business.log) |
| `python3 scripts/check_plugin_examples.py` | 0 | [check_plugin_examples.log](final/check_plugin_examples.log) |
| `python3 scripts/check_plugin_script.py` | 0 | [check_plugin_script.log](final/check_plugin_script.log) |
| `python3 scripts/check_plugin_services.py` | 0 | [check_plugin_services.log](final/check_plugin_services.log) |
| `python3 scripts/check_project.py` | 0 | [check_project.log](final/check_project.log) |
| `python3 scripts/check_source_review.py` | 0 | [check_source_review.log](final/check_source_review.log) |
| `python3 scripts/check_swipe_quote.py` | 0 | [check_swipe_quote.log](final/check_swipe_quote.log) |
| `python3 scripts/check_transfer_behavior.py` | 0 | [check_transfer_behavior.log](final/check_transfer_behavior.log) |

解析器新旧对照覆盖 12,240 组 XML／标签组合、1,448 组转账／fallback 配对、关键词／场景与 400 次并发读取。完整 BeanShell 基准和当前引擎均执行重载、varargs、扩展方法、Java 方法／属性、构造与静态调用，关闭调试的可观测候选渲染由 1 次降为 0 次，开启时仍有输出。红包 UI 业务、启停／失败回滚、插件服务与日志回归的 Android、Hook、IPC 及时间替身边界写在各日志中。

## 统一实机验收范围

新版实机按三组集中验收，当前 0/3；量化性能及 Android/R8 单独待验收。

1. 功能统计：检查总数来自实际目录（当前 13 项）、已开启数随配置变化；快捷引用复读左右开关同开仅计一个功能，点击仍进入已开启列表，搜索与返回正常。
2. 快捷引用复读页面：仅标题及两个独立开关，说明卡片和说明子页已移除；左划引用、右划指纹图标确认、取消／返回、重启首次进入和聊天切换正常。
3. 优化后业务组合：自动收款的金额及规则、红包 UI／静默领取与回复通知、脚本 host／isolated、消息详情和快捷复读，覆盖单开、同开、关闭和重开；实际支付／发送／JNI 行为只能由真实宿主确认。

固定规则复用避免重复编译，但增加有限常驻规则；本轮没有帧耗时、CPU、分配／GC 或内存收益测量。ART Hook、Android 调度／Binder、R8、真实 JNI、到账、宿主转发文件异步读取，以及至少 60 分钟同条件全关／单开／同开／反复启停的性能与内存趋势均待验收。不能由静态扫描或 JVM 通过承诺现有全部功能无回归、零掉帧或内存必然降低。
