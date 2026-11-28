# 群员统计草稿导致的构建失败：修复审查

## 任务现场

- 用户要求：拉取 `vip772/Nice` 远端，修复附件构建日志中的错误。
- 仓库：`/root/Nice`，分支 `dev`，基准 `b2dd4f0905fc5658753281eed096c714906faddf`。开始时工作区与暂存区干净；执行 `git fetch origin --prune` 及 `git pull --ff-only origin dev` 后已是最新。
- 附件 SHA-256：`2aec96c6d3fc9b68f2b6367a0f2db268fa2ebfce503f4a8deaca478c4f26e8f4`。Actions checkout 日志的提交与本地 HEAD 相同；失败步骤为 Architecture and lifecycle checks。
- 用户在本地验证完成后明确要求提交推送；本轮将统一中文提交并普通推送 `dev`。本报告和结果 JSON 记录提交前验证快照，Git 闭环以随后实际提交、远端同 SHA 与干净工作区核对为准。工作区中的另一份旧 Nice 副本未修改。

## 已证实的根因

1. `check_project.py` 在 `feature_guardrails.py` 对统计业务代码检查时发现直接创建 `Handler`，以 `raw scheduling` 退出 1。见 [本地同入口复现](baseline-project.log)。
2. 本提交引用当前仓库不存在的 `BaseFeature`、`runtime.core.FeatureContext`、`runtime.ui`、`WeChatApis` 及相关方法，无法完成类型解析。runtime 同时引入 Compose，违反现行模块依赖边界。见 [编译错误节选](baseline-sdk-statistics-excerpt.log)。用于该次复现的旧 `check_payment_page_sdk.py` 还存在本地依赖过期引起的其他错误，不能把这些错误视为本轮源码根因；最终全量编译改用当前 `check_home_bar_ui.py`。
3. `FeatureDefinitions` 追加 `member_statistics`，`RuntimeFeatures` 未绑定；草稿自己的 ID 又是 `floating_chat_header_member_statistics`。注册器要求定义与安装器完全一致。草稿没有真实设置路由、统计查询实现和标题栏显示桥，刷新闭包为空。
4. 未接入的声明新增 512 KiB 缓存预算，导致核心初始化触发 `Declared runtime envelope exceeded`；独立编译全部 core 后运行真实 `UiFoundationChecks` 复现退出 1。见 [核心初始化复现](baseline-core.log)。

这些问题处于构建、类型、资源准入及注册阶段，附件没有提供统计功能的实机执行证据。

## 修复范围与原文保留

- 将新增四个草稿文件移出生产源码目录。原始字节完整封存在 [原文 ZIP](../../drafts/member-statistics/source-originals.zip)，并与原提交逐字节比较；另保留仅去掉行尾空白的 `.txt` 审阅副本。原路径及原文/审阅副本 SHA-256 见 [原文清单](../../drafts/member-statistics/source-manifest.json)，归档边界见 [草稿目录说明](../../drafts/member-statistics/README.md)。
- 撤下未实现的 `MemberStatisticsSettings` 生产声明，恢复此前 40 项有实际安装器的功能目录、配置 schema 和预算分区。没有用空安装器冒充功能已接通。
- 恢复后的所有生产文件均与父提交 `93e96aa` 一致，完整引用提交和比对结果见 [生产恢复核对](production-restoration.json)。没有改变现有 Hook、共享适配器、方法阶段、业务回调、启停顺序或账户状态。
- 新增 JDK-only 注册回归，通过真实 `RuntimeFeatures.register` 和核心注册器核查定义/安装器一致性；平台与业务安装器仅用明确替身，不能据此宣称 ART 或业务显示已通过。

## 资源与兼容范围

