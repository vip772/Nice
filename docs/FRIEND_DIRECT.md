# 好友直达

入口：功能 → 美化功能 → 悬浮扩展 → 悬浮群聊统计。在原“启用悬浮群聊统计”开关下方设置“好友直达”，默认关闭，不增加分类同级条目。

开启统计和好友直达后，点击当前群的统计行，在屏幕中间打开好友列表。名单只包含本群中已添加的普通好友，排除自己、非好友、公众号、群和系统账号；每项显示头像和昵称，昵称为空时回退备注、用户名。常规窗口最多显示五行，更多联系人可上下滚动，点击进入该好友的微信私聊。没有匹配好友时显示空名单提示；数据不可用与有效空名单分开处理。

关闭好友直达后，统计功能继续显示自己的统计行，好友列表点击载体、窗口及后台任务由好友直达自身撤销。两个开关分别保存；仅开启好友直达而未开启统计时，没有可点击的统计入口。切群、页面暂停或销毁、账号及数据库身份变化会撤销旧名单，迟到结果不进入新页面。

## Nice 接入

独立功能 ID 为 `friend_direct`，配置键 `friend_direct.enabled` 为默认 false 的 Boolean，使用 `INCLUDE` 备份。旧配置恢复时补默认关闭。搜索及已开启目录使用独立路由 `floating-extension/group-statistics/friend-direct`，映射到原统计设置页；好友身份、名单、头像、账号及数据库引用不写入配置或备份。

设置使用现有 Nice Material3 开关。微信内列表沿用 Nice 原生主题桥、语义配色与 Ripple，显示前设置居中和窗口尺寸；runtime 不引入 Compose。ListView 回收行，保留最多三个 32 行文本页及八张 96×96 头像。头像仅按可见行在受管理工作线程读取、下载和采样，失败显示占位，重新打开可重试。没有定时刷新或预先读取全部好友。

统计的悬浮行在 ViewOverlay，好友直达通过自己持有的 decor 子 View 接收精确统计矩形内触摸。它不替换微信标题、消息行或统计的原生 listener；移出矩形、超过系统 touch slop、多指、CANCEL 均取消本次点击。矩形外继续交给原有触摸分发。

## 宿主与资源

支持范围沿用微信 8.0.78（3180）主进程和宿主 Application ClassLoader。通过 `HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures → FriendDirectFeature → FriendDirectInstaller` 安装。安装工作线程解析只读目录与账号、数据库身份，未就绪沿项目等待和恢复机制处理。UI 不执行 SQL 或网络。

目标群和本地普通好友在 SQL 内取交集，昵称优先，不把整个群成员串复制到 Java 集合；每页最多 32 条。成员串边界沿统计的 1 Mi 字符／4 MiB UTF-8，名单上限 32,768。超过可支持容量时明确不可用，不伪造空名单。分页采用 OFFSET，存在工作线程重复扫描成本，不承诺大群瞬时加载。

好友直达无新增 Hook，独立申请一份 DIRECTORY 租约、两个通用／转交句柄、一个串行任务槽和两个加权缓存 claim：16 MiB SQL／头像互斥工作区、1 MiB UI／失败恢复。任务取消、异步 remove／dismiss 或回收失败后，资源继续计费直到实际退出及清理完成。完整推导见[资源审查](evidence/friend-direct/resource-review.md)，配置及分区检查见[独立复核](evidence/friend-direct/acceptance-review.md)。这些是资源准入权重，不是进程 RAM 实测。

## 验证边界

本轮源码、检查结果、失败记录和交付条件统一见[本轮记录](evidence/friend-direct/REVIEW.md)。JVM／SQLite 及 SDK 类型检查不代替 Android/R8、ART、真实数据库、头像网络、私聊跳转、居中及五行布局、触摸滚动、大字体／横竖屏和至少 60 分钟同条件性能验收。本轮不运行 Gradle、不构建 APK、不操作手机或微信、不追踪 CI。
