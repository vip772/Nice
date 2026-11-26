# 首页悬浮底栏：远端整合与交付

按用户最新要求，先拉取远端更新并适配，再统一中文提交推送。此前“不提交推送”及 1.0.120（129）保留工作区的记录均为整合前历史快照。版本为 **Nice 1.0.121（130）**；底栏入口为「功能 → 美化功能 → 悬浮扩展 → 首页悬浮底栏」，默认关闭。

## 整合范围

- 原底栏开发基准为 `45aa8200357ab6a23fa3d103b9c230b64e6286ad`；移植本地提交为 `3919d1a`，该提交未直接推送。
- 本轮 `git fetch origin dev` 核对远端为 `0d20f6b49872a2e24d86d4160b72675e6fdbddcf`，新增「消息文本颜色」及其延迟清理缓存、full-bind 共享订阅和莫奈前景交接。
- 在远端之上重放底栏：同时保留两项功能的定义、安装器、入口、备份、各自预算和恢复语义。共享管理器只加入底栏已审查的精确目标与顺序；消息文本颜色 full-bind 准入和成功观察未回退。
- 远端 14 项生产源码中，除功能定义、资源计划、安装器表、共享绑定这四处必要整合外，其余逐文件完全一致；底栏 app/runtime 生产修改相对 `3919d1a` 仅安装器表和共享绑定有远端新增项。详见 [源码保留核对](integrated/source-preservation.json)。
- 接续时发现前轮冲突处理脚本误吞 README、UiFoundationChecks 和 check_project 的尾部。已从 `0d20f6b` 完整恢复再合入底栏条目，未减少原有断言或套件。HostRuntime 的独立状态夹具增加 HomeBarOwner.configure 同边界替身，实际底栏行为由生产安装器回归验证。

## 资源容量

数字为声明／准入容量，不是同时安装的物理 Hook 数，也不是设备 RAM/GPU 实测。原底栏 34 条、136 MiB 图形额度及大视口第二窗口可能拒绝的边界保持；详细峰值计算和旧 32 条负向对照仍见 [移植审查](REVIEW.md)。

| 项目 | 远端整合前 | 整合后 |
| --- | ---: | ---: |
| 功能数 | 33 | 34 |
| 修改／通用／转交额度 | 393／1011／412 | 413／1036／415 |
| 缓存／图形条数 | 21756 | 21790 |
| 缓存／图形权重 | 97.59375 MiB | 233.59375 MiB |
| 全局字节上限 | 98 MiB | 234 MiB |
| 全局剩余额度 | 425984 B | 425984 B |
| 修改分区总容量 | 449 | 474 |
| 句柄分区总容量 | 1304 | 1334 |

98 MiB 远端基线已包含消息文本颜色独立 2 MiB；本次只增加底栏既有 136 MiB，未借用或缩减另一功能预算。任务槽仍为 58，observe／after／scoped 声明为 32／205／4；其他全局上限保持。精确字节及独立核算见 [整合预算](integrated/budget.json)。

## 当前整合版验证

**14 项最终主检查全部退出 0**，命令、环境变量、返回码及日志 SHA256 见[整合验证汇总](integrated/summary.json)。1310 项最终生产／验证／配置输入核对无漂移；完整 SDK／Compose 的 767 项生产输入及独立运行时 SDK 的生产／依赖／编译器输入再次核对一致。81 项 Android/JVM 依赖有哈希锁，未发现重复 class。

