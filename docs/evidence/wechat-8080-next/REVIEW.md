# 微信 8.0.80 分项准入与本地验证

Nice 1.0.139（148），基于 `dev2@b43f147b`。主进程的[兼容矩阵](../../HOST_COMPATIBILITY_MATRIX.md)已与正式注册器逐行比对。微信 8.0.78（3180）和 8.0.80（3220）各准入 66/66，未知档案 0/66。3220 从[双入口阶段](../wechat-8080-20261214/REVIEW.md)的 32 项，经首批 47 项，本次增加 19 项。设备检查顺序见[接续清单](../../WECHAT_8080_PROGRESS.md)。

## 构建与注册器

- 只读对照用户指定的 8.0.80（3220）单包，286320088 B，SHA-256 `024c53bfc192c463d56b66a676d9133f6d5b1cdcd435601d02d4f6632a333152`，以及 8.0.78（3180）单包，280614450 B，SHA-256 `41f7dc1f720767fa78fa20dd13ea034b817bbf6ebd23dfd1324c647499c9c1ba`。`python3 -B scripts/check_host_build.py --host-apk <8078> --host-8080-apk <8080>` 退出 0。构建元数据不是签名或 ART 验证。
- `python3 -B scripts/check_host_admission.py --rows` 退出 0。`admission-66.log` 第 69–72 行显示 3180 发布 69 项能力，3220 发布 68 项，UNKNOWN 不发布能力。真实定义、清单、注册器及绑定表覆盖 66 个 ID，业务安装器由替身计数。原有 7 项旧合同依赖拆为独立能力，另有 12 项逐项发布。`LEGACY_CONTRACTS` 只在 3180 保留，当前功能没有一项要求它。目录与 DEX 依赖仍分别有 31、23 个功能。
- 配置继续由 `HostRuntime.refresh → FeatureRegistry.apply(config, environment) → RuntimeFeatures` 进入主进程真实安装器；能力声明不提前取得资源。设置会话与普通目录独立于快捷入口。原有开关 ID、默认值及备份格式不变。

## 本次 19 项的正式验证

以下按共享目标和实际依赖分组。各组记录了生产代码、宿主替身、故障对照及复跑方法。候选阶段只用于排查，最终结果均使用正式能力清单。所有消息、账户、媒体和脚本样例均为测试数据。

| 组别 | 证据范围 |
| --- | --- |
| [N 转发](FORWARD.md)、[快捷引用复读](SWIPE.md)、[语音四项](VOICE.md) | 两版各 14 组转发，四入口与三项语音同开 80 轮，复读账户等待和行复用，语音独立播放、合并、逐条处理及清理。 |
| [置顶分组、好友直达](PINNED_FRIEND.md) | 两版各 25 轮置顶分组，好友直达各 12452 条集成断言、240 轮共存和 170 条表情断言。 |
| [自定义通知、聊天工具栏](NOTIFICATION_TOOLBAR.md) | 两版各 19 组通知、3464 条断言，工具栏各 7908 条。覆盖头像共存、取消交接、工具栏重挂和原生点击。 |
| [群员头衔、实名尾字、群聊分析、脚本插件](GROUPS.md) | 两版各 3125 条尾字集成断言、七类 59 条故障断言。实际资料页和尾字按同一成员的不同对象核对回包。分析各 2127 条断言，插件菜单独立复验。 |
| [朋友圈本地三项](SNS_LOCAL.md) | 两版分别 5461、5459 条检查。区分行号与动态 ID，同开 18 个物理目标。 |
| [艾特扩展](MENTION.md)、[无视撤回](RECALL.md) | 核对消息写入、完整绑定、游戏表情、撤回记录、提示和清理。艾特与插件共享分发使用实际 RuntimeServices 和合成成功观察者，插件写入观察业务另测。 |

## 整合检查

