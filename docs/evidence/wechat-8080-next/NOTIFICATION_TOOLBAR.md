# 自定义通知与聊天工具栏双版本复验

基于 `dev2@b43f147b` 的工作树，保留 1.0.139（148）。本次沿用已有双版本改动，补全正式准入回归，并修复通知取消交接。两项由 Nice 既有设置和备份进入 `HostRuntime.refresh`、`FeatureRegistry.apply` 和各自的安装器。均限微信主进程，分别要求 `CUSTOM_NOTIFICATION` 或 `CHAT_TOOLBAR`，同时要求 `DEX` 与 `DIRECTORY`。未知版本和缺少能力会撤销旧代，清理未完成时继续计费，完成后再应用才能重装。8080 没有借用旧合同。

## 聊天工具栏

| 入口 | 8078 / 3180 | 8080 / 3220 |
| --- | --- | --- |
| `ChattingUIFragment` 进入、恢复、开始退出，三个实例无参 `void` 方法 | `a1/L0/c1` | `Z0/K0/b1`，新版 `c1` 是退出结束 |
| `ChattingUI` 取当前 `ChattingUIFragment` | `o7()` | `M7()` |
| 聊天输入区 | `0x7f0a0f94` | `0x7f0a0f9b`，提示定位按 `sup` 适配 |

两版均由 `ChatFooter` 两个构造、附着和三个聊天信号接管已有与新建输入栏。保留原有的关闭语义，界面开关关闭时六个基础目标继续服务提示避让，已经安装的网格让宿主直通。新版 DexSQL、JADX 单类和 Smali 显示 `com.tencent.mm.pluginsdk.ui.chat.g(AppPanel).a(int,int)` 会同步调用静态 `AppPanel.r(AppPanel)`。只合并正在测量的同一面板的重入，原生初始化一次。复用、卸载和晚到回执仍按原代、当前会话、Activity 和账户判断。快捷回复仅构造合成请求，未实际发送。

保留 1 个独占修改、10 个通用句柄、3 个受管资源、1 个任务、8 MiB、2 个租约、4 个成功观察和 12 个会话槽。共享构造和附着分别核对独立释放、回滚、宿主一次和异常传播。上限测试包含 32/33 个输入栏及面板，104/105 个主线程回调，移除失败和重试期间保留计费。工具、设置和四个配置字段保持原样。

## 自定义通知

- 只订阅 `com.tencent.mm.plugin.messenger.foundation.a2.b` 成功的新增消息，不重复订阅委派入口 `c`。新版消息为 `storage.f9`，来源按 `lm.d8.G`，账户与存储使用 `zp0.j1`、`w41.z1`、`g9.mb/U3/Qd`，免打扰使用 `h2.Fj`、`k4.n`、`w41.e2.S`。保留 3180 的 `storage.e9` 和 `gp0.j1`。按版本解析，DEX 备用查询仍须匹配声明类、返回类型、静态性、参数和方法名。
- `com.tencent.mm.booter.notification.m0.a` 经 `e0.b` 构建通知，参数从 `tm.a` 换为 `wm.a`。核对新版 `f/g/o`、`NotificationItem.h/f/i/m` 及 `NotificationItem.a(Context)`。JADX 与 Smali 确认通知对象和会话身份传递。清理 `i0.b()`、前台 `x.d` 及 `vm.o/x.a` → `ym.o/x.a(String,boolean,boolean)` 按作用域处理。原生优先，899/900 ms 边界、冷启动、免打扰三态、规则、隐藏详情、合并去重、已读与回复权限均有替身用例。
- 两个 `NotificationManager.notify` 按自定义通知、自定义头像、圆形头像顺序进入。Item 和 builder 由通知和自定义头像共享。本次两版均跑三个真实安装器，弥补此前头像单项核查时 8080 尚未准入通知的缺口。`a2.b` 另与自动红包、自动转账、插件、自动缓存、实名尾字、进退群监控六个回调共享。六方为替身，只验证共享分发、一次执行和独立启停。
- 合成通知 A 的取消已取快照且被闩锁阻塞时，让 B 也变为可取消。旧实现丢失第二次请求，释放闩锁后 B 会一直等第三个事件。修复后在快照内清除本轮请求，新增请求留至 `TaskOwner.submit` 的 `afterExit` 再交接，提交拒绝也关闭临时 owner。失败本身不会触发自循环，保留未取消通知，显式关闭重试后释放。仍只占原单个清理任务。
- 预算不变。5 个独占修改、5 个共享订阅、2 个成功观察、21 个句柄、9 个受管资源、2 个租约、24 个会话槽、8 个任务、65 个缓存项。规则及工作状态保守估算 15990784 / 16777216 B，含图像总计 33554432 B。完整生产目录 931538056 / 931570824 B，余 32768 B。资源夹具移除过期的 528 MiB 历史公式，改查生产目录余量与通知自身声明。这些数值用于准入，实际 RAM、系统通知和 Binder 负载待测。

