# 系统时间样式与远端整合交付

用户最新授权：查看并拉取远端更新，适配后统一提交推送。此前“不提交、不推送”为移植阶段要求，本轮以最新指令为准。

## 整合范围

- 本地原基准 `460b859c1bf6a41301eccd312ce5d63c5a623565`，先备份全部34个未提交文件至 `/storage/emulated/0/1-Nice备份/remote-integration-20261125/`，保存工作树归档与 SHA-256；Git stash 保留恢复副本。
- 联网取得远端 `aec157c`（修复悬浮输入框导航恢复与标题栏分体更新），快进到该提交，再恢复本地修改。仅 AGENTS.md 和 README.md 的顶部摘要发生文本冲突，已同时保留两侧记录。
- 远端五个 floating/monet 生产文件与 origin/dev 完全一致；保留导航字段 C、导航背景原值交接／失败恢复和分体标题栏子视图更换修复。
- 系统时间样式保留独立配置、Nice 主题、FeatureContext 管理、共享精确消息绑定、关闭恢复及异常边界；用户资源预算规则完整保留于 AGENTS.md，并接入统一功能清单。
- 远端已使用 1.0.117（126），本次递增为 **1.0.118（127）**，避免版本号重复；功能说明和首页摘要同步。

## 资源及兼容边界

本轮整合不改 FeatureResourcePlan 或任何全局上限。系统时间样式申报1 MiB，128弱时间控件及原生文本1024字符边界保持；缓存全局上限96 MiB。当前32功能申报100237312 B（95.59375 MiB），剩余425984 B（416 KiB），按整合工作树编译产物读取真实FeatureResourcePlan核算，见 integration/budget.log。预算是申报准入，不是实际进程内存测量。原移植的预算拒绝、失败回滚、清理失败重试、迟到回调和消息详情／防撤回共存证据见 [移植审查](REVIEW.md)，本轮重新验证整合后的工作树。

## 整合验证

执行入口：[integration/verify.py](integration/verify.py)。七组串行：完整生产SDK/API102重编译及消息专项；悬浮标题栏、运行时、真实安装器；全部设置页面SDK/Compose；完整APK原生签名核验；项目检查。日志、命令／返回码、冻结输入和结果存于 integration 目录，以实际结果文件为准。

默认不运行 Gradle、不构建本地APK、不操作手机，不追踪 CI。SDK／JVM 使用明确的平台与宿主替身；原生签名核验不等同ART执行、像素、触摸及同条件至少60分钟内存／流畅度实测。系统时间样式和远端悬浮修复的新版实机均待验收。

检查过程保留两项环境记录：等待工具超时导致标题栏检查被中断（driver-interrupted.log／floating-header.interrupted.log），从该组恢复，已成功的完整SDK／消息专项未重复；原生签名脚本默认指向另一环境的JADX jar，本机不存在，失败记录native-missing-parser.log，改用本机缓存smali-dexlib2及Guava classpath后通过，未修改原断言或生产代码。最终命令及返回码见 integration/results.json，首轮记录保留于results-first-pass.json。

最终七组检查全部退出0，1250项生产／测试／脚本／资源输入前后SHA-256一致，见 integration/summary.json。git diff --check通过。当前源码整合与本地验证2/3完成，最后统一提交推送及联网同哈希核验以实际Git记录和本次交付回复为准。
