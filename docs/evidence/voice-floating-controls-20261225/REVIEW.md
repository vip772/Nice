# 语音悬浮控件：人物点按与独立图标描边

基线 `dev@9d190dd0`，保持 1.0.139（148）。用户已验收上版「原神启动」；本次交互和图标尚未实机验收。不新增样式，不改动画资源。

## 行为与隔离

- [悬浮播放的准入与资源归属](../voice-ballet-20261225/REVIEW.md)不变。3180 / 3220 均沿用语音预览、轻点接管、悬浮开关及原播放器交接，不改安装、配置、备份、权限或协议。
- `FloatingVoiceBallet` 的静态卡片和播放／暂停姿态只画六层人物与右上 ×。`FloatingVoiceView` 优先判定关闭；按下时按最后绘制姿态的可见网格顶点判断，给手脚留 7 个设计单位的触摸容差。按下后不因人物移动丢失轻点；拖动、多指、取消与关闭仍相互排斥。没有左下角固定热区。
- `performClick → FLOAT_TOGGLE → FloatingVoiceSession → ForwardVoicePlayer.toggle` 使用原播放器的 pause/start，不调用 seek 或重新装载。暂停静止回到第一舞姿，语音保留进度和倍速。
- `FloatingVoiceIcon.kt` 使用同一组固定色圆面绘制暗边、偏移高光、内切边和下投影，中心保留主题色。`VoicePlaybackOptions` 设置卡片复用绘制；运行时仅 `ICON` 使用，胶囊与人物加载时的临时图标不套用。

## 资源

预览 51 MiB / 2 任务槽、接管 48 MiB / 1 任务槽不变；无新增 Hook、任务、解码、帧调度或缓存条目。仅运行时在既有后台读取阶段采样六层共 987 个网格顶点，复用原姿态坐标，仅保留可见顶点的下标（整数数据最多 3,948 B；最大单层暂存 483 个整数），随原角色释放。纹理与姿态原始数据合计 2,071,548 B，含原 96 KiB 读取缓冲和新增下标仍在原 3 MiB 素材申报内。静态卡片不采样，触摸与逐帧绘制不读像素。图标复用画笔，无每帧渐变、模糊或离屏层。申报不是内存实测。

## 工作树验证

以下命令退出码均为 0，`W` 为此次新建的独立工作目录：

```sh
NICE_SDK_OUTPUT="$W/sdk" python3 -B scripts/check_payment_page_sdk.py
python3 -B scripts/check_voice_8080.py --sdk "$W/sdk"
python3 -B scripts/check_voice_extension.py --sdk "$W/sdk/runtime" --work "$W/extension-work"
python3 -B scripts/check_project.py
python3 -B scripts/check_choice_ui.py
python3 -B scripts/check_host_admission.py
git diff --check
```

SDK/API102/Compose 1,161 份输入与编译记录一致，覆盖本轮四个生产文件。双档各 26 轮交接，覆盖 130 个姿态、暂停与续播进度（1,100 / 1,630 ms）、1.5 倍速、旧热区、脚部点击、拖动、关闭、切样式、加载回退、窗口迁移及释放。JVM 以素材 PNG 读取透明度，Canvas 只记录调用；Android、媒体与宿主为替身。未运行 Gradle，未构建 APK，Android/R8、ART 音频进度、手指触感、深浅色像素及长期性能待实机验证。
