# 宿主档案与能力兼容矩阵

基准为 `dev2@8c2efaa8`；先完成 [源码盘点](HOST_ADAPTATION_INVENTORY.md)，再由并行协作者实施档案、能力需求和 GAME_EMOJI_SEND 试点。本文记录本轮工作树接口，不把识别档案或本地替身通过扩大为完整宿主兼容。66 项真实定义和安装消费者见盘点第 4 节。

## 1. 状态和证据等级

| 标记 | 含义 | 不能推导的结论 |
| --- | --- | --- |
| S | 已阅读生产源码并核对显式合同/调用位置 | 未重新采集 DEX，不能单凭字符串吻合证明设备上语义相同 |
| C | 档案识别、完整签名/字段/loader 条件的定向检查通过 | 不代表 Hook 已安装或真实业务成功 |
| J | 真实生产管理器/安装器在明确平台及宿主替身上回归通过 | 不代表 ART、Binder、像素、实际网络/媒体行为 |
| A | 本轮 Android 编译/R8/打包检查通过，有本轮产物证据 | 不代表设备业务验收 |
| D | 本轮设备 ART/真实功能/显示或交互验收，有对应场景证据 | 不代表未覆盖配置/同开组合或长期性能 |
| P | 同设备/宿主/刷新率/操作条件的至少60分钟量化性能证据 | 不自动覆盖其他版本或设备 |

证据不是单一递增分数，每列独立；旧功能历史实机验收不能转记为本轮能力架构的 D。文档作者完成 S 和文档 ID/能力映射检查。主代理已转交本轮身份、核心能力、SDK/API102/Compose、完整项目、恢复信号、游戏十套、媒体五套、插件全套、DPI、cold index及支付关联检查退出0回执。下述已列本地检查均已收齐；Android/R8、真实ART/业务/显示及长期性能仍未验收。

已收到的回执（主代理转交，非文档作者重跑）：

- `python3 scripts/check_host_build.py --host-apk '/sdcard/1A-Nice修复日志/微信8078.apk'`：退出0；读取实际APK ZIP inventory，Android/dalvik为明确替身；包含 HostBuildChecks、HostFoundationChecks、DexExactMethodsChecks 三套核心检查。
- SDK37 身份源码定向 `javac`：退出0，仅类型/SDK合同编译证据；不是 Android Gradle、R8、APK或ART结果。
- FeatureCapabilityChecks、FeatureFoundationChecks、FrameworkChecks、FeatureContextChecks 四套：退出0；其中能力准入使用生产Registry/Controller、资源及安装回调夹具，不是66个真实业务安装器/微信行为同开。最终追加依赖后的能力定向套件已由主代理确认退出0。
- `check_payment_page_sdk.py`：退出0，输出 `/tmp/nice-host-adaptation-sdk-final`；1084个生产输入前后无变化、无重复；有既有Kotlin warnings，不记零警告。属于SDK/API102/Compose源码编译，不是Gradle/R8/APK。
- `check_host_runtime_status.py`：退出0；健康hostCheck 20次合并到1个普通slot、settingsResources关闭。`check_logging.py --json-jar /tmp/join-json-20240303.jar` 全套退出0，含26项UI及PARTIAL状态矩阵。
- `check_settings_entry_late.py`：44断言退出0，含四条unhook失败重试、旧proxy调用及constructor中途close；Android/API102为夹具，非微信ART。
- 完整`check_project.py`在接入版本泄漏guard后再次完整重跑退出0，日志`/tmp/nice-host-adaptation-project-ci-final.log`。首轮退出1在MessageMenuGrid旧静态`apply(...version)`守卫，按生产environment接入更新守卫后通过；后续guard接入无生产变更。
- `check_host_recovery_signals.py`与`check_host_version_leaks.py`退出0；恢复信号覆盖700 paired events、合并与清理等夹具场景。
- `python3 scripts/check_cold_start_dex_index.py --sdk /tmp/nice-host-adaptation-sdk-final --host-apk '/sdcard/1A-Nice修复日志/微信8078.apk'`退出0；覆盖5个query冷扫5→热扫0、optional miss、loader隔离及fallback。
- `python3 scripts/check_dpi.py --sdk-classes /tmp/nice-host-adaptation-sdk-final`退出0；五组断言数558/1188/1605/490/5226。首轮夹具错误要求close恢复480而失败，依restart-bound合同改为卸钩后native600更新验证；不记为设备DPI验收。
- 支付joint使用最终SDK目录并设置`NICE_PAYMENT_RUNTIME_CHECKS=1`退出0；network_runtime与message_payload亦退出0。
- `NICE_GAME_SDK_CLASSES=/tmp/nice-host-adaptation-sdk-final python3 scripts/check_game_emoji.py`十套全PASS、退出0。旧roster头像与cleanup实际owner退出等待的夹具均已修正，无生产变更；不把夹具通过扩大为真实发送/ART。
- `NICE_MEDIA_SDK_CLASSES=/tmp/nice-host-adaptation-sdk-final python3 scripts/check_media_features.py`五suite全PASS、退出0，日志`/tmp/nice-media-combination-final.log`。旧82/88/98组合计数过期，因specified mention已退役`qh0.p.C`、`x51.q.i`；当前独立旧80、媒体7共享AddMsg b1合并86、profile10合并96。新增精确单owner集合、分区map、关闭句柄身份与80次reopen检查。
- `python3 scripts/check_plugin_services.py`全套退出0：PL stored Bb projection 20 generations/8KiB、room history、生产host/registry/catalog生命周期、host/isolated brokers/watchdog、真实AacCodec container transcode、397 text断言。仅脚本及plugin/host/HostEnvironment使用显式reviewed-profile double，worker限制保留，真实HostLocators/HostDirectory参与；APK/loader识别由独立host_build检查覆盖。

