# 改名监控验证与整合记录

## 整合前工作树检查

开发基点 `dev@8b2ce2c2a66037dfe2867063f738a371955c65ab`。以下结果针对未提交工作树，不是原提交的测试；统一使用 Java 17，未运行 Gradle 或构建 APK。

| 命令 | 返回码 | 日志（本机） |
| --- | ---: | --- |
| `python3 scripts/check_project.py` | 0 | `/tmp/nice-rename-final/pre-project-frozen.log` |
| `python3 scripts/check_group_rename.py` | 0 | `/tmp/nice-rename-final/pre-rename.log` |
| `python3 scripts/check_payment_page_sdk.py` | 0 | `/tmp/nice-rename-final/pre-sdk.log` |
| `python3 scripts/check_choice_ui.py` | 0 | `/tmp/nice-rename-final/pre-choice.log` |
| `python3 scripts/check_custom_notification_resources.py --work /tmp/nice-rename-final/pre-notification-work --suite budget --suite sharing` | 0 | `/tmp/nice-rename-final/pre-budget-sharing.log` |

项目检查包含 `check_member_title_database.py`：九物理目标，原有720组及新增480组启停序列均通过。注册表核算：449 modifying、1179 handles、465 owned、32 observations、77 unified tasks、21875 cache entries、619741184 B cache、57 capabilities、241 after、4 scoped；缓存准入上限619773952 B，余32768 B。专用改名工作lane与延迟资源另按审查文档管理，不以统一任务数0表示没有线程或延迟任务。

### 失败与重跑的边界

- 首次前台 `check_project.py` 因工具180秒超时被中断，日志 `pre-project.log`；不能算通过。
- 随后后台检查在执行期间遇到末尾换行、无用import和缩进整理，`check_feature_bindings.py` 的输入一致性守卫正确拒绝，日志 `pre-project-retry.log`，返回1。未放宽该守卫；停止修改后完整复跑得到上述 `pre-project-frozen.log` 返回0。
- SDK检查存在既有废弃API等编译警告，返回0不表示无警告。
- 通过后另整理两处Java缩进，不改变业务；远端整合后必须重跑适用检查，整合前通过不替代最终结果。

## 原生与实机边界

静态微信3180声明与Smali证据只能支持目标定位，不证明真实账户、事务提交或ART Hook。专项回归明确使用Android/宿主边界替身；系统消息原生入口返回void，不能当作成功插入回执。资料跳转、真实文本/@/卡片发送、备份恢复后的设备行为、Android/R8、窄屏大字UI及至少60分钟同条件帧耗时/内存/GC/CPU仍待用户实机验收。

## 远端整合、复验与Git状态

- 最终整合基线：`dev@47799a7f3f414c76c0997a355c236454c4f5ff34`，与 `origin/dev` 一致；这次未发现 fetch 后新增提交。远端更新原含新的进退群监控，已保留并合并；本地起始未提交改名监控实现也全部保留。原本地 46 文件于整合前作逐文件字节一致性检查，最终状态备份位于同一固定目录的 `final-worktree/`。stash `改名监控远端整合前保留20261203` 保持不删。
- 共享路径：两个功能使用同一精确 3180 `LuckyMoneyUriSpanHandler.d(View,pb5.n3,com.tencent.mm.pluginsdk.ui.span.z):boolean` 修改型目标，通过 `SharedGroupNoticeTargets` / `SharedChatBindings` 建立一个物理分区、各自订阅及固定顺序。未匹配各自 Nice URI 的请求继续调用宿主；两功能可独立启停。独占修改目标预算从改名前 1 + 进退群 2 调整为改名 0、进退群 1，另有共享物理分区 1；通用句柄、两功能功能行为和原 Hook 能力未缩减。现有 `SharedDatabaseWrites` 保留九物理目标上限，数据库订阅次序为进退群 6、改名监控 7。
- 整合后注册图：449 modifying、1207 handles、480 owned、32 observations、174 unified task slots、22455 cache entries、659587072 B cache、60 capabilities、241 after、6 scoped。缓存准入上限 659619840 B，余 32768 B；为容量权重，不是实际进程 RAM。改名监控为 40 MiB、进退群监控为 38 MiB；总额不再计入整合前的缺失远端功能基线。

| 整合后当前工作树命令 | 返回码 | 日志 |
| --- | ---: | --- |
| `python3 scripts/check_project.py` | 0 | `/tmp/nice-rename-final/post-project.log` |
| `python3 scripts/check_payment_page_sdk.py` | 0 | `/tmp/nice-rename-final/post-sdk.log` |
| `python3 scripts/check_payment_joint_sdk.py` | 0 | `/tmp/nice-rename-final/post-joint-sdk.log` |
| `python3 scripts/check_group_rename.py` | 0 | `/tmp/nice-rename-final/post-rename.log` |
| `python3 scripts/check_group_notice_links.py` | 0 | `/tmp/nice-rename-final/post-links.log`；2369 断言及 80 轮双顺序启停/关闭 |
| `python3 scripts/check_member_title_database.py` | 0 | `/tmp/nice-rename-final/post-database.log`；九目标、720 原有 + 480 新增启停序列 |
| `python3 scripts/check_group_leave_sharing.py` | 0 | `/tmp/nice-rename-final/post-leave-sharing.log`；14763 断言，覆盖九DML目标、七事务目标、AddMsg、直接消费者与容量隔离 |
| `python3 scripts/check_choice_ui.py` | 0 | `/tmp/nice-rename-final/post-choice.log` |
| `python3 scripts/check_custom_notification_resources.py --work /tmp/nice-rename-final/post-notification-work --suite budget --suite sharing` | 0 | `/tmp/nice-rename-final/post-budget-sharing.log` |

项目检查输出中的最终预算为上表数值；选择、URI与共享测试使用明确 Android/宿主 ABI 替身。联合编译覆盖 511 个真实 core/runtime Java 源与 325 个 Kotlin 源、SDK/API102，无 Gradle、APK 或 R8。项目检查还含其余已有项目回归。以上为本地源码和替身检查，不是 Android ART、真实数据库或微信消息发送验收。

## 尚待用户实机验收与Git交付

未运行 Gradle、未构建 APK、未操作手机/微信、未追踪 CI。Android/R8、真实 Hook 注册与群资料链接点击、群名单及配置备份恢复、系统消息/文本/@/网页卡片实际发送、群多功能组合、窄屏大字 UI 和至少 60 分钟同条件帧耗时/内存/GC/CPU仍待用户实机验收。使用实际测试群前请注意提醒会真实发送消息。

9组整合后检查均退出0；1754个Java/Kotlin/Python/XML输入的文件时间均未晚于本轮检查启动。末次只更新交付文档，不再修改生产或验证源码。原始日志持久保存于固定备份目录的 `final-validation/logs/`，命令及返回码另见 `results.json`。按用户授权统一中文提交推送；最终提交SHA、push回执和远端同SHA核验保存于固定备份目录的 `git-receipt.json`。文档本身不作为已推送或已实机验收的证据。
