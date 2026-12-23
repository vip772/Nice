# 语音面板 · 发送前 HiFi 验证记录

基线 `dev@975ede48f497100ccc34a8f35f9516be2b8a2c42`。只扩展原 `voice_panel`，不改变宿主准入条件。3180、3220 的微信主进程仍要求 DIRECTORY 和 VOICE_PANEL；不新增宿主目标。此处记录源码及离线验证，不代表收件效果或设备性能通过。

## 生效与回滚

- `VoicePanelActivity` 固定入口 → `VoiceHiFiPanel` 草稿；开关默认关。完成时后台 `ConfigStore.updateAll` 一并提交总开关和当前来源音色。关闭隐藏编辑项，取消不写；只改音色或总开关不拆面板，面板开关仍管完整启停。`voice_panel.hifi`、`voice_panel.local_tone`（0）、`voice_panel.music_tone`（2）均进入统一备份。固定音色 0…4；自定义 5 和五个 0…100 整数、0/1 限幅，最长 23 字符，规范编码校验。音频不进配置。
- `HostRuntime.refresh` → `VoicePanelRuntime.configure` 更新不可变配方对。新窗口收到支持标记后，发送带所选来源的已保存配方或明确关闭，避免刚保存时早于宿主刷新；未携带配方的旧请求使用宿主快照。试听草稿只用于动作 19，不写入发送设置；20 停止播放。旧编号保留。仍按窗口、动作、修订、行号、账号、聊天及任务状态拒绝无效操作，不通过 IPC 传音频或路径。
- `VoicePanelWork.send/sendSong` → `VoiceTransferFiles.preparePanel/preparePanelSong`。普通音频和歌单复用受管单声道解码；原 SILK 先做私有副本或容器适配，再解码。只在私有 PCM16LE 上按采样率处理低频、音色、安静段扩展、响度、齿音和软限幅，最后饱和保护；编码为 24 kHz 单声道 SILK，检查文件、包和时长后由原 `submit` 交给 `ForwardVoices.sendPlayback`。关闭返回原流程，收藏入库不传配方。伪造时长只影响消息显示。超限、转换失败不自动发送原音。
- A/B 只取开头各最多 12 秒：同一次取源，A 为原发送版（原 SILK 直接解码，普通源先编码），B 为处理后编码再解码；对齐到较短一侧，中间加 500 ms 静音，封装单份 WAV，通过已有描述符和播放器播放。仅截试听私有副本，发送不按试听时长裁剪。列表普通试听保持不变。滑动不触发网络或转码。

## 资源复核

- 前后均为 2 修改、2 观察，9 句柄（5 归属）、1 任务、1 能力租约、1 项 4 MiB 状态；复用原队列、播放器、连接和关闭重试。无新常驻线程或轮询。DSP 每 10 ms 更新参数和检查取消，最多合并 16 块文件读写；192 kHz 下三个数组有效载荷共 92160 B，工作线程临时持有，不缓存整段音频。
- 分区前后均为 74 MiB，原本地关闭态基础 20 MiB，增强及对比独占本面板分区直至操作清理或播放描述符释放。源及发送结果各限 10 MiB；平台解码上限 64 MiB，先删除私有下载再编码。编码预检 `(时长毫秒 / 20 + 2) × 1026 + 12`，不得超过剩余权重。额度是准入上限，不是实测 RAM 或物理空间保证。
- SILK 每包 1…5 帧，24 kHz 每帧 PCM 960 B。先完整扫描，私有源 + 包数 × 4800 B 可容纳时一次解码；否则每窗 2048 包，附前窗预热，扣掉实测前窗 PCM 字节。每次在 JNI 前核算源、截取输入、最坏输出与累积 PCM；帧数还受后续编码共存上限 39069 限制。超限拒绝，不截断发送。对比的编码片段至多 602 包，单份解码峰值 2889600 B；最终 WAV 至多 1176044 B。失败仍由同一操作清理，未清理完保留计费。