## 2. 档案识别范围

生产接口：`core.host.HostProfile`、`HostBuildInfo`；runtime 的 `host.versions.v8078.HostBuildEvidence` 与 `HostEnvironment` 采集实际来源。`HostBuildEvidence.select` 只登记一个已知档案，不遍历“相近版本”。

| 档案/输入 | 识别条件或拒绝条件 | 当前能力声明 | 当前证据 |
| --- | --- | --- | --- |
| V8078_3180 | package=com.tencent.mm；versionCode=3180；单APK大小280614450；ZIP entry=15937；17个顺序DEX entry名称、size、CRC逐项匹配；loaderSourcesVerified=true | LEGACY_CONTRACTS、DIRECTORY、DEX、HOME_BAR_RENDER、GAME_EMOJI_SEND | S/C；check_host_build.py实际APK inventory识别通过，Android/dalvik为替身 |
| UNKNOWN：同为3180但inventory不同/缺失/多split | 任一已知档案条件不符；不能只凭long版本回退准入 | 空集 | S/C；构建/来源变化拒绝检查通过；不代表任意split组合穷尽 |
| UNKNOWN：实际loader来源不确定/与采集APK不一致 | loaderSourcesVerified=false，即使ZIP元数据匹配仍拒绝 | 空集 | S/C；额外patch来源、缺失DexFile、自定义loader等反例通过，非真实ART补丁验证 |
| UNKNOWN：其他版本/包 | 没有对应受审档案 | 空集 | S/C；3181/3179拒绝及UNKNOWN准入回归通过，非其他宿主业务验收 |

ZIP size/CRC 是构建元数据识别，不是 APK 签名、证书验证或抗篡改证明。本轮不新增启动全量哈希。versionName 被 HostBuildInfo 记录，但当前 HostBuildEvidence.select 不单独据其授权；MediaBindings.requireHost已改用FeatureContext的LEGACY_CONTRACTS要求，移除独立包名/版本名校验。媒体其余签名、字段与对象协议仍为legacy，不能据统一档案放行而假定已逐项迁移。

recognized 表示构建/来源符合登记证据，不意味着所有调用都已可用；能力层仍可能被裁剪，安装器仍须校验所用对象合同。process 的允许范围由 FeatureDefinition/Registry 保留，单个档案不自动允许所有私进程。运行中补丁/loader替换、未知 split 组合不在新增支持范围内。

身份复验的观测边界：requireCurrent依赖path、size、mtime、package、updateTime以及loader/element身份；缓存复用不重读ZIP。同size/mtime的原地替换、同DexFile内native redefine不在覆盖范围，不能宣称任意运行中替换都会被拒绝。真实ART及hidden API访问尚未证实；来源反射不可访问时识别为UNKNOWN。

