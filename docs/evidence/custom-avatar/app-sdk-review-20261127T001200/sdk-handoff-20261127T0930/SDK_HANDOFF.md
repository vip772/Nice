# SDK 编译子任务交接

## 本次结论

2026-11-27 09:25:04 至 09:28:52（Asia/Shanghai）的现有全量编译已完整退出 **0**。本接续代理发现编译正在运行后只监督该进程，**未启动重复全量编译**；09:33 的独立只读核验也退出 **0**。没有修改生产源码、暂存、提交、推送，没有运行 Gradle／APK 或操作手机。

- 全部 **797 个生产 Java/Kotlin 源码**进入真实 K2/Compose 编译，随后全部生产 Java 执行 javac；两阶段返回码均 **0**。
- 原始 checker 的 **55 个 AAR 元数据/Manifest 要求检查、0 重复类检查、真实底栏字节码入口检查**均保留并通过。已编译 renderer 调用自己的 HomeBarContent，没有 ComposeView.Content 调用。
- 生产源码集合及内容未变；包括构建声明、SDK、API102、依赖、compiler/checker 在内 **894 项输入前后无漂移**。
- 保留输出中实际存在 **2135 个 .class**，已逐个保存哈希；头像页面、SettingsModel、头像运行时/安装器、配置媒体、core 设置及底栏关键类均存在。

## 命令、返回码和证据

现有编译实际入口（由前一个代理启动，本代理没有重复执行）：

```sh
PYTHONUNBUFFERED=1 python3 docs/evidence/custom-avatar/app-sdk-review-20261127T001200/foreground_compile_20261127T0925.py
```

其内部原始 `check_home_bar_ui.main()` 使用已下载且逐文件 SHA256 验证的 Maven lock，只将网络 resolver 替换为该 lock；保留原有 K2/Compose 全参数、`-Xmx1024m`、`javac --release 17`、AAR 元数据、重复类及编译后目标守卫。

- [完整编译器/javac/字节码命令](../foreground-20261127T0925/commands.json)（精确 argv，不省略）。
- [完整日志](../foreground-20261127T0925.log)、[最终 rc=0](../foreground-20261127T0925.rc)。
- [原 checker 分阶段结果](../foreground-20261127T0925/result.json)、[原输入无漂移复核](../foreground-20261127T0925/verification.json)。
- [80 项 binary dependency lock，另含 BOM](../foreground-20261127T0925/dependencies.json)、[55 AAR 要求结果](../foreground-20261127T0925/android-requirements.json)、[字节码目标证据](../foreground-20261127T0925/content-target.txt)。

本代理独立核验命令：

```sh
python3 docs/evidence/custom-avatar/app-sdk-review-20261127T001200/verify_sdk_handoff.py
```

- [核验脚本](../verify_sdk_handoff.py)、[日志](../sdk-handoff-20261127T0930.log)、[rc=0](../sdk-handoff-20261127T0930.rc)、[本轮核验结果](result.json)。
- [797 源码前清单](797-sources-before.json)与[后清单](797-sources-after.json)，规范排序 JSON 的 SHA256 均为 `6f4625de8695488058601d67782f56499753f8db55ab22adcfd2132932644ee8`。
- 原 894 项[前清单](../foreground-20261127T0925/all-inputs-before.json)与[后清单](../foreground-20261127T0925/all-inputs-after.json)文件 SHA256 均为 `0d1fb3abc5999341542d90256d74f3da7a9d3dc589326f0fb9ea627a00446e86`。
- [2135 个编译产物哈希](compiled-classes.json)。

## 提供给头像专项的复用接口

- 工作目录：`/tmp/nice-avatar-app-sdk-20261127T0925`。
- SDK class 输出：`/tmp/nice-avatar-app-sdk-20261127T0925/sdk`。
- [709 项 runtime/core/script-engine 源码复用 manifest](</tmp/nice-avatar-app-sdk-20261127T0925/sdk-inputs.json>)，SHA256 为 `1d5a6102c8de1abeedfc22a7d59132f2e3a77a97d7856653c8c49ff771a2d9d1`，另有[仓库内只读副本](sdk-inputs-copy.json)。
- 平台依赖：[Android 37.0 SDK](</tmp/nice-android37-sdk/android.jar>)，SHA256 `bf1b4387cc7ca94fc6ef684f040d9d16fbf16248e181819f020736ea2053f177`；[官方 libxposed API102](</tmp/nice-stage2/api102.jar>)，SHA256 `a515dd7a53cd7a47c05e101dff77d61acb3091a97b20a885b9ea3494412db985`。
- 全部编译依赖及精确 compiler/javac classpath 在[原复用说明](../foreground-20261127T0925/reuse.json)和[精确命令](../foreground-20261127T0925/commands.json)，不能将这些结果描述成旧 Android36 classpath 编译。

可由主代理执行（本子任务不代运行头像业务回归）：

```sh
python3 scripts/check_custom_avatar.py --reuse-sdk /tmp/nice-avatar-app-sdk-20261127T0925
```

该 checker 自己的 fixture-time classpath 与全量编译期依赖不同，需保留其显式替身边界。当前 manifest 已与其预期的源码域/格式严格核对；后续若生产源码变化，必须依该 checker 的输入漂移门禁处理，不得硬改 manifest 伪装同源。

## 历史失败保留与边界

旧页面 checker 的真实依赖解析失败、SDK 预检失败，以及 00:23/07:00 无 rc、无完整 class 产物的中断记录均保留。本次没有把缺失结果记为成功，也没有推断 OOM 等未经证实的根因。监督用 pidfd 等待作业在会话延续后工具 job ID 已失效；本次完成判断依据原编译脚本产生的真实 rc、分阶段结果、结束日志、输入清单及实际产物，而非等待任务本身。

这里只完成源码级真实 SDK/API102/Compose+javac 与原守卫验证。**AGP/Lint、Android Debug/R8 Release、ART 原生 Hook、真实绘制/触摸/通知送达及长期性能仍待独立验收**；本报告不替代主代理的头像专项、配置恢复、共存、资源预算和最终交付审查。
