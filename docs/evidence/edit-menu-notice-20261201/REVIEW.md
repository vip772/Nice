# Nice 1.0.136／145 编辑菜单与群公告续修

基准：`dev@3329e8c97ac96d6ac83ff3ef1d4c1f3751bd2131`，开始时工作区与暂存区干净。用户授权修复输入框长按编辑菜单，完成后中文提交推送，不更新版本；随后报告上一版群公告灰底实机验收失败，要求用 DexSQL、JADX 和 Smali 核实后精准修复。上一版公告结果保持失败，不因本轮本地验证转为成功。

## 原生证据与修改范围

### 文本编辑菜单

微信 8.0.78（3180）的 `au5.s` 与 `ut5.g` 创建选区菜单，均使用 `bon`（`0x7f0e136b`）；`au5.o` 与 `ut5.f` 创建条目时使用 `boo`（`0x7f0e136c`）。`bon` 为无背景的 LinearLayout，菜单内容由 `m8z`（`0x7f0a5bec`）RecyclerView 持有，背景 `fh`（`0x7f08021d`）是黑色、8dp 圆角的 shape。`boo` 的 `jh0`（`0x7f0a48cc`）TextView 使用 `na` 样式的白字与 `?android:selectableItemBackground`。绑定正文、tag 和点击仍由原生 adapter 完成。

已证实源码缺口：父层黑色填充可被既有莫奈背景映射换成浅色，但 `effectiveBackground` 不识别 RippleDrawable，菜单文字的 `mapForView` 因无法确认不透明底色而保留白色。修复仅在精确 `jh0 → m8z RecyclerView` 结构中读取波纹的静态内容，排除 mask 与动态波纹墨迹；继续拒绝未知内容、滤镜和原生 tint，不将不明图片当纯色。背景、文字、色表状态与恢复仍使用原有账本。没有接管文字选择、复制粘贴业务或重新注册点击。

资源中声明的 selectableItemBackground 由设备主题解析；JVM 中的波纹颜色、内容和 mask 为明确的平台样本。本轮静态证据与生产回归证明支持路径中的缺陷，不宣称已采得截图设备的唯一运行时原因。

独立审查指出初稿仅检查 View tint／波纹根 filter，漏查内部静态填充自己的 native tint。ColorDrawable 和 GradientDrawable 的白 base＋黑 tint 两例都在初稿真实失败。最终实现把非空 content 收窄为精确 ColorDrawable／GradientDrawable，并复用 `backgroundColors.nativeColors` 拒绝叶 tint／filter；wrapper、selector 和未知组合不作对比度推断。首次收窄还把 JVM 波纹的空 slot 当作未知内容，导致原 pair 用例失败；随后将空 slot 按无填充跳过，未修改平台层数量或放松 tint 门禁。以上中间失败均保留日志，不记作通过。

### 群公告

原生 `ChatTipsBarGroup` 使用 `s3`，公告转换器 `js5.i` 使用 `xr`。卡片内部 `hyi` 不属于公告行根 `bkd`；原生展开／收起方法会重新写入 `a07` 灰底。上一版只为公告行调用公告表面适配，浅色模式下对 `hyi` 仍调用仅深色生效的 `applyDarkSurface`，因此漏掉实际底层。旧 `xq` 还具有带 `b75` 填充的固定内层横行，需要与外壳分别处理。

四页沉浸已有 `source-39` 在原生 `c/d` 成功后清理提示条背景，因此上述静态遗漏不能直接证明“沉浸同开仍灰”的唯一设备原因。修复与验证记录必须区分单独悬浮路径、透明交接路径和未采得的设备绘制事实。

本轮将精确含公告行的 `hyi` 与公告表面同步，并在 `xq` 的固定图标／正文／箭头结构成立时同步独立中性填充；透明时仅清确切一像素中性分隔线。已缓存公告使用原有动画回调检查 logical background 身份，只有原生背景确实换掉时才恢复样式；非动画刷新沿用现有布局事件，没有增加逐帧扫描或轮询。

独立审查核对了 `c/d` 的 Smali、沉浸 `source-39` 与 `setTransparentSurface`。Header 持有的样式为 GradientDrawable，沉浸 marker 也不是 ColorDrawable；因此已核证的 `setBackgroundColor` 不会在本轮 applied 实例上原地改色，背景身份门禁适用于这条真实路径。公告行仅弱引用于已有 outline，仍要求 tracker 活跃、group 身份和 row 的当前 recycler 父子关系成立。分隔线通过已有 mutation ledger 比较归还，关闭不覆盖原生后写。

## 生命周期、资源与共存

配置 → HostRuntime.refresh → FeatureRegistry.apply → 原有 MonetFeature／悬浮标题安装器的链路保持。目标仍是微信3180主进程、宿主 Application ClassLoader。没有新增配置、功能、Hook、线程或任务；没有修改通用共享白名单或前景保护资格。

