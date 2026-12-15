# 双版本圆形头像与自定义头像

2026-12-15，`dev2@b43f147b00d65e9441d703c586ab5fddcc83bbb9`，接手时工作树和暂存区干净。范围：两个已有的美化功能、头像适配器与专项，不改配置、附件格式、版本或通用 Hook 管理器。中央能力由主线维护。以下为 **源码、用户提供的 APK 离线合同、定向 SDK/API102 和 JVM** 结果，不是 Android 或实机验收。

## 生效链与已核实声明

两个开关默认关闭；`round_avatar` 原有 2 项、`custom_friend_avatar` 12 项及内容寻址 PNG 沿用统一备份。原有“美化功能 → 头像扩展”路由及会话长按进入指定对象设置不变。配置通知 → `HostRuntime.refresh` → `FeatureRegistry.apply(config, environment)` → `RuntimeFeatures` 中的 `RoundAvatarFeature` / `CustomAvatarFeature` → 各自运行时。仅微信主进程，由已核实档案和宿主 Application ClassLoader 选择一套声明，Android 目标取平台 Class。圆形要求 `DEX + ROUND_AVATAR`；自定义要求 `DEX + DIRECTORY + CUSTOM_FRIEND_AVATAR`。未知档案、缺项和跨版签名不放行；没有为 8080 追加旧合同。直接定位不打开 DEX；ImageView、桌面缺失才走工作线程备用查询，同一安装器复用一个租约，仍核对声明类、签名和名字，不允许其他候选绕过共享。

两 APK 只读。DexSQL `methods` 限 `access_flags IS NOT NULL`，`method_calls` 查调用者，`fields` 查类型；JADX 1.5.7 单类及 `dexsql decode` 核对分支。下表 `N:M` 为 `classesN.dex` 的局部 method_idx；`mm` 是 `com.tencent.mm`，`Scope` 是 `mm.sdk.coroutines.LifecycleScope`，`W` 是对应行的 worker，常规参数为 Java/Android 类型。

| 修改目标，另注明成功观察 | 8078 / 3180 | 8080 / 3220 | 行为 |
| --- | --- | --- | --- |
| 静态 `mm.pluginsdk.ui.u.b(ImageView,String,float,boolean):void` | 6:29080 | 6:28583 | `feature.avatar.w.dj/ej/fj` → `Gj/Hj/Ij` 等调用；设置原生半径，先恢复本代写入，再于成功后视匹配替换 |
| `W(Scope,String,float,boolean,String,int,marker)` | 12:31141 `ds1.e` / `kotlin.jvm.internal.i` | 12:4186 `at1.e` / `kotlin.jvm.internal.j` | BitmapDrawable；参数 2 半径，5 默认掩码，构造成功才登记 |
| 静态 `W.c(W,Scope,String,float,boolean,String,int,Object):void`；实例 `W.draw(Canvas):void` | 12:31143、31144 | 12:4188、4189 | 重绑参数 3 半径，6 掩码；宿主重绑成功才更新自定义身份，失败撤销身份并原样传播；仅已命中且绘制成功时跳过原 draw |
| 静态 `f(Context,String,boolean,String):Intent` | 11:57320 `su1.c` | 13:63309 `xv1.c` | 同类 `c/j` 调用；`int(48*density)`，只在布尔值为真且有原生 Bitmap 图标时按原尺寸替换，不应用圆形租约 |
| `mm.ui.conversation` 下实例 `onCreateContextMenu(ContextMenu,View,ContextMenu.ContextMenuInfo):void`、`onDismiss():void`、`onMMMenuItemSelected(MenuItem,int):void` | 11:28322、28323 `s3`，28252 `q3` | 11:24850、24851 `x3`，24799 `v3` | 原生长按更新 `g:String`、`f:Activity`，构造绑定点击代理；创建成功后追加，dismiss 为 after，点击按原对象身份一次消费 |
| `mm.booter.notification` 下实例 `NotificationItem.a(Context):void`、`e0.b(payload):Notification` | 11:9932、9942 `tm.a` | 15:9144、9154 `wm.a` | Item 前置读 `h:String` / `f:Notification`，builder 成功后用 `payload.o:String` 对应结果；不处理正文 |

