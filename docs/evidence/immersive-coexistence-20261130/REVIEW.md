# 四页沉浸与首页文字颜色／悬浮底栏共存修复审查

## 任务现场与范围

- 用户目标：核实四页沉浸与首页文字颜色、首页悬浮底栏相关 Hook／磨砂资源的共存冲突，基于源码修复并完成允许的本地验证，版本号保持不变，之后统一提交推送。
- 仓库：`/root/Nice`，分支 `dev`。修复前现场 HEAD 与 `origin/dev` 均为 `430ec57cffbc5dbd38ed9bb4fde958863f4857ad`；未提交变更均保留。
- 版本：`versionName=1.0.135`，`versionCode=144`，本轮未修改。
- 宿主目标：微信 8.0.78／3180，`com.tencent.mm` 主进程，libxposed API 102。目标方法及 DEX/JADX/Smali 核验摘要见 [host-targets.txt](host-targets.txt)。
- 授权与边界：用户授权全部完成后统一提交推送。遵守不运行 Gradle、不构建 APK、不操作手机／微信、不主动追踪 CI。

## 已证实缺陷及修复

1. **首页文字颜色与四页沉浸在通讯录／偏好绑定目标上管理冲突。** 用户提供的日志有 `ModificationTargetConflict @ RuntimeServices$ModificationTargets.observe`。源码核实首页文字颜色将通讯录类 `e.getView(int, View, ViewGroup):View`、偏好类 `g0.getView(int, View, ViewGroup):View` 作为独占修改目标；沉浸运行时则会对相关绑定做受管理成功观察。原 `SharedHomeSurfaceTargets` 未声明这两条精确共享合同。DEXSQL/JADX/Smali 核实两个目标在指定 3180 中确为具体实例方法。
   - 修复：只允许 `home_text_color` 在这两条精确 `getView` 契约上修改，及 `four_page_immersive` 对其进行成功观察。未扩大到任意 `getView`、类／包通配或通用冲突白名单；宿主仍只执行一次，原参数、返回值、异常语义保持。
   - `home_surface_sharing` 适配器容量／分区由 3 调至 5，以匹配受审的精确目标集合。首页文字颜色独占修改预算由 7 调至 5，因为两个绑定目标改由共享适配器承载；其余句柄、缓存、after 目标和功能能力未削减。

2. **底栏磨砂跨窗口迁移可能形成第三个 NativeFrost owner。** 原底栏在每个 `WindowSession` 创建独立 owner；同一原生 `FrostedContentView` 在窗口迁移期间可能同时由两个窗口会话及沉浸功能持有，触发 `Native frost owner capacity exceeded`。旧实现负对照重现此异常，见 [negative-old-frost-owner.log](negative-old-frost-owner.log)。
   - 修复：底栏 frost owner 改为 `HomeBarOwner` 功能级唯一 owner；窗口会话仍各自保留 View 引用和恢复责任，只有没有其他窗口继续持有该 View 时才释放功能 claim。没有扩大 `NativeFrostHandoff` 的原生 View 上限或每 View 两 owner 上限。

## 预算与资源影响

| 项目 | 原值 | 新值 | 理由／边界 |
| --- | ---: | ---: | --- |
| `home_surface_sharing` 运行时适配器容量 | 3 | 5 | 覆盖已核实的可见性、既有首页绑定及通讯录／偏好精确绑定消费者；不是通用 Hook 放行 |
| `home_surface_sharing` 资源分区 | 3 | 5 | 与运行时容量保持一致 |
| 首页文字颜色独占修改目标预算 | 7 | 5 | 两个绑定修改目标移入共享适配器；其他字段未改 |
| NativeFrost 每 View owner 上限 | 2 | 2 | 未扩大；跨窗口归属由功能级 owner 合并解决 |
| NativeFrost View 容量 | 32 | 32 | 未改 |

`check_project.py` 报告的全项目准入声明为：modifyingTargets=432、handles=1125、ownedHandles=447、observations=32、taskSlots=72、cacheEntries=21863、cacheBytes=535396352、capabilityLeases=52、afterTargets=231、scopedTargets=4。它们是资源准入账本，不是微信 RAM、GC、CPU 或帧耗时实测；全局上限未因本次修复放大。

## 本地验证证据

所有检查针对当前工作树；SDK 输入清单的 843 个生产源码文件已与工作树逐项 SHA-256 核对，0 个缺失／漂移。清单见 [sdk-inputs.json](sdk-inputs.json)，编译结果见 [sdk-result.json](sdk-result.json)。

| 验证 | 结果 | 证据 |
| --- | --- | --- |
| 两个旧实现负对照：Hook 合同冲突与第三 frost owner | 均按预期失败；分别出现 `ModificationTargetConflict` 与 `Native frost owner capacity exceeded` | [negative-old-hook-contract.log](negative-old-hook-contract.log)、[negative-old-frost-owner.log](negative-old-frost-owner.log) |
| 沉浸／底栏安装器与跨窗口磨砂迁移、两种顺序、失败恢复、清理重试及资源归零 | 通过，退出码 0；包含共享/ownership 行为回归，JVM 平台替身边界明确 | [homebar-final.log](homebar-final.log)、[immersive-final.log](immersive-final.log) |
| 首页文字颜色与通讯录／偏好绑定、沉浸成功观察、启闭顺序和重开回归 | 通过，退出码 0；Peer immersive 回调在相应夹具中为显式替身 | [home-text-color-final.log](home-text-color-final.log)、[coexistence-final.log](coexistence-final.log) |
| Android SDK/API102/Kotlin/Compose 定向编译及重复类检查 | Java/Kotlin 退出码 0；843 个生产源码输入，0 个重复类；没有 Gradle/APK 构建 | [sdk-api102-compose.log](sdk-api102-compose.log) |
| 项目配置／功能绑定／预算／资源守卫等检查 | 通过，退出码 0 | [project-final.log](project-final.log) |
| 底栏回归输入哈希 | 已保留 | [homebar-inputs.json](homebar-inputs.json) |

注意：本地 JVM／平台替身回归只证明相应源码行为与资源状态，不证明 Android ART、真实 Window/View 行为、实际像素或设备性能。

## 尚未完成的设备验收与交付边界

- 本轮修复消除了两处可复现的源码管理冲突，但**不能唯一归因用户日志涉及的全部设备异常**，也不能据此宣称 Monet 配色异常、返回设置后四页背景消失或其他视觉问题都已解决。
- 未运行 Android/R8 完整构建；未验证原生 ART／隐藏访问、微信真实窗口与触摸、四页实际背景和液态玻璃颜色；未测量至少 60 分钟同条件帧耗时、CPU、GC、内存趋势或反复启停。
- 以上设备边界必须由用户使用含本轮修复的新包实机验收；提交／推送不等于实机通过。
- 最终提交与远端状态以本轮实际 Git 核验为准；版本保持 `1.0.135`／`144`。
