# 四页沉浸与快捷引用复读运行时修复审查

## 基准与范围

- 仓库：`vip772/Nice`，分支 `dev`。
- 代码基准：`653ab9970d72310141050c0789da536ca9e47671`（Nice 1.0.64 / 73）。
- 参考仓库：`/root/pl`，固定只读提交 `678d1bf887926c077eceacdd17f0989f3bd402dc`。
- 交付版本：Nice 1.0.65 / versionCode 74。
- 宿主合同：微信 8.0.78 / 3180，主进程 `com.tencent.mm`，API102。

## 根因与实际状态

用户已确认 1.0.64 背景开始显示，但反馈换图、冷启动和显示稳定性仍失败。只读设备包信息确认已安装 1.0.64（73）；运行状态中 `four_page_immersive=ENABLED`、`swipe_quote=FAILED`，本次新增错误为 `ModificationTargetConflict`。这将沉浸运行问题与复读安装失败分开定位，不把安装成功登记为真实显示验收。

1. 四页沉浸的 `FeatureRegistry.sameInstallation` 将图片和透明度变化视为完整安装变化。每次换图都会销毁当前 `BackgroundBeautyRuntime`，重新竞争 Hook、清理页面状态并重新解码。偏好适配器原先也是静态快照，监听注册为空实现；原地刷新链未接通，无法像 pl 一样持续刷新当前渲染器。
2. 沉浸运行时原先只保存 Activity，没有把实际 `Application.ActivityLifecycleCallbacks.onActivityResumed/onActivityDestroyed` 转发给渲染器；冷启动已经有 LauncherUI 时，bootstrap 又会提前结束，导致首次进入错过补挂。
3. 图片任务完成时若目标页面已经变化，原回调直接返回，未安排当前 slot 刷新。取消只作用于内层 FutureTask，外层受管任务仍占队列；连续换图时缺少过期缓存修剪。
4. `swipe_quote` 的聊天进入/退出及 ChatFooter 附着/脱离使用独占修改 Hook，而沉浸和侧屏对相同聊天生命周期使用成功观察。RuntimeServices 因此报告 `ModificationTargetConflict`，复读安装失败，模块显示“部分功能异常”。

对照固定 pl 源码的 `BackgroundBeautyFeature.kt`、`BackgroundBeautyStore.kt`，其配置变化通知现有渲染器，图片任务与 revision/page 校验配合刷新；该功能本身独立注册，侧屏只是设置入口。Nice 继续复用其四页识别、背景对齐、透明化及聊天区域业务，修复配置与生命周期适配，保留原生 API102 框架。

冷启动还核实到三个聊天 DEX 查询原先没有快速路径，会阻塞安装控制线程。最终使用已核实的 3180 `a1()V`、`c1()V` 和 `v2.y0()V` 精确声明；DEX 定位仍在原控制线程串行执行。没有实机毫秒测量，不将此优化记为首屏加速实测收益。

## 修复

- `FeatureRegistry` 对四页沉浸只按 enable 判断是否需要重装；所有图片、透明度和其他沉浸设置通过 `ImmersiveServices.configure` 更新同一 owner。偏好采用不可变快照和单调 revision，通知合并到一个主线程刷新任务，相同配置不刷新。
- `BackgroundBeautyRuntime` 接收 resume/destroy，冷启动优先使用 LauncherUI 单例并回退当前 Activity；页面、任务、Drawable、缓存和关闭清理都检查当前 generation。图片任务只在 revision、slot、Activity 和 owner 都仍匹配时回写，slot 已变化时安排当前页面刷新。
- 聊天背景入口使用微信 3180 精确 `Lcom/tencent/mm/ui/chatting/component/v2;->y0()V`，在控制工作线程完成安装；图片读取、大小限制、采样和缓存保持有界，取消任务会同步移除外层队列占位。关闭期间晚到资源注册会立即释放，失败清理保留以便重试。
- `SwipeHost.chatEnter/chatExit` 与 `SwipeQuoteRuntime.footerAttached/footerDetached` 改为成功观察；消息绑定、RecyclerView 手势、复读发送和媒体业务修改 Hook 保持原有独占/共享语义。swipe 的 `afterTargets` 从 0 增至 4，仅为新增的四个成功观察声明额度。

