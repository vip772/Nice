# 语音悬浮播放 · 原神启动（1.0.139／148）

起点 `dev@2c7dfeee23614fa50ea212b9c4feb81c6a5a12da`。只替换第三张卡片及其绘制，不改默认值、面板层级、播放器、接管目标、协议或权限。原第三项的实机验收不适用于本次替换。

## 生效与兼容

- `VoicePlaybackOptions` 仍用 `ConfigStore.updateAll` 和单选卡片。`floating_dog` 只是历史布尔键，保留类型和 INCLUDE 策略。真值直接映射到 `ballet`；不向只接受 `icon` / `capsule` 的 `floating_style` 写第三枚举。改回普通样式时一并清除第三项选择。上一提交和更早版本分别见[同键往返](upgrade.json)与[新增键往返](legacy.json)。格式 3，未扩展最低兼容基线。
- 配置通知 → `HostRuntime.refresh` / `FeatureRegistry.apply` → `RuntimeFeatures` → `VoicePreviewFeature` → `VoicePreviewRuntime.configure`。预览、接管、悬浮三开，账户可用、安装成功，音频准备完成且交接修订有效才显示。3180、3220 的主进程、宿主加载器、长按与轻点调用及共享关系均[沿用既有实现](../voice-floating-20261224/REVIEW.md)。不新增 Hook。
- `FloatingVoiceHost` 接收原播放器的 `FLOAT_STATE`，按回传速度判定播放／暂停。右上 ×、左下按钮、人物中部、拖动与无障碍关闭沿用本次会话。窗口迁移复用一次加载的角色；失效视图先停帧并释放引用。切样式、关闭、离开微信、音频结束或出错按既有控制器处理。

## 素材与预算

- 从用户提供并确认预览的角色图层烘焙 `app/src/main/assets/nice/voice/ballet.nvb`，不含海报、星空、文字和预览录屏。NVB1 为大端：四字节标识，七组 32 位长度和透明 PNG（飘带、后腿、前腿、右臂、左臂、主体、闭眼主体），130 组眨眼标记与六层有符号 16 位坐标对，单位 1/128 dp。网格顺序和尺寸见 `FloatingVoiceBallet`。卡片只读第一姿态，运行时 104×130 dp，每 40 ms 一个目标姿态，5.2 秒循环。绘制使用六次 `drawBitmapMesh`，暂停回第零帧；不逐帧解码，不持有整帧序列。
- 模块资源流优先，资源不可见时从 API102 的模块 APK 读同一路径。预览所属 `FeatureContext.submit` 在后台限一次加载，设置卡片使用原有 Nice 进程的 IO 协程。图层未就绪或解码失败时保留可操作图标。加载不捕获 Activity，旧请求不能改动播放器，当前样式和会话仍有效才展示。任务实际退出和 UI 清理纳入原有退出判断。播放且可见时最多挂一个延迟帧，暂停、切样式、卸载和退役撤销。
- 7 张纹理按 4 B/像素共 1,045,068 B，987 顶点 × 2 × 4 B × 130 = 1,026,480 B；另有 96 KiB 复用读取缓冲、数组对象及解码余量。预览方原 48 MiB 播放／目录申报不压缩，增加 3 MiB 至 51 MiB，缓存条目仍为 1。加载可能与下一次音频任务交叠，预览任务槽 1 → 2；接管仍 48 MiB / 1 槽。两者各 2 修改、7 通用、5 owned、1 能力，线程数不变。全局声明 941,761,672 → 944,907,400 B；公式上限 941,794,440 → 944,940,168 B，余量仍 32 KiB。总任务槽 152 → 153，硬上限 2048 不变。均为准入权重，不代表实际 RAM、解码器或 GPU 占用。

## 工作树验证

以下最终检查退出码均为 0。首次双档检查发现旧夹具仍断言两个入口均 48 MiB；根据独立预算改为预览 51、接管 48、转发／合并 24 MiB 精确断言后重跑。

```sh
NICE_SDK_OUTPUT="$W/sdk" python3 -B scripts/check_payment_page_sdk.py
python3 -B scripts/check_voice_8080.py --sdk "$W/sdk"
python3 -B scripts/check_project.py
NICE_VOICE_BALLET_COMPAT_REPORT="$W/upgrade.json" NICE_VOICE_DOG_COMPAT_REPORT="$W/legacy.json" python3 -B scripts/check_payment_restore_runtime.py
python3 -B scripts/check_voice_extension.py --sdk "$W/sdk/runtime" --work "$W/forward"
python3 -B scripts/check_host_admission.py
python3 -B scripts/check_choice_ui.py
git diff --check
```

SDK/API102/Compose 共 1160 个输入，双档专项 237 个输入。两档各 26 轮长按／轻点交接。测试读取实际资源，覆盖 130 个姿态、首尾、静止、截断、非 UI 解码、快速切换合并与迟到结果、窗口迁移、暂停停帧、拖动／关闭、失效与异常。配置和备份两组各 8 项。额外用实际分区做 20 轮双入口同时到限、超 1 拒绝与释放检查。离线以 312×390 三角网格重绘 130 帧，与确认预览按 alpha > 127 比较轮廓，平均交并比约 99.4%，不是 Android 像素或帧率验收。

未运行 Gradle、未构建 APK。Android/R8、真实模块资源读取、ART、Binder、声音、深浅色显示和拖动触摸待实机；切换前后台、反复启停及同条件长时间内存、GC、帧耗时待测。
