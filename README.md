# Nice

面向微信功能模块的独立 Android 项目。应用名 **Nice**，包名 **com.nice.mm**。
Material 3 设置界面支持系统浅色、深色和 Android 12+ 动态取色。
应用图标采用固定橙色背景与黑色 Nice 字样，提供自适应、传统及单色图标。

## 当前范围

第 1 至 3 项已由用户实机验收，清单进度 3/5。
第四项调整为 UI 与入口整备：隐藏桌面入口，移除 LSP 模块设置入口，微信设置中加入 `nice vip`。
设置界面由 Nice 独立进程承载，底部为首页、功能、插件、设置。首页展示最近真实注入回报的框架及宿主信息，功能页已接入“黑科技 → 艾特扩展”，插件页留空。
已移除亮屏示范功能、模块总开关及安全模式；旧配置经校验后迁移并丢弃退役字段。日志仅保存加载状态和错误原因，有容量上限，不进入备份。
微信入口当前仅适配 8.0.78（3180）；第四项源码、构建和实机状态见 [第四项记录](docs/STAGE4.md)。第五项尚未开始，没有长期内存和流畅度收益结论。
艾特扩展接入版本 **1.0.1（10）**：艾特全体、隐藏艾特、表情艾特、艾特高亮、艾特提醒和头像提醒均已接入统一配置与备份，默认关闭，仅适配微信 8.0.78（3180）主进程。本地项目检查及 Android SDK/API 102 定向检查通过；Compose/CI 和微信实机行为待验证，详见 [移植记录与验收边界](docs/MENTION_EXTENSION.md)。

参见 [第二项历史记录](docs/STAGE2.md)、[第三项历史验收](docs/STAGE3.md)。
## 验证

本地执行 `python3 scripts/check_project.py`，检查基础架构边界并编译执行纯 Java 行为测试。
GitHub Actions 执行相同检查、Android Lint、Debug 及 R8 Release 构建。
Debug APK 使用 CI 调试签名，仅供测试；Release 未签名，正式发布需单独配置签名。

参见 [开发规范](AGENTS.md)、[架构](docs/ARCHITECTURE.md)、[进度](docs/ROADMAP.md)。
尚未指定公开许可证。

当前开发版本 **1.0.5（14）**：黑科技新增独立“无视撤回”，保留他人撤回消息，提供本地提示和自定义提示文字，使用Nice主题，支持统一备份。适配微信8.0.78（3180）主进程，默认关闭；本地检查通过，云端构建和新增功能实机待验收，见 [接入与边界](docs/ANTI_RECALL.md)。1.0.4页面问题用户已确认通过；艾特提醒仍无效并暂停修复。

公共基础版本 **1.0.9（18）**：新增代际反射、按需能力租约、有界DexKit定位及共享只读目录域，现有功能已接入复用。本地检查通过；补丁DEX及其他宿主域仍待继续，构建/微信性能实机未验收，见 [公共基础及剩余清单](docs/HOST_FOUNDATION.md)。

当前修订 **1.0.15（24）**：1.0.14 的重复提示和撤回标记已被用户实机否决。本轮对照 pl 完整行为链核查并补齐宿主 reserved/dirty bit 写入、自己撤回固定文案、内容视图选择及首次布局重选。本地静态、SDK/API102 与视图替身行为回归通过；用户已确认新版两项实机验收通过2/2，历史3/5不变，详见 [本轮适配与证据边界](docs/RECALL_PL_ADAPTATION.md)。提交推送后不追踪CI。

当前资源审查版本 **1.0.16（25）**：完成两个注册功能及子功能资源所有权链核查，精简头像跨配置恢复元数据、减少重复来源解析、隐藏艾特补写改用消息头。规定本地检查通过；新版行为与长期性能待实机验收，详见 [生命周期审查及边界](docs/LIFECYCLE_REVIEW.md)。

当前修订 **1.0.17（26）**：核实pl设置页嵌入微信进程；Nice独立设置页新增宿主Binder死亡关联、失效恢复拒绝及独立任务清理，表情选择页同步覆盖。本地专项/SDK检查通过，Android任务栈与返回崩溃实机待验收，见 [修订记录](docs/HOST_SESSION_REPAIR.md)。

1.0.18（27）：修复1.0.17新增按键分发覆写触发的AndroidX RestrictedApi Lint阻断。仅对MainActivity、EmojiChoiceActivity的dispatchKeyEvent添加局部SuppressLint及委托说明，保留宿主存活检查与父类分发，不禁用全局Lint或添加baseline。附件日志报告6 errors/29 warnings，仅展开首条RestrictedApi，不能断言其余错误均同源。实际Core 1.16.0字节码确认底层ComponentActivity的LIBRARY_GROUP_PREFIX限制。本地项目、SDK/API102、HostSession编译均退出0；完整Lint/Android构建和实机待验收，未运行Gradle。证据：docs/evidence/key-dispatch-lint。

1.0.19（28）：修复历史撤回标记冷启动恢复缺口。原实现只在功能安装时加载一次账号记录，失败后只有新撤回路径再次加载。新增归属FeatureContext的共享页面恢复观察，恢复时提交后台账号加载并刷新已绑定行；AtomicBoolean合并在途请求，数据库与存储操作在工作线程执行并与撤回写入串行，主线程不获取该I/O锁，不增加轮询。相同账号由RecallRecords直接复用内存，账号切换清理后加载对应文件。生产RecallNotices/RecallRecords回归覆盖启动账号为空、恢复账号后不新增撤回和提示即恢复历史记录、账号切换和切回。项目检查及SDK36/API102检查退出0。未运行Gradle、未构建APK，实际微信首次进入聊天的淡化与标记仍待验收；历史总进度3/5不变。证据见docs/evidence/recall-recovery。

1.0.20（29）：接入自动抢红包、规则与群绑定、多步骤媒体回复、配置附件备份及正式安装器。默认关闭，限定微信3180主进程；完整生产源码SDK/API102与本地分层回归通过。Android/R8及实机行为、60分钟性能/内存待验收，详见docs/evidence/auto-redpacket/STEP3_DELIVERY.md。
