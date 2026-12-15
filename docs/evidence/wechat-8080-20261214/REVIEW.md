# 微信 8.0.80（3220）分档案合同审查

## 2026-12-15 · 双入口阶段（当前）

基准 `dev2@7999b50e6d8112aaf9c7d1087f4a90d4562fd58e`，Nice 1.0.139（148）不变。接手时已有 164 个修改、74 个未跟踪文件，暂存 0。按用户授权保留全部相关成果，优先解决设置入口，再统一提交 `dev2` 供用户实测。早期四项回执移至本文后半部，不再代表当前生产环境。

| 主进程档案 | 发布能力数 | 准入 | 阻止 |
| --- | ---: | ---: | ---: |
| 微信 8.0.78 / 3180 | 41 | 66 | 0 |
| 微信 8.0.80 / 3220 | 34 | 32 | 34 |
| 未识别或已失效 | 0 | 0 | 66 |

对比接手时，8080 只增加 `quick_settings` 一个功能 ID。常规设置不占功能 ID。状态与未完成原因见[兼容矩阵](../../HOST_COMPATIBILITY_MATRIX.md)第 3、4.1 节，分组任务与用户实测步骤见[接续清单](../../WECHAT_8080_PROGRESS.md)。

### 接入链和运行条件

- 微信主进程使用当前应用 ClassLoader，先按实际包及加载来源识别档案。`HostRuntime.start` 登记安装器，`prepareSettingsEntry` 只要求 `SETTINGS_ENTRY`，先准备根页面连接，再连接配置并尝试原生条目。配置临时不可用不应撤掉常规入口；身份失效先停用连接、再释放 Hook。未知档案既不准备入口，也不使用旧版回退。
- 两个入口沿用 `MainActivity`、原有宿主生命周期与配置刷新协议，不传子路由，不新增 Launcher、设置页、权限、持久字段或备份格式。普通联系人请求按 `DIRECTORY` 和实际档案在工作线程查询，不能默认使用 8078；8080 对通知专用目录和 21–24 四类旧服务及时返回不支持，不加载其后台所有者。根页不依赖目录或账户就绪。
- `quick_settings.enabled` 默认 true、显式 false 保留并参与备份。设置更新经 `HostRuntime.refresh` → `FeatureRegistry.apply(config, environment)` → `RuntimeFeatures` → `QuickSettingsFeature` → `QuickTerminateMenu.installSettings`；需同时具备 `SETTINGS_ENTRY` 和 `QUICK_TERMINATE_MENU`。强停只需菜单能力、默认关闭。快捷设置只在连接已准备好时添加，点击收起菜单后打开根设置。
- 8078 原有的四页沉浸、自动红包与自动收款安装器已要求各自专用能力。本次在需求和 8078 清单中对齐，保留旧合同和原目录或 DEX 依赖，8080 不放行这三项。原工作区分散的 15 处数字版本判断收回 `HostVersions.uses8080Adapter`，仅作已准入后的适配器选择，未知值拒绝，不替代宿主识别。

### 常规与快捷入口的核对依据

已按本地双版 APK 的 DEX 声明、调用方及关键分支核对常规入口；新版另看了 JADX 上下文和 Smali。只保留说明，不提交 APK、反编译文件或原始输出。设置包前缀为 `com.tencent.mm.plugin.setting.ui.setting_new`，Activity 参数为宿主的 `androidx.appcompat.app.AppCompatActivity`。下列方法均为实例目标。

| 位置 | 8078 | 8080 | 行为 |
| --- | --- | --- | --- |
| 代理构造 | `ja4.f` 的代理 `(AppCompatActivity)` | `fb4.f` 的代理 `(AppCompatActivity)` | 原构造成功后绑定处理器；缓存按档案分开 |
| 个人信息排序 | `settings.SettingGroupPersonalInfo.N7():r94.u` | `settings.SettingGroupPersonalInfo.R7():na4.u` | 读取原 `a/b:Class`，返回新位置，保留原父组和前项，让 Nice 排在个人信息之前 |
| 页面导入 | `MainSettingsUI.superImportUIComponents(HashSet):void` | 同左 | 原方法成功后追加代理类，集合去重 |
| 按键索引 | `la4.g.b(AppCompatActivity):HashMap` | `hb4.g.b(AppCompatActivity):HashMap` | 成功后以副本加入本项，不改原索引 |
| 菜单展示/点击 | `ui.tools.hd.d(int):boolean`、`ui.wg.onItemClick(AdapterView,View,int,long):void` | `ui.tools.kd.d(int):boolean`、`ui.zg.onItemClick(AdapterView,View,int,long):void` | `com.tencent.mm` 下两个共享修改点。强停外层、快捷设置内层，8078 再接插件；只短路当前自有点击或失效行 |
| 菜单绘制 | `com.tencent.mm.ui.rg.getView(int,View,ViewGroup):View` | `com.tencent.mm.ui.ug.getView(int,View,ViewGroup):View` | 成功后按各自行身份处理图标；同一视图重新绑定后以当前行为准 |

