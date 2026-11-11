# 第1项继续记录：尚未完成

继续时实际核实：/root/Nice 的 HEAD loose object fd6827986c928d6cf47bb1cdb78dab8aee0fa5d1 仍因符号链接权限拒绝读取，git status 未成功，不能声明差异核准。保留全部历史文件。未进入第2项、未提交推送、未运行Gradle或构建APK。

本轮修改：
- PaymentFavoriteSender 下载调用由主线程改为 FeatureContext.submit 共享工作线程。宿主 tc2.s2.F0(m3,boolean) 反汇编显示其修改 itemStatus 并遍历调用 B0/D0，不能在主线程执行。
- 收藏下载重查改为从入队时起 elapsedRealtime 60000ms 截止，主线程定时回调和工作线程执行前均检查截止，队列拥堵不再延长重查预算。该限制不等同于强制中断已进入的宿主调用。
- PaymentVoiceCodec 在原生时长查询返回后检查 active/interrupted，关闭后不继续发送；原生接口本身仍无法强制取消，预算许可保留至真实调用退出。
- check_payment_sound.py 删除早于真实头像接入的旧 notifier/avatar 替身编译段；生产通知与头像编译由 check_payment_rules_compile.py 覆盖，未移除铃声行为回归。

本轮 terminal 工具报告返回0：
- check_payment_rules_compile.py --android-jar /usr/lib/android-sdk/platforms/android-36/android.jar --kotlin-libs /tmp/pl-kotlin-libs -> media-deadline-sdk.log（最后一次覆盖最新收藏线程修改）。
- check_payment_sound.py -> media-sound-current.log；check_payment_toast.py -> media-toast-current.log。均已读取PASS内容。
- check_payment_video_runtime.py、check_payment_reply_runtime.py -> media-video-current.log、media-reply-current.log。
- check_project.py -> media-project-current.log，已读取PASS内容。
- check_payment_source.py、check_payment_sql_transactions.py、check_payment_database_runtime.py -> media-source-current.log、media-sql-current.log、media-database-current.log。
- check_payment_ui.py、check_payment_notifications.py、check_payment_silent_runtime.py -> media-ui-current.log、media-notifications-current.log、media-silent-current.log。
后两批日志内容仍需逐个读取确认，不能仅凭工具返回0核准（终端出现过输出/状态异常）。

重要：历史 media-sound.log 实际是行为回归通过但旧SDK编译段缺 PaymentAvatarLoader 而失败，media-toast.log 当时不存在；已更正，不得沿用摘要中全部通过的推断。

下一步继续第1项：读取最新专项日志确认结果；收藏下载/语音/VFS资源生命周期和完整媒体签名/回滚核准；原生不可取消边界如实记录且审查预算；数据库事务与领取/展示最终来源逐项对照；最终必要联合检查与证据。第1项门槛仍未全部满足，核准0/3。