JDK 17，在仓库根目录以 `python3 -B scripts/` 运行，重型 JVM 使用 `flock /tmp/nice-next-jvm.lock` 串行。本次 `W=/tmp/nice-8080-followup-pNMJfv`，`FULL=$W/sdk-final`。复跑请用全新输出目录。日志和编译缓存留在本机，复验不依赖这些临时目录继续存在。

| 命令及环境 | 回执与结果，均退出 0 |
| --- | --- |
| `check_payment_page_sdk.py`，`NICE_SDK_OUTPUT=$FULL` | `sdk-final.log` 第 563–566 行。全量 core、runtime、script-engine、app 共 1102 个生产输入，编译前后无变化，55 个 AAR 要求核对通过，无重复类。使用 SDK 37、API 102 和 Compose 编译器。 |
| `check_project.py`、`check_host_version_leaks.py` | `project-all.log` 和 `host_version_leaks-all.log`。覆盖注册顺序、默认安装、配置与备份、容量、失败清理和版本隔离。 |
| `check_settings_entry_late.py` | `settings_entry_late-all.log`。5093 条检查，两版各 128 种能力排列，20 次重开、四个故障点、回滚与失败重试。请求 22 用独立插件能力，选择器及管理操作使用替身。 |
| `check_quick_terminate.py`，`NICE_TERMINATE_SDK_CLASSES=$FULL` | `quick_terminate-final.log`。重验全部生产输入。3180 的 11 项组合 118 个目标、80 轮，3220 的快捷设置与强停 2721 条检查、80 轮和六个安装故障点。退出动作限隔离 JVM。 |
| `check_message_menu_grid.py --report-dir "$W/grid-r3"` | `grid-r3.log`。核心 342、几何 2007、共享 5692 条断言。七个创建和六个点击所有者，每版 80 轮组合，各 1410 条运行时断言。 |
| `check_media_features.py`，`NICE_MEDIA_SDK_CLASSES=$FULL` | `media_features-final.log`。重验生产输入。保留的媒体组合 80 轮、86 个目标，含资料页共 96 个。半屏和原图、合并组合 160 轮。新版专项另见[相册](ALBUM.md)。 |
| `check_payment_installation_8080.py --sdk "$SDK" --work "$W/payment-integrated"`、`check_payment_video_runtime.py`、`check_payment_video_8080.py` | `payment-integrated.log` 与两版视频日志。复用首批 SDK 依赖，重编 232 Java 和 19 Kotlin。两版各 20 轮、双支付 31 个物理目标。新版视频 412 条断言，详见[清理回归](CLEANUP.md)。 |

## 首批 15 项与关联检查的历史回执

以下命令在仓库根目录运行，省略共同前缀 `python3 -B scripts/`。JDK 17，`SDK=/tmp/nice-dev2-entry-stage/sdk-final` 为此前已解析的 SDK/API102 依赖，`W=/tmp/nice-next-main-xvqvcQ` 为本轮临时日志根。复跑时工作目录须换新；不将临时文件当作仓库依赖。各组使用明确的 Android、宿主及拦截替身，涉及目录与数据的部分只使用合成记录。

