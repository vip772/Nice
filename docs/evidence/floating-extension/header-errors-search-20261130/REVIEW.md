# 标题栏首帧、底栏磨砂及日志输入边界：提交前审查

## 1. 本轮范围与交付状态

- 日期：2026-11-30；仓库 `/root/Nice`，分支 `dev`，本轮基准 `0507f1ea6e4b2d3b6d1cb47a5d004434a0ac7eaf`。
- 用户最新授权：“可以提交推送么？我实机验证一下。”本轮按此授权交付现有源码、回归及记录，不将提交推送等同于实机验收。
- 版本保持 **1.0.135（144）**。未改变配置、页面、备份格式、权限、功能注册或资源声明；保留此前已验收的避让、状态栏逻辑，未修改 Footer 生产文件。
- 本地六阶段清单：①现场、规范及原生日志合同；②底栏认领修正与回归；③通知／头像边界及关联回归；④标题栏与首帧合同、旧逻辑负对照；⑤最终静态检查、证据核对与备份；⑥统一中文提交推送并核验远端。本文写入时前五项完成，⑥以仓库外 `git-delivery.json` 实际结果为准。设备验收不计入本地完成数。
- 这是源码修正及本地验证交付。**搜索入聊闪烁的设备唯一根因未确认，具体日志事件也未全部归因**；不宣称所有报错消失或整体故障已修好。

## 2. 已确认的代码缺口及最小修正

| 范围 | 已实施修正 | 证据边界 |
| --- | --- | --- |
| 分体标题栏阴影 | 改为卡片外部八层缓存边缘；三个圆角内部全部排除阴影，移除该装饰的强制软件层，保留填充与暗色描边。稳定 draw 不新建 Path／RectF／Paint。 | 当前 JVM 绘制命令／异常恢复通过；此前 Android 离屏探针仅为局部栅格证据，不能外推硬件合成或实机搜索转场。 |
| 标题栏基色 | 读取 `MonetSurfaceHandoff.logicalBackground` 的可用原生纯色；复杂背景走既有明暗 fallback，不在协调阶段调用活体 `header.draw` 或新建采样 bitmap。 | marker／沉浸真实生产组件联动和不采样合同通过，不证明截图中的全部灰色来源。 |
| 首次绘制 | 原 pre-draw 排队重挂后仍返回 true；现对尚未完成的重挂或新装饰布局不提交中间帧，移除一次性 listener 后交由平台正常后续 traversal。无新增 timer、轮询或延时重刷。 | 相同生产调用路径旧逻辑负例退出 1；当前 20 轮回归通过。Android 布局状态为明确替身，**不是实机闪烁唯一原因的证明**。平台依据为既有官方 OnPreDraw 合同及 AOSP `android-16.0.0_r1` 的 ViewRootImpl。 |
| 底栏磨砂 | 将 decor 任意子孙扫描缩到微信 3180 `LauncherUIBottomTabView.onLayout` 实际配置的 pager 直接 FrostedContentView 子项；新页认领前释放已离开 pager 的旧记录，其他窗口仍持有时保留本功能共享 claim，释放失败保留债务。 | 排除无关 decor／嵌套聊天磨砂，24 次替换、跨窗口迁移、沉浸共存及关闭失败重试通过；不扩 owner／view 上限。不能从脱敏行号反推每个历史 claimFrost 异常的精确输入。 |
| 通知超限 | 完整原始正文／source 元数据超限时拒绝模块快照；选中的超长原生 CharSequence 在复制前拒绝模块接管、保留宿主原通知；仅展示前缀采用不切断 surrogate pair 的截断。身份字段原有严格合同不放宽。 | 17 组生产行为套件、3165 项断言通过，含 20 轮超限透传。非 OS 通知／ART 实测。 |
| 首页头像 | 磁盘缓存先检查 1～512 KiB，读取 bounds 后按目标尺寸采样；坏缓存删除后允许走原下载路径。超限网络输入、无效图片走原备用 URL／占位路径；发布前后检查本代 active。 | 生产 SDK 及首页安装器／关联生命周期回归通过；没有独立真实异常头像输入或 codec 像素验收，不能宣称历史 IllegalStateException 已唯一归因。 |

生产改动共六个文件：`FloatingChatHeader.kt`、`HomeBarOwner.kt`、`HomeExtensionRuntime.kt`，以及 `CustomNotificationMessageObserver.java`、`CustomNotificationNative.java`、`CustomNotificationRuntime.java`。五个脚本／夹具文件随实现一并交付；完整清单以 Git 差异为准。

## 3. 生命周期、共享及资源

