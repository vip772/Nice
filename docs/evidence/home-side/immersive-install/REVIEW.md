> 最新交付授权：用户确认手机仍为1.0.63，并明确要求“把修改先提交推送，我验证一下”。据此本轮统一提交推送1.0.64（73）；下文“不提交、不推送”、基准HEAD及暂存区状态保留为上一轮本地修复快照，当前范围与凭据见[交付记录](DELIVERY.md)。新版实机仍待验收。

# 四页沉浸安装失败：1.0.64（73）本地修复

本轮基准为 Nice/dev `ada63c1c6e51a0311b6550a4303f4b5ec21eb448`。开始时工作区干净，`git diff --check` 通过；联网 `ls-remote` 确认本地 HEAD 与 GitHub dev 一致。参考 pl/dev 为 `678d1bf887926c077eceacdd17f0989f3bd402dc`，全程只读。本轮用户明确要求完成后不提交、不推送，优先于历史交付约定；修改、回归和证据全部留在本地工作区。

## 根因与证据

用户截图为 Nice 1.0.63、微信 8.0.78（3180），状态“部分功能异常”。附件最新六条错误集中在 `BackgroundBeautyRuntime.install`。该位置为经优化 APK 的模块位置，不能直接把行号60解释成当前 Kotlin 第60行。

真实源码链为配置 → HostRuntime → FeatureRegistry/Controller → ImmersiveFeature → ImmersiveServices → BackgroundBeautyRuntime。初次选择任一背景后，会安装活动生命周期、四页/任务栏、原生背景、聊天区域等观察和修改。`FeatureDefinitions` 当时只为该功能申报64个 `afterTargets`。`RuntimeServices.after` 在安装前从该功能独有的 `afterSubscriptions` 分区扣费，超限按既有隔离规则拒绝，不能借用其他功能额度。

从保留的3180 DEX提取直接相关类和祖先共82项声明、完整方法描述符及DEX SHA256，以此构造明确的JVM宿主方法体替身。它比旧的少量宿主类替身覆盖更完整，包括任务栏控制器 `com.tencent.mm.plugin.taskbar.ui.b0` 构造、通讯录 `getLayoutView`、聊天返回/动画等分支。完整声明回归的初次安装已需要68个成功观察租约，未计未来动态列表追加；因此旧64上限必定不足。68是本地声明驱动回归的实际用量，并非真实设备所有Android/ART路径的精确测量值。

未修改基准的SDK编译产物，在相同声明/平台替身下实际进入FAILED，错误为 `IllegalStateException: Background installation aborted`，见 [before-unmodified.log](before-unmodified.log)。对照实验只提高该功能 `afterTargets` 即可安装成功；最终回归同时保留旧64分区，要求其仍然因额度拒绝而失败，确认没有绕过资源管理。

原始错误之所以没显示在用户日志里，是旧 `hookOnce` 先 invalidate/abortInstallation，随后才调用依赖活动状态的 report；异常被丢弃，函数返回false，安装末尾的 alive 检查再抛出笼统异常。这是实际源码可复核的错误隐藏链，已随本次修复处理。

## 与 pl 及首页侧边栏的关系

pl 中 `BackgroundBeautyFeature` 本就由 `hooks/core/FeatureRegistry.kt` 独立注册，ID为 `background_beauty`。侧边栏 `HomeSidePanelDrawer` 的“主题”按钮实际调用 `showFeature(..., "background_beauty")`，并非渲染器的必要安装前置。Nice 的独立配置、图片存储引用、四页识别、聊天进入/退出、活动补挂和资源清理路径均存在。当前证据支持的根因是移植到Nice资源框架时的额度申报不足，而非遗漏侧边栏开关依赖。

历史 `ModificationTargetConflict` 记录与1.0.62阶段冲突分开看待。当前精确允许的 `View.setVisibility(int)` 和原生会话 `getView` 共享规则继续使用，未扩大共享白名单或取消独占。本次复现中即使侧边栏默认关闭，旧64额度仍会安装失败。

## 修复范围

- 仅将四页沉浸 `afterTargets` 从64调整到96，为初装68项及动态列表追加留有固定余量；modifyingTargets=64、handles=160、ownedHandles=8、线程/任务与位图缓存限额保持原声明。额度是按需租约上限，不是新增96个Hook或预分配图片内存。
- 安装错误在代际失效之前报告，初始安装线程把原异常交回生命周期框架，避免尾部通用异常覆盖失败原因。安装线程引用在finally清空，不长期保留。
- 运行中的动态列表Hook失败仍只失效、回滚和报告，不向UI线程抛异常；用实际生产hookOnce注入安装拒绝验证回收及同配置恢复。
- 版本递增为1.0.64（73）以区分现有失败包。未修改UI、图片/透明度设置协议、其他业务功能或pl源码。

## 验证与兼容边界

最终可重复命令、返回码、固定输入SHA256见 [validation.json](validation.json) 和 [input-sha256.json](input-sha256.json)。`check_immersive_install.py` 每次重新执行生产SDK/API102编译及首页关联回归，不以已有输出目录替代输入新鲜度核验。

- 旧64额度拒绝、原始异常保留、失败后资源归零。
- 侧边栏关闭、五槽有背景引用时完整生产安装20轮启停，初装68/96观察租约；检查真实任务栏构造与通讯录根入口均被安装，关闭后无Hook/活动监听残留。附件流在平台替身明确返回null，不宣称已解码真实图片。
- 沉浸与侧边栏可见性/首页扩展原生会话绑定两个精确共享目标：两种开启/关闭顺序、80轮循环和动态绑定；完整侧屏Session、首页扩展及11关联消费者原回归同时执行，覆盖121个物理目标和80轮整图重开。专用共享测试只声称验证这些真实所有权/Hook路径，不代表实际侧屏像素绘制。
- 原生安装拒绝、同配置恢复及动态追加失败安全返回；原有观察提升、宿主至多一次、异常身份和旧代回调专项继续通过。
- 项目纯Java/静态、配置备份、资源框架回归和侧屏/沉浸源码合同；差异空白检查。

未运行Gradle，未做本地APK或Android/R8构建，未操作微信UI、开关、安装或重启。只读查看系统已有crash与LSPosed记录不计新版实机验证。真实ART Hook、图片像素、四页切换/聊天往返、模块健康恢复和长期内存/流畅度均待新版统一实机验收，不能用本地通过率替代。

本轮清单：①定位与源码对照、②精准修复、③允许本地验证与说明；三项全部具备实际证据后计3/3。实机验收0/1；按用户要求没有第④提交推送步骤，HEAD保持基准，暂存区为空。


最终登记：四组命令全部返回0；998个生产/验证输入在最终检查前后及交付核对时SHA256一致。①②③本地源码清单3/3，真实设备验收0/1。HEAD与origin/dev仍为ada63c1，暂存区为空；全部改动留在工作区，未提交、未推送。