- 全局缓存申报上限仍为 `FeatureResourcePlan.MAX_CACHE_BYTES = 502,267,904 B（479 MiB）`，没有为通过检查扩大额度或压缩已有功能预算。原有申报 `501,841,920 B`，余量 `425,984 B（416 KiB）`；草稿新增 `524,288 B（512 KiB）` 后达 `502,366,208 B`，超限 `98,304 B（96 KiB）`。
- 本轮只撤销未实现草稿的申报：功能数 41→40，通用句柄 1,108→1,104，转交句柄 441→438，任务槽 70→64，缓存条数 21,808→21,798，能力租约 51→50。修改目标 439、observe 32、after 219、scoped 4 保持。这里的目标数是定义声明总额，不是设备实际安装的物理 Hook 数。
- 这些是准入声明，不是设备 RAM 测量值。数值从本轮真实 SDK 编译出的 `FeatureResourcePlan` 计算，见 [预算前后快照](budget.json)。现有功能各自声明与全部全局上限保持原样。
- 原有 40 项功能的生产输入保持父提交原样。本轮不引入新的物理 Hook、观察订阅、运行任务、缓存或租约；运行资源的拒绝、关闭、失败保留及重试沿用真实核心/资源回归验证。没有统计功能可供双向共存或实机验收。
- 统计功能仍待正式移植；恢复构建不等于完成该功能。需要核实来源业务和宿主签名后，重新落实配置/备份、真实安装器、主题路由、后台查询、主线程显示、账户及窗口隔离、容量与关闭失败处理和设备验收。

## 验证与交付

本轮固定清单①核实及同步、②定位、③修复及验证已完成 3/4；④证据交付将以统一中文提交、远端 `dev` 同 SHA 和干净工作区核对闭环。下列结果均针对当前工作树；没有用旧版本通过记录代替本轮验证。

| 检查 | 命令 | 返回码与证据 | 范围 |
| --- | --- | --- | --- |
| CI 同入口 | `python3 scripts/check_project.py` | 0；[完整日志](project.log) | 原有架构、生命周期、配置和行为套件全部通过；新绑定回归已纳入该入口 |
| 真实功能绑定 | 上述入口自动调用 `python3 scripts/check_feature_bindings.py` | 0；[日志第 343–347 行](project.log#L343-L347) | 真实核心及 `RuntimeFeatures.register`；ID 集合一致、首页底栏优先、默认关闭不运行安装器、缺失/多余绑定均拒绝；Android/业务安装器为替身 |
| 全量 SDK/API102/Compose | `python3 scripts/check_home_bar_ui.py --report-dir /root/workspace/nice-build-repair-124897493908/sdk-report --classes-dir /root/workspace/nice-build-repair-124897493908/sdk` | 0；[编译日志](sdk.log)、[结果](sdk-result.json) | 825 项生产 Java/Kotlin 输入、80 项依赖，Kotlin 和 javac 均 0，输入无漂移，重复类 0；原有警告保留 |
| 宿主状态 | `python3 scripts/check_host_runtime_status.py --json-jar /tmp/join-json-20240303.jar` | 0；[日志](status.log) | 真实 HostRuntime/control/registry/诊断；平台与服务为明确替身 |
| 资源边界与释放 | `python3 scripts/check_home_bar_runtime.py --suite resources --work /root/workspace/nice-build-repair-124897493908/resources` | 0；[日志](resources.log) | 精确字节/条数到限、超限回滚、所有者隔离、待释放保留计费、关闭拒绝与重试、20 代零残留 |
| 格式及暂存状态 | `git diff --check`、`git diff --cached --exit-code` | 均 0 | 没有暂存内容，没有提交或推送 |
| 原文及生产恢复 | 逐文件 Git blob/SHA-256 核对 | 0；[恢复结果](production-restoration.json)及[原文清单](../../drafts/member-statistics/source-manifest.json) | 855 个生产文件与父提交相同；4 个草稿原文完整保留 |

[结果汇总](results.json)记录命令、退出码、日志哈希及交付边界；[编译输入](sdk-inputs.json)、[依赖锁](sdk-dependencies.json)与[Android 依赖要求](sdk-android-requirements.json)保留本轮编译证据。

本报告的提交前快照：分支 `dev`，HEAD 为 `b2dd4f0905fc5658753281eed096c714906faddf`，修改未暂存。用户已在验证通过后授权统一中文提交并推送 `dev`；最终提交 SHA、远端同 SHA 与工作区状态由实际 Git 结果核对并在会话交付中报告。本轮没有跟踪或轮询后续 CI。

源码构建阻塞及本地验证已闭环。统计功能仍为待正式移植的草稿；Android Gradle/Lint/R8、APK、ART/真实显示及同条件长期性能待后续 CI/设备验收，本轮未运行 Gradle、未构建 APK、未操作手机或微信。
