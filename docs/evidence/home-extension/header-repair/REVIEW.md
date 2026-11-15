# Nice 1.0.61（70）首页扩展挂载修复

固定清单：①日志、pl及宿主链路核对；②修复与定向回归；③完整允许检查及审查；④统一中文提交、远端同哈希及工作区复核。①至③完成，④以实际提交和远端核对为准。新版实机0/1，不以源码交付或替身测试代替用户验收。

## 问题与对照

用户报告1.0.60开启首页扩展后，日历、联系人、照片视频、天气和音乐均未显示。用户运行日志中7次记录`HomeExtensionRuntime.installRecycleGuard`的`IllegalStateException`，仅保留[相关故障行](user-home-failures.log)。这些行没有异常消息或adapter类名，不能单凭用户日志声称观察到了具体类名。

pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc`只读对照：`HomeExtensionRuntime.kt`使用`ConversationListView`的`setAdapter`、`onAttachedToWindow`与已有列表扫描定位，解开`HeaderViewListAdapter`后按实际adapter查找并Hook其`getView`，之后添加会话列表原生Header。Nice保留相同挂载位置，但移植时增加了声明类必须属于`com.tencent.mm.ui.conversation.`的限制。

3180 DEX及baksmali[声明清单](host-3180-inventory.json)和[方法体摘录](host-body-evidence.json)显示：`MainUI`的ListView分支创建`jo5.y0`，调用`jo5.l0.Y(ListView)`，`jo5.y0.Y`将自身设为ListView的adapter；`jo5.y0`继承`BaseAdapter`，自身声明非抽象公开`getView(int,View,ViewGroup):View`。`MainUI`另有RecyclerView分支，本次修复未声称覆盖该分支。

在生产修复前，以真实类名和声明构造明确Android／宿主替身，执行生产安装器和资源管理器，复现`Unsupported homepage adapter`且Header未挂载，见[旧代码失败日志](before-home.log)。日志位置、微信3180方法体和本地复现共同支持限制过窄的归因，但未直接证明用户设备运行时所用adapter类名，最终以实机复测为准。

## 修复及隔离

生产代码仅在原会话包判断外精确允许`jo5.y0`；没有放开整个`jo5`包。仍要求完整参数和`View`返回类型、非static／非abstract，Hook独占冲突、最多两个动态修改、observer数量上限、失败中止和资源回滚不变。原高频回调仍只检查本功能Header并按原语义调用宿主一次，未新增磁盘、网络、扫描或日志。

关联链沿用原有首页单独`FeatureContext`、配置、任务及资源预算。首页Activity恢复观察与相关消费者共享；`ListView.setAdapter`／`ConversationListView.onAttachedToWindow`是成功后观察，`jo5.y0.getView`是动态独占修改，未知`jo5`声明仍拒绝，不能以放宽所有权解决冲突。11个关联消费者组合包括红包、防撤回、收款、余额、插件、消息详情、快捷引用复读、N转发、筛子猜拳、一键强停和艾特；不代表全项目功能排列或原生实机兼容。

## 允许检查

六组命令输出及返回码保存在本目录，均退出0；运行完整生产代码SDK/API102或Compose检查，Android、微信及原生Hook的运行行为是明确替身。

| 命令 | 记录 | 范围 |
| --- | --- | --- |
| `python3 -u scripts/check_home_extension.py` | [home.log](home.log) | 全部core/runtime/script SDK编译；真实3180声明校验；替身中实际挂载、包装解包、行复用、宿主异常、未知adapter拒绝、失败恢复及20次启停；开启照片且无附件时可见提示、关闭隐藏及重新开启；121物理目标模拟、四种启停顺序及80次完整重开 |
| `python3 -u scripts/check_project.py` | [project.log](project.log) | 配置、架构、资源及core行为 |
| `python3 -u scripts/check_host_runtime_status.py` | [status.log](status.log) | 状态、失败恢复及生命周期，平台和安装器依赖为替身 |
| `python3 -u scripts/check_quick_terminate.py` | [related.log](related.log) | 关联菜单、11消费者118目标及启停、失败隔离 |
| `python3 -u scripts/check_payment_page_sdk.py` | [compose.log](compose.log) | 全部设置UI及路由SDK／Compose编译 |
| `python3 -u scripts/check_payment_backup_archive.py` | [backup.log](backup.log) | 首页配置和五槽媒体真实ZIP往返与非法条目拒绝 |

首次修复后回归因测试中遗漏Android `AbsListView.LayoutParams`替身，误调用仅供编译的SDK桩而空指针，定位堆栈见[fixture-diagnostic.log](fixture-diagnostic.log)；补齐替身后重跑上述完整首页命令退出0。该诊断不代表用户设备故障或单独生产修复。编译警告保留在日志。

## 待验收

未运行Gradle、未构建本地APK、未操作手机，推送后不追踪CI。Android/R8构建及微信真实ART Hook、Header布局／触摸、五类卡片显示及内容、媒体解码和权限、联系人数据库、天气／音乐服务均待实机验收。照片测试只验证无附件时的提示及开关逻辑，不证明实际图片或视频渲染。至少60分钟同条件滚动、帧耗时、CPU、GC、内存与线程队列趋势无测量结果，不承诺零卡顿或长期内存收益。
