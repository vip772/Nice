# 本地验证与交付

用户最新授权为“全部完成后核对远端提交推送”，与资料页实名缓存修复统一交付；当前授权与Git凭据见[统一交付](../scan-profile-publish-20261205/DELIVERY.md)。以下验证时的HEAD、暂存区和不提交状态均为发布前历史快照，不构成当前限制。


本轮本地开发清单 4/4：现场/来源/实际目标、源码/页面/配置接入、允许的定向验证、证据与备份已完成。实机两条识别路径验收为 0/2；本地完成不表示 Android/R8、ART、实际扫码或长期性能已通过。

基准为 Nice dev `60d7e084e620b38127dabd8a803bac61a9be9de4`。准确 HEAD 以本目录下述最终 Git 核验及固定备份 `FINAL-STATUS.txt` 为准。来源 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 保持干净、只读。版本号保持 1.0.139（148），用户授权为不暂存、不提交、不推送。

本地使用 JDK17（`PATH=/usr/lib/jvm/java-17-openjdk-arm64/bin:$PATH`），以下均基于当前工作树。全量 SDK/API102/Compose 编译共 966 个生产输入，编译期间 `changed_inputs=[]`，之后生产源码无修改。运行时专项重新编译当前核心、真实资源/Hook 管理器、扫码和筛子猜拳安装器与相关宿主适配器；宿主对象、DEX 后端、原生分发及 IPC 边界使用明确替身。

| 命令 | 最终返回码 | 证据/验证范围 |
| --- | ---: | --- |
| `python3 scripts/check_project.py` | 0 | 配置/备份/迁移、核心生命周期、资源、守卫及项目现有专项；新增扫码设置和精确多目标 DEX 检查 |
| `python3 scripts/check_feature_bindings.py` | 0 | 53 个真实定义/真实绑定一致，默认关闭、缺少及多余绑定拒绝，预算总量 |
| `NICE_SDK_OUTPUT=/tmp/nice-fake-scan-20261205/sdk python3 scripts/check_payment_page_sdk.py` | 0 | 966 个输入，完整 core/runtime/app/script-engine Java/Kotlin 与 Compose 页面/路由 |
| `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 0 | 全部 525 个 core/runtime Java 和 325 个 Kotlin，API102 类型和原生分发替身行为 |
| `python3 scripts/check_host_runtime_status.py` | 0 | 宿主状态、设置与生命周期 |
| `python3 scripts/check_balance_coexistence.py` | 0 | 既有余额与关联消费者联合回归 |
| `python3 scripts/check_plugin_script.py` | 0 | 脚本配置和解释器专项 |
| `python3 scripts/check_plugin_services.py` | 0（单独重跑） | 原生/隔离脚本服务生命周期、真实解释器、失败和资源边界；IPC 为替身 |
| `python3 scripts/check_fake_scan_camera.py --sdk-classes /tmp/nice-fake-scan-20261205/sdk` | 0 | 2932 条断言；规则、方法合同、资源、异常、失败与 80 次共存启停 |
| `git diff --check` | 0 | 最终工作树差异格式，暂存区为空 |

新增精确 DEX 检查覆盖查询模式身份、跨 source 去重、两种参数合同、返回类型过滤、缓存命中、唯一接口歧义拒绝、缓存恰好到限/超限、超过16个原生候选拒绝、空结果负缓存、工作线程及关闭竞争。原有唯一查询、快速路径、结构合同与失败回归仍运行。多结果按描述符个数计费，未增加共享域 128 格上限。

扫码运行时 2932 条断言覆盖：

- 3180 完整 16 参数签名和来源 15 参数分支、Activity 子类、所有有效候选及无效合同过滤；两组映射、其他场景不变、Number 转换、其余参数身份不变。
- 宿主只执行一次、结果/异常身份透传；无关配置不重装，关闭释放，旧代回调不再修改。
- 16 个目标/17 句柄刚好到限；第1至第16个 Hook 安装故障均完整回滚并可恢复；目标/通用句柄/转交/能力租约四种独立拒绝后资源归还。
- 无有效签名失败释放；卸载失败保留计费、旧债阻止重装、重试清理后重开。
- 与真实筛子猜拳安装器强制 DEX 备用路径共存，开启和关闭顺序各两种、每组合20次，共80次；两者真实业务回调均执行，关闭任一方保留另一方 Hook/租约。

失败记录保留在固定备份的 `validation-logs.zip`：第一次前台项目检查受终端60秒时限中断，后台完整执行通过；扫码专项前两轮分别为夹具闭合括号、Android Application/Activity 替身合同未补齐，补齐平台替身并保留 SDK 编译后的非执行 UI 边界后通过，未改生产逻辑或削弱业务断言；首轮插件服务在 HostScriptChecks 的30秒时限处超时，单独执行原命令返回0，未调整时限或修改插件代码。另有后台启动脚本的引号错误和分页器退出处理，属于工具执行问题，未作为产品验证结果。

所有完整验证日志、原始失败日志、SDK `validation.json` 及最终结果回执保存在 `/storage/emulated/0/1-Nice备份/fake-scan-camera-20261205/validation-logs.zip`；源码与全部未提交修改保存在同目录 `working-tree.zip`，真实目标分析摘录保存在 `source-analysis.zip`。临时编译文件仍在 `/tmp/nice-fake-scan-20261205/`，未写入仓库。

最终 Git 状态：分支 dev，HEAD 保持 `60d7e084e620b38127dabd8a803bac61a9be9de4`，仅本轮22个文件修改/新增，暂存区为空；没有执行 add/commit/push。来源 HEAD 和干净状态已再次核对。范围与完整持有依据见 [审查](REVIEW.md)，用户入口见 [功能说明](../../FAKE_SCAN_CAMERA.md)。

实机待验收：在正式构建可用后，由用户操作微信，先关闭对照，再单开「模拟相机扫码」分别执行相册识别二维码、长按识别二维码，核对两条路径的来源与原生处理结果；关闭后恢复原来源，再与常用功能同开及反复启停，确认扫码之外行为未受影响。此过程会跳转到二维码原生结果页面，应使用自有测试二维码。Nice 页面显示/触控、ART 原生安装/卸载、Android/R8 及同条件至少60分钟内存、GC、CPU和帧耗时未执行。本轮未运行 Gradle、未构建 APK、未操作手机/微信、未追踪或下载 CI 产物。
