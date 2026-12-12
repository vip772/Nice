# 三项定向修复审查（2026-12-12）

> **当前状态更新**：用户已确认表情艾特实机验收成功；好友直达头像未获新的明确实机确认。DPI 与桌面背景根据本轮实机失败反馈继续修正，最新合同、预算18→22、完整本地检查和待验收边界以 [续修审查](MINI_FOLLOWUP.md) 为准。以下保留首轮提交时的历史快照，其中旧的“部分可见”判断、18目标预算及0/3状态不是本轮当前结论。

本轮交付后CI前置预算断言的失败与续修见[构建检查续修](BUILD_CHECK_REPAIR.md)；原三项实机验收状态不变。

## 范围和状态

- 基线：Nice `dev@68a9dbc167fac9c1a539af955d8b5da4a43b8fc6`，微信 8.0.78／versionCode 3180；版本保持 1.0.139（148）。
- 仅修四页沉浸下拉小程序桌面对比背景、好友直达／表情艾特成员头像、小程序窗口 DPI。三项源码及定向本地检查已完成；实机验收 0/3，不表示实际显示已通过。
- 未运行 Gradle、未构建 APK、未操作微信；未追踪 CI。Android/R8、ART、真实像素、Binder／子进程和长期性能均未验收。

## 1. 小程序桌面对比背景（首轮历史实现，已由续修替代）

3180 `GradientColorBackgroundView` 是首页和展开的小程序桌面共用的渐变层。原绘制拦截只识别首页背景，缺少桌面展开状态判断；不能用它证明截图所有文字的唯一成因。

`BackgroundBeautyRuntime.kt` 安装时缓存 `com.tencent.mm.plugin.taskbar.ui.b0.k():boolean`；该原生方法同时检查 TaskBarContainer 底边、原生偏移以及列表首项位置。渐变层和 TaskBarBottomView 绘制前调用它：桌面可见保留原生对比绘制，收起继续原首页壁纸处理；合同不可用保留原生绘制。关闭清空方法元数据，沿原弱引用 owner 和受管 Hook 生命周期，不加轮询、延时重刷或绘制阈值。

[原生关键分支](desktop-visible.smali) 来自保留 DEX；JVM 对该分支的替身只能检查当前生产回调决策，不能测量真实文字对比度。

## 2. 群成员头像

- 好友直达 `FriendDirectStore.avatar()` 改用现有 `HostDirectory.specifiedMemberAvatars()`：后台按当前数据库身份查询 img_flag 的 username／有界 URL 投影，不再使用旧的单头像读取入口；账号、数据库、关闭代际检查保留。
- 表情艾特 `WeChatMentionApi → EmojiMentions → FeatureUi → EmojiChoiceActivity → EmojiMemberPicker` 携带与成员索引一致的头像数组，复用艾特文本名单的 `PickedMemberAvatar` 与 `ForwardAvatarLoader`，头像靠左、名称居中占剩余宽度、勾选靠右。
- 空 URL 保留占位；旧宿主缺失头像数组仍能使用原名单；非法长度／数组拒绝。搜索、收件人顺序、选择、全体和发送回执语义不改。
- runtime 不新增线程、Hook 或缓存预算。app 每窗口沿用 2MiB 头像缓存和最多34请求；共用进程级2工作线程／32队列槽，不新增线程池。销毁时清空名单并关闭 loader，迟到回调失效。
- 成员上限仍499，头像 URL 上限256 UTF-16字符，单份头像数组最大127744字符；既有名单 IPC 字段只增加可选头像投影，不涉及持久配置、存储格式或备份变化。因此配置升级／降级存储往返不适用本轮；已验证旧无头像回执兼容。

## 3. 小程序窗口 DPI 与预算（首轮历史实现，当前预算见续修）

DexSQL 定位后经 JADX 上下文和 Smali 核对，以下两条 UI 窗口路径直接读取 Display 而绕过 Resources：

1. `com.tencent.mm.plugin.appbrand.platform.window.activity.r0.D(Activity,boolean):DisplayMetrics`（static）。
2. `com.tencent.mm.plugin.appbrand.widget.halfscreen.f.getVDisplayMetrics():DisplayMetrics`（instance）。