设置项虚方法由 `r94.i` / `na4.i` 及其跳转子类解析。按键、位置、标题、标题资源、父组、类型、层级、点击，旧版依次为 `M7/N7/O7/P7/Q7/L7/X7/c8`，新版为 `Q7/R7/S7/T7/U7/P7/b8/g8`。除点击 `(Context, View, int):void` 外均无参，返回依次为 `String`、位置对象、`String`、`int`、`Class`、`int`、`int`。按已解析的完整方法区分用途，不能沿用旧版同名不同义的回调。原生四个 Hook 都成功后才生效；部分失败逆序回滚，卸载失败保留责任，直接启动通道可独立使用。页面和菜单均不吞原宿主异常或重复执行原方法。

### 资源、独立性与失败

- 设置入口使用已有独立 7 槽 `ResourceScope`。8078 为入口所有者、普通目录、分组选择器和 4 个 Hook 共 7 槽；8080 不创建分组选择器，共 6 槽。先占槽后安装，失败释放不虚报；安装未完成的遗留回调不得加入条目。
- 两个菜单动作单开或同开都只有 2 个物理修改目标和 1 个成功观察目标。每方 4 个通用句柄，含 1 个转交所有者、1 个成功观察订阅；各自最多 4 个弱菜单记录、每菜单 32 行、跨代主线程清理槽各 1。单开 → 同开 → 单关 → 全关的实际通用句柄为 7 → 11 → 7 → 0。行标记只弱持有菜单与行，允许真实所有者补上先前缺少的代际标记，避免旧视图误选移位后的相邻动作。未扩大共享分区或增加轮询。
- 入口改动前后 `FeatureBudget` 与总上限不变；`check_project.py` 终验：66 定义；独占修改 541/4096，通用 1367/8192，转交 511/8192，观察 32/4096，after 252/1024，scoped 6/1024，任务 147/2048，能力租约 69/1024，缓存 22982/65536 条、931538056/931570824 B，余 32768 B。以上是准入额度，不是设备 RAM 或性能测量。

### 本阶段本地回执

在仓库根目录执行，JDK 17。表中脚本默认以 `python3 -B scripts/` 加脚本名运行，`$S` 指本次仓库外临时验证目录 `/tmp/nice-dev2-entry-stage`，重跑时换新目录；`$APK78`、`$APK80` 为用户本地已登记构建。原始日志只用于本机复核，不作为仓库依赖。

