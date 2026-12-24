# 语音预览内的接管与悬浮播放

本次基于 `dev@f47a26d0d3ec154731f944b52a3fbbc8f6d03355`，版本保持 1.0.139（148）。[使用说明](../../VOICE_EXTENSION.md)涵盖面板、两个预览卡片与手势。Android/R8 和设备验收仍待进行。

## 开关、备份与安装

语音扩展及搜索保留五个入口。整个目录有 68 项，运行时仍登记 69 个 ID。长按预览与轻点接管保留各自的 Hook、任务和清理责任。配置关闭、宿主能力缺失、等待登录与安装失败分别处理。预览等待登录时，接管也等待，不占用 Hook 或缓存。预览未安装成功时轻点保留原生行为。仅修改悬浮或样式时沿用现有轻点安装，避免关闭正在设置的面板。

| 预览 | 接管 | 悬浮 | 结果 |
| --- | --- | --- | --- |
| 关 | 任意 | 任意 | 原生轻点，子设置保留 |
| 开 | 关 | 任意 | 长按可预览，原生轻点 |
| 开 | 开 | 关 | 两个入口可预览，关闭面板结束播放 |
| 开 | 开 | 开 | 预览就绪后主动收起面板可继续播放或保持暂停 |

原 `voice_playback_takeover.enabled` 兼容保留。新增 `.floating` 布尔值和 `.floating_style` 字符串，默认 `false` 与 `icon`，仅接受 `icon` 或 `capsule`。均使用 INCLUDE，格式维持 3。旧版仍按旧语义执行原接管开关。新版恢复时重新检查预览主开关。验证范围为本次基准与工作树之间的保留数据升级、降级编辑及再升级，覆盖本地配置和备份。未确定更早的最低兼容版本。

## 两个宿主版本的接入

使用 `com.tencent.mm` 主进程的应用类加载器。类名前缀 `C` 表示 `com.tencent.mm.ui.chatting.viewitems`。长按沿用预览菜单，轻点沿用原独占修改，悬浮本身没有新增宿主 Hook。

| 目标 | 3180 | 3220 |
| --- | --- | --- |
| 菜单创建，原调用后追加 | `C.o0.a(kj5.i4, android.view.View, android.view.ContextMenu.ContextMenuInfo) → void` | `C.o0.a(ak5.h4, android.view.View, android.view.ContextMenu.ContextMenuInfo) → void` |
| 菜单选择，原调用后打开 | `C.r0.onMMMenuItemSelected(android.view.MenuItem, int) → void` | 同 3180 |
| 普通语音轻点，调用前决定是否接管 | `C.bq` 和 `C.iq` 的 `T(android.view.View, gk5.d, com.tencent.mm.storage.e9) → boolean` | `C.gq` 和 `C.nq` 的 `T(android.view.View, wk5.d, com.tencent.mm.storage.f9) → boolean` |

轻点成功打开才返回 `true`，未接管按原参数执行一次，保留原返回与异常。长按菜单仍须和 N 转发、多选语音及语音面板共存。语音转文字的行绑定与轻点方法分离。转发、保存与收藏沿用原有动作，只有预览窗口当前修订号的交接能进入悬浮。

## 生命周期与开销

- `ForwardActivity` 只在用户主动收起已就绪的预览时交出同一个 `ForwardVoicePlayer`。转发切页、准备中、宿主强制关闭和无有效会话按原窗口流程清理。模块进程保留至多一个悬浮会话。无需新媒体副本、常驻线程或悬浮窗权限。
- 微信预览实例持有最多一个待接收请求和一个控制器。两端通过 Messenger 传送控制和时间状态，不发送音频内容或消息标识。未交接成功的播放器和收不到首个状态的宿主各有 3 秒上限。收到首个状态后才挂载控件。双方监听进程死亡。
- 控件挂到前台 Activity 的 decor。转场先卸载旧控件，按可用空间比例恢复位置。后台暂停，最后窗口销毁、换语音、父级关闭、播放结束、故障或账户失效时清理。失效的消息与被替换的播放器隔离。
- 沿用每个入口 2 个修改目标、7 个句柄、5 个自有句柄、1 个任务槽、1 项 48 MiB 缓存准入权重、1 个能力租约。预览主线程队列仍有 3 个业务槽和 1 个清理槽，等待配置与等待首次状态先后占用一个计时槽。队列拒绝、清理未完成与跨代重开继续受原有资源管理约束。
- 全局声明保持 558 个修改目标、1403 个句柄、941761672 / 941794440 B 缓存准入权重，余 32768 B。此数值只表示预算。胶囊在本地按采样时间和倍速绘制，只有可见且正在播放的胶囊持续请求动画帧。暂停及图标样式无连续帧请求，收起面板后停止播放器原位置定时刷新。

## 本地验证

使用 JDK 17。下列命令针对工作树执行，均退出 0。`$work` 表示空白的验证目录，`$sdk` 为其中的 `current` 目录。见[检查摘要](results.json)及[配置往返回执](config.json)。

```sh
NICE_SDK_OUTPUT="$sdk" python3 scripts/check_payment_page_sdk.py
python3 scripts/check_project.py
python3 scripts/check_host_admission.py
NICE_FLOATING_VOICE_COMPAT_REPORT="$work/config2.json" python3 scripts/check_payment_restore_runtime.py
python3 scripts/check_voice_extension.py --sdk "$sdk/runtime" --work "$work/forward2"
python3 scripts/check_voice_8080.py --sdk "$sdk"
```

- 全部 1158 个生产输入经 Android SDK、API 102、Compose 编译，并复核输入一致。主进程准入为 3180 的 68/69、3220 的 69/69、未知档案的 0/69。逐项关闭时仅预览主开关可联动停用接管，其他功能的运行状态保持不变。
- 首轮回归发现账户尚未就绪时接管状态被标成已关闭。现按预览状态等待，保持零资源占用。复测覆盖登录恢复、账户切换、关闭顺序、安装失败、容量拒绝、清理重试、原生回退、保存、转发、共享菜单及收藏试听。
- 每个档案执行 20 轮长按／轻点交接，覆盖两种样式、播放与暂停、进度与取消、双指取消、拖动与边界、微信页面切换、退出前台、完成、错误及停用。另测旧页面请求、交接前结束及暂停交接。位置按可移动空间占比保存，复核时按浮点归一化回算的一次舍入精度检查。
- 使用实际注册器、播放器、控制协议、绘制和手势代码，Android、微信及解码器由 JVM 替身提供。面板由源码检查及 Compose 编译覆盖，未在手机执行页面操作。

## 实机待验收

覆盖安装后重启微信，分别检查两种样式的实际布局、暗色模式、拖动和进度、闪烁与暂停、锁屏和前后台、系统回收进程、原生轻点回退，以及语音转发和保存。对照关闭、单开、多功能同开和反复启停，记录帧耗时、CPU、分配、GC 和长期内存。未执行本地 Gradle 或 APK 构建，Android/R8、ART Hook、真实音频与长期性能均未验收。
