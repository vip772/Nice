# Nice 1.0.113：表情面板后代晚显事件闭环

## 实机反馈

用户确认 1.0.112 加号面板、红包和转账首次打开均已上色；表情面板首次打开仍需拖动后上色。该反馈是当前唯一设备验收证据，表情问题仍未实机闭环。

## 源码缺口与修改

`MonetServices` 在 `ChatFooterPanel#setVisibility(VISIBLE)` 后立即刷新面板子树。刷新按 `isShown()` 处理节点，因此首次扫描时隐藏的后代不会染色。原有全局 `View#setVisibility(I)` 成功观察只将支付键盘加入待处理弱引用集合；表情面板没有在后代真实写入 `VISIBLE` 后重新入队的对应路径。

1.0.113 为已通过精确类型、聊天归属、附着、可见及 foreign 检查的表情面板登记最多 `MAX_ROOTS` 个弱引用。复用已存在的 `View#setVisibility(I)` 成功观察：只要登记的表情面板仍有效，且其后代真实写入 `VISIBLE`，就把该面板重新交给同一窗口队列。面板隐藏、脱离、失效时清除登记；功能关闭时统一清理。没有新增 Hook、资源槽、定时器、延时重试、逐帧循环或全窗口扫描。

## 验证

- `python3 scripts/check_monet.py --first-visible all`：通过。新增回归先让表情面板内部页面在首轮扫描时保持整体 `GONE`，再真实写入 `VISIBLE`，确认后续窗口队列完成着色；旧基准提交在此断言失败。面板首显、无关内容隔离、图片保留、关闭恢复及稳定帧无扫描一并通过。
- `python3 scripts/check_monet.py --scene-boundary all`：通过（JVM显示列表输入验证，不代表真实像素）。
- `python3 scripts/check_monet_integration.py --deps /tmp/nice-monet-sdkdeps-110 --work /tmp/nice-monet-emoji-113-sdk-final`：退出码 0；SDK/API102 集成检查通过，仍不代表 Android ART/R8 或像素验收。
- 对固定基准提交 `a89dae8` 执行同一新增测试：预期断言失败，未获得“emoji page's real VISIBLE event requeues the active panel”；当前工作树通过。该旧版失败对照说明夹具确实区分本次源码修复。
- `git diff --check`：通过。
- 未运行 Gradle、未构建 APK、未操作手机。

## 验收边界

该修复基于源码链路缺口和新增回归，不是对用户设备该次失败的进程内直接采证。仍须外部构建并安装 1.0.113，验证表情面板首次打开无需拖动即可着色；其余三项沿用用户对 1.0.112 的实机通过结果，不在本次重新验收。Android ART/R8、真实像素、首帧时延和长期性能不由上述 JVM 检查证明。
