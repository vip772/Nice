# 宿主档案与能力适配：本轮交付审查

基准：`dev2@8c2efaa876b2c37f9b08ee8707ee2030b36f274e`，2026-12-14。本轮先完成[源码盘点](../../HOST_ADAPTATION_INVENTORY.md)，再实施档案、能力准入与一个纵向试点；完整66项当前能力表及证据解释见[兼容矩阵](../../HOST_COMPATIBILITY_MATRIX.md)。本文记录共享工作树交付，不证明已提交/推送，不以本地检查代替设备验收。

## 范围与最终行为

- 新增`HostProfile`与受审构建证据；生产识别不再只凭3180 long值。唯一登记档案V8078_3180要求包名、单APK大小/ZIP entry数、17项有序DEX name/size/CRC inventory及实际loader来源匹配。未知构建、额外split、补丁或不明loader来源拒绝；ZIP CRC不是签名或抗篡改证明，不新增启动全量哈希。
- `FeatureEnvironment`、`FeatureRequirements`与required/optional合同接入生产Registry/Controller、主进程及已登记私进程；显式列出66个真实功能需求，未知ID拒绝。缺required不安装，缺optional保留PARTIAL原因，失败清理继续优先显示FAILED。旧long入口只保留历史夹具用途。
- 需求总数L66/DIRECTORY30/DEX23/HOME_BAR_RENDER1/GAME_EMOJI_SEND2；补齐直接、包装、Java/Kotlin、动作及备用租约消费者。兼容合同`HostCapability`与资源租约`HostCapabilities/CapabilityKey`分开；需求声明不提前打开目录/DEX/图形服务。
- GAME_EMOJI_SEND作为唯一纵向试点，`v8078.GameEmojiAdapter`供筛子猜拳及艾特扩展共用。`sj(String,EmojiInfo,e9,MsgIdTalker,p95.d,int):void`要求公共、非静态、非抽象，游戏外层/艾特内层及一个物理共享分区保持。游戏字段与DEX备用仍保留自身校验；试点通过不代表两个功能其余业务合同已迁移。
- 健康resume通过有界普通控制槽和atomic合并在worker复验身份；身份正常不读ConfigProvider、不重装业务。主/子进程队列拒绝复位；身份失效退役旧代，目录/DEX不能靠相同version继续准入。
- SettingsEntry独立7槽retry scope（owner、联系人传输、分组picker、四Hook），安装前复验身份。失效先停transport再清理；关闭后的handler/constructor/factory隔离迟到调用。父scope经acquire/DeferredCleanup Slot保留未完成子scope责任，失败unhook不虚报释放。

## 独立复核与证据

文档作者未修改生产代码。复核发现并转交健康resume漏验、设置入口未随身份退役，以及修复过程中的子进程拒绝标记、proxy迟到回调、嵌套scope失败账本缺口；主代理整改后已逐段复读确认。未发现足以据当前源码继续阻塞的同类未修复项；该结论仅限上述调用链。

| 检查 | 当前回执与范围 |
| --- | --- |
| 五方66项集合/能力行/链接 | 文档作者检查退出0：定义、绑定、requirements、盘点和矩阵均66且唯一；L66/D30/X23/H1/G2逐行等价；相对链接有效；两文档diff --check无输出 |
| 实际APK构建身份 | 主代理转交`check_host_build.py --host-apk '/sdcard/1A-Nice修复日志/微信8078.apk'`退出0；实际ZIP inventory及HostBuildChecks/HostFoundationChecks/DexExactMethodsChecks，Android/dalvik为明确替身 |
| 核心能力与生命周期 | FeatureCapabilityChecks/FeatureFoundationChecks/FrameworkChecks/FeatureContextChecks退出0，最终追加依赖定向重跑亦退出0；生产Registry/Controller及资源/安装回调夹具，不是66业务安装器实机同开 |
| SDK/API102/Compose | `check_payment_page_sdk.py`退出0，输出`/tmp/nice-host-adaptation-sdk-final`，1084生产输入无变化/重复；有既有Kotlin warnings；不是Gradle/R8/APK |
| 状态与诊断 | `check_host_runtime_status.py`退出0，健康hostCheck 20次合并1slot及settingsResources closed；`check_logging.py --json-jar /tmp/join-json-20240303.jar`全套退出0，含26UI与PARTIAL矩阵 |
| 设置入口迟到与清理 | `check_settings_entry_late.py`44断言退出0，四unhook失败重试、旧proxy及constructor中途close；Android/API102夹具，非ART |
| 完整project最终重跑 | `check_project.py`接入版本泄漏guard后再次完整退出0，日志`/tmp/nice-host-adaptation-project-ci-final.log`。首轮退出1在MessageMenuGrid旧静态apply(...version)守卫，按生产environment接入更新后通过；后续guard接入无生产变更 |
| 恢复信号及版本泄漏 | `check_host_recovery_signals.py`与`check_host_version_leaks.py`退出0，含700 paired events、合并与清理等夹具场景 |
| GAME_EMOJI_SEND完整套件 | `NICE_GAME_SDK_CLASSES=/tmp/nice-host-adaptation-sdk-final python3 scripts/check_game_emoji.py`十套全PASS退出0；旧roster头像与cleanup实际owner退出等待的夹具均已修正，无生产变更；非微信真实发送/ART |
| cold index最终关联 | `python3 scripts/check_cold_start_dex_index.py --sdk /tmp/nice-host-adaptation-sdk-final --host-apk '/sdcard/1A-Nice修复日志/微信8078.apk'`退出0；5个queries冷扫5→热扫0、optional miss、loader及fallback |
| DPI最终关联 | `python3 scripts/check_dpi.py --sdk-classes /tmp/nice-host-adaptation-sdk-final`退出0，五组558/1188/1605/490/5226断言；首轮夹具误要求close恢复480失败，按restart-bound合同改卸钩后native600更新验证 |
| 支付/网络/消息载荷 | 支付joint在最终SDK及`NICE_PAYMENT_RUNTIME_CHECKS=1`下退出0；network_runtime、message_payload均退出0 |
| 媒体最终关联 | `NICE_MEDIA_SDK_CLASSES=/tmp/nice-host-adaptation-sdk-final python3 scripts/check_media_features.py`五suite全PASS退出0，日志`/tmp/nice-media-combination-final.log`；旧82/88/98组合计数因specified mention退役`qh0.p.C`/`x51.q.i`而过期，当前旧80、媒体7共享AddMsg b1合并86、profile10合并96；新增单owner精确集合/分区map/关闭句柄身份及80次reopen |
| 插件最终关联 | `python3 scripts/check_plugin_services.py`最终退出0：stored Bb投影20代/8KiB、room history、真实BeanShell/目录/HostLocators、broker/isolated/watchdog、真实AacCodec容器转换及397 text断言全PASS。首次退出1因普通JVM loader与文本sourceDir无法提供构建证据；仅增加明确`HostEnvironment` reviewed-profile测试替身，保留worker限制，不修改生产识别。APK/loader身份识别由host_build独立覆盖；不是Android/ART验收 |
| Android/R8、APK、微信ART/真实业务/显示 | 本轮未执行，不记通过 |
| 至少60分钟同条件内存/GC/帧耗时 | 本轮未执行，不记通过 |

