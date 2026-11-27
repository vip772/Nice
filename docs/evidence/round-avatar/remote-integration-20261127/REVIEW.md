# 圆形头像远端整合审查 — Nice 1.0.130（139）

## 1. 授权与真实现场
- 用户最新要求“查看远端是否更新，如果更新拉取远端适配后全部提交推送”，覆盖此前仅本地保留限制。
- 仓库 `/root/Nice`、分支 `dev`，初始 HEAD `9430470f9de4a3c8a4ae6a79c9ad7ff95263e08d`。
- `git fetch origin dev` 发现远端领先一个提交 `7b1a9a5ccaa75b75521aa624e0f7848136e0e917`（自定义头像菜单修复），本地没有独立提交。
- 原103个修改/新增文件先打包并逐文件校验，备份 `/storage/emulated/0/1-Nice备份/round-avatar-remote-integration-20261127-091535`，含SHA256清单与 `pre-integration-worktree.tar.gz`。
- 完整 `stash push --include-untracked` 后安全 `merge --ff-only origin/dev`；`stash apply` 的AGENTS/README内容冲突已解决，两侧记录及全部协作规则保留，索引无未合并项。原stash继续保留，不清理用户其他stash。

## 2. 适配与保留范围
- 原圆形头像生产算法、默认关闭、10～50%弧度、两项INCLUDE备份、Nice二三级主题和完整资源生命周期保持。来源仍为只读 `pl/dev@678d1bf`，三份来源文件hash复核一致。
- 上游37个修改文件中31个与 `7b1a9a5` **逐字节相同**，包括 `AvatarMenu.kt`、菜单回归/夹具、生产SQL校验和原修复证据。其余6个为AGENTS/README（合并历史及授权）、版本号（139/1.0.130）、头像分组页（增加圆形同级52dp行）、项目检查（增加圆形配置suite且保留SQL校验）、设置行守卫（两个入口各自开关/路由及52dp）。
- 上游首次菜单查询异常隔离、4096项/512Ki UTF-16快照限制、超快照当前目标参数化精确查询、同资格刷新保留真实MenuItem身份均未回退。项目检查仍调用 `check_avatar_menu_sql.py`。
- 103个原工作区文件无遗漏；备份后变化仅在已登记的整合页面/脚本/文档中，来源业务文件保持。完整文件保存性与上游逐字节比较由 [verify_integration.py](verify_integration.py) 和 [verification.json](verification.json) 记录。
- 原UI SDK检查脚本保留旧默认基线，新增显式 `--baseline/--version-name/--version-code`；本轮比较7b1a9a5构建元数据，仅版本两字段允许变化，其余配置和81项离线依赖SHA继续严格验证。不是放宽依赖/编译检查。旧日志及失败记录不覆盖。
- 首次完整暂存检查发现旧新增 `baseline.json` 末尾多一空行（先前未跟踪时 `git diff --check` 未覆盖）；仅移除该冗余EOF空行，JSON字节与备份除EOF空白外一致，字段未改。修整不涉及生产/检查输入；重新冻结交付清单、暂存内容及格式复核后提交。

## 3. 共享与预算复核
完整目标/来源/生命周期设计见 [原移植审查](../REVIEW.md) 和 [功能说明](../../../ROUND_AVATAR.md)。这次仅整合远端菜单生产变更，无新增圆形Hook或更改其触发：
- 精确五目标 `avatar_shape_sharing` 仅准入圆形/自定义头像；头像半径先于自定义绑定，notify先自定义副本再最终形状。宿主至多一次、异常、失败计费、独立关闭保持。
- 共用 `SharedChatBindings` 仅增加可注入排序，既有默认排序不变；消息/转发/游戏/SNS/首页/分组/浮窗/底栏直接消费者均用当前生产输入回归。
- 当前编译的 [budget-current.json](budget-current.json) 与原预算快照完全一致：功能37→38，修改声明430→437，通用句柄1075→1086，转交430→433，能力租约47→48。
- 新增33MiB = 32MiB存活/在途输出 + 1MiB弱状态；输出另有256项上限。全局准入上限418→451MiB，既有功能配额不缩减，**不是进程RAM/内存收益**，不表示启动即分配。
- 没有新线程/任务槽/轮询。容量拒绝、未接收资源回滚、七位置部分失败、两方向同开失败、输出债务保留、卸载失败重试、迟到代际以及80轮两头像启停均在本轮真实安装器回归通过；平台/宿主执行体仍为明确JVM替身。

## 4. 整合后验证
全部针对快进并恢复后的当前工作树执行，**不沿用旧9430470结果冒充本轮通过**。命令、退出码和日志SHA记录在同名JSON；10组均退出0：

| 证据 | 命令/范围 |
|---|---|
| [project.log](project.log) | `python3 scripts/check_project.py`，包含圆形配置/备份41档、框架生命周期/预算、设置行、实际SQLite生产SQL及其余既有守卫 |
| [runtime.log](runtime.log) | `python3 scripts/check_round_avatar.py --work /tmp/nice-round-avatar-integration`，完整当前core/runtime/script SDK/API102 + RoundAvatarChecks/CustomAvatarChecks（含上游菜单故障/稳定身份） |
| [ui-sdk.log](ui-sdk.log) | `python3 docs/evidence/round-avatar/check_ui_sdk.py --tag integration --baseline 7b1a9a5ccaa75b75521aa624e0f7848136e0e917 --version-name 1.0.130 --version-code 139`，808生产输入、81依赖SHA、55AAR约束、K2/Compose/javac与字节码合同 |
| [shared-consumers.log](shared-consumers.log) | `python3 scripts/check_game_emoji.py`，既有共享消息/转发/游戏/SNS，物理一次、两种启停及失败保留 |
| [pinned.log](pinned.log) | `python3 scripts/check_pinned_groups.py` |
| [home.log](home.log) | `python3 scripts/check_home_extension.py` |
| [sns.log](sns.log) | `python3 scripts/check_sns_recall.py` |
| [restore.log](restore.log) | `python3 scripts/check_payment_restore_runtime.py`，真实ConfigStore/附件恢复与失败原子性 |
| [floating.log](floating.log) | `python3 scripts/check_floating_runtime.py --sdk /tmp/nice-round-avatar-integration/sdk` |
| [homebar.log](homebar.log) | `python3 scripts/check_home_bar_runtime.py --sdk /tmp/nice-round-avatar-integration/sdk --work /tmp/nice-round-homebar-integration` |

1,387项生产/检查/构建输入在UI编译前后及最终审查无漂移，runtime源码/fixture清单一致。脚本扩展只改变本轮显式元数据基线，不删除旧断言。前次夹具输入/线程标记失败日志和旧交付快照保留。

## 5. 未执行边界
- 不运行Gradle、不构建本地APK、不操作手机/微信、不轮询CI或下载产物。
- Android/R8、ART实际Hook、真实头像像素/通知系统投递和冷启动页面显示均待用户实机；JVM平台体不证明上述项。
- 圆形与自定义头像单开/同开、弧度变更、两种关闭顺序、至少20次实机启停/配置恢复和账号变化仍待验收。
- 同设备至少60分钟CPU/GC/线程/帧耗时/内存趋势仍无本版实测；不能承诺零卡顿或量化收益。

## 6. 固定清单与Git交付
①核查/备份/安全快进、②适配、③当前工作树本地验证完成3/4；④最终输入/全部差异核查后，按授权统一中文提交推送。只有实际提交、远端dev同SHA且工作区干净后计**源码/Git清单4/4**，不是实机验收4/4。交付条件见 [DELIVERY.md](DELIVERY.md)。
