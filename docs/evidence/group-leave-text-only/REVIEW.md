# 进退群监控文本／卡片化及设置补齐：审查记录

> **最新整合状态（2026-12-04）**：下方为整合前历史快照，不再代表当前Git状态。远端10a05cc已整合，监控修改完整恢复；最新全新SDK、SNS、项目与关联回归、预算和实机边界见[整合复验](remote-integration-20261203/REVIEW.md)。本轮用户已授权完成后统一中文提交推送；最终结果以固定备份目录 `group-leave-text-only-20261203/git-close.json` 为准，版本不变。


日期：2026-12-03。当前仓库为 `/root/Nice`，分支 `dev`，HEAD `9859149a5f2bcce6a10138d339f1bebc1786f881`。本轮范围是既有未提交工作区中的进退群监控精简、设置补齐、配置迁移、资源核算和关联回归；不是整个 Nice 项目的完成声明。所有修改继续保留在工作区，未暂存、未提交、未推送、未改版本号。本轮不运行 Gradle、不构建 APK、不操作微信、不追踪 CI。来源仓库 `/root/pl` 只读，现场 HEAD `678d1bf`，未修改。

## 1. 范围与生效链

- 入口：`功能 → 群聊功能 → 进退群监控`；三个独立默认关闭开关分别控制退群通知、邀请详情和进退群回复。
- 设置链：`GroupLeaveMonitorSettings`／`FeatureDefinitions` → `ConfigSchema`／`SettingsModel` → `HostRuntime.refresh` → `FeatureRegistry`／`RuntimeFeatures` → `GroupLeaveMonitorFeature` → 成员、通知、计数、回复及清理运行时。
- 设置页面补齐监听群搜索、批量选择／删除、回复模板、模板绑定、批量套用、群专属覆盖、变量插入、文本／卡片编辑和固定底部操作栏；管理页使用单一滚动容器及现有 Nice 主题／选择组件。
- 回复保留文本、名片、两者顺序、模板／群覆盖、艾特、整体秒延迟和固定文本／卡片节奏。监控专属图片、语音、表情、视频、文件、收藏发送及逐阶段延迟已从生产配置、迁移和运行时移除；其他消费者的媒体能力未删除。
- 配置发布按稳定群／模板 ID合并最新快照；返回不写草稿。监听群删除清理监听、禁用、覆盖、模板绑定及本地邀请计数，但保留 `notice_groups`。

## 2. 配置、归档与迁移

当前 `GroupLeaveMonitorSettings.ALL_SETTINGS` 为 27 项，其中 25 项 `BackupPolicy.INCLUDE` 用户配置和 2 项 `EXCLUDE_EPHEMERAL` 本机计数操作字段：`count_epoch`、`count_reset_rooms`。`RetiredGroupLeaveSettings` 仅识别 14 个退役媒体／收藏字符串键和 7 个阶段延迟整数键，校验通过后丢弃，不接受未知或错误类型。`ConfigStore`、`ConfigCodec` 和 `PaymentBackupArchive` 已接入嵌套迁移；旧归档仅被退役字段引用的附件清理，仍被其他功能引用的同一附件保留。

保留的配置包括名单、通知／回复开关、文本、卡片、模板、绑定、艾特相关文本、整体延迟和计数保护状态。配置校验继续覆盖损坏 JSON、重复 ID／群、名单并集 512／513 边界、模板引用及原子恢复。

## 3. 资源审查

数字是准入权重，不是进程 RAM。当前功能声明与 HEAD 基线的真实 `FeatureDefinitions` 快照如下：

| 类别 | HEAD 基线 | 当前工作树 | 变化 |
| --- | ---: | ---: | ---: |
| modifyingTargets | 1 | 1 | 0 |
| handles | 28 | 22 | -6 |
| ownedHandles | 15 | 9 | -6 |
| taskSlots | 97 | 65 | -32 |
| cacheEntries | 580 | 580 | 0 |
| cacheBytes | 39,845,888 B | 39,714,816 B | -131,072 B |
| capabilityLeases | 3 | 2 | -1 |
| scopedTargets | 2 | 2 | 0 |

