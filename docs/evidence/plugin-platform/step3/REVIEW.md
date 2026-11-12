# 第③项：数据、I/O、界面和动态加载

基准dev/db2cbe4；恢复时完整保留未提交草稿，首次SDK检查sdk.rc=0。当前版本1.0.37/46，清单待本项中文提交推送、远端同哈希及干净工作区后计3/5；④案例、⑤最终联合验收仍待处理。实机0/1，Android/R8未执行。

## 实现与核查

新增PluginData/Files/Http/Ui/Menus/Messages/Code并接入PluginApi。数据库只读与显式写分离，Cursor关闭、账号及DB弱身份前后核对；文件私有根、深度/节点/容量、配置/LRU；HTTP超时/上限/断开归属；原生Dialog、弱Activity、有界操作、工作线程PNG；独立消息发送；只读Dex缓存/父loader、ELF/ABI/JNI调用者约束。后台及延迟任务有token取消，非合作调用仍占线程；合作预算排除平台HTTP等待，保留循环检查和取消。

菜单只在实际登记时安装两个主进程3180目标，应用实际微信loader：`o0.a(kj5.i4,android.view.View,android.view.ContextMenu.ContextMenuInfo):void`，宿主成功后添加条目；`r0.onMMMenuItemSelected(android.view.MenuItem,int):void`，仅消费拥有的菜单ID，其余proceed。每插件4、合计16；同一菜单打开建立弱项绑定，不查询DB。宿主菜单调用一次，插件添加失败不改宿主返回；宿主异常原样传播。两个物理目标经FeatureContext独占接口，其他目标所有者冲突拒绝；不同插件共享专用菜单适配器，不重复安装。最后所有者卸载失败保留句柄、可重试。

完整宿主方法和DEX哈希见[库存](../host-3180-inventory.json)，发送选中签名见[发送证据](send-signatures.json)。生成器为scripts/inspect_plugin_host_dex.py，来源/tmp/wechat8078_dex；库存核对不等于设备执行。文本v51.r0构造→gp0.j1.e→r1.h；图片ph5.n0.c→qs5.v5.ij；文件k0.k/f/D，均按实际返回/参数和静态要求校验。原生受理boolean不代表送达，不自动重试。

## 独立性、资源和间接影响

仍归script_plugins统一配置、代际和FeatureContext；单插件数据/任务/资源独立。修改型分区36=32自选Hook+2消息入口+2菜单，after2为页面恢复及现有备用；通用句柄80、转交4、任务2，四插件合计至多四专属worker。没有新增共享数据库租约，capability为0。旧消息共享仅保留script_plugins既有订阅白名单；菜单和任意Hook独占，不扩充支付共享。

关联理由：红包/收款共用原始消息入口、数据库与发送宿主服务；艾特/防撤回共用Activity恢复与页面；余额验证全局分区。新增菜单目标不在现有77个物理目标中；发送不安装Hook、不读改支付队列/去重/状态，原生消息可能正常触发现有消息观察器。插件显式数据库写入或自选Hook仍可能有业务副作用，平台不承诺任意可信脚本无冲突；精确目标冲突拒绝，任意SQL语义由插件负责。群聊案例使用只读数据。

## 验证

最终独立日志位于final/，以下四组.rc均0：

| 日志 | 命令与覆盖 |
| --- | --- |
| final/services.log | python3 scripts/check_plugin_services.py：真实BeanShell、owner、Hook、DB游标/身份、文件配置LRU/穿越/符号链/节点拒绝、本地HTTP/下载/响应超限/句柄归还、20轮菜单/最后释放/安装2处回滚/卸载失败重试、排队与延迟取消、旧隔离链和watchdog |
| final/project.log | python3 scripts/check_project.py：全部core行为、配置/备份/代际、XML和架构守卫 |
| final/sdk.log | python3 scripts/check_payment_joint_sdk.py：320 Java和21 Kotlin真实生产源码SDK/API102联合编译，无生产替代 |
| final/coexistence.log | python3 scripts/check_balance_coexistence.py：完整安装器77目标、80轮组合、双向故障、原插件安装器20轮及预算/冲突/卸载失败 |

services-v2至v8保留开发过程：先为测试TaskOwner类型错误，随后SDK编译和平台Bundle替身ABI不一致；统一SDK及替身编译后完成修正。v7数据库替换测试发现查询前已替换DB的旧代未拒绝，已增加弱身份绑定并由v8和最终回归验证。最终日志为权威结果。

Android Dialog像素/调度、真实View.tag消息绑定、WCDB schema/并发切账号、实际发送受理和送达、Dex/JNI/ABI/SELinux、Binder/UID/进程死亡、Android/R8及至少60分钟同条件滚动帧耗时/CPU/GC/内存均待最终集中实机验收。没有Gradle/APK构建或CI轮询。