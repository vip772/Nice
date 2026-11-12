# 插件平台⑤兼容与间接依赖记录

基准：dev / 5b72ad3db8e03834d5616be030d5820d9cf46046，恢复时联网核对origin/dev同哈希，工作区干净、git diff --check通过；/root/pl只读。本项版本1.0.39/48。

## 实际入口与资源

功能ID仍为script_plugins，统一Schema/备份/默认关闭/主进程3180登记保持。入口为ScriptPluginFeature.install→HostPluginRuntime；可信API2由PluginOwner管理，isolated沿旧Broker路径。页面只在app Compose，runtime不引用设置UI。没有新增业务功能ID或扩大共享白名单。

物理Hook由FeatureContext及API102管理：script_plugins修改额度36＝最多32动态独占（4插件×8）＋2消息精确入口＋2菜单精确入口；after2沿既有页面恢复/备用声明，通用句柄80、转交4、任务2。插件各自64受管资源、单worker、16队列/16后台/16延迟、4 Dialog/16 UI排队、4菜单/4 loader、64项/1 MiB LRU；私有文件64 MiB、256节点。清理未完成不允许靠重装归还额度。

| 目标 | 宿主/加载器/完整签名与阶段 | 同目标与处理 |
| --- | --- | --- |
| 消息 | 3180/微信实际loader，PaymentMessagePayload核实的两条AddMsg入口，完整签名保留在旧安装库存及现有SharedPaymentMessages；模块先准备有界快照，宿主成功后异步派发 | auto_redpacket/auto_transfer/script_plugins精确共享，顺序、嵌套与异常语义沿已审适配器；不增加任意目标 |
| 页面 | android.app.Activity.onResume():void，实际运行目标，成功后只读订阅 | 艾特/防撤回沿共享after管理，弱Activity只按resume更新；关闭插件不移除其他订阅 |
| 菜单 | com.tencent.mm.ui.chatting.viewitems.o0.a(kj5.i4,android.view.View,android.view.ContextMenu.ContextMenuInfo):void，实例，after成功；r0.onMMMenuItemSelected(android.view.MenuItem,int):void，实例，独占修改 | 已有77物理目标无这两个；插件间仅由PluginMenus专用共享两个Hook，条目独立。已拥有条目只派发一次，其他项proceed，宿主异常保留；最后owner卸载失败保留重试 |
| 自选Hook | 插件传入经微信loader查得的Method；声明类/参数/返回/静态以Method身份为准，before/after/replace同步 | FeatureContext.exclusiveModification→RuntimeServices.modifyExclusive跨observe/after/scoped/modify双向拒绝，不进入支付/DB共享，不能覆盖已有目标；宿主至多一次 |
| Hook示例 | b41.u1.l(java.lang.String,java.lang.String):java.lang.String，3180/微信loader/静态；三阶段保持原语义 | 仅用于示范，目标占用明确拒绝；HostDirectory反射名称可经该入口，示例不改参数结果。任意用户Hook修改该方法会有业务影响，须逐插件审查 |

完整菜单/反射/发送签名与DEX哈希见[3180库存](../host-3180-inventory.json)、[发送选择](../step3/send-signatures.json)，不存在以SDK或替身替代库存的结论。⑤没有新增/更换Hook目标、共享顺序或预算。

## 三条间接影响链

- Hook调用链：原消息固定适配器只发脱离字符串，不同步跨进程等待；任意Hook由脚本调用线程解释执行，8ms合作限制、忙时直接回退宿主。宿主异常、proceed后脚本失败与保留结果均由真实解释器回归。菜单只解析打开时的有界tag，不发SQL。发送未安装Hook，原生发送产生的消息仍可正常进入既有观察器，不读改红包/收款去重或请求队列状态。
- 共享资源：全局RuntimeServices预算由完整生产安装器组合回归；动态Hook独占36分区保持，其他功能分区不被清理。Broker旧故障路径曾请求整个script_plugins重装/批量标记连接失败，混合模式下会误停/误报host。⑤改为isolated路径失败状态、活worker继续计费，worker死亡串行更新并处理重启；host状态及真实解释器事件保持。重新bind重置remoteDrained，关闭等待新会话DRAINED；相关回归覆盖失败、死亡、重连和关闭。
- 业务状态：PluginData绑定账号/DB弱身份，SELECT与显式write分离，旧代变化拒绝；写后变化明确含糊且不重试，可能触发既有DB观察器。群聊案例只读、按当前成员，不改变微信DB。各插件私有文件/config/cache、API key不共享；发送前后身份核对不是跨账号原生操作的原子事务，真实并发窗口待设备验证。UI全局仅弱Activity，Dialog按owner管理，关闭异步且失败计费；非合作JNI及类静态数据不能强制卸载。

关联功能选择依据：红包/收款共用消息与数据库/原生服务，艾特/防撤回共用页面，余额参与全局分区；因此最终coexistence执行全部现有实际安装器、两种顺序、80轮组合和故障/容量/清理失败，services执行20轮owner/菜单/isolated生命周期以及新的混合模式、发送、DB写、Dex/UI失败路径。不是根据名称不同判断互不影响。

## 验证与边界

最终有效命令/返回码/日志在[final/results.json](final/results.json)。project覆盖配置Schema/备份/迁移/代际、目录及512 KiB容量；services覆盖生产owner/解释器/适配器，平台、Binder、loader和宿主是明确替身；examples执行真实BeanShell并把实际捕获SQL交SQLite；sdk和compose编译真实生产输入，coexistence使用真实管理器/安装器而宿主声明与native Hook为替身。所有输入SHA256前后对照记录，不修改测试后复用旧结果。

源码独立性已在以上适用范围核查；任意可信脚本Java/SQL/JNI副作用不在平台自动隔离范围。Android/R8、原生Hook行为、真实Binder UID与退出、实际数据库schema/并发、页面/送达、ART/JNI/SELinux和至少60分钟同条件帧耗时/CPU/GC/内存全部待集中验收。不能据此宣称所有插件组合零冲突或性能收益。