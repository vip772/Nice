# 1.0.63 首页侧屏／四页沉浸修复

本轮基准：Nice dev `728d216bff4d24b4b021331070fa09e82a9f71e7`，本地与实际origin/dev一致、初始工作区干净，diff检查通过。pl/dev仍为`678d1bf887926c077eceacdd17f0989f3bd402dc`，只读。用户反馈1.0.62服务返回后闪退、重启后侧屏须手动切开关、设置快捷无法打开、四页沉浸未生效，要求完整闭环头像光圈。

## 实际证据与修复

1. 附件Nice日志只给出ModificationTargetConflict的观察/修改冲突，不能单凭它判定崩溃。只读系统已有crash buffer进一步确认微信主线程两个独立崩溃栈：
   - 22:59:45：`PanelServices.Companion.of → HomeSidePanelSettings.enabled → HomeSidePanelRuntime.Session.refresh → layoutListener`，活动所有者为空时旧原生布局监听继续执行。
   - 23:10、23:14、23:15、23:16：`ImmersiveExecutor.execute → BackgroundBeautyRuntime.applyForActivity → scheduleRefresh → Choreographer`，旧帧在TaskOwner关闭后提交，RejectedExecutionException未被主线程隔离。
2. 侧屏全部UI设置、卡片、媒体、天气、快捷和头像特效改用构造时持有的本代对象/配置；不再在原生布局或绘制回调调用`PanelServices.of/require`。关闭/失败先使运行代无效，再异步移除监听、恢复宿主、清任务。原生回调与结果应用再次检查同一代状态。挂载Session先登记再执行，部分挂载失败保留可清理对象；冷启/补挂记住LauncherUI，不依赖用户再次开关。
3. 四页沉浸沿用pl源渲染行为，修正Nice适配器对同一Executable只记录一个阶段而丢弃其他阶段的问题。观察/修改按目标与稳定源阶段ID合并；需要从本功能观察提升为修改时，先释放自己的观察租约，再装唯一物理Hook。其他所有者冲突继续拒绝，没有取消RuntimeServices独占规则。成功观察、修改短路、参数、结果、宿主一次及异常原样传播均做实际适配器回归。
4. 新增FeatureContext.successfulObservation为可单独关闭的成功观察租约，仍由真实FeatureResources.after、观察额度与session.lease归属；非本功能资源不可释放。失败安装会使运行时立即失效，旧decor帧和工作队列不再逃逸到微信主线程；清理失败继续保留预算重试。
5. 快捷设置使用本项目SettingsEntry已验证的`com.tencent.mm.plugin.setting.ui.setting_new.MainSettingsUI`，保留旧版回退；服务沿用pl的MallIndexUIv2/MallIndexUI。正常/关闭旧代快捷分别验证。读取系统crash仅取既有记录，未操作用户界面或主动制造崩溃。
6. 头像特效改为完整闭合椭圆光环与闭合电弧轮廓，渐变首尾同色、无三段断弧；持续帧仍受本代、可见与焦点条件控制，保持约30Hz上限。绘制观感待实机。

## 相关链路与边界

直接消费者：侧屏Session/Drawer/设置/媒体/天气/头像，沉浸相位适配器与背景调度；共享成功观察API增加可关闭租约，继续走现有观察管理器。间接关联首页扩展与原11项消费者，共用RuntimeServices额度/观察/目录与回调。后台安装、同目标动态分支、两种启停顺序与失败回滚覆盖；不改红包、支付、转发等业务逻辑。

本轮未放大FeatureBudget、线程数、队列、缓存或全局Hook白名单。源模块稳定ID防止R8合并lambda类型后丢失阶段；重复页面刷新不重复注册同一阶段。页面路由/配置/附件协议保留1.0.62兼容。

## 定向验证

`HomeSideRepairChecks`使用生产适配器/RuntimeServices与明确的Android/宿主JVM替身，覆盖：

- 先观察后修改及反序，40轮启停，宿主一次、短路、异常身份、失败后恢复阶段；每轮唯一物理目标和零残留。
- 观察安装与提升安装分别失败、清理/同配置自动恢复，不依赖手动开关。
- 真实侧屏Session的旧layoutListener在关闭中、active清空和新代开启后触发，不再查全局单例或写新代。
- 真实沉浸scheduleRefresh队列与关闭后的apply/工作提交，验证原崩溃触发条件安全退出。
- 真正设置背景引用后的生产Hook安装分支，弥补旧版仅空图片启停测试；这不声称已验证真实像素解码。
- 设置/服务快捷实际Intent路由和关闭后拒绝。
- 既有首页扩展及11关联消费者121物理目标、80轮组合启停/反向失败，以及配置、媒体、资源核心检查。

最终固定输入、命令返回码和日志见[validation.json](validation.json)。本地SDK/API102/Compose及JVM检查；没有运行Gradle、不构建APK、不轮询CI。

## 交付及实机状态

①定位②修复③允许本地验证④统一中文提交推送依次推进。③须最终检查全0、输入前后哈希一致；④须实际origin/dev同提交且工作区干净。Git凭据以真实提交为准。1.0.62两功能不能登记为验收成功；本轮1.0.63服务往返稳定性、重启恢复、设置打开、四页真实背景与闭合光圈均待统一实机验收。Android/R8、真实ART生命周期与性能/至少60分钟内存趋势未测，不补记为通过。