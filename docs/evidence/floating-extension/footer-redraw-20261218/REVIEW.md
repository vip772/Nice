# 上置表情和工具面板展开后的输入重绘

Nice `main`，基准 `5f6cead58f5ebb8c96a2f57d3805cf93079de06e`，版本保持 1.0.139（148）。用户反馈[前次修复](../footer-panel-20261218/REVIEW.md)后，展开面板打字仍有卡顿。此次验证覆盖主线程上的重复检查和特定画布裁剪下的绘制指令。设备上各项耗时占比和输入流畅度仍待验收。

## 布局与绘制依据

对照 [WeKit 的 FloatingChatFooter](https://github.com/Ujhhgtg/WeKit/blob/b51532bf3427348af824d7d704e55081fac9ca55/app/src/main/java/dev/ujhhgtg/wekit/features/items/chat/FloatingChatFooter.kt#L577-L648)，其原生阴影用在整个输入区，[列表避让](https://github.com/Ujhhgtg/WeKit/blob/b51532bf3427348af824d7d704e55081fac9ca55/app/src/main/java/dev/ujhhgtg/wekit/features/items/chat/FloatingChatFooter.kt#L924-L937)按输入行和间距计算。Nice 保留输入行与面板的独立圆角、原生透明度动画及上次修复的列表高度约束。直接合并外框会让透明占位容器也投影，恢复面板占位会改变换行时列表可用高度。

- 两版微信的聊天布局中，`ChattingContent` 和 `ChatFooter` 共用 `ChattingScrollLayout`，`MMChattingListView` 在内容区内。经 DexSQL、JADX、Smali 核对，两版 `MMChattingListView.m(Context)` 都创建 `ScrollControlRecyclerView` 并将列表接口返回的视图直接加入容器。3180 的 `ChattingRecyclerView.c()` 与 3220 的 `d()` 都返回自身。
- `FloatingChatFooter` 在上述层级只有平移时直接按同一容器坐标计算列表底边和输入框顶边。保留分支自身偏移、滚动及微信插值，排除受列表留白反向影响的包装层位移。层级不匹配、旋转、缩放、传统动画和下置模式沿用窗口坐标。列表留白继续取多个所有者的最大请求。
- 输入行和活动面板只在同一次刷新中共用父布局的位置与透明度。各自的裁剪、滚动和淡入淡出分别处理。显式父裁剪等情况仍逐级核对。阴影为 0 时跳过阴影对象创建与更新。未启用莫奈且面板已恢复原生背景时跳过重复取色，启用配色、替换和关闭时核对当前背景。
- `FloatingFooterShadow` 用现有矩形读取画布裁剪范围。若范围落在圆角卡片内部的实心区域或完全位于阴影外，直接结束绘制。覆盖圆角、阴影边缘及整张卡片的绘制保留原来的八层渐变。透明的一体式悬浮标题栏也使用这个绘制类。硬件加速下若录制整张画布，局部裁剪优化可能不命中。

## 对照结果

使用实际生产类，Android、微信和 API102 回调由 JVM 替身提供。表情和加号分别运行，数据按单个面板统计。

| 检查 | 基准 | 本次 |
| --- | ---: | ---: |
| 稳定重绘 40 轮，默认 4 dp 阴影，公共根布局裁剪读取 | 80 | 40 |
| 同场景，阴影设为 0，公共根布局裁剪读取 | 80 | 0 |
| 标准聊天层级，40 轮列表与输入框窗口坐标查询合计 | 80 | 0 |
| 未启用莫奈，40 轮活动面板背景读取 | 40 | 0 |
| 单次画布裁剪在文字内部、范围外、圆角边缘的阴影指令 | 8 / 8 / 8 | 0 / 0 / 8 |

开启莫奈后，20 轮纯绘制前回调仍逐轮核对输入行和可见面板颜色。另验证父级滚动、小数平移、多层透明度与完整逐级计算一致，显式裁剪当帧隐藏及恢复，列表位置变化、切换配色后的原生背景恢复。以上计数不代表帧耗时或 GPU 实测。

## 资源与兼容

悬浮输入框预算前后均为 9 个修改目标、16 个句柄、3 个所有权句柄及 1 份能力租约。最多 32 个输入框，每个上置且开启阴影的输入框增加一份只含 3 个浮点数和一个 `Rect` 的父布局数据，不持有视图。每个输入框最多 3 个阴影，祖先深度上限 48。沿用原有监听、共享 Hook、释放及失败重试。未新增线程、任务、轮询、图像缓存、日志和配置项。

## 验证记录

以下命令在仓库根目录以 Java 17、`python3 -B` 执行。`$OUT` 指新的输出目录，`$SDK` 为其下的 `sdk` 目录，`$INVENTORY` 为同一份 3220 DEX 对应的宿主声明。`$PROFILE` 分别取 `3180`、`3220`，`$APK` 指对应微信安装包。两版 APK 均与[前轮原生输入指纹](../footer-panel-20261218/REVIEW.md)相符。

| 脚本及关键参数 | 返回码 | 核对结果 |
| --- | ---: | --- |
| `NICE_SDK_OUTPUT=$SDK python3 -B scripts/check_payment_page_sdk.py` | 0 | SDK、API102、Compose，1120 个输入，重复类 0 |
| `scripts/check_floating_native_contracts.py --profile $PROFILE --apk $APK --parser-jar /opt/jadx/lib/jadx-1.5.1-all.jar --output $OUT/host-$PROFILE.json` | 各 0 | 每版 30 个方法、5 个字段及面板类型、颜色、工具面板写入 |
| `scripts/check_floating_install.py --sdk $SDK/runtime --work $OUT/install --suite all` | 0 | 80 轮启停、68 个失败位置、207 项恢复，195 个输入 |
| `scripts/check_floating_8080.py --sdk $SDK --work $OUT/dual-final --manifest` | 0 | 两版表情和工具面板、标题栏、群统计、缺少能力及未知宿主拒绝 |
| `scripts/check_floating_header.py --sdk $SDK/runtime --work $OUT/header --case all` | 0 | 标题栏共享阴影、透明度、结构与关闭恢复，193 个输入 |
| `scripts/check_floating_runtime.py --sdk $SDK/runtime` | 0 | 共享回调、列表留白写入和失败重试 |
| `scripts/check_chat_toolbar_runtime.py --sdk $SDK/runtime --work $OUT/toolbar --report-dir $OUT/toolbar-report` | 0 | 两版工具栏联动 |
| `scripts/check_immersive_profiles.py --sdk $SDK --work $OUT/immersive --inventory-8080 $INVENTORY` | 0 | 两版聊天背景、悬浮输入框观察点共存，沉浸、详情、侧栏、滑动引用、艾特和防撤回各版共同启停 80 轮，受管残留 0 |
| `scripts/feature_guardrails.py` 和 `scripts/check_project.py` | 各 0 | 资源、配置及项目回归 |

基准对照使用 `check_floating_install.py --floating-ref 5f6cead58f5ebb8c96a2f57d3805cf93079de06e`，分别运行 `--suite rendering` 和 `--suite shadow`，在两个独立工作目录均按预期以 1 退出，命中公共父布局重复读取和无效阴影指令断言。首次双版本联动检查在透明标题栏调用共享阴影时以 1 退出，其单独定义的 JVM `Canvas` 缺少 `getClipBounds(Rect)`。补齐这份平台声明后从新目录完整重跑，保留八层外缘、裁剪恢复及失败清理断言。

## 实机验收

本地未运行 Gradle 或构建 APK。Android/R8、真实微信进程、触摸和帧耗时均待验收。

1. 在同一会话和相同键盘高度，分别收起、展开表情、展开加号菜单，连续输入、删字和换行。留意输入停顿、键盘跳位及末条消息遮挡。
2. 快速切换面板，逐个点击可以插入草稿的微信表情，核对每次插入。无需发送消息。比较默认阴影与阴影设为 0 时的表现。
3. 检查莫奈配色、聊天背景和透明标题栏同开时的圆角边缘、淡入淡出、返回会话及分别关闭后的恢复，确认阅读历史消息不会被拉回底部。
4. 量化结论需同设备、微信版本、刷新率、温度和输入方式下的主线程、渲染线程、长帧、CPU、GC 及至少 60 分钟内存对照。
