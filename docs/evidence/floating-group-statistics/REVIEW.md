# 悬浮群聊统计接入审查

## ① 任务现场与范围

- 目标：继续上轮未完成的独立「美化功能 → 悬浮扩展 → 悬浮群聊统计」移植，保留来源性别／未知／好友口径和进入／切群读取行为。
- 基准：初始本地 `dev@12aacac73c25a484965e83ab7393e3b8b2246477`；fetch 后审阅并整合 `origin/dev` 的 6 个修复提交，安全快进至 `dev@34050a2103d9`，再恢复本地统计改动。完整未提交快照仍保留在本地 stash，当前工作树包含本地功能和远端修复。
- 来源：只读 `/root/pl` 的 `678d1bf887926c077eceacdd17f0989f3bd402dc`。实际阅读原统计 runtime／surface、聊天页订阅链及 contact SQL／性别解析；SQLite 对照提取固定来源哈希，不把测试替身当宿主。
- 版本维持当前 `1.0.135（144）`，沿用接续现场，不在续作中另改版本。
- 授权：用户本轮明确要求拉取远端、适配并推送。当前按该授权完成整合验证后统一提交并推送；未运行 Gradle／本地 APK、未操作手机或微信、未追踪 CI。

## ② 完整生效链和目标

`FloatingGroupStatisticsSettings.ENABLED → ConfigSchema / ConfigStore / ConfigCodec → 宿主配置通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → FloatingGroupStatisticsFeature.install → FloatingGroupStatisticsInstaller`。进程和版本由统一定义限制为微信 3180 主进程。安装线程解析全部反射句柄、资源 ID 和目录能力；账号未就绪按现有 HostNotReady／WAITING 有界恢复，真正安装失败按注册器回滚。

两级页面沿用现有 Page／PaymentSwitchRow 和 Nice Material 3；分组与搜索、已开启数量、路由一致。单一 Boolean 默认关闭、INCLUDE 备份；不存联系人、统计快照或数据库身份。设置测试覆盖四个悬浮独立开关的 16 个组合、持久化／备份往返、旧配置迁移与非法类型拒绝。

真实目标使用宿主应用 ClassLoader，不引入 API82 或兼容桥。完整本地 APK 合同见 [native-contracts.json](native-contracts.json)：

| 目标 | 精确签名与阶段 | 所有权／语义 |
| --- | --- | --- |
| 进入 | `ChattingUIFragment.a1():void`，实例成功后 | context.after；只取 Chat_User 并唤醒，不改宿主参数／结果 |
| 退出 | `ChattingUIFragment.c1():void`，实例成功后 | context.after；失效票据并撤下本代行 |
| 布局 | 实际继承声明 `com.tencent.mm.ui.KeyboardLinearLayout.onLayout(boolean,int,int,int,int):void` | SharedFloatingTargets 精确共享修改包装，宿主先执行一次，再更新本代统计 |
| 输入框挂载 | `ChatFooter.onAttachedToWindow():void` | 同一精确共享包装；不额外 Hook 全局 View |
| 查询 | `gp0.j1.x():gp0.b0 → f:qf5.k0` 的实例 `B(String,String[]):Cursor` | 只调用，不 Hook 或写库；工作线程每游标前后验证身份 |
| 身份 | `gp0.j1.a():boolean`、`b41.y1.u():String` 静态；storage／f 已解析 | 主线程常量数量原生 getter，无 SQL 或反射查找 |
| 已打开页面 | `LauncherUI.getCurrentFragmet():MMFragment`、`ChattingUI.o7():ChattingUIFragment` | 真实返回类型分别校验，再验证聊天片段类型；不猜 Activity 参数数 |
| extra／图标 | 实际继承 `FragmentActivitySupport.getStringExtra(String):String`；静态 `ke5.a.i(Context,int):Drawable` | Worker 解析；原生图标失败保留文字 |