## 目标与兼容结论

| 功能 | 目标 | 阶段 | 结论 |
| --- | --- | --- | --- |
| 四页沉浸 | `ChattingUIFragment.a1()V` / `c1()V` | after | 与侧屏、复读成功观察共存 |
| 四页沉浸 | `chatting.component.v2.y0()V` | after | 3180 精确快速路径，独立背景绑定 |
| 快捷引用复读 | `ChattingUIFragment.a1()V` / `c1()V` | after | 与沉浸、侧屏共用一个宿主观察 |
| 快捷引用复读 | `ChatFooter.onAttachedToWindow()V` / `onDetachedFromWindow()V` | after | 与沉浸聊天生命周期观察共存 |
| 快捷引用复读 | 消息绑定、RecyclerView 手势、发送完成 | 原有业务 Hook | 保留原复读逻辑和媒体回归 |

所有目标仍通过 `FeatureContext` 和受审查的观察/修改管理器登记。所有者按宿主 ClassLoader 下的实际 Executable 身份共享成功观察；原方法抛错时不通知，模块回调异常隔离，宿主至多执行一次。未扩大任意修改 Hook 的共享白名单。关闭一个功能只释放自己的订阅和资源；失败或迟到回调不能改写其他功能状态。

资源边界保持：沉浸 1 工作线程、最多 8 执行/排队任务、8 条/40MiB 计费位图缓存、输入流 32MiB 上限和约 200 万像素采样目标；复读仍最多 2 受管任务和 8 条/4MiB 缓存，成功观察声明增加到 4。缓存移除只释放缓存所有权，不回收正在显示的 bitmap。相关直接消费者包括侧屏、首页扩展、复读、消息详情、艾特、防撤回及原有转发完成共享者；依赖组合均由对应生产安装器回归，未进行无依据的全功能排列组合。

## 验证

最终固定输入见 [input-sha256.json](input-sha256.json)，验证汇总见 [validation.json](validation.json)，微信 3180 聊天合同见 [chat-3180-contracts.json](chat-3180-contracts.json)。最终 6 组命令均返回 0：

- `scripts/check_immersive_install.py`：重新编译生产 core/runtime/script 的 SDK/API102 输入，执行 82 类 3180 声明安装回归，并执行新增运行时套件。
- `scripts/check_swipe_quote.py`：执行完整左划引用、右划文字/图片/视频/语音复读、手势、失败回滚和关联功能共存回归。
- `scripts/check_project.py`、`scripts/check_home_side.py`、`scripts/check_host_runtime_status.py`：项目、侧屏合同和宿主状态恢复检查。
- `git --no-pager diff --check`：通过。

新增运行时套件覆盖：40 次原地图片配置更新、20 次相同配置无操作、实际 Application resume/destroy 转发、沉浸/侧屏/复读 80 轮启停共存、40 次取消任务、PNG 读取/解码/Drawable 挂载、冷启动已有 LauncherUI、20 次换图、旧结果拒绝、加载中切页、四页切换、透明度/移除图片、关闭恢复、关闭后资源注册和首次图片 Hook 失败隔离。

1001 项冻结生产、测试和宿主合同输入 SHA256 前后一致。`pl` 工作区保持干净。未运行 Gradle，未构建 APK，未操作用户微信 UI，未追踪 CI。

## 边界

本地 JVM/SDK/API102 替身验证了生产安装器、配置、生命周期、任务和资源管理逻辑；替身不能证明真实 ART Hook 已加载、微信实际像素合成、首次进入毫秒时延、连续使用后的内存趋势或滚动帧耗时。新版实机安装、重启、四页切换、换图、聊天往返、复读媒体和至少 60 分钟同条件内存、CPU、GC、帧耗时和长期性能仍需验收。
