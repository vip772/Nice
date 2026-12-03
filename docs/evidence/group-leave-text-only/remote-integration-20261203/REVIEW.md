# 远端整合复验（2026-12-04）

## 范围与授权

本轮任务为进退群监控文本／卡片化、设置补齐与远端朋友圈修复整合，不是 Nice 全项目完成声明。用户已明确授权完成后统一中文提交并推送 `dev`，覆盖此前仅本地保留的限制。

整合基线为 `10a05cc8365981bcc85fd97314f50bc82096e68f`，版本保持 **1.0.137／146**。未运行 Gradle、未构建 APK、不操作微信、不追踪 CI。来源 `/root/pl` 只读，HEAD `678d1bf`，工作区干净。

## 远端整合及保留核查

- 两轮未提交修改备份位于 `/storage/emulated/0/1-Nice备份/group-leave-text-only-20261203/remote-integration/` 与 `remote-integration-2/`，包含差异、索引、状态及未跟踪文件归档。
- 先后快进至 `5504da7`、`10a05cc`，再恢复各次 stash。最新恢复使用 `f42b98985eed16c95646c7a717efe8acdab7d027` 的 `apply`，未删除历史 stash，无未解决冲突。
- `preservation.json`：56个本地已跟踪变更路径、93个未跟踪路径保留；13个远端独有文件与新 HEAD 一致；唯一源码交集 `FeatureDefinitions.java` 自动合并成功，双方预算保留，失败项为空。
- 最终 fetch 返回0，当时 `HEAD`、`origin/dev` 均为10a05cc。TLS故障通过命令级 TLSv1.2／HTTP1.1参数恢复，未关闭证书校验。
- 最新远端补丁将可见媒体配文刷新接入精确 `fk4.m2.p(lk4.b):boolean` 修改：仅原生返回false、同一非零snsId、支持普通类型、非广告且两份有界content确变时放行原生重绑；经典getter、h2重载补发和评论生产实现保留。用户已确认5504da7重启后仍失败，旧失败不改写成成功，10a05cc仍待新版实机验收。
- 监控媒体／收藏专属路径及其额度退役，其他支付、好友直达等消费者原媒体能力保留。没有发现需要额外生产修复的合并冲突。

## 资源核算

数字为真实代码的准入申报，**不是设备RAM或性能收益测量**。快照见 `budget-remote.json`、`budget-merged.json`。

| 资源 | 10a05cc纯远端 | 整合工作树 |
| --- | ---: | ---: |
| 功能数 | 50 | 50 |
| 修改目标 | 448 | 448 |
| 通用／owned句柄 | 1212／481 | 1206／475 |
| 统一任务槽 | 174 | 142 |
| 缓存条目 | 22455 | 22455 |
| 缓存权重 | 659,587,072 B | 659,456,000 B |
| 能力租约 | 60 | 59 |
| after／scoped | 242／6 | 242／6 |
| 缓存上限 | 659,619,840 B | 659,488,768 B |
| 余量 | 32,768 B | 32,768 B |

监控局部 `FeatureBudget(1,22,9,0,65,580,39714816,2,0,2)`，scope27，27设置＝25备份用户项＋2本机计数操作字段，state headroom876544 B。监控减少6通用／6owned、32任务、1能力租约和131072 B；全局上限未增，其他功能未降额。远端SNS保留 `FeatureBudget(11,31,2,0,2,128,32768,0,3,0)` 及32 session，不扩额度。

## 整合后验证

以下回执均为10a05cc整合后新跑结果；命令位于 `scripts/`，日志及真实子进程返回码存于本目录。JDK路径为 `/usr/lib/jvm/java-17-openjdk-arm64/bin`。

| 检查 | 命令／回执 | 结果与边界 |
| --- | --- | --- |
| 全新SDK/API102/Compose | `NICE_SDK_OUTPUT=/tmp/nice-group-merged-10a05cc-sdk python3 scripts/check_payment_page_sdk.py`；`sdk.rc=0` | 948生产输入、94依赖，`changed_inputs=[]`；非Gradle／R8／ART |
| SNS七套 | `NICE_SNS_WORK=/tmp/nice-group-sns-10a05cc python3 scripts/check_sns_recall.py`；`sns.rc=0` | 未跳过SDK；真实ResourceScope峰值32/32，第33对象拒绝／关闭，回滚清零；微信原生主体为明确替身 |
| 项目入口 | `python3 scripts/check_project.py`；`project.rc=0` | 当前源码守卫及纳入的JDK／SQLite／共享消费者 |
| 配置／UI helper | `check_group_leave_config.py`、`check_group_leave_monitor_ui.py --classes-dir /tmp/nice-group-merged-10a05cc-sdk --output .../ui`；`config.rc=0`、`ui.rc=0` | 46配置／49 helper检查；不证明真实Compose绘制 |
| 回复／共享 | `check_group_leave_reply_runtime.py`、`check_group_leave_sharing.py`；`reply.rc=0`、`sharing.rc=0` | 254／14763断言，实际生产类与边界替身 |
| 计数／归档 | `check_group_leave_count_lifecycle.py`、`check_payment_backup_archive.py`；`count.rc=0`、`backup.rc=0` | 计数使用当前SDK runtime，epoch／journal、迁移、附件引用及恢复 |
| 安装器／队列／成员 | `check_group_leave_installer.py`、`check_group_leave_queue.py`、`check_group_leave_membership.py`；对应`.rc=0` | 145／9528／53断言，失败回滚、实际退出计费及SQLite/JVM边界 |
| 好友直达 | `friend-direct.rc=0`、`friend-result.json` | 新鲜SDK输入；12380断言／240共存周期，五阶段均0；非真实发送或ART |
| 浮窗／选择组件 | `floating.rc=0`、`choice-ui.rc=0` | 真实生产安装／恢复、绘制命令及现有选择Activity协议；非像素渲染 |
| 支付共享消费者 | `check_payment_favorite_runtime.py`、`check_payment_video_runtime.py`、`check_payment_media_files.py`、`check_payment_reply_runtime.py`、`check_payment_root_lifecycle.py` | `payment-favorite.rc`、`payment-video.rc`、`payment-media-files.rc`、`payment-reply.rc`、`payment-root.rc`均0；宿主／平台替身边界保留 |

最终只补交付文档，并删除变量UI源码及一份历史失败日志末尾多余空行（原件另存固定备份，非业务修改）；执行路径、JSON、差异、证据与提交输入核对，不重复无关专项。历史好友直达及浮窗夹具首次失败保留在上层证据；重复Drawable方法／缺少Rect.set仅修改夹具后全新重跑，不能把该失败称为生产根因。

## 设备与交付边界

Android/R8、微信ART、朋友圈刷新后当前可见媒体配文、真实群事件和文本／卡片发送、设置Compose绘制／触摸、数据库／网络／Binder，以及至少60分钟同条件内存／CPU／GC／线程／帧耗时和功能共存仍待用户设备验收。本地通过不等于上述事项通过。

最终按授权统一中文提交、正常非强制推送并联网核验远端同SHA和干净工作区；实际结果保存于 `/storage/emulated/0/1-Nice备份/group-leave-text-only-20261203/git-close.json`、`git-close.log`。提交前证据／隐私及输入一致性回执为本目录 `final-audit.json`，Git结果以固定备份目录回执为准，不事先宣称推送成功。
