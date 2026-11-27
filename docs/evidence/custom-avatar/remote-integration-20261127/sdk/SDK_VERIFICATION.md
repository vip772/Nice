# 远端整合后 SDK / Compose 独立验证

## 范围及现场

本子任务只维护本目录的新 runner 与证据，没有修改生产源码、现有验证脚本或暂存状态，没有提交/推送、Gradle/APK、手机操作或 CI 跟踪；头像 JVM、project/restore 和底栏 runtime 由主代理另验，不能由本报告代替。

- 本次 HEAD：`2e3eff4469fbd6c7e9573d01468fdccf720db823`，分支 `dev`。
- 本次 app 构建声明与实际生成 BuildConfig：`1.0.128` / `137`。
- 801 项当前生产 Java/Kotlin：core 99、runtime 463、script-engine 147、app 92。区别于历史本地头像快照的 797 项；本次没有使用旧 sdk-inputs 证明当前源码。
- SDK：`/tmp/nice-android37-sdk/android.jar`；官方 API102：`/tmp/nice-stage2/api102.jar`。
- 固定新产物：`/tmp/nice-avatar-integrated-20261127/sdk`，初始不存在。全量只执行一次，并保留2138个实际 `.class`，见[逐类 SHA256](class-output-sha256.json)。
- [现场回执](execution.json)记录开始时 HEAD、版本、路径及完整数量；[交接复核](handoff-verification.json)于2026-11-27 12:12:23 +08:00再次核对当前输入和全部2138个类一致。

## 执行方式和原守卫

[独立 runner](run_integrated_sdk.py)读取现行生产和现行 `scripts/check_home_bar_ui.py`，仅把其联网 `resolve()` 替换为经过SHA256校验的既有离线依赖锁。适用前提由七份当前构建声明与原锁基线逐字节比较确认，唯一忽略的是 app versionName/versionCode，版本在本次实际重新生成；没有忽略依赖、KGP、Compose、SDK或minSdk声明。

原检查器的55个 AAR Manifest/aar-metadata要求、重复类拒绝、全量 K2/Compose、全部生产Java的javac及实际底栏 `HomeBarContent` 字节码目标守卫完整保留。80个二进制依赖和1份BOM锁见[本次依赖回执](compile/dependencies.json)，55个 AAR 明细见[要求回执](compile/android-requirements.json)。依赖未重新联网解析，不能宣称运行了Gradle依赖仲裁或完整AGP。

命令：

```sh
PYTHONUNBUFFERED=1 python3 \
  docs/evidence/custom-avatar/remote-integration-20261127/sdk/run_integrated_sdk.py
```

- 2026-11-27 12:07:55–12:10:02 +08:00：完整 K2/Compose 退出0，javac退出0，原字节码守卫通过；801项生产输入无漂移、0个重复类。
- 编译分项：[result.json](compile/result.json)；当前生产清单：[inputs.json](compile/inputs.json)；阶段前后核对：[compile-verification.json](compile-verification.json)。
- 完整编译输出和阶段标记：[full-validation.log](full-validation.log)；[外层返回码](full-validation.rc)、[编译返回码](compile.rc)均0。保留现有warning，不宣称零警告。
- 真实全部 argv/classpath（含K2/Javac/Javap及mount外层命令）：[commands.json](commands.json)。启动时同步fsync的命令journal：[commands.jsonl](commands.jsonl)。

## 同次新输出的 Compose mount

编译成功且所有输入无漂移后，runner只运行一次现行原检查器：

```sh
python3 scripts/check_home_bar_compose_mount.py \
  --sdk /tmp/nice-avatar-integrated-20261127/sdk \
  --production-inputs docs/evidence/custom-avatar/remote-integration-20261127/sdk/compile/inputs.json \
  --deps-lock docs/evidence/custom-avatar/remote-integration-20261127/sdk/compile/dependencies.json \
  --work /tmp/nice-avatar-integrated-20261127/compose-mount
```

2026-11-27 12:10:02–12:10:30 +08:00退出0，内部7条命令均0。使用同次SDK和同次生产清单、同一80依赖；原脚本同时校验 AAR 中 classes.jar 与已提取编译依赖逐字节一致。实际 Compose、Lifecycle、Recomposer 和 coroutines 保持原解析库，只有Android平台方法体为明确替身。

已覆盖：

- 原 Compose 默认parent resolver缺少 contentChild 生命周期所有者时的真实失败对照；显式 session parent 在未attached时可解析；20对normal/floating重挂不改变引擎或宿主root tags。
- CREATED/STOPPED暂停frame clock、STARTED恢复；非合作effect的finally实际退出前保留引擎；重复关闭安全、只一次真实完成通知。
- 20轮两个session独立关闭与生命周期变化。
- 重新编译当前生产 renderer 的 close：实际Composition dispose、Lifecycle销毁、ViewModelStore清空、父级移除失败重试及实际effect退出前RenderResources保留。
- 当前生产原生dispatchDraw：20个session，Canvas恢复，递归/失活抑制，一次性错误、peer隔离、不在绘制中同步移除，报告错误及Error传播。

证据：[完整mount输出](compose-mount.log)、[返回码](compose-mount.rc)、[全部内部命令及结果](compose-mount-result.json)、[受影响输入前](compose-mount-inputs-before.json)/[后](compose-mount-inputs-after.json)、[原检查器命令日志](compose-mount-verification.log)。

## 全输入一致性与主代理复用

编译至mount结束，共1368项输入（801生产源码、472脚本/夹具，以及构建声明、实际SDK/API、锁定依赖及runner等）前后SHA256完全相同，生产与脚本文件集合均未变化：

- [全输入before](all-inputs-before.json)和[全输入after](all-inputs-after.json)的文件SHA256均为 `0be18ff59970088596cbf8de30f3047b9558d0b792718310bdde1bcccbf415b6`。
- [总验证回执](verification.json)：compile=0、mount=0、exitCode=0，validForCurrentWorkingTree=true，changedInputs/productionSetChanges/scriptSetChanges均空。
- 可复用manifest：`/tmp/nice-avatar-integrated-20261127/sdk-inputs.json`，包含本次完整core/runtime/script-engine当前709项源哈希，SHA256 `dc486aae4344da7965eaae434584220bea0be8b2f46aba786ec3e97c99b1ce3b`；只在本次全量成功且输入不变后生成，见[复用回执](reuse.json)。

```sh
python3 scripts/check_custom_avatar.py \
  --reuse-sdk /tmp/nice-avatar-integrated-20261127
```

上条头像命令仅交主代理执行，本子任务没有执行，也不把其他人的头像结果算作本次SDK/mount结果。交接时 `git diff --check` 退出0；当前工作区本已有主代理stash合并产生的暂存差异，本子任务没有宣称暂存为空，也没有执行任何git写操作。

## 验收边界

本报告只证明当前工作树源码类型检查、原AAR约束/重复类/字节码守卫，以及明确Android平台替身下真实Compose/coroutines的JVM行为。完整AGP/Lint/R8、Android ManifestMerger、设备ART Hook、真实布局/像素/触摸/系统通知/桌面发布和至少60分钟同条件性能没有在本子任务执行，均须单独验收。过去成功/失败/中断日志保留原样，没有用历史清单或旧编译产物替代当前证据。
