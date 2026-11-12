> 提交阶段补记：用户最新要求将全部本地修改提交推送；以下“仅本地保存”、旧HEAD及Git状态保留为提交前历史快照，当前交付范围见[提交交付记录](DELIVERY.md)。JNI优化尚未实施，新版实机、Android/R8和长期性能仍待验收。

# Nice 1.0.40 插件管理本地交付记录

版本 **1.0.40（49）**；基准分支 `dev`、HEAD `368a15df140f189d70ad48bfe7cce324bf409a60`。本轮按用户要求保留本地修改，不暂存、不提交、不推送。进入任务时已有的9份验收文档修改保留；旧1.0.39群聊／Hook／Dex／JNI基本实机4/4仍属于旧版。手机只由用户操作，本轮没有操作微信页面、发送消息或删除设备上的演示插件，没有运行Gradle、构建APK或跟踪CI。

本地清单按①现场与依赖核查、②实现与失败路径、③验证及文档证据收尾组织；完成条件是最终检查日志、输入哈希、历史修改保留、链接及Git核验全部落盘。最终结果以[final/summary.json](final/summary.json)和[交付核验](final/workspace-review.json)为准；新版集中实机为0/1，Android/R8和至少60分钟同条件性能待验收。

## 实际变更与运行链

- 页面移除启动选项及手动加载／重载／卸载／刷新，开关经统一配置自动运行；进入／返回、相关配置及状态事件更新，无周期轮询。排序独立持久化并进入设置备份，首项无上移、末项无下移、单项均隐藏。
- 删除确认后先保存未选中状态，经SettingsEntry命令22刷新宿主配置，再确认所选插件的受管资源及isolated Binder真正退出，最后删除外部插件目录。最多1项待删，10秒未释放明确拒绝；超时后worker再死亡不能继续删除。文件失败可能部分删除，私有数据、已加载类及So不随外部目录移除。
- 完整外部目录打包ZIP，包括脚本、说明、Dex、So与空目录。最多256子条目、8层、原始内容和ZIP各32 MiB；拒绝链接、非法ID和特殊节点，CREATE_NEW保留已有输出，取消删除未完成归档。删除先验证整树，再逐项检查链接与取消；保留数量／深度限额但允许移除大文件。
- 微信创建one-shot／immutable PendingIntent，Nice前台页面发送，由用户选择好友并确认。缓存最多4份×32 MiB，24小时仅下次显式分享懒清理，满额明确拒绝。未交付句柄、页面退出、迟到回调和启动失败均主动取消未使用句柄。外部目录里用户自行放入的凭证或报告会随目录打包；没有自动敏感过滤。
- Schema只保留 `enabled`、`selected`、`order`，默认关闭，均INCLUDE。旧Boolean `run_on_start`仅完整校验后丢弃；本地和备份的true／false、非法类型、新写入拒绝及排序往返均做回归。

完整运行链、资源表、文件限制和新版5条集中验收清单见[插件管理说明](../../PLUGIN_MANAGEMENT.md)。

## 生命周期与关键失败条件

SettingsEntry以既有ResourceScope持有专用PluginManagement适配器，复用SharedTasks／TaskOwner；1工作线程、执行加等待共2任务，空闲15秒退线程，入口关闭取消。LIST／SHARE／UNWATCH不额外刷新全量业务配置；DELETE先刷新核对停用，入口关闭后的刷新回调不再派发请求。平台关闭仍可列目录、排序、分享及安全删除，附件未清完不允许绕过。

HostPluginRuntime邮箱保持32项，串行drainer消费。选择、worker死亡、删除超时通过独立待处理状态进入，不因邮箱满丢失；最新选择合并应用，不扩大队列。状态订阅最多1个，UUID和客户端Binder标识，AtomicReference转交所有权；替换、客户端死亡、UNWATCH和运行时关闭逐项解绑，旧token／旧死亡回调不清除新订阅。UNWATCH绕过拥塞邮箱，初次只回一个快照，后续仅内容变化推送。

SettingsModel最多1个在途管理请求，LIST 5秒、删除／分享30秒。退出页面或后台取消列表等待和订阅，代际校验拒绝迟到结果；删除／分享的已受理任务不以页面退出虚报为已取消，结果不能覆盖新请求。删除成功后独立更新显示顺序，不用空删除回执替换列表。

新增生产回归覆盖20轮订阅退出／客户端死亡、旧token与迟到死亡替换、首次单快照、close解绑、满邮箱配置停用与取消、删除超时后worker迟到死亡保留文件、平台关闭管理、选择中拒删、ZIP附件与缓存满／过期，以及在创建分享句柄时关闭入口后的取消。计时、Binder、PendingIntent和OpenSDK均为明确JVM替身，不能代替真实平台验收。