## 工作树验证（JDK 17.0.19）

以下命令均返回 0。`$d` 指一个新的临时工作目录。

| 命令 | 结果 |
| --- | --- |
| `NICE_SDK_OUTPUT=$d/final python3 scripts/check_payment_page_sdk.py` | Android SDK 37、API 102、Kotlin、Compose，1145 个生产输入，无重复类 |
| `python3 scripts/check_project.py` | 项目检查，含精确预算、音色默认值、非法值和有面板无音质键的本地与备份双向兼容 |
| `NICE_HIFI_COMPAT_DIR=$d/compat2 python3 scripts/check_payment_restore_runtime.py` | 上述基线和新版真实存储/归档代码，平台替身；开与关、本地与备份、升级和降级编辑后再升级，两类音色各 8 例 |
| `python3 scripts/check_voice_8080.py --sdk $d/final` | 3180/3220 独立 JVM 图。真实 DSP，编码入口 PCM 和采样率对照，02/03、普通文件、歌单、原音直通、收藏不重编码、对比、停止与迟到回调、热更新、非法配方、转换失败、额度拒绝及释放。原有 20 轮面板与时长、取消、账号与聊天、回滚及播放关联检查通过。3220 多语音执行共同驱动，不是完整 3180 转发安装套件 |
| `python3 scripts/check_forward_profiles.py --sdk $d/final/runtime --work $d/forward` | 3180/3220 各 14 套离线转发，30 目标、11/11 共享、80 轮、双向撤出 |

`VoiceHiFiChecks`：8 种采样率、静音、短尾、峰值、频带、动态、取消和奇数字节；纯净降噪预设下，合成弱噪声与 18 Hz 正弦后半段 RMS 输出/输入分别为 0.252 和 0.019。8198 / 16396 包替身验证一次及分窗解码长度。该比值仅针对给定 PCM，不是微信收件杂音下降比例。网络、平台解码、JNI、播放器和宿主为替身，不证明真实波形、音源或听感。

## 待实机验收

未本地执行 Gradle/APK、未操作微信、未读取用户音频。Android/R8、ART、真实 JNI 与网络、长录音跨窗连续性、窄屏/大字体/深浅及莫奈、耗时和至少 60 分钟同条件 CPU/GC/内存趋势待验。建议在测试聊天用同一段人声、底噪录音和歌曲分别关闭与开启发送，收件端同音量比较，复核长语音无截断、取消无误发及重开记忆。不是无损传输或人声分离，无法恢复已丢失信息。

## 调音弹窗改版

用户已反馈上一版 HiFi（`5229208a`）实机验收成功。以下是基于 `dev@ca686a92` 的新界面检查，原反馈不计作新界面验收。

- 生产改动限定在 `VoiceHiFiPanel.kt`。弹窗采用 28 dp 圆角、2 dp 渐变外沿、1 dp 内切边和悬浮阴影，按 Nice 当前色板分区。标题与底部操作固定，中间可滚动；开关关闭隐藏编辑区，不清空草稿。
- 五项继续使用 Material 3 `Slider`，改绘 22 dp 圆形滑块和 7 dp 连续轨道。拖动只缩放滑块图层；控件高度至少 48 dp，沿用 0–100 取整逻辑。预设和开关仍用 `PaymentChoiceRow`、`PaymentSwitchRow`。
- 与基线对照：来源、草稿、完成写入、取消和参数顺序未变，仍由原回调切换条目、对比及停止。未改 DSP、编解码、发送、配置格式、宿主准入或共享适配器。交互与动画状态随弹窗控件释放，不增加后台任务、播放器或常驻缓存。上文资源申报不变（2 修改、2 观察、9 句柄含 5 归属、1 任务、1 租约、1 项 4 MiB 状态及 74 MiB 临时分区）。

本轮在独立输出目录 `$d` 验证，以下命令退出码均为 0：