| 检查 | 退出码 | 本次结果及范围 |
| --- | ---: | --- |
| `check_host_admission.py --rows` / 不带 `--rows` | 0（集合比较修正后） | 用正式清单、注册器、绑定及安装器替身校验能力表与逐 ID 表，66/32/0。首轮按字符串比较误报 `chat_time_style` 的顺序，现按排序列表比较，重复项仍拒绝。 |
| `check_project.py`、`check_host_version_leaks.py` | 0 | `project-final.log`、`versions.log`；含定义/绑定正反例、开关与备份、生命周期、资源、双版隐藏条目。初次 `versions-first.log` 退出 1，收口 15 处判断后转绿，未改弱守卫。 |
| `NICE_SDK_OUTPUT="$S/sdk-final" python3 -B scripts/check_payment_page_sdk.py` | 0 | `sdk-final/report/result.json`：最终行标记修正后重新全量编译 SDK37/API102/Compose，1099 生产输入、变化 0、重复类 0、Kotlin/javac 均 0，55 个 AAR 元数据通过，有既有警告。 |
| `check_settings_entry_late.py` | 0 | `entry.log`；684 断言，双版入口、排序、根页、20 轮重开、每版 4 个安装失败位、容量拒绝、失败保留与重试、关闭及迟到回调；代理生成和平台拦截为替身。 |
| `NICE_TERMINATE_SDK_CLASSES="$S/sdk-final" NICE_TERMINATE_WORK="$S/menu-final" python3 -B scripts/check_quick_terminate.py` | 0 | `menu-final.log`；核对 1099 输入后复用最终编译。双版各 80 轮两序启停、单关后存活项图标和点击；8078 插件先启等 20 轮及 118 目标关联图 80 轮；8080 共 2716 断言，含 6 处安装失败、清理失败重开、32/33 行和视图复用。 |
| `check_config_connection.py`、`check_host_runtime_status.py`、`check_host_database_startup.py` | 0 | 配置读取、宿主身份失效、20 次开关刷新、20 轮数据库就绪、40 轮旧版冷配置及 40 轮 8080 重连（快捷开启/显式关闭各 20 轮）。入口、业务和平台边界为替身。 |
| `check_host_build.py --host-apk "$APK78" --host-8080-apk "$APK80"` | 0 | 实际两包清单匹配，跨包、错误版本、失效或额外加载来源等拒绝；Android/dalvik 替身。 |
| `check_contact_transport.py`、`check_directory_8080.py`、`check_custom_notification_contacts.py --output "$S/notification.json"` | 0 | 8078 三页 300 条；8080 普通目录不回退、恢复及关闭；双档案目录 605 断言；8078 原通知名单回归。仅合成数据，不代表已给 8080 开放通知。 |
| `fixtures/custom-notification-contacts/boundary/runner.py --work "$S/contacts-boundary-r2"` | 0 | `contacts-boundary-r2/jvm-contacts.log`：8/8 组；原生可选别名过滤、17 种畸形回包、字节超限、身份变更和取消。 |
| `NICE_GROUP_SDK="$S/sdk/runtime" python3 -B scripts/check_profile_cache_admission_8080.py`、`check_group_reply_8080.py` | 0 | 前者使用本阶段首次 SDK 依赖，当前脚本仅自动缓存 28 断言，不是资料页整体复验；后者两版各 254 断言，非实际发送。 |
| `check_payment_scene_types.py`、`check_payment_network_runtime.py`、`check_payment_senders_8080.py`、`check_payment_media_8080.py`、`check_payment_favorite_8080.py`、`check_payment_video_runtime.py`、`check_transfer_api.py --version 3180` 及 `--version 3220` | 0 | 版本分派的独立 JVM 适配器检查。旧版视频独立通过，两个转账接口测试在视频失败后另行执行。不是 8080 支付整项准入或交易验证。 |
| `check_payment_video_8080.py` | **1** | `adapter-video_8080.log`：`Video8080Checks` 第 167 个检查在等待 `cleanupComplete` 时超时，见下文。不以其他适配器通过抵消此失败。 |

### 失败记录与待接续项

1. **设置路径已复验的失败**：冷启动首次 9 个编译错误来自旧服务与入口替身，改用生产清单和当前接口后通过；菜单首次旧关联图替身返回类型已对齐，随后分别复现旧行移位误触、插件先绑定无主标记时清理前仍派发私有 ID。补本代行标记及无主升级后，以最终 SDK 重跑完整套件通过，不能只引用中间结果。联系人边界首轮 7/8：旧断言误要求本机可选坏别名抛错，现验证过滤且有效别名保序，保留传输损坏和容量拒绝；未改生产协议。
2. **本次失败，保留未准入**：8080 视频专项可按 `TMPDIR="$S" JAVA_TOOL_OPTIONS="-Djava.io.tmpdir=$S" python3 -B scripts/check_payment_video_8080.py` 复测。本次在正常完成后的清理等待失败，未定位为具体设备问题。下一步对照 `PaymentVideo8080.send` 的 finally、`event` 与异步清理退出顺序；检查已清记录是否重新登记，以及一次清理在途时其他终态记录是否被遗漏。不要靠延长超时认定修好。当前调用方自动红包、自动收款、好友直达和 N 转发在 8080 均未放行，设置入口不依赖它。
3. **接手前未闭环，未在本阶段重跑全套**：四页沉浸组合日志 `nice-immersive-profiles-r6.log` 有 `ModificationTargetConflict`；`nice-payment8080-install-validation-4.log` 的支付全安装替身有类名与文件名不符、符号缺失。二者需独立处理；专用能力临时注入不是正式准入。旧资料页/缓存联合脚本曾因构造器访问失败，当前缓存专项通过不覆盖旧联合范围。
4. **验收范围**：本机未运行 Gradle、未构建或安装 APK、未操作微信、未跟踪 CI。Android/R8、ART/代理生成、真实入口显示/触摸与返回、Binder、覆盖安装、8078 业务回归及同条件至少 60 分钟内存/GC/帧耗时均待验收。阶段提交及推送以 Git 实际回执为准。

