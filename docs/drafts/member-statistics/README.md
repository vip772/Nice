# 群员性别好友统计：未完成的接入草稿

提交 `b2dd4f0905fc5658753281eed096c714906faddf` 中新增四个文件的原始字节完整保存在 [原文 ZIP](source-originals.zip)，归档内按原仓库路径存放。旁边四份 `.txt` 是便于审阅的副本，仅去掉行尾空白；它们位于模块生产源码目录之外，不参与 Java/Kotlin 编译。原路径、ZIP 及逐文件原文/审阅副本 SHA-256 见 [原文清单](source-manifest.json)。

本次用户要求修复远端构建。附件 Actions 日志首先失败于 `MemberStatisticsRuntime.kt` 的业务资源守卫。进一步核对确认本提交未完成 Nice 接入：

- 直接创建 `Handler`，违反业务资源必须由 `FeatureContext` 及受管理适配器持有的要求。
- `BaseFeature`、`com.nice.mm.runtime.core.FeatureContext`、`runtime.ui` 设置提供者与主题、`WeChatApis` 均不在本仓库；`runAsyncTask`、`trackResource` 也不是当前接口。
- `MemberStatisticsSurface.kt` 在 runtime 中引入 Compose，违反模块依赖边界。
- 配置 ID 为 `member_statistics`，草稿类 ID 为 `floating_chat_header_member_statistics`；没有 `RuntimeFeatures` 安装器绑定、app 设置路由或真正的标题栏显示桥，`changed` 回调为空。
- 新声明额外申请 512 KiB，超出现行缓存申报总上限；真实核心初始化已复现 `Declared runtime envelope exceeded`。

本轮撤下未实现的生产声明并归档草稿，恢复原有 40 项已绑定功能。没有放宽守卫或扩大预算，没有把空安装器登记为可用功能。这是构建恢复，不能视为统计功能移植完成。

后续正式接入仍须有可核查的来源业务与宿主签名，完整落实独立默认关闭配置、备份、真实安装器、Nice 设置路由、受预算管理的后台统计及主线程显示、账户/窗口/代际隔离、容量拒绝和失败清理、双向启停及实机验收。不能直接将这些文本放回源码目录。

本轮证据见 [构建修复审查](../../evidence/member-statistics-build-repair/REVIEW.md)。