`cs1.s.dj/ej` 与 `zs1.s.Gj/Hj` 在现有 worker 上调用 `c`，否则构造；两版 Smali 均是 `mask & 4` 选择 `0.1f`，只清这位，保留 `8/16` 对其他参数的默认语义。旧版保持原可选重绑入口，新版必需。JADX `zs1.s` 单类返回 3（一个错误），两个相关方法可读，三条构造和三条重绑调用已逐处用 Smali 对照；其余所查单类（两版 worker，新版 `u/x3/NotificationItem/e0/xv1.c`）退出 0。不提交 APK、反编译文件或用户数据。

新版 `m0.a` 将同一局部变量写入 `wm.a.o` 并传给 `NotificationItem` 构造；`NotificationItem.a` → `z2.n1.c(int,Notification)`（13:64100）普通路径进 tagged `notify`，side-channel 不强行接管。两版平台目标为实例 `Notification.Builder.setLargeIcon(Bitmap|Icon):Notification.Builder`（仅圆形）和 `NotificationManager.notify(int,Notification)` / `notify(String,int,Notification):void`。头像身份重用先清前项；自定义只改命中的通知副本，冷缓存直接同步透传并预热，不延时重发、不过期补发。圆形最后处理，只同步确认为同一原图的 Icon / extras。无法取得图标或容量不足的回退保留宿主处理；平台隐藏字段访问仍需 ART 验证。

## 独立性、回滚和额度

- `SharedAvatarTargets` 仍走 `SharedChatBindings` 的七个物理槽：ImageView、构造、重绑、两个 notify、Item、builder。前三个由圆形外层先改半径；notify 为自定义通知（如准入）→ 自定义头像 → 圆形。外层主动消费时内层不执行；宿主至多一次，原生异常保持。8078 Item/builder 保留自定义通知与自定义头像；本次 8080 `wm.a` 只批准自定义头像，不借此批准 `custom_notification`。形状租约在圆形所有必需目标安装后发布，失败或旧代关闭不能删除新租约。
- 直接路径实测物理目标圆形 7、自定义全选 12、同开 14（扣除共用 5）。申报按修改／通用／转交／任务／缓存槽／能力租约／after 计：圆形 `7/11/3/0/1/1/0`，自定义 `11/24/8/2/2/2/1`；会话槽 12 / 26。无新增线程、无轮询、无增额。自定义运行时、图像和主线程资源各一份，另计菜单监听、按需目录和备用 DEX；两个后台槽为预热与菜单，主线程更新最多 2、清理 1。菜单未启用不打开目录；启用时在图片预热和 Hook 之前判断账号就绪，未就绪为 `WAITING`。目录读取实际进入后持有到游标结束，取消不提前释放；账号更换使旧代失效等待重装。快照 4096 项 / 512 Ki UTF-16 单元，溢出时按目标精确查询；目录行失败不回滚正常头像。
- 圆形 33 MiB（32 MiB / 256 存活发布图 + 1 MiB 状态）；自定义 52 MiB（32 MiB 存活、12 MiB 加工、8 MiB 元数据），每类原图／渲染 LRU 64 项 / 8 MiB，待处理 128，弱 View / Drawable 各 1024，通知身份 256。容量拒绝不触发刷新重投；清理失败报告且继续计费，仍可达发布图不主动回收。后续原生重绑或新通知生效；不强制刷新已有通知或旧圆角。附件维持头像 128 × 5 MiB、最大 1024 方图；共享归档 210 件 / 1360 MiB。无格式或升级基线变更。
- 本次定向编译的 `FeatureResourcePlan` 实算：66 项，修改 541/4096、通用 1367/8192、转交 511/8192、observe 32/4096、after 252/1024、scoped 6/1024、任务 147/2048、租约 69/1024、缓存 22982/65536 项、931538056/931570824 B（余 32768 B）；以上为准入额度，不是 RAM。两版二者同开 85 MiB。未扩通用冲突白名单；图像 setter 的莫奈及沉浸观察 ID 测到共存，非完整视觉业务验收。