---

## 2026-12-14 · 首批四项（以下为历史快照，非当前结论）

当时生产 requirements/manifest 只向 8080 准入 `auto_original_image`、`fake_voice_duration`、`disable_hot_update`、`quick_terminate` 四项。其余 61 项缺 `LEGACY_CONTRACTS`；扫码缺 `FAKE_SCAN_CAMERA`。以下运行条件、命令及实测计划仅针对当时快照，当前请使用上方记录。

8080发布 `DEX` 及四个专用功能合同；DIRECTORY、HOME_BAR_RENDER、GAME_EMOJI_SEND与legacy均未发布。HostCapability兼容合同与HostCapabilities资源租约分开，不提前创建目录、DEX或图形服务；无版本号兜底。source/scene pairs未证，扫码保持安装前拒绝。

预算与生命周期保持

- 66项；缓存准入权重 **931538056 / 931570824 B**，余32768 B；非RAM实测。独占修改541、通用句柄1367、owned511、能力租约69、task147、缓存条目22982、after252、session1666。来源为本轮project回执；文档不更改预算或任何功能额度。
- 复用原有FeatureContext/Registry、关闭/回滚、跨代清理债与独立owner；迟到回调停用，失败清理继续持有计费，不能以吞错、扩大owner或重复独占Hook替代恢复。
- 8.0.78共享聊天、SNS、游戏/艾特和plus-menu原有消费者保留；8080 kd/zg只准quick_terminate。quick_settings桥断档、script_plugins及其他未迁owner保持BLOCK，不借用已准入功能的能力。
- remove_restrictions虽完成静态映射但尚无已验证实现；nickname width、chat renderer及SNS card均为未闭环候选；game `Vj`被SendEmojiTask绕过；auto_view_original按钮未定位；auto_merge回调未闭环。不得据候选增加能力。

本轮命令收据

下表为主代理/验证代理已收集的最终退出码，文档作者读取对应限量日志并记录；命令栏列脚本入口，执行时的SDK保留目录等参数以实际运行回执为准。K为SDK编译，C为身份/合同检查，J为真实生产管理器/安装器配明确平台、API或宿主替身；均不扩展为Android/R8/APK、ART、设备UI/网络/媒体或性能验收。

| 命令/检查入口 | 退出码与日志 | 范围及边界 |
| --- | --- | --- |
| `NICE_SDK_OUTPUT=/tmp/nice-wechat8080-sdk-final python3 scripts/check_payment_page_sdk.py` | 0；`/tmp/nice-wechat8080-sdk-final.log` | K：1090生产输入，实际AAR元数据55库，SDK/API102/Compose；有既有warnings，不是零警告或Android打包。 |
| `python3 scripts/check_project.py` | 0；`/tmp/nice-wechat8080-project.log` | 版本泄漏、66项声明/绑定/能力门禁与配置/资源检查；JVM/fixture，不是66项真实业务同开。 |
| `python3 scripts/check_host_build.py --host-apk "$APK78" --host-8080-apk "$APK80"` | 0；首轮双包回执 | C：8078/8080实际APK inventory及loader来源合同，Android/dalvik替身；不等于66项业务合同完成。 |
| `python3 scripts/check_cold_start_dex_index.py`（双APK） | 0；`/tmp/nice-wechat8080-cold-index.log` | C/J：两档案各5个精确冷查询、候选隔离、optional、loader及fallback；不是全功能兼容证明。 |
| `python3 scripts/check_voice_extension.py` | 0；`/tmp/nice-wechat8080-voice-v2.log` | J：假时长294断言、8080精确getter及8078旧相关消费者；doubles/fixtures，非录音timer延长或实机发送证明。 |
| `python3 scripts/check_host_runtime_status.py` | 0；`/tmp/nice-wechat8080-runtime-status.log` | J：UNKNOWN、能力隔离/恢复、身份失效、install_failed、异常和配置重连；platform/API/services/installers均替身。 |
| `python3 scripts/check_fake_scan_camera.py` | 0；`/tmp/nice-fake-scan-v8080-bg.log` | J：8080缺能力时在安装器/DEX/Hook前拒绝、8078恢复/档案切换/迟到隔离；旧2996断言，不授予8080扫码能力。 |
| `python3 scripts/check_media_features.py` | 0；`/tmp/nice-media-v8080-check-rerun.log` | J：8080原图135断言，Intent/source/talker筛选、quote及其他extra保持、能力移除恢复和关闭；保留8078媒体/半屏/完整组合、86/96目标和80次完整重开。 |
| `python3 scripts/check_disable_hot_update.py` | 0；`/tmp/nice-wechat8080-hotupdate-validation-r2.log` | J：8078 1023、8080 409断言；4精确target/20轮/逐路径缺失/四安装失败回滚/迟到/清理债重试；非真实补丁消费。 |
| `python3 scripts/check_quick_terminate.py` | 0；`/tmp/nice-wechat8080-terminate-validation-r2.log` | J：8078完整与相关owner全PASS；8080 23断言覆盖schema/show/click/render/owner负例；process替身，非实际强停/像素证明。 |
| finalSDK真实FeatureDefinitions+manifest导出（`javac`+`java`）及文档对照 | 0；`/tmp/nice-wechat8080-matrix-current.tsv`，主代理已核 | 66ID/每行required集合完全一致；4ALLOW/62BLOCK；文档核对不提升生产证据等级。 |