## Hook兼容和间接依赖

功能ID仍为 `script_plugins`，主进程、微信8.0.78（3180）安装限制、FeatureDefinitions预算和真实安装器不变。本轮没有新增或更换业务Hook目标、扩大支付／数据库共享白名单或修改业务拦截顺序。微信分享是显式Intent链，不新增Hook；受管任务、订阅和文件操作归属于管理适配器，不使用红包、收款的去重、统计、支付任务或数据库状态。

现有精确目标、加载器／签名／前后阶段和协作语义继续以[平台兼容记录](../plugin-platform/step5/COMPATIBILITY.md)及其3180库存为准。两条消息入口与红包／收款共享，页面after与艾特／防撤回共享，余额参与全局资源分区，因此保留并最终复验关联安装器、共享目标／预算和生命周期检查。既有66＋余额11＝77个物理目标的两种安装／关闭顺序、80轮全量重开与双向安装失败回滚通过；插件真实安装器另覆盖3个物理目标、20轮重开及零Hook／listener残留。两组记录不能相加冒充所有插件任意同开数。

管理链只读配置并按确认修改本插件选择／顺序和外部目录，分享不自动选择好友；没有读写其他业务的数据库、请求队列或消费状态。运行平台继承host非合作Java/JNI、类与So驻留、可信脚本直接SQL／反射副作用边界；本地隔离与预算检查不代表任意可信脚本自动互不影响。

微信分享原生依据由保留的3180 classes12.dex定向反汇编，DEX SHA256为 `718d9c9bba0ed0fad76ae8bcc35e4fd283c39a5dd7de4f3b5610e4306a8e3fcb`。WXFileObject→WXMediaMessage→Req.toBundle→SelectConversationUI→SendAppMessageWrapperUI的声明及10段指令摘录见[native-share.json](native-share.json)。ShareImgUI的MIME分类3是普通文件、5是GIF；WXFileObject自身media type为6，二者不能混用。静态原生依据和Intent替身均不证明Android页面已打开或文件已发送。

## 本地验证证据

最终生产输入以[inputs.json](final/inputs.json)绑定，605个指定源码／配置／脚本输入前后SHA256一致，输入新增／删除也由最终核验复查。最终七组检查在代码和末尾换行规范化后按同一输入完整执行，不复用变更前结果；此前两批结果仅作历史保留。

| 检查 | 命令 | 本地验证范围 |
| --- | --- | --- |
| project | `python3 scripts/check_project.py` | 配置／备份／迁移、资源生命周期、目录与ZIP／删除、静态约束 |
| services | `python3 scripts/check_plugin_services.py` | 真实管理适配器、解释器、host／isolated服务和新增失败路径；IPC／Android替身 |
| sdk | `NICE_PAYMENT_RUNTIME_CHECKS=1 python3 scripts/check_payment_joint_sdk.py` | 322个真实core/runtime Java和21个Kotlin的SDK/API102联编、相关Hook语义JVM回归 |
| compose | `python3 scripts/check_payment_page_sdk.py` | 真实SettingsModel及全部设置UI／路由SDK／Compose定向编译 |
| script | `python3 scripts/check_plugin_script.py` | 真实BeanShell行为、20轮重开及非合作循环的JVM进程终止边界 |
| status | `python3 scripts/check_host_runtime_status.py` | 真实HostRuntime／控制器／诊断回报；安装器和平台为替身 |
| coexistence | `python3 scripts/check_balance_coexistence.py` | 真实生产安装器、关联Hook、双向关闭／故障回滚／额度和重复启停；宿主／原生入口替身 |

每组退出码、时长与日志见[results.json](final/results.json)，最终执行来源与旧记录边界见[validation-provenance.json](final/validation-provenance.json)。Compose仅有既有EmojiChoiceActivity.onCreate参数命名警告。历史9份文档的原哈希、精确增补／替换重放与最终保留核验见[historical-preservation.json](final/historical-preservation.json)。

## 平台与实机边界

Android Lint、manifest合并、R8、真实Binder／UID／SELinux及退出、Android16后台启动限制、微信好友选择与确认、实际ZIP送达、ART／JNI驻留、真实文件并发和长期内存／帧耗时均待独立验收。本轮没有这些平台运行数据，不报告零掉帧或内存收益。旧1.0.39四组基本实机通过不转记为1.0.40管理功能通过；新版统一按[集中实机清单](../../PLUGIN_MANAGEMENT.md#集中实机验收)验收。
