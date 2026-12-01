# 消息菜单扩展

从 pl 移植至「功能 → 聊天功能 → 消息菜单扩展」，保持 Nice 1.0.135（144）。用户已确认此前移植版验收成功；本次将两项参数改为功能页内直接下拉，新布局仍待实机验收。原移植证据见[审查记录](evidence/message-menu-grid/REVIEW.md)，本次变更与底栏窗口恢复修复见[续修记录](evidence/message-menu-grid/inline-homebar-20261201/REVIEW.md)。

## 来源与保留范围

来源为只读 pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 的消息菜单扩展。用户对来源正常的确认不自动构成 Nice 移植版验收。

唯一 ID 为 `message_menu_grid`，路由 `message-menu-grid`。保留一个默认关闭开关、每排 5～8 个图标（默认 5）、最多显示 3～5 排（默认 3）。超过可见高度的原生菜单项保留在纵向滚动视口中；不截掉超出排数的菜单项，不增加新业务动作。

运行时复用原生 `MenuItem`、原生 View 与原生点击分发，按原有视觉排顺序重排。窗口尺寸与 density 每次打开重新获取，保留 12dp 边距、原生尺寸上限、窄窗压缩固定宽度内层和正方形图标、原分隔线显隐及绝对左上坐标夹取。其他 gravity 沿用原生坐标。构造、重排或显示失败时按快照恢复，宿主异常原样传播，宿主不重复执行。

移除旧项目设置存储、日志标签、代理显示名和 UI 依赖，只接入 Nice 必需的配置、生命周期、资源与主题适配；不导入 API82/Xposed 兼容桥。默认关闭时不安装本功能业务 Hook。

## Nice 页面与备份

[设置页](../app/src/main/java/com/nice/mm/ui/MessageMenuGridPage.kt)复用 Nice `Page`、`MaterialTheme` 和 `PaymentSwitchRow`。开启后在当前功能页直接显示「横向图标数量」和「竖向最多排数」两项统一 `PaymentChoiceRow` 下拉，选择后通过 `SettingsModel.update` 即时保存，忙碌时禁用；两行不再导航到参数子页。旧参数路由保留兼容，旧路由选择后返回本功能；功能页返回聊天分类。条目尺寸和边距沿共享组件，不嵌套纵向滚动。

[三个持久字段](../core/src/main/java/com/nice/mm/core/feature/MessageMenuGridSettings.java)全部进入统一 `ConfigSchema`，并声明 `BackupPolicy.INCLUDE`：

| 字段 | 默认值 | 有效范围 |
| --- | --- | --- |
| `message_menu_grid.enabled` | `false` | Boolean |
| `message_menu_grid.columns` | `5` | Integer，5～8 |
| `message_menu_grid.max_rows` | `3` | Integer，3～5 |

列数与排数用于下一次菜单，不因调整这两个值重装 Hook，也不立即改写已打开的菜单。`FeatureRegistry` 保持开启代际，`HostRuntime.refresh` 在 `features.apply` 后更新运行时参数。旧 Nice 备份缺少新字段时使用上述默认值，不读取 pl 私有配置；损坏、错误类型和范围外数值由统一解码器拒绝。

## 宿主合同与共存

支持声明为微信 8.0.78（3180）主进程 `com.tencent.mm`，使用注入 `Application` 的 ClassLoader。[当前保留 DEX 合同](evidence/message-menu-grid/host-3180-contracts.json)记录了精确声明、字段与指令边界；不是宿主执行轨迹，也未重新核验 APK 证书、完整指纹或 XML 层级。

| 声明 | 阶段与用途 | 所有权 |
| --- | --- | --- |
| `com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,android.view.View,android.view.ContextMenu$ContextMenuInfo):void` | 宿主及旧菜单消费者成功完成后，重新包装本帧绑定回调 | `forward_menu_sharing` 精确共享 |
| `eu5.s0.p(int,int):boolean` | 进入同步帧并包装绑定；返回／异常后恢复绑定和高度标记，失败时撤销重排 | 本功能独占 |
| `kj5.f5.setContentView(android.view.View):void` | 覆写方法包装内容之前，对原始根重排 | 本功能独占 |
| `android.widget.PopupWindow.showAtLocation(android.view.View,int,int,int):void` | 只对本帧同一 popup 补重排及坐标约束 | 本功能独占 |

