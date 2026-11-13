> 后续状态：用户已确认本版 1.0.45 实机可用（3/3），同时指出四个功能仍需再进入子页不符合原意。1.0.46 改为分组内直接显示四开关与缓存设置；新体验另行验收。见[用户确认](../USER_ACCEPTANCE.md)及[同页设置交付](../inline-controls/REVIEW.md)。下文保留本版提交前历史。

# 自动类扩展分组与缓存名单页面修复

Nice 1.0.45（54），仓库 `/root/Nice`、分支 `dev`，实施基准 `1b4fbb1e824b622e66f85f773287bb237fe1ad54`。用户已确认上一版四项媒体基本业务验收 4/4，同时明确反馈自动缓存适用聊天无法加载，要求增加自动类扩展分组、沿用现有下拉选择并在完成后统一提交推送。验收范围见[用户确认](../USER_ACCEPTANCE.md)。

## 行为与实现

聊天功能分类现在只展示「消息详情」和「自动类扩展」两个入口。进入「自动类扩展」后依次展示自动缓存、自动查看原图、自动勾选原图、自动勾选合并。分组为 UI 导航入口，没有额外总开关，不作为新的运行时功能计数。

四项原有功能 ID、页面路由、六项配置键、默认值、容量和备份格式保持兼容；既有搜索和已开启列表继续直达原功能页面。四项搜索词增加「自动类扩展」，搜索分组名称可找到四项功能。返回链为「适用聊天 → 自动缓存 → 自动类扩展 → 聊天功能」，从搜索或已开启列表进入四项页面也有同一父级；其他分类返回逻辑不变。

缓存类型直接复用 `PaymentChoiceRow`，与自定义余额的显示方式、自动收款的现有选择一致：当前值在右、行旁展开菜单、当前项高亮和勾选、选择后即时经统一配置保存。原三种类型和对应存储值不变，已删除该页专用 AlertDialog 和展开状态。

## 名单缺陷的源码与测量证据

旧接入路径是 `FeaturesPage → Page → FeatureScreens → MediaFeaturePage → PaymentContactSelection`。Page 使用 `Column.verticalScroll`，子项在滚动方向得到无界最大高度。名单控件内部又使用 `Column.fillMaxSize` 和 `LazyColumn.weight(1f)`，其权重需要有限的剩余高度；此处不能得到正常列表区域。现有红包全屏名单在 Page 之前提前返回，自动缓存此前没有沿用这个承载方式。

本轮将缓存名单路由在 `FeaturesPage` 中、Page 创建之前独立处理，直接传入带 Scaffold 内边距的可用页面 Modifier。名单控件因此从页面取得有限高度，内部列表单独滚动，底部保存/取消保持在同一页面。未以固定列表高度或额外外层滚动掩盖约束问题。

`check_media_ui.py` 除静态核对实际接线外，还调用项目依赖中的真实 Compose `ColumnMeasurePolicy`，对相同的固定头尾和带权重列表做回归：无界高度时列表为 0 px，800 px 的有界页面中列表取得 496 px。该回归的测量对象为替身，算法来自实际 Compose 依赖；不等于已运行 Android 触摸或完整页面渲染。依赖 JAR SHA256 在[media-ui.log](checks/media-ui.log)登记。

原名单数据链已完整核查：页面 DisposableEffect 调用 `SettingsModel.loadPaymentContacts`；ContactDirectory 先校验当前账户、读取该账户完整快照，再由 ReceiverContactDirectoryTransport 请求协议 20 的分页；SettingsEntry 转交 HostContactPage，在受管 worker 中经 HostDirectory 查询好友和群聊，逐页验证账户/数据库身份、行数和字节容量；结果驱动 Compose 状态更新。取消退出会停止本次刷新并保留完整快照。名单搜索、好友/群聊分类、重试/刷新和空名单表示全部聊天均沿用现有实现，保存显式使用 AutoCacheSettings.CHATS，容量校验和取消不写入保持。

本地联系人、传输和 SQL 回归已覆盖该数据链；当前证据确认的是布局缺陷及其修复，没有设备日志证明用户手机存在另一个账户或数据库故障，不将未验证的可能性写作根因。

## 独立性、资源与修改边界

