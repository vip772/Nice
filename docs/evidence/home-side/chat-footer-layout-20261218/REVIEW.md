# 四页沉浸自定义聊天背景与输入区布局

Nice `main`，基准 `a38655710ae1ac722dc6094b2c29c69e9c40f594`，版本保持 1.0.139（148）。用户保持上置表情和工具菜单开启，设置聊天图片后卡顿，清除图片后恢复流畅。本轮定位到四页沉浸重复访问输入区控件。未发现两个功能在稳定回调中持续互相重写背景或留白的证据。上置模式的实机回调频率、合成成本及剩余卡顿仍待测量。

## 回调与所有权

- 按[兼容矩阵](../../../HOST_COMPATIBILITY_MATRIX.md)，微信主进程 8.0.78（3180）和 8.0.80（3220）均要求 `DEX` 与 `FOUR_PAGE_IMMERSIVE`。沿用宿主加载器与既有成功后置观察，未更改能力准入、物理 Hook、共享分区或原生调用次数。
- 两版 `ChatFooter` 继承 `FrameLayout.onLayout(boolean,int,int,int,int)`，`ChattingUILayout` 经 `BasePanelKeybordLayout` 继承 `KeyboardLinearLayout.onLayout`。旧版两处都处理同一输入区，外层还查找可见输入框。`BackgroundBeautyRuntime` 保留两处 `onAttachedToWindow()` 和 `onLayout` 的图片就绪检查。挂载后，只有输入框负责稳定布局中的透明化。未配置聊天图片时立即返回。
- `ImmersiveServices` 将群工具栏、首页扩展和侧栏的根标记合并到一次父链检查。遍历遇到受保护根就停止展开。只有背景、所需前景、反馈类型及莫奈归属标记仍然匹配才复用透明表面。微信后写仍由原快照路径接管，关闭时尊重最后的原生值。
- `c.getView(int,View,ViewGroup)` 绑定的工具项目根保留按压反馈。`SmileyPanelImpl` 回调复用字段元数据，每次重新读取管理器及视图。输入区一次有界遍历识别语音、按钮和遮罩，先完成输入分支，再展开 `ChatFooterBottom`。跳过 `GONE` 子树，仍准备可直接淡入的 `INVISIBLE` 子树。初次整页挂载保留输入框外语音控件的处理。
- 保留图片质量和透明度、悬浮卡片、阴影、消息列表共享最大留白算法及配置。可见输入区仍需检查实时视图变化。前一次[悬浮输入框重绘优化](../../floating-extension/footer-redraw-20261218/REVIEW.md)属于基准版本。

## 同结构调用计数

仓库外 JVM 对照使用生产沉浸安装器、独立 `ChattingUI` 替身及相同布局树。按 3180 的 `t8`、`ew_`、`a77` 提取结构，部分类型简化为基础布局，两版复用同一结构。工具网格增加 8 组行与图标，扩展面板再加入 32 组并隐藏工具页。通过改变父子关系模拟位置，未运行真实微信。每组预热 3 轮，再执行 20 轮。表中为每轮输入框与外层回调合计的平均调用次数，依次为 `getChildAt / getParent / getBackground`。两版档案结果一致。

| 场景 | 基准 | 本轮 SDK |
| --- | ---: | ---: |
| 仅首页图片，原生聊天背景 | 0 / 0 / 0 | 0 / 0 / 0 |
| 聊天图片，上置基础输入区 | 606 / 19,139 / 338 | 86 / 13 / 77 |
| 上置工具网格 | 718 / 22,051 / 402 | 102 / 13 / 93 |
| 上置扩展面板 | 1,215 / 37,485 / 682 | 157 / 13 / 147 |
| 上置扩展面板设为 `GONE` | 1,215 / 37,485 / 682 | 84 / 13 / 76 |
| 同数量控件移回下置 | 1,215 / 38,867 / 682 | 157 / 13 / 147 |

上置扩展面板旧版三类保护判断各访问父级 10,188 次。本轮同一场景中，挂载判断占 5 次，归属检查占 8 次。外层单独回调为 `0 / 1 / 1`。上述各组稳定期的背景、前景、留白写入和图片文件读取均为 0。这些计数只描述固定回调中的源码工作量，无法换算为每次打字耗时、帧率或 GPU 开销。

## 双版本回归与负对照

