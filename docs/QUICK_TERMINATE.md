# 一键强停与快捷设置

## 当前版本：1.0.137（146）

现有「一键强停」页面直接显示「一键强停」和「快捷设置」两个独立开关，无子菜单、无说明文字。原强停保持默认关闭；用户指定快捷设置默认开启，关闭状态通过统一配置和备份持久保存，旧配置缺少新键时使用开启默认值。

快捷设置启用后在微信首页「＋」菜单加入「Nice」与白色圆圈 N 矢量图标，点击先关闭原生菜单，再沿既有 HOST_SESSION／CONNECT 设置桥直接打开 Nice 根设置界面。与强停共享两个精确修改物理目标和一个成功观察物理目标，业务状态、行身份、订阅和清理独立；开关任意一方不影响另一方。不增加线程、轮询或缓存预算，全局缓存权重上限保持不变。搜索／已开启列表中的快捷设置仍回到此页，不新增设置层级。

运行条件、目标签名、资源计算、本地验证、远端整合和实机边界见[快捷设置审查](evidence/quick-settings/REVIEW.md)及其 `results.json`。真实菜单图标、启动／返回、ART／R8 与长期性能待用户验收；不运行 Gradle、不构建 APK、不操作微信、不追踪 CI。

## 原一键强停历史记录（1.0.59）

Nice 1.0.59（68）。入口：**功能 → 黑科技 → 一键强停**，功能ID `quick_terminate`，路由 `quick-terminate`，默认关闭。页面、功能搜索、已开启目录和微信菜单均使用“一键强停”；保留“快捷终止”搜索词。Nice Material 3 开关即时保存，无额外保存按钮。功能目录当前由16个定义生成。

启用后，在微信首页右上角「＋」菜单末尾加入白色电源图标与“一键强停”。点击先调用微信原生菜单关闭方法，再按参考源码依次执行 `Process.killProcess(Process.myPid())` 和 `System.exit(0)`。目标仅为当前微信主进程，不调用系统整包 force-stop，不申请 root、Shizuku 或额外系统权限；系统仍可能按自身策略重建微信。终止进程必然同时停止该进程内其他业务，这是用户主动点击的原行为。

## 源码与安装链

只读来源：pl/dev `678d1bf887926c077eceacdd17f0989f3bd402dc` 的 QuickTerminateFeature、QuickTerminateSettings、QuickTerminateSettingsProvider 和 SettingsInjector。原 Feature 安装方法为空，真正菜单逻辑位于 SettingsInjector；本次将该生效链独立移植，未复用或改写 Nice 的 nice vip 设置入口。

统一配置 `quick_terminate.enabled` → ConfigStore/宿主通知 → HostRuntime.refresh → FeatureRegistry.apply → RuntimeFeatures真实绑定 → QuickTerminateFeature → QuickTerminateMenu。仅支持微信8.0.78／versionCode3180主进程与当前应用加载器；固定签名不存在或结构不符时安装失败并回滚，不做宽泛扫描或未核实版本回退。开关启停不要求重启；打开中的旧菜单不补插，下一次打开即显示；关闭按主线程有界清理移除已有项目。

写页面前核对真实DEX：`HomeUI.o()`重建`wg.s`，随后调用`hd.d(int):boolean`显示；`wg.onItemClick(AdapterView,View,int,long)`和`rg.getView`按`SparseArray.get(position)`读取，wrapper为`tg.b:ug`、ID为`ug.c:int`。`hd.a():void`关闭菜单。详情见[宿主清单](evidence/quick-terminate/host-3180-inventory.json)与[审查](evidence/quick-terminate/REVIEW.md)。

## 所有权与失败

- 两个独占修改目标和一个成功返回观察目标全部安装完成才让菜单动作就绪；显示前仅对`wg`附加本功能行，点击及着色仅认本代 helper＋数组＋row对象身份和ID。普通点击／其他hd子类原样执行一次，宿主异常原样传播。
- `rg.getView`成功返回后，进一步确认当前adapter归属，仅对本功能行的指定图标控件隔离Drawable状态并设为白色，不保存View；微信3180该方法每次创建新行，普通菜单项不着色。
- 动态菜单可能直接引用微信共享配置数组，因此先复制最多31个原行后追加，保持原项对象与顺序；不向共享配置写入。重复显示不重复添加，HomeUI重建后重新附加。
- 功能通用句柄4（两个修改Hook、一个成功返回观察订阅和一个适配器）、其中转交句柄1，观察管理器另计一个共享物理句柄；无工作任务、缓存或能力租约。最多4个弱菜单记录、32行；超限、稀疏位置或ID冲突只拒绝本功能插入，保留原生菜单并最多报告一次脱敏错误。
- 适配器不强持有Activity、View、helper或原始菜单。关闭先让旧代失效，再卸载Hook并在主线程移除本功能对象、刷新现有adapter。清理队列跨代最多1个排队／运行项；不创建线程、无轮询或定时唤醒。
- DeferredCleanup保留未完成／失败释放的额度，清理完成前不能重装新代；刷新失败、平台post拒绝或卸载失败在后续控制事件重试。关闭菜单失败时不终止；终止拒绝时不把私有ID交给微信业务。

开关完整进入本地配置及备份，旧Nice配置导入默认为关闭。这里不读取旧pl私有偏好，避免跨项目状态依赖。

## 验证与实机范围

原移植检查见[历史审查](evidence/quick-terminate/REVIEW.md)，白色图标检查见[本轮审查](evidence/quick-terminate/white-icon/REVIEW.md)。平台队列、API102安装和微信方法体为显式JVM替身；独立JVM验证kill返回后进入原`System.exit(0)`兜底，未操作设备。用户已确认1.0.58一键强停验收成功；1.0.59白色图标及普通行颜色隔离尚待实机确认。用户未提供Android/R8或至少60分钟同条件内存／流畅度数据。

实机统一检查：默认关闭时无菜单项；启用后重复开「＋」仅一项；普通菜单与nice vip正常；点“一键强停”退出当前微信；重新打开微信后开关保留；关闭后菜单项移除；备份导入恢复开关。启停与真实点击验收单独记录，不把源码交付当成实机完成。
