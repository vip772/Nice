# 语音预览：播放时才显示的上下律动

基准 `dev@0268d8fb4a524dc0a25d27495f32e8973413183e`。用户已确认该基准的语音预览实机验收成功；本次是样式调整，保留 Nice 1.0.139（148）。

## 实现范围

- 仅 `VoicePlaybackPanel.kt` 有生产代码改动。长按预览与轻点接管仍用同一面板，原 `ForwardVoicePlayer.playing` 决定是否创建律动。未播放、暂停（包括拖动）或结束均不创建波形绘制项或占位；正常进度、时间、倍速、保存与转发维持原状。
- 参考 `HomeMusicPaintedView.drawMirroredSpectrum` 的固定横坐标、圆头柱和中线镜像伸缩，不改首页卡片。语音继续使用已验收的 PCM 振幅包络和位置时钟，在相邻采样间插值；横轴不映射播放时刻，19 根柱只改变高度。真实静音不做假动画，不复用首页所需的 `Visualizer`、录音权限或共享状态。
- 律动的帧时钟随播放分支销毁，播放时拖动则直接读取选定位置并暂停该时钟；绘制期间不轮询 `MediaPlayer`。未改变解码任务、队列、文件读取、宿主 Hook、配置、协议或预算；固定柱形系数只有一份，不缓存逐帧结果。

## 验证

- `NICE_SDK_OUTPUT=$WORK/sdk python3 -u scripts/check_payment_page_sdk.py`：退出 0，1066 项当前生产源码完成 SDK/API102/Compose 编译，验证期间输入未变。
- JDK 17 `python3 scripts/check_voice_extension.py --sdk $WORK/sdk/runtime --work $WORK/voice`：退出 0。静态验证绘制只在播放分支、横坐标固定、上下镜像且保留其他控件；生产代码与 JVM 替身验证静音、振幅插值、单点输入、起播／暂停／拖动／播完、倍速、收藏试听及转发关联。不是微信 UI 实机测试。
- `git diff --check`：通过；未改首页、解码或任何宿主配置／预算源码。日志与 Git 回执存 `/storage/emulated/0/1-Nice备份/voice-beat-20261211/`。

## 验收边界

本轮只需用原语音核对打开／播放／暂停／拖动／播完：停止播放即隐藏，播放时柱条不左右移动。微信中的真实视觉/触控、Android/R8 及实机流畅度待验收；前版的媒体解码验证不记为本轮像素验收。未运行 Gradle 或构建 APK、未操作微信、未追踪 CI。
