# 历史发言记录

> **1.0.136（145）设置调整**：按用户要求移除本功能设置页的说明段落，保留标题、原开关与群成员资料页的原生历史记录入口。当前三项需求及验证统一见[本轮记录](evidence/friend-direct/REVIEW.md)。下方移植、整合、版本及资源数字保留为既有交付快照。

> 当前已整合远端 f447b4f；用户最新授权全部提交推送，覆盖前阶段仅本地保留约束。六组当前工作树验证、容量适配和交付条件见[远端整合审查](evidence/group-member-history/remote-integration-20261201/REVIEW.md)。

## 功能与使用入口

- Nice 设置：**功能 → 群聊功能 → 历史发言记录**。
- 独立功能 ID：`group_member_history`；设置路由：`group-member-history`。
- 开关默认关闭，设置项 `group_member_history.enabled` 经统一配置持久化，备份策略为 `INCLUDE`。
- 当前支持范围：微信 8.0.78／versionCode 3180 的 `com.tencent.mm` 主进程；其他版本不安装该功能。

开启后，从当前群聊进入群成员资料页，满足来源的群聊及成员身份条件时，插入「历史发言记录」原生 Preference。点击后打开微信自身的 `com.tencent.mm.chatroom.ui.SelectedMemberChattingRecordUI`，传入 `RoomInfo_Id`、`room_member` 和标题「查看群成员消息历史」。**Nice 不查询、复制或保存聊天记录，也没有重做历史记录展示页。**

## 移植范围

只读来源：`vip772/pl` 的 `dev@678d1bf887926c077eceacdd17f0989f3bd402dc`，主要参考 `HchatExtraFeature.kt` 的群成员历史入口及 `WeChatChatPageApi.java` 的聊天进入／退出身份维护。

保留来源的当前群聊身份、群成员资料条件、成员字段优先顺序、条目锚点和原生跳转业务。Nice 适配包括：

- 默认关闭的独立配置、搜索、已开启目录、群聊分类和返回路由。
- 设置页采用 Nice Material3 主题及共享开关组件；群聊分类条目使用现有 `OutlinedCard` 与 16dp 内边距。微信内的资料 Preference 和历史页面仍由微信原生界面负责。
- 原生 libxposed API102 Hook，经 `FeatureContext` 管理；聊天进入／退出使用现有共享成功观察，不覆盖其他功能。
- 有界弱引用 UI 所有权、主线程移除条目、失败保留计费和旧代回调隔离。不依赖 pl 的配置、Hook 桥或全局资源容器。

## 运行条件与关闭

配置通过宿主通知、`HostRuntime.refresh`、`FeatureRegistry.apply` 和 `RuntimeFeatures` 绑定的真实安装器生效。安装器在工作线程解析并校验 3180 的类、方法和字段；使用宿主 Application 的 ClassLoader，无新增权限、网络、数据库读取或私有线程。

当前聊天身份由 `ChattingUIFragment.a1()/c1()` 成功观察更新。资料页初始化成功后才尝试插入；非群聊、无有效成员身份、不支持版本或签名不匹配时不插入。不凭 Nice 设置开关的值宣称 Hook 已安装。

每代最多登记 32 个弱资料页条目，Preference 扫描上限 256，首次资料页布局发现上限 2048。关闭先使本代无效，卸载自己的 Hook／订阅，并在主线程移除自己的条目；异步清理尚未完成或失败时保留对应资源账目，清理重试成功前不允许新代绕过旧债。不会移除其他功能的条目或订阅。

## 资源与验证

新增申报为：2 个独占修改目标、5 个通用句柄、1 个转交 owner、2 个共享 after 订阅、1 个 64 KiB 状态缓存。共享观察的物理 Hook 由现有管理器另计；无新增任务槽、线程或能力租约。远端消息菜单合并后，缓存准入上限经持有审查由 528 MiB 增至 528 MiB + 64 KiB，总申报 553680896 B，仍余 32 KiB。该功能的 64 KiB 是有界状态的保守权重，**不是进程 RAM 实测**。

源码、本地专项回归、SDK/API102／Compose 编译、配置恢复和项目检查均已完成。整合前的完整签名、预算、命令、失败记录与替身边界见[历史本地交付记录](evidence/group-member-history/REVIEW.md)，最终 Git 和文档核查见[收尾核查日志](evidence/group-member-history/final-review.log)。

本轮已获用户授权：安全整合远端后统一中文提交并推送 `origin/dev`；前阶段未提交记录保留为历史，实际 Git 结果以交付回执为准。版本保持 1.0.135（144）。未运行 Gradle、未构建 APK、未操作微信或跟踪 CI。

## 实机待验收

1. 3180 主进程内真实 Hook 安装、首次／重复进入群成员资料页的触发与布局。
2. 原生历史 Activity 的真实跳转、Intent 消费和显示结果。
3. Nice 页面主题、条目尺寸、大字体和原生资料页显示。
4. 与现有资料页、聊天观察、沉浸和着色功能同开及分别关闭的实际行为。
5. 同设备同条件的关闭／单开／多开／反复启停，以及至少 60 分钟的帧耗时、CPU、GC、线程和内存趋势。

Android/R8、原生 ART 和上述实机项目均待验收；本地 fixture 或编译通过不代替这些结果。