本轮生产修改集中在 app 页面/导航和四项 FeatureDefinitions 搜索词，版本递增至 1.0.45（54）。runtime、四项 SettingKey、SettingsModel、名单控制器/传输/查询及公共名单控件均未修改。没有新增、替换或删除 Hook，没有变更回调语义、共享适配器、资源额度或下载逻辑，因此沿用上一版业务和 Hook 专项证据，按变化范围补测页面与联系人链路。

新增导航对象只保存静态路由集合与字符串，不持有页面、Context 或回调。缓存类型标签在文件级构建，不为每次重组重复生成列表；复用控件仅维护页面内展开状态。页面退出沿用 DisposableEffect 取消加载。没有新增线程、轮询、图片缓存或微信主线程工作；实际帧耗时及长期内存仍需同条件设备测量。

## 固定清单与最终本地检查

| 编号 | 范围 | 状态 |
| --- | --- | --- |
| ① | 真实仓库、规范、入口与数据链调查 | 完成，基准 HEAD 和干净工作区已核实，布局约束经真实 Compose 算法复现。 |
| ② | 分组、下拉选择、名单承载与返回/搜索兼容 | 完成，保留原设置和运行时接口。 |
| ③ | 定向验证、关联联系人链路与配置/编译 | 完成，六组 6/6 退出 0，781 个非文档输入前后及交付前核对一致。 |
| ④ | 文档、统一中文提交推送与远端核对 | 文档和输入清单已整理；以包含本记录的统一提交、远端 dev 同哈希、干净工作区和差异检查闭环后计源码 4/4。 |

提交前清单为 **3/4（75%）**。本记录保存提交前时点，实际提交/推送和远端哈希在交付后的最终回报登记；不为写入自身哈希而再修改提交。最终源码/证据绑定见[local-final.json](local-final.json)，完整检查结果及日志哈希见[checks.json](checks/checks.json)，输入前后清单见[inputs-before.json](checks/inputs-before.json)及[inputs-after.json](checks/inputs-after.json)。

| 命令 | 返回码 | 验证范围 |
| --- | ---: | --- |
| `python3 scripts/check_media_ui.py` | 0 | 生产导航父级/旧路由/分组搜索和目录数、实际 Compose 权重测量、Page 外承载与下拉控件静态接线。 |
| `python3 scripts/check_contact_directory.py` | 0 | 真实缓存/控制器、2 万项、重启与账户隔离、首批可见、更新失败保留、取消/超时/迟到结果和 20 次生命周期。 |
| `python3 scripts/check_contact_transport.py` | 0 | 真实 UI 编解码和 HostContactPage/HostDirectory：300 项/3 页、重入交接、容量、账户/数据库替换、Cursor 关闭及失败处理；Android receiver/数据库体为替身。 |
| `python3 scripts/check_payment_contact_sql.py` | 0 | 生产查询在 SQLite 执行，好友/群聊过滤、备注/头像、2004 项/16 页、插入导致的游标稳定性。 |
| `python3 scripts/check_project.py` | 0 | 全部 core 行为及资源守卫，六项媒体设置备份/持久化/旧备份恢复、默认关闭和已开启目录。 |
| `python3 scripts/check_payment_page_sdk.py` | 0 | 全部生产设置 UI、真实 SettingsModel、实际路由和生产依赖的 SDK/Compose 定向编译。 |

测量回归使用内部 Compose API，仅用于测试，编译器保留该测试可见性提示；生产编译保留既有弃用 API/空安全提示。均不作 Android Lint 或 R8 已通过记录。临时测量探查中，测试 Placeable 作用域曾导致测量断言失败，已修正测试对象的高度绑定；正式归档六组均针对最终输入完整通过，没有改写失败日志或将探查结果冒充手机数据。

## 验收边界与集中复测

上一版四项基本业务按用户确认记为 4/4；本轮新增三项界面/修复验收目前 **0/3**。集中复测包括：聊天功能只见一个自动类扩展分组且四项顺序正确；缓存类型使用下拉选择并在退出/重进后保持；适用聊天显示好友和群聊、支持搜索与筛选、刷新、勾选保存和取消、返回层级正确，原有开关和已选配置保留。

本轮未运行 Gradle、未构建 APK、未操作用户手机，推送后不查询或跟踪 CI。Android/R8、ART、Binder/Parcel、实际微信数据库与屏幕显示仍待设备确认。没有补填新的性能数据或零卡顿结论。