# 悬浮输入框：键盘和面板交互中的列表布局反馈

- 基准：`dev@ffbf87b7d0b16542e0bbed223cf96ef59aa6d60e`，开始时工作区干净。Nice 保持 1.0.139（148），仅修改悬浮输入框的运行时避让，已获用户实机验收的语音功能未改。
- 宿主：微信 8.0.78（3180）主进程；源码、完整原生 APK 静态核对和 JVM 负例确认了下述可重复触发的性能缺陷。用户设备的偶发长帧尚未得到同条件轨迹，不能把此缺陷认定为每次卡顿或表情延迟的唯一原因。

## 源码证据与修复

1. 旧 `FloatingChatFooter.reserveListSpace()` 按 RecyclerView 的实际窗口 Y 算避让，在子布局、inset 更新和 pre-draw 中都可能写入底部 padding，并在列表原已停靠末尾时同步 `scrollBy`。
2. 微信 `ChattingScrollLayout`（`classes14.dex`）布局及滚动会调用 `c(ZZ)V`。其中 `p` 是 ID `bm6` 对应的 `MMChattingListView`。后者 `getBottomSpace()I`（`classes11.dex`）以 `列表高度 − 当时的底部 padding` 为基值，无行直接返回，最后一项已可见时再扣除末行底边，其余返回 0。原生将正余量计入列表包装层的 Y 位移，位移同时包含输入框 `k52` 的滚动位置和 `getInterTranslationY()`，并限制为非正值。
3. 因此，即使输入框、键盘和行布局已经稳定，旧 Nice 写入的 padding 仍可能改变下一轮原生位移，再被 Nice 当成新的避让输入，导致反复 padding、布局和底部滚动。对照使用生产 Footer 和基于上述原生逻辑的明确平台替身：旧代码连续八次为 `247,107,247,107,247,107,247,107`，不是设备帧时间实测。
4. 改为在既有 pre-draw 取一次同轮布局几何，以没有尾部空白的完整列表视口为基准。移除原生列表包装层的实际位移，再使用独立的输入框位移和原生额外滚动偏移。短列表由原生保留的尾部空白不再反向驱动 padding；原生额外偏移保留。子布局和 inset 更新不再提前测量列表。共享 padding 取大值而非叠加、原已在底部时的增长补偿、阅读历史不跳动以及关闭比较恢复均保留。

## 兼容与资源

- 生效链仍为设置／统一配置 → `HostRuntime`、`FeatureRegistry` → 原 `FloatingFooterInstaller`／所有者 → 既有附着与 pre-draw。原生载入及业务 Hook、启停顺序、宿主调用次数、异常传播、表情选择与面板动画逻辑不改。设置、模式、版本号、备份及持久格式均不变。
- `ChattingScrollLayout.getInterTranslationY()I` 和 `m:I` 是经 3180 DEX/JADX/Smali 核对的只读成员。它们在原安装 worker 解析，不是新增 Hook。`m` 为零时不调用 getter；非零时取真实原生插值，不假设它等于最终目标。每个已发现 viewport 复用原有两个窗口坐标数组及一份新增弱包装层引用（至多 32 个，脱离时清空）；布局阶段不再采样列表位置。没有新增线程、任务、监听、主线程扫描、帧延时、采证 Hook 或轮询。
- Footer 的声明 `FeatureBudget(9, 16, 3, 0, 0, 0, 0, 1, 0, 0)`、安装和共享分区及所有全局上限均不变。相关功能继续按既有协议运行：标题栏和群聊统计的布局及注册路径不变，标题栏／莫奈的背景交接不变，四页沉浸下的聊天 underlay 与输入框仍共享最大 padding；未改共享实现。未改被聊天工具栏、左划引用消费的 Hook 和布局入口。源码容量不是 RAM 测量。

## 验证范围与设备边界

| 检查 | 退出码与范围 |
| --- | --- |
| `check_floating_install.py --suite rendering --footer-source <ffbf87b 原版>` | 1，预期负例；八次在 247／107 px 间切换，精确命中新增断言。 |
| `check_floating_install.py --suite all` | 0；当前源码定向 SDK 编译、实际 Footer/标题栏安装器、80 轮启停、68 个注入失败点和 207 项恢复场景。两种面板模式固定场景稳定在 107 px，无额外 padding 写入和滚动；两模式各 20 轮覆盖布局阶段不提前加留白、末条避让、阅读历史和关闭恢复。 |
| `check_floating_native_contracts.py --parser-jar /opt/jadx/lib/jadx-1.5.1-all.jar` | 0；完整 3180 APK 的 29 个方法、5 个字段及原有访问器；另用 DexSQL → JADX → Smali 核对位移公式和原生调用，再用 AAPT 核对 `k52`、`bm6`、`bki` 身份。 |
| 当前 `check_immersive_first_chat.py` 的生产 SDK 阶段；`FloatingUnderlayPaddingChecks` 精确入口 | SDK/API102 阶段成功，整套首聊脚本退出 1：无关的 `PlPlusMenuChecks` 被夹具入口纳入编译，但该组合的 `BitmapFactory` 替身没有其计数字段。保留日志，未修改项目入口或放宽断言。用这批当前 SDK 编译结果和既有相关夹具单独运行实际 underlay 回归，退出 0，覆盖 16 项共享 owner、原生后写及清理失败恢复。 |
| JDK 17 `check_project.py`；当前 `feature_guardrails`；`git diff --check` | 全部 0。默认 JDK 21 首轮在无关的隐藏入口 `Handler` 夹具中因 `this-escape` 警告和 `-Werror` 退出 1；按项目约定切换 JDK 17 后全量通过。 |

现行项目检查：66 项功能；独占修改声明 532、通用句柄 1357、转交 510、能力租约 69、任务槽 147、缓存条数 22982；缓存准入权重 931,538,056 B／上限 931,570,824 B。前后预算定义未变。修改的生产文件与当前两组编译输入一致，最终专项复用的旧 SDK 只提供未变依赖。

完整日志、退出码、本轮差异和 Git 回执归档在 `/storage/emulated/0/1-Nice备份/footer-performance-20261211/`。未运行 Gradle、未构建 APK、未操作微信界面或跟踪 CI。本地回归是明确的 Android／微信／API102 替身，不证明 ART、实际渲染或设备帧耗时。

微信实机待验收：同设备、键盘、刷新率和操作条件，分别在功能关／开时对照短会话与长会话，覆盖连续打字、表情面板首次打开及连续选表情，并检查面板上下置、最后一条可见、阅读历史不跳动和关闭恢复。未得到同条件帧耗时或长期内存数据；此前累计 `gfxinfo` 仅说明采样窗口存在卡顿，不用于归因或估算收益。
