# Nice 莫奈首次显示延迟：面板裁剪与键盘可见事件修复审查

## 实机反馈与现有证据边界

用户已反馈安装 Nice 1.0.111 后，首次打开加号／表情面板仍不着色，必须拖动；红包／转账键盘须点数字才着色。该反馈明确证明 1.0.111 未解决首次显示问题。

此前 Nice 1.0.110 定向诊断日志中，支付页 `WcPayKeyboard.u()` 首次扫描把内部金额控件记录为 `target_hidden`；约65秒后 `v()` 再次触发，目标在毫秒级完成着色。日志四个高频 surface 批次各有512样本上限，且无像素帧捕获。结合微信3180 DEX，证据说明存在“初始子树不可见／未入队，后续用户路径触发后补染”的缺口；但这些日志不是1.0.111的新进程采证，不能证明新提交中新增的动画Hook实际到达，更不能把入口裁剪推断说成已实机确认的唯一根因。

## 1.0.112 源码改动

1. 保留1.0.111对 `gy5.e.onAnimationStart(Animator)` 与 `gy5.j.onAnimationStart(Animation)` 的精确成功观察。
2. 批处理新增严格限定的 surface reveal 路径：只有加号 `AppPanel`、`ChatFooterPanel` 和 `WcPayKeyboard` 的已登记子树，在相关功能启用且节点 attached+shown 时，允许跳过全局矩形裁剪，提前准备颜色，避免入口变换期间下一次用户滚动才处理。普通离屏列表、foreign窗口及GONE/INVISIBLE节点仍被排除；遍历/候选/账本上限不变。
3. 增加一条FeatureContext管理的 AOSP `View.setVisibility(int)` 成功观察。仅当存在弱引用登记的待处理支付键盘时，检查成功显示的View是否为该键盘后代；命中后复用原窗口队列重新入队并移除该一次性待处理引用。键盘隐藏／功能关闭时清理；没有轮询、延时重刷或逐帧工作。
4. 版本升为 Nice 1.0.112（121）；31修改、26成功观察、60句柄、62资源槽；既有4MiB账本、2048弱视图、32共用根、单任务槽及绘制额度保持。

## 回归与限制

JVM夹具覆盖面板/键盘在attached+shown但模拟入口裁剪时第一轮队列着色、键盘后代真实VISIBLE写入重入队、隐藏子树/无关控件隔离和关闭恢复。最终 `python3 scripts/check_monet.py` 与 `python3 scripts/check_monet_integration.py --deps /tmp/nice-monet-sdkdeps-110 --work /tmp/nice-monet-animation-fix-sdk` 均退出0，`git diff --check`通过。此类夹具验证生产源代码在所建事件模型下的行为，不证明Android ART Hook到达、微信真实动画顺序、像素首帧或性能。

不得宣称1.0.112已实机修好。必须从推送提交外部构建并安装，逐项验证首次打开即上色且不触摸：加号、表情、红包、转账；任何失败须继续用进程内有界事件记录定位。未运行Gradle、未构建APK；修复版实机验收待用户确认。
