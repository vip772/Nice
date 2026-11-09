# pl 能力对照与 Nice 接入顺序

本轮只读参考：/root/pl dev 678d1bf887926c077eceacdd17f0989f3bd402dc。Nice 起点 8c2c844（1.0.7/16）。这是底层能力盘点与功能族映射，不是 pl 每个功能的迁移验收。

## 1. 注入及 Hook

pl 的现代入口 `app/src/modern/java/t/mma/Api102ModuleEntry.java` 在 `onPackageReady` 连接 `ModernXposedRuntime` 后调用 ModuleEntry。现代构建仍以 API102 为后端，de.robv 命名类是其源码兼容封装；另有 legacy 构建依赖 API82。Nice 应保持原生 API102，不迁移兼容层或 API82。

`ModuleEntry.java` 将主进程、appbrand 子进程和 push 特例分开；在 TinkerApplication.onBaseContextAttached 前后安装特定早期 Hook，Application.onCreate 后初始化完整服务。resolveHostClassLoader 优先上下文/线程上的 Tinker ClassLoader。Nice 当前 NiceEntry/HostRuntime 主要面向主进程的两个功能，后续需按功能声明早期加载阶段、宿主加载器和子进程能力，避免把主进程全部功能装进子进程。

所需公共能力：实例/静态方法拦截、参数与结果修改、宿主异常原样传播、原生调用最多一次、共享成功观察、线程局部作用域、独立订阅关闭、安装失败回滚。构造器或原生方法调用等额外能力必须在实际功能使用前按官方 API102 契约补齐，不应假设当前适配器已覆盖。

## 2. DEX：定位、缓存与加载是三件事

pl `dexkit/DexFinder.java`、SettingsDexFinder.java 及功能内部查询通过 DexKit 定位混淆成员；`hooks/core/DexKitQueryApi.kt` 使用字符串锚点等匹配并在查询区间内转换为 Class/Member/稳定描述符，避免 native Data 逃逸。DexMethodCache.kt 在当前 ClassLoader 重新解析方法/构造器描述符。

`WeChatVersionApi.build` 的缓存键包括包、版本、客户端版本、Tinker ID、补丁目录、APK 修改时间、加载器指纹。Nice 目前的固定 8.0.78/3180 描述符可保留为已验证快速路径，但要覆盖 pl 范围，应补有界 DexKit 服务、唯一候选及签名校验、版本/补丁失效、缓存优先与异步扫描、分阶段安装和有限重试。扫描不能进入滚动或逐条消息回调。

`DexInstallScheduler.kt` 提供 bridge-ready/dex-ready/warmup-ready 阶段及共享串行查询门。`DexKitBridgeManager.java` 提供 generation/lease/query 计数与关闭机制；但 ModuleEntry 明确没有启用空闲回收，因为仍有原始 bridge 持有者。Nice 接入时应采用自身资源所有权，不能把 pl 的回收能力描述为已全部闭环。

pl 创建 bridge 的实际路径是 `DexKitBridge.create(apkPath)` 并设置查询线程数2。优先使用 Tinker 加载器不等于该调用已经扫描所有运行时补丁 DEX。Nice 应显式核对实际 APK、split 与补丁来源，并用运行时加载器复核候选。

不需要往微信安装或替换某几个 classesN.dex。宿主 base.apk 的全部 classes*.dex 是定位输入；编号会随版本变化，classes8/classes11 仅是本次版本的证据。模块自带 DEX、宿主 DEX、动态插件 DEX 应分别管理。

## 3. 宿主 API 与功能族映射

依据 `hooks/core/FeatureRegistry.kt` 真实注册目录、`hooks/api/core/WechatApiFeature.java` 初始化及 `WeChatApis.java` 门面：

