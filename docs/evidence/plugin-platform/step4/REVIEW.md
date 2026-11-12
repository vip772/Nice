# 第④项：真实群聊案例与独立示例

基准dev/3138d61，工作区干净开始。Nice1.0.38/47；待本项统一中文提交推送并核对后源码4/5。源附件185642字节/3837行及SHA256见attachment.json；未把用户原始附件或任何聊天数据、密钥提交。

交付examples/plugins/group_analysis：原附件按API2重写，菜单→时段→历史聚合/成员与名称/排行/类型小时分布→报告→显式确认AI→模型请求→报告分页PNG→显式确认发群/文本文件；群列表和AI配置/模型列表/连接测试可操作。UI改成平台受管理报告，原自绘仪表盘、词云和情绪启发式等差异在examples/README.md明确记录。最近120文本、单条600字符、榜单前10/身份上限501、最多24图与私有64MiB额度均显式，未把有界样本声称为全量分析。

独立hook_demo使用已核实的b41.u1.l(String,String):String，菜单选择三阶段/解除/计数，保持宿主行为。其同步语义已由真实平台HostScriptChecks覆盖；示例登记由真实解释器专项覆盖。code_demo显式选择Dex或JNI；辅助Helper/NativeBridge与JNI C++源码及外部SDK/NDK准备说明已交付。没有在本地执行D8/NDK/Gradle/APK构建，Android产物/加载条件在最后集中设备验收，不将源码示例说成JNI已运行。

实际执行案例发现HostScript把Java null直接传给BeanShell BshMethod会触发引擎HERE错误，已改成Primitive.NULL；模型列表、连接测试等null后台参数由真实解释器回归覆盖。报告操作先关闭旧Dialog再派发，避免设置和反复报告累积到4个额度；回调携带revision拒绝过期确认，群切换清空名称缓存。

最终examples-v3.rc、sdk-v3.rc、services-v3.rc均0：

- python3 scripts/check_plugin_examples.py：交付main.java由真实BeanShell加载和调用，记录API替身验证完整业务派发、AI确认/取消/模型/HTTP失败、图片和文件操作、旧Dialog拒绝及卸载；捕获实际发出SQL在SQLite验证群/时间/系统过滤、自发/群前缀、聚合及样本。辅助Java定向编译。
- python3 scripts/check_payment_joint_sdk.py：320真实Java+21 Kotlin，SDK/API102联合编译，零生产替身。
- python3 scripts/check_plugin_services.py：生产owner/解释器/平台适配器/旧隔离链，三阶段Hook与20轮生命周期、文件/DB/HTTP/菜单/取消/失败清理；Android/宿主/IPC为明确替身。

examples-v1保留Java null失败；v2脚本通过但SQLite夹具时间晚于脚本快照导致0行；修正为使用捕获的查询时间后v3全部0。后续只清理切群的脚本状态，最终锁定检查会覆盖当前源码。

未使用真实API密钥和聊天数据，没有向AI服务发送请求或在微信发群。真实菜单绑定、DB schema、Dialog像素/主线程时延、送达、Dex/JNI/SELinux、Android/R8及60分钟性能内存待最终集中实机验收；源码交付和本地通过不代表实机通过。⑤剩余：锁定输入的全部本地检查、API/备份/兼容索引、能力证据和最终交付。