## 3. 档案 × 能力 × 直接消费者

`HostCapability` 是**兼容合同集合**；`HostCapabilities` / `CapabilityKey<T>` 是**资源租约生命周期**，两者不能混作一个开关。`host.versions.v8078.HostCapabilityManifest.environment` 声明已知档案的兼容集合，不能代表提前创建 DIRECTORY/DEX/图形服务。

| 能力（真实枚举/ID） | V8078_3180 | UNKNOWN | 真实消费者/含义 | 迁移及证据边界 |
| --- | --- | --- | --- | --- |
| LEGACY_CONTRACTS / host.legacy_contracts | manifest声明 | 不提供 | 66 项旧宿主适配器的剩余合同组 | 每功能需求显式登记；**旧固定签名、资源、对象字段尚未全部拆分或迁移**；仅S |
| DIRECTORY / host.directory.v1 | manifest声明，仍按需租约及主进程限制 | 不提供 | HostLocators.directory→HostDirectory；直接/经PaymentDirectory等包装的名单、成员、资料、发送、缓存消费者 | gp0.j1/DB wrapper/表列语义仍须在目录实际初始化/操作处验证；不是全业务可用；S |
| DEX / host.dex.v1 | manifest声明，仍按需worker扫描 | 不提供 | DexLocator、五冷查询及各业务DEX备用 | 全量DexQuery键缓存/失败缓存；补丁源未完整覆盖；S |
| HOME_BAR_RENDER / host.home_bar_render.v1 | manifest声明 | 不提供 | HomeBarRenderResources，首页底栏图形预算域 | 不等于导航/列表/Drawable合同都已抽离；S |
| GAME_EMOJI_SEND / host.game_emoji_send.v1 | manifest声明；v8078.GameEmojiAdapter真实实现 | 不提供 | game_emoji_result、mention_extension；GameEmojiHost.resolve/sender→GameEmojiAdapter；SharedGameEmojiTargets.matchesSender | 本轮唯一纵向试点；sj以外业务仍依赖legacy。check_game_emoji.py十套本地合同/共享夹具全PASS退出0，非ART |

### GAME_EMOJI_SEND 的具体边界

声明类 `com.tencent.mm.feature.emoji.b0`，方法 `sj`，非静态、非抽象、公共实例方法，返回 void，参数依序为：

```text
java.lang.String
com.tencent.mm.storage.emotion.EmojiInfo
com.tencent.mm.storage.e9
com.tencent.mm.plugin.msg.MsgIdTalker
p95.d
int
```

游戏侧还使用 EmojiInfo 的12个字段（md5/size/content/name/svrid/catalog/reserved3/reserved4/groupId/source/designerID/thumbUrl）及既有游戏结果语义；艾特侧只取同一 sender，不应额外申请游戏字段状态或DEX租约。SharedGameEmojiTargets 仅准入两个真实owner，继续占一个物理共享分区。游戏外层、艾特内层，原宿主至多一次，异常语义与独立关闭保持。

精确sender、DEX备用候选及共享准入须一致：不能只让游戏侧校验完整合同，艾特侧直接返回仅能resolve的 Method；不能把形状相同但未经共享合同授权的重命名候选静默变成另一条独占 Hook。该路径源码已复核，最终check_game_emoji.py十套检查退出0；仍不等于微信实际发送已验收。

## 4. 全部功能需求映射与门禁

运行接口为 `FeatureEnvironment(profile,Set<HostCapability>)` → `FeatureRegistry.apply(config,environment)`。`FeatureDefinitions.requirementsFor` 使用穷举 switch，为每个真实 ID 提供 `FeatureRequirements`，default 明确拒绝；`CapabilityRequirement` 区分 required 与带 missingBehavior 的 optional。以下是当前生产表，不把盘点中发现的潜在消费自动写成已登记需求。

L=LEGACY_CONTRACTS，D=DIRECTORY，X=DEX，H=HOME_BAR_RENDER，G=GAME_EMOJI_SEND。当前表全部为 required，未使用 optional。对 V8078_3180，下列每行只有在列出的集合全部由环境提供、进程允许且配置需要安装时才准入；UNKNOWN 对每行均拒绝。S 表示需求声明源码已核，尚不代表安装成功。

