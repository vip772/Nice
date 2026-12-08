# 朋友圈卡片间歇显示修复复核

## 范围与现场

- 仓库：`/root/Nice`，分支 `dev`；修复起始 HEAD 与 `origin/dev` 均为 `64901d7c9ffcaeb7bdbbfcde19f0552e82443e58`，起始工作区干净。
- 版本保持 1.0.139（148）。功能仍为 `sns_card`，只处理微信 8.0.78／3180 主进程 Improve 主时间线。
- 用户反馈：卡片按条目和滚动状态间歇显示，深色模式效果不完整；授权完成修复后统一提交推送。
- 图片附件由用户随消息提供；本轮没有读取附件文件路径。

## 已证实的源码缺陷与修复

原 `SnsCardRuntime.decorate()` 在 `SnsCardSource.edges()` 因位置无效、列表数据与 holder 条目身份暂时不同步而返回负值时，立即调用 `releaseRow()`。这会移除本功能的 outline、overlay、attach/layout 监听与恢复责任。现有可见重放只由绑定、列表提交、恢复/重挂等事件触发；列表布局监听只在列表尺寸变化时重放，因此暂时无效状态可能使同一行失去后续恢复入口。微信 3180 原生绑定和回收路径已通过本机 APK 的 DexSQL／Smali 与历史 JADX 上下文核对，但本轮没有进程内采集证明用户每次故障都命中了该分支。

当前实现区分可恢复的条目身份暂态与确知的非目标条目：

- 非朋友圈条目仍立即释放本功能状态。
- 朋友圈条目的位置／对象身份暂时无效时，先恢复原生 outline 与 clip、隐藏本功能边框和阴影，同时保留有界 `RowState`、tag、监听器和清理责任。
- 绑定、列表重挂或行重挂发现暂态时，使用现有单键 `KeyedCallbacks` 合并一次可见重放；若行仍处于挂起状态，后续实际行 bounds 变化会重新校验位置和对象身份。重放本身不重复排队，避免轮询或无限重试。
- 身份恢复后复用同一行状态重新安装视觉对象；禁用或清理时仍走原有完整恢复路径。

这项修复针对源码中已确认的“无效瞬态会丢失恢复责任”缺陷。实际微信故障是否全部由该路径造成，仍需设备证据确认。

## 深色模式与影响范围

深色边缘玻璃渐变实现未改。新增回归覆盖深色行在身份暂态中隐藏并在稳定布局后恢复，同时确认深色渐变仍存在。夹具不渲染 Android 像素，因此深色模式的真实颜色完整度、裁剪和设备表现尚未验收，也没有唯一归因。

未改 Hook 目标或同目标所有者：`y0.h(vv5.s0,vv5.c,int,int,boolean,java.util.List):void`、`y0.l(vv5.s0):void`、共享成功后置 `h2.q(zs3.s1):void` 与 `Activity.onResume():void`。宿主调用次数、返回值与异常语义未改变；防撤回和首页卡片关联回归覆盖通过。

未改配置、备份格式、共享绘制 `ListCardVisuals`、线程／Hook／任务容量或 `FeatureBudget`。从当前 `FeatureDefinitions` 与 `FeatureResourcePlan` 运行核算为 66 个定义；缓存权重 779862016／779894784 B，余量 32768 B，缓存条数 22466，独占修改目标 529，通用句柄 1337，转交句柄 502，after 订阅 249。以上是准入声明，不是 RAM 实测；本次增量预算为 0。

## 验证

所有下列检查均针对当前工作树。完整命令与日志另存于 `/storage/emulated/0/1-Nice备份/sns-card-repair-20261208/`，摘要见同目录 `results.json`。

| 检查 | 结果 | 边界 |
| --- | --- | --- |
| `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH NICE_SDK_OUTPUT=/tmp/nice-sns-card-final-sdk-20261208 python3 scripts/check_payment_page_sdk.py` | 退出 0；1027 个生产输入、API102／Compose SDK 编译通过，无输入漂移 | 不运行 Gradle，不构建 APK，不做 R8 或设备验收 |
| `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_sns_card.py --sdk-classes /tmp/nice-sns-card-final-sdk-20261208 --work /tmp/nice-sns-card-final-regression-20261208` | 退出 0；朋友圈 1589 项断言、真实防撤回安装器组合 179 项断言通过 | Android 与微信方法体为明确替身；不证明 ART、像素或真实 Hook |
| `PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH python3 scripts/check_project.py` | 退出 0 | 全项目 JDK/静态/行为检查；不代替 Android/R8 与实机验收 |
| `git diff --check` | 退出 0 | 当前工作树格式检查 |

附带记录：同一全项目检查曾用 `javac 21.0.11` 运行并在无关的 `check_entry_visibility.py` 夹具中因 `-Xlint:all -Werror` 将 `Handler` 构造器的 `[this-escape]` 警告升级为错误；失败文件未修改。本机 JDK 17 完整重跑退出 0。保留失败和通过两份日志，避免将环境差异隐藏为通过。

## 待验收及交付

- 源码中确认的恢复责任缺陷已修复；仅凭静态源码与 JVM 夹具，尚不能唯一证明设备上每次间歇显示均由该路径引起。
- 本轮没有微信进程内诊断、Android/R8 构建、ART Hook 或真实屏幕像素采证。朋友圈卡片的实机验收为 0/1；需要用户在安装本次版本后检查滚动稳定性和深色模式。
- 没有进行至少 60 分钟同条件内存、GC、CPU、帧耗时及多功能实测，不作性能收益或无掉帧承诺。
- 配置和存储未变更，版本降级往返不适用于本次代码范围。
- 用户授权本修复完成后统一中文提交推送；最终提交与远端 `origin/dev` 核验结果记录在用户固定备份目录中的 `git-delivery.json`，仓库代码以本文件所在提交为准。