- 莫奈沿用31修改、26成功观察、60通用句柄、3 owned、1任务、4MiB账本，2048弱视图、16窗口、32绘制／退休根、384可见候选及4096遍历上限。
- 悬浮标题沿用8修改、13通用句柄、2 owned、1能力租约；标题／分体／公告／失败退役债共享32视觉槽，既有512项 mutation ledger 负责背景归还及交接。
- 当前全局缓存声明571506688 B，上限571539456 B，余32768 B；本轮增量为0。以上是资源准入声明，不是RAM实测。
- 菜单使用已安装的窗口、挂载、setter和绘制入口，精确范围内求底，无额外扫描或资源容器。公告与沉浸按原有背景交接处理，关闭仅归还自己的持有份额；失败债未清完不得虚报释放。

## 本地验证

| 场景 | 实际输入／入口 | 返回码与证据 | 结果和边界 |
| --- | --- | --- | --- |
| 菜单旧生产对照 | `check_monet.py --production-revision 3329e8c --edit-menu` | 1；`menu/old-control.log` | 旧生产编译成功，浅宿主／AUTO 首项前景配色断言失败 |
| 菜单初稿与中间失败 | 相同专项，初稿叶 tint 用例／首次收窄版本 | 1；`menu/leaf-tint-before.log`、`menu/final-current.log` | 两种叶 tint 失败及空 slot 回归均保留，最终修改后已修正 |
| 菜单最终专项 | `python3 scripts/check_monet.py --edit-menu` | 0；`menu/final-current-v2.log` | 911 断言，6 主题组合、原生身份／状态／后写、精确 tint 边界、20 次撤窗或关闭交错及账本释放 |
| 公告旧 Header 对照 | `header/run_header.py --sdk /tmp/nice-friend-direct-136-final-sdk --work /tmp/nice-notice-gray-20261201b/old-control --case announcement --header-source /tmp/nice-notice-gray-20261201b/before-FloatingChatHeader.kt` | 1；`header/old-header-control.log` | 旧 FloatingChatHeader＋当前 HeaderVisuals 编译成功后在真实 s3/hyi 灰底断言失败；不是完整旧提交构建对照 |
| 标题／公告完整回归 | 同包装入口，`--work /tmp/nice-notice-gray-20261201b/header-all --case all` | 0；`header/current.log`、`header/input-sha256.json` | 25 条 PASS：浅深／莫奈、80 次背景覆写、稳定帧、透明／关闭、行迁出隔离、xq 分层、32 槽及失败债、标题与沉浸双向共存 |
| SDK37／API102 定向 | `python3 /tmp/nice-edit-announcement-validation/targeted_sdk.py --compile --work /tmp/nice-edit-announcement-validation/final-sdk` | 0；`sdk/result.json` 与 K2／javac 日志 | 当前三生产文件编译通过；核验880项源清单，仅3项变化，复用877项已验证依赖，编译期间无输入漂移 |
| 全项目检查 | `python3 scripts/check_project.py` | 0；`project-result.json`、`project.log` | 最终完整莫奈包含911菜单断言；项目配置、资源、生命周期、共享与关联功能检查均由原入口执行 |
| 独立只读审查 | 三生产文件、真实 c/d/source-39、菜单叶 tint、恢复与资源边界 | 发现的叶 tint 缺口已修正；最终未见剩余确定阻塞 | 没有把静态审查当设备验收 |

Header 包装仅将继承的混合 Kotlin jar glob 改为既有显式8个2.4.20依赖，并替换旧stdlib；原生产、夹具与断言不变。首次包装索引错误发生于编译前，实际对照已改正重跑。未改共享回归脚本的断言或放宽门禁。K2 有非阻塞警告，实际返回码均按日志记录。

原生复核读取给定 APK 的 Manifest、resources.arsc 和实际混淆路径 `r/p/{s3,xq,xr}.xml`／`r/z/{afn,b75,bce}.xml`；选定二进制XML与颜色引用支持本轮分层证据。`native/apk-native-inputs.json` 证明所列4份保留DEX与APK逐字节一致；菜单实际使用的 classes14 另由 `native/menu/classes14-origin.json` 独立核验，14,338,836 B 逐字节一致。不声明整棵decoded树同源。菜单的精确声明类、完整方法描述符及工具返回码见 `native/menu/summary.md`、`native/menu/result.json`；au5 helper 接收 TextView，ut5.g 接收直接继承 View 的 CustomTextView，不能混为同一控件类型。初次按未混淆ZIP路径读资源导致的分析脚本 KeyError 也保留，不列为生产失败。非动画 c/d 刷新仍依赖既有布局事件；xq 的实际创建入口未定位。

## 交付边界

不运行 Gradle、不构建 APK、不操作手机或微信、不追踪 CI。Android/R8、ART 原生Hook、真实菜单／公告像素、触摸与复制粘贴、公告展开收起及至少60分钟同条件性能仍需设备验收。本地通过不替代这些结果。

最终提交、推送及远端SHA／干净工作区以实际Git回执和交付回复为准。
