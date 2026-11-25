> 后续整合：用户已授权拉取远端并提交推送，当前交付版本1.0.118（127）；新整合验证与状态见[交付记录](DELIVERY.md)。下文不提交及旧HEAD为原移植阶段快照。

# 系统时间样式移植审查

本轮清单：①现场与完整运行链核查，②移植与 Nice 接入，③允许的本地验证与工作区交付；源码 3/3。实机验收 0/1（未操作手机），Android/R8 和长期性能待验收。用户最新授权明确“完成后说明，不提交推送”，本轮不暂存、不提交、不推送。

## 基准与来源

- Nice 起始 dev/1aa2544，工作区干净。联网发现远端新增悬浮扩展提交，先 fast-forward 到 dev/460b859c1bf6a41301eccd312ce5d63c5a623565，再开始修改；包含远端已有功能和预算，没有丢弃历史内容。
- pl/dev 678d1bf887926c077eceacdd17f0989f3bd402dc 与当时联网远端一致，工作区干净，只读。
- 已读取 AGENTS、统一功能清单、API102 接入、Hook 协作与统一选择规范。当前用户不提交要求优先于历史默认提交约定。
- 源文件：ChatTimeStyleFeature.kt、ChatTimeStyleSettings.kt、ChatTimeFormatter.kt、SettingsProvider 和 MiuixSettingsPagePart10 对应页面。当前源码三模式，未扩展业务能力。

## 目标、间接依赖与独立性

`chat_time_style`，独立配置、运行状态和资源；版本3180，主进程com.tencent.mm，Application实际ClassLoader。实例声明：`xl5.g.h(vv5.s0,vv5.c,int,int,boolean,java.util.List):void`，成功后处理原生timeTV。既有同目标用户：消息详情（修改、绑定前后状态）与防撤回（成功观察）。上层 adapter.E0/F0 还关联艾特扩展、快捷引用复读，所以复用原消息专项全部直接消费者回归。

只在 SharedChatBindings 精确 item 目标接纳新所有者。消息详情优先作为外层，成功观察不会重复调用宿主；宿主异常原样传播，短路不观察，回调异常隔离。未放宽通用独占，不新增物理目标容量，未修改消息详情或防撤回生产算法。

共享资源按 FeatureContext 分区；1 after、1 runtime 转交，备用再增加1 DEX租约/转交，正常总2句柄，备用总3句柄。缓存登记1 MiB，固定128弱行和128类缓存，无工作任务，无线程或轮询。总声明100237312字节，仍低于96 MiB全局上限，余425984字节。原生UI只写 timeTV 的文字/可见性；消息详情额外标签、消息数据库、账号和发送状态均不写。Monet只改色彩，时间功能不修改色彩、背景、字体或其他设置；未宣称任意脚本副作用或所有功能组合已验收。

热配置只刷新本代持有控件，原样关闭后取消更新与比较恢复；旧代失效、主线程队列拒绝、失败清理保留和下次控制事件重试有测试。原始文本与最后写入可见性均需匹配才恢复；原生复用后的内容保留。清理未完不允许新代覆盖。保守容量拒绝的行保持原生，不淘汰尚需恢复的活行。

二三级页面用现有 Nice Page/MaterialTheme，PaymentChoiceRow统一下拉；MODE/ENABLED原子写入，FORMAT经统一配置更新。三字段均INCLUDE，原样默认关闭，旧备份补默认值；入口、搜索、已开启列表、返回聊天分类同步。版本递增1.0.117/126。

## 本地验证证据

| 检查 | 命令/证据 | 结果及边界 |
| --- | --- | --- |
| 项目与配置、备份、资源、相关全套回归 | `python3 scripts/check_project.py`，[project-final.log](project-final.log) | 退出0；新增三模式完整本地/备份往返、旧备份默认、搜索及长度校验，原项目专项全部通过 |
| 最终工作树SDK/API102＋消息专项 | `NICE_MESSAGE_WORK=/tmp/nice-system-time-final python3 scripts/check_message_details.py`，[behavior-final.log](behavior-final.log) | 退出0；全生产Java/Kotlin重编译、留存3180 DEX哈希/签名和62项消息类型检查通过；未使用skip参数 |
| 全设置UI、SettingsModel与运行时Compose编译 | `python3 scripts/check_payment_page_sdk.py`，[ui-sdk.log](ui-sdk.log) | 退出0；真实SDK/Compose，无Gradle/APK；后续运行时仅去掉一处多余非空断言，已由最终消息专项全量重编译 |
| 初始生产SDK编译 | `python3 scripts/check_payment_joint_sdk.py`，[sdk.log](sdk.log) | 425 Java/244 Kotlin通过；初始快照证据，最终生产内容以behavior-final为准 |
| 中间定向回归 | [behavior-incremental.log](behavior-incremental.log) | 新功能与core按当时工作树编译；复用初始SDK其他类，仅辅助迭代，不替代最终全量检查 |
| 冻结输入与差异 | [inputs-final.json](inputs-final.json)、[result.json](result.json) | 1243项源码/测试/脚本/资源输入SHA256无漂移，git diff --check通过 |

新功能真实安装器覆盖自定义/隐藏/原样、格式有效/空白/无效回退、原生GONE、不新增时间条、复用后的快照、宿主改文字或可见性后的保护、128行容量拒绝和全部恢复；相关目标订阅两种开启/关闭顺序，160次新功能反复启停；原消息真实安装器增加与本功能同开/关闭组合，240次消息详情启停。共享适配器所有直接用户原六种排列、单宿主执行、宿主异常/短路、预/后置异常、跨入口冲突、安装/卸载失败重试仍通过。新功能额外覆盖安装回滚、主线程拒绝、失败清理保留与重试、刷新重试及关闭前排队的迟到更新。

测试边界：Android控件、Looper、宿主对象和API102调用使用既有明确替身；Nice生产安装器、注册器、所有权、预算和共享适配器是真实源码。真实ART、像素、触摸、冷启动状态、60分钟内存与帧耗时没有实测，不以JVM或SDK结果替代。

## 保留失败记录

- 初始2 MiB缓存声明导致全局96 MiB上限拒绝，见project-initial-capacity.log；按实际边界改为1 MiB，未扩大总上限。
- 中间project.log保留新增目录后旧31功能数断言失败；更新为32并新增系统时间搜索检查，最终通过。
- 中间behavior.log保留测试替身无INVISIBLE常量导致测试编译失败；用平台值4补齐该场景，生产代码不受此测试问题影响，最终全部通过。

## 待实机与交付状态

源码清单3/3；本地最终三组检查3/3；实机0/1。没有运行Gradle、构建本地APK、操作微信或跟踪CI。冷启动配置恢复、原生ART Hook、多功能真实像素/触摸和同条件60分钟内存/流畅度仍待统一验收。全部文件仅在Nice工作区，HEAD保持460b859；源pl干净，不提交推送。