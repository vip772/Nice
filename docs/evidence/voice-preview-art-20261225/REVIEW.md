# 悬浮人物：模块路径不可用时读取 Nice 自身素材

基线 `dev@ca5ba9ea`，开始时工作区干净，版本仍为 1.0.139（148）。[语音扩展](../../VOICE_EXTENSION.md)沿用[既有悬浮交接和人物资源](../voice-ballet-20261225/REVIEW.md)。3180、3220 主进程的预览、接管及悬浮开关、账号条件、安装器、Hook 共享顺序和播放器归属不变。

## 证据与实现

在 JVM 夹具中从类路径移除 `app/src/main`，模拟类加载器不提供资源流。旧代码在模块 ZIP 路径失效时返回 1，`NoSuchFileException` 后人物没有就绪。这能复现一个明确的加载缺口，但没有微信现场调用栈证明它是用户只看到图标的唯一原因。

`VoicePreviewRuntime.requestArt` 沿用预览方的单次在途后台任务。`readArt` 首选类资源，然后从 `feature.moduleApkPath()` 打开 APK 中的 `assets/nice/voice/ballet.nvb`。获取路径或打开 ZIP 遇到 I/O、权限、状态异常或 `UnsupportedOperationException`，以及 ZIP 中缺条目时，重新检查功能和样式，再通过 `createPackageContext("com.nice.mm", 0)` 读取 `nice/voice/ballet.nvb`。只读模块资源，不加载其代码，不读取微信的同名资源。

所有来源仍由 `FloatingVoiceBallet.read` 校验；内容解码错误不当作路径失效重试。资源流和 ZIP 在使用后关闭。全部不可用时保留能控制播放的普通图标，沿用原错误上报和退出清理，不后台轮询。没有新增常驻 Context、位图副本、任务槽、线程或订阅。预览仍为 51 MiB（含人物 3 MiB）/ 2 槽，接管仍为 48 MiB / 1 槽。全局缓存申报和编译、项目检查见[同轮回执](../voice-silk-repeat-tail-20261225/REVIEW.md)。

## 双档回归与边界

`python3 -B scripts/check_voice_8080.py --sdk "$SDK"` 返回 0。3180、3220 分别运行原类资源用例和隔离的 `FloatingVoiceChecks`。后者使用真实 NVB 文件、模拟 Android 资源接口和宿主：

1. ZIP 可读时不打开包资源。保持 ZIP 可读，让模块路径 API 抛 `UnsupportedOperationException`，验证只回退一次、人物就绪且可恢复播放。
2. 恢复路径 API 后删除测试 ZIP，验证失效路径也能从 Nice 资源恢复。包名、标志、线程以及素材相对路径均有断言。
3. ZIP 有效但只有无关条目时，断言恰好使用一次 Nice 包资源，人物就绪且可播放。随后在 ZIP 正确路径写入只有前三个字节的 NVB，保持 Nice 包资源可读，断言收到一次 `EOFException`、包资源打开次数不变，图标仍可启动播放。这样可区分找不到素材与找到损坏素材。
4. 删除 ZIP 且包资源也缺失时，断言一次 `NoSuchFileException`、普通图标可启动播放、没有循环重试。缺失和损坏两条路径关闭后均移除视图、释放播放器。原有截断资源拒绝、暂停交接、手势、前台切换及过期修订测试保留。

未做 Android/R8 或微信进程内显示验收。更新模块并确认微信加载新版后，在两档中分别开启预览、接管、悬浮并选人物样式；检查从播放器交接、人物显示、轻点播放与暂停、拖动、切换页面和关闭释放。设备上模块包资源可见性及至少 60 分钟的内存、GC、帧耗时仍待确认。