| 范围 | 命令或实际入口 | 退出码 |
| --- | --- | ---: |
| 项目、配置、备份、框架、莫奈完整默认套件 | `python3 scripts/check_project.py` | 0 |
| 全部生产 SDK37／API102／Compose | `python3 scripts/check_home_bar_ui.py --classes-dir … --report-dir …` | 0 |
| 沉浸首次聊天、后台恢复、全部直接关联消费者 | `NICE_CHAT_WORK=… python3 scripts/check_immersive_first_chat.py` | 0 |
| 底栏真实所有者、app 分配器与中央图形容量 | `python3 scripts/check_home_bar_runtime.py --sdk … --work … --suite all` | 0 |
| 莫奈与沉浸精确成功观察共享 | `python3 scripts/check_monet_tab_sharing.py --work …` | 0 |
| 原置顶分组真实安装器、共享管理器及模型 | `python3 pinned-existing-sdk-runner.py --sdk-work … --work …` | 0 |
| 完整消息 SDK、原生签名、共享触发与系统时间 | `NICE_MESSAGE_WORK=… python3 scripts/check_message_details.py` | 0 |
| 当前文本颜色生产渲染、生命周期与恢复 | `python3 scripts/check_message_text_color.py --reuse-message-work …` | 0 |
| 宿主状态／启动恢复 | `python3 scripts/check_host_runtime_status.py` | 0 |
| 数据库冷启动恢复 | `python3 scripts/check_host_database_startup.py` | 0 |
| 生命周期恢复信号／旧代通知 | `python3 scripts/check_host_recovery_signals.py` | 0 |
| 悬浮标题栏／输入框实际安装及恢复 | `python3 scripts/check_floating_install.py --sdk … --work … --suite all` | 0 |
| 悬浮共享适配器、背景／系统栏／间距恢复 | `python3 scripts/check_floating_runtime.py --sdk …` | 0 |
| 原始 APK／DEX／smali 的底栏 52 项合同 | `python3 scripts/check_home_bar_native.py --output …` | 0 |

省略的完整临时路径由各项 JSON 收据登记；表格不作为可直接复制的简写命令。置顶分组复用本次 first-chat 完整 SDK，原 runner 精确验证源码／依赖／编译器 stamp 和前后 class 哈希，仅省略两条重复 SDK 编译调用，全部原 JVM 断言仍执行。文本颜色复用本次新消息图，并重新编译当前颜色 runtime；输入冻结及再次哈希核对保证它与本次源码一致。默认项目检查实际执行莫奈前景交接回归，不用过滤专项替代。

保留此次夹具失败：[初次文本颜色日志](integrated/textcolor.log) 的消息前置图在 `Distinct fixture targets available` 断言退出 1。当前物理分区总容量已为 474，旧 String／Arrays／Collections 方法池不足；只增加 Math 的独立代理方法，原精确到限、超限拒绝、归还、并发和失败断言均保留。消息完整图与文本颜色专项已重新执行并退出 0，未调低生产预算。最初 1310 项输入到最终输入仅此一个测试驱动发生变化，详见[夹具变更登记](integrated/fixture-correction.json)；其他已完成检查没有使用此驱动，生产和 SDK 输入始终未变。最终 [inputs-final.json](integrated/inputs-final.json) 与 [input-check.json](integrated/input-check.json) 一致。

所有整合版证据放在 `integrated/`。同目录原七组日志和 summary.json 保留为 `45aa820` 时点，不用于证明整合版通过。

## 接续最终回归与修复

这组回归是对原 14 项整合检查的补充，专门冻结最后的 Compose 关闭与生产 owner 清理修正；不是把早先输入收据改写成新源码结果。四项最终续检均退出 0，完整日志、结果和输入哈希见[续检汇总](integrated/finalization/summary.json)。此前 r6/r7/r14-r17 的失败日志也保留在该目录的 `attempts/`，不以成功记录覆盖。

| 范围 | 命令 | 最终结果 |
| --- | --- | --- |
| 完整项目守卫、设置／备份、生命周期及莫奈默认套件 | `python3 scripts/check_project.py` | 0；[日志](integrated/finalization/project.log) |
| 全部 app/runtime/core/script-engine 生产源码 SDK37/API102/Compose 类型检查 | `python3 scripts/check_home_bar_ui.py --classes-dir <fresh> --report-dir <fresh>` | 0；769 个生产输入无变化、80 个依赖、无重复类；[结果](integrated/finalization/sdk-result.json) |
| 底栏资源预算、真实生产 owner、共享目标、双窗口和沉浸原生 chrome | `python3 scripts/check_home_bar_runtime.py --sdk <final-sdk> --work <fresh> --suite all` | 0；[日志](integrated/finalization/homebar-runtime.log) 与[输入哈希](integrated/finalization/homebar-runtime-inputs.json) |
| 实际 Compose 1.12.1 AAR 的父上下文、Recomposer 和生产 renderer 关闭 | `python3 scripts/check_home_bar_compose_mount.py --sdk <final-sdk> --production-inputs <final-report/inputs.json> --deps-lock <final-report/dependencies.json> --work <fresh>` | 0；[日志](integrated/finalization/compose-close.log) 与[结果](integrated/finalization/compose-close-result.json) |