已核实 APK SHA-256 为 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`，原生布局 ID 为 `obn / bki / k52`。该文件证明静态声明、继承及资源，不证明当前手机 ART 或真实显示。

### 业务和性能边界

成员去重；每 200 ID 查询一批。保留来源好友 CASE、排除自己及 lvbuff 外层标记／偏移 5 大端性别解析，仅把完整 lvbuff 投影为所需 9 字节前缀和 1 字节尾部。无完整联系人／blob 缓存，无额外网络，无手工刷新或定时轮询。

同页同群复用；切群增加票据并只保留最新候选，旧 SQL 自然退出前不并发使用查询 scratch。读取完成、主线程应用均再验账号和数据库身份；账号失效单向退役并请求统一重装。主线程只更新变化的文字／颜色／尺寸，原生引用在缓存后只验有限父链。视图发现使用既有有界 allViews／恢复机制，消息行不逐帧扫描。原生查询、反射冷解析及数据整理在工作线程；共享任务仍只有两工作线程。

## ③ 预算与真实持有

[可复算脚本](audit_budget.py) 从当前 FeatureDefinitions／FeatureResourcePlan 生成 [budget.json](budget.json)，不把旧文档余额当当前状态。以下是声明和准入边界，均非进程 RAM 实测。

| 资源 | 原申报 → 新申报 | 上限／变化依据 |
| --- | --- | --- |
| 功能 | 41 → 42 | 全局 256 |
| 修改目标 | 432 → 432 | 全局 4096；统计两目标走既有共享适配器 |
| 通用／转交句柄 | 1125 → 1135／447 → 451 | 各全局 8192；本功能 10／4 |
| observe／after／scoped | 32 → 32／231 → 233／4 → 4 | 全局 4096／1024／1024；只新增 enter／exit 两成功订阅 |
| 任务 | 72 → 74 | 全局 2048；本功能 2 允许旧任务已退出 scratch 而 TaskOwner 尚未 finally 归还的短尾 |
| 缓存条数 | 21863 → 21865 | 全局 65536；查询与 UI 两预约 |
| 缓存字节 | 535,396,352 → 553,222,144 B | 17 MiB 增量；上限 535,822,336 → 553,648,128 B，即 511 → 528 MiB |
| 能力 | 52 → 53 | 全局 1024；共享 DIRECTORY 一租约 |
| 浮窗共享物理分区 | 3 → 3 | 原三精确签名未扩容；仅新增已核查所有者资格 |

新增 16 MiB scratch：成员输入最多 4 MiB UTF-8 SQL 输出／1 Mi UTF-16 单元，边界在同一 SQL CASE 内阻断；解析保留一个成员文本，最多 32,768 唯一成员集合／短字符串和 200 个批量引用，游标顺序关闭；加入 CursorWindow、解码／物化与临时分配余量。不使用 split 产生分隔符数量级数组，不读取完整 lvbuff，不复制完整成员列表，也不并发另一个查询 scratch。

另 1 MiB UI／清理封套覆盖最多 16 个弱布局 binding／统计行、图标副本、已解析句柄和有界主线程回调。统计主队列 3＋清理队列1，恢复适配器使用其既有有界主队列。统计 runtime 和两条加权 cache claim 归 FeatureContext／DeferredCleanup；关闭 UI 和不合作 SQL 未真正退出时保留全部 claim，不把 Future.cancel 当释放。没有自建线程池。

先审查新增与关联持有：标题栏／输入框不留统计副本，几何桥只留弱 peer；DIRECTORY 复用共享能力；查询不长期缓存群员、不重复读取目录 account SQL，使用安装时解析的身份检查。现有输入统计、分组和目录有各自不同业务数据及跨代失败占用，未找到可不减能力安全扣减的共同申报。当前远端基线全局余量为 425,984 B，无法容纳上述 17 MiB；据此将准入上限由 511 调至 528 MiB，未削减现有能力或放宽通用冲突规则。

## ④ 独立性、兼容与验证

统计／标题／输入框的 ID、配置、FeatureContext、清理和状态均独立。几何桥只协调标题高度；标题重挂／关闭先撤统计，统计重新应用后再算置顶消息、提示卡、列表及角标。标题退役到异步 mutation 恢复完成前保持几何锁，避免统计抢写旧还原过程。

SharedFloatingTargets 全部直接消费者为标题栏、输入框、四页沉浸、快捷引用复读、输入框提示和新增统计。按实际目标共享；原三目标、顺序和异常语义保持。统计在 header 包装后执行；宿主至多一次、成功后才变更统计。after 订阅不能改参数／重放宿主；非白名单所有者和未知目标仍拒绝。数据库只读，不新增共享写库／查询 Hook，不消费其他功能事件；目录及账号租约按各自 FeatureContext 计费。

本轮最终命令、返回码、预算快照和平台边界见 [results.json](results.json)，预算分项由 [audit_budget.py](audit_budget.py) 从合并后 FeatureDefinitions／FeatureResourcePlan 复算。远端来源为 `origin/dev` 快进到 `34050a2103d9` 的 6 个修复提交。本轮用 `NICE_CHAT_WORK=/tmp/nice-group-statistics-integrated-20261130 python3 scripts/check_immersive_first_chat.py` 对合并后的 core/runtime/script-engine 生产源码与 Android SDK/API102 重新编译，797 个源码／依赖输入稳定；完整 SHA-256 见 `/tmp/nice-group-statistics-integrated-20261130/sdk-input-sha256.json`。统计 runtime 专项使用该 SDK，145 个当前安装器／管理器／浮窗源码和夹具输入回归前后无漂移，结果见 `/tmp/nice-group-statistics-runtime-integrated-20261130/result.json`。

先前缺口现已闭合：runtime 驱动已存在，统计 Android／3180 夹具扩展继承平台声明而非重复追加。定位阶段保留了两个可解释失败：第一版 JVM 布局缺少真实 `MMChattingListView` 宿主，使生产列表发现不命中；补齐层级后，标题栏单开故障夹具误调用了仅有 footer 所有者时并未安装的 layout Hook。已分别修正夹具层级与目标触发；过程记录见 [runtime-diagnostics.md](runtime-diagnostics.md)，最终用当前全量 SDK 重跑通过。未放宽生产守卫或既有断言。

本地覆盖：合并后 `check_project.py` 项目总检查退出 0；`check_group_statistics_data.py` 2,440 条数据断言退出 0；当前运行时 SDK/API102 编译和首聊／沉浸共享回归退出 0（797 项输入，无漂移）；完整 app/runtime/core/script-engine 的 SDK/API102/Compose 编译退出 0（851 项生产源码输入，无漂移、80 项依赖、无重复类），六个共享消费者双顺序 40 轮回归退出 0；统计实际安装器专项 17,575 条断言、240 轮统计／标题栏／输入框双向启停、29 个安装失败位置均退出 0（145 项输入，无漂移）；当前 `check_floating_header.py` 标题栏专测退出 0；`check_floating_install.py` 安装／恢复／渲染／阴影全套退出 0，80 轮组合启停和 68 个安装失败位置清理通过；`check_group_statistics_native.py` 对本地 3180 APK 合同复核退出 0；`check_feature_bindings.py` 退出 0。浮窗统计预算现为修改目标 432→432、after 订阅 231→233、缓存申报 535,396,352→553,222,144 B、准入上限 511→528 MiB；这是准入申报而非 RAM 测量。所有详细命令、范围和边界以 [results.json](results.json) 为准。此前统计几何夹具失败仍保留在 [runtime-diagnostics.md](runtime-diagnostics.md)，已由整合后当前 SDK 运行取代。Android/R8、ART 原生 Hook、手机真实群统计／显示和至少 60 分钟同条件性能测量仍待实机，不以 JVM 或静态 APK 合同代替。

## 交付边界

源码／本地检查及 Git 分别计数，真实显示未计通过。未运行 Gradle、Lint／R8、APK 构建、手机操作、CI 追踪。Android／R8、ART Hook、真实群计数／独立开关与恢复、横竖屏／分体标题／置顶卡／输入面板显示及触摸均待验收。

用户实机建议：关闭其它悬浮开关单开统计，进普通群、企业群及私聊；分别先开统计／标题栏，再切群与返回已有聊天，关闭任一个确认另一功能继续运行；检查置顶消息和消息列表没有遮挡、原生返回／未读／菜单正常。再在固定宿主版本、刷新率及温度下比较关闭、单开、同开及至少 20 次启停，并记录至少 60 分钟帧耗时、长帧、CPU、分配／GC、线程／队列和内存趋势。此步骤由用户操作，未有测量数据不承诺零掉帧或量化内存收益。

用户最新“拉取远端、适配并推送”已覆盖此前仅本地保留要求。整合基线为 `34050a2103d9`，本轮按授权统一中文提交并推送 dev；最终提交 SHA、远端同 SHA 和工作区是否干净以实际 Git 输出核验。原先的本地验证快照保留于 [pre-integration-results.json](remote-integration-20261130/pre-integration-results.json)，本轮整合说明见 [整合交付](remote-integration-20261130/DELIVERY.md)。
