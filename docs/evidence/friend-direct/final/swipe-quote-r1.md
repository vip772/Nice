# 左划引用专项验证续记：已完成SDK的安全复用（r1）（2026-12-01）

主代理要求避免在 friend-direct 全SDK/API102/Compose 编译成功后再次编译整个 runtime。为此，[check_swipe_quote.py](../../../../scripts/check_swipe_quote.py) 新增可选 `NICE_SWIPE_SDK` 与 `NICE_SWIPE_INPUTS`；两者必须同时设置。仅有其一时立即拒绝。复用时读取同目录 `result.json`，只接受 overall/Kotlin/Java 返回码均为0、`changed_inputs` 为空且 `input_count` 与 inputs 字典条数一致的完成凭据；把输入字典与 core、runtime、script-engine、app 下全部当前 `.java` 和 `.kt` 生产源相比较，增删或hash差异均拒绝。检查结束也再次核对生产输入。SDK之外新建独立 overlay 编译 Java fixture/check，不修改 SDK；有 `.kt` 专项额外源时通过 K2 与 `-Xfriend-paths` 编入 overlay。当前 swipe fixture extra 目录中为0个 `.kt`，所以没有额外生产 K2 步骤。没有设置两项复用变量时，既有全量当前 production Kotlin/Java 编译仍保持原行为。

## 轻量拒绝测试

[拒绝路径结果](swipe-sdk-reuse-controls.log)退出码为0。通过 AST 加载脚本函数和替身 subprocess，验证六项拒绝都发生在任何编译／suite subprocess之前，且不创建输出目录：

- 只给 SDK 或只给 receipt。
- 输出工作目录位于 SDK 内。
- 缺少必需 swipe 回归源。
- SDK receipt 与当前生产输入存在差异。
- Kotlin/Java/总编译未成功或编译输入数不相符的合成失败凭据。

旧 SDK 上的真实输入差异被精确识别为 `FeatureDefinitions.java` 与 `RuntimeFeatures.java`。这两文件属于全SDK编译完成后并行修改的群功能集成输入，不是该拒绝测试中的代码失败。

## 实际复用 r1：业务通过，但收尾冻结失败

使用第一次全SDK结果 `/tmp/nice-friend-direct-136-sdk` 和 `docs/evidence/friend-direct/final/sdk-compile/inputs.json`，执行完整 `check_swipe_quote.py` 复用模式；没有重新编译整个 runtime。

[swipe-quote-r1.log](swipe-quote-r1.log)及[退出码](swipe-quote-r1.exit)保留第一次尝试。SDK receipt 的 880 项源在检查开始时全部与当前输入匹配。四个完整suite均通过：

- `ModificationBudgetChecks`
- `ChatBindingChecks`
- `MessageDetailsChecks`
- `SwipeQuoteChecks`，包含当前左划抬起路径回归

所有suite执行结束，最终生产源复核检测到主代理在全SDK编译完成后修正了 `FeatureDefinitions.java` 与 `RuntimeFeatures.java` 格式，因而脚本以source-drift为由退出1。该退出码表示 SDK 与最终工作树收尾时不再同源，并非四个suite或业务回归失败。保留产物于 `/tmp/nice-friend-direct-136-swipe-reuse-final/overlay-q8do4ar1`；SDK未修改。不能把本次记作与最终冻结输入一致的SDK复用通过。

按主代理指示暂不重跑完整suite。等待多窗／取消覆盖修正和SDK-r2、source冻结后，才以新的work目录运行最终复用，避免覆盖r1证据。