- 沿用配置 → HostRuntime／FeatureRegistry → 原 Header／HomeBar／HomeExtension／CustomNotification 安装器 → 3180 原生回调 → 清理的既有链路。没有新增物理 Hook、共享白名单或业务全局状态，宿主调用次数／异常传播合同不变。
- 直接关联范围为 Header／Footer／沉浸／Monet 背景交接，HomeBar 跨窗口与沉浸磨砂，以及首页、通知的现有相关消费者。修正只调整本方认领／发布；关闭不清除其他功能所有权。
- **所有预算前后不变**：底栏 136 MiB／34 图形条目、每窗四个磨砂恢复记录；首页扩展 8 MiB／64 条目。框架总缓存申报仍为 535396352 B／21863 条目；最终绑定检查输出修改目标 432、通用句柄 1125、转交句柄 447、任务槽 72、能力租约 52，均无本轮增量。
- 声明预算不等于设备 RAM 实测。阴影只增加既有装饰 View 持有的有界绘制工作区，随其生命周期释放；不以源码或 JVM 测试承诺零掉帧或长期内存收益。

## 4. 验证与保留失败

精确命令、返回码、输入核对和范围见 [checks.json](checks.json)。工作目录 `/tmp/nice-header-errors-search-20261130/`。

| 检查 | 实际结果 |
| --- | --- |
| 完整 SDK/API102/Compose `sdk-final3` | 退出 0，844 项输入、55 个 AAR metadata、无重复类；交付前 844 项逐项匹配。 |
| Header 当前全套 `header-current-all` | 退出 0；135 项生产／回归输入匹配，含明暗／样式／部件替换／沉浸／阴影／20 轮首帧。 |
| 首帧旧源码负对照 `header-frame-negative` | 预期退出 1，断言为排队重挂时不应放行旧帧；未把该负例记为设备复现。 |
| HomeBar owner 最终 `homebar-owner-final` | 退出 0；133 项输入匹配，含 80 轮实际沉浸组件双向启停、40 轮迁移和 24 次页替换。 |
| HomeBar central `homebar-central` | 退出 0，真实图形预算准入／失败回滚／零残留及共享目标合同通过。 |
| Notification `notification-all` | 退出 0，17 套件、3165 断言；冻结结果无运行内漂移。之后生产差异仅无关 Header 首帧修正，通知及其依赖未变；最新 Header 已由上述当前检查覆盖。 |
| Homepage `home-extension-v2` | 退出 0，重编当时完整生产 SDK；121 目标／80 轮关联重开通过。早期完整 SDK 快照与当前仅 Header 不同；这不是首页脚本的运行前后冻结清单，真实头像网络／codec 未测试。 |
| Floating 安装器 `floating-prepush --suite all` | 本次提交前新跑退出 0；137 项输入匹配，标题／输入框真实安装器、恢复／失败及共享合同通过。 |
| `check_project.py` | 本次提交前完整新跑退出 0，含业务守卫、核心配置／生命周期、资源绑定及项目静态检查；没有用旧中断记录代替本次总命令结果。 |
| `git diff --check` | 提交前退出 0；版本、FeatureDefinitions、FeatureResourcePlan 相对基准无差异。 |

初次 owner 夹具缺少 FrameLayout 导入、Header 夹具重复定义 `isLayoutRequested` 造成的编译失败，以及首页／`sdk-final2` 工具超时的 KeyboardInterrupt 均保留，后续明确修正夹具／重跑成功；未改写原失败记录。`sdk-final3` 在后台完成，最终 JSON returncode／Kotlin／Java 均为 0。

没有重新执行所有历史专项或 Android/R8 构建；本地行为使用明确 Android／微信／API102 替身。局部检查不等于全项目兼容、真实像素或性能验收。

## 5. Git、备份及实机边界

- 提交前 fetch 核对 `HEAD...origin/dev` 为 `0 0`，远端仍为基准 0507f1e，无需合并／stash；全部 11 个既有改动已备份，不重置或丢弃任何修改。
- 固定备份目录：`/storage/emulated/0/1-Nice备份/header-errors-search-20261130/pre-push-1455/`，包含 `worktree.tar.gz`、`worktree.patch`、状态、检查记录和 `verification-evidence.tar.gz` 原始日志／输入收据。最终交付源码归档与 `git-delivery.json` 在提交推送核对时写入此目录；仓库内不自引用尚未产生的提交 SHA。
- **未定位／未确认**：搜索入聊闪烁设备唯一因果链；新增 RejectedExecutionException 的具体拒绝来源；历史头像 IllegalStateException 的精确触发输入。日志没有异常消息、完整栈或同时资源快照，本地预算拒绝回归不能消除这些归因边界。
- **用户实机待验收**：搜索入聊→返回→再次入聊的标题稳定性／灰色；分体阴影和已验收状态栏／末条消息避让无回退；底栏冷启动／四页切换及与沉浸共存、通知长消息保留原生投递、首页头像显示与启停恢复。
- 手机／微信仅用户操作。本轮不操作微信、不生成 APK、不运行 Gradle、不追踪 CI；Android/R8、ART、真实通知／显示及长期性能均未知。推送成功只表示源码已交付供用户实机验证。
