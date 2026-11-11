# 第四项：UI 与入口整备

> 最新验收（2026-11-11记录）：用户明确确认历史第4、5项均已通过实机验证，历史清单5/5，见[历史验收确认](HISTORICAL_ACCEPTANCE.md)。以下范围、测试步骤、旧版本失败及“未验收／3/5／第五项未启动”等均为当时记录；本次确认不回填为逐版成功或新的测量数据。

## 范围

本节记录0.4.2（versionCode 6）时的范围。当时用户已确认前三项实机验收，清单3/5。本项暂不新增业务功能。0.4.0 的构建及失败反馈保留在后文。

- 安装包不声明 Launcher 或 MODULE_SETTINGS 分类；LSP 只用于启用和注入，设置仅由微信 nice vip 显式打开。
- 微信 8.0.78（3180）主进程注入后，在新版设置列表上方增加 nice vip，显式打开 Nice MainActivity。
- Material 3 四页导航：首页、功能、插件、设置。首页展示最近真实回报的框架和宿主信息，明确不是实时在线证明；功能页为胶囊搜索及统一目录，当前无业务功能；插件页留空；设置包含版本、导入导出、日志、作者浪浪。
- 删除前台保持亮屏实现、总开关及安全模式。当前配置 schema 为空；旧文件和备份完整校验后丢弃退役字段，不恢复旧行为，损坏和未知字段拒绝。
- 日志仅保存加载状态和错误阶段、异常类型及模块代码位置，不保存任意异常 message、聊天内容、常规操作。最多 64 条、64KiB，私有原子文件，不进入配置备份。

## 实现边界

设置界面运行在 Nice 独立进程，runtime 不加载 Compose。宿主控制线程单 worker，队列 4，空闲 15 秒退出；设置任务队列 4，空闲 10 秒退出。无轮询、图片缓存及高频磁盘操作。

微信入口基于当前安装包与 pl 原生设置项实现核查：使用 dexmaker 生成 ja4.f 跳转行子类，接入 PersonalInfo 前驱链、UIComponent 注册及设置工厂索引。仅支持版本码 3180。没有 RecyclerView 包裹和全局 Activity.onDestroy Hook，不保存页面列表。保留已有前驱以允许串联，但与 pl 的实际共存、账号上方位置、主题、返回栈及页面关闭行为仍待实机确认。
宿主只能读取配置和上报受限诊断；Nice 自身才能读取诊断。UID 校验不等于额外的宿主签名校验。早于 Context 可用的启动失败仅能写框架日志；不声称所有失败都已保存到应用日志。

## 本地验证

- CoreChecks：资源清理顺序、异常隔离、幂等、迟到资源、容量、100 轮登记与关闭竞态、配置校验。
- FrameworkChecks：状态机回滚、重开、代际、版本准入、备份与任务容量。
- UiFoundationChecks：退役字段、显式旧备份迁移、损坏及未知备份拒绝、空功能目录。
- SDK36 + 官方 API102 classes 定向 javac 通过；源码 XML、模块边界、无 Launcher、无 MODULE_SETTINGS 分类及 diff 检查通过。
- 未在本地运行 Gradle 或构建 APK；Compose、Lint、Android/R8 及最终包检查交给 CI。

## 统一实机验收

1. 覆盖安装 0.4.2，桌面不显示 Nice，LSP 不再提供打开模块设置入口。确认旧亮屏开关及行为消失。
2. LSP 启用 Nice、微信作用域并重启微信。设置中账号上方出现且仅出现一条 nice vip；点击打开独立 Nice 页面，返回微信正常。
3. 多次进入退出微信设置、重建页面、浅深色和大字体下，入口及原列表无重叠、裁剪或重复。
4. 四个底部导航切换正常；首页框架与宿主字段来自真实回报；功能搜索显示空目录状态；插件页完全空白；设置显示 0.4.2 和作者浪浪。
5. 导出再导入配置；旧 0.3.0 备份可校验迁移且不恢复退役行为；损坏文件拒绝。日志仅有加载或错误记录。

以上为0.4.2交付时的统一实机验收步骤，当时本项尚未验收、第五项未启动。后续用户已明确确认第4、5项通过，最新历史清单5/5，确认来源与证据边界见[历史验收确认](HISTORICAL_ACCEPTANCE.md)。

## 历史 0.4.0 云端交付证据

