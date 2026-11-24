# Nice 莫奈四类面板延迟取色：定向时序采证准备

## 范围与结论

本次修改仅补充显式启用的 MonetTrace 诊断，不改变莫奈颜色映射、目标候选规则、入队策略或绘制预算。默认无诊断时不遍历面板祖先、不读取目标颜色、不输出新增日志。

针对 `MonetServices` 已有入口增加以下证据：

- 聊天加号：`ChatFooter.setAppPanelVisible(int)` 回调、面板可见接受、refresh、入队。
- 表情：`ChatFooterPanel.setVisibility(int)` 回调、可见接受、refresh、入队。
- 红包／转账键盘：`WcPayKeyboard.u()/v()` 回调、可见接受及入队。具体页面由 `page=` Activity 类名区分；单凭键盘类不能区分业务页面。
- 批处理：目标子树节点 shown/visible、候选命中、入队 root 的 pre-draw、绑定失败、`before_apply`／`after_apply`。
- 后续覆盖：原生背景 setter 写入及目标子树原生颜色属性 setter 的结果。

`w.zip` 中 WeKit 的 AppPanel/表情绑定入口和支付键盘资源规则只作为对照线索；不用于推断 Nice 的设备根因。

## 记录格式与边界

所有新增事件为 `stream=5`、`event=surface_*`，由 `System.nanoTime()` 记录单调时序；每行带 `pid`、诊断 session、sequence、Activity 页面类名、窗口 root 与目标 View 的进程内身份、控件类名及资源 ID。只记录颜色整数、状态位和对象身份，不读取或记录文本、联系人、消息、截图。新进程有独立 `pid` 和 `event=begin`。

`second` 的高 8 位是 surface family：1=加号 AppPanel，2=表情面板，3=支付键盘；低位是事件状态位。聊天面板 visibility 回调首参保留原可见参数；支付键盘的无参显示入口用首参 1 表示显示回调；batch visibility 低位 bit0=shown、bit1=global-visible；batch candidate 低位 bit0=visible、bit1=candidate。属性写入事件首参为写入后 `ColorStateList` 默认色，低位记录 `Property.ordinal()`。

新增流使用已分配的事件槽位 48–63，不挤占既有 trace 事件；全局诊断仍为显式标记启用、30 分钟过期。surface 流最多 8208 条，每个事件最多 512 个样本，并有 5 秒相同身份/值去重。超过上限会停止该流并记录截断事件；原通用流额度保持不变。

## 验证与限制

本记录只证明源码诊断路径和预算检查；尚无用户设备时序数据。JVM 检查不能证明微信 ART 上 Hook 到达情况、实际像素首次变化或后续覆盖原因。未运行 Gradle、未构建 APK、未操作手机。
