# 源码与资源生命周期审查

> 本文为旧HEAD、无业务功能阶段的历史审计。当前1.0.29已完成198个生产文件的本轮审查与有依据的优化，具体已改/保留边界及18组本地证据见[当前审查](evidence/records-startup-review/REVIEW.md)；本文不作为当前缺陷全部仍存在或已解决的证明。

## 基准与边界

- 审查基准：dev，HEAD b8b21facf9a8283f7226cf8e1bbee4c1ffb2f309，包含本地未提交的 HomePage.kt、SettingsPage.kt 页面改动。
- 阅读范围：app、core、runtime 全部手写 Java/Kotlin 生产源码；core 三组测试、Android ReceiverCheck；Manifest、Gradle、R8、CI、检查脚本及架构/功能准入文档。未审计 libxposed、AndroidX、Compose、DexMaker 等第三方实现。
- 本轮为源码审查，未修正运行逻辑，未运行 Gradle、Android/R8 构建或实机内存测量。静态结论不能证明微信长期使用无泄漏或不卡顿。
- 本地 python3 scripts/check_project.py、git diff --check 通过。前者覆盖核心 Java 行为与部分源码守卫，不编译 Compose，不覆盖 Android 运行时竞态。

## 总体结论

分层和容量边界已有基础，当前没有注册业务功能。不能认定所有源码都已标准规范、生命周期完整正常，亦不能把空业务功能状态推广为以后多功能运行安全。下列缺口需要在接入业务功能前闭环。

## 优先问题

### A1 高：运行时关闭与刷新缺少统一串行边界

位置：runtime/.../HostRuntime.java，start、refresh、close。

close 是公开方法，利用 closed CAS 避免重复关闭，但没有与控制线程的整个初始化/刷新事务串行化。可出现：

1. refresh 通过 closed 检查后暂停；另一线程 close 看到 observing=false 并执行清理；refresh 恢复，注册 observer 并设置 observing=true。注册动作发生在关闭之后，后续 close 因 CAS 已置位而返回。
2. refresh 读取配置后暂停；另一线程关闭 features；refresh 恢复调用 features.apply。FeatureRegistry.close 允许后续 apply 重开，因此未来启用功能可能在运行时关闭后重新安装。
3. start 排队任务没有入口 closed 检查，start 也没有防重复启动保护。当前 NiceEntry 正常路径只调用一次，但 HostRuntime 自身没有维护完整契约。

建议：所有控制状态变更统一串行；调用关闭先失效代际并拒绝新任务，控制线程执行最终注销与资源清理。初始化、IPC 返回、安装前后都核验代际；监听登记必须具有迟到释放能力。用可控闩锁覆盖注册前、读取后、关闭后启动等竞态，不能只补一个入口 boolean 判断。

### A2 中：任务取消不代表在途任务已经结束

位置：core/.../TaskOwner.java 的 close/done；runtime/.../HostRuntime.java 的 close；app/.../SettingsModel.kt 的 onCleared/operate。

TaskOwner.close 调用 FutureTask.cancel(true)，done 立即移除任务登记，但任务可忽略中断继续运行。HostRuntime.shutdownNow 也不能终止正在执行的 Binder 调用。SettingsModel 清理后，在途工作仍可 post 一个随后自行检查 cleared 的主线程回调；文件提供者的阻塞读写也未具备强制取消保障。这是取消/完成契约缺口，不是已证实的长期泄漏。

建议：明确“拒绝新任务、发送取消、实际结束”三种状态；工作代码必须协作检查中断和 Session.isActive，回调与写入结果应用前再核对代际。任务资源不得在仍使用它们时先释放；不得在微信主线程等待任务终止。对不响应取消的外部调用设计超时或迟到丢弃机制，不承诺任意阻塞流都能被线程中断关闭。

### A3 中：引导 Hook 卸载失败缺少一次性启动保障

位置：runtime/.../NiceEntry.java 的 attach interceptor。

bootstrap.getAndSet(null) 在卸载前丢弃句柄，unhook 的 RuntimeException 被忽略。如果实际卸载失败，回调后续执行仍会 new HostRuntime/start，且没有独立的一次性初始化门禁。外层 installed 只保护安装 attach Hook，不保护回调启动运行时。正常成功卸载路径不会重复启动；此项为失败路径风险。

建议：回调增加一次性初始化与失败回滚策略，保留可重试清理的句柄归属，记录有界的卸载失败证据。覆盖卸载失败、重复 attach 回调和初始化失败测试。

### A4 中：日志容量有界，持续错误处理成本没有速率边界

位置：runtime/.../HostRuntime.java 的 enqueueError/reportError/send；runtime/.../config/RuntimeDiagnostics.java 的 report。

错误队列容量 4，诊断最多 64 条、文件最多 64 KiB，但每个被处理的错误仍可触发同步 IPC、JSON 读取与 AtomicFile 写入。持续异常可能反复占满控制线程，延迟配置和恢复入口回报；队列有界并不限制每秒写入量。

建议：按错误阶段/类型聚合并限制频率，记录合并次数；预留或优先保障控制操作。报告必须保持有界且不阻塞宿主 Hook，诊断失败不能递归报告。

## 生命周期现有保障及边界

