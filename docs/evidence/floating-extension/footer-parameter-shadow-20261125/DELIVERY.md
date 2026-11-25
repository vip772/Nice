# 同版本悬浮输入框修复交付

基准：`dev` / `d7f308c93592e882812f3df304c576a0a1560a03`。用户授权修复后统一中文提交推送，保持 **Nice 1.0.119（128）**。

固定清单：①现场与定位、②修复与回归、③最终本地验证已完成 **3/4**；④以包含本文件的统一中文提交、联网远端 `dev` 同哈希、干净工作区及提交树输入复核为源码 **4/4** 条件。最终提交哈希与实际核对结果见交付回复，实机验收另计。

## 完成范围

- 恢复扫描剪除隐藏、AdapterView 和 RecyclerView 分支；保持 1024 节点、32 个 Footer 以及完整批次收集后再修改的边界。
- 缓存聊天通过既有 C1 成功回调，在附着、可见且直接父容器合法时接管当前参数；不新增 Hook、轮询或强制显隐。
- 圆角 outline 保留裁剪并关闭平台投影，外部阴影仅绘制在卡片整个矩形之外，保留阴影参数与原生 alpha。
- 阴影添加／移除失败保留原 host 与清理债务；卡片持久化退役意图，A→B 失败后原生回到同一 A 也先重试旧清理，再新建阴影。

已确证的是漏接管及恢复缺口。尚无设备进程内证据证明它们能唯一解释用户报告的“聊天整页消失”，本地结果不登记为该现象已经实机修好。

## 资源与修改

输入框声明前后均为 **11 修改目标／16 通用句柄／3 转交句柄／1 DEX 租约／0 任务**。全局上限不变；现有 Footer UI 所有者最多持有 32 × 3 个阴影，每个 8 层、最多 48 个祖先身份。无 Bitmap、新线程、任务或额外监听；清理失败继续保留原代及预算。[预算明细](budget.json) 是声明与所有权边界，不是设备内存测量。

主要修改：

- [FloatingChatFooter.kt](../../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingChatFooter.kt)：缓存接管、外部阴影归属、失败退役重试。
- [FloatingFooterRecovery.kt](../../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingFooterRecovery.kt)：恢复扫描剪枝。
- [FloatingFooterShadow.kt](../../../../runtime/src/main/java/com/nice/mm/runtime/host/floating/FloatingFooterShadow.kt)：有界、可清理的外部阴影绘制。
- [安装检查入口](../../../../scripts/check_floating_install.py)、[平台替身](../../../../scripts/floating_install_fixtures.py)及[恢复](../../../../scripts/fixtures/floating/FloatingFooterRecoveryChecks.java)、[显示状态](../../../../scripts/fixtures/floating/FloatingFooterRenderingChecks.java)、[阴影命令](../../../../scripts/fixtures/floating/FloatingFooterShadowChecks.java)回归。
- [功能说明](../../../FLOATING_EXTENSION.md)和[审查及验收边界](REVIEW.md)。版本、页面、配置备份字段与资源定义未改。

## 验证

接续时核实上一轮验证进程仍在运行，没有重复启动；[final-1 汇总](final-1/summary.json) 收齐五组退出 0、1255 项输入前后哈希一致。其后发现的退役重试缺口由新增回归先复现，再修正。

| 验证对象 | 命令 | 退出码与证据 |
| --- | --- | --- |
| 最终工作树五组 | `python3 -u docs/evidence/floating-extension/footer-parameter-shadow-20261125/verify.py --output docs/evidence/floating-extension/footer-parameter-shadow-20261125/final-2` | **5/5 均为 0；1255 项输入前后哈希一致**；[汇总](final-2/summary.json) |
| 实际旧版恢复生产代码 | `check_floating_install.py --floating-ref d7f308c --suite recovery`（完整参数见记录） | 预期 1；[结果](old-recovery/result.json)、[断言日志](old-recovery/suite.log) |
| 中间稿同面板回归缺口 | `check_floating_install.py --suite rendering`（完整参数见记录） | 预期 1；[结果](retirement-before/result.json)、[实际异常](retirement-before/suite.log)、[输入指纹](retirement-before/input-sha256.json) |
| 阴影历史专项及合成负对照 | 接续前已有日志，未据此补写未知的历史退出元数据 | [专项通过](retained-shadow/standalone-pass.log)、[删除矩形排除后的合成失败](retained-shadow/synthetic-clip-negative.log) |

五组依次覆盖完整生产 SDK/API102 编译及沉浸关联、实际悬浮安装器／恢复／显示状态／阴影命令、共享运行时、完整微信 3180 APK 原生合同，以及项目守卫与 core／莫奈回归。验证脚本保留每条完整命令、起止时间、退出码与输入哈希。Canvas、View、测量及 API102 执行体为明确 JVM 替身；检查不证明 ART、RenderNode 像素或实际页面测量。

## 实机待验收

1. 修改任一参数后返回已有聊天，无整页消失、无需重启；同 Launcher 缓存返场、上置／下置、IME／表情／工具切换。
2. 输入行及表情／工具四角、阴影 0／默认／最大、浅深色和原生淡入淡出，实际裁剪／层次及触摸正常。
3. Android/R8、原生 ART Hook、横竖屏／系统栏，以及同条件至少 60 分钟的帧耗时、CPU、分配／GC 和内存趋势。

未运行 Gradle、未构建本地 APK、未操作手机或追踪 CI。若新版仍整页消失，需显式启用有界结构采证进一步归因，不能以本地替身结论代替设备根因。

## Git 状态

统一中文提交标题：`修复悬浮输入框参数恢复与圆角阴影`。提交推送后需再次核对：本地 HEAD 与联网读取的 `origin/dev` 相同、工作区／暂存区为空，以及提交树中的 1255 项生产和验证输入与最终批次哈希完全一致。实际 SHA 与闭环结果由交付回复附上；不追踪 CI。