| 功能 ID | V8078_3180 当前必需能力 | UNKNOWN | 本轮证据 |
| --- | --- | --- | --- |
| home_capsule_list | L | 拒绝 | S |
| disable_hot_update | L,X | 拒绝 | S |
| multi_voice_forward | L,D | 拒绝 | S |
| multi_voice_merge | L,D | 拒绝 | S |
| voice_to_text | L | 拒绝 | S |
| voice_preview | L,D | 拒绝 | S |
| voice_playback_takeover | L,D | 拒绝 | S |
| fake_voice_duration | L,X | 拒绝 | S |
| fake_scan_camera | L,X | 拒绝 | S |
| dpi_adjust | L | 拒绝 | S |
| half_screen_album | L | 拒绝 | S |
| message_menu_grid | L | 拒绝 | S |
| me_entry_visibility | L | 拒绝 | S |
| custom_notification | L,D,X | 拒绝 | S |
| input_hint | L,D | 拒绝 | S |
| edit_message | L,D | 拒绝 | S |
| round_avatar | L,X | 拒绝 | S |
| custom_friend_avatar | L,D,X | 拒绝 | S |
| message_bubble | L,X | 拒绝 | S |
| home_text_color | L | 拒绝 | S |
| message_text_color | L,X | 拒绝 | S |
| floating_home_bar | L,X,H | 拒绝 | S |
| chat_time_style | L,X | 拒绝 | S |
| monet_color | L | 拒绝 | S |
| floating_group_statistics | L,D | 拒绝 | S |
| friend_direct | L,D | 拒绝 | S |
| floating_chat_header | L,X | 拒绝 | S |
| floating_chat_footer | L,X | 拒绝 | S |
| sns_anti_recall | L | 拒绝 | S |
| sns_card | L | 拒绝 | S |
| sns_fake_like | L,D | 拒绝 | S |
| sns_fake_comment | L,D | 拒绝 | S |
| sns_fake_forward | L,D | 拒绝 | S |
| pinned_groups | L,D | 拒绝 | S |
| home_side_panel | L,D,X | 拒绝 | S |
| four_page_immersive | L,X | 拒绝 | S |
| home_extension | L,D | 拒绝 | S |
| quick_terminate | L | 拒绝 | S |
| quick_settings | L | 拒绝 | S |
| game_emoji_result | L,X,G | 拒绝 | S |
| chat_toolbar | L,D,X | 拒绝 | S |
| message_forward | L,D | 拒绝 | S |
| swipe_quote | L,D,X | 拒绝 | S |
| mention_extension | L,D,X,G | 拒绝 | S |
| anti_recall | L | 拒绝 | S |
| auto_redpacket | L,D | 拒绝 | S |
| red_packet_details | L,X | 拒绝 | S |
| auto_transfer | L,D | 拒绝 | S |
| custom_balance | L,X | 拒绝 | S |
| quick_read | L,D | 拒绝 | S |
| remove_restrictions | L | 拒绝 | S |
| new_group_mute | L | 拒绝 | S |
| group_member_history | L | 拒绝 | S |
| member_title | L,D | 拒绝 | S |
| group_nickname_width | L | 拒绝 | S |
| group_rename_monitor | L,D | 拒绝 | S |
| real_name_tail | L,D,X | 拒绝 | S |
| group_leave_monitor | L,D | 拒绝 | S |
| conversation_analysis | L,D | 拒绝 | S |
| script_plugins | L | 拒绝 | S |
| profile_extension | L,D,X | 拒绝 | S |
| message_details | L,X | 拒绝 | S |
| auto_cache | L,D | 拒绝 | S |
| auto_original_image | L | 拒绝 | S |
| auto_merge | L | 拒绝 | S |
| auto_view_original | L | 拒绝 | S |

上表服务依赖已补入 Java/Kotlin 及包装/动作/备用路径：当前 DEX 为23项，DIRECTORY 为30项，HOME_BAR_RENDER 为1项；包括游戏/通知的DEX备用、PaymentDirectory间接消费者及 quick_read。所有旧业务自身的固定方法、字段、数值资源和对象协议仍显式归 L，尚未逐签名拆分；补齐租约需求不等于这些旧合同已全部迁移。后续若新增动作或备用路径，应同时核对声明、实际租约和缺能力关闭行为。