复核定位出一个生产 owner 时序缺口：关闭中的账本同步回调可能把同一主线程清理再次入队；owner 的完成标记先于该队列标志清零，造成控制器仍保留所有权句柄。现改为清理过程吸收本线程同步通知，清理外的迟到／异线程信号仍合并入既有单槽；仅在窗口、账本、图形预约、生命周期注册与待办标志全部清零后，才解除 owner 并请求控制侧 reconcile。回归继续证明异步 renderer 未真实退出时仍保留图形计费、无轮询，实际完成信号后再恢复。

两个 Compose 关闭失败是 Android ViewGroup 替身缺少初始化状态及 `getChildAt` 越界语义；按平台契约补齐后，实际 Compose 清理回归通过。另一个点击动画断言原先的 3180 adapter 替身绕过 Hook dispatcher，已使其按真实拦截路径分发；断言未放宽。该运行时夹具及生产清理变化由最终全套 owner 检查复测。

这轮没有改预算：底栏 18 修改／23 通用／3 转交／2 能力租约／0 任务槽／34 图形预约与 136 MiB 上限保持，整合后全局字节上限仍为 234 MiB（声明准入，不是 RAM 实测）。最终续检仍是 JVM／SDK 层证据，不替代 Android/R8、设备 ART、实际像素／触摸及至少 60 分钟同条件性能验收。



审查复现了 `0d20f6b` 已有的关闭窗口：莫奈在控制线程失活、主线程恢复尚未执行时，`releaseForeground` 因 owner 非 active 而不交还仍持有的临时文字／链接基线。最小显式文字所有者协议随后接管，双方关闭后可能留下莫奈临时色。当前工作树与原始远端生产图均为 javac 0／该新增 driver 1；临时副本移除该 active 门禁的对照为 javac 0／driver 0。原生色、输出、命令、失败日志和输入清单见[独立复现](integrated/upstream-retired-foreground/REVIEW.md)。

该复现运行真实莫奈与 core 生命周期及前景端点，文字所有者使用协议替身；未执行真正 MessageTextColorRuntime 联合图或微信 full-bind，宿主先重写原色时该前提可能消失。未启用底栏，也未执行底栏安装器。此问题在远端与本地同样存在，未由本次移植引入；本轮保持远端莫奈代码原样，将它登记为独立既有边界，未计为本次底栏修复或通过项。Android／ART／真实像素及设备发生率尚无证据。

## 设备与构建边界

没有运行 Gradle／本地 APK 构建，没有手机操作、CI 查询或产物下载。SDK／Compose 定向编译不验证 Gradle 依赖仲裁、AGP 执行、资源合并和 R8。JVM Android／宿主／API102 Chain、位图、Compose UI 和原生行为体均有明确替身；本地通过不代替 ART、真实玻璃／图标显示、触摸与设备生命周期。

待用户验收底栏排序／隐藏和重启、角标、双击主页、长按发现、模式切换、滚动及小程序隐藏、前后台和重挂；与标题栏、输入框、莫奈、四页沉浸、置顶分组分别同开及双向启停。Android/R8、实际 ART、横竖屏／大字体和至少 60 分钟同条件内存、GC、CPU、帧耗时仍待验收。

## Git 交付

本记录随最终中文提交交付。提交完成后核对父提交含最新远端、推送结果、远端 dev 同哈希及干净工作区；具体提交哈希由最终回复与外部 Git 收据登记，避免在文件中写入自身提交哈希。
