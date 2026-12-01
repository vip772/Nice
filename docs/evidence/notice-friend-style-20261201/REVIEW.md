# 公告与好友直达列表样式修复审查

## 范围与状态

基线：`dev@8c155223580112c1f6e41b4ad9673e21436e9885`。保持 Nice 1.0.136（145），仅修复群公告卡片绘制与好友直达名单样式。按用户要求由三个子代理分别实施公告、实施好友名单及独立审查，主代理负责整合、验证与交付。

验证工作已完成，最终行为、输入指纹和编译结果见下节；Git 按本轮中文提交推送闭环，最终状态以实际核验为准。此前首次失败与修复后结果均保留，不能把中间快照混记为最终通过。

## 实现

### 群公告

- 按微信 8.0.78（3180）原生 `xq`／`xr` 公告布局核对 `bkd=0x7f0a0f6a`、通知图标 `ln=0x7f0a021c`、文本 `ll=0x7f0a021a`；限定公告卡片与包含该行的原生 `ChatTipsBarGroup`，不扩大到普通挂件。
- 对可识别的中性纯色使用既有 Nice／莫奈背景语义，保留原生色供恢复；不对未知 Drawable、滤镜或非中性原生颜色进行背景语义映射。
- 透明公告使用既有卡片外部阴影，压低平台 outline 的投影 alpha，同时保留圆角裁剪、elevation／Z 与原生点击。Tips 展开／收起的阴影跟随可见轮廓高度。
- 公告与标题共享原有 32 个视觉槽，公告按承载 View、标题按聊天 layout 分别识别；一体／分体切换不互相退役。透明公告先准入再修改属性，失败清理继续占槽。
- 复核时补齐深色 group／hyi／已验证承载壳的透明语义，避免后续再次盖入实色。既有布局／Tips 事件内退役隐藏、移除或迁移的公告，恢复自身投影；清理失败仍保留槽位。动画更新复用身份一致的已准入槽，避免每帧重新复制并扫描全部视觉槽。最终行为结论以冻结后的回归为准。

以上为已定位的源码可达缺口；用户截图中的发灰现象没有本轮设备诊断或像素测量，不能声称已唯一归因或实机修好。

### 好友直达

- 每行独立 12dp 圆角卡片，使用既有 `Theme.cardColor`、莫奈 `OUTLINE` 描边和原生 Ripple；条目间保留 6dp 透明间隔。
- 40dp 头像以 20dp 圆角背景 outline 裁成圆形，不创建额外裁剪位图。
- 水平行使用 `Gravity.CENTER`，头像与昵称整体居中；昵称为 wrap-content、单行末尾省略，并按实际列表宽度限制最大宽度，避免短昵称被 weight 铺满后产生伪居中。
- 保留五行视口、原 ListView 滚动与整行私聊点击、行复用、三页各 32 条记录和八张 96×96 头像上限，以及原请求／取消／回收流程。

## 资源与协作

不新增 Hook、线程、任务槽、配置字段或缓存额度。好友直达保持 17MiB 独立声明；标题、分体装饰和公告的正常持有及退役债合计仍受 32 槽限制。

当前声明总量为 `571506688 B`，上限 `571539456 B`，余 `32768 B`。这些数值是资源准入声明，不是进程 RAM 实测；未因本轮样式修改扩大上限或削减已有功能额度。

运行目标仍为微信 8.0.78（3180）主进程及宿主 Application ClassLoader，沿用 `FeatureContext`、既有背景交接、弱视图登记及关闭恢复。修改不新增共享 Hook；需关注的间接消费者为悬浮标题、群统计入口、背景美化及莫奈表面交接。

## 已有验证与中间失败

- `python3 scripts/check_project.py`：退出 0，见 [项目日志](validation/project.log)。包含现行配置／备份、资源声明、生命周期、莫奈协作、好友查询及项目边界检查。
- 首次三文件 SDK 定向检查：退出 1，编译器尚未进入生产源码。临时 runner 将混有多个版本的 Kotlin 库排序，旧 stdlib 抢先加载，导致 `FunctionReferenceImpl` 的 `NoSuchMethodError`。保留[失败结果](validation/sdk-startup-failure/result.json)、[命令](validation/sdk-startup-failure/command.json)和[日志](validation/sdk-startup-failure/compile.log)，不作为生产错误或成功记录。
- 修正临时 runner，明确使用已核验的 Kotlin 2.4.20 依赖后，SDK37／API102 三文件中间快照编译退出 0，输入无漂移。公告后续仍有局部修正，因此这次不计最终编译通过。

依赖复用依据：历史最终 SDK 已编译 880 项生产源码，当前差异仅为本轮三个 Kotlin 文件，其余 877 项源码同源。独立审查核对历史依赖清单 81 条（80 项依赖与 1 项 BOM POM），缺失及 SHA／大小变化均为 0。未修改的 Compose／Java 依赖据此复用，不重新运行全量 Compose。资源、持有链及最终增量结论见[独立审查](INDEPENDENT_REVIEW.md)与[依赖核对](independent/dependencies-verification.json)。

