# 群成员昵称宽度功能接入审查

本文记录首次本地移植的实现及验证。用户随后明确授权「远端已有更新，拉取远端适配后提交推送」，覆盖下文历史本地保留约束；当前整合与交付以[远端整合记录](remote-integration-20261205/REVIEW.md)及实际 Git 回执为准。

## 实现范围

从只读的 pl/dev（来源版本 8.0.78）移植独立默认关闭的「群聊功能 → 解除群成员昵称长度上限」。Nice 侧保留原绑定触发，仅修改群成员昵称 `TextView.maxWidth`；配置、备份、搜索、页面及运行时生命周期接入 Nice。Nice 版本号未改，仍为 1.0.139／148。

工作树基线为 `dev` 分支 `c15152c23f5708cafe9e31eca30268462c800e1f`。来源仓库 `/root/pl` 的 `dev@678d1bf887926c077eceacdd17f0989f3bd402dc` 仅读取，最终工作树无改动。本轮文件改动留在本地，不暂存、不提交、不推送。

## 宿主与行为边界

运行限定 `com.tencent.mm` 主进程、WeChat 3180（8.0.78），通过 `Application.classLoader` 解析准确实例方法：

`com.tencent.mm.ui.chatting.viewitems.b0.p(com.tencent.mm.ui.chatting.viewitems.h0, gk5.d, com.tencent.mm.storage.e9, java.lang.String): void`

昵称视图是 `h0.userTV: TextView`，会话标识由 `gk5.d.x(): String` 提供。仅在宿主绑定成功、主线程执行且会话后缀为 `@chatroom` 或 `@im.chatroom` 时设置 `maxWidth = Int.MAX_VALUE`。不改文本、span、省略、行数、可见性或父布局。控件复用于私聊时，以及功能关闭时，只在当前宽度仍为本功能设置值的情况下恢复原值。

宽度消费者只订阅共享 binder，不订阅 `q2.w0()`。共享顺序由优先级决定：宽度在外，头衔和实名尾字在内；宿主正常执行一次，后置宽度写入发生在其他装饰完成之后，原生异常身份由共享链保留。共享适配器仍有两个物理目标，没有新增物理 Hook。

## 配置与界面

配置键 `group_nickname_width.enabled` 默认 `false`，备份策略为 `INCLUDE`；旧配置缺少该键时仍关闭。功能登记在 `GROUP` 分类，路由 `group-nickname-width`，由 `RuntimeFeatures` 绑定实际安装器。界面使用 Nice 的 MaterialTheme 与现有开关行，复用外层页面滚动；分类卡片尺寸保持既有样式，返回路径指向群聊分类。

## 资源核算

以下字节数均为准入声明，不代表进程 RAM 实测。

| 项目 | 原值 | 本轮增量 | 调整后 | 说明 |
| --- | ---: | ---: | ---: | --- |
| 全局缓存声明总额 | 667,844,608 B | +65,536 B | 667,910,144 B | 来自各功能的声明权重合计 |
| 全局缓存准入上限 | 667,877,376 B | +65,536 B | 667,942,912 B | 仅因原余量不足以容纳新增账本 |
| 剩余准入余量 | 32,768 B | 不变 | 32,768 B | 新账本完整计入后仍保留 32 KiB |
| 新功能缓存账本 | 0 B | +65,536 B | 65,536 B | 512 条弱视图记录的固定权重；1 个账本项 |
| 修改订阅／通用句柄／owner 句柄 | 0／0／0 | +1／+2／+1 | 1／2／1 | 精确共享 binder 订阅、恢复 owner 与状态所有权 |
| 任务槽／能力租约 | 0／0 | 0／0 | 0／0 | 不创建后台任务或宿主能力租约 |

原先只有 32 KiB 缓存余量，少于新增 64 KiB 权重；因此全局缓存准入上限按相同 64 KiB 调整，而不是缩减原功能或账本容量。`chat_name_sharing` 物理目标容量保持为 2。

## 本地验证记录