[专项用例](../../../../scripts/fixtures/immersive/ImmersiveFooterLayoutChecks.java)使用 `LauncherUI` 内嵌聊天和独立布局替身，覆盖真实类名的 `ChatFooterBottom`。它与上表的独立聊天页计数实验使用不同的视图树。

- 将相同专项用例切换到基准生产 SDK，两版均以退出码 1 命中 `native chat skips traversal`。单独执行自定义图片场景，两版均以 1 命中 `one footer walk per layout pair in either panel position`。两份 SDK 的 1,120 项源码输入只有本轮两份 Kotlin 文件不同。
- 当前两版每版上置、下置各 20 对布局，输入区每对只遍历一次，消息分支无扫描。覆盖三类保护根、工具反馈、延迟创建和等数量替换、编辑器背景及前景后写、260 个附加网格节点、语音优先、关闭恢复。直接向遍历中的前景写入注入异常，核对队列引用清空，再通过下一次布局回调验证恢复。
- 每版覆盖 20 轮冷启动预热、首聊原生回退、换图及关闭后迟到结果隔离、40 轮后台返回。四页沉浸、消息详情、侧栏、滑动引用、艾特扩展、无视撤回的双向启停各 80 轮，受管资源无残留。共享聊天和输入框观察点另测 80 轮。
- 悬浮安装器通过 80 轮启停、68 个安装失败位置和 207 项恢复检查。40 轮已覆盖的输入区高度变化对 `ChattingContent` 的额外测量和布局均为 0。验证历史消息阅读位置、原生重测、两种关闭顺序。另用当前 SDK 和 3180 平台替身执行 `FloatingUnderlayPaddingChecks` 与 `FloatingImmersiveBackgroundHandoffChecks`，退出码 0，覆盖 16 组留白故障、背景交接、系统栏归属及清理失败重试。

## 资源与本地检查

四页沉浸 `FeatureBudget` 前后均为 `(64, 160, 8, 0, 0, 8, 40 MiB, 1, 96, 0)`。完整声明安装场景每版使用 69/96 个成功观察目标，旧 64 额度拒绝、回滚和重试通过。全局缓存声明保持 937,567,368 / 937,600,136 字节。没有新增线程、任务、图片缓存或能力租约。

每个渲染器最多留一份空闲 `FooterWalk`，包含 240 个视图引用槽与 240 个整数角色槽。同步调用期间独占队列，嵌套时可临时另取一份。`finally` 清空已用引用并重置长度。声明额度与数组容量均不能代表设备 RAM。

本地命令使用 Java 17。`W` 为独立输出目录，`SDK=$W/sdk`，`INVENTORY` 指向已核实的 3220 声明文件。下列命令退出码均为 0。

```sh
NICE_SDK_OUTPUT="$SDK" python3 -B scripts/check_payment_page_sdk.py
python3 -B scripts/check_immersive_profiles.py --sdk "$SDK" --work "$W/immersive-final" --inventory-8080 "$INVENTORY"
python3 -B scripts/check_floating_install.py --sdk "$SDK/runtime" --work "$W/install" --suite all
python3 -B scripts/check_floating_8080.py --sdk "$SDK" --work "$W/dual" --manifest
python3 -B scripts/check_floating_runtime.py --sdk "$SDK/runtime"
python3 -B scripts/check_chat_toolbar_runtime.py --sdk "$SDK/runtime" --work "$W/toolbar" --report-dir "$W/toolbar-report"
python3 -B scripts/feature_guardrails.py
python3 -B scripts/check_project.py
```

Android SDK、API 102、Compose 定向编译及 55 份 AAR 要求检查通过，重复类为 0。核对 SDK 1,120 项、悬浮安装器 195 项、聊天工具栏 194 项输入，均与工作树一致。未运行 Gradle、构建 APK、操作微信或跟踪 CI。

## 待实机验收

在同一设备、微信版本、会话、键盘高度、刷新率和相近温度下，对照原生聊天背景与自定义图片。保持上置开关一致，比较面板收起、表情和加号菜单首次及再次展开、连续输入、删除、换行、逐个点表情和快速切换。另核对下置、语音、图片清晰度与透明度、局部按压反馈、莫奈和悬浮标题栏同开、返回会话、分别关闭、历史消息位置和末条遮挡。

Android/R8、ART、真实像素和流畅度尚未验收。量化结论需比较关闭、单开、同开和反复启停的主线程与渲染线程帧耗时、长帧、CPU、分配、GC 及至少 60 分钟内存趋势。
