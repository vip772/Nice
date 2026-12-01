# 消息菜单扩展：移植与资源审查

> 用户随后确认本移植版「验收成功」。以下保留当时移植快照；功能页内直接下拉及新附件底栏异常的后续修复、当前验证和待验收范围见[续修记录](inline-homebar-20261201/REVIEW.md)。旧参数三级页描述及原 SDK 输入清单不作为后续变更的最终证据。

## 结论与范围

本轮移植已完成源码、配置、Nice 页面、受管理 Hook、资源预算和定向回归。当前功能保持 Nice 1.0.135（144），ID 为 `message_menu_grid`，路由为 `message-menu-grid`，默认关闭。此记录只覆盖本功能及其受控共享；不把 JVM／SDK 替身结果写成真实微信 UI、ART、R8 或长期性能验收。

本子任务实际写入范围仅为 `scripts/`、`scripts/fixtures/`、core 测试及本功能文档／证据；未修改生产 core/runtime/app，不暂存、提交或推送。生产文件由主代理管理；最终 Git 状态以主代理交付核验为准。

来源为只读 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`，来源功能和 Nice 适配均以代码为准，不修改来源仓库。

## 行为与 Nice 适配

- 三个 INCLUDE 字段：`enabled=false`、`columns=5`（5～8）、`max_rows=3`（3～5）。旧或缺失字段使用默认值；错误类型、越界值、损坏数据拒绝。
- 参数变化只保留当前开启代际并影响下一次原生菜单；不重装 Hook、不改写已显示菜单。
- 保留原生 `MenuItem`、View 身份、视觉顺序、绑定回调、点击监听和超出可见排数后的纵向滚动。129 个菜单项整次走原生，不截断到 128 个。
- 每次打开重新获取窗口与 density；保留 12dp 间距、原生尺寸上限、窄窗压缩、正方形图标、分隔线显隐和适用的绝对 LEFT/TOP 坐标夹取。其他 gravity 走原生。
- 构造、重排、显示或恢复失败时只回滚本帧临时改动并传播宿主异常；不重放 native 调用。成功显示的窗口仍由微信原生持有，关闭功能不会强制 dismiss 已成功显示的菜单。
- 设置页复用 Nice `Page`、`MaterialTheme`、`PaymentSwitchRow` 和 `PaymentChoiceRow`；列数／排数使用独立三级页面，返回路径为参数页 → 功能页 → 聊天分类页。

## 宿主合同与共享

[3180 精确合同证据](host-3180-contracts.json)记录了当前声明、字段、资源 ID 与 DEX 指令边界。输入包括 `/tmp/wechat8078_dex/classes8.dex` 等只读证据；该文件不是宿主执行轨迹，也不证明 XML 层级、ART 或真实窗口行为。

四个生产修改订阅为：

| 目标 | 阶段 | 所有权 |
| --- | --- | --- |
| `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,View,ContextMenu$ContextMenuInfo):void` | 创建菜单成功后捕获最终绑定 | `forward_menu_sharing` 精确共享 |
| `eu5.s0.p(int,int):boolean` | 进入同步帧、代理绑定、回滚／恢复 | 独占 |
| `kj5.f5.setContentView(View):void` | 宿主包装前重排原始根 | 独占 |
| `PopupWindow.showAtLocation(View,int,int,int):void` | 同一 popup 的尺寸、坐标和最终重排 | 独占 |

`eu5.s0` 的字段合同为 `t:kj5.t4`、`x:kj5.i4`、`m:kj5.f5`、`f:View`、`F:boolean`；绑定方法为 `kj5.t4.a(View,int,MenuItem):void`。原生三排 ID 为 `0x7f0a48cf`、`0x7f0a48d2`、`0x7f0a48d1`，视觉顺序按 parent index，不按资源数组顺序。当前实现仍对同父、方向和内容根做运行时守卫，未知结构原生回退。

DEX 事件顺序为绑定 1304 → `setContentView` 1372 → `showAtLocation` 1700。`F=false` 只跳过中间高度分支，1533 处仍有 native measure；这些是 code-unit 偏移，不是执行时间。合同中的 XML 同父／方向未独立复验，已明确保留为 runtime 守卫和实机边界。

共享创建入口的既有消费者为 `message_forward`、`script_plugins`、`conversation_analysis`、`edit_message`。适配器只向该目标授予 grid 权限，局部 order 使 grid=-1、位于既有消费者外层；不授予点击、转发完成或 SNS 权限。旧 owner 顺序、native 异常、宿主一次调用和单方关闭责任保持。四消费者双向启停及失败卸载回归见 [consumers-final-02.log](consumers-final-02.log)。

Monet 间接检查见 [monet-window.log](monet-window.log)：既有 light/dark menu patch、菜单启停／dismiss／native replacement 和窗口隔离通过。源码关联确认 grid 只重挂原菜单 View，并以原生 context 创建行与 ScrollView；不写 background、tint、filter、状态栏或 Monet owner 映射。沉浸背景 setter 只处理其已登记 owner，grid 不接管该集合。此项不是 grid 与 Monet 在真实 ART 上同开的验收。

## 最终资源与关闭口径

当前功能声明为：

```text
FeatureBudget(3,5,1,0,1,4,262144,0,0,0)
```

含义是 3 个独占修改目标、5 个通用句柄、1 个 owned 句柄、1 个任务槽、4 个同步帧、每帧 64KiB（合计 256KiB）及其余声明为零；session resource limit 为 8。共享物理分区 `forward_menu_sharing` 仍为 8。

当前真实 FeatureResourcePlan 输出（来自 [final-core-02/results.json](final-core-02/results.json)）为：

```text
features=44
exclusiveModifying=441
handles=1151
owned=453
tasks=76
cacheEntries=21870
cacheBytes=553615360/553648128
after=233
leases=53
sessionObjects=1411
```

`sessionObjects=1411` 是各功能 `resourceLimit` 的总和。它不是 handle partition 的分区和；两种统计口径不混写。缓存上限为 553648128 B（528MiB），当前申报 553615360 B，余 32768 B（32KiB）；这些是准入声明，不是进程 RAM 测量。

本功能的四个订阅加一个 runtime owner 共 5 个通用句柄；缓存关闭门是 session 对象，不另占通用句柄。缓存门、runtime owner 与四订阅共 6 个 session 对象。运行时每帧最多 128 项、8 个绑定包装、256 个调整过的子布局；第 5 层嵌套 native-only，不污染外层 ThreadLocal。

正常 finally 清理帧和预约。若真实 LayoutParams／绑定恢复失败，代理、undo、缓存额度和 owner 保留；worker close 把恢复排到主线程，未完成时阻止新代。正常尚未完成的 pending cleanup 不抛异常；已经记录的真实 cleanup failure 会在后续 `close` 重试并传播。session 关闭后的 keyed callback 不能通过 `context.report` 重复上报，但失败仍保持可观察、可重试、计费不虚减。

## 最终回归证据

| 套件 | 结果 | 证据与范围 |
| --- | --- | --- |
| core | 342 assertions，退出 0 | [final-core-02/results.json](final-core-02/results.json)：24 个设置状态、local/backup、真实声明配额、Registry/Scope、回滚、迟到回调、20 代；当前计划输出为 553615360 B |
| geometry | 2007 assertions，退出 0 | [final-local-01/results.json](final-local-01/results.json)：生产 `MessageMenuGridGeometry`，5～8 列、3～5 排、窗口边界、native cap；不是 Android 像素 |
| sharing | 356 assertions，退出 0 | [final-local-01/results.json](final-local-01/results.json)：四个旧创建消费者、双安装／关闭顺序、native-once／异常、admission、rollback、failed-unhook retention/retry、20 cycles |
| runtime | **1377 assertions，退出 0** | [final-runtime-04/results.json](final-runtime-04/results.json)：四个生产回调、View／点击身份、native failure、false／exception rollback、partial attach、in-flight close、64KiB 四帧、128／129 边界、热配置、20 代，以及本轮新增 cleanup failure close/retry/report-suppression case |
| static/catalog | 退出 0 | [final-local-01/results.json](final-local-01/results.json)：目录单项、路由、Nice 组件、热配置和 managed-hook 边界 |

runtime 这次新增的 6 个断言不是生产算法副本：它以真实 `MessageMenuGridRuntime` 驱动 Android／3180 明确替身，验证恢复失败保留 debt、worker close 排主线程、再次 close 传播真实失败、session 关闭后 callback 不重复 report，以及修复成功后恢复／计费归还。最终行为日志在 [final-runtime-04/runtime-behavior.log](final-runtime-04/runtime-behavior.log)。

## 关联验证与失败记录

- 项目现行轻量入口 `python3 -u scripts/check_project.py` 的最终工作树复核退出 0，见 [project-final-02.log](project-final-02.log)；当前输出为 44 features、441 exclusive modifying、1151 handles、453 owned、76 tasks、21870 cache entries、553615360/553648128 B、1411 sessionObjects。该检查不运行 Gradle／APK，也不替代设备验收。
- 较早的 [project-final.log](project-final.log) 保留了 128KiB 计划时点的历史预算输出，不作为当前资源总额；当前数字以 `project-final-02.log` 与 `final-core-02` 为准。
- plugin-services 定向检查退出 0，见 [plugin-services.log](plugin-services.log)。
- SDK/API102/Compose 定向最终批次 `sdk-final-02`：866 inputs，Kotlin/javac 均 0，80 artifacts、55 AAR、duplicate=0、content target=true，见 [sdk-final-02.log](sdk-final-02.log) 和 [sdk-final-02/result.json](sdk-final-02/result.json)。首轮 [sdk-final-01.log](sdk-final-01.log) 的 drift guard 是输入漂移记录，不是 Kotlin/javac 编译失败；最终批次 `changed_inputs=[]`。提交前重新散列全部 866 项，missing=0、changed=0，见 [sdk-final-02-recheck.txt](sdk-final-02-recheck.txt)。
- 7 个既有菜单消费者定向套件最终全部退出 0，见 [consumers-final-02.log](consumers-final-02.log)。首轮 [consumers-final-01.log](consumers-final-01.log) 的 ForwardCombination 失败来自把 floating 平台替身错误并入 forward union，分离既有 forward fixtures 后通过；该失败记录保留，不写成生产回归。
- 首次 core/geometry 批次的 Kotlin compiler `NoSuchMethodError` 来自混入多个旧 stdlib，已改为匹配 Kotlin compiler 的依赖选择；原始记录保留于 [local-01](local-01/results.json)。首次 sharing 编译的 `AutoCloseable.close` try lint 是既有生产警告在 `-Werror` 下暴露，sharing fixture 只关闭 `try` lint，仍保留其它 lint；记录保留于 [sharing-01](sharing-01/results.json)。
- 新增异步 cleanup-failure 测例的 [final-runtime-03](final-runtime-03/results.json) 曾因通过 `FeatureRegistry.apply` 验证一次重试的错误计数预期不符（该路径实际先关闭、再由 enable 再关闭）退出 1；失败记录保留。最终测试改由真实 runtime owner 的关闭入口直接覆盖已记录失败的重试传播、session 关闭后的重复上报抑制及修复后的再次恢复， [final-runtime-04](final-runtime-04/results.json) 退出 0，1377 assertions。

## 审查限制与实机待验收

当前证据未证明：

1. API102/ART 上真实 Xposed 安装、R8 shrink、微信真实 `PopupWindow` 测量与布局；
2. 真机不同 density、横竖屏、分屏、窄窗、深浅色、大字体下的实际像素、滚动和触摸；
3. 四个旧消费者与 grid 在真实微信窗口中同开时的最终视觉和单次点击；
4. 真实宿主 XML 层级、系统窗口合成，以及至少 60 分钟 CPU、GC、内存、队列和帧耗时；
5. 本地 fixture 之外的 ART 异常、真实 DEX/R8 运行期行为。

建议实机验收 5～8 列、3～5 排、容量内（最多 128 项）超排后的纵向滚动、129 项整次原生回退、四旧消费者双向启停、参数下一菜单生效、窗口迁移／销毁、失败恢复、备份导入导出、Monet／沉浸同开和单次点击。以上本地通过不替代这些验收。

## 文件冻结

本轮最终写入并冻结：`scripts/check_project.py`、`scripts/check_message_menu_grid.py`、`scripts/fixtures/menugrid/`、`core/src/test/java/com/nice/mm/core/MessageMenuGridSettingChecks.java`、`core/src/test/java/com/nice/mm/core/UiFoundationChecks.java`、[MESSAGE_MENU_GRID.md](../../MESSAGE_MENU_GRID.md) 和本审查记录。生产 runtime/core/app 不在本子任务写入范围；主代理可继续做其 SDK、消费者、Git 和最终交付核验。
