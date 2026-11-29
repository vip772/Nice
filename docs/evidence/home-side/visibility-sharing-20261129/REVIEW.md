# 首页侧屏／四页沉浸：可见性 Hook 冲突修复

日期：2026-11-29。状态：源码修复与允许的本地验证完成；实机验收待进行。本地验证阶段按要求仅保留工作区；用户随后明确授权统一提交推送并自行实机验证，覆盖此前限制。实际提交与推送结果以交付时的 Git 核验为准，不提前宣告成功。

## 基准与证据边界

- 仓库 `/root/Nice`，分支 `dev`，HEAD `12aacac73c25a484965e83ab7393e3b8b2246477`；任务开始时工作区干净。应用版本保持 `1.0.135 (144)`。
- 用户上传的 `Nice-logs.txt` 在中断前已完整读取：64 行中有 61 条 `feature.lifecycle.home_side_panel: ModificationTargetConflict`。日志直接证明侧屏安装遭遇目标冲突，不是单凭开关推断安装成功。
- 原日志没有给出被占用方法、占用者或 APK 版本。当前源码检查与真实管理器负对照定位到下述确定冲突；不据此宣称已排除设备上的任意脚本插件或其他独立问题。临时附件在中断后已移除，未把用户原始日志另存仓库。
- 有效负对照：修改生产代码前，编译真实当前 core、RuntimeServices、SharedHomeSurfaceTargets、SharedChatBindings，再运行新回归；编译退出 0，运行退出 1，出现 `monet_color=ENABLED`、`home_side_panel=FAILED` 与 `ModificationTargetConflict`，见 [before.log](before.log)。初次尝试使用过旧 SDK 缓存导致的缺类不计为源码失败；有效负对照已纠正依赖，最终另做全量当前源码 SDK 编译。

## 确定冲突链

1. `HomeSidePanelRuntime.install()` 通过 `FeatureContext.modify` 安装 `View.setVisibility(int)`，用于保护已取得所有权的首页副标题。
2. `BackgroundBeautyRuntime.installWechatVerifiedPaths()` 通过 `ImmersiveHooks` → `exclusiveModification` 安装同一平台方法，处理已识别的动态背景等原生视图。侧屏与沉浸此前已共用 `home_surface_sharing`。
3. `MonetServices.installWalletKeyboardVisibilityObservations()` 通过 `FeatureContext.after` 观察同一方法，捕获表情／加号／支付键盘后代真正变为可见的事件。
4. 修复前，莫奈不在该目标的成功观察共享合同中；它落入通用 SharedHooks 观察路径。ModificationTargets 正确地拒绝同一 Executable 被通用观察与修改分区分别占用。莫奈先安装时，侧屏／沉浸会失败；反序安装会阻止莫奈观察。这是可复现的接入冲突，不应取消管理器独占检查。
5. 四页沉浸使用同一目标，存在同类源码冲突；用户本次日志仅直接记录了侧屏失败，不能把沉浸实机失败的全部原因视为已经逐项采证。

## 实际修复及协作语义

生产代码仅修改：

- `runtime/src/main/java/com/nice/mm/runtime/SharedHomeSurfaceTargets.java`：拆分成功观察资格与原有修改资格。仅增加 `monet_color` 对精确平台可见性方法的成功观察接入；不准入它的 modify／exclusiveModification，不准入会话 getView 或其他目标。
- `runtime/src/main/java/com/nice/mm/runtime/RuntimeServices.java`：专用共享注册器接收上述成功观察；观察路由复用现有 after 包装，原有修改入口继续使用原合同。

目标：微信 3180 主进程 `com.tencent.mm`；Android 框架实际 `android.view.View` Class 对象（平台加载器），公开实例 `setVisibility(int):void`。按反射 Executable 身份管理，不使用方法名字串冒充加载器／签名校验。

固定顺序保留为侧屏外层 → 沉浸 → 莫奈成功观察包装 → 宿主；宿主成功后才通知莫奈。两修改方所写的最终参数对观察方可见，宿主至多执行一次；观察接口不能修改参数或重复调用宿主。宿主异常保持原对象且不通知成功观察。没有更改通用修改白名单或吞掉冲突。