| 功能族 | 所需宿主能力 | Nice 当前边界 |
| --- | --- | --- |
| 防撤回、多选撤回、消息编辑、引用、特殊消息、安全消息 | 消息标识、消息存储/解析、入库/更新事件、撤回 scene、媒体清理、原生系统提示 | 防撤回专用适配及提示已接入，通用消息服务未形成 |
| 艾特、自动回复/转发、定时、关键词通知 | 消息观察、群成员/账号/联系人、发送、网络 scene 分发、通知与有界任务 | 艾特专用发送/成员/提示适配，非完整公共 API |
| 会话分组/分析、群备注、实名尾字、资料编辑、僵尸检测 | 会话/联系人/群聊 API、账号切换、数据库观察与网络结果 | 未形成通用服务 |
| 首页、头像、昵称、底栏、聊天工具条、气泡和颜色 | Activity/聊天页生命周期、列表绑定、弱 UI 引用、资源与图片加载、触摸及复用恢复 | FeatureUi 和两个徽标组件，不等于完整 UI 注入平台 |
| 图片原图、表情、视频、语音、音频转换 | 媒体路径/下载任务、Mars CDN、播放/转码、媒体权限 | 当前仅提示和标记相关适配；Silk 等需单独接入 |
| 红包/转账/钱包 | 转账/验证用户 API、网络调度、结果观察与去重 | 未接入；必须独立实机验证 |
| 朋友圈、快捷发布、修改展示 | SNS 查询/发布/渲染、媒体与权限 | 未接入 |
| 定位、平板、热更新、小程序广告/基础库 | 早期注入、设备/定位 API、明确 appbrand 进程及加载器 | 主进程框架不足以覆盖 |
| 脚本插件、Agent 逆向、模块生成 | 插件 DEX 加载、宿主 API 暴露、反编译/Smali、资源编辑、打包签名 | 需独立平台；不能直接绕过 FeatureContext |

公共门面应逐域提供 capability/availability，而不是初始化任一可选 API 失败就令全部功能不可用。数据库游标、网络订阅、CDN任务、图片缓存及账号状态都必须有归属和清理边界。

## 4. 库和 native 的使用边界

- 基础：libxposed API102；DexKit 2.0.1 及对应 native 库用于通用定位；反射可用 JDK 实现，不强制依赖 KavaRef。
- 动态宿主 UI 类：pl SettingsInjector 使用 DexMaker ProxyBuilder，Nice 已依赖 DexMaker，但现有用途不能代表全部动态代理路径已完成。
- 插件：ScriptPluginRuntime 使用 DexClassLoader；需独立插件代际、预算和释放设计。
- 语音转换：pl media/AudioTransformBridge 引用 SilkCodec/AacCodec，自带 arm64-v8a、armeabi-v7a 的 libsilk_codec.so；按对应功能接入。
- 诊断：libhchat_crash.so 属于 native 崩溃桥，不是所有 Hook 的前置依赖。
- 逆向/生成工具：jadx、smali-baksmali、dalvik-dx、AndroidArsc、apksig、BouncyCastle 按 Agent/Monet 功能使用，不应全部加入常驻宿主初始化。
- FastKV、OkHttp、fastjson2 和 Compose/Miuix 是存储、网络、解析、UI 选择；Nice 应优先复用统一配置及独立设置进程，不能为了功能等价复制 pl UI 依赖。

## 5. 推荐实施顺序和门槛

1. 闭环现有防撤回及双功能共存：API102普通路径放行、共享 Hook、真实安装状态、资源预算；收发和撤回实机验收。
2. 宿主运行时身份及分阶段加载：Tinker/进程/版本/加载器、缓存失效。
3. 有界 DEX 定位服务：缓存、单一候选校验、调度、native lease、失败与关闭。
4. 公共宿主域 API：先消息/账号/数据库/群聊/事件，再网络、UI、媒体、SNS与支付，逐域回归。
5. 按真实功能依赖逐项迁移；每项追踪入口→定位→宿主调用→状态→关闭→备份；普通宿主行为与多功能组合均需验证。
6. 最后接入脚本、逆向和模块生成平台及其按需工具库。

能力盘点已形成；全功能逐入口迁移、Android/R8 构建以及新版实机/60分钟性能验收未完成。当前不得报告达到 pl 全功能或整体完成。

## 本次公共基础落地
Nice 1.0.9（18）新增公共反射、能力租约、有界DexKit服务、只读目录域和事件通道，实际接入艾特与防撤回反射，详见 [HOST_FOUNDATION](HOST_FOUNDATION.md)。上述历史“当前边界”以新文档为补充；其他域仍未实现，不等于PL全量底层已就绪。
