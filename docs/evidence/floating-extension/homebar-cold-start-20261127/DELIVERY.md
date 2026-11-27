# Nice 1.0.127（136）冷启动底栏交付

## 源码与验证
- 清单①源码／现场核查、②安装优先级与 STARTED 恢复修正和回归、③最终允许检查已完成；④统一中文提交推送以真实 Git 回执闭环，不以本文预填为成功证明。
- 8/8 本地检查退出 0；1,366 项输入无漂移，790 项生产源码完成 SDK/API102/Compose 编译。夹具初始化修正后复核全部生产哈希并复用该成功 SDK，其他检查重新执行；详见 [验证记录](validation.json) 与 [SDK复用凭据](sdk-input-reuse.json)。
- 新增真实注册／apply 顺序20轮、已附着／未附着 STARTED 恢复40轮；三个旧路径负向对照均编译成功并按预期失败。既有80轮底栏／沉浸组件共存、失败回滚、容量拒绝、双窗口隔离及关闭重试通过。Android／宿主／renderer 有明确替身，不是 ART 或像素验收。
- 只调整运行时底栏安装优先级、已有层级恢复时机；不改功能目录、其他安装器、Hook 目标、配置、图形渲染实现或资源预算。18修改／23通用／3转交／2能力／0任务／34条／136MiB，全局权重上限366MiB保持，非设备RAM测量。

## 未定位／待验收
- 现有日志不能唯一证明用户观察的一两秒完全由这两个源码等待点造成，未给出量化提速或零帧原生回退保证。
- 两次 `RejectedExecutionException` 仍未定位；没有完整可归因调用栈，不认定图形预算不足，不扩大额度、不称其已修复。
- 用户确认1.0.126“闪烁已修复”单独保留。本版冷启动首显／时延、四页导航、玻璃与滚动、前后台和关闭恢复待用户验收；Android/R8、ART、至少60分钟同条件内存／GC／帧耗时未验证。
- 不运行Gradle、不本地构建APK、不操作微信、不跟踪CI。开启底栏后重启仍有启动／绘制异常风险；复现先关闭功能并保留新版日志，不清空聊天数据。

## 文件
- `app/build.gradle.kts`
- `runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java`
- `runtime/src/main/java/com/nice/mm/runtime/host/homebar/HomeBarOwner.kt`
- `scripts/check_home_bar_runtime.py`
- `scripts/fixtures/home_bar/HomeBarRuntimeChecks.java`
- `scripts/fixtures/home_bar/platform.py`
- `scripts/fixtures/home_bar_compose_mount/ParentContextChecks.java`
- `scripts/fixtures/home_bar_compose_mount/platform.py`

以及 `README.md`、`AGENTS.md`、`docs/FLOATING_HOME_BAR.md` 和本证据目录。APK、mapping、设备日志、反编译产物、密钥不进入仓库。

## 原始证据与 Git
- [审查](REVIEW.md)、[预算](budget.json)、[旧路径对照](baseline-source.json)、[检查摘录](validation-summary.log)、[输入前](inputs-before.json)／[输入后](inputs-after.json)。
- 完整原始检查日志、初轮失败、备份归档与 Git 回执保存在 `/storage/emulated/0/1-Nice备份/homebar-cold-start-20261127/`。
- 提交前联网查询远端 dev 为基线 `c759ae33403e591e7eeed9a3e6f8f922a58fb3a0`；最终提交、推送与远端核对另以该目录的 `git-delivery.json` 为准。此处不预填尚未生成的哈希。
