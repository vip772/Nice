> 历史本地移植快照（9430470、提交授权前）。用户最新已授权远端适配后全部提交推送；当前为 Nice 1.0.130（139），已整合7b1a9a5，最新验证与Git交付条件见 [整合交付](remote-integration-20261127/DELIVERY.md)。下方旧HEAD/空索引/不提交推送均保留为历史，不代表当前状态。

# 圆形头像移植审查

## 1. 任务现场与范围

- 当前仓库：`/root/Nice`，分支 `dev`，基线 HEAD `9430470f9de4a3c8a4ae6a79c9ad7ff95263e08d`，来源 `/root/pl` `dev@678d1bf887926c077eceacdd17f0989f3bd402dc`。
- Nice 在本轮开始前从远端安全快进；来源仓库只读。操作前备份登记：`/storage/emulated/0/1-Nice备份/round-avatar-20261127`，包含当前工作树检查点。
- 用户约束：保留修改，不暂存、不提交、不推送；不运行 Gradle、不构建本地 APK、不操作微信/手机、不跟踪 CI。
- 功能 ID `round_avatar`，显示名“圆形头像”，来源显示名“圆角头像”。清单：①同步/来源核查完成；②Nice 接入完成；③本地验证完成；④最终核对完成，源码与本地交付清单完成数 4/4（不含实机验收）。

## 2. 完整生效链

配置定义 `RoundAvatarSettings`（开关、10～50%整数弧度、默认50%、INCLUDE备份）→ Nice SettingsModel/配置通知 → FeatureRegistry → `RuntimeFeatures` 真实安装器 → `RoundAvatarRuntime.install` → API102 修改 Hook →微信3180头像加载/worker构造与重绑、Notification.Builder两个大图入口、NotificationManager两个 notify 重载→宿主原生继续执行→代际关闭和资源清理。

宿主边界为微信 8.0.78 / 3180、主进程 `com.tencent.mm`、ClassLoader 为微信宿主 ClassLoader；Android `Notification`/`NotificationManager` 目标为平台类。安装要求 worker 线程、已声明版本/进程、目标签名可定位、FeatureContext资源准入成功。旧头像入口有 Nice 已有 worker-only DEX 备用定位和一个能力租约；worker 构造固定签名已核实；重绑入口可选，缺失时不阻断来源可缺省路径。

来源静态合同：

- `u.b(ImageView,String,float,boolean):void`：半径参数 2。
- `ds1.e` 构造器 `(LifecycleScope,String,float,boolean,String,int,kotlin.jvm.internal.i)`：半径参数 2、默认 mask 参数 5。
- `ds1.e.c(ds1.e,LifecycleScope,String,float,boolean,String,int,Object):void`：半径参数 3、默认 mask 参数 6。
- `Notification.Builder.setLargeIcon(Bitmap)`、`setLargeIcon(Icon)`。
- `NotificationManager.notify(int,Notification)`、`notify(String,int,Notification)`。

静态来源及 DEX 核验见 `native-verification.json`、上轮同指纹证据目录 `../custom-avatar/` 下的 `native-declarations.txt`、`native-worker-callers.txt`、`native-worker.java.txt`、`native-avatar-notification.smali.txt`、`native-notification-chain.smali.txt`。来源功能使用 mask bit 4 控制默认半径；Nice 在调用宿主前覆盖半径并清除 bit 4，保留其他 mask 位。

## 3. 实现与共享语义

新增/修改的主要范围：

- UI：`RoundAvatarPage.kt`、头像扩展分组入口、路由返回处理、`FeatureScreens`。
- core：`RoundAvatarSettings.java`、`FeatureDefinitions`、`FeatureResourcePlan`、配置回归。
- runtime：`RoundAvatarFeature` 薄安装器、`RoundAvatarRuntime`、`RoundAvatarBitmaps`、`AvatarShapeState`、`SharedAvatarTargets`、`SharedChatBindings`排序扩展、`RuntimeServices`/`RuntimeFeatures`登记、自定义头像 `AvatarImageOwner`形状租约接入。
- scripts/fixtures：圆形头像真实安装器回归、共享消费者夹具缺失输入修复、SNS 测试夹具的主线程派发边界修复；没有改 SNS 生产逻辑。

通知处理只在 `mLargeIcon`/extras 能证明与原 `largeIcon` 是同一 Bitmap 时同步替换，独立 Icon 保留；不重发通知、不延迟补发。自定义头像与圆形头像在五个精确物理目标共享，圆形头像对通知最终形状后置。共享回调保证宿主至多执行一次、异常传播、独立关闭和失败重试。