| 命令 | 实际覆盖 |
| --- | --- |
| `NICE_SDK_OUTPUT="$d/sdk" python3 scripts/check_payment_page_sdk.py` | SDK 37、API 102、Kotlin/Compose 和 Java 编译；1,145 个输入在编译期间不变，零重复类。核对 `VoiceHiFiPanel.kt` 与新回执一致 |
| `python3 scripts/check_choice_ui.py` | 统一选择模型与 Activity 的 JVM 检查；不渲染本弹窗 |
| `python3 scripts/check_project.py` | 项目静态边界、配置、资源及核心回归 |
| `python3 scripts/check_voice_8080.py --sdk "$d/sdk"` | 230 个定向输入，3180 / 3220 离线回归；增强与旁路、原音和增强对比、停止、失败、20 轮启停、额度与清理重试。宿主与原生编解码为替身 |

新界面待实机：在本地与歌单分别检查浅色、深色和莫奈下的外沿、滑块高光及文字对比；窄屏、横屏和大字体下检查中间滚动与操作区。试拖至 0%、50%、100%，检查数值、圆形滑块和轨道对齐；验证对比试听、停止、取消不保存及完成后重新打开。可在不实际发送语音的情况下验收界面。本轮未运行 Gradle、构建 APK 或操作微信；Android/R8、ART、实际显示与触摸及长期帧耗时和内存趋势待验。

## 后续用户反馈与版本边界

用户已明确确认 `60d4f2c6` 的 HiFi 界面实机验证成功，满意整体设计，另要求取消渐变描边。上面的待验收说明是交付当时的快照。后续[纯色双层描边及公共弹窗](../../DIALOG_UI.md)属于新版本，须单独验收；未据此补记 Android/R8、双宿主完整覆盖或长期性能结果。

## 公共弹窗迁移验证（基线 dev@60d4f2c6）

- 设置页及语音面板等 23 个文件中的 38 处 Compose `AlertDialog` 调用迁至 `NiceAlertDialog`。HiFi 和常规提示共用 `NiceDialogFrame`：常规高度滚动正文，短窗口整体滚动。另有 8 处面板直接使用 `NiceDialogSurface`、3 处锚定菜单使用 `NiceDropdownMenu`。外沿 2 dp、内切边 1 dp 均为纯色，表面光影和调音轨道保留。
- 原生样式由 Nice 自有窗口的创建方接入。未改系统、微信或第三方插件自行创建并仅登记清理的窗口。未新增功能、配置、Hook、任务、缓存或租约，资源申报与上限均不变。未改音频处理和发送逻辑。
- `NICE_SDK_OUTPUT=<新目录> python3 scripts/check_payment_page_sdk.py` 返回 0：1,148 个生产输入，Kotlin、Java 均为 0，无重复类。回归后用 `sdk_validation.load_sdk` 复核输入一致。
- `scripts/` 下定向检查最终均返回 0：`check_project.py`、`check_choice_ui.py`、`check_settings_rows.py`、`check_settings_editor_visibility.py`、`check_member_title_page.py`、`check_voice_8080.py`、`check_forward.py`、`check_quote_xiaowei_ui.py`、`check_group_leave_monitor_ui.py`、`check_group_rename_ui.py`、`check_conversation_analysis_logic.py`、`check_home_extension.py`、`check_edit_message_sql.py`。`check_friend_direct_runtime.py --ui-only` 和 `check_swipe_8080.py` 在 3180、3220 两个 JVM 模型通过，含纯色双层轮廓或指纹投影断言。`check_custom_notification_contacts.py` 的联系人模型在本地将单次 JVM 等待从 120 秒延至 360 秒后通过，仓库脚本与业务超时未改。
- 以上仅为源码、定向编译和离线检查。未运行 Gradle、构建 APK 或操作微信。Android/R8、ART、像素与触摸、键盘及大字号布局、长期性能仍待验证，按[弹窗验收清单](../../DIALOG_UI.md#新功能验收)集中验收。
