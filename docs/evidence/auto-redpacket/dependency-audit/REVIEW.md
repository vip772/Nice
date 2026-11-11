# 自动抢红包依赖链核查与本地修复交付

状态：本轮源码修复与本地验证已完成；新版实机、Android/R8 及性能验收待执行。原红包三项清单仍为 2/3，第3项未验收。用户最新要求将协作规范、现有源码修复、测试和证据全部统一提交推送，覆盖先前仅保留本地的约定；不运行 Gradle、不构建本地 APK，也不轮询 CI。

## 现场与可复现故障

现场仓库 `/root/Nice`，分支 `dev`，基准 HEAD `ce5bafa01cc54d7397e844f71a7be8787462686c`。核查时保留全部历史未提交修改，`git diff --check` 通过；本轮未改动 `/root/pl`。

设备只读复核：微信 8.0.78（3180），Nice 1.0.24（33），LSPosed API 102，Android 16（36）。红包总开关、静默领取模式及防撤回的保留自己撤回均开启；跳过私聊、名单模式、关键词模式和自定义规则未阻止当前默认领取。未复制或提交完整设备配置、聊天内容、账号标识及原始运行状态。

设备运行记录反复出现 `RedPacketDatabaseHook.hookOneDatabaseClass` 安装阶段的 `IllegalStateException <- RejectedExecutionException`，本轮只读时64条历史事件中58条为该位置。该日志未保留异常消息和精确 Method，不能仅凭它排除所有其他拒绝原因。源码与旧实现回归则明确复现：红包与“保留自己的撤回消息”同时修改同一数据库 `updateWithOnConflict` 时，原 `RuntimeServices.modify` 抛出 `Modification target busy`。旧实现复现见 `coexist-before.log`，修复后的同目标联合回归见 `final/joint-sdk.log` 和 `final/installation-budget.log`。

日志另有冷启动时 `HostDirectory.scalar` 的可用性错误；本轮目录、账户失效/恢复和正式安装器本地检查均通过，但该旧版现场条目未取得独立实机闭环，不将其自动归因于共享 Hook，也不宣称已实机解决。

## 已完成修复

1. `RuntimeServices` 新增专用 `SharedDatabaseWrites`，只对 `auto_redpacket`、`anti_recall` 及三种已核实后端的精确 `updateWithOnConflict(String, ContentValues, String, String[], int): int` 签名共享。每目标最多两个所有者，最多三个数据库目标，仍受原资源预算限制。防撤回先执行；被拦截的写入不通知红包观察器；宿主写入只执行一次。独立关闭、迟到回调、参数回滚、模块与宿主异常、安装失败及卸载失败重试均有回归。
2. 模板和指定聊天覆盖规则转为生效规则时，保留 `listMode`、`whitelist`、`blacklist`，由真实过滤器消费。此前三字段在转换时被固定清空。默认模板、绑定模板、独立覆盖、关闭绑定及群聊身份通过真实规则解析回归。
3. 静默领取、请求回调、重试、超时任务与 UI 点击按红包已解析规则选择领取模式，修复只读取全局模式导致规则行为不一致。过期、关闭或不再采用静默模式的待处理任务停止并清理。
4. “红包错误诊断”实际门控组件固定阶段诊断和根错误入口。安装生命周期错误仍经框架保留必要报告；不增加聊天日志、逐消息日志、线程或轮询。修复开关在真实组件安装回归中验证，日志存储的关闭/清空/64事件上限另行回归。

## 配置依赖核查

共核对61个红包源设置。60个有运行时消费者，包含经 Kotlin/Java 常量及方法间接访问的设置；1个 `hb_reply_media_delay` 是既有隐藏兼容配置。`AutoRedPacketPage` 已隐藏该项，`reply-content/REVIEW.md` 明确其兼容保留语义；实际回复继续使用步骤等待及自定义延迟。本轮保留其存储与备份兼容，不增加无效入口。`hb_skip_private` 经 `RedPacketSettings.shouldSkipPrivateChat()` 接入过滤器、根 UI 调度及静默路径；默认规则 ID 经 `RedPacketRuleConfig.KEY_DEFAULT_TEMPLATE_ID` 解析。最终引用清单见 `final/setting-consumers.json`；引用覆盖不等同实机行为验收。

## 完整 Hook 路径预算

按 `PaymentDirectory.databaseType()` 仅选一个实际写数据库后端。3180 compat 声明和注册路径经重新核对；候选后端并集不能作为单次安装数。

| compat 安装阶段 | 累计物理目标 | 累计订阅 |
|---|---:|---:|
| 数据库写入及事务 | 8 | 19 |
| AddMsg 消息入口 | 10 | 21 |
| 领取/详情 UI | 24 | 35 |
| 普通与 Union 收红包回调 | 26 | 37 |
| 普通与 Union 拆红包回调 | 28 | 39 |