## 本地回执

仓库根目录、JDK 17，`S=/tmp/nice-next-avatar-iXLqDw`，`SDK=/tmp/nice-dev2-entry-stage/sdk-final`（`validation.json` 在根目录），JVM 串行 `flock /tmp/nice-next-jvm.lock`，临时文件不作为仓库依赖。以下 `python3 -B scripts/` 后接脚本名；两项正式复验不是测试注入。

| 检查 | 返回码 | 已证实范围 |
| --- | ---: | --- |
| `check_round_avatar.py --sdk "$SDK" --work "$S/test2"` | 0 | `test2.log`、`test2/round-result.json`；当前核心、正式清单、共享管理器等 173 Java + 两项 12 Kotlin 定向编译 SDK37/API102，其他依赖复用，有既有警告。两种 ABI 同时在场，分 JVM 用正式清单；缺项逐一拒绝、未知档案撤销和恢复、双序启闭每版 80 轮、图像观察者每版 80 轮、7/12 位失败、同开新增目标 7/2 位反向失败、32 MiB 及 256/257、1024/1025、128/129、失败清理重试、迟到回调、账号更换与在途目录阻止重开、图片重绑与冷通知不重放均通过。定向输入无漂移 |
| `check_custom_notification_resources.py --suite sharing --work "$S/resources"` | 0 | `sharing.log`；8078 七头像目标三 owner 及关联共 720 轮、12875 检查，含拒绝、短路、失败计费、重试和异常。回调为替身 |
| `CustomNotificationChecks three-installer-coexistence builder-fallback-contract` 定向 | 0 | `tri.log`；用 `test2/avatar-current` 和当前通知 Java，新编 `custom_notification_fixtures.build` 的替身及原通知套件五个类，临时副本仅将 `Run.once` 旧数字入口换为 `HostCapabilityManifest.environment(V8078_3180)`；8078 三个真实安装器 80 轮、合计 844 断言，含冷图不重发、后续命中、独关及拒绝同形改名候选。不是整套通知或 8080 通知准入 |
| `check_directory_8080.py`、`check_avatar_menu_sql.py` | 0、0 | `directory.log` 605 断言；另以合成 SQLite 执行生产菜单 SQL 的 10000 行、名单边界、参数和删除案例 |
| `CustomFriendAvatarSettingChecks`、`RoundAvatarSettingChecks`、`AvatarRestoreChecks` 定向 | 0 | `restore.log`；用 `test2/avatar-current` 新编两个 core 测试，复用 `check_payment_restore_runtime.py` 中 Android/存储夹具、新编生产 ConfigStore、附件与归档类。41 档半径、旧配置默认、12 项和图片干净恢复、128/129、损坏超限拒绝、写失败回滚。平台与 PNG 解码为替身 |

首轮 `test1.log` 退出 1：8078 删好友后菜单资格未及时消失，中间稿把 `refreshing` 释放和 UI 派发放在任务移出计数后的回调。改为查询体 `finally` 完成一次交接，另记实际读取区间，未放宽断言。`preflight.log` 退出 0 仅为 8080 临时能力预检，最终以上表正式结果为准。

**待验收**：Android/R8、微信 ART 加载器与平台图标访问、真实微信和系统通知像素、桌面图标、菜单跳转与触摸、WCDB、PNG/Binder、配置覆盖安装、账号切换与恢复时序，以及两版同设备同条件开关、滚动、转场、前后台、至少 60 分钟内存 / CPU / GC / 帧耗时。8080 自定义通知若另行适配，须重新核实其自身 builder、观察和动作合同、三方冷热图与所有权；不能根据头像测试替它放行。未运行 Gradle、构建或安装 APK、操作微信、访问真实通知或联系人、暂存、提交或推送。
