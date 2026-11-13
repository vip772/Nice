> 后续状态：用户已确认 Nice 1.0.45（54）实机可用，但指出自动类扩展仍需进入单项子页面；Nice 1.0.46（55）已将自动缓存、自动查看原图、自动勾选原图、自动勾选合并四个开关合并到自动类扩展同一页，缓存类型和适用聊天直接显示，旧入口兼容，三组本地检查 3/3。1.0.46 同页设置实机验收待确认；见[同页设置交付](inline-controls/REVIEW.md)及[验收范围](USER_ACCEPTANCE.md)。下文保留历史版本的 0/4、3/4 和提交前记录。

> 后续状态：用户已确认 Nice 1.0.44（53）四项基本业务验收 4/4，并反馈适用聊天名单显示问题。该问题及入口/选择控件调整在 1.0.45 单独修复，新版界面验收待确认。见[验收记录](USER_ACCEPTANCE.md)及[当前修复交付](ui-reorganization/REVIEW.md)。下文 0/4、3/4 及提交前状态保留原时点。

# 四项媒体功能本地交付核对

仓库 `/root/Nice`，分支 `dev`，实施基准为 `c72381cefb94954fa1cdc48222af7b00790cda44`。本轮按用户最新要求创建统一中文交付提交并推送 `origin/dev`。本记录保留提交前核对时点；交付提交指包含本记录的提交，推送和远端同哈希结果由交付后的 Git 核对及最终回报提供，不为写入自身提交哈希而再修改该提交。交付版本递增为 Nice 1.0.44（53）；四项媒体功能参考只读 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`。

## 范围与固定清单

接入「功能 → 聊天功能」四个独立功能：自动缓存、自动勾选原图、自动勾选合并、自动查看原图。四个开关及缓存类型/适用聊天共六项设置全部默认安全、纳入统一配置与备份，页面沿用 Nice 主题。完整行为、预算、原生下载请求的关闭边界和集中实机步骤见[功能说明](../../MEDIA_FEATURES.md)，Hook 身份、协作及宿主证据见[兼容审查](REVIEW.md)。

| 编号 | 范围 | 当前状态 |
| --- | --- | --- |
| ① | 仓库/规范、原版行为及 3180 宿主链路调查 | 完成。已保留历史本地修改，pl 只读，宿主精确声明及关键方法体已记录。 |
| ② | 四项功能实现、配置/UI/备份、所有权/容量与失败清理 | 完成。群聊会话使用 `q0.a.field_talker`，真实分表使用 `f9.Za`；缓存只订阅返回记录的 `b`。 |
| ③ | 媒体专项、共享适配器与关联组合、项目和 SDK/Compose 验证 | 完成。最终六组 6/6 返回码为 0，777 个输入前后哈希一致。 |
| ④ | 文档/最终核对/统一提交推送 | 最终文档、1.0.44/53 版本、release-final 源码输入哈希和六组检查已核对；执行统一提交、推送及远端哈希/干净工作区核对后闭环。 |

清单完成 3/4（源码流程 75%）；不能将其写成整体或实机完成。当前四项实机验收 0/4，Android/R8、ART/实际微信行为和长期性能分别待验收。

## 最终允许的本地检查

| 命令 | 返回码 | 范围 |
| --- | ---: | --- |
| `python3 scripts/check_media_features.py` | 0（versionName 1.0.44 / versionCode 53） | 生产 core/runtime/script-engine SDK/API102 编译，四项实际安装器七目标、双向启停、20 次媒体重开、七处安装失败；原图/合并、301 个浏览位置；缓存群聊/分表/ID 回退/原生下载适配、容量与在途关闭；共享 b 四方/c 三方及关联完整组合。 |
| `python3 scripts/check_project.py` | 0 | core 行为与资源守卫、六项媒体设置的默认关闭/搜索/完整配置备份与持久化/旧备份迁移/损坏容量拒绝，KeyedCallbacks 在途计费及既有专项。 |
| `python3 scripts/check_payment_page_sdk.py` | 0 | 全部生产设置 UI、真实 SettingsModel 和路由的 SDK/Compose 定向编译。 |
| `python3 scripts/check_payment_joint_sdk.py` | 0 | 348 个生产 Java、56 个 Kotlin 的 SDK/API102 联合编译，无生产源码替身。 |
| `python3 scripts/check_host_runtime_status.py` | 0 | 真实 HostRuntime/控制器/注册器/诊断状态的失败、恢复和隔离；平台与安装器边界为替身。 |
| `python3 scripts/check_plugin_script.py` | 0 | 真实 BeanShell 生命周期、20 次重开、受限基础模式和非合作循环进程结束；JVM 进程不等于 Android 服务验收。 |

release-final/checks.json 记录 1.0.44/53 六组准确子进程返回码、耗时和日志 SHA256；release-final/running.json 记录全部结束及输入稳定性，release-final/inputs-before.json 与 inputs-after.json 的 777 个非文档源码/夹具 SHA256 一致。提交前最终全输入清单、文档链接、差异和 Git 条件见[local-final.json](local-final.json)。该清单排除自身，避免自引用哈希；它是提交前快照，Git 交付以包含该记录的提交及远端同哈希核对为准。

执行器保存在[verification-runner.py](verification-runner.py)。它从自身位置解析仓库，默认使用新的时间戳目录，或通过 --output 指定尚不存在的目录；拒绝覆盖已有目录。final 保留版本递增前历史，release-final 保留 1.0.44/53 完整六组检查。SDK/Compose 编译仍有既有弃用 API、Kotlin 空安全等警告，没有运行 Android Lint、Gradle 或 R8。

## 提交前输入复核

暂存差异检查仅要求删除 `scripts/media_feature_fixtures.py` 末尾的一个多余空行。当前文件加回该换行的 SHA256 与 release-final 记录完全相同，Python AST 也相同；其余 776 个非文档输入与完整六组快照逐项一致。针对当前 777 个输入重新执行媒体专项，记录见[delivery-checks/result.json](delivery-checks/result.json)，不覆盖原始六组日志；当前输入哈希及暂存 blob 核对见[local-final.json](local-final.json)。这是非语义差异登记，不将当前文件字节描述为与旧快照完全相同。

## 关键修正及证据

- 中断处 `CacheStore` 的未声明 `partitions/partitionCache` 残留已删除；经核对 `Za → Sa → 宿主解析器/默认 message`，使用原生会话表名进行本地 ID 查询，未命中回退 O3，并校验会话/ID 归属。
- `a2.c` 原生调用 b，只有 b 返回持久化 q0 记录。自动缓存只订阅 b，SharedPaymentMessages 对缓存所有者拒绝 c，其他三个所有者原有权限保持。单开媒体由八目标收敛为七目标；与既有完整图共享 b，所以组合仍为 86，加入资料页为 96。
- 回归用 raw 发送者与实际群 talker 不同的消息验证名单、去重与 worker 下载；c 首次进入、30 次重复、无效本地 ID、服务端 ID 不匹配和发出方向均有有效断言。两个群分表及本地 ID 优先/服务端 ID 回退也已覆盖。
- 源码参考 12 文件见[source-sha256.json](source-sha256.json)。宿主 32 类的 smali/DEX 哈希及声明见[host-3180-inventory.json](host-3180-inventory.json)，27 个方法/35 个字段、资源与 c/b/Za/Sa/O3 原生方法体节选见[host-contract.json](host-contract.json)。

在最终通过前，媒体夹具曾出现重复方法声明及测试类型窄化问题，已先修正夹具，再重跑最终媒体套件。仓库保留 final 历史、release-final 正式版本完整六组日志及 delivery-checks 提交前媒体复核，不将早期失败或入口变更前的通过结果作为最终依据。

## 未执行及待验收

未运行 Gradle、未构建本地 APK、未操作用户手机；未查询或跟踪 CI。Git 提交推送按本轮授权在本地核对后执行，与这些平台验证分别登记。本轮不具备 Android/R8、ART/libxposed 安装卸载及调用内联、真实账号切换/数据库/微信下载、实际界面布局和备份恢复的设备证据。

本地回归的 Android 控件/Handler、数据库行、宿主方法体和部分 HostDirectory 为替身，生产安装器与所有权/缓存适配逻辑参与运行。不能把静态 DEX 声明、JVM 通过或定向编译当作上述平台行为已成功。

长期内存、关闭后释放、帧耗时/长帧、CPU、分配/GC 和至少 60 分钟同条件趋势仍无实测。统一按[功能说明](../../MEDIA_FEATURES.md#本地检查及集中验收)集中验收，用户确认后再逐项登记，不预填四项成功或性能收益。
