# 第2项本地验收记录

依据 RESUME_THREE_ITEMS.md 第2项本地完成门槛。第1项能力通过统一设置、正式注册与安装入口接线；第2项已完成，可以进入第3项。核准进度2/3。未运行Gradle、未构建APK、未提交推送；第3项尚未启动。

## 已交付

- ConfigCodec v2长度前缀UTF-8及v1兼容；全量红包Schema、默认关闭、presence、名单/规则容量与嵌套规则校验、原子用户更新、统计重置及统计变化不重装。
- 配置与附件归档、摘要/路径/容量/引用一致性验证、恢复暂存及失败回滚。已知旧格式沿用已有支持；未知amount_state或未知数据库结构拒绝并保留原数据。
- Material3页面、分类与搜索、开启数量、返回层级、规则模板/绑定/独立覆盖、多步骤及媒体导入与回复发送路径。
- FeatureDefinitions、RuntimeFeatures、AutoRedPacketFeature正式注册：微信主进程3180、默认关闭、配置重装、恢复请求、失败回滚和关闭。
- Session源码上界67/96；通用资源34/64，Hook目标上限32。预算详细依据见step2/SESSION_BUDGET_REVIEW.md。

## 本地证据与范围

日志位于step2目录，各PASS仅适用于注明范围。

| 证据 | 结果与范围 |
|---|---|
| continuation-results.json | 八组已有检查全部返回0，含配置编码、归档、规则、客户端、根生命周期、项目守卫与联合SDK |
| restore-runtime.log | 实际ConfigStore/PaymentMediaStore/归档代码：AtomicFile提交失败、SQLite替换接口失败注入、原配置保留、新附件回滚、两实例并发恢复后引用/摘要一致及暂存清理；Android和SQLite为明确测试替身 |
| config-installer-joint.log | 实际Schema/归档恢复到生产AutoRedPacketFeature、实际Registry/Context/Session；默认关闭、失败后恢复、统计不重装、设置重装和关闭；宿主、配置传输及业务根为明确替身 |
| installer-runtime.log | 正式安装器开关复核、失败回滚和重装边界 |
| archive-session-boundaries.log | 实际Session在67个资源获取位置逐个失败回滚、重开、重复关闭；资源为合成句柄 |
| joint-runtime-final.log | 全部135 Java+7 Kotlin真实生产源码SDK/API102联合编译，并执行真实RuntimeServices/API102代理回归：跨实例预算、拒绝清理、失败释放占额及重试 |
| all-ui-final.log | 实际SettingsModel与全部设置UI/路由Compose编译 |
| directory-final.log | 实际账户适配器身份变化、不可用、合并恢复请求和迟到关闭回归；宿主/队列替身 |
| amount-final.log | 已知SQL布局迁移、去重、事务、并发、epoch与拒绝边界SQL模型 |
| root-final.log、reply-final.log | 生产根安装回滚/关闭并发与实际回复编排、去重、容量、拒绝和迟到关闭；外部依赖替身 |
| media-cache-integrity.log | 生产媒体发布及复用摘要校验、篡改拒绝、关闭拒绝与容量边界 |
| project-final.log | 项目静态与core行为检查通过 |

最终git diff --check通过，使用既有独立git-dir；原Git元数据修复及远程核对留第3项。

## 媒体持久数据的最终语义

Nice附件与微信发送输入各自最多64件、单件100MiB、总256MiB。成功发布的微信输入是有界持久数据，内容寻址复用且复用校验摘要；关闭拒绝新读取，已发布文件保留给异步宿主消费。没有可靠完成信号时不提前删除，不使用定时清理或盲目LRU。容量满明确拒绝新增，页面已展示约束；由宿主应用数据清理释放。调用结束不保留流、缓冲缓存、线程或轮询。此决策不代表文件会在功能关闭时删除，也不承诺无限更换附件。

## 第3项边界

本地分层回归与真实源码联合编译不能替代Android Provider权限/文件描述符、实际SQLite事务、原生Hook完整安装计数及真实宿主异步媒体消费验收。第3项负责全量业务复核、统一提交推送与一次性实机交付，Android/R8与实机性能另列。尚无实机功能及60分钟性能/内存验收结论，不宣布整体完成。
