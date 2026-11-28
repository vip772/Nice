# 首页悬浮底栏显隐修复

基准：`dev@b202d91`，Nice 1.0.134（143）。只改首页悬浮底栏显隐，不改版本号、配置、冷启动挂载、四页导航、玻璃拖动或滚动方向规则。

## 证据与改动

- 补充 APK 与设备当时安装的 1.0.134 完全一致，提供的 mapping 与其 DEX 内 R8 map ID 一致。诊断记录 `ComposeHomeBar.update` 收到 `scrollHidden=true` 5 次、`recentHidden=true` 3 次；这些是传入状态，不等于有对应绘制帧。不能据旧日志断言是某一版冷启动提交、状态复位或帧驱动单独导致滚动故障。
- 微信 8.0.78（3180）的 `b0.m(ZZII)V` 打开分支在可选的 `l0` 头部动画之前写入面板标志 `P=true`。`b0.n(Z)V` 写入 `P=false`，且有不经 `m` 的直接调用。Nice 将 `l0.onAnimationStart` 的成功回调替换为 `b0.m`，仍保留 `b0.n`，两条成功回调读取同一真实状态并按归属窗口去重发布。旧代码漏掉没有动画的打开分支。
- `ComposeHomeBar` 将两种显隐原因交给新建的 `HomeBarVisibility`，直接控制本窗口现有 `HomeBarHostView`。下拉面板打开时立即隐藏；滚动仍有 300 ms 动画，反向从当前进度继续。完全隐藏用 `INVISIBLE` 保持布局且不留可命中的透明栏；退出面板时继续尊重滚动隐藏状态。普通底栏不受影响。前后台切换会结束未完成动画；关闭渲染器取消动画并解绑回调。
- 一条 Hook 等量替换，不新增 Hook、后台任务、轮询或排队；每窗复用至多一个 Android `ValueAnimator`，沿用最多两个会话及现有资源申报。136 MiB 图形权重是准入上限，不是内存实测。

## 本地验证

| 检查 | 结果 |
| --- | --- |
| `scripts/check_home_bar_native.py` | 退出 0；56 项原生成员合同、6 个保留 DEX 与 3180 APK 一致 |
| `scripts/check_home_bar_ui.py` | 退出 0；825 项当前生产输入的 Android 37/API102/Compose 定向编译和入口检查通过，无输入漂移 |
| `scripts/check_home_bar_runtime.py --suite all` | 退出 0；生产 owner/预算/共享目标/双窗和面板开关回归；127 个输入一致 |
| `scripts/check_home_bar_compose_mount.py` | 退出 0；实际视图控制器的透明度、位移、隐藏端点、反向、抢占、停止和释放，以及既有挂载、Recomposer、玻璃动画和绘制隔离回归；Android 平台用显式替身 |
| `scripts/check_project.py` 与 `git diff --check` | 退出 0 |

基于 `b202d91` 的旧生产代码，用同一新面板用例运行得到 `AssertionError: Opening recent apps without any header animation hides the owning bar`，退出 1；当前通过。旧滚动画面问题没有可用的实机帧级前后对照，不用替身作为旧故障根因证据。

## 实机验收

同一新提交的包需整组确认：冷启动首显与四页点击；会话列表正向滚动隐藏、反向恢复；不滚动直接下拉小程序时底栏立即消失、收起后恢复；关闭自动隐藏选项后小程序仍能隐藏底栏。实际像素、手势、ART/R8 与长期性能未验收。本轮未运行 Gradle、未构建 APK、未操作微信界面。