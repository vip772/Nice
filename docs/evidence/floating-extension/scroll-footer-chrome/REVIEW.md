# 首页悬浮底栏、悬浮输入框和标题栏配色修复

基准：Nice `dev@782cb1579b1c2e5aba8244d8870bc53ffc60d010`，微信 `8.0.78 (3180)`。Nice `1.0.131 (140)` 保持不变。

## 源码依据与范围

- 首页滚动：同一 `po5.y.onScrolled(RecyclerView,int,int)` 回调已经提供实际消费的 `dy`，旧代码却反射查询首项和首子项坐标，且依赖前一次布局样本。改用 `dy`，ListView 保留首项位置方案并在开始触摸时取得基线。窗口状态仅接受该次拖动弱引用指向的列表；横向、惯性和程序位移不切换显隐。切出会话页或切换对应设置清除手势状态。冷启动注册顺序、四页导航、玻璃高亮及渲染失败恢复未改。
- 输入框：3180 `t8.xml` 的 `bl8`（`0x7f0a0f94`）是输入区填充，`ssr` 不提供底色。上置模式沿用原生面板重挂和动画，在已有帧回调补齐原生替换边距后的对比恢复；外阴影允许穿过同一 Footer 内的布局包装，同时尊重显隐、alpha、显式裁剪及外层聊天区域边界。下置模式的裁剪与阴影共用有效高度，不再减去 GONE 面板遗留的旧布局高度。这个几何错误在生产代码及回归中可证，用户截图白边完全消失仍需确认。
- 配色：原一体标题栏暗色固定 `#242424`，输入区原生默认 `#1e1e1e`；默认浅／深灰也可能被通用莫奈策略分到不同角色。已识别的默认标题卡和输入卡共用 `SURFACE`，关掉表面取色时以 `#f7f7f7`／`#1e1e1e` 为默认。分体标题仍先还原原生底色再采样；一体浅色只处理已识别的默认纯色，不强制替换其他标题背景。输入区两模式都对真实 `bl8` 填充应用规则，保留九宫格、图片、透明度和原生后写；上方表情／工具菜单保留自己的配色。

## 独立性和预算

没有新增 Hook、共享白名单、配置项、任务、监听或轮询。底栏、标题栏、输入框分别保持 18／8／11 个修改目标和 23／13／16 个通用句柄（不含共享适配器分区额外句柄）。Footer 每代仍最多 32 个状态、每状态最多 3 个卡片记录；下置的填充记录不分配阴影，上置最多 96 个阴影 Drawable，没有提高原包络或全局容量。描边、系统栏、列表 padding 和沉浸交接继续由原有账本按身份比较恢复。

## 实际验证

以下命令退出码均为 0。专项编译使用 `/tmp/nice-round-avatar-integration/sdk` 的未改依赖，重编当前受影响源码，使用 Android SDK／libxposed API102 签名及显式 JVM 替身。

| 命令 | 本地证据 |
| --- | --- |
| `python3 scripts/check_home_bar_runtime.py --sdk <sdk> --suite owner --work /tmp/nice-scroll-footer-home-final` | 首次 ListView／RecyclerView 滚动、反向恢复、横移和惯性隔离；双窗口、资源拒绝、80 次与沉浸共存及关闭释放。日志 `/tmp/nice-scroll-footer-home-final.log`。 |
| `python3 scripts/check_home_bar_native.py --output /tmp/nice-scroll-footer-home-native.json` | 3180 APK 与保留 DEX 的 52 项原生成员合同校验。 |
| `python3 scripts/check_floating_install.py --sdk <sdk> --suite all --work /tmp/nice-scroll-footer-install-final` | 两序 80 轮联动启停、边距晚写和关闭恢复、上／下置浅深色、裁剪、外阴影、原生后写与失败清理重试。日志 `/tmp/nice-scroll-footer-install-final.log`。 |
| `python3 scripts/check_floating_header.py --sdk <sdk> --work /tmp/nice-scroll-footer-header-final` | 对照 3180 布局结构，标题栏模式、分体默认色及莫奈开关、再进聊天和原生回退。日志 `/tmp/nice-scroll-footer-header-final.log`。 |
| `python3 scripts/check_project.py` 与 `git diff --check` | 项目检查及差异格式。项目日志 `/tmp/nice-scroll-footer-project.log`。 |

早期底栏尝试曾因 Kotlin 属性生成 setter 与自定义函数同名而失败，失败日志 `/tmp/nice-scroll-footer-0828-home.log` 保留；最终测试使用当前 `publishScrollVisibility` 代码。

没有运行 Gradle、构建 APK、操作微信或跟踪 CI。实机待验收：冷启动后的第一次上滑与反向显示，上置菜单的圆角／边距／底部间距／阴影，下置白边，以及标题栏和输入框在浅色、深色及莫奈开关组合下的实际像素。Android/R8、ART 和同条件长期流畅度尚未验证。