owner 精确字段为 `t:kj5.t4`、`x:kj5.i4`、`m:kj5.f5`、`f:View`、`F:boolean`，绑定方法为 `kj5.t4.a(View,int,MenuItem):void`。安装器检查字段、参数、返回类型和实际声明类。原生三排 ID 为 `0x7f0a48cf`、`0x7f0a48d2`、`0x7f0a48d1`，实际顺序取 parent index；同父、方向和内容根仍在重排时校验，未知结构走原生。

DEX 中 `p` 的指令顺序是绑定（1304）→ setContentView（1372）→ showAtLocation（1700）；`F=false` 仅跳过一段高度分支，1533 处仍有测量，不能描述为取消全部原生测量。上述偏移是 code unit，不是运行时间。

共享创建目标原有 `message_forward`、`script_plugins`、`conversation_analysis`、`edit_message` 消费者。只新增本功能对该创建目标的权限，不授予点击、转发完成或 SNS 权限。适配器局部顺序为该目标 grid=-1，使 grid 位于最外层：旧消费者先完成成功后处理，grid 最后捕获最终绑定。旧 owner 顺序保持；关闭任意一方仅释放自身订阅。

## 预算与关闭边界

[实际声明](../core/src/main/java/com/nice/mm/core/feature/FeatureDefinitions.java)为 `FeatureBudget(3,5,1,0,1,4,262144,0,0,0)`，session 上限 8。3 个独占修改加 1 个共享订阅，原 `forward_menu_sharing` 物理分区仍为 8。通用句柄实际为 4 个修改订阅＋1 个 runtime owner，共 5；缓存关闭门只占 session 对象，不再计一枚通用句柄。缓存门、owner 与四订阅合计 6 个 session 对象。1 个任务槽用于合并主线程恢复，不创建工作线程或轮询。

最多 4 个活跃／待恢复帧，每帧按 64KiB 申报，共 4 项／256KiB；每帧最多 128 菜单项、8 层绑定包装和 256 个子布局快照。边界外整次走原生，第五层 native-only 调用暂时屏蔽外层 ThreadLocal，避免误捕获。正常 finally 清空帧并归还预约；恢复真实失败时保留代理、撤销快照和额度，关闭重试完成前阻止新代。64KiB 是受限状态的准入权重，不是原生对象 RAM 实测。

当前全量缓存申报为 553615360 B，上限 553648128 B（528MiB）不变，余 32768 B（32KiB）。全量声明及实际容量测试见审查记录。

所有安装经 `FeatureContext` 管理。关闭先失效，再释放自身订阅；在途帧等待同步调用真正退出，失败物理卸载或恢复不虚报释放。成功显示的菜单仍由微信持有并负责原生点击，不通过强制 dismiss 或重放菜单来关闭功能。

## 本地检查与实机范围

[定向入口](../scripts/check_message_menu_grid.py)：

```sh
python3 scripts/check_message_menu_grid.py --suite core
python3 scripts/check_message_menu_grid.py --suite geometry
python3 scripts/check_message_menu_grid.py --suite sharing
python3 scripts/check_message_menu_grid.py --suite runtime
python3 scripts/check_message_menu_grid.py --suite static
```

[最终 core 结果](evidence/message-menu-grid/final-core-02/results.json)、[geometry／sharing／static 结果](evidence/message-menu-grid/final-local-01/results.json)及[最终运行时结果](evidence/message-menu-grid/final-runtime-04/results.json)均退出 0：core 342、geometry 2007、sharing 356、runtime 1377 个断言，另有统一目录及静态入口检查。core 使用真实配置／备份／Registry／Scope／预算；geometry 编译生产算法；sharing 使用生产允许表、顺序和共享管理器；runtime 编译实际 Targets、Geometry 和四个生产回调，不复制重排算法。

runtime 的 Android 声明、测量、菜单模型及物理 Hook 分发是明确替身。它验证状态／原生 View 身份／布局请求及恢复责任，不模拟真实窗口绘制、触摸、ART 或 R8。首次 Kotlin 依赖选择失败与既有 AutoCloseable lint 诊断保留在审查目录，没有改写成生产故障或通过。

实机需集中验收 5～8 列和 3～5 排、超排滚动、窄窗／横竖屏／分屏、浅深色／大字体、原生图标／动作／顺序与单次点击，再覆盖四个旧消费者同开、两种启停顺序、参数下次打开生效及备份导入导出。Android/R8、真实 API102/ART、显示／触摸和至少 60 分钟同条件 CPU、GC、内存及帧耗时仍待验收。