- 微信主进程准入，设置入口仅版本码 3180；API102，runtime 不依赖 Compose/UI。
- HostRuntime 控制线程最大 1，队列容量 4，空闲 15 秒退出；配置通知利用 dirty/scheduled 合并，无定时轮询。
- 设置入口 4 个持久 Hook，另有 1 个启动 attach Hook 正常情况下自卸载。持久 Hook 用 ResourceScope 管理；属于恢复入口基础开销，业务全关时仍存在。
- 设置入口持有应用、类、反射元数据与共享 handler，未发现自建全局集合累积 Activity/View。原生设置项仍会按微信自身生命周期存活，需要实机堆引用验证，不能保证第三方代理内部缓存行为。
- ResourceScope 容量受限、逆序释放、逐项普通异常隔离、幂等关闭、迟到句柄立即关闭。并发第二次 close 不等待第一次释放完成；unhook 抛错后没有保留失败句柄重试，不能把“调用过清理”视作“成功释放”。
- FeatureController 默认 DISABLED、失败回滚、重新开启换代；Session 可核验代际，但并不强制每个后续回调实际调用 isActive。
- FeatureRegistry 要求开关默认 false、受支持版本、统一 schema、资源数量上限；当前没有业务定义。每功能 Hook/线程/缓存预算、进程声明与 UI 启用项关联尚不是统一代码强制约束。
- TaskOwner 同时登记数有上限，队列拒绝策略显式，完成/取消后移除，不把所有历史任务永久积累；借用线程池不负责 shutdown。
- 配置输入最大 1 MiB、最多 256 项、字符串最大 4096 字符；校验、校验和、受限 IPC 与原子写入已具备。未发现聊天数据缓存、图片缓存、无限任务队列或周期扫描。
- Nice 设置进程单独使用 1 条工作线程、队列 4、空闲 10 秒退出；文件流使用 use 关闭。其内存应与微信进程分开测量。

## 清晰度与规范缺口

1. 多处 Java/Kotlin 把声明、状态转换和异常处理压在单行；存在通配导入、缩进不一致、源码末尾缺少换行、FeaturesPage 未使用 clickable 导入。可读性仍需统一，但不应在功能修复中混入全仓格式重写。
2. ARCHITECTURE、README 保留部分历史范围描述；应把当前契约与历史验收分开，避免把旧总开关、安全模式或旧首页字段当成当前能力。
3. UiFoundationChecks 强制 schema/catalog 为空，是退役示范功能的阶段守卫。接入真实功能时需要替换成明确白名单与契约检查，不能直接删除检查以求通过。
4. FeatureCatalog、FeatureRegistry、配置 schema 与 UI 路由没有统一业务注册来源；“已开启功能”目前是硬编码空页，后续必须关联权威启用配置及运行状态，区分已配置开启、成功运行、失败/不兼容。
5. 现有检查不是完整架构/资源语义检查；Android observer、Hook、Binder、代理类加载与 UI 生命周期需要独立验证。

## 后续每个功能的接入硬约束

- 默认关闭；唯一 ID，显式声明包/进程/版本范围、不兼容时安全停用，保留正常功能语义。
- 一份资源清单：每个 Hook、监听、任务、线程、文件/游标、图片与缓存的创建者、所有者、清理动作和执行线程。共享资源需明确引用计数和最后使用者释放，禁止页面对象进入进程级全局引用。
- 安装即登记资源；中途失败逆序回滚；关闭先使代际失效、拒绝新工作，再取消和清理；迟到回调不修改宿主状态，迟到句柄立即释放。支持重复关闭、重新开启及初始化失败恢复。
- 每功能提交具体预算：Hook 数量与触发频率、执行时间、最大并发、队列长度、满载策略、缓存项数/字节数/淘汰策略及日志速率。没有预算或预算只写“有界”不准入。
- 优先借用受控工作池；禁止每次 Hook/滚动/绑定创建线程，禁止无界执行器/队列。任务拒绝不能导致宿主异常，关键操作不能静默丢失；取消不等同结束。
- 主线程及高频 Hook 禁止磁盘/网络/图片解码、遍历扫描和逐条日志。必要数据提前准备，只在相关事件更新；不得为了减内存删掉必要状态或破坏正常功能。
- 缓存按实际字节设置上限；关闭清空，账号切换/页面销毁按所有权处理，避免弱引用被当作替代清理的万能方案。JNI、Bitmap、代理类与框架 Hook 的常驻成本分别记录。
- 新设置走统一 schema/备份/迁移；启用列表和编辑入口使用同一权威功能 ID，不把导航分类当作业务功能。
- 准入证据包括默认关闭、开关重复循环、安装半途失败、迟到结果、队列满、清理异常、版本不匹配、备份恢复与关键功能行为回归。SDK/纯 Java 测试不能替代 CI Android/R8 和实机。

## 实机性能验收边界

固定设备、微信 8.0.78（3180）、相同 APK/框架和操作脚本，对比未启用模块、仅基础入口、单功能、多功能、反复开关及长时间使用。分别记录微信与 Nice 的 PSS、Java/native heap、线程、队列峰值、Hook/监听计数、页面对象引用及帧耗时。

使用同一预热/采样条件比较关闭后趋势与堆中保留路径；区分 JVM/类加载常驻、分配峰值和真实不可达未回收，不能用单点 PSS 或一次 GC 证明泄漏。必须同时验证功能正确性与交互流畅度。本轮无上述数据，内存收益与无泄漏结论均未验收。
