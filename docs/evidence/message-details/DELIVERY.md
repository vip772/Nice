# 1.0.43 消息详情交付核对

Nice基准为`dev`、`a486ff109ce756158c4fdda51f8f669cba938f70`；只读pl/dev为`678d1bf887926c077eceacdd17f0989f3bd402dc`。版本为Nice1.0.43（52），功能ID为`message_details`，默认关闭，仅支持微信8.0.78（3180）主进程。

## 本轮范围与状态

移植原版「消息显示时间」为「功能 → 聊天功能 → 消息详情」：时间／相对时间／消息类型和艾特模板、消息下方及头像上／下布局、详情查看编辑复制搜索替换、原会话文字／AppMsg XML发送、合并转发记录类型，全部14项持久设置进入统一Schema／备份，二／三级页及详情窗口采用Nice主题。插件页移除用户指定两段说明。完整运行链路和集中实机步骤见[功能说明](../../MESSAGE_DETAILS.md)，真实目标、协作语义与资源预算见[兼容审查](REVIEW.md)。

固定清单为①仓库／规范／原版与3180宿主调查、②完整移植与资源生命周期、③专项与关联组合／项目／Compose验证、④文档／最终审查／统一中文提交推送。前三项完成3/4；第④项闭环条件为本地五组检查全部退出0、734个输入前后及交付前一致、日志与暂存内容哈希核对、文档链接及diff检查通过、包含本记录的统一中文提交成功推送、远端dev与本地HEAD同哈希且工作区干净。全部满足后计源码交付4/4；本文件不预填推送成功。可用`git log -1 --format='%H %s' -- docs/evidence/message-details/DELIVERY.md`定位交付提交。

## 最终允许范围的本地检查

| 命令 | 返回码 | 主要范围 |
| --- | --- | --- |
| `python3 scripts/check_balance_coexistence.py` | 0 | 支付原图与消息完整图分别运行；80个物理目标、双向启停、80次全图重开、11处余额失败、旧功能反向失败与额度／原生句柄保留 |
| `python3 scripts/check_profile_extension.py` | 0 | 完整图90目标、80次资料重开、10处资料失败及7项反向失败、原生holder与身份／主题／异步显示回归 |
| `python3 scripts/check_message_details.py` | 0 | 3180 DEX哈希与精确签名、62项原版类型断言、共享Hook三消费者、宿主一次／异常、160次消息重开、5处失败、嵌套单标签、复用和UI清理重试、分块桥接与worker发送 |
| `python3 scripts/check_project.py` | 0 | 统一资源守卫、配置状态机、14项备份往返／旧配置迁移、目录／搜索、HostSession与已有项目专项 |
| `python3 scripts/check_payment_page_sdk.py` | 0 | 全部生产SettingsModel、Compose设置页面、导航及新MessageDetailsActivity的SDK/API102定向编译 |

结果和日志哈希见[final/checks.json](final/checks.json)，734个非文档输入见[inputs-before.json](final/inputs-before.json)／[inputs-after.json](final/inputs-after.json)，交付前核对见[precommit.json](precommit.json)。检查期间无输入变更，最终diff检查退出0。编译有既有弃用API和Kotlin冗余空安全等警告，未当作构建／Lint通过。执行脚本原样保存在[verification-runner.py](verification-runner.py)，其中绝对路径和final输出为当时环境的执行记录；重放使用上表独立命令并保存到新证据目录，不直接覆盖此轮final。

资料组合早期Toast、横排默认值与布局复制API问题均属于夹具接口／语义拼接，修正后原断言全部通过；保留[修正前](resume-profile-before.log)／[修正后](resume-profile-after.log)及attempt1至attempt5旧失败记录，最终证据只认final。生产资料页、支付与插件业务未作本轮修改；共享RuntimeServices变化及消费者由上述关联组合覆盖。

## 来源、所有权与验收边界

pl保持只读，13个来源文件SHA256逐项复核一致，见[source-sha256.json](source-sha256.json)。3180宿主目标与消息访问契约见[host-3180-inventory.json](host-3180-inventory.json)和[host-message-access.json](host-message-access.json)。共享聊天适配器精确限制三个物理目标和三个所有者，普通Hook、支付／数据库和插件共享白名单不扩大；关闭／失败保留独立所有权，卸载失败额度须显式重试后释放。

JVM回归使用真实管理器、安装器、消息模型读取、发送器和桥接；Android控件／Handler／Binder、微信方法体及只读目录数据均有明确替身边界。未运行Gradle、未构建APK，未操作用户手机；提交推送后不跟踪CI、不下载产物。

新版实机0/1。Android/R8、ART/libxposed安装卸载、真实Binder传输、冷启动布局／裁剪、真实消息与发送、配置实际恢复以及至少60分钟同条件帧耗时／CPU／分配GC／内存趋势均待验收。源码4/4或本地5/5不能代替实机确认，也没有量化内存收益或零掉帧结论。用户按[集中实机验收](../../MESSAGE_DETAILS.md#集中实机验收)统一复测后再登记结果。