media/scan/hot/terminate最终回执均核对1090生产输入身份后复用SDK，不是各自重新编译一次全部生产源码。其他未收到的专项suite只记pending，不复用上轮1084输入/J结果充当本轮完成。

首轮失败保留：voice lambda局部变量重名、media lambda缺return均为夹具编译问题，修正后以上最终日志通过；hot首轮仍以旧DPI计数断言失败，改精确Method集合后通过；terminate首轮新夹具缺CustomBalanceRuntimeChecks，按current优先补旧work classpath后通过。hot/terminate原 `*-validation.log` 保留首失败，**只有 `*-validation-r2.log` 是最终PASS**；不抹掉失败，也不将夹具修改描述为生产修复。

文档核对：主代理对矩阵第4.1节66ID/required集合/4ALLOW62BLOCK自动核验exit0；文档作者仅改兼容矩阵和本审查。主代理收尾核对两文档相对文件链接、表格及 `git diff --check`；8.0.78旧“五方集合已通过”仍只是历史回执。

用户实机验收（均待执行）

以下微信操作由用户完成；代理不操作微信。记录模块版本、微信档案、设备/Android、配置和观察结果，不把下列清单写成已经通过。

1. **8078回归**：在已登记8.0.78基线上，复核原有功能与设置入口、三plus-menu owner共存，聊天/SNS/游戏与艾特等已有共享功能双向启停、各自单独关闭后另一方继续工作。历史通过不能代替本轮回归。
2. **8080原图**：四项先全关，仅开auto_original_image；在聊天分别从AlbumPreviewUI/ImagePreviewUI入口选图，确认默认原图选中、预览/取消/发送正常；对同入口非聊天来源以及缺talker情形确认不误改，引用信息和其他extra保持。source缺失时沿用旧默认值3，不将缺source算作拒绝条件。关闭后微信原生选择继续，配置保留；不据此验收auto_merge或auto_view_original。
3. **8080假时长**：单开fake_voice_duration，分别设置1/5/60秒，检查getter影响的显示/发送时长与原生发送门槛；覆盖过短录音、不满足原生最短门槛、正常发送、取消和关闭。该合同不证明延长录音timer，真实最大时长/到限行为单独记录。
4. **8080热更新**：单开disable_hot_update，在具备真实触发条件时分别验证response consumer、patch apply、manual apply、legacy service四路径；核实启用时只阻断合同目标，关闭后交给微信原生处理。无法触发的路径记pending，不凭无更新现象判通过。
5. **8080强停**：单开quick_terminate，确认仅新增目标菜单项执行当前进程退出，普通菜单/外来或复用条目不误触；关闭后普通菜单正常。quick_settings及其他未迁owner仍显示不支持/被阻止，不借强停合同安装。
6. **同开与重启**：四项全部开启并按两种顺序启停，分别单独关闭每一项，确认余下三项仍可用、无重复菜单/重复回调；完整重启后设置值保留，四项准入保持。未知档案或缺能力时只阻止相应项，设置/备份不丢失。
7. **至少60分钟性能对比**：同设备、宿主、刷新率、账号和可重复操作，分别记录全关与四项同开的内存/GC、帧耗时/卡顿、CPU/温度及重启/页面往返情况；两组条件不一致则只列观察。声明缓存预算不是RAM实测；未取得同条件证据前P保持pending。

Android/R8/APK、真实ART/hidden API访问、设备业务/UI/媒体与长期性能均未在本轮验收；host识别中同size/mtime原地替换、native redefine和任意split/补丁组合等边界遵循矩阵第2节。原始反编译/逆向内容仅供临时只读核查，不入库。