## 4. 资源预算审查

`docs/evidence/round-avatar/budget-current.json` 由当前真实 `FeatureDefinitions`/`FeatureResourcePlan` 编译输出，核心变化如下：

| 项目 | 既有 | 新增 | 变更后 |
|---|---:|---:|---:|
| 功能数 | 37 | 1 | 38 |
| modifyingTargets | 430 | 7 | 437 |
| handles | 1075 | 11 | 1086 |
| ownedHandles | 430 | 3 | 433 |
| observations | 32 | 0 | 32 |
| taskSlots | 60 | 0 | 60 |
| cacheEntries | 21795 | 1 | 21796 |
| cacheBytes | 437878784 | 34603008 | 472481792 |
| capabilityLeases | 47 | 1 | 48 |
| afterTargets | 208 | 0 | 208 |
| scopedTargets | 4 | 0 | 4 |
| 全局缓存上限 | 438304768（418 MiB） | 34603008（33 MiB） | 472907776（451 MiB） |

新增 33 MiB 由 32 MiB Bitmap 输出上限和 1 MiB弱状态账本组成；不是进程实际 RAM。输出另有 256 个存活发布对象上限。共享 adapter `avatar_shape_sharing` 物理容量为 5，不放宽通用独占白名单。

容量拒绝、未接收资源回滚、7处圆形头像部分安装失败、共享卸载失败保留计费及显式重试、关闭/重开、旧代迟到回调、输出32 MiB/256条边界均由 `RoundAvatarChecks` 覆盖。跨代仍被宿主引用的输出不强制回收，账本保留至弱引用清理；JVM夹具的确定性弱引用释放不是 Android GC/RAM 证据。

## 5. 关联功能与验证证据

- 圆形头像单开、自定义头像单开、两种开启顺序、两种关闭顺序、80轮实际生产安装器回归：`runtime-delivery.log`，返回码 0。
- 共享五目标、宿主一次、异常/短路/独立关闭/失败重试：`runtime-delivery.log`、`shared-consumers-final.log`，返回码 0。
- 消费者共享检查曾因 `im.t6` 夹具未被顶层 glob 载入退出 1；修正测试输入后 `shared-consumers-second.rc=0`，最终 `shared-consumers-final.rc=0`。没有修改生产逻辑。
- SNS 关联检查首次因 fixture 的 `Looper.onMain` 没有设置主线程标志退出 1；修正 `scripts/fixtures/sns/install_fixtures.py` 后 `sns-final-second.rc=0`。生产 SNS 代码未改动；旧失败日志 `sns-final.log` 保留。
- 分组/首页关联：`pinned-final.rc=0`、`home-final.rc=0`；浮窗/首页/现有共享历史证据保持且最终输入无漂移。
- SDK/API102及配置/运行时回归：`runtime-final.rc=0`、`runtime-delivery.rc=0`。
- SDK/Compose/Javac：`ui-sdk-final.rc=0`；`ui-verification-final.json`：1386项输入、`changedInputs=[]`、81项依赖校验、55个AAR元数据校验，非 Gradle/APK/R8。
- 项目静态检查：`project-final.rc=0`。
- 来源静态证据与 APK/DEX SHA：`native-verification.json`，来源文件 hash 与基线一致，三份 DEX 与 APK 成员一致。

早期失败证据未删除：`shared-consumers.rc=1`、`sns-final.rc=1` 等只代表修复前夹具状态，不代表当前生产失败。

## 6. 未验证边界与交付状态

未完成项不是代码回归失败，而是平台边界：

- 未运行 Gradle、Android/R8、APK、CI；
- 未在真实微信/ART安装 Hook；未确认真实头像像素、Notification OS投递、Icon/Bundle实际版本差异；
- 未实机操作二/三级页面、滑块、横竖屏、大字体、日夜主题；
- 未完成同设备关闭/单开/同开/反复启停的20次以上实机记录；
- 未完成至少60分钟 CPU、GC、线程、帧耗时和长期内存测量。

因此本地源码阶段可交付，但不能宣称实机完成或性能达标。当前最终 HEAD 仍为 `9430470f9de4a3c8a4ae6a79c9ad7ff95263e08d`；工作区保留上述修改和新增文件，`git diff --check` 通过，暂存区为空，未提交、未推送。