`DpiRuntime` 在现有幂等转换链增加这两个精确目标，仅复制并调整返回的 UI metrics。保留 widthPixels／heightPixels、xdpi／ydpi、窗口大小、原始 metrics 与微信密度重启检测的设备基准，不 Hook Display、不改系统 DPI、不向网页注入 JS。

真实增加2个受管修改目标和对应句柄，因此 `FeatureDefinitions` 每进程目标／句柄16→18、resourceLimit16→18；其他任务／缓存／线程／租约声明不变，全局资源上限不变。没有新同目标业务消费者；在既有受管理分发器中验证两目标与第二 owner 的双向启停、原生至多执行一次和失败清理。

开启、修改和关闭 DPI 仍需完整重启微信及相关子进程。当前11个登记进程范围不变，不保证网页固定px、原生自绘或隔离渲染进程全部同比缩放。

## 本地验证与回执

本轮 SDK 为17个受影响生产源的 SDK/API102/Compose 定向编译；其余类复用已记录的编译结果。1073个当前生产源的成员及内容匹配已核实，不把它描述成重新全量编译。

| 命令 | 返回码／结果 |
| --- | --- |
| `python3 /tmp/nice-three-fixes-20261212/compile_current.py` | Kotlin 0、Java 0，17源定向编译 |
| `python3 scripts/check_immersive_desktop.py --sdk-classes /tmp/nice-three-fixes-20261212/sdk --work /tmp/nice-three-fixes-20261212/immersive-desktop` | 0；1020断言、20次启停；可见／隐藏／列表位置／合同缺失和元数据清理 |
| `python3 scripts/check_choice_ui.py` | 0；选择协议、头像索引、旧回执、非法头像及窗口关闭 |
| `python3 scripts/check_friend_direct_runtime.py --sdk /tmp/nice-three-fixes-20261212/sdk/runtime --work /tmp/nice-three-fixes-20261212/friend-avatar-final --avatar-only` | 0；2296断言、80次生命周期组合；无媒体发送验收 |
| `python3 scripts/check_dpi.py --sdk-classes /tmp/nice-three-fixes-20261212/sdk` | 0；原生尺寸558、启动基准1188、安装／共存1580、子进程连接／生命周期282断言；18安装失败点、超限拒绝与清理债重试 |
| `git diff --check` | 0 |

最终日志和本地验证结果见本目录 `logs/` 与 `results.json`。SDK编译输入和完整工作目录保留于 `/tmp/nice-three-fixes-20261212/`；基线及交付备份位于 `/storage/emulated/0/1-Nice备份/three-fixes-20261212/`。

### 未闭环的检查失败

曾运行好友直达完整大套件，在未修改的相册准备／回传检查 `Selected descriptor reached actual production prepare copy` 失败，见 `logs/friend-full-failure.log`。该失败原因本轮未定位，不将头像专项通过写成全套通过，也不删除原默认用例或修改相册业务来绕过失败。用户限定三项范围，因此只新增独立 `--avatar-only` 入口验证本次头像改动。

DPI首轮断言仍沿用旧16目标计数，后按新增的两个真实生产入口更新为18，失败回滚／容量断言同步覆盖18个位置，没有放宽生产合同。新增沉浸检查的初次平台夹具编译缺少声明，补齐声明后通过；未据此改弱生产回调。

## 实机待验收（首轮原始清单，当前状态见顶部续修）

1. 浅色壁纸下拉展开小程序桌面，检查标题、名称、底部文字与背景；收起后首页壁纸及其他三页沉浸保持正常。
2. 同群查看好友直达和表情艾特名单：头像对应、搜索／勾选／滚动正常；取消、重开和账号变化不串成员或保留窗口。
3. 保存 DPI 后完整重启微信及其子进程，比较普通／半屏小程序的显示、触控、横竖屏与滚动；关闭 DPI 并完整重启能恢复。不要把本地替身通过当作重启稳定性或所有小程序实际显示通过。

同设备帧耗时、GC、长期内存趋势尚无本轮测量；不宣称零卡顿或实测内存收益。
