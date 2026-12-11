# 语音预览续修：紧凑播放区、动态波形与冷账户错误

基准 `dev@76b76479b6f556861ee08f65b47bc1396dfc20cf`；版本保持 Nice 1.0.139（148）。上一版用户实机失败；本轮微信实机仍待复测。

## 定位与修正

- **控件**：旧播放区固定 82 dp、圆角 48 dp。改用与下方信息条目一致的 Nice 小圆角、描边与表面色，最小高度 52 dp，播放／暂停按钮保留 48 dp。保留既有时长、拖动、倍速、保存、转发和关闭行为。
- **波形**：旧分析端重开 `/proc/self/fd/<fd>`。合成文件试验表明，已授予的描述符能读取，但无路径权限的 UID 不能通过该描述符的 `/proc/self/fd` 路径重新打开文件；旧分析失败只画中线。另一个独立缺口是旧 Canvas 固定绘制 64 柱，只随进度换色，没有位移。现在复制 Binder 已授予的描述符，由 `MediaDataSource` 用 `pread` 按偏移读，不重开路径、不改播放器的文件位置。WAV 读取原始 PCM，MP3／AMR 等由平台解码得到 PCM，保留真实静音；失败单独显示「波形不可用」。播放时 Canvas 滚动真实振幅，利用原有 250 ms 位置采样和实际倍速在两次采样间绘制，拖动时直接定位、暂停时停止；不逐帧访问 `MediaPlayer`。
- **日志**：设备现存两条脱敏记录均为 `feature.lifecycle.multi_voice_forward: c @ VoiceTransferRuntime.<init>`，后续状态是 ENABLED；未因当前改动生成。旧构造器会直接调用 `b41.y1.u():String`，只处理返回空值或空白字符串。微信 8.0.78（3180）DexSQL/JADX/Smali 证据：`b41.y1.u → gp0.j1.x → gp0.b0.c → gp0.m.c`；主进程普通账户存储路径中，`gp0.m.o()` 为 false 时抛出 `b41.c`，其父类为 `RuntimeException`。新 `VoiceAccount` 只将此精确类型及同宿主加载器的异常转为「账户未就绪」，沿用 WAITING 和既有有限恢复；真实异常仍上报，不清除历史记录。日志只保留异常短名，未把发布包混淆行号强行对应到 Git 行号。

## 资源与兼容

- 不改变微信宿主 Hook、持久配置、备份、Binder 协议或 `FeatureBudget`。账户检查由预览、接管、转文字、多选转发／合并共用代码，身份和资源仍按功能代隔离。66 项功能，全局缓存声明 931,538,056 B／上限 931,570,824 B，余 32 KiB；是准入权重，不是进程 RAM。
- Nice 应用侧波形独立于播放，最多 1 个解码和 1 个排队，满额释放未接收的描述符；线程空闲 10 秒退出。单个文件沿 10 MiB 上限，原始 PCM 读取缓冲 64 KiB，结果最多 12,000 个浮点振幅。解码循环以 20 秒协作预算检查，框架内部阻塞并非硬超时；任务真实退出才释放所用描述符。退出或替换页面注销回执，迟到结果不能改新音频。没有新增宿主轮询。

## 本地验证

| 验证 | 结果 |
| --- | --- |
| `NICE_SDK_OUTPUT=$WORK/sdk-final python3 scripts/check_payment_page_sdk.py` | 0；1066 个生产输入一致，SDK/API102/Compose 全量定向检查，无重复类 |
| `python3 scripts/check_voice_extension.py --sdk $WORK/sdk-final/runtime --work $WORK/voice-final` | 0；真实安装器 + 宿主替身，覆盖五入口冷启动等待／无资源占用／恢复安装、接管原生透传、其他异常仍 FAILED、独立启停及播放时钟 |
| JDK 17 `python3 scripts/check_project.py` | 0；项目和资源守卫通过 |

独立 Android 测试采用 `scripts/fixtures/voice/VoiceWaveformAndroidChecks.java`、最终 SDK 输出中的 `VoiceWaveform` 类、合成 2 秒低幅／静音／高幅信号及其 WAV、MP3、AMR 副本。不使用聊天音频。仅用 `javac` 与 D8 生成测试 DEX，由 Android 36 `app_process64` 运行；不安装应用、不注入微信，也不代表发布包 R8 或真实微信界面验收。

最终测试子进程退出 **0**：已取消文件名的 WAV、静音 WAV、MP3、AMR 分别产生 40、40、42、41 个振幅区间；每次播放用 FD 的偏移均保留为 11。排队满额拒绝、取消不回传和后续可恢复也通过。前两次探针未完整退出；分离 AMR 后确认其包络先低、中间静音、末段高，退出失败来自夹具武断要求末段峰值大于 0.95。改为校验归一化和信号先低／中静／末高的语义后，四种输入一次跑通，生产代码未为通过测试而改动。

完整日志与退出码归档于 `/storage/emulated/0/1-Nice备份/voice-waveform-repair-20261211/`。

## 用户复测

完整退出并重新打开微信。用原失败语音分别核对长按预览和轻点接管，确认控件大小、波形播放滚动、暂停和拖动；再看新会话是否有新增同类多选语音转发生命周期错误。历史两条仍会保留。真实微信 ART、Binder 到 App 的会话、触控／布局、Android/R8、覆盖安装及长时间流畅度仍待验收；未运行 Gradle、未构建 APK、未操作微信、未跟踪 CI。
