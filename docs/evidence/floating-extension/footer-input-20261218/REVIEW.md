# 悬浮输入框上置面板输入时的重复工作

2026-12-18，`main` 基准 `11f4b0cad65f908460d5e6ad016bbec3ae236bb6`，Nice 1.0.139（148）。用户反馈在微信 8.0.80（3220）开启上置选项、打开表情或加号面板后打字严重掉帧。已复现并消除两处主线程重复工作。实际掉帧中各项开销所占比例、修复后的流畅度和长期表现待同条件实机验证。

## 证据与修改

- `FloatingChatFooter.attached` 同时观察 `ChatFooter` 及其内部面板父布局。上置时微信的 `ChatFooterBottom` 从输入行移到内部 `RelativeLayout`。当内外两级均完成布局，旧版两个回调都会经 `geometry`、`style`、`refreshCards` 检查卡片填充和阴影祖先链，分别重算高度并调整提示位置。随后 `beforeDraw` 还会再刷新卡片。纯重绘没有这两个布局回调，但已接管的纯色卡片仍会在 `preserveNativeCardWrite` 和 `refreshCardColor` 各读一次逻辑背景。
- 内层布局只登记变动。外层布局同步核对原生 AppPanel 实例、输入行高度、边距和面板限高。只有内层回调时，由原有绘制前回调补算。每次尺寸核对同时读取导航栏和输入法占用，避免同一次变化在绘制前再次触发面板高度计算。继续纠正微信随后改写的边距。布局触发的卡片和新消息提示更新统一取绘制前的最终位置。挂载、显式切换、原生刷新入口继续即时处理。
- 普通卡片本次读取的背景同时用于原生改色检测和颜色映射。莫奈背景交接后仍重新取值，关闭及移除卡片时单独核对最后一次原生写入。保留原生渐变和淡入淡出，不跨帧缓存背景，不延时重刷。上下置共用此背景读取逻辑，下置的布局时序和轮廓保留。
- 3220 的 DexSQL 调用关系、JADX 上下文、Smali 及布局资源核对显示，`ChatFooter.r1` 可调整底部高度和边距，`AppPanel.setPortHeighPx` 在高度变化时标记尺寸待刷新，`AppPanel.C` 按条件重设内容尺寸。`g2.afterTextChanged` 可见 `w1` 调用，未证明每个字都触发 `r1`。本轮不改这些调用、键盘滚动、表情选择、加号工具或原生动画，不对每次按键假设布局次数。

## 同一回归下的调用次数

`FloatingFooterRenderingChecks.abovePanelInputLayouts` 通过实际安装器和悬浮输入框运行代码，Android、微信及 API102 回调由 JVM 替身提供。分别打开表情和加号面板，两组结果相同。每列表示单个面板场景的合计。阴影裁剪读取用于计数位置检查，不能据此计算 GPU 绘制次数。

| 场景和观测项 | 基准源码 | 修改后 |
| --- | ---: | ---: |
| 20 轮内层布局、外层布局和绘制前回调，输入卡片裁剪读取 | 60 | 20 |
| 同上，可见面板祖先裁剪读取 | 60 | 20 |
| 同上，面板布局参数读取 | 40 | 20 |
| 同上，尺寸稳定时面板布局参数写入 | 0 | 0 |
| 20 轮只有绘制前回调，输入卡片背景读取 | 40 | 20 |
| 同上，可见面板背景读取 | 40 | 20 |

换行与输入法高度同步变化时，面板限高在外层布局结束即更新，实际写入一次，随后绘制前不重复取尺寸。覆盖仅内部布局、仅输入法变化、导航栏变化和关闭后恢复。稳定尺寸下旧版也没有重复写入，现有证据不支持将本次卡顿归因于持续 `requestLayout` 或上轮已修的列表留白反馈。

## 验证与资源

使用 JDK 17。本地验证从仓库根目录运行。除单列的临时脚本，其余 Python 入口位于 `scripts/`。`W` 为独立工作目录，`BASE` 是已核对的基准 SDK 运行时目录。

| 入口 | 退出码及结果 |
| --- | --- |
| `check_floating_install.py --sdk $BASE --work $W/baseline-rendering --suite rendering --footer-source $W/FloatingChatFooter.kt` | 1，预期负例。使用基准文件和新增回归，两个面板均输出上表旧值并命中重复工作断言 |
| `NICE_SDK_OUTPUT=$W/final-sdk python3 -B scripts/check_payment_page_sdk.py` | 0，SDK、API102 和 Compose 全量源码编译，1120 个输入稳定 |
| `check_floating_install.py --sdk $W/final-sdk/runtime --work $W/final-install --suite all` | 0，80 轮启停、68 处安装失败、207 项恢复，覆盖阴影、原生改色、透明度变化、面板替换、共享列表留白和清理重试 |
| `check_floating_8080.py --sdk $W/final-sdk --work $W/final-dual --manifest` | 0，3180 和 3220 两档均得到上表修改后结果，缺少能力和未知宿主拒绝测试通过 |
| `check_floating_runtime.py --sdk $W/final-sdk/runtime` | 0，共享 Hook、莫奈和沉浸背景交接、留白协作及关闭重试 |
| `check_floating_native_contracts.py` 与工作目录中的 `check_3220.py` | 各 0。读取两版完整 APK，各核实 29 个方法和 5 个字段。3220 的本地副本按实际声明调整切换、键盘、刷新、滚动、动画、全屏、拖动和提示栏目标，保留原访问器与字段写入断言 |
| `feature_guardrails.py`、`check_project.py`、`git diff --check` | 均为 0 |

仍用原 `FloatingFooterInstaller` 和 `FeatureContext`。每份存活输入框状态增加一个布尔值，沿用 32 份上限，注销监听时清除。没有新增 Hook、监听、任务、线程、图片、缓存或诊断日志。`FeatureBudget(9, 16, 3, 0, 0, 0, 0, 1, 0, 0)`、全局额度、设置和备份格式均未改动。

完整本地记录保存在 `/storage/emulated/0/1-Nice备份/footer-input.Q0fcgl/`。未运行 Gradle、构建 APK、操作微信或跟踪 CI。微信累计图形统计缺少对应场景和对照，不作归因。Android/R8、ART 和实机帧时间待验收。

## 实机复验

由用户在同设备、同刷新率、同输入法和相同会话下对照。先直接输入，再分别打开上置表情与加号面板连续输入、换行和删除至单行，检查面板仍在时及收起后是否掉帧。切换两种面板并收放键盘，核对末条消息、原生工具、阴影、关闭上置和关闭功能后布局。量化收益需同场景帧轨迹，长期内存需同条件持续观察。
