# 聊天滚动开销优化

- 基准：`dev@0e314c5914b34da9217c1f8e3776c5ff7103c5cf`；Nice 1.0.139（148）。现有主要宿主合同为微信 8.0.78（3180）主进程，沿用以前审查的真实声明类及加载器，不新增或替换 Hook。
- 前置审计逐项对照 66 个功能定义及实际安装器，按消息绑定、视图触摸与布局、专用菜单和后台操作分类。原逐项审计与接续前的工作树差异备份在 `1-Nice备份/chat-scroll-audit-20261209/`。已验收的 N 转发生产代码无改动；菜单和实际发送不属于日常滚动的绑行链路。

| 路径 | 减少的工作 | 保留的行为和边界 |
| --- | --- | --- |
| 消息详情 | 弱行索引定位已拥有的标签；已核实的普通文字底部样式原位复用。点击监听读取当前绑定，避免行换消息时重新分配闭包。 | 原生绑定一次，原异常不吞；行、持有者、方向或布局不匹配时走退役/重建，仍保留卡片、通知、头像锚点和迟到回调隔离。 |
| 莫奈 | 已登记且可见的稳定聊天列表在现有绘制边界只入队新增行及明确脏行；直接子项的增删比较不遍历未变化的行子树。 | 整窗/挂载/揭示及队列拒绝仍用原整列表路径和原绘制上限；旧子项仍安排退役；后写、面板、搜索和浮窗不改注册或色彩优先级。 |
| 气泡、文本色与聊天时间 | 气泡种类只确定一次，对比状态记账仅在接近准入上限时按实际弱条目重核；文本色无对应配色时先退出；聊天时间避免无变化的 setter。 | 保留宿主样式、富文本、原生后写及颜色交接；不共享 Drawable 实例来减少分配。 |
| 手势、工具栏、头像、自动语音转文字 | 非聊天 RecyclerView 不分配触摸状态，缓存候选反射元数据；快捷引用只接管自己的视觉属性及 96 ms 回弹。没有可移动提示时不读工具栏/键盘几何；未命中头像规则不做分类；失效的语音行不发起网络状态查询。 | 手势阈值、确认、原生引用/复读、提示避让、头像旧用户退役和无效语音释放保持；回弹不取消宿主 View 动画，关停仍保留比较恢复责任。 |
| 艾特、撤回、群聊名称及通知 | 艾特只在子开关、群聊/类型命中后读取详细快照，不对无关 MOVE 命中测试；撤回复用原行绑定，无记录时不查散列，真正绘制才分配画笔；群聊实名尾字按成员合并刷新，资料缓存大小改增量记账；群名与退群提示不重复求同一条件。 | 保留艾特标记、联系人跳转、撤回即时更新及行复用/原生后写；一个待执行回调保留全部待刷新成员，超过成员集合边界回退已有全量刷新。 |

## 生命周期和预算

- 18 个生产文件均在 `runtime`；不改配置、备份、功能定义、共享 Hook 管理器、目标表、版本或已验收的 N 转发代码。本轮不改变配置格式或版本降级语义。消息绑定、昵称绑定及背景/文字恢复沿既有共享顺序，保持各自开关、订阅和比较恢复。
- 66 项定义/安装器保持一致。当前实际声明合计 854,835,200 B，上限 854,867,968 B，余 32,768 B；变更前后相同，为准入上限而非内存实测。不新增工作线程或轮询，不增加莫奈的批次/遍历上限。
- 复用详情旧弱行 token；莫奈候选 scratch 以现有最多 384 个直接子项为界，只在检测到变化时使用且 `finally` 清理；消息气泡对比容量 1,024 保持；撤回行最多 64，并持续监听未撤回的可见行以接收后续撤回。左划新增的私有弱记录最多 256（只在真实横划修改属性时登记；无手势无记录），回弹结束/再绑定/停用恢复后释放，仍在既有 4 MiB 运行时封套。实名待刷新身份最多 128（复用一个现有主线程回调槽），超过即合并至现有全行覆盖。
- 未把只有用户操作才进入的长按、相册、播放、N 转发等路径算作滚动逐行开销。悬浮外壳、四页沉浸、DPI、第三方脚本保留原功能行为；没有无依据缩减支持范围，也不假设这些组合在真实设备完全无开销。

## 已复核的工作量对照

