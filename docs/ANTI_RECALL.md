# 无视撤回

> 历史验收更新（2026-11-11记录）：用户已明确确认第4、5项实机通过，历史五项清单5/5，见[历史验收确认](HISTORICAL_ACCEPTANCE.md)。本文3/5及相关待验收描述保留为当次交付或独立专项的证据边界，不代表历史五项的当前完成数；本次未回填逐项测试、量化性能或Android/R8结果。

版本：Nice 1.0.6（15）。适配微信 8.0.78（3180）主进程，功能默认关闭。
只读参考 pl dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 的防撤回、DynamicRecallStore 和 DynamicRecallRuntime，未修改 pl。

## 功能与配置

全部设置经 AntiRecallSettings → FeatureDefinitions → 统一 Schema、配置传输和备份恢复。

| 设置 | 默认值 | 行为 |
| --- | --- | --- |
| enabled | false | 无视撤回独立开关 |
| keep_self | false | 自己撤回成功后保留本地原消息，服务端撤回请求保持执行 |
| notice_marker | true | 原消息旁红色撤回图标及内容半透明，不修改原消息正文 |
| notice | true | 本地系统提示，不发送给对方 |
| notice_text | `{name}撤回了上一条消息 {content}` | 支持四种占位符 |
| notice_time_format | `yyyy-MM-dd HH:mm:ss` | 发送、撤回时间显示格式 |

占位符：`{name}` 撤回者名称、`{content}` 原消息内容、`{sendTime}` 原消息时间、`{recallTime}` 捕获撤回事件时间。
页面提供占位符插入按钮。展开单次替换，不递归解释原消息中的占位符；控制字符清理、原文最长4096字符、非文字消息使用类型摘要。中文或英文撤回文案优先提取名称，缺失时后台查询联系人备注/昵称。
旧备份中的固定提示文字原样保留，不擅自覆盖为新模板；新增字段补默认值。全部用户设置 INCLUDE，撤回身份记录不进入设置备份。
艾特扩展及无视撤回页面已删除说明描述与输入框 supporting text，保留真实控件和操作反馈。

## 核对的原生链路

- 他人撤回：`b41.t.c(String,long,p0,String,String,String)` 提前返回，阻止该路径原消息改写、媒体处理和撤回事件；无效会话和 ID 放行。
- 自己撤回：`modelsimple.d1.onGYNetEnd(int,int,int,String,network.y0,byte[])` 成功回调建立线程内目标作用域，仍执行原生回调和完成通知；失败回调原样执行。
- 目标作用域内拦截 `d1.J`、`b41.aa.f(e9,boolean)`、`rn3.p1.d(e9)`、`f9.Qc(long,e9,boolean)`，保护本地消息、媒体处理与存储；`setType/k1/v3` 防止内存对象被改成撤回副本。
- `RevokeNativeMsgEvent` 的发布仅在成功目标作用域内阻断。针对 3180 的 `modelsimple.b1.run` 有效消息延迟覆写予以阻断；`c1.run` 保留视频服务端重试，在消息目标作用域内保护本地内容。这两个专用类只在保留自己撤回开启期间安装。
- WCDB/Android SQLite `update/updateWithOnConflict` 只在成功目标作用域、message 表及准确 `msgId=?` 匹配时阻断；无主线程数据库回查。
- 系统提示经微信 `xw3.n.e.get()` → `xw3.l.a(talker,content,"")`，共享作用域 Hook 覆盖 `b41.aa.n` 的时间和 `f9.yb` 的 reserved；检查真实 msgId 和落库身份。详见 SYSTEM_MESSAGE_REPAIR.md。
- 图形标记使用 `viewitems.b0.o(h0,gk5.d,String,e9)` 成功后的共享观察，读取 h0.convertView/clickArea；与艾特头像提醒共用物理 Hook，两个功能独立租约及异常隔离。

## 资源、持久化与性能边界

所有 Hook、缓存、任务、平台适配器由 FeatureContext 持有，配置重载先关闭旧代；安装失败回滚。功能定义资源上限32（1.0.8修正完整子功能预算，见ANTI_RECALL_COEXISTENCE.md），底层句柄单功能32/全局512，修改目标全局64。
撤回任务单功能最多4个在途，重复目标合并，超限记录受限错误且核心他人撤回拦截保持执行；共享线程2、队列32，空闲无轮询。
记录每账号最多8192条，每条含会话摘要、localId/serverId；账号文件及会话使用摘要，无聊天内容。磁盘文件最大262152字节，后台同步写临时文件后原子替换；缓存按约385KiB计费，单功能总上限1MiB。
查询使用有序身份索引排除普通消息，再核对完整身份；最多64个弱可见行绑定，回收、复用、关闭移除 overlay/监听并恢复原透明度。不做页面树扫描、逐帧定时任务或媒体复制。
磁盘读写不占用供聊天绑定查询的锁；少量数组复制/索引更新仍需同条件实机测量。

## 验证与交付边界

本地 `scripts/check_project.py`：架构/资源守卫、九组纯 Java 回归、模板单次展开/空值/时间回退、配置备份和旧配置迁移通过。
`scripts/check_runtime.py`：SDK36/官方 API102 定向编译及宿主替身检查通过，包括成功自己撤回的完成回调和本地保护、失败放行、作用域清理、20次启停；标记账号/会话隔离、去重、持久化重开、8192容量及损坏拒绝；双功能绑定共享、异常隔离、安装回滚。
证据见 evidence/anti-recall-expanded-local.txt 和 evidence/anti-recall-expanded-native.txt。测试宿主替身仅位于 src/test，不打包进运行库。

未运行本地 Gradle，未本地构建 APK。Compose/Lint/R8/签名 APK 由推送后的 CI 验证。新版实机验收尚未完成：文字/图片/语音/视频/表情/文件的自己撤回及媒体可用性、标记位置/淡化/复用/冷启动、两种提示显示/排序/去重、单开及与艾特扩展同时开启、切换账号、备份重装和至少60分钟滚动性能与内存趋势均待验收。
不能恢复开启前已撤回内容或已删除媒体；停用后已保留消息、系统提示与标记身份记录保留，图形及淡化随功能释放。

1.0.19（28）：修复历史撤回标记冷启动恢复缺口。原实现只在功能安装时加载一次账号记录，失败后只有新撤回路径再次加载。新增归属FeatureContext的共享页面恢复观察，恢复时提交后台账号加载并刷新已绑定行；AtomicBoolean合并在途请求，数据库与存储操作在工作线程执行并与撤回写入串行，主线程不获取该I/O锁，不增加轮询。相同账号由RecallRecords直接复用内存，账号切换清理后加载对应文件。生产RecallNotices/RecallRecords回归覆盖启动账号为空、恢复账号后不新增撤回和提示即恢复历史记录、账号切换和切回。项目检查及SDK36/API102检查退出0。未运行Gradle、未构建APK，实际微信首次进入聊天的淡化与标记仍待验收；历史总进度3/5不变。证据见docs/evidence/recall-recovery。
