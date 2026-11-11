# 第1项范围核准与第2项接口交接

本文件依据 RESUME_THREE_ITEMS.md 的第1项本地门槛核准，历史记录按当时状态保留。本地证据和宿主签名不代表设备验收。正式配置、页面、安装器属于第2项；Android/R8与宿主/性能验收属于第3项。

## 数据库观察
- 生产 RedPacketDatabaseHook 在选定数据库的三个 canonical 写入方法观察成功结果；失败和零变更不派发，外部数据库先过滤。compat 写入前记录对应 wrapper，其线程本地事务栈用于识别安装前已存在的 Java 事务。
- core Handle 两个 preparedWithMainStatement 重载使用实际 receiver 的 getDatabase、getCppHandle、isInTransaction 和 acquireNativeConnectionHandle；不以新建 Java Handle 身份代替原生连接。3180 smali 显示两个入口均在同一 receiver 的 mainStatement 上准备；compat canonical insert/update/delete 与原始SQL均到达这些入口。check_payment_canonical_smali.py 固化真实签名与调用证据。
- 原始 SQL 控制在成功执行后更新日志；BEGIN/SAVEPOINT、RELEASE、ROLLBACK TO、COMMIT/ROLLBACK 与嵌套边界由 PaymentSqlTransactions 维护。连接变化、未观察到的原生事务、失败执行与不一致状态丢弃缓冲并请求重装，不猜测提交。安装前纯原生事务无法恢复此前保存点栈，明确丢弃该窗口并等待新代，避免错误提交。
- check_payment_database_runtime.py、check_payment_sql_transactions.py、commit_buffer、detection_joint、directory/groups/message/root_lifecycle 分别覆盖成功/失败/嵌套/保存点、既存Java事务、连接切换、账户替换、恢复、群基线、入退群及主/兜底去重；宿主替身与内存SQLite范围见各日志。原生运行仍交第3项。

## 领取与展示
- RedPacketSilentHandler 使用真实客户端请求与回调适配，保留普通及Union业务、拒绝恢复、状态身份与迟到回调隔离；silent_runtime、state、stats_runtime、network_runtime/network_smali、scene_types 验证相应范围。
- RedPacketUiAutomator 接入真实反射和受管页面资源；领取按钮已就绪立即点击，未就绪使用可移除布局监听，轮询仅弱持有Activity；ui_business覆盖成功金额/回执、失败、页面退出，ui覆盖资源与拒绝边界。真实页面行为留第3项。
- NotificationCenter/Notifier/TemplateFormatter 使用真实目录、PaymentAvatarLoader、Sound/Toast/Notification资源；模板规则与只读来源对照，通知/铃声/Toast专项与SDK编译覆盖本地门槛。系统权限、通知显示、头像网络和铃声实际效果留第3项。

## 回复与来源对应
- RedPacketAutoReply 保留规则选择、祝福语、群绑定、多步骤、文本/@/XML及图片/语音/视频/表情/文件/收藏模式。规则/过滤/模板/祝福选择的来源比对见 source-manifest 与 check_payment_source.py；hash检查仅证明列明规则，不代表全行为。
- 文本/@：PaymentTextSender 构造3180原生请求；XML：PaymentXmlSender 构造宿主消息对象并交付发送；图片：PaymentImageSender 调用真实服务。
- 文件：PaymentFileSender 限100MiB，宿主发送拒绝/异常时删除本次创建文件；表情：PaymentEmojiSender 限10MiB，本次创建文件失败回滚。成功交给宿主后文件生命周期由宿主拥有。
- 收藏：PaymentFavoriteSender 按本地ID读取当前账户收藏，普通类型走原生发送；小程序解析XML并构造真实WXMiniProgramObject。语音先宿主标准路径，再有限字段扫描，保留T/Z数据ID评分、缩略图降权与音频后缀偏好；VFS物化上限10MiB/15秒，60秒总下载等待，账户变化/关闭/拒绝释放待办。fallback已测试循环对象图。
- 语音：PaymentVoiceCodec 保留来源AAC/Silk编解码与两种ARM JNI库，单并行转换；准备阶段60秒检查，临时文件失败删除。PaymentVoiceSender 创建原生记录、复制、完成及上传，未交付则调用宿主删除。JNI执行期间无可证实强制取消接口，限额保留到调用真正返回，不承诺60秒强行中止native。
- 视频：PaymentVideoSender 受管记录、主线程完成及独立有限清理池；排队拒绝、关闭后取消、完成失败及清理失败保留预算，允许重复关闭重试。video_runtime覆盖上述分支。
- 延迟回复在实际发送前通过TemplateFormatter共享目录再次verifyAccount，覆盖全部模式；reply_runtime新增账户变化拒发断言，保留多步骤/容量/重入关闭和任务拒绝测试。
- 生产路径未保留t.mma/WeChatApis/CustomFriendAvatar依赖，真实core/runtime全部131 Java与7 Kotlin联合SDK/API102编译，不含宿主生产占位或编译替身。

## 资源与正式接线
- SharedTasks/FeatureContext承担工作线程、拒绝及代际关闭；队列、状态、hook、通知/UI/声音与媒体活动资源有明确容量，资源预算脚本及组件行为回归核对。声明候选并集36物理目标/57订阅，非同时安装；compat选定后端28目标/39订阅，低于32目标/48订阅声明限制。第2项必须以正式Session再核准实际安装总量。
- 第2项使用 RedPacketHooker、RedPacketSettings/PaymentConfiguration、ManagedPaymentConfiguration、PaymentDirectory、PaymentResources、PaymentHookRegistry、PaymentConfigClient/Protocol和AmountStore 接口完成正式配置/备份/页面/安装器组装。当前业务不作为正式已可用入口发布。
- 宿主方法已交付成功后的异步网络失败由宿主处理；不能撤销已交付消息。原生事务未知窗口选择丢弃并重装；清理调用持续失败时保留预算以阻止无限新增。原生JNI/平台阻塞不能由Java层强制终止。

最终检查命令、返回码与日志hash以 step1-acceptance-results.json 为准；全部返回0后方可核准本项。无Gradle/APK/R8、无设备行为及长期性能结论，未提交推送。
