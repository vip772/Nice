# 语音面板分组与播放控制验证

基于 `main@1a3d049c360c0f8950d35e66bdce1cabd2602757`，保持 Nice 1.0.139（148）。用户已确认上一版基本实机验收成功。本次验证覆盖[语音面板](../../VOICE_PANEL.md)的新交互与媒体目录行为。

## 实现与复核

- `VoicePanelActivity` 复用 Nice 主题。搜索输入使用分组标签的 `FilterChipDefaults.Height`、`shape` 和 `labelLarge`。从编译依赖 Material3 1.4.0 核对普通字号下的 32 dp 高度和 LabelLarge。外层最小触控高度 48 dp，键盘搜索和右侧按钮共用一次提交。4 个 24 dp 矢量图标各创建一次，在本地列表和歌曲结果中复用。界面顺序、菜单条件、确认框内容和图标语义已核对源码。
- `VoicePanelProtocol`、`VoicePanelRuntime`、`VoicePanelWork` 和 `VoicePanelPlayer` 继续使用当前窗口和单播放器。新窗口在握手时声明支持状态回传。播放控制只传递修订号、行号和状态，暂停和继续不重复解析音源、转码或传输整个列表。窗口失效、切换行和关闭后，旧回调不能更新新播放器。未声明控制能力的旧窗口仍使用原内容响应。
- `VoiceLibrary` 用根目录身份判断默认组。改名只更新隐藏名称文件，删除自建组使用确认时的目录和文件快照。每次最多核对 512 行，迁移仅在媒体库内部移动，不复制音频或递归删除。检查取消和失败回移。强制杀进程无法保证整组原子迁移。
- `VoicePanelChecks` 在两个独立宿主替身上覆盖同一播放器暂停续播、保留位置与描述符、重复操作、异步失败、播放结束、换行、切组、暂停时关窗、旧界面回执和清理重试。分组用例涵盖默认组反复改名、改回原名、重新打开、保留名和异常名称、损坏元数据保护、拒绝删除默认组和歌单、空组删除、语音移入、重名拒绝、额外文件、旧快照、移动首条后取消回滚、512 条刚好容纳及超限拒绝。

## 存储与资源

- 使用前版和当前工作树的真实 `VoiceLibrary` 分别在独立 JVM 打开同一个临时媒体目录。前版初始化并创建本地分组，新版写默认组名称，前版重命名语音并创建与新名称相同的分组，再升级验证文件内容、新名称和旧目录同名区分仍保留。开关 `voice_panel.enabled`、配置格式、备份、数据库均未更改。`.nice-default-name` 为语音库元数据，最多 255 字节，随媒体库保留。未进行实际 APK 覆盖安装。
- 两个主进程档案继续使用原 `DIRECTORY` 和 `VOICE_PANEL` 能力、共享语音菜单与底栏观察者，未改变目标及回调顺序。保留相关功能启停、20 轮面板与语音预览共存、安装失败、清理失败重试、容量拒绝及旧代隔离检查。
- 面板保持 2 个修改目标、2 个成功观察、9 个句柄含 5 个归属名额、1 项 4 MiB 状态、1 个任务和 1 个能力租约。内存中的文件核对表按已确认行引用现有快照，无新增音频缓冲。暂停保留原播放租约，切换或退出时释放。普通临时磁盘 20 MiB、歌曲发送 74 MiB 不变。全局缓存申报 941761672 B，上限 941794440 B，余 32768 B，均为准入权重。没有新增线程、轮询或共享资源。

## 本地验证

使用 JDK 17 和工作树源码。`$OUT` 是仓库外的本次检查目录，`$SDK` 为 `$OUT/sdk`。完整生产输入 1130 个，改动的 6 个生产文件各纳入一次。语音专项另编译 224 个定向输入。

| 记录 | 命令或检查内容 | 退出码 |
| --- | --- | ---: |
| `sdk.log` | `NICE_SDK_OUTPUT=$SDK python3 scripts/check_payment_page_sdk.py` | 0 |
| `identity.log` | `sdk_validation.load_sdk($SDK) 与改动文件清单核对` | 0 |
| `voice-final.log` | `python3 scripts/check_voice_8080.py --sdk $SDK` | 0 |
| `legacy.log` | `前版与当前 VoiceLibrary 媒体目录往返，4 次独立 JVM 调用` | 0 |
| `panel-source.log` | `面板交互代码、协议与实际 Material3 标签尺寸核对` | 0 |
| `project.log` | `python3 scripts/check_project.py` | 0 |
| `extended.log` | `python3 scripts/check_voice_extension.py --sdk $SDK/runtime --work $OUT/extended` | 0 |
| `admission.log` | `python3 scripts/check_host_admission.py --rows` | 0 |
| `choice.log` | `python3 scripts/check_choice_ui.py` | 0 |

下列内容摘自最终双版本脚本，重复行只列一次。

```text
PASS voice panel preview state, pause/resume, row switch, cancel, late events and legacy reply
PASS voice group alias, deletion protection, stale rows, conflict, cancellation rollback and exact capacity
PASS voice 3180 published manifest; JVM doubles, no host or native codec execution
PASS voice 3220 published manifest; JVM doubles, no host or native codec execution
```

## 验收范围

本地未运行 Gradle、构建 APK、操作微信或发出真实消息。媒体回调、网络、宿主和编解码器使用替身。真实设备的图标与搜索栏尺寸、输入与触控、重启后分组名称、媒体目录权限和文件迁移、暂停续播、实际音源及收发仍需验证。Android/R8、ART 与关闭、单开、同开和反复启停时的帧耗时、CPU、GC 及至少 60 分钟内存趋势尚未测量。