| 范围 | 命令与结果（均退出 0） |
| --- | --- |
| 语音转文字 | `check_voice_to_text_8080.py --manifest --sdk-classes "$SDK" --work "$W/text-r1"`：两版实际安装器与正式清单，名单、行回收、账号就绪及切换、16/512 容量、20 代、失败恢复。 |
| 消息菜单扩展 | `check_message_menu_grid.py --report-dir "$W/grid-report-4"`：核心 342、几何 2007、共享 3156、两版各 1410 条运行时断言。共享 80 轮，原生一次、关闭隔离和清理重试；四个实际拦截器、20 代、4 帧及 128 项边界。初次候选编译遗漏核心测试依赖，已补全；候选不计终验。 |
| 快捷已读 | `check_quick_read_profiles.py --sdk-classes "$SDK" --work "$W/quick-2"`：两版正式清单、20 轮，拖动取消、超限、回滚、会话存储、语音写入失败恢复及过期通知动作。保留 `scaledDensity` 弃用警告。 |
| 设置 | `check_settings_entry_late.py`：3009 断言，两个版本各 64 组能力排列、请求 20–24、20 轮重开、每版四个安装失败点、容量、回滚、卸载失败重试与迟到回调。测试中的选择器为替身；22 的删除重连不触发真实插件操作。 |
| 通知目录 | `check_custom_notification_contacts.py --output "$W/picker-contacts1.json"`：两版隔离反射声明，SQLite 各 309 联系人，联系人 273、群成员 139、草稿 41 断言，20 轮取消，标签分页、账号与数据库切换、超时和容量；不等于通知安装器已放行。 |
| 首页共享 | `check_home_capsule.py --profile 8080 --recompile-against-sdk --sdk-classes "$SDK" --work "$W/home-sharing-1"`：59699 断言，部分相邻消费者为回调替身。另见[首页两项](HOME.md)真实安装器 4874 断言、双档案各 80 轮；不扩展到 RecyclerView Header。 |
| 昵称共享 | `check_chat_name_sharing.py`：2967 断言，新版头衔与昵称宽度 80 轮，两物理槽、混用拒绝、失败重试及独立关闭。`check_independent_8080.py --sdk "$SDK" --work "$W/names-independent-1"`：8078/8080 分别 274/278 断言。这里只验证共享适配器及已准入的关联功能，不等于头衔或尾字安装通过。 |

菜单按档案选择 `eu5.s0 / zu5.s0`、`kj5.i4 / ak5.h4`、`kj5.f5 / ak5.e5`，核对编译布局 `r/p/bij.xml`；外层在其他菜单项完成后绑定。已读操作按档案解析会话与消息存储，3220 的内容保存要求原生 setter 同步脏位；写入失败恢复原内容与原脏位。复用操作的通知按钮不依赖快捷已读开关。早期定向反编译选错分包失败，改按 ZIP 顺序及实际声明定位后核对，没有把不匹配的字节码当成依据。

另见[半屏及两项自动媒体](ALBUM.md)、[双头像](AVATARS.md)、[双版视频清理及两项支付安装](CLEANUP.md)。外观正式回执 `bar80-r2.log`、`imm-r5.log`：3220 底栏与沉浸、沉浸与消息详情/侧屏/首页扩展/胶囊各双向 80 轮。首次侧屏组合遇到 SDK Stub，改用抽屉及平台替身。8078 六安装器验证不推及 8080 的划动、艾特及聊天撤回。莫奈使用独立能力和分档案资源，详见本组专项记录。

## 预算与验收范围

`project-all.log` 第 59、543 行和 `grid-r3.log` 第 5 行记录了 66 项的生产资源计划。独占修改由 541 降为 540，艾特从 19 降为 18，转出的一个物理目标归入专用 `message_insert_sharing` 分区。只允许艾特外层修改、插件内层成功观察。原生失败或短路不通知插件。通用句柄 1367、自管资源 511、任务 147、缓存 22982 条、931538056 / 931570824 B（余 32768 B）、观察 32、after 252、scoped 6、租约 69、会话槽 1666。全局上限保持，缓存权重仅用于准入。常规设置装齐后两版均为 7/7，其中主会话、普通目录和置顶选择各一个，原生条目四个。其他请求由主会话管理。

本次完成源码准入、全量 SDK 编译及分组 JVM 回归。没有在同一进程同时运行全部 66 个真实安装器。未运行 Gradle、构建或修改 APK、操作微信、读取真实账户或聊天、执行真实发送或交易。Android/R8、真实 ART、Binder、界面像素与触控、媒体以及同条件至少 60 分钟内存、CPU、GC 和帧耗时均待验收。各专项中的工作树和 Git 状态只记录当时阶段。本次统一提交推送由后续授权覆盖，以远端 `dev2` 核对结果为准。
