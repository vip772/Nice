# 1.0.57 统一选择样式审查

## 基准与需求

- 目标 `/root/Nice` 的 `dev`：`0345aa1577dca17b258e0096c2ee95dfd4eb15b0`；开始时工作区干净、diff检查通过，实际远端dev同哈希。
- 参考 `/root/pl` 本轮保持只读。用户明确确认上一版1.0.56验收成功，再授权实施本轮样式调整及中文提交推送。
- 固定清单为①核查、②改造、③本地验证、④提交推送；以实际远端同哈希、干净工作区及交付前输入核对完成④。

## 实现与直接消费者

1. 固定结果设置使用现有 `PaymentChoiceRow`，在功能页直接下拉并即时保存；兼容旧dice/rps三级路由。原配置键、默认值、备份、互斥分支与结果映射保持。
2. 新增app内 `CapsuleChoiceOverlay` 和纯选项模型 `CapsuleChoices`，供 `GameEmojiActivity`、`EmojiChoiceActivity` 两个直接消费者复用。表情艾特保留粉色普通、橙色艾特与原回传值。
3. 骰子按钮显示1～6且六色不同；猜拳显示剪刀／石头／布且三色不同。按钮外没有标题、卡片、蒙层或背景，使用原透明且不调暗的Choice主题；空白点击及返回取消。
4. 使用FlowRow，每行至多三个、横纵16dp间距、24dp安全边距与系统安全区；短窗口可纵向滚动。布局规则静态核查并经真实Compose编译，真实宽度／字体与触摸效果不由JVM替身证明。
5. 游戏保留game_reply／握手100／1～6或1～3／取消-1，先finish再异步回执及投递拒绝兜底；艾特保留choice／握手2／0、1／取消-1。没有合并有冲突的协议。
6. `AGENTS.md`、统一功能清单新增必须复用现有选择样式的约定，详细组件、场景和验收标准见 [CHOICE_UI](../../../CHOICE_UI.md)。本版1.0.57（66）。

## 兼容、依赖与开销

本轮core/runtime没有源码差异，没有新增／替换／删除宿主Hook、资源所有者、后台线程、任务队列、配置、共享白名单或预算。运行链仍为微信3180主进程的精确 `b0.sj(String, EmojiInfo, e9, MsgIdTalker, p95.d, int):void` → 原有GameEmojiFeature／GameEmojiUi → Nice游戏选择Activity → 原回执／重发；同开表情艾特时继续游戏外层、艾特内层、弱身份异步重发与原生至多一次。固定模式与普通表情透传不受渲染组件影响。

两条UI通道仍各自拥有请求、会话和回执，组件只渲染最多六个选项，不持Activity、ResultReceiver、业务请求或全局回调。共享颜色是固定六项不可增长数据，页面选项在onCreate构造一次；没有新增轮询、文件／网络、图片缓存或每次Hook的分配。

资源仍沿1.0.56记录：固定模式1物理目标，选择模式2物理目标及一个生命周期监听器；每代最多一个Pending／Request／打开任务／活窗口。资源容量和完整真实字段／签名依据保留于[首次移植审查](../REVIEW.md)，本轮以最终游戏回归复核实际生产安装器、共享和清理，不扩大结论范围。

## 验证证据

最终四组检查4/4退出0，908个输入在最终运行期间前后SHA256完全一致；相关10消费者115物理目标和80轮整图重开通过。交付前README仅更新版本摘要，全部生产／验证源码另按交付输入核对。最终命令、各返回码与日志见 [results.json](results.json)；生产／验证输入前后SHA256见 [input-stability.json](input-stability.json)、[inputs-before.json](inputs-before.json) 和 [inputs-after.json](inputs-after.json)。运行器为 [runner.py](runner.py)，环境基准为 [environment.json](environment.json)。

- `python3 scripts/check_choice_ui.py`：生产选项模型、两个生产Activity及生产HostSession编译执行；验证九个游戏值、六色／三色、艾特0／1，握手隔离、先关闭后回执、重复点击／迟到回调、空白／返回／远程关闭／销毁取消、会话失效、无效type、配置重建及Handler拒绝。
- `python3 scripts/check_payment_page_sdk.py`：真实app页面、共享FlowRow组件、SettingsModel与core/runtime/script源码经本机SDK／Compose编译器定向编译。
- `python3 scripts/check_project.py`：配置／备份、核心行为、XML、模块依赖边界、功能资源守卫、生产HostSession及Java语法。
- `python3 scripts/check_game_emoji.py`：当前生产API102编译，九种资产／12字段、普通表情透传、所有选择／取消／迟到回调、游戏与艾特两种启停顺序、20次在途关闭、共享失败清理与相关组合；实际覆盖以game.log为准。

JVM检查中的Android调度、Binder、Activity任务和Compose渲染为明确替身；布局静态守卫不等于真实绘制测试。测试脚本明确输出此边界，不将本地检查写作实机通过。

首轮SDK/Compose检查因ExperimentalLayoutApi导入包错误退出1；核对本机foundation-layout依赖后修正为androidx.compose.foundation.layout.ExperimentalLayoutApi，并清理页面无用导入。首轮输入变化及失败日志完整保留于attempt-1目录；修正后的四组最终检查重新绑定同一固定输入快照，最终结论仅取本目录顶层results.json。

## 实机与交付边界

上一版1.0.56基本功能已由用户确认成功，本轮新UI实机0/1。真实透明窗口、六色／三色视觉、横竖屏／分屏／大字体、空白和按钮触摸命中、选项到真实发送／艾特切换待用户实机确认；Android/R8、ART／Binder、长期内存与同条件至少60分钟流畅度无本轮测量，不计通过。

未运行Gradle、未构建APK、未操作手机、不追踪CI。交付仅在四组允许检查全部退出0、输入稳定、统一中文提交推送与远端／干净状态核对后计源码4/4。最终Git证据以包含本记录的提交及交付时实际核验为准。