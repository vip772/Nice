# 语音面板：HiFi 编码与平均码率

基线 `44d18aad`，保留 1.0.139（148）。普通语音、收藏、首页音乐、转发、接管和多选不调用新编码器。没有新增开关、持久数据、权限或 Hook。

## 来源与构建

已有的 `libsilk_codec.so` 和 JNI 入口不变。专用 `libnice_panel_silk.so` 由 `runtime/src/main/cpp/panel_silk.c` 和 [Silk-Codec-Android v1.0.6](https://github.com/YunJavaPro/Silk-Codec-Android/tree/c09fc1f534c7435c7b4c11a84a4632c6d177e1b9/silk-codec/src/main/jni/silk) 中的 Skype SILK SDK C 源码生成。使用 SDK 自带的 `HIGH_PASS_INPUT=0` 分支；不链接上游 JNI、LAME 或其他转换器。第三方声明随 `runtime/src/main/assets/NOTICE-SILK.txt` 分发。

独立重建，不接入 Gradle：在 PATH 提供 clang-18、ld.lld-18、git 和 tar，传入含固定提交的上游仓库、NDK r27c sysroot（API 27 双 ARM）、同版 `lib/clang/18/lib/linux` 以及空输出目录。

```sh
python3 scripts/build_panel_silk.py "$upstream" "$sysroot" "$builtins" "$out"
for abi in arm64-v8a armeabi-v7a; do
  readelf -lWd "$out/$abi/libnice_panel_silk.so"
  nm -D --defined-only "$out/$abi/libnice_panel_silk.so"
done
```

构建返回 0；ARM64 / ARMv7 为 145088 / 137820 B，仅依赖 libc、libm，LOAD 对齐 0x4000，仅导出 `Java_me_yun_silk_SilkCodec_encodePanel`。使用已有 `SilkCodec` R8 保留规则，由面板工作任务首次使用时加载。动态库映射由进程管理，不承诺关闭面板即卸载。

## 独立 ART 测量

[最终输出](ART-arm64.txt)。将 `scripts/fixtures/voice/PanelSilkNative.java` 与本次 `SilkCodec.java`、`AacCodec.java` 用 javac、SDK 37 及 D8（min-api 27）单独转为测试 DEX。将只读 DEX 与工作树 arm64-v8a 两个库放在独立空目录，以 `CLASSPATH=$PWD/verify.dex app_process -Djava.library.path=$PWD /system/bin PanelSilkNative` 执行，返回 0。只生成测试信号和输出，不进入微信、不读用户音频。

相同 24 kHz 输入，184800 ms、9240 包，原解码器回读到完整 PCM；下表音频码率不计头、终止符与包长。

| 编码 | 总字节 | 有效载荷 bit/s | 对齐后波形信噪比 dB |
| --- | ---: | ---: | ---: |
| 共享库原编码 | 598902 | 25125 | 3.48 |
| 仅提高至 80 kbps 目标，仍保留语音输入高通（对照） | 1563395 | 66878 | 3.37 |
| 80 kbps 目标，关闭重复的语音输入高通（交付） | 1573564 | 67319 | 9.89 |

`VoiceHiFiDsp` 已有两级去直流与低频处理；SDK 默认语音高通另有 80–150 Hz 调节。本表只比较编码器，不把输入先调成不同音色。测试信号为谐波、扫频与噪声，首秒搜索 0–1200 采样点延迟，对 [1,11) 秒计算参考能量与误差能量比，不拟合增益。只代表本次合成样本，不是歌曲听感分数。另一段 44.1 kHz、12 s 样本交付版实测 62.789 kbps，静音为 4.796 kbps。码率不固定。

验证 14 种输入采样率、非整帧补齐、输出恰好到限及少一字节拒绝、取消、原库转 PCM/MP3。Android 音轨读取对生成的 MP3 得到 64000 bit/s。未测 32 位执行。

## 资源与验证

- 面板沿用 1 任务、1 活动连接、4 MiB 状态、74 MiB 增强分区、64 MiB PCM、10 MiB 源和成品限制。更高音源先清理残片再回退；不在滚动、搜索或主线程探测文件。平均值在原有解码和逐包校验中累计；窗口只附带短摘要。编码器每次创建单份 SDK 状态，40 ms 输入、20 ms 输出、逐包检查上限，每 50 帧检查取消；异常同样关文件、释放状态。编码失败不静默降级。分区直到清理完才归还。
- `check_project.py` 与 `javap` 核对全局缓存申报 / 上限为 944907400 / 944940168 B，未改配额。这不是 RAM 实测。
- 以下脚本均在 `scripts/` 下，由 python3 执行，返回 0：`NICE_SDK_OUTPUT=$d/sdk check_payment_page_sdk.py`（1161 个生产输入、API102、Compose，`sdk_validation.load_sdk` 收尾核对一致）；`check_voice_8080.py --sdk $d/sdk`（3180、3220，含音源优选与无效内容回退、测量与未知、增强失败拒发、双向启停和清理）；`check_voice_extension.py --sdk $d/sdk/runtime --work $d/extension-work`；`check_forward_profiles.py --sdk $d/sdk/runtime --work $d/forward-work`（两版各 14 套）；`NICE_HOME_SDK=$d/sdk check_home_extension.py`；`check_choice_ui.py`；`check_project.py`；`check_host_admission.py`。宿主、网络和界面行为为离线检查。
- 附加 `check_plugin_services.py` 原命令返回 1：独立编译列表缺 `NiceDialogStyle` 和 `HostBuildProfiles`。本地仅将以上两个本轮 SDK 编译的 class 以额外目录加入该脚本的 `deps`，复跑返回 0，含真实 AacCodec 容器适配检查；未修改默认脚本或略过断言。
- 未运行 Gradle、未构建 APK。待验收：打包/R8、微信加载、真实 QQ 档位、同曲原音与 HiFi、收发两端完整播放及显示、长文件上行、功耗和长期驻留。没有确认其他播放器 HD 规则。