`STATE_BYTES = 38 MiB - 128 KiB = 39,714,816 B`。当前全局 50 个功能的真实申报总额为 `659,456,000 B`，`FeatureResourcePlan.MAX_CACHE_BYTES = 659,488,768 B`，余量 `32,768 B`；HEAD 基线为 `659,587,072 B / 659,619,840 B`，同样保留 32 KiB。全局上限没有扩大，其他功能没有降额。减少来自删除监控专属收藏状态、收藏任务和相关 owner／能力租约；64 条回复链及现有文本／卡片能力仍完整保留。

监控局部句柄分解为 1 个私有文本目标、共享 URI／数据库／AddMsg 入口和实际 owner；任务为协调 1 + 回复链 64；cache entry 为成员快照 512、回复链 64、配置 2、通知 1、协调 1。安装器夹具捕获峰值为 handles／owned 各 9、cache 18,481,152 B／3 entries、物理修改 4、TaskOwner 1，仅为边界替身场景，不作为生产峰值或 RAM 结果。

## 4. 本地验证证据

所有命令均针对当前工作树，且没有 Gradle／APK：

| 检查 | 返回码／证据 | 结论边界 |
| --- | --- | --- |
| SDK/API102/Compose 定向编译 | `compile-r5.rc=0`，`compile-r5.log`（当时validation仅在临时目录，未入仓；最新已入仓清单见整合复验） | 当前生产输入无漂移；不含 R8／ART |
| 项目完整检查 | `project-r3.rc=0`，`project-r3.log` | 入口、来源和静态约束；不含设备验收 |
| 配置迁移 | `config.rc=0`，46 项 | 真实 codec／JSON／迁移边界，平台替身 |
| 回复容量与业务 | `reply-r2.rc=0`，254 项 | 文本／卡片／变量／图权重；宿主发送为替身 |
| UI helper | `ui-r1.rc=0`，49 项 | 草稿、保存、变量、删除；不证明 Compose 像素布局 |
| 成员差分 | `membership.rc=0`，53 项 | provider、roomdata、保护期、差分；SQLite／宿主为替身 |
| 安装器 | `installer.rc=0`，145 项 | 8 组合、24 次启停、失败回滚、实际退出计费；子适配器为替身 |
| 共享／队列 | `sharing-r2.rc=0` 14,763 项；`queue-r1.rc=0` 9,528 项 | 共享目标、两种开启顺序、关闭隔离、迟到／清理债 |
| 归档／计数／支付关联 | `backup-r1.rc=0`、`count-r1.rc=0`、`payment-*.rc=0` | 归档、epoch、原有消费者未被本次媒体退役误删 |
| 好友直达关联 | `friend-direct-r2.rc=0`；五阶段均 0，12,380 assertions／240 cycles | 真实当前生产类 + Android/3180 doubles；不含 ART、真实发送／像素 |
| 共享浮窗夹具复验 | `floating-final.rc=0` | 修复重复 Drawable／Rect 夹具声明后的完整浮窗本地回归 |

`friend-direct-r1.rc=1` 和首次 `floating-final.rc=1` 保留为失败证据：它们是测试平台夹具的重复方法／缺少 `Rect.set`，不是生产业务失败。修复只在 `scripts/immersive_runtime_fixtures.py`、`scripts/floating_install_fixtures.py`、`scripts/check_friend_direct_runtime.py`，未改生产实现；全新输出目录重跑后通过。

## 5. 交付边界

已完成的是当前工作树的源码、配置迁移、资源核算、专项检查及关联本地回归收尾。退役媒体预览专用夹具及收藏媒体生产文件已移除，原夹具备份保存在 `/storage/emulated/0/1-Nice备份/group-leave-text-only-20261203/`。Android/R8、微信 ART、真实数据库／网络／Binder、设置绘制、真实消息显示／发送／触摸和至少 60 分钟同条件 RAM／GC／CPU／帧耗时仍未验收，不能由本地通过替代。

当前固定清单：现场恢复、业务／UI／迁移、资源／专项验证已完成；第④项验证与交付记录已完成（4/4 scoped close），但 Nice 全局项目仍在进行中。Git 状态及提交推送以最终交付说明中的现场核对为准。