数据库组件19订阅、UI组件14订阅、消息组件2订阅、静默组件4订阅，均小于单组件32上限；合计39小于单功能48、全局96。28物理目标小于注册表及RuntimeServices单功能32上限，注册表订阅上限128。共享写目标不增加物理安装次数，保留独立所有者及预算。

新增 `check_payment_installation_budget.py` 实际执行四个生产 Hook 安装器、真实 `PaymentResources`、`PaymentHookRegistry`、`FeatureContext`、`RuntimeServices` 和预算，经 API102 代理计数。覆盖两种安装及关闭顺序、每种组合20次完整重开、重复安装、诊断开关，以及28个物理安装位置逐一失败回滚和最终预算归零。宿主声明、目录数据及Android调度为明确测试夹具；这是本地完整 Hook 安装路径验证，不是原生Hook数量或完整业务根资源实机计数。完整业务根的其他资源范围另由根生命周期、正式安装器、目录、回复/媒体等检查覆盖；既有Session上界见 `../step2/SESSION_BUDGET_REVIEW.md`。

## 验证结果与复现

最终41项全部通过，结果见 `final/accepted-results.json`、`final/accepted-summary.json`。覆盖SDK/API102联合编译、共享写Hook与规则回归、完整Hook预算、正式配置—安装器、消息/数据库识别、SQL事务、普通/Union静默领取、UI、网络、通知、统计、全部回复及媒体、配置与附件备份恢复、Compose设置页定向编译、来源对照及项目守卫。联合编译包含139个真实core/runtime Java源文件和7个Kotlin源文件，生产编译无宿主替身；行为测试另用明确平台/宿主夹具。

初次41项批次为39通过、2失败，原始 `final/results.json` 与日志保留：`logging` 因旧夹具缺少后来新增的媒体备份依赖导致测试编译失败；补齐Android夹具并实际编译生产媒体/归档依赖后重跑通过。`network-smali` 调用遗漏必需的 `--decoded` 参数，补参数后通过。原摘要中的27项批次及 `silent` 早期失败也是历史结果，不作为最终状态。后续仅日志测试脚本变化，生产源码未变；项目与功能守卫已再次通过。最终有效汇总明确指向重跑日志，不覆盖或隐藏早期失败。

可重现主要命令：

```text
NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py
python3 scripts/check_payment_installation_budget.py
python3 scripts/check_payment_silent_runtime.py --kotlin-libs /tmp/pl-kotlin-libs
python3 scripts/check_payment_ui_business.py
python3 scripts/check_payment_source.py --source-root /root/pl
python3 scripts/check_logging.py --json-jar /tmp/join-json-20240303.jar
python3 scripts/check_payment_network_smali.py --decoded /sdcard/Download/wechat8078_decoded
python3 scripts/feature_guardrails.py
python3 scripts/check_project.py
git diff --check
```

全部命令及返回码见最终结果JSON，源码快照摘要见 `final/accepted-source-sha256.json`。续接时逐一核实41项成功记录及日志存在；初始295文件快照中294个与当前一致，唯一差异为已修正的 `scripts/check_logging.py`，生产源码无变化。已在当前工作树重跑日志检查、功能守卫和差异格式检查，均返回0；记录见 `final/resume-checks.json` 与 `final/resume-evidence-verification.json`。最终快照是在续接核查后补齐，初始快照和失败日志保持原样。Kotlin编译器、SDK/API102、测试JSON包、缓存中的编译依赖和3180解包目录沿用当前环境；这些外部本地依赖未加入仓库。

## 剩余边界与交付

本轮没有安装或加载新版Nice、重启微信、发送或领取实机红包。没有Android Lint、R8、CI构建结果，也没有真实数据库、网络收拆成功和同条件长期性能/内存证明。SDK和JVM通过不能代替这些验收。源代码反射保留规则已静态复核，仍需R8产物及宿主运行验证。

一次性复验见同目录 `DEVICE_ACCEPTANCE.md`。用户确认前，实机红包“不自动领取”保持待复验，三项总清单保持2/3；本次按用户最新授权将全部修改统一提交推送，实际提交及远程证据以最终交付回复为准。
## 本轮协作规范与统一提交

已在 AGENTS.md、统一规范清单及 [Hook兼容协作规范](../../../HOOK_COMPATIBILITY.md) 固定新增功能/Hook的目标登记、同目标修改协作、三条依赖链、针对性组合回归与证据要求。版本由1.0.24（33）递增为1.0.25（34），便于将包含本次修复的新安装与旧版现场区分。此前295文件快照与41项检查作为原始证据保留；本轮发布快照和补充检查单独存于final/submission-source-sha256.json及final/submission-checks.json，不改写历史结果。生产Java/Kotlin源码未在本轮文档提交任务中再次修改。