侧屏仅管理已登记副标题，沉浸仅修改其已验证原生背景路径；莫奈原有主线程／代际／写入深度及有界弱面板归属检查保留，不会因此接管侧屏状态。各方仍按自己的会话、订阅和预算关闭，最后一个所有者才卸载物理目标；失败卸载保留计费，后续控制事件重试。未增加线程、队列、缓存、轮询、延时重刷或高频日志。

## 依赖与资源审查

- 专用适配器所有直接消费者均覆盖：侧屏、四页沉浸、首页扩展、首页文字颜色，以及本次接入的莫奈成功观察。会话 getView 合同保持原状，并验证莫奈不被接入该目标。
- 关联检查覆盖副标题共享、沉浸与消息详情的触摸链、聊天观察、莫奈背景／图片 setter 成功观察及悬浮标题栏／输入框背景所有权交接。没有更改配置、备份、数据库、账户或页面业务状态。
- 所有预算定义保持不变。`home_surface_sharing` 仍最多 3 个物理目标；新增成功观察复用其中的可见性目标，不增加目标总数。同开此目标为 1 个物理 Hook、各方各 1 个通用句柄；莫奈继续支付其已有 1 个 after 订阅额度。
- 侧屏缓存声明 8 MiB，沉浸 40 MiB，莫奈 4 MiB，均未改变。当前全功能缓存声明总额 535396352 字节、准入上限 640679936 字节；这是声明边界，不是设备 RAM 或内存收益测量。

## 验证结果

| 检查 | 结果与证据 |
| --- | --- |
| 新可见性回归，修改前／后 | 修改前编译 0／运行 1；修改后编译和运行均 0，见 before.log、after.log |
| `NICE_CHAT_WORK=/tmp/nice-home-visibility-20261129/full python3 scripts/check_immersive_first_chat.py` | 退出 0；当前全部 core/runtime/script Java/Kotlin SDK/API102 编译、沉浸实际安装／图片恢复／首聊、消息触摸共享及悬浮所有权回归，见 integration.log |
| `HomeExtensionChecks`，使用上述同次编译产物 | 退出 0；实际侧屏安装与 20 轮关闭重开、首页扩展与相关消费者安装图及失败恢复，见 home-regression.log |
| `HomeSurfaceSharingChecks`，最终夹具重编译后单独运行 | 退出 0；三方可见性六种启用顺序、正逆关闭顺序各 20 轮（240 轮）、宿主执行／异常、失败卸载计费重试、容量拒绝、未审查接口拒绝，以及首页文字颜色在内的绑定消费者，见 home-surface-final.log |
| `python3 scripts/check_monet_tab_sharing.py --work /tmp/nice-home-visibility-20261129/full` | 退出 0；真实管理器背景／图片／标签成功观察与关闭／安装失败回归，见 monet-sharing.log |
| `python3 scripts/check_project.py` | 退出 0；资源／配置／备份／生命周期、完整莫奈 JVM 回归、共享副标题及架构检查，见 project.log |

新回归已挂入既有 `HomeSurfaceSharingChecks.run()`，由首页扩展检查链自动执行。最终补充首页文字颜色合同后，仅重编相关夹具并重跑专项；生产源码未再更改。763 项 SDK 编译输入最终复核无漂移，见 sdk-input-sha256.json。汇总见 [results.json](results.json)。

## 交付与未验证边界

本轮四项源码交付清单：①现场与日志、②精确冲突修复、③允许的当前源码验证、④审查证据与本地交付。四项完成不等于设备验收完成。

- 源码状态：确定的接入冲突已修复，本地检查通过；用户已授权统一提交推送，实机仍待验收。
- 授权提交前的历史状态为未暂存、未提交、未推送，基准 HEAD 不变；该状态不是提交后的 Git 结果。原始受影响文件备份位于 `/storage/emulated/0/1-Nice备份/home-visibility-conflict-20261129/`。
- 没有运行 Gradle、构建 APK、操作微信或追踪 CI。未重新逆向宿主 DEX；本次变化是已存在的 AOSP 方法接入，不改变宿主私有方法定位。
- 实机验收仍待进行：新代码安装后，侧屏首显及抽屉、四页背景与后台返回、莫奈同开／分别关闭，以及表情／加号／支付键盘显色。没有在真实微信进程验证完整三方渲染，不宣称像素或 ART 已通过。
- Android/R8、实际帧耗时、长期内存与流畅度未测，不承诺零掉帧或内存收益；也不把当前源码中已修复的确定冲突当作所有可能设备故障已排除。
