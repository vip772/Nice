# 收到的普通 SILK：结束标记与尾部填充

基线 `dev@10419518`，保留 1.0.139（148）。涉及[聊天语音播放器](../../VOICE_EXTENSION.md)与[语音面板](../../VOICE_PANEL.md)。这是文件准备修正，不改微信档案、Hook、开关、账号或备份格式。

> 以下记录保留当时的全零尾规则和验证结果。后续仅对 `0x8000` 增加一次对齐重复的例外，见[重复结束标记回归](../voice-silk-repeat-tail-20261225/REVIEW.md)。

## 如何复现与区分

SILK 的类型、大小可在完整扫描前显示；出现这两项不表示已准备好播放。旧提示合并了不完整与容量拒绝。此前兼容 `03` 头、长曲容量与首屏计时的改动均没有解决本次包尾问题。

按反馈时间和大小唯一匹配的本地候选是 `02 + #!SILK_V3`，共 30,823 字节。结构为 10 字节头、189 个完整包（378 字节长度字段和 10,331 字节载荷）、小端 `00 80`、20,102 字节零。原扫描把 `00 80` 读为长度 32,768，超过单包 1,024 字节，实际并未超过 10 MiB 文件上限。微信 3220 `q71.a1.b([BS)I` 传入 short；结合解码器非正长度停止行为及样本结构，只兼容已验证的结束值，不接受任意负值。

同一候选在独立 Android 进程使用旧代码复现拒绝，新代码取得 16 kHz、帧时长 3,780 ms、有效载荷均值 21,864 bit/s。输出 MP3 由 MediaExtractor 读取 160 个采样单元至末尾。帧时长与含编码器填充的输出轨时长分开。未采集微信窗口调用栈，不能据此断言已在用户会话中验证。仓库只保存聚合边界、合成方法和检查结果，不放聊天文件、原始路径、数据库或音频片段。

## 实现与资源

- `VoicePlaybackAudio.readSilk` 先按长度读取完整包，不搜索载荷中的字节模式。允许自然 EOF，或在包边界遇到 `0x0000`、`0x8000`、`0xffff`，其后只能全零。空流、单字节残缺长度、截断包、超大包、未知标记、非零尾部和包数超限均拒绝。计时和解码准入使用同一轮包统计；计时器失败不发布半段时长。
- 必要时从同一文件描述符回到包区，在操作拥有的工作目录生成一份兼容输入，同时处理 `03` 头与尾部。干净的普通输入及无填充标准 `ffff` 不因尾部额外复制。按块检查取消，既有工作线程负责清理。聊天保存 MP3 复用相同规则，确认后的 N 转发仍取原始 SILK。
- `VoiceTransferFiles.panelSilk` 先取得稳定私有输入（下载文件已私有），若另有兼容副本，先移除旧的私有输入再转换。普通面板直通发送保留完整包，HiFi 对比/发送把规范化输入交给 `VoicePanelSilk`，后者仍独立统计分段偏移和 PCM 上界。多选合并 `merge`、收藏转发的 `ForwardVoices.preview` 是独立入口，未经过本次拒绝点，未改其解码与磁盘合同，不将它们计入新解析器覆盖。
- 聊天与面板原件、成品各限 10 MiB。一般准备的两份私有文件不超过已有 20 MiB 基础额度。长 MP3 峰值仍按 `包数 × 800 + 65,536` 字节另核；播放最多 65,536 包，面板直通按原 `limit / 2` 校验，不误套试听包数。面板分区仍为 74 MiB。无新常驻缓存、线程、任务或订阅。项目缓存声明前后均为 944,931,976 / 944,940,168 字节，余量 8,192 字节，不等于实测内存。

## 验证回执

以下路径用变量表示：`SDK` 为本次全量生产输出，`WORK` 为空的临时目录，`SILK_SDK` 是项目固定的 SILK 源码。以下各项返回码均为 0：

| 命令或入口 | 核对内容 |
| --- | --- |
| `NICE_SDK_OUTPUT="$SDK" python3 -B scripts/check_payment_page_sdk.py` | SDK/API102/Compose；1,163 个生产输入，检查前后一致，无重复类。 |
| `python3 -B scripts/check_voice_extension.py --sdk "$SDK/runtime" --work "$WORK"` | 预览与接管两入口、保存、原件转发、容量、关闭与转发桥。 |
| `python3 -B scripts/check_voice_8080.py --sdk "$SDK"` | 3180 和 3220 的 JVM 替身回归，含面板播放描述符、播放结束释放、发送、HiFi 对比与发送、两种关闭顺序和 20 次启停。 |
| `python3 -B scripts/check_voice_packet_timing.py "$SILK_SDK"` | Linux JNI，200 包，8/12/16/24 kHz、每包 1–5 帧。 |
| `python3 -B scripts/check_project.py` | 69 项功能及资源守卫、项目结构检查。 |
| `VoiceTrackAndroid` 独立 DEX / `app_process` | API 36、ARM64 生产 JNI、真实 MediaExtractor；21 个 SILK 变体和 9 个其他音轨读至末尾，工作目录已清理。 |

`VoicePlaybackChecks` 合成与候选总大小、包数及载荷总量相同但不含用户数据的输入，同时在包内插入类似结束标记的内容。逐例断言 9 个拒绝条件；覆盖第 65,536 包后立即结束与第 65,537 包拒绝、跨缓冲区尾部非零、取消、原件不变和清理。`VoicePlaybackActionChecks` 与 `VoicePanelChecks` 分别断言 N 转发原件和面板直通包内容。

设备复查：用 JDK 17 编译 `scripts/fixtures/voice/VoiceTrackAndroid.java`，D8（min API 33）合入 Kotlin 标准库、生产 `VoicePlaybackAudio` 及其嵌套类、`HostEnvironment`、`VoiceBitrate`、`ResourceBudget` 和 `SilkCodec`。在独立临时目录放置只读 DEX、项目 ARM64 两个 SILK 库及合成短音轨 `a.{aac,m4a,amr,awb,mp3,wav,flac,ogg,opus}`。运行 `CLASSPATH="$D/tracks21.dex" app_process -Djava.library.path="$D:/system/lib64:/system_ext/lib64" /system/bin VoiceTrackAndroid "$D"`。D8 对 Kotlin 元数据有提示，非 APK/R8 验证。夹具生成 189 帧信号，分别测试无前缀、`02`、`03` ×（自然 EOF + 三种结束字各有/无填充），复核帧时长、码率、原文件内容和修改时间、清理后描述符可读至末端。其余 9 项验证类型、时长、采样率和可读性，不等于每个设备都能播放、转码或发送。

## 待用户验收

确认微信已重新加载含本次修改的模块。3180、3220 分别检查原反馈语音，再对比收发两向的短、长语音：真实时长、播放到尾、重开、保存后试听。用无敏感内容的样本向测试会话确认 N 转发和面板发送，检查接收端完整时长、库内原件不变及退出后可重试。不要把真实好友语音转给他人做测试。未运行 Gradle 或构建 APK；R8、微信进程内 Hook、实际声音、保存落地、投递和至少 60 分钟同条件性能趋势待验收。