源码 e9b26749c470b95b96025346e0a0ac2d0dc5cd99，CI [42452549496](https://github.com/vip772/Nice/actions/runs/42452549496) 全部成功：Lint、Debug、R8 Release、runtime、最终 API102/作用域/无 Launcher/模块设置入口检查。
测试包 /sdcard/Download/Nice/0.4.0/app-debug.apk，ZIP CRC 通过。SHA256：3c3899c08bc1af95da304da5fc71b7cd6a7d4e334e46f90e4ff9279507e43575。
0.4.0 源码与云端交付曾完成；随后用户反馈宿主信息和微信入口未通过，现由 0.4.1 修正。完成数仍 3/5。

## 0.4.1 验收反馈修正

用户确认无桌面图标；要求移除 LSP 设置入口，反馈框架/宿主信息为空及微信入口未出现。第四项仍未验收。

设备框架日志在 14:05:16、14:09:47 均记录 Nice 在微信主进程执行 Module status reporting unavailable；Nice 私有文件目录没有 runtime-status.json。旧版日志没有异常类型，不能仅凭日志断定 IPC 权限问题。

源码确定的启动缺陷：Application.attach 后的回调在 LoadedApk.mApplication 赋值前启动 HostRuntime，构造器却保存 context.getApplicationContext()。AOSP ContextImpl.getApplicationContext 返回 LoadedApk.getApplication，而 LoadedApk.makeApplication 在 Instrumentation.newApplication（内部执行 attach）返回后才给 mApplication 赋值。因此旧代码可能保存空值并在工作线程中解引用。改为构造器仅接受并直接持有 Application，不再提前查询全局 Application。加载信息回报提前至入口安装之前，入口失败不再阻止首页显示已取得的信息；框架上报失败保留受限错误阶段与异常类型。

入口核对 pl SettingsInjector.injectModernMethod2：动态生成原生设置项，修改 PersonalInfo 的位置前驱，注册 UIComponent 及设置工厂。当前微信安装包定向反编译确认：r94.i 为原生条目，O7 返回标题、M7 返回唯一键、N7 返回 r94.u 位置，la4.g.d 按前驱类串联条目，la4.g.b 构建键值索引。Nice 改用这条原生链路，直接覆盖 O7 文本以避免全局 getString Hook；复制工厂结果后追加自己的项，不修改原表。保留当前前驱，用于保留与 pl 入口串联的路径，实际共存仍待验证。删除包裹 RecyclerView 的实现和全局 Activity.onDestroy Hook。仅支持 3180，不扩展猜测适配。

LSP MAIN/MODULE_SETTINGS 过滤器已移除，MainActivity 保持 exported 供微信显式 Intent 打开；桌面入口仍无。源码和 APK 守卫同步检查两种分类均不存在。

本地三组纯 Java 检查、SDK36/API102/dexmaker 定向编译通过；未执行本地 Gradle。临时 app_process IPC 探针被系统终止，未产生有效结论，不作根因证据。以上源码缺陷修正尚待新版实机证实，不能表述为两处现象均已验收。

补充渲染核查：ka4.r.n/h 仅为 ja4.f 子类提供跳转行布局及标题绑定，代理必须继承 ja4.f（r94.i 的跳转子类），已按真实渲染约束修正。

## 0.4.1 云端交付证据
源码 5a72b57b6cc55a1575fa6d16460f4327d1af23f3；CI https://github.com/vip772/Nice/actions/runs/42457000182 completed/success。架构与生命周期检查、Lint、Debug、R8 Release、runtime、最终 APK API102/作用域/无 Launcher/无 MODULE_SETTINGS 检查全部通过。
测试包 /sdcard/Download/Nice/0.4.1/app-debug.apk；下载后 ZIP CRC 通过。SHA256：980c9a252be1904a495d5ade330a7988b20a9f01924360b5769ad1b4ac30a2ae。未在本地运行 Gradle 或构建 APK。
本轮源码修正、云端验证及测试包交付完成，尚未安装或取得 0.4.1 实机成功记录。第四项等待统一实机验收，已验收仍 3/5，第五项未启动。

## 0.4.2：入口安装被配置通道提前阻断
用户确认 0.4.1 已移除 LSP 设置入口；微信入口仍缺失，无法进入 Nice 验证宿主信息。设备确认 versionCode 5。15:10:56.334 与 15:12:25.301 的 LSP 模块日志均为 runtime.start: SecurityException <- RemoteException @ HostRuntime.lambda$start$4:47，状态上报又因 IllegalArgumentException 失败。该行是 registerContentObserver，执行早于 SettingsEntry.install；外层捕获随后 close，因此本次现场没有执行入口安装。pl 的原生入口安装没有这个配置 Provider 前置条件。
Provider 在系统已注册且 exported；包查询关系显示 Nice 声明的 com.tencent.mm 查询是单向的，微信查询列表没有 Nice。AOSP ContentService.registerContentObserver 在 checkContentProviderAccess 失败后抛 SecurityException；UriGrantsManagerService 对指定 URI 的 grantUriPermission 会 grantImplicitAccess。旧日志没有异常消息，不把所有 IPC 失败归因都描述为现场已捕获。
修正：先安装原生设置入口，再尝试配置连接。配置读取或监听失败仅关闭业务功能，保留入口。点击显式打开 Nice 时携带一次 ResultReceiver；Nice 将 /settings URI 的只读访问权授予微信，再通知控制线程重新连接，成功回报后通知页面重读。接收回调不强持有页面，不轮询、不增加常驻线程。Provider 保留精确单包 UID 检查，status 仍仅 Nice 自身读取；Manifest 仅允许 /settings URI 授权，不开放其他路径。授权失败在页面提示，连接失败不卸载恢复入口。0.4.2 尚待 CI 与新版实机验收。

### 0.4.2 交付证据
最终源码 c0664c18e9e14f6431f267d5c8ab49f43babefa7（包含连接期间刷新合并，避免首页首次回报被忙状态丢弃）；CI https://github.com/vip772/Nice/actions/runs/42459056619 completed/success，三组 Java、架构检查、Lint、Debug、R8 Release、runtime 与最终 APK 检查通过。SDK36/API102/dexmaker 定向 javac 通过，未在本地运行 Gradle。
测试包 /sdcard/Download/Nice/0.4.2/app-debug.apk，ZIP CRC 通过，SHA256 125171dcdf71f9b3a576f807d81304342b0106839765b7cbd3f4dee5ed9d442c。源码与交付完成，未安装且无新版入口、URI授权或宿主回报实机成功记录。第四项等待验收，3/5，第五项未启动。

## 0.4.3：回调 Parcelable 类加载断点
用户确认微信入口显示且可进入 Nice，首页仍全部尚未读取。设备安装 versionCode 6；Nice 私有目录无 runtime-status.json。logcat Parcel 在微信 PID31536 明确记录 ClassNotFoundException: com.nice.mm.MainActivity$connectHost$reply$1，发生于 SettingsEntry$1.onReceiveResult 的 Bundle.getParcelable；重新连接未执行。原因是 putParcelable 发送匿名 ResultReceiver 子类时编码了 UI 类名，微信的模块类加载器没有 app 页面类。
修正双向回调：用 Parcel 写入 Binder 后由 ResultReceiver.CREATOR 重建系统 ResultReceiver，再放入 Intent/Bundle，保留本地回调而不跨进程发送实现类名。共核查两处回调传输，均使用 ReceiverTransport.remote。无新增轮询、线程或页面强引用。
专项回归 tests/android/ReceiverCheck.java：SDK36 编译为临时 dex（非项目 APK），在设备 app_process 执行隔离类加载器测试，旧匿名子类失败可重现；修正对象精确为系统 ResultReceiver，Bundle 解码及 send(73) 回调通过。三组纯 Java、SDK36/API102/dexmaker 编译与 diff 检查通过。
### 0.4.3 云端验证与测试包
源码 619b9c34e70522fded6ff12f30e7bc43586fcd9d；CI [42460768841](https://github.com/vip772/Nice/actions/runs/42460768841) completed/success。架构与生命周期检查、Lint and build、最终 APK 入口与作用域检查均通过。未在本地运行 Gradle 或构建 APK。
测试包 /sdcard/Download/Nice/0.4.3/app-debug.apk；ZIP CRC 通过，SHA256：945b1e1bd70628e5ce5583e1cf17d9986d7341290eaf24e14ef992675b2d1d84。APK 元数据确认包名 com.nice.mm、versionName 0.4.3、versionCode 7、targetSdk 35。
源码、云端构建与测试包交付完成；尚未安装并确认微信宿主回报成功。第四项等待新版统一实机验收，已验收仍 3/5；第五项未启动，无长期内存、兼容性或流畅度收益结论。


## 1.0.4 页面反馈
用户于本轮新功能接入前确认上版本页面问题验收成功；艾特提醒仍无效并明确暂停修复。本反馈仅记录已报告的页面范围，不据此认定第五项性能或全部功能验收完成。
