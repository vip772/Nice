# 莫奈：搜索入聊与浮窗往返修复

上一轮基线 `9d38440`；本轮源码基线 `4f02725`。用户确认新版首页直达聊天的分组栏闪色已修复。本轮问题是搜索入聊后的气泡、资料页及「我」页面掉色，以及浮窗往返后的聊天、资料和「我」页面掉色。用户提供的截图显示局部原生色回归，不足以独立确认具体 View 或系统窗口层。

- 录屏为约 3.34 秒的入聊/返回片段，不包含浮窗切换。缩至 108×234、按约 60fps 对齐抽帧；x=78..103、y=25..28 的通栏区域在转场前约 `#ede7eb`，约 1.45 秒变为相邻页面底色 `#faf0f6`，返回后恢复为通栏色。数值有压缩/合成误差，不用于断定单帧的具体 View 或窗口系统图层。
- 日志最后一条队列异常与最后一条并发修改异常均早于 `9d38440` 提交时间及 21:40:57 的末次模块启动，导出中没有更新的同类错误；不能用历史异常解释本轮截图，也不能把未复现写成永久消失。
- 微信 8.0.78（3180）APK SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。`TaskBarContainer.y` → `TaskBarBottomView.onDraw` 读 `d` → Paint 填充；`r0.run` 用 `a07/BW_93`（浅色 `#ededed`、夜间 `#111111`）或 `j7/u`（`#111111`），`b0.v` 会重算 alpha 再调用同一 setter。现有反编译片段见 [status-groupbar](../status-groupbar/REVIEW.md)。此前 Session 隐藏分组条就恢复原生填充；上一版的可见前色板刷新不覆盖这个方向。现在分组显示时维持原透明交接，隐藏时只在启用莫奈表面且现有 lease 有效时映射已核实的两种中性底色，保留原 alpha，特殊颜色原样。停止后比较恢复，不新增 Hook。
- DexSQL 直接查询 `/sdcard/Download/微信8078.apk`。Manifest 显示搜索结果属于 `FTSBaseUI` 家族，目标会话为独立 `ChattingUI`；资料页为 `ContactInfoUI`。`ChattingUI` 声明自行处理 `screenSize`，`LauncherUI` 有 `onMultiWindowModeChanged`，`ContactInfoUI` 有配置回调并在 `x7()`、`t7()` 直接写入页面背景。FTS 的混淆调用图未能直接证明目标点击方法，故搜索入口差异作为场景证据，不冒称已定位到 FTS 点击回调。
- 根因定位到已登记窗口的停止/重绑边界：浮窗转场的 `onStop` 会撤销该 Activity 的绘制与尺寸监听；对于自行消费配置变化且不触发新的 `onResume` 的微信页面，窗口可能继续显示但 Nice 不再为其排队。现利用已有 Activity 生命周期回调以弱引用保存最多16个近期活动页面；在既有 Activity 背景/聊天成功刷新信号和配置刷新时，恢复当前 Decor 所有者并将已登记子窗合并入现有有界队列。销毁时移除引用。无新增 Hook、成功观察目标、预算、轮询或列表滚动遍历。配置/重绘期间仅对仍活动页恢复；普通配置事件不会复活标为 stopped 的窗口。
- 回归覆盖 FTS 路由到 `ChattingUI` 后气泡主题、Activity 自行配置回调后的聊天 Surface/气泡重绑和关闭时原生气泡恢复；另覆盖 `ContactInfoUI` 风格页面及浮窗往返。

附加回归模拟同色板原生重绑定、尺寸改变无 resume、恢复全屏、停止/关闭监听释放，以及分组隐藏前后与原生写入的 alpha/原色恢复。JVM 替身不等同于三星窗口合成或实机像素。未做 Gradle、APK、CI 或手机操作；Canvas 两份 269 项审查仍均为部分审查，真实像素及长期性能未验收。

## 验证

- `check_monet.py --production-revision 9d38440`：新增同色板窗口重绑定用例按预期失败（退出 1）；工作区 `check_monet.py` 全量退出 0。
- `check_pinned_groups.py`：全量退出 0，含既有安装/清理以及 25 轮分组透明交接、隐藏期原生填充、真正零透明度、未知颜色及关闭恢复。原基线的可见前夹具不能把 `View` 写入生产匿名子类字段，也未设置可见条件和 worker 线程，在断言前失败；本轮以实际 TaskBar 转场契约回归替代该无效夹具，不等同于验证分组条实际屏幕像素。
- `check_monet_host_contracts.py --host-root /sdcard/Download/wechat8078_decoded`：退出 0。`check_monet_integration.py`：SDK/API102、共享目标、沉浸协作检查退出 0，输入哈希未变。