## 最终验证

- `python3 scripts/check_project.py`：最终退出 0；日志另存为[最终项目日志](validation/project-final-20261201.log)。覆盖工作树的功能目录、资源声明、配置／备份、生命周期、莫奈协作与既有项目检查。
- 群公告专项以冻结生产运行 `python3 scripts/check_floating_header.py --sdk /tmp/nice-friend-direct-136-final-sdk --work /tmp/nice-notice-header-all-final-20261201a --case all`：退出 0，22 条行为 PASS、含汇总共 23 条；145 项源码输入在测试前后及归档时均无漂移，7 项原生资源指纹已记录。最终完整浮窗回归含新增公告三组测试，见[日志](notice/final-all.log)、[结果](notice/results.json)与[输入指纹](notice/final-input-sha256.json)。
- 真实基线 `8c155223580112c1f6e41b4ad9673e21436e9885` 公告负对照退出 1，且按预期首先失败于既有 `applyTipsBarCardStyle` 后的平台 outline alpha 断言；不涉及新增 helper／字段，未发生链接错误。见[对照日志](notice/old-control.log)及[结构化结果](notice/results.json)。首次独立替身因缺少真实 `ViewParent.getParent()` 失败，补平台接口后重放同一已编译生产的公告三组通过；失败与重放均保留在 `notice/initial-fixture-failure.log`、`notice/interface-repair-replay.log`。
- 好友直达最终运行 `python3 scripts/check_friend_direct_runtime.py --sdk /tmp/nice-friend-direct-136-final-sdk --work /tmp/nice-friend-direct-136-friend-style-20261201-r2`：Kotlin、Java、平台替身、测试编译及运行五阶段全部退出 0；11,378 条断言、240 轮实际统计／标题共存，158 项输入无漂移。覆盖圆角描边、间距、圆形头像、居中和长昵称约束，并保留滚动、点击导航、头像与清理路径。测试使用 Android／3180 替身，不代表 ART／真实像素；见[运行日志](friend-direct/final/runtime.log)、[阶段结果](friend-direct/final/result.json)、[命令](friend-direct/final/runtime.command.txt)及[输入清单](friend-direct/final/inputs.json)。
- 好友旧生产对照不编译生产、不含当前 overlay；运行时从历史最终 SDK 加载与基线源码哈希一致的 `FriendDirectDialog`，退出 1 且唯一业务失败为新增“头像与短昵称整体居中”断言。类加载来源、命令、完整日志和结果见[旧版对照](friend-direct/old-control/old-control.result.json)与[日志](friend-direct/old-control/old-control.log)。
- 好友专项首次重跑在 Kotlin／Java 通过后，于平台替身编译因 `TextView.setMaxWidth/getMaxWidth` 重复定义退出 1；仅删除重复测试替身方法，独立目录重新运行全五阶段通过，生产源码未变。首轮日志与结果保留于[首次结果](friend-direct/first-attempt/result.json)和[平台编译日志](friend-direct/first-attempt/compile-platform.log)。
- 最终三文件真实 SDK 定向编译退出 0：`FloatingChatHeader.kt`、`HeaderVisuals.kt`、`FriendDirectDialog.kt` 使用 Android SDK37 与 API102 签名，`input_drift=[]`；依照最终 SDK 清单复用 877 项未变源码。命令、结果及原始日志见[编译命令](validation/sdk-final-20261201a/command.json)、[结果](validation/sdk-final-20261201a/result.json)、[编译日志](validation/sdk-final-20261201a/compile.log)及[输入基线](validation/sdk-final-20261201a/before.json)。
- 首次启动旧 stdlib 的历史 SDK runner 失败以及早期中间编译结果仍按第 38–40 行所列归档；不与本次最终编译混算。当前最终源码 SHA256：`FloatingChatHeader.kt` `810a3eb778bd001c372413679e271a0af2ec556450749229dac4ca5a2902abb7`，`HeaderVisuals.kt` `f5744cf2a562f7544935ad7df6a373ee6000bc4afdb4de7224011ca755c18c63`；FriendDirect 源码指纹随 SDK 输入基线保存。

## 设备与交付边界

本轮不运行 Gradle、不构建本地 APK、不操作手机／微信、不追踪 CI，不修改参考 pl 仓库。SDK 编译与 JVM Android／3180 替身回归不代表 ART、R8、真实绘制、触摸、私聊导航或实际联系人数据验收。

实机待验收：浅／深色、莫奈／背景美化组合，公告显示／隐藏及展开／收起，标题一体／分体切换，好友名单头像、短长昵称、窄屏／大字体／横竖屏、滚动及私聊点击；性能需同条件比较关闭、单开、多开及重复启停，至少 60 分钟观察帧耗时、长帧、CPU、分配／GC 和内存趋势。

本轮 Git 闭环按中文提交并推送 `origin/dev` 执行；最终提交 SHA、远端同 SHA 与干净工作区由交付回执实际核验。
