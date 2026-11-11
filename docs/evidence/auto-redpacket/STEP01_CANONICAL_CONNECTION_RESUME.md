# 第1项续作：canonical原生连接归属

状态：第1项进行中，三项核准0/3；未进入第2项，未提交推送。

现场以独立Git元数据 `/root/workspaces/nice-redpacket-baseline/.git` 配合 `/root/Nice` 工作树核查，dev；历史修改与新增证据均保留。原Git对象仍读取失败。

本轮实现：RedPacketDatabaseHook对Handle.preparedWithMainStatement(String/Statement)添加before观察。依据微信3180的Handle.getDatabase/getCppHandle/isInTransaction/acquireNativeConnectionHandle签名，在目标核心数据库过滤后校验实际原生连接；连接切换或未知事务请求整代重装，不允许旧缓冲事件提交。已有Java事务可建立日志。此实现尚未完成安装前原生事务、全部PreparedStatement失败与后端总资源核准。

实际通过的命令：
- python3 scripts/check_payment_sql_transactions.py：SQL日志与真实内存SQLite保存点交叉检查PASS；仅日志组件，不代表宿主观察验收。
- python3 scripts/check_payment_database_runtime.py：退出0；生产DB观察器明确宿主替身回归，新增两个canonical preparation重载的连接切换断言。
- python3 scripts/check_payment_detection_joint.py：退出0；真实根/状态/主解析/DB日志联合，网络、账户、配置、宿主为明确替身。
- python3 scripts/check_payment_runtime_sdk.py：退出0；平台/config/API102定向编译与RuntimeHookChecks。脚本明确排除未完成的宿主业务，不能称完整红包联合编译。
- python3 scripts/check_payment_hook_inventory.py --decoded /sdcard/Download/wechat8078_decoded：退出0，已加入两个准备入口。全后端候选并集36物理目标，实际仅选择一个后端；最终预算待核准。
- 独立Git元数据diff --check：退出0；新增未跟踪文件另需最终格式核验。

曾有10秒超时，随后数据库专项以60秒限时重跑通过；Hook清单首次漏--decoded参数，不计通过。

剩余严格顺序：完成数据库观察边界与资源核准；领取UI/详情/退出及通知真实头像；文本/at/XML和全部媒体回复真实宿主接入；真实业务和适配器联合SDK编译及范围回归。通知仍引用CustomFriendAvatarStore，回复仍依赖旧WeChatApis/MediaApi/MessageApi，尚未移除。正式配置/设置/安装器留第2项，实机留第3项。未Gradle/APK、无实机与性能结论。