## 复现和结果

仓库根目录，JDK 17，`SDK=/tmp/nice-dev2-entry-stage/sdk-final`，本次 `W=/tmp/nice-notice-toolbar-X3qp4S`。临时目录用于日志和编译输出，重跑选用新目录。表中命令均使用 `flock /tmp/nice-next-jvm.lock python3 -B scripts/` 前缀，日志相对于 `$W`。每轮定向编译复用 SDK 依赖，正式结果由生产清单给出，两个版本在不同 JVM 运行。

| 命令 | 回执与覆盖 |
| --- | --- |
| `check_chat_toolbar_runtime.py --sdk "$SDK/runtime" --work "$W/toolbar-final" --report-dir "$W/toolbar-final-report"` | `toolbar-final.log` 退出 0。每版 5 套 7908 断言，动作和相机各 20 轮、40 轮回执、60 轮恢复、7 处安装失败、缺能力和未知版本，测量一次且为 1080×193。定向输入稳定 |
| `check_chat_toolbar.py --suite chip`、`--suite sharing`、`--suite core` | `toolbar-chip.log`、`toolbar-sharing.log`、`toolbar-core.log` 均退出 0。提示定位 20 轮及稳定 10000 帧、8 个附着消费者 697 断言、16 个工具 135 断言 |
| `check_custom_notification_profiles.py --sdk "$SDK" --work "$W/notice-published-r3"` | `notice-published-r3.log` 退出 0。定向 193 Java + 14 Kotlin，既有编译警告，输入稳定。每版 19 套 3464 断言，三安装器和共享消息各 80 轮，12 处安装失败及 64/65 容量，含取消交接、失败保留和重试 |
| `check_custom_notification_contacts.py --output "$W/contacts-final.json"` | `contacts-final.log` 退出 0。每版合成 SQLite 309 联系人，273 联系人、139 群成员、41 草稿断言，20 轮生命周期、标签分页、取消、缓存重开及身份隔离 |
| `check_custom_notification_resources.py --work "$W/notice-resources-r4"` | `notice-resources-r4.log` 退出 0。3180 共享夹具 7 个头像目标、两个消息目标和 7 个消息消费者，共 720 轮、13995 检查。队列与铃声 236 检查、20 代，含 160/161 回调、4/5 铃声。另在所生成的 `classes` 上执行 `java -ea -cp "$classes" com.nice.mm.runtime.host.customnotification.NotificationOwnerResourceChecks`，`notice-owner-repeat.log` 显示 10 次独立 JVM 全过 |

准入前的两项专项分别在正式命令上追加 `--candidate`，改用独立输出目录，`toolbar-c2.log`、`notice-c2.log` 均退出 0。该选项仅用于 3220 尚未发布时的能力隔离。`notice-final.log` 为新增取消失败用例前的正式通过记录，每版 3449 断言，以上表新版为准。

失败记录保留在临时工作目录。`toolbar-pre.log` 和 `toolbar-c1.log` 各退出 1，先补齐替身高度，再校正失效后对异步 UI 清理的观察时点。`notice-c1.log` 退出 1，涉及共享重开、账户失效和未知档案。`notice-negative.log` 在原实现上复现两版启动通过而取消交接各退出 1。`notice-resources.log` 退出 1 对应旧预算公式。`notice-resources-r3.log` 退出 1 对应铃声加载取消后尚未退出，夹具现以 5 秒上限等待实际在途任务归零再处理主线程清理，保留旧铃声不能播放和重开代数断言。

上述检查使用离线宿主声明、合成数据与 JVM 替身。没有运行 Gradle、生成或安装 APK、操作微信、访问真实联系人或实际发送。Android/R8、微信 ART 和 WCDB、真实系统通知与铃声、账号切换、快捷回复、相机与面板触控、布局像素、跨版本覆盖安装和至少 60 分钟同条件内存、CPU、GC 及帧耗时仍待验收。