检查退出0由主代理及执行协作者转交，除文档检查外不声称文档作者重跑。子进程队列拒绝复位为源码复核，尚无专门拒绝夹具回执。插件最终结果已收录；支付两项显式javac列表仅补集中`HostVersions`依赖，原3179拒绝断言通过。

## 当前预算与限制

主代理最新核算：66项；缓存准入权重 **931538056 / 931570824 B**，余 **32768 B**；独占修改541、通用句柄1367、owned511、能力租约69、task147、缓存条目22982、after252、session1666。此为当前工作树准入核算，**不是进程RAM实测**。设置入口7槽独立归runtime，不转嫁给业务功能预算，不扩大共享owner/物理目标上限。

多数功能的固定方法、数值资源、字段、布局及对象协议仍属于LEGACY_CONTRACTS。当前识别和需求层实现使不支持原因及清理责任明确，不等于多版本已支持；也未重新执行全部历史实机验收。实际APK ZIP inventory由身份协作者检查，文档作者未重新逐DEX/Smali审查。未知补丁/loader、运行中替换及新split组合不加入新增支持范围。

身份复验的观测边界：requireCurrent依赖path、size、mtime、package、updateTime以及loader/element身份；缓存复用不重读ZIP。同size/mtime的原地替换、同DexFile内native redefine不覆盖，不能据此保证任意运行中替换均被拒绝。真实ART及hidden API访问尚未证实；来源反射不可访问时识别为UNKNOWN。

本轮不运行Gradle或构建APK、不操作微信或追踪CI；文档协作者不清理/重置共享树、不修改AGENTS。用户最新已授权全部工作完成后统一提交推送；主代理据此统一中文commit并push dev2，实际提交、远端同SHA及clean工作区须以执行回执核验，本文不预写成功。文档协作者不自行暂存/提交/推送。

## 下一批实施方案

1. **先收口当前交付。** 插件最终回执已闭环，保留首次失败与身份替身范围。真实设备按已知档案、未知构建拒绝、健康resume、同开双owner、各自关闭及失败恢复验收；Android/R8和长期性能独立记录。
2. **按真实共享边界拆LEGACY，而非每功能造空adapter。** 优先选择已有精确共享且多owner的聊天绑定、目录读取或头像合同，先列真实签名/字段/资源用途与消费者，再选一条低副作用闭环。新合同只有实际adapter和验证完成后才从L拆出；不凭字符串或同名资源扩大支持。
3. **保持每批有限范围。** 每批只迁一个受审合同族与必要消费者，保留旧owner顺序、原生至多一次、异常语义和独立关闭。验证A→B/B→A、单独关闭、配置重装、窗口/loader变化、失败清理及迟到回调，分别计数物理Hook、订阅、对象及清理债。
4. **新增宿主档案前独立取证。** 收集目标实际APK/loader、DEX与对象语义；识别证据和合同行为分别验收，未知默认拒绝。不能仅补versionCode、放宽共享owner、扩额度或增加轮询代替迁移。