FeatureContext 提供 `hostProfile/supports/requireHostCapability`，兼容能力检查不替代预算租约。Registry 在安装前判定全部 required；optional 缺失标 PARTIAL 并交给安装器执行声明的降级行为。`featureStatuses` 将准入与生命周期分离，经 `runtimeState()` 接入已有诊断；不能把 AVAILABLE 当 ENABLED。旧 long 入口保留为历史夹具路径，生产运行时必须使用经过识别的 environment，不能用 long 入口绕过档案识别。

不支持的档案、缺少必需能力、进程不允许、关闭/等待/失败应各自保留原因。诊断通过 `featureStatuses().runtimeState()` 接入已有状态字符串，不以新增历史逐事件日志或轮询代替可读状态。配置目录仍从 FeatureDefinitions 生成，能力拒绝不等于删除功能设置或备份。

## 5. 本轮验证与剩余验收

| 对象 | 源码/文档 | 合同/身份 C | 真实管理器本地替身 J | Android/R8 A | ART/业务 D | 长期性能 P |
| --- | --- | --- | --- | --- | --- | --- |
| 基准66定义→66绑定→盘点66行 | 已核对，missing/extra/duplicate为空；文档检查退出0 | 不适用 | 不适用 | 不适用 | 不适用 | 不适用 |
| 精确构建档案/loader来源/缓存隔离 | S；实际接口已读，SDK37身份定向javac退出0 | check_host_build.py（实际APK inventory + Android/dalvik替身）及3套core检查退出0 | 缓存/loader更换定向夹具通过；非ART | 未执行 | 未执行 | 未执行 |
| 全功能显式需求/状态原因/旧long入口收紧 | S；66项需求与绑定/文档集合等价；L66/D30/X23/H1/G2 | 4套core及追加需求后能力定向套件退出0 | 生产Registry/Controller+安装回调/资源夹具，非66真实业务安装器 | 未执行 | 未执行 | 未执行 |
| GAME_EMOJI_SEND 两消费者及共享分区 | S；实际adapter及两个消费者已读 | check_game_emoji.py十套全PASS退出0 | 真实生产适配器/管理器配宿主与Android/API102夹具；非ART | 未执行 | 未执行 | 未执行 |
| 其余legacy资源/签名/对象合同拆分 | 盘点覆盖；未逐项迁移 | 分批待实施 | 旧有效证据按功能文档保留，本轮变化仍需针对检查 | 未执行 | 本轮未执行 | 未执行 |

文档作者只修改本文件及盘点文档；不改生产代码、不改 AGENTS、不运行 Gradle/APK、不操作微信、不提交推送、不清理或重置共享工作树。预算未由文档调整；生产新增持有/租约/计数由实施者核算并在统一交付写出。

主代理本轮最新预算回执：66项；缓存准入权重总额 **931538056 / 931570824 B**，余 **32768 B**（不是进程RAM实测）。独占修改541、通用句柄1367、owned511、能力租约69、task147、缓存条目22982、after252、session1666。该数值是当前工作树快照，不能用历史855MiB等记录替代，也不证明长期内存/流畅度。SettingsEntry独立scope为7槽（owner、联系人传输、分组picker、四条原生Hook），不进入任一业务功能的预算。

本轮文档检查已退出0：定义构造66、RuntimeFeatures绑定66且唯一、requirementsFor穷举66、inventory66行、matrix66行，五方ID集合无缺失/额外；矩阵每行能力集合与真实switch一致（mismatches={}）；两文档相对链接有效；`git diff --check -- docs/HOST_ADAPTATION_INVENTORY.md docs/HOST_COMPATIBILITY_MATRIX.md` 无输出。未据此提升生产C/J状态。

## 6. 独立集成复核

原两处主体缺口已在源码修正，生产行为仍需相应回执：