| 检查 | 命令或范围 | 结果 |
| --- | --- | --- |
| 项目 JDK／core／source guards | `python3 scripts/check_project.py` | 退出 0；包含新增定义、默认关闭配置、目录计数、资源预算和 UI 源码守卫。预算为 667,910,144／667,942,912 B，余 32,768 B。 |
| 页面、分类入口与返回路径 | `python3 scripts/check_group_nickname_width_ui.py` | 退出 0。 |
| 共享聊天昵称 Hook 合约与生命周期 | `python3 scripts/check_chat_name_sharing.py` | 退出 0，2,121 项断言；含三方订阅顺序、逐方关闭与剩余 owner 计费。 |
| 定向 Android SDK/Kotlin 编译 | 130 个当前 core／HostEnvironment Java 与 3 个当前昵称宽度 Kotlin 源码，JDK 17、Kotlin 2.4、Android 36 | 子代理报告退出 0；这是窄编译，不等于整套安装器、app/Compose 或 Android/R8 构建。 |
| 差异格式 | `git diff --check` | 退出 0。 |
| 完整生产注册图 SDK/API102 编译 | `NICE_REALTAIL_SDK_HEAP_MB=768 NICE_REALTAIL_SDK_TIMEOUT_SECONDS=900 NICE_REALTAIL_WORK=/tmp/nice-nicknamewidth-installation-20261205-round3 python3 scripts/check_real_name_tail.py --installation` | job `bash-579a8ded03b44654` 确认 527 Java＋332 Kotlin 生产注册图和夹具编译通过；该次进程随后在 smoke 的无关 Android 替身处失败，整体退出 1，不计行为通过。 |
| 四个相关 owner 的实际安装器回归 | `NICE_REALTAIL_SDK_HEAP_MB=768 NICE_REALTAIL_SDK_CLASSES=/tmp/nice-nicknamewidth-installation-20261205-round3/sdk NICE_REALTAIL_WORK=/tmp/nice-nicknamewidth-installation-20261205-round5-chat python3 scripts/check_real_name_tail.py --installation` | job `bash-5977acc5e9fa48e8` 退出 0，共 2,743 项断言。复用上述已完成的生产编译，再编译当前 Java、相关 Kotlin overlay、平台边界和检查；不是第二次全生产 Kotlin 编译。 |
| 全生产 SDK/API102/Compose | `python3 scripts/check_home_bar_ui.py --classes-dir /tmp/nice-nicknamewidth-sdk-compose-20261205/classes --report-dir /tmp/nice-nicknamewidth-sdk-compose-20261205/report` | job `bash-6ee121ba4e384399` 退出 0；Kotlin 与 javac 均退出 0，978 项生产输入未漂移、80 项依赖、0 重复类，55 个 AAR 元数据检查及 renderer 调用目标检查通过；未 Gradle／APK。[归档回执](sdk-result.json)。 |

### 安装回归范围与失败修正

实际安装链使用 `RuntimeFeatures.register`、`FeatureRegistry`、`FeatureContext`、`RuntimeServices` 和生产资源服务。完整注册后、任何生命周期开始前，夹具仅保留实名尾字、群员头衔、资料扩展与本次昵称宽度四个 owner，保留它们的真实定义、配置默认值、安装器、错误断言和资源计费。其他功能未执行，不把该结果称为全部功能同时安装通过。此选择避免依赖无关默认开启的快捷设置和关闭时仍安装基础 Hook 的聊天工具栏；未替换或修改它们的生产行为。

通过场景包括：20 轮资料／尾字双向启停，头衔／尾字两种顺序各 20 轮且宽度在前／后安装，独立关闭／重装、原生结果和异常身份、迟到回调、群／私聊控件复用、两种群后缀、512／513 容量、排队与重放清理、主线程投递拒绝、setter 写入后抛错与恢复失败、50 次绑定故障停止、安装失败与卸载失败债务的保留和重试。物理 Hook、订阅、owner 和缓存份额分别核验。

保留失败事实：首次 420 秒编译超时；512 MiB 编译堆因 Java heap OOM 失败；此前代理会话一次 768 MiB 作业记录丢失，不能计作通过。父会话可跟踪的 768 MiB 运行完成生产编译后，smoke 因快捷设置 `ColorStateList` 及工具栏 `Binder` 的 Android SDK `Stub!` 失败；仅关闭快捷设置的一次夹具重试仍因工具栏失败。补充 smoke 堆栈诊断并明确上述四 owner 范围后，最终回归退出 0。未删除断言、吞掉错误或放宽行为条件。编译堆和等待时限调整不改变业务或运行资源预算。

## 尚未验证的部分

已完成的是项目／core、全生产 SDK/API102/Compose 编译和明确范围内的真实安装器 JVM 回归。四 owner 替身回归不代表所有功能同时安装或完整 Android 应用运行。

Android/R8、WeChat ART、真实群聊页面显示／触摸，以及同设备条件下持续运行、内存／GC 和帧耗时仍待实机验收。本地编译和替身检查不构成这些结果。

## 当前交付状态

本轮修改在 `dev` 分支，基线 HEAD 未变；未暂存、未提交、未推送。源码、本地定向安装回归及全生产 SDK/API102/Compose 编译完成，实机边界按上节保留。