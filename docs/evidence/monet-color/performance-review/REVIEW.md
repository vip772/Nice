# 莫奈取色卡顿与漏染排查（2026-11-20）

## 范围与结论

- 仓库：`vip772/Nice` 本地 `dev` 分支，审查基准 `a7c90511b6d2272ebef556edfe33e29d602c1ba9`；检查时与 `origin/dev` 一致，工作区最初干净。GitHub 页面抓取返回 404，但本机仓库及远端均可读取。
- 用户问题：微信首页/通讯录列表滚动掉帧，聊天气泡和部分界面未着色。
- 本轮做了两项小改动：复用常见颜色对比度计算的 256 项 sRGB 解码表；对同一视图在配色、文本角色、有效背景均未变化的重复绘制跳过整组 ColorStateList 映射/对比计算，并在宿主背景或文本角色变化时重新计算。
- 同时给 `StateListDrawable.getCurrent()` 增加空值保护。空叶子无法提供可信对比底色时保留原文字色，不再解引用空对象。
- 这些改动能减少部分重复 CPU 运算并规避一个可复现的空对象路径；尚无设备帧时、CPU、GC 或 ART 测量，不能声称已消除实机掉帧。

## 日志可确认的事实

收到的短日志报告两次启动：启动/配置/功能阶段分别为 25930/53/25436ms 和 3118/20/2742ms；另报一条 `config.connect` 的 `SecurityException <- RemoteException`，以及一条 `feature.lifecycle.monet_color` 的 `NullPointerException`，位置标为 `MonetServices.effectiveBackground:69`。

`HostRuntime.refresh()` 将配置解析、`features.apply()` 以及群聊分析、分组、首页、沉浸、侧屏和插件等配置应用都计入 `featureMillis`，所以 25436ms/2742ms 不是莫奈独立耗时，也不能单凭该日志把启动耗时归因于莫奈。日志没有安装版本、完整堆栈、异常消息或视图身份，不能据方法名和行号确认 NPE 的唯一触发对象。

当前实现的 `effectiveBackground()` 读取选择器当前叶后直接检查其类型；如果宿主选择器没有当前叶，旧路径可因空值解引用而报错。本轮加入空值保护并用空当前叶的选择器回归验证。它与日志位置相符，是已修复的高可信候选，但因原日志缺少堆栈，仍不把它登记为已证实的历史根因。

## 卡顿开销审查

当前渲染工作主要在主线程 `OnPreDraw` 批次中完成：先遍历当前可见窗口、筛掉保护区域、收集候选，再做整批预算预检及属性着色。代码有每批 4096 节点检查、384 可见候选、32 个待处理根等硬界限；滚动可通过 `ViewTreeObserver` 的滚动/布局监听重新发现进入可视区的裁剪子树。

这避免无界扫描和逐行延后着色，但“有限”不等于“一个显示帧内必然足够快”：大层级、快速列表复用、较多 `TextView`/状态色与反射工作仍可能让单次预绘制超过设备帧预算。sRGB 解码查表消除了反复对 8 位颜色通道执行 `Math.pow`；最近映射上下文缓存避免稳定视图重复遍历颜色状态、创建新 `ColorStateList` 并重算对比度。按完整配色背景上下文失效，因此宿主改背景或由普通文字切换为主色前景时仍重算。

日志里的 `SecurityException <- RemoteException` 是配置连接/快照问题，不是莫奈滚动耗时的证据；需独立排查权限和配置提供端。`featureMillis` 是多个功能的总耗时，也不适合作为滚动性能测量。

## 漏染与范围边界

- 当前莫奈主题修改针对已登记的 WeChat Activity 窗口及其可见子树；网页/小程序/Compose、图片视频、支付、通话、Surface/Texture、自定义内容等区域由策略跳过。独立弹窗/其他 Window、未知自绘控件和超出扫描/批次/恢复账本上限的页面，可能保持原色。
- 聊天气泡不是任意绿色/灰色匹配，而是按微信 **8.0.78 / versionCode 3180** 的资源与聊天祖先身份，识别对应 selector/NinePatch。已对本机解码树只读校验 6 份原生类合同、13 个资源 ID、selector 与 23 个文件指纹，全部通过。其他微信版本/重打包资源/不同 ClassLoader 或不同气泡绘制路径不保证命中；业务自定义颜色、位图及非聊天背景也不会被强制改色。
- 聊天气泡未着色可先核对 Nice 版本、微信确为 8.0.78、莫奈及独立气泡开关开启、该气泡是否来自消息图片/特殊消息/媒体页面。仅凭附件截图不能确定具体是资源身份未匹配、视图不在已管理窗口，还是预算/遍历边界拒绝。

## 验证

- `python3 scripts/check_monet.py`：通过，包含完整莫奈 JVM 生命周期/覆盖回归、120/120 首帧行一致、缓存强持有回收、原生背景更新、空当前叶选择器和缓存随背景/文字角色变化而失效。
- 修改后 Android 36 + 项目 sealed libxposed API 102 输入的 Java 17 定向编译：退出 0。
- `python3 scripts/check_project.py`：退出 0。
- `python3 scripts/check_monet_host_contracts.py --host-root /storage/emulated/0/Download/wechat8078_decoded`：退出 0；只读核对。
- `git diff --check`：通过。
- 上述 JVM 和源码检查不等于 ART 像素、Android/R8、实机帧耗时或至少 60 分钟性能验收。未运行 Gradle、未构建 APK、未操作手机、未修改解码 APK。

## 修改文件

- `core/src/main/java/com/nice/mm/core/feature/MonetPalette.java`：缓存所有 8 位 sRGB 线性化值。
- `core/src/test/java/com/nice/mm/core/MonetSettingChecks.java`：对 0–255 各通道与参考公式比对，误差上限 `1e-12`。
- `runtime/src/main/java/com/nice/mm/runtime/host/monet/MonetServices.java`：按映射上下文短路重复颜色转换；在 StateListDrawable 当前叶为 null 时安全退出。
- `scripts/fixtures/monet/MonetStabilityChecks.java`：新增 null-current 选择器及背景/角色变化缓存失效回归。