1. **健康代 resume 已加入 worker 身份检查。** HostRecoverySignals 在 needed=false 时调用独立 resumed 回调；主/子进程用普通控制槽和 AtomicBoolean 合并入队。主进程 hostCurrent=true 直接结束，不读取ConfigProvider、不重装业务；失效才退役设置入口并刷新为UNKNOWN。原先健康resume漏验的调用链已补。
2. **设置入口已隔离为独立7槽retry scope。** HostRuntime.prepareSettingsEntry 将owner、联系人传输、分组picker和四Hook放入 settingsResources；安装前复验身份。失效先close入口使transport失效，再close scope，禁止后续安装。普通刷新能重试留存的失败清理。

复核追加发现的三项失败路径也已由主代理修正，文档作者复读确认：

- 子进程checkHost直接提交普通控制槽，并在RejectedExecutionException时复位hostCheckPending；后续resume可再次尝试检查。
- 设置proxy handler在owner.closed时，非抽象方法调用super、抽象方法返回对应停用值；构造器Hook检查closed才挂handler，factory在实例构造后再次检查，阻断关闭后的旧入口行为。
- settingsResources通过resources.acquire登记DeferredCleanup包装，cleanupComplete要求子scope已关闭且size为0。父scope获得Slot，子scope失败清理仍保留父账本责任，不增加7槽或虚报释放。

本节源码整改已复核，主代理转交host_runtime_status与settings_entry_late定向退出0回执，覆盖健康resume合并、设置scope关闭、四unhook失败重试、旧proxy及constructor中途关闭。子进程队列拒绝复位目前为源码证据；不把上述夹具扩大为微信ART或所有运行时失败路径已穷尽。66项需求集合、租约声明和文档校验亦不能代替真实设备验证。

## 7. 可复核源码入口

- [HostProfile](../core/src/main/java/com/nice/mm/core/host/HostProfile.java)、[HostBuildInfo](../core/src/main/java/com/nice/mm/core/host/HostBuildInfo.java)、[HostIdentity](../core/src/main/java/com/nice/mm/core/host/HostIdentity.java)：档案及来源模型。
- [HostEnvironment](../runtime/src/main/java/com/nice/mm/runtime/host/HostEnvironment.java)、[v8078构建证据](../runtime/src/main/java/com/nice/mm/runtime/host/versions/v8078/HostBuildEvidence.java)、[能力manifest](../runtime/src/main/java/com/nice/mm/runtime/host/versions/v8078/HostCapabilityManifest.java)：实际识别与环境生成。
- [HostCapability](../core/src/main/java/com/nice/mm/core/host/HostCapability.java)、[FeatureEnvironment](../core/src/main/java/com/nice/mm/core/feature/FeatureEnvironment.java)、[FeatureRequirements](../core/src/main/java/com/nice/mm/core/feature/FeatureRequirements.java)、[FeatureDefinitions](../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java)：能力与穷举需求声明。
- [FeatureRegistry](../core/src/main/java/com/nice/mm/core/feature/FeatureRegistry.java)、[FeatureStatus](../core/src/main/java/com/nice/mm/core/feature/FeatureStatus.java)、[FeatureContext](../core/src/main/java/com/nice/mm/core/feature/FeatureContext.java)、[RuntimeFeatures](../runtime/src/main/java/com/nice/mm/runtime/RuntimeFeatures.java)：准入、生命周期、诊断和真实安装绑定。
- [GameEmojiAdapter](../runtime/src/main/java/com/nice/mm/runtime/host/versions/v8078/GameEmojiAdapter.java)、[GameEmojiHost](../runtime/src/main/java/com/nice/mm/runtime/host/gameemoji/GameEmojiHost.java)、[EmojiMentions](../runtime/src/main/java/com/nice/mm/runtime/features/mention/EmojiMentions.java)、[SharedGameEmojiTargets](../runtime/src/main/java/com/nice/mm/runtime/SharedGameEmojiTargets.java)：两消费者及共享合同。
- [RuntimeServices](../runtime/src/main/java/com/nice/mm/runtime/RuntimeServices.java)、[HostRuntime](../runtime/src/main/java/com/nice/mm/runtime/HostRuntime.java)、[HostChildRuntime](../runtime/src/main/java/com/nice/mm/runtime/HostChildRuntime.java)：主/私进程实际运行接入。源码接入仍以本轮检查回执作为C/J证据。