- `scripts/check_monet.py --performance attach`：当前生产代码用同一组替身通过 24 轮原生 attach/退役，每轮新行按时着色，未变化兄弟行的子树遍历为 0，清理后未见账本增长。`--production-revision 0e314c5 --performance attach` 用相同替身在“添行不遍历未变化兄弟行”断言返回 1，确认这项工作量差异不是夹具本身造成。
- 消息详情夹具用明确的普通文字持有者和真实对应的 RelativeLayout 复制构造合同，确认标签实例复用、点击读取当前消息、原生异常原样传播、失败清理及下一次绑定恢复。联合消息路径仍覆盖消息详情、艾特与撤回启停；替身不代表原生像素。

## 本地验证记录

以下在当前工作树执行，使用 JDK 17。`SDK` 是 `check_payment_page_sdk.py` 本次输出的目录；`MESSAGE` 是 `check_swipe_quote.py` 本次生成的替身目录，位于 SDK 之外。命令的完整参数、返回码及日志已留存于 `1-Nice备份/chat-scroll-audit-20261209/optimization/verification/`。

| 检查 | 返回码 | 关键覆盖 |
| --- | ---: | --- |
| `python3 scripts/check_project.py` | 0 | 项目约束、资源与配置检查 |
| `NICE_SDK_OUTPUT=SDK python3 scripts/check_payment_page_sdk.py` | 0 | 当前 SDK/API102/Compose 定向编译；Kotlin、Java 均为 0，提交前核对 1032 个生产输入均未漂移 |
| `python3 scripts/check_swipe_quote.py`（`NICE_SWIPE_SDK`、`NICE_SWIPE_INPUTS`、`NICE_SWIPE_WORK` 指向本轮产物） | 0 | 快捷引用/复读、消息详情、艾特与撤回共存；双向启停、原生一次、回弹与宿主属性保护、失败恢复和容量边界 |
| `python3 scripts/check_message_text_color.py --reuse-message-work MESSAGE` | 0 | 文本色安装、原生富文本与关闭恢复 |
| `python3 scripts/check_message_bubble.py --reuse-message-work MESSAGE`；`python3 scripts/check_message_bubble_monet.py --message-work MESSAGE --work …` | 0 / 0 | 气泡与文本色、莫奈的恢复顺序，各 80 轮；共享消息项、部分失败及媒体往返 |
| `python3 scripts/check_monet.py` | 0 | 窗口挂载、搜索/浮窗替身、绘制边界、原生后写与容量恢复 |
| `python3 scripts/check_chat_toolbar_runtime.py --sdk SDK/runtime --work … --report-dir …`；`python3 scripts/check_voice_extension.py --sdk SDK/runtime --work …` | 0 / 0 | 聊天提示避让、语音功能运行链及资源释放 |
| `python3 scripts/check_custom_avatar.py --reuse-sdk …` | 0 | 头像未命中、复用、关闭恢复、共存订阅和通知/桌面路径 |
| `python3 scripts/check_real_name_tail.py`；`python3 scripts/check_real_name_tail.py --installation`；`python3 scripts/check_chat_name_sharing.py` | 0 / 0 / 0 | 实名尾字/头衔共享行、成员定向刷新、双向启停及失败恢复 |
| `python3 scripts/check_feature_bindings.py`；`python3 scripts/check_recall_views.py`；`python3 scripts/check_group_notice_links.py` | 0 / 0 / 0 | 入口登记、撤回徽标绘制/复用、群聊通知链接与启停 |
| `git diff --check` | 0 | 工作树差异格式 |

收尾中的气泡归档断言原本只容许早期两类媒体的总上限，现按实际媒体所有者验证旧配额仍完整保留，未修改生产归档上限。气泡/莫奈检查去掉重复生成的 `View` 标签与 `TextView` 文字方法；头像替身补齐 `Bundle.getBoolean(String, boolean)`。三项修正后均以当前生产代码复跑，旧失败日志保留。

## 实机验收边界

JVM 的工作计数和行为替身不是 Android 像素、R8、ART 或帧时间证据。偶发掉帧尚无设备帧轨迹，不能唯一归因；不承诺完全消除卡顿或已经降低 RAM。实机以相同微信版本、手机刷新率、温度、设置组合和滚动区段作对照；至少覆盖私聊、群聊、搜索入聊和浮窗返场，记录长帧/掉帧、CPU、GC 与至少 60 分钟内存趋势。未运行 Gradle、不构建 APK、不操作微信、不追踪 CI。